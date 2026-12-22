/**
 * Turns the helper's measurements of one REAL photo into pose classes and quality verdicts, and picks the best
 * photo per pose. Pure functions: the tests feed them recorded helper JSON.
 *
 * Gates (a photo is skipped when any fails): a face must be seen (no back views), only one prominent person,
 * a sharp face, one clean mask with no other person merged, the face not cut off by the frame, and enough of the
 * body in frame for the crop a pose needs.
 */
import type { CropKind, HelperFace, HelperResult, Landmark, PhotoSource, PoseKey } from "./types.js";
import { LM } from "./types.js";

export interface PoseGates {
  minSharpness: number;
  maxOutside: number;
  maxOtherPerson: number;
  minMainShare: number;
  /** A second face at least this big (relative height) means two people. */
  rivalFaceRatio: number;
  /** A second body at least this tall (relative) means two people, for crops below the shoulders. */
  rivalBodyRatio: number;
  minFacePx: Record<CropKind, number>;
  frontalMaxYaw: number;
  profileMinYaw: number;
  roaringJaw: number;
  /** Most of the mask that may lie away from the subject's own skeleton for a crop to show that part. */
  maxOffBody: number;
}

export const DEFAULT_GATES: PoseGates = {
  minSharpness: 80,
  maxOutside: 0.06,
  maxOtherPerson: 0.08,
  minMainShare: 0.9,
  rivalFaceRatio: 0.7,
  rivalBodyRatio: 0.8,
  minFacePx: { head: 110, headShoulders: 96, waistUp: 72, fullBody: 48 },
  frontalMaxYaw: 15,
  profileMinYaw: 50,
  roaringJaw: 0.4,
  maxOffBody: 0.05,
};

export interface PhotoInfo {
  id: string;
  url: string;
  path: string;
  source: PhotoSource;
  /** YYYY-MM-DD for news photos. */
  date?: string;
  credit?: string;
}

export type Orientation = "frontal" | "threeQuarterLeft" | "threeQuarterRight" | "profileLeft" | "profileRight";

export interface PhotoAnalysis {
  photo: PhotoInfo;
  usable: boolean;
  reasons: string[];
  width: number;
  height: number;
  face?: HelperFace;
  /** Signed degrees, > 0 when the face points to the viewer's right. */
  yaw: number;
  orientation?: Orientation;
  jawOpen: number;
  armsRaised: boolean;
  armsSpread: boolean;
  seated: boolean;
  crops: CropKind[];
  landmarks?: Landmark[];
  maskPath?: string;
  maskBox?: [number, number, number, number];
  sharpness: number;
}

const CROP_ORDER: CropKind[] = ["head", "headShoulders", "waistUp", "fullBody"];

export function orientationOf(yaw: number, gates: PoseGates = DEFAULT_GATES): Orientation {
  const a = Math.abs(yaw);
  if (a < gates.frontalMaxYaw) return "frontal";
  if (a < gates.profileMinYaw) return yaw > 0 ? "threeQuarterRight" : "threeQuarterLeft";
  return yaw > 0 ? "profileRight" : "profileLeft";
}

/** The face's yaw with its sign checked against where the nose sits between the cheeks. */
export function signedYaw(face: HelperFace): number {
  const y = face.yaw ?? face.noseOffset * 45;
  if (Math.abs(face.noseOffset) >= 0.2 && Math.sign(face.noseOffset) !== Math.sign(y) && y !== 0) return -y;
  return y;
}

function vis(lm: Landmark[] | undefined, i: number, min: number): boolean {
  const p = lm?.[i];
  return !!p && p[2] >= min;
}

function inFrame(lm: Landmark[], i: number, margin = 0.02): boolean {
  const p = lm[i];
  return !!p && p[0] >= 0 && p[0] <= 1 && p[1] >= 0 && p[1] <= 1 - margin;
}

function angle(a: Landmark, b: Landmark, c: Landmark, W: number, H: number): number {
  const v1 = [(a[0] - b[0]) * W, (a[1] - b[1]) * H];
  const v2 = [(c[0] - b[0]) * W, (c[1] - b[1]) * H];
  const dot = v1[0]! * v2[0]! + v1[1]! * v2[1]!;
  const n = Math.hypot(v1[0]!, v1[1]!) * Math.hypot(v2[0]!, v2[1]!);
  return n === 0 ? 180 : (Math.acos(Math.max(-1, Math.min(1, dot / n))) * 180) / Math.PI;
}

