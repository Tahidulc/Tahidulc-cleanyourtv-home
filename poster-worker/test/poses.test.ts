import { existsSync, mkdirSync, mkdtempSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { basename, join } from "node:path";
import sharp from "sharp";
import { describe, expect, it } from "vitest";
import { checkPhotoUrl, descriptorsOnly, judgeNewsPhoto, namesAthleteFirst, namesSomebodyElse, seasonPhotoSince, type CaptionPeople } from "../src/poses/captions.js";
import { analysePhoto, choosePoses, DEFAULT_GATES, orientationOf, signedYaw, type PhotoInfo } from "../src/poses/classify.js";
import { renderCutout } from "../src/poses/cutout.js";
import { POSE_HELPER_VERSION, PythonPoseHelper } from "../src/poses/helper.js";
import { clubAliases } from "../src/poses/sources.js";
import { LOOK_POSES, pickPose, posePreference } from "../src/poses/looks.js";
import { PoseStage } from "../src/poses/stage.js";
import type { HelperFace, HelperReport, HelperResult, Landmark } from "../src/poses/types.js";
import { EspnClient, recordedFetch } from "../src/sources/espn.js";
import { LocalStorage } from "../src/store/storage.js";
import { POSTER_THEMES, silentLogger, type FetchLike } from "../src/types.js";
import { sha256Hex } from "../src/util/hash.js";

// ---------------------------------------------------------------------------------------------- synthetic inputs

/** 33 pose landmarks [x, y, visibility] of a standing figure, normalised; tweak per test. */
function body(over: Partial<Record<number, Landmark>> = {}): Landmark[] {
  const lm: Landmark[] = Array.from({ length: 33 }, () => [0.5, 0.5, 0.2] as Landmark);
  const set: Record<number, Landmark> = {
    0: [0.5, 0.25, 0.99],
    7: [0.47, 0.24, 0.9],
    8: [0.53, 0.24, 0.9],
    11: [0.44, 0.38, 0.95],
    12: [0.56, 0.38, 0.95],
    13: [0.42, 0.5, 0.9],
    14: [0.58, 0.5, 0.9],
    15: [0.41, 0.6, 0.9],
    16: [0.59, 0.6, 0.9],
    23: [0.46, 0.62, 0.9],
    24: [0.54, 0.62, 0.9],
    25: [0.46, 0.78, 0.9],
    26: [0.54, 0.78, 0.9],
    27: [0.46, 0.93, 0.9],
    28: [0.54, 0.93, 0.9],
    ...over,
  };
  for (const [i, v] of Object.entries(set)) lm[Number(i)] = v;
  return lm;
}

function face(over: Partial<HelperFace> = {}): HelperFace {
  return { box: [600, 120, 700, 240], eyes: [650, 165, 40], chin: [650, 236], noseOffset: 0, yaw: 0, pitch: 0, roll: 0, jawOpen: 0.05, smile: 0.1, ...over };
}

function result(id: string, over: Partial<HelperResult> = {}): HelperResult {
  return {
    id,
    ok: true,
    width: 1296,
    height: 729,
    hasAlpha: false,
    faces: [face()],
    poses: [{ landmarks: body(), box: [560, 150, 740, 700] }],
    subject: { face: 0, pose: 0 },
    sharpness: 300,
    mask: { path: "", source: "touch", area: 0.08, box: [540, 100, 760, 729], outside: 0.01, otherPerson: 0, components: 1, mainShare: 1, edges: { top: false, bottom: true, left: false, right: false } },
    ...over,
  };
}

const info = (id: string, over: Partial<PhotoInfo> = {}): PhotoInfo => ({ id, url: `https://a.espncdn.com/photo/2026/1220/${id}.jpg`, path: `/tmp/${id}.jpg`, source: "news", date: "2026-12-20", ...over });

// ---------------------------------------------------------------------------------------------- captions

describe("captions: identity only from ESPN's own words", () => {
  const people: CaptionPeople = { names: ["Darius Whitfield", "D. Whitfield"], clubs: ["Boston Celtics"], others: ["Marcus Ellery", "Graham Tolliver"] };

  it("accepts captions that name him first as his club's player", () => {
    expect(namesAthleteFirst("BOSTON, MA - DECEMBER 20: Darius Whitfield #0 of the Boston Celtics drives to the basket", people)).toBe(true);
    expect(namesAthleteFirst("Darius Whitfield of Boston Celtics celebrates", people)).toBe(true);
    expect(namesAthleteFirst("Darius Whitfield (Boston Celtics) reacts", people)).toBe(true);
    expect(namesAthleteFirst("Boston Celtics' forward Darius Whitfield [1296x729]", people)).toBe(true);
    expect(namesAthleteFirst("Boston Celtics's Darius Whitfield", people)).toBe(true);
  });

  it("accepts club-first captions only with position words in between, and club names from ESPN's team list", () => {
    expect(namesAthleteFirst("Boston Celtics guard Darius Whitfield (0) dribbles the ball", people)).toBe(true);
    expect(namesAthleteFirst("Boston Celtics' Brazilian forward #0 Darius Whitfield", people)).toBe(true);
    expect(namesAthleteFirst("Boston Celtics fans cheer Darius Whitfield", people)).toBe(false);
    expect(namesAthleteFirst("Boston Celtics coach Graham Tolliver hugs Darius Whitfield", people)).toBe(false);
    expect(namesAthleteFirst("Boston Celtics' Marcus Ellery Darius Whitfield", people)).toBe(false);
    expect(descriptorsOnly(["Portuguese", "midfielder", "#07"])).toBe(true);
    expect(descriptorsOnly(["centre-back"])).toBe(true);
    expect(descriptorsOnly(["head", "coach"])).toBe(false);
    const teams = [
      { team: { id: "2", location: "Boston", name: "Celtics", displayName: "Boston Celtics", shortDisplayName: "Celtics" } },
      { team: { id: "13", location: "Los Angeles", name: "Lakers", displayName: "Los Angeles Lakers", shortDisplayName: "Lakers" } },
      { team: { id: "12", location: "Los Angeles", name: "Clippers", displayName: "LA Clippers", shortDisplayName: "Clippers" } },
    ];
    expect(clubAliases(teams, "2").sort()).toEqual(["Boston", "Boston Celtics", "Celtics"]);
    expect(clubAliases(teams, "13").sort()).toEqual(["Lakers", "Los Angeles Lakers"]);
    expect(clubAliases(teams, "99")).toEqual([]);
    const withAliases = { ...people, clubs: [...people.clubs, ...clubAliases(teams, "2")] };
    expect(namesAthleteFirst("Celtics' Darius Whitfield reacts", withAliases)).toBe(true);
    expect(namesAthleteFirst("Boston's Darius Whitfield reacts", withAliases)).toBe(true);
  });

  it("rejects captions about someone else, a group, or another club", () => {
    expect(namesAthleteFirst("Marcus Ellery and Darius Whitfield of the Boston Celtics", people)).toBe(false);
    expect(namesAthleteFirst("Darius Whitfield of the Los Angeles Lakers", people)).toBe(false);
    expect(namesAthleteFirst("A view of the arena before Darius Whitfield arrives", people)).toBe(false);
    expect(namesSomebodyElse("Darius Whitfield celebrates with teammates", people)).toBe(true);
    expect(namesSomebodyElse("Darius Whitfield of the Boston Celtics hugs Ellery", people)).toBe(true);
    expect(namesSomebodyElse("Darius Whitfield of the Boston Celtics", people)).toBe(false);
  });

  it("only takes ESPN-hosted, un-watermarked photos from this season", () => {
    expect(checkPhotoUrl("https://a.espncdn.com/i/headshots/nba/players/full/1.png")).toEqual({ ok: true, kind: "headshot" });
    expect(checkPhotoUrl("https://a.espncdn.com/photo/2026/1220/r1_1296x729_16-9.jpg")).toEqual({ ok: true, kind: "news", date: "2026-12-20" });
    expect(checkPhotoUrl("https://media.gettyimages.com/photos/x.jpg").ok).toBe(false);
    expect(checkPhotoUrl("https://a.espncdn.com/photo/2026/1220/watermark_x.jpg").ok).toBe(false);
    expect(checkPhotoUrl("https://img.example.com/x.jpg").ok).toBe(false);
    expect(checkPhotoUrl("https://espnmedia-cdn.akamaized.net/x/thumbnail.jpg").ok).toBe(false);
    expect(seasonPhotoSince("NBA", "2026/27", new Date("2026-12-24T00:00:00Z"))).toBe("2026-07-01");
    expect(seasonPhotoSince("F1", "2027", new Date("2027-03-12T00:00:00Z"))).toBe("2027-01-01");
    const since = "2026-07-01";
    const ok = judgeNewsPhoto({ url: "https://a.espncdn.com/photo/2026/1220/r1.jpg", alt: "Darius Whitfield #0 of the Boston Celtics" }, people, since);
    expect(ok).toEqual({ ok: true, date: "2026-12-20", text: "Darius Whitfield #0 of the Boston Celtics" });
    expect(judgeNewsPhoto({ url: "https://a.espncdn.com/photo/2026/0630/r1.jpg", alt: "Darius Whitfield of the Boston Celtics" }, people, since).ok).toBe(false);
    expect(judgeNewsPhoto({ url: "https://a.espncdn.com/photo/2026/1220/r1.jpg" }, people, since).ok).toBe(false);
  });
});

// ---------------------------------------------------------------------------------------------- classification

describe("classify: pose classes and quality gates", () => {
  it("names the orientation from the signed yaw (> 0 faces the viewer's right)", () => {
    expect(orientationOf(3)).toBe("frontal");
    expect(orientationOf(-14)).toBe("frontal");
    expect(orientationOf(30)).toBe("threeQuarterRight");
    expect(orientationOf(-30)).toBe("threeQuarterLeft");
    expect(orientationOf(70)).toBe("profileRight");
    expect(orientationOf(-70)).toBe("profileLeft");
    // The matrix yaw is trusted only when the nose agrees with its sign.
    expect(signedYaw(face({ yaw: 30, noseOffset: -0.5 }))).toBe(-30);
    expect(signedYaw(face({ yaw: 30, noseOffset: 0.5 }))).toBe(30);
  });

  it("finds roaring, celebrating, seated and standing", () => {
    const roar = analysePhoto(info("roar"), result("roar", { faces: [face({ jawOpen: 0.7 })] }));
    expect(roar.usable).toBe(true);
    const roarPoses = choosePoses([roar], new Date("2026-12-24T00:00:00Z"));
    expect(roarPoses.roaring?.crop).toBe("waistUp");
    expect(roarPoses.standing?.crop).toBe("waistUp");

    const arms = analysePhoto(info("arms"), result("arms", { poses: [{ landmarks: body({ 15: [0.4, 0.2, 0.9], 16: [0.6, 0.2, 0.9] }), box: [560, 100, 740, 700] }] }));
    expect(arms.armsRaised).toBe(true);
    expect(choosePoses([arms], new Date()).celebrating?.crop).toBe("waistUp");

    const sit = analysePhoto(
      info("sit"),
      result("sit", { poses: [{ landmarks: body({ 25: [0.38, 0.64, 0.9], 26: [0.62, 0.64, 0.9], 27: [0.38, 0.9, 0.9], 28: [0.62, 0.9, 0.9] }), box: [500, 150, 800, 700] }] }),
    );
    expect(sit.seated).toBe(true);
    expect(choosePoses([sit], new Date()).seated?.crop).toBe("fullBody");
  });

  it("skips group photos, blur, back views, spilled or merged masks, cut-off faces and small faces", () => {
    const two = analysePhoto(info("a"), result("a", { faces: [face(), face({ box: [900, 130, 995, 245] })] }));
    expect(two.usable).toBe(false);
    expect(two.reasons.join()).toMatch(/two prominent faces/);
    expect(analysePhoto(info("b"), result("b", { sharpness: 20 })).reasons.join()).toMatch(/not sharp/);
    expect(analysePhoto(info("c"), result("c", { faces: [], subject: { face: null, pose: 0 } })).reasons.join()).toMatch(/no face/);
    const spill = result("d");
    spill.mask = { ...spill.mask!, outside: 0.11 };
    expect(analysePhoto(info("d"), spill).reasons.join()).toMatch(/spills/);
    const merged = result("e");
    merged.mask = { ...merged.mask!, otherPerson: 0.2, mainShare: 0.6 };
    expect(analysePhoto(info("e"), merged).reasons.join()).toMatch(/another person overlaps/);
    expect(analysePhoto(info("f"), result("f", { faces: [face({ box: [0, 120, 100, 240] })] })).reasons.join()).toMatch(/cut off/);
    expect(analysePhoto(info("g"), result("g", { faces: [face({ box: [640, 150, 670, 190] })] })).reasons.join()).toMatch(/too small/);
    expect(analysePhoto(info("h"), { id: "h", ok: false, error: "unreadable" }).usable).toBe(false);
  });

  it("keeps only the crops that stay clear of a neighbour merged into the mask", () => {
    const merged = result("m", { poses: [{ landmarks: body({ 15: [0.4, 0.2, 0.9], 16: [0.6, 0.2, 0.9] }), box: [560, 100, 740, 700] }] });
    merged.mask = { ...merged.mask!, offBody: 0.1, offBodyUpper: 0.01 };
    const a = analysePhoto(info("m"), merged);
    expect(a.usable).toBe(true);
    expect(a.crops).toEqual(["head", "headShoulders"]);
    const chosen = choosePoses([a], new Date("2026-12-24T00:00:00Z"));
    expect(chosen.celebrating).toBeUndefined();
    expect(chosen.standing).toBeUndefined();
    expect(chosen.frontal?.crop).toBe("headShoulders");
    const upper = result("u");
    upper.mask = { ...upper.mask!, offBody: 0.1, offBodyUpper: 0.09 };
    expect(analysePhoto(info("u"), upper).crops).toEqual(["head"]);
  });

  it("fills a missing left/right only by mirroring a head-and-neck crop, marked flipped", () => {
    const right = analysePhoto(info("r"), result("r", { faces: [face({ yaw: 35, noseOffset: 0.4 })] }));
    const chosen = choosePoses([right], new Date("2026-12-24T00:00:00Z"));
    expect(chosen.threeQuarterRight).toMatchObject({ flipped: false, crop: "headShoulders" });
    expect(chosen.threeQuarterLeft).toMatchObject({ flipped: true, crop: "head" });
    expect(chosen.frontal).toBeUndefined();
    expect(chosen.profileLeft).toBeUndefined();
  });

  it("prefers the ESPN headshot for frontal and a fresher, sharper photo otherwise", () => {
    const head = analysePhoto(info("hs", { source: "headshot", date: undefined }), result("hs", { faces: [face({ box: [600, 140, 680, 240] })] }));
    const news = analysePhoto(info("nw"), result("nw", { faces: [face({ box: [580, 100, 720, 260] })] }));
    expect(choosePoses([news, head], new Date("2026-12-24T00:00:00Z")).frontal?.analysis.photo.id).toBe("hs");
  });
});

describe("looks: which pose each look wants", () => {
  it("covers every theme, with facing rules per side", () => {
    expect(Object.keys(LOOK_POSES).sort()).toEqual([...POSTER_THEMES].sort());
    expect(posePreference("SPLIT_GRUNGE_PROFILE", "A", "LEAD")[0]).toBe("profileLeft");
    expect(posePreference("SPLIT_GRUNGE_PROFILE", "B", "LEAD")[0]).toBe("profileRight");
    expect(posePreference("MONOCHROME_FACEOFF", "A", "LEAD")[0]).toBe("profileRight");
    expect(posePreference("MONOCHROME_FACEOFF", "B", "LEAD")[0]).toBe("profileLeft");
    expect(posePreference("MONOCHROME_FACEOFF", "A", "SUPPORT")[0]).toBe("frontal");
    expect(posePreference("MATCHDAY_GLOW_SPLIT", "A", "LEAD")).toEqual(["threeQuarterRight", "frontal"]);
    expect(posePreference("MATCHDAY_GLOW_SPLIT", "B", "LEAD")).toEqual(["threeQuarterLeft", "frontal"]);
    expect(posePreference("EDITORIAL_CHESTERFIELD", "A", "LEAD")[0]).toBe("seated");
    expect(posePreference("DIAGONAL_SIX_SLICE", "B", "SUPPORT").slice(0, 2)).toEqual(["celebrating", "roaring"]);
    expect(posePreference("NEON_ENERGY_BEAM", "A", "LEAD").slice(0, 2)).toEqual(["roaring", "frontal"]);
    expect(posePreference("SPLIT_PANEL_CHIAROSCURO", "A", "LEAD")[0]).toBe("frontal");
  });

  it("falls back down the list, and to nothing", () => {
    const entry = { url: "poses/x/frontal.webp", w: 1, h: 1, yaw: 0, eyes: [0, 0, 0] as [number, number, number], bbox: [0, 0, 1, 1] as [number, number, number, number], flipped: false, crop: "head" as const, source: "headshot" as const };
    expect(pickPose("MATCHDAY_GLOW_SPLIT", "A", "LEAD", { frontal: entry })?.key).toBe("frontal");
    expect(pickPose("EDITORIAL_CHESTERFIELD", "A", "LEAD", { threeQuarterLeft: entry })).toBeNull();
    expect(pickPose("EDITORIAL_CHESTERFIELD", "A", "LEAD", undefined)).toBeNull();
  });
});

// ---------------------------------------------------------------------------------------------- cut-outs

async function photoAndMask(dir: string, name: string, w: number, h: number, maskBox: [number, number, number, number], alpha = false) {
  const path = join(dir, `${name}.${alpha ? "png" : "jpg"}`);
  const base = sharp({ create: { width: w, height: h, channels: alpha ? 4 : 3, background: alpha ? { r: 90, g: 120, b: 160, alpha: 1 } : { r: 90, g: 120, b: 160 } } })
    .composite([{ input: Buffer.from(`<svg xmlns="http://www.w3.org/2000/svg" width="${w}" height="${h}"><rect x="0" y="0" width="${w / 2}" height="${h}" fill="#c84"/><rect x="0" y="0" width="${8 * name.length}" height="8" fill="#fff"/></svg>`) }]);
  await (alpha ? base.png() : base.jpeg()).toFile(path);
  const [x0, y0, x1, y1] = maskBox;
  const maskPath = join(dir, `${name}.mask.png`);
  await sharp({ create: { width: w, height: h, channels: 3, background: "#000" } })
    .composite([{ input: Buffer.from(`<svg xmlns="http://www.w3.org/2000/svg" width="${w}" height="${h}"><rect x="${x0}" y="${y0}" width="${x1 - x0}" height="${y1 - y0}" fill="#fff"/></svg>`) }])
    .png()
    .toFile(maskPath);
  return { path, maskPath };
}

describe("cut-outs", () => {
  it("keeps the photo's pixels with the mask as alpha, never upscaled; a flip mirrors the metadata", async () => {
    const dir = mkdtempSync(join(tmpdir(), "cut-"));
    const { path, maskPath } = await photoAndMask(dir, "p", 1296, 729, [540, 100, 760, 729]);
    const r = result("p");
    r.mask = { ...r.mask!, path: maskPath };
    const a = analysePhoto(info("p", { path }), r);
    expect(a.usable).toBe(true);
    const plain = await renderCutout(a, "headShoulders", false);
    const meta = await sharp(plain.webp).metadata();
    expect([meta.format, meta.hasAlpha, meta.width, meta.height]).toEqual(["webp", true, plain.w, plain.h]);
    expect(plain.h).toBeLessThanOrEqual(729);
    expect(plain.meta.flipped).toBe(false);
    const stats = await sharp(plain.webp).stats();
    expect(stats.channels[3]!.min).toBe(0);
    expect(stats.channels[3]!.max).toBe(255);

    const flipped = await renderCutout({ ...a, yaw: 35 }, "head", true);
    expect(flipped.meta.flipped).toBe(true);
    expect(flipped.meta.yaw).toBe(-35);
    expect(flipped.meta.crop).toBe("head");
    const unflipped = await renderCutout({ ...a, yaw: 35 }, "head", false);
    expect(flipped.meta.eyes[0]).toBeCloseTo(unflipped.w - unflipped.meta.eyes[0], 0);
    expect(flipped.meta.bbox[0]).toBeCloseTo(unflipped.w - (unflipped.meta.bbox[0] + unflipped.meta.bbox[2]), 0);
  });
});

// ---------------------------------------------------------------------------------------------- the stage, end to end with fakes

describe("PoseStage with a recorded ESPN and a fake helper", () => {
  it("downloads only qualifying ESPN photos, measures them in one batch and writes the poses", async () => {
    const dir = mkdtempSync(join(tmpdir(), "stage-"));
    const imgDir = join(dir, "src-images");
    mkdirSync(imgDir);
    const headUrl = "https://a.espncdn.com/i/headshots/nba/players/full/6201001.png";
    const goodUrl = "https://a.espncdn.com/photo/2026/1220/r101_1296x729_16-9.jpg";
    const groupUrl = "https://a.espncdn.com/photo/2026/1218/r102_1296x729_16-9.jpg";
    const head = await photoAndMask(imgDir, "head", 520, 380, [150, 30, 370, 380], true);
    const good = await photoAndMask(imgDir, "good", 1296, 729, [540, 100, 760, 729]);
    const group = await photoAndMask(imgDir, "group", 1296, 729, [300, 100, 1000, 729]);
    const { readFileSync } = await import("node:fs");
    const images: Record<string, { bytes: Buffer; type: string; mask: string }> = {
      [headUrl]: { bytes: readFileSync(head.path), type: "image/png", mask: head.maskPath },
      [goodUrl]: { bytes: readFileSync(good.path), type: "image/jpeg", mask: good.maskPath },
      [groupUrl]: { bytes: readFileSync(group.path), type: "image/jpeg", mask: group.maskPath },
    };
    const espnJson = {
      "https://site.web.api.espn.com/apis/common/v3/sports/basketball/nba/athletes/6201001/overview": {
        news: [
          { images: [{ type: "header", url: goodUrl, alt: "BOSTON, MA - DECEMBER 20: Darius Whitfield #0 of the Boston Celtics celebrates", credit: "Photographer/Agency" }] },
          { images: [{ type: "Media", url: "https://a.espncdn.com/photo/2026/1221/video_thumb.jpg", alt: "Darius Whitfield of the Boston Celtics" }] },
          { images: [{ type: "header", url: "https://a.espncdn.com/photo/2026/0612/r100.jpg", alt: "Darius Whitfield of the Boston Celtics" }] },
        ],
      },
      "https://site.api.espn.com/apis/site/v2/sports/basketball/nba/news?team=2&limit=50": {
        articles: [
          { images: [{ type: "header", url: groupUrl, alt: "Darius Whitfield of the Boston Celtics" }] },
          { images: [{ type: "header", url: "https://a.espncdn.com/photo/2026/1219/r103.jpg", alt: "Darius Whitfield and Marcus Ellery of the Boston Celtics" }] },
        ],
      },
    };
    const asked: string[] = [];
    const json = recordedFetch(espnJson, asked);
    const fetchImpl: FetchLike = async (url, init) => {
      const img = images[url];
      if (img) {
        asked.push(url);
        return new Response(new Uint8Array(img.bytes), { status: 200, headers: { "content-type": img.type } });
      }
      return json(url, init);
    };
    const byHash = new Map(Object.entries(images).map(([url, v]) => [sha256Hex(url).slice(0, 16), { url, ...v }]));
    const batches: number[] = [];
    const helper = {
      analyse: async (list: Array<{ id: string; path: string }>, maskDir: string): Promise<HelperReport> => {
        batches.push(list.length);
        mkdirSync(maskDir, { recursive: true });
        const results: HelperResult[] = [];
        for (const item of list) {
          const src = byHash.get(basename(item.path).split(".")[0]!)!;
          const maskPath = join(maskDir, `${item.id}.png`);
          writeFileSync(maskPath, readFileSync(src.mask));
          if (src.url === headUrl) {
            results.push(
              result(item.id, {
                width: 520,
                height: 380,
                hasAlpha: true,
                faces: [face({ box: [200, 60, 320, 200], eyes: [260, 120, 50], chin: [260, 196], yaw: 2, noseOffset: 0.02 })],
                poses: [{ landmarks: body({ 11: [0.3, 0.86, 0.9], 12: [0.7, 0.86, 0.9], 23: [0.4, 1.3, 0.1], 24: [0.6, 1.3, 0.1] }), box: [100, 40, 420, 380] }],
                mask: { path: maskPath, source: "alpha", area: 0.4, box: [150, 30, 370, 380], outside: 0, components: 1, mainShare: 1, edges: { top: false, bottom: true, left: false, right: false } },
              }),
            );
          } else if (src.url === goodUrl) {
            const r = result(item.id, { faces: [face({ yaw: 34, noseOffset: 0.4 })], poses: [{ landmarks: body({ 15: [0.4, 0.2, 0.9], 16: [0.6, 0.2, 0.9] }), box: [560, 100, 740, 700] }] });
            r.mask = { ...r.mask!, path: maskPath };
            results.push(r);
          } else {
            const r = result(item.id, { faces: [face(), face({ box: [900, 130, 995, 245] })] });
            r.mask = { ...r.mask!, path: maskPath };
            results.push(r);
          }
        }
        return { helper: POSE_HELPER_VERSION, results };
      },
    };
    const out = join(dir, "out");
    const stage = new PoseStage({
      espn: new EspnClient({ fetch: fetchImpl, tries: 1 }),
      fetch: fetchImpl,
      helper,
      store: new LocalStorage(out),
      cacheDir: join(out, ".cache"),
      now: new Date("2026-12-24T18:00:00Z"),
      log: silentLogger,
    });
    const athlete = { id: "espn:6201001", fullName: "Darius Whitfield", shortName: "D. Whitfield", teamId: "2", teamName: "Boston Celtics", role: "LEAD" as const, photoUrl: headUrl };
    const query = { athlete, sport: "NBA" as const, sportPath: "basketball", league: "nba", season: "2026/27", clubs: ["Boston Celtics"], others: ["Marcus Ellery"] };
    const poses = (await stage.run([query])).get("espn:6201001")!;

    // Only the headshot, the captioned photo and the (later rejected) group photo were fetched.
    const fetchedImages = asked.filter((u) => u.includes("espncdn.com/"));
    expect(fetchedImages.sort()).toEqual([goodUrl, groupUrl, headUrl].sort());
    expect(batches).toEqual([3]);

    expect(Object.keys(poses).sort()).toEqual(["celebrating", "frontal", "threeQuarterLeft", "threeQuarterRight"]);
    expect(poses.frontal).toMatchObject({ source: "headshot", flipped: false, crop: "headShoulders" });
    expect(poses.threeQuarterRight).toMatchObject({ source: "news", flipped: false, yaw: 34, credit: "Photographer/Agency" });
    expect(poses.threeQuarterLeft).toMatchObject({ source: "news", flipped: true, crop: "head", yaw: -34 });
    expect(poses.celebrating).toMatchObject({ crop: "waistUp", flipped: false });
    for (const [key, e] of Object.entries(poses)) {
      expect(e!.url).toMatch(new RegExp(`^poses/espn-6201001/${key}\\.webp\\?v=[0-9a-f]{10}$`));
      const file = join(out, e!.url.split("?")[0]!);
      expect(existsSync(file)).toBe(true);
      const m = await sharp(file).metadata();
      expect([m.width, m.height, m.hasAlpha]).toEqual([e!.w, e!.h, true]);
      expect(e!.eyes).toHaveLength(3);
      expect(e!.bbox).toHaveLength(4);
    }

    // A second run reads the analysis cache: the helper is not called again.
    await stage.run([query]);
    expect(batches).toEqual([3]);
  });
});

// ---------------------------------------------------------------------------------------------- helper process

describe("PythonPoseHelper process handling", () => {
  it("finds the one photo that crashes the helper and measures the rest", async () => {
    const dir = mkdtempSync(join(tmpdir(), "crash-"));
    const script = join(dir, "stand_in.py");
    // A stand-in for py/poses.py: aborts the process (like a native MediaPipe crash) when the batch holds "boom".
    writeFileSync(
      script,
      [
        "import json, os, sys",
        "req = json.loads(sys.stdin.read())",
        "ids = [i['id'] for i in req['images']]",
        "if 'boom' in ids:",
        "    os.abort()",
        "print(json.dumps({'helper': 'poses-2', 'results': [{'id': i, 'ok': True} for i in ids]}))",
      ].join("\n"),
    );
    const helper = new PythonPoseHelper({ python: "python3", script, modelDir: dir, download: false });
    const images = ["a", "b", "boom", "c", "d"].map((id) => ({ id, path: join(dir, `${id}.jpg`) }));
    const rep = await helper.analyse(images, join(dir, "masks"));
    expect(rep.results!.map((r) => [r.id, r.ok])).toEqual([
      ["a", true],
      ["b", true],
      ["boom", false],
      ["c", true],
      ["d", true],
    ]);
  });
});

// ---------------------------------------------------------------------------------------------- the real helper (optional)

const helper = new PythonPoseHelper({ download: false });
const ready = await helper.check();
const modelsReady = ready.ok && Object.values(ready.models ?? {}).every(Boolean);

describe.skipIf(!modelsReady)("py/poses.py (runs when python, mediapipe and the models are installed)", () => {
  it("reports no face for a people-free picture", async () => {
    const dir = mkdtempSync(join(tmpdir(), "helper-"));
    const path = join(dir, "plain.jpg");
    await sharp({ create: { width: 640, height: 480, channels: 3, background: "#3a5f8a" } }).jpeg().toFile(path);
    const rep = await helper.analyse([{ id: "plain", path }], join(dir, "masks"));
    expect(rep.helper).toBe(POSE_HELPER_VERSION);
    expect(rep.results).toHaveLength(1);
    const r = rep.results![0]!;
    expect(r.ok).toBe(true);
    expect(r.faces).toEqual([]);
    expect(analysePhoto(info("plain", { path }), r, DEFAULT_GATES).usable).toBe(false);
  });
});
