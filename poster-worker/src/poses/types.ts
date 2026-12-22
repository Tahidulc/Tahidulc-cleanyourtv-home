/**
 * Pose cut-outs: REAL photos of a resolved athlete, analysed by py/poses.py and cut out with their original
 * pixels (alpha added, never redrawn, never upscaled). Image models are never involved.
 */

/** Left/Right is the way the face points in the picture, as the viewer sees it. */
export const POSE_KEYS = [
  "frontal",
  "threeQuarterLeft",
  "threeQuarterRight",
  "profileLeft",
  "profileRight",
  "roaring",
  "celebrating",
  "seated",
  "standing",
] as const;
export type PoseKey = (typeof POSE_KEYS)[number];

/** How much of the body a cut-out shows. "head" (head and neck only) is the only crop that may be flipped. */
export type CropKind = "head" | "headShoulders" | "waistUp" | "fullBody";

export type PhotoSource = "headshot" | "news";

/** One manifest pose entry (CONTRACT.md "Pose cut-outs"). Coordinates are pixels of the cut-out itself. */
export interface PoseEntry {
  url: string;
  w: number;
  h: number;
  /** Degrees; > 0 when the face points to the viewer's right. Already negated when flipped. */
  yaw: number;
  /** Eye midpoint x, y and the distance between the eyes as seen in the photo. */
  eyes: [number, number, number];
  /** Face box x, y, width, height. */
  bbox: [number, number, number, number];
  flipped: boolean;
  crop: CropKind;
  source: PhotoSource;
  /** Photo credit as ESPN gives it, for an on-screen credit line. */
  credit?: string;
}

export type AthletePoses = Partial<Record<PoseKey, PoseEntry>>;

// ---------------------------------------------------------------------------------------------- helper report
/** [x, y, visibility], x and y normalised to the photo (they may fall outside 0..1 when off-frame). */
export type Landmark = [number, number, number];

export interface HelperFace {
  box: [number, number, number, number];
  eyes: [number, number, number];
  chin: [number, number];
  noseOffset: number;
  yaw: number | null;
  pitch: number | null;
  roll: number | null;
  jawOpen: number;
  smile: number;
  found?: "image" | "head";
}

export interface HelperPose {
  landmarks: Landmark[];
  box: [number, number, number, number];
}

export interface HelperMask {
  path: string;
  source: "alpha" | "touch" | "person" | "pose";
  area: number;
  box: [number, number, number, number];
  outside: number;
  otherPerson?: number;
  components: number;
  mainShare: number;
  /** Share of the mask far from the subject's own skeleton (a merged neighbour), whole mask and head-and-shoulders band. */
  offBody?: number | null;
  offBodyUpper?: number | null;
  edges: { top: boolean; bottom: boolean; left: boolean; right: boolean };
}

export interface HelperResult {
  id: string;
  ok: boolean;
  error?: string;
  width?: number;
  height?: number;
  hasAlpha?: boolean;
  faces?: HelperFace[];
  poses?: HelperPose[];
  subject?: { face: number | null; pose: number | null };
  sharpness?: number | null;
  mask?: HelperMask | null;
}

export interface HelperReport {
  helper?: string;
  mediapipe?: string;
  segmenter?: string;
  error?: string;
  results?: HelperResult[];
}

/** BlazePose landmark indices used by the classifier. */
export const LM = {
  nose: 0,
  leftEar: 7,
  rightEar: 8,
  leftShoulder: 11,
  rightShoulder: 12,
  leftElbow: 13,
  rightElbow: 14,
  leftWrist: 15,
  rightWrist: 16,
  leftHip: 23,
  rightHip: 24,
  leftKnee: 25,
  rightKnee: 26,
  leftAnkle: 27,
  rightAnkle: 28,
} as const;
