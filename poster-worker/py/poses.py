#!/usr/bin/env python3
"""poster-worker pose helper: measures REAL photos of one athlete. It never draws, edits, upscales or
recognises a person.

Run it isolated, as the worker does:
  python3 -I py/poses.py --models DIR [--download]   < request.json   > report.json
  python3 -I py/poses.py --models DIR --download-only
  python3 -I py/poses.py --models DIR --check

Request: {"images": [{"id": "ab12", "path": "/abs/photo.jpg"}], "maskDir": "/abs/masks"}
Report:  {"helper": "poses-2", "mediapipe": "x.y.z", "results": [ ...one per image... ]}

Per photo it reports the faces (box, eyes, head turn from the facial transformation matrix, the jawOpen
blendshape), the body landmarks (PoseLandmarker), the face sharpness, and writes a soft mask PNG of the ONE
main subject (InteractiveSegmenter on the torso, limited to that person's own pose mask), with the numbers
the worker uses to refuse merged or broken masks. Who is in the photo comes from the caption, never from the
face: nothing here identifies anyone, and no face data is kept beyond these geometric measurements.

Models are downloaded once from storage.googleapis.com/mediapipe-models into --models (not committed).
"""
from __future__ import annotations

import argparse
import json
import math
import os
import sys
import urllib.request
from collections import deque

HELPER_VERSION = "poses-2"
MODEL_BASE = "https://storage.googleapis.com/mediapipe-models/"
MODELS = {
    "face": ("face_landmarker.task", MODEL_BASE + "face_landmarker/face_landmarker/float16/1/face_landmarker.task"),
    "pose": ("pose_landmarker_heavy.task",
             MODEL_BASE + "pose_landmarker/pose_landmarker_heavy/float16/1/pose_landmarker_heavy.task"),
    "touch": ("magic_touch.tflite", MODEL_BASE + "interactive_segmenter/magic_touch/float32/1/magic_touch.tflite"),
    "person": ("selfie_multiclass_256x256.tflite",
               MODEL_BASE + "image_segmenter/selfie_multiclass_256x256/float32/1/selfie_multiclass_256x256.tflite"),
}

# Pose landmark indices (BlazePose 33).
NOSE, L_EAR, R_EAR = 0, 7, 8
L_SH, R_SH, L_HIP, R_HIP = 11, 12, 23, 24


def default_model_dir() -> str:
    env = os.environ.get("POSTER_MODEL_DIR")
    if env:
        return env
    base = os.environ.get("XDG_CACHE_HOME") or os.path.join(os.path.expanduser("~"), ".cache")
    return os.path.join(base, "homefield-poster-worker", "mediapipe")


def ensure_models(model_dir: str, download: bool) -> dict:
    os.makedirs(model_dir, exist_ok=True)
    paths = {}
    for key, (name, url) in MODELS.items():
        path = os.path.join(model_dir, name)
        if not os.path.exists(path) or os.path.getsize(path) < 1024:
            if not download:
                raise RuntimeError(f"model {name} is missing in {model_dir}; run once with --download")
            tmp = path + ".part"
            with urllib.request.urlopen(url, timeout=180) as resp, open(tmp, "wb") as out:
                while True:
                    chunk = resp.read(1 << 20)
                    if not chunk:
                        break
                    out.write(chunk)
            if os.path.getsize(tmp) < 1024:
                raise RuntimeError(f"download of {name} looks broken")
            os.replace(tmp, path)
        paths[key] = path
    return paths


