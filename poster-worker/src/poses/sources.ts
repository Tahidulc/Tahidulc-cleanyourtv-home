/**
 * Real photos of one athlete from ESPN: his ESPN headshot, plus photos from the news ESPN tagged with him, his team's
 * news and the league's news, kept only when the caption names him first (as his club's player in team sports), the
 * photo is from this season, and it is an ESPN-hosted editorial image (never a stock preview, never watermarked).
 */
import type { EspnClient, Json } from "../sources/espn.js";
import type { Logger, ResolvedAthlete, SportType } from "../types.js";
import { judgeNewsPhoto, checkPhotoUrl, seasonPhotoSince, type CaptionPeople, type ImageCaption } from "./captions.js";
import type { PhotoSource } from "./types.js";

export interface PhotoCandidate {
  url: string;
  source: PhotoSource;
  date?: string;
  credit?: string;
  caption?: string;
}

export interface AthletePhotoQuery {
  athlete: ResolvedAthlete;
  sport: SportType;
  sportPath: string;
  league: string;
  season: string;
  /** His club's names in team sports (empty for F1 drivers, fighters and tennis players). */
  clubs: string[];
  /** Everybody else known in the event, to skip group photos. */
  others: string[];
}

function images(article: Json): ImageCaption[] {
  const out: ImageCaption[] = [];
  for (const im of Array.isArray(article?.images) ? article.images : []) {
    if (!im || typeof im.url !== "string") continue;
    if (typeof im.type === "string" && im.type.toLowerCase() === "media") continue; // video thumbnails
    out.push({
      url: im.url,
      ...(typeof im.alt === "string" ? { alt: im.alt } : {}),
      ...(typeof im.caption === "string" ? { caption: im.caption } : {}),
      ...(typeof im.name === "string" ? { name: im.name } : {}),
      ...(typeof im.credit === "string" ? { credit: im.credit } : {}),
    });
  }
  return out;
}

const teamOf = (t: Json): Json => t?.team ?? t;

function teamNames(t: Json): string[] {
  const out = new Set<string>();
  for (const v of [t?.displayName, t?.shortDisplayName, t?.name, t?.location]) {
    if (typeof v === "string" && v.trim().length >= 3) out.add(v.trim());
  }
  return [...out];
}

/**
 * The names captions use for one club (display name, short name, nickname, city), from ESPN's team list of the
 * league, keeping only names no other team of that league uses (a city shared by two teams is left out).
 */
export function clubAliases(teams: Json[], teamId: string): string[] {
  const count = new Map<string, number>();
  for (const t of teams) for (const n of teamNames(teamOf(t))) count.set(n.toLowerCase(), (count.get(n.toLowerCase()) ?? 0) + 1);
  const own = teams.map(teamOf).find((t) => String(t?.id ?? "") === teamId);
  return own ? teamNames(own).filter((n) => count.get(n.toLowerCase()) === 1) : [];
}

export class PhotoCollector {
  private readonly teamNews = new Map<string, Promise<Json[]>>();

  constructor(
    private readonly espn: EspnClient,
    private readonly now: Date,
    private readonly log: Logger,
    private readonly maxNewsPhotos = 6,
  ) {}

  private readonly leagueTeams = new Map<string, Promise<Json[]>>();

  private teams(sportPath: string, league: string): Promise<Json[]> {
    const key = `${sportPath}/${league}`;
    let p = this.leagueTeams.get(key);
    if (!p) {
      p = this.espn
        .teams(sportPath, league)
        .then((j: Json) => (Array.isArray(j?.sports?.[0]?.leagues?.[0]?.teams) ? j.sports[0].leagues[0].teams : []))
        .catch((e: Error) => {
          this.log.debug?.(`teams for ${key}: ${e.message}`);
          return [];
        });
      this.leagueTeams.set(key, p);
    }
    return p;
  }

  private news(sportPath: string, league: string, teamId: string): Promise<Json[]> {
    const key = `${sportPath}/${league}/${teamId}`;
    let p = this.teamNews.get(key);
    if (!p) {
      p = this.espn
        .news(sportPath, league, teamId || undefined)
        .then((j: Json) => (Array.isArray(j?.articles) ? j.articles : []))
        .catch((e: Error) => {
          this.log.warn(`news for ${key}: ${e.message}`);
          return [];
        });
      this.teamNews.set(key, p);
    }
    return p;
  }

  async candidates(q: AthletePhotoQuery): Promise<PhotoCandidate[]> {
    const out: PhotoCandidate[] = [];
    const head = q.athlete.photoUrl;
    if (head) {
      const v = checkPhotoUrl(head);
      if (v.ok && v.kind === "headshot") out.push({ url: head, source: "headshot" });
    }
    const espnId = q.athlete.id.replace(/^espn:/, "");
    const articles: Json[] = [];
    try {
      const overview = await this.espn.athleteOverview(q.sportPath, q.league, espnId);
      if (Array.isArray(overview?.news)) articles.push(...overview.news);
    } catch (e) {
      this.log.debug?.(`athlete news ${q.athlete.id}: ${(e as Error).message}`);
    }
    if (q.athlete.teamId) articles.push(...(await this.news(q.sportPath, q.league, q.athlete.teamId)));
    articles.push(...(await this.news(q.sportPath, q.league, "")));
    const clubs = q.clubs.length ? [...new Set([...q.clubs, ...clubAliases(await this.teams(q.sportPath, q.league), q.athlete.teamId)])] : [];
    const people: CaptionPeople = {
      names: [...new Set([q.athlete.fullName, q.athlete.shortName].filter((n) => n && n.includes(" ")))],
      clubs,
      others: q.others,
    };
    const since = seasonPhotoSince(q.sport, q.season, this.now);
    const seen = new Set<string>(out.map((c) => c.url));
    const news: PhotoCandidate[] = [];
    for (const article of articles) {
      for (const img of images(article)) {
        if (seen.has(img.url)) continue;
        seen.add(img.url);
        const verdict = judgeNewsPhoto(img, people, since);
        if (!verdict.ok) continue;
        news.push({ url: img.url, source: "news", date: verdict.date, caption: verdict.text, ...(img.credit ? { credit: img.credit } : {}) });
      }
    }
    news.sort((a, b) => (a.date === b.date ? (a.url < b.url ? -1 : 1) : (a.date ?? "") < (b.date ?? "") ? 1 : -1));
    return [...out, ...news.slice(0, this.maxNewsPhotos)];
  }
}
