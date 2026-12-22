// A check of Movies and TV Shows in a real browser, against a made-up provider on 127.0.0.1 (server/test/fakeVod.ts)
// with stand-ins for TMDB, TorBox and OpenSubtitles and made-up keys: Movies, a list's grid, Settings, a film's page
// with its sources and its trailer, the player with its sources and subtitles, a series' episodes and an episode's
// sources, Up next, My List, Home, Search and TV Shows, each saved as a screenshot, and the basics asserted (that no
// key ever reaches the page among them).
//
//   npm run build && npm run screenshots:vod -- [output folder]
//
// Needs Playwright with its Chromium (require('playwright')), and ffmpeg for a playable film (optional). Nothing leaves
// this computer: YouTube's embed is answered with a stand-in page and every other outside address is refused.

import { execFileSync } from "node:child_process";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { createRequire } from "node:module";
import { fileURLToPath } from "node:url";

const require = createRequire(import.meta.url);
const here = path.dirname(fileURLToPath(import.meta.url));
const web = path.resolve(here, "..");
const out = path.resolve(process.argv[2] || path.join(web, "dist", "screenshots-vod"));
fs.mkdirSync(out, { recursive: true });

const { startFakeVod, fakeEndpoints, KEYS, USER, PASS, TRAILER_HTML } = await import(path.join(web, "server/test/fakeVod.ts"));
const { startServer } = require(path.join(web, "dist/server/server/src/server.js"));
const { endpoints } = require(path.join(web, "dist/server/server/src/vod/endpoints.js"));
const { chromium } = require("playwright");

const tmp = fs.mkdtempSync(path.join(os.tmpdir(), "homefield-vod-shots-"));
let videoFile;
try {
  videoFile = path.join(tmp, "film.mp4");
  // Five minutes: long enough for a resume point (a minute in, half a minute before the end) and for Up next.
  const look = "gradients=s=640x360:r=24:speed=0.015:n=4:c0=0x1d4e89:c1=0x8c2f1b:c2=0x0b0b12:c3=0x4f772d";
  execFileSync("ffmpeg", ["-loglevel", "error", "-f", "lavfi", "-i", look, "-f", "lavfi", "-i", "sine=frequency=330:sample_rate=48000", "-t", "300",
    "-c:v", "libx264", "-preset", "ultrafast", "-crf", "32", "-pix_fmt", "yuv420p", "-g", "48", "-c:a", "aac", "-b:a", "48k", "-movflags", "+faststart", videoFile],
    { stdio: ["ignore", "ignore", "inherit"] });
} catch {
  videoFile = undefined;
  console.log("ffmpeg not found: the player is checked without a playable film.");
}

console.log(videoFile ? "made a five-minute test film" : "");
const fake = await startFakeVod({ videoFile });
Object.assign(endpoints, fakeEndpoints(fake.base));
const dataDir = path.join(tmp, "data");
// TVMaze (Live TV's programme pictures) asks the made-up server too, which has none.
const app = await startServer({ port: 0, dataDir, quiet: true, tvmaze: fake.base + "/tvmaze" });
const at = (hash) => new URL(hash, app.url).toString();
const api = async (method, p, body) => {
  const r = await fetch(at(p), { method, headers: body ? { "content-type": "application/json" } : {}, body: body ? JSON.stringify(body) : undefined });
  const j = await r.json().catch(() => ({}));
  if (!r.ok) throw new Error(`${method} ${p}: ${r.status} ${j.error ?? ""}`);
  return j;
};
await api("POST", "/api/source", { type: "xtream", server: fake.base, username: USER, password: PASS });
// TMDB and TorBox here; OpenSubtitles' through Settings below, as the family would.
await api("PUT", "/api/vod/keys", { tmdb: KEYS.tmdb, torbox: KEYS.torbox, subLanguages: ["en", "fr"] });

