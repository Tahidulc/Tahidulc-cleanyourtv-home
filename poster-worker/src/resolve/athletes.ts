/**
 * Which real athletes a poster shows. Pure: works on candidate pools the fixture resolver read from ESPN.
 *
 * Rules (CONTRACT.md counts per theme):
 *  - current-season roster only, NEVER managers, coaches or staff (position or role matching
 *    manager|coach|staff|assistant|trainer, ESPN's `coach` entries, NFL practice-squad groups);
 *  - injured or suspended players (ESPN status Out, Suspended, Doubtful, injured reserve) only when there are not
 *    enough healthy ones, and then after every healthy one;
 *  - confirmed starters first when the event's line-ups are published;
 *  - otherwise by prominence: season stats when ESPN gives them (goals, assists, appearances, starts, the event's
 *    statistical leaders, championship rank), then position (football FW > MF > DF > GK), then who has a photo.
 * SCOREBOARD_TROPHY_GOAL_POPUP: six players from six different clubs of the competition, one per club, the
 * fixture's two clubs first when given, then the other clubs by league table.
 */
import { slotsFor, THEME_SPECS } from "../themes.js";
import type { AthleteRole, PosterTheme, ResolvedAthlete, SportType } from "../types.js";

export interface CandidateStats {
  goals?: number;
  assists?: number;
  appearances?: number;
  starts?: number;
  /** How many of the event's statistical-leader categories he leads (NBA, NFL scoreboards). */
  leader?: number;
  /** Championship position (F1 drivers), 1 = leader. */
  rank?: number;
}

export interface AthleteCandidate {
  /** ESPN id, no prefix. */
  espnId: string;
  fullName: string;
  shortName: string;
  jersey?: string;
  teamId: string;
  teamName: string;
  /** "Forward", "Quarterback", "Manager". */
  position?: string;
  /** "F", "QB", "CD-L". */
  positionAbbr?: string;
  photoUrl?: string;
  /** ESPN's injury status ("Out", "Day-To-Day", "Suspended", "Doubtful"). */
  injuryStatus?: string;
  /** ESPN roster group (NFL: "offense", "injuredReserveOrOut", "suspended", "practiceSquad"). */
  group?: string;
  /** Any role ESPN gives ("Head Coach"). */
  role?: string;
  /** Listed in ESPN's `coach` block or otherwise known to be staff. */
  isStaff?: boolean;
  /** Not on the active roster (status inactive, practice squad). */
  inactive?: boolean;
  /** In the published starting line-up. */
  starter?: boolean;
  /** In the published match squad (starters and substitutes). */
  inSquad?: boolean;
  stats: CandidateStats;
  /** Position in the source list, for stable ordering. */
  order: number;
}

export interface SidePool {
  teamId: string;
  teamName: string;
  candidates: AthleteCandidate[];
  /** ESPN coach ids of the team (never selected). */
  coachIds: string[];
  /** The event's line-ups are published for this side. */
  lineupsConfirmed: boolean;
}

export interface CompetitionClub {
  teamId: string;
  teamName: string;
  /** League table position, 1 = top; clubs without a table keep their listed order. */
  rank: number;
  pool: SidePool;
}

export interface AthleteSource {
  sport: SportType;
  pools: { sideA: SidePool; sideB: SidePool };
  /** The competition's clubs by table, for SCOREBOARD_TROPHY_GOAL_POPUP. */
  competitionClubs?: CompetitionClub[];
}

export interface AthleteSelection {
  theme: PosterTheme;
  sideA: ResolvedAthlete[];
  sideB: ResolvedAthlete[];
  /** SCOREBOARD_TROPHY_GOAL_POPUP: six players, one per club, and their clubs in order. */
  popup?: ResolvedAthlete[];
  clubs?: string[];
}

const STAFF = /manager|coach|staff|assistant|trainer/i;
const UNHEALTHY = /\b(out|suspended|suspension|doubtful|injured reserve|injured|ir)\b/i;
const UNHEALTHY_GROUPS = /injuredreserve|suspended/i;
const INACTIVE_GROUPS = /practicesquad|practice squad|inactive/i;

/** Staff by position, role, ESPN's coach block or group: never on a poster. */
export function isStaff(c: AthleteCandidate, coachIds: readonly string[] = []): boolean {
  if (c.isStaff) return true;
  if (coachIds.includes(c.espnId)) return true;
  return [c.position, c.positionAbbr, c.role, c.group].some((v) => typeof v === "string" && STAFF.test(v));
}

