/** Times as the screens show them: the family's own clock (12 or 24 hour as their locale has it). */

const clock = new Intl.DateTimeFormat(undefined, { hour: "numeric", minute: "2-digit" });
const dayFmt = new Intl.DateTimeFormat(undefined, { weekday: "short", day: "numeric", month: "short" });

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
