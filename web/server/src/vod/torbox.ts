/**
 * TorBox as a source for films and episodes beside the playlist, as the TV app has it (tvapp engine/TorBox.java): the
 * family's own files already in their TorBox account (its torrents, usenet and web downloads that have finished, the
 * three lists read at once), matched to the film or episode chosen by their names (the title and its year, a series'
 * season and episode), each offered as a copy. Only what is already there is used: nothing is searched for or added.
 * The films and series the account has that the playlist hasn't are titles of their own ("Your TorBox").
 *
 * The key stays in the server's config (state.ts): sent to TorBox alone, in its Authorization header, and in the one
 * request that asks TorBox for a file's link at play time (requestdl, as TorBox asks). Never logged or put in an error;
 * the UI only ever sees a file as "torbox:kind:download:file".
 */

import * as up from "../upstream";
import { endpoints } from "./endpoints";
import * as n from "./names";

export interface TbFile {
  kind: "torrent" | "usenet" | "webdl";
  itemId: number;
  id: number;
  name: string;
  path: string;
  item: string;
  size: number;
  added: number;
  /** The only film-sized picture in its download. */
  single: boolean;
}

/** The library read again after this long (a film just added shows within it). */
const FRESH_MS = 2 * 60_000;
const FAILED_MS = 20_000;
const PAGE = 1000;
const PAGES = 5;
const LINK_MS = 30 * 60_000;

export function stored(f: TbFile): string {
  return `torbox:${f.kind}:${f.itemId}:${f.id}`;
}

export function ours(id: string): boolean {
  return /^torbox:(torrent|usenet|webdl):\d+:\d+$/.test(id ?? "");
}

function time(s: unknown): number {
  const t = Date.parse(String(s ?? ""));
  return Number.isFinite(t) ? t : 0;
}

function ready(it: any): boolean {
  if (!("download_finished" in it) && !("download_present" in it)) return true;
  return !!it.download_finished || !!it.download_present;
}

/** The finished files of one list's items ({id, name, download_finished, files: [{id, name, short_name, size}]}). */
export function filesOf(items: unknown, kind: TbFile["kind"]): TbFile[] {
  const out: TbFile[] = [];
  if (!Array.isArray(items)) return out;
  for (const it of items as any[]) {
    if (!it || typeof it !== "object" || !ready(it)) continue;
    const at = time(it.created_at);
    const mine: TbFile[] = (Array.isArray(it.files) ? it.files : [])
      .filter((f: any) => f && typeof f === "object")
      .map((f: any) => {
        const path = String(f.name ?? "");
        const short = String(f.short_name ?? "") || path.split(/[/\\]/).pop() || "";
        return { kind, itemId: Number(it.id) || 0, id: Number(f.id) || 0, name: short, path, item: String(it.name ?? ""), size: Number(f.size) || 0, added: at, single: false };
      });
    const pictures = mine.filter((f) => n.isVideo(f.name, f.size)).length;
    for (const f of mine) f.single = pictures === 1 && n.isVideo(f.name, f.size);
    out.push(...mine);
  }
  return out;
}

export function picture(f: TbFile): number {
  return n.pictureOf(f.name) || n.pictureOf(f.item);
}

function facts(f: TbFile) {
  const words = f.name + " " + f.item;
  return { kind: n.kindOf(f.name), picture: picture(f), hdr: n.hdr(words), sound: n.audio(words), size: f.size };
}

export function sortBest(files: TbFile[]): TbFile[] {
  const said = new Map(files.map((f) => [f, facts(f)]));
  return files.sort((a, b) => n.compareCopies(said.get(a)!, said.get(b)!));
}

function fits(r: n.Release, title: string, year: number): boolean {
  return n.sameTitle(r.title, title) && (!year || !r.year || Math.abs(r.year - year) <= 1);
}

