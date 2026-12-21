/**
 * Recordings, made by the server: a programme's channel recorded from its live stream into the data folder
 * (recordings/<id>.ts, mode 600, with its index <id>.json), from a couple of minutes before it starts to a few after
 * it ends (Settings: Recording margins), and played back as an HLS playlist of byte ranges of that one file
 * (tsindex.ts), so a recording can be watched and moved in while it is still being made.
 *
 * Set ahead (Scheduled), it starts by itself while Homefield is running (in the Mac app, while the app is open); one
 * whose time passed while it wasn't is marked as missed. A dropped stream is connected again until the end (marked as a
 * discontinuity). An HLS channel is recorded segment by segment (MPEG-TS segments; fMP4 or encrypted ones can't be).
 * The TV app records from the provider's archive instead (one stream per account); here a recording takes a second
 * connection while another channel is watched, which some providers refuse.
 *
 * The list is recordings.json (mode 600). Stream addresses and logins never go into it, nor into any message.
 */

import fs from "node:fs";
import path from "node:path";
import crypto from "node:crypto";
import type { IncomingMessage, ServerResponse } from "node:http";
import type { DataDir } from "../config";
import type { Recording, RecordingState } from "../../../shared/live";
import { redact } from "../redact";
import type { Channel } from "../sources/m3u";
import { streamKind } from "../sources/m3u";
import { AGENT } from "../upstream";
import { Cut, playlist, TsIndexer } from "./tsindex";

/** What is kept of a recording beyond what the UI sees. */
export interface RecordingRec extends Recording {
  /** The channel key whose stream is recorded (its preferred version). */
  stream: string;
  /** When recording runs (programme's start less the margin, or when it was asked for if later; end plus the margin). */
  from: number;
  to: number;
}

interface Capture {
  rec: RecordingRec;
  ix: TsIndexer;
  fh: fs.promises.FileHandle;
  writing: Promise<unknown>;
  stop: AbortController;
  savedAt: number;
}

export const MAX = 300;
/** A stream that sends nothing for this long is connected again. */
const STALL_MS = 20_000;
const TICK_MS = 5_000;

export class Recorder {
  private list: RecordingRec[];
  private active = new Map<string, Capture>();
  /** Recordings whose file is being opened (their state is "recording" already). */
  private starting = new Map<string, Promise<void>>();
  private timer: NodeJS.Timeout | null = null;
  readonly dir: string;

  constructor(
    readonly data: DataDir,
    /** The channel to record by its key (null when the playlists no longer have it). */
    private readonly channel: (key: string) => Channel | null,
    private readonly now: () => number = Date.now,
  ) {
    this.dir = data.file("recordings");
    const raw = data.readJson<RecordingRec[]>("recordings.json");
    this.list = Array.isArray(raw) ? raw.filter((r) => r && typeof r.id === "string" && /^r[0-9a-f]{16}$/.test(r.id)) : [];
    // Recording when the server stopped: carried on if its time isn't over (start() appends to it); otherwise what
    // was kept so far is the recording.
    const t = now();
    for (const r of this.list) {
      if (r.state !== "recording") continue;
      if (t < r.to) {
        r.state = "scheduled";
        continue;
      }
      const ix = this.readIndex(r.id);
      r.state = ix && ix.size > 0 ? "ready" : "failed";
      if (r.state === "failed") r.error = "Homefield stopped while recording";
    }
  }

  start(): void {
    if (this.timer) return;
    this.tick();
    this.timer = setInterval(() => this.tick(), TICK_MS);
    this.timer.unref();
  }

  async stopAll(): Promise<void> {
    if (this.timer) clearInterval(this.timer);
    this.timer = null;
    await Promise.all(this.starting.values());
    await Promise.all([...this.active.values()].map((c) => this.finish(c, "ready")));
  }

  all(): Recording[] {
    return this.list.map((r) => this.view(r)).sort((a, b) => b.start - a.start);
  }

  get(id: string): RecordingRec | undefined {
    return this.list.find((r) => r.id === id);
  }

  view(r: RecordingRec): Recording {
    const c = this.active.get(r.id);
    const { stream: _s, from: _f, to: _t, ...out } = r;
    if (c) {
      out.seconds = Math.round(c.ix.time);
      out.bytes = c.ix.size;
    }
    return out;
  }

  private save(): void {
    this.data.writeJson("recordings.json", this.list);
  }

