/**
 * Live TV's routes (server.ts hands every request here first: handleLive answers it, or returns false):
 *
 *   /api/live/playlists                 GET the playlists; POST add one (PlaylistInput)
 *   /api/live/playlists/active          POST {id}: all together ("") or one
 *   /api/live/playlists/<id>            POST {name?, shown?}; DELETE
 *   /api/live/edits                     GET every channel and category as the editor shows them
 *   /api/live/edit                      POST an EditOp (hide, rename, logo, move, category, merge, quality, settings)
 *   /api/live/settings                  GET Live TV's settings; POST some of them
 *   /api/live/parental                  GET; POST a ParentalChange (the PIN, locks, hide mode, Settings locked)
 *   /api/live/pin, /api/live/lock       POST {pin}: everything locked open (4 h at most); POST: locked again
 *   /api/live/profiles                  GET; POST a profile (added or changed)
 *   /api/live/profiles/use              POST {id, pin?}     /api/live/profiles/ask POST {on}
 *   /api/live/profiles/<id>             DELETE
 *   /api/live/reminders                 GET; POST {key, start}
 *   /api/live/reminders/<id>            DELETE      /api/live/reminders/<id>/again  POST
 *   /api/live/recordings                GET; POST a RecordInput
 *   /api/live/recordings/<id>           DELETE      /api/live/recordings/<id>/stop  POST
 *   /api/live/recordings/<id>/index.m3u8, /file   the recording to play (HLS of byte ranges, and its file)
 *   /api/live/picture?key=&start=       a programme's picture; POST a PictureChoice
 *   /api/live/picture/candidates?key=&start=&q=   what Change picture offers
 *   /api/live/catchup                   POST {key, start, end?}: where to play it from the archive
 *   /api/live/shortepg/<key>            Xtream's own now and next for a channel
 *   /api/catchup/<key>?start=&end=      the archive's stream, through the proxy (the login stays here)
 *   /api/stream/<key>                   checked here first: a locked channel needs the PIN, a Kids profile its own
 */

import type { IncomingMessage, ServerResponse } from "node:http";
import type { Programme } from "../../../shared/types";
import type { CatchupAnswer, EditOp, LiveSettings, ParentalChange, PictureChoice, PlaylistInput, Profile, RecordInput } from "../../../shared/live";
import type { Library } from "../library";
import { loadChannels } from "../library";
import { proxyTo } from "../proxy";
import { streamKind } from "../sources/m3u";
import { channelKind, inArchive, requestEnd, url as archiveUrl } from "./catchup";
import { live } from "./context";
import { fail, readJson, sendJson } from "./http";
import { archiveDays, archiveSource, editable, lineup } from "./lineup";
import { shortEpg } from "./shortepg";
import { playlists } from "./sources";
import { cleanName, cleanSettings, kidsAllows } from "./state";

type Res = ServerResponse;

function num(v: unknown): number {
  const n = Number(v);
  return Number.isFinite(n) ? n : NaN;
}

/** A programme of a channel by its start (the channel's own guide, else a stand-in's). */
export function programmeAt(lib: Library, key: string, start: number): Programme | null {
  const own = lib.guide.get(key)?.find((p) => p.start === start);
  if (own) return own;
  const l = lineup(lib, live(lib).state);
  const row = l.rowOf.get(key) ?? key;
  for (const k of [row, ...(l.standIns.get(row) ?? [])]) {
    const p = lib.guide.get(k)?.find((x) => x.start === start);
    if (p) return p;
  }
  return null;
}

/** Why a channel may not play now (null: it may): a Kids profile's, or the PIN's. */
function refusal(lib: Library, key: string): { status: number; message: string } | null {
  const { state } = live(lib);
  const c = lib.byKey.get(key);
  if (!c) return null;
  const l = lineup(lib, state);
  const row = l.rowOf.get(key) ?? key;
  const rc = lib.byKey.get(row) ?? c;
  const profile = state.activeProfile();
  if (profile.kids && !kidsAllows(profile, row, rc.group) && !kidsAllows(profile, key, c.group)) {
    return { status: 403, message: "That channel isn't on this profile" };
  }
  if (!state.open()) {
    const keys = [row, key, ...(l.versions.get(row) ?? [])];
    if (keys.some((k) => state.isLocked(k, lib.byKey.get(k)?.group ?? rc.group))) return { status: 423, message: "Enter the PIN to watch this channel" };
  }
  return null;
}

