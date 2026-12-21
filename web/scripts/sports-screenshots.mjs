// Sports in a real browser, against a made-up provider and a made-up ESPN on 127.0.0.1 (server/test/fakeProvider.ts,
// server/test/fakeEspn.ts: invented clubs, players, crests and pictures, no real service): the Sports page, a game's
// match centre and a club's page, then the player with the scoreboard in two looks, a goal's pop-out and a red card,
// the line-ups bar, the strip before kick-off with LINE-UPS IN, and the scoreboard's settings, each saved as a screenshot.
//
//   npm run build && npm run screenshots:sports -- [output folder]
//
// Needs Playwright with its Chromium (require('playwright')), and ffmpeg for a playable test clip.

import { execFileSync } from "node:child_process";
import fs from "node:fs";
import http from "node:http";
import os from "node:os";
import path from "node:path";
import { createRequire } from "node:module";
import { fileURLToPath } from "node:url";

const require = createRequire(import.meta.url);
const here = path.dirname(fileURLToPath(import.meta.url));
const web = path.resolve(here, "..");
const out = path.resolve(process.argv[2] || path.join(web, "dist", "screenshots-sports"));
fs.mkdirSync(out, { recursive: true });

const { startFakeProvider } = await import(path.join(web, "server/test/fakeProvider.ts"));
const { startFakeEspn, sportsM3u } = await import(path.join(web, "server/test/fakeEspn.ts"));
const { startServer } = require(path.join(web, "dist/server/server/src/server.js"));
const { setHosts } = require(path.join(web, "dist/server/server/src/sports/espn.js"));
const { skyHost } = require(path.join(web, "dist/server/server/src/sports/sky.js"));
const { chromium } = require("playwright");

const tmp = fs.mkdtempSync(path.join(os.tmpdir(), "homefield-sports-shots-"));
const tsFile = path.join(tmp, "clip.ts");
// a pitch-green picture with a moving bar, so the board is seen over something like a match
execFileSync("ffmpeg", ["-loglevel", "error", "-f", "lavfi", "-i", "color=c=0x2f7d3a:size=1280x720:rate=25", "-f", "lavfi", "-i", "sine=frequency=220",
  "-vf", "drawbox=x='mod(t*120,1280)':y=0:w=6:h=720:color=white@0.5:t=fill,drawgrid=w=160:h=720:t=2:c=white@0.12",
  "-t", "90", "-c:v", "libx264", "-preset", "ultrafast", "-pix_fmt", "yuv420p", "-g", "25", "-c:a", "aac", "-f", "mpegts", tsFile]);

const provider = await startFakeProvider(Date.now(), { tsFile });
const espn = await startFakeEspn(Date.now());
setHosts({ site: espn.base, web: espn.base, cdn: espn.base });
skyHost.base = espn.base;
const m3u = http.createServer((_q, r) => r.writeHead(200, { "content-type": "audio/x-mpegurl" }).end(sportsM3u(provider.base, espn.base)));
await new Promise((r) => m3u.listen(0, "127.0.0.1", r));
const app = await startServer({ port: 0, dataDir: path.join(tmp, "data"), quiet: true });
const api = (p, o) => fetch(app.url + p.replace(/^\//, ""), o);
await api("/api/source", { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ type: "m3u", m3uUrl: `http://127.0.0.1:${m3u.address().port}/list.m3u` }) });
// in step with no delay, so a goal on the made-up ESPN shows as soon as it is read
await api("/api/sports/prefs", { method: "PUT", headers: { "content-type": "application/json" }, body: JSON.stringify({ usualDelay: 0 }) });

const browser = await chromium.launch({ args: ["--autoplay-policy=no-user-gesture-required"] });
const page = await browser.newPage({ viewport: { width: 1600, height: 900 }, deviceScaleFactor: 1 });
const problems = [];
page.on("pageerror", (e) => problems.push("page error: " + e.message));
page.on("console", (m) => m.type() === "error" && !/Failed to load resource/.test(m.text()) && problems.push("console: " + m.text()));

