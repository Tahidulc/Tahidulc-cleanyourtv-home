/**
 * ESPN's public JSON endpoints (no keys). fetch is injectable: tests and the offline dry run pass a fake that answers
 * from recorded JSON and never touches the network.
 *
 * Scoreboards are asked for a date range first (dates=YYYYMMDD-YYYYMMDD); some ESPN deployments answer a range with
 * 400 "Failed to get events endpoint.", so the client then asks one day at a time and remembers that for the run.
 */
import type { FetchLike, Logger } from "../types.js";
import { silentLogger } from "../types.js";
import { HttpError, retryAfterMs, withRetry, type Sleep } from "../util/retry.js";

export const ESPN_SITE = "https://site.api.espn.com/apis/site/v2/sports";
export const ESPN_V2 = "https://site.api.espn.com/apis/v2/sports";
export const ESPN_CORE = "https://sports.core.api.espn.com/v2/sports";
export const ESPN_WEB = "https://site.web.api.espn.com/apis/common/v3/sports";

/* eslint-disable @typescript-eslint/no-explicit-any */
export type Json = any;

export interface EspnClientOptions {
  fetch?: FetchLike;
  log?: Logger;
  /** Attempts per request, the first included (default 3). */
  tries?: number;
  sleep?: Sleep;
  timeoutMs?: number;
}

/** "YYYYMMDD" of a date in UTC. */
export function espnDate(d: Date): string {
  return d.toISOString().slice(0, 10).replace(/-/g, "");
}

/** Every UTC day from `from` to `to`, inclusive, as YYYYMMDD. */
export function daysBetween(from: Date, to: Date): string[] {
  const out: string[] = [];
  const d = new Date(Date.UTC(from.getUTCFullYear(), from.getUTCMonth(), from.getUTCDate()));
  const end = Date.UTC(to.getUTCFullYear(), to.getUTCMonth(), to.getUTCDate());
  while (d.getTime() <= end) {
    out.push(espnDate(d));
    d.setUTCDate(d.getUTCDate() + 1);
  }
  return out;
}

export interface ScoreboardResult {
  events: Json[];
  /** leagues[0] of the first answer (its season names the season). */
  league: Json | null;
}

export class EspnClient {
  private readonly fetchImpl: FetchLike;
  private readonly log: Logger;
  private readonly tries: number;
  private readonly sleep: Sleep | undefined;
  private readonly timeoutMs: number;
  /** ESPN refused a date range once this run: ask day by day from then on. */
  private rangeUnsupported = false;

  constructor(opts: EspnClientOptions = {}) {
    this.fetchImpl = opts.fetch ?? ((input, init) => fetch(input, init));
    this.log = opts.log ?? silentLogger;
    this.tries = opts.tries ?? 3;
    this.sleep = opts.sleep;
    this.timeoutMs = opts.timeoutMs ?? 20_000;
  }

  async getJson(url: string): Promise<Json> {
    return withRetry(
      async () => {
        let res: Response;
        try {
          res = await this.fetchImpl(url, {
            headers: { accept: "application/json" },
            signal: AbortSignal.timeout(this.timeoutMs),
          });
        } catch (err) {
          throw new HttpError(`network error for ${url}: ${(err as Error).message}`, 0);
        }
        if (!res.ok) {
          throw new HttpError(`ESPN ${res.status} for ${url}`, res.status, retryAfterMs(res.headers.get("retry-after")));
        }
        return (await res.json()) as Json;
      },
      {
        tries: this.tries,
        baseMs: 500,
        ...(this.sleep ? { sleep: this.sleep } : {}),
        onRetry: (attempt, err, wait) => this.log.warn(`ESPN retry ${attempt} in ${wait} ms: ${(err as Error).message}`),
      },
    );
  }

  scoreboardUrl(sportPath: string, league: string, dates: string): string {
    return `${ESPN_SITE}/${sportPath}/${league}/scoreboard?dates=${dates}`;
  }

  /** Events whose ESPN day falls between from and to (inclusive), de-duplicated by id. */
  async scoreboard(sportPath: string, league: string, from: Date, to: Date): Promise<ScoreboardResult> {
    const range = `${espnDate(from)}-${espnDate(to)}`;
    if (!this.rangeUnsupported) {
      try {
        const body = await this.getJson(this.scoreboardUrl(sportPath, league, range));
        return { events: Array.isArray(body?.events) ? body.events : [], league: body?.leagues?.[0] ?? null };
      } catch (err) {
        if (!(err instanceof HttpError) || (err.status !== 400 && err.status !== 404)) throw err;
        this.rangeUnsupported = true;
        this.log.info(`ESPN refused the date range ${range} (${err.status}); asking day by day`);
      }
    }
    const seen = new Set<string>();
    const events: Json[] = [];
    let leagueInfo: Json | null = null;
    for (const day of daysBetween(from, to)) {
      let body: Json;
      try {
        body = await this.getJson(this.scoreboardUrl(sportPath, league, day));
      } catch (err) {
        if (err instanceof HttpError && err.status >= 400 && err.status < 500) {
          this.log.warn(`ESPN ${league} ${day}: ${err.status}, skipped`);
          continue;
        }
        throw err;
      }
      leagueInfo ??= body?.leagues?.[0] ?? null;
      for (const ev of Array.isArray(body?.events) ? body.events : []) {
        const id = String(ev?.id ?? "");
        if (!id || seen.has(id)) continue;
        seen.add(id);
        events.push(ev);
      }
    }
    return { events, league: leagueInfo };
  }