  /** A recording set: of a programme to come, on now (recorded from now), or of an hour from now when no programme. */
  add(o: { key: string; stream: string; channel: string; logo: string; title: string; desc: string; start: number; end: number; before: number; after: number }): Recording {
    const t = this.now();
    if (!(o.end > o.start)) throw new Error("Choose a programme");
    const to = o.end + o.after * 60_000;
    if (to <= t) throw new Error("That programme has ended");
    const dup = this.list.find((r) => r.key === o.key && r.start === o.start && r.state !== "failed");
    if (dup) return this.view(dup);
    if (this.list.length >= MAX) throw new Error(`Homefield keeps ${MAX} recordings at most. Delete some first`);
    const rec: RecordingRec = {
      id: "r" + crypto.randomBytes(8).toString("hex"),
      key: o.key,
      stream: o.stream,
      channel: o.channel,
      logo: o.logo,
      title: o.title.slice(0, 200) || o.channel,
      desc: o.desc.slice(0, 600),
      start: o.start,
      end: o.end,
      added: t,
      state: "scheduled",
      seconds: 0,
      bytes: 0,
      error: "",
      from: Math.max(t, o.start - o.before * 60_000),
      to,
    };
    this.list.push(rec);
    this.save();
    this.tick();
    return this.view(rec);
  }

  /** Stops a recording being made (what was kept is the recording), or calls off one to come. */
  async stop(id: string): Promise<Recording | null> {
    const r = this.get(id);
    if (!r) return null;
    await this.starting.get(id);
    const c = this.active.get(id);
    if (c) await this.finish(c, "ready");
    else if (r.state === "scheduled") {
      r.state = "failed";
      r.error = "Called off";
      this.save();
    }
    return this.view(r);
  }

  async remove(id: string): Promise<boolean> {
    const r = this.get(id);
    if (!r) return false;
    await this.starting.get(id);
    const c = this.active.get(id);
    if (c) await this.finish(c, "ready");
    this.list = this.list.filter((x) => x.id !== id);
    this.save();
    await Promise.all([this.file(id), this.indexFile(id)].map((f) => fs.promises.rm(f, { force: true }).catch(() => undefined)));
    return true;
  }

  file(id: string): string {
    return path.join(this.dir, id + ".ts");
  }

  private indexFile(id: string): string {
    return path.join(this.dir, id + ".json");
  }

  private readIndex(id: string): { cuts: Cut[]; size: number; time: number } | null {
    try {
      return JSON.parse(fs.readFileSync(this.indexFile(id), "utf8"));
    } catch {
      return null;
    }
  }

  private writeIndex(c: Capture): Promise<void> {
    const body = JSON.stringify({ cuts: c.ix.cuts, size: c.ix.size, time: c.ix.time });
    c.savedAt = this.now();
    return fs.promises.writeFile(this.indexFile(c.rec.id), body, { mode: 0o600 }).catch(() => undefined);
  }

  /** Starts what is due, finishes what is over, marks as missed what passed while Homefield wasn't running. */
  tick(): void {
    const t = this.now();
    let changed = false;
    for (const r of this.list) {
      if (r.state === "scheduled" && t >= r.from) {
        if (t >= r.to) {
          r.state = "failed";
          r.error = "Missed: Homefield wasn't running";
          changed = true;
        } else {
          this.begin(r);
        }
      }
    }
    for (const c of this.active.values()) {
      if (t >= c.rec.to) this.finish(c, "ready").catch(() => undefined);
      else if (t - c.savedAt > 10_000) void this.writeIndex(c);
    }
    if (changed) this.save();
  }

  /** Marks it as recording at once, then opens its file and connects. */
  private begin(r: RecordingRec): void {
    r.state = "recording";
    r.error = "";
    this.save();
    const opening = this.openFile(r)
      .catch((e: Error) => {
        r.state = "failed";
        r.error = "Couldn't start the recording: " + redact(e.message);
        this.save();
      })
      .finally(() => this.starting.delete(r.id));
    this.starting.set(r.id, opening);
  }

  private async openFile(r: RecordingRec): Promise<void> {
    fs.mkdirSync(this.dir, { recursive: true, mode: 0o700 });
    const fh = await fs.promises.open(this.file(r.id), "a", 0o600);
    const ix = new TsIndexer();
    // A recording carried on (the server restarted while it was being made): appended after what its index covers.
    const had = this.readIndex(r.id);
    const size = had ? Math.min(had.size, (await fh.stat()).size) : 0;
    await fh.truncate(size);
    if (had && size > 0) {
      ix.size = size;
      ix.cuts.push(...had.cuts.filter((cut) => cut.off < size));
      ix.time = had.time;
      ix.reconnect();
    }
    const c: Capture = { rec: r, ix, fh, writing: Promise.resolve(), stop: new AbortController(), savedAt: this.now() };
    this.active.set(r.id, c);
    this.run(c).catch(() => undefined);
  }

