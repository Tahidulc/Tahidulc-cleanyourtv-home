/**
 * Films' and series' names as the TV app reads them (tvapp engine/Catalog.java's names, TorBox.java's release names,
 * Formats.java's picture, HDR and sound words): the providers' tags taken off a name ("EN - Dune (2021) 4K" as "Dune"),
 * its year, a comparable key ("The Matrix" and "EN - The Matrix (1999)" alike), what picture and sound a name says, and
 * a release file's title, year, season and episode. All pure, for the tests.
 */

const LEAD = /^\s*[\[(|]?\s*([A-Za-z0-9+]{1,6})\s*[\])|:\-]+\s*/;
const YEAR = /(?:^|[\s(\[._-])((?:19|20)\d{2})(?=$|[\s)\]._-])/g;
const TRAIL =
  /(?:[\s._|-]+[\[(]?|[\[(])\s*(?:4k|uhd|2160p|1080p|1080i|720p|fhd|hd|sd|hdr10\+?|hdr|dv|dovi|dolby\s*vision|dolby\s*atmos|atmos|hevc|x26[45]|h26[45]|multi-?sub|multi)\s*[\])]?\s*$/i;
const TAGS = new Set(
  (
    "en eng english uk gb us usa multi multisub sub subs dub dubbed vf vost 4k uhd fhd hd sd hdr hdr10 dv hevc x264 x265 h264 h265 " +
    "1080p 720p 2160p web webdl webrip bluray netflix nf amzn dsnp atvp max hmax vod movie movies film series tv top new"
  ).split(" "),
);
const PICTURE_WORDS = new Set("4k uhd fhd hd sd hdr hdr10 hevc x264 x265 h264 h265 1080p 720p 2160p webdl webrip bluray multi multisub".split(" "));
const TAG_ENDS = new Set(
  "4k uhd 2160p 1080p 1080i 720p fhd hd sd hdr10 hdr10+ hdr dv dovi vision dolbyvision atmos dolbyatmos hevc x264 x265 h264 h265 sub multisub multi".split(
    " ",
  ),
);

function endsWithTag(n: string): boolean {
  let e = n.length;
  while (e > 0 && /[\s)\]]/.test(n[e - 1])) e--;
  let s = e;
  while (s > 0 && /[\p{L}\p{N}+]/u.test(n[s - 1])) s--;
  return s < e && e - s <= 12 && TAG_ENDS.has(n.slice(s, e).toLowerCase());
}

function lastChar(s: string): string {
  const t = s.trimEnd();
  return t ? t[t.length - 1] : "";
}

/** The providers' tags before a name taken off ("EN - ", "|UK| ", "[4K] "), and the picture's tags and the year after it. */
export function displayName(raw: string): string {
  let n = (raw ?? "").trim();
  for (let i = 0; i < 6; i++) {
    const m = LEAD.exec(n);
    if (!m || m[0].length >= n.length) break;
    const tag = m[1];
    const known = TAGS.has(tag.toLowerCase()) || (tag.length === 2 && tag === tag.toUpperCase() && tag !== tag.toLowerCase());
    if (!known) break;
    n = n.slice(m[0].length);
  }
  for (let i = 0; i < 6 && endsWithTag(n); i++) {
    const m = TRAIL.exec(n);
    if (!m || m.index === 0) break;
    n = n.slice(0, m.index).trim();
  }
  const end = lastChar(n);
  if (end === ")" || end === "]") {
    const y = n.replace(/\s*[\[(](?:19|20)\d{2}[\])]\s*$/, "").trim();
    if (y) n = y;
  }
  if (lastChar(n) === "-" || lastChar(n) === "|") n = n.replace(/\s+[-|]\s*$/, "").trim();
  return n || (raw ?? "").trim();
}

/** A year in a name or a date ("The Matrix (1999)", "1999-03-31"), the last one, or "". */
export function year(name: string): string {
  let last = "";
  for (const m of (name ?? "").matchAll(YEAR)) last = m[1];
  return last;
}

/** "7.4", or "" for none (providers send 0 for unknown). */
export function rating(r: unknown): string {
  const v = Number(String(r ?? "").trim());
  if (!Number.isFinite(v) || v <= 0 || v > 10 || String(r ?? "").trim() === "") return "";
  return v.toFixed(1);
}

