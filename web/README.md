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

- **Home** is the TV's new Home: the spotlight, **Continue watching** (the films and episodes left part-way: Movies and
  TV Shows), **Live now** (favourites first), **Coming up on your channels** (the games on the family's channels, on
  now and to come, as Coming up's posters: Sports), **Recommended for you** (a slot for posters, still empty), then the
  day's rows (Up next on your channels, Late night, On now in each genre: what the TV's DayRows picks for the time of
  day). Until films and shows fill it, the spotlight shows programmes on now that have a picture. Home opens at once from the copy
  kept at the last visit, then fills in as the channels and guide come.
- **What's new** comes once over the screen Homefield opens on after an update, never on the very first start (a data
  folder the server starts afresh has this version's notes noted as seen). Every version's notes stay in Settings ›
  About › What's new.
- **Settings** is the TV's panel in two panes, with the TV's sections in its order: **General** (Start on, Button
  sounds, Back up and Restore data, Sync, Remove everything), **Playlists** (the one signed in with, Your playlists ›,
  TorBox ›),
  **EPG** (the latest update, the guide's time shift, Update EPG), **Appearance** (times, clock, progress bars,
  Performance, posters, Home's trailers and the blur behind them, What's new after updates, programme pictures),
  **Channels & categories** (one row per channel, quality, sorting, Edit channels ›), **Playback**, **Remote
  control**, **Parental controls**, **Profiles**, **Other** (Reminders ›, Recording ›, VOD ›, Subtitles ›), then
  **Data and cache** and
  **About**. The arrows walk the sections, Right or OK goes into a page, Back comes out; a "›" row that opens a
  screen (Edit channels, Your playlists, Manage profiles, Recordings) comes back to it with Back.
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

## Live TV

Around the channel list, the guide and the player, the rest of the TV app's live side: several playlists, a channel's
versions, channel edits, the parents' PIN, catch-up, reminders, recordings, programme pictures, profiles and Kids. The
Guide tab's views are **Guide**, **Channels**, **Recordings**, **Reminders** and **Edit channels**; their settings are
in Settings' **EPG**, **Channels & categories**, **Parental controls**, **Profiles** and **Other** (`live/settings.ts`),
and Settings › Playlists › **Your playlists**.

**M** (or the keyboard's menu key) is the remote's menu button: the options of what the remote is on. On a programme
in the guide: Remind me, Record, Start over or Play from the archive, the programme archive, Change picture and the
channel's options. On a channel: favourite, Record now, Quality, Rename, Hide, Merge into another channel, Lock with
the PIN. In the player, **M** or the **⋯** button.

- **Several playlists** (Settings › Playlists): more M3U or Xtream sources beside the one signed in with, listed
  together; the same channel in two of them is one row, the other's stream standing in when one drops (the TV app's
  `Sources`, `MergeScreen`). Show them all together or one at a time; rename one, leave it out, remove it.
- **A channel's versions**: its SD, HD, FHD and UHD copies are one row named after the best (`Versions`). Settings
  chooses which plays (the best there is, or the best up to UHD, FHD, HD or SD); a channel's own choice is under
  **Quality** in its menu. One row per channel can be turned off.
- **Edit channels**: rename (the playlist's own name kept beside it), hide, move within its category, merge, choose
  the version that plays, change the logo; rename, hide, lock and order the categories. The channel order follows the
  playlist, or A–Z, or the channel numbers.
- **The guide** marks reminders (bell), recordings (red dot) and what the archive keeps (‹). Its band and the info
  banner show the programme's picture: the guide's own, else the show's on TVMaze by its title (only the title is sent;
  a setting turns it off), or the one chosen with **Change picture**. A guide whose times are off by a time zone can be
  shifted. Xtream's own now and next fill in for channels the XMLTV guide has nothing for (`ShortEpg`).
