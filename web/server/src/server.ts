/**
 * Homefield's local server: the built UI, the JSON API the screens use, the stream route and the upstream proxy.
 * Used by `npm run start` (main.ts) and, in-process, by the macOS app (mac/main.cjs).
 *
 * Routes (all GET unless said):
 *   /api/status                 Status: configured?, the source's kind and host, channel and guide counts
 *   POST /api/source            SourceInput: try it, keep it (config.json, mode 600) once its channels load
 *   DELETE /api/source          sign out (config and guide cache removed)
 *   POST /api/reload            read the channels and guide again
 *   /api/channels               ChannelsResponse
 *   /api/nownext                NowNextResponse
 *   POST /api/epg               EpgRequest → EpgResponse
 *   /api/prefs, PUT /api/prefs  Prefs (favourites, recent channels)
 *   /api/stream/<key>[?alt=1]   the channel's stream, through the proxy (the login stays here)
 *   /api/sports/…               Sports: today's games, a game, a club, the game on a channel, the scoreboard's settings
 *                               (sports/routes.ts)
 *   /proxy?url=…[&ch=<key>]     any http(s) address (logos, posters, sports pictures)
 *   /proxy?s=…[&ch=<key>]       an address the server sealed (a channel's HLS segments: the login stays here)
 *   /api/settings, PUT          Settings' values (shared/settings.ts), checked against their spec
 *   /api/about                  the version, the data folder (as ~/…) and its files' sizes
 *   /api/backup, POST           a backup file (no login in it) to save; one put back (backup.ts)
 *   POST /api/cache/guide       the guide's cache let go, the guide read again
 *   POST /api/everything/remove this computer's provider, guide, favourites and recents removed
 *   /api/sync, DELETE           the sync's state (never the TV's address or token); forget the TV
 *   POST /api/sync/pair|confirm pair with a TV's launcher (it shows a code), then its code (sync/sync.ts)
 *   POST /api/sync/now          one sync; PUT /api/sync/kinds {kind, on}; POST /api/sync/use {key} signs in with one
 *                               of the family's playlists (its login stays on the server)
 *   /api/live/…, /api/catchup/… Live TV's playlists, channel edits, PIN, profiles, reminders, recordings, catch-up and
 *                               programme pictures: live/routes.ts, asked first (it also checks /api/stream/<key>)
 *   /api/vod/*                  Movies and TV Shows (vod/routes.ts lists them)
 *
 * To add a route for a new feature, add a handler to `routes` below (see web/README.md, "Adding a feature").
 */

import http, { IncomingMessage, ServerResponse } from "node:http";
import path from "node:path";
import type { AddressInfo } from "node:net";
import type { ChannelsResponse, EpgRequest, NowNextResponse, Prefs, SourceInput } from "../../shared/types";
import { DataDir, defaultDataDir } from "./config";
import { Library } from "./library";
import { attachLive, live } from "./live/context";
import { lineup } from "./live/lineup";
import { handleLive } from "./live/routes";
import { proxyTo, unseal } from "./proxy";
import { redact } from "./redact";
import { serveStatic } from "./static";
import { handleVod } from "./vod/routes";
import { channelGame, sportsRoutes } from "./sports/routes";
import * as backup from "./backup";
import { Sync } from "./sync/sync";
import type { AboutInfo, SyncKind } from "../../shared/types";
import { clean as cleanSettings, SYNCED } from "../../shared/settings";
import fs from "node:fs";
import os from "node:os";

/** The sync with the family's TV (sync/sync.ts) of each running server. */
const syncs = new WeakMap<Library, Sync>();
function syncOf(lib: Library): Sync {
  const s = syncs.get(lib);
  if (!s) throw new Error("Sync isn't running");
  return s;
}

/** This build's version (package.json beside dist/), "" when it can't be read. */
let versionKept: string | null = null;
export function appVersion(): string {
  if (versionKept === null) {
    versionKept = "";
    // Built: dist/server/server/src; from the source (the tests): server/src.
    for (const up of ["../../../../package.json", "../../package.json"]) {
      try {
        const pkg = JSON.parse(fs.readFileSync(path.resolve(__dirname, up), "utf8"));
        if (pkg.name === "homefield-web") {
          versionKept = String(pkg.version ?? "");
          break;
        }
      } catch {
        // not there
      }
    }
  }
  return versionKept;
}

export interface ServerOptions {
  port?: number;
  host?: string;
  dataDir?: string;
  staticDir?: string;
  /** Extra host names the server answers to (besides localhost, 127.0.0.1, ::1 and the bound host). */
  allowedHosts?: string[];
  quiet?: boolean;
  /** Timed syncs with the paired TV (off in tests). */
  syncTimers?: boolean;
  /** Where programme pictures are looked up by title (live/pictures.ts; tests: a made-up one). */
  tvmaze?: string;
}

