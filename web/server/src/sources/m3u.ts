/**
 * An M3U or M3U8 playlist, read as the TV app reads it (tvapp engine/M3u.java): the #EXTM3U header's guide address
 * (url-tvg, x-tvg-url or tvg-url), each #EXTINF's attributes in any order (tvg-id, tvg-name, tvg-logo, group-title,
 * tvg-chno) and its title after the first comma outside quotes, #EXTGRP, and #EXTVLCOPT's user agent and referrer.
 * Catch-up from catchup (or catchup-type), catchup-days and catchup-source, on the entry or on #EXTM3U for every entry.
 * Only live channels are kept as channels: films and series (a /movie/ or /series/ path, a video file, or a tvg-type
 * other than live) are kept apart in `vod`, for the Movies and Shows screens to come.
 */

import type { StreamKind } from "../../../shared/types";

/** A channel as the server holds it (with its stream address: never sent to the UI). */
export interface Channel {
  key: string;
  name: string;
  group: string;
  logo: string;
  url: string;
  tvgId: string;
  userAgent: string;
  referrer: string;
  /** The playlist's own number (tvg-chno, Xtream's num), 0 when it gives none. */
  number: number;
  catchup: string;
  catchupSource: string;
  archiveDays: number;
  /** Another address of the same stream (Xtream: the .m3u8 of a .ts channel), or "". */
  altUrl: string;
  /** Xtream: the server's time zone, for its archive's addresses (live/catchup.ts). */
  zone?: string;
  /** The playlist it came from ("p0" the first; live/sources.ts). */
  playlist?: string;
  /** Another playlist's copy of a channel listed already: kept as that channel's backup, not listed itself. */
  backupOf?: string;
}

/** A film or episode met in the playlist (name, address, group, user agent, referrer, tvg-type, poster). */
export interface VodEntry {
  name: string;
  url: string;
  group: string;
  userAgent: string;
  referrer: string;
  type: string;
  poster: string;
}

export interface M3uResult {
  channels: Channel[];
  /** The guide's address from the header, or "". */
  guideUrl: string;
  /** Entries left out as films or series. */
  skipped: number;
  vod: VodEntry[];
}

const CATCHUP = ["catchup", "catchup-type", "catchup-days", "catchup-source", "timeshift", "tvg-rec"];

export function parseM3u(text: string): M3uResult {
  const r: M3uResult = { channels: [], guideUrl: "", skipped: 0, vod: [] };
  let attrs: Record<string, string> | null = null;
  let title: string | null = null;
  let group: string | null = null;
  let ua: string | null = null;
  let ref: string | null = null;
  const seen = new Map<string, number>();
  const head: Record<string, string> = {};
  if (text.charCodeAt(0) === 0xfeff) text = text.slice(1);
  for (const raw of text.split(/\r?\n|\r/)) {
    const line = raw.trim();
    if (!line) continue;
    if (line.startsWith("#")) {
      const upper = line.slice(0, 12).toUpperCase();
      if (upper.startsWith("#EXTM3U")) {
        const h = attributes(line.slice(7), null);
        const g = h["url-tvg"] ?? h["x-tvg-url"] ?? h["tvg-url"];
        if (g && g.trim()) r.guideUrl = g.split(",")[0].trim();
        for (const k of CATCHUP) if (k in h) head[k] = h[k];
      } else if (upper.startsWith("#EXTINF")) {
        const colon = line.indexOf(":");
        const t: [string | null] = [null];
        attrs = attributes(colon < 0 ? "" : line.slice(colon + 1), t);
        title = t[0];
      } else if (upper.startsWith("#EXTGRP")) {
        const colon = line.indexOf(":");
        if (colon > 0) group = line.slice(colon + 1).trim();
      } else if (upper.startsWith("#EXTVLCOPT")) {
        const colon = line.indexOf(":");
        const opt = colon < 0 ? "" : line.slice(colon + 1).trim();
        const eq = opt.indexOf("=");
        if (eq > 0) {
          const k = opt.slice(0, eq).trim().toLowerCase();
          const v = opt.slice(eq + 1).trim();
          if (k === "http-user-agent") ua = v;
          else if (k === "http-referrer" || k === "http-referer") ref = v;
        }
      }
      continue;
    }
    // The stream's address: the entry is complete.
    const url = line;
    const a = attrs ?? {};
    let name = title && title.trim() ? title.trim() : a["tvg-name"];
    if (!name || !name.trim()) name = tail(url);
    name = name.trim();
    let g = a["group-title"];
    if (!g) g = group ?? "";
    const agent = ua ?? a["user-agent"] ?? "";
    if (isVod(url, a["tvg-type"])) {
      r.skipped++;
      r.vod.push({
        name,
        url,
        group: g.trim(),
        userAgent: agent,
        referrer: ref ?? "",
        type: a["tvg-type"] ?? "",
        poster: a["tvg-logo"] ?? "",
      });
    } else {
      const id = (a["tvg-id"] ?? "").trim();
      let key = id + "|" + name;
      const n = seen.get(key);
      seen.set(key, n === undefined ? 1 : n + 1);
      if (n !== undefined) key = key + "#" + (n + 1);
      const kind = pick(a, head, "catchup", "catchup-type");
      const days = number(pick(a, head, "catchup-days", null) ?? pick(a, head, "timeshift", null));
      const archived = !!kind || !!pick(a, head, "tvg-rec", null);
      r.channels.push({
        key,
        name,
        group: g.trim(),
        logo: a["tvg-logo"] ?? "",
        url,
        tvgId: id,
        userAgent: agent,
        referrer: ref ?? "",
        number: number(a["tvg-chno"]),
        catchup: archived ? kind || "default" : "",
        catchupSource: archived ? pick(a, head, "catchup-source", null) ?? "" : "",
        archiveDays: archived ? Math.max(days, 0) : 0,
        altUrl: "",
      });
    }
    attrs = null;
    title = null;
    group = null;
    ua = null;
    ref = null;
  }
  return r;
}