console.log("signed in to the made-up provider at", fake.base);
const browser = await chromium.launch({ args: ["--autoplay-policy=no-user-gesture-required"] });
const page = await browser.newPage({ viewport: { width: 1600, height: 900 }, deviceScaleFactor: 1 });
const problems = [];
page.on("pageerror", (e) => problems.push("page error: " + e.message));
page.on("console", (m) => m.type() === "error" && !/Failed to load resource/.test(m.text()) && problems.push("console: " + m.text()));

// No key may ever reach the page: every answer from /api is read for them, once it has all come in.
const secrets = Object.values(KEYS);
const answers = [];
let answersRead = 0;
page.on("requestfinished", (req) => {
  const u = new URL(req.url());
  if (u.origin !== new URL(app.url).origin || !u.pathname.startsWith("/api/") || u.pathname === "/api/vod/stream") return;
  answers.push(
    req
      .response()
      .then((r) => r?.text())
      .then((t) => {
        if (t == null) return;
        answersRead++;
        if (secrets.some((s) => t.includes(s))) problems.push("a key reached the page in " + u.pathname);
      })
      .catch(() => undefined),
  );
});

// YouTube's official embed, answered here with a stand-in; its thumbnails too; anything else outside is refused.
const THUMB = `<svg xmlns="http://www.w3.org/2000/svg" width="480" height="360"><rect width="480" height="360" fill="#26303f"/><circle cx="240" cy="180" r="70" fill="#fff" fill-opacity=".12"/><text x="240" y="300" font-family="Georgia, serif" font-size="30" fill="#fff" text-anchor="middle">Trailer</text></svg>`;
await page.route((u) => u.hostname === "www.youtube-nocookie.com", (r) => r.fulfill({ status: 200, contentType: "text/html", body: TRAILER_HTML }));
await page.route(
  (u) => u.pathname === "/proxy" && (u.searchParams.get("url") ?? "").startsWith("https://i.ytimg.com/"),
  (r) => r.fulfill({ status: 200, contentType: "image/svg+xml", body: THUMB }),
);
await page.route((u) => !["127.0.0.1", "localhost", "www.youtube-nocookie.com"].includes(u.hostname), (r) => r.abort());

// Record picture-in-picture requests (headless Chromium may refuse to open the window itself).
await page.addInitScript(() => {
  window.__pip = [];
  const v = HTMLVideoElement.prototype.requestPictureInPicture;
  HTMLVideoElement.prototype.requestPictureInPicture = function () {
    window.__pip.push("video");
    return v ? v.call(this) : Promise.reject(new Error("none"));
  };
  if (window.documentPictureInPicture) {
    const d = window.documentPictureInPicture.requestWindow.bind(window.documentPictureInPicture);
    window.documentPictureInPicture.requestWindow = (o) => {
      window.__pip.push("document");
      return d(o);
    };
  }
});

const shot = async (name) => {
  const file = path.join(out, name + ".png");
  await page.screenshot({ path: file });
  console.log("saved", file);
};
const check = (ok, what) => {
  if (!ok) problems.push("failed: " + what);
  console.log((ok ? "ok   " : "FAIL ") + what);
};
const go = async (hash) => {
  await page.goto(at(hash));
};
const active = () => page.evaluate(() => document.activeElement?.className ?? "");
const playing = (min) =>
  page.waitForFunction((t) => {
    const v = document.querySelector("video.vod-video");
    return !!v && v.currentTime > t;
  }, min, { timeout: 20000 }).then(() => true, () => false);
const showOverlay = async () => {
  await page.mouse.move(700 + Math.random() * 50, 380);
  await page.waitForTimeout(350);
};

