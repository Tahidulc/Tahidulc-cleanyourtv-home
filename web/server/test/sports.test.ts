import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { afterAll, beforeAll, describe, expect, it } from "vitest";
import type { Game } from "../../shared/sports";
import { cleanBoardPrefs, DEFAULT_BOARD_PREFS } from "../../shared/sports";
import { startServer, type Running } from "../src/server";
import { board, form, minuteStart, parseGame, parseSchedule, parseSummary, parseTable, setHosts } from "../src/sports/espn";
import { order } from "../src/sports/feed";
import { channelKey, channelsFor, clubNames, english, gameOn, keyIndex, namesBoth, quality, skyChannel, tidy, words } from "../src/sports/matching";
import { posterFace } from "../src/sports/routes";
import { listing, skyHost } from "../src/sports/sky";
import { CLUBS, sportsM3u, startFakeEspn, type FakeEspn } from "./fakeEspn";
import { startFakeProvider, type FakeProvider } from "./fakeProvider";

const event = (o: Partial<{ state: string; name: string; short: string; clock: number; display: string }> = {}) => ({
  id: "1",
  date: "2026-12-19T15:00:00Z",
  competitions: [
    {
      status: { clock: o.clock ?? 2760, displayClock: o.display ?? "46'", period: 2, type: { state: o.state ?? "in", name: o.name ?? "STATUS_SECOND_HALF", shortDetail: o.short ?? "46'" } },
      venue: { fullName: "Somewhere Park" },
      competitors: [
        { homeAway: "away", score: "0", form: "LLDWW", team: { id: "2", abbreviation: "MIL", displayName: "Millbrook United", shortDisplayName: "Millbrook Utd", color: "c8102e", alternateColor: "1d4fa3" } },
        { homeAway: "home", score: "1", form: "W-W-D-L-W-W", team: { id: "1", abbreviation: "HAR", displayName: "Harbour Town", shortDisplayName: "Harbour", color: "c8102e", alternateColor: "ffffff" } },
      ],
      details: [
        { scoringPlay: true, penaltyKick: true, clock: { displayValue: "23'" }, team: { id: "1" }, athletesInvolved: [{ id: "77", displayName: "Leo Hartley" }] },
        { redCard: true, type: { text: "Red Card" }, clock: { displayValue: "40'" }, team: { id: "2" }, athletesInvolved: [{ id: "78", displayName: "Sam Okafor" }] },
      ],
      geoBroadcasts: [{ media: { shortName: "TNT Sports 1" } }],
    },
  ],
});

describe("ESPN's scoreboard", () => {
  it("reads a live game: sides, score, goals, red cards, broadcasters", () => {
    const g = parseGame(event(), "eng.1")!;
    expect(g.home.name).toBe("Harbour");
    expect(g.away.full).toBe("Millbrook United");
    expect([g.home.score, g.away.score]).toEqual(["1", "0"]);
    expect(g.state).toBe("in");
    expect(g.tag).toBe("PL");
    expect(g.goals).toEqual([{ key: "G|1|23'|Leo Hartley", player: "Leo Hartley", minute: "23'", side: "home", kind: "pen", athleteId: "77" }]);
    expect(g.reds[0]).toMatchObject({ side: "away", minute: "40'" });
    expect(g.broadcasts).toEqual(["TNT Sports 1"]);
    expect(g.home.form).toBe("WDLWW");
    // the clubs' colours clash (both red): the away side wears its second
    expect(g.away.color).toBe("1d4fa3");
  });

  it("takes the minute's start, not the minute being played (GameClock.minuteStart)", () => {
    expect(minuteStart(2760, "46'")).toBe(2700);
    expect(minuteStart(2850, "45'+2'")).toBe(2850);
    expect(minuteStart(0, "")).toBe(0);
  });

  it("reads half time as a break, a full-time name as over", () => {
    expect(parseGame(event({ name: "STATUS_HALFTIME", short: "HT" }), "eng.1")!.halftime).toBe(true);
    const ft = parseGame(event({ name: "STATUS_FULL_TIME", short: "FT" }), "eng.1")!;
    expect(ft.state).toBe("post");
    expect(ft.detail).toBe("FT");
    expect(parseGame(event({ state: "pre", name: "STATUS_SCHEDULED", short: "Sat" }), "eng.1")!.state).toBe("pre");
  });

  it("leaves out a game in a shape not read, keeps the rest, takes the league's dark logo", () => {
    const gs = board("eng.1", { leagues: [{ logos: [{ href: "https://x/light.png", rel: ["full", "default"] }, { href: "https://x/dark.png", rel: ["full", "dark"] }] }], events: [{ id: "bad" }, event()] });
    expect(gs).toHaveLength(1);
    expect(gs[0].leagueLogo).toBe("https://x/dark.png");
  });

  it("keeps form to W, D and L, the last five", () => {
    expect(form("w-d-l-x-w-w")).toBe("WDLWW");
    expect(form("WWDLWWL")).toBe("DLWWL");
  });

  it("orders live first, then to come, then finished", () => {
    const g = (id: string, state: Game["state"], kickoff: number) => ({ ...parseGame(event(), "eng.1")!, id, state, kickoff });
    expect(order([g("a", "post", 1), g("b", "pre", 5), g("c", "in", 3), g("d", "pre", 4)]).map((x) => x.id)).toEqual(["c", "d", "b", "a"]);
  });
});

