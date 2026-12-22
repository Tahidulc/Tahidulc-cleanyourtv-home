# Homefield poster engine: shared contract (worker <-> TV/phone apps)

## Hard rule: no AI people
Generated artwork ("plates") NEVER contains people, faces, bodies, silhouettes, crowds in close-up,
text, letters, numbers, logos, crests, badges, watermarks or sponsor marks. Players always come from
REAL photos (ESPN headshot cut-outs / in-game photos) composited natively by the apps. Prompts must
say so explicitly. Real-photo stylisation (duotone, desaturate, posterise/facets, rim light) is done
natively on the real photo, never by an image model.

## Themes (enum names are the wire format)
| Theme | Aspect | Athletes per side (slots) |
|---|---|---|
| SPLIT_PANEL_CHIAROSCURO | 4:5 | 2 (LEAD + SUPPORT) |
| SPLIT_GRUNGE_PROFILE | 4:5 | 1 |
| MONOCHROME_FACEOFF | 2:3 | 2 |
| EDITORIAL_CHESTERFIELD | 4:5 | 1 |
| WPAP_POP_ART | 4:5 | 4 |
| BROADCAST_CHEVRON | 4:5 | 1 |
| NEON_ENERGY_BEAM | 4:5 | 1 |
| BOKEH_TIERED_COLLAGE | 4:5 | 3 |
| DIAGONAL_SIX_SLICE | 4:5 | 3 |
| ARENA_SPOTLIGHT_DUEL | 4:5 | 1 |
| MATCHDAY_GLOW_SPLIT | 4:5 | 1 |
| SCOREBOARD_DIAGONAL_BANNER | 21:9 | 1 (scoring side swaps to the goal scorer when a photo is ready) |
| SCOREBOARD_TROPHY_GOAL_POPUP | 16:9 | competition-wide: 6 players from 6 DIFFERENT clubs, 1 per club; generated once per competition per season |

## Layout zones (normalised 0..1, x left->right, y top->bottom). Plates keep these clean;
## apps draw players/text there.
- SPLIT_PANEL_CHIAROSCURO: columns of 0.2 width. A0 col1 (0.00-0.20), A1 col2 (0.20-0.40), spine
  (0.40-0.60) EMPTY midnight-navy gradient, B0 col4 (0.60-0.80), B1 col5 (0.80-1.00). Portrait rows
  y 0.04-0.70. Luminous mist band y 0.64-0.73. Night venue aerial y 0.72-1.00. Top edge clean.
- SPLIT_GRUNGE_PROFILE: seam x=0.50. A0 x 0.00-0.50 y 0.04-0.78, B0 x 0.50-1.00 same. Emblem zone
  x 0.40-0.60 y 0.30-0.56. Footer y 0.78-1.00 dark vignette. Corners clean.
- MONOCHROME_FACEOFF (2:3): A0 x -0.08-0.46 y 0.06-0.70, B0 x 0.54-1.08 same (giant heads at edges).
  A1 x 0.20-0.44 y 0.10-0.52, B1 x 0.56-0.80 same (faint, background). Centre corridor x 0.48-0.52
  dark. Lower y 0.70-1.00 shadowed negative space for title + venue.
- EDITORIAL_CHESTERFIELD: plaster wall y 0.00-0.48 EMPTY (header). Sofa y 0.58-0.96 split at x=0.50.
  A0 x 0.06-0.48 y 0.30-0.86 (standing behind the left half; sofa back hides below the waist),
  B0 x 0.52-0.94 same.
- WPAP_POP_ART: A stack x 0.00-0.40 with 4 slots (y 0.16-0.40, 0.30-0.54, 0.44-0.68, 0.58-0.84),
  B stack mirrored x 0.60-1.00. Trophy x 0.38-0.62 y 0.30-0.76. Title wedge y 0.00-0.16 centre.
  Fixture bar y 0.86-1.00.
- BROADCAST_CHEVRON: beam x=0.50. A0 x 0.00-0.50 y 0.06-0.70, B0 x 0.50-1.00 same. Lower y 0.70-1.00
  dark for team-code lockup, LIVE badge, footer.
- NEON_ENERGY_BEAM: beam x=0.50. A0 x 0.02-0.50 y 0.12-0.78, B0 x 0.50-0.98. Top y 0.00-0.12 and
  bottom y 0.78-1.00 clean.
- BOKEH_TIERED_COLLAGE: A0 x 0.00-0.48 y 0.30-0.78 (front), A1 x 0.06-0.38 y 0.16-0.50, A2 x 0.16-0.42
  y 0.04-0.36 (back); B mirrored. Bottom y 0.78-1.00 dark vignette.
