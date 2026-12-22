# poster-worker

The off-device half of the Homefield poster engine. It runs on a home computer (or a small server), reads
upcoming fixtures from ESPN's public endpoints, and writes a JSON manifest plus WebP **plates**: text-free,
people-free background artwork. HomefieldTV (Android TV) and Homefield phone download the manifest and draw
the real player photos, crests, names, scores and dates natively on top of the plates.

The wire format shared with the apps (themes, aspect ratios, safe zones, manifest shape, cache keys, plate
sizes, the kit clash rule, pose cut-outs) is [CONTRACT.md](CONTRACT.md).

```
ESPN scoreboard / rosters / standings / news
  -> fixtures in the window (24-72 h) -> kits (season registry, clash rule) -> athletes (counts per look)
  -> people-free prompt per look -> image provider -> WebP plates (TV + phone sizes, content-addressed)
  -> real photos of each athlete -> MediaPipe pose analysis -> alpha cut-outs (poses/)
  -> posters_manifest.json (merged, cached, pruned 7 days after kick-off)
```

## The rule: image models never draw people

Plates never contain people, faces, bodies, silhouettes, close-up crowds, text, letters, numbers, logos, crests,
badges, watermarks or sponsor marks. Every compiled prompt describes an **empty set** (colour fields, light,
texture, the venue at night, the split sofa, a generic trophy-like object described by its shape, beams,
chevrons, bokeh, shards, and the darker clean space where the app will place the portraits) and ends with a
global lock that forbids text and people outright. Prompts never contain athlete names, team names, appearance
cues or kit wording, and the tests check every look for that.

Players only ever appear as **real photos**, cut out by the worker with the photo's own pixels and composited
by the apps. Nothing here generates, edits, retouches, upscales or recognises a face: identity comes from ESPN's
athlete id and photo captions only. Cut-outs and athlete photos are never sent to an image model, not even as
references.

## Quick start

Node 22 or newer.

```sh
cd poster-worker
npm install
npm test                                              # offline, no keys
npm run posters -- dry-run --input=test/fixtures/*.json   # compiled contexts + prompts, no network
npm run posters -- generate-upcoming --hours=48 --leagues=PL,UCL --out=./out
```

With no settings the image provider is `procedural`: it draws each look as a people-free SVG (gradients,
chevrons, bokeh, beams, shards, grain) and rasterises it with sharp. It needs no key and is enough to run the
whole pipeline, and the apps, end to end.

## Commands

| Command | What it does |
|---|---|
| `generate-upcoming --hours=48 --themes=all\|A,B --sports=football,nba,nfl,f1,mma,tennis --leagues=PL,UCL --out=./out [--dry-run] [--poses=auto\|on\|off]` | Fixtures starting within `--hours` (and live ones) for the chosen competitions, every look that fits the sport. `--dry-run` resolves and compiles without generating or writing. |
| `generate-goal-popups --competitions=PL,UCL,LALIGA,FACUP,SERIEA,BUNDESLIGA` | The competition-wide 16:9 goal pop-up: six players from six clubs, generated once per competition and season. |
| `dry-run --input=test/fixtures/*.json [--out-dir=dry-run] [--render] [--quiet]` | Offline: runs recorded ESPN responses through the resolvers and the compiler, prints the prompts and writes `dry-run/<bundle>.json`. `--render` also draws procedural previews into `dry-run/renders/` (not committed). |
| `serve --port=8790 [--every=6h] [generate-upcoming options]` | Serves the out folder read-only on the home network, optionally regenerating on a schedule, with a token-protected webhook. |
| `seed-kits --leagues=PL,UCL,NBA [--force]` | Writes ESPN team colours into `kits/<season>.json`; entries you edited by hand are kept. |
| `check-poses` | Is the MediaPipe pose helper ready? |

