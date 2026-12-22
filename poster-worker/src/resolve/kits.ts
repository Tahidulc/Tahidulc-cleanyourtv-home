/**
 * FixtureKitResolver: which colours each side wears on a poster.
 *
 * Team sports read the season kit registry (kits/<season>.json: "<sport>/<espnTeamId>" -> {home, away?, third?}),
 * falling back to ESPN's team colours (home = color, away = alternateColor). The clash rule is CONTRACT.md's:
 * CIEDE2000 between the home side's home kit and the away side's home kit; below 28 the away side switches to its
 * away kit, then its third, and when every kit clashes it wears whichever of away/third is furthest from the home
 * colour. F1 uses constructor liveries (kits/f1-constructors.json, then ESPN's constructor colour); boxing and MMA
 * use the corners unless a fighter has a known colour; tennis uses player or nation colours, else a neutral pair.
 *
 * Descriptions never come from invention: a registry entry may carry one, otherwise it is
 * "<colorName> kit with <secondaryColorName> trim". Kit wording is for the manifest only, never for prompts.
 */
import { existsSync, readFileSync } from "node:fs";
import { join } from "node:path";
import { CLASH_THRESHOLD, colorName, contrastingTrim, deltaEHex, normalizeHex } from "../color/lab.js";
import type { KitSpec, KitType } from "../types.js";

export interface KitColors {
  primaryHex: string;
  secondaryHex?: string;
  colorName?: string;
  manufacturer?: string;
  description?: string;
}

export interface KitRegistryEntry {
  name?: string;
  source?: string;
  home: KitColors;
  away?: KitColors;
  third?: KitColors;
}

/** teamKey ("soccer/359", "nba/13", "nfl/12") -> kits. Keys starting with "_" are comments. */
export type KitRegistry = Record<string, KitRegistryEntry>;

export interface F1ConstructorEntry {
  name: string;
  primaryHex: string;
  secondaryHex?: string;
  aliases?: string[];
  description?: string;
  source?: string;
}

export interface F1Registry {
  season?: string;
  /** ESPN constructor id -> livery. */
  constructors: Record<string, F1ConstructorEntry>;
}

export interface SimpleColors {
  primaryHex: string;
  secondaryHex?: string;
}

export interface CornerRegistry {
  red?: string;
  blue?: string;
  /** ESPN athlete id (no prefix) -> a colour the fighter is known for. */
  fighters?: Record<string, SimpleColors>;
}

export interface TennisRegistry {
  /** ESPN athlete id (no prefix) -> colours. */
  players?: Record<string, SimpleColors>;
  /** Three-letter country code (ESPN's flag file name, upper case) -> colours. */
  nations?: Record<string, SimpleColors>;
  neutral?: { a: string; b: string };
}

export interface TeamRef {
  id: string;
  name: string;
  abbr?: string;
  /** ESPN's team colour, with or without "#". */
  color?: string | null;
  alternateColor?: string | null;
}

export interface TeamKits {
  home: KitSpec;
  away?: KitSpec;
  third?: KitSpec;
  source: "registry" | "espn";
}

export interface KitDecision {
  home: KitSpec;
  away: KitSpec;
  /** CIEDE2000 between the two kits worn. */
  deltaE: number;
  /** CIEDE2000 between the two home kits (the clash test). */
  homeVsAwayHome: number;
  reason: string;
}

export const CORNER_RED = "#C8102E";
export const CORNER_BLUE = "#0A3D91";
export const TENNIS_NEUTRAL_A = "#26364A";
export const TENNIS_NEUTRAL_B = "#ECE6D6";
const UNKNOWN_PRIMARY = "#4A4A4A";

