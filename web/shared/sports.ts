/**
 * The shapes the sports routes (server/src/sports/) and the UI's Sports page, game page, team page and scoreboard
 * overlay (app/src/sports/) exchange. Kept apart from types.ts so the sports workstream has its own file.
 *
 * Everything comes from ESPN's public site API as the TV app reads it (tvapp sports/Espn.java, MoreSports.java), and
 * from the family's own playlist for the channels. Pictures are ESPN's addresses, loaded through /proxy.
 */

/** Before kick-off, live, finished (ESPN's "pre", "in", "post"). */
export type GameState = "pre" | "in" | "post";

/** soccer (football), and the other sports Sports lists as the TV's MoreSports does. */
export type Sport = "soccer" | "basketball" | "football" | "hockey";

export interface Side {
  id: string;
  /** ESPN's abbreviation ("ARS"). */
  abbr: string;
  /** ESPN's short name ("Man Utd"). */
  name: string;
  /** The full name ("Manchester United"). */
  full: string;
  logo: string;
  /** The colour it plays in here ("ffffff", "" when not given) and its second colour. */
  color: string;
  alt: string;
  /** "" before the start. */
  score: string;
  /** The last five, oldest first ("WDLWW"), or a record ("12-4"); "" none. */
  form: string;
}

/** A goal or a red card as the scoreboard needs it. */
export interface Moment {
  key: string;
  player: string;
  minute: string;
  side: "home" | "away";
  /** "pen", "og" or "" (goals). */
  kind: string;
  athleteId: string;
}

export interface Game {
  /** ESPN's event id. */
  id: string;
  sport: Sport;
  /** ESPN's league slug ("eng.1", "nba"). */
  league: string;
  /** The short tag ("PL", "NBA") and the name ("Premier League"). */
  tag: string;
  leagueName: string;
  /** The competition's logo for dark grounds (ESPN's), "" none. */
  leagueLogo: string;
  home: Side;
  away: Side;
  state: GameState;
  /** ESPN's short words ("67'", "HT", "FT", "Q3 4:12", or the kick-off "19:45"). */
  detail: string;
  halftime: boolean;
  /** ms since 1970. */
  kickoff: number;
  /** Football: the clock at the start of the minute being played, in seconds (GameClock.minuteStart); 0 none. */
  clock: number;
  period: number;
  displayClock: string;
  venue: string;
  /** ESPN's own channel names for it. */
  broadcasts: string[];
  goals: Moment[];
  reds: Moment[];
}

/** One of the family's channels that shows a game (Matching.Row). */
export interface GameChannel {
  key: string;
  /** The channel's name made plain ("TNT Sports 1"). */
  name: string;
  logo: string;
  /** Why it is listed ("Named for this game", "In the guide", "In 4K", "Listed for this game"). */
  why: string;
  uhd: boolean;
  /** 2 English, 1 not known, 0 another language. */
  english: number;
  score: number;
}

export interface SportsGame extends Game {
  /** The family's channels showing it, best first (a 4K version before its HD one). */
  channels: GameChannel[];
}

export interface TodayResponse {
  at: number;
  /** Live first, then to come, then finished (SportsData.order). */
  games: SportsGame[];
  /** Coming up: games still to come today and tomorrow on the family's channels, soonest first. */
  comingUp: SportsGame[];
  /** Feeds that didn't answer this time (their games kept from before when there were any). */
  failed: string[];
}

/** One player of a line-up (Espn.Summary's P_*). */
export interface LineupPlayer {
  number: string;
  name: string;
  /** His surname ("Saka"). */
  short: string;
  /** "G", "D", "M", "F", "CD-L"… as ESPN abbreviates it. */
  position: string;
  starter: boolean;
  /** Place in the formation (1 the keeper), 0 the bench. */
  place: number;
  on: string;
  off: string;
  goals: number;
  /** "Y", "R", "YR" or "". */
  cards: string;
  athleteId: string;
  /** ESPN's headshot for him (a.espncdn.com), "" none. */
  photo: string;
  captain: boolean;
}

