// Home and the shell's server side: settings, backups, data and cache, and sync with a made-up TV launcher.

import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { afterAll, beforeAll, describe, expect, it } from "vitest";
import type { Prefs, RestoreResult, Status, SyncStatus } from "../../shared/types";
import { clean, defaults, SPEC } from "../../shared/settings";
import { appVersion, startServer, Running } from "../src/server";
import { homeAddress, placeOwn, resolveTv, wins } from "../src/sync/sync";
import { playlistKey, titleKey } from "../src/sync/keys";
import { FakeProvider, PASS, startFakeProvider, USER } from "./fakeProvider";
import { CODE, FakeLauncher, startFakeLauncher } from "./fakeLauncher";

describe("settings spec", () => {
  it("keeps only values a setting can have", () => {
    const s = clean({ "general.startOn": "guide", "look.times": "13", "general.buttonSounds": "yes", "no.such": 1 });
    expect(s["general.startOn"]).toBe("guide");
    expect(s["look.times"]).toBe("auto");
    expect(s["general.buttonSounds"]).toBe(true);
    expect("no.such" in s).toBe(false);
    for (const [k, v] of Object.entries(defaults())) expect(SPEC[k].d).toBe(v);
  });
});

describe("sync keys and rules", () => {
  it("names things as the phone and Homefield TV do", () => {
    expect(titleKey("EN - Dune: Part Two (2024) 4K")).toBe("dune part two");
    const a = playlistKey("xtream", "", "HTTP://Example.invalid:8080/", "family");
    expect(a).toMatch(/^pl:[0-9a-f]{24}$/);
    expect(playlistKey("xtream", "", "example.invalid:8080", "family")).toBe(a);
    expect(playlistKey("xtream", "", "example.invalid:8080", "other")).not.toBe(a);
  });

  it("puts this device's channels in its playlist's places", () => {
    const fam = [{ pl: "B", ch: "1" }, { pl: "A", ch: "x" }, { pl: "B", ch: "2" }, { pl: "A", ch: "y" }];
    expect(placeOwn(fam, "A", ["y", "z", "w"], 10)).toEqual([
      { pl: "B", ch: "1" }, { pl: "A", ch: "y" }, { pl: "B", ch: "2" }, { pl: "A", ch: "z" }, { pl: "A", ch: "w" },
    ]);
    expect(placeOwn(fam, "A", [], 10)).toEqual([{ pl: "B", ch: "1" }, { pl: "B", ch: "2" }]);
  });

  it("lets the later writer win, then the greater name", () => {
    const x = { type: "t", key: "k", data: {}, deleted: false };
    expect(wins({ ...x, updated: 2, from: "a" }, { ...x, updated: 1, from: "z" })).toBe(true);
    expect(wins({ ...x, updated: 1, from: "a" }, { ...x, updated: 1, from: "b" })).toBe(false);
    expect(wins({ ...x, updated: 1, from: "c" }, { ...x, updated: 1, from: "b" })).toBe(true);
  });

  it("pairs only with a TV at home", async () => {
    expect(homeAddress("192.168.1.50")).toBe(true);
    expect(homeAddress("100.101.102.103")).toBe(true);
    expect(homeAddress("fd7a:115c:a1e0::1")).toBe(true);
    expect(homeAddress("8.8.8.8")).toBe(false);
    expect(homeAddress("2001:4860::1")).toBe(false);
    await expect(resolveTv("8.8.8.8")).rejects.toThrow(/home network/);
    expect(await resolveTv("192.168.1.50")).toEqual({ host: "192.168.1.50", port: 47820 });
    expect(await resolveTv("http://192.168.1.50:5000/")).toEqual({ host: "192.168.1.50", port: 5000 });
  });
});

