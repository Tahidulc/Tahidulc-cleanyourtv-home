/**
 * A made-up ESPN (and Sky guide) on 127.0.0.1 for the sports tests and the screenshot script, answering in the shapes
 * ESPN's public site API answers in, with invented clubs and players, crests, league marks and head-and-shoulders
 * pictures drawn as SVG here. Nothing here is a real club, player, logo or service.
 *
 *   setHosts({ site: fake.base, web: fake.base, cdn: fake.base }) and skyHost.base = fake.base point the server at it.
 *   fake.goal("home")      a goal for the live game (its scoreboard and summary change)
 *   fake.red("away")       a red card in the live game
 *   fake.set({...})        the live game's clock, period or state
 */

import http from "node:http";
import type { AddressInfo } from "node:net";

interface Club {
  id: string;
  abbr: string;
  name: string;
  colour: string;
  alt: string;
}

export const CLUBS: Club[] = [
  { id: "9101", abbr: "HAR", name: "Harbour Town", colour: "c8102e", alt: "ffffff" },
  { id: "9102", abbr: "MIL", name: "Millbrook United", colour: "1d4fa3", alt: "f2c230" },
  { id: "9103", abbr: "ASH", name: "Ashford Rovers", colour: "0b7a3e", alt: "ffffff" },
  { id: "9104", abbr: "KMC", name: "Kingsmere City", colour: "6cabdd", alt: "1c2c5b" },
  { id: "9105", abbr: "EAS", name: "Eastvale", colour: "f5f5f5", alt: "111111" },
  { id: "9106", abbr: "WGA", name: "Westgate Albion", colour: "7a1f3d", alt: "9fd3f0" },
  { id: "9107", abbr: "NBR", name: "Northbridge", colour: "f08a1c", alt: "1b1b1b" },
  { id: "9108", abbr: "SFD", name: "Stanford Park", colour: "222a6b", alt: "e8e8e8" },
];

const FIRST = ["Leo", "Sam", "Theo", "Kai", "Owen", "Ravi", "Jonah", "Elias", "Marco", "Tom", "Nico", "Ade", "Finn", "Luca", "Ivo", "Dan", "Remy", "Joel"];
const LAST = ["Hartley", "Okafor", "Brennan", "Lindqvist", "Moreau", "Castell", "Whitaker", "Duarte", "Kowal", "Ashby", "Rennie", "Fairlie", "Osei", "Varga", "Pell", "Quinn", "Strand", "Tolley"];
const POS = ["G", "RB", "CD-R", "CD-L", "LB", "DM", "CM-R", "CM-L", "RW", "LW", "F", "G", "D", "D", "M", "M", "F", "F"];

function squad(club: Club, k: number) {
  return Array.from({ length: 18 }, (_, i) => ({
    id: String(70000 + Number(club.id.slice(-2)) * 100 + i),
    first: FIRST[(i + k * 3) % FIRST.length],
    last: LAST[(i * 7 + k * 5) % LAST.length],
    jersey: String(i === 0 ? 1 : i < 11 ? [2, 5, 6, 3, 4, 8, 10, 7, 11, 9][i - 1] : 12 + i),
    pos: POS[i],
    starter: i < 11,
  }));
}

function crestSvg(c: Club): string {
  return `<svg xmlns="http://www.w3.org/2000/svg" width="200" height="200" viewBox="0 0 200 200"><path d="M100 8 178 36v62c0 48-34 80-78 94C56 178 22 146 22 98V36z" fill="#${c.colour}" stroke="#${c.alt}" stroke-width="10"/><path d="M100 40l14 30 32 3-24 22 7 32-29-17-29 17 7-32-24-22 32-3z" fill="#${c.alt}"/><text x="100" y="168" font-family="Arial" font-weight="bold" font-size="30" fill="#${c.alt}" text-anchor="middle">${c.abbr}</text></svg>`;
}