describe("ESPN's summary, table and schedule", () => {
  const root = {
    header: { id: "9", competitions: [{ competitors: [{ homeAway: "home", id: "1" }, { homeAway: "away", id: "2" }] }] },
    keyEvents: [
      { type: { text: "Kickoff" } },
      { id: "a", type: { text: "Goal" }, clock: { displayValue: "12'" }, team: { id: "1" }, participants: [{ athlete: { id: "5", displayName: "A One" } }, { athlete: { id: "6", displayName: "B Two" } }] },
      { type: { text: "Halftime" } },
      { id: "b", type: { text: "Substitution" }, clock: { displayValue: "60'" }, team: { id: "2" }, participants: [{ athlete: { displayName: "C On" } }, { athlete: { displayName: "D Off" } }] },
    ],
    rosters: [
      { homeAway: "home", formation: "4-4-2", uniform: { color: "ff0000" }, roster: [{ jersey: "9", starter: true, formationPlace: "11", position: { abbreviation: "F" }, athlete: { id: "5", displayName: "A One", shortName: "A. One" }, plays: [{ didScore: true }, { yellowCard: true }] }] },
      { homeAway: "away", formation: "3-5-2", roster: [{ jersey: "14", starter: false, subbedIn: { didSub: true }, position: { abbreviation: "M" }, athlete: { id: "8", displayName: "C On", lastName: "On" }, plays: [{ substitution: true, clock: { displayValue: "60'" } }] }] },
    ],
    boxscore: { teams: [{ team: { id: "2" }, statistics: [{ name: "possessionPct", displayValue: "40" }, { name: "totalShots", displayValue: "3" }] }, { team: { id: "1" }, statistics: [{ name: "possessionPct", displayValue: "60" }, { name: "totalShots", displayValue: "9" }] }] },
    commentary: [{ text: "Fourth official has announced 3 minutes of added time.", time: { displayValue: "45'" } }],
  };

  it("reads events (half time placed), line-ups and stats", () => {
    const s = parseSummary(root);
    expect(s.events.map((e) => e.what)).toEqual(["Goal", "Substitution"]);
    expect(s.halfTimeAt).toBe(1);
    expect(s.events[0]).toMatchObject({ side: "home", player: "A One", second: "B Two", playerId: "5" });
    expect(s.home[0]).toMatchObject({ number: "9", short: "One", goals: 1, cards: "Y", starter: true, place: 11 });
    expect(s.home[0].photo).toContain("/i/headshots/soccer/players/full/5.png");
    expect(s.away[0]).toMatchObject({ on: "60'", starter: false });
    expect([s.homeFormation, s.awayFormation, s.homeKit]).toEqual(["4-4-2", "3-5-2", "ff0000"]);
    expect(s.stats).toEqual([["Possession", "60%", "40%"], ["Shots", "9", "3"]]);
    expect(s.added[0]).toBe(3);
  });

  it("reads a table in rank order with its notes, and a schedule oldest first", () => {
    const t = parseTable({ children: [{ standings: { entries: [
      { team: { id: "2", shortDisplayName: "Two" }, stats: [{ name: "rank", displayValue: "2" }, { name: "points", displayValue: "30" }] },
      { team: { id: "1", shortDisplayName: "One" }, note: { description: "Champions League" }, stats: [{ name: "rank", displayValue: "1" }, { name: "points", displayValue: "33" }] },
    ] } }] });
    expect(t.map((r) => [r.rank, r.name, r.points, r.note])).toEqual([[1, "One", "33", "Champions League"], [2, "Two", "30", ""]]);
    const s = parseSchedule({ events: [
      { id: "b", date: "2026-12-20T15:00Z", competitions: [{ competitors: [{ homeAway: "away", team: { id: "2", shortDisplayName: "Two" }, score: { displayValue: "1" } }, { homeAway: "home", team: { id: "1", shortDisplayName: "One" }, score: 3 }], status: { type: { state: "post" } } }] },
      { id: "a", date: "2026-12-13T15:00Z", competitions: [{ competitors: [{ homeAway: "home", team: { id: "1" } }, { homeAway: "away", team: { id: "3" } }] }] },
    ] });
    expect(s.map((r) => r.id)).toEqual(["a", "b"]);
    expect(s[1]).toMatchObject({ home: "One", homeScore: "3", away: "Two", awayScore: "1", state: "post" });
  });
});