/**
 * The attributes of an #EXTINF (after its colon) or #EXTM3U line: key="value" pairs (or 'value', or bare values) in
 * any order, after the duration. title[0] gets what follows the first comma outside quotes.
 */
export function attributes(s: string, title: [string | null] | null): Record<string, string> {
  const out: Record<string, string> = {};
  let i = 0;
  const n = s.length;
  // The duration (-1 or 0 for live): up to the first space or comma.
  while (title && i < n && s[i] !== " " && s[i] !== "," && s[i] !== "\t") i++;
  while (i < n) {
    const ch = s[i];
    if (ch === " " || ch === "\t") {
      i++;
      continue;
    }
    if (ch === ",") {
      if (title) title[0] = s.slice(i + 1);
      return out;
    }
    const keyStart = i;
    while (i < n && s[i] !== "=" && s[i] !== " " && s[i] !== ",") i++;
    const key = s.slice(keyStart, i).trim().toLowerCase();
    if (i < n && s[i] === "=") {
      i++;
      let value: string;
      if (i < n && (s[i] === '"' || s[i] === "'")) {
        const q = s[i++];
        let end = s.indexOf(q, i);
        if (end < 0) end = n;
        value = s.slice(i, end);
        i = Math.min(n, end + 1);
      } else {
        const vs = i;
        while (i < n && s[i] !== " " && s[i] !== ",") i++;
        value = s.slice(vs, i);
      }
      if (key) out[key] = value;
    }
  }
  if (title && title[0] === null) title[0] = "";
  return out;
}

/** A film or series rather than a live channel. */
export function isVod(url: string, type: string | undefined): boolean {
  if (type && type.toLowerCase() !== "live" && type.toLowerCase() !== "stream") return true;
  const u = url.toLowerCase();
  const q = u.indexOf("?");
  const path = q < 0 ? u : u.slice(0, q);
  if (path.includes("/movie/") || path.includes("/movies/") || path.includes("/series/")) return true;
  return /\.(mp4|mkv|avi|mov|wmv|m4v)$/.test(path);
}

/** How a stream address is played in a browser: HLS for .m3u8, a plain file for a video file, MPEG-TS otherwise. */
export function streamKind(url: string): StreamKind {
  const u = url.toLowerCase();
  const q = u.indexOf("?");
  const path = q < 0 ? u : u.slice(0, q);
  if (path.endsWith(".m3u8") || path.endsWith(".m3u") || u.includes("output=hls") || u.includes("output=m3u8")) return "hls";
  if (/\.(mp4|mkv|webm|mov|m4v)$/.test(path)) return "file";
  return "ts";
}

function pick(entry: Record<string, string>, head: Record<string, string>, name: string, other: string | null): string | null {
  const blank = (v: string | undefined) => v === undefined || !v.trim();
  let v = entry[name];
  if (blank(v) && other) v = entry[other];
  if (!blank(v)) return v;
  v = head[name];
  if (blank(v) && other) v = head[other];
  return blank(v) ? null : v;
}

function tail(url: string): string {
  let u = url;
  const q = u.indexOf("?");
  if (q >= 0) u = u.slice(0, q);
  const s = u.lastIndexOf("/");
  return s >= 0 && s < u.length - 1 ? u.slice(s + 1) : u;
}

export function number(s: string | null | undefined): number {
  if (s === null || s === undefined) return 0;
  const n = parseInt(String(s).trim(), 10);
  return Number.isFinite(n) && String(n) === String(s).trim() ? n : 0;
}
