/**
 * ImageGeneratorAdapter: prompt in, a people-free WebP plate out. Providers: Gemini, OpenAI, or the procedural
 * renderer (no key). The guard around every provider adds a concurrency limit, retries with exponential backoff on
 * 429, 5xx and network failures (4 tries), and a post-check that refuses a tiny or fully black image.
 *
 * Keys are read from the environment only, sent in request headers (never in a URL), and never logged: every error
 * message that leaves an adapter goes through redact().
 */
import sharp from "sharp";
import type { AspectRatio, FetchLike, Logger, PosterTheme, SportType } from "../types.js";
import { silentLogger } from "../types.js";
import { createLimiter, withRetry, type Sleep } from "../util/retry.js";

export interface ProceduralHints {
  theme: PosterTheme;
  sport: SportType;
  colorA: string;
  colorA2: string;
  colorB: string;
  colorB2: string;
}

export interface GenerateRequest {
  prompt: string;
  aspectRatio: AspectRatio;
  /** People-free style references only; never athlete photos. */
  referenceImagePaths: string[];
  outputFormat: "webp";
  /** For the procedural renderer (theme and colours); image models ignore it. */
  hints?: ProceduralHints;
}

export type ProviderName = "gemini" | "openai" | "procedural";

export interface ImageGeneratorAdapter {
  readonly provider: ProviderName;
  readonly model: string;
  generate(req: GenerateRequest): Promise<Buffer>;
}

export class PostCheckError extends Error {
  constructor(message: string) {
    super(message);
    this.name = "PostCheckError";
  }
}

/** Replace every secret value in a message (keys never reach logs, even inside provider error text). */
export function redact(message: string, secrets: ReadonlyArray<string | undefined>): string {
  let out = message;
  for (const s of secrets) {
    if (s && s.length >= 4) out = out.split(s).join("[redacted]");
  }
  return out;
}

/** A short, single-line excerpt of a provider's error body. */
export function errorSnippet(text: string, max = 300): string {
  return text.replace(/\s+/g, " ").trim().slice(0, max);
}

export const DEFAULT_MIN_BYTES = 64 * 1024;

/** Refuse an output that is not an image, smaller than minBytes, or fully black. */
export async function postCheck(buf: Buffer, minBytes: number = DEFAULT_MIN_BYTES): Promise<void> {
  if (!Buffer.isBuffer(buf) || buf.length < minBytes) {
    throw new PostCheckError(`image too small (${buf?.length ?? 0} bytes < ${minBytes})`);
  }
  let stats: Awaited<ReturnType<ReturnType<typeof sharp>["stats"]>>;
  try {
    stats = await sharp(buf).stats();
  } catch (err) {
    throw new PostCheckError(`not a readable image: ${(err as Error).message}`);
  }
  const colour = stats.channels.slice(0, 3);
  if (colour.every((c) => c.max <= 8)) throw new PostCheckError("image is fully black");
}

/** Any image buffer to WebP (near-lossless master; the output stage makes the q82 plates). */
export async function toWebpMaster(input: Buffer): Promise<Buffer> {
  return sharp(input).webp({ quality: 95, effort: 4 }).toBuffer();
}

export interface GuardOptions {
  concurrency?: number;
  tries?: number;
  baseMs?: number;
  sleep?: Sleep;
  minBytes?: number;
  log?: Logger;
  secrets?: string[];
}

/** Limiter + retry + post-check around any adapter. */
export class GuardedGenerator implements ImageGeneratorAdapter {
  readonly provider: ProviderName;
  readonly model: string;
  private readonly inner: ImageGeneratorAdapter;
  private readonly limit: <T>(task: () => Promise<T>) => Promise<T>;
  private readonly opts: GuardOptions;

  constructor(inner: ImageGeneratorAdapter, opts: GuardOptions = {}) {
    this.inner = inner;
    this.provider = inner.provider;
    this.model = inner.model;
    this.opts = opts;
    this.limit = createLimiter(opts.concurrency ?? 2);
  }

