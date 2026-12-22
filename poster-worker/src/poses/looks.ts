/**
 * Which pose each look wants (CONTRACT.md "Pose cut-outs"), per side and role, best first. Side A sits on the
 * left of every look, side B on the right; "facing in" means A faces right and B faces left.
 */
import type { PosterTheme } from "../types.js";
import type { AthletePoses, PoseEntry, PoseKey } from "./types.js";

export type Side = "A" | "B";
export type SlotRole = "LEAD" | "SUPPORT";

interface Rule {
  lead: Record<Side, PoseKey[]>;
  support: Record<Side, PoseKey[]>;
}

const same = (keys: PoseKey[]): Record<Side, PoseKey[]> => ({ A: keys, B: keys });
const bySide = (a: PoseKey[], b: PoseKey[]): Record<Side, PoseKey[]> => ({ A: a, B: b });
const frontal = same(["frontal", "standing", "threeQuarterRight", "threeQuarterLeft"]);

export const LOOK_POSES: Record<PosterTheme, Rule> = {
  // frontal studio headshot
  SPLIT_PANEL_CHIAROSCURO: { lead: frontal, support: frontal },
  // profile facing OUT: A faces left, B faces right
  SPLIT_GRUNGE_PROFILE: {
    lead: bySide(["profileLeft", "threeQuarterLeft", "frontal"], ["profileRight", "threeQuarterRight", "frontal"]),
    support: bySide(["profileLeft", "threeQuarterLeft", "frontal"], ["profileRight", "threeQuarterRight", "frontal"]),
  },
  // leads in profile facing IN; supports frontal or three-quarter
  MONOCHROME_FACEOFF: {
    lead: bySide(["profileRight", "threeQuarterRight", "frontal"], ["profileLeft", "threeQuarterLeft", "frontal"]),
    support: bySide(["frontal", "threeQuarterRight", "threeQuarterLeft"], ["frontal", "threeQuarterLeft", "threeQuarterRight"]),
  },
  // seated full body, else waist-up frontal standing behind the sofa
  EDITORIAL_CHESTERFIELD: { lead: same(["seated", "standing", "frontal"]), support: same(["seated", "standing", "frontal"]) },
  WPAP_POP_ART: { lead: frontal, support: frontal },
  // roaring, else a frontal torso
  BROADCAST_CHEVRON: { lead: same(["roaring", "frontal", "standing"]), support: same(["roaring", "frontal", "standing"]) },
  NEON_ENERGY_BEAM: { lead: same(["roaring", "frontal", "standing"]), support: same(["roaring", "frontal", "standing"]) },
  BOKEH_TIERED_COLLAGE: { lead: frontal, support: frontal },
  // celebrating or roaring, waist-up
  DIAGONAL_SIX_SLICE: {
    lead: same(["celebrating", "roaring", "standing", "frontal"]),
    support: same(["celebrating", "roaring", "standing", "frontal"]),
  },
  ARENA_SPOTLIGHT_DUEL: { lead: frontal, support: frontal },
  // three-quarter facing in, else frontal
  MATCHDAY_GLOW_SPLIT: {
    lead: bySide(["threeQuarterRight", "frontal"], ["threeQuarterLeft", "frontal"]),
    support: bySide(["threeQuarterRight", "frontal"], ["threeQuarterLeft", "frontal"]),
  },
  SCOREBOARD_DIAGONAL_BANNER: { lead: frontal, support: frontal },
  SCOREBOARD_TROPHY_GOAL_POPUP: { lead: frontal, support: frontal },
};

export function posePreference(theme: PosterTheme, side: Side, role: SlotRole): PoseKey[] {
  const rule = LOOK_POSES[theme];
  return (role === "LEAD" ? rule.lead : rule.support)[side];
}

/** The pose a look would use for one athlete, or null when none of its wanted poses exists (apps then use the headshot). */
export function pickPose(theme: PosterTheme, side: Side, role: SlotRole, poses: AthletePoses | undefined): { key: PoseKey; entry: PoseEntry } | null {
  if (!poses) return null;
  for (const key of posePreference(theme, side, role)) {
    const entry = poses[key];
    if (entry) return { key, entry };
  }
  return null;
}