- **Catch-up** where the provider keeps an archive (Xtream `tv_archive`, M3U `catchup`, `catchup-source`,
  `catchup-days`): OK on a programme gone by plays it; **Start over** plays the one on now from its beginning; the
  **programme archive** lists the days kept. ← and → go back 10 s and on 30 s, CH− and CH+ five minutes. The archive's
  address and the login stay on the server (`/api/catchup/<key>`).
- **Reminders**: **Remind me** on a programme to come. A minute before, a card comes up over any screen: **Watch now**
  switches to its channel, **In 5 min**, **Dismiss**. When Homefield is hidden or in the background, a notification
  comes too (the browser's, once allowed; the Mac app's own), and clicking it switches channel. The server keeps them.
- **Recordings**: **Record** a programme to come (from a few minutes before to a few after; Settings), or **Record now**.
  The server records the live stream into its data folder (`recordings/<id>.ts`, mode 600) as it comes, without
  remuxing, and plays it back as HLS of byte ranges of that file, so a recording can be watched while it is made. It
  records while Homefield is running (the Mac app: while it is open); one whose time passed is marked missed. The TV app
  records from the provider's archive; here a recording takes a second connection, which some providers refuse.
- **Parental control**: a four-digit PIN (kept as a salted scrypt hash) locks channels and categories, and Settings if
  wanted. Locked channels ask for the PIN, or are left out of the lists until it is entered. The PIN opens what is
  locked for a while (four hours at most); **Lock now** closes it again. The server refuses a locked channel's stream
  without it, whatever the page does.
- **Profiles** (Who's watching?): up to five, each with its own favourites and recent channels, colour and picture.
  With more than one, Homefield asks at the start (Settings can turn that off). A **Kids** profile gets the children's
  categories (by their names, or chosen in its editor) on a Kids Home of its own, and nothing else: no guide, settings
  or other tabs, and the server refuses other channels. Leaving it, and making a Kids profile, take the PIN.

## Movies and TV Shows

The films and series in your own playlist (Xtream Codes' film and series catalogues, or an M3U's film and episode
entries), dressed with TMDB's pictures and words, with your TorBox's own copies beside the playlist's when you use one
(the TV app's `Catalog`, `Tmdb`, `TorBox`, `BrowseScreen`, `TitleScreen`, `SourcePicker`, `VodActivity`).

- **Movies and TV Shows**: the lists at the top (All, Recently added, **Your TorBox** for what only your TorBox has,
  then the provider's categories) with the sort at the right (as listed, A–Z, newest, top rated); the big card follows
  the remote. Under the list: **Continue Watching**, **My List**, TMDB's **Top 10 Today** (only when at least three of
  them are in your playlist) and **Trending This Week**, matched to what the playlist has. The last card of a list is
  **See all**: every title in a grid.
- **A title's page** (`#/film/<key>`, `#/show/<key>`): the poster, TMDB's logo, the facts, the story and the cast. When
  the remote rests on the page its trailer plays in the poster's place, muted, the rest of the page blurred and dimmed
  behind it (PLAY FROM stays sharp); **Trailer** plays it full screen with its sound. Trailers are YouTube's own embed
  (youtube-nocookie.com) and nothing else: nothing is downloaded. Settings can turn them off.
- **PLAY FROM**: every copy, shown as each answers: the playlist's at once (copies of the same film in other categories,
  4K, …), your TorBox's finished files once its library has been read (green, TorBox's first unless Settings say
  otherwise). Each says its picture, HDR, sound, kind and size; the best is marked **BEST** and the remote starts there.
