import { describe, expect, it } from "vitest";
import { CLASH_THRESHOLD, colorName, deltaE2000, deltaEHex, hexToLab, normalizeHex } from "../src/color/lab.js";
import { applyClashRule, CORNER_BLUE, CORNER_RED, FixtureKitResolver, makeKit, TENNIS_NEUTRAL_A, TENNIS_NEUTRAL_B } from "../src/resolve/kits.js";

const SEASON = "2026/27";

describe("CIELAB and CIEDE2000", () => {
  it("matches the published Sharma et al. test vector", () => {
    const d = deltaE2000({ L: 50, a: 2.6772, b: -79.7751 }, { L: 50, a: 0, b: -82.7485 });
    expect(d.toFixed(4)).toBe("2.0425");
  });

  it("goes hex -> sRGB -> linear -> XYZ (D65) -> Lab", () => {
    const white = hexToLab("#FFFFFF");
    expect(white.L).toBeCloseTo(100, 3);
    expect(Math.abs(white.a)).toBeLessThan(0.01);
    expect(Math.abs(white.b)).toBeLessThan(0.01);
    const black = hexToLab("000");
    expect(black.L).toBeCloseTo(0, 6);
  });

  it("scores the contract's pairs", () => {
    expect(deltaEHex("#EF0107", "#DA291C")).toBeLessThan(CLASH_THRESHOLD); // Arsenal v Manchester United reds
    expect(deltaEHex("#C8102E", "#E70000")).toBeLessThan(CLASH_THRESHOLD);
    expect(deltaEHex("#E70000", "#0047AB")).toBeGreaterThanOrEqual(CLASH_THRESHOLD); // red v royal blue
    expect(deltaEHex("#FFFFFF", "#000000")).toBeCloseTo(100, 4);
  });

  it("names colours by the nearest of the named set", () => {
    expect(colorName("#1F4FBF")).toBe("royal blue");
    expect(colorName("#4169E1")).toBe("royal blue");
    expect(colorName("#FF8700")).toBe("papaya orange");
    expect(colorName("#6CABDD")).toBe("sky blue");
    expect(colorName("#0B1F4B")).toBe("navy");
    expect(colorName("#FFFFFF")).toBe("white");
    expect(colorName("#000000")).toBe("black");
    expect(colorName("not a colour")).toBe("grey");
  });

  it("normalises hex in every ESPN spelling", () => {
    expect(normalizeHex("ef0107")).toBe("#EF0107");
    expect(normalizeHex("#abc")).toBe("#AABBCC");
    expect(normalizeHex("")).toBeNull();
    expect(normalizeHex(null)).toBeNull();
  });
});

describe("FixtureKitResolver: the clash rule", () => {
  const arsenal = { id: "359", name: "Arsenal", color: "e20520", alternateColor: "003399" };
  const united = { id: "360", name: "Manchester United", color: "da020e", alternateColor: "4169E1" };

  it("Arsenal #EF0107 v Manchester United #DA291C: United switch to the royal-blue away kit", () => {
    const k = new FixtureKitResolver({
      season: SEASON,
      registry: {
        "soccer/359": { home: { primaryHex: "#EF0107", secondaryHex: "#FFFFFF" } },
        "soccer/360": { home: { primaryHex: "#DA291C", secondaryHex: "#FFFFFF" }, away: { primaryHex: "#4169E1", secondaryHex: "#FFFFFF" } },
      },
    });
    const d = k.resolveTeams("soccer", arsenal, united);
    expect(d.homeVsAwayHome).toBeLessThan(28);
    expect(d.home.kitId).toBe("359-2026-27-home");
    expect(d.away.kitId).toBe("360-2026-27-away");
    expect(d.away.type).toBe("away");
    expect(d.away.colorName).toBe("royal blue");
    expect(d.away.description).toBe("royal blue kit with white trim");
    expect(d.deltaE).toBeGreaterThanOrEqual(28);
  });

  it("falls back to ESPN's colours (home = color, away = alternateColor) for a team missing from the registry", () => {
    const k = new FixtureKitResolver({ season: SEASON });
    const kits = k.teamKits("soccer", united);
    expect(kits.source).toBe("espn");
    expect(kits.home.primaryHex).toBe("#DA020E");
    expect(kits.home.secondaryHex).toBe("#4169E1");
    expect(kits.away?.primaryHex).toBe("#4169E1");
    const d = k.resolveTeams("soccer", arsenal, united);
    expect(d.away.type).toBe("away");
  });

  it("takes the third kit when the away kit clashes too", () => {
    const home = makeKit("1", SEASON, "home", { primaryHex: "#E10600" });
    const away = {
      home: makeKit("2", SEASON, "home", { primaryHex: "#D2122E" }),
      away: makeKit("2", SEASON, "away", { primaryHex: "#C8102E" }),
      third: makeKit("2", SEASON, "third", { primaryHex: "#FFFFFF" }),
    };
    const d = applyClashRule(home, away);
    expect(d.away.type).toBe("third");
    expect(d.away.kitId).toBe("2-2026-27-third");
  });

  it("wears whichever of away/third is furthest when all clash", () => {
    const home = makeKit("1", SEASON, "home", { primaryHex: "#E10600" });
    const away = {
      home: makeKit("2", SEASON, "home", { primaryHex: "#E10600" }),
      away: makeKit("2", SEASON, "away", { primaryHex: "#D2122E" }),
      third: makeKit("2", SEASON, "third", { primaryHex: "#B5122E" }),
    };
    const d = applyClashRule(home, away);
    const dAway = deltaEHex("#E10600", "#D2122E");
    const dThird = deltaEHex("#E10600", "#B5122E");
    expect(dAway).toBeLessThan(28);
    expect(dThird).toBeLessThan(28);
    expect(d.away.type).toBe(dThird > dAway ? "third" : "away");
    expect(d.reason).toMatch(/every kit clashes/);
  });

  it("keeps both home kits when there is no clash", () => {
    const k = new FixtureKitResolver({ season: SEASON });
    const d = k.resolveTeams("nba", { id: "2", name: "a", color: "008348", alternateColor: "ffffff" }, { id: "13", name: "b", color: "552583", alternateColor: "fdb927" });
    expect(d.home.type).toBe("home");
    expect(d.away.type).toBe("home");
  });

  it("never invents a description: '<colour> kit with <trim> trim' unless the registry has one", () => {
    const plain = makeKit("9", SEASON, "home", { primaryHex: "#6CABDD", secondaryHex: "#FFFFFF" });
    expect(plain.description).toBe("sky blue kit with white trim");
    const written = makeKit("9", SEASON, "home", { primaryHex: "#6CABDD", description: "registry words" });
    expect(written.description).toBe("registry words");
  });
});