class Analyser:
    def __init__(self, paths: dict):
        import mediapipe as mp
        from mediapipe.tasks.python import BaseOptions
        from mediapipe.tasks.python import vision

        self.mp = mp
        self.vision = vision
        self.version = getattr(mp, "__version__", "?")
        self.face = vision.FaceLandmarker.create_from_options(vision.FaceLandmarkerOptions(
            base_options=BaseOptions(model_asset_path=paths["face"]), num_faces=4,
            min_face_detection_confidence=0.5, output_face_blendshapes=True,
            output_facial_transformation_matrixes=True))
        self.pose = vision.PoseLandmarker.create_from_options(vision.PoseLandmarkerOptions(
            base_options=BaseOptions(model_asset_path=paths["pose"]), num_poses=3,
            min_pose_detection_confidence=0.5, output_segmentation_masks=True))
        # magic_touch needs the keypoint API of mediapipe 0.10.x; 1.x wants a task bundle that is not published,
        # so with 1.x the cut-out comes from the person segmenter limited to the subject's own pose mask.
        self.touch = None
        if hasattr(vision, "InteractiveSegmenterRegionOfInterest"):
            self.touch = vision.InteractiveSegmenter.create_from_options(vision.InteractiveSegmenterOptions(
                base_options=BaseOptions(model_asset_path=paths["touch"]), output_confidence_masks=True,
                output_category_mask=False))
        self.person = vision.ImageSegmenter.create_from_options(vision.ImageSegmenterOptions(
            base_options=BaseOptions(model_asset_path=paths["person"]), output_confidence_masks=True,
            output_category_mask=False))

    # ---------------------------------------------------------------- image
    @staticmethod
    def load(path: str):
        import numpy as np
        from PIL import Image, ImageOps

        im = ImageOps.exif_transpose(Image.open(path))
        alpha = None
        if im.mode in ("RGBA", "LA", "PA") or (im.mode == "P" and "transparency" in im.info):
            rgba = im.convert("RGBA")
            a = np.asarray(rgba.getchannel("A"), dtype=np.uint8)
            if (a < 250).mean() > 0.05:  # a real cut-out, not an opaque PNG
                alpha = a
            grey = Image.new("RGBA", rgba.size, (128, 128, 128, 255))
            grey.alpha_composite(rgba)
            rgb = grey.convert("RGB")
        else:
            rgb = im.convert("RGB")
        arr = np.asarray(rgb, dtype=np.uint8)
        # MediaPipe 0.10.x aborts the whole process when it reads back a float mask whose rows are padded
        # (a width that is not a multiple of 4), so drop up to 3 columns on the right. Coordinates from the
        # left stay those of the original photo; the report gives the width that was measured.
        W = arr.shape[1]
        if W % 4 and W > 4:
            arr = arr[:, : W - W % 4]
            if alpha is not None:
                alpha = np.ascontiguousarray(alpha[:, : W - W % 4])
        return np.ascontiguousarray(arr), alpha

    # ---------------------------------------------------------------- faces
    def faces(self, rgb, crop=None) -> list:
        """Faces in full-image pixels. With crop=(x0, y0, x1, y1) the face model runs on that head region
        enlarged to 512 px (for analysis only: small faces in action photos are found this way)."""
        import numpy as np

        H, W = rgb.shape[:2]
        if crop is None:
            ox, oy, sx, sy = 0.0, 0.0, float(W), float(H)
            data = rgb
        else:
            x0, y0, x1, y1 = crop
            ox, oy, sx, sy = float(x0), float(y0), float(x1 - x0), float(y1 - y0)
            f = 512.0 / max(sx, sy)
            data = np.ascontiguousarray(resize(rgb[y0:y1, x0:x1], max(8, int(sx * f)), max(8, int(sy * f))))
        res = self.face.detect(self.mp.Image(image_format=self.mp.ImageFormat.SRGB, data=data))
        out = []
        mats = res.facial_transformation_matrixes or []
        blends = res.face_blendshapes or []
        for i, lms in enumerate(res.face_landmarks or []):
            xs = np.array([p.x for p in lms], dtype=np.float64) * sx + ox
            ys = np.array([p.y for p in lms], dtype=np.float64) * sy + oy
            if len(lms) >= 478:
                r_eye, l_eye = (xs[468], ys[468]), (xs[473], ys[473])
            else:
                r_eye = ((xs[33] + xs[133]) / 2, (ys[33] + ys[133]) / 2)
                l_eye = ((xs[362] + xs[263]) / 2, (ys[362] + ys[263]) / 2)
            mid = ((r_eye[0] + l_eye[0]) / 2, (r_eye[1] + l_eye[1]) / 2)
            dist = math.hypot(l_eye[0] - r_eye[0], l_eye[1] - r_eye[1])
            cheek_mid = (xs[234] + xs[454]) / 2
            half = max(abs(xs[454] - xs[234]) / 2, 1.0)
            nose_offset = float((xs[1] - cheek_mid) / half)  # > 0: the nose points to the image's right
            yaw = pitch = roll = None
            if i < len(mats):
                m = np.asarray(mats[i], dtype=np.float64)[:3, :3]
                u, _, vt = np.linalg.svd(m)
                r = u @ vt  # pure rotation
                yaw = math.degrees(math.atan2(r[0, 2], r[2, 2]))
                pitch = math.degrees(math.asin(max(-1.0, min(1.0, -r[1, 2]))))
                roll = math.degrees(math.atan2(r[1, 0], r[1, 1]))
            scores = {c.category_name: float(c.score) for c in blends[i]} if i < len(blends) else {}
            out.append({
                "box": [round(float(xs.min()), 1), round(float(ys.min()), 1), round(float(xs.max()), 1),
                        round(float(ys.max()), 1)],
                "eyes": [round(mid[0], 1), round(mid[1], 1), round(dist, 1)],
                "chin": [round(float(xs[152]), 1), round(float(ys[152]), 1)],
                "noseOffset": round(nose_offset, 3),
                "yaw": None if yaw is None else round(yaw, 1),
                "pitch": None if pitch is None else round(pitch, 1),
                "roll": None if roll is None else round(roll, 1),
                "jawOpen": round(scores.get("jawOpen", 0.0), 3),
                "smile": round((scores.get("mouthSmileLeft", 0.0) + scores.get("mouthSmileRight", 0.0)) / 2, 3),
                "found": "image" if crop is None else "head",
            })
        out.sort(key=lambda f: -(f["box"][3] - f["box"][1]))
        return out

    # ---------------------------------------------------------------- poses
    def poses(self, image, W: int, H: int):
        import numpy as np

        res = self.pose.detect(image)
        poses, masks = [], []
        for i, lms in enumerate(res.pose_landmarks or []):
            pts = [[round(float(p.x), 4), round(float(p.y), 4),
                    round(float(p.visibility if p.visibility is not None else 0.0), 3)] for p in lms]
            vis = [(p[0] * W, p[1] * H) for p in pts if p[2] >= 0.3]
            if not vis:
                continue
            bx = [min(v[0] for v in vis), min(v[1] for v in vis), max(v[0] for v in vis), max(v[1] for v in vis)]
            bx = [max(0.0, bx[0]), max(0.0, bx[1]), min(float(W), bx[2]), min(float(H), bx[3])]
            mask = None
            if res.segmentation_masks and i < len(res.segmentation_masks):
                mask = np.asarray(res.segmentation_masks[i].numpy_view(), dtype=np.float32).copy()
                if mask.ndim == 3:
                    mask = mask[:, :, 0]
            poses.append({"landmarks": pts, "box": [round(v, 1) for v in bx]})
            masks.append(mask)
        order = sorted(range(len(poses)), key=lambda k: -(poses[k]["box"][3] - poses[k]["box"][1]))
        return [poses[k] for k in order], [masks[k] for k in order]

    # ---------------------------------------------------------------- masks
    def touch_mask(self, image, points: list):
        """Union of the magic_touch masks for each point (face, neck, chest) on the subject."""
        import numpy as np
        from mediapipe.tasks.python.components.containers import keypoint as keypoint_module

        roi_cls = self.vision.InteractiveSegmenterRegionOfInterest
        union = None
        for x, y in points:
            roi = roi_cls(format=roi_cls.Format.KEYPOINT,
                          keypoint=keypoint_module.NormalizedKeypoint(x=float(x), y=float(y)))
            res = self.touch.segment(image, roi)
            masks = res.confidence_masks or []
            if not masks:
                continue
            arr = np.asarray(masks[-1].numpy_view(), dtype=np.float32)
            if arr.ndim == 3:
                arr = arr[:, :, 0]
            union = arr.copy() if union is None else np.maximum(union, arr)
        return union

    def close(self) -> None:
        for task in (self.face, self.pose, self.touch, self.person):
            if task is not None:
                try:
                    task.close()
                except Exception:
                    pass

    def person_mask(self, image):
        import numpy as np

        res = self.person.segment(image)
        if not res.confidence_masks:
            return None
        bg = np.asarray(res.confidence_masks[0].numpy_view(), dtype=np.float32)
        if bg.ndim == 3:
            bg = bg[:, :, 0]
        return 1.0 - bg


