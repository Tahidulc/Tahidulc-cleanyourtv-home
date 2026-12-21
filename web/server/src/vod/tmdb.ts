/**
 * TMDB, for posters, backdrops, the title's logo, cast, age rating, trailers and episode names (tvapp engine/Tmdb.java,
 * TmdbLists.java): a title found by its name and year (then its name alone; only an answer of the same name counts),
 * its page with credits, images, videos, recommendations and ratings, a series' seasons, and the trending lists.
 *
 * The key is the family's own, entered in Settings (state.ts): sent to TMDB alone, as api_key (a v3 key) or as a bearer
 * token (a v4 read token), never logged or put in an error. What TMDB says is kept (memory and tmdb-cache.json, mode
 * 600) for a fortnight, that it has nothing for three days, so pages come at once the next time.
 */

import type { VodPerson, VodVideo } from "../../../shared/vod";
import type { DataDir } from "../config";
import * as up from "../upstream";
import { endpoints } from "./endpoints";
import { sameTitle, squash } from "./names";

const KEEP_MS = 14 * 86_400_000;
const NONE_MS = 3 * 86_400_000;
const LIST_MS = 6 * 3_600_000;
const MAX_KEPT = 4000;

export interface Match {
  id: number;
  name: string;
  year: string;
  poster: string;
  backdrop: string;
  plot: string;
  rating: string;
}

export interface Extras {
  id: number;
  imdb: string;
  logo: string;
  poster: string;
  backdrop: string;
  plot: string;
  genre: string;
  cast: VodPerson[];
  years: string;
  age: string;
  rating: string;
  minutes: number;
  videos: VodVideo[];
  trailer: string;
  /** Recommendations by name and year (matched to the playlist by vod.ts). */
  more: Array<{ name: string; year: string }>;
  seasons: number[];
}

export interface ListItem {
  id: number;
  name: string;
  year: string;
  poster: string;
  backdrop: string;
  rating: string;
}

export interface EpisodeWords {
  title: string;
  plot: string;
  still: string;
  aired: string;
  minutes: number;
}

export function image(path: unknown, size: string): string {
  const p = typeof path === "string" ? path : "";
  if (!p || p === "null") return "";
  return endpoints.tmdbImages + size + (p.startsWith("/") ? "" : "/") + p;
}

function score(v: unknown): string {
  const n = Number(v);
  return n > 0 && n <= 10 ? n.toFixed(1) : "";
}

function yearOf(date: unknown): string {
  const d = typeof date === "string" ? date : "";
  return /^\d{4}/.test(d) ? d.slice(0, 4) : "";
}

/** The best of a search's answers: one whose name (or original name) is the title's, the year a year either side. */
export function pick(root: any, tv: boolean, name: string, year: number): Match | null {
  const rs: any[] = Array.isArray(root?.results) ? root.results : [];
  let loose: Match | null = null;
  for (const r of rs) {
    if (!r) continue;
    const title = String(r[tv ? "name" : "title"] ?? "");
    const original = String(r[tv ? "original_name" : "original_title"] ?? "");
    if (!sameTitle(title, name) && !sameTitle(original, name)) continue;
    const y = Number(yearOf(r[tv ? "first_air_date" : "release_date"])) || 0;
    const m: Match = {
      id: Number(r.id) || 0,
      name: title,
      year: y ? String(y) : "",
      poster: image(r.poster_path, "w342"),
      backdrop: image(r.backdrop_path, "w1280"),
      plot: String(r.overview ?? ""),
      rating: score(r.vote_average),
    };
    if (m.id <= 0) continue;
    if (!year || !y || Math.abs(y - year) <= 1) return m;
    if (tv && !loose) loose = m;
  }
  return loose;
}

/** Its trailers and extras on YouTube, the official trailer first. */
export function videosOf(v: any): VodVideo[] {
  const rs: any[] = Array.isArray(v?.results) ? v.results : [];
  const rank = (t: string) => ["Trailer", "Teaser", "Clip", "Featurette", "Behind the Scenes"].indexOf(t);
  return rs
    .filter((r) => r && r.site === "YouTube" && /^[A-Za-z0-9_-]{11}$/.test(String(r.key ?? "")))
    .map((r, i) => ({ r, i }))
    .sort((a, b) => {
      const ra = rank(a.r.type);
      const rb = rank(b.r.type);
      return (ra < 0 ? 9 : ra) - (rb < 0 ? 9 : rb) || Number(!!b.r.official) - Number(!!a.r.official) || a.i - b.i;
    })
    .map(({ r }) => ({ key: String(r.key), name: String(r.name ?? ""), type: String(r.type ?? "") }))
    .slice(0, 12);
}

