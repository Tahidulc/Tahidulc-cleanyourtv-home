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

The Mac app starts the same server inside itself on a free port on 127.0.0.1, so nothing else needs to run. Its icon
is drawn when it is packaged (`scripts/make-icon.mjs`, an amber goalpost on graphite: no picture is kept in the
repository), the window's title follows the screen and the channel, and the window opens where it was left: its size,
its place (if that screen is still there), maximised or full screen.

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

### Home, Settings, backups and sync

- **Home** is the TV's new Home: the spotlight, **Live now** (favourites first), then **Continue watching**, **Coming
  up on your channels** and **Recommended for you** as Movies, TV Shows and Sports fill them, then the day's rows (Up
  next on your channels, Late night, On now in each genre: what the TV's DayRows picks for the time of day). Until
  films and shows arrive, the spotlight shows programmes on now that have a picture. Home opens at once from the copy
  kept at the last visit, then fills in as the channels and guide come.
- **What's new** comes once over Home after an update (never on the very first start). Every version's notes stay in
  Settings › About › What's new.
- **Settings** is the TV's panel in two panes: **General** (Start on, Button sounds, Back up and Restore data, Sync,
  Remove everything), **Playlists**, **Appearance** (times, clock, progress bars, Performance, posters, Home's
  trailers and the blur behind them, What's new after updates), **Playback**, **Remote control**, **Data and cache**
  and **About**. The arrows walk the sections, Right or OK goes into a page, Back comes out.
- **Start on**: where you left off (the default: the page or the channel you were on), Home, the last channel, or the
  guide. A browser may hold a channel's sound until you click once (its autoplay rule); the Mac app doesn't.
- **Remote control** gives any of the remote's buttons a key of your own (OK on it, then press the key), and can swap
  channel up and down. The arrows, Enter, Esc and the digits never change, so the remote can't be lost.
- **Button sounds**: the TV's click as OK is pressed and its own sound for Back.
- **Back up data** saves `homefield-backup-<date>.json`: favourites, recent channels, the player's choices and the
  settings. Never the provider's login or a playlist's address, and not what belongs to one computer (the window, the
  last page). **Restore data** puts a file's back at once. On a new computer, sign in first (or let Sync bring the
  family's playlists).
- **Sync** (General › Sync) keeps favourites, recent channels, playlists and settings the same as Homefield on your TV
  (and, through the TV, your phone), as they keep them between themselves: there is no cloud. Type the TV's address
  or name, then the four digits it shows. Each kind can be switched off. **Playlists** sends this computer's provider,
  its login with it, to the paired TV as the phone and the TV do, so the family can sign in with it: switch it off to
  keep the login here. Only a TV on your home network (or your tailnet) can be paired.

## How it fits together

```
web/
  shared/types.ts        the JSON the server and the UI exchange (checked on both sides)
  shared/settings.ts     every setting: its kind, default and choices; which sync and which stay on this computer
  server/src/            Node, TypeScript, node:http, one dependency (sax)
    main.ts              npm run start: env → startServer
    server.ts            routes, the host/site guard, static files
    library.ts           the source, its channels, the guide (loaded, matched, cached)
    proxy.ts             /proxy and /api/stream: streaming, Range, redirects, HLS rewriting, sealed addresses
    upstream.ts          fetching (timeouts, user agent, gzip by its bytes)
    config.ts            ~/.homefield-web: config.json, prefs.json, settings.json (mode 600)
    backup.ts            Back up and Restore data (never the login)
    sync/                sync.ts (pairing and syncing with the family's TV, sync.json), keys.ts (the shared items' names)
    redact.ts            logins taken out of every message
    sources/m3u.ts       M3U, as tvapp engine/M3u.java
    sources/xtream.ts    Xtream Codes, as tvapp engine/Xtream.java and Library.xtream
    sources/xmltv.ts     XMLTV (streamed, windowed), as tvapp engine/Guide.java
    sources/names.ts     channel names matched to guide names (a short tvapp engine/Names.java)
  server/test/           vitest: the parsers, and the server against a made-up provider (fakeProvider.ts)
  app/src/               the UI: TypeScript + Vite, no framework
    main.ts, router.ts   boot (Home from its kept copy at once), hash routes (#/guide, #/watch/<key>/<group>), the keys
    shell.ts, where.ts   the window's title, the page and channel kept, where Homefield opens (Start on), Sync's polling
    whatsnew.ts          What's new: each version's notes (RELEASES), when the card shows
    screens/             one file a screen: signin, home (lounge.ts draws it), guide, channels, player, search,
                         settings, whatsnew, placeholder
    data/                api.ts (the server), store.ts (channels, now/next, favourites, recent), epg.ts (the grid's),
                         settings.ts (Settings' values), livehome.ts + dayrows.ts (Home's live rows), homecache.ts
    player/              live.ts (one <video>, mpegts.js / hls.js, CH±, last), pip.ts, mini.ts
    ui/                  dom.ts (h()), focus.ts (spatial navigation), keys.ts, topbar.ts, widgets.ts, time.ts,
                         dialog.ts (a question, What's new's card), sounds.ts (button sounds), veil.ts (trailer blur)
    styles.css           the 07 look: near-black, amber, the white focus pill
  mac/                   Electron: main.cjs (server in-process, the window, the mini player), preload.cjs
  scripts/               package-mac.mjs, make-icon.mjs (the Mac icon), screenshots.mjs and screenshots-home.mjs (browser
                         checks with screenshots)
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
| `GET/PUT /api/settings` | Settings' values, each checked against `shared/settings.ts`; a synced one changed is sent to the TV |
| `GET /api/about` | The version, the data folder (the home folder as `~`) and the size of each file kept there |
| `GET/POST /api/backup` | A backup file to save (no login in it); a backup file put back |
| `POST /api/cache/guide` | The guide's cache let go and the guide read again |
| `POST /api/everything/remove` | This computer's provider and login, guide, favourites and recents removed |
| `GET/DELETE /api/sync` | Sync's state: the TV's name, when it last synced, what syncs (never its address or token); forget the TV |
| `POST /api/sync/pair`, `/confirm` | Pair with a TV: it shows a code, then the code |
| `POST /api/sync/now`, `PUT /api/sync/kinds`, `POST /api/sync/use` | Sync now; switch a kind; sign in with one of the family's playlists |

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
- A backup never has the login or a playlist's address in it: it is made for the page, which never sees them.
- Sync is done by the server, never the page. The TV's link is plain http on another address with no CORS, so a page
  couldn't reach it anyway, and the token it gives must not sit in a page: the server keeps it in `sync.json` (mode
  600) and tells the page only the TV's name and when it last synced. It talks only to the TV you paired, which must
  be on your home network or tailnet. The family's playlists reach the page as names and hosts, never their logins.

## Checks

```sh
npm test               # vitest: M3U, Xtream, XMLTV parsers; the server against a fake provider
npm run typecheck
npm run build
npm run screenshots -- /some/folder   # Playwright: sign-in, guide, channels, Home, player, PiP, CH±, last channel
npm run screenshots:home -- /some/folder   # Home and its keys, What's new, every Settings page, backup and restore,
                                           # the remote's keys, pairing and syncing with a made-up TV, Start on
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
3. **Home rows**: add a `HomeRow` to `HOME_ROWS` in `app/src/screens/home.ts` (an id, a title, a `shape` and a
   function returning `HomeCard`s; an empty row isn't shown). Four rows are slots waiting for their part: give your
   row the slot's id and it takes the slot's place and title. `spotlight` (films and shows: backdrops, genres, pills,
   score rings), `continue` (Continue watching: progress, the time left, the title's logo), `coming` (Coming up on your
   channels: each game's poster) and `recs` (Recommended for you: posters). A card's `href` lets the copy kept for a
   fast start open it before the live data is in.
4. **Search**: add a `SearchSource` to `SOURCES` in `app/src/screens/search.ts`.
5. **Settings**: add the setting to `SPEC` in `shared/settings.ts` (its kind and default; `local` if it belongs to this
   computer only, and in `SYNCED` if the TV and phone know it by a name), then a row to a page in `SETTINGS_SECTIONS`
   in `app/src/screens/settings.ts` (a switch, a choice, a page of its own), or a section of its own. Read it in the
   page with `settings.bool/str/num` from `data/settings.ts`, and listen with `settings.on` to follow a change.
6. **A trailer over a page**: `ui/veil.ts` blurs and dims the page behind a playing trailer and lifts the trailer out of
   it, as the TV's TrailerVeil, following Settings › Appearance › Home › Blur behind trailer.
7. **Playing something else** (a film, an episode, catch-up): `live.ts` plays a `ChannelInfo`; a VOD player should be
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
4. **Home and the shell** — done: the new Home (LoungePage), What's new, Settings, backups, sync with the TV (and the
   phone through it), button sounds, the trailer veil, the Mac icon and window. Still to come: rows ranked by what the
   family watches (`engine/Rows.java`'s history), the TV's two older Home styles (Settings › Appearance › Home style:
   Editorial's carousel, `EditorialPage.java`, and Classic's one big card, `HomeCard.java`), rows of the playlist's own
   groups (`PlaylistRows.java`), and using the synced "where you're up to" items (kept as they come for Movies and TV
   Shows).