export interface MatchEvent {
  minute: string;
  /** "Goal", "Yellow Card", "Red Card", "Substitution", "Penalty - Scored"… */
  what: string;
  player: string;
  side: "home" | "away" | "";
  key: string;
  /** The second player (off for a substitution, the assist for a goal), "" none. */
  second: string;
  playerId: string;
  secondId: string;
}

export interface TableRow {
  rank: number;
  teamId: string;
  name: string;
  logo: string;
  played: string;
  gd: string;
  points: string;
  group: string;
  won: string;
  drawn: string;
  lost: string;
  /** ESPN's note on the place ("Champions League", "Relegation"), "" none. */
  note: string;
}

export interface Summary {
  events: MatchEvent[];
  /** How many events came before half time; -1 not reached. */
  halfTimeAt: number;
  home: LineupPlayer[];
  away: LineupPlayer[];
  homeFormation: string;
  awayFormation: string;
  /** The kits worn ("fcdd39"), "" none. */
  homeKit: string;
  awayKit: string;
  /** [label, home, away]: possession, shots, on target, corners, fouls, yellow cards. */
  stats: Array<[string, string, string]>;
  table: TableRow[];
  /** Added minutes put up in each half (-1 not yet). */
  added: number[];
  referee: string;
  attendance: number;
  /** Earlier meetings, newest first. */
  meetings: Array<{ date: string; home: string; homeScore: string; away: string; awayScore: string }>;
}

export interface GameResponse {
  game: SportsGame;
  summary: Summary;
}

export interface ScheduleRow {
  id: string;
  date: string;
  homeId: string;
  home: string;
  homeScore: string;
  awayId: string;
  away: string;
  awayScore: string;
  state: GameState | "";
}

export interface SquadPlayer {
  id: string;
  name: string;
  number: string;
  position: string;
  photo: string;
  age: string;
  nationality: string;
  /** ESPN listed a headshot for him (photo is otherwise its usual address, which may have none). */
  listed: boolean;
}

/** A player's cut-out for a poster (ComingUpCollage): ESPN's own headshot, listed by ESPN. */
export interface PosterFace {
  name: string;
  number: string;
  position: string;
  photo: string;
}

/** Each side's face for a fixture's poster, null when its club lists none (the poster then isn't made). */
export interface FacesResponse {
  home: PosterFace | null;
  away: PosterFace | null;
}

export interface TeamResponse {
  id: string;
  league: string;
  leagueName: string;
  name: string;
  logo: string;
  color: string;
  table: TableRow[];
  results: ScheduleRow[];
  fixtures: ScheduleRow[];
  squad: SquadPlayer[];
}

/** The game a channel shows now (Matching.gameOn), and why (the TV's match log). */
export interface ChannelGameResponse {
  game: SportsGame | null;
  why: string;
}

// ---- the scoreboard's settings (the TV's BoardPrefs, set in BoardMenu) ----------------------------------------------

/** The scoreboard looks the web draws (the TV's CompBug.Kind for these). */
export const BOARD_STYLES = [
  "cyber_glass",
  "swiss",
  "sky_studio",
  "tnt_prime",
  "liquid_glass",
  "broadcast_satin",
  "sky_ribbon",
  "broadcast_bar",
] as const;
export type BoardStyle = (typeof BOARD_STYLES)[number];

/** Where the notifications show (PopUps): out of the board, or popped up on the screen at one of its places. */
export const POP_PLACES = ["board", "lower-third", "under-board", "opposite", "top"] as const;
export type PopPlace = (typeof POP_PLACES)[number];

/** The pop-up sounds (Sfx.POP_SOUNDS). */
export const POP_SOUNDS = ["mixed", "rush", "matchday", "whoosh"] as const;
export type PopSound = (typeof POP_SOUNDS)[number];

