// Live TV checked in a real browser, against the made-up provider in live mode (server/test/fakeProvider.ts): the guide
// with programme pictures and its marks, catch-up from the guide, the archive and the player (Start over), reminders and
// a reminder's card (that browser's clock set a minute before the programme), recordings made by the server and played
// back, Edit channels, a channel's quality, a second playlist, the parental PIN and a locked channel, profiles and Kids
// Home. Each is saved as a screenshot, and what it should do is asserted.
//
//   npm run build && npm run screenshots:live -- [output folder]
//
// Needs Playwright with its Chromium (require('playwright')), and ffmpeg for a clip that is served as a live stream,
// recorded and played back.

import { execFileSync } from "node:child_process";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { createRequire } from "node:module";
import { fileURLToPath } from "node:url";

const require = createRequire(import.meta.url);
const here = path.dirname(fileURLToPath(import.meta.url));
const web = path.resolve(here, "..");
const out = path.resolve(process.argv[2] || path.join(web, "dist", "screenshots-live"));
fs.mkdirSync(out, { recursive: true });

const { startFakeProvider } = await import(path.join(web, "server/test/fakeProvider.ts"));
const { startServer } = require(path.join(web, "dist/server/server/src/server.js"));
const { chromium } = require("playwright");

const tmp = fs.mkdtempSync(path.join(os.tmpdir(), "homefield-live-shots-"));
const CLIP_S = 30;
const tsFile = path.join(tmp, "clip.ts");
try {
  execFileSync("ffmpeg", ["-loglevel", "error", "-f", "lavfi", "-i", "smptehdbars=size=1280x720:rate=25", "-f", "lavfi", "-i", "sine=frequency=440",
    "-t", String(CLIP_S), "-c:v", "libx264", "-preset", "ultrafast", "-pix_fmt", "yuv420p", "-g", "25", "-c:a", "aac", "-f", "mpegts", tsFile]);
} catch {
  fs.rmSync(tmp, { recursive: true, force: true });
  console.error("This check needs ffmpeg: a clip to serve as a live stream, to record and to play back.");
  process.exit(1);
}

// The clip comes as a live stream does, about a second of it each second.
const fake = await startFakeProvider(Date.now(), { tsFile, live: true, tsRate: Math.ceil(fs.statSync(tsFile).size / CLIP_S) });
const app = await startServer({ port: 0, dataDir: path.join(tmp, "data"), quiet: true, tvmaze: fake.base + "/tvmaze" });
const browser = await chromium.launch({ args: ["--autoplay-policy=no-user-gesture-required"] });
const VIEW = { viewport: { width: 1600, height: 900 }, deviceScaleFactor: 1 };
const context = await browser.newContext(VIEW);
const page = await context.newPage();
const problems = [];
const watchPage = (p) => {
  p.on("pageerror", (e) => problems.push("page error: " + e.message));
  p.on("console", (m) => m.type() === "error" && !/Failed to load resource/.test(m.text()) && problems.push("console: " + m.text()));
};
watchPage(page);