export function seasonSlug(season: string): string {
  return season.replace(/\//g, "-");
}

export function kitIdFor(teamId: string, season: string, type: KitType): string {
  return `${teamId}-${seasonSlug(season)}-${type}`;
}

export function teamKey(sportKey: string, teamId: string): string {
  return `${sportKey}/${teamId}`;
}

/** Build a KitSpec from colours, filling the trim, the colour name and the plain description. */
export function makeKit(
  teamId: string,
  season: string,
  type: KitType,
  colors: KitColors,
  noun: "kit" | "livery" | "corner" | "colours" = "kit",
): KitSpec {
  const primaryHex = normalizeHex(colors.primaryHex) ?? UNKNOWN_PRIMARY;
  const secondaryHex = normalizeHex(colors.secondaryHex) ?? contrastingTrim(primaryHex);
  const name = colors.colorName?.trim() || colorName(primaryHex);
  const trim = colorName(secondaryHex);
  const fallback =
    noun === "kit"
      ? `${name} kit with ${trim} trim`
      : noun === "livery"
        ? `${name} livery with ${trim} accents`
        : noun === "corner"
          ? `${name} corner colours`
          : `${name} colours with ${trim} accents`;
  const kit: KitSpec = {
    kitId: kitIdFor(teamId, season, type),
    type,
    primaryHex,
    secondaryHex,
    colorName: name,
    description: colors.description?.trim() || fallback,
  };
  if (colors.manufacturer?.trim()) kit.manufacturer = colors.manufacturer.trim();
  return kit;
}

function readJson(path: string): unknown {
  return JSON.parse(readFileSync(path, "utf8"));
}

/** A registry file without its "_" comment keys; null when the file does not exist. */
export function loadKitRegistry(path: string): KitRegistry | null {
  if (!existsSync(path)) return null;
  const raw = readJson(path);
  if (!raw || typeof raw !== "object") throw new Error(`${path}: not a JSON object`);
  const out: KitRegistry = {};
  for (const [key, value] of Object.entries(raw as Record<string, unknown>)) {
    if (key.startsWith("_")) continue;
    const entry = value as KitRegistryEntry;
    if (!entry || typeof entry !== "object" || !entry.home || !normalizeHex(entry.home.primaryHex)) {
      throw new Error(`${path}: ${key} needs home.primaryHex`);
    }
    out[key] = entry;
  }
  return out;
}

export function loadF1Registry(path: string): F1Registry | null {
  if (!existsSync(path)) return null;
  const raw = readJson(path) as F1Registry;
  if (!raw || typeof raw !== "object" || !raw.constructors) throw new Error(`${path}: needs "constructors"`);
  return raw;
}

export function loadOptional<T>(path: string): T | null {
  return existsSync(path) ? (readJson(path) as T) : null;
}

/** Everything under kits/ for a season, each file optional. */
export function loadKitDirectory(dir: string, season: string): {
  registry: KitRegistry;
  f1: F1Registry | null;
  corners: CornerRegistry | null;
  tennis: TennisRegistry | null;
} {
  return {
    registry: loadKitRegistry(join(dir, `${seasonSlug(season)}.json`)) ?? {},
    f1: loadF1Registry(join(dir, "f1-constructors.json")),
    corners: loadOptional<CornerRegistry>(join(dir, "fighters.json")),
    tennis: loadOptional<TennisRegistry>(join(dir, "tennis.json")),
  };
}

function normName(s: string): string {
  return s
    .normalize("NFKD")
    .replace(/[\u0300-\u036f]/g, "")
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, " ")
    .trim();
}

export interface FixtureKitResolverOptions {
  season: string;
  registry?: KitRegistry;
  f1?: F1Registry | null;
  corners?: CornerRegistry | null;
  tennis?: TennisRegistry | null;
}

export class FixtureKitResolver {
  readonly season: string;
  private readonly registry: KitRegistry;
  private readonly f1: F1Registry | null;
  private readonly corners: CornerRegistry | null;
  private readonly tennis: TennisRegistry | null;

  constructor(opts: FixtureKitResolverOptions) {
    this.season = opts.season;
    this.registry = opts.registry ?? {};
    this.f1 = opts.f1 ?? null;
    this.corners = opts.corners ?? null;
    this.tennis = opts.tennis ?? null;
  }

