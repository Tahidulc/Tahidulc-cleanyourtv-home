import { existsSync, mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import sharp from "sharp";
import { describe, expect, it } from "vitest";
import { loadBundle } from "../src/dryrun.js";
import type { GenerateRequest, ImageGeneratorAdapter } from "../src/gen/adapter.js";
import { MANIFEST_KEY, type Manifest } from "../src/manifest.js";
import { checkStyleRefs, PosterPipeline } from "../src/pipeline.js";
import { findCompetition } from "../src/resolve/competitions.js";
import { EspnClient, recordedFetch } from "../src/sources/espn.js";
import { LocalStorage } from "../src/store/storage.js";
import { PLATE_SIZES } from "../src/themes.js";
import { silentLogger } from "../src/types.js";

const FIXTURES = join(import.meta.dirname, "fixtures");

class FakeAdapter implements ImageGeneratorAdapter {
  readonly provider = "procedural" as const;
  readonly model = "fake-1";
  calls: GenerateRequest[] = [];
  fail = false;
  async generate(req: GenerateRequest): Promise<Buffer> {
    this.calls.push(req);
    if (this.fail) throw new Error("provider down");
    return sharp({ create: { width: 600, height: 600, channels: 3, background: { r: 30, g: 60, b: 160 } } })
      .png()
      .toBuffer();
  }
}

async function setup(dryRun = false) {
  const bundle = await loadBundle(join(FIXTURES, "pl-arsenal-v-manchester-united.json"));
  const dir = mkdtempSync(join(tmpdir(), "pipeline-"));
  const kitDir = join(dir, "kits");
  mkdirSync(kitDir);
  writeFileSync(join(kitDir, "2026-27.json"), JSON.stringify(bundle.kits));
  const out = join(dir, "out");
  const adapter = new FakeAdapter();
  const asked: string[] = [];
  const fetch = recordedFetch(bundle.responses, asked);
  const pipeline = new PosterPipeline({
    store: new LocalStorage(out),
    poseStore: null,
    poseHelper: null,
    adapter,
    espn: new EspnClient({ fetch, tries: 1 }),
    fetch,
    kitDir,
    cacheDir: join(out, ".cache"),
    now: () => new Date(bundle.now),
    log: silentLogger,
    dryRun,
  });
  return { pipeline, adapter, out, asked };
}

const PL = findCompetition("PL")!;
const themes = ["SPLIT_PANEL_CHIAROSCURO", "NEON_ENERGY_BEAM"] as const;

describe("PosterPipeline", () => {
  it("generates plates once, skips fresh themes, reuses content-addressed files and writes the manifest", async () => {
    const { pipeline, adapter, out } = await setup();
    const s1 = await pipeline.generateUpcoming({ hours: 72, competitions: [PL], themes: [...themes], poses: false });
    expect(s1.fixtures).toBe(1);
    expect(s1.generated).toBe(2);
    expect(adapter.calls).toHaveLength(2);
    expect(adapter.calls.every((c) => c.referenceImagePaths.length === 0)).toBe(true);

    const m = JSON.parse(readFileSync(join(out, MANIFEST_KEY), "utf8")) as Manifest;
    const f = m.fixtures["761001"]!;
    expect(f.league).toBe("eng.1");
    expect(f.season).toBe("2026/27");
    expect(f.home.name).toBe("Arsenal");
    expect(f.resolvedAwayKit.kitId).toBe("360-2026-27-away");
    expect(f.athletes.home.length).toBeLessThanOrEqual(4);
    expect(f.athletes.home.every((a) => a.id.startsWith("espn:"))).toBe(true);
    for (const t of themes) {
      const entry = f.themes[t]!;
      expect(entry.tvUrl).toMatch(/^plates\/[0-9a-f]{64}\.tv\.webp$/);
      expect(entry.phoneUrl).toMatch(/^plates\/[0-9a-f]{64}\.phone\.webp$/);
      expect(entry.cacheKey).toMatch(new RegExp(`^2026-27_${t}_FOOTBALL_761001_359-2026-27-home_360-2026-27-away_[0-9a-f]{10}_p1$`));
      expect(entry.dominantColorA).toMatch(/^#[0-9A-F]{6}$/);
      const tv = await sharp(join(out, entry.tvUrl!)).metadata();
      const phone = await sharp(join(out, entry.phoneUrl!)).metadata();
      expect([tv.format, tv.width, tv.height]).toEqual(["webp", PLATE_SIZES["4:5"].tv.width, PLATE_SIZES["4:5"].tv.height]);
      expect([phone.width, phone.height]).toEqual([PLATE_SIZES["4:5"].phone.width, PLATE_SIZES["4:5"].phone.height]);
    }

    const s2 = await pipeline.generateUpcoming({ hours: 72, competitions: [PL], themes: [...themes], poses: false });
    expect(s2.fresh).toBe(2);
    expect(s2.generated).toBe(0);
    expect(adapter.calls).toHaveLength(2);

    // Without the manifest entry the plates are found by content address, not drawn again.
    writeFileSync(join(out, MANIFEST_KEY), JSON.stringify({ version: 1, fixtures: {}, competitionGoalPopups: {} }));
    const s3 = await pipeline.generateUpcoming({ hours: 72, competitions: [PL], themes: [...themes], poses: false });
    expect(s3.reused).toBe(2);
    expect(adapter.calls).toHaveLength(2);
  });

  it("keeps the previous plate when a provider fails, and prunes old fixtures", async () => {
    const { pipeline, adapter, out } = await setup();
    await pipeline.generateUpcoming({ hours: 72, competitions: [PL], themes: ["NEON_ENERGY_BEAM"], poses: false });
    const m = JSON.parse(readFileSync(join(out, MANIFEST_KEY), "utf8")) as Manifest;
    const before = m.fixtures["761001"]!.themes.NEON_ENERGY_BEAM!;
    // A stale cache key forces a new attempt; the provider is down.
    m.fixtures["761001"]!.themes.NEON_ENERGY_BEAM = { ...before, cacheKey: "stale" };
    m.fixtures.old = { ...m.fixtures["761001"]!, kickoff: "2026-12-01T15:00:00Z" };
    writeFileSync(join(out, MANIFEST_KEY), JSON.stringify(m));
    adapter.fail = true;
    // Remove a plate file so the content address misses and the provider is asked again.
    rmSync(join(out, before.tvUrl!));
    const s = await pipeline.generateUpcoming({ hours: 72, competitions: [PL], themes: ["NEON_ENERGY_BEAM"], poses: false });
    expect(s.failed).toBe(1);
    expect(s.pruned).toEqual(["old"]);
    const after = JSON.parse(readFileSync(join(out, MANIFEST_KEY), "utf8")) as Manifest;
    expect(after.fixtures["761001"]!.themes.NEON_ENERGY_BEAM!.tvUrl).toBe(before.tvUrl);
    expect(after.fixtures.old).toBeUndefined();
  });

  it("writes nothing in a dry run", async () => {
    const { pipeline, adapter, out } = await setup(true);
    const s = await pipeline.generateUpcoming({ hours: 72, competitions: [PL], themes: null, poses: false });
    expect(s.prompts).toHaveLength(12);
    expect(adapter.calls).toHaveLength(0);
    expect(existsSync(join(out, MANIFEST_KEY))).toBe(false);
  });

  it("makes the competition goal pop-up from six clubs", async () => {
    const { pipeline, out } = await setup();
    const s = await pipeline.generateGoalPopups({ competitions: [PL], poses: false });
    expect(s.fixtures).toBe(1);
    const m = JSON.parse(readFileSync(join(out, MANIFEST_KEY), "utf8")) as Manifest;
    const popup = m.competitionGoalPopups["eng.1"]!;
    expect(popup.clubs).toHaveLength(6);
    expect(new Set(popup.athletes.map((a) => a.id)).size).toBe(6);
    expect(popup.cacheKey).toMatch(/^2026-27_SCOREBOARD_TROPHY_GOAL_POPUP_FOOTBALL_eng\.1_[0-9a-f]{10}_p1$/);
    expect(popup.tvUrl).toMatch(/^plates\/[0-9a-f]{64}\.tv\.webp$/);
    const meta = await sharp(join(out, popup.tvUrl!)).metadata();
    expect([meta.width, meta.height]).toEqual([1920, 1080]);
  });

  it("refuses athlete photos or cut-outs as image-model references", () => {
    const cache = join(tmpdir(), "x", ".cache");
    expect(() => checkStyleRefs(["out/poses/espn-1/frontal.webp"], cache)).toThrow(/refused/);
    expect(() => checkStyleRefs([join(cache, "photos", "a.jpg")], cache)).toThrow(/refused/);
    expect(() => checkStyleRefs(["https://a.espncdn.com/i/headshots/nba/players/full/1.png"], cache)).toThrow(/refused/);
    expect(() => checkStyleRefs(["refs/texture.txt"], cache)).toThrow(/refused/);
    expect(checkStyleRefs(["refs/b-texture.png", "refs/a-light.jpg"], cache)).toEqual(["refs/a-light.jpg", "refs/b-texture.png"]);
  });
});