/** "01:57:00" or "117 min" in minutes. */
export function minutes(d: unknown): number {
  const t = String(d ?? "").trim();
  if (!t) return 0;
  const hms = /^(\d{1,2}):(\d{2}):(\d{2})$/.exec(t);
  if (hms) return +hms[1] * 60 + +hms[2] + (+hms[3] >= 30 ? 1 : 0);
  const m = /(\d+)/.exec(t);
  return m ? Number(m[1]) : 0;
}

export function unaccented(s: string): string {
  return /[^\x00-\x7f]/.test(s) ? s.normalize("NFKD").replace(/\p{M}/gu, "") : s;
}

/**
 * A title made comparable: lower case, accents dropped, "&" as and, the year and the providers' tags set aside,
 * punctuation gone, a leading "the" dropped: "EN - The Matrix (1999) 4K" and "The Matrix" alike.
 */
export function compKey(name: string): string {
  let n = unaccented(displayName(name)).toLowerCase().replace(/&/g, " and ");
  n = n.replace(/[\[(]?(?:19|20)\d{2}[\])]?/g, " ");
  const words = n.split(/[^a-z0-9]+/).filter((w) => w && !PICTURE_WORDS.has(w));
  let out = words.join(" ");
  if (out.startsWith("the ")) out = out.slice(4);
  return out;
}

