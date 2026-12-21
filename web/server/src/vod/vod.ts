/**
 * Movies and TV Shows held by the server, one per Library (the signed-in source): the catalogue (read from the provider
 * at most twice a day, kept in vod-catalog.json so the shelves come at once next time), titles' pages (kept an hour),
 * TMDB's extras, TorBox's copies and own titles, OpenSubtitles, and the family's resume points and My List (state.ts).
 * routes.ts answers /api/vod/* from here.
 */

import crypto from "node:crypto";
import type { VodCard, VodExtras, VodPlay, VodResume, VodRow, VodSource, VodTitle } from "../../../shared/vod";
import type { DataDir } from "../config";
import type { Library } from "../library";
import { live } from "../live/context";
import { redact } from "../redact";
import { parseM3u } from "../sources/m3u";
import * as xtream from "../sources/xtream";
import * as up from "../upstream";
import { address, card, Catalog, categoriesOf, Details, Episode, filmInfo, m3uRows, plainDetails, rowsOf, Rows, seasons, seriesInfo, Title } from "./catalog";
import * as n from "./names";
import { continuing, finished, VodState } from "./state";
import { OpenSubtitles } from "./subs";
import { Tmdb } from "./tmdb";
import * as tb from "./torbox";

export const CATALOG_MS = 12 * 3_600_000;
const DETAILS_MS = 3_600_000;
/** A source's address is worked out once for this long (TorBox's links last longer). */
const TARGET_MS = 20 * 60_000;

interface CatalogFile {
  fingerprint: string;
  at: number;
  rows: Rows;
}

const instances = new WeakMap<Library, Vod>();

export function vodOf(lib: Library, data: DataDir): Vod {
  let v = instances.get(lib);
  if (!v) {
    v = new Vod(lib, data);
    instances.set(lib, v);
  }
  return v;
}

export class Vod {
  readonly state: VodState;
  readonly tmdb: Tmdb;
  readonly torbox: tb.TorBox;
  readonly subs: OpenSubtitles;
  catalog: Catalog | null = null;
  catalogAt = 0;
  error: string | null = null;
  private catalogFor = "";
  private loading: Promise<Catalog> | null = null;
  private pages = new Map<string, { at: number; d: Details }>();
  private pageLoads = new Map<string, Promise<Details>>();
  /** The family's TorBox titles that the playlist hasn't (by their key "t:m:…", "t:s:…"). */
  private own = new Map<string, { t: Title; o: tb.Own }>();
  private ownFrom: tb.TbFile[] | null = null;
  private targets = new Map<string, { at: number; target: { url: string; ua: string; ref: string } }>();

  constructor(readonly lib: Library, readonly data: DataDir) {
    // Resume points and My List are the profile in use's (Live TV's profiles); a profile removed takes its own along.
    const profiles = live(lib).state;
    this.state = new VodState(data, () => profiles.activeProfile()?.id ?? 0);
    let ids = "";
    const tidy = () => {
      const now = profiles.profilesState().list.map((p) => p.id);
      if (now.join() === ids) return;
      ids = now.join();
      this.state.keepProfiles(now);
    };
    tidy();
    profiles.on(tidy);
    this.tmdb = new Tmdb(data, () => this.state.get().tmdb);
    this.torbox = new tb.TorBox(() => this.state.get().torbox);
    this.subs = new OpenSubtitles(() => {
      const k = this.state.get();
      return { key: k.opensubtitles, user: k.osUser, pass: k.osPass };
    });
  }

  // ---- the catalogue -----------------------------------------------------------------------------------------------

  fingerprint(): string {
    const s = this.lib.source;
    if (!s) return "";
    return crypto.createHash("sha256").update([s.type, s.m3uUrl, s.server, s.username, s.password].join("\n")).digest("hex").slice(0, 16);
  }

  /** The Xtream login the films play with (an Xtream source, or an M3U from an Xtream server's get.php), or null. */
  login(): xtream.Login | null {
    const s = this.lib.source;
    if (!s) return null;
    if (s.type === "xtream") {
      const b = xtream.base(s.server);
      return b ? { base: b, user: s.username, pass: s.password } : null;
    }
    return xtream.fromM3uUrl(s.m3uUrl);
  }

  loadingNow(): boolean {
    return !!this.loading;
  }

