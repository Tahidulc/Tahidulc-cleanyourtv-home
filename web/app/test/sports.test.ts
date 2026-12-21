// The scoreboard's sums, pure (no canvas, no page): in step with the picture, the clock, when the board is up, the
// countdown, the bar's blocks, where pop-ups go, and the colours words are set in.

import { describe, expect, it } from "vitest";
import {
  addedWords,
  calibrated,
  carry,
  clockSecs,
  clockWords,
  countdown,
  delayFor,
  goalSide,
  inAddedTime,
  Line,
  minuteOf,
  phase,
  steadied,
  type Reading,
} from "../src/sports/clock";
import { BLACK, contrast, hex, inkOn, legible, MIN, NEAR_BLACK, WHITE } from "../src/sports/colours";
import { monogram, title } from "../src/sports/comps";
import { barSegs, edges, fit, MIN_FIT, pictureBox, popPlace } from "../src/sports/geometry";

describe("in step with the picture (InStep)", () => {
  it("shows the latest reading the picture has reached, the oldest until one is that old", () => {
    const line = new Line<string>();
    line.add(1_000, "0-0", "0-0");
    line.add(61_000, "1-0", "1-0");
    expect(line.shown(61_000, 60)).toBe("0-0");
    expect(line.shown(120_999, 60)).toBe("0-0");
    expect(line.shown(121_000, 60)).toBe("1-0");
    expect(line.shown(61_000, 0)).toBe("1-0");
    expect(line.lastChange).toBe(61_000);
    line.add(30_000, "late", "late");
    expect(line.latest()).toBe("1-0");
  });

  it("takes a channel's own delay, else the last one set; It's just happened only within five minutes", () => {
    expect(delayFor({ delays: { a: 45 }, usualDelay: 30 }, "a")).toBe(45);
    expect(delayFor({ delays: {}, usualDelay: 30 }, "b")).toBe(30);
    expect(delayFor({ delays: { a: 900 }, usualDelay: 30 }, "a")).toBe(180);
    expect(calibrated(10_000, 52_000)).toBe(42);
    expect(calibrated(10_000, 10_000 + 6 * 60_000)).toBe(-1);
    expect(calibrated(0, 5_000)).toBe(-1);
  });
});

describe("the clock (BoardClock)", () => {
  const reading = (detail: string, clockSec: number, seen: number): Reading => ({ seen, state: "in", halftime: false, clockSec, detail, since: seen });

  it("counts on from when its minute was first seen, and holds that while the minute does not move", () => {
    const r = reading("67'", 66 * 60, 1_000);
    expect(clockWords(clockSecs(r, 24_000))).toBe("66:23");
    const again = carry(r, reading("67'", 66 * 60, 31_000));
    expect(again.since).toBe(1_000);
    expect(carry(r, reading("68'", 67 * 60, 61_000)).since).toBe(61_000);
    expect(clockSecs({ ...r, halftime: true }, 24_000)).toBe(-1);
  });

  it("never steps back by a little, but takes a big correction", () => {
    expect(steadied(4000, 4010)).toBe(4010);
    expect(steadied(4000, 4040)).toBe(4000);
    expect(steadied(4100, 4010)).toBe(4100);
  });

  it("reads ESPN's minutes and the minutes added", () => {
    expect(minuteOf("45'+2'")).toBe(47);
    expect(minuteOf("67'")).toBe(67);
    expect(addedWords("90:30", "90'+1'", [2, 4])).toBe("+4");
    expect(addedWords("80:00", "81'", [2, 4])).toBe("");
    expect(addedWords("45:10", "45'+1'", [-1, -1])).toBe("");
    expect(inAddedTime("92:15", "90'+3'")).toBe(true);
    expect(inAddedTime("88:00", "89'")).toBe(false);
  });

  it("is up from twenty minutes before kick-off, rests a while into half time, goes after full time", () => {
    const now = 1_000_000_000;
    expect(phase(null, now + 18 * 60_000, now, -1, -1, false)).toBe("pre");
    expect(phase(null, now + 30 * 60_000, now, -1, -1, false)).toBe("away");
    const ht: Reading = { seen: now, state: "in", halftime: true, clockSec: 0, detail: "HT", since: now };
    expect(phase(ht, now, now, 5_000, -1, false)).toBe("up");
    expect(phase(ht, now, now, 30_000, -1, false)).toBe("rest");
    expect(phase(ht, now, now, 30_000, -1, true)).toBe("up");
    const ft: Reading = { ...ht, state: "post", halftime: false };
    expect(phase(ft, now, now, -1, 20_000, false)).toBe("up");
    expect(phase(ft, now, now, -1, 11 * 60_000, false)).toBe("away");
  });

  it("counts down to kick-off, and says who scored", () => {
    expect(countdown(17 * 60_000 + 42_000)).toBe("17:42");
    expect(countdown(1_500)).toBe("0:02");
    expect(countdown(-5)).toBe("0:00");
    expect(countdown(105 * 60_000)).toBe("1:45 h");
    expect(goalSide(1, 0, 1, 1)).toBe("away");
    expect(goalSide(1, 1, 2, 1)).toBe("home");
    expect(goalSide(1, 1, 1, 1)).toBe("");
  });
});