/** The name and logo a channel is shown with (its listed row's), for reminders and recordings. */
function shownAs(lib: Library, key: string): { key: string; name: string; logo: string; stream: string } {
  const l = lineup(lib, live(lib).state);
  const row = l.rowOf.get(key) ?? key;
  const info = l.listed.get(row);
  const c = lib.byKey.get(row) ?? lib.byKey.get(key);
  return { key: row, name: info?.name ?? c?.name ?? "", logo: info?.logo ?? c?.logo ?? "", stream: info?.stream ?? (lib.byKey.has(key) ? key : row) };
}

async function reloadAll(lib: Library): Promise<void> {
  await lib.reload();
  lib.loadGuide(true);
}

export async function handleLive(req: IncomingMessage, res: Res, url: URL, lib: Library): Promise<boolean> {
  const p = url.pathname;
  const m = req.method ?? "GET";

  if (p.startsWith("/api/stream/") && (m === "GET" || m === "HEAD")) {
    if (lib.loading) await lib.loading.catch(() => undefined);
    const no = refusal(lib, decodeURIComponent(p.slice("/api/stream/".length)));
    if (no) {
      fail(res, no.status, no.message);
      return true;
    }
    return false;
  }
  if (p.startsWith("/api/catchup/") && (m === "GET" || m === "HEAD")) {
    await catchupStream(req, res, url, lib, decodeURIComponent(p.slice("/api/catchup/".length)));
    return true;
  }
  if (!p.startsWith("/api/live/")) return false;
  const ctx = live(lib);
  const { state } = ctx;
  const rest = p.slice("/api/live/".length).split("/").map(decodeURIComponent);
  try {
    switch (rest[0]) {
      case "playlists":
        return await playlistsRoute(req, res, rest, lib);
      case "edits":
        if (m !== "GET") break;
        if (lib.loading) await lib.loading.catch(() => undefined);
        sendJson(res, 200, editable(lib, state));
        return true;
      case "edit":
        if (m !== "POST") break;
        edit(lib, await readJson<EditOp>(req));
        sendJson(res, 200, editable(lib, state));
        return true;
      case "settings":
        if (m === "GET") sendJson(res, 200, state.settings);
        else if (m === "POST") {
          edit(lib, { op: "settings", settings: await readJson<Partial<LiveSettings>>(req) });
          sendJson(res, 200, state.settings);
        } else break;
        return true;
      case "parental":
        if (m === "GET") sendJson(res, 200, state.parentalState());
        else if (m === "POST") {
          state.changeParental(await readJson<ParentalChange>(req));
          sendJson(res, 200, state.parentalState());
        } else break;
        return true;
      case "pin":
        if (m !== "POST") break;
        if (!state.hasPin()) return fail(res, 400, "No PIN is set"), true;
        state.enterPin(String((await readJson<{ pin: string }>(req)).pin ?? ""));
        sendJson(res, 200, state.parentalState());
        return true;
      case "lock":
        if (m !== "POST") break;
        state.lock();
        sendJson(res, 200, state.parentalState());
        return true;
      case "profiles":
        return await profilesRoute(req, res, rest, lib);
      case "reminders":
        return await remindersRoute(req, res, rest, lib);
      case "recordings":
        return await recordingsRoute(req, res, rest, lib);
      case "picture":
        return await pictureRoute(req, res, url, rest, lib);
      case "catchup": {
        if (m !== "POST") break;
        const b = await readJson<{ key: string; start: number; end?: number }>(req);
        sendJson(res, 200, catchupAnswer(lib, String(b.key ?? ""), num(b.start), num(b.end)));
        return true;
      }
      case "shortepg": {
        const c = lib.byKey.get(rest[1] ?? "");
        if (!c) return fail(res, 404, "No such channel"), true;
        sendJson(res, 200, { programmes: await shortEpg(c, lib.now()) });
        return true;
      }
    }
    fail(res, 404, "No such route");
  } catch (e) {
    fail(res, 400, (e as Error).message);
  }
  return true;
}

// ---- playlists -----------------------------------------------------------------------------------------------------