  /** The catalogue: in memory, else from the disk (read again behind it when older than CATALOG_MS), else read now. */
  async ensure(): Promise<Catalog | null> {
    const fp = this.fingerprint();
    if (!fp) {
      this.reset("");
      return null;
    }
    if (fp !== this.catalogFor) {
      this.reset(fp);
      const f = this.data.readJson<CatalogFile>("vod-catalog.json");
      if (f && f.fingerprint === fp && f.rows) {
        this.catalog = new Catalog(f.rows);
        this.catalogAt = f.at;
      }
    }
    if (this.catalog) {
      if (Date.now() - this.catalogAt > CATALOG_MS && !this.loading) this.reload().catch(() => undefined);
      return this.catalog;
    }
    return this.reload();
  }

  private reset(fp: string): void {
    this.catalogFor = fp;
    this.catalog = null;
    this.catalogAt = 0;
    this.error = null;
    this.pages.clear();
    this.own.clear();
    this.ownFrom = null;
    this.targets.clear();
  }

  reload(): Promise<Catalog> {
    if (this.loading) return this.loading;
    const fp = this.catalogFor;
    this.loading = this.read()
      .then((rows) => {
        if (fp !== this.catalogFor) throw new Error("The source changed");
        const c = new Catalog(rows);
        this.catalog = c;
        this.catalogAt = Date.now();
        this.error = null;
        this.pages.clear();
        this.data.writeJson("vod-catalog.json", { fingerprint: fp, at: this.catalogAt, rows } satisfies CatalogFile);
        return c;
      })
      .catch((e: Error) => {
        this.error = redact(e.message);
        throw e;
      })
      .finally(() => {
        this.loading = null;
      });
    return this.loading;
  }

  /** Reads the films and series from the provider: Xtream's four lists at once, or the M3U's films and episodes. */
  private async read(): Promise<Rows> {
    const x = this.login();
    if (x) {
      const a = (action: string) => up.json(xtream.api(x.base, x.user, x.pass, action), { timeoutMs: 180_000 });
      const [fc, sc, films, series] = await Promise.all([
        a("get_vod_categories").catch(() => []),
        a("get_series_categories").catch(() => []),
        a("get_vod_streams").catch(() => []),
        a("get_series").catch(() => []),
      ]);
      return { films: rowsOf(films, false), series: rowsOf(series, true), filmCats: categoriesOf(fc), seriesCats: categoriesOf(sc) };
    }
    const s = this.lib.source;
    if (!s || s.type !== "m3u") return { films: [], series: [], filmCats: [], seriesCats: [] };
    const body = await up.text(s.m3uUrl, { timeoutMs: 120_000 });
    return m3uRows(parseM3u(body).vod);
  }

  // ---- titles ------------------------------------------------------------------------------------------------------

  title(key: string): Title | null {
    return this.catalog?.byKey.get(key) ?? this.own.get(key)?.t ?? null;
  }

  /** The family's own TorBox titles that the playlist hasn't, from the library as last read (read behind when old). */
  ownTitles(series: boolean): Title[] {
    if (!this.torbox.ready() || !this.catalog) return [];
    const lib = this.torbox.held(true);
    if (!this.torbox.held()) this.torbox.library().catch(() => undefined);
    if (lib && lib !== this.ownFrom) {
      this.ownFrom = lib;
      this.own.clear();
      for (const o of tb.ownTitles(lib)) {
        if (this.catalog.find(o.series, o.name, o.year ? String(o.year) : "")) continue;
        const id = n.squash(o.name) + (o.series ? "" : "|" + o.year);
        const pic = Math.max(0, ...o.files.map(tb.picture));
        const t: Title = {
          key: "t:" + (o.series ? "s:" : "m:") + id,
          series: o.series,
          id,
          name: o.name,
          year: o.year ? String(o.year) : "",
          catId: "torbox",
          category: "Your TorBox",
          poster: "",
          backdrop: "",
          rating: "",
          plot: "",
          added: Math.max(0, ...o.files.map((f) => f.added)),
          ext: "",
          url: "",
          ua: "",
          ref: "",
          picture: pic,
          hdr: "",
          sound: "",
          comp: n.compKey(o.name),
          torbox: true,
        };
        this.own.set(t.key, { t, o });
      }
    }
    return [...this.own.values()].filter((x) => x.t.series === series).map((x) => x.t).sort((a, b) => b.added - a.added);
  }

