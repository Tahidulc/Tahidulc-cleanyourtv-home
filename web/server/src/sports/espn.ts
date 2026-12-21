/**
 * ESPN's public site API as the TV app reads it (tvapp sports/Espn.java, MoreSports.java, Competitions.java): each
 * competition's scoreboard for a day, a game's summary (events, line-ups, stats, the table), a league's table, a
 * club's games and squad. Read through upstream.ts, kept in a small cache (fresh for a while, the last answer kept
 * for when ESPN doesn't answer), and parsed by pure functions the tests call with recorded-style answers.
 *
 * Only ESPN's own data and pictures (a.espncdn.com crests, league logos and headshots), the ones the TV app uses.
 */

import type { Game, GameState, LineupPlayer, MatchEvent, Moment, ScheduleRow, Side, Sport, SquadPlayer, Summary, TableRow } from "../../../shared/sports";
import { text } from "../upstream";

/** ESPN's hosts (the tests and the screenshot script point them at a made-up server). */
export const hosts = {
  site: "https://site.api.espn.com",
  web: "https://site.web.api.espn.com",
  cdn: "https://a.espncdn.com",
};

export function setHosts(h: Partial<typeof hosts>): void {
  Object.assign(hosts, h);
  cache.clear();
}

/** The competitions read, {slug, short tag, name}: the TV's leagues, cups and internationals (Espn.LEAGUES). */
export const LEAGUES: Array<[string, string, string]> = [
  ["eng.1", "PL", "Premier League"], ["uefa.champions", "UCL", "Champions League"], ["eng.fa", "FA CUP", "FA Cup"],
  ["eng.league_cup", "EFL CUP", "EFL Cup"], ["eng.2", "CHAMP", "Championship"], ["uefa.europa", "UEL", "Europa League"],
  ["uefa.europa.conf", "UECL", "Conference League"], ["esp.1", "LALIGA", "LaLiga"], ["ita.1", "SERIE A", "Serie A"],
  ["ger.1", "BUNDESLIGA", "Bundesliga"], ["fra.1", "LIGUE 1", "Ligue 1"], ["sco.1", "SPFL", "Scottish Premiership"],
  ["esp.copa_del_rey", "COPA", "Copa del Rey"], ["uefa.nations", "UNL", "Nations League"],
  ["fifa.worldq.uefa", "WCQ", "World Cup qualifying"], ["fifa.friendly", "FRIENDLY", "Friendlies"],
  ["fifa.world", "WORLD CUP", "World Cup"], ["uefa.euro", "EURO", "Euro"],
];

/** The other sports' feeds (MoreSports): {path, slug, tag, name, sport}. */
export const MORE: Array<[string, string, string, string, Sport]> = [
  ["basketball/nba", "nba", "NBA", "NBA", "basketball"],
  ["football/nfl", "nfl", "NFL", "NFL", "football"],
  ["hockey/nhl", "nhl", "NHL", "NHL", "hockey"],
];

/** Each competition's league logo id (Competitions.IDS): .../leaguelogos/soccer/500-dark/<id>.png for dark grounds. */
const LOGO_IDS: Record<string, string> = {
  "eng.1": "23", "uefa.champions": "2", "eng.fa": "40", "eng.league_cup": "41", "eng.2": "24", "uefa.europa": "2310",
  "uefa.europa.conf": "20296", "esp.1": "15", "ita.1": "12", "ger.1": "10", "fra.1": "9", "sco.1": "45",
  "esp.copa_del_rey": "80", "uefa.nations": "2395", "fifa.worldq.uefa": "67", "fifa.friendly": "53", "fifa.world": "4",
  "uefa.euro": "74",
};

export function tag(slug: string): string {
  return LEAGUES.find((l) => l[0] === slug)?.[1] ?? MORE.find((m) => m[1] === slug)?.[2] ?? slug.toUpperCase();
}

export function leagueName(slug: string): string {
  return LEAGUES.find((l) => l[0] === slug)?.[2] ?? MORE.find((m) => m[1] === slug)?.[3] ?? slug;
}

/** The competition's logo for a dark ground: ESPN's league logo by its id (Competitions.logo). */
export function leagueLogo(slug: string): string {
  const id = LOGO_IDS[slug];
  if (id) return `${hosts.cdn}/i/leaguelogos/soccer/500-dark/${id}.png`;
  const m = MORE.find((x) => x[1] === slug);
  return m ? `${hosts.cdn}/i/teamlogos/leagues/500-dark/${slug}.png` : "";
}

