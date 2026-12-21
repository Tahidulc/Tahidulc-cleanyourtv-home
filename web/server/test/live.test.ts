import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { afterAll, beforeAll, describe, expect, it } from "vitest";
import type { ChannelInfo, ChannelsResponse, EpgResponse, NowNextResponse } from "../../shared/types";
import type {
  CatchupAnswer,
  EditsResponse,
  ParentalState,
  PictureAnswer,
  PictureCandidate,
  PlaylistsResponse,
  ProfilesResponse,
  Recording,
  Reminder,
  ShortEpgResponse,
} from "../../shared/live";
import { startServer, Running } from "../src/server";
import { FakeProvider, PASS, startFakeProvider, USER } from "./fakeProvider";
import { makeTs } from "./tsMaker";

describe("live TV's own features", () => {
  let fake: FakeProvider;
  let app: Running;
  let dir: string;
  const now = Date.now();
  const api = (p: string, init?: RequestInit) => fetch(app.url.replace(/\/$/, "") + p, init);
  const json = async <T>(p: string, init?: RequestInit): Promise<T> => {
    const r = await api(p, init);
    const body = await r.json();
    if (!r.ok) throw new Error(`${r.status} ${body.error}`);
    return body as T;
  };
  const post = <T>(p: string, body: unknown, method = "POST") =>
    json<T>(p, { method, headers: { "content-type": "application/json" }, body: JSON.stringify(body) });
  const channels = () => json<ChannelsResponse>("/api/channels");
  const byName = async (name: string): Promise<ChannelInfo> => {
    const c = (await channels()).channels.find((x) => x.name === name);
    if (!c) throw new Error("no " + name);
    return c;
  };

  beforeAll(async () => {
    dir = fs.mkdtempSync(path.join(os.tmpdir(), "homefield-live-"));
    const ts = path.join(dir, "clip.ts");
    fs.writeFileSync(ts, makeTs(12));
    fake = await startFakeProvider(now, { live: true, tsFile: ts });
    app = await startServer({ port: 0, dataDir: path.join(dir, "data"), quiet: true, staticDir: path.join(dir, "no-ui"), tvmaze: fake.base + "/tvmaze" });
    await post("/api/source", { type: "m3u", m3uUrl: fake.base + "/list.m3u" });
    await app.library.loadGuide(false);
  });
  afterAll(async () => {
    await app.close();
    await fake.close();
    fs.rmSync(dir, { recursive: true, force: true });
  });

  it("lists a channel's qualities as one row, its best version playing", async () => {
    const c = await channels();
    expect(c.channels).toHaveLength(12);
    const arena = c.channels.filter((x) => x.name.startsWith("Arena Sport 1"));
    expect(arena).toHaveLength(1);
    expect(arena[0].name).toBe("Arena Sport 1 FHD");
    expect(arena[0].versions?.map((v) => v.label)).toEqual(["FHD", "Standard", "SD"]);
    // The Quality setting, then the family's own choice for the channel.
    await post("/api/live/edit", { op: "settings", settings: { quality: "sd" } });
    expect((await byName("Arena Sport 1 FHD")).stream).toBe(arena[0].versions![2].key);
    await post("/api/live/edit", { op: "quality", row: arena[0].key, key: arena[0].versions![1].key });
    expect((await byName("Arena Sport 1 FHD")).stream).toBe(arena[0].versions![1].key);
    await post("/api/live/edit", { op: "settings", settings: { quality: "best", mergeVersions: false } });
    expect((await channels()).channels).toHaveLength(14);
    await post("/api/live/edit", { op: "settings", settings: { mergeVersions: true } });
    // A logo from the guide for the channel whose playlist has none.
    expect((await byName("Local Weather")).logo).toBe(fake.base + "/logo/12.svg");
  });

  it("merges a second playlist, its copy of a channel kept as a backup", async () => {
    const pl = await post<PlaylistsResponse>("/api/live/playlists", { type: "m3u", m3uUrl: fake.base + "/list2.m3u", name: "Spare" });
    expect(pl.list.map((p) => [p.id, p.name, p.channels])).toEqual([
      ["p0", "127.0.0.1", 14],
      ["p1", "Spare", 2],
    ]);
    const c = await channels();
    expect(c.channels).toHaveLength(13);
    expect(c.channels.filter((x) => x.name === "World Report")).toHaveLength(1);
    const world = c.channels.find((x) => x.name === "World Report")!;
    expect(world.backups).toEqual([{ key: "p1:world.hf|World Report", kind: "ts" }]);
    const extra = c.channels.find((x) => x.name === "Second Playlist Channel")!;
    expect(extra.key.startsWith("p1:")).toBe(true);
    expect(extra.playlist).toBe("p1");
    // One playlist at a time.
    const one = await post<PlaylistsResponse>("/api/live/playlists/active", { id: "p1" });
    expect(one.active).toBe("p1");
    expect((await channels()).channels.map((x) => x.name)).toEqual(["World Report", "Second Playlist Channel"]);
    await post("/api/live/playlists/active", { id: "" });
    await post("/api/live/playlists/p1", { shown: false });
    expect((await channels()).channels).toHaveLength(12);
    await expect(post("/api/live/playlists/p0", { shown: false })).rejects.toThrow("One playlist at least");
    await json("/api/live/playlists/p1", { method: "DELETE" });
    expect((await json<PlaylistsResponse>("/api/live/playlists")).list).toHaveLength(1);
    const sources = fs.readFileSync(path.join(dir, "data", "sources.json"), "utf8");
    expect(fs.statSync(path.join(dir, "data", "sources.json")).mode & 0o777).toBe(0o600);
    expect(sources).not.toContain("list2");
  });

  it("hides, renames, moves and merges channels, and keeps categories' own names and order", async () => {
    const news = (await channels()).channels.filter((c) => c.group === "News");
    expect(news.map((c) => c.name)).toEqual(["Homefield News", "World Report", "Local Weather"]);
    await post("/api/live/edit", { op: "channel", key: news[0].key, name: "My News" });
    await post("/api/live/edit", { op: "move", key: news[2].key, dir: -1 });
    await post("/api/live/edit", { op: "channel", key: news[1].key, hidden: true });
    let c = await channels();
    expect(c.channels.filter((x) => x.group === "News").map((x) => x.name)).toEqual(["My News", "Local Weather"]);
    await post("/api/live/edit", { op: "group", name: "News", shown: "Headlines", dir: 1 });
    await post("/api/live/edit", { op: "group", name: "Music", hidden: true });
    c = await channels();
    expect(c.groups.slice(0, 2)).toEqual(["Sport", "Headlines"]);
    expect(c.groups).not.toContain("Music");
    // Merged by hand: Kick Off TV out of the lists, standing in for Arena Sport 2.
    const kick = c.channels.find((x) => x.name === "Kick Off TV")!;
    const arena2 = c.channels.find((x) => x.name === "Arena Sport 2")!;
    await post("/api/live/edit", { op: "merge", key: kick.key, into: arena2.key });
    c = await channels();
    expect(c.channels.some((x) => x.name === "Kick Off TV")).toBe(false);
    expect(c.channels.find((x) => x.name === "Arena Sport 2")!.backups?.map((b) => b.key)).toContain(kick.key);
    await expect(post("/api/live/edit", { op: "merge", key: arena2.key, into: arena2.key })).rejects.toThrow("can't take a merge");
    // The editor sees everything, hidden ones too.
    const e = await json<EditsResponse>("/api/live/edits");
    expect(e.channels.find((x) => x.key === news[1].key)?.hidden).toBe(true);
    expect(e.channels.find((x) => x.key === kick.key)?.mergedInto).toBe(arena2.key);
    expect(e.groups.find((g) => g.name === "News")).toMatchObject({ shown: "Headlines", ordered: true });
    // All undone.
    await post("/api/live/edit", { op: "merge", key: kick.key, into: null });
    await post("/api/live/edit", { op: "channel", key: news[1].key, hidden: false });
    await post("/api/live/edit", { op: "channel", key: news[0].key, name: "" });
    await post("/api/live/edit", { op: "group", name: "News", shown: "", dir: -1, resetOrder: true });
    await post("/api/live/edit", { op: "group", name: "Music", hidden: false });
    c = await channels();
    expect(c.channels).toHaveLength(12);
    expect(c.groups[0]).toBe("News");
  });

  it("locks a channel behind the PIN, and opens it with the PIN", async () => {
    const sport = await byName("Arena Sport 2");
    await expect(post("/api/live/parental", { lockChannel: { key: sport.key, on: true } })).rejects.toThrow("Set a PIN first");
    let st = await post<ParentalState>("/api/live/parental", { newPin: "1234", lockChannel: { key: sport.key, on: true } });
    expect(st.hasPin).toBe(true);
    expect(fs.readFileSync(path.join(dir, "data", "parental.json"), "utf8")).not.toContain("1234");
    // Entered just now (setting it): open. Locked again:
    await post("/api/live/lock", {});
    expect((await byName("Arena Sport 2")).locked).toBe(true);
    expect((await api("/api/stream/" + encodeURIComponent(sport.key))).status).toBe(423);
    // Changing parental control needs the PIN now.
    await expect(post("/api/live/parental", { hide: true })).rejects.toThrow("Enter the PIN first");
    await expect(post("/api/live/pin", { pin: "0000" })).rejects.toThrow("isn't right");
    st = await post<ParentalState>("/api/live/pin", { pin: "1234" });
    expect(st.openUntil).toBeGreaterThan(Date.now());
    expect((await byName("Arena Sport 2")).locked).toBeUndefined();
    const r = await api("/api/stream/" + encodeURIComponent(sport.key));
    expect(r.status).toBe(200);
    await r.body?.cancel();
    // Hide mode: left out of the lists until the PIN is entered.
    await post("/api/live/parental", { hide: true, lockGroup: { name: "Movies", on: true } });
    await post("/api/live/lock", {});
    const names = (await channels()).channels.map((c) => c.name);
    expect(names).not.toContain("Arena Sport 2");
    expect(names).not.toContain("Cinema Classics");
    // Five wrong tries wait.
    for (let i = 0; i < 4; i++) await expect(post("/api/live/pin", { pin: "9999" })).rejects.toThrow("isn't right");
    await expect(post("/api/live/pin", { pin: "9999" })).rejects.toThrow("isn't right");
    await expect(post("/api/live/pin", { pin: "1234" })).rejects.toThrow("Too many tries");
  });

  it("keeps each profile's favourites, and a Kids profile to its own channels", async () => {
    // The lock above waits 30 s: a new server on the same data folder starts with none of that wait.
    await app.close();
    app = await startServer({ port: 0, dataDir: path.join(dir, "data"), quiet: true, staticDir: path.join(dir, "no-ui"), tvmaze: fake.base + "/tvmaze" });
    await app.library.loading;
    await post("/api/live/pin", { pin: "1234" });
    await post("/api/live/parental", { hide: false, lockGroup: { name: "Movies", on: false } });
    await post("/api/prefs", { favourites: ["fam"] }, "PUT");
    let p = await post<ProfilesResponse>("/api/live/profiles", { name: "Sam", colour: 2, icon: "rocket" });
    expect(p.list.map((x) => x.name)).toEqual(["Family", "Sam"]);
    p = await post<ProfilesResponse>("/api/live/profiles", { name: "Little ones", kids: true, allowGroups: ["Documentary"] });
    const kids = p.list.find((x) => x.kids)!;
    const sam = p.list.find((x) => x.name === "Sam")!;
    await post("/api/live/profiles/use", { id: sam.id });
    expect((await json<{ favourites: string[] }>("/api/prefs")).favourites).toEqual([]);
    await post("/api/prefs", { favourites: ["sam"] }, "PUT");
    await post("/api/live/profiles/use", { id: kids.id });
    const c = await channels();
    expect(c.groups).toEqual(["Documentary", "Kids"]);
    const sport = (await json<EditsResponse>("/api/live/edits")).channels.find((x) => x.name === "Arena Sport 2")!;
    expect((await api("/api/stream/" + encodeURIComponent(sport.key))).status).toBe(403);
    // Leaving Kids needs the parents' PIN (locked again first).
    await post("/api/live/lock", {});
    await expect(post("/api/live/profiles/use", { id: 0 })).rejects.toThrow("Enter the PIN first");
    await expect(post("/api/live/profiles", { name: "Other" })).rejects.toThrow("Leave the Kids profile first");
    await post("/api/live/profiles/use", { id: 0, pin: "1234" });
    expect((await json<{ favourites: string[] }>("/api/prefs")).favourites).toEqual(["fam"]);
    await json("/api/live/profiles/" + sam.id, { method: "DELETE" });
    expect(fs.existsSync(path.join(dir, "data", `prefs.p${sam.id}.json`))).toBe(false);
    await post("/api/live/parental", { newPin: "" });
    expect((await json<ParentalState>("/api/live/parental")).hasPin).toBe(false);
  });

  it("keeps reminders for programmes to come", async () => {
    const c = await byName("History Lane");
    const nn = await json<NowNextResponse>("/api/nownext");
    const next = nn.items[c.key][1]!;
    let list = await post<Reminder[]>("/api/live/reminders", { key: c.key, start: next.start });
    expect(list).toHaveLength(1);
    expect(list[0]).toMatchObject({ key: c.key, channel: "History Lane", title: next.title, start: next.start, end: next.stop, again: 0 });
    list = await post<Reminder[]>(`/api/live/reminders/${encodeURIComponent(list[0].id)}/again`, {});
    expect(list[0].again).toBeGreaterThan(Date.now());
    const past = nn.items[c.key][0]!;
    await expect(post("/api/live/reminders", { key: c.key, start: past.start - 3600_000 })).rejects.toThrow();
    list = await json<Reminder[]>(`/api/live/reminders/${encodeURIComponent(list[0].id)}`, { method: "DELETE" });
    expect(list).toHaveLength(0);
  });

  it("plays a past programme from the provider's archive", async () => {
    const c = await byName("Homefield News");
    expect(c.archiveDays).toBe(3);
    const from = Date.now() - 20 * 3600_000;
    const epg = await post<EpgResponse>("/api/epg", { keys: [c.key], from, to: from + 3600_000 });
    const prog = epg.programmes[c.key][0];
    const a = await post<CatchupAnswer>("/api/live/catchup", { key: c.key, start: prog.start });
    expect(a.kind).toBe("ts");
    expect(a.start).toBe(prog.start);
    const before = fake.requests.length;
    const r = await api(a.url);
    expect(r.status).toBe(200);
    expect(Buffer.from(await r.arrayBuffer())[0]).toBe(0x47);
    const asked = fake.requests.slice(before).find((x) => x.url.startsWith("/archive/"))!;
    expect(asked.url).toBe(`/archive/1.ts?utc=${prog.start / 1000}&end=${a.end / 1000}`);
    // Not kept by the archive, or a channel that keeps none.
    await expect(post("/api/live/catchup", { key: c.key, start: Date.now() - 5 * 86_400_000 })).rejects.toThrow("doesn't keep");
    await expect(post("/api/live/catchup", { key: (await byName("World Report")).key, start: prog.start })).rejects.toThrow("keeps no catch-up");
    // A quality version with no archive of its own plays its other version's.
    expect((await byName("Arena Sport 1 FHD")).archiveDays).toBe(3);
  });

  it("finds programme pictures: the guide's, TVMaze's by title, and the family's own", async () => {
    const c = await byName("Nature Planet");
    const from = Date.now() - 6 * 3600_000;
    const list = (await post<EpgResponse>("/api/epg", { keys: [c.key], from, to: from + 10 * 3600_000 })).programmes[c.key];
    const withIcon = list.find((p) => p.icon)!;
    const without = list.find((p) => !p.icon)!;
    const pic = (p: { start: number }) => json<PictureAnswer>(`/api/live/picture?key=${encodeURIComponent(c.key)}&start=${p.start}`);
    expect(await pic(withIcon)).toEqual({ url: withIcon.icon, source: "guide" });
    const found = await pic(without);
    expect(found.source).toBe("tvmaze");
    expect(found.url).toContain("/pic/Show%20");
    const cands = await json<PictureCandidate[]>(`/api/live/picture/candidates?key=${encodeURIComponent(c.key)}&start=${withIcon.start}&q=deep sea`);
    expect(cands[0]).toEqual({ url: withIcon.icon, source: "Guide" });
    expect(cands.filter((x) => x.source.startsWith("TVMaze"))).toHaveLength(3);
    const chosen = cands[2].url;
    expect(await post<PictureAnswer>("/api/live/picture", { key: c.key, start: withIcon.start, scope: "airing", url: chosen })).toEqual({ url: chosen, source: "chosen" });
    await post("/api/live/picture", { key: c.key, start: without.start, scope: "show", url: chosen });
    const again = list.find((p) => p.title === without.title && p.start !== without.start);
    if (again) expect((await pic(again)).source).toBe("show");
    await post("/api/live/picture", { key: c.key, start: without.start, scope: "reset" });
    await post("/api/live/picture", { key: c.key, start: withIcon.start, scope: "reset" });
    expect((await pic(withIcon)).source).toBe("guide");
    await expect(post("/api/live/picture", { key: c.key, start: withIcon.start, scope: "airing", url: "javascript:alert(1)" })).rejects.toThrow("http");
    // Lookups off: none asked.
    await post("/api/live/edit", { op: "settings", settings: { pictureLookup: false } });
    const other = list.filter((p) => !p.icon && p.title !== without.title)[0];
    if (other) expect((await pic(other)).source).toBe("");
    await post("/api/live/edit", { op: "settings", settings: { pictureLookup: true } });
  });

  it("records a channel to the data folder and plays it back as HLS", async () => {
    const c = await byName("Arena Sport 2");
    const t = Date.now();
    let list = await post<Recording[]>("/api/live/recordings", { key: c.key, start: t, end: t + 60_000, title: "Test recording" });
    expect(list).toHaveLength(1);
    const id = list[0].id;
    expect(list[0].state).toBe("recording");
    // The fake channel's 12 s clip comes at once, again and again (reconnected): wait for some of it.
    await new Promise((r) => setTimeout(r, 1500));
    const pl = await (await api(`/api/live/recordings/${id}/index.m3u8`)).text();
    expect(pl).toContain("#EXT-X-PLAYLIST-TYPE:EVENT");
    list = await post<Recording[]>(`/api/live/recordings/${id}/stop`, {});
    expect(list[0].state).toBe("ready");
    expect(list[0].seconds).toBeGreaterThanOrEqual(12);
    const done = await (await api(`/api/live/recordings/${id}/index.m3u8`)).text();
    expect(done).toContain("#EXT-X-ENDLIST");
    const m = /#EXT-X-BYTERANGE:(\d+)@(\d+)/.exec(done)!;
    const r = await api(`/api/live/recordings/${id}/file`, { headers: { range: `bytes=${m[2]}-${Number(m[2]) + Number(m[1]) - 1}` } });
    expect(r.status).toBe(206);
    const piece = Buffer.from(await r.arrayBuffer());
    expect(piece.length).toBe(Number(m[1]));
    expect(piece[0]).toBe(0x47);
    const file = path.join(dir, "data", "recordings", id + ".ts");
    expect(fs.statSync(file).mode & 0o777).toBe(0o600);
    // Its channel's stream address isn't kept (only its key).
    expect(fs.readFileSync(path.join(dir, "data", "recordings.json"), "utf8")).not.toContain("/live/4.ts");
    // A programme to come: scheduled; deleted.
    const nn = await json<NowNextResponse>("/api/nownext");
    const next = nn.items[c.key][1]!;
    list = await post<Recording[]>("/api/live/recordings", { key: c.key, start: next.start, end: next.stop });
    const sched = list.find((x) => x.start === next.start)!;
    expect(sched.state).toBe("scheduled");
    expect(sched.title).toBe(next.title);
    await json(`/api/live/recordings/${sched.id}`, { method: "DELETE" });
    list = await json<Recording[]>(`/api/live/recordings/${id}`, { method: "DELETE" });
    expect(list).toHaveLength(0);
    expect(fs.existsSync(file)).toBe(false);
  });

  it("moves the guide by its time shift", async () => {
    const c = await byName("Kids Corner");
    const before = (await json<NowNextResponse>("/api/nownext")).items[c.key][1]!;
    await post("/api/live/edit", { op: "settings", settings: { guideShiftMin: 60 } });
    const from = before.start + 3600_000 - 1;
    const list = (await post<EpgResponse>("/api/epg", { keys: [c.key], from, to: from + 2 })).programmes[c.key];
    expect(list.find((p) => p.title === before.title)?.start).toBe(before.start + 3600_000);
    await post("/api/live/edit", { op: "settings", settings: { guideShiftMin: 0 } });
  });

  it("reads an Xtream server's archive and short guide", async () => {
    await post("/api/source", { type: "xtream", server: fake.base, username: USER, password: PASS });
    const c = await byName("Homefield News");
    expect(c.archiveDays).toBe(3);
    const start = Math.floor((Date.now() - 3 * 3600_000) / 60_000) * 60_000 + 17_000;
    const a = await post<CatchupAnswer>("/api/live/catchup", { key: c.key, start });
    expect(a.start % 60_000).toBe(0);
    const before = fake.requests.length;
    const r = await api(a.url);
    expect(r.status).toBe(200);
    await r.arrayBuffer();
    const asked = fake.requests.slice(before).find((x) => x.url.startsWith("/timeshift/"))!;
    expect(asked.url).toMatch(new RegExp(`^/timeshift/${USER}/${PASS}/\\d+/\\d{4}-\\d\\d-\\d\\d:\\d\\d-\\d\\d/1\\.ts$`));
    const old = start - 5 * 86_400_000;
    expect((await api(`/api/catchup/${encodeURIComponent(c.key)}?start=${old}&end=${old + 3600_000}`)).status).toBe(410);
    const short = await json<ShortEpgResponse>("/api/live/shortepg/" + encodeURIComponent(c.key));
    expect(short.programmes.map((p) => p.title)).toEqual(["Short Guide Now", "Short Guide Next"]);
    expect(JSON.stringify(short)).not.toContain(PASS);
  });
});
