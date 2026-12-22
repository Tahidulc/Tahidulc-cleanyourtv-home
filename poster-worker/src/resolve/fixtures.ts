/**
 * DynamicFixtureResolver: upcoming and live fixtures from ESPN's public endpoints, each resolved into the art
 * context the prompt compiler reads (colours after the kit clash rule, venue, trophy) plus the athlete pools the
 * athlete rules pick from. Nothing about a player or a kit is hard-coded: everything comes from ESPN, the editable
 * registries under kits/, or the neutral defaults of CONTRACT.md.
 */
import type { Competition } from "./competitions.js";
import { pick, type AthleteCandidate, type CompetitionClub, type SidePool } from "./athletes.js";
import type { FixtureKitResolver, KitDecision, TeamRef } from "./kits.js";
import type { EspnClient, Json } from "../sources/espn.js";
import {
  candidateFrom,
  nationFromFlag,
  parseF1Standings,
  parseLeaders,
  parseLineups,
  parseRoster,
  parseStandings,
  parseTeamsList,
  seasonLabel,
  str,
  teamRefFrom,
  venueFrom,
  type Lineup,
  type VenueRef,
} from "../sources/espnParse.js";
import type { FixtureSide, Logger, ResolvedFixtureArtContext, SportType } from "../types.js";
import { silentLogger } from "../types.js";

export interface ResolvedFixture {
  competition: Competition;
  /** "pre" (upcoming) or "in" (live). */
  state: "pre" | "in";
  context: ResolvedFixtureArtContext;
  pools: { sideA: SidePool; sideB: SidePool };
  kitDecision: KitDecision;
  venueId: string;
}

export interface FixtureResolverOptions {
  espn: EspnClient;
  /** The kit resolver of a season ("2026/27"): reads kits/<season>.json. */
  kitsFor: (season: string) => FixtureKitResolver;
  now?: () => Date;
  log?: Logger;
  /** ESPN venue id -> people-free, name-free night aerial description (optional kits/venues.json). */
  venues?: Record<string, string>;
  /** Athletes per side kept in the art context (default 6; WPAP needs 4). */
  poolSize?: number;
  /** Most fixtures per competition per run (tennis has dozens a day; default 12). */
  maxPerCompetition?: number;
  /** Fetch the event summary for published line-ups (default true). */
  withLineups?: boolean;
}

const HOUR = 3_600_000;
/** A "pre" event that should have started this long ago still counts (late kick-offs, stale status). */
const PRE_GRACE_MS = 3 * HOUR;

/** ISO 8601 without milliseconds ("2026-12-26T15:00:00Z"). */
export function isoSeconds(d: string | Date): string {
  const date = typeof d === "string" ? new Date(d) : d;
  return Number.isFinite(date.getTime()) ? date.toISOString().replace(/\.\d{3}Z$/, "Z") : "";
}

/** People-free, name-free description of a venue at night, by sport. */
export function describeVenueAtNight(sport: SportType): string {
  switch (sport) {
    case "FOOTBALL":
      return "a floodlit open-air football stadium seen from high above at night, its bright green pitch glowing inside steep dark empty stands, ringed by warm city lights";
    case "NFL":
      return "a floodlit American football stadium seen from high above at night, the bright field glowing inside steep dark empty stands, surrounded by city lights";
    case "NBA":
      return "a modern indoor basketball arena seen from high above at night, its lit roof and glass facade glowing above wet streets and city lights";
    case "F1":
      return "a floodlit motor-racing circuit seen from high above at night, a ribbon of lit asphalt curving between dark run-off areas and empty grandstands near city lights";
    case "MMA":
    case "BOXING":
      return "a large indoor arena seen from high above at night, its glowing roof surrounded by wet streets and city lights";
    case "TENNIS":
      return "a floodlit tennis stadium court seen from high above at night, the bright court glowing inside dark empty tiers near city lights";
  }
}

function stateOf(ev: Json, comp?: Json): string {
  return str(comp?.status?.type?.state) || str(ev?.status?.type?.state);
}

function abbrFromName(name: string): string {
  const letters = name.normalize("NFKD").replace(/[^A-Za-z ]/g, "").trim();
  const last = letters.split(/\s+/).pop() ?? letters;
  return last.slice(0, 3).toUpperCase();
}