function leagueSvg(label: string, colour: string): string {
  return `<svg xmlns="http://www.w3.org/2000/svg" width="200" height="200" viewBox="0 0 200 200"><circle cx="100" cy="100" r="86" fill="none" stroke="#fff" stroke-width="12"/><path d="M100 40l16 36 38 4-28 26 8 38-34-20-34 20 8-38-28-26 38-4z" fill="${colour}"/><text x="100" y="186" font-family="Arial" font-weight="bold" font-size="0" fill="#fff">${label}</text></svg>`;
}

/** A made-up channel's mark, wide as channels' logos are (no real broadcaster's). */
function channelSvg(n: number): string {
  return `<svg xmlns="http://www.w3.org/2000/svg" width="300" height="120" viewBox="0 0 300 120"><rect width="300" height="120" rx="22" fill="#2b3240"/><text x="150" y="78" font-family="Arial" font-weight="bold" font-size="50" fill="#fff" text-anchor="middle">CH ${n}</text></svg>`;
}

function headSvg(colour: string, alt: string, n: number): string {
  const skin = ["#f1c7a5", "#c98e63", "#8d5a3b", "#e0b08a", "#5e3a26"][n % 5];
  const hair = ["#2b1b12", "#111", "#6b4a2b", "#c9a15a", "#1a1a1a"][(n * 3) % 5];
  return `<svg xmlns="http://www.w3.org/2000/svg" width="350" height="254" viewBox="0 0 350 254"><path d="M70 254c4-60 40-86 105-92 65 6 101 32 105 92z" fill="#${colour}"/><path d="M150 166l25 30 25-30" fill="none" stroke="#${alt}" stroke-width="10"/><rect x="155" y="128" width="40" height="40" rx="12" fill="${skin}"/><ellipse cx="175" cy="92" rx="46" ry="54" fill="${skin}"/><path d="M128 84c2-38 24-56 48-56 26 0 46 18 46 54-10-18-30-26-48-26-20 0-36 10-46 28z" fill="${hair}"/><circle cx="158" cy="96" r="5" fill="#222"/><circle cx="192" cy="96" r="5" fill="#222"/><path d="M162 124q13 9 26 0" stroke="#7a3b2a" stroke-width="4" fill="none"/></svg>`;
}

const iso = (t: number) => new Date(t).toISOString().replace(/\.\d+Z$/, "Z");

export interface FakeEspn {
  base: string;
  close(): Promise<void>;
  goal(side: "home" | "away"): void;
  red(side: "home" | "away"): void;
  set(o: Partial<{ minute: number; period: number; state: "pre" | "in" | "post"; halftime: boolean }>): void;
  requests: string[];
}