# -------------------------------------------------------------------- numpy helpers
def resize(arr, w: int, h: int, nearest: bool = False):
    import numpy as np
    from PIL import Image

    im = Image.fromarray(arr)
    return np.asarray(im.resize((w, h), Image.NEAREST if nearest else Image.BILINEAR))


def dilate(binary, radius_px: float):
    """Dilate a boolean mask by about radius_px, on a small copy for speed."""
    import numpy as np
    from PIL import Image, ImageFilter

    H, W = binary.shape
    scale = min(1.0, 320.0 / max(H, W))
    w, h = max(1, int(W * scale)), max(1, int(H * scale))
    small = Image.fromarray((binary * 255).astype(np.uint8)).resize((w, h), Image.BILINEAR)
    k = max(3, int(radius_px * scale) * 2 + 1)
    small = small.filter(ImageFilter.MaxFilter(min(k, 31)))
    return np.asarray(small.resize((W, H), Image.BILINEAR)) > 64


def label_components(binary, max_side: int = 160):
    """4-connected components of a boolean mask on a small grid: (labels grid, sizes, scale)."""
    import numpy as np

    H, W = binary.shape
    scale = min(1.0, max_side / max(H, W))
    w, h = max(1, int(W * scale)), max(1, int(H * scale))
    grid = resize((binary * 255).astype(np.uint8), w, h) > 127
    labels = np.zeros((h, w), dtype=np.int32)
    sizes = [0]
    for y in range(h):
        for x in range(w):
            if grid[y, x] and labels[y, x] == 0:
                lab = len(sizes)
                count = 0
                queue = deque([(y, x)])
                labels[y, x] = lab
                while queue:
                    cy, cx = queue.popleft()
                    count += 1
                    for ny, nx in ((cy - 1, cx), (cy + 1, cx), (cy, cx - 1), (cy, cx + 1)):
                        if 0 <= ny < h and 0 <= nx < w and grid[ny, nx] and labels[ny, nx] == 0:
                            labels[ny, nx] = lab
                            queue.append((ny, nx))
                sizes.append(count)
    return labels, sizes, scale


