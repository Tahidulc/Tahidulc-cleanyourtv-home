import { mkdtempSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import sharp from "sharp";
import { describe, expect, it } from "vitest";
import { GuardedGenerator, hintsFor, postCheck, redact, selectImageAdapter, type GenerateRequest, type ImageGeneratorAdapter } from "../src/gen/adapter.js";
import { GeminiImageAdapter } from "../src/gen/gemini.js";
import { cropBox, nearestOpenAISize, OpenAIImageAdapter } from "../src/gen/openai.js";
import { ProceduralAdapter, renderSvg } from "../src/gen/procedural.js";
import { deltaEHex } from "../src/color/lab.js";
import { renderPlates, sideColour } from "../src/image/output.js";
import { PLATE_SIZES, THEME_SPECS } from "../src/themes.js";
import { HttpError } from "../src/util/retry.js";
import { POSTER_THEMES, type AspectRatio, type Logger } from "../src/types.js";

const req = (aspect: AspectRatio = "4:5", refs: string[] = []): GenerateRequest => ({ prompt: "an empty set", aspectRatio: aspect, referenceImagePaths: refs, outputFormat: "webp" });

async function noisePng(w: number, h: number): Promise<Buffer> {
  const raw = Buffer.alloc(w * h * 3);
  let s = 7;
  for (let i = 0; i < raw.length; i++) {
    s = (s * 1103515245 + 12345) & 0x7fffffff;
    raw[i] = s >> 16;
  }
  return sharp(raw, { raw: { width: w, height: h, channels: 3 } }).png().toBuffer();
}

const memoryLog = () => {
  const lines: string[] = [];
  const log: Logger = { info: (m) => lines.push(m), warn: (m) => lines.push(m), error: (m) => lines.push(m), debug: (m) => lines.push(m) };
  return { lines, log };
};

describe("selectImageAdapter", () => {
  it("defaults to the procedural adapter; 'none' means no plates", async () => {
    expect((await selectImageAdapter({}))!.provider).toBe("procedural");
    expect(await selectImageAdapter({ POSTER_IMAGE_PROVIDER: "none" })).toBeNull();
    await expect(selectImageAdapter({ POSTER_IMAGE_PROVIDER: "dalle" })).rejects.toThrow(/gemini, openai, procedural or none/);
  });

  it("needs the key in the environment and picks the configured model", async () => {
    await expect(selectImageAdapter({ POSTER_IMAGE_PROVIDER: "gemini" })).rejects.toThrow(/GEMINI_API_KEY/);
    await expect(selectImageAdapter({ POSTER_IMAGE_PROVIDER: "openai" })).rejects.toThrow(/OPENAI_API_KEY/);
    const g = await selectImageAdapter({ POSTER_IMAGE_PROVIDER: "gemini", GEMINI_API_KEY: "k" });
    expect([g!.provider, g!.model]).toEqual(["gemini", "gemini-3-pro-image-preview"]);
    const o = await selectImageAdapter({ POSTER_IMAGE_PROVIDER: "openai", OPENAI_API_KEY: "k", POSTER_OPENAI_MODEL: "gpt-image-1.5" });
    expect([o!.provider, o!.model]).toEqual(["openai", "gpt-image-1.5"]);
    const g2 = await selectImageAdapter({ POSTER_IMAGE_PROVIDER: "gemini", GEMINI_API_KEY: "k", POSTER_GEMINI_MODEL: "gemini-x" });
    expect(g2!.model).toBe("gemini-x");
  });
});

describe("GuardedGenerator", () => {
  it("retries 429 and 5xx with backoff, at most 4 tries, and never logs the key", async () => {
    const key = "sk-test-secret-value";
    let n = 0;
    const inner: ImageGeneratorAdapter = {
      provider: "openai",
      model: "m",
      generate: async () => {
        n++;
        throw new HttpError(`OpenAI 429: rate limited for key ${key}`, 429);
      },
    };
    const waits: number[] = [];
    const { lines, log } = memoryLog();
    const g = new GuardedGenerator(inner, { secrets: [key], sleep: async (ms) => void waits.push(ms), log, baseMs: 10 });
    const err = await g.generate(req()).catch((e: Error) => e);
    expect(n).toBe(4);
    expect(waits).toHaveLength(3);
    expect(waits[1]!).toBeGreaterThan(waits[0]!);
    expect((err as Error).message).not.toContain(key);
    expect(lines.join("\n")).not.toContain(key);
    expect(lines.length).toBe(3);
  });

  it("does not retry a 400, and refuses outputs that are too small or fully black", async () => {
    let n = 0;
    const bad: ImageGeneratorAdapter = {
      provider: "gemini",
      model: "m",
      generate: async () => {
        n++;
        throw new HttpError("Gemini 400: bad request", 400);
      },
    };
    await expect(new GuardedGenerator(bad, { sleep: async () => undefined }).generate(req())).rejects.toThrow(/400/);
    expect(n).toBe(1);

    const tiny = Buffer.alloc(1000);
    await expect(postCheck(tiny)).rejects.toThrow(/too small/);
    const black = await sharp({ create: { width: 2000, height: 2000, channels: 3, background: "#000000" } }).png({ compressionLevel: 0 }).toBuffer();
    expect(black.length).toBeGreaterThan(64 * 1024);
    await expect(postCheck(black)).rejects.toThrow(/black/);
    await expect(postCheck(await noisePng(400, 400))).resolves.toBeUndefined();
  });

  it("runs at most `concurrency` generations at once", async () => {
    let live = 0;
    let peak = 0;
    const img = await noisePng(400, 400);
    const inner: ImageGeneratorAdapter = {
      provider: "procedural",
      model: "m",
      generate: async () => {
        live++;
        peak = Math.max(peak, live);
        await new Promise((r) => setTimeout(r, 15));
        live--;
        return img;
      },
    };
    const g = new GuardedGenerator(inner, { concurrency: 2 });
    await Promise.all(Array.from({ length: 6 }, () => g.generate(req())));
    expect(peak).toBe(2);
  });

  it("redacts secrets anywhere in a message", () => {
    expect(redact("key=abc123 and abc123", ["abc123"])).not.toContain("abc123");
  });
});

describe("GeminiImageAdapter", () => {
  it("asks generateContent for an IMAGE at the plate's aspect, key in a header only", async () => {
    const png = await noisePng(320, 400);
    const calls: Array<{ url: string; init: RequestInit }> = [];
    const g = new GeminiImageAdapter({
      apiKey: "g-key-123",
      fetch: async (url, init) => {
        calls.push({ url, init: init ?? {} });
        return Response.json({ candidates: [{ content: { parts: [{ text: "ok" }, { inlineData: { mimeType: "image/png", data: png.toString("base64") } }] } }] });
      },
    });
    const out = await g.generate(req("21:9"));
    expect((await sharp(out).metadata()).format).toBe("webp");
    const { url, init } = calls[0]!;
    expect(url).toBe("https://generativelanguage.googleapis.com/v1beta/models/gemini-3-pro-image-preview:generateContent");
    expect(url).not.toContain("g-key-123");
    expect((init.headers as Record<string, string>)["x-goog-api-key"]).toBe("g-key-123");
    const body = JSON.parse(String(init.body));
    expect(body.generationConfig.responseModalities).toEqual(["IMAGE"]);
    expect(body.generationConfig.imageConfig.aspectRatio).toBe("21:9");
    expect(body.contents[0].parts).toEqual([{ text: "an empty set" }]);
  });

  it("explains a refusal without an image", async () => {
    const g = new GeminiImageAdapter({ apiKey: "k", fetch: async () => Response.json({ promptFeedback: { blockReason: "SAFETY" } }) });
    await expect(g.generate(req())).rejects.toThrow(/SAFETY/);
  });
});

describe("OpenAIImageAdapter", () => {
  it("uses the nearest supported size, then crops to the exact aspect", async () => {
    expect(nearestOpenAISize("4:5")).toEqual([1024, 1536]);
    expect(nearestOpenAISize("2:3")).toEqual([1024, 1536]);
    expect(nearestOpenAISize("16:9")).toEqual([1536, 1024]);
    expect(nearestOpenAISize("21:9")).toEqual([1536, 1024]);
    expect(cropBox(1024, 1536, "4:5")).toEqual({ left: 0, top: 128, width: 1024, height: 1280 });
    const png = await noisePng(1536, 1024);
    let body: Record<string, unknown> = {};
    const o = new OpenAIImageAdapter({
      apiKey: "o-key",
      fetch: async (url, init) => {
        expect(url).toBe("https://api.openai.com/v1/images/generations");
        expect((init!.headers as Record<string, string>).authorization).toBe("Bearer o-key");
        body = JSON.parse(String(init!.body));
        return Response.json({ data: [{ b64_json: png.toString("base64") }] });
      },
    });
    const out = await o.generate(req("16:9"));
    const meta = await sharp(out).metadata();
    expect(body).toMatchObject({ model: "gpt-image-1", size: "1536x1024", n: 1 });
    expect(Math.abs(meta.width! / meta.height! - 16 / 9)).toBeLessThan(0.01);
  });

  it("sends people-free references through /images/edits", async () => {
    const dir = mkdtempSync(join(tmpdir(), "refs-"));
    const ref = join(dir, "texture.png");
    writeFileSync(ref, await noisePng(64, 64));
    const png = await noisePng(1024, 1536);
    let seen = "";
    const o = new OpenAIImageAdapter({
      apiKey: "o-key",
      fetch: async (url, init) => {
        seen = url;
        expect(init!.body).toBeInstanceOf(FormData);
        return Response.json({ data: [{ b64_json: png.toString("base64") }] });
      },
    });
    await o.generate(req("4:5", [ref]));
    expect(seen).toBe("https://api.openai.com/v1/images/edits");
  });
});

describe("side colours", () => {
  it("picks the vivid colour of each side over a dark studio, else the side's mean", async () => {
    const svg = `<svg xmlns="http://www.w3.org/2000/svg" width="400" height="500"><rect width="400" height="500" fill="#101216"/><rect x="20" y="40" width="60" height="300" fill="#D0303A"/><rect x="320" y="40" width="60" height="300" fill="#2F49D6"/></svg>`;
    const img = await sharp(Buffer.from(svg)).png().toBuffer();
    const a = await sideColour(img, 0, 160, 500);
    const b = await sideColour(img, 240, 160, 500);
    expect(deltaEHex(a, "#D0303A")).toBeLessThan(2);
    expect(deltaEHex(b, "#2F49D6")).toBeLessThan(2);
    const grey = await sharp({ create: { width: 100, height: 100, channels: 3, background: "#404448" } }).png().toBuffer();
    expect(await sideColour(grey, 0, 40, 100)).toBe("#404448");
  });
});

describe("ProceduralAdapter", () => {
  it("draws every theme as a valid WebP of the exact plate size, with no text or figures in the SVG", async () => {
    const p = new ProceduralAdapter();
    for (const theme of POSTER_THEMES) {
      const aspect = THEME_SPECS[theme].aspectRatio;
      const hints = hintsFor(theme, "FOOTBALL", { primaryHex: "#E20520", secondaryHex: "#FFFFFF" }, { primaryHex: "#4169E1", secondaryHex: "#FFFFFF" });
      const svg = renderSvg(hints, 400, 500, theme);
      expect(svg).not.toMatch(/<text|<image|<foreignObject/);
      const out = await p.generate({ ...req(aspect), hints });
      await postCheck(out);
      const meta = await sharp(out).metadata();
      expect([theme, meta.format, meta.width, meta.height]).toEqual([theme, "webp", PLATE_SIZES[aspect].tv.width, PLATE_SIZES[aspect].tv.height]);
    }
  });

  it("is selected by default and its plates crop to the phone size too", async () => {
    const adapter = (await selectImageAdapter({}))!;
    const master = await adapter.generate({ ...req("21:9"), hints: hintsFor("SCOREBOARD_DIAGONAL_BANNER", "NBA", { primaryHex: "#008348", secondaryHex: "#FFFFFF" }, { primaryHex: "#552583", secondaryHex: "#FDB927" }) });
    const plates = await renderPlates(master, "21:9");
    const phone = await sharp(plates.phone).metadata();
    expect([phone.width, phone.height]).toEqual([1440, 617]);
    expect(plates.dominantColorA).toMatch(/^#[0-9A-F]{6}$/);
  });
});
