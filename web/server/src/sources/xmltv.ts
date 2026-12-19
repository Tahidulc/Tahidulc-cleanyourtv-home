/**
 * The guide (XMLTV), read as a stream the way the TV app reads it (tvapp engine/Guide.java, XmltvScan.java): channel
 * elements first (their display names, to match channels with no tvg-id), then each programme kept only when its
 * channel is wanted and it falls in the window. Descriptions are cut to a few lines; repeated titles are kept once.
 * A gzip'd guide is unpacked by upstream.ts (maybeGunzip) before it gets here.
 */

import { Readable } from "node:stream";
import sax from "sax";
import type { Programme } from "../../../shared/types";

/** A description's most characters (as the TV app). */
export const DESC_MAX = 360;

export interface XmltvOptions {
  /** Keep programmes that end after from and start before to (ms). */
  from: number;
  to: number;
  /**
   * Whether a guide channel's programmes are wanted, asked once per guide channel id (lower case) with the display
   * names its channel element gave. All are kept when not given.
   */
  keep?: (lid: string, names: string[]) => boolean;
}

export interface XmltvResult {
  /** Guide channel id (lower case) → its display names and icon. */
  channels: Map<string, { id: string; names: string[]; icon: string }>;
  /** Guide channel id (lower case) → programmes in time order. */
  programmes: Map<string, Programme[]>;
  /** Programmes kept in all. */
  count: number;
}

/** XMLTV's time ("20261104193000 +0000", or without the offset: then UTC) in ms; 0 when it can't be read. */
export function xmltvTime(s: string | undefined | null): number {
  if (!s) return 0;
  const t = s.trim();
  const m = /^(\d{4})(\d{2})(\d{2})(\d{2})(\d{2})(\d{2})?\s*([+-]\d{2}:?\d{2})?/.exec(t);
  if (!m) return 0;
  const [, y, mo, d, h, mi, sec, off] = m;
  let ms = Date.UTC(+y, +mo - 1, +d, +h, +mi, sec ? +sec : 0);
  if (off) {
    const o = off.replace(":", "");
    const mins = parseInt(o.slice(1, 3), 10) * 60 + parseInt(o.slice(3, 5), 10);
    ms += (o[0] === "+" ? -1 : 1) * mins * 60_000;
  }
  return Number.isFinite(ms) ? ms : 0;
}

/** A description cut to DESC_MAX characters at a word, with an ellipsis; spaces and line breaks made single. */
export function shortDesc(d: string): string {
  const t = d.replace(/\s+/g, " ").trim();
  if (t.length <= DESC_MAX) return t;
  let cut = t.lastIndexOf(" ", DESC_MAX - 1);
  if (cut < DESC_MAX / 2) cut = DESC_MAX - 1;
  return t.slice(0, cut).trim() + "…";
}

/** Reads a whole XMLTV document (a string, a Buffer or a stream of its bytes). */
export function parseXmltv(input: string | Buffer | Readable, opts: XmltvOptions): Promise<XmltvResult> {
  return new Promise((resolve, reject) => {
    const result: XmltvResult = { channels: new Map(), programmes: new Map(), count: 0 };
    const decided = new Map<string, boolean>();
    const pool = new Map<string, string>();
    const once = (s: string) => {
      const had = pool.get(s);
      if (had !== undefined) return had;
      pool.set(s, s);
      return s;
    };
    const parser = sax.createStream(false, { lowercase: true, trim: false, normalize: false });

    // What is being read: a channel element, a programme, and the text of the element inside it.
    let chan: { id: string; names: string[]; icon: string } | null = null;
    let prog: { lid: string; p: Programme } | null = null;
    let textOf: string | null = null;
    let text = "";

    const wanted = (lid: string) => {
      let w = decided.get(lid);
      if (w === undefined) {
        w = opts.keep ? opts.keep(lid, result.channels.get(lid)?.names ?? []) : true;
        decided.set(lid, w);
      }
      return w;
    };

    parser.on("opentag", (node) => {
      const a = node.attributes as Record<string, string>;
      switch (node.name) {
        case "channel":
          if (a.id) chan = { id: a.id, names: [], icon: "" };
          break;
        case "programme": {
          const lid = (a.channel ?? "").toLowerCase();
          const start = xmltvTime(a.start);
          let stop = xmltvTime(a.stop);
          if (!stop && start) stop = start + 30 * 60_000;
          if (lid && start && stop > start && stop > opts.from && start < opts.to && wanted(lid)) {
            prog = { lid, p: { start, stop, title: "", desc: "", icon: "", category: "" } };
          }
          break;
        }
        case "display-name":
        case "title":
        case "desc":
        case "category":
          if (chan || prog) {
            textOf = node.name;
            text = "";
          }
          break;
        case "icon":
          if (chan && !chan.icon && a.src) chan.icon = a.src;
          else if (prog && !prog.p.icon && a.src) prog.p.icon = a.src;
          break;
      }
    });
    parser.on("text", (t) => {
      if (textOf) text += t;
    });
    parser.on("cdata", (t) => {
      if (textOf) text += t;
    });
    parser.on("closetag", (name) => {
      if (textOf === name) {
        const v = text.trim();
        if (chan && name === "display-name" && v) chan.names.push(v);
        else if (prog) {
          if (name === "title" && !prog.p.title) prog.p.title = once(v);
          else if (name === "desc" && !prog.p.desc) prog.p.desc = once(shortDesc(v));
          else if (name === "category" && prog.p.category.length < 80 && v) prog.p.category = prog.p.category ? prog.p.category + " | " + v : v;
        }
        textOf = null;
        text = "";
      }
      if (name === "channel" && chan) {
        result.channels.set(chan.id.toLowerCase(), chan);
        chan = null;
      } else if (name === "programme" && prog) {
        let list = result.programmes.get(prog.lid);
        if (!list) result.programmes.set(prog.lid, (list = []));
        list.push(prog.p);
        result.count++;
        prog = null;
      }
    });
    parser.on("error", () => {
      // A guide with a stray character: keep reading (sax's own way to go on).
      (parser as any)._parser.error = null;
      (parser as any)._parser.resume();
    });
    parser.on("end", () => {
      for (const list of result.programmes.values()) list.sort((x, y) => x.start - y.start);
      resolve(result);
    });

    const src = typeof input === "string" || Buffer.isBuffer(input) ? Readable.from([input]) : input;
    src.on("error", reject);
    src.pipe(parser);
  });
}

/** The programme on at t in a time-ordered list, and the one after it. */
export function nowNext(list: Programme[] | undefined, t: number): [Programme | null, Programme | null] {
  if (!list || list.length === 0) return [null, null];
  let lo = 0;
  let hi = list.length - 1;
  let found = -1;
  while (lo <= hi) {
    const mid = (lo + hi) >>> 1;
    if (list[mid].start <= t) {
      found = mid;
      lo = mid + 1;
    } else hi = mid - 1;
  }
  const now = found >= 0 && list[found].stop > t ? list[found] : null;
  const next = found + 1 < list.length ? list[found + 1] : null;
  return [now, next];
}