/** A film's files: by the file's own name (the year a year apart at most), else, the only picture in its download, by the download's. */
export function films(lib: TbFile[], title: string, year: string): TbFile[] {
  const want = Number(String(year ?? "").slice(0, 4)) || 0;
  const out: TbFile[] = [];
  for (const f of lib) {
    if (!n.isVideo(f.name, f.size)) continue;
    const own = n.parseRelease(f.name);
    if (own.season >= 0 || own.episode >= 0) continue;
    const item = n.parseRelease(f.item);
    const itemEpisodic = item.season >= 0 || item.episode >= 0;
    if (!own.year && !itemEpisodic && n.sameTitle(item.title, own.title)) own.year = item.year;
    if (fits(own, title, want) || (f.single && !itemEpisodic && item.year > 0 && fits(item, title, want))) out.push(f);
  }
  return sortBest(out);
}

/** An episode file's season and number (its folders' or download's season where its name has none), or null. */
export function episodeOf(f: TbFile): n.Release | null {
  const own = n.parseRelease(f.name);
  if (own.episode < 0) return null;
  if (own.season < 0) {
    const folders = f.path.split(/[/\\]/);
    for (let i = folders.length - 2; i >= 0 && own.season < 0; i--) own.season = n.parseRelease(folders[i]).season;
    if (own.season < 0) own.season = n.parseRelease(f.item).season;
    if (own.season < 0) own.season = 1;
  }
  return own;
}

export function episodeFiles(lib: TbFile[], show: string): TbFile[] {
  const out: TbFile[] = [];
  for (const f of lib) {
    if (!n.isVideo(f.name, f.size)) continue;
    const r = episodeOf(f);
    if (!r) continue;
    let named = n.sameTitle(r.title, show) || n.sameTitle(n.parseRelease(f.item).title, show);
    const folders = f.path.split(/[/\\]/);
    for (let i = folders.length - 2; i >= 0 && !named; i--) named = n.sameTitle(n.parseRelease(folders[i]).title, show);
    if (named) out.push(f);
  }
  return sortBest(out);
}

export function episodeVersions(lib: TbFile[], show: string, season: number, number: number): TbFile[] {
  return episodeFiles(lib, show).filter((f) => {
    const r = episodeOf(f);
    return r && r.season === season && r.episode === number;
  });
}

export interface Own {
  series: boolean;
  name: string;
  year: number;
  files: TbFile[];
}

/** The account's films (by name and year) and series (by name), each once; a film whose names say no year left out. */
export function ownTitles(lib: TbFile[]): Own[] {
  const by = new Map<string, Own>();
  for (const f of lib) {
    if (!n.isVideo(f.name, f.size)) continue;
    const ep = episodeOf(f);
    let o: Own;
    if (ep) {
      const show = ep.title || n.parseRelease(f.item).title;
      if (!show) continue;
      const k = "s|" + n.squash(show);
      o = by.get(k) ?? { series: true, name: tidy(show), year: 0, files: [] };
      by.set(k, o);
    } else {
      const own = n.parseRelease(f.name);
      const item = n.parseRelease(f.item);
      let name = own.title;
      let year = own.year;
      if (!year && f.single && item.year && !(item.season >= 0 || item.episode >= 0)) {
        name = item.title;
        year = item.year;
      }
      if (!name || !year) continue;
      const k = "m|" + n.squash(name) + "|" + year;
      o = by.get(k) ?? { series: false, name: tidy(name), year, files: [] };
      by.set(k, o);
    }
    o.files.push(f);
  }
  return [...by.values()];
}

/** A release's title as a name ("glass harbour" → "Glass Harbour"). */
export function tidy(name: string): string {
  const t = name.trim();
  if (t !== t.toLowerCase()) return t;
  return t.replace(/\b\p{L}/gu, (c) => c.toUpperCase());
}

export function sourceOf(f: TbFile) {
  const x = facts(f);
  return {
    id: stored(f),
    torbox: true,
    label: "TorBox",
    name: f.name,
    size: f.size,
    picture: n.pictureName(x.picture),
    hdr: x.hdr,
    sound: x.sound,
    kind: x.kind,
  };
}

export class TorBox {
  private lib: TbFile[] | null = null;
  private libAt = 0;
  private libFor = "";
  private failedAt = 0;
  private reading: Promise<TbFile[]> | null = null;
  private links = new Map<string, { url: string; at: number }>();