/** compKey with its spaces gone and apostrophes dropped ("Ocean's" and "Oceans" alike); a title that is only a year kept. */
export function squash(title: string): string {
  const t = (title ?? "").replace(/['’]/g, "");
  const k = compKey(t).replace(/ /g, "");
  return k || t.toLowerCase().replace(/[^a-z0-9]+/g, "");
}

export function sameTitle(a: string, b: string): boolean {
  const k = squash(a);
  return !!k && k === squash(b);
}

/** A name as the search reads it: lower case, accents and punctuation gone. */
export function searchable(s: string): string {
  return unaccented(s ?? "")
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, " ")
    .trim();
}

function words(s: string): string[] {
  return (s ?? "").toLowerCase().split(/[^\p{L}\p{N}]+/u).filter(Boolean);
}

/** The pictures a name can say it has, best last. */
export const PICTURE_SD = 1;
export const PICTURE_720 = 2;
export const PICTURE_1080 = 3;
export const PICTURE_4K = 4;

/** The picture a name says ("Dune (2021) 4K", "[UHD] Dune", "Dune 1080p"), else 0. "HD" alone says no lines. */
export function pictureOf(name: string): number {
  let best = 0;
  for (const t of words(name)) {
    if (["4k", "uhd", "2160p", "2160", "4kuhd", "uhd4k"].includes(t)) best = Math.max(best, PICTURE_4K);
    else if (["1080p", "1080", "fhd", "fullhd"].includes(t)) best = Math.max(best, PICTURE_1080);
    else if (["720p", "720"].includes(t)) best = Math.max(best, PICTURE_720);
    else if (["sd", "480p", "576p"].includes(t)) best = Math.max(best, PICTURE_SD);
  }
  return best;
}

export function pictureName(p: number): string {
  return p === PICTURE_4K ? "4K" : p === PICTURE_1080 ? "1080p" : p === PICTURE_720 ? "720p" : p === PICTURE_SD ? "SD" : "";
}

/** A file's kind from its name or address ("MKV", "MP4"), or "" for a stream or none. */
export function kindOf(s: string): string {
  let u = (s ?? "").trim().toLowerCase();
  const q = u.indexOf("?");
  if (q >= 0) u = u.slice(0, q);
  const dot = u.lastIndexOf(".");
  const slash = u.lastIndexOf("/");
  const ext = dot < 0 ? (slash < 0 ? u : "") : dot < slash ? "" : u.slice(dot + 1);
  return ["mkv", "mp4", "avi", "ts", "m4v", "mov", "webm", "m3u8"].includes(ext) ? ext.toUpperCase() : "";
}

function norm(s: string): string {
  return " " + (s ?? "").toLowerCase().replace(/[._\-\[\]()]+/g, " ") + " ";
}

/** The HDR a name says ("Dolby Vision", "HDR10+", "HDR10", "HLG", "HDR"), or "". */
export function hdr(name: string): string {
  const n = norm(name);
  if (/ (dv|dovi|dolby ?vision) /.test(n)) return "Dolby Vision";
  if (/ hdr10(\+|plus) /.test(n)) return "HDR10+";
  if (/ hdr10 /.test(n)) return "HDR10";
  if (/ hlg /.test(n)) return "HLG";
  if (/ hdr /.test(n)) return "HDR";
  return "";
}

/** The sound a name says ("Dolby Atmos", "TrueHD 7.1", "DTS-HD 5.1", "Dolby Digital+ 5.1", "5.1"), or "". */
export function audio(name: string): string {
  const n = norm(name);
  if (/ atmos /.test(n)) return "Dolby Atmos";
  const ch = / (7 1|7\.1) /.test(n) ? "7.1" : / (5 1|5\.1) /.test(n) ? "5.1" : "";
  let kind = "";
  if (/ dts ?x /.test(n)) kind = "DTS:X";
  else if (/ dts ?hd /.test(n)) kind = "DTS-HD";
  else if (/ truehd /.test(n)) kind = "TrueHD";
  else if (/ (ddp|dd\+|eac3|e ac3) /.test(n)) kind = "Dolby Digital+";
  else if (/ (dd|ac3) /.test(n)) kind = "Dolby Digital";
  else if (/ dts /.test(n)) kind = "DTS";
  else if (/ aac /.test(n)) kind = "AAC";
  return kind ? (ch ? `${kind} ${ch}` : kind) : ch;
}

const EPISODE = /^(.*?)[\s._-]*S(\d{1,2})\s?E(\d{1,3})[\s._:-]*(.*)$/i;
const EPISODE_X = /^(.*?)[\s._-]*(\d{1,2})x(\d{2,3})[\s._:-]*(.*)$/i;

/** "Show - S01E02 - Pilot" as "Pilot"; a title that is only its number as "". */
export function episodeTitle(raw: string, show: string): string {
  let t = (raw ?? "").trim();
  const m = EPISODE.exec(t) ?? EPISODE_X.exec(t);
  if (m) t = m[4].trim();
  if (show && t.toLowerCase().startsWith(show.toLowerCase())) t = t.slice(show.length);
  t = t.replace(/^[\s:._-]+/, "");
  if (/^(episode|ep\.?)\s*\d+$/i.test(t)) return "";
  return t;
}

/** An M3U entry's series name, season and number ("Show (2020) S01 E02", "Show 1x02"), or null when it isn't one. */
export function m3uEpisode(name: string): { show: string; season: number; number: number; title: string } | null {
  const m = EPISODE.exec(name ?? "") ?? EPISODE_X.exec(name ?? "");
  if (!m || !m[1].trim()) return null;
  return { show: displayName(m[1].replace(/[\s:._-]+$/, "")), season: +m[2], number: +m[3], title: m[4].trim() };
}

// ---- release names (TorBox's files) ---------------------------------------------------------------------------------

export interface Release {
  title: string;
  year: number;
  season: number;
  episode: number;
}

const SXE = /\bS(\d{1,2})\s?E(\d{1,3})(?!\d)/i;
const NXN = /\b(\d{1,2})x(\d{2,3})\b/i;
const SEASON = /\b(?:S(\d{1,2})|Season\s?(\d{1,2}))\b/i;
const EP = /\b(?:E|EP|Episode)\s?(\d{1,3})\b/i;
const DASHED = /\s-\s(\d{1,3})(?=\s|$)/;
const RYEAR = /(?:^|[\s(\[\-])((?:19|20)\d{2})(?=$|[\s)\]\-])/g;
const TAG =
  /(?:^|[\s\[(])(?:2160p|1080p|1080i|720p|576p|480p|4k|uhd|bluray|blu-ray|bdrip|brrip|web-?dl|webrip|web|hdtv|dvdrip|remux|hdr|x264|x265|h264|h265|hevc|proper|repack)(?=$|[\s\])])/i;
const TAIL = /\s+(?:extended|unrated|uncut|remastered|theatrical|proper|repack|directors cut|imax)\b.*$/i;
const COUNTRY = /\s+(?:US|UK|AU|NZ|CA)$/;
const GROUP = /^\[[^\]]{1,40}\]\s*/;
const VIDEO = /\.(mkv|mp4|m4v|avi|mov|webm|ts|wmv|mpg|mpeg)$/i;

