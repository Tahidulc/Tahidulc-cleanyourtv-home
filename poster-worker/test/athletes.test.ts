import { describe, expect, it } from "vitest";
import {
  applyGoalScorer,
  isStaff,
  rankPool,
  resolveAthletes,
  resolveTrophyPopup,
  type AthleteCandidate,
  type CompetitionClub,
  type SidePool,
} from "../src/resolve/athletes.js";
import { THEME_SPECS } from "../src/themes.js";
import { POSTER_THEMES } from "../src/types.js";

let order = 0;
function cand(id: string, over: Partial<AthleteCandidate> = {}): AthleteCandidate {
  return {
    espnId: id,
    fullName: `Player ${id}`,
    shortName: `P. ${id}`,
    teamId: over.teamId ?? "T1",
    teamName: over.teamName ?? "Team One",
    position: "Midfielder",
    photoUrl: `https://img.example.com/${id}.png`,
    stats: {},
    order: order++,
    ...over,
  };
}

function pool(teamId: string, candidates: AthleteCandidate[], extra: Partial<SidePool> = {}): SidePool {
  return { teamId, teamName: `Team ${teamId}`, candidates: candidates.map((c) => ({ ...c, teamId })), coachIds: [], lineupsConfirmed: false, ...extra };
}

const squad = (teamId: string, n: number, prefix: string) =>
  Array.from({ length: n }, (_, i) => cand(`${prefix}${i + 1}`, { teamId, stats: { goals: n - i } }));

describe("resolveAthletes", () => {
  it("never selects managers, coaches or staff, even when listed first", () => {
    const p = pool("A", [
      cand("m1", { position: "Manager", stats: { goals: 99 } }),
      cand("c1", { position: "Assistant Coach" }),
      cand("t1", { role: "Fitness Trainer" }),
      cand("s1", { group: "Staff" }),
      cand("k1", {}),
      cand("p1", { stats: { goals: 3 } }),
      cand("p2", { stats: { goals: 1 } }),
    ], { coachIds: ["k1"] });
    const ranked = rankPool(p, "FOOTBALL", 2).map((c) => c.espnId);
    expect(ranked).toEqual(["p1", "p2"]);
    expect(isStaff(cand("x", { position: "Head Coach" }))).toBe(true);
    expect(isStaff(cand("x", { isStaff: true }))).toBe(true);
    expect(isStaff(cand("x", { position: "Forward" }))).toBe(false);
  });

  it("drops injured or suspended players while enough healthy ones exist, and fills with them only if needed", () => {
    const p = pool("A", [
      cand("inj", { injuryStatus: "Out", stats: { goals: 20 } }),
      cand("sus", { injuryStatus: "Suspended", stats: { goals: 19 } }),
      cand("dbt", { injuryStatus: "Doubtful", stats: { goals: 18 } }),
      cand("h1", { stats: { goals: 2 } }),
      cand("h2", { stats: { goals: 1 } }),
      cand("dtd", { injuryStatus: "Day-To-Day", stats: { goals: 0 } }),
    ]);
    expect(rankPool(p, "FOOTBALL", 3).map((c) => c.espnId)).toEqual(["h1", "h2", "dtd"]);
    // Four needed, three healthy: the least serious (doubtful) fills the gap.
    expect(rankPool(p, "FOOTBALL", 4).map((c) => c.espnId)).toEqual(["h1", "h2", "dtd", "dbt"]);
  });

  it("prefers confirmed starters when line-ups are out", () => {
    const p = pool(
      "A",
      [cand("bench", { stats: { goals: 30 }, inSquad: true, starter: false }), cand("start", { stats: { goals: 1 }, starter: true, inSquad: true })],
      { lineupsConfirmed: true },
    );
    expect(rankPool(p, "FOOTBALL", 1)[0]!.espnId).toBe("start");
  });

  it("ranks by stats, then position (FW > MF > DF > GK), then having a photo", () => {
    const p = pool("A", [
      cand("gk", { position: "Goalkeeper" }),
      cand("df", { position: "Defender" }),
      cand("fw-nophoto", { position: "Forward", photoUrl: undefined }),
      cand("fw", { position: "Forward" }),
      cand("mf", { position: "Midfielder" }),
      cand("scorer", { position: "Defender", stats: { goals: 4, assists: 1 } }),
    ]);
    expect(rankPool(p, "FOOTBALL", 6).map((c) => c.espnId)).toEqual(["scorer", "fw", "fw-nophoto", "mf", "df", "gk"]);
  });

  it("gives every theme the exact count of the contract, with LEAD, SUPPORT, SQUAD roles", () => {
    const fixture = { sport: "FOOTBALL" as const, pools: { sideA: pool("A", squad("A", 8, "a")), sideB: pool("B", squad("B", 8, "b")) } };
    for (const theme of POSTER_THEMES) {
      if (THEME_SPECS[theme].competitionWide) continue;
      const sel = resolveAthletes(fixture, theme);
      const n = THEME_SPECS[theme].slotsPerSide;
      expect(sel.sideA.length, theme).toBe(n);
      expect(sel.sideB.length, theme).toBe(n);
      expect(sel.sideA[0]!.role).toBe("LEAD");
      if (n > 1) expect(sel.sideA[1]!.role).toBe("SUPPORT");
      if (n > 2) expect(sel.sideA[2]!.role).toBe("SQUAD");
      expect(sel.sideA.every((a) => a.id.startsWith("espn:a"))).toBe(true);
    }
    expect(THEME_SPECS.WPAP_POP_ART.slotsPerSide).toBe(4);
    expect(THEME_SPECS.BOKEH_TIERED_COLLAGE.slotsPerSide).toBe(3);
    expect(THEME_SPECS.SPLIT_PANEL_CHIAROSCURO.slotsPerSide).toBe(2);
    expect(THEME_SPECS.MATCHDAY_GLOW_SPLIT.slotsPerSide).toBe(1);
  });
});