  /** A title's page: the provider's (kept an hour), with the family's TorBox episodes the playlist hasn't added. */
  async details(t: Title): Promise<Details> {
    const had = this.pages.get(t.key);
    let d: Details;
    if (had && Date.now() - had.at < DETAILS_MS) d = had.d;
    else {
      let p = this.pageLoads.get(t.key);
      if (!p) {
        p = this.readDetails(t).finally(() => this.pageLoads.delete(t.key));
        this.pageLoads.set(t.key, p);
      }
      d = await p;
      this.pages.set(t.key, { at: Date.now(), d });
      if (this.pages.size > 400) this.pages.delete(this.pages.keys().next().value!);
    }
    if (!t.series || !this.torbox.ready()) return d;
    const lib = this.torbox.held(true);
    if (!this.torbox.held()) this.torbox.library().catch(() => undefined);
    if (!lib) return d;
    const own = this.own.get(t.key)?.o;
    const files = own ? own.files : tb.episodeFiles(lib, t.name);
    const have = new Set(d.episodes.map((e) => `${e.season}:${e.number}`));
    const extra: Episode[] = [];
    for (const f of files) {
      const r = tb.episodeOf(f);
      if (!r || have.has(`${r.season}:${r.episode}`)) continue;
      have.add(`${r.season}:${r.episode}`);
      extra.push({ id: `tb${r.season}x${r.episode}`, season: r.season, number: r.episode, title: "", plot: "", still: "", minutes: 0, aired: "", ext: "", url: "", ua: "", ref: "", torbox: true });
    }
    if (!extra.length) return d;
    return { ...d, episodes: [...d.episodes, ...extra].sort((a, b) => a.season - b.season || a.number - b.number) };
  }

  private async readDetails(t: Title): Promise<Details> {
    if (t.torbox) return plainDetails(t);
    const x = this.login();
    if (!x || !t.id || t.url || t.episodes) return plainDetails(t);
    const action = t.series ? "get_series_info&series_id=" : "get_vod_info&vod_id=";
    const json = await up.json(xtream.api(x.base, x.user, x.pass) + "&action=" + action + encodeURIComponent(t.id), { timeoutMs: 30_000 });
    return t.series ? seriesInfo(json, t) : filmInfo(json, t);
  }

  /** The card for a title with where it was left (Continue watching). */
  progressCard(p: VodResume): VodCard | null {
    const t = this.title(p.key);
    if (!t) return null;
    const c = card(t);
    c.progress = p.duration > 0 ? Math.min(1, p.position / p.duration) : 0;
    const left = p.duration > 0 ? Math.max(0, Math.round((p.duration - p.position) / 60_000)) : 0;
    c.sub = p.episode ? p.subtitle || "Next episode" : left ? `${left} min left` : "";
    if (p.episode) c.episode = p.episode;
    if (p.picture && !c.backdrop) c.backdrop = p.picture;
    return c;
  }

  continueCards(series: boolean | null, max = 30): VodCard[] {
    return continuing(this.state.points(), 200)
      .map((p) => this.progressCard(p))
      .filter((c): c is VodCard => !!c && (series === null || c.series === series))
      .slice(0, max);
  }

  listCards(series: boolean | null): VodCard[] {
    return this.state
      .list()
      .map((k) => this.title(k))
      .filter((t): t is Title => !!t && (series === null || t.series === series))
      .map(card);
  }