export class DynamicFixtureResolver {
  private readonly espn: EspnClient;
  private readonly kitsFor: (season: string) => FixtureKitResolver;
  private readonly now: () => Date;
  private readonly log: Logger;
  private readonly venues: Record<string, string>;
  private readonly poolSize: number;
  private readonly maxPerCompetition: number;
  private readonly withLineups: boolean;

  constructor(opts: FixtureResolverOptions) {
    this.espn = opts.espn;
    this.kitsFor = opts.kitsFor;
    this.now = opts.now ?? (() => new Date());
    this.log = opts.log ?? silentLogger;
    this.venues = opts.venues ?? {};
    this.poolSize = opts.poolSize ?? 6;
    this.maxPerCompetition = opts.maxPerCompetition ?? 12;
    this.withLineups = opts.withLineups ?? true;
  }

  /** Upcoming (kick-off within `hours`) and live fixtures of each competition, in kick-off order. */
  async upcoming(opts: { hours: number; competitions: Competition[] }): Promise<ResolvedFixture[]> {
    const out: ResolvedFixture[] = [];
    for (const comp of opts.competitions) {
      try {
        out.push(...(await this.resolveCompetition(comp, opts.hours)));
      } catch (err) {
        this.log.warn(`${comp.code}: ${(err as Error).message}`);
      }
    }
    return out.sort((a, b) => a.context.kickoff.localeCompare(b.context.kickoff) || a.context.fixtureId.localeCompare(b.context.fixtureId));
  }

  /** True when an event belongs in the window: live, or upcoming with a start within `hours`. */
  inWindow(state: string, startIso: string, hours: number): boolean {
    if (state === "in") return true;
    if (state !== "pre") return false;
    const t = Date.parse(startIso);
    if (!Number.isFinite(t)) return false;
    const now = this.now().getTime();
    return t >= now - PRE_GRACE_MS && t <= now + hours * HOUR;
  }

  async resolveCompetition(comp: Competition, hours: number): Promise<ResolvedFixture[]> {
    const now = this.now();
    const from = new Date(now.getTime() - 24 * HOUR);
    const to = new Date(now.getTime() + hours * HOUR + 24 * HOUR);
    const board = await this.espn.scoreboard(comp.sportPath, comp.league, from, to);
    const leagueSeason = board.league?.season;
    const fixtures: ResolvedFixture[] = [];
    if (comp.sportPath === "racing") {
      for (const ev of board.events) {
        const f = await this.f1Fixture(comp, ev, leagueSeason, hours);
        if (f) fixtures.push(f);
      }
    } else if (comp.sportPath === "mma") {
      for (const ev of board.events) {
        const f = await this.mmaFixture(comp, ev, leagueSeason, hours);
        if (f) fixtures.push(f);
      }
    } else if (comp.sportPath === "tennis") {
      fixtures.push(...(await this.tennisFixtures(comp, board.events, leagueSeason, hours)));
    } else {
      for (const ev of board.events) {
        const c = ev?.competitions?.[0];
        const state = stateOf(ev, c);
        const start = str(c?.date) || str(ev?.date);
        if (!this.inWindow(state, start, hours)) continue;
        try {
          fixtures.push(await this.teamFixture(comp, ev, c, leagueSeason));
        } catch (err) {
          this.log.warn(`${comp.code} ${str(ev?.id)}: ${(err as Error).message}`);
        }
      }
    }
    return fixtures.slice(0, this.maxPerCompetition);
  }

  /** One fixture by its ESPN event id (the webhook): team sports via the event summary, others via the scoreboard. */
  async fixtureById(comp: Competition, eventId: string): Promise<ResolvedFixture | null> {
    if (comp.sportPath === "soccer" || comp.sportPath === "basketball" || comp.sportPath === "football") {
      const summary = await this.espn.summary(comp.sportPath, comp.league, eventId);
      const header = summary?.header;
      const c = header?.competitions?.[0];
      if (!c) return null;
      const ev = { id: eventId, date: str(c.date), status: c.status, competitions: [{ ...c, venue: summary?.gameInfo?.venue ?? c.venue }] };
      const season = { displayName: str(header?.season?.name), year: header?.season?.year };
      return this.teamFixture(comp, ev, ev.competitions[0], season, summary);
    }
    const now = this.now();
    const board = await this.espn.scoreboard(
      comp.sportPath,
      comp.league,
      new Date(now.getTime() - 48 * HOUR),
      new Date(now.getTime() + 14 * 24 * HOUR),
    );
    const all = await (async () => {
      if (comp.sportPath === "tennis") return this.tennisFixtures(comp, board.events, board.league?.season, 24 * 21, true);
      const list: ResolvedFixture[] = [];
      for (const ev of board.events) {
        const f =
          comp.sportPath === "racing"
            ? await this.f1Fixture(comp, ev, board.league?.season, 24 * 21, true)
            : await this.mmaFixture(comp, ev, board.league?.season, 24 * 21, true);
        if (f) list.push(f);
      }
      return list;
    })();
    return all.find((f) => f.context.fixtureId === eventId) ?? null;
  }

