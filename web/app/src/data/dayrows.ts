/**
 * The day's rows of Home, as tvapp engine/DayRows.java picks them: which rows show and in what order changes with the
 * day, the same all day long, so nothing jumps while the family browses (the day, its part and the page are the only
 * seeds):
 *
 *   - a page's first rows always first; its head rows always, in the day's order;
 *   - a seasonal row while it is in season ("season:12-01/12-31"), early on the page;
 *   - the row for the part of the day ("part:evening": morning from 05:00, afternoon 12:00, evening 17:00, late 21:00);
 *   - one of each "pick:<group>" a day, going round them all;
 *   - and the rest taken in turn: a window of them, a different one each day, so every row comes up within a few days;
 *     the day's choice then shuffled.
 *
 * Pure: no DOM, no clock of its own (the time is given). Home's live rows that use it are in screens/home.ts.
 */

export const PARTS = ["morning", "afternoon", "evening", "late"] as const;
export type Part = (typeof PARTS)[number];

/** How many of the turning rows Home takes each day. */
export const HOME_TAKE = 4;

export interface DayEntry {
  id: string;
  /** "first", "head", "season:MM-DD/MM-DD", "part:<part>", "pick:<group>", or "" (a turning row). */
  when: string;
}

/** The part of the day a time is in. */
export function part(at: Date): Part {
  const h = at.getHours();
  if (h >= 5 && h < 12) return "morning";
  if (h >= 12 && h < 17) return "afternoon";
  if (h >= 17 && h < 21) return "evening";
  return "late";
}

/** The day's number (days since 1970 on this computer's calendar). */
export function dayNumber(at: Date): number {
  return Math.floor(Date.UTC(at.getFullYear(), at.getMonth(), at.getDate()) / 86_400_000);
}

/** What the day's rows hang on ("2026-11-24|evening"): the page is made again when it changes. */
export function dayKey(at: Date): string {
  const p = (n: number) => String(n).padStart(2, "0");
  return `${at.getFullYear()}-${p(at.getMonth() + 1)}-${p(at.getDate())}|${part(at)}`;
}

/** Whether a day is in a season "MM-DD/MM-DD" (both days in it; one that runs over the new year too). */
export function inSeason(season: string, at: Date): boolean {
  const ends = season.split("/");
  if (ends.length !== 2) return false;
  const md = (s: string) => {
    const [m, d] = s.trim().split("-").map(Number);
    return m * 100 + d;
  };
  const from = md(ends[0]), to = md(ends[1]), now = (at.getMonth() + 1) * 100 + at.getDate();
  if (!Number.isFinite(from) || !Number.isFinite(to)) return false;
  return from <= to ? now >= from && now <= to : now >= from || now <= to;
}

/** A small seeded random (mulberry32): the same seed, the same numbers. */
export function seeded(seed: number): () => number {
  let a = seed >>> 0;
  return () => {
    a = (a + 0x6d2b79f5) >>> 0;
    let t = a;
    t = Math.imul(t ^ (t >>> 15), t | 1);
    t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

export function hash(s: string): number {
  let h = 0;
  for (let i = 0; i < s.length; i++) h = (Math.imul(h, 31) + s.charCodeAt(i)) | 0;
  return h;
}

/** Shuffled in place by a seeded random (Fisher–Yates, as Collections.shuffle). */
export function shuffle<T>(a: T[], rnd: () => number): T[] {
  for (let i = a.length - 1; i > 0; i--) {
    const j = Math.floor(rnd() * (i + 1));
    [a[i], a[j]] = [a[j], a[i]];
  }
  return a;
}

/**
 * n of the rows for a day: a window of them in an order of the page's own (seed), moved on by n each day, so every row
 * comes up within size / n days, and none twice in a day.
 */
export function windowOf<T>(rows: T[], n: number, day: number, seed: number): T[] {
  const order = shuffle([...rows], seeded(seed));
  const size = order.length;
  if (!size) return [];
  const k = Math.min(n, size);
  const start = (((day * k) % size) + size) % size;
  const out: T[] = [];
  for (let i = 0; i < k; i++) out.push(order[(start + i) % size]);
  return out;
}

/** A page's rows on a day at a time, in their order. */
export function dayOrder<T extends DayEntry>(all: T[], page: string, at: Date, take = HOME_TAKE): T[] {
  const d = dayNumber(at);
  const rnd = seeded(d * 1_000_003 + hash(page));
  const first: T[] = [], heads: T[] = [], season: T[] = [], parts: T[] = [], turning: T[] = [];
  const groups = new Map<string, T[]>();
  const nowPart = part(at);
  for (const e of all) {
    const w = e.when;
    if (w === "first") first.push(e);
    else if (w === "head") heads.push(e);
    else if (w.startsWith("season:")) {
      if (inSeason(w.slice(7), at)) season.push(e);
    } else if (w.startsWith("part:")) {
      if (w.slice(5) === nowPart) parts.push(e);
    } else if (w.startsWith("pick:")) {
      const g = w.slice(5);
      groups.set(g, [...(groups.get(g) ?? []), e]);
    } else turning.push(e);
  }
  shuffle(heads, rnd);
  const today = windowOf(turning, take, d, hash(page));
  for (const [g, list] of groups) {
    const order = shuffle([...list], seeded(hash(page) * 31 + hash(g)));
    today.push(order[((d % order.length) + order.length) % order.length]);
  }
  shuffle(today, rnd);
  const out = [...first];
  if (heads.length) out.push(heads.shift()!);
  out.push(...season, ...parts, ...heads, ...today);
  return out;
}
