# Homefield poster engine: shared contract (worker <-> TV/phone apps)

## Hard rule: the apps never draw or make up a person
The apps never draw, generate or fake a person. The worker's generated artwork ("plates") NEVER
contains people, faces, bodies, silhouettes, crowds in close-up, text, letters, numbers, logos,
crests, badges, watermarks or sponsor marks; its prompts must say so explicitly. On those plates the
players always come from REAL photos (ESPN headshot cut-outs / in-game photos) composited natively by
the apps, and real-photo stylisation (duotone, desaturate, posterise/facets, rim light) is done
natively on the real photo, never by an image model.

The one kind of plate with people in it is a full-art plate: the household's own finished poster
picture with the players already in it and its lettering removed, which the apps show as it is and
put only the words on. Such a plate comes only from the app's own private pack (below), from a
manifest entry marked `"people": true`, or from the sports app's poster service (below), whose posters
are whole pictures that service makes; this repository's worker never makes one, and the apps never
recolour, mirror, stretch or composite anything onto the players in it.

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

### Full-art plates (version 2)
A theme entry may also carry:
- `"people": true`: the picture already shows the players (a full-art plate). The app draws it whole
  and only that look's words over it (no cut-outs, no drawn sofa or wall tint, no kit recolour), the
  same picture before kick-off, at half time, at full time and for goals. Without it (or false) the
  entry is a background only, as in version 1.
- `"w"`, `"h"`: the picture's size in pixels (its shape before it is read).
- `"keep": [x0, y0, x1, y1]`: the part that must stay in sight, as fractions (0..1, x0 < x1, y0 < y1;
  anything else is ignored). The poster takes the picture's own shape where its place allows (the card
  reveal, the in-match Coming up pop-up); a fixed shape (Coming up's panels) crops only outside keep
  plus the look's own words, and shows the picture whole with a soft backdrop when keep is all of it.
  Never stretched, never mirrored.

Top-level `"pairs"` give artwork for two sides whatever the date:
  "pairs": {"football:359-360": {"homeName": "Arsenal", "awayName": "Manchester United",
            "themes": {"SPLIT_GRUNGE_PROFILE": {"tvUrl": "...", "phoneUrl": "...", "people": true,
                                                "w": 1227, "h": 1536, "keep": [0, 0, 1, 1]}}}}
The key is `{sport}:{homeEspnId}-{awayEspnId}` (sport in lower case). The home side is on the left of
the picture, so a pair is never used for the reverse fixture (another key). A fixture's own theme
entry wins over its pair's for the same look.

Look choice with full-art plates: the chosen look's plate when the game has one; else the first look
in the family's order (Studio sofa, split panels, matchday glow, grunge, face-off, six slices, pop art,
chevron, neon, bokeh, arena) that has one; Auto picks among the looks that have one. Only when the
game has none do the photo-built looks follow, in the same order without the Studio sofa (the sofa is
only ever the household's artwork), then Coming up's collage or the card reveal's fixture poster.
A people plate is never handed out as a background (PlateSource).

### The app's own pack
An app built with `overlays/art-private/` (the household's own pictures; listed in .gitignore, never
committed) carries `posters/posters_manifest.json` in its assets, with its pictures beside it (their
addresses relative to it, read from the assets as `asset:///posters/...`, never fetched). It is read
as a manifest and merged under the one at the address set in the board menu: a fixture or pair in
both takes the address's entries, with the pack's for the looks the address has none for.

### The sports app's poster service (its manifest, read as it is)
The household chose (22 December 2026) to show the posters the sports app's poster service makes: whole
pictures with the players in them, made by that service. This repository's worker and the apps still
make none. Its manifest is the one with `"schemaVersion"`, and PosterArt reads it without conversion:
- A fixture's key is `{sport}:{event id}` (`football:740912`). The apps find it by the id after the
  last colon, which is what they ask with (PosterArt.id, PosterArt.fixtureId).
- Every poster look's entry with a `tvUrl` is a full-art plate (people) unless it says
  `"people": false`. `w` and `h` are the TV picture's size and `phoneUrl` serves small posters.
  `thumbUrl`, `aspect`, `dominantColorA/B`, `cacheKey` and `curatedTheme` are not used.
- Its `SCOREBOARD_DIAGONAL_BANNER` (it has `variants`, no picture of its own) and its
  `competitionGoalPopups` have the players drawn in. The apps' pop-ups put real photos on a background,
  so both are passed over.
- `competitionId` is read as the league, and a kit's `kitId` of `home`, `away` or `third` as its type.
- A fixture can be listed with nothing drawn for it (`"themes": {}`, since 22 December 2026 every
  fixture of the week is): that is no plate, never an error, and it hides nothing under it (the
  household's own picture for the game, or its pair's, is still found). A fixture usually has its
  `curatedTheme` and the three whole-scene looks (the sofa, the arena duel, the pop art), not every look.
- Its `athletes` come without pictures and are not kept; the top-level `portraits` (each club's cut-out
  photos) is not read. The apps find their own photos.
- The plates must stay free of lettering, with each look's empty areas kept: the apps draw their own
  words over them, the home side on the left.
- The room for the words is asked for, not promised: a plate can come back bright where white words go
  (a white kit under the names) or dark where dark ones go. So these plates are marked as drawn
  (`PosterArt.Plate.drawn`), and the poster measures each one where its look's words sit and lays just
  enough ground under them (`MatchdayPoster.guard`): dark under light words, a pale veil under dark
  ones, deeper under names in their kits' colours. A part that is right already is shown exactly as
  drawn. The household's own pictures are never measured or touched: their words are where the pictures
  had them. The limits come from those pictures (rendered as if drawn, all eight come out unchanged:
  `MatchdayPosterPreviewTest.grounds`, which also draws every look over plates that left no room).

Two ways in:
- Its address set as "Poster artwork" on the phone (`{server}/posters/posters_manifest.json`), synced to
  the TV. Nothing else is needed once that server is live.
- Its output folder copied as it is to `overlays/art-private/posters/service/` (`posters_manifest.json`
  and the pictures at their relative paths; the thumbnails and the `.json` files beside the pictures are
  not needed). It is built into the app as a second pack under the household's own, never committed.

For one look of one game the first of these that exists is shown: the address's entry for the fixture,
the household pack's, the service pack's; then a pair's, in the same order.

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

## Bundled base plates (overlays/assets/posters)
The apps carry a few people-free base plates of their own, used when the manifest has no plate for a
look: the plaster wall and the split leather sofa of EDITORIAL_CHESTERFIELD (sofa_studio.webp, its
shade, highlight and leather layers, and sofa_studio.json, the sofa's place as fractions of the
picture) and the two cracked walls of SPLIT_GRUNGE_PROFILE (wall_peeling_*, wall_plaster_broken_*).
The apps recolour them in the kits each side wears with Canvas blend modes only (PorterDuff
multiply and screen through the shade and highlight layers), cached per fixture and kit pair, off
the main thread. No person is in any of them.
Sources and licence: the three walls (the plaster, the peeling wall, the broken plaster) are Poly
Haven CC0 textures. The sofa is a people-free AI picture from the user's own Canva account, upscaled
4x with Real-ESRGAN.