export function analysePhoto(photo: PhotoInfo, r: HelperResult, gates: PoseGates = DEFAULT_GATES): PhotoAnalysis {
  const W = r.width ?? 0;
  const H = r.height ?? 0;
  const base: PhotoAnalysis = {
    photo,
    usable: false,
    reasons: [],
    width: W,
    height: H,
    yaw: 0,
    jawOpen: 0,
    armsRaised: false,
    armsSpread: false,
    seated: false,
    crops: [],
    sharpness: r.sharpness ?? 0,
  };
  if (!r.ok) return { ...base, reasons: [`helper: ${r.error ?? "failed"}`] };
  const reasons: string[] = [];
  const faces = r.faces ?? [];
  const face = r.subject?.face != null ? faces[r.subject.face] : undefined;
  if (!face) return { ...base, reasons: ["no face seen (back view, or too small)"] };
  const fh = face.box[3] - face.box[1];
  const rival = faces.find((f) => f !== face && f.box[3] - f.box[1] >= gates.rivalFaceRatio * fh);
  if (rival) reasons.push("two prominent faces: a group photo");
  if ((r.sharpness ?? 0) < gates.minSharpness) reasons.push(`face not sharp (${r.sharpness ?? 0})`);
  if (face.box[0] <= 2 || face.box[1] <= 2 || face.box[2] >= W - 2 || face.box[3] >= H - 2) {
    reasons.push("face cut off by the frame");
  }
  const mask = r.mask;
  if (!mask) reasons.push("no mask");
  else {
    if (mask.outside > gates.maxOutside) reasons.push(`mask spills onto something else (${mask.outside})`);
    if ((mask.otherPerson ?? 0) > gates.maxOtherPerson) reasons.push(`another person overlaps (${mask.otherPerson})`);
    if (mask.mainShare < gates.minMainShare) reasons.push(`mask in pieces (${mask.mainShare})`);
  }

  const yaw = signedYaw(face);
  const lm = r.subject?.pose != null ? r.poses?.[r.subject.pose]?.landmarks : undefined;
  const crops: CropKind[] = ["head"];
  let armsRaised = false;
  let armsSpread = false;
  let seated = false;
  if (lm) {
    const subjectBody = r.poses?.[r.subject?.pose ?? -1];
    const bodyH = subjectBody ? subjectBody.box[3] - subjectBody.box[1] : 0;
    const rivalBody = (r.poses ?? []).some((p) => p !== subjectBody && p.box[3] - p.box[1] >= gates.rivalBodyRatio * bodyH);
    const shoulders = vis(lm, LM.leftShoulder, 0.5) && vis(lm, LM.rightShoulder, 0.5) && inFrame(lm, LM.leftShoulder, 0) && inFrame(lm, LM.rightShoulder, 0);
    const hips = vis(lm, LM.leftHip, 0.5) && vis(lm, LM.rightHip, 0.5) && inFrame(lm, LM.leftHip) && inFrame(lm, LM.rightHip);
    const ankles = vis(lm, LM.leftAnkle, 0.5) && vis(lm, LM.rightAnkle, 0.5) && inFrame(lm, LM.leftAnkle) && inFrame(lm, LM.rightAnkle);
    const knees = vis(lm, LM.leftKnee, 0.6) && vis(lm, LM.rightKnee, 0.6) && inFrame(lm, LM.leftKnee) && inFrame(lm, LM.rightKnee);
    if (shoulders) crops.push("headShoulders");
    if (shoulders && hips && !rivalBody) crops.push("waistUp");
    if (shoulders && hips && (ankles || knees) && !rivalBody) crops.push("fullBody");
    if (shoulders) {
      const sh = [lm[LM.leftShoulder]!, lm[LM.rightShoulder]!];
      const wr = [lm[LM.leftWrist]!, lm[LM.rightWrist]!];
      armsRaised = [0, 1].some((k) => wr[k]![2] >= 0.6 && wr[k]![1] < sh[k]![1] - 0.02 && wr[k]![1] > -0.05);
      if (hips && wr.every((w) => w[2] >= 0.6)) {
        const span = Math.abs(wr[0]![0] - wr[1]![0]) * W;
        const shoulderSpan = Math.abs(sh[0]![0] - sh[1]![0]) * W;
        const hipY = (lm[LM.leftHip]![1] + lm[LM.rightHip]![1]) / 2;
        armsSpread = shoulderSpan > 0 && span >= 2.4 * shoulderSpan && wr.every((w) => w[1] < hipY);
      }
      if (hips && knees) {
        const hipY = (lm[LM.leftHip]![1] + lm[LM.rightHip]![1]) / 2;
        const kneeY = (lm[LM.leftKnee]![1] + lm[LM.rightKnee]![1]) / 2;
        const shY = (sh[0]![1] + sh[1]![1]) / 2;
        const torso = Math.abs(hipY - shY);
        const bent = ankles
          ? Math.min(
              angle(lm[LM.leftHip]!, lm[LM.leftKnee]!, lm[LM.leftAnkle]!, W, H),
              angle(lm[LM.rightHip]!, lm[LM.rightKnee]!, lm[LM.rightAnkle]!, W, H),
            ) < 140
          : true;
        seated = torso > 0 && Math.abs(kneeY - hipY) < 0.45 * torso && bent;
      }
    }
  }
  // A neighbour merged into the mask: keep only the crops that stay clear of it.
  const off = r.mask?.offBody ?? 0;
  const offUpper = r.mask?.offBodyUpper ?? 0;
  for (const c of ["waistUp", "fullBody", "headShoulders"] as const) {
    const bad = c === "headShoulders" ? offUpper > gates.maxOffBody : off > gates.maxOffBody;
    if (bad && crops.includes(c)) crops.splice(crops.indexOf(c), 1);
  }
  const sized = crops.filter((c) => fh >= gates.minFacePx[c]);
  if (sized.length === 0) reasons.push(`face too small (${Math.round(fh)} px)`);
  return {
    ...base,
    usable: reasons.length === 0,
    reasons,
    face,
    yaw,
    orientation: orientationOf(yaw, gates),
    jawOpen: face.jawOpen,
    armsRaised,
    armsSpread,
    seated: seated && sized.includes("fullBody"),
    crops: CROP_ORDER.filter((c) => sized.includes(c)),
    ...(lm ? { landmarks: lm } : {}),
    ...(mask ? { maskPath: mask.path, maskBox: mask.box } : {}),
  };
}