export function crest(teamId: string): string {
  return `${hosts.cdn}/i/teamlogos/soccer/500/${teamId}.png`;
}

export function headshot(athleteId: string): string {
  return athleteId ? `${hosts.cdn}/i/headshots/soccer/players/full/${athleteId}.png` : "";
}

// ---- reading, cached ----------------------------------------------------------------------------------------------

interface Kept {
  at: number;
  body: unknown;
}

const cache = new Map<string, Kept>();
const CACHE_MOST = 300;
const inflight = new Map<string, Promise<unknown>>();

/** A JSON answer, the cached one while fresh; on a failure the last one kept (stale), else the Error. */
export async function readJson(url: string, freshMs: number): Promise<unknown> {
  const had = cache.get(url);
  if (had && Date.now() - had.at < freshMs) return had.body;
  const going = inflight.get(url);
  if (going) return going;
  const p = (async () => {
    try {
      const body = JSON.parse(await text(url, { timeoutMs: 12_000 }));
      cache.delete(url);
      cache.set(url, { at: Date.now(), body });
      while (cache.size > CACHE_MOST) cache.delete(cache.keys().next().value as string);
      return body;
    } catch (e) {
      if (had) return had.body;
      throw e;
    } finally {
      inflight.delete(url);
    }
  })();
  inflight.set(url, p);
  return p;
}

export function forget(): void {
  cache.clear();
}

const site = (path: string) => `${hosts.site}/apis/site/v2/sports/${path}`;

export function scoreboardUrl(slug: string, day: string, sport: Sport = "soccer"): string {
  const m = MORE.find((x) => x[1] === slug);
  return site(`${m ? m[0] : "soccer/" + slug}/scoreboard?dates=${day}`);
}

/** One competition's games on one day (YYYYMMDD). */
export async function scoreboard(slug: string, day: string, freshMs = 20_000): Promise<Game[]> {
  const m = MORE.find((x) => x[1] === slug);
  return board(slug, (await readJson(scoreboardUrl(slug, day), freshMs)) as J, m ? m[4] : "soccer");
}

export async function summary(slug: string, id: string, freshMs = 20_000): Promise<{ game: Game | null; summary: Summary }> {
  const m = MORE.find((x) => x[1] === slug);
  const path = m ? m[0] : "soccer/" + slug;
  const root = (await readJson(site(`${path}/summary?event=${encodeURIComponent(id)}`), freshMs)) as J;
  return { game: summaryGame(root, slug, m ? m[4] : "soccer"), summary: parseSummary(root) };
}

export async function table(slug: string): Promise<TableRow[]> {
  return parseTable((await readJson(`${hosts.site}/apis/v2/sports/soccer/${slug}/standings`, 10 * 60_000)) as J);
}

export async function schedule(slug: string, teamId: string, fixtures: boolean): Promise<ScheduleRow[]> {
  const url = site(`soccer/${slug}/teams/${encodeURIComponent(teamId)}/schedule${fixtures ? "?fixture=true" : ""}`);
  return parseSchedule((await readJson(url, 15 * 60_000)) as J);
}

export async function roster(slug: string, teamId: string): Promise<{ team: J | null; squad: SquadPlayer[] }> {
  const root = (await readJson(site(`soccer/${slug}/teams/${encodeURIComponent(teamId)}/roster`), 30 * 60_000)) as J;
  return { team: obj(root?.team), squad: parseRoster(root) };
}

// ---- parsing (pure) -------------------------------------------------------------------------------------------------

// ESPN's JSON, read loosely: anything may be missing.
// eslint-disable-next-line @typescript-eslint/no-explicit-any
type J = any;

const obj = (v: unknown): J | null => (v && typeof v === "object" && !Array.isArray(v) ? v : null);
const arr = (v: unknown): J[] => (Array.isArray(v) ? v : []);
const str = (v: unknown, d = ""): string => (typeof v === "string" ? v : typeof v === "number" ? String(v) : d);
const int = (v: unknown): number => {
  const n = parseInt(str(v), 10);
  return Number.isFinite(n) ? n : 0;
};

/** ESPN's form kept to its W, D and L letters, the last five (Espn.form). */
export function form(f: string): string {
  const t = (f ?? "").toUpperCase().replace(/[^WDL]/g, "");
  return t.length > 5 ? t.slice(-5) : t;
}