try {
  // ---- Movies ---------------------------------------------------------------------------------------------------
  await go("#/movies");
  await page.waitForSelector(".vlist-shelf .vcard", { timeout: 20000 });
  await page.waitForSelector(".vrows-extra .vrow", { timeout: 15000 });
  await page.waitForFunction(() => document.querySelectorAll(".vlist-shelf .vart.loaded").length >= 6, null, { timeout: 15000 });
  await page.waitForTimeout(1200);
  check((await active()).includes("vcard"), "Movies opens with the remote on a poster");
  const pills = await page.locator(".vpills-lists .chip").allTextContents();
  console.log("lists:", pills.join(" | "));
  check(pills.includes("All movies") && pills.some((p) => /TorBox/.test(p)), "the lists have All movies and Your TorBox");
  check((await page.locator(".vhero-logo.loaded, .vhero-title").count()) > 0, "the big card shows the title on the remote");
  const posterSrc = await page.locator(".vlist-shelf .vart img").first().getAttribute("src");
  check(!!posterSrc && posterSrc.startsWith("/proxy?url="), "posters come through the server");
  await shot("01-movies");
  const heroBefore = await page.locator(".vhero-words").innerText();
  await page.keyboard.press("ArrowRight");
  await page.keyboard.press("ArrowRight");
  await page.waitForTimeout(1300);
  check(heroBefore !== (await page.locator(".vhero-words").innerText()), "the big card follows the remote");
  for (let i = 0; i < 2; i++) {
    await page.keyboard.press("ArrowDown");
    await page.waitForTimeout(350);
  }
  const rows = await page.locator(".vrow-title").allTextContents();
  console.log("rows:", rows.join(" | "));
  check(rows.some((r) => /Top 10/.test(r)) && rows.some((r) => /Trending/.test(r)), "TMDB's Top 10 and Trending rows, with what the playlist has");
  await page.waitForTimeout(900);
  await shot("02-movies-rows");

  await go("#/movies/all/name");
  await page.waitForSelector(".vgrid .vcard");
  await page.waitForTimeout(800);
  check((await page.locator(".vgrid .vcard").count()) === 16, "the grid has every film");
  check((await page.locator(".vgrid-where").textContent())?.includes("16") === true, "the grid says how many");
  await shot("03-movies-grid");

  // ---- Settings: the OpenSubtitles key typed in, as the family would (Other › Subtitles, as on the TV) -------------
  const noKeyShown = () =>
    page.evaluate((keys) => ![...document.querySelectorAll("input")].some((i) => keys.some((k) => i.value.includes(k))) && !keys.some((k) => document.documentElement.outerHTML.includes(k)), secrets);
  const osKey = '[data-row-id="os.key"]';
  await go("#/settings/other/other.subtitles");
  await page.waitForSelector(osKey + " input");
  check((await page.locator(osKey + " input").getAttribute("type")) === "password", "a key is typed as dots");
  await page.fill(osKey + " input", KEYS.opensubtitles);
  await page.press(osKey + " input", "Enter");
  await page.waitForFunction((sel) => !/Saving|Checking/.test(document.querySelector(sel + " .st-value")?.textContent ?? "Checking"), osKey, { timeout: 10000 });
  check((await page.locator(osKey + " .st-value").textContent()) === "Connected", "the OpenSubtitles key is saved and checked");
  check((await page.locator(osKey + " input").inputValue()) === "", "and its field is empty again");
  check(await noKeyShown(), "no key shows in Settings");
  check((fs.statSync(path.join(dataDir, "vod-keys.json")).mode & 0o777) === 0o600, "the keys are kept in a file only this account can read");
  await page.waitForTimeout(500);
  await shot("04-settings");
  // Each key on its page, where the TV has it: Playlists › TorBox, Other › VOD (TMDB), Other › Subtitles.
  const states = [];
  for (const [hash, row, name] of [
    ["#/settings/playlists/playlists.torbox", "torbox.key", "04-settings-torbox"],
    ["#/settings/other/other.vod", "tmdb.key", "04-settings-vod"],
    ["#/settings/other/other.subtitles", "os.key", ""],
  ]) {
    await go(hash);
    await page.waitForSelector(`[data-row-id="${row}"] .st-value`);
    await page.waitForTimeout(300);
    states.push((await page.locator(`[data-row-id="${row}"] .st-value`).textContent())?.startsWith("Set") ? "Set" : "Not set");
    if (!(await noKeyShown())) states.push("a key shown on " + hash);
    if (name) await shot(name);
  }
  check(states.join(",") === "Set,Set,Set", "Settings says the three keys are set");

  // ---- a film's page: its sources, then its trailer ----------------------------------------------------------------
  await page.evaluate(() => localStorage.setItem("homefield.vod.trailers", "off"));
  await go("#/film/m:101");
  await page.waitForSelector(".tsources .src-torbox", { timeout: 15000 });
  await page.waitForFunction(() => !document.querySelector(".src-wait") && document.querySelectorAll(".tface-pic.loaded").length >= 3, null, { timeout: 15000 });
  await page.waitForTimeout(700);
  const kinds = await page.locator(".tsources .src").evaluateAll((l) => l.map((e) => (e.classList.contains("src-torbox") ? "torbox" : "playlist")));
  console.log("sources:", kinds.join(", "));
  check(kinds.length >= 3 && kinds[0] === "torbox" && kinds.includes("playlist"), "the film's sources: TorBox's first, then the playlist's copies");
  check((await page.locator(".tsources .src.best .src-flag").count()) === 1, "the best source is marked BEST");
  check((await active()).includes("src"), "the remote is on the best source");
  check((await page.locator(".tlogo.loaded").count()) === 1 && (await page.locator(".tface").count()) >= 5, "TMDB's logo and cast");
  await shot("05-film-sources");

  await page.evaluate(() => localStorage.removeItem("homefield.vod.trailers"));
  await go("#/movies");
  await page.waitForSelector(".vlist-shelf .vcard");
  await go("#/film/m:101");
  await page.waitForSelector(".ttrailer.on", { timeout: 8000 }).catch(() => undefined);
  await page.waitForTimeout(1400);
  const frame = await page.locator(".ttrailer iframe").getAttribute("src").catch(() => null);
  check(!!frame && frame.startsWith("https://www.youtube-nocookie.com/embed/Hf0aBcDeF12?"), "the trailer plays through YouTube's own embed");
  check((await page.locator(".tpage.veiled").count()) === 1, "the page veils behind the trailer");
  await shot("06-film-trailer");
  await page.keyboard.press("ArrowUp");
  await page.waitForTimeout(450);
  check((await page.locator(".tpage.veiled").count()) === 0, "on the buttons the page is sharp again");
  await page.click("[data-pill=mylist]");
  await page.waitForSelector("[data-pill=mylist].on");

  // ---- the film plays --------------------------------------------------------------------------------------------
  await page.click(".tsources .src-playlist >> nth=0");
  await page.waitForSelector(".vp");
  const filmPlays = videoFile ? await playing(1.5) : false;
  if (videoFile) check(filmPlays, "the film plays (through /api/vod/stream)");
  check((await page.locator(".vp-title").textContent()) === "Glass Harbour", "the player names the film");
  check(await page.evaluate(() => navigator.mediaSession?.metadata?.title === "Glass Harbour"), "Media Session names the film");
  await showOverlay();
  await shot("07-player");

  await showOverlay();
  await page.click("button[data-action=sources]");
  await page.waitForSelector(".vp-menu .src");
  check((await page.locator(".vp-menu .src.playing").count()) === 1, "the Sources menu ticks the copy playing");
  await page.waitForTimeout(300);
  await shot("08-player-sources");
  await page.keyboard.press("Escape");

  await showOverlay();
  await page.click("button[data-action=subs]");
  await page.waitForSelector(".vp-menu-found .vp-item", { timeout: 10000 });
  const subs = await page.locator(".vp-menu-found .vp-item b").allTextContents();
  console.log("subtitles:", subs.join(" | "));
  check(subs.length >= 3 && /^English/.test(subs[0]), "OpenSubtitles' subtitles, in the family's languages, English first");
  await page.waitForTimeout(300);
  await shot("09-player-subtitles-menu");
  await page.click(".vp-menu-found .vp-item >> nth=0");
  await page.keyboard.press("Escape");
  if (filmPlays) {
    await page.evaluate(() => (document.querySelector("video.vod-video").currentTime = 11));
    const cue = await page
      .waitForFunction(() => {
        const t = [...document.querySelector("video.vod-video").textTracks].find((x) => x.mode !== "disabled");
        return !!t?.activeCues?.length && /^Subtitle file 303/.test(document.querySelector(".vp-cues")?.textContent ?? "");
      }, null, { timeout: 10000 })
      .then(() => true, () => false);
    check(cue, "the subtitles show (SRT made WebVTT by the server), drawn by the page");
    await page.waitForTimeout(500);
    await shot("10-player-subtitles");
  }
  await showOverlay();
  await page.click("button[data-action=audio]").catch(() => undefined);
  await page.waitForSelector(".vp-menu .vp-item", { timeout: 5000 }).catch(() => undefined);
  check((await page.locator(".vp-menu .vp-item").count()) >= 1, "the Sound menu opens");
  await page.keyboard.press("Escape");
  await page.evaluate(() => (window.__pip.length = 0));
  await page.keyboard.press("p");
  await page.waitForTimeout(800);
  check((await page.evaluate(() => window.__pip.length)) > 0, "P asks for picture-in-picture");
  if (await page.evaluate(() => !!document.pictureInPictureElement || !!window.documentPictureInPicture?.window)) {
    await page.keyboard.press("p");
    await page.waitForTimeout(500);
  }
  // Back to the page: where it was left is kept.
  await page.evaluate(() => (document.querySelector("video.vod-video").currentTime = 90));
  await page.waitForTimeout(600);
  await page.keyboard.press("Escape");
  await page.waitForTimeout(250);
  if (!(await page.locator(".tpage").count())) await page.keyboard.press("Escape");
  await page.waitForSelector(".tpage", { timeout: 8000 });
  if (filmPlays) check((await page.locator(".trow-resume").count()) === 1, "the film's page offers Resume");

  // ---- a series: its episodes, an episode's sources ----------------------------------------------------------------
  await page.evaluate(() => localStorage.setItem("homefield.vod.trailers", "off"));
  await go("#/show/s:501");
  await page.waitForSelector(".tep", { timeout: 15000 });
  check((await page.locator(".tseason").count()) === 2 && (await page.locator(".tep").count()) === 11, "the series' two seasons and eleven episodes (one only in TorBox)");
  check((await page.locator(".tep .tep-next").count()) === 1, "UP NEXT on the episode to carry on with");
  check((await page.locator(".tep .tep-mark").count()) === 1, "the episode only TorBox has is marked");
  for (let i = 0; i < 5 && !(await active()).includes("tep"); i++) {
    await page.keyboard.press("ArrowDown");
    await page.waitForTimeout(250);
  }
  check((await active()).includes("tep"), "Down comes to the episodes");
  check(await page.evaluate(() => !!document.activeElement?.querySelector(".tep-next")), "Down lands on the episode to carry on with");
  await page.keyboard.press("ArrowRight");
  await page.waitForTimeout(250);
  await page.keyboard.press("ArrowLeft");
  await page.waitForFunction(() => document.querySelectorAll(".tep-still .vpic.loaded").length >= 4, null, { timeout: 10000 }).catch(() => undefined);
  await page.waitForTimeout(600);
  await shot("11-show-episodes");

  await page.keyboard.press("Enter");
  await page.waitForSelector(".tepcover.on .src", { timeout: 10000 });
  await page.waitForFunction(() => !document.querySelector(".tepcover .src-wait"), null, { timeout: 10000 });
  await page.waitForTimeout(500);
  const epKinds = await page.locator(".tepcover .src").evaluateAll((l) => l.map((e) => (e.classList.contains("src-torbox") ? "torbox" : "playlist")));
  check(epKinds.length === 2 && epKinds.includes("torbox") && epKinds.includes("playlist"), "the episode's sources: TorBox's file and the playlist's");
  check((await active()).includes("src"), "the remote is on the episode's best source");
  await shot("12-episode-sources");

  await page.keyboard.press("Enter");
  await page.waitForSelector(".vp");
  if (videoFile && (await playing(1))) {
    await page.evaluate(() => {
      const v = document.querySelector("video.vod-video");
      v.currentTime = v.duration - 17;
    });
    const up = await page.waitForSelector(".vp-upnext:not([hidden]) .vp-upnext-card", { timeout: 10000 }).then(() => true, () => false);
    check(up, "Up next comes near the episode's end");
    if (up) {
      check(/S1 E2/.test(await page.locator(".vp-upnext-card b").textContent()), "Up next is the next episode");
      await page.waitForTimeout(1200);
      await shot("13-player-upnext");
      await page.keyboard.press("Escape");
      check(await page.locator(".vp-upnext").isHidden(), "Back cancels Up next");
    }
    await page.evaluate(() => {
      const v = document.querySelector("video.vod-video");
      v.currentTime = v.duration - 1.5;
    });
    await page.waitForTimeout(1200);
  }
  await page.keyboard.press("Escape");
  await page.waitForTimeout(250);
  if (await page.locator(".vp").count()) await page.keyboard.press("Escape");
  await page.waitForSelector(".tpage", { timeout: 8000 }).catch(() => undefined);

  // ---- My List, Home, Search, TV Shows ------------------------------------------------------------------------------
  await go("#/mylist");
  await page.waitForSelector(".ml-list");
  await page.waitForTimeout(900);
  const counts = await page.locator(".ml-count").allTextContents();
  console.log("my list:", counts.join(", "));
  check(Number(counts[0]) >= (filmPlays ? 2 : 0) && counts[1] === "1", "My List: Continue watching, and the film kept");
  await shot("14-mylist");

  await go("#/home");
  await page.waitForSelector(".lounge-panel .lc", { timeout: 10000 });
  if (filmPlays) await page.waitForSelector('.lr[data-row="continue"] .lc-resume', { timeout: 8000 }).catch(() => undefined);
  await page.waitForTimeout(900);
  const homeRows = await page.locator(".lr-label").allTextContents();
  console.log("home:", homeRows.join(" | "));
  if (filmPlays) {
    check(homeRows[0] === "Continue watching", "Home's first row is Continue watching");
    check((await page.locator('.lr[data-row="continue"] .lc-resume').count()) >= 2, "with the films and shows to carry on with");
  }
  await shot("15-home");

  await go("#/search");
  await page.waitForSelector(".search-input");
  await page.fill(".search-input", "harbour");
  await page.waitForFunction(() => [...document.querySelectorAll(".row-title")].some((e) => e.textContent === "Movies and TV Shows"), null, { timeout: 8000 }).catch(() => undefined);
  await page.waitForTimeout(700);
  const found = await page.locator(".results .row-name").allTextContents();
  console.log("search:", found.join(" | "));
  check(found.includes("Glass Harbour") && found.includes("Harbour Lights"), "Search finds films and shows");
  await shot("16-search");

  await go("#/shows");
  await page.waitForSelector(".vlist-shelf .vcard", { timeout: 20000 });
  await page.waitForSelector(".vrows-extra .vrow", { timeout: 15000 });
  await page.waitForTimeout(1200);
  await shot("17-shows");
  await Promise.race([Promise.all(answers), new Promise((r) => setTimeout(r, 5000))]);
  check(answersRead > 20, `no key in any of the ${answersRead} answers from /api`);
} finally {
  await browser.close();
  await app.close();
  await fake.close();
  fs.rmSync(tmp, { recursive: true, force: true });
}

if (problems.length) {
  console.log("\n" + problems.join("\n"));
  process.exitCode = 1;
}
