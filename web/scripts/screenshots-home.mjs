// Home, What's new and Settings in a real browser, against a made-up provider and a made-up TV launcher on 127.0.0.1
// (server/test/fakeProvider.ts, fakeLauncher.ts): signed in with the provider's M3U, Home drawn and walked with the
// keys, then What's new (its page, and the card after an update), each Settings page and their keys, a backup and its
// restore, pairing with the made-up TV, and where Homefield opens. Each saved as a screenshot; the checks print ok or
// FAIL.
//
//   npm run build && npm run screenshots:home -- [output folder]
//
// Needs Playwright with its Chromium (require('playwright'); NODE_PATH=$(npm root -g) for a global one).

import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { createRequire } from "node:module";
import { fileURLToPath } from "node:url";

const require = createRequire(import.meta.url);
const here = path.dirname(fileURLToPath(import.meta.url));
const web = path.resolve(here, "..");
const out = path.resolve(process.argv[2] || path.join(web, "dist", "screenshots-home"));
fs.mkdirSync(out, { recursive: true });

const { startFakeProvider } = await import(path.join(web, "server/test/fakeProvider.ts"));
const { startFakeLauncher, CODE } = await import(path.join(web, "server/test/fakeLauncher.ts"));
const { startServer } = require(path.join(web, "dist/server/server/src/server.js"));
const { chromium } = require("playwright");

const tmp = fs.mkdtempSync(path.join(os.tmpdir(), "homefield-home-"));
const fake = await startFakeProvider(Date.now());
const tv = await startFakeLauncher();
const app = await startServer({ port: 0, dataDir: path.join(tmp, "data"), quiet: true, syncTimers: false });
const browser = await chromium.launch();
const context = await browser.newContext({ viewport: { width: 1600, height: 900 }, deviceScaleFactor: 1, acceptDownloads: true });
const page = await context.newPage();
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
const api = async (method, p, body) => {
  const r = await page.request.fetch(new URL(p, app.url).toString(), { method, data: body });
  return r.json();
};
const focused = () => page.evaluate(() => {
  const el = document.activeElement;
  return { cls: el?.className ?? "", text: (el?.textContent ?? "").trim().slice(0, 80), key: el?.getAttribute("data-key") ?? "" };
});