export interface PoseChoice {
  key: PoseKey;
  analysis: PhotoAnalysis;
  crop: CropKind;
  flipped: boolean;
  score: number;
}

const IDEAL_YAW: Partial<Record<PoseKey, number>> = {
  frontal: 0,
  threeQuarterRight: 35,
  threeQuarterLeft: -35,
  profileRight: 75,
  profileLeft: -75,
};

function best(crops: CropKind[], wanted: CropKind[]): CropKind | undefined {
  return wanted.find((c) => crops.includes(c));
}

/** The poses one usable photo can stand for, each with its crop. */
export function posesOf(a: PhotoAnalysis, gates: PoseGates = DEFAULT_GATES): Array<{ key: PoseKey; crop: CropKind }> {
  if (!a.usable || !a.orientation) return [];
  const out: Array<{ key: PoseKey; crop: CropKind }> = [];
  const portrait = best(a.crops, ["headShoulders", "head"]);
  if (portrait) out.push({ key: a.orientation, crop: portrait });
  if (a.jawOpen >= gates.roaringJaw) {
    const c = best(a.crops, ["waistUp", "headShoulders", "head"]);
    if (c) out.push({ key: "roaring", crop: c });
  }
  if ((a.armsRaised || a.armsSpread) && a.crops.includes("waistUp")) out.push({ key: "celebrating", crop: "waistUp" });
  if (a.seated && a.crops.includes("fullBody")) out.push({ key: "seated", crop: "fullBody" });
  if (!a.seated && Math.abs(a.yaw) <= 25 && a.crops.includes("waistUp")) out.push({ key: "standing", crop: "waistUp" });
  return out;
}

export function scorePose(a: PhotoAnalysis, key: PoseKey, now: Date): number {
  const fh = a.face ? a.face.box[3] - a.face.box[1] : 1;
  let s = Math.log2(Math.max(1, fh) / 100) + Math.min(1, a.sharpness / 400);
  const ideal = IDEAL_YAW[key];
  if (ideal !== undefined) s -= Math.abs(a.yaw - ideal) / 30;
  if (a.photo.source === "headshot") s += key === "frontal" ? 3 : 0.5;
  if (key === "roaring") s += 2 * a.jawOpen;
  if (key === "celebrating") s += a.armsRaised ? 1 : 0.5;
  if (a.photo.date) {
    const age = (now.getTime() - Date.parse(`${a.photo.date}T00:00:00Z`)) / 86_400_000;
    s += 0.5 * Math.max(0, 1 - age / 120);
  }
  return Math.round(s * 1000) / 1000;
}

const MIRROR: Partial<Record<PoseKey, PoseKey>> = {
  threeQuarterLeft: "threeQuarterRight",
  threeQuarterRight: "threeQuarterLeft",
  profileLeft: "profileRight",
  profileRight: "profileLeft",
};

/**
 * Best photo per pose. A missing left/right pose may come from its mirror image, but ONLY as a head-and-neck
 * crop (no shirt, so no lettering can show reversed), and it is marked flipped.
 */
export function choosePoses(analyses: PhotoAnalysis[], now: Date, gates: PoseGates = DEFAULT_GATES): Partial<Record<PoseKey, PoseChoice>> {
  const chosen: Partial<Record<PoseKey, PoseChoice>> = {};
  const sorted = [...analyses].sort((x, y) => (x.photo.id < y.photo.id ? -1 : x.photo.id > y.photo.id ? 1 : 0));
  for (const a of sorted) {
    for (const { key, crop } of posesOf(a, gates)) {
      const score = scorePose(a, key, now);
      const cur = chosen[key];
      if (!cur || score > cur.score) chosen[key] = { key, analysis: a, crop, flipped: false, score };
    }
  }
  for (const [key, mirror] of Object.entries(MIRROR) as Array<[PoseKey, PoseKey]>) {
    const src = chosen[mirror];
    if (chosen[key] || !src || src.flipped || !src.analysis.crops.includes("head")) continue;
    chosen[key] = { key, analysis: src.analysis, crop: "head", flipped: true, score: src.score - 0.5 };
  }
  return chosen;
}