  /** The page's rows beyond the lists: Continue watching, My List, and TMDB's trending lists matched to the playlist. */
  async rows(series: boolean): Promise<VodRow[]> {
    const c = await this.ensure();
    const out: VodRow[] = [];
    const cont = this.continueCards(series);
    if (cont.length) out.push({ id: "continue", title: "Continue Watching", kind: "continue", items: cont });
    const mine = this.listCards(series);
    if (mine.length) out.push({ id: "mylist", title: "My List", kind: "posters", items: mine });
    if (c && this.tmdb.ready()) {
      const kind = series ? "tv" : "movie";
      const [day, week] = await Promise.all([this.tmdb.list(`trending/${kind}/day`, series), this.tmdb.list(`trending/${kind}/week`, series)]);
      const matched = (items: typeof day, max: number) => {
        const seen = new Set<string>();
        const res: VodCard[] = [];
        for (const it of items) {
          const t = c.find(series, it.name, it.year);
          if (!t || seen.has(t.key)) continue;
          seen.add(t.key);
          const cd = card(t);
          if (!cd.poster) cd.poster = it.poster;
          if (!cd.backdrop) cd.backdrop = it.backdrop;
          if (!cd.rating) cd.rating = it.rating;
          res.push(cd);
          if (res.length >= max) break;
        }
        return res;
      };
      const top = matched(day, 10);
      if (top.length >= 3) out.push({ id: "top10", title: series ? "Top 10 TV Shows Today" : "Top 10 Movies Today", kind: "top10", items: top });
      const trend = matched(week, 40);
      if (trend.length) out.push({ id: "trending", title: "Trending This Week", kind: "posters", items: trend });
    }
    return out;
  }

  // ---- a title's page, its extras ------------------------------------------------------------------------------------

  async titlePage(t: Title): Promise<VodTitle> {
    let details: Details | null = null;
    let error: string | null = null;
    try {
      details = await this.details(t);
    } catch (e) {
      error = redact((e as Error).message);
      details = plainDetails(t);
    }
    const latest = this.state.point(t.key);
    const progress = (e: Episode) => {
      const p = this.state.points().find((x) => x.key === t.key && x.episode === e.id);
      return p && p.duration > 0 ? Math.min(1, p.position / p.duration) : undefined;
    };
    // A series carries on with the episode it was left in (or the one after an episode watched to the end).
    const upNext = t.series && details ? (latest?.episode || details.episodes[0]?.id || "") : "";
    const { episodes, seasonNames, stream: _s, ...rest } = details;
    return {
      card: card(t),
      details: { ...rest, seasons: seasons(episodes, seasonNames, progress) },
      error,
      inList: this.state.inList(t.key),
      resume: latest,
      upNext,
    };
  }

  /** TMDB's extras for a title: found by the provider's TMDB id, else its name and year. Null without a key or a match. */
  async extras(t: Title): Promise<VodExtras | null> {
    if (!this.tmdb.ready()) return null;
    let details: Details | null = null;
    try {
      details = await this.details(t);
    } catch {
      // the name will do
    }
    let id = details?.tmdb ?? 0;
    if (!id) {
      const m = await this.tmdb.find(t.series, t.name, t.year);
      if (!m) return null;
      id = m.id;
    }
    const lang = (this.state.get().subLanguages[0] ?? "en").slice(0, 2);
    const x = await this.tmdb.extras(t.series, id, lang);
    if (!x) return null;
    const c = this.catalog;
    const more: VodCard[] = [];
    if (c) {
      for (const r of x.more) {
        const m = c.find(t.series, r.name, r.year);
        if (m && m.key !== t.key && !more.some((k) => k.key === m.key)) more.push(card(m));
        if (more.length >= 20) break;
      }
    }
    const episodes: VodExtras["episodes"] = {};
    if (t.series && details) {
      const nums = [...new Set(details.episodes.map((e) => e.season))].filter((s) => s > 0).slice(0, 12);
      const got = await Promise.all(nums.map((s) => this.tmdb.season(id, s).then((w) => [s, w] as const)));
      for (const [s, w] of got) if (w) for (const [num, words] of Object.entries(w)) episodes[`${s}:${num}`] = words;
    }
    return {
      tmdb: id,
      imdb: x.imdb || details?.imdb || "",
      logo: x.logo,
      backdrop: x.backdrop,
      poster: x.poster,
      plot: x.plot,
      genre: x.genre,
      cast: x.cast,
      years: x.years,
      age: x.age,
      rating: x.rating,
      minutes: x.minutes,
      trailer: details?.trailer || x.trailer,
      videos: x.videos,
      more,
      episodes,
    };
  }

  /** A card's art from TMDB (a title whose playlist gives no poster). */
  async art(t: Title): Promise<{ poster: string; backdrop: string } | null> {
    if (!this.tmdb.ready()) return null;
    const m = await this.tmdb.find(t.series, t.name, t.year);
    return m ? { poster: m.poster, backdrop: m.backdrop } : null;
  }

