/**
 * Gemini image generation through the Generative Language API (generateContent with responseModalities IMAGE and
 * imageConfig.aspectRatio). The key goes in the x-goog-api-key header, never in the URL, and is never logged.
 */
import { readFile } from "node:fs/promises";
import { extname } from "node:path";
import type { FetchLike } from "../types.js";
import { HttpError, retryAfterMs } from "../util/retry.js";
import { errorSnippet, toWebpMaster, type GenerateRequest, type ImageGeneratorAdapter } from "./adapter.js";

export const DEFAULT_GEMINI_MODEL = "gemini-3-pro-image-preview";
export const GEMINI_ENDPOINT = "https://generativelanguage.googleapis.com/v1beta";

export function mimeFor(path: string): string {
  const ext = extname(path).toLowerCase();
  if (ext === ".png") return "image/png";
  if (ext === ".jpg" || ext === ".jpeg") return "image/jpeg";
  if (ext === ".webp") return "image/webp";
  throw new Error(`reference image must be PNG, JPEG or WebP: ${path}`);
}

export interface GeminiOptions {
  apiKey: string;
  model?: string | undefined;
  /** "1K", "2K" or "4K" for models that take imageConfig.imageSize; left out by default. */
  imageSize?: string | undefined;
  fetch?: FetchLike;
  endpoint?: string;
  timeoutMs?: number;
}

export class GeminiImageAdapter implements ImageGeneratorAdapter {
  readonly provider = "gemini" as const;
  readonly model: string;
  private readonly apiKey: string;
  private readonly imageSize: string | undefined;
  private readonly fetchImpl: FetchLike;
  private readonly endpoint: string;
  private readonly timeoutMs: number;

  constructor(opts: GeminiOptions) {
    this.apiKey = opts.apiKey;
    this.model = opts.model || DEFAULT_GEMINI_MODEL;
    this.imageSize = opts.imageSize;
    this.fetchImpl = opts.fetch ?? ((input, init) => fetch(input, init));
    this.endpoint = opts.endpoint ?? GEMINI_ENDPOINT;
    this.timeoutMs = opts.timeoutMs ?? 180_000;
  }

  /** The request body (exported for tests): prompt text first, then any people-free references. */
  async body(req: GenerateRequest): Promise<Record<string, unknown>> {
    const parts: Array<Record<string, unknown>> = [{ text: req.prompt }];
    for (const path of req.referenceImagePaths) {
      parts.push({ inlineData: { mimeType: mimeFor(path), data: (await readFile(path)).toString("base64") } });
    }
    const imageConfig: Record<string, string> = { aspectRatio: req.aspectRatio };
    if (this.imageSize) imageConfig.imageSize = this.imageSize;
    return {
      contents: [{ role: "user", parts }],
      generationConfig: { responseModalities: ["IMAGE"], imageConfig },
    };
  }

  url(): string {
    return `${this.endpoint}/models/${encodeURIComponent(this.model)}:generateContent`;
  }

  async generate(req: GenerateRequest): Promise<Buffer> {
    let res: Response;
    try {
      res = await this.fetchImpl(this.url(), {
        method: "POST",
        headers: { "content-type": "application/json", "x-goog-api-key": this.apiKey },
        body: JSON.stringify(await this.body(req)),
        signal: AbortSignal.timeout(this.timeoutMs),
      });
    } catch (err) {
      throw new HttpError(`Gemini network error: ${(err as Error).message}`, 0);
    }
    if (!res.ok) {
      const text = await res.text().catch(() => "");
      throw new HttpError(`Gemini ${res.status}: ${errorSnippet(text)}`, res.status, retryAfterMs(res.headers.get("retry-after")));
    }
    const json = (await res.json()) as {
      candidates?: Array<{ finishReason?: string; content?: { parts?: Array<Record<string, { data?: string; mimeType?: string } | string | undefined>> } }>;
      promptFeedback?: { blockReason?: string };
    };
    const candidate = json.candidates?.[0];
    for (const part of candidate?.content?.parts ?? []) {
      const inline = (part.inlineData ?? part.inline_data) as { data?: string } | undefined;
      if (inline && typeof inline === "object" && inline.data) {
        return toWebpMaster(Buffer.from(inline.data, "base64"));
      }
    }
    const why = json.promptFeedback?.blockReason ?? candidate?.finishReason ?? "no image part";
    throw new Error(`Gemini returned no image (${why})`);
  }
}