async function playlistsRoute(req: IncomingMessage, res: Res, rest: string[], lib: Library): Promise<boolean> {
  const pl = playlists(lib.data);
  const m = req.method;
  if (!lib.source) return fail(res, 400, "Sign in first"), true;
  const id = rest[1];
  if (!id) {
    if (m === "POST") {
      await pl.add(await readJson<PlaylistInput>(req), loadChannels);
      await reloadAll(lib).catch(() => undefined);
    } else if (m !== "GET") return fail(res, 405, "Not here"), true;
    sendJson(res, 200, pl.info(lib.source));
    return true;
  }
  if (id === "active" && m === "POST") {
    pl.setActive(String((await readJson<{ id: string }>(req)).id ?? ""));
    await reloadAll(lib).catch(() => undefined);
  } else if (m === "DELETE") {
    pl.remove(id);
    await reloadAll(lib).catch(() => undefined);
  } else if (m === "POST") {
    const b = await readJson<{ name?: string; shown?: boolean }>(req);
    if (typeof b.name === "string") pl.rename(id, b.name);
    if (typeof b.shown === "boolean") {
      pl.setShown(lib.source, id, b.shown);
      await reloadAll(lib).catch(() => undefined);
    }
  } else return fail(res, 405, "Not here"), true;
  sendJson(res, 200, pl.info(lib.source));
  return true;
}

// ---- the family's edits ----------------------------------------------------------------------------------------------

