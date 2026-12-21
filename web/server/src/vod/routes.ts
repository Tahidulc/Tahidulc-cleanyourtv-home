/**
 * /api/vod/*: Movies and TV Shows for the UI (server.ts hands every /api/vod/ request here).
 *
 *   GET  /api/vod/browse?series=0|1          VodBrowse: the catalogue's state and its lists (All, Recently added, …)
 *   POST /api/vod/reload                     read the catalogue again
 *   GET  /api/vod/list?series&list&sort&from&n   VodList: a page of one list
 *   GET  /api/vod/rows?series                {rows: VodRow[]}: Continue Watching, My List, Top 10, Trending
 *   GET  /api/vod/search?q                   {items: VodCard[]}
 *   GET  /api/vod/title?key                  VodTitle: the provider's page, My List, where it was left
 *   GET  /api/vod/extras?key                 VodExtras | null: TMDB's logo, cast, trailer, more like this
 *   GET  /api/vod/art?key                    {poster, backdrop} | null: TMDB's pictures for a card without
 *   GET  /api/vod/sources?key&ep             newline-delimited VodSourcesChunk: the playlist's, then TorBox's
 *   GET  /api/vod/play?key&ep&copy           VodPlay
 *   GET  /api/vod/stream?key&ep&copy         the film or episode, through the proxy (the login and keys stay here)
 *   POST /api/vod/resume, DELETE ?key        where it was left; Remove from Continue watching
 *   GET, PUT /api/vod/mylist                 My List ({key, on})
 *   GET, PUT /api/vod/keys                   which keys are set (never their values) / set them
 *   POST /api/vod/keys/check                 {service}: try a key
 *   GET  /api/vod/subs?key&ep&copy           {items: VodSubtitle[]}: OpenSubtitles' for it
 *   GET  /api/vod/subs/file?id               the subtitle file as WebVTT
 */

import type { IncomingMessage, ServerResponse } from "node:http";
import type {
  VodBrowse,
  VodCategory,
  VodKeysInput,
  VodList,
  VodResumeInput,
  VodSourcesChunk,
} from "../../../shared/vod";
import type { DataDir } from "../config";
import type { Library } from "../library";
import { live } from "../live/context";
import { proxyTo } from "../proxy";
import { redact } from "../redact";
import { card, sorted, Title } from "./catalog";
import { vodOf, Vod } from "./vod";

function send(res: ServerResponse, status: number, body: unknown): void {
  res.writeHead(status, { "content-type": "application/json; charset=utf-8", "cache-control": "no-store", "x-content-type-options": "nosniff" });
  res.end(JSON.stringify(body));
}

function fail(res: ServerResponse, status: number, message: string): void {
  send(res, status, { error: redact(message) });
}

async function body<T>(req: IncomingMessage, limit = 100_000): Promise<T> {
  if (!String(req.headers["content-type"] ?? "").toLowerCase().startsWith("application/json")) throw new Error("Send JSON");
  const chunks: Buffer[] = [];
  let n = 0;
  for await (const c of req) {
    n += (c as Buffer).length;
    if (n > limit) throw new Error("Too big");
    chunks.push(c as Buffer);
  }
  return JSON.parse(Buffer.concat(chunks).toString("utf8") || "null") as T;
}

const wait = (ms: number) =>
  new Promise<null>((r) => {
    const t: { unref?: () => void } = setTimeout(() => r(null), ms) as never;
    t.unref?.();
  });

const RECENT = 200;

/** One of the page's lists: "all", "recent", "torbox", or a provider's category id. */
function list(v: Vod, series: boolean, id: string): { name: string; titles: Title[] } | null {
  const c = v.catalog;
  if (!c) return null;
  const all = series ? c.series : c.films;
  if (id === "all") return { name: series ? "All TV shows" : "All movies", titles: all };
  if (id === "recent") {
    const dated = all.filter((t) => t.added > 0);
    const titles = dated.length ? [...dated].sort((a, b) => b.added - a.added).slice(0, RECENT) : all.slice(-100).reverse();
    return { name: "Recently added", titles };
  }
  if (id === "torbox") return { name: "Your TorBox", titles: v.ownTitles(series) };
  const cat = (series ? c.seriesCats : c.filmCats).find((x) => x.id === id);
  return cat ? { name: cat.name, titles: cat.titles } : null;
}

function browse(v: Vod, series: boolean): VodBrowse {
  const c = v.catalog;
  const cats: VodCategory[] = [];
  if (c) {
    const all = series ? c.series : c.films;
    cats.push({ id: "all", name: series ? "All TV shows" : "All movies", count: all.length });
    if (all.length) cats.push({ id: "recent", name: "Recently added", count: Math.min(RECENT, all.length) });
    const own = v.ownTitles(series);
    if (own.length) cats.push({ id: "torbox", name: "Your TorBox", count: own.length });
    for (const k of series ? c.seriesCats : c.filmCats) cats.push({ id: k.id, name: k.name, count: k.titles.length });
  }
  return {
    series,
    ready: !!c,
    loading: v.loadingNow(),
    error: v.error,
    total: c ? (series ? c.series.length : c.films.length) : 0,
    categories: cats,
    tmdb: v.tmdb.ready(),
    torbox: v.torbox.ready(),
  };
}