- **A series**: its seasons and episodes (TMDB's stills and stories where the provider has none), **UP NEXT** on the one
  to carry on with, and the episodes only your TorBox has added with its cloud. An episode opens its own card with its
  sources.
- **Resume and Continue watching**: where a film or episode was left is kept by the server from a minute in until it is
  nearly over (95 %, or the last 30 s); an episode watched to the end leaves the next one waiting. Continue watching is
  on Home, My List, Movies and TV Shows; **M** on a card in My List takes it off. Each profile has its own resume points
  and My List (`vod-state.json`, `vod-state.p<id>.json`, removed with the profile); a Kids profile has no films or
  shows, and the server refuses them to it.
- **The player** (`#/play/…`): ← → back 10 s and on 10 s (30 s and a minute as the key is held), OK plays and pauses,
  ↑ the sources, **P** picture-in-picture as the live player's (Document PiP in Chrome and Edge), **U** mute, Esc back.
  Its buttons: Sources (another copy carries on from the same moment; one that fails gives way to the next), Subtitles
  (the copy's own, or OpenSubtitles' in your languages, their timing moved half a second at a time), Sound (the copy's
  tracks), Speed, Next episode. **Up next** comes 20 s before an episode ends.

**Keys.** TMDB, TorBox and OpenSubtitles each need your own key, entered where the TV app has them: **Settings ›
Playlists › TorBox** (the API key, and whether its copies come first), **Settings › Other › VOD** (TMDB: an API key or
read access token; trailers on title pages) and **Settings › Other › Subtitles** (OpenSubtitles: an API key, your
account to download more a day, and your languages), all in `vod/settings.ts`. They are typed as dots and kept only in
the data folder's `vod-keys.json` (mode 600), never sent back to the page (Settings says whether each is set), never
logged, and **Check** tries each. Without keys the lists still come from the playlist.
TMDB is sent titles, years and ids; OpenSubtitles a title's IMDb or TMDB id, season, episode and your languages; TorBox
only your key. The playlist's film addresses and TorBox's download links stay on the server (`/api/vod/stream`).

**Limits.** A copy plays only if the browser can decode it: MP4 (H.264, AAC) plays everywhere, HLS through hls.js;
many MKV files, HEVC, AC-3, E-AC-3 and DTS sound do not play in Chrome (Safari does more), and nothing is transcoded.
Choosing among sound tracks needs HLS (or Safari). The Mac app's mini player is for live TV; a film uses PiP.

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
    live/                Live TV's state and routes (routes.ts lists them): playlists, versions, lineup (the lists as
                         the family edited them), catchup, reminders, recorder + tsindex, pictures, shortepg
    vod/                 Movies and TV Shows (routes.ts lists them): catalog (Xtream and M3U films and series, as
                         tvapp engine/Catalog.java), names (titles, years, quality from names), tmdb, torbox, subs
                         (OpenSubtitles, SRT to WebVTT), state (keys, resume, My List), vod.ts (the cache, the rows)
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
    live/                Live TV's menus (actions.ts, M), layers and PIN pad, reminders' cards, its parts of Settings
                         (settings.ts), and its screens (screens/: catch-up and recordings' player, archive, recordings,
                         reminders, edit channels, playlists, profiles and Kids Home)
    vod/                 Movies and TV Shows: api.ts, player.ts (the film player and its PiP), art.ts (posters at
                         the size shown, lazily), cards.ts, sources.ts (PLAY FROM), trailer.ts, settings.ts (its parts
                         of Settings), home.ts and search.ts (Home's Continue watching, Search's source), vod.css;
                         screens/ browse, title, vodplayer, mylist
    ui/                  dom.ts (h()), focus.ts (spatial navigation), keys.ts, topbar.ts, widgets.ts, time.ts,
                         dialog.ts (a question, What's new's card), sounds.ts (button sounds), veil.ts (trailer blur)
    styles.css           the 07 look: near-black, amber, the white focus pill
  mac/                   Electron: main.cjs (server in-process, the window, the mini player), preload.cjs
  scripts/               package-mac.mjs, make-icon.mjs (the Mac icon), screenshots.mjs, screenshots-home.mjs and
                         screenshots-live.mjs (browser checks with screenshots)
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
| `/api/live/…`, `/api/catchup/<key>` | Live TV: playlists, channel edits, settings, the PIN, profiles, reminders, recordings, catch-up, programme pictures (listed in `server/src/live/routes.ts`) |
| `/api/vod/…` | Movies and TV Shows: lists, rows, title pages, sources (newline-delimited, as they answer), play and stream, resume, My List, keys, subtitles (listed in `server/src/vod/routes.ts`) |

