/**
 * Which British channel shows a game live (tvapp sports/Channels.java): the "Live" listings of the football channels
 * in the public schedule behind Sky's TV guide, matched to the two clubs and the kick-off. Read once per day each half
 * hour; a day that can't be read gives nothing (the broadcasters then come from ESPN and the competition's rights).
 */

import type { Game } from "../../../shared/sports";
import { text } from "../upstream";
import { FOOTBALL, fold } from "./matching";

export const skyHost = { base: "https://awk.epgsky.com" };

const FRESH_MS = 30 * 60_000;
const days = new Map<string, { at: number; events: Array<[string, string, number, number]> }>();

export function forgetSky(): void {
  days.clear();
}

function norm(s: string): string {
  return fold(s).replace(/ fc\b|\bfc /g, "").replace(/\s+/g, " ").trim();
}

const ALIAS: Array<[string, string]> = [
  ["spurs", "tottenham"], ["man utd", "manchester united"], ["man united", "manchester united"], ["man city", "manchester city"],
  ["nott'm forest", "nottingham forest"], ["wolves", "wolverhampton"], ["psg", "paris saint-germain"], ["inter", "internazionale"],
];

/** Pure: whether Sky's name for a side is the club, by ESPN's short name or its full one (Channels.side). */
export function sameSide(sky: string, shortName: string, full: string): boolean {
  let s = norm(sky);
  for (const [a, to] of ALIAS) if (s === a || s.startsWith(a + " ")) s = to + s.slice(a.length);
  const sh = norm(shortName);
  const f = norm(full);
  if (sh && (s === sh || s === f)) return true;
  return s.length >= 3 && !!f && (f === s || (f.startsWith(s + " ") && !["manchester", "sheffield", "real", "inter", "west", "aston", "paris"].includes(s)));
}

/** Pure: whether a "Live" listing ("Live UCL: Man United v RB Leipzig") is this game (Channels.listing). */
export function listing(title: string, g: Game): boolean {
  if (!title || !title.toLowerCase().startsWith("live")) return false;
  const v = title.indexOf(" v ");
  if (v < 0) return false;
  const colon = title.lastIndexOf(":", v);
  const t1 = title.slice(colon >= 0 ? colon + 1 : 4, v).trim();
  const t2 = title.slice(v + 3).trim();
  return (
    (sameSide(t1, g.home.name, g.home.full) && sameSide(t2, g.away.name, g.away.full)) ||
    (sameSide(t1, g.away.name, g.away.full) && sameSide(t2, g.home.name, g.home.full))
  );
}

async function schedule(day: string): Promise<Array<[string, string, number, number]>> {
  const had = days.get(day);
  if (had && Date.now() - had.at < FRESH_MS) return had.events;
  try {
    const ids = FOOTBALL.map((c) => c[0]).join(",");
    const body = JSON.parse(await text(`${skyHost.base}/hawk/linear/schedule/${day}/${ids}`, { timeoutMs: 10_000 }));
    const events: Array<[string, string, number, number]> = [];
    for (const s of Array.isArray(body?.schedule) ? body.schedule : []) {
      for (const e of Array.isArray(s?.events) ? s.events : []) {
        const st = Number(e?.st) * 1000;
        events.push([String(s?.sid ?? ""), String(e?.t ?? ""), st, st + Number(e?.d) * 1000]);
      }
    }
    days.set(day, { at: Date.now(), events });
    return events;
  } catch {
    return had?.events ?? [];
  }
}

/** Every British football channel Sky's guide lists g live on, best first (Channels.ukAll). */
export async function ukAll(g: Game): Promise<string[]> {
  if (!g.kickoff || g.sport !== "soccer") return [];
  const d = new Date(g.kickoff);
  const day = `${d.getUTCFullYear()}${String(d.getUTCMonth() + 1).padStart(2, "0")}${String(d.getUTCDate()).padStart(2, "0")}`;
  const events = await schedule(day);
  const out: string[] = [];
  for (const [sid, name] of FOOTBALL) {
    if (events.some(([s, t, st, en]) => s === sid && g.kickoff >= st && g.kickoff <= en && listing(t, g))) out.push(name);
  }
  return out;
}