- DIAGONAL_SIX_SLICE: 6 slanted slices across the width separated by white diagonal strips; slices
  1-3 side A, 4-6 side B, each slice portrait y 0.04-0.82; pill y 0.84-0.94 centre.
- ARENA_SPOTLIGHT_DUEL: beams centred x 0.28 and x 0.72. A0 x 0.04-0.50 y 0.15-0.82, B0 x 0.50-0.96.
  Top y 0.00-0.15 and floor reflection y 0.82-1.00 clean.
- MATCHDAY_GLOW_SPLIT: dark ground with a soft night stadium interior (stands, floodlights, pitch edge) y 0.25-0.80,
  side-A colour glow from the left, side-B colour glow from the right, darker at the very top. A0 x -0.02-0.54
  y 0.30-1.00 (big portrait facing in), B0 x 0.46-1.02 same. Top y 0.00-0.30 clean for competition logo, the two
  names in kit colours with "V" and the date row. Centre crest stack x 0.42-0.58 y 0.33-0.62 clean.
- SCOREBOARD_DIAGONAL_BANNER (21:9): A colour x 0.00-0.50, B colour x 0.50-1.00, slanted outer wings
  x 0.00-0.10 and 0.90-1.00 (crests clipped there). A0 x 0.12-0.34, B0 x 0.66-0.88 (y 0.00-1.00).
  Centre x 0.35-0.65 clean split gradient for score, clock, scorer ticker, channel badge.
- SCOREBOARD_TROPHY_GOAL_POPUP (16:9): x 0.00-0.48 EMPTY matte black. Golden beam + trophy x 0.60-0.90
  y 0.04-0.44. Six player slots in a rising cluster x 0.50-0.99 y 0.40-1.00.

## Manifest: posters_manifest.json
{
  "version": 1,
  "promptVersion": "p1",
  "generatedAt": "2026-12-21T20:00:00Z",
  "fixtures": {
    "<espnEventId>": {
      "league": "eng.1", "sport": "FOOTBALL", "season": "2026/27",
      "kickoff": "2026-12-26T15:00:00Z", "generatedAt": "...",
      "home": {"id": "359", "name": "Arsenal", "abbr": "ARS"},
      "away": {"id": "360", "name": "Manchester United", "abbr": "MUN"},
      "venue": {"name": "...", "city": "..."},
      "resolvedHomeKit": {"kitId": "359-2026-27-home", "type": "home", "primaryHex": "#EF0107",
                          "secondaryHex": "#FFFFFF", "description": "..."},
      "resolvedAwayKit": {"kitId": "360-2026-27-away", "type": "away", ...},
      "athletes": {"home": [{"id": "espn:123", "fullName": "...", "shortName": "...", "role": "LEAD",
                             "jersey": "7", "photo": "https://a.espncdn.com/..."}], "away": [...]},
      "themes": {"SPLIT_PANEL_CHIAROSCURO": {"tvUrl": "plates/<sha>.tv.webp",
                 "phoneUrl": "plates/<sha>.phone.webp", "dominantColorA": "#..", "dominantColorB": "#..",
                 "cacheKey": "..."}}
    }
  },
  "competitionGoalPopups": {"eng.1": {"tvUrl": "...", "phoneUrl": "...", "cacheKey": "...",
                            "clubs": ["359", "..."]}}
}
URLs may be absolute or relative to the manifest's own URL. A theme entry without tvUrl means "no
plate": apps draw their procedural plate. Apps must treat every field as optional.

## Cache key
{season}_{theme}_{sport}_{fixtureId}_{homeKitId}_{awayKitId}_{athleteHash}_{promptVersion}
season with "/" -> "-" (2026-27); athleteHash = first 10 hex of sha256 of the sorted athlete ids.
Goal pop-ups: {season}_SCOREBOARD_TROPHY_GOAL_POPUP_{sport}_{competitionId}_{clubsHash}_{promptVersion}.
Plate FILES are content-addressed (sha256 of provider+model+aspect+compiled prompt), so fixtures with
the same colours/venue share one plate.

## Plate sizes (WebP q82)
4:5 tv 1080x1350, phone 720x900 | 2:3 tv 1080x1620, phone 720x1080 |
21:9 tv 2048x878, phone 1440x617 | 16:9 tv 1920x1080, phone 1280x720

