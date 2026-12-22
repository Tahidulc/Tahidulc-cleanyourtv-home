/**
 * A small read-only HTTP server for the home network: the manifest, the plates and the pose cut-outs of the out
 * folder, with CORS for GET. One write: POST /hooks/fixture regenerates one fixture now, only with the header
 * x-poster-token equal to POSTER_WEBHOOK_TOKEN (refused while that variable is unset).
 */
import { createHash, timingSafeEqual } from "node:crypto";
import { createReadStream } from "node:fs";
import { stat } from "node:fs/promises";
import { createServer, type IncomingMessage, type Server, type ServerResponse } from "node:http";
import { extname, resolve, sep } from "node:path";
import { CACHE_IMMUTABLE, CACHE_MANIFEST, CACHE_POSES } from "./store/storage.js";
import type { Logger } from "./types.js";
import { silentLogger } from "./types.js";

export const CONTENT_TYPES: Record<string, string> = {
  ".json": "application/json; charset=utf-8",
  ".webp": "image/webp",
  ".png": "image/png",
  ".jpg": "image/jpeg",
  ".jpeg": "image/jpeg",
};

export interface ServeOptions {
  root: string;
  /** POSTER_WEBHOOK_TOKEN; unset = the webhook is refused. */
  token?: string;
  /** Regenerates one fixture (league code or ESPN league, ESPN event id). */
  onFixture?: (league: string, fixtureId: string) => Promise<unknown>;
  log?: Logger;
  /** Most queued webhook runs (default 20). */
  maxQueue?: number;
}

const MAX_BODY = 4096;
const FIXTURE_ID = /^[A-Za-z0-9_-]{1,40}$/;
const LEAGUE = /^[A-Za-z0-9._-]{1,40}$/;

function digest(s: string): Buffer {
  return createHash("sha256").update(s, "utf8").digest();
}

/** Constant-time token check (both sides hashed, so their lengths do not leak). */
export function tokenMatches(expected: string | undefined, given: string | string[] | undefined): boolean {
  if (!expected || typeof given !== "string" || !given) return false;
  return timingSafeEqual(digest(expected), digest(given));
}

/** The file a URL path names under root, or null: no dot segments (.cache, .tmp), no traversal, known types only. */
export function resolveServedPath(root: string, urlPath: string): string | null {
  let path: string;
  try {
    path = decodeURIComponent(urlPath.split("?")[0] ?? "");
  } catch {
    return null;
  }
  if (path.includes("\0") || path.includes("\\")) return null;
  const parts = path.split("/").filter(Boolean);
  if (parts.length === 0 || parts.some((p) => p.startsWith(".") || p.includes(".tmp-"))) return null;
  if (!CONTENT_TYPES[extname(parts[parts.length - 1]!).toLowerCase()]) return null;
  const base = resolve(root);
  const abs = resolve(base, ...parts);
  return abs.startsWith(base + sep) ? abs : null;
}

export function cacheControlFor(relPath: string): string {
  if (relPath === "posters_manifest.json") return CACHE_MANIFEST;
  if (relPath.startsWith("poses/")) return CACHE_POSES;
  return CACHE_IMMUTABLE;
}

function cors(res: ServerResponse): void {
  res.setHeader("Access-Control-Allow-Origin", "*");
  res.setHeader("Access-Control-Allow-Methods", "GET, HEAD, OPTIONS");
  res.setHeader("Access-Control-Allow-Headers", "content-type, if-none-match");
  res.setHeader("X-Content-Type-Options", "nosniff");
}

function send(res: ServerResponse, status: number, body: unknown): void {
  const text = typeof body === "string" ? body : JSON.stringify(body);
  res.writeHead(status, { "Content-Type": typeof body === "string" ? "text/plain; charset=utf-8" : "application/json; charset=utf-8", "Cache-Control": "no-store" });
  res.end(text);
}

function readBody(req: IncomingMessage): Promise<string> {
  return new Promise((ok, fail) => {
    const chunks: Buffer[] = [];
    let size = 0;
    req.on("data", (c: Buffer) => {
      size += c.length;
      if (size > MAX_BODY) {
        fail(new Error("body too large"));
        req.destroy();
        return;
      }
      chunks.push(c);
    });
    req.on("end", () => ok(Buffer.concat(chunks).toString("utf8")));
    req.on("error", fail);
  });
}

/** Runs webhook jobs one at a time (the manifest has one writer). */
export class SerialQueue {
  private tail: Promise<unknown> = Promise.resolve();
  pending = 0;

  run<T>(job: () => Promise<T>): Promise<T> {
    this.pending++;
    const next = this.tail.then(job, job);
    this.tail = next.then(
      () => undefined,
      () => undefined,
    );
    return next.finally(() => {
      this.pending--;
    });
  }
}