Competition codes: `PL` (eng.1), `UCL` (uefa.champions), `UEL` (uefa.europa), `UECL` (uefa.europa.conf),
`LALIGA` (esp.1), `SERIEA` (ita.1), `BUNDESLIGA` (ger.1), `LIGUE1` (fra.1), `FACUP` (eng.fa), `EFL`
(eng.league_cup), `NBA`, `NFL`, `F1`, `UFC`, `ATP`, `WTA`.

## Image providers and keys

| `POSTER_IMAGE_PROVIDER` | Needs | Model setting |
|---|---|---|
| `procedural` (default) | nothing | |
| `gemini` | `GEMINI_API_KEY` | `POSTER_GEMINI_MODEL`, default `gemini-3-pro-image-preview` |
| `openai` | `OPENAI_API_KEY` | `POSTER_OPENAI_MODEL`, default `gpt-image-1` |
| `none` | nothing | no plates: the apps draw their own procedural plate |

Keys are read from the environment only. Never write them into a file in this folder, the repo, a crontab or
a systemd unit, and never paste them into an issue or a log. Set one for the current shell session:

```sh
read -rs GEMINI_API_KEY && export GEMINI_API_KEY      # type or paste the key; nothing is echoed
POSTER_IMAGE_PROVIDER=gemini npm run posters -- generate-upcoming --hours=48 --leagues=PL
```

or fetch it from your system keychain at run time, so that only the lookup command is ever written down:

```sh
# Linux (libsecret), once:  secret-tool store --label="Gemini key" service gemini-api
GEMINI_API_KEY="$(secret-tool lookup service gemini-api)" POSTER_IMAGE_PROVIDER=gemini npm run posters -- generate-upcoming
# macOS, once:  security add-generic-password -s gemini-api -a "$USER" -w
GEMINI_API_KEY="$(security find-generic-password -s gemini-api -w)" POSTER_IMAGE_PROVIDER=gemini npm run posters -- generate-upcoming
```

The worker never prints keys: they travel in a request header, and error messages are redacted. Every
provider call goes through the same guard: at most `POSTER_CONCURRENCY` (default 2) at a time, up to 4 tries
with exponential backoff on 429, 5xx and network errors, and a post-check that refuses an image that is too
small (under 64 KB, `POSTER_MIN_BYTES`) or fully black. OpenAI images are made at the nearest supported size
and cover-cropped to the exact aspect. Every plate is then written as WebP q82 at the contract's TV and phone
sizes, under a content address (`plates/<sha256>.tv.webp`), so fixtures with the same colours and venue share
one plate and a regenerated manifest never asks the provider twice for the same prompt.

## Serve on the home network

```sh
npm run posters -- serve --port=8790 --out=./out --every=6h --hours=72 --leagues=PL,UCL,NBA
```