### Playing

A channel's stream goes through the server (`/api/stream/<key>`), so the browser never sees the provider's address
or login. MPEG-TS plays through **mpegts.js**, as the TV app now does; if it fails and the provider also offers HLS
(Xtream), the player falls back to it through **hls.js**. HLS playlists are rewritten so their segments come through
the proxy too, sealed (AES-GCM with a key made at each start) so the login in their paths never reaches the page.
Nothing is remuxed or transcoded: a codec the browser can't decode (some HEVC, AC-3 audio in Chrome) won't play.

### Privacy and safety

- Your login is kept only in `~/.homefield-web/config.json` (folder 700, file 600), never in this repository, never
  logged, never sent to the page. Error messages have logins and query strings taken out.
- The TMDB, TorBox and OpenSubtitles keys are kept the same way, in `vod-keys.json` (file 600), entered in Settings and
  never read from anywhere else; the page is only told whether each is set, and messages have them taken out. The
  catalogue (`vod-catalog.json`) and TMDB's answers (`tmdb-cache.json`) are kept there too, so a list opens at once.
- The server listens on 127.0.0.1. It refuses requests sent by other web sites (`Sec-Fetch-Site`) and requests for
  other host names (against DNS rebinding), so a web page you visit can't use it as a proxy.
- Tests and fixtures use made-up hosts only (`example.invalid`, `192.168.1.50`, and a fake provider on 127.0.0.1).
- A backup never has the login or a playlist's address in it: it is made for the page, which never sees them.
- Sync is done by the server, never the page. The TV's link is plain http on another address with no CORS, so a page
  couldn't reach it anyway, and the token it gives must not sit in a page: the server keeps it in `sync.json` (mode
  600) and tells the page only the TV's name and when it last synced. It talks only to the TV you paired, which must
  be on your home network or tailnet. The family's playlists reach the page as names and hosts, never their logins.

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
                        panel.ts (the settings: B, the Board button or Scoreboard and channel logo in the M menu), cards.ts (Home's row, Search's source)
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
npm run screenshots:home -- /some/folder   # Home and its keys (Coming up from a made-up ESPN), What's new, every
                                           # Settings page (Live TV's too), backup and restore, the remote's keys,
                                           # pairing and syncing with a made-up TV, Start on