  // ---- team sports: football, NBA, NFL ------------------------------------------------------------------------

  private async teamFixture(comp: Competition, ev: Json, c: Json, leagueSeason: Json, summaryIn?: Json): Promise<ResolvedFixture> {
    const competitors = Array.isArray(c?.competitors) ? c.competitors : [];
    const homeC = competitors.find((x: Json) => str(x?.homeAway) === "home") ?? competitors[0];
    const awayC = competitors.find((x: Json) => str(x?.homeAway) === "away") ?? competitors[1];
    if (!homeC?.team || !awayC?.team) throw new Error("event without two teams");
    const home = teamRefFrom(homeC.team);
    const away = teamRefFrom(awayC.team);
    const season = seasonLabel(leagueSeason?.displayName ?? str(ev?.season?.slug), leagueSeason?.year ?? ev?.season?.year);
    const kits = this.kitsFor(season).resolveTeams(comp.sportKey, home, away);

    let lineups = new Map<string, Lineup>();
    if (summaryIn || this.withLineups) {
      try {
        const summary = summaryIn ?? (await this.espn.summary(comp.sportPath, comp.league, str(ev.id)));
        lineups = parseLineups(summary);
      } catch (err) {
        this.log.debug?.(`${comp.code} ${str(ev.id)}: no summary (${(err as Error).message})`);
      }
    }
    const leadersHome = parseLeaders(homeC);
    const leadersAway = parseLeaders(awayC);
    const poolA = await this.teamPool(comp, home, lineups.get(home.id), leadersHome);
    const poolB = await this.teamPool(comp, away, lineups.get(away.id), leadersAway);
    const venue = venueFrom(c?.venue ?? ev?.venue ?? {});
    return this.assemble(comp, {
      state: stateOf(ev, c) === "in" ? "in" : "pre",
      fixtureId: str(ev.id),
      kickoff: isoSeconds(str(c?.date) || str(ev?.date)),
      season,
      refA: home,
      refB: away,
      kits,
      poolA,
      poolB,
      venue,
    });
  }

  private async teamPool(comp: Competition, team: TeamRef, lineup: Lineup | undefined, leaders: Map<string, number>): Promise<SidePool> {
    let candidates: AthleteCandidate[] = [];
    let coachIds: string[] = [];
    let teamName = team.name;
    try {
      const roster = parseRoster(await this.espn.roster(comp.sportPath, comp.league, team.id), team.id, team.name);
      candidates = roster.candidates;
      coachIds = roster.coachIds;
      teamName = roster.teamName || team.name;
    } catch (err) {
      this.log.warn(`${comp.code}: no roster for team ${team.id} (${(err as Error).message})`);
    }
    for (const cand of candidates) {
      const led = leaders.get(cand.espnId);
      if (led) cand.stats.leader = led;
      if (lineup) {
        cand.starter = lineup.starters.has(cand.espnId);
        cand.inSquad = lineup.squad.has(cand.espnId);
      }
    }
    return { teamId: team.id, teamName, candidates, coachIds, lineupsConfirmed: Boolean(lineup) };
  }

  // ---- F1: the two leading constructors, their drivers ---------------------------------------------------------