/** A title's extras from its TMDB page (append_to_response=credits,images,videos,recommendations,…). */
export function extrasOf(j: any, tv: boolean, family = "en"): Extras {
  const logos: any[] = Array.isArray(j?.images?.logos) ? j.images.logos : [];
  let logo = "";
  for (const lang of [family, "en", null, "*"]) {
    const l = logos.find((o) => o && String(o.file_path ?? "").toLowerCase().endsWith(".png") && (lang === "*" || (o.iso_639_1 ?? null) === lang));
    if (l) {
      logo = image(l.file_path, "w500");
      break;
    }
  }
  const people: any[] = Array.isArray(j?.credits?.cast) ? j.credits.cast : [];
  const cast = people
    .filter((o) => o && o.name)
    .slice(0, 12)
    .map((o) => ({ name: String(o.name), part: o.character && o.character !== "null" ? String(o.character) : "", photo: image(o.profile_path, "w185") }));
  const first = yearOf(j?.[tv ? "first_air_date" : "release_date"]);
  const last = tv ? yearOf(j?.last_air_date) : "";
  const years = !first ? "" : !last || last === first ? first : `${first}–${last}`;
  let age = "";
  for (const country of ["GB", "US"]) {
    if (age) break;
    if (tv) {
      const rs: any[] = j?.content_ratings?.results ?? [];
      age = String(rs.find((o) => o?.iso_3166_1 === country)?.rating ?? "").trim();
    } else {
      const rs: any[] = j?.release_dates?.results ?? [];
      const ds: any[] = rs.find((o) => o?.iso_3166_1 === country)?.release_dates ?? [];
      age = String(ds.find((d) => d?.certification)?.certification ?? "").trim();
    }
  }
  const videos = videosOf(j?.videos);
  const recs: any[] = Array.isArray(j?.recommendations?.results) ? j.recommendations.results : [];
  const run = tv ? (Array.isArray(j?.episode_run_time) ? Number(j.episode_run_time[0]) || 0 : 0) : Number(j?.runtime) || 0;
  return {
    id: Number(j?.id) || 0,
    imdb: String((tv ? j?.external_ids?.imdb_id : j?.imdb_id) ?? "") || "",
    logo,
    poster: image(j?.poster_path, "w500"),
    backdrop: image(j?.backdrop_path, "w1280"),
    plot: String(j?.overview ?? ""),
    genre: (Array.isArray(j?.genres) ? j.genres : []).map((g: any) => g?.name).filter(Boolean).join(", "),
    cast,
    years,
    age,
    rating: score(j?.vote_average),
    minutes: run,
    videos,
    trailer: videos.find((v) => v.type === "Trailer")?.key ?? videos[0]?.key ?? "",
    more: recs.slice(0, 30).map((r) => ({ name: String(r[tv ? "name" : "title"] ?? ""), year: yearOf(r[tv ? "first_air_date" : "release_date"]) })),
    seasons: (Array.isArray(j?.seasons) ? j.seasons : []).map((x: any) => Number(x?.season_number)).filter((x: number) => x > 0),
  };
}

export function listOf(j: any, tv: boolean): ListItem[] {
  const rs: any[] = Array.isArray(j?.results) ? j.results : [];
  return rs
    .filter((r) => r && r.id)
    .map((r) => ({
      id: Number(r.id),
      name: String(r[tv ? "name" : "title"] ?? ""),
      year: yearOf(r[tv ? "first_air_date" : "release_date"]),
      poster: image(r.poster_path, "w342"),
      backdrop: image(r.backdrop_path, "w1280"),
      rating: score(r.vote_average),
    }));
}

export function seasonOf(j: any): Record<number, EpisodeWords> {
  const out: Record<number, EpisodeWords> = {};
  for (const e of Array.isArray(j?.episodes) ? j.episodes : []) {
    if (!e) continue;
    out[Number(e.episode_number)] = {
      title: String(e.name ?? ""),
      plot: String(e.overview ?? ""),
      still: image(e.still_path, "w300"),
      aired: String(e.air_date ?? ""),
      minutes: Number(e.runtime) || 0,
    };
  }
  return out;
}

interface Kept {
  at: number;
  v: unknown;
}

export class Tmdb {
  private kept = new Map<string, Kept>();
  private loaded = false;
  private dirty: NodeJS.Timeout | null = null;
  private inflight = new Map<string, Promise<unknown>>();

  constructor(private data: DataDir, private key: () => string) {}

  ready(): boolean {
    return !!this.key();
  }

  /** Forget what was kept (a new key). */
  forget(): void {
    this.kept.clear();
    this.data.remove("tmdb-cache.json");
  }

  private load(): void {
    if (this.loaded) return;
    this.loaded = true;
    const f = this.data.readJson<Record<string, Kept>>("tmdb-cache.json");
    if (f) for (const [k, v] of Object.entries(f)) if (v && typeof v.at === "number") this.kept.set(k, v);
  }

  private keep(name: string, v: unknown): void {
    this.kept.set(name, { at: Date.now(), v });
    if (this.kept.size > MAX_KEPT) {
      const oldest = [...this.kept.entries()].sort((a, b) => a[1].at - b[1].at).slice(0, this.kept.size - MAX_KEPT);
      for (const [k] of oldest) this.kept.delete(k);
    }
    if (!this.dirty) {
      this.dirty = setTimeout(() => {
        this.dirty = null;
        // Lists change daily: only titles' answers go to the disk.
        const out: Record<string, Kept> = {};
        for (const [k, v] of this.kept) if (!k.startsWith("l|")) out[k] = v;
        this.data.writeJson("tmdb-cache.json", out);
      }, 2000);
      this.dirty.unref();
    }
  }