export interface Running {
  server: http.Server;
  library: Library;
  url: string;
  port: number;
  close(): Promise<void>;
}

type Handler = (req: IncomingMessage, res: ServerResponse, url: URL, lib: Library, data: DataDir) => Promise<void> | void;

function sendJson(res: ServerResponse, status: number, body: unknown): void {
  const s = JSON.stringify(body);
  res.writeHead(status, {
    "content-type": "application/json; charset=utf-8",
    "cache-control": "no-store",
    "x-content-type-options": "nosniff",
  });
  res.end(s);
}

function fail(res: ServerResponse, status: number, message: string): void {
  sendJson(res, status, { error: redact(message) });
}

async function readJson<T>(req: IncomingMessage, limit = 1_000_000): Promise<T> {
  const ct = String(req.headers["content-type"] ?? "");
  // JSON only: a plain form post from another site can't send it without a CORS preflight, which is never answered.
  if (!ct.toLowerCase().startsWith("application/json")) throw new Error("Send JSON");
  const chunks: Buffer[] = [];
  let n = 0;
  for await (const c of req) {
    n += (c as Buffer).length;
    if (n > limit) throw new Error("Too big");
    chunks.push(c as Buffer);
  }
  return JSON.parse(Buffer.concat(chunks).toString("utf8") || "null") as T;
}