  private async f1Fixture(comp: Competition, ev: Json, leagueSeason: Json, hours: number, any = false): Promise<ResolvedFixture | null> {
    const sessions = Array.isArray(ev?.competitions) ? ev.competitions : [];
    const race = sessions.find((s: Json) => /race/i.test(str(s?.type?.abbreviation))) ?? sessions[sessions.length - 1];
    if (!race) return null;
    const live = sessions.some((s: Json) => stateOf({}, s) === "in");
    const state = live ? "in" : stateOf(ev, race) === "post" ? "post" : "pre";
    if (!any && !this.inWindow(state, str(race.date) || str(ev.date), hours)) return null;
    if (state === "post") return null;

    const standings = parseF1Standings(await this.espn.standings(comp.sportPath, comp.league));
    const [cA, cB] = standings.constructors;
    if (!cA || !cB) throw new Error("F1 standings without two constructors");
    const refA: TeamRef = { id: cA.id, name: cA.name, color: cA.color };
    const refB: TeamRef = { id: cB.id, name: cB.name, color: cB.color };
    const season = seasonLabel(leagueSeason?.displayName, leagueSeason?.year ?? ev?.season?.year);
    const kits = this.kitsFor(season).resolveConstructors(refA, refB);

    const entrants = new Set<string>((Array.isArray(race.competitors) ? race.competitors : []).map((x: Json) => str(x?.id)));
    const order = standings.drivers.filter((d) => entrants.size === 0 || entrants.has(d.id));
    const pools: Record<"A" | "B", AthleteCandidate[]> = { A: [], B: [] };
    const norm = (s: string) => s.toLowerCase().replace(/[^a-z0-9]/g, "");
    let lookups = 0;
    for (const d of order) {
      if ((pools.A.length >= 2 && pools.B.length >= 2) || lookups >= 12) break;
      lookups++;
      let vehicle: Json;
      try {
        vehicle = (await this.espn.f1Competitor(str(ev.id), str(race.id), d.id))?.vehicle;
      } catch {
        continue;
      }
      const maker = norm(str(vehicle?.manufacturer));
      const colour = str(vehicle?.teamColor).toUpperCase();
      const side = [
        ["A", cA],
        ["B", cB],
      ].find(([, con]) => {
        const k = con as typeof cA;
        return (maker && norm(k.name) === maker) || (colour && k.color.toUpperCase() === colour);
      })?.[0] as "A" | "B" | undefined;
      if (!side || pools[side].length >= 2) continue;
      const con = side === "A" ? cA : cB;
      pools[side].push({
        espnId: d.id,
        fullName: d.fullName,
        shortName: d.shortName,
        teamId: con.id,
        teamName: con.name,
        // ESPN's racing headshot path by athlete id (the apps fall back to initials when it is missing).
        photoUrl: `https://a.espncdn.com/i/headshots/rpm/players/full/${d.id}.png`,
        stats: { rank: d.rank },
        order: d.rank,
      });
    }
    const circuit = ev?.circuit ?? race?.venue ?? {};
    return this.assemble(comp, {
      state: state === "in" ? "in" : "pre",
      fixtureId: str(ev.id),
      kickoff: isoSeconds(str(race.date) || str(ev.date)),
      season,
      refA,
      refB,
      kits,
      poolA: { teamId: cA.id, teamName: cA.name, candidates: pools.A, coachIds: [], lineupsConfirmed: false },
      poolB: { teamId: cB.id, teamName: cB.name, candidates: pools.B, coachIds: [], lineupsConfirmed: false },
      venue: venueFrom(circuit),
    });
  }

  // ---- MMA: the main event of a card ---------------------------------------------------------------------------