/** The games: one live (Harbour Town v Millbrook United), one about to kick off with line-ups, one finished, one tonight. */
export function startFakeEspn(now = Date.now()): Promise<FakeEspn> {
  const requests: string[] = [];
  const live = {
    id: "740001", home: CLUBS[0], away: CLUBS[1], kickoff: now - 67 * 60_000, minute: 67, period: 2, state: "in" as "pre" | "in" | "post",
    halftime: false, hs: 1, as: 0,
    goals: [{ side: "home" as const, minute: "23'", who: 9, kind: "" }],
    reds: [] as Array<{ side: "home" | "away"; minute: string; who: number }>,
  };
  const soon = { id: "740002", home: CLUBS[2], away: CLUBS[3], kickoff: now + 18 * 60_000 };
  const done = { id: "740003", home: CLUBS[4], away: CLUBS[5], kickoff: now - 4 * 3600_000, hs: 2, as: 2 };
  const later = { id: "740004", home: CLUBS[6], away: CLUBS[7], kickoff: now + 5 * 3600_000 };
  const tomorrowUcl = { id: "750001", home: CLUBS[3], away: CLUBS[0], kickoff: now + 26 * 3600_000 };

  const comp = (club: Club, homeAway: "home" | "away", score: string | null, base: string) => ({
    id: club.id,
    homeAway,
    score: score ?? "",
    form: "WDWLW",
    team: {
      id: club.id, abbreviation: club.abbr, displayName: club.name, shortDisplayName: club.name.replace(" United", " Utd"),
      color: club.colour, alternateColor: club.alt, logo: `${base}/i/teamlogos/soccer/500/${club.id}.png`,
    },
  });

  const name = (club: Club, i: number) => {
    const p = squad(club, CLUBS.indexOf(club))[i];
    return { id: p.id, displayName: `${p.first} ${p.last}`, shortName: `${p.first[0]}. ${p.last}`, lastName: p.last };
  };

  function liveEvent(base: string) {
    const detail = live.state === "post" ? "FT" : live.halftime ? "HT" : `${live.minute}'`;
    const details = [
      ...live.goals.map((g) => ({
        type: { text: "Goal" }, scoringPlay: true, penaltyKick: g.kind === "pen", ownGoal: false, clock: { displayValue: g.minute },
        team: { id: (g.side === "home" ? live.home : live.away).id }, athletesInvolved: [name(g.side === "home" ? live.home : live.away, g.who)],
      })),
      ...live.reds.map((r) => ({
        type: { text: "Red Card" }, redCard: true, clock: { displayValue: r.minute }, team: { id: (r.side === "home" ? live.home : live.away).id },
        athletesInvolved: [name(r.side === "home" ? live.home : live.away, r.who)],
      })),
    ];
    return {
      id: live.id, date: iso(live.kickoff),
      competitions: [{
        date: iso(live.kickoff),
        status: {
          clock: live.minute * 60, displayClock: `${live.minute}'`, period: live.period,
          type: { state: live.state, completed: live.state === "post", name: live.halftime ? "STATUS_HALFTIME" : live.state === "post" ? "STATUS_FULL_TIME" : "STATUS_SECOND_HALF", shortDetail: detail },
        },
        venue: { fullName: "Harbour Road" },
        competitors: [comp(live.home, "home", String(live.hs), base), comp(live.away, "away", String(live.as), base)],
        details,
        geoBroadcasts: [{ media: { shortName: "TNT Sports 1" } }],
      }],
    };
  }

  function plainEvent(g: { id: string; home: Club; away: Club; kickoff: number; hs?: number; as?: number }, state: "pre" | "post", base: string) {
    return {
      id: g.id, date: iso(g.kickoff),
      competitions: [{
        date: iso(g.kickoff),
        status: { clock: 0, displayClock: "0'", period: state === "post" ? 2 : 0, type: { state, completed: state === "post", name: state === "post" ? "STATUS_FULL_TIME" : "STATUS_SCHEDULED", shortDetail: state === "post" ? "FT" : "Sat" } },
        venue: { fullName: g.home.name + " Ground" },
        competitors: [comp(g.home, "home", state === "post" ? String(g.hs) : null, base), comp(g.away, "away", state === "post" ? String(g.as) : null, base)],
        details: [],
        geoBroadcasts: [],
      }],
    };
  }

  function rosters(home: Club, away: Club, base: string, withPlays: boolean) {
    return [home, away].map((club, k) => ({
      homeAway: k === 0 ? "home" : "away",
      formation: k === 0 ? "4-3-3" : "4-2-3-1",
      team: { id: club.id, color: club.colour, alternateColor: club.alt },
      uniform: { color: club.colour, alternateColor: club.alt },
      roster: squad(club, CLUBS.indexOf(club)).map((p, i) => ({
        jersey: p.jersey, starter: p.starter, formationPlace: p.starter ? String(i + 1) : "0", captain: i === 4,
        position: { abbreviation: p.pos },
        athlete: { id: p.id, displayName: `${p.first} ${p.last}`, shortName: `${p.first[0]}. ${p.last}`, lastName: p.last, headshot: { href: `${base}/i/headshots/soccer/players/full/${p.id}.png` } },
        plays: withPlays && k === 0 && i === 9 ? [{ didScore: true, clock: { displayValue: "23'" } }] : [],
      })),
    }));
  }

  function summary(id: string, base: string) {
    const g = id === live.id ? live : id === soon.id ? soon : id === done.id ? done : id === later.id ? later : tomorrowUcl;
    const isLive = id === live.id;
    const header = {
      id,
      competitions: [isLive ? liveEvent(base).competitions[0] : plainEvent(g as typeof done, id === done.id ? "post" : "pre", base).competitions[0]],
    };
    const keyEvents = isLive
      ? [
          { id: "k1", type: { text: "Kickoff" }, clock: { displayValue: "0'" } },
          { id: "k2", type: { text: "Yellow Card" }, clock: { displayValue: "14'" }, team: { id: live.away.id }, participants: [{ athlete: name(live.away, 3) }] },
          ...live.goals.map((x, i) => ({ id: "g" + i, type: { text: "Goal" }, clock: { displayValue: x.minute }, team: { id: (x.side === "home" ? live.home : live.away).id }, participants: [{ athlete: name(x.side === "home" ? live.home : live.away, x.who) }, { athlete: name(x.side === "home" ? live.home : live.away, 7) }] })),
          { id: "k3", type: { text: "Halftime" }, clock: { displayValue: "45'+2'" } },
          { id: "k4", type: { text: "Substitution" }, clock: { displayValue: "58'" }, team: { id: live.away.id }, participants: [{ athlete: name(live.away, 13) }, { athlete: name(live.away, 8) }] },
          ...live.reds.map((x, i) => ({ id: "r" + i, type: { text: "Red Card" }, clock: { displayValue: x.minute }, team: { id: (x.side === "home" ? live.home : live.away).id }, participants: [{ athlete: name(x.side === "home" ? live.home : live.away, x.who) }] })),
        ]
      : [];
    const stats = (hp: string, a: string[]) => a.map((v, i) => ({ name: ["possessionPct", "totalShots", "shotsOnTarget", "wonCorners", "foulsCommitted", "offsides", "yellowCards", "saves"][i], displayValue: i === 0 ? hp : v }));
    return {
      header,
      keyEvents,
      rosters: id === later.id || id === tomorrowUcl.id ? [] : rosters(g.home, g.away, base, isLive),
      boxscore: isLive || id === done.id
        ? { teams: [{ team: { id: g.home.id }, statistics: stats("58.3", ["", "14", "6", "7", "9", "2", "1", "2"]) }, { team: { id: g.away.id }, statistics: stats("41.7", ["", "7", "2", "3", "12", "1", "2", "5"]) }] }
        : { teams: [] },
      gameInfo: { venue: { fullName: g.home.name + " Ground" }, attendance: 41231, officials: [{ displayName: "Alex Referee" }] },
      commentary: isLive ? [{ text: "Fourth official has announced 2 minutes of added time.", time: { displayValue: "45'" } }] : [],
    };
  }

  function standings(base: string) {
    return {
      children: [{
        name: "Premier",
        standings: {
          entries: CLUBS.map((c, i) => ({
            team: { id: c.id, displayName: c.name, shortDisplayName: c.name, logos: [{ href: `${base}/i/teamlogos/soccer/500/${c.id}.png` }] },
            note: i < 2 ? { description: "Champions League" } : i === CLUBS.length - 1 ? { description: "Relegation" } : undefined,
            stats: [
              { name: "rank", displayValue: String(i + 1) }, { name: "gamesPlayed", displayValue: "17" }, { name: "wins", displayValue: String(12 - i) },
              { name: "ties", displayValue: String(2 + (i % 3)) }, { name: "losses", displayValue: String(3 + i) },
              { name: "pointDifferential", displayValue: String(18 - i * 5) }, { name: "points", displayValue: String(38 - i * 4) },
            ],
          })),
        },
      }],
    };
  }

  const server = http.createServer((req, res) => {
    const u = new URL(req.url ?? "/", "http://x");
    requests.push(u.pathname + u.search);
    const base = `http://${req.headers.host}`;
    const p = u.pathname;
    const json = (b: unknown) => res.writeHead(200, { "content-type": "application/json" }).end(JSON.stringify(b));
    const svg = (s: string) => res.writeHead(200, { "content-type": "image/svg+xml", "cache-control": "max-age=3600" }).end(s);
    let m: RegExpExecArray | null;
    if ((m = /^\/apis\/site\/v2\/sports\/soccer\/([a-z0-9._]+)\/scoreboard$/.exec(p))) {
      const slug = m[1];
      const day = u.searchParams.get("dates") ?? "";
      const d = new Date(now);
      const today = `${d.getFullYear()}${String(d.getMonth() + 1).padStart(2, "0")}${String(d.getDate()).padStart(2, "0")}`;
      const events: unknown[] = [];
      const logos = [{ href: `${base}/i/leaguelogos/soccer/500-dark/${slug}.png`, rel: ["full", "dark"] }];
      if (slug === "eng.1" && day === today) events.push(liveEvent(base), plainEvent(soon, "pre", base), plainEvent(done, "post", base), plainEvent(later, "pre", base));
      if (slug === "uefa.champions" && day !== today) events.push(plainEvent(tomorrowUcl, "pre", base));
      return json({ leagues: [{ logos }], events });
    }
    if ((m = /^\/apis\/site\/v2\/sports\/soccer\/([a-z0-9._]+)\/summary$/.exec(p))) return json(summary(u.searchParams.get("event") ?? "", base));
    if ((m = /^\/apis\/v2\/sports\/soccer\/([a-z0-9._]+)\/standings$/.exec(p))) return json(standings(base));
    if ((m = /^\/apis\/site\/v2\/sports\/soccer\/([a-z0-9._]+)\/teams\/(\d+)\/schedule$/.exec(p))) {
      const id = m[2];
      const fixtures = u.searchParams.get("fixture") === "true";
      const c = CLUBS.find((x) => x.id === id) ?? CLUBS[0];
      const others = CLUBS.filter((x) => x.id !== id);
      const events = others.slice(0, 5).map((o, i) => {
        const t = fixtures ? now + (i + 1) * 7 * 86_400_000 : now - (i + 1) * 7 * 86_400_000;
        const home = i % 2 ? o : c;
        const away = i % 2 ? c : o;
        return {
          id: "76" + id + i, date: iso(t),
          competitions: [{ status: { type: { state: fixtures ? "pre" : "post" } }, competitors: [
            { homeAway: "home", team: { id: home.id, shortDisplayName: home.name }, score: fixtures ? "" : { displayValue: String((i * 3) % 4) } },
            { homeAway: "away", team: { id: away.id, shortDisplayName: away.name }, score: fixtures ? "" : { displayValue: String((i * 2) % 3) } },
          ] }],
        };
      });
      return json({ events });
    }
    if ((m = /^\/apis\/site\/v2\/sports\/soccer\/([a-z0-9._]+)\/teams\/(\d+)\/roster$/.exec(p))) {
      const c = CLUBS.find((x) => x.id === m![2]) ?? CLUBS[0];
      return json({
        team: { id: c.id, displayName: c.name, color: c.colour, logo: `${base}/i/teamlogos/soccer/500/${c.id}.png` },
        athletes: squad(c, CLUBS.indexOf(c)).map((pl) => ({
          id: pl.id, displayName: `${pl.first} ${pl.last}`, jersey: pl.jersey, position: { abbreviation: pl.pos }, age: 19 + (Number(pl.id) % 14),
          citizenship: "Made-up Land", headshot: { href: `${base}/i/headshots/soccer/players/full/${pl.id}.png` },
        })),
      });
    }
    if ((m = /^\/apis\/site\/v2\/sports\/basketball\/nba\/scoreboard$/.exec(p))) {
      return json({
        events: [{
          id: "880001", date: iso(now - 30 * 60_000),
          competitions: [{
            status: { clock: 252, displayClock: "4:12", period: 3, type: { state: "in", shortDetail: "Q3 4:12", name: "STATUS_IN_PROGRESS" } },
            competitors: [
              { homeAway: "home", score: "78", records: [{ summary: "18-9" }], team: { id: "801", abbreviation: "BAY", displayName: "Bayside Comets", shortDisplayName: "Comets", color: "552583", alternateColor: "fdb927", logo: `${base}/i/teamlogos/nba/801.png` } },
              { homeAway: "away", score: "74", records: [{ summary: "15-12" }], team: { id: "802", abbreviation: "PIN", displayName: "Pine Valley Owls", shortDisplayName: "Owls", color: "006bb6", alternateColor: "f58426", logo: `${base}/i/teamlogos/nba/802.png` } },
            ],
          }],
        }],
      });
    }
    if (/^\/apis\/site\/v2\/sports\//.test(p)) return json({ events: [] });
    if ((m = /^\/i\/teamlogos\/soccer\/500\/(\d+)\.png$/.exec(p))) {
      const c = CLUBS.find((x) => x.id === m![1]);
      return c ? svg(crestSvg(c)) : void res.writeHead(404).end();
    }
    if ((m = /^\/i\/teamlogos\/nba\/(\d+)\.png$/.exec(p))) return svg(crestSvg({ id: m[1], abbr: m[1] === "801" ? "BAY" : "PIN", name: "", colour: m[1] === "801" ? "552583" : "006bb6", alt: "fdb927" }));
    if ((m = /^\/i\/leaguelogos\/soccer\/500-dark\/([a-z0-9._]+)\.png$/.exec(p))) return svg(leagueSvg(m[1], m[1] === "uefa.champions" ? "#9fb6ff" : "#fff"));
    if ((m = /^\/i\/channels\/(\d+)\.png$/.exec(p))) return svg(channelSvg(Number(m[1])));
    if ((m = /^\/i\/headshots\/soccer\/players\/full\/(\d+)\.png$/.exec(p))) {
      const n = Number(m[1]);
      const c = CLUBS[Math.floor(n / 100) % 100 - 1] ?? CLUBS[0];
      return svg(headSvg(c.colour, c.alt, n));
    }
    if (/^\/hawk\/linear\/schedule\//.test(p)) {
      return json({
        schedule: [{ sid: "4010", events: [{ st: Math.floor((live.kickoff - 15 * 60_000) / 1000), d: 7200, t: `Live PL: ${live.home.name} v ${live.away.name}` }] }],
      });
    }
    res.writeHead(404).end();
  });

  return new Promise((resolve) =>
    server.listen(0, "127.0.0.1", () => {
      const port = (server.address() as AddressInfo).port;
      resolve({
        base: `http://127.0.0.1:${port}`,
        requests,
        close: () => new Promise((r) => { server.closeAllConnections?.(); server.close(() => r()); }),
        goal(sideOf) {
          if (sideOf === "home") live.hs++;
          else live.as++;
          live.goals.push({ side: sideOf, minute: `${live.minute}'`, who: 10, kind: "" });
        },
        red(sideOf) {
          live.reds.push({ side: sideOf, minute: `${live.minute}'`, who: 4 });
        },
        set(o) {
          Object.assign(live, o);
        },
      });
    }),
  );
}

/** A playlist of sports channels for the matching (names as providers give them; streams from the fake provider). */
export function sportsM3u(providerBase: string, espnBase: string): string {
  const chans: Array<[string, string, string]> = [
    ["UK: Sky Sports Premier League UHD", "UK Sports", "skypl4k"],
    ["UK: Sky Sports Premier League FHD", "UK Sports", "skyplhd"],
    ["UK: TNT Sports 1 HD", "UK Sports", "tnt1"],
    ["EPL 03: Ashford Rovers v Kingsmere City 20:00", "Events", "ev3"],
    ["DE: Sky Sport Bundesliga 1", "Germany", "skyde"],
    ["Arena Sport 1", "Sport", "arena1.hf"],
    ["Homefield News", "News", "news.hf"],
  ];
  const lines = ["#EXTM3U"];
  chans.forEach(([n, g, id], i) => {
    lines.push(`#EXTINF:-1 tvg-id="${id}" tvg-logo="${espnBase}/i/channels/${i + 1}.png" group-title="${g}" tvg-chno="${i + 1}",${n}`);
    lines.push(`${providerBase}/live/${i + 1}.ts`);
  });
  return lines.join("\n");
}