/** Injured or suspended (ESPN Out, Suspended, Doubtful; NFL injured-reserve and suspended groups). */
export function isUnhealthy(c: AthleteCandidate): boolean {
  if (c.group && UNHEALTHY_GROUPS.test(c.group.replace(/\s+/g, ""))) return true;
  return typeof c.injuryStatus === "string" && UNHEALTHY.test(c.injuryStatus);
}

function severity(c: AthleteCandidate): number {
  const s = `${c.injuryStatus ?? ""} ${c.group ?? ""}`.toLowerCase();
  if (s.includes("doubtful")) return 1;
  if (s.includes("suspend")) return 3;
  return 2;
}

/** Football line from ESPN's position name or abbreviation: 3 forward, 2 midfield, 1 defence, 0 goalkeeper. */
export function footballLine(position?: string, abbr?: string): number {
  const name = (position ?? "").toLowerCase();
  if (name.includes("goalkeeper")) return 0;
  if (name.includes("defender") || name.includes("back")) return 1;
  if (name.includes("midfield")) return 2;
  if (name.includes("forward") || name.includes("striker") || name.includes("wing")) return 3;
  const a = (abbr ?? "").toUpperCase();
  if (!a) return 2;
  if (a.startsWith("G")) return 0;
  if (/^(CD|CB|D|LB|RB|LWB|RWB|WB|SW)/.test(a)) return 1;
  if (/^(F|CF|ST|LW|RW|W|SS)/.test(a)) return 3;
  return 2;
}

const NFL_WEIGHTS: Record<string, number> = {
  QB: 5, RB: 4, WR: 4, TE: 3, FB: 2, DE: 2, DT: 2, LB: 2, OLB: 2, ILB: 2, MLB: 2, CB: 2, S: 2, FS: 2, SS: 2, DB: 2,
  OT: 1, T: 1, G: 1, OG: 1, C: 1, OL: 1, DL: 1, NT: 1, K: 0, P: 0, LS: 0, PK: 0,
};

export function positionWeight(sport: SportType, c: AthleteCandidate): number {
  if (sport === "FOOTBALL") return footballLine(c.position, c.positionAbbr);
  if (sport === "NFL") return NFL_WEIGHTS[(c.positionAbbr ?? "").toUpperCase()] ?? 1;
  return 1;
}

/** Season prominence from whatever stats ESPN gave; 0 when it gave none. */
export function statsScore(s: CandidateStats): number {
  let score = 0;
  score += 3 * (s.goals ?? 0);
  score += 2 * (s.assists ?? 0);
  score += 0.2 * (s.appearances ?? 0);
  score += 0.2 * (s.starts ?? 0);
  score += 5 * (s.leader ?? 0);
  if (s.rank && s.rank > 0) score += Math.max(0, 100 - s.rank);
  return score;
}

function hasPhoto(c: AthleteCandidate): boolean {
  return typeof c.photoUrl === "string" && c.photoUrl.startsWith("https://");
}

/** Sort key comparator: line-up tier, stats, position, photo, source order, id. */
function comparator(sport: SportType, lineups: boolean): (a: AthleteCandidate, b: AthleteCandidate) => number {
  const tier = (c: AthleteCandidate) => (!lineups ? 0 : c.starter ? 0 : c.inSquad ? 1 : 2);
  return (a, b) =>
    tier(a) - tier(b) ||
    statsScore(b.stats) - statsScore(a.stats) ||
    positionWeight(sport, b) - positionWeight(sport, a) ||
    Number(hasPhoto(b)) - Number(hasPhoto(a)) ||
    a.order - b.order ||
    (a.espnId < b.espnId ? -1 : a.espnId > b.espnId ? 1 : 0);
}

/**
 * The pool in poster order: staff and inactive players dropped; healthy players ranked; injured or suspended ones
 * appended (least serious first) only as far as needed to reach `needed`.
 */
export function rankPool(pool: SidePool, sport: SportType, needed: number): AthleteCandidate[] {
  const eligible = pool.candidates.filter((c) => !isStaff(c, pool.coachIds) && !c.inactive && c.fullName.trim() !== "");
  const seen = new Set<string>();
  const unique = eligible.filter((c) => (seen.has(c.espnId) ? false : (seen.add(c.espnId), true)));
  const cmp = comparator(sport, pool.lineupsConfirmed);
  const healthy = unique.filter((c) => !isUnhealthy(c)).sort(cmp);
  if (healthy.length >= needed) return healthy;
  const unhealthy = unique.filter((c) => isUnhealthy(c)).sort((a, b) => severity(a) - severity(b) || cmp(a, b));
  return [...healthy, ...unhealthy.slice(0, needed - healthy.length)];
}

