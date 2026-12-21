/**
 * The sports routes, added to server.ts's table (`...sportsRoutes`):
 *
 *   GET /api/sports/today                       TodayResponse: today's games with the family's channels, and Coming up
 *   GET /api/sports/game?league=&id=            GameResponse: the game (fresh), its summary, its channels
 *   GET /api/sports/team?league=&id=            TeamResponse: a club's table, results, fixtures and squad
 *   GET /api/sports/channel/<key>               ChannelGameResponse: the game that channel shows now, and why
 *   GET /api/sports/faces?league=&home=&away=   FacesResponse: a player's ESPN headshot a side, for Coming up's poster
 *   GET/PUT /api/sports/prefs                   BoardPrefs: the scoreboard's settings (sports.json, mode 600)
 *
 * ESPN's answers are cached in espn.ts; pictures go through /proxy as everything else's do.
 */

import type { IncomingMessage, ServerResponse } from "node:http";
import type { ChannelGameResponse, FacesResponse, GameResponse, PosterFace, SportsGame, SquadPlayer, TeamResponse } from "../../../shared/sports";
import { cleanBoardPrefs, type BoardPrefs } from "../../../shared/sports";
import type { DataDir } from "../config";
import type { Library } from "../library";
import { redact } from "../redact";
import { leagueName, roster, schedule, summary, table } from "./espn";
import { SportsFeed } from "./feed";
import { channelsFor, gameOn, keyIndex } from "./matching";
import { ukAll } from "./sky";

type Handler = (req: IncomingMessage, res: ServerResponse, url: URL, lib: Library, data: DataDir) => Promise<void> | void;

function send(res: ServerResponse, status: number, body: unknown): void {
  res.writeHead(status, { "content-type": "application/json; charset=utf-8", "cache-control": "no-store", "x-content-type-options": "nosniff" });
  res.end(JSON.stringify(body));
}

function fail(res: ServerResponse, status: number, e: unknown): void {
  send(res, status, { error: redact(e instanceof Error ? e.message : String(e)) });
}

const feeds = new WeakMap<DataDir, SportsFeed>();
function feed(data: DataDir): SportsFeed {
  let f = feeds.get(data);
  if (!f) feeds.set(data, (f = new SportsFeed(data)));
  return f;
}

const SLUG = /^[a-z0-9._]{1,40}$/;
const ID = /^[0-9]{1,12}$/;

function channelsOf(lib: Library) {
  return lib.channels.map((c, i) => lib.channelInfo(c, i));
}

