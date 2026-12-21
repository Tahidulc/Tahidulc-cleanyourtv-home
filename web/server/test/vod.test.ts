import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { afterAll, beforeAll, describe, expect, it } from "vitest";
import type { VodBrowse, VodExtras, VodKeysStatus, VodList, VodPlay, VodRow, VodSourcesChunk, VodSubtitle, VodTitle } from "../../shared/vod";
import { startServer, Running } from "../src/server";
import { Catalog, categoriesOf, filmInfo, m3uRows, rowsOf, seriesInfo } from "../src/vod/catalog";
import { endpoints } from "../src/vod/endpoints";
import * as names from "../src/vod/names";
import { imdbNumber, query, rank, results, toVtt } from "../src/vod/subs";
import { extrasOf, pick } from "../src/vod/tmdb";
import { episodeVersions, filesOf, films, ownTitles } from "../src/vod/torbox";
import { fakeEndpoints, FakeVod, KEYS, PASS, startFakeVod, USER } from "./fakeVod";

describe("names", () => {
  it("takes the providers' tags off a name", () => {
    expect(names.displayName("EN - Midnight at the Observatory [UHD]")).toBe("Midnight at the Observatory");
    expect(names.displayName("Glass Harbour (2024) 4K")).toBe("Glass Harbour");
    expect(names.displayName("|UK| Quiet Atlas (2017)")).toBe("Quiet Atlas");
    expect(names.displayName("1917")).toBe("1917");
    expect(names.year("Glass Harbour (2024) 4K")).toBe("2024");
    expect(names.compKey("EN - The Lantern Keeper (2021) 1080p")).toBe(names.compKey("Lantern Keeper"));
    expect(names.squash("Ocean's Twelve")).toBe(names.squash("Oceans Twelve"));
  });

  it("reads what a name says of its picture and sound", () => {
    expect(names.pictureOf("Dune [UHD]")).toBe(names.PICTURE_4K);
    expect(names.pictureOf("Dune 1080p")).toBe(names.PICTURE_1080);
    expect(names.pictureOf("Dune HD")).toBe(0);
    expect(names.hdr("Film.2024.2160p.DV.HDR.mkv")).toBe("Dolby Vision");
    expect(names.audio("Film.2024.DDP5.1.Atmos.mkv")).toBe("Dolby Atmos");
    expect(names.audio("Film 2024 1080p DTS-HD MA 5.1")).toBe("DTS-HD 5.1");
    expect(names.kindOf("http://example.invalid/movie/a/b/1.mkv?x=1")).toBe("MKV");
  });

  it("reads release names", () => {
    expect(names.parseRelease("Glass.Harbour.2024.2160p.WEB-DL.DV.mkv")).toMatchObject({ title: "Glass Harbour", year: 2024, season: -1, episode: -1 });
    expect(names.parseRelease("Paper.Lanterns.S01E03.1080p.WEB.h264-FAKE.mkv")).toMatchObject({ title: "Paper Lanterns", season: 1, episode: 3 });
    expect(names.parseRelease("Blade Runner 2049 2017 1080p.mkv")).toMatchObject({ title: "Blade Runner 2049", year: 2017 });
    expect(names.parseRelease("1917.2019.1080p.mkv")).toMatchObject({ title: "1917", year: 2019 });
    expect(names.parseRelease("[Group] Show - 05 (1080p).mkv")).toMatchObject({ title: "Show", episode: 5 });
    expect(names.isVideo("Sample.mkv", 40 * 1024 * 1024)).toBe(false);
    expect(names.isVideo("notes.txt", 0)).toBe(false);
  });

  it("names episodes", () => {
    expect(names.episodeTitle("Paper Lanterns - S01E02 - Low Tide", "Paper Lanterns")).toBe("Low Tide");
    expect(names.episodeTitle("Episode 4", "Show")).toBe("");
    expect(names.m3uEpisode("Kettle Street (2020) S02 E03")).toMatchObject({ show: "Kettle Street", season: 2, number: 3 });
    expect(names.m3uEpisode("Quiet Atlas (2017)")).toBeNull();
  });
});

