/**
 * OpenAI image generation: POST /v1/images/generations (or /v1/images/edits when people-free style references are
 * given) at the supported size nearest the plate's aspect, then a centre crop to the exact aspect. The key goes in
 * the Authorization header and is never logged.
 */
import { readFile } from "node:fs/promises";
import { basename } from "node:path";
import sharp from "sharp";
import { aspectValue } from "../themes.js";
import type { AspectRatio, FetchLike } from "../types.js";
import { HttpError, retryAfterMs } from "../util/retry.js";
import { errorSnippet, toWebpMaster, type GenerateRequest, type ImageGeneratorAdapter } from "./adapter.js";
import { mimeFor } from "./gemini.js";

export const DEFAULT_OPENAI_MODEL = "gpt-image-1";
export const OPENAI_ENDPOINT = "https://api.openai.com/v1";
export const OPENAI_SIZES: ReadonlyArray<readonly [number, number]> = [
  [1024, 1024],
  [1536, 1024],
  [1024, 1536],
];

/** The supported size whose aspect is nearest (in log ratio) to the plate's. */
export function nearestOpenAISize(aspect: AspectRatio): [number, number] {
  const target = Math.log(aspectValue(aspect));
  let best = OPENAI_SIZES[0]!;
  for (const s of OPENAI_SIZES) {
    if (Math.abs(Math.log(s[0] / s[1]) - target) < Math.abs(Math.log(best[0] / best[1]) - target)) best = s;
  }
  return [best[0], best[1]];
}

/** The largest centred crop of width x height with the exact aspect. */
export function cropBox(width: number, height: number, aspect: AspectRatio): { left: number; top: number; width: number; height: number } {
  const want = aspectValue(aspect);
  if (width / height > want) {
    const w = Math.round(height * want);
    return { left: Math.floor((width - w) / 2), top: 0, width: w, height };
  }
  const h = Math.round(width / want);
  return { left: 0, top: Math.floor((height - h) / 2), width, height: h };
}

export async function cropToAspect(image: Buffer, aspect: AspectRatio): Promise<Buffer> {
  const meta = await sharp(image).metadata();
  if (!meta.width || !meta.height) throw new Error("OpenAI image without dimensions");
  return sharp(image).extract(cropBox(meta.width, meta.height, aspect)).png().toBuffer();
}

export interface OpenAIOptions {
  apiKey: string;
  model?: string | undefined;
  /** gpt-image quality: low | medium | high | auto (default high). */
  quality?: string | undefined;
  fetch?: FetchLike;
  endpoint?: string;
  timeoutMs?: number;
}

export class OpenAIImageAdapter implements ImageGeneratorAdapter {
  readonly provider = "openai" as const;
  readonly model: string;
  private readonly apiKey: string;
  private readonly quality: string;
  private readonly fetchImpl: FetchLike;
  private readonly endpoint: string;
  private readonly timeoutMs: number;

  constructor(opts: OpenAIOptions) {
    this.apiKey = opts.apiKey;
    this.model = opts.model || DEFAULT_OPENAI_MODEL;
    this.quality = opts.quality || "high";
    this.fetchImpl = opts.fetch ?? ((input, init) => fetch(input, init));
    this.endpoint = opts.endpoint ?? OPENAI_ENDPOINT;
    this.timeoutMs = opts.timeoutMs ?? 240_000;
  }

  private gptImage(): boolean {
    return this.model.startsWith("gpt-image");
  }

  async generate(req: GenerateRequest): Promise<Buffer> {
    const [w, h] = nearestOpenAISize(req.aspectRatio);
    const size = `${w}x${h}`;
    const headers: Record<string, string> = { authorization: `Bearer ${this.apiKey}` };
    let url: string;
    let body: string | FormData;
    if (req.referenceImagePaths.length > 0) {
      url = `${this.endpoint}/images/edits`;
      const form = new FormData();
      form.set("model", this.model);
      form.set("prompt", req.prompt);
      form.set("size", size);
      form.set("n", "1");
      if (this.gptImage()) form.set("quality", this.quality);
      for (const path of req.referenceImagePaths) {
        form.append("image[]", new Blob([await readFile(path)], { type: mimeFor(path) }), basename(path));
      }
      body = form;
    } else {
      url = `${this.endpoint}/images/generations`;
      headers["content-type"] = "application/json";
      const json: Record<string, unknown> = { model: this.model, prompt: req.prompt, size, n: 1 };
      if (this.gptImage()) {
        json.quality = this.quality;
        json.output_format = "png";
      } else {
        json.response_format = "b64_json";
      }
      body = JSON.stringify(json);
    }
    let res: Response;
    try {
      res = await this.fetchImpl(url, { method: "POST", headers, body, signal: AbortSignal.timeout(this.timeoutMs) });
    } catch (err) {
      throw new HttpError(`OpenAI network error: ${(err as Error).message}`, 0);
    }
    if (!res.ok) {
      const text = await res.text().catch(() => "");
      throw new HttpError(`OpenAI ${res.status}: ${errorSnippet(text)}`, res.status, retryAfterMs(res.headers.get("retry-after")));
    }
    const json = (await res.json()) as { data?: Array<{ b64_json?: string }> };
    const b64 = json.data?.[0]?.b64_json;
    if (!b64) throw new Error("OpenAI returned no image");
    return toWebpMaster(await cropToAspect(Buffer.from(b64, "base64"), req.aspectRatio));
  }
}