export const sportsRoutes: Record<string, Handler> = {
  "GET /api/sports/today": async (_req, res, _u, lib, data) => {
    try {
      if (lib.loading) await lib.loading.catch(() => undefined);
      const now = Date.now();
      send(res, 200, await feed(data).today(channelsOf(lib), lib.nowNext(now), data.loadPrefs().favourites, now));
    } catch (e) {
      fail(res, 502, e);
    }
  },

  "GET /api/sports/game": async (_req, res, u, lib, data) => {
    const league = u.searchParams.get("league") ?? "";
    const id = u.searchParams.get("id") ?? "";
    if (!SLUG.test(league) || !ID.test(id)) return fail(res, 400, "Which game?");
    try {
      const f = feed(data);
      const read = await summary(league, id, 15_000);
      const game = read.game ?? f.find(league, id);
      if (!game) return fail(res, 404, "That game isn't on ESPN's scoreboard");
      // the scoreboard's logo and colours when the summary's header has none
      const known = f.find(league, id);
      if (known) {
        if (!game.leagueLogo) game.leagueLogo = known.leagueLogo;
        if (!game.goals.length) game.goals = known.goals;
        if (!game.reds.length) game.reds = known.reds;
      }
      const now = Date.now();
      const channels = channelsOf(lib);
      const onSky = new Map([[game.id, await ukAll(game).catch(() => [])]]);
      const full: SportsGame = {
        ...game,
        channels: channels.length ? channelsFor(game, { channels, nowNext: lib.nowNext(now), favourites: data.loadPrefs().favourites, onSky, at: now }) : [],
      };
      const body: GameResponse = { game: full, summary: read.summary };
      if (!body.summary.table.length && game.sport === "soccer") body.summary.table = await table(league).catch(() => []);
      send(res, 200, body);
    } catch (e) {
      fail(res, 502, e);
    }
  },

  "GET /api/sports/team": async (_req, res, u) => {
    const league = u.searchParams.get("league") ?? "";
    const id = u.searchParams.get("id") ?? "";
    if (!SLUG.test(league) || !ID.test(id)) return fail(res, 400, "Which club?");
    try {
      const [t, results, fixtures, r] = await Promise.all([
        table(league).catch(() => []),
        schedule(league, id, false).catch(() => []),
        schedule(league, id, true).catch(() => []),
        roster(league, id).catch(() => ({ team: null, squad: [] })),
      ]);
      const row = t.find((x) => x.teamId === id);
      const team = r.team ?? {};
      const body: TeamResponse = {
        id,
        league,
        leagueName: leagueName(league),
        name: String(team.displayName ?? row?.name ?? ""),
        logo: String(team.logo ?? team.logos?.[0]?.href ?? row?.logo ?? ""),
        color: String(team.color ?? ""),
        table: t,
        results: results.filter((x) => x.state === "post").slice(-10).reverse(),
        fixtures: fixtures.filter((x) => x.state !== "post").slice(0, 10),
        squad: r.squad,
      };
      send(res, 200, body);
    } catch (e) {
      fail(res, 502, e);
    }
  },

  "GET /api/sports/faces": async (_req, res, u) => {
    const league = u.searchParams.get("league") ?? "";
    const home = u.searchParams.get("home") ?? "";
    const away = u.searchParams.get("away") ?? "";
    if (!SLUG.test(league) || !ID.test(home) || !ID.test(away)) return fail(res, 400, "Which clubs?");
    const one = async (id: string) => posterFace((await roster(league, id).catch(() => ({ squad: [] as SquadPlayer[] }))).squad);
    const [h, a] = await Promise.all([one(home), one(away)]);
    const body: FacesResponse = { home: h, away: a };
    send(res, 200, body);
  },

  "GET /api/sports/prefs": (_req, res, _u, _lib, data) => send(res, 200, loadBoardPrefs(data)),

  "PUT /api/sports/prefs": async (req, res, _u, _lib, data) => {
    try {
      const ct = String(req.headers["content-type"] ?? "");
      if (!ct.toLowerCase().startsWith("application/json")) throw new Error("Send JSON");
      const chunks: Buffer[] = [];
      let n = 0;
      for await (const c of req) {
        n += (c as Buffer).length;
        if (n > 200_000) throw new Error("Too big");
        chunks.push(c as Buffer);
      }
      const next = cleanBoardPrefs(JSON.parse(Buffer.concat(chunks).toString("utf8") || "{}"), loadBoardPrefs(data));
      data.writeJson("sports.json", next);
      send(res, 200, next);
    } catch (e) {
      fail(res, 400, e);
    }
  },
};

/**
 * A club's face for a poster (ComingUpCollage.pick): a forward with a headshot ESPN lists, else a midfielder, else
 * anyone listed; null when none is (never a crest in a player's place).
 */
export function posterFace(squad: SquadPlayer[]): PosterFace | null {
  const listed = squad.filter((p) => p.listed && p.photo);
  const by = (k: string) => listed.find((p) => p.position.toUpperCase().startsWith(k));
  const p = by("F") ?? by("M") ?? listed[0];
  return p ? { name: p.name, number: p.number, position: p.position, photo: p.photo } : null;
}

export function loadBoardPrefs(data: DataDir): BoardPrefs {
  return cleanBoardPrefs(data.readJson<Partial<BoardPrefs>>("sports.json"));
}

/** GET /api/sports/channel/<key>: matched by prefix in server.ts's fallthrough (the key is in the path). */
export async function channelGame(key: string, res: ServerResponse, lib: Library, data: DataDir): Promise<void> {
  try {
    if (lib.loading) await lib.loading.catch(() => undefined);
    const i = lib.channels.findIndex((c) => c.key === key);
    if (i < 0) return fail(res, 404, "No such channel");
    const c = lib.channelInfo(lib.channels[i], i);
    const now = Date.now();
    const channels = channelsOf(lib);
    const { games, input } = await feed(data).input(channels, lib.nowNext(now), now);
    const found = gameOn(c, games, input);
    const body: ChannelGameResponse = {
      game: found.game ? { ...found.game, channels: channelsFor(found.game, { ...input, byKey: keyIndex(channels) }) } : null,
      why: found.why,
    };
    send(res, 200, body);
  } catch (e) {
    fail(res, 502, e);
  }
}