describe("catalogue", () => {
  it("reads Xtream's lists and finds copies", () => {
    const films = rowsOf(
      [
        { stream_id: 1, name: "Glass Harbour (2024)", category_id: "1", stream_icon: "http://example.invalid/p.jpg", rating: "7.8", added: "1700000000", container_extension: "mp4" },
        { stream_id: 2, name: "Glass Harbour (2024) 4K", category_id: "2", rating: "0", container_extension: "mkv" },
        { stream_id: 3, name: "", category_id: "1" },
        { name: "No id" },
      ],
      false,
    );
    expect(films).toHaveLength(2);
    expect(films[0]).toMatchObject({ id: "1", rating: "7.8", added: 1700000000000, year: "2024" });
    expect(films[1].rating).toBe("");
    const c = new Catalog({ films, series: [], filmCats: categoriesOf([{ category_id: "1", category_name: "New" }, { category_id: "2", category_name: "4K" }]), seriesCats: [] });
    const a = c.byKey.get("m:1")!;
    expect(a.name).toBe("Glass Harbour");
    expect(c.copies(a).map((t) => t.key)).toEqual(["m:2"]);
    expect(c.byKey.get("m:2")!.picture).toBe(names.PICTURE_4K);
    expect(c.find(false, "Glass Harbour", "2025")?.key).toBe("m:1");
    expect(c.search("harbour").map((t) => t.key)).toEqual(["m:1"]);
  });

  it("reads a series' page into seasons and a film's page", () => {
    const d = seriesInfo(
      {
        seasons: [{ season_number: 1, name: "Season 1" }],
        info: { name: "Show", plot: "A story.", backdrop_path: ["http://example.invalid/b.jpg"], tmdb: "77", imdb_id: "tt0123456" },
        episodes: { "2": [{ id: "21", episode_num: 1, title: "Show - S02E01 - Again", container_extension: "mkv", info: { duration_secs: 2700 } }], "1": [{ id: "11", episode_num: 1, title: "Show - S01E01 - Pilot", info: {} }] },
      },
      null,
    );
    expect(d.episodes.map((e) => [e.season, e.number, e.title, e.ext])).toEqual([
      [1, 1, "Pilot", ""],
      [2, 1, "Again", "mkv"],
    ]);
    expect(d.episodes[1].minutes).toBe(45);
    expect(d).toMatchObject({ tmdb: 77, imdb: "tt0123456", backdrop: "http://example.invalid/b.jpg" });
    const f = filmInfo({ info: { plot: "P", duration: "01:57:00", youtube_trailer: "https://www.youtube.com/watch?v=Hf0aBcDeF12", video: { height: 2160 }, audio: { codec_name: "eac3", channels: 6 } } }, null);
    expect(f).toMatchObject({ minutes: 117, trailer: "Hf0aBcDeF12" });
    expect(f.stream).toMatchObject({ picture: names.PICTURE_4K, sound: "Dolby Digital+ 5.1" });
  });

  it("gathers an M3U's episodes under their series", () => {
    const r = m3uRows([
      { name: "Kettle Street S01 E02", url: "http://example.invalid/series/a/b/2.mp4", group: "Comedy", userAgent: "", referrer: "", type: "", poster: "" },
      { name: "Kettle Street S01 E01", url: "http://example.invalid/series/a/b/1.mp4", group: "Comedy", userAgent: "", referrer: "", type: "", poster: "p.jpg" },
      { name: "Quiet Atlas (2017)", url: "http://example.invalid/movie/a/b/9.mkv", group: "Drama", userAgent: "", referrer: "", type: "movie", poster: "" },
    ]);
    expect(r.films).toHaveLength(1);
    expect(r.films[0]).toMatchObject({ ext: "mkv", year: "2017" });
    expect(r.series).toHaveLength(1);
    expect(r.series[0].episodes!.map((e) => e.number)).toEqual([1, 2]);
    expect(r.series[0].poster).toBe("p.jpg");
  });
});

