// Home, What's new and Settings in a real browser, against a made-up provider, a made-up ESPN and a made-up TV
// launcher on 127.0.0.1 (server/test/fakeProvider.ts, fakeEspn.ts, fakeLauncher.ts): signed in with the provider's M3U
// (and a second playlist of sports channels, so Coming up has the made-up games), Home drawn and walked with the keys,
// then What's new (its page, and the card after an update), each Settings page and their keys (Live TV's sections
// too: the guide's time shift, a switch, a link to Edit channels and back, a PIN set and removed, a recording margin),
// a backup and its restore, pairing with the made-up TV, and where Homefield opens. Each saved as a screenshot; the
// checks print ok or FAIL.
//
//   npm run build && npm run screenshots:home -- [output folder]
//
// Needs Playwright with its Chromium (require('playwright'); NODE_PATH=$(npm root -g) for a global one).

import fs from "node:fs";
import http from "node:http";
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
const { startFakeEspn, sportsM3u } = await import(path.join(web, "server/test/fakeEspn.ts"));
const { startServer } = require(path.join(web, "dist/server/server/src/server.js"));
const { setHosts } = require(path.join(web, "dist/server/server/src/sports/espn.js"));
const { skyHost } = require(path.join(web, "dist/server/server/src/sports/sky.js"));
const { chromium } = require("playwright");

