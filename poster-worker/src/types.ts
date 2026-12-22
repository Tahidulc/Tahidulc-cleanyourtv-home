/**
 * Shared types for the poster worker. Enum values are the wire format of CONTRACT.md: the apps read them from
 * posters_manifest.json, so they never change spelling.
 */

export const SPORT_TYPES = ["FOOTBALL", "NBA", "NFL", "F1", "BOXING", "MMA", "TENNIS"] as const;
export type SportType = (typeof SPORT_TYPES)[number];

export const POSTER_THEMES = [
  "SPLIT_PANEL_CHIAROSCURO",
  "SPLIT_GRUNGE_PROFILE",
  "MONOCHROME_FACEOFF",
  "EDITORIAL_CHESTERFIELD",
  "WPAP_POP_ART",
  "BROADCAST_CHEVRON",
  "NEON_ENERGY_BEAM",
  "BOKEH_TIERED_COLLAGE",
  "DIAGONAL_SIX_SLICE",
  "ARENA_SPOTLIGHT_DUEL",
  "MATCHDAY_GLOW_SPLIT",
  "SCOREBOARD_DIAGONAL_BANNER",
  "SCOREBOARD_TROPHY_GOAL_POPUP",
] as const;
export type PosterTheme = (typeof POSTER_THEMES)[number];

export function isPosterTheme(value: string): value is PosterTheme {
  return (POSTER_THEMES as readonly string[]).includes(value);
}

export function isSportType(value: string): value is SportType {
  return (SPORT_TYPES as readonly string[]).includes(value);
}

export type AspectRatio = "4:5" | "2:3" | "21:9" | "16:9";

export type KitType = "home" | "away" | "third";

export interface KitSpec {
  /** "{teamId}-{season with / as -}-{type}", e.g. "359-2026-27-home". */
  kitId: string;
  type: KitType;
  /** "#RRGGBB", upper case. */
  primaryHex: string;
  secondaryHex: string;
  /** Nearest named colour of primaryHex ("crimson", "royal blue"). */
  colorName: string;
  manufacturer?: string;
  description: string;
}

export type AthleteRole = "LEAD" | "SUPPORT" | "SQUAD";

export interface ResolvedAthlete {
  /** "espn:<id>". */
  id: string;
  fullName: string;
  shortName: string;
  jerseyNumber?: string;
  teamId: string;
  teamName: string;
  position?: string;
  /** A real photo (ESPN headshot cut-out); the apps composite it. Never generated. */
  photoUrl?: string;
  role: AthleteRole;
}

export interface FixtureSide {
  id: string;
  name: string;
  abbr: string;
  primaryColorName: string;
  primaryHex: string;
  secondaryHex: string;
  /** The kit (or livery, or corner colour) this side wears for this fixture, after the clash rule. */
  kit: KitSpec;
  /** Ranked, eligible athletes (no staff; healthy first). Themes take the first N (resolveAthletes). */
  athletes: ResolvedAthlete[];
}

export interface VenueInfo {
  name: string;
  city: string;
  /** People-free, brand-free description of the venue seen from above at night (used in prompts). */
  nightAerialDescription: string;
}

export interface ResolvedFixtureArtContext {
  /** "2026/27" (split seasons) or "2026". */
  season: string;
  sport: SportType;
  /** ESPN league slug ("eng.1", "uefa.champions", "nba", "f1", "ufc", "atp"). */
  competitionId: string;
  competitionName: string;
  /** Neutral shape description of the competition's trophy (never a trademarked name). */
  trophyDescription: string;
  fixtureId: string;
  /** ISO 8601 UTC. */
  kickoff: string;
  sideA: FixtureSide;
  sideB: FixtureSide;
  venue: VenueInfo;
}

/** A normalised rectangle, 0..1 (x left to right, y top to bottom); values may run past the edges (bleed). */
export interface Zone {
  id: string;
  x0: number;
  x1: number;
  y0: number;
  y1: number;
  /** "portrait": the app draws a real photo here; "clean": text/logo space; "feature": scenery the plate draws. */
  kind: "portrait" | "clean" | "feature";
  /** Neutral words; clean-zone labels appear in prompts, so they never name text, logos or crests. */
  label: string;
  /** What the app draws there (title, crest stack, score...); for the apps only, never put into a prompt. */
  use?: string;
}

export interface CompiledPrompt {
  theme: PosterTheme;
  aspectRatio: AspectRatio;
  prompt: string;
  negative: string;
  zones: Zone[];
  /** People-free style references only (never athlete photos). Empty unless configured. */
  referenceImages: string[];
}

/** The minimal logger the worker uses; never handed secrets. */
export interface Logger {
  info(message: string): void;
  warn(message: string): void;
  error(message: string): void;
  debug?(message: string): void;
}

export const silentLogger: Logger = {
  info() {},
  warn() {},
  error() {},
  debug() {},
};

export const consoleLogger: Logger = {
  info: (m) => console.log(m),
  warn: (m) => console.warn(m),
  error: (m) => console.error(m),
  debug: (m) => {
    if (process.env.POSTER_DEBUG) console.log(m);
  },
};

/** fetch, injectable (tests pass a fake that never touches the network). */
export type FetchLike = (input: string, init?: RequestInit) => Promise<Response>;
