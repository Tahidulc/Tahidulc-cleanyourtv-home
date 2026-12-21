/**
 * Movies and TV shows from the family's own playlist, and from nowhere else (tvapp engine/Catalog.java): an Xtream Codes
 * account's film and series catalogues (get_vod_categories, get_series_categories, get_vod_streams, get_series, all
 * four asked at once), or an M3U playlist's film and episode entries (grouped by their group-title, each episode under
 * its series by its S01E02). A title's page (get_vod_info, get_series_info: the story, people, seasons and episodes) is
 * asked for when it opens. Where a film or an episode plays is made from the login only at play time (play()).
 *
 * The pure parts are exported for the tests; fetching and caching are in vod.ts.
 */

import crypto from "node:crypto";
import type { VodCard, VodDetails, VodEpisode, VodSeason } from "../../../shared/vod";
import type { VodEntry } from "../sources/m3u";
import * as xtream from "../sources/xtream";
import * as n from "./names";

export interface Title {
  key: string;
  series: boolean;
  /** The provider's id (Xtream), or "" (M3U, which plays from url). */
  id: string;
  name: string;
  year: string;
  catId: string;
  category: string;
  poster: string;
  backdrop: string;
  rating: string;
  plot: string;
  added: number;
  ext: string;
  url: string;
  ua: string;
  ref: string;
  picture: number;
  hdr: string;
  sound: string;
  /** compKey(name): how copies and TMDB's lists are matched. */
  comp: string;
  torbox?: boolean;
  /** An M3U series' episodes (an Xtream series' come with its page). */
  episodes?: Episode[];
}

export interface Episode {
  id: string;
  season: number;
  number: number;
  title: string;
  plot: string;
  still: string;
  minutes: number;
  aired: string;
  ext: string;
  url: string;
  ua: string;
  ref: string;
  torbox?: boolean;
  /** What the provider's page says of its stream. */
  stream?: StreamInfo;
}

export interface StreamInfo {
  picture: number;
  hdr: string;
  sound: string;
  size: number;
}

export interface Details extends Omit<VodDetails, "seasons"> {
  episodes: Episode[];
  seasonNames: Record<number, string>;
  stream?: StreamInfo;
}

export interface Category {
  id: string;
  name: string;
  titles: Title[];
}

/** One title as the catalogue's cache file keeps it (and as read from the provider). */
export interface Row {
  series: boolean;
  id: string;
  name: string;
  cat: string;
  poster: string;
  backdrop: string;
  rating: string;
  plot: string;
  added: number;
  ext: string;
  year: string;
  url?: string;
  ua?: string;
  ref?: string;
  episodes?: Episode[];
}

export interface Rows {
  films: Row[];
  series: Row[];
  filmCats: Array<[string, string]>;
  seriesCats: Array<[string, string]>;
}

const s = (v: unknown) => (v === undefined || v === null ? "" : String(v));

function first(...v: unknown[]): string {
  for (const x of v) {
    const t = s(x).trim();
    if (t && t !== "null") return t;
  }
  return "";
}

/** get_vod_categories or get_series_categories: id → name, in the provider's order. */
export function categoriesOf(json: unknown): Array<[string, string]> {
  if (!Array.isArray(json)) return [];
  return json.filter((o) => o && typeof o === "object" && s(o.category_id)).map((o) => [s(o.category_id), s(o.category_name)]);
}

/** get_vod_streams or get_series as rows (an entry with no id or name left out). */
export function rowsOf(json: unknown, series: boolean): Row[] {
  if (!Array.isArray(json)) return [];
  const out: Row[] = [];
  for (const o of json as Record<string, unknown>[]) {
    if (!o || typeof o !== "object") continue;
    const id = s(series ? o.series_id : o.stream_id);
    const name = s(o.name);
    if (!id || !name) continue;
    const bd = Array.isArray(o.backdrop_path) ? s(o.backdrop_path.find((b) => s(b))) : s(o.backdrop_path);
    const added = Number(first(o.last_modified, o.added)) || 0;
    out.push({
      series,
      id,
      name,
      cat: s(o.category_id),
      poster: first(o.stream_icon, o.cover),
      backdrop: bd.startsWith("[") ? "" : bd,
      rating: n.rating(o.rating),
      plot: series ? s(o.plot).slice(0, 420) : "",
      added: added > 0 ? added * 1000 : 0,
      ext: s(o.container_extension),
      year: n.year(first(o.year, o.releaseDate, o.release_date)) || n.year(name),
    });
  }
  return out;
}