describe("the boards' layouts", () => {
  it("gives the bar's seven blocks, widened evenly to both sections", () => {
    const s = barSegs(40, 30, 28, 50);
    expect(s).toHaveLength(7);
    const wide = barSegs(40, 30, 28, 50, 20);
    expect(wide[2] - s[2]).toBeCloseTo(10);
    expect(wide[4] - s[4]).toBeCloseTo(10);
    const x = edges(s);
    expect(x[0]).toBe(0);
    expect(x[7]).toBeCloseTo(s.reduce((a, b) => a + b, 0));
  });

  it("sets words smaller to fit, never under the least", () => {
    expect(fit(20, 50, 100)).toBe(20);
    expect(fit(20, 100, 50)).toBe(10);
    expect(fit(20, 1000, 10)).toBe(20 * MIN_FIT);
  });

  it("finds the picture in a letterboxed stage, and keeps pop-ups in it", () => {
    const p = pictureBox(1600, 900, 1280, 720);
    expect(p).toEqual({ x: 0, y: 0, w: 1600, h: 900 });
    const tall = pictureBox(1600, 1000, 1280, 720);
    expect(tall.y).toBeCloseTo(50);
    const board = { x: 80, y: 45, w: 160, h: 90 };
    const out = popPlace("board", p, board, 300, 40);
    expect(out.y).toBeGreaterThan(board.y + board.h);
    const opposite = popPlace("opposite", p, board, 300, 40);
    expect(opposite.x + opposite.w).toBeCloseTo(1600 - 1600 * 0.05);
    expect(opposite.y + opposite.h).toBeCloseTo(900 - 900 * 0.05);
    const lower = popPlace("lower-third", p, board, 300, 40);
    expect(lower.x).toBeCloseTo((1600 - 300) / 2);
  });
});

describe("the boards' colours and words", () => {
  it("reads kit colours and sets words where they read", () => {
    expect(hex("c8102e")).toBe(0xffc8102e);
    expect(hex("#fff")).toBe(0xffffffff);
    expect(hex("nope", 1)).toBe(1);
    expect(contrast(WHITE, BLACK)).toBeCloseTo(21);
    expect(inkOn(0xff0b1033, MIN)).toBe(WHITE);
    expect(inkOn(0xfff5f5f5, MIN)).toBe(NEAR_BLACK);
    expect(contrast(legible(0xff777777, 0xff888888, MIN), 0xff888888)).toBeGreaterThanOrEqual(MIN);
  });

  it("names a competition in capitals, in letters while its logo is not there", () => {
    expect(title(" Premier League ")).toBe("PREMIER LEAGUE");
    expect(monogram("Premier League")).toBe("PL");
    expect(monogram("Bundesliga")).toBe("BUN");
    expect(monogram("")).toBe("");
  });
});
