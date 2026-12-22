/**
 * The 13 themes of CONTRACT.md: aspect ratio, athlete slots per side and the layout zones the plate keeps clean.
 * Zones are normalised (0..1, x left to right, y top to bottom) and copied from the contract; the compiler turns
 * them into words, the procedural adapter keeps them darker, the apps draw players and text there.
 */
import type { AspectRatio, PosterTheme, SportType, Zone } from "./types.js";
import { POSTER_THEMES } from "./types.js";

export interface PlateSize {
  width: number;
  height: number;
}

export const PLATE_SIZES: Record<AspectRatio, { tv: PlateSize; phone: PlateSize }> = {
  "4:5": { tv: { width: 1080, height: 1350 }, phone: { width: 720, height: 900 } },
  "2:3": { tv: { width: 1080, height: 1620 }, phone: { width: 720, height: 1080 } },
  "21:9": { tv: { width: 2048, height: 878 }, phone: { width: 1440, height: 617 } },
  "16:9": { tv: { width: 1920, height: 1080 }, phone: { width: 1280, height: 720 } },
};

export function aspectValue(aspect: AspectRatio): number {
  const [w, h] = aspect.split(":").map(Number) as [number, number];
  return w / h;
}

export interface ThemeSpec {
  theme: PosterTheme;
  aspectRatio: AspectRatio;
  /** Athletes per side; for the goal pop-up, the total across six clubs. */
  slotsPerSide: number;
  /** True for SCOREBOARD_TROPHY_GOAL_POPUP: one plate per competition per season, not per fixture. */
  competitionWide: boolean;
  /** Sports the theme makes sense for. */
  sports: readonly SportType[];
  zones: Zone[];
}

const ALL_SPORTS: readonly SportType[] = ["FOOTBALL", "NBA", "NFL", "F1", "BOXING", "MMA", "TENNIS"];
const SCOREBOARD_SPORTS: readonly SportType[] = ["FOOTBALL", "NBA", "NFL"];

/** label: neutral words the prompt may use; use: what the app draws there (never put into a prompt). */
function z(id: string, kind: Zone["kind"], x0: number, x1: number, y0: number, y1: number, label: string, use?: string): Zone {
  return use ? { id, kind, x0, x1, y0, y1, label, use } : { id, kind, x0, x1, y0, y1, label };
}