const hash = (t: string) => crypto.createHash("sha1").update(t).digest("hex").slice(0, 12);

/** An M3U playlist's films and episodes as rows: films by their address, episodes gathered under their series. */
export function m3uRows(vod: VodEntry[]): Rows {
  const films: Row[] = [];
  const shows = new Map<string, Row>();
  const filmCats = new Map<string, string>();
  const seriesCats = new Map<string, string>();
  for (const e of vod) {
    const ep = /\/series\//i.test(e.url) || (e.type ?? "").toLowerCase() === "series" || n.m3uEpisode(e.name) ? n.m3uEpisode(e.name) : null;
    const group = e.group || "Films";
    if (ep) {
      const cat = "g:" + hash(group);
      seriesCats.set(cat, e.group || "Series");
      const k = cat + "|" + n.compKey(ep.show);
      let row = shows.get(k);
      if (!row) {
        row = { series: true, id: "", name: ep.show, cat, poster: e.poster, backdrop: "", rating: "", plot: "", added: 0, ext: "", year: n.year(e.name), episodes: [] };
        shows.set(k, row);
      }
      if (!row.poster) row.poster = e.poster;
      row.episodes!.push({
        id: hash(e.url),
        season: ep.season,
        number: ep.number,
        title: n.episodeTitle(ep.title, ep.show),
        plot: "",
        still: "",
        minutes: 0,
        aired: "",
        ext: n.kindOf(e.url).toLowerCase(),
        url: e.url,
        ua: e.userAgent,
        ref: e.referrer,
      });
    } else {
      const cat = "g:" + hash(group);
      filmCats.set(cat, e.group || "Films");
      films.push({
        series: false,
        id: hash(e.url),
        name: e.name,
        cat,
        poster: e.poster,
        backdrop: "",
        rating: "",
        plot: "",
        added: 0,
        ext: n.kindOf(e.url).toLowerCase(),
        year: n.year(e.name),
        url: e.url,
        ua: e.userAgent,
        ref: e.referrer,
      });
    }
  }
  const series = [...shows.values()];
  for (const r of series) {
    r.id = hash(r.cat + "|" + n.compKey(r.name));
    r.episodes!.sort((a, b) => a.season - b.season || a.number - b.number);
  }
  return { films, series, filmCats: [...filmCats], seriesCats: [...seriesCats] };
}

export function titleOf(r: Row, catName: string): Title {
  const words = r.name + " " + catName;
  const picture = Math.max(n.pictureOf(r.name), n.pictureOf(catName) === n.PICTURE_4K ? n.PICTURE_4K : 0);
  const name = n.displayName(r.name);
  return {
    key: (r.series ? "s:" : "m:") + r.id,
    series: r.series,
    id: r.id,
    name,
    year: r.year || n.year(r.name),
    catId: r.cat,
    category: catName,
    poster: r.poster.trim(),
    backdrop: r.backdrop.trim(),
    rating: r.rating,
    plot: r.plot,
    added: r.added,
    ext: r.ext,
    url: r.url ?? "",
    ua: r.ua ?? "",
    ref: r.ref ?? "",
    picture,
    hdr: n.hdr(words),
    sound: n.audio(words),
    comp: n.compKey(name),
    episodes: r.episodes,
  };
}

/** The catalogue as the screens read it: every title by key, each kind's categories in the provider's order. */
export class Catalog {
  readonly films: Title[] = [];
  readonly series: Title[] = [];
  readonly byKey = new Map<string, Title>();
  readonly filmCats: Category[] = [];
  readonly seriesCats: Category[] = [];
  /** "m|comp" or "s|comp" → the titles of that name (copies, TMDB matches). */
  readonly byComp = new Map<string, Title[]>();

