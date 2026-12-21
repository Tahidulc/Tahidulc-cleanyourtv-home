/**
 * Today's games for the Sports page and the scoreboard (tvapp sports/TodayFeed.java, SportsData.java): every
 * competition's scoreboard for today (and tomorrow, for Coming up), read a few at a time, each one that fails keeping
 * what was read of it before; live first, then to come, then finished. What was read last is kept in the data folder
 * (sports-today.json) so the page has something at once after a restart.
 */

import type { Game, SportsGame, TodayResponse } from "../../../shared/sports";
import type { DataDir } from "../config";
import { LEAGUES, MORE, scoreboard } from "./espn";
import { channelsFor, keyIndex, type ChannelLike, type MatchInput, type NowNext } from "./matching";
import { ukAll } from "./sky";

const PARALLEL = 4;
/** A scoreboard read this recently is used as it is (the page asks again every 30 s). */
export const FRESH_MS = 20_000;

/** A day as ESPN's dates= wants it (local time: ESPN's football day runs roughly 06:00 to 06:00 GMT). */
export function espnDay(t: number): string {
  const d = new Date(t);
  return `${d.getFullYear()}${String(d.getMonth() + 1).padStart(2, "0")}${String(d.getDate()).padStart(2, "0")}`;
}

/** Live first, then to come (soonest first), then finished (latest first) (SportsData.order). */
export function order(gs: Game[]): Game[] {
  const rank = (g: Game) => (g.state === "in" ? 0 : g.state === "pre" ? 1 : 2);
  return [...gs].sort((a, b) => rank(a) - rank(b) || (a.state === "post" ? b.kickoff - a.kickoff : a.kickoff - b.kickoff) || a.league.localeCompare(b.league));
}

async function pool<T, R>(items: T[], n: number, fn: (t: T) => Promise<R>): Promise<R[]> {
  const out: R[] = new Array(items.length);
  let i = 0;
  await Promise.all(
    Array.from({ length: Math.min(n, items.length) }, async () => {
      while (i < items.length) {
        const k = i++;
        out[k] = await fn(items[k]);
      }
    }),
  );
  return out;
}

export class SportsFeed {
  private kept = new Map<string, Game[]>();
  private lastAt = 0;
  private reading: Promise<void> | null = null;
  failed: string[] = [];

  constructor(private data: DataDir | null) {
    const was = data?.readJson<{ at: number; games: Record<string, Game[]> }>("sports-today.json");
    if (was && Date.now() - was.at < 6 * 3600_000) for (const [k, v] of Object.entries(was.games ?? {})) this.kept.set(k, v);
  }

  /** Every game of today and tomorrow, read again when older than FRESH_MS. */
  async games(now = Date.now()): Promise<Game[]> {
    if (now - this.lastAt > FRESH_MS) {
      if (!this.reading) this.reading = this.read(now).finally(() => (this.reading = null));
      // the first read waits; later ones answer from what was read while reading again (at most a few seconds)
      if (!this.kept.size) await this.reading;
      else await Promise.race([this.reading, new Promise((r) => setTimeout(r, 4000))]);
    }
    const seen = new Set<string>();
    const all: Game[] = [];
    for (const gs of this.kept.values()) for (const g of gs) if (!seen.has(g.league + g.id)) (seen.add(g.league + g.id), all.push(g));
    return order(all);
  }

  /** A game read already (the scoreboard's), by league and id. */
  find(league: string, id: string): Game | undefined {
    for (const gs of this.kept.values()) for (const g of gs) if (g.id === id && g.league === league) return g;
    return undefined;
  }

  private async read(now: number): Promise<void> {
    const today = espnDay(now);
    const tomorrow = espnDay(now + 86_400_000);
    const jobs: Array<[string, string]> = [];
    for (const [slug] of LEAGUES) jobs.push([slug, today], [slug, tomorrow]);
    for (const m of MORE) jobs.push([m[1], today]);
    const failed: string[] = [];
    await pool(jobs, PARALLEL, async ([slug, day]) => {
      try {
        const gs = await scoreboard(slug, day, FRESH_MS);
        this.kept.set(slug + "|" + day, gs);
      } catch {
        if (!failed.includes(slug)) failed.push(slug);
      }
    });
    // days gone by forgotten
    for (const k of [...this.kept.keys()]) {
      const d = k.split("|")[1];
      if (d !== today && d !== tomorrow) this.kept.delete(k);
    }
    this.failed = failed;
    this.lastAt = Date.now();
    try {
      this.data?.writeJson("sports-today.json", { at: Date.now(), games: Object.fromEntries(this.kept) });
    } catch {
      // the folder not writable: next time
    }
  }

  /** Today's page: every game with the family's channels for it, and Coming up. */
  async today(channels: ChannelLike[], nowNext: NowNext, favourites: string[], now = Date.now()): Promise<TodayResponse> {
    const games = await this.games(now);
    const input: MatchInput = { channels, nowNext, favourites, byKey: keyIndex(channels), at: now, onSky: new Map() };
    // Sky's guide for the British football (one read a day, kept): the games of the next few hours
    await Promise.all(
      games
        .filter((g) => g.sport === "soccer" && g.state !== "post" && g.kickoff - now < 12 * 3600_000)
        .slice(0, 40)
        .map(async (g) => input.onSky!.set(g.id, await ukAll(g).catch(() => []))),
    );
    const todayEnd = new Date(now);
    todayEnd.setHours(23, 59, 59, 999);
    const withChannels: SportsGame[] = games.map((g) => ({ ...g, channels: channels.length ? channelsFor(g, input) : [] }));
    const todays = withChannels.filter((g) => g.kickoff <= todayEnd.getTime() || g.state === "in");
    const comingUp = withChannels
      .filter((g) => g.state === "pre" && g.kickoff > now && g.channels.length > 0)
      .sort((a, b) => a.kickoff - b.kickoff)
      .slice(0, 12);
    return { at: now, games: todays, comingUp, failed: this.failed };
  }

  /** Matching input for one channel's look (the scoreboard over the player). */
  async input(channels: ChannelLike[], nowNext: NowNext, now = Date.now()): Promise<{ games: Game[]; input: MatchInput }> {
    const games = await this.games(now);
    const input: MatchInput = { channels, nowNext, at: now, onSky: new Map() };
    await Promise.all(
      games
        .filter((g) => g.sport === "soccer" && (g.state === "in" || (g.state === "pre" && g.kickoff - now < 3 * 3600_000)))
        .slice(0, 30)
        .map(async (g) => input.onSky!.set(g.id, await ukAll(g).catch(() => []))),
    );
    return { games, input };
  }
}
