/**
 * The names the family's devices give the shared things (phone/tvhome-phone/SYNC.md), as tvapp sync/SyncKeys.java has
 * them, so a playlist, a channel or a film is the same item here as on the phone and on Homefield TV.
 */

import crypto from "node:crypto";

function hex(s: string, bytes: number): string {
  return crypto.createHash("sha256").update(s, "utf8").digest("hex").slice(0, bytes * 2);
}

/** A server's address as the key reads it: lower case, without the scheme and the slash at its end. */
export function base(server: string | undefined): string {
  let s = (server ?? "").trim().toLowerCase();
  const scheme = s.indexOf("://");
  if (scheme >= 0) s = s.slice(scheme + 3);
  while (s.endsWith("/")) s = s.slice(0, -1);
  return s;
}

/**
 * A playlist's key: "pl:" and 24 hex digits of a hash of its kind and where it is (an M3U playlist's address, an Xtream
 * account's server and user name), never its password.
 */
export function playlistKey(kind: string, m3u: string, server: string, user: string): string {
  const what = kind === "xtream" ? `xtream\n${base(server)}\n${(user ?? "").trim()}` : `m3u\n${(m3u ?? "").trim()}`;
  return "pl:" + hex(what, 12);
}

/** A film's or series' name as a key ("EN - Dune: Part Two (2024) 4K" → "dune part two"). */
export function titleKey(name: string): string {
  let s = (name ?? "").toLowerCase();
  s = s.replace(/^\s*[[(|]?\s*[a-z]{2,3}\s*[\])|:-]+\s+/, " ");
  s = s.replace(/[[(][^\])]*[\])]/g, " ");
  s = s.replace(/\b(19|20)\d{2}\b/g, " ");
  s = s.replace(/\b(4k|uhd|fhd|hd|sd|hdr10\+?|hdr|dv|dovi|atmos|2160p|1080p|720p|480p|x264|x265|hevc|multi|sub|dub)\b/g, " ");
  return s.replace(/[^a-z0-9]+/g, " ").trim().replace(/\s+/g, " ");
}

/** Data written the same way every time (object keys in order), for telling whether an item's data changed. */
export function canonical(v: unknown): string {
  if (v === null || v === undefined) return "null";
  if (Array.isArray(v)) return "[" + v.map(canonical).join(",") + "]";
  if (typeof v === "object") {
    const o = v as Record<string, unknown>;
    return "{" + Object.keys(o).sort().map((k) => JSON.stringify(k) + ":" + canonical(o[k])).join(",") + "}";
  }
  return JSON.stringify(v);
}

export function fingerprint(v: unknown): string {
  return hex(canonical(v), 16);
}
