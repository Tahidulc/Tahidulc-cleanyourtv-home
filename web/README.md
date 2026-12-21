# Homefield for web browsers and macOS

Homefield's live TV, guide and player for a computer: a web page served by a small local server, and the same page
in a Mac app. It is a port of the Android TV app in [`../tvapp`](../tvapp) (package `com.gathin.homefieldtv`). This
folder is the **foundation**: sign-in, the channel list, the guide grid, the live player with picture-in-picture and
a Mac mini player. Movies, TV shows, Sports and the rest of the TV app plug into it (see
[Adding a feature](#adding-a-feature) and [Porting map](#porting-map)).

Homefield plays only what your own TV service (IPTV provider) gives you. It has no channels of its own.

## Run it

Needs Node 22 or newer.

```sh
cd web
npm install
npm run start          # builds, then serves http://127.0.0.1:8686/
```

Open <http://127.0.0.1:8686/> and sign in with your provider's details: an **Xtream Codes** server, username and
password, or an **M3U playlist** address with, if you have one, its **XMLTV guide** address (`.xml` or `.xml.gz`).

| Setting | Default | |
|---|---|---|
| `HOMEFIELD_PORT` | `8686` | |
| `HOMEFIELD_HOST` | `127.0.0.1` | `0.0.0.0` opens it to your home network. The proxy then fetches for anyone who can reach it: only on a network you trust. |
| `HOMEFIELD_ALLOWED_HOSTS` | | Extra host names the server answers to (comma-separated), for example the computer's name on your network. |
| `HOMEFIELD_DATA` | `~/.homefield-web` | Where your login, favourites and the guide cache are kept. |

`npm run dev` runs Vite's dev server for the UI (hot reload) against an `npm run serve` running beside it.

### The Mac app

```sh
npm run mac            # dist-mac/Homefield-darwin-arm64.zip (Apple silicon) and -x64.zip (Intel)
```

It runs on Linux or macOS; the first run downloads Electron for macOS. **The app is not signed or notarised.** On the
Mac, unzip it, move Homefield.app to Applications, then **right-click it and choose Open** the first time (or System
Settings → Privacy & Security → Open Anyway). `npm run electron` runs it from the source on any platform.

The Mac app starts the same server inside itself on a free port on 127.0.0.1, so nothing else needs to run.

## Using it

The keyboard is the remote: **arrows** are the D-pad, **Enter** is OK, **Esc** is Back. The mouse works everywhere too.

| Key | |
|---|---|
| Page Up / Page Down (or + / −) | Channel up / down (in the guide: a page of channels) |
| L | The last channel |
| I | The info banner |
| F | Keep or drop a favourite |
| P | Picture-in-picture |
| U | Mute |
| 0–9 | Tune a channel number |
| G, / | The guide, Search |

The top bar has the TV app's tabs in its order: Search, Home, Guide, Movies, TV Shows, Sports, My List, Settings. The
Guide tab has two views, the **Guide** grid and the **Channels** list.

### Picture-in-picture and the mini player

- **In a browser**: press **P** or the **PiP** button on the player. In Chrome and Edge the channel goes into a small
  always-on-top window with its name, what is on, and buttons for channel down/up, mute and back to the tab
  (Document Picture-in-Picture: the very same video moves there, no reconnect). In Safari and Firefox it is the
  video's own picture-in-picture, whose next/previous buttons change channel. Either way you can leave the player,
  use other screens or other apps, and the channel keeps playing; closing the PiP window brings it back. The system's
  media keys (and the Touch Bar / Control Centre) change channel too (Media Session).
- **In the Mac app**: the same PiP, and **Mini** on the player: the window itself becomes a small player, always on
  top, on every Space and over full-screen apps, resizable at 16:9 and draggable anywhere. Hover it for channel
  down/up, mute, back to the full window, and close. It is the same window and the same video, so the channel
  carries on without reconnecting.

A tab playing in the background keeps playing.

## How it fits together

```
web/
  shared/types.ts        the JSON the server and the UI exchange (checked on both sides)
  server/src/            Node, TypeScript, node:http, one dependency (sax)
    main.ts              npm run start: env → startServer
    server.ts            routes, the host/site guard, static files
    library.ts           the source, its channels, the guide (loaded, matched, cached)
    proxy.ts             /proxy and /api/stream: streaming, Range, redirects, HLS rewriting, sealed addresses
    upstream.ts          fetching (timeouts, user agent, gzip by its bytes)
    config.ts            ~/.homefield-web: config.json, prefs.json (mode 600)
    redact.ts            logins taken out of every message
    sources/m3u.ts       M3U, as tvapp engine/M3u.java
    sources/xtream.ts    Xtream Codes, as tvapp engine/Xtream.java and Library.xtream
    sources/xmltv.ts     XMLTV (streamed, windowed), as tvapp engine/Guide.java
    sources/names.ts     channel names matched to guide names (a short tvapp engine/Names.java)
  server/test/           vitest: the parsers, and the server against a made-up provider (fakeProvider.ts)
  app/src/               the UI: TypeScript + Vite, no framework
    main.ts, router.ts   boot, hash routes (#/guide, #/watch/<key>/<group>), the remote's keys
    screens/             one file a screen: signin, home, guide, channels, player, search, settings, placeholder
    data/                api.ts (the server), store.ts (channels, now/next, favourites, recent), epg.ts (the grid's)
    player/              live.ts (one <video>, mpegts.js / hls.js, CH±, last), pip.ts, mini.ts
    ui/                  dom.ts (h()), focus.ts (spatial navigation), keys.ts, topbar.ts, widgets.ts, time.ts
    styles.css           the 07 look: near-black, amber, the white focus pill
  mac/                   Electron: main.cjs (server in-process, the window, the mini player), preload.cjs
  scripts/               package-mac.mjs, screenshots.mjs (a browser check with screenshots)
```

### The server's API

| Route | |
|---|---|
| `GET /api/status` | Signed in? The source's kind and host (never the login), channel and guide counts, errors |
| `POST /api/source` | Sign in: tries the source, keeps it only once its channels load |
| `DELETE /api/source` | Sign out (login and guide cache removed) |
| `POST /api/reload` | Read the channels and guide again |
| `GET /api/channels` | Channels (no stream addresses) and groups in the provider's order |
| `GET /api/nownext` | Now and next on every channel with a guide |
| `POST /api/epg` | `{keys, from, to}` → each channel's programmes in that window |
| `GET/PUT /api/prefs` | Favourites, recent channels, player choices |
| `GET /api/stream/<key>[?alt=1]` | The channel's stream (alt: its HLS when it is a TS channel with one) |
| `GET /proxy?url=…` | Any http(s) address: logos now, posters and sports data later |
| `GET /proxy?s=…` | An address the server sealed (a channel's HLS segments) |

### Playing

A channel's stream goes through the server (`/api/stream/<key>`), so the browser never sees the provider's address
or login. MPEG-TS plays through **mpegts.js**, as the TV app now does; if it fails and the provider also offers HLS
(Xtream), the player falls back to it through **hls.js**. HLS playlists are rewritten so their segments come through
the proxy too, sealed (AES-GCM with a key made at each start) so the login in their paths never reaches the page.
Nothing is remuxed or transcoded: a codec the browser can't decode (some HEVC, AC-3 audio in Chrome) won't play.

### Privacy and safety

- Your login is kept only in `~/.homefield-web/config.json` (folder 700, file 600), never in this repository, never
  logged, never sent to the page. Error messages have logins and query strings taken out.
- The server listens on 127.0.0.1. It refuses requests sent by other web sites (`Sec-Fetch-Site`) and requests for
  other host names (against DNS rebinding), so a web page you visit can't use it as a proxy.
- Tests and fixtures use made-up hosts only (`example.invalid`, `192.168.1.50`, and a fake provider on 127.0.0.1).

### Sports and the scoreboard

The Sports tab, the match centre and a club's page, and the TV app's scoreboard over live TV (its `BoardLayer` with the
graphics of `overlays/java/com/gathin/broadcast/`), drawn in canvases over the video wherever it plays: the player, the
Mac mini player and the picture-in-picture window (a browser's own video PiP can't carry anything over it).

```
shared/sports.ts        the games, the match centre, a club's page and the board's settings, as the UI sees them
server/src/sports/      espn.ts (ESPN's scoreboards, summaries, tables, schedules, rosters; read and cached),
                        matching.ts (a game's channels in the family's list, 4K first; the game on a channel),
                        sky.ts (Sky's guide, as tvapp sports/Channels.java), feed.ts (today), routes.ts
app/src/screens/        sports.ts (#/sports), game.ts (#/game/<league>/<id>), team.ts (#/team/<league>/<id>)
app/src/sports/         overlay.ts (the game on the channel in step with the picture, pop-ups, line-ups, the strip
                        before kick-off, half and full time, Coming up), board.ts (the six stacked looks, Sky Ribbon,
                        Broadcast Bar), gfx.ts (pop-ups, line-ups bar, strip, cards, poster), clock.ts, geometry.ts
                        and colours.ts (pure, tested in app/test), sfx.ts (the TV's own sounds, overlays/src/sfx),
                        panel.ts (the settings: M or Board in the player), cards.ts (Home's row, Search's source)
```

| Route | |
|---|---|
| `GET /api/sports/today` | Today's games across sports, live first, each with the family's channels; Coming up |
| `GET /api/sports/game?league=&id=` | A game's match centre: events, line-ups with ESPN's photos, stats, the table |
| `GET /api/sports/team?league=&id=` | A club's results, fixtures, table and squad |
| `GET /api/sports/channel/<key>` | The game a channel shows now (by its name, its guide or Sky's), and why |
| `GET /api/sports/faces?league=&home=&away=` | A player's ESPN headshot a side, for Coming up's poster |
| `GET/PUT /api/sports/prefs` | The scoreboard's settings (`sports.json`, mode 600) |

Logos and photos are ESPN's, fetched at run time through `/proxy` as the TV app fetches them; none is in the
repository. The cover over a channel's own logo is not ported. `npm run screenshots:sports -- /some/folder` checks it
all in Chromium against a made-up ESPN (`server/test/fakeEspn.ts`: invented clubs, players and pictures).

## Checks

```sh
npm test               # vitest: M3U, Xtream, XMLTV parsers; the server against a fake provider
npm run typecheck
npm run build
npm run screenshots -- /some/folder   # Playwright: sign-in, guide, channels, Home, player, PiP, CH±, last channel
```

`screenshots` needs Playwright and its Chromium (`require('playwright')`; with a global install, set
`NODE_PATH=$(npm root -g)`), and uses ffmpeg, when it is there, to make a playable test clip. It asserts that the PiP
button and the P key ask the video for picture-in-picture (headless Chromium may refuse to open the window itself).

## Adding a feature

Keep to the shape: the server reads and caches what comes from outside, the UI asks the server, and a screen is one
file.

1. **A screen**: write `app/src/screens/<name>.ts` exporting a `ScreenDef` (`screens/screen.ts`: `tab`, `mount`,
   optional `onKey` and `unmount`), and put it in the `SCREENS` table in `app/src/router.ts`. Movies, TV Shows,
   Sports and My List are already routed to `comingSoon(...)` placeholders under those names: replace the entry.
   Mark what the remote can land on with `data-nav`; `ui/focus.ts` moves between them by position. A screen that
   moves its own way (the guide grid) handles the arrows in `onKey`.
2. **Server data**: add a module under `server/src/` (for example `sources/vod.ts`, `sports/espn.ts`) and a route in
   `routes` in `server/src/server.ts`; put the shapes the UI sees in `shared/types.ts`. Fetch with `upstream.ts`, send
   pictures through `/proxy`, cache to the data folder with `DataDir.writeJson`, and pass any message through `redact`.
3. **Home rows**: add a `HomeRow` to `HOME_ROWS` in `app/src/screens/home.ts` (a title and a function returning
   cards). Coming up in sport, continue watching a film, recently added: each is one entry.
4. **Search**: add a `SearchSource` to `SOURCES` in `app/src/screens/search.ts`.
5. **Settings**: add a section in `app/src/screens/settings.ts`; keep the setting in `Prefs` (`shared/types.ts`,
   validated in the `PUT /api/prefs` route).
6. **Playing something else** (a film, an episode, catch-up): `live.ts` plays a `ChannelInfo`; a VOD player should be
   its own module beside it reusing the engines (`playHls`, `playTs`, a plain `<video src>` for MP4), with seeking,
   resume points and subtitles, and the server's stream route extended with the film's or episode's key
   (`xtream.movie()` and `xtream.episode()` already make the addresses; `parseM3u` already sets films and series apart
   in `vod`).

Broadcast graphics (scoreboards, posters) in the TV app are Android drawing code in `overlays/java/com/gathin/broadcast/`;
on the web they become HTML/CSS (or canvas) components drawn over `.player-stage`, fed by server modules.

## Porting map

What the TV app has and this doesn't yet, by the parts that can be built side by side.

1. **Movies and TV Shows** — catalogues from the playlist (Xtream `get_vod_streams`, `get_series`, `get_series_info`;
   M3U `vod`), TMDB details and posters, title pages, seasons and episodes, resume, My List, Continue watching, a VOD
   player with seeking and subtitles. Read: `engine/Catalog.java`, `CatalogCache.java`, `Tmdb.java`, `TmdbLists.java`,
   `TitleStore.java`, `TitleIndex.java`, `Resume.java`, `Continuing.java`, `MyList.java`, `Shelves.java`, `TopTen.java`,
   `Copies.java`, `TorBox.java`; screens `BrowseScreen.java`, `PosterGrid.java`, `TitleScreen.java`, `TitlePage.java`,
   `MyListScreen.java`, `VodActivity.java`, `Vod*.java`, `subs/`.
2. **Sports** — today's games, scores, the channels showing them, game and team pages, scoreboard and broadcast
   overlays over live TV, Coming up posters. Read: `sports/` (ESPN, FotMob, F1, `Matching.java`, `Channels.java`,
   `TodayFeed.java`, `ScoreStore.java`), `SportsScreen.java`, `GameScreen.java`, `TeamScreen.java`, `KickOffs.java`,
   `Board*.java`, `ComingUp*.java`, and `overlays/java/com/gathin/broadcast/` (the graphics themselves).
3. **Live TV, more** — several playlists and merged channels, versions of a channel (HD/FHD), catch-up and the archive,
   reminders and recordings, guide shelves and the guide's own pictures, channel edits and hidden groups, parental PIN,
   profiles and Kids. Read: `engine/Sources.java`, `Lists.java`, `Versions.java`, `Names.java`, `Catchup.java`,
   `Reminders.java`, `Recordings.java`, `GuideShift.java`, `ShortEpg.java`, `ProgrammePictures.java`; screens
   `GuideScreen.java`, `GuideGrid.java`, `GuideBand.java`, `ChannelListScreen.java`, `CatchupScreen.java`,
   `ArchiveScreen.java`, `ReminderScreen.java`, `RecordingsScreen.java`, `MergeScreen.java`, `PinScreen.java`,
   `ProfileFlow.java`, `prefs/`.
4. **Home and the shell** — Home's carousel and day rows, the hero and billboard, What's new, Settings pages, backups
   and sync with the phone. Read: `HomeScreen.java`, `EditorialPage.java`, `engine/DayRows.java`, `Rows.java`,
   `PlaylistRows.java`, `Hero07.java`, `Billboard.java`, `HomeCard.java`, `LiveNowRow.java`, `HighlightsRow.java`,
   `SettingsScreen.java` and `*Settings.java`, `backups/`, `sync/`, `Look07.java`, `Cine.java`, `TabBar.java`.
