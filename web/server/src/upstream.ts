/**
 * Fetching from the provider and the rest of the internet: Node's own fetch, following redirects, with a timeout, the
 * channel's user agent and referrer when it has them, and a gzip'd body (an .xml.gz guide) unpacked whatever its
 * headers say. Errors come back in plain words with logins taken out (redact).
 */

import { PassThrough, Readable } from "node:stream";
import zlib from "node:zlib";
import { redact } from "./redact";

export const AGENT = "Homefield/0.1";

export interface FetchOptions {
  userAgent?: string;
  referrer?: string;
  headers?: Record<string, string>;
  timeoutMs?: number;
  signal?: AbortSignal;
}

export async function get(url: string, o: FetchOptions = {}): Promise<Response> {
  if (!/^https?:\/\//i.test(url)) throw new Error("Only http:// and https:// addresses can be read");
  const headers: Record<string, string> = { "User-Agent": o.userAgent || AGENT, ...(o.headers ?? {}) };
  if (o.referrer) headers.Referer = o.referrer;
  const timeout = AbortSignal.timeout(o.timeoutMs ?? 30_000);
  const signal = o.signal ? AbortSignal.any([o.signal, timeout]) : timeout;
  try {
    return await fetch(url, { headers, redirect: "follow", signal });
  } catch (e) {
    const err = e as Error & { cause?: { code?: string } };
    const why = err.name === "TimeoutError" ? "it took too long to answer" : err.cause?.code ?? err.message;
    throw new Error(redact(`Couldn't reach ${url}: ${why}`));
  }
}

/** The body as text (a 4xx/5xx is an Error). */
export async function text(url: string, o: FetchOptions = {}): Promise<string> {
  const r = await get(url, o);
  if (!r.ok) throw new Error(redact(`${url} answered ${r.status}`));
  const body = await readAll(r);
  return body.toString("utf8");
}

export async function json(url: string, o: FetchOptions = {}): Promise<unknown> {
  const t = await text(url, o);
  try {
    return JSON.parse(t);
  } catch {
    throw new Error("That server didn't answer as Xtream Codes does");
  }
}

/** The whole body, unpacked when it is gzip. */
export async function readAll(r: Response): Promise<Buffer> {
  const buf = Buffer.from(await r.arrayBuffer());
  return buf.length > 2 && buf[0] === 0x1f && buf[1] === 0x8b ? zlib.gunzipSync(buf) : buf;
}

/** The body as a stream, unpacked when it starts as gzip does. */
export function bodyStream(r: Response): Readable {
  if (!r.body) return Readable.from([]);
  return maybeGunzip(Readable.fromWeb(r.body as any));
}

/** A stream of bytes, unpacked when its first bytes are gzip's (1f 8b). */
export function maybeGunzip(src: Readable): Readable {
  const out = new PassThrough();
  let started = false;
  src.once("data", (chunk: Buffer) => {
    started = true;
    src.pause();
    if (chunk.length >= 2 && chunk[0] === 0x1f && chunk[1] === 0x8b) {
      const gz = zlib.createGunzip();
      gz.on("error", (e) => out.destroy(e));
      gz.pipe(out);
      gz.write(chunk);
      src.pipe(gz);
    } else {
      out.write(chunk);
      src.pipe(out);
    }
    src.resume();
  });
  src.once("end", () => {
    if (!started) out.end();
  });
  src.on("error", (e) => out.destroy(e));
  return out;
}