const routes: Record<string, Handler> = {
  "GET /api/status": (_req, res, _u, lib) => sendJson(res, 200, lib.status()),

  "POST /api/source": async (req, res, _u, lib) => {
    try {
      const input = await readJson<SourceInput>(req);
      await lib.setSource(input);
      sendJson(res, 200, lib.status());
    } catch (e) {
      fail(res, 400, (e as Error).message);
    }
  },

  "DELETE /api/source": (_req, res, _u, lib) => {
    lib.signOut();
    sendJson(res, 200, lib.status());
  },

  "POST /api/reload": async (_req, res, _u, lib) => {
    try {
      await lib.reload();
      lib.loadGuide(true);
      sendJson(res, 200, lib.status());
    } catch (e) {
      fail(res, 502, (e as Error).message);
    }
  },

  "GET /api/channels": async (_req, res, _u, lib) => {
    if (lib.loading) await lib.loading.catch(() => undefined);
    // As the family edited them, a Kids profile's only, one row per channel (live/lineup.ts).
    const body: ChannelsResponse = lineup(lib, live(lib).state).response;
    sendJson(res, 200, body);
  },

  "GET /api/nownext": async (_req, res, u, lib) => {
    // A guide being read (just signed in): answered once it is, rather than empty (at most 20 s).
    if (lib.guideLoading) await Promise.race([lib.guideLoading, new Promise((r) => setTimeout(r, 20_000))]);
    const at = Number(u.searchParams.get("at")) || Date.now();
    const body: NowNextResponse = { at, items: lib.nowNext(at) };
    sendJson(res, 200, body);
  },

  "POST /api/epg": async (req, res, _u, lib) => {
    try {
      const r = await readJson<EpgRequest>(req);
      const keys = Array.isArray(r.keys) ? r.keys.map(String).slice(0, 2000) : [];
      sendJson(res, 200, { programmes: lib.epg(keys, Number(r.from) || 0, Number(r.to) || Date.now() + 86_400_000) });
    } catch (e) {
      fail(res, 400, (e as Error).message);
    }
  },

  "GET /api/prefs": (_req, res, _u, _lib, data) => sendJson(res, 200, data.loadPrefs()),

  "PUT /api/prefs": async (req, res, _u, _lib, data) => {
    try {
      const p = await readJson<Partial<Prefs>>(req);
      const now = data.loadPrefs();
      const next: Prefs = {
        favourites: Array.isArray(p.favourites) ? p.favourites.map(String).slice(0, 5000) : now.favourites,
        recent: Array.isArray(p.recent) ? p.recent.map(String).slice(0, 20) : now.recent,
        preferHls: typeof p.preferHls === "boolean" ? p.preferHls : now.preferHls,
      };
      data.savePrefs(next);
      if (p.favourites || p.recent) syncs.get(_lib)?.changed();
      sendJson(res, 200, next);
    } catch (e) {
      fail(res, 400, (e as Error).message);
    }
  },

  // ---- settings, about, backups, data and cache (Home and the shell) ----

  "GET /api/settings": (_req, res, _u, _lib, data) => sendJson(res, 200, data.loadSettings()),

  "PUT /api/settings": async (req, res, _u, lib, data) => {
    try {
      const now = data.loadSettings();
      const next = cleanSettings(await readJson<unknown>(req), now);
      data.saveSettings(next);
      if (SYNCED.some((m) => next[m.key] !== now[m.key])) syncs.get(lib)?.changed();
      sendJson(res, 200, next);
    } catch (e) {
      fail(res, 400, (e as Error).message);
    }
  },

  "GET /api/about": (_req, res, _u, _lib, data) => {
    const files: Record<string, number> = {};
    try {
      for (const f of fs.readdirSync(data.dir)) {
        const st = fs.statSync(path.join(data.dir, f));
        if (st.isFile()) files[f] = st.size;
      }
    } catch {
      // not made yet
    }
    const home = os.homedir();
    const shown = data.dir.startsWith(home) ? "~" + data.dir.slice(home.length) : data.dir;
    const body: AboutInfo = { version: appVersion(), dataDir: shown, files };
    sendJson(res, 200, body);
  },

  "GET /api/backup": (_req, res, _u, _lib, data) => {
    const b = backup.make(data, appVersion());
    const day = new Date(b.made).toISOString().slice(0, 10);
    res.writeHead(200, {
      "content-type": "application/json; charset=utf-8",
      "content-disposition": `attachment; filename="Homefield backup ${day}.json"`,
      "cache-control": "no-store",
      "x-content-type-options": "nosniff",
    });
    res.end(JSON.stringify(b, null, 1));
  },

  "POST /api/backup": async (req, res, _u, lib, data) => {
    try {
      const b = backup.read(await readJson<unknown>(req, backup.MAX_BYTES));
      const r = backup.restore(data, b);
      syncs.get(lib)?.changed();
      sendJson(res, 200, r);
    } catch (e) {
      fail(res, 400, (e as Error).message);
    }
  },

  "POST /api/cache/guide": (_req, res, _u, lib, data) => {
    // The guide's cache let go and the guide read again from the provider.
    data.remove("guide-cache.json");
    lib.guide = new Map();
    lib.guideCount = 0;
    lib.guideFetchedAt = 0;
    lib.loadGuide(true).catch(() => undefined);
    sendJson(res, 200, lib.status());
  },

  "POST /api/everything/remove": (_req, res, _u, lib, data) => {
    // This computer only: the provider and its login, the guide, favourites and recents; Playlists sync switched off.
    lib.signOut();
    // Every profile's favourites and recents.
    for (const f of data.prefsFiles()) data.savePrefsOf({ ...data.loadPrefsOf(f), favourites: [], recent: [] }, f);
    syncs.get(lib)?.removedEverything();
    sendJson(res, 200, lib.status());
  },

  // ---- sync with the family's TVs and phones (sync/sync.ts) ----

  "GET /api/sync": (_req, res, _u, lib) => sendJson(res, 200, syncOf(lib).status()),

  "POST /api/sync/pair": async (req, res, _u, lib) => {
    try {
      const b = await readJson<{ address?: string }>(req);
      sendJson(res, 200, await syncOf(lib).pair(String(b?.address ?? "")));
    } catch (e) {
      fail(res, 400, (e as Error).message);
    }
  },

  "POST /api/sync/confirm": async (req, res, _u, lib) => {
    try {
      const b = await readJson<{ code?: string }>(req);
      sendJson(res, 200, await syncOf(lib).confirm(String(b?.code ?? "")));
    } catch (e) {
      fail(res, 400, (e as Error).message);
    }
  },

  "POST /api/sync/now": async (_req, res, _u, lib) => {
    try {
      sendJson(res, 200, await syncOf(lib).run());
    } catch (e) {
      fail(res, 400, (e as Error).message);
    }
  },

  "DELETE /api/sync": (_req, res, _u, lib) => sendJson(res, 200, syncOf(lib).unpair()),

  "PUT /api/sync/kinds": async (req, res, _u, lib) => {
    try {
      const b = await readJson<{ kind?: SyncKind; on?: boolean }>(req);
      sendJson(res, 200, syncOf(lib).setKind(b.kind as SyncKind, b.on === true));
    } catch (e) {
      fail(res, 400, (e as Error).message);
    }
  },

  "POST /api/sync/use": async (req, res, _u, lib) => {
    // Sign in with one of the family's playlists: its login goes from the sync's copy to config.json, never the page.
    try {
      const b = await readJson<{ key?: string }>(req);
      await lib.setSource(syncOf(lib).playlistInput(String(b?.key ?? "")));
      sendJson(res, 200, lib.status());
    } catch (e) {
      fail(res, 400, (e as Error).message);
    }
  },

  // Sports: today's games, a game, a club, the scoreboard's settings (sports/routes.ts).
  ...sportsRoutes,
};