describe("TorBox's library", () => {
  const GB = 1024 ** 3;
  const lib = filesOf(
    [
      { id: 1, name: "Glass.Harbour.2024.2160p.WEB-DL.DV", download_finished: true, files: [{ id: 1, short_name: "Glass.Harbour.2024.2160p.WEB-DL.DV.mkv", size: 18 * GB }] },
      { id: 2, name: "Glass Harbour 2024 1080p", download_finished: true, files: [{ id: 1, name: "a/Glass Harbour 2024 1080p.mp4", size: 9 * GB }, { id: 2, name: "a/Sample.mkv", size: 40 * 1024 * 1024 }] },
      { id: 3, name: "Paper.Lanterns.S01", download_finished: true, files: [{ id: 1, name: "Paper.Lanterns.S01/Paper.Lanterns.S01E02.mkv", size: 2 * GB }] },
      { id: 4, name: "Unfinished.2025", download_finished: false, files: [{ id: 1, name: "Unfinished.2025.mkv", size: 2 * GB }] },
      { id: 5, name: "Velvet Thunder 2023", download_present: true, files: [{ id: 1, name: "Velvet.Thunder.2023.1080p.mkv", size: 4 * GB }] },
    ],
    "torrent",
  );

  it("finds a film's every version, the best first", () => {
    expect(lib.some((f) => f.name.startsWith("Unfinished"))).toBe(false);
    const g = films(lib, "Glass Harbour", "2024");
    expect(g.map((f) => [f.itemId, f.id])).toEqual([
      [1, 1],
      [2, 1],
    ]);
    expect(films(lib, "Glass Harbour", "2010")).toHaveLength(0);
    expect(episodeVersions(lib, "Paper Lanterns", 1, 2).map((f) => f.itemId)).toEqual([3]);
    expect(episodeVersions(lib, "Paper Lanterns", 1, 3)).toHaveLength(0);
  });

  it("lists the account's own titles", () => {
    const own = ownTitles(lib).map((o) => [o.series, o.name, o.year]);
    expect(own).toContainEqual([false, "Velvet Thunder", 2023]);
    expect(own).toContainEqual([true, "Paper Lanterns", 0]);
  });
});