  private async mmaFixture(comp: Competition, ev: Json, leagueSeason: Json, hours: number, any = false): Promise<ResolvedFixture | null> {
    const bouts = Array.isArray(ev?.competitions) ? ev.competitions : [];
    const main = bouts[bouts.length - 1];
    if (!main) return null;
    const state = stateOf(ev, main);
    if (state === "post") return null;
    if (!any && !this.inWindow(state, str(main.date) || str(ev.date), hours)) return null;
    const fighters = [...(Array.isArray(main.competitors) ? main.competitors : [])].sort(
      (a: Json, b: Json) => (Number(a?.order) || 0) - (Number(b?.order) || 0),
    );
    if (fighters.length < 2) return null;
    const asCandidate = (f: Json, i: number): AthleteCandidate | null => {
      const c = candidateFrom({ ...f.athlete, id: str(f.id) }, str(f.id), str(f?.athlete?.fullName), i);
      if (c && !c.photoUrl) c.photoUrl = `https://a.espncdn.com/i/headshots/mma/players/full/${c.espnId}.png`;
      return c;
    };
    const a = asCandidate(fighters[0], 0);
    const b = asCandidate(fighters[1], 1);
    if (!a || !b) return null;
    const refA: TeamRef = { id: a.espnId, name: a.fullName, abbr: abbrFromName(a.fullName) };
    const refB: TeamRef = { id: b.espnId, name: b.fullName, abbr: abbrFromName(b.fullName) };
    const season = seasonLabel(leagueSeason?.displayName, leagueSeason?.year ?? ev?.season?.year);
    const kits = this.kitsFor(season).resolveCorners(refA, refB);
    const venueJson = (Array.isArray(ev?.venues) ? ev.venues[0] : undefined) ?? main?.venue ?? {};
    return this.assemble(comp, {
      state: state === "in" ? "in" : "pre",
      fixtureId: str(main.id) || str(ev.id),
      kickoff: isoSeconds(str(main.date) || str(ev.date)),
      season,
      refA,
      refB,
      kits,
      poolA: { teamId: a.espnId, teamName: a.fullName, candidates: [a], coachIds: [], lineupsConfirmed: false },
      poolB: { teamId: b.espnId, teamName: b.fullName, candidates: [b], coachIds: [], lineupsConfirmed: false },
      venue: venueFrom(venueJson),
    });
  }

  // ---- tennis: singles matches, best-ranked first --------------------------------------------------------------

  private async tennisFixtures(comp: Competition, events: Json[], leagueSeason: Json, hours: number, any = false): Promise<ResolvedFixture[]> {
    const matches: Array<{ ev: Json; m: Json; weight: number }> = [];
    for (const ev of events) {
      for (const g of Array.isArray(ev?.groupings) ? ev.groupings : []) {
        if (!/singles/i.test(str(g?.grouping?.slug))) continue;
        for (const m of Array.isArray(g?.competitions) ? g.competitions : []) {
          const state = stateOf({}, m);
          if (state === "post") continue;
          if (!any && !this.inWindow(state, str(m?.date), hours)) continue;
          const ranks = (Array.isArray(m?.competitors) ? m.competitors : []).map((x: Json) => Number(x?.curatedRank?.current) || 999);
          matches.push({ ev, m, weight: ranks.reduce((s: number, r: number) => s + r, 0) });
        }
      }
    }
    matches.sort((x, y) => x.weight - y.weight || str(x.m?.id).localeCompare(str(y.m?.id)));
    const out: ResolvedFixture[] = [];
    for (const { ev, m } of matches.slice(0, this.maxPerCompetition)) {
      const players = [...(Array.isArray(m?.competitors) ? m.competitors : [])].sort(
        (a: Json, b: Json) => (Number(a?.order) || 0) - (Number(b?.order) || 0),
      );
      if (players.length < 2) continue;
      const cand = (p: Json, i: number): (AthleteCandidate & { nation?: string }) | null => {
        const c = candidateFrom({ ...p.athlete, id: str(p.id) }, str(p.id), str(p?.athlete?.fullName) || str(p?.athlete?.displayName), i);
        if (!c) return null;
        if (!c.photoUrl) c.photoUrl = `https://a.espncdn.com/i/headshots/tennis/players/full/${c.espnId}.png`;
        const rank = Number(p?.curatedRank?.current);
        if (Number.isFinite(rank) && rank > 0) c.stats.rank = rank;
        const nation = nationFromFlag(p?.athlete?.flag);
        return nation ? { ...c, nation } : c;
      };
      const a = cand(players[0], 0);
      const b = cand(players[1], 1);
      if (!a || !b) continue;
      const refA = { id: a.espnId, name: a.fullName, abbr: abbrFromName(a.fullName), ...(a.nation ? { nation: a.nation } : {}) };
      const refB = { id: b.espnId, name: b.fullName, abbr: abbrFromName(b.fullName), ...(b.nation ? { nation: b.nation } : {}) };
      const season = seasonLabel(leagueSeason?.displayName, leagueSeason?.year ?? ev?.season?.year);
      const kits = this.kitsFor(season).resolveTennis(refA, refB);
      const mv = m?.venue ?? {};
      const venue: VenueRef = {
        id: str(mv?.id),
        name: str(mv?.court) || str(ev?.venue?.displayName),
        city: (str(mv?.fullName) || str(ev?.venue?.displayName)).split(",")[0]?.trim() ?? "",
      };
      out.push(
        this.assemble(comp, {
          state: stateOf({}, m) === "in" ? "in" : "pre",
          fixtureId: str(m.id),
          kickoff: isoSeconds(str(m.date) || str(ev.date)),
          season,
          refA,
          refB,
          kits,
          poolA: { teamId: a.espnId, teamName: a.fullName, candidates: [a], coachIds: [], lineupsConfirmed: false },
          poolB: { teamId: b.espnId, teamName: b.fullName, candidates: [b], coachIds: [], lineupsConfirmed: false },
          venue,
        }),
      );
    }
    return out;
  }