describe("matching a game and the family's channels", () => {
  const g = parseGame(event(), "eng.1")!;
  const ch = (key: string, name: string, group = "") => ({ key, name, group, logo: "" });

  it("names a club as channels and guides do", () => {
    expect(clubNames("Man Utd", "Manchester United")).toEqual(expect.arrayContaining(["man utd", "manchester united", "manchester utd", "man united"]));
    expect(clubNames("Spurs", "Tottenham Hotspur")).toContain("tottenham");
    expect(clubNames("Man City", "Manchester City")).not.toContain("manchester");
    expect(namesBoth(words("EPL 03: Harbour Town v Millbrook United"), [clubNames(g.home.name, g.home.full), clubNames(g.away.name, g.away.full)])).toBe(true);
    expect(namesBoth(words("Harbour Town Highlights"), [clubNames(g.home.name, g.home.full), clubNames(g.away.name, g.away.full)])).toBe(false);
  });

  it("tells English channels, pictures and broadcasters by name", () => {
    expect(english("UK: Sky Sports Main Event")).toBe(2);
    expect(english("DE: Sky Sport Bundesliga")).toBe(0);
    expect(english("beIN Sports Arabic 1")).toBe(0);
    expect(english("Arena Sport 1")).toBe(1);
    expect(quality("UK: Sky Sports Premier League UHD")).toBe(4);
    expect(quality("TNT Sports 1 FHD")).toBe(3);
    expect(channelKey("UK: TNT SPORTS 1 FHD")).toBe(channelKey("TNT Sports 1"));
    expect(skyChannel("|UK| Sky Sports Premier League 4K")).toBe("Sky Sports Premier League");
    expect(tidy("UK: SKY SPORTS MAIN EVENT FHD")).toBe("Sky Sports Main Event");
  });

  it("lists English channels first (the TV's rank), a broadcaster's 4K version before its HD one", () => {
    const channels = [
      ch("a", "Arena Sport 1"),
      ch("tnt", "UK: TNT Sports 1 HD"),
      ch("pl4k", "UK: Sky Sports Premier League UHD"),
      ch("plhd", "UK: Sky Sports Premier League FHD"),
      ch("ev", "EPL 03: Harbour Town v Millbrook United 15:00"),
      ch("de", "DE: TNT Sports 1"),
      ch("g", "Kick Off TV"),
    ];
    const now = Date.now();
    const nowNext = { g: [{ start: now - 60_000, stop: now + 3600_000, title: "Live: Harbour v Millbrook United", desc: "", icon: "", category: "" }, null] as [never, null] };
    const rows = channelsFor(g, { channels, nowNext, byKey: keyIndex(channels), at: now });
    const keys = rows.map((r) => r.key);
    expect(keys[0]).toBe("pl4k");
    expect(rows.find((r) => r.key === "ev")!.why).toBe("Named for this game");
    expect(keys).toContain("g");
    expect(keys.indexOf("pl4k")).toBeLessThan(keys.indexOf("plhd"));
    expect(rows.find((r) => r.key === "pl4k")!.uhd).toBe(true);
    expect(keys).toContain("tnt");
    expect(keys).not.toContain("de");
    expect(keys).not.toContain("a");
  });

  it("finds the game a channel shows: by its name, by its guide, by Sky's guide", () => {
    const now = Date.now();
    const live = { ...g, kickoff: now - 46 * 60_000 };
    expect(gameOn(ch("ev", "EPL: Harbour v Millbrook Utd"), [live], { channels: [], nowNext: {}, at: now }).game?.id).toBe("1");
    const nn = { x: [{ start: now - 60_000, stop: now + 3600_000, title: "Premier League: Harbour Town v Millbrook United", desc: "", icon: "", category: "" }, null] as [never, null] };
    expect(gameOn(ch("x", "Kick Off TV"), [live], { channels: [], nowNext: nn, at: now }).why).toContain("guide");
    const onSky = new Map([["1", ["Sky Sports Premier League"]]]);
    expect(gameOn(ch("pl", "UK: Sky Sports Premier League FHD"), [live], { channels: [], nowNext: {}, onSky, at: now }).game?.id).toBe("1");
    expect(gameOn(ch("de", "DE: Sky Sports Premier League"), [live], { channels: [], nowNext: {}, onSky, at: now }).game).toBeNull();
    expect(gameOn(ch("n", "Homefield News"), [live], { channels: [], nowNext: {}, at: now }).game).toBeNull();
  });

  it("reads Sky's live listings", () => {
    expect(listing("Live PL: Harbour v Millbrook Utd", g)).toBe(true);
    expect(listing("PL Highlights: Harbour v Millbrook Utd", g)).toBe(false);
  });
});