describe("FixtureKitResolver: sport palettes", () => {
  it("F1 uses the constructor registry by id or name, else ESPN's colour", () => {
    const k = new FixtureKitResolver({
      season: "2027",
      f1: { constructors: { "106892": { name: "Papaya Team", primaryHex: "#FF8700" }, "777": { name: "Other", primaryHex: "#00D2BE", aliases: ["Other Racing"] } } },
    });
    const d = k.resolveConstructors({ id: "106892", name: "x" }, { id: "555", name: "Other Racing" });
    expect(d.home.colorName).toBe("papaya orange");
    expect(d.home.description).toMatch(/^papaya orange livery with [a-z ]+ accents$/);
    expect(d.away.primaryHex).toBe("#00D2BE");
    const fallback = k.constructorKit({ id: "999", name: "Unknown", color: "DC0000" });
    expect(fallback.primaryHex).toBe("#DC0000");
    expect(fallback.description).toMatch(/livery/);
  });

  it("MMA and boxing: red corner v blue corner, a fighter's known colour wins, a clash falls back", () => {
    const k = new FixtureKitResolver({ season: "2026" });
    const d = k.resolveCorners({ id: "1", name: "A" }, { id: "2", name: "B" });
    expect(d.home.primaryHex).toBe(CORNER_RED);
    expect(d.away.primaryHex).toBe(CORNER_BLUE);
    expect(d.home.description).toBe("crimson corner colours");

    const known = new FixtureKitResolver({ season: "2026", corners: { fighters: { "1": { primaryHex: "#0A3D91" }, "2": { primaryHex: "#0B3A8F" } } } });
    const c = known.resolveCorners({ id: "1", name: "A" }, { id: "2", name: "B" });
    expect(c.home.primaryHex).toBe("#0A3D91");
    expect(c.away.primaryHex).toBe(CORNER_RED);
    expect(c.reason).toMatch(/clash/);
  });

  it("tennis: player, then nation, then the neutral pair", () => {
    const k = new FixtureKitResolver({ season: "2027", tennis: { nations: { ESP: { primaryHex: "#C60B1E" } } } });
    const d = k.resolveTennis({ id: "1", name: "A", nation: "ESP" }, { id: "2", name: "B" });
    expect(d.home.primaryHex).toBe("#C60B1E");
    expect(d.away.primaryHex).toBe(TENNIS_NEUTRAL_B);
    const n = new FixtureKitResolver({ season: "2027" }).resolveTennis({ id: "1", name: "A" }, { id: "2", name: "B" });
    expect([n.home.primaryHex, n.away.primaryHex]).toEqual([TENNIS_NEUTRAL_A, TENNIS_NEUTRAL_B]);
  });
});
