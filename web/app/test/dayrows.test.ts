import { describe, expect, it } from "vitest";
import { dayKey, dayOrder, inSeason, part, windowOf } from "../src/data/dayrows";

const at = (y: number, m: number, d: number, h = 12) => new Date(y, m - 1, d, h, 0, 0);

describe("day rows (tvapp engine/DayRows)", () => {
  it("knows the part of the day", () => {
    expect(part(at(2026, 12, 21, 4))).toBe("late");
    expect(part(at(2026, 12, 21, 5))).toBe("morning");
    expect(part(at(2026, 12, 21, 12))).toBe("afternoon");
    expect(part(at(2026, 12, 21, 17))).toBe("evening");
    expect(part(at(2026, 12, 21, 21))).toBe("late");
    expect(dayKey(at(2026, 12, 21, 18))).toBe("2026-12-21|evening");
  });

  it("knows a season, one over the new year too", () => {
    expect(inSeason("12-01/12-31", at(2026, 12, 21))).toBe(true);
    expect(inSeason("12-01/12-31", at(2026, 11, 30))).toBe(false);
    expect(inSeason("12-31/01-01", at(2027, 1, 1))).toBe(true);
    expect(inSeason("12-31/01-01", at(2027, 1, 2))).toBe(false);
    expect(inSeason("nonsense", at(2027, 1, 2))).toBe(false);
  });

  it("brings every turning row round within a few days, none twice in a day", () => {
    const rows = Array.from({ length: 10 }, (_, i) => i);
    const seen = new Set<number>();
    for (let d = 100; d < 103; d++) {
      const w = windowOf(rows, 4, d, 7);
      expect(new Set(w).size).toBe(4);
      w.forEach((x) => seen.add(x));
    }
    expect(seen.size).toBe(10);
  });

  it("orders a day's rows the same all day, and differently another day", () => {
    const all = [
      { id: "head1", when: "head" },
      { id: "head2", when: "head" },
      { id: "xmas", when: "season:12-01/12-31" },
      { id: "summer", when: "season:06-21/08-31" },
      { id: "tonight", when: "part:evening" },
      { id: "morning", when: "part:morning" },
      { id: "mood1", when: "pick:mood" },
      { id: "mood2", when: "pick:mood" },
      ...Array.from({ length: 9 }, (_, i) => ({ id: "g" + i, when: "" })),
    ];
    const a = dayOrder(all, "home", at(2026, 12, 21, 18)).map((e) => e.id);
    expect(dayOrder(all, "home", at(2026, 12, 21, 20)).map((e) => e.id)).toEqual(a);
    expect(a.slice(1, 3)).toEqual(["xmas", "tonight"]);
    expect(a).not.toContain("summer");
    expect(a).not.toContain("morning");
    expect(a.filter((x) => x.startsWith("head"))).toHaveLength(2);
    expect(a.filter((x) => x.startsWith("mood"))).toHaveLength(1);
    expect(a.filter((x) => x.startsWith("g"))).toHaveLength(4);
    const b = dayOrder(all, "home", at(2026, 12, 22, 18)).map((e) => e.id);
    expect(b).not.toEqual(a);
  });
});