  private write(c: Capture, chunk: Uint8Array): void {
    if (this.active.get(c.rec.id) !== c) return;
    const bytes = c.ix.push(chunk);
    if (!bytes.length) return;
    const copy = Buffer.from(bytes);
    c.writing = c.writing.then(() => c.fh.write(copy)).catch((e: Error) => {
      c.rec.error = "Couldn't write the recording: " + e.message;
      c.stop.abort();
    });
  }

  /** Connects (and connects again) until the end, or until stopped. */
  private async run(c: Capture): Promise<void> {
    let wait = 2000;
    let lastError = "";
    while (!c.stop.signal.aborted && this.now() < c.rec.to) {
      const ch = this.channel(c.rec.stream) ?? this.channel(c.rec.key);
      if (!ch) {
        lastError = "The channel isn't in your playlists now";
      } else {
        const before = c.ix.size;
        try {
          if (streamKind(ch.url) === "hls") await this.hls(c, ch);
          else await this.ts(c, ch);
          lastError = "";
        } catch (e) {
          if (c.stop.signal.aborted) break;
          lastError = redact((e as Error).message);
        }
        if (c.ix.size > before) wait = 2000;
        c.ix.reconnect();
      }
      if (c.stop.signal.aborted || this.now() >= c.rec.to) break;
      await sleep(wait, c.stop.signal);
      wait = Math.min(wait * 2, 15_000);
    }
    if (this.active.get(c.rec.id) === c) {
      if (!c.rec.error && lastError && c.ix.size === 0) c.rec.error = lastError;
      await this.finish(c, c.ix.size > 0 ? "ready" : "failed");
    }
  }

  private async open(url: string, ch: Channel, c: Capture): Promise<{ res: Response; ac: AbortController }> {
    const ac = new AbortController();
    const signal = AbortSignal.any([c.stop.signal, ac.signal]);
    const headers: Record<string, string> = { "User-Agent": ch.userAgent || AGENT, Accept: "*/*" };
    if (ch.referrer) headers.Referer = ch.referrer;
    const timer = setTimeout(() => ac.abort(), 20_000);
    try {
      const res = await fetch(url, { headers, redirect: "follow", signal });
      if (!res.ok) throw new Error(`The channel answered ${res.status}`);
      return { res, ac };
    } catch (e) {
      if ((e as Error).name === "AbortError") throw new Error("The channel took too long to answer");
      const err = e as Error & { cause?: { code?: string } };
      throw new Error(err.cause?.code ? `Couldn't reach the channel: ${err.cause.code}` : err.message);
    } finally {
      clearTimeout(timer);
    }
  }

  /** An MPEG-TS stream, read as it comes until it ends, stalls or the recording is over. */
  private async ts(c: Capture, ch: Channel): Promise<void> {
    const { res, ac } = await this.open(ch.url, ch, c);
    if (!res.body) return;
    const reader = res.body.getReader();
    let stall = setTimeout(() => ac.abort(), STALL_MS);
    const end = setTimeout(() => ac.abort(), Math.max(0, c.rec.to - this.now()));
    try {
      for (;;) {
        const { done, value } = await reader.read();
        if (done) break;
        clearTimeout(stall);
        stall = setTimeout(() => ac.abort(), STALL_MS);
        if (value?.length) this.write(c, value);
      }
    } catch (e) {
      if ((e as Error).name !== "AbortError") throw e;
    } finally {
      clearTimeout(stall);
      clearTimeout(end);
      ac.abort();
    }
  }

