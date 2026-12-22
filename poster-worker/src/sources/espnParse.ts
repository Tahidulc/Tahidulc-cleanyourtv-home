/**
 * Pure readers of ESPN's JSON: rosters into candidates, line-ups, statistical leaders, standings, team, venue and
 * season. Anything ESPN does not give is left out, never made up.
 */
import type { AthleteCandidate, CandidateStats } from "../resolve/athletes.js";
import type { TeamRef } from "../resolve/kits.js";
import type { Json } from "./espn.js";

export function str(v: unknown): string {
  return typeof v === "string" ? v.trim() : typeof v === "number" && Number.isFinite(v) ? String(v) : "";
}

function num(v: unknown): number | undefined {
  const n = typeof v === "number" ? v : typeof v === "string" && v.trim() !== "" ? Number(v) : NaN;
  return Number.isFinite(n) ? n : undefined;
}

function httpsOrUndefined(url: unknown): string | undefined {
  const u = str(url);
  return u.startsWith("https://") ? u : undefined;
}

/** "2026-27 English Premier League" -> "2026/27"; "2026" -> "2026"; else the year. */
export function seasonLabel(displayName: unknown, year?: unknown): string {
  const s = str(displayName);
  const split = /(\d{4})\s*[-/]\s*(\d{2,4})/.exec(s);
  if (split) return `${split[1]}/${split[2]!.slice(-2)}`;
  const single = /(\d{4})/.exec(s);
  if (single) return single[1]!;
  const y = num(year);
  return y ? String(y) : String(new Date().getUTCFullYear());
}

export function teamRefFrom(team: Json): TeamRef {
  const ref: TeamRef = {
    id: str(team?.id),
    name: str(team?.displayName) || str(team?.name) || str(team?.shortDisplayName),
  };
  const abbr = str(team?.abbreviation);
  if (abbr) ref.abbr = abbr;
  const color = str(team?.color);
  if (color) ref.color = color;
  const alt = str(team?.alternateColor);
  if (alt) ref.alternateColor = alt;
  return ref;
}

export interface VenueRef {
  id: string;
  name: string;
  city: string;
}

export function venueFrom(v: Json): VenueRef {
  return {
    id: str(v?.id),
    name: str(v?.fullName) || str(v?.displayName) || str(v?.court),
    city: str(v?.address?.city),
  };
}

const STAT_NAMES: Record<string, keyof CandidateStats> = {
  appearances: "appearances",
  totalGoals: "goals",
  goals: "goals",
  goalAssists: "assists",
  assists: "assists",
  starts: "starts",
  gamesStarted: "starts",
};

function statsFrom(a: Json): CandidateStats {
  const out: CandidateStats = {};
  const cats = a?.statistics?.splits?.categories;
  if (!Array.isArray(cats)) return out;
  for (const cat of cats) {
    for (const s of Array.isArray(cat?.stats) ? cat.stats : []) {
      const key = STAT_NAMES[str(s?.name)];
      const v = num(s?.value) ?? num(s?.displayValue);
      if (key && key !== "leader" && key !== "rank" && v !== undefined && out[key] === undefined) out[key] = v;
    }
  }
  return out;
}

function injuryOf(a: Json): string | undefined {
  const list = Array.isArray(a?.injuries) ? a.injuries : [];
  for (const inj of list) {
    const s = str(inj?.status) || str(inj?.type?.description) || str(inj?.type?.name);
    if (s) return s;
  }
  return undefined;
}

/** One ESPN athlete as a candidate. */
export function candidateFrom(a: Json, teamId: string, teamName: string, order: number, group?: string): AthleteCandidate | null {
  const espnId = str(a?.id);
  const fullName = str(a?.fullName) || str(a?.displayName) || `${str(a?.firstName)} ${str(a?.lastName)}`.trim();
  if (!espnId || !fullName) return null;
  const c: AthleteCandidate = {
    espnId,
    fullName,
    shortName: str(a?.shortName) || fullName,
    teamId,
    teamName,
    stats: statsFrom(a),
    order,
  };
  const jersey = str(a?.jersey);
  if (/^\d{1,3}$/.test(jersey)) c.jersey = jersey;
  const position = str(a?.position?.displayName) || str(a?.position?.name);
  if (position) c.position = position;
  const abbr = str(a?.position?.abbreviation);
  if (abbr) c.positionAbbr = abbr;
  const photo = httpsOrUndefined(a?.headshot?.href);
  if (photo) c.photoUrl = photo;
  const injury = injuryOf(a);
  if (injury) c.injuryStatus = injury;
  if (group) c.group = group;
  const role = str(a?.role) || str(a?.type);
  if (role && role !== "athlete") c.role = role;
  const status = str(a?.status?.type).toLowerCase();
  if (status && status !== "active") c.inactive = true;
  if (group && /practice/i.test(group)) c.inactive = true;
  return c;
}

export interface ParsedRoster {
  candidates: AthleteCandidate[];
  coachIds: string[];
  teamName: string;
}