/** Requests from another web site (a page the family has open) or to another host name are refused. */
function allowed(req: IncomingMessage, hosts: Set<string>): boolean {
  const site = req.headers["sec-fetch-site"];
  if (site === "cross-site" || site === "same-site") return false;
  const host = String(req.headers.host ?? "")
    .replace(/:\d+$/, "")
    .replace(/^\[|\]$/g, "")
    .toLowerCase();
  return hosts.has(host);
}

export function startServer(o: ServerOptions = {}): Promise<Running> {
  const data = new DataDir(o.dataDir ?? defaultDataDir());
  // A data folder this version starts afresh is a first start, never an update: its notes are noted as seen, so What's
  // new waits for the next version (app/src/whatsnew.ts). An earlier version's folder has its login, prefs or settings.
  const fresh = !["config.json", "settings.json", "prefs.json"].some((f) => fs.existsSync(data.file(f)));
  data.ensure();
  if (fresh && appVersion()) data.saveSettings({ ...data.loadSettings(), "shell.seenVersion": appVersion() });
  const lib = new Library(data);
  const liveTv = attachLive(lib, { tvmaze: o.tvmaze });
  const sync = new Sync(data, lib, { timers: o.syncTimers ?? true });
  syncs.set(lib, sync);
  const staticDir = o.staticDir ?? path.resolve(__dirname, "../../../app");
  const host = o.host ?? "127.0.0.1";
  const hosts = new Set(["localhost", "127.0.0.1", "::1", host.toLowerCase(), ...(o.allowedHosts ?? []).map((h) => h.toLowerCase())]);

  const server = http.createServer(async (req, res) => {
    try {
      if (!allowed(req, hosts)) {
        res.writeHead(403, { "content-type": "text/plain" }).end("Not from here");
        return;
      }
      const url = new URL(req.url ?? "/", "http://local");
      const p = url.pathname;
      // Live TV's own routes, and its checks on a channel's stream (locked, a Kids profile's): live/routes.ts.
      if (await handleLive(req, res, url, lib)) return;
      const route = routes[`${req.method} ${p}`];
      if (route) return await route(req, res, url, lib, data);
      if (p.startsWith("/api/stream/") && (req.method === "GET" || req.method === "HEAD")) {
        if (lib.loading) await lib.loading.catch(() => undefined);
        const key = decodeURIComponent(p.slice("/api/stream/".length));
        const c = lib.byKey.get(key);
        if (!c) return fail(res, 404, "No such channel");
        const target = url.searchParams.get("alt") === "1" && c.altUrl ? c.altUrl : c.url;
        return await proxyTo(req, res, target, { userAgent: c.userAgent, referrer: c.referrer, channelKey: c.key });
      }
      if (p.startsWith("/api/sports/channel/") && req.method === "GET") {
        return await channelGame(decodeURIComponent(p.slice("/api/sports/channel/".length)), res, lib, data);
      }
      if (p === "/proxy") {
        const s = url.searchParams.get("s");
        const target = s ? unseal(s) ?? "" : url.searchParams.get("url") ?? "";
        const ch = url.searchParams.get("ch");
        const c = ch ? lib.byKey.get(ch) : undefined;
        // "vod": a film's HLS (vod/routes.ts), whose nested playlists are sealed as a channel's are.
        return await proxyTo(req, res, target, { userAgent: c?.userAgent, referrer: c?.referrer, channelKey: c?.key ?? (ch === "vod" ? ch : undefined) });
      }
      if (p.startsWith("/api/vod/") && (await handleVod(req, res, url, lib, data))) return;
      if (p.startsWith("/api/")) return fail(res, 404, "No such route");
      if (req.method === "GET" || req.method === "HEAD") return serveStatic(staticDir, req, res, p);
      res.writeHead(405).end();
    } catch (e) {
      if (!res.headersSent) fail(res, 500, (e as Error).message);
      else res.destroy();
    }
  });

  return new Promise((resolve, reject) => {
    server.once("error", reject);
    server.listen(o.port ?? 8686, host, () => {
      const port = (server.address() as AddressInfo).port;
      const shown = host.includes(":") ? `[${host}]` : host;
      const url = `http://${shown === "0.0.0.0" ? "127.0.0.1" : shown}:${port}/`;
      if (!o.quiet) console.log(`Homefield is at ${url}`);
      // The channels and guide load after the server is up: the UI shows them loading.
      lib.start().catch(() => undefined);
      sync.start();
      resolve({
        server,
        library: lib,
        url,
        port,
        close: async () => {
          lib.stop();
          sync.stop();
          // Recordings being made are finished (what was kept so far is the recording).
          await liveTv.stop().catch(() => undefined);
          await new Promise<void>((r) => {
            server.closeAllConnections?.();
            server.close(() => r());
          });
        },
      });
    });
  });
}