  // ---- sources -------------------------------------------------------------------------------------------------------

  private describe(): string {
    return this.lib.summary()?.describe ?? "Your playlist";
  }

  private playlistSource(t: Title, e: Episode | null, d: Details | null): VodSource | null {
    if (t.torbox || (e && e.torbox)) return null;
    if (!address(this.login(), t, e)) return null;
    const stream = e ? e.stream : d?.stream;
    const kind = n.kindOf(e ? e.url || "." + e.ext : t.url || "." + t.ext);
    const picture = stream?.picture || t.picture;
    return {
      id: e ? `${t.key}|${e.id}` : t.key,
      torbox: false,
      label: this.describe() + (t.category ? " · " + t.category : ""),
      name: e ? `${t.name} S${e.season}E${String(e.number).padStart(2, "0")}${e.title ? " · " + e.title : ""}` : t.name + (t.year ? ` (${t.year})` : ""),
      size: stream?.size ?? 0,
      picture: n.pictureName(picture),
      hdr: stream?.hdr || t.hdr,
      sound: stream?.sound || t.sound,
      kind,
    };
  }

  /** The playlist's copies of a film (it and its copies) or of an episode (in it and in its copies' pages). */
  async playlistSources(t: Title, episodeId: string): Promise<VodSource[]> {
    if (t.torbox) return [];
    const c = this.catalog;
    const all = [t, ...(c ? c.copies(t) : [])];
    if (!t.series) {
      const ds = await Promise.all(all.map((x) => (this.pages.get(x.key)?.d ?? null) as Details | null));
      return all.map((x, i) => this.playlistSource(x, null, ds[i])).filter((s): s is VodSource => !!s).sort(n.compareCopies as any);
    }
    const mine = await this.details(t);
    const ep = mine.episodes.find((e) => e.id === episodeId);
    if (!ep) return [];
    const found = await Promise.all(
      all.map(async (x) => {
        try {
          const d = x === t ? mine : await this.details(x);
          const e = x === t ? ep : d.episodes.find((y) => y.season === ep.season && y.number === ep.number && !y.torbox);
          return e ? this.playlistSource(x, e, d) : null;
        } catch {
          return null;
        }
      }),
    );
    return found.filter((s): s is VodSource => !!s);
  }

  /** TorBox's copies of a film or of an episode (each version, the best first); none without a key. */
  async torboxSources(t: Title, episodeId: string): Promise<VodSource[]> {
    if (!this.torbox.ready()) return [];
    const lib = await this.torbox.library();
    const own = this.own.get(t.key)?.o;
    const files = own ? own.files : lib;
    if (!t.series) return tb.films(files, own ? own.name : t.name, own ? String(own.year) : t.year).map(tb.sourceOf);
    const d = await this.details(t);
    const ep = d.episodes.find((e) => e.id === episodeId);
    if (!ep) return [];
    return tb.episodeVersions(files, own ? own.name : t.name, ep.season, ep.number).map(tb.sourceOf);
  }

  /** Every source in the order offered: TorBox's first or last as Settings say. */
  async sources(t: Title, episodeId: string): Promise<VodSource[]> {
    const [p, b] = await Promise.all([this.playlistSources(t, episodeId), this.torboxSources(t, episodeId).catch(() => [])]);
    return this.state.get().torboxFirst ? [...b, ...p] : [...p, ...b];
  }

  // ---- playing -------------------------------------------------------------------------------------------------------

  /**
   * Where a source plays from now (the login or TorBox's link added here): its address, user agent and referrer. Kept
   * a while, so each seek (a Range request) of the same film doesn't ask again.
   */
  async target(t: Title, episodeId: string, copy: string): Promise<{ url: string; ua: string; ref: string }> {
    const k = `${t.key}|${episodeId}|${copy}`;
    const had = this.targets.get(k);
    if (had && Date.now() - had.at < TARGET_MS) return had.target;
    const target = await this.findTarget(t, episodeId, copy);
    this.targets.set(k, { at: Date.now(), target });
    if (this.targets.size > 50) this.targets.delete(this.targets.keys().next().value!);
    return target;
  }