  constructor(readonly rows: Rows) {
    for (const [series, list, cats, out, target] of [
      [false, rows.films, rows.filmCats, this.films, this.filmCats],
      [true, rows.series, rows.seriesCats, this.series, this.seriesCats],
    ] as const) {
      const names = new Map(cats);
      const byCat = new Map<string, Category>();
      for (const [id, name] of cats) {
        if (!byCat.has(id)) {
          const c: Category = { id, name, titles: [] };
          byCat.set(id, c);
          target.push(c);
        }
      }
      for (const r of list) {
        if (r.series !== series) continue;
        const t = titleOf(r, names.get(r.cat) ?? "");
        if (this.byKey.has(t.key)) continue;
        out.push(t);
        this.byKey.set(t.key, t);
        let c = byCat.get(r.cat);
        if (!c) {
          c = { id: r.cat, name: names.get(r.cat) || "Other", titles: [] };
          byCat.set(r.cat, c);
          target.push(c);
        }
        c.titles.push(t);
        const ck = (series ? "s|" : "m|") + t.comp;
        const l = this.byComp.get(ck);
        if (l) l.push(t);
        else this.byComp.set(ck, [t]);
      }
      // Categories with nothing in them are left out.
      const keep = target.filter((c) => c.titles.length > 0);
      target.length = 0;
      target.push(...keep);
    }
  }

  /** The same title elsewhere in the playlist (another category, another picture), itself not among them. */
  copies(t: Title): Title[] {
    const all = this.byComp.get((t.series ? "s|" : "m|") + t.comp) ?? [];
    return all.filter((c) => c !== t && (!t.year || !c.year || Math.abs(+t.year - +c.year) <= 1));
  }

  /** A title by name and year (TMDB's lists matched to what the playlist has). */
  find(series: boolean, name: string, year: string): Title | null {
    const all = this.byComp.get((series ? "s|" : "m|") + n.compKey(name)) ?? [];
    const y = Number(year) || 0;
    let loose: Title | null = null;
    for (const t of all) {
      const ty = Number(t.year) || 0;
      if (!y || !ty || Math.abs(y - ty) <= 1) return t;
      if (series && !loose) loose = t;
    }
    return loose;
  }

  search(q: string, max = 60): Title[] {
    const want = n.searchable(q);
    if (want.length < 2) return [];
    const words = want.split(" ");
    const scored: Array<{ t: Title; s: number }> = [];
    for (const t of [...this.films, ...this.series]) {
      const name = n.searchable(t.name);
      if (!words.every((w) => name.includes(w))) continue;
      const padded = ` ${name} `;
      const score = name === want ? 0 : name.startsWith(want + " ") ? 1 : padded.includes(` ${want} `) ? 2 : name.startsWith(want) ? 3 : padded.includes(" " + want) ? 4 : 5;
      scored.push({ t, s: score });
    }
    scored.sort((a, b) => a.s - b.s || a.t.name.length - b.t.name.length);
    // One card a name and kind (the best picture's).
    const seen = new Set<string>();
    const out: Title[] = [];
    for (const { t } of scored) {
      const k = (t.series ? "s|" : "m|") + t.comp + "|" + t.year;
      if (seen.has(k)) continue;
      seen.add(k);
      out.push(t);
      if (out.length >= max) break;
    }
    return out;
  }
}

export function card(t: Title): VodCard {
  return {
    key: t.key,
    series: t.series,
    name: t.name,
    year: t.year,
    poster: t.poster,
    backdrop: t.backdrop,
    rating: t.rating,
    category: t.category,
    added: t.added,
    picture: n.pictureName(t.picture),
    torbox: !!t.torbox,
  };
}

/** A list sorted as the pills' sort says (a copy; "playlist" keeps the provider's order). */
export function sorted(list: Title[], sort: string): Title[] {
  const out = [...list];
  if (sort === "name") out.sort((a, b) => a.name.localeCompare(b.name, undefined, { sensitivity: "base", numeric: true }));
  else if (sort === "newest") out.sort((a, b) => b.added - a.added || (Number(b.year) || 0) - (Number(a.year) || 0));
  else if (sort === "rating") out.sort((a, b) => (Number(b.rating) || 0) - (Number(a.rating) || 0));
  return out;
}

