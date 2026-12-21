# Matchday artwork

Both Android apps can load approved fixture artwork. Without a configured mirror or a local pack, the apps draw the native fallback. No generation service, roster provider, artwork host or credentials are bundled.

## Studio inputs

Run `python tools/matchday.py fixture.json` with Python 3 and Pillow to prepare the studio prompt. See `tools/test_matchday.py` for the fixture structure. Times are UTC milliseconds. Use the app's exact event ID and sport key, with the same start instant in both apps. Each competing side supplies its active season roster in editorial priority order. Supply the scheduled strip where available, otherwise the primary strip, and verified away and third alternatives.

Each strip needs a current uniformReference and a branding list. Each entry specifies name, placement and reference. Include the real crest, manufacturer, chest and sleeve sponsors, league patches, and applicable helmet, equipment or race-suit marks. Reference the correct season and competition variant. For genuinely unbranded uniforms use an empty list and unbranded set to true. Do not attach sponsor marks to bare skin. Review printed numbers and names against the individual subject references.

A studio must supply the finished PNG. Inspect it at full size against the kit and layout references, including lettering, fabric perspective, visible patches, and which logos should be hidden by the pose. Keep fixture details, free-standing crests, broadcaster and competition graphics out of the photograph. The app draws those. Keep the top 48% of Chesterfield plates clear. A prompt and a digest cannot certify visual accuracy.

Run `python tools/matchday.py fixture.json --png art.png --mark emblem.png --out matchday`. Review the inputs before repeating with the printed approval digest using `--approve`. The separate competition mark is optional. The worker writes the manifest last. Publish the PNGs before the JSON when mirroring a directory. Refresh verified inputs before expiry. The approval is tied to the artwork and fixture, so changing the uniform requires a new review.

## Android delivery

Local packs belong in the app-specific external files directory under `matchday/`. To enable background downloads put a trusted static HTTPS directory URL alone in `matchday/source.txt` there on each device. No redirects, credentials or query parameters are supported. The URL must serve the worker output unchanged. The host receives the requested theme, sport, fixture and asset identifiers. It does not need access to playlists or stream URLs.

The Coming Up rail tries installed files and cached packs first. A miss can request the manifest and content-addressed assets in the background. The app checks start time, expiry, image hashes and reported colours. Remove source.txt to stop future downloads. The Android cache may retain previously fetched artwork until expiry. Clearing the app cache removes downloaded packs. Keep local packs separate from this cache.

## Checks

Run `python -B -m unittest discover -s tools -p test_matchday.py`. In each Android project run `gradle testDebugUnitTest --tests '*Matchday*'`. A real provider, device and fixture feed are needed to check live athlete selection, actual broadcast mappings, visual quality and frame pacing.

## Private studio job queue and origin

Run `python tools/matchday_service.py /path/to/studio --once` for a single scan. Omit `--once` to rescan every minute and listen on loopback port 8765. This process serves approved files only. It does not publish the folder to the internet. For device use, point an HTTPS reverse proxy at this loopback port on a trusted host and set source.txt to the resulting directory URL. Do not expose the working directory itself.

Place one current fixture snapshot per JSON file under `fixtures/`. Omit the theme field to request all nine layouts. Each unique set of visual inputs produces a private `studio/<job>/request.json`. Match scores and channel changes do not affect the job identity. The job changes for new athlete references, a new uniform or a new fixture time.

A studio can return `art.png` and an optional `emblem.png` to the job directory. For automatic rendering, supply `--renderer /absolute/path/to/executable`. The process receives two arguments, the absolute request JSON path and the output PNG path. It runs in a temporary working directory with a 15-minute timeout. The executable is selected by the operator, never by the fixture. After a failed render, correct the problem and clear the job's renderer.failed file to retry. No generation model, subscription or live sports data account is included.

Review each result and put only its printed approval digest in `approved.txt` beside the artwork. The next scan publishes the approved pack locally. New marks or artwork invalidate approval. The origin returns 404 for expired packs and assets whose bytes no longer match the manifest. Remove expired snapshots from the queue and retire obsolete job directories according to your storage policy.

### Running without a studio