  /** The season's kits of one team: the registry's, else ESPN's colours. */
  teamKits(sportKey: string, team: TeamRef): TeamKits {
    const entry = this.registry[teamKey(sportKey, team.id)];
    if (entry) {
      const kits: TeamKits = { home: makeKit(team.id, this.season, "home", entry.home), source: "registry" };
      if (entry.away && normalizeHex(entry.away.primaryHex)) kits.away = makeKit(team.id, this.season, "away", entry.away);
      if (entry.third && normalizeHex(entry.third.primaryHex)) kits.third = makeKit(team.id, this.season, "third", entry.third);
      return kits;
    }
    const color = normalizeHex(team.color);
    const alt = normalizeHex(team.alternateColor);
    const homeColors: KitColors = { primaryHex: color ?? UNKNOWN_PRIMARY };
    if (alt && alt !== color) homeColors.secondaryHex = alt;
    const kits: TeamKits = { home: makeKit(team.id, this.season, "home", homeColors), source: "espn" };
    if (alt && alt !== color) {
      kits.away = makeKit(team.id, this.season, "away", { primaryHex: alt, secondaryHex: color ?? contrastingTrim(alt) });
    }
    return kits;
  }

  /** Football, NBA, NFL: the clash rule of CONTRACT.md. */
  resolveTeams(sportKey: string, homeTeam: TeamRef, awayTeam: TeamRef): KitDecision {
    const hk = this.teamKits(sportKey, homeTeam);
    const ak = this.teamKits(sportKey, awayTeam);
    return applyClashRule(hk.home, ak);
  }

  /** F1: each constructor's livery (registry by id or name, else ESPN's colour). No clash rule: liveries are fixed. */
  resolveConstructors(a: TeamRef, b: TeamRef): KitDecision {
    const ka = this.constructorKit(a);
    const kb = this.constructorKit(b);
    const d = deltaEHex(ka.primaryHex, kb.primaryHex);
    return {
      home: ka,
      away: kb,
      deltaE: d,
      homeVsAwayHome: d,
      reason: "constructor liveries",
    };
  }

  constructorKit(team: TeamRef): KitSpec {
    const constructors = this.f1?.constructors ?? {};
    let entry: F1ConstructorEntry | undefined = constructors[team.id];
    if (!entry) {
      const want = normName(team.name);
      entry = Object.values(constructors).find(
        (c) => normName(c.name) === want || (c.aliases ?? []).some((al) => normName(al) === want),
      );
    }
    const colors: KitColors = entry
      ? { primaryHex: entry.primaryHex, ...(entry.secondaryHex ? { secondaryHex: entry.secondaryHex } : {}), ...(entry.description ? { description: entry.description } : {}) }
      : { primaryHex: normalizeHex(team.color) ?? UNKNOWN_PRIMARY };
    return makeKit(team.id, this.season, "home", colors, "livery");
  }

  /** Boxing and MMA: red corner (side A) and blue corner (side B), unless a fighter has a known colour. */
  resolveCorners(red: TeamRef, blue: TeamRef): KitDecision {
    const redHex = normalizeHex(this.corners?.red) ?? CORNER_RED;
    const blueHex = normalizeHex(this.corners?.blue) ?? CORNER_BLUE;
    const known = (id: string): SimpleColors | undefined => this.corners?.fighters?.[id.replace(/^espn:/, "")];
    const ka = makeKit(red.id, this.season, "home", known(red.id) ?? { primaryHex: redHex }, "corner");
    let kb = makeKit(blue.id, this.season, "away", known(blue.id) ?? { primaryHex: blueHex }, "corner");
    const d0 = deltaEHex(ka.primaryHex, kb.primaryHex);
    let reason = "corner colours";
    if (d0 < CLASH_THRESHOLD) {
      const fallback = deltaEHex(ka.primaryHex, blueHex) >= CLASH_THRESHOLD ? blueHex : redHex;
      kb = makeKit(blue.id, this.season, "away", { primaryHex: fallback }, "corner");
      reason = "known colours clash: side B falls back to its corner colour";
    }
    return { home: ka, away: kb, deltaE: deltaEHex(ka.primaryHex, kb.primaryHex), homeVsAwayHome: d0, reason };
  }

