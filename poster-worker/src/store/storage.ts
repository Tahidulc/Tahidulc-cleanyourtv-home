/**
 * Where plates, pose cut-outs and the manifest go: a local folder (served on the LAN by `posters serve`), or any
 * S3-compatible bucket (AWS S3, Cloudflare R2, Google Cloud Storage via its XML API with HMAC keys).
 */
import { mkdir, readFile, rename, stat, writeFile } from "node:fs/promises";
import { dirname, join, resolve, sep } from "node:path";
import type { FetchLike } from "../types.js";
import { HttpError, withRetry, type Sleep } from "../util/retry.js";
import { EMPTY_SHA256, sha256Hex, signRequest } from "./sigv4.js";

export const CACHE_MANIFEST = "no-cache";
export const CACHE_IMMUTABLE = "public, max-age=31536000, immutable";
export const CACHE_POSES = "private, max-age=3600";

export interface Storage {
  readonly kind: "local" | "s3";
  put(key: string, body: Buffer, contentType: string, cacheControl: string): Promise<void>;
  get(key: string): Promise<Buffer | null>;
  exists(key: string): Promise<boolean>;
  /** The URL apps use: absolute, or relative to the manifest's own URL. */
  url(key: string): string;
  describe(): string;
}

const KEY = /^[A-Za-z0-9][A-Za-z0-9._\-/]*$/;

export function checkKey(key: string): string {
  if (!KEY.test(key) || key.split("/").some((p) => p === ".." || p === "." || p === "")) throw new Error(`bad object key: ${key}`);
  return key;
}

let tmpCounter = 0;

/** Writes go to a temporary file first and are renamed into place, so readers never see half a file. */
export async function atomicWrite(path: string, body: Buffer | string): Promise<void> {
  await mkdir(dirname(path), { recursive: true });
  tmpCounter += 1;
  const tmp = `${path}.tmp-${process.pid}-${tmpCounter}`;
  await writeFile(tmp, body);
  await rename(tmp, path);
}

export class LocalStorage implements Storage {
  readonly kind = "local" as const;
  readonly root: string;
  private readonly baseUrl: string;

  constructor(root: string, baseUrl = "") {
    this.root = resolve(root);
    this.baseUrl = baseUrl && !baseUrl.endsWith("/") ? `${baseUrl}/` : baseUrl;
  }

  path(key: string): string {
    const p = resolve(join(this.root, checkKey(key)));
    if (!p.startsWith(this.root + sep)) throw new Error(`key escapes the folder: ${key}`);
    return p;
  }

  async put(key: string, body: Buffer, _contentType?: string, _cacheControl?: string): Promise<void> {
    await atomicWrite(this.path(key), body);
  }

  async get(key: string): Promise<Buffer | null> {
    try {
      return await readFile(this.path(key));
    } catch (e) {
      if ((e as NodeJS.ErrnoException).code === "ENOENT") return null;
      throw e;
    }
  }

  async exists(key: string): Promise<boolean> {
    try {
      return (await stat(this.path(key))).isFile();
    } catch {
      return false;
    }
  }

  url(key: string): string {
    return `${this.baseUrl}${checkKey(key)}`;
  }

  describe(): string {
    return `folder ${this.root}`;
  }
}

export interface S3Config {
  /** e.g. https://s3.eu-west-2.amazonaws.com, https://<account>.r2.cloudflarestorage.com, https://storage.googleapis.com */
  endpoint: string;
  bucket: string;
  region: string;
  accessKeyId: string;
  secretAccessKey: string;
  /** Public URL prefix for objects (a CDN, an r2.dev domain); default endpoint/bucket. */
  publicBaseUrl?: string;
  fetch?: FetchLike;
  sleep?: Sleep;
  now?: () => Date;
}

export class S3CompatibleStorage implements Storage {
  readonly kind = "s3" as const;
  private readonly cfg: S3Config;
  private readonly fetchImpl: FetchLike;

  constructor(cfg: S3Config) {
    if (!/^https:\/\//.test(cfg.endpoint) && !/^http:\/\/(localhost|127\.0\.0\.1)(:\d+)?/.test(cfg.endpoint)) {
      throw new Error("POSTER_S3_ENDPOINT must be an https URL");
    }
    this.cfg = { ...cfg, endpoint: cfg.endpoint.replace(/\/+$/, "") };
    this.fetchImpl = cfg.fetch ?? ((u, i) => fetch(u, i));
  }

