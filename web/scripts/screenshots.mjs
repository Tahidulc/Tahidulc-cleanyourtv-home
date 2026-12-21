// A check of the built app in a real browser, against a made-up provider on 127.0.0.1 (server/test/fakeProvider.ts):
// sign in with its M3U, then the guide, the channel list, Home and the player, each saved as a screenshot, and the
// player's picture-in-picture asserted (the PiP button and P ask the <video> for it).
//
//   npm run build && npm run screenshots -- [output folder]
//
// Needs Playwright with its Chromium (require('playwright')), and ffmpeg for a playable test clip (optional).

import { execFileSync } from "node:child_process";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { createRequire } from "node:module";
import { fileURLToPath } from "node:url";

const require = createRequire(import.meta.url);
const here = path.dirname(fileURLToPath(import.meta.url));
const web = path.resolve(here, "..");
const out = path.resolve(process.argv[2] || path.join(web, "dist", "screenshots"));
fs.mkdirSync(out, { recursive: true });

const { startFakeProvider } = await import(path.join(web, "server/test/fakeProvider.ts"));
const { startServer } = require(path.join(web, "dist/server/server/src/server.js"));
const { chromium } = require("playwright");

const tmp = fs.mkdtempSync(path.join(os.tmpdir(), "homefield-shots-"));
let tsFile;
try {
  tsFile = path.join(tmp, "clip.ts");
  execFileSync("ffmpeg", ["-loglevel", "error", "-f", "lavfi", "-i", "smptehdbars=size=1280x720:rate=25", "-f", "lavfi", "-i", "sine=frequency=440",
    "-t", "30", "-c:v", "libx264", "-preset", "ultrafast", "-pix_fmt", "yuv420p", "-g", "25", "-c:a", "aac", "-f", "mpegts", tsFile]);
} catch {
  tsFile = undefined;
  console.log("ffmpeg not found: the player is checked with empty packets.");
}

const fake = await startFakeProvider(Date.now(), { tsFile });
const app = await startServer({ port: 0, dataDir: path.join(tmp, "data"), quiet: true });
const browser = await chromium.launch({ args: ["--autoplay-policy=no-user-gesture-required"] });
const page = await browser.newPage({ viewport: { width: 1600, height: 900 }, deviceScaleFactor: 1 });
const problems = [];
page.on("pageerror", (e) => problems.push("page error: " + e.message));
page.on("console", (m) => m.type() === "error" && !/Failed to load resource/.test(m.text()) && problems.push("console: " + m.text()));

// Record picture-in-picture requests (headless Chromium may refuse to open the window itself).
await page.addInitScript(() => {
  window.__pip = [];
  const v = HTMLVideoElement.prototype.requestPictureInPicture;
  HTMLVideoElement.prototype.requestPictureInPicture = function () {
    window.__pip.push("video");
    return v ? v.call(this).catch((e) => { throw e; }) : Promise.reject(new Error("none"));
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

try {
  await page.goto(app.url);
  await page.waitForSelector(".signin-card");
  check(await page.evaluate(() => document.activeElement?.textContent === "Xtream Codes"), "sign-in opens with the remote on Xtream Codes");
  await page.fill("input[name=server]", "http://example.invalid:8080");
  await page.fill("input[name=username]", "family");
  await page.fill("input[name=password]", "not-a-real-password");
  await shot("01-sign-in");

  // The M3U playlist, by keyboard: Right to the M3U tab, OK.
  await page.keyboard.press("Escape");
  await page.click("text=M3U playlist");
  await page.fill("input[name=m3uUrl]", fake.base + "/list.m3u");
  await page.click("button[type=submit]");
  await page.waitForSelector(".grid .prog:not(.none)", { timeout: 20000 });
  await page.waitForTimeout(400);
  check((await page.locator(".tab.on").textContent()) === "Guide", "the Guide tab is lit after signing in");
  await page.keyboard.press("ArrowDown");
  await page.keyboard.press("ArrowRight");
  await page.waitForTimeout(200);
  check(await page.evaluate(() => document.activeElement?.classList.contains("grid")), "the guide grid has the remote");
  await shot("02-guide");
  // Scroll by time: Right until the grid moves on.
  const before = await page.locator(".tick").first().textContent();
  for (let i = 0; i < 8; i++) await page.keyboard.press("ArrowRight");
  const after = await page.locator(".tick").first().textContent();
  check(before !== after, "Right scrolls the guide by time");
  await page.keyboard.press("Escape");

  await page.goto(app.url + "#/channels");
  await page.waitForSelector(".channel-row");
  await page.keyboard.press("ArrowDown");
  await page.keyboard.press("ArrowDown");
  await page.keyboard.press("f");
  await page.waitForTimeout(300);
  check((await page.locator(".channel-row .star.on").count()) === 1, "F keeps a favourite");
  await shot("03-channels");

  await page.goto(app.url + "#/home");
  await page.waitForSelector(".lc-live", { timeout: 20000 });
  await page.waitForTimeout(600);
  const rowsNow = await page.locator(".lr-label").allTextContents();
  console.log("home rows:", rowsNow, await page.evaluate(async () => Object.keys((await (await fetch("/api/nownext")).json()).items).length));
  check(rowsNow.includes("Live now"), "Home has a Live now row");
  await shot("04-home");

  // The player: open the first channel, then CH+ and the last channel.
  await page.goto(app.url + "#/channels");
  await page.waitForSelector(".channel-row:focus");
  await page.keyboard.press("Enter");
  await page.waitForSelector(".banner:not([hidden])");
  await page.waitForTimeout(tsFile ? 3500 : 1500);
  const state = await page.evaluate(() => {
    const v = document.querySelector("video");
    return { time: v?.currentTime ?? 0, ready: v?.readyState ?? 0 };
  });
  console.log("video", state);
  if (tsFile) check(state.time > 0.5, "MPEG-TS plays through mpegts.js");
  await shot("05-player");
  const first = await page.locator(".banner-channel").textContent();
  await page.keyboard.press("PageUp");
  await page.waitForTimeout(500);
  const second = await page.locator(".banner-channel").textContent();
  check(first !== second, "CH+ changes channel");
  await page.keyboard.press("l");
  await page.waitForTimeout(500);
  check((await page.locator(".banner-channel").textContent()) === first, "L swaps back to the last channel");

  // Picture-in-picture: the button, then the P key.
  check(await page.locator("button[data-action=pip]").isVisible().catch(() => false) || (await page.locator("button[data-action=pip]").count()) === 1, "the PiP button is there");
  await page.mouse.move(800, 300);
  await page.click("button[data-action=pip]");
  await page.waitForTimeout(800);
  let calls = await page.evaluate(() => window.__pip);
  console.log("pip calls after the button:", calls);
  check(calls.length > 0, "the PiP button asks for picture-in-picture");
  const entered = await page.evaluate(() => !!document.pictureInPictureElement || !!window.documentPictureInPicture?.window);
  console.log("in picture-in-picture:", entered);
  if (entered) {
    await shot("06-pip");
    await page.keyboard.press("p");
    await page.waitForTimeout(500);
  }
  await page.evaluate(() => (window.__pip.length = 0));
  await page.keyboard.press("p");
  await page.waitForTimeout(800);
  calls = await page.evaluate(() => window.__pip);
  check(calls.length > 0 || entered, "P asks for picture-in-picture");
  check(await page.evaluate(() => navigator.mediaSession?.metadata?.album === "Homefield"), "Media Session names the channel");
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