  private async findTarget(t: Title, episodeId: string, copy: string): Promise<{ url: string; ua: string; ref: string }> {
    if (tb.ours(copy)) {
      const ok = (await this.torboxSources(t, episodeId)).some((s) => s.id === copy);
      if (!ok) throw new Error("That TorBox file isn't this title's");
      return { url: await this.torbox.link(copy), ua: "", ref: "" };
    }
    const [key, ep] = copy.includes("|") ? copy.split("|") : [copy, ""];
    const x = this.title(key);
    if (!x || x.series !== t.series || (x !== t && !(this.catalog?.copies(t) ?? []).includes(x))) throw new Error("No such copy");
    let e: Episode | null = null;
    if (t.series) {
      const d = await this.details(x);
      e = d.episodes.find((y) => y.id === (ep || episodeId)) ?? null;
      if (!e) throw new Error("No such episode");
    }
    const a = address(this.login(), x, e);
    if (!a) throw new Error("That copy has no address");
    return a;
  }

  async play(t: Title, episodeId: string, copy: string): Promise<VodPlay> {
    const d = await this.details(t);
    const ep = t.series ? d.episodes.find((e) => e.id === episodeId) ?? null : null;
    if (t.series && !ep) throw new Error("No such episode");
    const sources = await this.sources(t, episodeId);
    const point = this.state.points().find((p) => p.key === t.key && p.episode === (ep?.id ?? ""));
    let chosen = copy && sources.find((s) => s.id === copy) ? copy : "";
    if (!chosen && point?.copy && sources.some((s) => s.id === point.copy)) chosen = point.copy;
    if (!chosen) chosen = sources[0]?.id ?? "";
    if (!chosen) throw new Error(t.series ? "This episode has nowhere to play from" : "This film has nowhere to play from");
    const src = sources.find((s) => s.id === chosen)!;
    const k = src.kind.toLowerCase();
    const idx = ep ? d.episodes.indexOf(ep) : -1;
    const nextEp = idx >= 0 ? d.episodes[idx + 1] : undefined;
    const q = new URLSearchParams({ key: t.key, ep: ep?.id ?? "", copy: chosen });
    return {
      url: "/api/vod/stream?" + q.toString(),
      kind: k === "m3u8" ? "hls" : k === "ts" ? "ts" : "file",
      title: t.name,
      subtitle: ep ? `S${ep.season} E${ep.number}${ep.title ? " · " + ep.title : ""}` : [t.year, d.genre].filter(Boolean).join(" · "),
      poster: d.poster || t.poster,
      backdrop: ep?.still || d.backdrop || t.backdrop,
      resumeAt: point && !finished(point) ? point.position : 0,
      copy: chosen,
      sources,
      next: nextEp ? { episode: nextEp.id, label: `S${nextEp.season} E${nextEp.number}${nextEp.title ? " · " + nextEp.title : ""}` } : null,
      imdb: d.imdb,
      tmdb: d.tmdb,
      season: ep?.season ?? 0,
      number: ep?.number ?? 0,
      name: t.name,
      year: t.year,
      picture: src.picture,
    };
  }

  /** Where it was left, kept; an episode watched to the end leaves the next one waiting in Continue watching. */
  async saveResume(t: Title, episodeId: string, position: number, duration: number, copy: string): Promise<void> {
    let subtitle = "";
    let picture = t.backdrop || t.poster;
    let next: Episode | undefined;
    if (t.series) {
      const d = await this.details(t).catch(() => null);
      const eps = d?.episodes ?? [];
      const i = eps.findIndex((e) => e.id === episodeId);
      const e = eps[i];
      if (e) {
        subtitle = `S${e.season} E${e.number}${e.title ? " · " + e.title : ""}`;
        picture = e.still || d?.backdrop || picture;
        next = eps[i + 1];
      }
    }
    const p: VodResume = { key: t.key, episode: episodeId, name: t.name, subtitle, picture, position: Math.max(0, position), duration: Math.max(0, duration), at: Date.now(), copy };
    this.state.save(p);
    if (t.series && finished(p) && next) {
      // Its own point is gone (watched); the next one waits in Continue watching from its start.
      this.state.save(
        { ...p, episode: next.id, subtitle: `S${next.season} E${next.number}${next.title ? " · " + next.title : ""}`, position: 0, duration: next.minutes * 60_000, copy: "", at: Date.now() + 1 },
        true,
      );
    }
  }
}