  rosterUrl(sportPath: string, league: string, teamId: string): string {
    return `${ESPN_SITE}/${sportPath}/${league}/teams/${teamId}/roster`;
  }

  roster(sportPath: string, league: string, teamId: string): Promise<Json> {
    return this.getJson(this.rosterUrl(sportPath, league, teamId));
  }

  summaryUrl(sportPath: string, league: string, eventId: string): string {
    return `${ESPN_SITE}/${sportPath}/${league}/summary?event=${eventId}`;
  }

  summary(sportPath: string, league: string, eventId: string): Promise<Json> {
    return this.getJson(this.summaryUrl(sportPath, league, eventId));
  }

  standingsUrl(sportPath: string, league: string): string {
    return `${ESPN_V2}/${sportPath}/${league}/standings`;
  }

  standings(sportPath: string, league: string): Promise<Json> {
    return this.getJson(this.standingsUrl(sportPath, league));
  }

  teamsUrl(sportPath: string, league: string): string {
    return `${ESPN_SITE}/${sportPath}/${league}/teams`;
  }

  teams(sportPath: string, league: string): Promise<Json> {
    return this.getJson(this.teamsUrl(sportPath, league));
  }

  /** F1: one driver's entry in one session, whose vehicle names his constructor. */
  f1CompetitorUrl(eventId: string, competitionId: string, athleteId: string): string {
    return `${ESPN_CORE}/racing/leagues/f1/events/${eventId}/competitions/${competitionId}/competitors/${athleteId}`;
  }

  f1Competitor(eventId: string, competitionId: string, athleteId: string): Promise<Json> {
    return this.getJson(this.f1CompetitorUrl(eventId, competitionId, athleteId));
  }

  /** News of one league, or of one team in it (articles with captioned images). */
  newsUrl(sportPath: string, league: string, teamId?: string): string {
    return `${ESPN_SITE}/${sportPath}/${league}/news?${teamId ? `team=${encodeURIComponent(teamId)}&` : ""}limit=50`;
  }

  news(sportPath: string, league: string, teamId?: string): Promise<Json> {
    return this.getJson(this.newsUrl(sportPath, league, teamId));
  }

  /** One athlete's overview, whose `news` lists the articles ESPN tagged with him. */
  athleteOverviewUrl(sportPath: string, league: string, athleteId: string): string {
    return `${ESPN_WEB}/${sportPath}/${league}/athletes/${encodeURIComponent(athleteId)}/overview`;
  }

  athleteOverview(sportPath: string, league: string, athleteId: string): Promise<Json> {
    return this.getJson(this.athleteOverviewUrl(sportPath, league, athleteId));
  }
}

/** Downloads one image (photo or headshot) with the same retry rules; returns its bytes and content type. */
export async function fetchImage(
  fetchImpl: FetchLike,
  url: string,
  opts: { timeoutMs?: number; maxBytes?: number } = {},
): Promise<{ bytes: Buffer; contentType: string }> {
  const res = await fetchImpl(url, { signal: AbortSignal.timeout(opts.timeoutMs ?? 30_000) });
  if (!res.ok) throw new HttpError(`image ${res.status}`, res.status, null);
  const contentType = (res.headers.get("content-type") ?? "").toLowerCase();
  if (!/^image\/(jpeg|png|webp)/.test(contentType)) throw new Error(`not a photo (${contentType || "no type"})`);
  const bytes = Buffer.from(await res.arrayBuffer());
  if (bytes.length > (opts.maxBytes ?? 15 * 1024 * 1024)) throw new Error("photo too large");
  return { bytes, contentType };
}

/**
 * A fetch that answers from recorded responses (url -> JSON body) and 404s anything else: the offline dry run and the
 * tests. Never touches the network. Records every URL asked for.
 */
export function recordedFetch(responses: Record<string, unknown>, asked: string[] = []): FetchLike {
  return async (input: string) => {
    asked.push(input);
    if (Object.prototype.hasOwnProperty.call(responses, input)) {
      const body = responses[input];
      if (body && typeof body === "object" && "__status" in (body as Record<string, unknown>)) {
        const status = Number((body as Record<string, unknown>).__status);
        return new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });
      }
      return new Response(JSON.stringify(body), { status: 200, headers: { "content-type": "application/json" } });
    }
    return new Response(JSON.stringify({ code: 404, message: "not recorded" }), {
      status: 404,
      headers: { "content-type": "application/json" },
    });
  };
}
