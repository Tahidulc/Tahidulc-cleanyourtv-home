/**
 * Subtitles from OpenSubtitles.com, as the TV app has them (tvapp subs/OpenSubtitles.java, SubtitleFile.java): a search
 * by the title's IMDb id, else its TMDB id (the series' with the season and episode for an episode), else its name and
 * year, in the family's languages; the results best first (their languages in order, not machine translated, trusted,
 * the copy's own picture in the release's name, the most downloaded); and a download of the one chosen, made WebVTT for
 * the browser's <track>.
 *
 * The family's own API key (and, for more downloads a day, their account) are entered in Settings and kept in the
 * server's config: sent to OpenSubtitles alone, never logged or put in an error.
 */

import type { VodSubtitle } from "../../../shared/vod";
import * as up from "../upstream";
import { endpoints } from "./endpoints";

export interface Ask {
  imdb: string;
  tmdb: number;
  episode: boolean;
  season: number;
  number: number;
  name: string;
  year: number;
}

export const NEEDS_KEY = "Add your OpenSubtitles API key in Settings › Movies and TV Shows";
const AGENT = "Homefield v0.1";
const TOKEN_FOR = 20 * 3_600_000;

const LANGS: Record<string, string> = {
  en: "English", fr: "French", de: "German", es: "Spanish", it: "Italian", pt: "Portuguese", "pt-br": "Portuguese (Brazil)",
  "pt-pt": "Portuguese", nl: "Dutch", sv: "Swedish", da: "Danish", no: "Norwegian", fi: "Finnish", pl: "Polish", tr: "Turkish",
  ar: "Arabic", he: "Hebrew", el: "Greek", ru: "Russian", uk: "Ukrainian", cs: "Czech", hu: "Hungarian", ro: "Romanian",
  ja: "Japanese", ko: "Korean", "zh-cn": "Chinese", "zh-tw": "Chinese (Traditional)", hi: "Hindi", bn: "Bengali", ur: "Urdu",
  fa: "Persian", id: "Indonesian", ms: "Malay", th: "Thai", vi: "Vietnamese",
};

export function langName(code: string): string {
  return LANGS[(code ?? "").toLowerCase()] ?? (code || "Unknown").toUpperCase();
}

/** An IMDb id as OpenSubtitles wants it: its number without "tt" or the zeros before it ("" for none). */
export function imdbNumber(imdb: string): string {
  let s = (imdb ?? "").trim().toLowerCase();
  if (s.startsWith("tt")) s = s.slice(2);
  if (!/^\d+$/.test(s)) return "";
  s = s.replace(/^0+(?=\d)/, "");
  return s === "0" ? "" : s;
}

/** A playlist's name for a title as a search wants it: no country tag, quality, year or brackets. */
export function searchName(name: string): string {
  let s = (name ?? "").replace(/^\s*(\|[^|]*\||\[[^\]]*\]|[A-Z]{2,3}\s*[:|-])\s*/, "");
  s = s.replace(/\(\s*(19|20)\d\d\s*\)/g, " ").replace(/\[[^\]]*\]/g, " ");
  s = s.replace(/\b(4k|uhd|fhd|hd|sd|hevc|x265|x264|h\.?26[45]|2160p|1080p|720p|480p|multi|sub|subs|dub|dubbed)\b/gi, " ");
  s = s.replace(/\b(19|20)\d\d\s*$/, " ").replace(/[|•·]/g, " ");
  return s.replace(/\s+/g, " ").trim();
}

/** The search's query: its parameters in alphabetical order and their values in lower case, as OpenSubtitles asks. */
export function query(a: Ask, languages: string[]): string {
  const p: Record<string, string> = {};
  const imdb = imdbNumber(a.imdb);
  if (a.episode) {
    if (a.season > 0) p.season_number = String(a.season);
    if (a.number > 0) p.episode_number = String(a.number);
    if (imdb) p.parent_imdb_id = imdb;
    else if (a.tmdb > 0) p.parent_tmdb_id = String(a.tmdb);
    else p.query = searchName(a.name);
    p.type = "episode";
  } else {
    if (imdb) p.imdb_id = imdb;
    else if (a.tmdb > 0) p.tmdb_id = String(a.tmdb);
    else {
      p.query = searchName(a.name);
      if (a.year > 1900) p.year = String(a.year);
    }
    p.type = "movie";
  }
  const langs = [...new Set((languages ?? []).map((l) => l.toLowerCase()))].sort();
  if (langs.length) p.languages = langs.join(",");
  return Object.keys(p)
    .sort()
    .map((k) => `${k}=${encodeURIComponent(p[k].toLowerCase()).replace(/%2C/gi, ",")}`)
    .join("&");
}

export interface Result {
  fileId: number;
  lang: string;
  release: string;
  downloads: number;
  hearingImpaired: boolean;
  trusted: boolean;
  machine: boolean;
  foreignOnly: boolean;
}

