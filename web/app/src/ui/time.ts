/**
 * Times as the screens show them: the family's own clock (12 or 24 hour as their locale has it), or as Settings ›
 * Appearance › Programme times sets it (setTimes).
 */

let clock = new Intl.DateTimeFormat(undefined, { hour: "numeric", minute: "2-digit" });
const dayFmt = new Intl.DateTimeFormat(undefined, { weekday: "short", day: "numeric", month: "short" });

/** "auto": the computer's own; "24" or "12": always that. */
export function setTimes(mode: "auto" | "24" | "12"): void {
  clock = new Intl.DateTimeFormat(undefined, mode === "auto" ? { hour: "numeric", minute: "2-digit" } : { hour: mode === "24" ? "2-digit" : "numeric", minute: "2-digit", hour12: mode === "12" });
}

export const time = (ms: number) => clock.format(ms);
export const day = (ms: number) => dayFmt.format(ms);
export const range = (a: number, b: number) => `${time(a)} – ${time(b)}`;

/** "45 min left", "1 h 10 min" */
export function minutes(ms: number): string {
  const m = Math.max(0, Math.round(ms / 60_000));
  if (m < 60) return `${m} min`;
  const hrs = Math.floor(m / 60);
  return m % 60 ? `${hrs} h ${m % 60} min` : `${hrs} h`;
}

export const HALF_HOUR = 30 * 60_000;
export const floorHalfHour = (t: number) => Math.floor(t / HALF_HOUR) * HALF_HOUR;