npm run screenshots:live -- /some/folder   # Live TV: pictures, catch-up, reminders, recordings, edits, PIN, profiles
npm run screenshots:sports -- /some/folder # Sports, the match centre, a club, the scoreboard over live TV
npm run screenshots:vod -- /some/folder    # Movies and TV Shows against a made-up provider, TMDB, TorBox, OpenSubtitles
```

`screenshots` needs Playwright and its Chromium (`require('playwright')`; with a global install, set
`NODE_PATH=$(npm root -g)`), and uses ffmpeg, when it is there, to make a playable test clip. It asserts that the PiP
button and the P key ask the video for picture-in-picture (headless Chromium may refuse to open the window itself).
`screenshots:live` needs ffmpeg: its clip is served as a live stream, recorded and played back. It sets the page's clock
a minute before a programme to see a reminder's card come up.
`screenshots:vod` needs ffmpeg for its five-minute test film (`server/test/fakeVod.ts` answers as the provider, TMDB,
TorBox, OpenSubtitles and YouTube's embed, all made up); it also reads every answer from `/api` for the made-up keys.

## Adding a feature

Keep to the shape: the server reads and caches what comes from outside, the UI asks the server, and a screen is one
file.

1. **A screen**: write `app/src/screens/<name>.ts` exporting a `ScreenDef` (`screens/screen.ts`: `tab`, `mount`,
   optional `onKey` and `unmount`), and put it in the `SCREENS` table in `app/src/router.ts`. A tab whose part is
   still to come can be routed to a `comingSoon(...)` placeholder (`screens/placeholder.ts`) meanwhile.
   Mark what the remote can land on with `data-nav`; `ui/focus.ts` moves between them by position. A screen that
   moves its own way (the guide grid) handles the arrows in `onKey`.
2. **Server data**: add a module under `server/src/` (for example `sources/vod.ts`, `sports/espn.ts`) and a route in
   `routes` in `server/src/server.ts`; put the shapes the UI sees in `shared/types.ts`. Fetch with `upstream.ts`, send
   pictures through `/proxy`, cache to the data folder with `DataDir.writeJson`, and pass any message through `redact`.
3. **Home rows**: add a `HomeRow` to `HOME_ROWS` in `app/src/screens/home.ts` (an id, a title, a `shape` and a
   function returning `HomeCard`s; an empty row isn't shown). Four rows are slots waiting for their part: give your
   row the slot's id and it takes the slot's place and title. `spotlight` (films and shows: backdrops, genres, pills,
   score rings), `continue` (Continue watching: progress, the time left, the title's logo), `coming` (Coming up on your
   channels: each game's poster; Sports' `sportsHomeRow` fills it) and `recs` (Recommended for you: posters).
   Movies and TV Shows' `vodHomeRow` fills `continue`. A card's
   `href` lets the copy kept for a fast start open it before the live data is in. The rows are asked together, and a
   row that takes longer than a moment is drawn as it was last time until it answers.
4. **Search**: add a `SearchSource` to `SOURCES` in `app/src/screens/search.ts`.
5. **Settings**: add the setting to `SPEC` in `shared/settings.ts` (its kind and default; `local` if it belongs to this
   computer only, and in `SYNCED` if the TV and phone know it by a name), then a row to a page in `SETTINGS_SECTIONS`
   in `app/src/screens/settings.ts` (a switch, a choice, a page of its own, a `link` to a screen), or a section of its
   own (as `live/settings.ts`'s). Read it in the page with `settings.bool/str/num` from `data/settings.ts`, and listen
   with `settings.on` to follow a change; a page whose rows change by themselves gives `on`.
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

1. **Movies and TV Shows** — ported (see [Movies and TV Shows](#movies-and-tv-shows)). Still to do: a title's copies in
   several playlists merged into one (`Catalog.merge`, with Live TV's playlists), Skip Intro, Skip Recap and Skip
   Credits (`SkipTimes.java`, `Chapters.java`, `SkipDb.java`), and the phone's sync of resume points and My List
   (`sync/`).
2. **Sports** — today's games, scores, the channels showing them, game and team pages, scoreboard and broadcast
   overlays over live TV, Coming up posters. Read: `sports/` (ESPN, FotMob, F1, `Matching.java`, `Channels.java`,
   `TodayFeed.java`, `ScoreStore.java`), `SportsScreen.java`, `GameScreen.java`, `TeamScreen.java`, `KickOffs.java`,
   `Board*.java`, `ComingUp*.java`, and `overlays/java/com/gathin/broadcast/` (the graphics themselves).
3. **Live TV, more** — ported (see [Live TV](#live-tv)). Still to do: the tv-logo project's logos matched to channel
   names (`engine/LogoPack.java`, `LogoMatch.java`; here a logo is the playlist's own or an address typed in Edit
   channels), recording from the provider's archive as the TV app does (here a recording takes a second connection),
   and pausing live TV and moving back in the live stream's own window (`LiveTv.java`, "behind live").
4. **Home and the shell** — done: the new Home (LoungePage), What's new, Settings, backups, sync with the TV (and the
   phone through it), button sounds, the trailer veil, the Mac icon and window. Still to come: rows ranked by what the
   family watches (`engine/Rows.java`'s history), the TV's two older Home styles (Settings › Appearance › Home style:
   Editorial's carousel, `EditorialPage.java`, and Classic's one big card, `HomeCard.java`), rows of the playlist's own
   groups (`PlaylistRows.java`), and using the synced "where you're up to" items (kept as they come for Movies and TV
   Shows).