export const THEME_SPECS: Record<PosterTheme, ThemeSpec> = {
  SPLIT_PANEL_CHIAROSCURO: {
    theme: "SPLIT_PANEL_CHIAROSCURO",
    aspectRatio: "4:5",
    slotsPerSide: 2,
    competitionWide: false,
    sports: ALL_SPORTS,
    zones: [
      z("A0", "portrait", 0.0, 0.2, 0.04, 0.7, "column 1 portrait (side A lead)"),
      z("A1", "portrait", 0.2, 0.4, 0.04, 0.7, "column 2 portrait (side A support)"),
      z("spine", "clean", 0.4, 0.6, 0.0, 0.7, "central spine, empty midnight-navy gradient"),
      z("B0", "portrait", 0.6, 0.8, 0.04, 0.7, "column 4 portrait (side B lead)"),
      z("B1", "portrait", 0.8, 1.0, 0.04, 0.7, "column 5 portrait (side B support)"),
      z("top", "clean", 0.0, 1.0, 0.0, 0.04, "top edge"),
      z("mist", "feature", 0.0, 1.0, 0.64, 0.73, "luminous mist band"),
      z("venue", "feature", 0.0, 1.0, 0.72, 1.0, "night venue aerial"),
    ],
  },
  SPLIT_GRUNGE_PROFILE: {
    theme: "SPLIT_GRUNGE_PROFILE",
    aspectRatio: "4:5",
    slotsPerSide: 1,
    competitionWide: false,
    sports: ALL_SPORTS,
    zones: [
      z("A0", "portrait", 0.0, 0.5, 0.04, 0.78, "left half portrait"),
      z("B0", "portrait", 0.5, 1.0, 0.04, 0.78, "right half portrait"),
      z("emblem", "clean", 0.4, 0.6, 0.3, 0.56, "small centre area", "emblem"),
      z("footer", "clean", 0.0, 1.0, 0.78, 1.0, "dark bottom vignette", "footer"),
      z("cornerTL", "clean", 0.0, 0.14, 0.0, 0.08, "top-left corner"),
      z("cornerTR", "clean", 0.86, 1.0, 0.0, 0.08, "top-right corner"),
      z("seam", "feature", 0.49, 0.51, 0.0, 1.0, "cracked seam at the centre"),
    ],
  },
  MONOCHROME_FACEOFF: {
    theme: "MONOCHROME_FACEOFF",
    aspectRatio: "2:3",
    slotsPerSide: 2,
    competitionWide: false,
    sports: ALL_SPORTS,
    zones: [
      z("A0", "portrait", -0.08, 0.46, 0.06, 0.7, "giant left portrait at the edge"),
      z("B0", "portrait", 0.54, 1.08, 0.06, 0.7, "giant right portrait at the edge"),
      z("A1", "portrait", 0.2, 0.44, 0.1, 0.52, "faint left background portrait"),
      z("B1", "portrait", 0.56, 0.8, 0.1, 0.52, "faint right background portrait"),
      z("corridor", "clean", 0.48, 0.52, 0.0, 1.0, "dark centre corridor"),
      z("lower", "clean", 0.0, 1.0, 0.7, 1.0, "lower shadowed negative space", "title and venue"),
    ],
  },
  EDITORIAL_CHESTERFIELD: {
    theme: "EDITORIAL_CHESTERFIELD",
    aspectRatio: "4:5",
    slotsPerSide: 1,
    competitionWide: false,
    sports: ALL_SPORTS,
    zones: [
      z("header", "clean", 0.0, 1.0, 0.0, 0.48, "empty plaster wall", "header"),
      z("A0", "portrait", 0.06, 0.48, 0.3, 0.86, "standing behind the left half of the sofa"),
      z("B0", "portrait", 0.52, 0.94, 0.3, 0.86, "standing behind the right half of the sofa"),
      z("sofa", "feature", 0.04, 0.96, 0.58, 0.96, "split Chesterfield sofa"),
    ],
  },
  WPAP_POP_ART: {
    theme: "WPAP_POP_ART",
    aspectRatio: "4:5",
    slotsPerSide: 4,
    competitionWide: false,
    sports: ALL_SPORTS,
    zones: [
      z("A0", "portrait", 0.0, 0.4, 0.16, 0.4, "left stack slot 1"),
      z("A1", "portrait", 0.0, 0.4, 0.3, 0.54, "left stack slot 2"),
      z("A2", "portrait", 0.0, 0.4, 0.44, 0.68, "left stack slot 3"),
      z("A3", "portrait", 0.0, 0.4, 0.58, 0.84, "left stack slot 4"),
      z("B0", "portrait", 0.6, 1.0, 0.16, 0.4, "right stack slot 1"),
      z("B1", "portrait", 0.6, 1.0, 0.3, 0.54, "right stack slot 2"),
      z("B2", "portrait", 0.6, 1.0, 0.44, 0.68, "right stack slot 3"),
      z("B3", "portrait", 0.6, 1.0, 0.58, 0.84, "right stack slot 4"),
      z("trophy", "feature", 0.38, 0.62, 0.3, 0.76, "faceted trophy-like centrepiece"),
      z("title", "clean", 0.25, 0.75, 0.0, 0.16, "dark wedge at the top centre", "title"),
      z("bar", "clean", 0.0, 1.0, 0.86, 1.0, "bottom band", "fixture bar"),
    ],
  },
  BROADCAST_CHEVRON: {
    theme: "BROADCAST_CHEVRON",
    aspectRatio: "4:5",
    slotsPerSide: 1,
    competitionWide: false,
    sports: ALL_SPORTS,
    zones: [
      z("beam", "feature", 0.47, 0.53, 0.0, 1.0, "vertical light beam at the centre"),
      z("A0", "portrait", 0.0, 0.5, 0.06, 0.7, "left portrait"),
      z("B0", "portrait", 0.5, 1.0, 0.06, 0.7, "right portrait"),
      z("lower", "clean", 0.0, 1.0, 0.7, 1.0, "dark lower band", "team-code lockup, live badge, footer"),
    ],
  },
  NEON_ENERGY_BEAM: {
    theme: "NEON_ENERGY_BEAM",
    aspectRatio: "4:5",
    slotsPerSide: 1,
    competitionWide: false,
    sports: ALL_SPORTS,
    zones: [
      z("beam", "feature", 0.47, 0.53, 0.0, 1.0, "neon energy beam at the centre"),
      z("A0", "portrait", 0.02, 0.5, 0.12, 0.78, "left portrait"),
      z("B0", "portrait", 0.5, 0.98, 0.12, 0.78, "right portrait"),
      z("top", "clean", 0.0, 1.0, 0.0, 0.12, "top band"),
      z("bottom", "clean", 0.0, 1.0, 0.78, 1.0, "bottom band"),
    ],
  },
  BOKEH_TIERED_COLLAGE: {
    theme: "BOKEH_TIERED_COLLAGE",
    aspectRatio: "4:5",
    slotsPerSide: 3,
    competitionWide: false,
    sports: ALL_SPORTS,
    zones: [
      z("A0", "portrait", 0.0, 0.48, 0.3, 0.78, "left front portrait"),
      z("A1", "portrait", 0.06, 0.38, 0.16, 0.5, "left middle portrait"),
      z("A2", "portrait", 0.16, 0.42, 0.04, 0.36, "left back portrait"),
      z("B0", "portrait", 0.52, 1.0, 0.3, 0.78, "right front portrait"),
      z("B1", "portrait", 0.62, 0.94, 0.16, 0.5, "right middle portrait"),
      z("B2", "portrait", 0.58, 0.84, 0.04, 0.36, "right back portrait"),
      z("bottom", "clean", 0.0, 1.0, 0.78, 1.0, "bottom dark vignette"),
    ],
  },
  DIAGONAL_SIX_SLICE: {
    theme: "DIAGONAL_SIX_SLICE",
    aspectRatio: "4:5",
    slotsPerSide: 3,
    competitionWide: false,
    sports: ALL_SPORTS,
    zones: [
      z("A0", "portrait", 0.0, 1 / 6, 0.04, 0.82, "slice 1 (side A)"),
      z("A1", "portrait", 1 / 6, 2 / 6, 0.04, 0.82, "slice 2 (side A)"),
      z("A2", "portrait", 2 / 6, 3 / 6, 0.04, 0.82, "slice 3 (side A)"),
      z("B0", "portrait", 3 / 6, 4 / 6, 0.04, 0.82, "slice 4 (side B)"),
      z("B1", "portrait", 4 / 6, 5 / 6, 0.04, 0.82, "slice 5 (side B)"),
      z("B2", "portrait", 5 / 6, 1.0, 0.04, 0.82, "slice 6 (side B)"),
      z("pill", "clean", 0.36, 0.64, 0.84, 0.94, "small bottom-centre area", "pill"),
    ],
  },
  ARENA_SPOTLIGHT_DUEL: {
    theme: "ARENA_SPOTLIGHT_DUEL",
    aspectRatio: "4:5",
    slotsPerSide: 1,
    competitionWide: false,
    sports: ALL_SPORTS,
    zones: [
      z("beamA", "feature", 0.2, 0.36, 0.0, 0.82, "left spotlight beam centred at 28%"),
      z("beamB", "feature", 0.64, 0.8, 0.0, 0.82, "right spotlight beam centred at 72%"),
      z("A0", "portrait", 0.04, 0.5, 0.15, 0.82, "left portrait"),
      z("B0", "portrait", 0.5, 0.96, 0.15, 0.82, "right portrait"),
      z("top", "clean", 0.0, 1.0, 0.0, 0.15, "top band"),
      z("floor", "clean", 0.0, 1.0, 0.82, 1.0, "floor reflection"),
    ],
  },
  MATCHDAY_GLOW_SPLIT: {
    theme: "MATCHDAY_GLOW_SPLIT",
    aspectRatio: "4:5",
    slotsPerSide: 1,
    competitionWide: false,
    sports: ALL_SPORTS,
    zones: [
      z("top", "clean", 0.0, 1.0, 0.0, 0.3, "top band", "competition logo, the two names with V, date row"),
      z("stadium", "feature", 0.0, 1.0, 0.25, 0.8, "soft night stadium interior"),
      z("A0", "portrait", -0.02, 0.54, 0.3, 1.0, "big left portrait facing in"),
      z("B0", "portrait", 0.46, 1.02, 0.3, 1.0, "big right portrait facing in"),
      z("crests", "clean", 0.42, 0.58, 0.33, 0.62, "small centre area", "crest stack"),
    ],
  },
  SCOREBOARD_DIAGONAL_BANNER: {
    theme: "SCOREBOARD_DIAGONAL_BANNER",
    aspectRatio: "21:9",
    slotsPerSide: 1,
    competitionWide: false,
    sports: SCOREBOARD_SPORTS,
    zones: [
      z("wingA", "clean", 0.0, 0.1, 0.0, 1.0, "slanted left wing", "crest clipped there"),
      z("A0", "portrait", 0.12, 0.34, 0.0, 1.0, "left portrait"),
      z("centre", "clean", 0.35, 0.65, 0.0, 1.0, "centre gradient", "score, clock, scorer ticker, channel badge"),
      z("B0", "portrait", 0.66, 0.88, 0.0, 1.0, "right portrait"),
      z("wingB", "clean", 0.9, 1.0, 0.0, 1.0, "slanted right wing", "crest clipped there"),
    ],
  },
  SCOREBOARD_TROPHY_GOAL_POPUP: {
    theme: "SCOREBOARD_TROPHY_GOAL_POPUP",
    aspectRatio: "16:9",
    slotsPerSide: 6,
    competitionWide: true,
    sports: ["FOOTBALL"],
    zones: [
      z("left", "clean", 0.0, 0.48, 0.0, 1.0, "empty matte black left side"),
      z("trophy", "feature", 0.6, 0.9, 0.04, 0.44, "golden beam and trophy"),
      z("cluster", "portrait", 0.5, 0.99, 0.4, 1.0, "lower right area", "rising cluster of six player slots"),
    ],
  },
};

/** Athletes per side for a theme (the goal pop-up: 6 in total, one per club). */
export function slotsFor(theme: PosterTheme): number {
  return THEME_SPECS[theme].slotsPerSide;
}

/** Fixture themes for a sport (the goal pop-up is competition-wide, so it is never in this list). */
export function fixtureThemesFor(sport: SportType): PosterTheme[] {
  return POSTER_THEMES.filter((t) => !THEME_SPECS[t].competitionWide && THEME_SPECS[t].sports.includes(sport));
}

/** Every theme that applies to a sport, the goal pop-up included where it applies. */
export function themesFor(sport: SportType): PosterTheme[] {
  return POSTER_THEMES.filter((t) => THEME_SPECS[t].sports.includes(sport));
}