Both apps can use their existing Coming Up photo cache without configuring source.txt. The rail reads eye-aligned match photos from memory and queues cold crops on the existing photo worker. Missing photos leave the crest or background in place. Football match cards can also request the roster cut-outs on their background builder. A complete approved fixture plate takes priority. Chesterfield requires a seated composition and never substitutes a headshot for a seated athlete.

These local compositions are fallbacks. A match photo alone cannot confirm that a player faces the requested direction, is wearing the scheduled strip or has exactly the right sponsor marks. The same applies to poses, supporting players and venue scenes. Use reviewed artwork for those guarantees.

### Reusable Chesterfield seats

The studio can assemble Chesterfield posters without an image generation service when a matching library is available. Its request.json lists the two exact names in seats. Store each matching full-height crop in the studio root's seats directory. Use opaque 800 × 2000 RGB PNGs up to 8 MiB each, with identical studio framing, a level floor, the sofa meeting the inner edge and the top 48% reserved for the app. Keep each person inside their own half. The worker combines them at x = 800 without mirroring lettering or rescaling kit details.

The filename identifies the side, sport, season, selected athlete record, kit and branding references. A change in opponent or start time can reuse the same crop. Changing an athlete, kit or sponsor reference requests a different file. Use versioned references when a source changes. Source photos are supplied separately. Never substitute a headshot for a missing seat.

The next scan assembles a draft only if both files are present. A complete art.png already in the job directory takes precedence. If a seat needs correction, update its versioned reference and review the new draft. Check that the couch, floor and lighting align at the seam before approving. The same approval and expiry rules apply to assembled images.

The roster selector accepts the JSON boolean true for active. Use fighter for combat, driver for motorsport and player for team sports and tennis. Duplicate IDs count once. A stale alternate strip cannot override an available current third strip.

## Optional photographic renderer

The off-device worker can send a job to the OpenAI Images edits API. This mode requires Python 3.10+, Pillow, a separate billed API account with gpt-image-2 access, and permission to send the selected photos and fixture metadata. Keep OPENAI_API_KEY in the worker environment only. Never put it in an APK, prompt, fixture, or source.txt.

Use a private studio with a references/ directory containing only approved static PNG, JPEG or WebP inputs. Give each selected athlete a reference filename. Use local filenames for uniformReference, each branding reference and the venueReference for the two stadium layouts. Use unique immutable filenames for new photos or revised sponsor assets. Several placements can cite the same full kit photo. A job accepts up to 16 distinct files and 40 MiB combined. Use plain letters, numbers, underscores, hyphens and dots. URLs and nested paths are rejected.

Start with one fixture and specify its theme. Omitting the theme can request nine billed images. Run the normal scan without a renderer first to inspect the private job. After authorising the cost and inputs, run:

    python tools/matchday_service.py /path/to/studio --once --renderer tools/matchday_render.py

The renderer writes a private candidate only. A failed request leaves renderer.failed in the job folder. Check billing and the failure before clearing that flag for another attempt. Inspect the image, especially sponsor lettering, faces, edges and header clearance. Follow the approval process above before serving it. A public HTTPS mirror and a maintained fixture source remain separate requirements. No API call is made by the offline tests.

## Fixture-specific reference layouts

An optional private studio file styles.json maps each theme enum to one immutable local image filename in references/. The queue selects one guide for the requested theme. A fixture can override this map with styleReferences or disable guides with an empty object. Update the filename when replacing a guide. The configured renderer sends the selected guide along with the photos to the image provider when enabled. Keep approved source material private, outside the published directory and APKs.

The sofa comparison board shows three alternative pairings. Each job produces one 4:5 card, one sofa and one pair of athletes. Review drafts for extra panels and lettering. The diagonal collage uses three athletes on each side. Its top-left home crest, top-right competition emblem, bottom-right away crest and lower-left match details are native overlays. The bronze layout accepts an optional competitionSponsors array of verified display names. The Android footer omits this line when the fixture has no supplied credits. Changing credits alone reuses the artwork.

Run a local preview with no generation or publishing credentials by running python tools/matchday_service.py studio --once after adding fresh verified fixture JSON to studio/fixtures/. The private job description records the guide filename. A new job still requires current player, kit and venue inputs and review before publication.