/** The title a request names (the catalogue read first), or null with a 404 sent. */
async function titleFor(v: Vod, u: URL, res: ServerResponse): Promise<Title | null> {
  await v.ensure().catch(() => null);
  const key = u.searchParams.get("key") ?? "";
  const t = v.title(key);
  if (!t) {
    fail(res, 404, "That title isn't in your playlist any more");
    return null;
  }
  return t;
}

/** Answers an /api/vod/ request; false when it isn't one of these routes. */
export async function handleVod(req: IncomingMessage, res: ServerResponse, u: URL, lib: Library, data: DataDir): Promise<boolean> {
  // A Kids profile has its own channels and nothing else (Live TV's profiles): no films or series, whatever the page asks.
  if (live(lib).state.activeProfile()?.kids) {
    fail(res, 403, "Films and TV shows aren't on this profile");
    return true;
  }
  const v = vodOf(lib, data);
  const route = `${req.method} ${u.pathname}`;
  const series = u.searchParams.get("series") === "1";
  try {
    switch (route) {
      case "GET /api/vod/browse": {
        if (lib.loading) await lib.loading.catch(() => undefined);
        // The first read of a big catalogue can take a while: the page shows it loading and asks again.
        await Promise.race([v.ensure().catch(() => null), wait(20_000)]);
        // Your TorBox's list is the account's library less the playlist's titles: read with the catalogue, a few seconds at most.
        if (v.torbox.ready() && !v.torbox.held(true)) await Promise.race([v.torbox.library().catch(() => null), wait(4000)]);
        send(res, 200, browse(v, series));
        return true;
      }
      case "POST /api/vod/reload": {
        await v.ensure().catch(() => null);
        await v.reload().catch(() => null);
        send(res, 200, browse(v, series));
        return true;
      }
      case "GET /api/vod/list": {
        await v.ensure().catch(() => null);
        const l = list(v, series, u.searchParams.get("list") ?? "all");
        if (!l) return fail(res, 404, "No such list"), true;
        const from = Math.max(0, Number(u.searchParams.get("from")) || 0);
        const n = Math.min(200, Math.max(1, Number(u.searchParams.get("n")) || 60));
        const s = u.searchParams.get("sort") ?? "playlist";
        const titles = s === "playlist" ? l.titles : sorted(l.titles, s);
        const out: VodList = { id: u.searchParams.get("list") ?? "all", name: l.name, total: titles.length, from, items: titles.slice(from, from + n).map(card) };
        send(res, 200, out);
        return true;
      }
      case "GET /api/vod/rows": {
        send(res, 200, { rows: await v.rows(series) });
        return true;
      }
      case "GET /api/vod/search": {
        const c = await v.ensure().catch(() => null);
        const q = (u.searchParams.get("q") ?? "").slice(0, 100);
        const own = [...v.ownTitles(false), ...v.ownTitles(true)].filter((t) => t.name.toLowerCase().includes(q.toLowerCase()));
        send(res, 200, { items: c ? [...c.search(q, 60), ...own].slice(0, 60).map(card) : [] });
        return true;
      }
      case "GET /api/vod/title": {
        const t = await titleFor(v, u, res);
        if (t) send(res, 200, await v.titlePage(t));
        return true;
      }
      case "GET /api/vod/extras": {
        const t = await titleFor(v, u, res);
        if (t) send(res, 200, await v.extras(t).catch(() => null));
        return true;
      }
      case "GET /api/vod/art": {
        const t = await titleFor(v, u, res);
        if (t) send(res, 200, await v.art(t).catch(() => null));
        return true;
      }
      case "GET /api/vod/sources": {
        const t = await titleFor(v, u, res);
        if (!t) return true;
        const ep = u.searchParams.get("ep") ?? "";
        res.writeHead(200, { "content-type": "application/x-ndjson; charset=utf-8", "cache-control": "no-store", "x-content-type-options": "nosniff" });
        const write = (c: VodSourcesChunk) => {
          if (!res.destroyed) res.write(JSON.stringify(c) + "\n");
        };
        // Each kind as it answers: the playlist's at once, TorBox's when its library has been read.
        const jobs = [
          v.playlistSources(t, ep).then(
            (sources) => write({ from: "playlist", sources }),
            (e: Error) => write({ from: "playlist", sources: [], error: redact(e.message) }),
          ),
        ];
        if (v.torbox.ready())
          jobs.push(
            v.torboxSources(t, ep).then(
              (sources) => write({ from: "torbox", sources }),
              (e: Error) => write({ from: "torbox", sources: [], error: redact(e.message) }),
            ),
          );
        await Promise.all(jobs);
        write({ from: "end", sources: [] });
        res.end();
        return true;
      }
      case "GET /api/vod/play": {
        const t = await titleFor(v, u, res);
        if (t) send(res, 200, await v.play(t, u.searchParams.get("ep") ?? "", u.searchParams.get("copy") ?? ""));
        return true;
      }
      case "GET /api/vod/stream":
      case "HEAD /api/vod/stream": {
        const t = await titleFor(v, u, res);
        if (!t) return true;
        const target = await v.target(t, u.searchParams.get("ep") ?? "", u.searchParams.get("copy") ?? "");
        // channelKey: an HLS film's segments are sealed too (their paths may hold the login).
        await proxyTo(req, res, target.url, { userAgent: target.ua, referrer: target.ref, channelKey: "vod", headerTimeoutMs: 30_000 });
        return true;
      }
      case "POST /api/vod/resume": {
        const r = await body<VodResumeInput>(req);
        await v.ensure().catch(() => null);
        const t = v.title(String(r?.key ?? ""));
        if (!t) return fail(res, 404, "No such title"), true;
        await v.saveResume(t, String(r.episode ?? ""), Number(r.position) || 0, Number(r.duration) || 0, String(r.copy ?? ""));
        send(res, 200, { ok: true });
        return true;
      }
      case "DELETE /api/vod/resume": {
        v.state.forget(u.searchParams.get("key") ?? "");
        send(res, 200, { ok: true });
        return true;
      }
      case "GET /api/vod/mylist": {
        await v.ensure().catch(() => null);
        send(res, 200, { items: v.listCards(null), continue: v.continueCards(null) });
        return true;
      }
      case "PUT /api/vod/mylist": {
        const r = await body<{ key: string; on: boolean }>(req);
        const key = String(r?.key ?? "");
        if (!key) return fail(res, 400, "Which title?"), true;
        v.state.setInList(key, !!r.on);
        send(res, 200, { inList: v.state.inList(key) });
        return true;
      }
      case "GET /api/vod/keys": {
        send(res, 200, v.state.status());
        return true;
      }
      case "PUT /api/vod/keys": {
        const r = await body<VodKeysInput>(req);
        const changed = v.state.setKeys(r ?? {});
        if (changed.tmdb) v.tmdb.forget();
        if (changed.torbox) v.torbox.forget();
        if (changed.opensubtitles) v.subs.forget();
        send(res, 200, v.state.status());
        return true;
      }
      case "POST /api/vod/keys/check": {
        const r = await body<{ service: string }>(req);
        try {
          let message = "Connected";
          if (r?.service === "tmdb") {
            if (!v.tmdb.ready()) throw new Error("Add the TMDB key first");
            await v.tmdb.check();
          } else if (r?.service === "torbox") {
            if (!v.torbox.ready()) throw new Error("Add the TorBox key first");
            const nReady = await v.torbox.check();
            message = `Connected · ${nReady} ${nReady === 1 ? "film or episode" : "films and episodes"} ready`;
          } else if (r?.service === "opensubtitles") await v.subs.check();
          else throw new Error("Which service?");
          send(res, 200, { ok: true, message });
        } catch (e) {
          send(res, 200, { ok: false, message: redact((e as Error).message) });
        }
        return true;
      }
      case "GET /api/vod/subs": {
        const t = await titleFor(v, u, res);
        if (!t) return true;
        try {
          const ep = u.searchParams.get("ep") ?? "";
          const d = await v.details(t).catch(() => null);
          const e = d?.episodes.find((x) => x.id === ep);
          let imdb = d?.imdb ?? "";
          let tmdb = d?.tmdb ?? 0;
          if (!imdb && v.tmdb.ready()) {
            const x = await v.extras(t).catch(() => null);
            imdb = x?.imdb ?? "";
            tmdb = tmdb || x?.tmdb || 0;
          }
          const copy = u.searchParams.get("copy") ?? "";
          const src = copy ? (await v.sources(t, ep).catch(() => [])).find((s) => s.id === copy) : undefined;
          const items = await v.subs.search(
            { imdb, tmdb, episode: t.series, season: e?.season ?? 0, number: e?.number ?? 0, name: t.name, year: Number(t.year) || 0 },
            v.state.get().subLanguages,
            src?.picture ?? "",
          );
          send(res, 200, { items });
        } catch (err) {
          send(res, 200, { items: [], error: redact((err as Error).message) });
        }
        return true;
      }
      case "GET /api/vod/subs/file": {
        const vtt = await v.subs.download(u.searchParams.get("id") ?? "");
        res.writeHead(200, { "content-type": "text/vtt; charset=utf-8", "cache-control": "private, max-age=86400", "x-content-type-options": "nosniff" });
        res.end(vtt);
        return true;
      }
    }
  } catch (e) {
    if (!res.headersSent) fail(res, 502, (e as Error).message);
    else res.destroy();
    return true;
  }
  return false;
}
