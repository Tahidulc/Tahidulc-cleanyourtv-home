# Homefield Matchday

The apps retain the old default. Change Coming up look in the scoreboard menu to one of the nine new choices or Rotate per competition. Both apps use the existing board.comingup_style sync path. For the football broadcast animation, leave Match card on and Card reveal on Fixture poster. Other sports use the same poster renderer on the rails. The existing scoreboard trigger is still football-specific. Ended events continue to leave Coming Up.

## Stadium rivalry

Select Stadium rivalry on the TV or phone. The STADIUM_RIVALRY template uses an 883 by 1152 reference grid. Supply the reviewed artwork at 1766 by 2304 pixels or a larger whole multiple of the grid. Keep the upper 29% clear and leave room between the athletes for three marks. Use a transparent standalone competition symbol for the optional mark. The app supplies the competition name, full team names, local start time, date, crests and score. The pre-match view keeps the channel hidden while retaining the guide binding. The test preview uses rings to measure the crest positions.

## Artwork workflow

The package contains no finished athlete artwork, private credentials or provider subscription. Fallback cards show native graphics, crests and available imagery. Accurate faces, kits, venue photos and competition trophies depend on verified source assets. No generative service runs while browsing.

Run tools/matchday.py with Python 3 and Pillow. The example in tools/fixture.example.json uses placeholder inputs to demonstrate the format. Replace all sample data with verified fixture data before using it. Supply UTC milliseconds for start, verified and expires. Snapshots expire within 24 hours of verification. Use the exact app sport token and event ID. For football use the ESPN game ID. For F1 use the race start timestamp in minutes as in ComingUpPhone. Use short team names, constructor names for motorsport, and surnames for combat. The optional title, city, round, venue and separate badge supply native metadata. Supply verified athlete references and strip descriptions in each roster and kit record. Each side can carry a scheduled strip, a primary, an away and a third. The order in the roster controls who is featured.

```sh
python tools/matchday.py fixture.json
python tools/matchday.py fixture.json --png plate.png --mark emblem.png
python tools/matchday.py fixture.json --png plate.png --mark emblem.png --approve REVIEW_DIGEST
```

The first command emits the prompt. The artwork studio or renderer must supply a clean PNG, at least 1000 pixels wide, with the exact ratio. The second command intentionally stops with a review digest. Inspect the image for correct identity, pose, current kit and a complete absence of lettering, advertising and marks before using the digest in the third command. Omit --mark if using the competition logo provided by the app. The optional mark is a separate transparent PNG. The tool validates metadata and geometry. It does not verify real-world transfers, recognise logos or fetch official assets itself.

Copy the contents of the output matchday directory into each app's getExternalFilesDir(null)/matchday directory on a test device, images first and JSON last. Reopen the row in a fresh app process after replacing packs. No remote uploader is configured. Disk file names contain season, theme, sport, event and both kit IDs. Changing a kit requires a fresh approved plate. There is no pre-rendered score or broadcaster on a plate.

## Device acceptance checks

- Verify both Gradle builds, then test on isolated devices or emulators before any production install. Preserve the signing identity and app data on existing devices.
- Compare all eight looks at TV and phone sizes with approved art, missing art, missing channel, missing badge, long names, 12/24 hour formats, and changes of time zone. Compare the original four available visual families against screenshots. Obtain references for beam, bokeh, diagonal and arena before signing off.
- Check the synced look in both directions. Test guide tuning, reminders, UHD variants and region-specific mapping. Confirm the real overlay changes at half and full time without displaying a stale live channel.
- Profile rapid D-pad changes and repeated phone swipes with Android frame timing and memory tools. Check cold start, cache churn, low memory and background/foreground. There is no measured 60 fps guarantee.
- Exercise short connections, repeated live-window errors, sustained playback, adaptive step changes, rewind, stream switches and failure recovery. Verify timers stop on failure and release.