function edit(lib: Library, op: EditOp): void {
  const { state } = live(lib);
  const e = state.edits;
  const l = lineup(lib, state);
  /** An edit made on a channel goes on every one of its versions (one row per channel). */
  const keysOf = (k: string) => l.versions.get(k) ?? [k];
  switch (op.op) {
    case "channel": {
      if (!lib.byKey.has(op.key)) throw new Error("No such channel");
      for (const k of keysOf(op.key)) {
        const r = { ...(e.records[k] ?? {}) };
        if (typeof op.hidden === "boolean") r.hidden = op.hidden || undefined;
        if (typeof op.name === "string") r.name = cleanName(op.name) || undefined;
        if (typeof op.logo === "string") {
          const v = op.logo.trim();
          if (v && v !== "-" && !/^https?:\/\//i.test(v)) throw new Error("A logo's address starts with http:// or https://");
          r.logo = v || undefined;
        }
        if (r.hidden || r.name || r.logo) e.records[k] = r;
        else delete e.records[k];
      }
      break;
    }
    case "move": {
      // The channel's category's order as listed now, the channel moved one place, kept as that category's own order.
      const c = lib.byKey.get(op.key);
      if (!c) throw new Error("No such channel");
      const row = l.rowOf.get(op.key) ?? op.key;
      const shownGroup = l.listed.get(row)?.group;
      const keys = l.response.channels.filter((x) => x.group === shownGroup).map((x) => x.key);
      const i = keys.indexOf(row);
      const j = i + (op.dir < 0 ? -1 : 1);
      if (i < 0 || j < 0 || j >= keys.length) return;
      [keys[i], keys[j]] = [keys[j], keys[i]];
      e.orders[c.group] = keys;
      break;
    }
    case "group": {
      const g = String(op.name ?? "");
      if (typeof op.hidden === "boolean") e.groups.hidden = op.hidden ? [...new Set([...e.groups.hidden, g])] : e.groups.hidden.filter((x) => x !== g);
      if (typeof op.shown === "string") {
        const n = cleanName(op.shown);
        if (n && n !== g) e.groups.names[g] = n;
        else delete e.groups.names[g];
      }
      if (op.resetOrder) delete e.orders[g];
      if (op.dir) {
        const order = editable(lib, state).groups.map((x) => x.name);
        const i = order.indexOf(g);
        const j = i + (op.dir < 0 ? -1 : 1);
        if (i >= 0 && j >= 0 && j < order.length) {
          [order[i], order[j]] = [order[j], order[i]];
          e.groups.order = order;
        }
      }
      break;
    }
    case "merge": {
      if (!lib.byKey.has(op.key)) throw new Error("No such channel");
      if (!op.into) {
        delete e.merges[op.key];
        break;
      }
      const into = l.rowOf.get(op.into) ?? op.into;
      if (!lib.byKey.has(into)) throw new Error("No such channel");
      if (into === op.key || keysOf(op.key).includes(into) || e.merges[into]) throw new Error("That channel can't take a merge");
      // Channels merged into this one are handed on to the one it joins.
      for (const [k, v] of Object.entries(e.merges)) if (v === op.key) e.merges[k] = into;
      e.merges[op.key] = into;
      break;
    }
    case "quality": {
      const versions = l.versions.get(op.row);
      if (!versions?.includes(op.key)) throw new Error("That isn't one of the channel's versions");
      // Kept by the channel's best version (its row can change as versions are hidden).
      e.quality[versions[0]] = op.key;
      break;
    }
    case "settings":
      e.settings = cleanSettings(op.settings, e.settings);
      break;
    default:
      throw new Error("Not a change Homefield knows");
  }
  state.saveEdits();
}

// ---- profiles ------------------------------------------------------------------------------------------------------

async function profilesRoute(req: IncomingMessage, res: Res, rest: string[], lib: Library): Promise<boolean> {
  const { state } = live(lib);
  const m = req.method;
  const sub = rest[1];
  if (!sub && m === "POST") {
    const b = await readJson<Partial<Profile> & { pin?: string }>(req);
    state.saveProfile(b, b.pin);
  } else if (sub === "use" && m === "POST") {
    const b = await readJson<{ id: number; pin?: string }>(req);
    state.useProfile(Number(b.id), b.pin);
  } else if (sub === "ask" && m === "POST") {
    state.setAsk(!!(await readJson<{ on: boolean }>(req)).on);
  } else if (sub && m === "DELETE") {
    state.deleteProfile(Number(sub));
  } else if (sub || m !== "GET") return fail(res, 405, "Not here"), true;
  sendJson(res, 200, state.profilesState());
  return true;
}

// ---- reminders -----------------------------------------------------------------------------------------------------

async function remindersRoute(req: IncomingMessage, res: Res, rest: string[], lib: Library): Promise<boolean> {
  const { reminders } = live(lib);
  const m = req.method;
  const id = rest[1];
  if (!id && m === "POST") {
    const b = await readJson<{ key: string; start: number }>(req);
    const key = String(b.key ?? "");
    const start = num(b.start);
    const prog = programmeAt(lib, key, start);
    if (!prog) throw new Error("That programme isn't in the guide");
    const ch = shownAs(lib, key);
    reminders.add({ key: ch.key, channel: ch.name, logo: ch.logo, title: prog.title || ch.name, start: prog.start, end: prog.stop });
  } else if (id && rest[2] === "again" && m === "POST") {
    if (!reminders.again(id)) return fail(res, 404, "No such reminder"), true;
  } else if (id && m === "DELETE") {
    reminders.remove(id);
  } else if (id || m !== "GET") return fail(res, 405, "Not here"), true;
  sendJson(res, 200, reminders.all());
  return true;
}

// ---- recordings ----------------------------------------------------------------------------------------------------

async function recordingsRoute(req: IncomingMessage, res: Res, rest: string[], lib: Library): Promise<boolean> {
  const { recorder, state } = live(lib);
  const m = req.method;
  const id = rest[1];
  if (!id) {
    if (m === "POST") {
      const b = await readJson<RecordInput>(req);
      const key = String(b.key ?? "");
      if (!lib.byKey.has(key)) throw new Error("No such channel");
      const no = refusal(lib, key);
      if (no) throw new Error(no.message);
      const start = num(b.start);
      const prog = programmeAt(lib, key, start);
      const ch = shownAs(lib, key);
      recorder.add({
        key: ch.key,
        stream: ch.stream,
        channel: ch.name,
        logo: ch.logo,
        title: prog?.title || String(b.title ?? "") || ch.name,
        desc: prog?.desc || String(b.desc ?? ""),
        start: prog?.start ?? start,
        end: prog?.stop ?? num(b.end),
        before: state.settings.recordBefore,
        after: state.settings.recordAfter,
      });
    } else if (m !== "GET") return fail(res, 405, "Not here"), true;
    sendJson(res, 200, recorder.all());
    return true;
  }
  if (!recorder.get(id)) return fail(res, 404, "No such recording"), true;
  if (rest[2] === "index.m3u8" && (m === "GET" || m === "HEAD")) {
    const body = recorder.playlist(id);
    if (!body) return fail(res, 404, "Nothing recorded yet"), true;
    res.writeHead(200, { "content-type": "application/vnd.apple.mpegurl", "cache-control": "no-store", "x-content-type-options": "nosniff" });
    res.end(m === "HEAD" ? undefined : body);
    return true;
  }
  if (rest[2] === "file" && (m === "GET" || m === "HEAD")) {
    recorder.serveFile(id, req, res);
    return true;
  }
  if (rest[2] === "stop" && m === "POST") await recorder.stop(id);
  else if (!rest[2] && m === "DELETE") await recorder.remove(id);
  else return fail(res, 405, "Not here"), true;
  sendJson(res, 200, recorder.all());
  return true;
}

// ---- programme pictures ----------------------------------------------------------------------------------------------

async function pictureRoute(req: IncomingMessage, res: Res, url: URL, rest: string[], lib: Library): Promise<boolean> {
  const { pictures, state } = live(lib);
  const lookup = state.settings.pictureLookup;
  if (req.method === "POST" && !rest[1]) {
    const b = await readJson<PictureChoice>(req);
    const prog = programmeAt(lib, String(b.key ?? ""), num(b.start));
    if (!prog) throw new Error("That programme isn't in the guide");
    if (!["airing", "show", "reset"].includes(b.scope)) throw new Error("Choose this airing or every time");
    pictures.choose(String(b.key), prog, b.scope, b.url);
    sendJson(res, 200, await pictures.answer(String(b.key), prog, false));
    return true;
  }
  if (req.method !== "GET") return fail(res, 405, "Not here"), true;
  const key = url.searchParams.get("key") ?? "";
  const prog = programmeAt(lib, key, num(url.searchParams.get("start")));
  if (rest[1] === "candidates") {
    if (!prog) return sendJson(res, 200, []), true;
    sendJson(res, 200, await pictures.candidates(key, prog, url.searchParams.get("q") ?? "", lookup));
    return true;
  }
  if (rest[1]) return fail(res, 404, "No such route"), true;
  sendJson(res, 200, prog ? await pictures.answer(key, prog, lookup) : { url: "", source: "" });
  return true;
}

// ---- catch-up ------------------------------------------------------------------------------------------------------

/** Where the UI plays a channel's programme from its archive (start: the programme's start, or a moment in it). */
export function catchupAnswer(lib: Library, key: string, start: number, end: number): CatchupAnswer {
  const { state } = live(lib);
  const no = refusal(lib, key);
  if (no) throw new Error(no.message);
  const src = archiveSource(lib, state, key);
  if (!src) throw new Error("This channel keeps no catch-up");
  const now = lib.now();
  const k = channelKind(src.catchup, src.catchupSource, src.url);
  // An Xtream archive starts to the minute.
  const at = k === "xc" ? Math.floor(start / 60_000) * 60_000 : Math.floor(start / 1000) * 1000;
  if (!Number.isFinite(at) || !inArchive(archiveDays(src), at, now)) throw new Error("The archive doesn't keep that programme");
  let prog: Programme | null = null;
  for (const p of lib.guide.get(key) ?? lib.guide.get(src.key) ?? []) if (p.start <= start && p.stop > start) prog = p;
  const until = Number.isFinite(end) && end > at ? Math.min(end, at + 4 * 3600_000) : requestEnd(at, prog?.stop ?? at + 30 * 60_000);
  const target = archiveUrl(k, src.catchupSource, src.url, src.zone ?? "", at, until, now);
  if (!target) throw new Error("This channel keeps no catch-up");
  return {
    url: `/api/catchup/${encodeURIComponent(key)}?start=${at}&end=${until}`,
    kind: streamKind(target),
    start: at,
    end: until,
  };
}

async function catchupStream(req: IncomingMessage, res: Res, url: URL, lib: Library, key: string): Promise<void> {
  if (lib.loading) await lib.loading.catch(() => undefined);
  const { state } = live(lib);
  try {
    const no = refusal(lib, key);
    if (no) return fail(res, no.status, no.message);
    const src = archiveSource(lib, state, key);
    const start = num(url.searchParams.get("start"));
    const end = num(url.searchParams.get("end"));
    if (!src || !Number.isFinite(start) || !Number.isFinite(end) || end <= start) return fail(res, 404, "No such programme in the archive");
    if (!inArchive(archiveDays(src), start, lib.now())) return fail(res, 410, "The archive doesn't keep that programme");
    const k = channelKind(src.catchup, src.catchupSource, src.url);
    const target = archiveUrl(k, src.catchupSource, src.url, src.zone ?? "", start, Math.min(end, start + 4 * 3600_000), lib.now());
    if (!target) return fail(res, 404, "This channel keeps no catch-up");
    await proxyTo(req, res, target, { userAgent: src.userAgent, referrer: src.referrer, channelKey: src.key });
  } catch (e) {
    if (!res.headersSent) fail(res, 500, (e as Error).message);
    else res.destroy();
  }
}