  // ---- competition-wide: clubs by table for the goal pop-up -----------------------------------------------------

  /**
   * The competition's clubs by table (or listed order for cups), each with its roster pool, enough of them to fill
   * the pop-up: stops after `limit` clubs that have at least one eligible player. `prefer` clubs come first.
   */
  async competitionClubs(comp: Competition, opts: { limit?: number; prefer?: string[] } = {}): Promise<CompetitionClub[]> {
    const limit = opts.limit ?? 6;
    let rows = comp.hasStandings ? parseStandings(await this.espn.standings(comp.sportPath, comp.league).catch(() => null)) : [];
    if (rows.length === 0) rows = parseTeamsList(await this.espn.teams(comp.sportPath, comp.league).catch(() => null));
    const prefer = opts.prefer ?? [];
    const ordered = [...rows.filter((r) => prefer.includes(r.teamId)), ...rows.filter((r) => !prefer.includes(r.teamId))];
    const clubs: CompetitionClub[] = [];
    let usable = 0;
    for (const row of ordered) {
      if (usable >= limit) break;
      const pool = await this.teamPool(comp, { id: row.teamId, name: row.teamName }, undefined, new Map());
      clubs.push({ teamId: row.teamId, teamName: pool.teamName || row.teamName, rank: row.rank, pool });
      if (pool.candidates.length > 0) usable++;
    }
    return clubs;
  }

  // ---- shared ------------------------------------------------------------------------------------------------

  private assemble(
    comp: Competition,
    p: {
      state: "pre" | "in";
      fixtureId: string;
      kickoff: string;
      season: string;
      refA: TeamRef;
      refB: TeamRef;
      kits: KitDecision;
      poolA: SidePool;
      poolB: SidePool;
      venue: VenueRef;
    },
  ): ResolvedFixture {
    const resolver = this.kitsFor(p.season);
    const own = (ref: TeamRef, worn: KitDecision["home"]) => {
      // The side's own colours: its home kit for clubs; for liveries, corners and players the colours worn.
      if (comp.sport === "FOOTBALL" || comp.sport === "NBA" || comp.sport === "NFL") return resolver.teamKits(comp.sportKey, ref).home;
      return worn;
    };
    const side = (ref: TeamRef, kit: KitDecision["home"], pool: SidePool): FixtureSide => {
      const ownKit = own(ref, kit);
      return {
        id: ref.id,
        name: ref.name,
        abbr: ref.abbr || abbrFromName(ref.name),
        primaryColorName: ownKit.colorName,
        primaryHex: ownKit.primaryHex,
        secondaryHex: ownKit.secondaryHex,
        kit,
        athletes: pick(pool, comp.sport, this.poolSize),
      };
    };
    const context: ResolvedFixtureArtContext = {
      season: p.season,
      sport: comp.sport,
      competitionId: comp.league,
      competitionName: comp.name,
      trophyDescription: comp.trophy,
      fixtureId: p.fixtureId,
      kickoff: p.kickoff,
      sideA: side(p.refA, p.kits.home, p.poolA),
      sideB: side(p.refB, p.kits.away, p.poolB),
      venue: {
        name: p.venue.name,
        city: p.venue.city,
        nightAerialDescription: this.venues[p.venue.id] ?? describeVenueAtNight(comp.sport),
      },
    };
    return {
      competition: comp,
      state: p.state,
      context,
      pools: { sideA: p.poolA, sideB: p.poolB },
      kitDecision: p.kits,
      venueId: p.venue.id,
    };
  }
}