describe("Coming up's poster faces", () => {
  const player = (name: string, position: string, listed: boolean) => ({
    id: name,
    name,
    number: "9",
    position,
    age: "",
    nationality: "",
    photo: listed ? `https://example.invalid/${name}.png` : "",
    listed,
  });

  it("takes a listed forward, else a midfielder, else anyone listed; none without a photo", () => {
    expect(posterFace([player("a", "G", true), player("b", "M", true), player("c", "F", true)])?.name).toBe("c");
    expect(posterFace([player("a", "G", true), player("b", "M", true), player("c", "F", false)])?.name).toBe("b");
    expect(posterFace([player("a", "G", true), player("c", "F", false)])?.name).toBe("a");
    expect(posterFace([player("c", "F", false)])).toBeNull();
  });
});

describe("the board's settings", () => {
  it("keeps every value within its range, the defaults for anything odd", () => {
    const p = cleanBoardPrefs({ height: 5, width: 0.1, style: "nope" as never, delays: { a: 500, b: -3, c: "x" as never }, usualDelay: 30 });
    expect(p.height).toBe(0.12);
    expect(p.width).toBe(0.8);
    expect(p.style).toBe(DEFAULT_BOARD_PREFS.style);
    expect(p.delays).toEqual({ a: 180, b: 0 });
    expect(p.usualDelay).toBe(30);
  });
});