const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const enc = encodeURIComponent;
/** A value for a CSS attribute selector in double quotes. */
const q = (s) => s.replace(/["\\]/g, "\\$&");

async function api(p, method = "GET", body) {
  const r = await fetch(new URL(p, app.url), {
    method,
    headers: body === undefined ? undefined : { "content-type": "application/json" },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  const data = await r.json().catch(() => ({}));
  if (!r.ok) throw new Error(`${method} ${p}: ${r.status} ${data.error ?? ""}`);
  return data;
}

/** fn's answer once it is truthy (or its last one after ms). */
async function until(fn, ms = 10_000, step = 250) {
  const end = Date.now() + ms;
  for (;;) {
    const v = await fn().catch(() => undefined);
    if (v || Date.now() > end) return v;
    await sleep(step);
  }
}

const shot = async (name, p = page) => {
  const file = path.join(out, name + ".png");
  // A layer that has just opened is shown as it ends up, not halfway through its fade.
  await p.screenshot({ path: file, animations: "disabled" });
  console.log("saved", file);
};
const check = (ok, what) => {
  if (!ok) problems.push("failed: " + what);
  console.log((ok ? "ok   " : "FAIL ") + what);
};
const hash = (p = page) => p.evaluate(() => location.hash);
/** Until the toasts of the step before have gone, so they don't stand over the next screenshot. */
const toastsGone = (p = page) => p.waitForFunction(() => !document.querySelector(".toast"), null, { timeout: 8000 }).catch(() => {});
const go = async (h, p = page) => {
  await p.goto(app.url + h);
  await p.waitForTimeout(300);
};
/** Puts the remote on an element, as ui/focus.ts does. */
const focusOn = (sel, p = page) =>
  p.evaluate((sel) => {
    const el = document.querySelector(sel);
    if (!el) return false;
    if (!el.hasAttribute("tabindex") && !/^(INPUT|BUTTON|SELECT|TEXTAREA|A)$/.test(el.tagName)) el.tabIndex = -1;
    el.focus();
    el.scrollIntoView({ block: "nearest" });
    return document.activeElement === el;
  }, sel);
const menuLabels = (p = page) => p.locator(".layer .menu-item .menu-label").allTextContents();
const openMenu = async (p = page) => {
  await p.keyboard.press("m");
  await p.waitForSelector(".layer .menu");
};
const chooseItem = (label, p = page) =>
  p
    .locator(".layer .menu-item")
    .filter({ has: p.locator(".menu-label", { hasText: new RegExp(`^(✓ )?${label.replace(/[.*+?^${}()|[\]\\]/g, "\\$&")}$`) }) })
    .last()
    .click();
/** The video of the screen on now: the live player's, or catch-up's and recordings' (.replay). */
const videoTime = (replay, p = page) =>
  p.evaluate((sel) => document.querySelector(sel)?.currentTime ?? 0, replay ? ".player.replay .player-stage video" : ".player:not(.replay) .player-stage video");
const playing = (replay = false, p = page) => until(async () => (await videoTime(replay, p)) > 1, 15_000);
/** The PIN typed when the pad comes up (a change the server only takes with it). */
const pinIfAsked = async (pin, gone, p = page) => {
  const which = await Promise.race([
    p.waitForSelector(".layer .pin", { timeout: 5000 }).then(() => "pin"),
    p.waitForSelector(gone, { state: "detached", timeout: 5000 }).then(() => "gone"),
  ]).catch(() => "neither");
  if (which === "pin") await p.keyboard.type(pin, { delay: 50 });
};

try {
  // Signed in with the M3U.
  await page.goto(app.url);
  await page.waitForSelector(".signin-card");
  await page.click("text=M3U playlist");
  await page.fill("input[name=m3uUrl]", fake.base + "/list.m3u");
  await page.click("button[type=submit]");
  await page.waitForSelector(".grid .prog:not(.none)", { timeout: 20000 });
  await page.waitForTimeout(600);

  let { channels } = await api("/api/channels");
  const find = (name) => channels.find((c) => c.name === name);
  const news = find("Homefield News");
  const arena = channels.find((c) => c.name.startsWith("Arena Sport 1"));
  const [arena2, kick, cinema, nature] = ["Arena Sport 2", "Kick Off TV", "Cinema Classics", "Nature Planet"].map(find);
  check(
    channels.filter((c) => c.name.startsWith("Arena Sport 1")).length === 1 && arena.versions?.map((v) => v.label).join() === "FHD,Standard,SD",
    "Arena Sport 1's three qualities are one row (FHD, Standard, SD)",
  );
  check(news.archiveDays === 3, "Homefield News keeps three days of catch-up");

  // The guide: the programme's picture in the band; M on the one to come: Remind me; on Arena Sport 1: Record.
  await focusOn(".grid");
  await page.waitForSelector(".band-picture.has-picture img", { timeout: 10000 }).catch(() => undefined);
  check(await page.evaluate(() => (document.querySelector(".band-picture.has-picture img")?.naturalWidth ?? 0) > 0), "the guide's band shows the programme's picture");
  await page.keyboard.press("ArrowRight");
  await page.waitForTimeout(400);
  const remindTitle = await page.locator(".band-title").textContent();
  await openMenu();
  let labels = await menuLabels();
  check(labels.includes("Remind me") && labels.includes("Record"), "M on a programme to come offers Remind me and Record");
  await page.waitForTimeout(500);
  await shot("02-guide-programme-menu");
  await chooseItem("Remind me");
  await page.waitForTimeout(600);
  let reminders = await api("/api/live/reminders");
  check(reminders.length === 1 && reminders[0].key === news.key && reminders[0].title === remindTitle, "Remind me keeps the reminder on the server");
  check((await page.locator(".grid .prog .icon-bell").count()) >= 1, "the guide marks it with a bell");

  // All channels lists them category by category, as the family ordered them.
  for (let i = channels.indexOf(arena); i > 0; i--) await page.keyboard.press("ArrowDown");
  await page.waitForTimeout(400);
  check((await page.locator(".band-channel").textContent()).includes(arena.name), "Down to " + arena.name);
  await openMenu();
  await chooseItem("Record");
  await page.waitForTimeout(600);
  let recs = await api("/api/live/recordings");
  check(recs.some((r) => r.key === arena.key && (r.state === "recording" || r.state === "scheduled")), "Record keeps a recording of " + arena.name);
  check((await page.locator(".grid .prog .icon-rec").count()) >= 1, "the guide marks the programme to be recorded");
  for (let i = channels.indexOf(arena); i > 0; i--) await page.keyboard.press("ArrowUp");
  await page.waitForSelector(".band-picture.has-picture img", { timeout: 8000 }).catch(() => undefined);
  await page.waitForTimeout(400);
  check((await page.locator(".band-meta").textContent()).includes("Reminder set"), "the band says a reminder is set");
  await shot("01-guide-pictures-and-marks");

  // Catch-up from the guide: Left to a programme gone by, OK plays it from the provider's archive.
  await page.keyboard.press("ArrowLeft");
  await page.waitForTimeout(300);
  await page.keyboard.press("ArrowLeft");
  await page.waitForTimeout(1200);
  check((await page.locator(".band-meta").textContent()).includes("Catch-up"), "a programme gone by that the archive keeps: the band offers catch-up");
  check((await page.locator(".grid .prog.past .icon-replay").count()) > 0, "programmes the archive keeps are marked");
  await shot("03-guide-catch-up");
  let asked = fake.requests.length;
  await page.keyboard.press("Enter");
  await until(async () => (await hash()).startsWith("#/replay/c/"), 5000);
  check((await hash()).startsWith("#/replay/c/" + enc(news.key) + "/"), "OK on it opens catch-up");
  check(await playing(true), "the programme plays from the archive");
  check(fake.requests.slice(asked).some((r) => r.url.startsWith("/archive/1.ts?utc=")), "asked of the provider's archive (its catchup-source)");
  await page.keyboard.press("i");
  await page.waitForTimeout(400);
  await shot("04-catch-up-playing");
  await page.keyboard.press("Escape");
  await until(async () => (await hash()).startsWith("#/guide"), 5000);
  check((await hash()).startsWith("#/guide"), "Back leaves catch-up for the guide");

  // The channel's programme archive.
  await go("#/archive/" + enc(news.key));
  await page.waitForSelector(".archive-row", { timeout: 8000 });
  const kept = await page.locator(".archive-row").count();
  check(kept > 0, `the programme archive lists today's programmes (${kept})`);
  check(await page.evaluate(() => document.activeElement?.classList.contains("archive-row") && !document.activeElement.nextElementSibling), "the latest is at the remote");
  await shot("05-programme-archive");

  // The player: the programme's picture in the banner; M: Start over.
  await go("#/watch/" + enc(news.key));
  await page.waitForSelector(".banner:not([hidden])");
  check(await playing(), "the channel plays");
  await page.keyboard.press("i");
  await page.waitForSelector(".banner-picture.has-picture img", { timeout: 8000 }).catch(() => undefined);
  check(await page.evaluate(() => (document.querySelector(".banner-picture.has-picture img")?.naturalWidth ?? 0) > 0), "the player's banner shows the programme's picture");
  await page.waitForTimeout(300);
  await shot("06-player-banner-picture");
  await openMenu();
  labels = await menuLabels();
  check(labels.includes("Start over") && !labels.includes("Watch live"), "M in the player offers Start over (and no Watch live)");
  await shot("07-player-menu");
  asked = fake.requests.length;
  await chooseItem("Start over");
  await until(async () => (await hash()).startsWith("#/replay/c/"), 5000);
  check(await playing(true), "Start over plays the programme on now from its beginning");
  check(fake.requests.slice(asked).some((r) => r.url.startsWith("/archive/1.ts?utc=")), "from the provider's archive");
  check((await page.locator(".replay-osd .label").textContent()) === "Start over", "labelled Start over");
  check(await page.locator(".replay-row button", { hasText: "Live" }).isVisible(), "with the way back to live");
  await page.keyboard.press("i");
  await page.waitForTimeout(400);
  await shot("08-start-over");
  await page.keyboard.press("Escape");
  await page.waitForTimeout(500);

  // Reminders: a second one, the list.
  const natureNext = (await api("/api/epg", "POST", { keys: [nature.key], from: Date.now(), to: Date.now() + 8 * 3600_000 })).programmes[nature.key].find(
    (p) => p.start > Date.now() + 5 * 60_000,
  );
  await api("/api/live/reminders", "POST", { key: nature.key, start: natureNext.start });
  await go("#/reminders");
  check(await until(async () => (await page.locator(".live-row").count()) === 2, 5000), "Reminders lists both, soonest first");
  await shot("09-reminders");

  // A reminder's card: another browser whose clock is a minute and a bit before the programme.
  const r1 = (await api("/api/live/reminders")).find((r) => r.key === news.key);
  const ctxB = await browser.newContext(VIEW);
  await ctxB.clock.install({ time: r1.start - 70_000 });
  const pageB = await ctxB.newPage();
  watchPage(pageB);
  await pageB.goto(app.url + "#/guide");
  await pageB.waitForSelector(".grid .prog:not(.none)", { timeout: 10000 });
  await pageB.waitForTimeout(1000);
  await pageB.clock.fastForward(20_000);
  const card = await pageB.waitForSelector(".reminder-card", { timeout: 20_000 }).catch(() => null);
  check(!!card, "a minute before, the reminder's card comes up");
  if (card) {
    check((await pageB.locator(".reminder-card h2").textContent()) === r1.title, "with the programme's title");
    await pageB.waitForTimeout(400);
    await shot("10-reminder-card", pageB);
    await pageB.keyboard.press("Enter");
    await until(async () => (await hash(pageB)).startsWith("#/watch/" + enc(news.key)), 5000);
    check((await hash(pageB)).startsWith("#/watch/" + enc(news.key)), "Watch now switches to its channel");
    check(await until(async () => !(await api("/api/live/reminders")).some((r) => r.id === r1.id), 5000), "and lets the reminder go");
  }
  await ctxB.close();

  // Recordings: Record now on two channels, one more set for later; one stopped and played back.
  await go("#/channels");
  for (const c of [kick, arena2]) {
    await page.waitForSelector(`.channel-row[data-key="${q(c.key)}"]`);
    await focusOn(`.channel-row[data-key="${q(c.key)}"]`);
    await openMenu();
    await chooseItem("Record now");
    await page.waitForTimeout(400);
  }
  recs = await api("/api/live/recordings");
  check([kick, arena2].every((c) => recs.some((r) => r.key === c.key && r.state === "recording")), "Record now records what is on, at once");
  const cin = (await api("/api/epg", "POST", { keys: [cinema.key], from: Date.now(), to: Date.now() + 8 * 3600_000 })).programmes[cinema.key].find(
    (p) => p.start > Date.now() + 10 * 60_000,
  );
  await api("/api/live/recordings", "POST", { key: cinema.key, start: cin.start, end: cin.stop, title: cin.title, desc: cin.desc });
  const kickRec = await until(async () => (await api("/api/live/recordings")).find((r) => r.key === kick.key && r.seconds >= 10), 45_000, 1000);
  check(!!kickRec, "the recording grows as the stream comes (10 s)");
  await go("#/recordings");
  await page.waitForSelector(".live-row");
  if (kickRec) {
    await focusOn(`.live-row[data-id="${q(kickRec.id)}"]`);
    await openMenu();
    await chooseItem("Stop recording");
    const done = await until(async () => (await api("/api/live/recordings")).find((r) => r.id === kickRec.id && r.state === "ready"), 10_000);
    check(!!done, `Stop recording keeps what was recorded (${done?.seconds ?? 0} s, ${done?.bytes ?? 0} bytes)`);
  }
  await page.waitForTimeout(800);
  const sections = await page.locator(".live-section .row-title").allTextContents();
  check(["Recording now", "Set to record", "Recorded"].every((s) => sections.includes(s)), "Recordings: being recorded, set to record, recorded");
  await shot("11-recordings");
  if (kickRec) {
    await focusOn(`.live-row[data-id="${q(kickRec.id)}"]`);
    await page.keyboard.press("Enter");
    await until(async () => (await hash()).startsWith("#/replay/r/"), 5000);
    check(await playing(true), "a recording plays back (HLS, byte ranges of its one file)");
    console.log("recording's clock:", await page.locator(".replay-clock").textContent());
    await page.keyboard.press("i");
    await page.waitForTimeout(400);
    await shot("12-recording-playing");
    await page.keyboard.press("Escape");
    await page.waitForTimeout(400);
  }

  // Edit channels: rename, hide and move; a version's menu.
  await go("#/edit");
  await page.waitForSelector(".edit-group");
  await page.fill(".edit-find", "weather");
  await page.locator(".edit-row", { hasText: "Local Weather" }).click();
  await page.waitForSelector(".layer .menu");
  await chooseItem("Rename");
  await page.waitForSelector(".layer form.ask input");
  await page.fill(".layer form.ask input", "Weather Now");
  await page.click(".layer form.ask button[type=submit]");
  await page.waitForTimeout(500);
  let edits = await api("/api/live/edits");
  check(edits.channels.some((c) => c.name === "Weather Now" && c.original === "Local Weather"), "Rename, the playlist's own name kept beside it");
  await page.fill(".edit-find", "music");
  await page.locator(".edit-row", { hasText: "Music Hits" }).click();
  await page.waitForSelector(".layer .menu");
  await chooseItem("Hide it");
  await page.waitForTimeout(500);
  await page.fill(".edit-find", "");
  await focusOn('.edit-group[data-group="Sport"]');
  await page.waitForTimeout(200);
  await page.locator(".edit-row", { hasText: "Kick Off TV" }).click();
  await page.waitForSelector(".layer .menu");
  await chooseItem("Move");
  await page.keyboard.press("ArrowUp");
  await page.waitForTimeout(500);
  await page.keyboard.press("Enter");
  await page.waitForTimeout(300);
  edits = await api("/api/live/edits");
  check(edits.listed.indexOf(kick.key) < edits.listed.indexOf(arena2.key), "Move: Up carries Kick Off TV above Arena Sport 2");
  await page.locator(".edit-row", { hasText: "Arena Sport 1 SD" }).click();
  await page.waitForSelector(".layer .menu");
  labels = await menuLabels();
  check(labels.includes("Play this version"), "a version's menu offers Play this version");
  await shot("13-edit-channel-menu");
  await page.keyboard.press("Escape");
  await page.waitForTimeout(300);
  await shot("14-edit-channels");
  await page.waitForTimeout(900); // the lists follow the edits
  channels = (await api("/api/channels")).channels;
  check(!!find("Weather Now") && !find("Music Hits"), "the lists show the new name, and not the hidden channel");

  // A channel's quality, from its menu in the channel list.
  await toastsGone();
  await go("#/channels");
  await page.waitForSelector(`.channel-row[data-key="${q(arena.key)}"]`);
  await focusOn(`.channel-row[data-key="${q(arena.key)}"]`);
  await openMenu();
  await chooseItem("Quality");
  await page.waitForSelector(".layer .menu-head h2:text-is('Quality')");
  labels = await menuLabels();
  check(labels.join() === "✓ FHD,Standard,SD", "Quality lists the versions, the one that plays ticked");
  await shot("15-channel-quality");
  await chooseItem("SD");
  await page.waitForTimeout(800);
  channels = (await api("/api/channels")).channels;
  check(channels.find((c) => c.key === arena.key)?.stream === arena.versions[2].key, "SD chosen: that version plays from now on");

  // A second playlist.
  await toastsGone();
  await go("#/playlists");
  await page.waitForSelector("[data-act=add]");
  await page.click("[data-act=add]");
  await page.waitForSelector(".layer form.add-playlist");
  await page.fill(".layer input[name=name]", "Extras");
  await page.fill(".layer input[name=m3uUrl]", fake.base + "/list2.m3u");
  await page.click(".layer form.add-playlist button[type=submit]");
  check(await until(async () => (await page.locator("section.playlist").count()) === 2, 10_000), "a second playlist is added");
  await page.waitForTimeout(800);
  channels = (await api("/api/channels")).channels;
  check(!!find("Second Playlist Channel"), "its channels join the lists");
  check(find("World Report")?.backups?.length === 1 && channels.filter((c) => c.name === "World Report").length === 1, "its copy of World Report is one row with it, standing in when it drops");
  await shot("16-playlists");

  // The parents' PIN, from Settings.
  await toastsGone();
  await go("#/settings");
  await page.waitForSelector(".live-settings [data-set=pin-set]");
  await page.evaluate(() => document.querySelector(".live-settings")?.scrollIntoView());
  await page.click(".live-settings [data-set=pin-set]");
  await page.waitForSelector(".layer .pin");
  await page.keyboard.type("24", { delay: 50 });
  await page.waitForTimeout(200);
  await shot("17-choose-pin");
  await page.keyboard.type("68", { delay: 50 });
  await page.waitForSelector(".layer .pin h2:text-is('Enter it again')");
  await page.keyboard.type("2468", { delay: 50 });
  check(await until(async () => (await api("/api/live/parental")).hasPin, 5000), "a PIN is set from Settings (chosen, then again)");
  await page.waitForTimeout(800);
  await page.evaluate(() => document.querySelector(".live-settings")?.scrollIntoView());
  await shot("18-settings-live-tv");

  // A locked channel: locked from its menu, Lock now, then the player asks for the PIN.
  await go("#/channels");
  await page.waitForSelector(`.channel-row[data-key="${q(cinema.key)}"]`);
  await focusOn(`.channel-row[data-key="${q(cinema.key)}"]`);
  await openMenu();
  await chooseItem("Lock with the PIN");
  check(await until(async () => (await api("/api/live/parental")).channels.includes(cinema.key), 5000), "Lock with the PIN locks the channel");
  await go("#/settings");
  await page.waitForSelector(".live-settings [data-set=pin-lock]");
  await page.click(".live-settings [data-set=pin-lock]");
  check(await until(async () => !(await api("/api/live/parental")).openUntil, 5000), "Lock now closes what the PIN opened");
  // "Locked" once the page's lists have the lock: the player then asks for the PIN before asking for the stream.
  await page.waitForSelector(".toast:text-is('Locked')", { timeout: 5000 });
  await toastsGone();
  const refused = await fetch(new URL("/api/stream/" + enc(cinema.key), app.url));
  check(refused.status === 423, `the server refuses a locked channel's stream (${refused.status})`);
  await refused.body?.cancel();
  await go("#/watch/" + enc(cinema.key));
  await page.waitForSelector(".player-error:has-text('is locked')", { timeout: 5000 });
  await page.waitForTimeout(300);
  await shot("19-locked-channel");
  await page.keyboard.press("Enter");
  await page.waitForSelector(".layer .pin");
  await page.keyboard.type("1357", { delay: 50 });
  await page.waitForFunction(() => !!document.querySelector(".layer .pin-message")?.textContent, null, { timeout: 5000 });
  check(/isn't right/.test(await page.locator(".layer .pin-message").textContent()), "a wrong PIN is refused");
  await page.waitForTimeout(500);
  await shot("20-pin-pad");
  await page.keyboard.type("2468", { delay: 50 });
  await page.waitForSelector(".layer .pin", { state: "detached", timeout: 5000 });
  check(await playing(), "the right PIN plays the locked channel");

  // Profiles: Sam, and Robin with Kids on; Ask at the start.
  await go("#/profiles/manage");
  await page.waitForSelector(".profile.add");
  await page.click(".profile.add");
  await page.waitForSelector(".layer .profile-editor");
  await page.fill(".layer .profile-editor input.field-input", "Sam");
  await page.click('.layer .swatch-icon[title="star"]');
  await page.click(".layer .profile-editor button[type=submit]");
  await pinIfAsked("2468", ".layer .profile-editor");
  await page.waitForSelector(".layer .profile-editor", { state: "detached" });
  await page.click(".profile.add");
  await page.waitForSelector(".layer .profile-editor");
  await page.fill(".layer .profile-editor input.field-input", "Robin");
  await page.locator(".layer .profile-editor .swatch:not(.swatch-icon)").nth(3).click();
  await page.click('.layer .swatch-icon[title="kite"]');
  await page.locator(".layer .profile-editor .settings-toggle").click();
  await page.locator(".layer .profile-editor button", { hasText: "Choose its categories" }).click();
  await page.waitForSelector(".layer .kids-picker");
  let allowed = await page.locator(".layer .kids-picker .settings-toggle.on b").allTextContents();
  check(allowed.join() === "Kids", `a Kids profile's categories: children's ones by their names (${allowed.join(", ")})`);
  await page.click('.layer .kids-picker [data-group="Documentary"]');
  allowed = await page.locator(".layer .kids-picker .settings-toggle.on b").allTextContents();
  check(allowed.join() === "Documentary,Kids", `and one allowed by hand (${allowed.join(", ")})`);
  await shot("21-kids-categories");
  await page.locator(".layer .kids-picker button", { hasText: "Done" }).click();
  await page.waitForTimeout(300);
  await shot("22-profile-editor");
  await page.click(".layer .profile-editor button[type=submit]");
  await pinIfAsked("2468", ".layer .profile-editor");
  await page.waitForSelector(".layer .profile-editor", { state: "detached" });
  check((await page.getAttribute('[data-id="ask"]', "aria-checked")) === "true", "Ask at the start: on unless turned off");
  await page.click('[data-id="ask"]');
  check(await until(async () => (await api("/api/live/profiles")).ask === false, 5000), "Ask at the start, off");
  await page.waitForSelector('[data-id="ask"][aria-checked="false"]');
  await page.click('[data-id="ask"]');
  check(await until(async () => (await api("/api/live/profiles")).ask === true, 5000), "and on again");
  await page.click('[data-id="manage"]');
  await page.waitForSelector("h1:text-is(\"Who's watching?\")");
  const names = await page.locator(".profile .profile-name").allTextContents();
  check(names.join() === "Family,Sam,Robin", `Who's watching? (${names.join(", ")})`);
  await page.waitForTimeout(300);
  await shot("23-whos-watching");

  // Kids Home; Kids goes no further; leaving it asks for the PIN (locked meanwhile, as from another screen).
  await api("/api/live/lock", "POST", {});
  await page.locator(".profile", { hasText: "Robin" }).click();
  await until(async () => (await hash()) === "#/kids", 8000);
  await page.waitForSelector(".kids-tile");
  const kidsNames = await page.locator(".kids-tile .kids-name").allTextContents();
  check(
    kidsNames.length === 3 && kidsNames.every((n) => ["Kids Corner", "Nature Planet", "History Lane"].includes(n)),
    `Kids Home shows children's channels only (${kidsNames.join(", ")})`,
  );
  await page.waitForTimeout(500);
  await shot("24-kids-home");
  await page.keyboard.press("Escape");
  await page.waitForTimeout(300);
  check((await hash()) === "#/kids", "Back stays on Kids Home");
  await go("#/guide");
  check(await until(async () => (await hash()) === "#/kids", 5000), "the guide is out of a Kids profile's reach");
  const outside = await fetch(new URL("/api/stream/" + enc(news.key), app.url));
  check(outside.status === 403, `the server refuses a channel outside the Kids profile (${outside.status})`);
  await outside.body?.cancel();
  await page.waitForSelector(".kids-head a.button");
  await page.click(".kids-head a.button");
  await page.waitForSelector(".profile");
  await page.locator(".profile", { hasText: "Family" }).click();
  const pad = await page.waitForSelector(".layer .pin", { timeout: 5000 }).catch(() => null);
  check(!!pad, "leaving the Kids profile asks for the PIN");
  await page.waitForTimeout(300);
  await shot("25-leave-kids-pin");
  await page.keyboard.type("2468", { delay: 50 });
  check(await until(async () => (await hash()) === "#/home", 8000), "with it, Family's Home");

  // Ask at the start: Who's watching? when Homefield opens.
  const ctxC = await browser.newContext(VIEW);
  const pageC = await ctxC.newPage();
  watchPage(pageC);
  await pageC.goto(app.url);
  check(await until(async () => (await hash(pageC)) === "#/profiles", 8000), "Who's watching? when Homefield opens");
  await ctxC.close();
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