export function roleFor(index: number): AthleteRole {
  return index === 0 ? "LEAD" : index === 1 ? "SUPPORT" : "SQUAD";
}

export function toResolved(c: AthleteCandidate, role: AthleteRole): ResolvedAthlete {
  const a: ResolvedAthlete = {
    id: `espn:${c.espnId}`,
    fullName: c.fullName,
    shortName: c.shortName || c.fullName,
    teamId: c.teamId,
    teamName: c.teamName,
    role,
  };
  if (c.jersey) a.jerseyNumber = c.jersey;
  if (c.position) a.position = c.position;
  if (hasPhoto(c)) a.photoUrl = c.photoUrl!;
  return a;
}

/** The first n of a ranked pool with roles: LEAD, SUPPORT, then SQUAD. */
export function pick(pool: SidePool, sport: SportType, n: number): ResolvedAthlete[] {
  return rankPool(pool, sport, n)
    .slice(0, n)
    .map((c, i) => toResolved(c, roleFor(i)));
}

/** The athletes one theme shows, with exact counts from CONTRACT.md. */
export function resolveAthletes(fixture: AthleteSource, theme: PosterTheme): AthleteSelection {
  if (THEME_SPECS[theme].competitionWide) {
    const clubs = fixture.competitionClubs ?? [];
    const popup = resolveTrophyPopup(fixture.sport, clubs, [fixture.pools.sideA, fixture.pools.sideB]);
    return { theme, sideA: [], sideB: [], popup: popup.athletes, clubs: popup.clubs };
  }
  const n = slotsFor(theme);
  return {
    theme,
    sideA: pick(fixture.pools.sideA, fixture.sport, n),
    sideB: pick(fixture.pools.sideB, fixture.sport, n),
  };
}

export const POPUP_CLUBS = 6;

/**
 * Six players from six different clubs, one per club: the fixture's clubs first (when given), then the other clubs
 * by table. A club with no eligible player is passed over for the next one.
 */
export function resolveTrophyPopup(
  sport: SportType,
  clubsByTable: CompetitionClub[],
  fixturePools: SidePool[] = [],
): { athletes: ResolvedAthlete[]; clubs: string[] } {
  const order: SidePool[] = [];
  const seen = new Set<string>();
  for (const p of fixturePools) {
    if (p && p.teamId && !seen.has(p.teamId)) {
      seen.add(p.teamId);
      // The fixture's own pool, merged with the table's pool of that club when it has more players.
      const fromTable = clubsByTable.find((c) => c.teamId === p.teamId)?.pool;
      order.push(p.candidates.length ? p : fromTable ?? p);
    }
  }
  for (const club of [...clubsByTable].sort((a, b) => a.rank - b.rank)) {
    if (seen.has(club.teamId)) continue;
    seen.add(club.teamId);
    order.push(club.pool);
  }
  const athletes: ResolvedAthlete[] = [];
  const clubs: string[] = [];
  for (const pool of order) {
    if (athletes.length >= POPUP_CLUBS) break;
    const best = rankPool(pool, sport, 1)[0];
    if (!best) continue;
    athletes.push(toResolved(best, roleFor(athletes.length)));
    clubs.push(pool.teamId);
  }
  return { athletes, clubs };
}

/**
 * The banner's goal-scorer swap: the scorer becomes the scoring side's LEAD when ESPN has a photo of him; otherwise
 * (no photo, not in either squad, a staff member) the selection is unchanged.
 */
export function applyGoalScorer(selection: AthleteSelection, fixture: AthleteSource, scorerId: string): AthleteSelection {
  const id = scorerId.replace(/^espn:/, "");
  for (const side of ["sideA", "sideB"] as const) {
    const pool = fixture.pools[side];
    const scorer = pool.candidates.find((c) => c.espnId === id);
    if (!scorer) continue;
    if (!hasPhoto(scorer) || isStaff(scorer, pool.coachIds)) return selection;
    const current = selection[side];
    if (current[0]?.id === `espn:${id}`) return selection;
    const size = Math.max(1, current.length);
    const rest = current.filter((a) => a.id !== `espn:${id}`);
    const next = [toResolved(scorer, "LEAD"), ...rest].slice(0, size).map((a, i) => ({ ...a, role: roleFor(i) }));
    return { ...selection, [side]: next };
  }
  return selection;
}