/** The goal sounds offered (Sfx.GOALS, those whose files are in the repository). */
export const GOAL_SOUNDS = ["off", "swoosh", "roar", "hit", "horn", "swish", "drums", "stab", "boom", "rumble", "sting"] as const;
export type GoalSound = (typeof GOAL_SOUNDS)[number];

export interface BoardPrefs {
  /** The scoreboard over a match. */
  board: boolean;
  style: BoardStyle;
  /** Left, top (fractions of the picture) and the board's height (a fraction of the picture's). */
  x: number;
  y: number;
  height: number;
  /** Its width as a multiple of its natural one (0.8 to 1.8). */
  width: number;
  pops: PopPlace;
  /** Pop-ups and swishes heard. */
  sounds: boolean;
  popSound: PopSound;
  goalSound: GoalSound;
  /** The pre-kick-off strip and LINE-UPS IN. */
  preKick: boolean;
  /** The line-ups bar before kick-off. */
  lineups: boolean;
  /** Half-time and full-time cards, stats pop-ups. */
  breaks: boolean;
  /** Coming up's poster pop-up once during a match. */
  comingUp: boolean;
  /** Each channel's delay behind the real game, seconds (InStep), and the one for a channel not lined up yet. */
  delays: Record<string, number>;
  usualDelay: number;
}

export const DEFAULT_BOARD_PREFS: BoardPrefs = {
  board: true,
  style: "cyber_glass",
  x: 0.045,
  y: 0.045,
  height: 0.045,
  width: 1,
  pops: "board",
  sounds: true,
  popSound: "mixed",
  goalSound: "swoosh",
  preKick: true,
  lineups: true,
  breaks: true,
  comingUp: true,
  delays: {},
  usualDelay: 60,
};

const clamp = (v: unknown, lo: number, hi: number, d: number) => (typeof v === "number" && Number.isFinite(v) ? Math.min(hi, Math.max(lo, v)) : d);
const pick = <T extends string>(v: unknown, all: readonly T[], d: T): T => (all.includes(v as T) ? (v as T) : d);
const bool = (v: unknown, d: boolean) => (typeof v === "boolean" ? v : d);

/** Board prefs as sent or kept, each value checked (anything odd is the default). Shared by the server and the UI. */
export function cleanBoardPrefs(p: Partial<BoardPrefs> | null | undefined, base: BoardPrefs = DEFAULT_BOARD_PREFS): BoardPrefs {
  const q = p ?? {};
  const delays: Record<string, number> = {};
  const src = q.delays && typeof q.delays === "object" ? q.delays : base.delays;
  for (const [k, v] of Object.entries(src).slice(0, 2000)) if (typeof v === "number" && Number.isFinite(v)) delays[String(k).slice(0, 200)] = Math.round(Math.min(180, Math.max(0, v)));
  return {
    board: bool(q.board, base.board),
    style: pick(q.style, BOARD_STYLES, base.style),
    x: clamp(q.x, 0, 0.95, base.x),
    y: clamp(q.y, 0, 0.95, base.y),
    height: clamp(q.height, 0.03, 0.12, base.height),
    width: clamp(q.width, 0.8, 1.8, base.width),
    pops: pick(q.pops, POP_PLACES, base.pops),
    sounds: bool(q.sounds, base.sounds),
    popSound: pick(q.popSound, POP_SOUNDS, base.popSound),
    goalSound: pick(q.goalSound, GOAL_SOUNDS, base.goalSound),
    preKick: bool(q.preKick, base.preKick),
    lineups: bool(q.lineups, base.lineups),
    breaks: bool(q.breaks, base.breaks),
    comingUp: bool(q.comingUp, base.comingUp),
    delays,
    usualDelay: Math.round(clamp(q.usualDelay, 0, 180, base.usualDelay)),
  };
}
