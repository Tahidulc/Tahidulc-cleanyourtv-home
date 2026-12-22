import { createHash } from "node:crypto";
import { mkdtempSync, readFileSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { describe, expect, it } from "vitest";
import {
  emptyManifest,
  fixtureCacheKey,
  isFresh,
  MANIFEST_KEY,
  mergeFixture,
  plateHash,
  plateKeys,
  popupCacheKey,
  pruneFixtures,
  readManifest,
  serializeManifest,
  writeManifest,
  type ManifestFixture,
} from "../src/manifest.js";
import { makeKit } from "../src/resolve/kits.js";
import { LocalStorage } from "../src/store/storage.js";
import type { ResolvedFixtureArtContext } from "../src/types.js";
import { idsHash } from "../src/util/hash.js";

const sha = (s: string) => createHash("sha256").update(s).digest("hex");

function ctx(): ResolvedFixtureArtContext {
  const side = (id: string, type: "home" | "away") => ({
    id,
    name: `Team ${id}`,
    abbr: "TM",
    primaryColorName: "red",
    primaryHex: "#E10600",
    secondaryHex: "#FFFFFF",
    kit: makeKit(id, "2026/27", type, { primaryHex: "#E10600" }),
    athletes: [],
  });
  return {
    season: "2026/27",
    sport: "FOOTBALL",
    competitionId: "eng.1",
    competitionName: "Premier League",
    trophyDescription: "tall golden trophy",
    fixtureId: "761001",
    kickoff: "2026-12-26T17:30:00Z",
    sideA: side("359", "home"),
    sideB: side("360", "away"),
    venue: { name: "Somewhere", city: "Somecity", nightAerialDescription: "a stadium at night" },
  };
}

function fixture(kickoff: string, themes: ManifestFixture["themes"] = {}): ManifestFixture {
  const kit = { kitId: "k", type: "home" as const, primaryHex: "#000000", secondaryHex: "#FFFFFF", colorName: "black", description: "black kit with white trim" };
  return {
    league: "eng.1",
    sport: "FOOTBALL",
    season: "2026/27",
    competition: "PL",
    kickoff,
    generatedAt: kickoff,
    home: { id: "1", name: "A", abbr: "A" },
    away: { id: "2", name: "B", abbr: "B" },
    venue: { name: "", city: "" },
    resolvedHomeKit: kit,
    resolvedAwayKit: kit,
    athletes: { home: [], away: [] },
    themes,
  };
}

describe("cache keys (CONTRACT.md)", () => {
  it("fixture key: {season}_{theme}_{sport}_{fixtureId}_{homeKitId}_{awayKitId}_{athleteHash}_{promptVersion}", () => {
    const ids = ["espn:9", "espn:10", "espn:2"];
    const key = fixtureCacheKey(ctx(), "SPLIT_PANEL_CHIAROSCURO", ids);
    const hash = sha([...ids].sort().join(",")).slice(0, 10);
    expect(key).toBe(`2026-27_SPLIT_PANEL_CHIAROSCURO_FOOTBALL_761001_359-2026-27-home_360-2026-27-away_${hash}_p1`);
    expect(idsHash(ids)).toBe(hash);
    expect(fixtureCacheKey(ctx(), "SPLIT_PANEL_CHIAROSCURO", [...ids].reverse())).toBe(key);
  });

  it("goal pop-up key: {season}_SCOREBOARD_TROPHY_GOAL_POPUP_{sport}_{competitionId}_{clubsHash}_{promptVersion}", () => {
    const key = popupCacheKey("2026/27", "FOOTBALL", "eng.1", ["364", "359"]);
    expect(key).toBe(`2026-27_SCOREBOARD_TROPHY_GOAL_POPUP_FOOTBALL_eng.1_${sha("359,364").slice(0, 10)}_p1`);
  });

  it("plate files are content-addressed by provider, model, aspect and prompt", () => {
    const h = plateHash("procedural", "procedural-svg-1", "4:5", "a prompt");
    expect(h).toBe(sha("procedural\nprocedural-svg-1\n4:5\na prompt"));
    expect(plateHash("gemini", "procedural-svg-1", "4:5", "a prompt")).not.toBe(h);
    expect(plateKeys(h)).toEqual({ tv: `plates/${h}.tv.webp`, phone: `plates/${h}.phone.webp`, meta: `plates/${h}.json` });
  });
});

describe("posters_manifest.json", () => {
  it("skips a theme whose cache key already has its plates", () => {
    const t = { tvUrl: "plates/x.tv.webp", phoneUrl: "plates/x.phone.webp", cacheKey: "K" };
    expect(isFresh(t, "K")).toBe(true);
    expect(isFresh(t, "K2")).toBe(false);
    expect(isFresh({ cacheKey: "K" }, "K")).toBe(false);
    expect(isFresh(undefined, "K")).toBe(false);
  });

  it("merges a fixture without dropping the plates of themes this run did not touch", () => {
    const m = emptyManifest(new Date("2026-12-25T00:00:00Z"));
    mergeFixture(m, "1", fixture("2026-12-26T15:00:00Z", { NEON_ENERGY_BEAM: { cacheKey: "a", tvUrl: "t", phoneUrl: "p" } }));
    mergeFixture(m, "1", fixture("2026-12-26T15:00:00Z", { BROADCAST_CHEVRON: { cacheKey: "b", tvUrl: "t2", phoneUrl: "p2" } }));
    expect(Object.keys(m.fixtures["1"]!.themes).sort()).toEqual(["BROADCAST_CHEVRON", "NEON_ENERGY_BEAM"]);
  });

  it("prunes fixtures more than 7 days after kick-off", () => {
    const m = emptyManifest(new Date());
    m.fixtures.old = fixture("2026-12-01T15:00:00Z");
    m.fixtures.edge = fixture("2026-12-14T16:00:00Z");
    m.fixtures.soon = fixture("2026-12-26T15:00:00Z");
    const gone = pruneFixtures(m, new Date("2026-12-21T15:00:00Z"));
    expect(gone).toEqual(["old"]);
    expect(Object.keys(m.fixtures).sort()).toEqual(["edge", "soon"]);
  });

  it("writes atomically and reads back; a broken file reads as empty", async () => {
    const dir = mkdtempSync(join(tmpdir(), "manifest-"));
    const store = new LocalStorage(dir);
    const now = new Date("2026-12-25T12:00:00Z");
    const m = emptyManifest(now);
    m.fixtures.b = fixture("2026-12-27T15:00:00Z");
    m.fixtures.a = fixture("2026-12-26T15:00:00Z");
    await writeManifest(store, m, now);
    const raw = readFileSync(join(dir, MANIFEST_KEY), "utf8");
    expect(Object.keys(JSON.parse(raw).fixtures)).toEqual(["a", "b"]);
    expect(raw).toBe(serializeManifest(m));
    const back = await readManifest(store, now);
    expect(back.version).toBe(1);
    expect(back.promptVersion).toBe("p1");
    expect(Object.keys(back.fixtures)).toEqual(["a", "b"]);
    writeFileSync(join(dir, MANIFEST_KEY), "{ not json");
    expect((await readManifest(store, now)).fixtures).toEqual({});
  });
});
