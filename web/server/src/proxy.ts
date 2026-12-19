/**
 * The upstream proxy. Browsers refuse to read most IPTV, guide and sports addresses from another origin, so the UI
 * reads them through here: GET /proxy?url=<http(s) address>[&ch=<channel key>] and GET /api/stream/<key>. Responses
 * are streamed as they arrive (a live MPEG-TS stream never ends), Range is passed on (seeking in a film), redirects are
 * followed, and an HLS playlist is rewritten so its segments, keys and variant playlists come through here too.
 *
 * Only http and https are fetched. The server binds to 127.0.0.1 by default and server.ts refuses requests from other
 * sites (Sec-Fetch-Site) and other host names (DNS rebinding), so the proxy is not an open relay for web pages.
 */

import crypto from "node:crypto";
import type { IncomingMessage, ServerResponse } from "node:http";
import { Readable } from "node:stream";
import { redact } from "./redact";
import { AGENT } from "./upstream";

export interface ProxyOptions {
  userAgent?: string;
  referrer?: string;
  /** Added to rewritten HLS addresses, so their segments are fetched with the same channel's user agent. */
  channelKey?: string;
  /** How long to wait for the upstream's headers. */
  headerTimeoutMs?: number;
}

const PASS_HEADERS = ["content-type", "content-range", "accept-ranges", "last-modified", "etag", "cache-control", "expires"];

export function isHttpUrl(u: string): boolean {
  try {
    const p = new URL(u);
    return p.protocol === "http:" || p.protocol === "https:";
  } catch {
    return false;
  }
}

export function isHlsPlaylist(url: string, contentType: string | null): boolean {
  const ct = (contentType ?? "").toLowerCase();
  if (ct.includes("mpegurl")) return true;
  try {
    return new URL(url).pathname.toLowerCase().endsWith(".m3u8");
  } catch {
    return false;
  }
}

/** This process's key for sealed addresses (a new one at each start: sealed addresses are only good while it runs). */
const SEAL_KEY = crypto.randomBytes(32);

/**
 * An address sealed (AES-256-GCM) so the UI can ask for it without seeing it: an HLS playlist's segments often carry
 * the Xtream login in their path, and the login never goes to the UI.
 */
export function seal(abs: string): string {
  const iv = crypto.randomBytes(12);
  const c = crypto.createCipheriv("aes-256-gcm", SEAL_KEY, iv);
  const body = Buffer.concat([c.update(abs, "utf8"), c.final()]);
  return Buffer.concat([iv, c.getAuthTag(), body]).toString("base64url");
}

/** A sealed address opened, or null when it isn't one of this process's. */
export function unseal(token: string): string | null {
  try {
    const b = Buffer.from(token, "base64url");
    const d = crypto.createDecipheriv("aes-256-gcm", SEAL_KEY, b.subarray(0, 12));
    d.setAuthTag(b.subarray(12, 28));
    return Buffer.concat([d.update(b.subarray(28)), d.final()]).toString("utf8");
  } catch {
    return null;
  }
}

/** Where the UI fetches an upstream address through the proxy: in plain (url=) or sealed (s=, for a login's). */
export function proxied(abs: string, channelKey?: string, sealed = false): string {
  const ch = channelKey ? "&ch=" + encodeURIComponent(channelKey) : "";
  return (sealed ? "/proxy?s=" + seal(abs) : "/proxy?url=" + encodeURIComponent(abs)) + ch;
}

/**
 * An HLS playlist with every address in it (segments, variant playlists, URI="..." of keys and maps) made proxied;
 * sealed when the playlist is a channel's (its addresses may hold the login).
 */
export function rewriteHls(body: string, playlistUrl: string, channelKey?: string, sealed = !!channelKey): string {
  const abs = (u: string) => {
    try {
      return proxied(new URL(u, playlistUrl).toString(), channelKey, sealed);
    } catch {
      return u;
    }
  };
  return body
    .split(/\r?\n/)
    .map((line) => {
      const t = line.trim();
      if (!t) return line;
      if (t.startsWith("#")) return line.replace(/URI="([^"]+)"/g, (_m, u) => `URI="${abs(u)}"`);
      return abs(t);
    })
    .join("\n");
}

export async function proxyTo(req: IncomingMessage, res: ServerResponse, url: string, o: ProxyOptions = {}): Promise<void> {
  if (!isHttpUrl(url)) {
    res.writeHead(400, { "content-type": "text/plain" }).end("Only http:// and https:// addresses");
    return;
  }
  if (req.method !== "GET" && req.method !== "HEAD") {
    res.writeHead(405).end();
    return;
  }
  const ac = new AbortController();
  const onClose = () => ac.abort();
  res.on("close", onClose);
  const headers: Record<string, string> = { "User-Agent": o.userAgent || AGENT, Accept: "*/*" };
  if (o.referrer) headers.Referer = o.referrer;
  if (typeof req.headers.range === "string") headers.Range = req.headers.range;
  const timer = setTimeout(() => ac.abort(), o.headerTimeoutMs ?? 20_000);
  let up: Response;
  try {
    up = await fetch(url, { method: req.method, headers, redirect: "follow", signal: ac.signal });
  } catch (e) {
    clearTimeout(timer);
    res.off("close", onClose);
    if (!res.headersSent && !res.destroyed) {
      const why = (e as Error & { cause?: { code?: string } }).cause?.code ?? (e as Error).name;
      res.writeHead(502, { "content-type": "text/plain" }).end(redact(`Couldn't reach ${url}: ${why}`));
    }
    return;
  }
  clearTimeout(timer);
  const finalUrl = up.url || url;
  const out: Record<string, string> = { "x-content-type-options": "nosniff" };
  for (const h of PASS_HEADERS) {
    const v = up.headers.get(h);
    if (v) out[h] = v;
  }
  if (up.ok && req.method === "GET" && isHlsPlaylist(finalUrl, up.headers.get("content-type"))) {
    const text = await up.text().catch(() => "");
    // A ".m3u8" that is really a TS stream (some providers): pass the bytes through as they are.
    if (text.trimStart().startsWith("#EXTM3U")) {
      const body = rewriteHls(text, finalUrl, o.channelKey);
      res.writeHead(200, { ...out, "content-type": "application/vnd.apple.mpegurl", "cache-control": "no-cache" });
      res.end(body);
      return;
    }
    res.writeHead(up.status, out);
    res.end(text);
    return;
  }
  // fetch unpacks gzip/br bodies: the upstream's content-length is then not ours.
  const len = up.headers.get("content-length");
  if (len && !up.headers.get("content-encoding")) out["content-length"] = len;
  res.writeHead(up.status, out);
  if (!up.body || req.method === "HEAD") {
    res.end();
    return;
  }
  const body = Readable.fromWeb(up.body as any);
  body.on("error", () => res.destroy());
  body.pipe(res);
}