export function results(body: any): Result[] {
  const out: Result[] = [];
  for (const item of Array.isArray(body?.data) ? body.data : []) {
    const a = item?.attributes;
    const f = Array.isArray(a?.files) ? a.files[0] : null;
    if (!f || !(Number(f.file_id) > 0)) continue;
    out.push({
      fileId: Number(f.file_id),
      lang: String(a.language ?? ""),
      release: String(a.release || f.file_name || ""),
      downloads: Math.max(Number(a.download_count) || 0, Number(a.new_download_count) || 0),
      hearingImpaired: !!a.hearing_impaired,
      trusted: !!a.from_trusted,
      machine: !!a.machine_translated || !!a.ai_translated,
      foreignOnly: !!a.foreign_parts_only,
    });
  }
  return out;
}

export function count(n: number): string {
  const t = (v: number) => {
    const s = v < 100 ? v.toFixed(1) : v.toFixed(0);
    return s.endsWith(".0") ? s.slice(0, -2) : s;
  };
  return n < 1000 ? String(n) : n < 1_000_000 ? t(n / 1000) + "k" : t(n / 1_000_000) + "M";
}

export function words(r: Result): string {
  const b = [langName(r.lang)];
  if (r.hearingImpaired) b.push("Hearing impaired");
  if (r.foreignOnly) b.push("Foreign parts only");
  if (r.machine) b.push("Machine translated");
  if (r.downloads > 0) b.push(`${count(r.downloads)} ${r.downloads === 1 ? "download" : "downloads"}`);
  if (r.trusted) b.push("Trusted");
  return b.join(" · ");
}

function qualityFits(release: string, quality: string): boolean {
  const r = (release ?? "").toLowerCase();
  switch (quality) {
    case "4K":
      return r.includes("2160p") || r.includes("4k") || r.includes("uhd");
    case "1080p":
      return r.includes("1080");
    case "720p":
      return r.includes("720");
    case "SD":
      return r.includes("480") || r.includes("dvdrip") || r.includes("xvid");
    default:
      return false;
  }
}

/** The results best first: the family's languages in their order, then not foreign-only, not machine, trusted, quality, downloads. */
export function rank(list: Result[], languages: string[], quality = "", wantHi = false): Result[] {
  const langRank = (l: string) => {
    const i = languages.map((x) => x.toLowerCase()).indexOf((l ?? "").toLowerCase());
    return i < 0 ? 99 : i;
  };
  const score = (r: Result) => (r.hearingImpaired === wantHi ? 2 : 0) + (qualityFits(r.release, quality) ? 2 : 0) + (r.trusted ? 1 : 0);
  return [...list].sort(
    (a, b) =>
      langRank(a.lang) - langRank(b.lang) ||
      Number(a.foreignOnly) - Number(b.foreignOnly) ||
      Number(a.machine) - Number(b.machine) ||
      score(b) - score(a) ||
      b.downloads - a.downloads,
  );
}

/** Pure: what to tell the family about an answer that didn't work. */
export function failure(code: number, message = ""): string {
  const m = (message ?? "").trim().slice(0, 120);
  switch (code) {
    case 401:
    case 403:
      return "OpenSubtitles didn't accept the API key or the account (Settings › Movies and TV Shows)";
    case 406:
      return m ? "OpenSubtitles: " + m : "That's all of today's OpenSubtitles downloads";
    case 429:
      return "OpenSubtitles is busy: try again in a moment";
    case 404:
      return "OpenSubtitles doesn't have that one any more";
    default:
      return code >= 500 ? "OpenSubtitles isn't answering right now" : m ? "OpenSubtitles: " + m : `OpenSubtitles said no (${code})`;
  }
}

// ---- subtitle files -------------------------------------------------------------------------------------------------

/** A subtitle file's bytes as text: UTF-8 (a BOM dropped), else Windows-1252 when the bytes aren't UTF-8. */
export function decode(b: Buffer): string {
  let t = new TextDecoder("utf-8", { fatal: false }).decode(b);
  if (t.includes("\uFFFD")) {
    try {
      t = new TextDecoder("windows-1252").decode(b);
    } catch {
      // keep UTF-8's
    }
  }
  return t.replace(/^\uFEFF/, "");
}

/** SRT (or WebVTT already) as WebVTT: commas in the times made dots, the numbers dropped, ASS-style tags taken out. */
export function toVtt(text: string): string {
  const t = text.replace(/\r\n?/g, "\n").trim();
  if (t.startsWith("WEBVTT")) return t + "\n";
  const out = ["WEBVTT", ""];
  for (const block of t.split(/\n{2,}/)) {
    const lines = block.split("\n");
    const at = lines.findIndex((l) => l.includes("-->"));
    if (at < 0) continue;
    const time = lines[at].replace(/(\d{1,2}:\d{2}:\d{2}),(\d{1,3})/g, "$1.$2").replace(/(^|\s)(\d{1,2}:\d{2}),(\d{3})/g, "$1$2.$3");
    const body = lines
      .slice(at + 1)
      .map((l) => l.replace(/\{\\[^}]*\}/g, ""))
      .join("\n")
      .trim();
    if (!body) continue;
    out.push(time.replace(/(\d+:\d{2}:\d{2}\.\d+)\s*-->\s*(\d+:\d{2}:\d{2}\.\d+).*/, "$1 --> $2"), body, "");
  }
  return out.join("\n");
}