// ---- a title's page --------------------------------------------------------------------------------------------------

/** What a provider's page says of a stream: its picture (by its height), HDR and sound, and size from bitrate × length. */
export function streamInfo(i: Record<string, any>): StreamInfo | undefined {
  const v = i?.video;
  const a = i?.audio;
  if (!v && !a) return undefined;
  const h = Number(v?.height) || 0;
  const picture = h >= 1600 ? n.PICTURE_4K : h >= 1000 ? n.PICTURE_1080 : h >= 700 ? n.PICTURE_720 : h > 0 ? n.PICTURE_SD : 0;
  const transfer = s(v?.color_transfer).toLowerCase();
  const hdr = transfer.includes("smpte2084") ? "HDR10" : transfer.includes("arib") ? "HLG" : "";
  const ch = Number(a?.channels) || 0;
  const codec = s(a?.codec_name).toLowerCase();
  const kind = codec === "eac3" ? "Dolby Digital+" : codec === "ac3" ? "Dolby Digital" : codec.startsWith("dts") ? "DTS" : codec === "truehd" ? "TrueHD" : codec === "aac" ? "AAC" : "";
  const layout = ch >= 8 ? "7.1" : ch >= 6 ? "5.1" : ch === 2 ? "Stereo" : "";
  const sound = kind && layout ? `${kind} ${layout}` : kind || layout;
  const secs = Number(i.duration_secs) || 0;
  const kbps = Number(i.bitrate) || 0;
  return { picture, hdr, sound, size: secs > 0 && kbps > 0 ? Math.round((secs * kbps * 1000) / 8) : 0 };
}

function backdropOf(i: Record<string, any>): string {
  const b = i?.backdrop_path;
  if (Array.isArray(b)) return s(b.find((x) => s(x)));
  const t = s(b);
  return t.startsWith("[") ? "" : t;
}

function ids(i: Record<string, any>): { tmdb: number; imdb: string } {
  const imdb = first(i.imdb_id, i.imdb);
  return { tmdb: Number(first(i.tmdb_id, i.tmdb)) || 0, imdb: /^(tt)?\d{5,10}$/.test(imdb) ? imdb : "" };
}

function youtubeId(v: string): string {
  const t = (v ?? "").trim();
  if (/^[A-Za-z0-9_-]{11}$/.test(t)) return t;
  const m = /(?:v=|youtu\.be\/|embed\/)([A-Za-z0-9_-]{11})/.exec(t);
  return m ? m[1] : "";
}

/** get_vod_info's answer. */
export function filmInfo(json: unknown, t: Title | null): Details {
  const i = ((json as any)?.info ?? {}) as Record<string, any>;
  const secs = Number(i.duration_secs) || 0;
  let mins = secs > 0 ? Math.round(secs / 60) : n.minutes(i.duration);
  if (!mins) mins = Number(i.episode_run_time) || 0;
  return {
    plot: first(i.plot, i.description),
    genre: first(i.genre),
    cast: first(i.cast, i.actors),
    director: first(i.director),
    released: first(i.releasedate, i.release_date, t?.year),
    backdrop: backdropOf(i) || t?.backdrop || "",
    poster: first(i.movie_image, i.cover_big, t?.poster),
    trailer: youtubeId(s(i.youtube_trailer)),
    rating: n.rating(first(i.rating, t?.rating)),
    age: first(i.mpaa_rating, i.age),
    minutes: mins,
    ...ids(i),
    episodes: [],
    seasonNames: {},
    stream: streamInfo(i),
  };
}