describe("the sports routes against a made-up ESPN", () => {
  let espn: FakeEspn;
  let provider: FakeProvider;
  let app: Running;
  let tmp: string;
  let m3u: import("node:http").Server;

  beforeAll(async () => {
    espn = await startFakeEspn();
    provider = await startFakeProvider();
    setHosts({ site: espn.base, web: espn.base, cdn: espn.base });
    skyHost.base = espn.base;
    tmp = fs.mkdtempSync(path.join(os.tmpdir(), "homefield-sports-"));
    const http = await import("node:http");
    m3u = http.createServer((_q, r) => r.writeHead(200, { "content-type": "audio/x-mpegurl" }).end(sportsM3u(provider.base, espn.base)));
    await new Promise<void>((r) => m3u.listen(0, "127.0.0.1", () => r()));
    app = await startServer({ port: 0, dataDir: path.join(tmp, "data"), quiet: true });
    const port = (m3u.address() as import("node:net").AddressInfo).port;
    const res = await fetch(app.url + "api/source", { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ type: "m3u", m3uUrl: `http://127.0.0.1:${port}/list.m3u` }) });
    expect(res.status).toBe(200);
  });

  afterAll(async () => {
    await app?.close();
    await espn?.close();
    await provider?.close();
    await new Promise((r) => m3u?.close(r));
    fs.rmSync(tmp, { recursive: true, force: true });
  });

  it("lists today's games, live first, each with the family's channels", async () => {
    const r = await (await fetch(app.url + "api/sports/today")).json();
    expect(r.games[0]).toMatchObject({ id: "740001", state: "in" });
    expect(r.games[0].home.name).toBe(CLUBS[0].name);
    const live = r.games[0];
    const names = live.channels.map((c: { name: string }) => c.name);
    expect(live.channels[0]).toMatchObject({ name: "Sky Sports Premier League", uhd: true });
    expect(names).toContain("TNT Sports 1");
    expect(names).not.toContain("Sky Sport Bundesliga 1");
    const soon = r.games.find((g: Game) => g.id === "740002");
    expect(soon.channels.find((c: { why: string }) => c.why === "Named for this game")?.name).toContain("Ashford Rovers v Kingsmere City");
    expect(r.comingUp.map((g: Game) => g.id)).toContain("740002");
    expect(r.games.find((g: Game) => g.sport === "basketball")).toBeTruthy();
  });

  it("gives a game's match centre and a club's page", async () => {
    const r = await (await fetch(app.url + "api/sports/game?league=eng.1&id=740001")).json();
    expect(r.game.id).toBe("740001");
    expect(r.summary.home).toHaveLength(18);
    expect(r.summary.stats[0]).toEqual(["Possession", "58.3%", "41.7%"]);
    expect(r.summary.table.length).toBeGreaterThan(3);
    const t = await (await fetch(app.url + "api/sports/team?league=eng.1&id=9101")).json();
    expect(t.name).toBe("Harbour Town");
    expect(t.squad.length).toBe(18);
    expect(t.fixtures.length).toBeGreaterThan(0);
    expect((await fetch(app.url + "api/sports/game?league=eng.1&id=x")).status).toBe(400);
  });

  it("finds the game on a channel, and none on another", async () => {
    const ch = await (await fetch(app.url + "api/channels")).json();
    const pl = ch.channels.find((c: { name: string }) => c.name.includes("Premier League FHD"));
    const news = ch.channels.find((c: { name: string }) => c.name === "Homefield News");
    const a = await (await fetch(app.url + "api/sports/channel/" + encodeURIComponent(pl.key))).json();
    expect(a.game?.id).toBe("740001");
    const b = await (await fetch(app.url + "api/sports/channel/" + encodeURIComponent(news.key))).json();
    expect(b.game).toBeNull();
  });

  it("finds a player's ESPN photo a side for Coming up's poster, a forward first", async () => {
    const r = await (await fetch(app.url + "api/sports/faces?league=eng.1&home=9103&away=9104")).json();
    expect(r.home?.photo).toContain("/i/headshots/soccer/players/full/");
    expect(r.away?.photo).toContain("/i/headshots/soccer/players/full/");
    expect(r.home.position).toBe("F");
    expect((await fetch(app.url + "api/sports/faces?league=eng.1&home=x&away=9104")).status).toBe(400);
  });

  it("keeps the board's settings, checked", async () => {
    const put = await fetch(app.url + "api/sports/prefs", { method: "PUT", headers: { "content-type": "application/json" }, body: JSON.stringify({ style: "sky_ribbon", height: 0.06 }) });
    expect((await put.json()).style).toBe("sky_ribbon");
    const got = await (await fetch(app.url + "api/sports/prefs")).json();
    expect(got).toMatchObject({ style: "sky_ribbon", height: 0.06, board: true });
    const bad = await fetch(app.url + "api/sports/prefs", { method: "PUT", headers: { "content-type": "text/plain" }, body: "{}" });
    expect(bad.status).toBe(400);
  });
});