export interface OsKeys {
  key: string;
  user: string;
  pass: string;
}

export class OpenSubtitles {
  private token = "";
  private tokenAt = 0;
  private base = "";
  /** Downloaded files by their id, as WebVTT, for this run. */
  readonly files = new Map<string, string>();

  constructor(private keys: () => OsKeys) {}

  ready(): boolean {
    return !!this.keys().key;
  }

  forget(): void {
    this.token = "";
    this.tokenAt = 0;
    this.base = "";
  }

  private async send(method: string, url: string, body?: unknown, token = ""): Promise<{ status: number; json: any }> {
    const k = this.keys();
    const headers: Record<string, string> = { "User-Agent": AGENT, Accept: "application/json", "Api-Key": k.key };
    if (token) headers.Authorization = "Bearer " + token;
    if (body !== undefined) headers["Content-Type"] = "application/json";
    let r: Response;
    try {
      r = await fetch(url, { method, headers, body: body === undefined ? undefined : JSON.stringify(body), signal: AbortSignal.timeout(15_000) });
    } catch {
      throw new Error("OpenSubtitles couldn't be reached");
    }
    const json = await r.json().catch(() => null);
    return { status: r.status, json };
  }

  private api(path: string, host = ""): string {
    if (host) {
      const u = new URL(endpoints.opensubtitles);
      u.host = host;
      return u.toString() + path;
    }
    return endpoints.opensubtitles + path;
  }

  /** Signs in when an account is set (its token kept 20 hours): "" without one. */
  private async login(fresh: boolean): Promise<string> {
    const k = this.keys();
    if (!k.user || !k.pass) return "";
    if (!fresh && this.token && Date.now() - this.tokenAt < TOKEN_FOR) return this.token;
    const r = await this.send("POST", this.api("login"), { username: k.user, password: k.pass });
    if (r.status === 400 || r.status === 401) throw new Error("OpenSubtitles didn't accept the account's name or password (Settings)");
    if (r.status >= 400) throw new Error(failure(r.status, r.json?.message));
    const t = String(r.json?.token ?? "");
    if (!t) throw new Error("Couldn't sign in to OpenSubtitles");
    this.token = t;
    this.tokenAt = Date.now();
    const b = String(r.json?.base_url ?? "").replace(/^https?:\/\//, "").replace(/\/.*$/, "").toLowerCase();
    this.base = b === "opensubtitles.com" || b.endsWith(".opensubtitles.com") ? b : "";
    return t;
  }

  async search(a: Ask, languages: string[], quality = ""): Promise<VodSubtitle[]> {
    if (!this.ready()) throw new Error(NEEDS_KEY);
    if (!imdbNumber(a.imdb) && a.tmdb <= 0 && !searchName(a.name)) throw new Error("Nothing to look for it by");
    const r = await this.send("GET", this.api("subtitles?" + query(a, languages)));
    if (r.status >= 400) throw new Error(failure(r.status, r.json?.message));
    return rank(results(r.json), languages, quality).slice(0, 40).map((x) => ({ id: String(x.fileId), lang: x.lang, words: words(x), release: x.release }));
  }

  /** The file downloaded (one of the day's downloads), as WebVTT. */
  async download(fileId: string): Promise<string> {
    if (!this.ready()) throw new Error(NEEDS_KEY);
    if (!/^\d+$/.test(fileId)) throw new Error("No such subtitle");
    const had = this.files.get(fileId);
    if (had) return had;
    let t = await this.login(false);
    let r = await this.send("POST", this.api("download", this.base), { file_id: Number(fileId) }, t);
    if (r.status === 401 && t) {
      t = await this.login(true);
      r = await this.send("POST", this.api("download", this.base), { file_id: Number(fileId) }, t);
    }
    if (r.status >= 400) throw new Error(failure(r.status, r.json?.message));
    const link = String(r.json?.link ?? "");
    if (!/^https?:\/\//.test(link)) throw new Error("OpenSubtitles sent no file");
    let f: Response;
    try {
      f = await up.get(link, { timeoutMs: 20_000 });
    } catch {
      throw new Error("The file wouldn't download");
    }
    if (!f.ok) throw new Error("The file wouldn't download");
    const vtt = toVtt(decode(await up.readAll(f)));
    this.files.set(fileId, vtt);
    if (this.files.size > 50) this.files.delete(this.files.keys().next().value!);
    return vtt;
  }

  /** Settings' check: the key (and the account, when set) tried. */
  async check(): Promise<void> {
    if (!this.ready()) throw new Error("Add the API key first");
    const t = await this.login(true);
    const r = await this.send("GET", this.api(t ? "infos/user" : "infos/languages", t ? this.base : ""), undefined, t);
    if (r.status >= 400) throw new Error(failure(r.status, r.json?.message));
  }
}