describe("OpenSubtitles and TMDB answers", () => {
  it("asks as OpenSubtitles wants and ranks the answers", () => {
    expect(imdbNumber("tt0012345")).toBe("12345");
    expect(query({ imdb: "tt0012345", tmdb: 0, episode: false, season: 0, number: 0, name: "", year: 0 }, ["fr", "en"])).toBe("imdb_id=12345&languages=en,fr&type=movie");
    expect(query({ imdb: "", tmdb: 77, episode: true, season: 2, number: 3, name: "", year: 0 }, ["en"])).toBe("episode_number=3&languages=en&parent_tmdb_id=77&season_number=2&type=episode");
    const r = results({
      data: [
        { attributes: { language: "fr", download_count: 9000, files: [{ file_id: 1 }] } },
        { attributes: { language: "en", download_count: 10, machine_translated: true, files: [{ file_id: 2 }] } },
        { attributes: { language: "en", download_count: 5, files: [{ file_id: 3 }] } },
        { attributes: { language: "en", files: [] } },
      ],
    });
    expect(rank(r, ["en", "fr"]).map((x) => x.fileId)).toEqual([3, 2, 1]);
  });

  it("makes SRT into WebVTT", () => {
    const v = toVtt("1\r\n00:00:01,000 --> 00:00:02,500\r\n{\\an8}Hello\r\n\r\n2\r\n00:00:03,000 --> 00:00:04,000 X1:0\r\n<i>there</i>\r\n");
    expect(v).toBe("WEBVTT\n\n00:00:01.000 --> 00:00:02.500\nHello\n\n00:00:03.000 --> 00:00:04.000\n<i>there</i>\n");
  });

  it("picks TMDB's answer of the same name and reads a page", () => {
    const m = pick({ results: [{ id: 1, title: "Another" }, { id: 2, title: "Glass Harbour", release_date: "2023-12-30" }] }, false, "Glass Harbour", 2024);
    expect(m?.id).toBe(2);
    expect(pick({ results: [{ id: 2, title: "Glass Harbour", release_date: "2010-01-01" }] }, false, "Glass Harbour", 2024)).toBeNull();
    const x = extrasOf(
      {
        id: 5,
        release_date: "2024-05-01",
        credits: { cast: [{ name: "Ada Merrow", character: "The Pilot", profile_path: "/a.jpg" }] },
        images: { logos: [{ iso_639_1: "fr", file_path: "/fr.png" }, { iso_639_1: "en", file_path: "/en.svg" }, { iso_639_1: "en", file_path: "/en.png" }] },
        videos: { results: [{ site: "YouTube", key: "Zz9yXwVu876", type: "Teaser" }, { site: "YouTube", key: "Hf0aBcDeF12", type: "Trailer", official: true }, { site: "Vimeo", key: "x", type: "Trailer" }] },
        release_dates: { results: [{ iso_3166_1: "US", release_dates: [{ certification: "PG-13" }] }, { iso_3166_1: "GB", release_dates: [{ certification: "" }, { certification: "12A" }] }] },
      },
      false,
    );
    expect(x.logo).toMatch(/\/w500\/en\.png$/);
    expect(x.trailer).toBe("Hf0aBcDeF12");
    expect(x.videos).toHaveLength(2);
    expect(x.age).toBe("12A");
    expect(x.cast[0]).toMatchObject({ name: "Ada Merrow", part: "The Pilot" });
  });
});