/** The minute's start, not ESPN's minute being played (GameClock.minuteStart). */
export function minuteStart(clock: number, displayClock: string): number {
  if (!(clock > 0)) return 0;
  let c = clock;
  if (c >= 60 && Math.abs(c - Math.round(c / 60) * 60) < 0.001) c -= 60;
  if (added(displayClock) > 0) c = Math.max(c, firstMinute(displayClock) * 60);
  return Math.max(0.001, c);
}

export function added(displayClock: string): number {
  const i = (displayClock ?? "").indexOf("+");
  if (i < 0) return 0;
  const m = /^\d+/.exec(displayClock.slice(i + 1));
  return m ? Number(m[0]) : 0;
}

function firstMinute(displayClock: string): number {
  const m = /^\d+/.exec(displayClock ?? "");
  return m ? Number(m[0]) : 0;
}

/** A status's words saying the game is over or at a break (MatchEnd.espn). */
function ended(name: string, state: string, completed: boolean, short: string): "over" | "break" | "play" {
  const n = (name ?? "").toUpperCase();
  const s = (short ?? "").toUpperCase();
  if (completed || n.includes("FULL_TIME") || n.includes("FINAL")) return "over";
  if (state === "in" && (/^FT\b/.test(s) || s === "FINAL" || n === "STATUS_FINAL")) return "over";
  if (n.includes("HALFTIME") || n.includes("END_PERIOD") || n.includes("SHOOTOUT_BREAK") || n.includes("END_OF_REGULATION") || s === "HT") return "break";
  return "play";
}

function hhmm(ms: number): string {
  const d = new Date(ms);
  return `${String(d.getHours()).padStart(2, "0")}:${String(d.getMinutes()).padStart(2, "0")}`;
}