  constructor(private key: () => string) {}

  ready(): boolean {
    return !!this.key();
  }

  forget(): void {
    this.lib = null;
    this.libAt = 0;
    this.links.clear();
  }

  /** The library as last read when it is fresh (or any age with stale), without asking. */
  held(stale = false): TbFile[] | null {
    if (!this.lib || this.libFor !== this.key()) return null;
    return stale || Date.now() - this.libAt < FRESH_MS ? this.lib : null;
  }

  private async get(path: string): Promise<any> {
    const key = this.key();
    let r: Response;
    try {
      r = await up.get(endpoints.torbox + path, { timeoutMs: 20_000, headers: { Authorization: "Bearer " + key, Accept: "application/json" } });
    } catch {
      throw new Error("Couldn't reach TorBox");
    }
    if (r.status === 401 || r.status === 403) throw new Error("TorBox didn't accept that key");
    if (r.status === 429) throw new Error("TorBox asked to wait a moment; try again shortly");
    if (!r.ok) throw new Error(`TorBox couldn't answer just now (${r.status})`);
    let j: any;
    try {
      j = await r.json();
    } catch {
      throw new Error("TorBox's answer couldn't be read");
    }
    if (j && j.success === false) {
      const e = String(j.error ?? "").toUpperCase();
      throw new Error(e.includes("AUTH") || e.includes("TOKEN") ? "TorBox didn't accept that key" : "TorBox said no just now");
    }
    return j;
  }

  private async read(path: string, kind: TbFile["kind"]): Promise<TbFile[]> {
    const out: TbFile[] = [];
    for (let page = 0; page < PAGES; page++) {
      const j = await this.get(`${path}/mylist?bypass_cache=true&offset=${page * PAGE}&limit=${PAGE}`);
      const items = Array.isArray(j?.data) ? j.data : [];
      out.push(...filesOf(items, kind));
      if (items.length < PAGE) break;
    }
    return out;
  }

  /** The account's finished files: the torrents, usenet and web downloads read at once. */
  async library(fresh = false): Promise<TbFile[]> {
    const key = this.key();
    if (!key) return [];
    if (!fresh) {
      const h = this.held();
      if (h) return h;
      if (Date.now() - this.failedAt < FAILED_MS) throw new Error("TorBox wasn't answering");
    }
    if (this.reading) return this.reading;
    this.reading = (async () => {
      const optional = (p: string, k: TbFile["kind"]) => this.read(p, k).catch(() => [] as TbFile[]);
      const [torrents, usenet, webdl] = await Promise.all([this.read("torrents", "torrent"), optional("usenet", "usenet"), optional("webdl", "webdl")]);
      const lib = [...torrents, ...usenet, ...webdl];
      this.lib = lib;
      this.libAt = Date.now();
      this.libFor = key;
      return lib;
    })()
      .catch((e) => {
        this.failedAt = Date.now();
        throw e;
      })
      .finally(() => {
        this.reading = null;
      });
    return this.reading;
  }

  /** Settings' check: how many films and episodes the account holds ready. */
  async check(): Promise<number> {
    return (await this.library(true)).filter((f) => n.isVideo(f.name, f.size)).length;
  }

  /** A file's own link (TorBox's CDN), asked for at play time and kept half an hour; never shown to the UI. */
  async link(id: string): Promise<string> {
    const p = id.split(":");
    if (!ours(id)) throw new Error("Not a TorBox file");
    const had = this.links.get(id);
    if (had && Date.now() - had.at < LINK_MS) return had.url;
    const [path, idName] = p[1] === "usenet" ? ["usenet", "usenet_id"] : p[1] === "webdl" ? ["webdl", "web_id"] : ["torrents", "torrent_id"];
    const j = await this.get(`${path}/requestdl?token=${encodeURIComponent(this.key())}&${idName}=${p[2]}&file_id=${p[3]}&zip_link=false&redirect=false`);
    const url = typeof j?.data === "string" ? j.data : "";
    if (!/^https?:\/\//.test(url)) throw new Error("TorBox sent no link for that file");
    this.links.set(id, { url, at: Date.now() });
    return url;
  }
}