try {
  // Signed in with the made-up M3U (its guide has a picture for some programmes), and the guide read.
  await api("POST", "/api/source", { type: "m3u", m3uUrl: fake.base + "/list.m3u" });
  for (let i = 0; i < 50; i++) {
    const s = await api("GET", "/api/status");
    if (s.channels > 0 && s.guide.programmes > 0 && !s.guide.loading) break;
    await page.waitForTimeout(200);
  }
  // A favourite, so Live now starts with it; and this version's notes as seen (signed in before the page first opened
  // would look like an update from 0.1, and What's new would come over Home).
  const chans = await api("GET", "/api/channels");
  await api("PUT", "/api/prefs", { favourites: [chans.channels[3].key] });
  const version = JSON.parse(fs.readFileSync(path.join(web, "package.json"), "utf8")).version;
  await api("PUT", "/api/settings", { "shell.seenVersion": version });

  // ---- Home ----------------------------------------------------------------------------------------------------------
  await page.goto(app.url + "#/home");
  await page.waitForSelector(".lc-live", { timeout: 20000 });
  await page.waitForTimeout(900);
  const labels = await page.locator(".lr-label").allTextContents();
  console.log("home rows:", labels);
  check(labels.some((l) => /live now/i.test(l)), "Home has a Live now row");
  check((await page.locator(".spot-track .lc-spot").count()) > 0, "the spotlight has cards");
  check((await focused()).cls.includes("lc-spot"), "Home opens with the remote on the spotlight");
  await shot("01-home");

  await page.keyboard.press("ArrowRight");
  await page.waitForTimeout(500);
  check(await page.evaluate(() => document.activeElement?.style.getPropertyValue("--away") === "0"), "Right moves along the spotlight");
  await page.keyboard.press("ArrowLeft");
  await page.keyboard.press("ArrowDown");
  await page.waitForTimeout(600);
  const live = await focused();
  check(live.cls.includes("lc-live") && live.key === chans.channels[3].key, "Down comes onto Live now, the favourite first");
  for (let i = 0; i < 4; i++) await page.keyboard.press("ArrowRight");
  await page.waitForTimeout(600);
  await shot("02-home-live-now");
  check(await page.evaluate(() => document.querySelectorAll(".lr.on-row .lc.passed").length > 0), "the row slides, the cards passed dimmed");

  for (let i = 0; i < 3; i++) await page.keyboard.press("ArrowDown");
  await page.waitForTimeout(700);
  check(await page.evaluate(() => document.querySelector(".lounge-panel")?.classList.contains("risen")), "the page rises for the rows below");
  await shot("03-home-day-rows");
  for (let i = 0; i < 8; i++) {
    await page.keyboard.press("ArrowUp");
    await page.waitForTimeout(60);
  }
  await page.waitForTimeout(300);
  const top = await focused();
  check(top.cls.includes("tab") && top.text === "Home", "Up past the spotlight reaches the top bar, on Home's tab");
  await page.keyboard.press("ArrowDown");
  await page.waitForTimeout(300);
  check((await focused()).cls.includes("lc-spot"), "Down from the bar comes back onto the spotlight");

  // Kept for a fast start: drawn at once from this browser's copy before the server answers.
  check(await page.evaluate(() => !!localStorage.getItem("homefield.home")), "Home keeps a copy for a fast start");
  await page.route("**/api/channels", async (r) => {
    await new Promise((ok) => setTimeout(ok, 1500));
    await r.continue().catch(() => undefined);
  });
  await page.reload();
  await page.waitForSelector(".lc-live", { timeout: 1200 }).then(
    () => check(true, "Home is drawn from its copy before the channels come"),
    () => check(false, "Home is drawn from its copy before the channels come"),
  );
  await page.unroute("**/api/channels");
  check((await page.title()) === "Homefield", "the window's title on Home is Homefield");

  // ---- What's new ----------------------------------------------------------------------------------------------------
  await page.goto(app.url + "#/whatsnew");
  await page.waitForSelector(".page-whatsnew .dialog-card");
  await page.waitForTimeout(300);
  check((await page.locator(".page-whatsnew .dialog-title").textContent()) === "Homefield " + version, "What's new names this version");
  check((await page.locator(".page-whatsnew .dialog-notes li").count()) >= 3, "What's new lists the version's notes");
  check((await focused()).text === "OK", "the remote is on OK");
  check((await page.title()) === "What's new — Homefield", "the window's title says What's new");
  await shot("04-whatsnew");
  await page.keyboard.press("Enter");
  await page.waitForTimeout(400);
  check(await page.evaluate(() => location.hash === "#/home"), "OK goes back to the page before");

  // The card over the page Homefield opens on, once, after an update (the version seen noted as the one before).
  await api("PUT", "/api/settings", { "shell.seenVersion": "0.1.0" });
  await page.reload();
  const card = await page.waitForSelector(".dialog .dialog-card.tell", { timeout: 8000 }).catch(() => null);
  check(!!card, "after an update, What's new comes once over Home");
  if (card) {
    await page.waitForTimeout(400);
    await shot("05-whatsnew-after-update");
    await page.keyboard.press("Enter");
    await page.waitForTimeout(300);
    check((await page.locator(".dialog").count()) === 0 && (await focused()).cls.includes("lc-spot"), "OK closes it, the remote back on Home");
  }
  check((await api("GET", "/api/settings"))["shell.seenVersion"] === version, "the version's notes are noted as seen");
  await page.reload();
  await page.waitForSelector(".lc-live");
  await page.waitForTimeout(800);
  check((await page.locator(".dialog").count()) === 0, "and not shown again");

  // ---- Settings --------------------------------------------------------------------------------------------------------
  const settingsPage = async (hash, name, title) => {
    await page.goto(app.url + hash);
    await page.waitForSelector(".st-rows > *");
    await page.waitForTimeout(450);
    if (title) check((await page.locator(".st-title").textContent()) === title, `Settings opens on ${title}`);
    await shot(name);
  };
  await settingsPage("#/settings/general", "06-settings-general", "General");
  check((await focused()).cls.includes("st-section") && (await focused()).text === "General", "the remote starts on the sections, on General");
  check((await page.title()) === "Settings — Homefield", "the window's title says Settings");
  await page.keyboard.press("ArrowDown");
  await page.waitForTimeout(300);
  check((await page.locator(".st-title").textContent()) === "Playlists", "Down the sections shows each section's page beside them");
  await page.keyboard.press("ArrowUp");
  await page.keyboard.press("ArrowUp");
  await page.waitForTimeout(200);
  check((await focused()).cls.includes("tab") && (await page.evaluate(() => document.activeElement?.getAttribute("data-tab"))) === "settings", "Up past the first section reaches the cog");
  await page.keyboard.press("ArrowDown");
  await page.keyboard.press("ArrowRight");
  await page.waitForTimeout(250);
  check((await focused()).text.startsWith("Start on"), "Right goes into the page, on its first row");
  await page.keyboard.press("ArrowDown");
  await page.keyboard.press("Enter");
  await page.waitForTimeout(300);
  check((await api("GET", "/api/settings"))["general.buttonSounds"] === false, "OK on Button sounds switches it off");
  await page.keyboard.press("Enter");
  await page.waitForTimeout(300);
  check((await api("GET", "/api/settings"))["general.buttonSounds"] === true, "and on again");
  // A choice: its page of radio rows, the one in use ticked; OK keeps one and comes back.
  await page.keyboard.press("ArrowUp");
  await page.keyboard.press("Enter");
  await page.waitForTimeout(350);
  check((await page.locator(".st-title").textContent()) === "Start on" && (await focused()).text.startsWith("Where you left off"), "OK on Start on opens its choices, on the one in use");
  await shot("07-settings-start-on");
  await page.keyboard.press("ArrowDown");
  await page.keyboard.press("Enter");
  await page.waitForTimeout(350);
  check((await api("GET", "/api/settings"))["general.startOn"] === "channel", "choosing Last channel keeps it");
  check((await page.locator(".st-title").textContent()) === "General" && (await focused()).text.includes("Last channel"), "and comes back to General, on Start on");
  await api("PUT", "/api/settings", { "general.startOn": "resume" });

  // A question in a card: Back answers no, and nothing is removed.
  await page.locator('[data-row-id="remove"]').click();
  await page.waitForSelector(".dialog-card");
  await page.waitForTimeout(250);
  check((await focused()).text === "Cancel", "Remove everything asks first, the remote on Cancel");
  await shot("08-settings-question");
  await page.keyboard.press("Escape");
  await page.waitForTimeout(250);
  check((await page.locator(".dialog").count()) === 0 && (await api("GET", "/api/status")).configured, "Back answers no: nothing removed");

  // Back up: a file in the downloads with favourites and settings, never the login.
  const [download] = await Promise.all([page.waitForEvent("download"), page.locator('[data-row-id="backup"]').click()]);
  const backupFile = path.join(tmp, download.suggestedFilename());
  await download.saveAs(backupFile);
  const backupText = fs.readFileSync(backupFile, "utf8");
  const made = JSON.parse(backupText);
  check(made.kind === "backup" && made.prefs.favourites.includes(chans.channels[3].key), "Back up data saves the favourites and settings in a file");
  check(!backupText.includes(fake.base) && !/password|list\.m3u/i.test(backupText), "the backup has no login or playlist address in it");
  await page.waitForTimeout(300);
  await shot("09-settings-backed-up");

  // Restore: what changed since put back from the file.
  await api("PUT", "/api/prefs", { favourites: [] });
  await api("PUT", "/api/settings", { "look.clock": false });
  await settingsPage("#/settings/general/general.restore", "10-settings-restore", "Restore data");
  const [chooser] = await Promise.all([page.waitForEvent("filechooser"), page.locator('[data-row-id="Choose a backup file"]').click()]);
  await chooser.setFiles(backupFile);
  await page.waitForFunction(() => /Put back/.test(document.querySelector('[data-row-id="Choose a backup file"] .st-value')?.textContent ?? ""), null, { timeout: 5000 }).catch(() => undefined);
  await page.waitForTimeout(300);
  check((await api("GET", "/api/prefs")).favourites.includes(chans.channels[3].key), "Restore data puts the favourites back");
  check((await api("GET", "/api/settings"))["look.clock"] === true && (await page.evaluate(() => !document.body.classList.contains("no-clock"))), "and the settings, applied at once");
  await shot("11-settings-restored");

  await settingsPage("#/settings/playlists", "12-settings-playlists", "Playlists");
  await settingsPage("#/settings/appearance", "13-settings-appearance", "Appearance");
  await settingsPage("#/settings/appearance/look.home", "14-settings-appearance-home", "Home");
  await settingsPage("#/settings/playback", "15-settings-playback", "Playback");

  // Remote control: a button given a key of its own, then the keys put back.
  await settingsPage("#/settings/remote", "16-settings-remote", "Remote control");
  await page.locator('[data-row-id="key:info"]').click();
  await page.waitForTimeout(200);
  check(await page.locator('[data-row-id="key:info"].capturing').count() === 1, "OK on a button waits for its key");
  await shot("17-settings-remote-capture");
  await page.keyboard.press("k");
  await page.waitForTimeout(400);
  check((await api("GET", "/api/settings"))["remote.key.info"] === "k" && /\bK\b/.test(await page.locator('[data-row-id="key:info"] .st-value').textContent()), "the key pressed is the button's now");
  await page.locator('[data-row-id="Reset keys"]').click();
  await page.waitForTimeout(400);
  check((await api("GET", "/api/settings"))["remote.key.info"] === "", "Reset keys puts the keys back");

  await settingsPage("#/settings/data", "18-settings-data", "Data and cache");
  await settingsPage("#/settings/about", "19-settings-about", "About");
  await settingsPage("#/settings/about/about.whatsnew", "20-settings-about-whatsnew", "What's new");
  check(await page.evaluate(() => document.activeElement?.classList.contains("st-rows")), "a page of notes has the remote itself");
  await page.keyboard.press("ArrowDown");
  await page.waitForTimeout(500);
  check(await page.evaluate(() => document.querySelector(".st-rows").scrollTop > 0 || document.querySelector(".st-rows").scrollHeight <= document.querySelector(".st-rows").clientHeight), "Down scrolls it");
  await page.keyboard.press("Escape");
  await page.waitForTimeout(350);
  check((await page.locator(".st-title").textContent()) === "About" && (await focused()).text.startsWith("What's new"), "Back comes back to About, on What's new");

  // Sync: paired with the made-up TV by its address and the code it shows.
  await settingsPage("#/settings/general/general.sync", "21-settings-sync", "Sync");
  await page.locator('input[data-row="tv"]').fill("127.0.0.1:" + tv.port);
  await page.locator('input[data-row="tv"]').press("Enter");
  await page.waitForSelector('input[data-row="code"]', { timeout: 5000 });
  await page.locator('input[data-row="code"]').fill(CODE);
  await page.locator('input[data-row="code"]').press("Enter");
  await page.waitForSelector('[data-row-id="Paired with"]', { timeout: 5000 }).catch(() => undefined);
  await page.locator('[data-row-id="Sync now"]').click();
  await page.waitForTimeout(1200);
  const sync = await api("GET", "/api/sync");
  check(sync.paired && sync.tv === "Living room TV" && sync.synced > 0, "paired with the TV, and synced");
  // (The family's playlists are listed by host, and the made-up provider's is 127.0.0.1 too: the TV's is with its port.)
  const said = JSON.stringify(sync);
  check(!said.includes("ab".repeat(24)) && !said.includes("127.0.0.1:" + tv.port) && !("address" in sync) && !("port" in sync), "the page is never told the TV's token or address");
  check(tv.calls.some((c) => c.path === "/sync" && (c.body.items ?? []).some((x) => x.type === "livefav")), "the favourites went to the TV");
  await page.goto(app.url + "#/settings/general/general.sync");
  await page.waitForSelector('[data-row-id="Paired with"]');
  await page.waitForTimeout(400);
  await shot("22-settings-sync-paired");

  // Where it left off: opened with no page named, Homefield opens where it was (Start on: Where you left off).
  await page.goto(app.url + "#/guide");
  await page.waitForTimeout(800);
  await page.goto(app.url);
  await page.waitForTimeout(800);
  check(await page.evaluate(() => location.hash === "#/guide"), "opened again, Homefield is where it left off");
  await api("PUT", "/api/settings", { "general.startOn": "home" });
  await page.reload();
  await page.waitForTimeout(800);
  await page.goto(app.url);
  await page.waitForTimeout(800);
  check(await page.evaluate(() => location.hash === "#/home"), "with Start on Home, it opens on Home");

  // Performance › Light: nothing glides or grows.
  await api("PUT", "/api/settings", { "look.motion": "light" });
  await page.reload();
  await page.waitForSelector(".lc-live");
  await page.waitForTimeout(600);
  check(await page.evaluate(() => document.body.classList.contains("light") && getComputedStyle(document.activeElement).transform === "none"), "Light: the remote's card doesn't grow");
} catch (e) {
  // A step that couldn't go on: said with the checks that failed before it.
  problems.push("stopped: " + String(e?.message ?? e).split("\n")[0]);
} finally {
  await browser.close();
  await app.close();
  await tv.close();
  await fake.close();
  fs.rmSync(tmp, { recursive: true, force: true });
}

if (problems.length) {
  console.log("\n" + problems.join("\n"));
  process.exitCode = 1;
}
