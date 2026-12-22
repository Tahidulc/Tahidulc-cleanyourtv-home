import { readdirSync, readFileSync } from "node:fs";
import { join } from "node:path";
import { describe, expect, it } from "vitest";
import { expandInputs, parseArgs, parseSports, parseThemes } from "../src/cli.js";
import { loadBundle, runBundle, serializeDryRun } from "../src/dryrun.js";
import { COMPETITIONS, fallbackSeason, findCompetition, GENERIC_TROPHY, selectCompetitions, trophyFor } from "../src/resolve/competitions.js";
import { DynamicFixtureResolver } from "../src/resolve/fixtures.js";
import { FixtureKitResolver } from "../src/resolve/kits.js";
import { EspnClient, recordedFetch } from "../src/sources/espn.js";

const ROOT = join(import.meta.dirname, "..");
const FIXTURES = join(ROOT, "test", "fixtures");

describe("competitions", () => {
  it("maps our codes to ESPN's leagues", () => {
    const map = Object.fromEntries(COMPETITIONS.map((c) => [c.code, c.league]));
    expect(map).toMatchObject({
      PL: "eng.1",
      UCL: "uefa.champions",
      UEL: "uefa.europa",
      UECL: "uefa.europa.conf",
      LALIGA: "esp.1",
      SERIEA: "ita.1",
      BUNDESLIGA: "ger.1",
      LIGUE1: "fra.1",
      FACUP: "eng.fa",
      EFL: "eng.league_cup",
      NBA: "nba",
      NFL: "nfl",
      F1: "f1",
      UFC: "ufc",
      ATP: "atp",
      WTA: "wta",
    });
    expect(findCompetition("eng.1")!.code).toBe("PL");
    expect(trophyFor("nope")).toBe(GENERIC_TROPHY);
    expect(selectCompetitions(["nba"], null).map((c) => c.code)).toEqual(["NBA"]);
    expect(selectCompetitions(["football"], ["PL", "NBA"]).map((c) => c.code)).toEqual(["PL"]);
    expect(() => selectCompetitions(null, ["XYZ"])).toThrow(/unknown league/);
    expect(fallbackSeason("FOOTBALL", new Date("2026-12-21T00:00:00Z"))).toBe("2026/27");
    expect(fallbackSeason("FOOTBALL", new Date("2027-03-01T00:00:00Z"))).toBe("2026/27");
    expect(fallbackSeason("F1", new Date("2027-03-01T00:00:00Z"))).toBe("2027");
  });

  it("describes trophies by shape only, never by name", () => {
    for (const c of COMPETITIONS) {
      expect(c.trophy).not.toMatch(new RegExp(c.name, "i"));
      expect(c.trophy).not.toMatch(/\b(cup of|trophy of|named|called)\b/i);
    }
  });
});

describe("DynamicFixtureResolver", () => {
  it("keeps upcoming fixtures in the window, drops finished and later ones, and reads the venue from the event", async () => {
    const b = await loadBundle(join(FIXTURES, "pl-arsenal-v-manchester-united.json"));
    const out = await runBundle(b);
    expect(out.fixtures.map((f) => f.fixtureId)).toEqual(["761001"]);
    const ctx = out.fixtures[0]!.context;
    expect(ctx.venue).toMatchObject({ name: "Emirates Stadium", city: "London" });
    expect(ctx.venue.nightAerialDescription).not.toContain("Emirates");
    expect(ctx.competitionId).toBe("eng.1");
    expect(ctx.season).toBe("2026/27");
  });

  it("asks day by day when ESPN refuses a date range", async () => {
    const b = await loadBundle(join(FIXTURES, "nba-celtics-v-lakers.json"));
    const [rangeUrl, board] = Object.entries(b.responses).find(([u]) => u.includes("/scoreboard?dates="))!;
    const responses: Record<string, unknown> = { ...b.responses, [rangeUrl]: { __status: 400 } };
    responses["https://site.api.espn.com/apis/site/v2/sports/basketball/nba/scoreboard?dates=20261225"] = board;
    const asked: string[] = [];
    const espn = new EspnClient({ fetch: recordedFetch(responses, asked), tries: 1 });
    const resolver = new DynamicFixtureResolver({ espn, kitsFor: (season) => new FixtureKitResolver({ season }), now: () => new Date(b.now) });
    const fixtures = await resolver.upcoming({ hours: 48, competitions: [findCompetition("NBA")!] });
    expect(fixtures.map((f) => f.context.fixtureId)).toEqual(["401812345"]);
    expect(asked.filter((u) => /scoreboard\?dates=\d{8}$/.test(u))).toHaveLength(5);
  });

  it("finds F1 drivers through their constructor and UCL starters through the line-ups", async () => {
    const f1 = await runBundle(await loadBundle(join(FIXTURES, "f1-season-opener.json")));
    const ctx = f1.fixtures[0]!.context;
    expect(ctx.sport).toBe("F1");
    expect(ctx.sideA.athletes.map((a) => a.teamId)).toEqual([ctx.sideA.id, ctx.sideA.id]);
    expect(ctx.sideB.athletes.map((a) => a.teamId)).toEqual([ctx.sideB.id, ctx.sideB.id]);
    expect(ctx.sideA.kit.colorName).toBe("papaya orange");

    const ucl = await runBundle(await loadBundle(join(FIXTURES, "ucl-liverpool-v-bayern-munich.json")));
    const u = ucl.fixtures[0]!.context;
    // The benched forward with more goals is not the lead: the line-up is out.
    expect(u.sideA.athletes.slice(0, 5).map((a) => a.id)).not.toContain("espn:5103004");
    expect(u.sideB.athletes.map((a) => a.id)).not.toContain("espn:5107006"); // injured, out of the squad
  });
});

describe("dry run", () => {
  it("is offline, deterministic and matches the committed dry-run/*.json", async () => {
    const files = readdirSync(FIXTURES).filter((f) => f.endsWith(".json")).sort();
    expect(files).toHaveLength(4);
    for (const f of files) {
      const bundle = await loadBundle(join(FIXTURES, f));
      const once = serializeDryRun(await runBundle(bundle));
      const twice = serializeDryRun(await runBundle(bundle));
      expect(twice).toBe(once);
      expect(readFileSync(join(ROOT, "dry-run", `${bundle.name}.json`), "utf8")).toBe(once);
    }
  });
});

describe("cli", () => {
  it("parses options, themes, sports and input globs", async () => {
    const a = parseArgs(["generate-upcoming", "--hours=72", "--themes=SPLIT_PANEL_CHIAROSCURO,neon_energy_beam", "--dry-run"]);
    expect(a._).toEqual(["generate-upcoming"]);
    expect(a.hours).toBe("72");
    expect(a["dry-run"]).toBe(true);
    expect(parseThemes(a.themes as string)).toEqual(["SPLIT_PANEL_CHIAROSCURO", "NEON_ENERGY_BEAM"]);
    expect(parseThemes("all")).toBeNull();
    expect(() => parseThemes("NOPE")).toThrow(/unknown theme/);
    expect(parseSports("football,UFC")).toEqual(["football", "mma"]);
    expect(() => parseSports("cricket")).toThrow(/unknown sport/);
    const paths = await expandInputs([join(FIXTURES, "*.json")]);
    expect(paths.map((p) => p.split("/").pop())).toEqual(readdirSync(FIXTURES).filter((f) => f.endsWith(".json")).sort());
  });
});