## Kit clash
CIELAB (D65) CIEDE2000 Delta-E between home team's home kit primary and away team's home kit primary.
deltaE < 28 => away team switches to its away kit; if that also clashes (deltaE < 28 vs the home
primary) => third kit; if no third kit, pick whichever of away/third has the larger deltaE.
F1: constructor livery colours. Boxing/MMA: corners (red #C8102E vs blue #0A3D91) unless a fighter
has a known colour. Tennis: player/nation colours, fallback neutral pair.

## Pose cut-outs (real photos only)
The worker finds REAL photos of each resolved athlete in the pose a look needs and cuts that player out with the
photo's own pixels (alpha from a segmentation mask). No image model is involved: a face is never changed, redrawn,
AI-edited or AI-upscaled, and cut-outs are never sent to an image model as references.
- Sources, current season only: the ESPN headshot (by athlete id) and ESPN news photos whose caption names the
  athlete FIRST as his club's player (ESPN-hosted /photo/ URLs dated from 1 July for football, NBA and NFL seasons,
  from 1 January for F1 and tennis). Never Getty or other stock sites, never video thumbnails, never a watermarked
  photo (when unsure, skip). Identity comes only from ESPN's athlete id or caption, never from face recognition.
- Analysis (worker py/poses.py, MediaPipe): FaceLandmarker yaw and jawOpen; PoseLandmarker for seated, arms raised
  and how much body is visible; InteractiveSegmenter (magic touch on that player's face), else the person
  segmenter, for the mask.
- Gates: one prominent face (a second face >= 70% of its height means two people: skipped); face at least 110 px
  tall for a head crop (96 head and shoulders, 72 waist-up, 48 full body); sharp face (Laplacian variance >= 80);
  one clean mask (<= 6% outside the person, <= 8% shared with another person, main part >= 90%); not cut off by
  the frame where the crop needs the body. No face found (back views, crowds) = skipped.
- Orientation from yaw in degrees, > 0 when the face points to the viewer's right: |yaw| < 15 frontal,
  15-50 threeQuarterLeft/Right, >= 50 profileLeft/Right. Left/Right = where the face points as the viewer sees it.
- Roaring: jawOpen >= 0.4 (waist-up when the body is in frame). Celebrating: a wrist above its shoulder, or arms
  spread wide, waist-up. Seated: knees bent and about level with the hips, full body. Standing: waist-up, |yaw| <= 25.
- Flips: a mirrored cut-out is allowed ONLY for a "head" crop (head and neck, so no lettering shows), to fill a
  missing Left/Right; yaw, eyes and bbox are mirrored with it and "flipped" is true.

Manifest: every athlete entry may carry "poses" (fixtures[id].athletes.home/away[i] and
competitionGoalPopups[league].athletes[i]):
"poses": {
  "frontal": {"url": "poses/espn-123/frontal.webp?v=1a2b3c4d5e", "w": 640, "h": 820, "yaw": 3.2,
              "eyes": [318.5, 240.1, 62.4], "bbox": [250, 150, 140, 180], "flipped": false,
              "crop": "headShoulders", "source": "headshot", "credit": "..."},
  "threeQuarterLeft": {...}, "threeQuarterRight": {...}, "profileLeft": {...}, "profileRight": {...},
  "roaring": {...}, "celebrating": {...}, "seated": {...}, "standing": {...}
}
- url: WebP with alpha, absolute or relative to the manifest's URL; "?v=" changes when the file changes.
- w, h: cut-out size in pixels. eyes: [x, y, distance] = eye midpoint and inter-eye distance; bbox: face box
  [x, y, w, h]. Both in cut-out pixels, after any flip. yaw is already negated when flipped.
- crop: head | headShoulders | waistUp | fullBody. source: headshot | news. credit: ESPN's photo credit, if any.
- Every key is optional. A missing pose means: the next pose the look wants, else the plain ESPN headshot.

Which look wants which pose, best first (side A is on the left, B on the right; "facing in" = A faces right,
B faces left):
| Look | Leads | Supports |
|---|---|---|
| SPLIT_PANEL_CHIAROSCURO | frontal studio headshot | frontal |
| EDITORIAL_CHESTERFIELD | seated full body, else standing waist-up (behind the sofa), else frontal | same |
| MATCHDAY_GLOW_SPLIT | three-quarter facing in (A threeQuarterRight, B threeQuarterLeft), else frontal | same |
| SPLIT_GRUNGE_PROFILE | profile facing OUT (A profileLeft, B profileRight), else three-quarter out, else frontal | same |
| MONOCHROME_FACEOFF | profile facing IN (A profileRight, B profileLeft), else three-quarter in, else frontal | frontal or three-quarter |
| DIAGONAL_SIX_SLICE | celebrating or roaring waist-up, else standing, else frontal | same |
| BROADCAST_CHEVRON, NEON_ENERGY_BEAM | roaring, else frontal torso (standing) | same |
| all other looks | frontal, else standing, else three-quarter | same |

Privacy: pose cut-outs are derived from news photos. Keep them on the home network (the worker's `serve`) or
in a PRIVATE bucket; plates may be public, pose cut-outs may not. They are served with Cache-Control "private".