function side(c: J, sport: Sport): Side {
  const t = obj(c?.team) ?? {};
  const records = arr(c?.records);
  const record = str(records[0]?.summary);
  return {
    id: str(t.id),
    abbr: str(t.abbreviation, str(t.shortDisplayName).slice(0, 3).toUpperCase()),
    name: str(t.shortDisplayName, str(t.displayName)),
    full: str(t.displayName, str(t.shortDisplayName)),
    logo: str(t.logo, str(arr(t.logos)[0]?.href)),
    color: str(t.color).replace(/^#/, ""),
    alt: str(t.alternateColor).replace(/^#/, ""),
    score: str(obj(c?.score) ? c.score.displayValue : c?.score),
    form: sport === "soccer" ? form(str(c?.form)) : record,
  };
}

/** Pure: two colours that read as the same at a glance (a clash), as Worn picks the away side's second then. */
export function clash(a: string, b: string): boolean {
  if (!/^[0-9a-f]{6}$/i.test(a) || !/^[0-9a-f]{6}$/i.test(b)) return false;
  const p = (h: string) => [0, 2, 4].map((i) => parseInt(h.slice(i, i + 2), 16));
  const [x, y] = [p(a), p(b)];
  const d = Math.sqrt((x[0] - y[0]) ** 2 * 0.3 + (x[1] - y[1]) ** 2 * 0.59 + (x[2] - y[2]) ** 2 * 0.11);
  return d < 60;
}

/** Pure: one game off ESPN's scoreboard (Espn.parse); null for a shape not read. */
export function parseGame(e: J, slug: string, sport: Sport = "soccer"): Game | null {
  const c = arr(e?.competitions)[0];
  if (!c) return null;
  const status = obj(c.status) ?? obj(e.status) ?? {};
  const type = obj(status.type) ?? {};
  const teams = arr(c.competitors);
  const homeC = teams.find((t) => t?.homeAway === "home");
  const awayC = teams.find((t) => t?.homeAway === "away");
  if (!homeC || !awayC) return null;
  const home = side(homeC, sport);
  const away = side(awayC, sport);
  // The away side's second colour when the kits would clash (Worn.pick, without the line-ups' named kits).
  if (clash(home.color, away.color) && away.alt && !clash(home.color, away.alt)) [away.color, away.alt] = [away.alt, away.color];
  const id = str(e.id);
  const kickoff = Date.parse(str(e.date)) || 0;
  const goals: Moment[] = [];
  const reds: Moment[] = [];
  for (const x of arr(c.details)) {
    const xt = str(obj(x?.type)?.text).toLowerCase();
    const red = x?.redCard === true || xt.includes("red card");
    if (x?.scoringPlay !== true && !red) continue;
    const who = arr(x.athletesInvolved)[0];
    const player = str(who?.displayName);
    const minute = str(obj(x.clock)?.displayValue);
    const s: "home" | "away" = str(obj(x.team)?.id) === home.id ? "home" : "away";
    const m: Moment = { key: `${red ? "R" : "G"}|${id}|${minute}|${player}`, player, minute, side: s, kind: x.ownGoal ? "og" : x.penaltyKick ? "pen" : "", athleteId: str(who?.id) };
    (red ? reds : goals).push(m);
  }
  const displayClock = str(status.displayClock);
  const st = str(type.state);
  const said = ended(str(type.name), st, type.completed === true, str(type.shortDetail));
  let state: GameState;
  let detail: string;
  let halftime = false;
  if (st === "in" && said !== "over") {
    state = "in";
    detail = str(type.shortDetail, "LIVE");
    halftime = said === "break";
  } else if (st === "pre") {
    state = "pre";
    detail = hhmm(kickoff);
  } else {
    state = "post";
    detail = st === "in" ? "FT" : str(type.shortDetail, "FT");
  }
  const broadcasts: string[] = [];
  for (const g of arr(c.geoBroadcasts)) {
    const n = str(obj(g?.media)?.shortName);
    if (n && !broadcasts.includes(n)) broadcasts.push(n);
  }
  for (const b of arr(c.broadcasts)) for (const n of arr(b?.names)) if (typeof n === "string" && n && !broadcasts.includes(n)) broadcasts.push(n);
  return {
    id,
    sport,
    league: slug,
    tag: tag(slug),
    leagueName: leagueName(slug),
    leagueLogo: leagueLogo(slug),
    home,
    away,
    state,
    detail,
    halftime,
    kickoff,
    clock: sport === "soccer" ? minuteStart(Number(status.clock) || 0, displayClock) : Number(status.clock) || 0,
    period: int(status.period),
    displayClock,
    venue: str(obj(c.venue)?.fullName),
    broadcasts,
    goals,
    reds,
  };
}

/** Pure: a competition's scoreboard as its games, its own logo for dark grounds when it names one. */
export function board(slug: string, root: J, sport: Sport = "soccer"): Game[] {
  const out: Game[] = [];
  const logos = arr(arr(root?.leagues)[0]?.logos);
  const dark = logos.find((l) => arr(l?.rel).includes("dark")) ?? logos[0];
  const logo = str(dark?.href);
  for (const e of arr(root?.events)) {
    try {
      const g = parseGame(e, slug, sport);
      if (!g) continue;
      if (logo) g.leagueLogo = logo;
      out.push(g);
    } catch {
      // one game in a shape not read: the rest still listed
    }
  }
  return out;
}

/** Pure: the game as a summary's header gives it (the game page's own read, fresher than the scoreboard's). */
export function summaryGame(root: J, slug: string, sport: Sport = "soccer"): Game | null {
  const h = obj(root?.header);
  if (!h) return null;
  try {
    const g = parseGame({ id: h.id, date: arr(h.competitions)[0]?.date, competitions: h.competitions }, slug, sport);
    if (g && !g.venue) g.venue = str(obj(obj(root?.gameInfo)?.venue)?.fullName);
    return g;
  } catch {
    return null;
  }
}

function player(pl: J, captainId: string): LineupPlayer {
  const a = obj(pl?.athlete) ?? {};
  const name = str(a.displayName);
  let last = str(a.lastName);
  const short = str(a.shortName);
  if (!last) last = /^\p{L}\. .+/u.test(short) ? short.slice(3) : short || name;
  let on = "";
  let off = "";
  let cards = "";
  let goals = 0;
  const cameOn = pl?.subbedIn === true || obj(pl?.subbedIn)?.didSub === true;
  const wentOff = pl?.subbedOut === true || obj(pl?.subbedOut)?.didSub === true;
  for (const x of arr(pl?.plays)) {
    const clock = str(obj(x?.clock)?.displayValue);
    if (x?.substitution) {
      if (cameOn && !on) on = clock;
      else off = clock;
    }
    if (!x?.ownGoal && x?.didScore) goals++;
    if (x?.yellowCard && !cards.includes("Y")) cards = "Y" + cards;
    if (x?.redCard && !cards.includes("R")) cards += "R";
  }
  if (cameOn && !on) on = "?";
  if (wentOff && !off) off = "?";
  const id = str(a.id);
  const starter = pl?.starter === true;
  return {
    number: str(pl?.jersey),
    name,
    short: last,
    position: str(obj(pl?.position)?.abbreviation),
    starter,
    place: starter ? int(pl?.formationPlace) : 0,
    on,
    off,
    goals,
    cards,
    athleteId: id,
    photo: str(obj(a.headshot)?.href) || headshot(id),
    captain: pl?.captain === true || (!!captainId && captainId === id),
  };
}

/** Pure: a game's events, line-ups and stats from ESPN's summary (Espn.summary). */
export function parseSummary(root: J): Summary {
  const s: Summary = {
    events: [], halfTimeAt: -1, home: [], away: [], homeFormation: "", awayFormation: "", homeKit: "", awayKit: "",
    stats: [], table: [], added: [-1, -1, -1, -1], referee: "", attendance: 0, meetings: [],
  };
  const comp = arr(obj(root?.header)?.competitions)[0];
  const competitors = arr(comp?.competitors);
  const homeId = str(competitors.find((t) => t?.homeAway === "home")?.id);
  const id = str(obj(root?.header)?.id);
  for (const k of arr(root?.keyEvents)) {
    const what = str(obj(k?.type)?.text);
    const low = what.toLowerCase();
    if (low === "halftime") {
      if (s.halfTimeAt < 0) s.halfTimeAt = s.events.length;
      continue;
    }
    if (!what || low === "kickoff" || low.startsWith("end ") || low.startsWith("start ") || low.includes("delay")) continue;
    const who = arr(k.participants);
    const a = obj(who[0]?.athlete);
    const b = obj(who[1]?.athlete);
    const team = obj(k.team);
    const minute = str(obj(k.clock)?.displayValue);
    let player = str(a?.displayName);
    if (!player) player = str(k.shortText, str(k.text));
    s.events.push({
      minute,
      what,
      player,
      side: team ? (str(team.id) === homeId ? "home" : "away") : "",
      key: `E|${id}|${str(k.id, what + minute)}`,
      second: str(b?.displayName),
      playerId: str(a?.id),
      secondId: str(b?.id),
    });
  }
  for (const r of arr(root?.rosters)) {
    const isHome = r?.homeAway === "home";
    const uniform = obj(r?.uniform);
    const team = obj(r?.team);
    const kit = str(uniform?.color) || str(team?.color);
    const players = arr(r?.roster).map((p) => player(p, ""));
    if (isHome) {
      s.home = players;
      s.homeFormation = str(r?.formation);
      s.homeKit = kit;
    } else {
      s.away = players;
      s.awayFormation = str(r?.formation);
      s.awayKit = kit;
    }
  }
  const bt = arr(obj(root?.boxscore)?.teams);
  if (bt.length === 2) {
    const aHome = str(obj(bt[0]?.team)?.id) === homeId;
    const h = aHome ? bt[0] : bt[1];
    const w = aHome ? bt[1] : bt[0];
    const stat = (t: J, name: string): string | null => {
      const x = arr(t?.statistics).find((y) => y?.name === name);
      return x ? str(x.displayValue) : null;
    };
    const want: Array<[string, string]> = [
      ["possessionPct", "Possession"], ["totalShots", "Shots"], ["shotsOnTarget", "On target"], ["wonCorners", "Corners"],
      ["foulsCommitted", "Fouls"], ["offsides", "Offsides"], ["yellowCards", "Yellow cards"], ["saves", "Saves"],
    ];
    for (const [k, label] of want) {
      let hv = stat(h, k);
      let av = stat(w, k);
      if (hv === null || av === null) continue;
      if (k === "possessionPct") {
        hv += "%";
        av += "%";
      }
      s.stats.push([label, hv, av]);
    }
  }
  const standings = obj(root?.standings);
  if (standings) {
    for (const g of arr(standings.groups)) {
      for (const en of arr(obj(g?.standings)?.entries)) {
        const v: Record<string, string> = {};
        for (const x of arr(en?.stats)) v[str(x?.name, str(x?.type))] = str(x?.displayValue);
        s.table.push({
          rank: s.table.length + 1, teamId: str(en?.id), name: str(en?.team), logo: str(arr(en?.logo)[0]?.href), played: v.gamesPlayed ?? "",
          gd: v.pointDifferential ?? "", points: v.points ?? "", group: str(g?.header), won: v.wins ?? "", drawn: v.ties ?? "", lost: v.losses ?? "", note: "",
        });
      }
    }
  }
  const info = obj(root?.gameInfo);
  s.attendance = int(info?.attendance);
  s.referee = str(arr(info?.officials)[0]?.displayName);
  for (const m of arr(root?.headToHeadGames).flatMap((x: J) => arr(x?.events)).slice(0, 5)) {
    s.meetings.push({ date: str(m?.gameDate), home: str(m?.homeTeamId), homeScore: str(m?.homeTeamScore), away: str(m?.awayTeamId), awayScore: str(m?.awayTeamScore) });
  }
  // The minutes added, as the commentary says them ("Fourth official has announced 4 minutes of added time").
  for (const c of arr(root?.commentary)) {
    const t = str(c?.text);
    const m = /announced (\d+) minutes? of added time/i.exec(t);
    if (!m) continue;
    const minute = int(str(obj(c?.time)?.displayValue));
    const half = minute <= 50 ? 0 : minute <= 95 ? 1 : minute <= 110 ? 2 : 3;
    s.added[half] = Number(m[1]);
  }
  return s;
}

/** Pure: a table's rows from ESPN's standings, each group's in rank order (Espn.table). */
export function parseTable(root: J): TableRow[] {
  const out: TableRow[] = [];
  let children = arr(root?.children);
  if (!children.length) children = [root];
  for (const child of children) {
    const group = children.length > 1 ? str(child?.name) : "";
    const entries = arr(obj(child?.standings)?.entries);
    entries.forEach((en, i) => {
      const t = obj(en?.team) ?? {};
      const v: Record<string, string> = {};
      for (const x of arr(en?.stats)) v[str(x?.name)] = str(x?.displayValue);
      const note = str(obj(en?.note)?.description);
      out.push({
        rank: int(v.rank) || i + 1, teamId: str(t.id), name: str(t.shortDisplayName, str(t.displayName)), logo: str(arr(t.logos)[0]?.href),
        played: v.gamesPlayed ?? "", gd: v.pointDifferential ?? "", points: v.points ?? "", group, won: v.wins ?? "", drawn: v.ties ?? "",
        lost: v.losses ?? "", note: note === "null" ? "" : note.trim(),
      });
    });
  }
  out.sort((a, b) => (a.group === b.group ? a.rank - b.rank : a.group.localeCompare(b.group)));
  return out;
}

/** Pure: a team schedule's rows, oldest first (Espn.schedule). */
export function parseSchedule(root: J): ScheduleRow[] {
  const out: ScheduleRow[] = [];
  for (const e of arr(root?.events)) {
    const c = arr(e?.competitions)[0];
    const cs = arr(c?.competitors);
    if (cs.length !== 2) continue;
    let [h, w] = cs;
    if (h?.homeAway === "away") [h, w] = [w, h];
    const goals = (x: J) => str(obj(x?.score) ? x.score.displayValue : x?.score);
    const tid = (x: J) => str(obj(x?.team)?.id, str(x?.id));
    const tname = (x: J) => str(obj(x?.team)?.shortDisplayName, str(obj(x?.team)?.displayName));
    const st = str(obj(obj(c?.status)?.type)?.state);
    out.push({
      id: str(e?.id), date: str(e?.date), homeId: tid(h), home: tname(h), homeScore: goals(h), awayId: tid(w), away: tname(w),
      awayScore: goals(w), state: st === "pre" || st === "in" || st === "post" ? st : "",
    });
  }
  out.sort((a, b) => a.date.localeCompare(b.date));
  return out;
}

/** Pure: a club's squad from ESPN's roster. */
export function parseRoster(root: J): SquadPlayer[] {
  const out: SquadPlayer[] = [];
  const add = (a: J) => {
    if (!obj(a)) return;
    const id = str(a.id);
    out.push({
      id, name: str(a.displayName), number: str(a.jersey), position: str(obj(a.position)?.abbreviation, str(obj(a.position)?.displayName)),
      photo: str(obj(a.headshot)?.href) || headshot(id), age: str(a.age), nationality: str(a.citizenship, str(obj(a.flag)?.alt)),
      listed: !!str(obj(a.headshot)?.href),
    });
  };
  for (const a of arr(root?.athletes)) {
    if (Array.isArray(a?.items)) a.items.forEach(add);
    else add(a);
  }
  return out;
}