const shot = async (name) => {
  const file = path.join(out, name + ".png");
  await page.screenshot({ path: file });
  console.log("saved", file);
};
const check = (ok, what) => {
  if (!ok) problems.push("failed: " + what);
  console.log((ok ? "ok   " : "FAIL ") + what);
};
const layer = (attr) => page.evaluate((a) => document.querySelector(".sb-layer")?.dataset[a] ?? "", attr);
const waitLayer = (attr, value, timeout) =>
  page.waitForFunction(([a, v]) => document.querySelector(".sb-layer")?.dataset[a] === v, [attr, value], { timeout, polling: 100 });
// the player's own banner (on top of the scoreboard, as the player's chrome is) goes five seconds after a zap
const bannerGone = () => page.waitForFunction(() => document.querySelector(".banner")?.hidden !== false, null, { timeout: 10000, polling: 100 });

try {
  const today = await (await api("/api/sports/today")).json();
  const liveGame = today.games.find((g) => g.id === "740001");
  const soonGame = today.games.find((g) => g.id === "740002");
  check(!!liveGame?.channels.length, "the live game has the family's channels");
  check(liveGame?.channels[0]?.uhd === true, "the 4K version comes first");

  // the Sports page
  await page.goto(app.url + "#/sports");
  await page.waitForSelector(".sp-game");
  await page.waitForTimeout(1500);
  check((await page.locator(".sp-section .row-title").allTextContents()).join("|").includes("Live now"), "Sports lists the games live now");
  check((await page.locator(".sp-poster").count()) > 0, "Coming up has posters");
  check(await page.evaluate(() => document.activeElement?.classList.contains("sp-game")), "the remote is on the first game");
  await shot("01-sports");

  // the match centre and a club's page
  await page.goto(app.url + "#/game/eng.1/740001");
  await page.waitForSelector(".gp-hero");
  await page.waitForTimeout(800);
  await shot("02-game-summary");
  await page.click(".gp-tabs .chip:has-text('Line-ups')");
  await page.waitForSelector(".lu-player img");
  await page.waitForTimeout(1200);
  check((await page.locator(".lu-player img").count()) >= 22, "the line-ups have the players' photos");
  await shot("03-game-lineups");
  await page.click(".gp-tabs .chip:has-text('Stats')");
  await page.waitForTimeout(300);
  await shot("04-game-stats");
  await page.goto(app.url + "#/team/eng.1/9101");
  await page.waitForSelector(".tp-hero");
  await page.click(".gp-tabs .chip:has-text('Squad')");
  await page.waitForTimeout(1200);
  await shot("05-team-squad");

  // the player with the scoreboard: the live game's best channel
  await page.goto(app.url + "#/watch/" + encodeURIComponent(liveGame.channels[0].key));
  await waitLayer("board", "cyber_glass", 20000);
  await page.waitForTimeout(2500);
  const video = await page.evaluate(() => document.querySelector("video")?.currentTime ?? 0);
  check(video > 0.5, "the channel plays");
  await bannerGone();
  await shot("06-player-cyber-glass");

  // the settings: B opens them, Right on Look steps through the looks (the board follows at once)
  await page.keyboard.press("b");
  await page.waitForSelector(".sb-panel");
  await page.waitForTimeout(400);
  check(await page.evaluate(() => document.activeElement?.dataset.row === "style"), "the settings open on Look");
  await shot("07-settings-panel");
  for (let i = 0; i < 6; i++) await page.keyboard.press("ArrowRight");
  await waitLayer("board", "sky_ribbon", 5000);
  await page.waitForTimeout(300);
  await shot("08-settings-sky-ribbon");
  await page.keyboard.press("Escape");
  await page.waitForTimeout(600);
  await shot("09-player-sky-ribbon");

  // a goal on the made-up ESPN: it pops out of the board (read within two polls)
  espn.goal("home");
  await waitLayer("pop", "goal", 45000);
  await page.waitForTimeout(1600);
  await shot("10-goal-pop-out");
  check((await layer("pop")) === "goal", "the goal pops out of the board");
  await page.waitForFunction(() => !document.querySelector(".sb-layer")?.dataset.pop, null, { timeout: 15000 });

  // back to the stacked look, pop-ups at the lower third, a red card
  await page.keyboard.press("b");
  await page.waitForSelector(".sb-panel");
  for (let i = 0; i < 6; i++) await page.keyboard.press("ArrowLeft");
  await page.keyboard.press("Escape");
  await waitLayer("board", "cyber_glass", 5000);
  espn.red("away");
  // the pop-ups' place, through the settings (the page keeps its own copy of them)
  await page.keyboard.press("b");
  await page.waitForSelector(".sb-panel");
  await page.focus(".sb-row[data-row=pops]");
  await page.keyboard.press("ArrowRight");
  await page.keyboard.press("Escape");
  await waitLayer("pop", "red", 45000);
  await page.waitForTimeout(800);
  await shot("11-red-card-lower-third");
  await page.waitForFunction(() => !document.querySelector(".sb-layer")?.dataset.pop, null, { timeout: 15000 });

  // the line-ups bar, from the settings' row
  await page.keyboard.press("b");
  await page.waitForSelector(".sb-panel");
  await page.click(".sb-row[data-row=lineupsNow]");
  await waitLayer("pop", "lineups", 5000);
  await page.waitForTimeout(1500);
  await shot("12-lineups-bar");
  await page.waitForTimeout(4000);
  await shot("13-lineups-bar-defence");
  await page.keyboard.press("Escape");
  await page.waitForTimeout(400);
  check((await layer("pop")) !== "lineups", "Back closes the line-ups");

  // before kick-off: the game in 18 minutes on its own event channel
  const evChannel = soonGame.channels.find((c) => c.why === "Named for this game") ?? soonGame.channels[0];
  await page.goto(app.url + "#/watch/" + encodeURIComponent(evChannel.key));
  await waitLayer("phase", "pre", 20000);
  await waitLayer("pop", "lineups", 20000);
  await bannerGone();
  await page.waitForTimeout(300);
  await shot("14-pre-kick-off-lineups");
  await page.keyboard.press("Escape");
  await page.waitForTimeout(800);
  await shot("15-pre-kick-off-strip");
  check(await page.evaluate(() => getComputedStyle(document.querySelector(".sb-layer button")).display !== "none"), "LINE-UPS IN is there to click");
  await page.keyboard.press("Enter");
  await waitLayer("pop", "lineups", 3000);
  check(true, "OK on LINE-UPS IN opens the line-ups");
  await page.keyboard.press("Escape");

  // Home's row and Search
  await page.goto(app.url + "#/home");
  await page.waitForSelector('.lr[data-row="coming"] .lc-coming canvas', { timeout: 10000 });
  await page.waitForTimeout(1200);
  check((await page.locator(".lr-label").allTextContents()).includes("Coming up on your channels"), "Home has Coming up on your channels");
  check((await page.locator('.lr[data-row="coming"] .lc-coming').count()) >= 2, "its games as Coming up's posters");
  await page.locator('.lr[data-row="coming"] .lc-coming').first().focus();
  await page.waitForTimeout(800);
  await shot("16-home-sport-row");
  await page.goto(app.url + "#/search");
  await page.fill(".search-input", "harbour");
  await page.waitForTimeout(900);
  check((await page.locator(".row-title").allTextContents()).includes("Sports"), "Search finds the club's game");
  await shot("17-search-sports");
} catch (e) {
  problems.push("stopped: " + (e?.message ?? e));
  await shot("zz-stopped").catch(() => undefined);
} finally {
  await browser.close();
  await app.close();
  await espn.close();
  await provider.close();
  m3u.close();
  fs.rmSync(tmp, { recursive: true, force: true });
}

if (problems.length) {
  console.log("\n" + problems.join("\n"));
  process.exit(1);
}
console.log("\nAll sports checks passed.");