It prints the manifest URL to type into HomefieldTV and Homefield phone, for example
`http://192.168.1.50:8790/posters_manifest.json` (your computer's address on the home network). Plates and
pose cut-outs are fetched relative to that URL. The server is read-only (GET, HEAD and CORS preflight;
anything else is refused), serves only `.json`, `.webp`, `.png` and `.jpg` files, never anything under a dot
folder such as `.cache/`, and sends `no-cache` for the manifest, `immutable` for plates and `private` for
pose cut-outs. Keep the port on the home network: do not forward it from your router.

`--every=6h` (at least `15m`) runs `generate-upcoming` at start and then on that schedule, one run at a time.

### Webhook: regenerate one fixture now

`POST /hooks/fixture` with `{"league": "PL", "fixtureId": "<ESPN event id>"}` regenerates that fixture (for
example when the line-ups are published). It needs the header `x-poster-token` equal to the environment
variable `POSTER_WEBHOOK_TOKEN`, and is refused (503) while that variable is unset. Add `?wait=1` to wait for
the result.

```sh
read -rs POSTER_WEBHOOK_TOKEN && export POSTER_WEBHOOK_TOKEN
npm run posters -- serve --port=8790
# from another shell on the same network, with the token in its environment too:
curl -X POST "http://192.168.1.50:8790/hooks/fixture?wait=1" \
  -H "x-poster-token: $POSTER_WEBHOOK_TOKEN" -H "content-type: application/json" \
  -d '{"league":"PL","fixtureId":"761001"}'
```

## Buckets: AWS S3, Cloudflare R2, Google Cloud Storage

Set `POSTER_S3_BUCKET` and the worker uploads the manifest and plates there instead of `--out` (hand-written
AWS Signature V4, no SDK). The access key id and secret are keys: environment only, as above.

| Variable | AWS S3 | Cloudflare R2 | Google Cloud Storage / Firebase Storage |
|---|---|---|---|
| `POSTER_S3_ENDPOINT` | `https://s3.<region>.amazonaws.com` | `https://<account id>.r2.cloudflarestorage.com` | `https://storage.googleapis.com` |
| `POSTER_S3_REGION` | the bucket's region | `auto` | `auto` |
| `POSTER_S3_BUCKET` | bucket name | bucket name | bucket name |
| `POSTER_S3_ACCESS_KEY_ID`, `POSTER_S3_SECRET_ACCESS_KEY` | IAM access key | R2 API token (S3) | HMAC key (Cloud Storage settings, Interoperability) |
| `POSTER_PUBLIC_BASE_URL` | optional CDN or website URL | the bucket's public `r2.dev` or custom domain | `https://storage.googleapis.com/<bucket>` |

Plates may be public. **Pose cut-outs may not**: they are derived from news photos. With a bucket, the worker
keeps them on the home network instead: run `serve` on the same out folder and set `POSTER_POSES_BASE_URL` to
its address (for example `http://192.168.1.50:8790`), and the manifest points the apps there for poses. Without
`POSTER_POSES_BASE_URL` the pose stage is skipped when a bucket is used. Never put `poses/` in a public bucket.

## Pose cut-outs (real photos)

For each resolved athlete the worker looks for REAL photos in the pose each look needs (CONTRACT.md, "Pose
cut-outs"): the ESPN headshot, plus ESPN-hosted news photos from this season whose caption names him first
as his club's player. It skips Getty and other stock sites, video thumbnails, watermarked or unclear images
(when unsure, skip), group photos and back views. A small Python helper, [py/poses.py](py/poses.py), measures
each photo with MediaPipe (face landmarks and head turn, body landmarks, a segmentation mask of that one
player) and the worker keeps a cut-out only when it passes the quality gates: one prominent face, large and
sharp enough, one clean mask with no neighbour merged in, not cut off where the crop needs the body. Cut-outs
keep the photo's pixels and add alpha; they are never upscaled, and a mirrored copy is made only of a
head-and-neck crop, so no lettering is ever flipped.

Set it up once (Linux; MediaPipe needs the EGL and GLES libraries):

```sh
sudo apt-get install -y libegl1 libgles2
python3 -m venv py/.venv && py/.venv/bin/pip install -r py/requirements.txt
npm run posters -- check-poses
```

The worker uses `py/.venv` when it exists (or `POSTER_PYTHON`), runs the helper isolated (`python3 -I`), and
downloads the MediaPipe models on first use from `storage.googleapis.com/mediapipe-models` into
`~/.cache/homefield-poster-worker/mediapipe` (or `POSTER_MODEL_DIR`); they are not committed. Without the helper,
`--poses=auto` (the default) skips this stage and the apps use the plain headshot; `--poses=on` makes a missing
helper an error. Photos, masks and measurements are cached under `<out>/.cache/`, which is never served.

Pose cut-outs come from news photos, so they are for your own screens at home: keep them on the home network
or in a private bucket, never in a public one, and do not republish them.

## Kits and colours

- `kits/<season>.json` (`2026-27.json` for football and the NBA, `2026.json` for the NFL): `"<sport>/<ESPN team
  id>" -> {home, away?, third?}`, each `{primaryHex, secondaryHex?, colorName?, manufacturer?, description?}`.
  Seeded from ESPN's team colours (home = `color`, away = `alternateColor`) with `seed-kits`; edit any entry by
  hand, it is kept on the next seed. A team missing from the file falls back to ESPN's colours at run time.
  Without a description the manifest says "<colour> kit with <trim> trim". Kit words go to the manifest only,
  never into a prompt.
- `kits/f1-constructors.json`: ESPN constructor id -> livery colours, from ESPN's constructor standings.
- Optional `kits/fighters.json` (`{"red": "#C8102E", "blue": "#0A3D91", "fighters": {"<ESPN id>": {"primaryHex":
  ...}}}`) and `kits/tennis.json` (`{"players": {...}, "nations": {"ESP": {...}}, "neutral": {"a": ..., "b": ...}}`).

The kit clash rule is CIEDE2000 between the two home kits: under 28 the away side changes to its away kit, then
its third kit, else whichever is furthest from the home kit.

## Manifest and cache

`posters_manifest.json` is read, merged and written atomically on each run. A theme is skipped when its cache key
(`{season}_{theme}_{sport}_{fixtureId}_{homeKitId}_{awayKitId}_{athleteHash}_{promptVersion}`) is unchanged and
its plates exist, so a run only asks the provider for new fixtures, changed kits, changed line-ups or a new
`PROMPT_VERSION`. Fixtures are pruned 7 days after kick-off. A theme whose generation failed keeps its previous
plate; a theme without plate URLs tells the apps to draw their procedural plate.

## Run it on a schedule

Either keep `serve --every=6h` running, or use cron with the procedural provider (no key):

```cron
# every 3 hours, at minute 17
17 */3 * * * cd /home/me/homefield/poster-worker && npm run --silent posters -- generate-upcoming --hours=72 --leagues=PL,UCL,NBA --out=/home/me/homefield/posters >> /home/me/homefield/posters.log 2>&1
# Sunday 04:41: the season's goal pop-ups
41 4 * * 0 cd /home/me/homefield/poster-worker && npm run --silent posters -- generate-goal-popups --out=/home/me/homefield/posters >> /home/me/homefield/posters.log 2>&1
```

With Gemini or OpenAI, put only a keychain lookup in the crontab line (see above), never the key.

## Development

```sh
npm run typecheck
npm test
```

Tests run offline with recorded ESPN responses (`test/fixtures/`, team ids and colours are ESPN's, every athlete
and coach is fictional). They cover the kit clash and colour science (including the published CIEDE2000 test
vector), athlete selection (no managers or staff, injured players out, counts per look, six clubs for the goal
pop-up, the goal-scorer swap), prompt guardrails for every look, cache keys, manifest merge and prune, the
SigV4 signer against AWS's published examples, the image adapters, the server, the pose rules, and a scan that
proves no athlete, team or venue name is written anywhere in `src/` or `py/`. One integration test runs the real
pose helper when MediaPipe and its models are installed (`POSTER_PYTHON`, `POSTER_MODEL_DIR`).

After changing the resolvers or the compiler, regenerate the committed dry run and check it in:

```sh
npm run posters -- dry-run --input=test/fixtures/*.json --quiet
```

| Path | What it is |
|---|---|
| `src/resolve/` | competitions, fixtures, kits and athletes from ESPN |
| `src/prompt/compiler.ts` | one people-free prompt builder per look, the global lock, `PROMPT_VERSION` |
| `src/gen/` | Gemini, OpenAI and procedural adapters behind one guard |
| `src/image/output.ts` | WebP plates at the contract sizes |
| `src/poses/`, `py/poses.py` | real-photo pose cut-outs |
| `src/store/` | local folder and S3-compatible storage (SigV4) |
| `src/manifest.ts`, `src/pipeline.ts` | manifest, cache keys and the run itself |
| `src/serve.ts`, `src/cli.ts` | the LAN server and the command line |
| `kits/` | season kit registry and F1 liveries |
| `dry-run/*.json` | the committed offline dry run of `test/fixtures/` |