function lastPart(p: string): string {
  const i = Math.max(p.lastIndexOf("/"), p.lastIndexOf("\\"));
  return i >= 0 ? p.slice(i + 1) : p;
}

/**
 * A release name read ("Glass.Harbour.2024.1080p.WEB-DL.mkv", "Show.S02E05.720p.mkv", "Show Season 2", "[Group] Show -
 * 05 (1080p).mkv"): the title up to its year, its season and episode (-1 where none).
 */
export function parseRelease(raw: string, thisYear = new Date().getFullYear()): Release {
  const r: Release = { title: "", year: 0, season: -1, episode: -1 };
  if (!raw) return r;
  let s = lastPart(raw)
    .replace(/\.(mkv|mp4|m4v|avi|mov|webm|ts|wmv|mpg|mpeg|srt)$/i, "")
    .replace(/[._]+/g, " ")
    .replace(/\s+/g, " ")
    .trim();
  let group = false;
  const g = GROUP.exec(s);
  if (g) {
    s = s.slice(g[0].length);
    group = true;
  }
  s = s.replace(/^www\s\S+(?:\s(?:com|org|net|to|io|cc|ws|me|tv|co|uk|nl|mx|in))+\s*-?\s*/i, "");
  let cut = s.length;
  let m: RegExpExecArray | null;
  if ((m = SXE.exec(s))) {
    r.season = +m[1];
    r.episode = +m[2];
    cut = m.index;
  } else if ((m = NXN.exec(s)) && +m[1] <= 30) {
    r.season = +m[1];
    r.episode = +m[2];
    cut = m.index;
  } else if ((m = SEASON.exec(s))) {
    r.season = +(m[1] ?? m[2]);
    cut = m.index;
    const e = EP.exec(s.slice(m.index + m[0].length));
    if (e) r.episode = +e[1];
  } else if ((m = EP.exec(s))) {
    r.episode = +m[1];
    cut = m.index;
  } else if (group && (m = DASHED.exec(s))) {
    r.episode = +m[1];
    cut = m.index;
  }
  const t = TAG.exec(s);
  if (t && t.index < cut) cut = t.index;
  let yearAt = -1;
  for (const y of s.matchAll(RYEAR)) {
    const at = y.index! + y[0].indexOf(y[1]);
    if (at >= cut) break;
    if (at > 0 && +y[1] <= thisYear + 1) {
      r.year = +y[1];
      yearAt = at;
    }
  }
  if (yearAt > 0) cut = yearAt;
  let title = s.slice(0, Math.min(cut, s.length)).replace(/[\s\-\[(]+$/, "").trim();
  title = title.replace(TAIL, "");
  if (r.season >= 0 || r.episode >= 0) title = title.replace(COUNTRY, "");
  r.title = title.replace(/[\s\-]+$/, "").trim();
  return r;
}

const MB = 1024 * 1024;

/** A playable picture file, not a sample, a trailer or a few seconds' extra. */
export function isVideo(name: string, size: number): boolean {
  if (!name || !VIDEO.test(name)) return false;
  const n = " " + name.toLowerCase().replace(/[^a-z0-9]+/g, " ") + " ";
  const sample = n.includes(" sample ") || n.includes(" trailer ");
  if (size <= 0) return !sample;
  return size >= 15 * MB && !(sample && size < 300 * MB);
}

/** Copies in the order offered, best first: picture, then HDR, then surround sound, then size; AVI and the like last. */
export function compareCopies(
  a: { kind: string; picture: number; hdr: string; sound: string; size: number },
  b: { kind: string; picture: number; hdr: string; sound: string; size: number },
): number {
  const odd = (k: string) => (["AVI", "WMV", "MPG", "MPEG"].includes(k) ? 1 : 0);
  return (
    odd(a.kind) - odd(b.kind) ||
    b.picture - a.picture ||
    (b.hdr ? 1 : 0) - (a.hdr ? 1 : 0) ||
    (b.sound && b.sound !== "Stereo" ? 1 : 0) - (a.sound && a.sound !== "Stereo" ? 1 : 0) ||
    b.size - a.size
  );
}