const tmp = fs.mkdtempSync(path.join(os.tmpdir(), "homefield-home-"));
const fake = await startFakeProvider(Date.now());
const tv = await startFakeLauncher();
const espn = await startFakeEspn(Date.now());
setHosts({ site: espn.base, web: espn.base, cdn: espn.base });
skyHost.base = espn.base;
const sportsList = http.createServer((_q, r) => r.writeHead(200, { "content-type": "audio/x-mpegurl" }).end(sportsM3u(fake.base, espn.base)));
await new Promise((r) => sportsList.listen(0, "127.0.0.1", r));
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
  // The sports channels as a second playlist (Live TV's), so the made-up games are on the family's channels.
  await api("POST", "/api/live/playlists", { type: "m3u", name: "Sports", m3uUrl: `http://127.0.0.1:${sportsList.address().port}/list.m3u` });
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

  // Coming up on your channels: Sports' games as Coming up's posters, under Live now (the TV's order).
  await page.waitForSelector('.lr[data-row="coming"] .lc-coming canvas.lc-fill', { timeout: 10000 }).catch(() => undefined);
  const order = await page.locator(".lr-label").allTextContents();
  check(order.indexOf("Coming up on your channels") === order.indexOf("Live now") + 1, "Coming up on your channels comes under Live now");
  check((await page.locator('.lr[data-row="coming"] .lc-coming canvas.lc-fill').count()) >= 2, "its games are drawn as Coming up's posters");
  await page.keyboard.press("ArrowDown");
  await page.waitForTimeout(900);
  check((await focused()).cls.includes("lc-coming"), "Down comes onto Coming up");
  await shot("03-home-coming-up");

  for (let i = 0; i < 2; i++) await page.keyboard.press("ArrowDown");
  await page.waitForTimeout(700);
  check(await page.evaluate(() => document.querySelector(".lounge-panel")?.classList.contains("risen")), "the page rises for the rows below");
  await shot("04-home-day-rows");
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
  check((await page.locator('.lr[data-row="coming"] .lc-coming img.lc-pic').count()) >= 2, "Coming up's posters too, kept as pictures");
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
  await shot("05-whatsnew");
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
    await shot("06-whatsnew-after-update");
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
    // A toast from the step before (The PIN is set) gone first, so that the shot is of the page.
    await page.waitForFunction(() => !document.querySelector(".toast"), null, { timeout: 8000 }).catch(() => undefined);
    await shot(name);
  };
  await settingsPage("#/settings/general", "07-settings-general", "General");
  check((await focused()).cls.includes("st-section") && (await focused()).text === "General", "the remote starts on the sections, on General");
  check((await page.title()) === "Settings — Homefield", "the window's title says Settings");
  const sections = await page.locator(".st-section span").allTextContents();
  check(
    sections.join("|") === "General|Playlists|EPG|Appearance|Channels & categories|Playback|Remote control|Parental controls|Profiles|Other|Data and cache|About",
    "the sections are the TV's, in its order: " + sections.join(", "),
  );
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
  await shot("08-settings-start-on");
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
  await shot("09-settings-question");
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
  await shot("10-settings-backed-up");

  // Restore: what changed since put back from the file.
  await api("PUT", "/api/prefs", { favourites: [] });
  await api("PUT", "/api/settings", { "look.clock": false });
  await settingsPage("#/settings/general/general.restore", "11-settings-restore", "Restore data");
  const [chooser] = await Promise.all([page.waitForEvent("filechooser"), page.locator('[data-row-id="Choose a backup file"]').click()]);
  await chooser.setFiles(backupFile);
  await page.waitForFunction(() => /Put back/.test(document.querySelector('[data-row-id="Choose a backup file"] .st-value')?.textContent ?? ""), null, { timeout: 5000 }).catch(() => undefined);
  await page.waitForTimeout(300);
  check((await api("GET", "/api/prefs")).favourites.includes(chans.channels[3].key), "Restore data puts the favourites back");
  check((await api("GET", "/api/settings"))["look.clock"] === true && (await page.evaluate(() => !document.body.classList.contains("no-clock"))), "and the settings, applied at once");
  await shot("12-settings-restored");

  await settingsPage("#/settings/playlists", "13-settings-playlists", "Playlists");
  check((await page.locator('[data-row-id="link:#/playlists"]').count()) === 1, "Playlists has Your playlists ›");
  check((await page.locator('[data-row-id="playlists.torbox"]').count()) === 1, "and TorBox ›, as the TV has it");

  // EPG: the guide's time shift, a choice of Live TV's (kept by the server), then put back.
  await settingsPage("#/settings/epg", "14-settings-epg", "EPG");
  await page.locator('[data-row-id="live.guideShiftMin"]').click();
  await page.waitForTimeout(400);
  check((await page.locator(".st-title").textContent()) === "Guide time shift" && (await focused()).text.startsWith("None"), "Guide time shift opens its choices, on None");
  await page.keyboard.press("ArrowDown");
  await page.keyboard.press("Enter");
  await page.waitForTimeout(700);
  check((await api("GET", "/api/live/settings")).guideShiftMin === 30, "choosing +30 min shifts the guide");
  check((await page.locator(".st-title").textContent()) === "EPG" && (await focused()).text.includes("+30 min"), "and comes back to EPG, on the time shift");
  await api("POST", "/api/live/settings", { guideShiftMin: 0 });

  await settingsPage("#/settings/appearance", "15-settings-appearance", "Appearance");
  check((await page.locator('[data-row-id="live.pictureLookup"]').count()) === 1, "Appearance has Live TV's programme pictures");
  await settingsPage("#/settings/appearance/look.home", "16-settings-appearance-home", "Home");

  // Channels & categories: a switch of Live TV's, and a link to Edit channels that Back comes back from.
  await settingsPage("#/settings/channels", "17-settings-channels", "Channels & categories");
  const merged = (await api("GET", "/api/live/settings")).mergeVersions;
  await page.locator('[data-row-id="live.mergeVersions"]').click();
  await page.waitForTimeout(600);
  check((await api("GET", "/api/live/settings")).mergeVersions === !merged, "One row per channel switches");
  await api("POST", "/api/live/settings", { mergeVersions: merged });
  await page.locator('[data-row-id="link:#/edit"]').click();
  await page.waitForTimeout(900);
  check(await page.evaluate(() => location.hash === "#/edit"), "Edit channels › opens Edit channels");
  check((await page.title()) === "Edit channels — Homefield", "the window's title says Edit channels");
  await page.keyboard.press("Escape");
  await page.waitForTimeout(700);
  check(await page.evaluate(() => location.hash === "#/settings/channels") && (await focused()).text.startsWith("Edit channels"), "Back comes back to Settings, on Edit channels");

  await settingsPage("#/settings/playback", "18-settings-playback", "Playback");

  // Remote control: a button given a key of its own, then the keys put back.
  await settingsPage("#/settings/remote", "19-settings-remote", "Remote control");
  await page.locator('[data-row-id="key:info"]').click();
  await page.waitForTimeout(200);
  check(await page.locator('[data-row-id="key:info"].capturing').count() === 1, "OK on a button waits for its key");
  await shot("20-settings-remote-capture");
  await page.keyboard.press("k");
  await page.waitForTimeout(400);
  check((await api("GET", "/api/settings"))["remote.key.info"] === "k" && /\bK\b/.test(await page.locator('[data-row-id="key:info"] .st-value').textContent()), "the key pressed is the button's now");
  await page.locator('[data-row-id="Reset keys"]').click();
  await page.waitForTimeout(400);
  check((await api("GET", "/api/settings"))["remote.key.info"] === "", "Reset keys puts the keys back");

  // Parental controls: a PIN chosen on the pad (twice), the page then the PIN's, and the PIN removed again.
  await settingsPage("#/settings/parental", "21-settings-parental", "Parental controls");
  await page.locator('[data-row-id="pin.set"]').click();
  await page.waitForSelector(".layer .pin");
  await page.keyboard.type("1357", { delay: 40 });
  await page.waitForSelector(".layer .pin h2:text-is('Enter it again')");
  await page.keyboard.type("1357", { delay: 40 });
  await page.waitForSelector('[data-row-id="pin.change"]', { timeout: 5000 }).catch(() => undefined);
  await page.waitForTimeout(500);
  check((await api("GET", "/api/live/parental")).hasPin, "a PIN is set from Parental controls");
  check(await page.evaluate(() => !!document.activeElement?.closest(".st-rows")), "the remote is back on the page, on its rows");
  await shot("22-settings-parental-pin");
  await page.locator('[data-row-id="pin.remove"]').click();
  await page.waitForSelector(".dialog-card");
  await page.locator(".dialog-card button", { hasText: "Remove the PIN" }).click();
  if (await page.waitForSelector(".layer .pin", { timeout: 1500 }).catch(() => null)) await page.keyboard.type("1357", { delay: 40 });
  await page.waitForSelector('[data-row-id="pin.set"]', { timeout: 5000 }).catch(() => undefined);
  check(!(await api("GET", "/api/live/parental")).hasPin, "and removed again");

  await settingsPage("#/settings/profiles", "23-settings-profiles", "Profiles");
  check(/Family/.test(await page.locator('[data-row-id="Who\'s watching"]').textContent()), "Profiles says who's watching");
  await settingsPage("#/settings/other", "24-settings-other", "Other");
  const otherRows = await page.locator(".st-rows .st-row b").allTextContents();
  check(otherRows.join("|") === "Reminders|Recording|VOD|Subtitles", "Other has Reminders, Recording, VOD and Subtitles, as the TV has them: " + otherRows.join(", "));
  await settingsPage("#/settings/other/other.recording", "25-settings-other-recording", "Recording");
  await page.locator('[data-row-id="live.recordBefore"]').click();
  await page.waitForTimeout(400);
  await shot("26-settings-recording-before");
  await page.locator('[data-row-id="5"]').click();
  await page.waitForTimeout(600);
  check((await api("GET", "/api/live/settings")).recordBefore === 5 && (await page.locator(".st-title").textContent()) === "Recording", "a recording margin is chosen, back on Recording");
  await api("POST", "/api/live/settings", { recordBefore: 0 });

  // Every section fits, or the column scrolls to the one the remote is on.
  await page.goto(app.url + "#/settings/general");
  await page.waitForSelector(".st-rows > *");
  await page.waitForTimeout(300);
  for (let i = 0; i < 11; i++) await page.keyboard.press("ArrowDown");
  await page.waitForTimeout(400);
  check(
    (await focused()).text === "About" && (await page.evaluate(() => document.activeElement.getBoundingClientRect().bottom <= innerHeight)),
    "Down the sections reaches About, on the screen",
  );

  await settingsPage("#/settings/data", "27-settings-data", "Data and cache");
  await settingsPage("#/settings/about", "28-settings-about", "About");
  await settingsPage("#/settings/about/about.whatsnew", "29-settings-about-whatsnew", "What's new");
  check(await page.evaluate(() => document.activeElement?.classList.contains("st-rows")), "a page of notes has the remote itself");
  await page.keyboard.press("ArrowDown");
  await page.waitForTimeout(500);
  check(await page.evaluate(() => document.querySelector(".st-rows").scrollTop > 0 || document.querySelector(".st-rows").scrollHeight <= document.querySelector(".st-rows").clientHeight), "Down scrolls it");
  await page.keyboard.press("Escape");
  await page.waitForTimeout(350);
  check((await page.locator(".st-title").textContent()) === "About" && (await focused()).text.startsWith("What's new"), "Back comes back to About, on What's new");

  // Sync: paired with the made-up TV by its address and the code it shows.
  await settingsPage("#/settings/general/general.sync", "30-settings-sync", "Sync");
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
  await shot("31-settings-sync-paired");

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
  await espn.close?.();
  sportsList.close();
  fs.rmSync(tmp, { recursive: true, force: true });
}

if (problems.length) {
  console.log("\n" + problems.join("\n"));
  process.exitCode = 1;
}