export function createPosterServer(opts: ServeOptions, queue: SerialQueue = new SerialQueue()): Server {
  const log = opts.log ?? silentLogger;
  const root = resolve(opts.root);
  const maxQueue = opts.maxQueue ?? 20;

  async function hook(req: IncomingMessage, res: ServerResponse, url: URL): Promise<void> {
    if (!opts.token) return send(res, 503, { error: "webhook disabled: set POSTER_WEBHOOK_TOKEN on the server" });
    if (!tokenMatches(opts.token, req.headers["x-poster-token"])) return send(res, 401, { error: "bad or missing x-poster-token" });
    if (!opts.onFixture) return send(res, 503, { error: "webhook not available" });
    let body: { league?: unknown; fixtureId?: unknown };
    try {
      body = JSON.parse(await readBody(req)) as typeof body;
    } catch {
      return send(res, 400, { error: "send JSON {\"league\": \"PL\", \"fixtureId\": \"<espn event id>\"}" });
    }
    const league = typeof body.league === "string" ? body.league.trim() : "";
    const fixtureId = typeof body.fixtureId === "string" || typeof body.fixtureId === "number" ? String(body.fixtureId).trim() : "";
    if (!LEAGUE.test(league) || !FIXTURE_ID.test(fixtureId)) return send(res, 400, { error: "league and fixtureId are required" });
    if (queue.pending >= maxQueue) return send(res, 429, { error: "too many queued runs" });
    log.info(`webhook: regenerate ${league} ${fixtureId}`);
    const job = queue.run(() => opts.onFixture!(league, fixtureId));
    if (url.searchParams.get("wait") === "1") {
      try {
        return send(res, 200, { ok: true, league, fixtureId, result: await job });
      } catch (e) {
        return send(res, 502, { ok: false, error: (e as Error).message });
      }
    }
    job.catch((e: Error) => log.warn(`webhook ${league} ${fixtureId}: ${e.message}`));
    return send(res, 202, { queued: true, league, fixtureId });
  }

  async function file(req: IncomingMessage, res: ServerResponse, url: URL): Promise<void> {
    if (url.pathname === "/") return send(res, 200, "poster-worker: GET /posters_manifest.json\n");
    const abs = resolveServedPath(root, url.pathname);
    if (!abs) return send(res, 404, { error: "not found" });
    let info;
    try {
      info = await stat(abs);
    } catch {
      return send(res, 404, { error: "not found" });
    }
    if (!info.isFile()) return send(res, 404, { error: "not found" });
    const rel = abs.slice(root.length + 1).split(sep).join("/");
    const etag = `"${info.size.toString(16)}-${Math.floor(info.mtimeMs).toString(16)}"`;
    res.setHeader("ETag", etag);
    res.setHeader("Last-Modified", info.mtime.toUTCString());
    res.setHeader("Cache-Control", cacheControlFor(rel));
    if (req.headers["if-none-match"] === etag) {
      res.writeHead(304);
      res.end();
      return;
    }
    res.writeHead(200, { "Content-Type": CONTENT_TYPES[extname(abs).toLowerCase()]!, "Content-Length": info.size });
    if (req.method === "HEAD") {
      res.end();
      return;
    }
    createReadStream(abs)
      .on("error", () => res.destroy())
      .pipe(res);
  }

  return createServer((req, res) => {
    cors(res);
    const url = new URL(req.url ?? "/", "http://poster-worker.local");
    const done = (p: Promise<void>) =>
      p.catch((e: Error) => {
        log.warn(`serve: ${e.message}`);
        if (!res.headersSent) send(res, 500, { error: "server error" });
        else res.destroy();
      });
    if (req.method === "OPTIONS") {
      res.writeHead(204);
      res.end();
      return;
    }
    if (url.pathname === "/hooks/fixture") {
      if (req.method !== "POST") return send(res, 405, { error: "POST only" });
      return void done(hook(req, res, url));
    }
    if (req.method !== "GET" && req.method !== "HEAD") return send(res, 405, { error: "read-only" });
    return void done(file(req, res, url));
  });
}

/** "6h", "30m", "1d", "90s" -> milliseconds (null when unreadable). */
export function parseEvery(s: string | undefined): number | null {
  if (!s) return null;
  const m = /^(\d+(?:\.\d+)?)\s*(s|m|h|d)$/i.exec(s.trim());
  if (!m) return null;
  const n = Number(m[1]);
  const unit = { s: 1_000, m: 60_000, h: 3_600_000, d: 86_400_000 }[m[2]!.toLowerCase() as "s" | "m" | "h" | "d"];
  return Number.isFinite(n) && n > 0 ? Math.round(n * unit) : null;
}