/** A team roster (flat, or grouped like the NFL's) into candidates; ESPN's coach block into coach ids. */
export function parseRoster(json: Json, teamId: string, teamName: string): ParsedRoster {
  const name = str(json?.team?.displayName) || teamName;
  const candidates: AthleteCandidate[] = [];
  const athletes = Array.isArray(json?.athletes) ? json.athletes : [];
  let order = 0;
  for (const entry of athletes) {
    if (entry && Array.isArray(entry.items)) {
      const group = str(entry.position) || str(entry.name);
      for (const a of entry.items) {
        const c = candidateFrom(a, teamId, name, order++, group);
        if (c) candidates.push(c);
      }
    } else {
      const c = candidateFrom(entry, teamId, name, order++);
      if (c) candidates.push(c);
    }
  }
  const coach = Array.isArray(json?.coach) ? json.coach : [];
  return { candidates, coachIds: coach.map((c: Json) => str(c?.id)).filter(Boolean), teamName: name };
}

export interface Lineup {
  starters: Set<string>;
  squad: Set<string>;
}

/** Published line-ups from an event summary, by team id; a side without a roster list is absent. */
export function parseLineups(summary: Json): Map<string, Lineup> {
  const out = new Map<string, Lineup>();
  for (const side of Array.isArray(summary?.rosters) ? summary.rosters : []) {
    const teamId = str(side?.team?.id);
    const roster = Array.isArray(side?.roster) ? side.roster : [];
    if (!teamId || roster.length === 0) continue;
    const lineup: Lineup = { starters: new Set(), squad: new Set() };
    for (const p of roster) {
      const id = str(p?.athlete?.id);
      if (!id) continue;
      lineup.squad.add(id);
      if (p?.starter === true) lineup.starters.add(id);
    }
    if (lineup.starters.size > 0) out.set(teamId, lineup);
  }
  return out;
}

/** Statistical leaders a scoreboard lists for one competitor: athlete id -> number of categories led. */
export function parseLeaders(competitor: Json): Map<string, number> {
  const byAthlete = new Map<string, Set<string>>();
  for (const cat of Array.isArray(competitor?.leaders) ? competitor.leaders : []) {
    const category = str(cat?.name).replace(/Leaders?$/i, "").toLowerCase();
    for (const l of Array.isArray(cat?.leaders) ? cat.leaders : []) {
      const id = str(l?.athlete?.id);
      if (!id || !category) continue;
      if (!byAthlete.has(id)) byAthlete.set(id, new Set());
      byAthlete.get(id)!.add(category);
    }
  }
  return new Map([...byAthlete].map(([id, cats]) => [id, cats.size]));
}

export interface TableRow {
  teamId: string;
  teamName: string;
  rank: number;
}

/** A league table (every group merged), best first. */
export function parseStandings(json: Json): TableRow[] {
  const rows: TableRow[] = [];
  const groups = Array.isArray(json?.children) ? json.children : json?.standings ? [json] : [];
  let index = 0;
  for (const g of groups) {
    for (const e of Array.isArray(g?.standings?.entries) ? g.standings.entries : []) {
      const teamId = str(e?.team?.id);
      if (!teamId) continue;
      const rankStat = (Array.isArray(e?.stats) ? e.stats : []).find((s: Json) => str(s?.name) === "rank");
      const rank = num(rankStat?.value) ?? num(rankStat?.displayValue) ?? index + 1;
      rows.push({ teamId, teamName: str(e?.team?.displayName) || str(e?.team?.name), rank });
      index++;
    }
  }
  const seen = new Set<string>();
  return rows
    .map((r, i) => ({ r, i }))
    .sort((a, b) => a.r.rank - b.r.rank || a.i - b.i)
    .map((x) => x.r)
    .filter((r) => (seen.has(r.teamId) ? false : (seen.add(r.teamId), true)));
}

/** Clubs of a competition from ESPN's teams list, in listed order (cups have no table). */
export function parseTeamsList(json: Json): TableRow[] {
  const teams = json?.sports?.[0]?.leagues?.[0]?.teams;
  if (!Array.isArray(teams)) return [];
  return teams
    .map((t: Json, i: number) => ({ teamId: str(t?.team?.id), teamName: str(t?.team?.displayName), rank: i + 1 }))
    .filter((r: TableRow) => r.teamId);
}

export interface F1Standings {
  constructors: Array<{ id: string; name: string; color: string; rank: number }>;
  drivers: Array<{ id: string; fullName: string; shortName: string; rank: number }>;
}

export function parseF1Standings(json: Json): F1Standings {
  const out: F1Standings = { constructors: [], drivers: [] };
  for (const child of Array.isArray(json?.children) ? json.children : []) {
    const entries = Array.isArray(child?.standings?.entries) ? child.standings.entries : [];
    entries.forEach((e: Json, i: number) => {
      const rankStat = (Array.isArray(e?.stats) ? e.stats : []).find((s: Json) => str(s?.name) === "rank");
      const rank = num(rankStat?.value) ?? num(rankStat?.displayValue) ?? i + 1;
      if (e?.team) {
        out.constructors.push({ id: str(e.team.id), name: str(e.team.displayName) || str(e.team.name), color: str(e.team.color), rank });
      } else if (e?.athlete) {
        const full = str(e.athlete.displayName) || str(e.athlete.name);
        out.drivers.push({ id: str(e.athlete.id), fullName: full, shortName: str(e.athlete.shortName) || full, rank });
      }
    });
  }
  out.constructors.sort((a, b) => a.rank - b.rank);
  out.drivers.sort((a, b) => a.rank - b.rank);
  return out;
}

/** The three-letter nation code from ESPN's flag file (".../countries/500/esp.png" -> "ESP"). */
export function nationFromFlag(flag: Json): string | undefined {
  const m = /\/countries\/\d+\/([a-z]{3})\.png/i.exec(str(flag?.href));
  return m ? m[1]!.toUpperCase() : undefined;
}