describe("SCOREBOARD_TROPHY_GOAL_POPUP", () => {
  const clubs: CompetitionClub[] = ["C1", "C2", "C3", "C4", "C5", "C6", "C7", "C8"].map((id, i) => ({
    teamId: id,
    teamName: `Club ${id}`,
    rank: i + 1,
    pool: pool(id, id === "C3" ? [cand(`${id}-mgr`, { position: "Manager" })] : squad(id, 3, `${id}-`)),
  }));

  it("takes six players from six different clubs, one per club, both fixture clubs included", () => {
    const fixturePools = [pool("C8", squad("C8", 3, "x")), pool("C7", squad("C7", 3, "y"))];
    const r = resolveTrophyPopup("FOOTBALL", clubs, fixturePools);
    expect(r.athletes).toHaveLength(6);
    expect(new Set(r.clubs).size).toBe(6);
    expect(r.clubs.slice(0, 2)).toEqual(["C8", "C7"]);
    expect(r.clubs).not.toContain("C3"); // only a manager: passed over
    expect(r.clubs).toEqual(["C8", "C7", "C1", "C2", "C4", "C5"]);
    expect(new Set(r.athletes.map((a) => a.teamId)).size).toBe(6);
    expect(r.athletes[0]!.role).toBe("LEAD");
  });

  it("goes by the table without a fixture", () => {
    const r = resolveTrophyPopup("FOOTBALL", clubs);
    expect(r.clubs).toEqual(["C1", "C2", "C4", "C5", "C6", "C7"]);
  });

  it("is what resolveAthletes returns for the theme", () => {
    const fixture = { sport: "FOOTBALL" as const, pools: { sideA: pool("C8", squad("C8", 3, "x")), sideB: pool("C1", []) }, competitionClubs: clubs };
    const sel = resolveAthletes(fixture, "SCOREBOARD_TROPHY_GOAL_POPUP");
    expect(sel.popup).toHaveLength(6);
    expect(sel.clubs![0]).toBe("C8");
    expect(sel.clubs![1]).toBe("C1"); // the fixture's other club, from the table pool
    expect(sel.sideA).toEqual([]);
  });
});

describe("goal-scorer swap for the banner", () => {
  const a = pool("A", [cand("a1", { stats: { goals: 9 } }), cand("a2", { stats: { goals: 1 } }), cand("nophoto", { photoUrl: undefined }), cand("coach", { position: "Head Coach" })]);
  const b = pool("B", [cand("b1", { stats: { goals: 5 } })]);
  const fixture = { sport: "FOOTBALL" as const, pools: { sideA: a, sideB: b } };
  const sel = resolveAthletes(fixture, "SCOREBOARD_DIAGONAL_BANNER");

  it("makes the scorer the scoring side's LEAD when he has a photo", () => {
    expect(sel.sideA[0]!.id).toBe("espn:a1");
    const swapped = applyGoalScorer(sel, fixture, "espn:a2");
    expect(swapped.sideA).toHaveLength(1);
    expect(swapped.sideA[0]!.id).toBe("espn:a2");
    expect(swapped.sideA[0]!.role).toBe("LEAD");
    expect(swapped.sideB).toEqual(sel.sideB);
  });

  it("keeps the lead when the scorer has no photo, is staff, or is unknown", () => {
    expect(applyGoalScorer(sel, fixture, "nophoto")).toBe(sel);
    expect(applyGoalScorer(sel, fixture, "coach")).toBe(sel);
    expect(applyGoalScorer(sel, fixture, "espn:nobody")).toBe(sel);
  });
});