  private fresh<T>(name: string, ms: number): T | undefined {
    this.load();
    const k = this.kept.get(name);
    if (!k) return undefined;
    const age = Date.now() - k.at;
    const limit = k.v === null ? Math.min(NONE_MS, ms) : ms;
    return age >= 0 && age < limit ? (k.v as T) : undefined;
  }

  /** One TMDB answer; an error never carries the address (the key may be in it). */
  async get(path: string): Promise<any> {
    const key = this.key();
    if (!key) throw new Error("No TMDB key");
    const bearer = key.length > 60 && key.includes(".");
    const url = endpoints.tmdb + path + (bearer ? "" : (path.includes("?") ? "&" : "?") + "api_key=" + encodeURIComponent(key));
    let r: Response;
    try {
      r = await up.get(url, { timeoutMs: 12_000, headers: { Accept: "application/json", ...(bearer ? { Authorization: "Bearer " + key } : {}) } });
    } catch {
      throw new Error("TMDB couldn't be reached");
    }
    if (r.status === 401) throw new Error("TMDB didn't accept the key (Settings › Movies and TV Shows)");
    if (!r.ok) throw new Error(`TMDB said no (${r.status})`);
    try {
      return await r.json();
    } catch {
      throw new Error("TMDB's answer couldn't be read");
    }
  }

  private once<T>(name: string, fn: () => Promise<T>): Promise<T> {
    const had = this.inflight.get(name) as Promise<T> | undefined;
    if (had) return had;
    const p = fn().finally(() => this.inflight.delete(name));
    this.inflight.set(name, p);
    return p;
  }

  /** What TMDB says of a title (null: it has none such), kept; undefined when it couldn't be asked. */
  async find(tv: boolean, name: string, year: string): Promise<Match | null | undefined> {
    const cacheName = `t|${tv ? "tv" : "movie"}|${squash(name)}|${year}`;
    const had = this.fresh<Match | null>(cacheName, KEEP_MS);
    if (had !== undefined) return had;
    if (!this.ready()) return undefined;
    return this.once(cacheName, async () => {
      const y = Number(year) || 0;
      const path = `search/${tv ? "tv" : "movie"}?query=${encodeURIComponent(name)}&include_adult=false`;
      try {
        let m = y ? pick(await this.get(path + (tv ? "&first_air_date_year=" : "&year=") + y), tv, name, y) : null;
        if (!m) m = pick(await this.get(path), tv, name, y);
        this.keep(cacheName, m);
        return m;
      } catch {
        return undefined;
      }
    });
  }

  /** A title's page (credits, images, videos, recommendations, ratings), by its TMDB id. */
  async extras(tv: boolean, id: number, family = "en"): Promise<Extras | undefined> {
    const cacheName = `x|${tv ? "tv" : "movie"}|${id}|${family}`;
    const had = this.fresh<Extras>(cacheName, KEEP_MS);
    if (had) return had;
    if (!this.ready() || id <= 0) return undefined;
    return this.once(cacheName, async () => {
      const langs = family === "en" ? "en,null" : `${family},en,null`;
      const j = await this.get(
        `${tv ? "tv" : "movie"}/${id}?append_to_response=credits,images,videos,recommendations,${tv ? "content_ratings,external_ids" : "release_dates"}` +
          `&include_image_language=${langs}&include_video_language=${langs}`,
      ).catch(() => null);
      if (!j) return undefined;
      const x = extrasOf(j, tv, family);
      this.keep(cacheName, x);
      return x;
    });
  }

  /** A series' season's episodes' names, stories and stills. */
  async season(id: number, number: number): Promise<Record<number, EpisodeWords> | undefined> {
    const cacheName = `s|${id}|${number}`;
    const had = this.fresh<Record<number, EpisodeWords>>(cacheName, KEEP_MS);
    if (had) return had;
    if (!this.ready()) return undefined;
    return this.once(cacheName, async () => {
      const j = await this.get(`tv/${id}/season/${number}`).catch(() => null);
      if (!j) return undefined;
      const out = seasonOf(j);
      this.keep(cacheName, out);
      return out;
    });
  }

  /** A list (trending/movie/week, trending/tv/day …), kept six hours. */
  async list(path: string, tv: boolean): Promise<ListItem[]> {
    const cacheName = "l|" + path;
    const had = this.fresh<ListItem[]>(cacheName, LIST_MS);
    if (had) return had;
    if (!this.ready()) return [];
    return this.once(cacheName, async () => {
      const pages = await Promise.all([1, 2].map((p) => this.get(`${path}${path.includes("?") ? "&" : "?"}page=${p}`).catch(() => null)));
      const out = pages.flatMap((j) => (j ? listOf(j, tv) : []));
      if (out.length) this.keep(cacheName, out);
      return out;
    });
  }

  /** Settings' check of the key. */
  async check(): Promise<void> {
    await this.get("configuration");
  }
}