  objectUrl(key: string): string {
    const path = checkKey(key)
      .split("/")
      .map((s) => encodeURIComponent(s))
      .join("/");
    return `${this.cfg.endpoint}/${encodeURIComponent(this.cfg.bucket)}/${path}`;
  }

  private async send(method: "PUT" | "GET" | "HEAD", key: string, body?: Buffer, extra: Record<string, string> = {}): Promise<Response> {
    const url = this.objectUrl(key);
    const payloadHash = body ? sha256Hex(body) : EMPTY_SHA256;
    return withRetry(
      async () => {
        const headers: Record<string, string> = { "x-amz-content-sha256": payloadHash, ...extra };
        const signed = signRequest({
          method,
          url,
          headers,
          payloadHash,
          region: this.cfg.region,
          service: "s3",
          accessKeyId: this.cfg.accessKeyId,
          secretAccessKey: this.cfg.secretAccessKey,
          amzDate: (this.cfg.now?.() ?? new Date()).toISOString().replace(/[-:]/g, "").replace(/\.\d{3}/, ""),
        });
        const res = await this.fetchImpl(url, {
          method,
          headers: { ...headers, "x-amz-date": signed.amzDate, authorization: signed.authorization },
          ...(body ? { body: new Uint8Array(body) } : {}),
          signal: AbortSignal.timeout(60_000),
        });
        if (res.status === 429 || res.status >= 500) {
          throw new HttpError(`storage ${method} ${res.status}`, res.status, null);
        }
        return res;
      },
      { tries: 4, baseMs: 1000, ...(this.cfg.sleep ? { sleep: this.cfg.sleep } : {}) },
    );
  }

  async put(key: string, body: Buffer, contentType: string, cacheControl: string): Promise<void> {
    const res = await this.send("PUT", key, body, { "content-type": contentType, "cache-control": cacheControl });
    if (!res.ok) {
      const text = (await res.text()).replace(/\s+/g, " ").slice(0, 200);
      throw new Error(`upload of ${key} failed: ${res.status} ${text}`);
    }
  }

  async get(key: string): Promise<Buffer | null> {
    const res = await this.send("GET", key);
    if (res.status === 404 || res.status === 403) return null;
    if (!res.ok) throw new Error(`download of ${key} failed: ${res.status}`);
    return Buffer.from(await res.arrayBuffer());
  }

  async exists(key: string): Promise<boolean> {
    const res = await this.send("HEAD", key);
    return res.ok;
  }

  url(key: string): string {
    if (this.cfg.publicBaseUrl) return `${this.cfg.publicBaseUrl.replace(/\/+$/, "")}/${checkKey(key)}`;
    return this.objectUrl(key);
  }

  describe(): string {
    return `bucket ${this.cfg.bucket} at ${this.cfg.endpoint}`;
  }
}

/** S3 storage when POSTER_S3_BUCKET is set, else the local out folder. Keys never appear in logs. */
export function selectStorage(env: NodeJS.ProcessEnv, outDir: string, opts: { fetch?: FetchLike } = {}): Storage {
  if (!env.POSTER_S3_BUCKET) return new LocalStorage(outDir, env.POSTER_PUBLIC_BASE_URL ?? "");
  const missing = ["POSTER_S3_ENDPOINT", "POSTER_S3_ACCESS_KEY_ID", "POSTER_S3_SECRET_ACCESS_KEY"].filter((k) => !env[k]);
  if (missing.length) throw new Error(`S3 storage needs ${missing.join(", ")}`);
  return new S3CompatibleStorage({
    endpoint: env.POSTER_S3_ENDPOINT!,
    bucket: env.POSTER_S3_BUCKET,
    region: env.POSTER_S3_REGION || "auto",
    accessKeyId: env.POSTER_S3_ACCESS_KEY_ID!,
    secretAccessKey: env.POSTER_S3_SECRET_ACCESS_KEY!,
    ...(env.POSTER_PUBLIC_BASE_URL ? { publicBaseUrl: env.POSTER_PUBLIC_BASE_URL } : {}),
    ...(opts.fetch ? { fetch: opts.fetch } : {}),
  });
}