  /** An HLS stream: its media playlist read again and again, each new segment's bytes added in turn. */
  private async hls(c: Capture, ch: Channel): Promise<void> {
    let url = ch.url;
    const text = async (u: string) => {
      const { res } = await this.open(u, ch, c);
      return { body: await res.text(), at: res.url || u };
    };
    let pl = await text(url);
    if (/#EXT-X-STREAM-INF/i.test(pl.body)) {
      // A master playlist: its best variant.
      const lines = pl.body.split(/\r?\n/);
      let best = "";
      let bw = -1;
      for (let i = 0; i < lines.length; i++) {
        const m = /^#EXT-X-STREAM-INF:.*?BANDWIDTH=(\d+)/i.exec(lines[i]);
        if (!m) continue;
        const next = lines.slice(i + 1).find((l) => l.trim() && !l.startsWith("#"));
        if (next && Number(m[1]) > bw) {
          bw = Number(m[1]);
          best = new URL(next.trim(), pl.at).toString();
        }
      }
      if (!best) throw new Error("The channel's playlist has no streams");
      url = best;
      pl = await text(url);
    }
    let lastSeq = -1;
    while (!c.stop.signal.aborted && this.now() < c.rec.to) {
      const body = pl.body;
      if (/#EXT-X-MAP/i.test(body)) throw new Error("This channel's stream (fMP4) can't be recorded");
      if (/#EXT-X-KEY:METHOD=(?!NONE)/i.test(body)) throw new Error("This channel's stream is encrypted and can't be recorded");
      const seq0 = Number(/#EXT-X-MEDIA-SEQUENCE:(\d+)/i.exec(body)?.[1] ?? 0);
      const target = Number(/#EXT-X-TARGETDURATION:(\d+)/i.exec(body)?.[1] ?? 6);
      let seq = seq0;
      const segs: Array<{ seq: number; url: string; disc: boolean }> = [];
      let disc = false;
      for (const line of body.split(/\r?\n/)) {
        const t = line.trim();
        if (!t) continue;
        if (/^#EXT-X-DISCONTINUITY\b/i.test(t)) disc = true;
        if (t.startsWith("#")) continue;
        segs.push({ seq, url: new URL(t, pl.at).toString(), disc });
        disc = false;
        seq++;
      }
      // At first, from the last three segments (near live); after, every new one in order.
      const fresh = lastSeq < 0 ? segs.slice(-3) : segs.filter((s) => s.seq > lastSeq);
      for (const s of fresh) {
        if (c.stop.signal.aborted || this.now() >= c.rec.to) return;
        if (s.disc && lastSeq >= 0) c.ix.reconnect();
        const { res } = await this.open(s.url, ch, c);
        this.write(c, new Uint8Array(await res.arrayBuffer()));
        lastSeq = s.seq;
      }
      if (/#EXT-X-ENDLIST/i.test(body)) return;
      await sleep(Math.max(1000, (target * 1000) / 2), c.stop.signal);
      if (c.stop.signal.aborted) return;
      pl = await text(url);
    }
  }

  private async finish(c: Capture, state: RecordingState): Promise<void> {
    if (this.active.get(c.rec.id) !== c) return;
    this.active.delete(c.rec.id);
    c.stop.abort();
    await c.writing.catch(() => undefined);
    await c.fh.close().catch(() => undefined);
    c.rec.state = state;
    c.rec.seconds = Math.round(c.ix.time);
    c.rec.bytes = c.ix.size;
    if (state === "failed" && !c.rec.error) c.rec.error = "Nothing came from the channel";
    if (state === "ready" && c.ix.size === 0) {
      c.rec.state = "failed";
      c.rec.error ||= "Nothing came from the channel";
    }
    await this.writeIndex(c);
    this.save();
  }

  /** The recording's HLS playlist (byte ranges of its file); null when there is nothing to play yet. */
  playlist(id: string): string | null {
    const r = this.get(id);
    if (!r) return null;
    const c = this.active.get(id);
    if (c) return playlist(c.ix.cuts, c.ix.size, c.ix.time, false);
    const ix = this.readIndex(id);
    if (!ix || !ix.size) return null;
    return playlist(ix.cuts, ix.size, ix.time, true);
  }

  /** The recording's file, with Range (the playlist's pieces). */
  serveFile(id: string, req: IncomingMessage, res: ServerResponse): void {
    const r = this.get(id);
    let size = 0;
    try {
      size = r ? fs.statSync(this.file(id)).size : 0;
    } catch {
      size = 0;
    }
    if (!r || !size) {
      res.writeHead(404, { "content-type": "text/plain" }).end("No such recording");
      return;
    }
    const base = { "content-type": "video/mp2t", "accept-ranges": "bytes", "cache-control": "no-store", "x-content-type-options": "nosniff" };
    const m = /^bytes=(\d*)-(\d*)$/.exec(String(req.headers.range ?? ""));
    if (m && (m[1] || m[2])) {
      let a = m[1] ? Number(m[1]) : Math.max(0, size - Number(m[2]));
      let b = m[1] && m[2] ? Number(m[2]) : size - 1;
      b = Math.min(b, size - 1);
      if (a > b || a >= size) {
        res.writeHead(416, { ...base, "content-range": `bytes */${size}` }).end();
        return;
      }
      a = Math.max(0, a);
      res.writeHead(206, { ...base, "content-range": `bytes ${a}-${b}/${size}`, "content-length": b - a + 1 });
      if (req.method === "HEAD") return void res.end();
      fs.createReadStream(this.file(id), { start: a, end: b }).on("error", () => res.destroy()).pipe(res);
      return;
    }
    res.writeHead(200, { ...base, "content-length": size });
    if (req.method === "HEAD") return void res.end();
    fs.createReadStream(this.file(id), { start: 0, end: size - 1 }).on("error", () => res.destroy()).pipe(res);
  }
}

function sleep(ms: number, signal: AbortSignal): Promise<void> {
  return new Promise((resolve) => {
    if (signal.aborted) return resolve();
    const t = setTimeout(done, ms);
    function done() {
      clearTimeout(t);
      signal.removeEventListener("abort", done);
      resolve();
    }
    signal.addEventListener("abort", done, { once: true });
  });
}