describe("the shell's server", () => {
  let fake: FakeProvider;
  let tv: FakeLauncher;
  let app: Running;
  let dir: string;
  const api = (p: string, init?: RequestInit) => fetch(app.url.replace(/\/$/, "") + p, init);
  const send = async <T>(p: string, body: unknown, method = "POST"): Promise<{ status: number; body: T }> => {
    const r = await api(p, { method, headers: { "content-type": "application/json" }, body: JSON.stringify(body) });
    return { status: r.status, body: (await r.json()) as T };
  };
  const syncDone = async (): Promise<SyncStatus> => {
    for (let i = 0; i < 100; i++) {
      const s = (await (await api("/api/sync")).json()) as SyncStatus;
      if (!s.busy && s.synced > 0) return s;
      await new Promise((r) => setTimeout(r, 30));
    }
    throw new Error("no sync");
  };

  beforeAll(async () => {
    fake = await startFakeProvider();
    tv = await startFakeLauncher();
    dir = fs.mkdtempSync(path.join(os.tmpdir(), "homefield-shell-"));
    app = await startServer({ port: 0, dataDir: dir, quiet: true, staticDir: path.join(dir, "no-ui"), syncTimers: false });
    const r = await send<Status>("/api/source", { type: "m3u", m3uUrl: fake.base + "/list.m3u" });
    expect(r.status).toBe(200);
  });
  afterAll(async () => {
    await app.close();
    await fake.close();
    await tv.close();
    fs.rmSync(dir, { recursive: true, force: true });
  });

  it("notes a new data folder's version as seen, never an earlier version's folder", async () => {
    const s = (await (await api("/api/settings")).json()) as Record<string, unknown>;
    expect(appVersion()).toMatch(/^\d+\.\d+\.\d+$/);
    expect(s["shell.seenVersion"]).toBe(appVersion());
    // 0.1 kept the login and the favourites, and noted no version: What's new is then the app's to show (whatsnew.ts).
    const old = fs.mkdtempSync(path.join(os.tmpdir(), "homefield-old-"));
    fs.writeFileSync(path.join(old, "prefs.json"), JSON.stringify({ favourites: [], recent: [] }));
    const other = await startServer({ port: 0, dataDir: old, quiet: true, staticDir: path.join(old, "no-ui"), syncTimers: false });
    try {
      const t = (await (await fetch(other.url.replace(/\/$/, "") + "/api/settings")).json()) as Record<string, unknown>;
      expect(t["shell.seenVersion"]).toBe("");
    } finally {
      await other.close();
      fs.rmSync(old, { recursive: true, force: true });
    }
  });

  it("keeps settings, refusing what a setting can't be", async () => {
    const r = await send<Record<string, unknown>>("/api/settings", { "general.buttonSounds": false, "look.motion": "fast" }, "PUT");
    expect(r.status).toBe(200);
    expect(r.body["general.buttonSounds"]).toBe(false);
    expect(r.body["look.motion"]).toBe("full");
    const again = (await (await api("/api/settings")).json()) as Record<string, unknown>;
    expect(again["general.buttonSounds"]).toBe(false);
    expect(fs.statSync(path.join(dir, "settings.json")).mode & 0o777).toBe(0o600);
  });

  it("backs up and puts back favourites and settings, never the login", async () => {
    await send("/api/prefs", { favourites: ["arena1.hf|Arena Sport 1"] }, "PUT");
    const r = await api("/api/backup");
    expect(r.headers.get("content-disposition")).toMatch(/attachment; filename="Homefield backup \d{4}-\d\d-\d\d\.json"/);
    const text = await r.text();
    expect(text).not.toContain(fake.base);
    const file = JSON.parse(text);
    expect(file.app).toBe("homefield-web");
    expect(file.prefs.favourites).toEqual(["arena1.hf|Arena Sport 1"]);
    expect("shell.lastRoute" in file.settings).toBe(false);
    await send("/api/prefs", { favourites: [] }, "PUT");
    await send("/api/settings", { "general.buttonSounds": true }, "PUT");
    const back = await send<RestoreResult>("/api/backup", file);
    expect(back.status).toBe(200);
    expect(back.body.favourites).toBe(1);
    const p = (await (await api("/api/prefs")).json()) as Prefs;
    expect(p.favourites).toEqual(["arena1.hf|Arena Sport 1"]);
    const s = (await (await api("/api/settings")).json()) as Record<string, unknown>;
    expect(s["general.buttonSounds"]).toBe(false);
    const tvFile = await send<{ error: string }>("/api/backup", { app: "homefieldtv", kind: "backup", v: 1, prefs: {} });
    expect(tvFile.status).toBe(400);
    expect(tvFile.body.error).toMatch(/Homefield TV/);
    expect((await send("/api/backup", { hello: 1 })).status).toBe(400);
  });

  it("tells the version and the data folder's files", async () => {
    const a = (await (await api("/api/about")).json()) as { version: string; files: Record<string, number> };
    expect(a.version).toMatch(/^\d+\.\d+\.\d+/);
    expect(a.files["config.json"]).toBeGreaterThan(0);
  });

  it("pairs with the TV's launcher and syncs favourites, a playlist and a setting", async () => {
    const before = Date.now() - 60_000;
    const myPl = playlistKey("m3u", fake.base + "/list.m3u", "", "");
    const familyPl = playlistKey("xtream", "", fake.base, USER);
    tv.put({ type: "livefav", key: "list", data: { channels: [{ pl: familyPl, ch: "x:9" }, { pl: myPl, ch: "news.hf|Homefield News" }] }, updated: before, deleted: false, from: "Pixel 8" });
    tv.put({ type: "playlist", key: familyPl, data: { name: "Family", kind: "xtream", server: fake.base, user: USER, pass: PASS, guide: "", m3u: "" }, updated: before, deleted: false, from: "Pixel 8" });
    tv.put({ type: "setting", key: "posters.landscape", data: { v: true, t: "b" }, updated: before, deleted: false, from: "Pixel 8" });
    tv.put({ type: "resume", key: "mv:dune part two", data: { name: "Dune", pos: 100 }, updated: before, deleted: false, from: "Pixel 8" });

    expect((await send("/api/sync/pair", { address: "8.8.8.8" })).status).toBe(400);
    const p = await send<SyncStatus>("/api/sync/pair", { address: `127.0.0.1:${tv.port}` });
    expect(p.status).toBe(200);
    expect(p.body.pairing).toBe("Living room TV");
    expect(tv.calls.find((c) => c.path === "/pair")?.body.phone).toBe("Homefield web");
    expect((await send("/api/sync/confirm", { code: "0000" })).status).toBe(400);
    const c = await send<SyncStatus>("/api/sync/confirm", { code: CODE });
    expect(c.status).toBe(200);
    expect(c.body.paired).toBe(true);
    const s = await syncDone();
    expect(s.error).toBe("");
    expect(s.tv).toBe("Living room TV");

    // The family's taken in first, this computer's own after them.
    const prefs = (await (await api("/api/prefs")).json()) as Prefs;
    expect(prefs.favourites).toEqual(["news.hf|Homefield News", "arena1.hf|Arena Sport 1"]);
    const settings = (await (await api("/api/settings")).json()) as Record<string, unknown>;
    expect(settings["look.posters"]).toBe("landscape");
    // Then this computer's went out: its favourites in its playlist's places, its playlist.
    const fav = tv.items.get("livefav|list")!;
    expect(fav.from).toBe("Homefield web");
    expect(fav.data.channels).toEqual([
      { pl: familyPl, ch: "x:9" }, { pl: myPl, ch: "news.hf|Homefield News" }, { pl: myPl, ch: "arena1.hf|Arena Sport 1" },
    ]);
    expect(tv.items.get("playlist|" + myPl)?.data.m3u).toBe(fake.base + "/list.m3u");
    expect(tv.calls.filter((x) => x.path === "/sync").every((x) => x.token === "ab".repeat(24))).toBe(true);

    // The page sees the family's playlists by name and host, never a login, a token or the TV's address.
    const raw = await (await api("/api/sync")).text();
    expect(raw).not.toContain(PASS);
    expect(raw).not.toContain("abab");
    expect(raw).not.toContain(String(tv.port));
    const status = JSON.parse(raw) as SyncStatus;
    expect(status.playlists.map((x) => [x.name, x.inUse])).toEqual(expect.arrayContaining([["Family", false]]));
    // and the sync's copy is kept with mode 600
    expect(fs.statSync(path.join(dir, "sync.json")).mode & 0o777).toBe(0o600);
    expect(fs.statSync(path.join(dir, "sync-items.json")).mode & 0o777).toBe(0o600);
  });

  it("sends a change made here at the next sync", async () => {
    await send("/api/prefs", { favourites: ["kids.hf|Kids Corner"] }, "PUT");
    const r = await send<SyncStatus>("/api/sync/now", {});
    expect(r.status).toBe(200);
    const myPl = playlistKey("m3u", fake.base + "/list.m3u", "", "");
    const chans = (tv.items.get("livefav|list")!.data.channels as Array<{ pl: string; ch: string }>).filter((x) => x.pl === myPl);
    expect(chans).toEqual([{ pl: myPl, ch: "kids.hf|Kids Corner" }]);
  });

  it("signs in with one of the family's playlists, its login staying on the server", async () => {
    const familyPl = playlistKey("xtream", "", fake.base, USER);
    const r = await send<Status>("/api/sync/use", { key: familyPl });
    expect(r.status).toBe(200);
    expect(r.body.source?.type).toBe("xtream");
    expect(JSON.stringify(r.body)).not.toContain(PASS);
  });

  it("clears the guide's cache and reads it again", async () => {
    const r = await send<Status>("/api/cache/guide", {});
    expect(r.status).toBe(200);
  });

  it("removes everything from this computer, Playlists sync switched off", async () => {
    const r = await send<Status>("/api/everything/remove", {});
    expect(r.body.configured).toBe(false);
    const s = (await (await api("/api/sync")).json()) as SyncStatus;
    expect(s.kinds.playlists).toBe(false);
    expect(s.offByRemove).toBe(true);
    const p = (await (await api("/api/prefs")).json()) as Prefs;
    expect(p.favourites).toEqual([]);
    const u = await send<SyncStatus>("/api/sync", {}, "DELETE");
    expect(u.body.paired).toBe(false);
  });
});