  async generate(req: GenerateRequest): Promise<Buffer> {
    const log = this.opts.log ?? silentLogger;
    const secrets = this.opts.secrets ?? [];
    const buf = await this.limit(() =>
      withRetry(() => this.inner.generate(req), {
        tries: this.opts.tries ?? 4,
        baseMs: this.opts.baseMs ?? 2000,
        ...(this.opts.sleep ? { sleep: this.opts.sleep } : {}),
        onRetry: (attempt, err, wait) =>
          log.warn(redact(`${this.provider} retry ${attempt} in ${wait} ms: ${(err as Error).message}`, secrets)),
      }).catch((err: unknown) => {
        const e = err instanceof Error ? err : new Error(String(err));
        e.message = redact(e.message, secrets);
        throw e;
      }),
    );
    await postCheck(buf, this.opts.minBytes ?? DEFAULT_MIN_BYTES);
    return buf;
  }
}

export interface SelectOptions {
  fetch?: FetchLike;
  log?: Logger;
  sleep?: Sleep;
}

/**
 * The adapter POSTER_IMAGE_PROVIDER names (gemini | openai | procedural | none; default procedural), guarded.
 * null for "none": themes then carry no plate and the apps draw their own procedural plate.
 */
export async function selectImageAdapter(
  env: Record<string, string | undefined>,
  opts: SelectOptions = {},
): Promise<ImageGeneratorAdapter | null> {
  const name = (env.POSTER_IMAGE_PROVIDER ?? "procedural").trim().toLowerCase() || "procedural";
  const concurrency = Math.max(1, Number(env.POSTER_CONCURRENCY ?? 2) || 2);
  const guard = (inner: ImageGeneratorAdapter, secrets: string[] = []) =>
    new GuardedGenerator(inner, {
      concurrency,
      secrets,
      ...(opts.log ? { log: opts.log } : {}),
      ...(opts.sleep ? { sleep: opts.sleep } : {}),
      ...(env.POSTER_MIN_BYTES ? { minBytes: Number(env.POSTER_MIN_BYTES) } : {}),
    });
  switch (name) {
    case "none":
      return null;
    case "procedural": {
      const { ProceduralAdapter } = await import("./procedural.js");
      return guard(new ProceduralAdapter());
    }
    case "gemini": {
      const key = env.GEMINI_API_KEY?.trim();
      if (!key) throw new Error("POSTER_IMAGE_PROVIDER=gemini needs the GEMINI_API_KEY environment variable");
      const { GeminiImageAdapter } = await import("./gemini.js");
      return guard(
        new GeminiImageAdapter({
          apiKey: key,
          model: env.POSTER_GEMINI_MODEL?.trim() || undefined,
          imageSize: env.POSTER_GEMINI_IMAGE_SIZE?.trim() || undefined,
          ...(opts.fetch ? { fetch: opts.fetch } : {}),
        }),
        [key],
      );
    }
    case "openai": {
      const key = env.OPENAI_API_KEY?.trim();
      if (!key) throw new Error("POSTER_IMAGE_PROVIDER=openai needs the OPENAI_API_KEY environment variable");
      const { OpenAIImageAdapter } = await import("./openai.js");
      return guard(
        new OpenAIImageAdapter({
          apiKey: key,
          model: env.POSTER_OPENAI_MODEL?.trim() || undefined,
          quality: env.POSTER_OPENAI_QUALITY?.trim() || undefined,
          ...(opts.fetch ? { fetch: opts.fetch } : {}),
        }),
        [key],
      );
    }
    default:
      throw new Error(`POSTER_IMAGE_PROVIDER must be gemini, openai, procedural or none (got "${name}")`);
  }
}

/** The procedural hints of a context: the theme and the colours each side wears. */
export function hintsFor(
  theme: PosterTheme,
  sport: SportType,
  a: { primaryHex: string; secondaryHex: string },
  b: { primaryHex: string; secondaryHex: string },
): ProceduralHints {
  return { theme, sport, colorA: a.primaryHex, colorA2: a.secondaryHex, colorB: b.primaryHex, colorB2: b.secondaryHex };
}