  /** Tennis: player colours, then nation colours, then the neutral pair; side B yields on a clash. */
  resolveTennis(a: TeamRef & { nation?: string }, b: TeamRef & { nation?: string }): KitDecision {
    const neutralA = normalizeHex(this.tennis?.neutral?.a) ?? TENNIS_NEUTRAL_A;
    const neutralB = normalizeHex(this.tennis?.neutral?.b) ?? TENNIS_NEUTRAL_B;
    const pick = (p: TeamRef & { nation?: string }, neutral: string): SimpleColors => {
      const id = p.id.replace(/^espn:/, "");
      return (
        this.tennis?.players?.[id] ??
        (p.nation ? this.tennis?.nations?.[p.nation.toUpperCase()] : undefined) ?? { primaryHex: neutral }
      );
    };
    const ka = makeKit(a.id, this.season, "home", pick(a, neutralA), "colours");
    let kb = makeKit(b.id, this.season, "away", pick(b, neutralB), "colours");
    const d0 = deltaEHex(ka.primaryHex, kb.primaryHex);
    let reason = "player or nation colours";
    if (d0 < CLASH_THRESHOLD) {
      const fallback = deltaEHex(ka.primaryHex, neutralB) >= CLASH_THRESHOLD ? neutralB : neutralA;
      kb = makeKit(b.id, this.season, "away", { primaryHex: fallback }, "colours");
      reason = "colours clash: side B takes the neutral colour";
    }
    return { home: ka, away: kb, deltaE: deltaEHex(ka.primaryHex, kb.primaryHex), homeVsAwayHome: d0, reason };
  }
}

/**
 * The clash rule alone: the home side keeps its home kit; the away side keeps its home kit unless it clashes
 * (CIEDE2000 < 28), then tries its away kit, then its third; when every one clashes it wears whichever of away/third
 * is furthest from the home colour (its home kit when it has neither).
 */
export function applyClashRule(homeKit: KitSpec, awayKits: Pick<TeamKits, "home" | "away" | "third">): KitDecision {
  const d0 = deltaEHex(homeKit.primaryHex, awayKits.home.primaryHex);
  if (d0 >= CLASH_THRESHOLD) {
    return { home: homeKit, away: awayKits.home, deltaE: d0, homeVsAwayHome: d0, reason: "no clash: both sides in home kits" };
  }
  const candidates = [awayKits.away, awayKits.third].filter((k): k is KitSpec => Boolean(k));
  if (candidates.length === 0) {
    return {
      home: homeKit,
      away: awayKits.home,
      deltaE: d0,
      homeVsAwayHome: d0,
      reason: "clash, but no away or third kit is known: home kit kept",
    };
  }
  const scored = candidates.map((k) => ({ kit: k, d: deltaEHex(homeKit.primaryHex, k.primaryHex) }));
  const passing = scored.find((s) => s.d >= CLASH_THRESHOLD);
  if (passing) {
    return {
      home: homeKit,
      away: passing.kit,
      deltaE: passing.d,
      homeVsAwayHome: d0,
      reason: `clash (CIEDE2000 ${d0.toFixed(1)} < ${CLASH_THRESHOLD}): away side switches to its ${passing.kit.type} kit`,
    };
  }
  let best = scored[0]!;
  for (const s of scored) if (s.d > best.d) best = s;
  return {
    home: homeKit,
    away: best.kit,
    deltaE: best.d,
    homeVsAwayHome: d0,
    reason: `every kit clashes: away side wears its ${best.kit.type} kit, the furthest from the home colour`,
  };
}
