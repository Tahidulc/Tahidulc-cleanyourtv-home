/**
 * Xtream Codes, as the TV app reads it (tvapp engine/Xtream.java and Library.xtream): the base address from what was
 * typed, the player API's actions, a live stream's address, the guide (xmltv.php), the account's answer (auth, status,
 * allowed output formats, the server's time zone), and the live categories and streams made into channels in the
 * provider's own order. The pure parts are here; fetching is in library.ts. Addresses are made at load time from the
 * login and are never logged.
 */

import type { Channel } from "./m3u";
import { number } from "./m3u";

/** The server as typed, made into a base address: a scheme added when missing, anything after host and port dropped. */
export function base(server: string): string {
  let s = (server ?? "").trim();
  if (!s) return "";
  if (!s.includes("://")) s = "http://" + s;
  const scheme = s.indexOf("://") + 3;
  const slash = s.indexOf("/", scheme);
  if (slash >= 0) s = s.slice(0, slash);
  const q = s.indexOf("?");
  if (q >= 0) s = s.slice(0, q);
  return s;
}

/** Java's URLEncoder: spaces as +. */
function enc(s: string): string {
  return encodeURIComponent(s ?? "")
    .replace(/%20/g, "+")
    .replace(/[!'()~]/g, (c) => "%" + c.charCodeAt(0).toString(16).toUpperCase());
}

/** A path segment: as enc(), with spaces as %20. */
function path(s: string): string {
  return enc(s).replace(/\+/g, "%20");
}

export function api(b: string, user: string, pass: string, action?: string): string {
  const u = `${b}/player_api.php?username=${enc(user)}&password=${enc(pass)}`;
  return action ? `${u}&action=${action}` : u;
}

/** A live stream: base/live/user/pass/id.ext. */
export function stream(b: string, user: string, pass: string, id: string, ext: string): string {
  return `${b}/live/${path(user)}/${path(pass)}/${id}.${ext || "ts"}`;
}

/** A film: base/movie/user/pass/id.ext (for the Movies screen to come). */
export function movie(b: string, user: string, pass: string, id: string, ext: string): string {
  return `${b}/movie/${path(user)}/${path(pass)}/${id}.${ext || "mp4"}`;
}

/** A series' episode: base/series/user/pass/id.ext (for the Shows screen to come). */
export function episode(b: string, user: string, pass: string, id: string, ext: string): string {
  return `${b}/series/${path(user)}/${path(pass)}/${id}.${ext || "mp4"}`;
}

export function xmltv(b: string, user: string, pass: string): string {
  return `${b}/xmltv.php?username=${enc(user)}&password=${enc(pass)}`;
}

/**
 * The format to play live streams in. The TV app prefers HLS when allowed; a browser plays MPEG-TS well through
 * mpegts.js (lower latency, the provider's native format), so TS is preferred here and HLS kept as the fallback.
 */
export function pickFormat(allowed: string[] | undefined): { ext: string; alt: string } {
  const set = new Set((allowed ?? []).map((f) => String(f).trim().toLowerCase()));
  const hls = set.has("m3u8") || set.has("hls");
  if (set.size === 0) return { ext: "ts", alt: "m3u8" };
  if (set.has("ts")) return { ext: "ts", alt: hls ? "m3u8" : "" };
  return { ext: "m3u8", alt: "" };
}

export interface Account {
  formats: string[];
  zone: string;
  status: string;
  expires: number;
}

/** The player API's answer to no action: the account, or an Error in plain words. */
export function account(json: unknown): Account {
  const o = json as { user_info?: Record<string, unknown>; server_info?: Record<string, unknown> } | null;
  const ui = o && typeof o === "object" ? o.user_info : undefined;
  if (!ui || String(ui.auth) !== "1") throw new Error("The login wasn't accepted");
  const status = String(ui.status ?? "Active");
  if (status && status.toLowerCase() !== "active") throw new Error("The account says it is " + status.toLowerCase());
  const f = Array.isArray(ui.allowed_output_formats) ? (ui.allowed_output_formats as unknown[]).map(String) : [];
  const zone = o?.server_info && typeof o.server_info.timezone === "string" ? o.server_info.timezone : "";
  const exp = Number(ui.exp_date ?? 0);
  return { formats: f, zone, status, expires: Number.isFinite(exp) ? exp * 1000 : 0 };
}

/** get_live_categories: id → name, in the provider's order. */
export function categories(json: unknown): Map<string, string> {
  const out = new Map<string, string>();
  if (!Array.isArray(json)) return out;
  for (const o of json) {
    if (o && typeof o === "object") out.set(String((o as any).category_id ?? ""), String((o as any).category_name ?? ""));
  }
  return out;
}

export interface LiveRow {
  id: string;
  name: string;
  icon: string;
  epg: string;
  cat: string;
  num: string;
  archive: string;
  archiveDays: string;
}

/** get_live_streams: the live ones (stream_type live or created_live). */
export function liveRows(json: unknown): LiveRow[] {
  if (!Array.isArray(json)) throw new Error("That server didn't answer as Xtream Codes does");
  const out: LiveRow[] = [];
  for (const o of json as any[]) {
    if (!o || typeof o !== "object") continue;
    const id = o.stream_id === undefined || o.stream_id === null ? "" : String(o.stream_id);
    const type = o.stream_type === undefined || o.stream_type === null ? "live" : String(o.stream_type);
    if (!id || (type && type.toLowerCase() !== "live" && type.toLowerCase() !== "created_live")) continue;
    const s = (v: unknown) => (v === undefined || v === null ? "" : String(v));
    out.push({
      id,
      name: s(o.name),
      icon: s(o.stream_icon),
      epg: s(o.epg_channel_id),
      cat: s(o.category_id),
      num: s(o.num),
      archive: s(o.tv_archive),
      archiveDays: s(o.tv_archive_duration),
    });
  }
  return out;
}

export interface Login {
  base: string;
  user: string;
  pass: string;
}

/**
 * An account's channels, as the provider's own apps list them: categories in get_live_categories' order, and within a
 * category by num when every channel has one (a stable sort: equal nums keep the server's order).
 */
export function channels(rows: LiveRow[], cats: Map<string, string>, login: Login, fmt: { ext: string; alt: string }): Channel[] {
  let out: Channel[] = rows.map((r) => {
    const days = r.archive === "1" ? Math.max(number(r.archiveDays), 0) : 0;
    return {
      key: "x:" + r.id,
      name: r.name,
      group: cats.get(r.cat) ?? "",
      logo: r.icon,
      url: stream(login.base, login.user, login.pass, r.id, fmt.ext),
      tvgId: r.epg,
      userAgent: "",
      referrer: "",
      number: number(r.num),
      catchup: days > 0 ? "xc" : "",
      catchupSource: "",
      archiveDays: days,
      altUrl: fmt.alt ? stream(login.base, login.user, login.pass, r.id, fmt.alt) : "",
    };
  });
  if (cats.size > 0) {
    const rank = new Map<string, number>();
    [...cats.values()].forEach((name, i) => {
      if (!rank.has(name)) rank.set(name, i);
    });
    const big = Number.MAX_SAFE_INTEGER;
    out = out
      .map((c, i) => ({ c, i }))
      .sort((a, b) => (rank.get(a.c.group) ?? big) - (rank.get(b.c.group) ?? big) || a.i - b.i)
      .map((x) => x.c);
  }
  const numbered = out.length > 0 && out.every((c) => c.number > 0);
  if (numbered) {
    // Each category's channels by num; categories stay in place.
    const sorted: Channel[] = [];
    let a = 0;
    while (a < out.length) {
      let b = a + 1;
      while (b < out.length && out[b].group === out[a].group) b++;
      sorted.push(...out.slice(a, b).map((c, i) => ({ c, i })).sort((x, y) => x.c.number - y.c.number || x.i - y.i).map((x) => x.c));
      a = b;
    }
    out = sorted;
  }
  return out;
}

/** An Xtream server's get.php M3U address: its base, user and pass, or null (so it can be read as Xtream). */
export function fromM3uUrl(url: string): Login | null {
  try {
    const u = new URL(url);
    if (!/\/(get|player_api)\.php$/.test(u.pathname)) return null;
    const user = u.searchParams.get("username");
    const pass = u.searchParams.get("password");
    if (!user || !pass) return null;
    return { base: u.origin, user, pass };
  } catch {
    return null;
  }
}