describe("Movies and TV Shows on the server", () => {
  let fake: FakeVod;
  let app: Running;
  let dir: string;
  const saved = { ...endpoints };
  const seen: string[] = [];
  const api = async (p: string, init?: RequestInit) => {
    const r = await fetch(app.url.replace(/\/$/, "") + p, init);
    return r;
  };
  const json = async <T>(p: string, init?: RequestInit): Promise<T> => {
    const t = await (await api(p, init)).text();
    seen.push(t);
    return JSON.parse(t) as T;
  };
  const send = (p: string, body: unknown, method = "POST") => json<any>(p, { method, headers: { "content-type": "application/json" }, body: JSON.stringify(body) });

  beforeAll(async () => {
    fake = await startFakeVod();
    Object.assign(endpoints, fakeEndpoints(fake.base));
    dir = fs.mkdtempSync(path.join(os.tmpdir(), "homefield-vod-test-"));
    app = await startServer({ port: 0, dataDir: dir, quiet: true, staticDir: path.join(dir, "no-ui"), tvmaze: fake.base + "/tvmaze" });
    const r = await send("/api/source", { type: "xtream", server: fake.base, username: USER, password: PASS });
    expect(r.configured).toBe(true);
  });
  afterAll(async () => {
    await app.close();
    await fake.close();
    Object.assign(endpoints, saved);
    fs.rmSync(dir, { recursive: true, force: true });
  });

  it("reads the catalogue and lists it", async () => {
    const b = await json<VodBrowse>("/api/vod/browse?series=0");
    expect(b.ready).toBe(true);
    expect(b.total).toBe(16);
    expect(b.categories.map((c) => c.name)).toEqual(["All movies", "Recently added", "New Releases", "Drama", "Family & Comedy", "4K UHD"]);
    const s = await json<VodBrowse>("/api/vod/browse?series=1");
    expect(s.total).toBe(5);
    expect(fs.statSync(path.join(dir, "vod-catalog.json")).mode & 0o777).toBe(0o600);
    const l = await json<VodList>("/api/vod/list?series=0&list=all&sort=name&from=0&n=3");
    expect(l.total).toBe(16);
    expect(l.items.map((c) => c.name)).toEqual(["Copper Skies", "Driftwood", "Ember Valley"]);
    const recent = await json<VodList>("/api/vod/list?series=0&list=recent&n=2");
    expect(recent.items[0].name).toBe("Glass Harbour");
    const page2 = await json<VodList>("/api/vod/list?series=0&list=1&from=2&n=2");
    expect(page2.from).toBe(2);
    expect(page2.items).toHaveLength(2);
    expect((await api("/api/vod/list?series=0&list=nope")).status).toBe(404);
  });

  it("keeps the keys in the data folder, mode 600, and never shows them", async () => {
    const st = await send("/api/vod/keys", { tmdb: KEYS.tmdb, torbox: KEYS.torbox, opensubtitles: KEYS.opensubtitles, subLanguages: ["en", "fr", "not a language"] }, "PUT");
    expect(st).toEqual({ tmdb: true, torbox: true, torboxFirst: true, opensubtitles: true, opensubtitlesAccount: false, subLanguages: ["en", "fr"] } satisfies VodKeysStatus);
    expect(fs.statSync(path.join(dir, "vod-keys.json")).mode & 0o777).toBe(0o600);
    const got = await (await api("/api/vod/keys")).text();
    for (const k of Object.values(KEYS)) expect(got).not.toContain(k);
    for (const service of ["tmdb", "torbox", "opensubtitles"]) {
      const c = await send("/api/vod/keys/check", { service });
      expect(c.ok, service + ": " + c.message).toBe(true);
    }
  });

  it("adds TMDB's rows and the family's own TorBox titles", async () => {
    const rows = (await json<{ rows: VodRow[] }>("/api/vod/rows?series=0")).rows;
    const top = rows.find((r) => r.id === "top10")!;
    expect(top.kind).toBe("top10");
    expect(top.items[0].name).toBe("Midnight at the Observatory");
    expect(top.items.some((c) => c.name === "A Film Nobody Has")).toBe(false);
    expect(rows.find((r) => r.id === "trending")!.items.length).toBeGreaterThan(5);
    const b = await json<VodBrowse>("/api/vod/browse?series=0");
    expect(b.categories.find((c) => c.id === "torbox")?.count).toBe(1);
    const own = await json<VodList>("/api/vod/list?series=0&list=torbox");
    expect(own.items.map((c) => [c.name, c.year, c.torbox])).toEqual([["Velvet Thunder", "2023", true]]);
  });

  it("opens a film's page with TMDB's extras", async () => {
    const t = await json<VodTitle>("/api/vod/title?key=" + encodeURIComponent("m:101"));
    expect(t.card.name).toBe("Glass Harbour");
    expect(t.details?.minutes).toBe(128);
    expect(t.details?.cast).toContain(",");
    expect(t.inList).toBe(false);
    const x = await json<VodExtras>("/api/vod/extras?key=" + encodeURIComponent("m:101"));
    expect(x.tmdb).toBe(9101);
    expect(x.logo).toContain("/tmdbimg/t/p/w500/logo-m101.png");
    expect(x.trailer).toBe("Hf0aBcDeF12");
    expect(x.cast).toHaveLength(8);
    expect(x.age).toBe("12A");
    expect(x.more.length).toBeGreaterThan(3);
    expect(x.imdb).toBe("tt07000101");
    expect((await api("/api/vod/title?key=m%3A999")).status).toBe(404);
  });

  it("gives every source, the playlist's and TorBox's, as each answers", async () => {
    const r = await api("/api/vod/sources?key=" + encodeURIComponent("m:101"));
    expect(r.headers.get("content-type")).toContain("ndjson");
    const text = await r.text();
    seen.push(text);
    const chunks = text.trim().split("\n").map((l) => JSON.parse(l) as VodSourcesChunk);
    expect(chunks[chunks.length - 1].from).toBe("end");
    const playlist = chunks.find((c) => c.from === "playlist")!.sources;
    expect(playlist.map((s) => s.id).sort()).toEqual(["m:101", "m:115"]);
    const tbx = chunks.find((c) => c.from === "torbox")!.sources;
    expect(tbx.map((s) => s.id)).toEqual(["torbox:torrent:11:1", "torbox:torrent:12:1"]);
    expect(tbx[0]).toMatchObject({ picture: "4K", hdr: "Dolby Vision", sound: "Dolby Atmos", kind: "MKV", label: "TorBox" });
    expect(text).not.toContain(PASS);
    expect(text).not.toContain(KEYS.torbox);
  });

  it("plays a film from the playlist and from TorBox, with Range, the login and key kept here", async () => {
    const p = await json<VodPlay>("/api/vod/play?key=" + encodeURIComponent("m:101"));
    expect(p.copy).toBe("torbox:torrent:11:1"); // TorBox's first, as Settings say
    expect(p.sources).toHaveLength(4);
    expect(p.url).not.toContain(PASS);
    const tbr = await api(p.url, { headers: { range: "bytes=2-5" } });
    expect(tbr.status).toBe(206);
    expect(await tbr.text()).toBe("2345");
    const own = await json<VodPlay>("/api/vod/play?key=" + encodeURIComponent("m:101") + "&copy=" + encodeURIComponent("m:115"));
    expect(own.copy).toBe("m:115");
    expect(own.kind).toBe("file");
    const r = await api(own.url, { headers: { range: "bytes=0-3" } });
    expect(r.status).toBe(206);
    expect(await r.text()).toBe("0123");
    const asked = fake.requests.filter((x) => x.url.startsWith("/movie/"));
    expect(asked.at(-1)?.url).toBe(`/movie/${USER}/${PASS}/115.mkv`);
    // A copy that isn't this title's is refused.
    const bad = await api("/api/vod/stream?key=" + encodeURIComponent("m:101") + "&copy=" + encodeURIComponent("m:102"));
    expect(bad.status).toBe(502);
    const badTb = await api("/api/vod/stream?key=" + encodeURIComponent("m:101") + "&copy=" + encodeURIComponent("torbox:torrent:14:1"));
    expect(badTb.status).toBe(502);
  });

  it("opens a series' seasons and episodes and finds each episode's sources", async () => {
    const t = await json<VodTitle>("/api/vod/title?key=" + encodeURIComponent("s:501"));
    // Season 2's fifth episode is only in the family's TorBox: added, with its mark.
    expect(t.details?.seasons.map((s) => [s.number, s.name, s.episodes.length])).toEqual([
      [1, "Season 1", 6],
      [2, "Season 2", 5],
    ]);
    expect(t.details!.seasons[1].episodes[4]).toMatchObject({ season: 2, number: 5, torbox: true });
    expect(t.details!.seasons[0].episodes.some((e) => e.torbox)).toBe(false);
    const own = await json<VodPlay>(`/api/vod/play?key=${encodeURIComponent("s:501")}&ep=${t.details!.seasons[1].episodes[4].id}`);
    expect(own.sources.map((s) => s.id)).toEqual(["torbox:torrent:16:1"]);
    expect(own).toMatchObject({ season: 2, number: 5, copy: "torbox:torrent:16:1" });
    const ep = t.details!.seasons[0].episodes[1];
    expect(ep).toMatchObject({ season: 1, number: 2, title: "A Map of Nowhere" });
    expect(t.upNext).toBe(t.details!.seasons[0].episodes[0].id);
    const p = await json<VodPlay>(`/api/vod/play?key=${encodeURIComponent("s:501")}&ep=${ep.id}`);
    expect(p.sources.map((s) => s.id)).toEqual(["torbox:torrent:13:2", `s:501|${ep.id}`]);
    expect(p.next?.label).toBe("S1 E3 · Lanterns Out");
    expect(p).toMatchObject({ season: 1, number: 2 });
    const x = await json<VodExtras>("/api/vod/extras?key=" + encodeURIComponent("s:501"));
    expect(x.episodes["2:1"].title).toBeTruthy();
    expect(x.age).toBe("15");
  });

  it("keeps where it was left, Continue watching, up next, and My List", async () => {
    await send("/api/vod/resume", { key: "m:103", episode: "", position: 30 * 60_000, duration: 101 * 60_000, copy: "m:103" });
    const t = await json<VodTitle>("/api/vod/title?key=" + encodeURIComponent("m:103"));
    expect(t.resume).toMatchObject({ position: 1_800_000, copy: "m:103" });
    const p = await json<VodPlay>("/api/vod/play?key=" + encodeURIComponent("m:103"));
    expect(p.resumeAt).toBe(1_800_000);
    expect(p.copy).toBe("m:103"); // the copy it was started on
    // An episode watched to the end: the next one waits from its start.
    const s = await json<VodTitle>("/api/vod/title?key=" + encodeURIComponent("s:502"));
    const [e1, e2] = s.details!.seasons[0].episodes;
    await send("/api/vod/resume", { key: "s:502", episode: e1.id, position: 2690_000, duration: 2700_000, copy: "" });
    const after = await json<VodTitle>("/api/vod/title?key=" + encodeURIComponent("s:502"));
    expect(after.upNext).toBe(e2.id);
    expect(after.resume?.position).toBe(0);
    const rows = (await json<{ rows: VodRow[] }>("/api/vod/rows?series=0")).rows;
    expect(rows[0]).toMatchObject({ id: "continue", kind: "continue" });
    expect(rows[0].items[0]).toMatchObject({ key: "m:103", sub: "71 min left" });
    expect((await send("/api/vod/mylist", { key: "s:501", on: true }, "PUT")).inList).toBe(true);
    const mine = await json<{ items: Array<{ key: string }>; continue: Array<{ key: string }> }>("/api/vod/mylist");
    expect(mine.items.map((c) => c.key)).toEqual(["s:501"]);
    expect(mine.continue.map((c) => c.key)).toEqual(["s:502", "m:103"]);
    await api("/api/vod/resume?key=" + encodeURIComponent("m:103"), { method: "DELETE" });
    expect((await json<{ continue: unknown[] }>("/api/vod/mylist")).continue).toHaveLength(1);
    expect(fs.statSync(path.join(dir, "vod-state.json")).mode & 0o777).toBe(0o600);
  });

  it("shows how far each episode was watched, and carries on with the newest", async () => {
    const s = await json<VodTitle>("/api/vod/title?key=" + encodeURIComponent("s:503"));
    const [e1, e2] = s.details!.seasons[0].episodes;
    await send("/api/vod/resume", { key: "s:503", episode: e1.id, position: 20 * 60_000, duration: 40 * 60_000, copy: "" });
    await send("/api/vod/resume", { key: "s:503", episode: e2.id, position: 10 * 60_000, duration: 40 * 60_000, copy: "" });
    const t = await json<VodTitle>("/api/vod/title?key=" + encodeURIComponent("s:503"));
    const eps = t.details!.seasons[0].episodes;
    expect(eps[0].progress).toBeCloseTo(0.5);
    expect(eps[1].progress).toBeCloseTo(0.25);
    expect(t.upNext).toBe(e2.id);
    const mine = await json<{ continue: Array<{ key: string; episode?: string }> }>("/api/vod/mylist");
    expect(mine.continue.filter((c) => c.key === "s:503").map((c) => c.episode)).toEqual([e2.id]);
    await api("/api/vod/resume?key=" + encodeURIComponent("s:503"), { method: "DELETE" });
    const gone = await json<VodTitle>("/api/vod/title?key=" + encodeURIComponent("s:503"));
    expect(gone.details!.seasons[0].episodes.every((e) => e.progress === undefined)).toBe(true);
  });

  it("searches films and shows", async () => {
    const r = await json<{ items: Array<{ name: string }> }>("/api/vod/search?q=lantern");
    expect(r.items.map((c) => c.name)).toEqual(["The Lantern Keeper", "Paper Lanterns"]);
  });

  it("finds subtitles on OpenSubtitles and gives them as WebVTT", async () => {
    const r = await json<{ items: VodSubtitle[]; error?: string }>("/api/vod/subs?key=" + encodeURIComponent("m:101"));
    expect(r.error).toBeUndefined();
    expect(r.items.map((x) => x.lang)).toEqual(["en", "en", "en", "fr"]);
    expect(r.items[0].words).toContain("English");
    const asked = fake.requests.filter((x) => x.url.startsWith("/os/api/v1/subtitles")).at(-1)!;
    expect(asked.url).toContain("imdb_id=7000101");
    const f = await api("/api/vod/subs/file?id=" + r.items[0].id);
    expect(f.headers.get("content-type")).toContain("text/vtt");
    const vtt = await f.text();
    expect(vtt.startsWith("WEBVTT")).toBe(true);
    expect(vtt).toContain("00:00:00.500 --> 00:00:04.000");
    expect(vtt).not.toContain("{\\an8}");
  });

  it("keeps each profile's own resume points and My List", async () => {
    type Mine = { items: Array<{ key: string }>; continue: Array<{ key: string }> };
    const family = await json<Mine>("/api/vod/mylist");
    const made = await send("/api/live/profiles", { name: "Sam" });
    const sam = made.list.find((p: { name: string }) => p.name === "Sam");
    await send("/api/live/profiles/use", { id: sam.id });
    expect(await json<Mine>("/api/vod/mylist")).toMatchObject({ items: [], continue: [] });
    await send("/api/vod/mylist", { key: "m:104", on: true }, "PUT");
    await send("/api/vod/resume", { key: "m:104", episode: "", position: 5 * 60_000, duration: 90 * 60_000, copy: "" });
    const file = path.join(dir, `vod-state.p${sam.id}.json`);
    expect(fs.statSync(file).mode & 0o777).toBe(0o600);
    await send("/api/live/profiles/use", { id: 0 });
    const back = await json<Mine>("/api/vod/mylist");
    expect(back.items.map((c) => c.key)).toEqual(family.items.map((c) => c.key));
    expect(back.continue.map((c) => c.key)).toEqual(family.continue.map((c) => c.key));
    await json("/api/live/profiles/" + sam.id, { method: "DELETE" });
    expect(fs.existsSync(file)).toBe(false);
  });

  it("has nothing for a Kids profile", async () => {
    await send("/api/live/parental", { newPin: "1234" });
    const made = await send("/api/live/profiles", { name: "Little ones", kids: true });
    const kids = made.list.find((p: { kids: boolean }) => p.kids);
    await send("/api/live/profiles/use", { id: kids.id });
    for (const p of ["/api/vod/browse?series=0", "/api/vod/stream?key=" + encodeURIComponent("m:101"), "/api/vod/keys"]) expect((await api(p)).status, p).toBe(403);
    await send("/api/live/profiles/use", { id: 0, pin: "1234" });
    expect((await api("/api/vod/browse?series=0")).status).toBe(200);
    await send("/api/live/parental", { newPin: "" });
  });

  it("says why a key isn't accepted, without the key", async () => {
    await send("/api/vod/keys", { torbox: "wrong-torbox-key-9999" }, "PUT");
    const c = await send("/api/vod/keys/check", { service: "torbox" });
    expect(c).toEqual({ ok: false, message: "TorBox didn't accept that key" });
    await send("/api/vod/keys", { torbox: "" }, "PUT");
    const st = await json<VodKeysStatus>("/api/vod/keys");
    expect(st.torbox).toBe(false);
    const p = await json<VodPlay>("/api/vod/play?key=" + encodeURIComponent("m:101"));
    expect(p.sources.every((s) => !s.torbox)).toBe(true);
  });

  it("never sends the login or a key to the page", () => {
    const all = seen.join("\n");
    expect(all).not.toContain(PASS);
    for (const k of Object.values(KEYS)) expect(all).not.toContain(k);
    expect(all).not.toContain("wrong-torbox-key-9999");
  });
});