/** get_series_info's answer: its seasons and episodes, in order. */
export function seriesInfo(json: unknown, t: Title | null): Details {
  const root = (json ?? {}) as Record<string, any>;
  const i = (root.info ?? {}) as Record<string, any>;
  const seasonNames: Record<number, string> = {};
  if (Array.isArray(root.seasons)) for (const se of root.seasons) if (se) seasonNames[Number(se.season_number)] = s(se.name);
  const groups: Array<[string, any[]]> = [];
  if (root.episodes && typeof root.episodes === "object" && !Array.isArray(root.episodes)) {
    for (const [k, v] of Object.entries(root.episodes)) if (Array.isArray(v)) groups.push([k, v]);
  } else if (Array.isArray(root.episodes)) root.episodes.forEach((v: unknown, k: number) => Array.isArray(v) && groups.push([String(k + 1), v]));
  const show = t ? t.name : s(i.name);
  const eps: Episode[] = [];
  for (const [k, list] of groups) {
    list.forEach((e: any, idx: number) => {
      if (!e || !s(e.id)) return;
      const ei = (e.info ?? {}) as Record<string, any>;
      const secs = Number(ei.duration_secs) || 0;
      eps.push({
        id: s(e.id),
        season: e.season !== undefined ? Number(e.season) || Number(k) || 0 : Number(k) || 0,
        number: Number(e.episode_num) || idx + 1,
        title: n.episodeTitle(s(e.title), show),
        plot: first(ei.plot),
        still: first(ei.movie_image, ei.cover_big),
        minutes: secs > 0 ? Math.round(secs / 60) : n.minutes(ei.duration),
        aired: first(ei.releasedate, ei.release_date, ei.air_date).slice(0, 10),
        ext: s(e.container_extension),
        url: "",
        ua: "",
        ref: "",
        stream: streamInfo(ei),
      });
    });
  }
  eps.sort((a, b) => a.season - b.season || a.number - b.number);
  return {
    plot: first(i.plot, t?.plot),
    genre: first(i.genre),
    cast: first(i.cast),
    director: first(i.director),
    released: first(i.releaseDate, i.release_date, t?.year),
    backdrop: backdropOf(i) || t?.backdrop || "",
    poster: first(i.cover, t?.poster),
    trailer: youtubeId(s(i.youtube_trailer)),
    rating: n.rating(first(i.rating, t?.rating)),
    age: "",
    minutes: Number(i.episode_run_time) || 0,
    ...ids(i),
    episodes: eps,
    seasonNames,
  };
}

/** A page from the title alone (an M3U's: its episodes from the playlist). */
export function plainDetails(t: Title): Details {
  return {
    plot: t.plot,
    genre: "",
    cast: "",
    director: "",
    released: t.year,
    backdrop: t.backdrop,
    poster: t.poster,
    trailer: "",
    rating: t.rating,
    age: "",
    minutes: 0,
    tmdb: 0,
    imdb: "",
    episodes: t.episodes ? [...t.episodes] : [],
    seasonNames: {},
  };
}

/** Episodes into their seasons ("Series N" where the provider names none, or just "Season N"). */
export function seasons(eps: Episode[], names: Record<number, string>, progress: (e: Episode) => number | undefined): VodSeason[] {
  const by = new Map<number, VodEpisode[]>();
  for (const e of eps) {
    const l = by.get(e.season) ?? [];
    l.push({
      id: e.id,
      season: e.season,
      number: e.number,
      title: e.title,
      plot: e.plot,
      still: e.still,
      minutes: e.minutes,
      aired: e.aired,
      torbox: !!e.torbox,
      progress: progress(e),
    });
    by.set(e.season, l);
  }
  return [...by.entries()].map(([num, episodes]) => {
    const nm = names[num];
    return { number: num, name: !nm || /^season\s*\d+$/i.test(nm) ? `Season ${num}` : nm, episodes };
  });
}

/** Where a film or episode plays: the playlist's own address (M3U), or one made from the Xtream login now. */
export function address(login: xtream.Login | null, t: Title, e: Episode | null): { url: string; ua: string; ref: string } | null {
  if (e) {
    if (e.url) return { url: e.url, ua: e.ua, ref: e.ref };
    if (!login) return null;
    return { url: xtream.episode(login.base, login.user, login.pass, e.id, e.ext), ua: "", ref: "" };
  }
  if (t.url) return { url: t.url, ua: t.ua, ref: t.ref };
  if (!login || !t.id) return null;
  return { url: xtream.movie(login.base, login.user, login.pass, t.id, t.ext), ua: "", ref: "" };
}