# Bones of one body (BlazePose indices): arms, torso sides and diagonals, hips, legs.
BONES = ((11, 12), (11, 13), (13, 15), (12, 14), (14, 16), (11, 23), (12, 24), (23, 24), (11, 24), (12, 23),
         (23, 25), (25, 27), (24, 26), (26, 28))


def off_body(final, landmarks, face_box) -> tuple[float | None, float | None]:
    """Share of the mask lying farther from THIS player's own skeleton than half a body width: a neighbour
    merged into the mask (often a team-mate seen from behind, whom no face or pose detector finds). Returns
    (whole mask, head-and-shoulders band only)."""
    import numpy as np

    H, W = final.shape
    step = max(1, int(max(H, W) / 320))
    ys, xs = np.mgrid[0:H:step, 0:W:step].astype(np.float32)
    mask = final[0:H:step, 0:W:step]
    if not mask.any():
        return None, None
    pts = {i: (lm[0] * W, lm[1] * H) for i, lm in enumerate(landmarks) if lm[2] >= 0.2}
    if L_SH not in pts or R_SH not in pts:
        return None, None
    mid = lambda a, b: ((a[0] + b[0]) / 2, (a[1] + b[1]) / 2)
    neck = mid(pts[L_SH], pts[R_SH])
    shoulder_w = math.dist(pts[L_SH], pts[R_SH])
    hips = mid(pts[L_HIP], pts[R_HIP]) if L_HIP in pts and R_HIP in pts else None
    torso = math.dist(neck, hips) if hips else 1.4 * shoulder_w
    r = max(0.24 * torso, 0.3 * shoulder_w, 4.0)

    def near(a, b, radius):
        ax, ay = a
        dx, dy = b[0] - ax, b[1] - ay
        L2 = dx * dx + dy * dy
        t = np.clip(((xs - ax) * dx + (ys - ay) * dy) / L2, 0, 1) if L2 > 0 else 0.0
        return (xs - ax - t * dx) ** 2 + (ys - ay - t * dy) ** 2 <= radius * radius

    covered = np.zeros(mask.shape, dtype=bool)
    for a, b in BONES:
        if a in pts and b in pts:
            covered |= near(pts[a], pts[b], r)
    if hips:
        covered |= near(neck, hips, r)
    if face_box:
        fx0, fy0, fx1, fy1 = face_box
        centre = ((fx0 + fx1) / 2, (fy0 + fy1) / 2)
        covered |= near(centre, centre, 1.1 * max(fx1 - fx0, fy1 - fy0))
        covered |= near(centre, neck, r)
    stray = mask & ~covered
    band = ys <= max(pts[L_SH][1], pts[R_SH][1]) + 0.35 * torso
    upper = float((mask & band).sum())
    return (round(float(stray.sum()) / float(mask.sum()), 4),
            round(float((stray & band).sum()) / upper, 4) if upper else None)


def sharpness(rgb, box) -> float | None:
    """Variance of the Laplacian of the face, scaled to 128 px wide."""
    import numpy as np

    H, W = rgb.shape[:2]
    x0, y0, x1, y1 = box
    pad_x, pad_y = (x1 - x0) * 0.1, (y1 - y0) * 0.1
    x0, y0 = int(max(0, x0 - pad_x)), int(max(0, y0 - pad_y))
    x1, y1 = int(min(W, x1 + pad_x)), int(min(H, y1 + pad_y))
    if x1 - x0 < 8 or y1 - y0 < 8:
        return None
    crop = rgb[y0:y1, x0:x1].astype(np.float32)
    gray = (0.299 * crop[:, :, 0] + 0.587 * crop[:, :, 1] + 0.114 * crop[:, :, 2]).astype(np.uint8)
    w = 128
    h = max(8, int(round(gray.shape[0] * w / gray.shape[1])))
    g = resize(gray, w, h).astype(np.float32)
    lap = -4 * g[1:-1, 1:-1] + g[:-2, 1:-1] + g[2:, 1:-1] + g[1:-1, :-2] + g[1:-1, 2:]
    return round(float(lap.var()), 1)


# -------------------------------------------------------------------- per photo
def analyse(an: Analyser, item: dict, mask_dir: str) -> dict:
    import numpy as np
    from PIL import Image

    rgb, alpha = Analyser.load(item["path"])
    H, W = rgb.shape[:2]
    image = an.mp.Image(image_format=an.mp.ImageFormat.SRGB, data=rgb)
    poses, pose_masks = an.poses(image, W, H)
    faces = an.faces(rgb)

    def face_of(pose):
        nx, ny = pose["landmarks"][NOSE][0] * W, pose["landmarks"][NOSE][1] * H
        for k, f in enumerate(faces):
            fx0, fy0, fx1, fy1 = f["box"]
            mx, my = (fx1 - fx0) * 0.3, (fy1 - fy0) * 0.3
            if fx0 - mx <= nx <= fx1 + mx and fy0 - my <= ny <= fy1 + my:
                return k
        return None

    # Small faces in action photos: look again inside each body's head region.
    for p in poses[:3]:
        lm = p["landmarks"]
        if face_of(p) is not None or lm[NOSE][2] < 0.5:
            continue
        span = max(math.hypot((lm[L_EAR][0] - lm[R_EAR][0]) * W, (lm[L_EAR][1] - lm[R_EAR][1]) * H),
                   0.45 * math.hypot((lm[L_SH][0] - lm[R_SH][0]) * W, (lm[L_SH][1] - lm[R_SH][1]) * H), 24.0)
        half = span * 1.6
        cx, cy = lm[NOSE][0] * W, lm[NOSE][1] * H
        box = (int(max(0, cx - half)), int(max(0, cy - half)), int(min(W, cx + half)), int(min(H, cy + half)))
        if box[2] - box[0] < 16 or box[3] - box[1] < 16:
            continue
        found = an.faces(rgb, box)
        if found:
            faces.append(found[0])
    faces.sort(key=lambda f: -(f["box"][3] - f["box"][1]))

    # The subject: the largest face, and the body whose nose lies inside that face.
    face = faces[0] if faces else None
    pose_index = None
    if face is not None:
        for k, p in enumerate(poses):
            if face_of(p) == 0:
                pose_index = k
                break
    elif poses:
        pose_index = 0
    pose = poses[pose_index] if pose_index is not None else None

    # Where to touch: along the spine (neck to torso centre), else just under the chin.
    positive = []
    if pose is not None:
        lm = pose["landmarks"]
        sh = [lm[L_SH], lm[R_SH]]
        hp = [lm[L_HIP], lm[R_HIP]]
        if min(s[2] for s in sh) >= 0.3:
            neck = ((sh[0][0] + sh[1][0]) / 2, (sh[0][1] + sh[1][1]) / 2)
            positive.append(neck)
            if min(h[2] for h in hp) >= 0.3:
                hip = ((hp[0][0] + hp[1][0]) / 2, (hp[0][1] + hp[1][1]) / 2)
                for t in (0.33, 0.66):
                    positive.append((neck[0] + (hip[0] - neck[0]) * t, neck[1] + (hip[1] - neck[1]) * t))
    if face is not None:
        fx0, fy0, fx1, fy1 = face["box"]
        positive.insert(0, (((fx0 + fx1) / 2) / W, ((fy0 + fy1) / 2) / H))
        if len(positive) == 1:
            positive.append((((fx0 + fx1) / 2) / W, min(0.99, (fy1 + (fy1 - fy0) * 0.6) / H)))
    positive = [(min(0.999, max(0.0, x)), min(0.999, max(0.0, y))) for x, y in positive]

    source = None
    soft = None
    outside = 0.0
    overlap = 0.0
    own = pose_masks[pose_index] if pose_index is not None else None
    if alpha is not None:
        soft, source = alpha.astype(np.float32) / 255.0, "alpha"
    elif positive:
        if an.touch is not None:
            soft, source = an.touch_mask(image, positive), "touch"
        if soft is None:
            soft, source = an.person_mask(image), "person"
        if soft is not None and soft.shape != (H, W):
            soft = resize((np.clip(soft, 0, 1) * 255).astype(np.uint8), W, H).astype(np.float32) / 255.0
        if soft is None and own is not None:
            soft, source = own, "pose"
        elif soft is not None and own is not None and own.shape == soft.shape:
            # Keep THAT player only: limit the mask to the subject's own pose mask, and measure how much
            # of the mask lay on somebody or something else (a merged neighbour shows up here).
            allowed = dilate(own > 0.3, 0.015 * math.hypot(W, H))
            total = float((soft > 0.5).sum())
            outside = float(((soft > 0.5) & ~allowed).sum()) / total if total else 0.0
            soft = soft * allowed
    if soft is not None and source != "alpha":
        # Cut out every other detected body where it is stronger than the subject's own.
        total = float((soft > 0.5).sum())
        for k, other in enumerate(pose_masks):
            if k == pose_index or other is None or other.shape != soft.shape:
                continue
            theirs = (other > 0.5) & ((own if own is not None else 0.0) < other)
            overlap = max(overlap, float(((soft > 0.5) & theirs).sum()) / total if total else 0.0)
            soft = soft * ~theirs

    report = {"id": item["id"], "ok": True, "width": W, "height": H, "hasAlpha": alpha is not None,
              "faces": faces, "poses": poses, "subject": {"face": 0 if face else None, "pose": pose_index},
              "sharpness": sharpness(rgb, face["box"]) if face else None, "mask": None}
    if soft is None:
        return report

    binary = soft > 0.5
    area = float(binary.mean())
    labels, sizes, scale = label_components(binary)
    big = sorted((s for s in sizes[1:] if s > 0), reverse=True)
    total = float(sum(big)) or 1.0
    # Keep the component under the subject's anchor (face centre, else the first touch point).
    anchor = positive[0] if positive else (0.5, 0.5)
    ay = min(labels.shape[0] - 1, int(anchor[1] * labels.shape[0]))
    ax = min(labels.shape[1] - 1, int(anchor[0] * labels.shape[1]))
    keep = int(labels[ay, ax]) or (int(np.argmax(sizes)) if len(sizes) > 1 else 0)
    if keep:
        keep_mask = resize(((labels == keep) * 255).astype(np.uint8), W, H, nearest=False) > 0
        soft = soft * keep_mask
    final = soft > 0.5
    if not final.any():
        return report
    ys, xs = np.nonzero(final)
    stray = off_body(final, pose["landmarks"], face["box"] if face else None) if pose is not None else (None, None)
    os.makedirs(mask_dir, exist_ok=True)
    path = os.path.join(mask_dir, f"{item['id']}.png")
    Image.fromarray(np.clip(soft * 255.0, 0, 255).astype(np.uint8), "L").save(path)
    report["mask"] = {
        "path": path, "source": source, "area": round(area, 4),
        "box": [int(xs.min()), int(ys.min()), int(xs.max()) + 1, int(ys.max()) + 1],
        "outside": round(outside, 4), "otherPerson": round(overlap, 4), "components": len([s for s in big if s / total >= 0.02]),
        "offBody": stray[0], "offBodyUpper": stray[1],
        "mainShare": round((sizes[keep] if keep else 0) / total, 4),
        "edges": {"top": bool(final[0].any()), "bottom": bool(final[-1].any()),
                  "left": bool(final[:, 0].any()), "right": bool(final[:, -1].any())},
    }
    return report


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    ap.add_argument("--models", default=default_model_dir())
    ap.add_argument("--download", action="store_true", help="download missing models")
    ap.add_argument("--download-only", action="store_true")
    ap.add_argument("--check", action="store_true", help="report versions and models, analyse nothing")
    args = ap.parse_args()

    real_stdout = os.dup(1)
    os.dup2(2, 1)  # native logs go to stderr; only the JSON report reaches stdout
    try:
        if args.check:
            import mediapipe  # noqa: F401
            import numpy  # noqa: F401
            import PIL  # noqa: F401
            present = {k: os.path.exists(os.path.join(args.models, n)) for k, (n, _) in MODELS.items()}
            report = {"helper": HELPER_VERSION, "mediapipe": getattr(mediapipe, "__version__", "?"),
                      "models": present, "modelDir": args.models}
        else:
            paths = ensure_models(args.models, args.download or args.download_only)
            if args.download_only:
                report = {"helper": HELPER_VERSION, "models": {k: True for k in paths}}
            else:
                request = json.loads(sys.stdin.read() or "{}")
                mask_dir = request.get("maskDir") or os.path.join(args.models, "masks")
                an = Analyser(paths)
                results = []
                try:
                    for item in request.get("images", []):
                        try:
                            results.append(analyse(an, item, mask_dir))
                        except Exception as exc:  # one bad photo never stops the batch
                            results.append({"id": item.get("id"), "ok": False,
                                            "error": f"{type(exc).__name__}: {exc}"})
                finally:
                    an.close()
                report = {"helper": HELPER_VERSION, "mediapipe": an.version,
                          "segmenter": "touch" if an.touch is not None else "person", "results": results}
    except Exception as exc:
        report = {"helper": HELPER_VERSION, "error": f"{type(exc).__name__}: {exc}"}
        code = 2
    else:
        code = 0
    finally:
        sys.stdout.flush()
        os.dup2(real_stdout, 1)
    os.write(1, (json.dumps(report, separators=(",", ":")) + "\n").encode("utf-8"))
    return code


if __name__ == "__main__":
    sys.exit(main())
