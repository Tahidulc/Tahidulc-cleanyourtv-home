/**
 * An MPEG-TS stream read as it is written to a recording, so the recording can be played and moved in at once: whole
 * 188-byte packets only (anything before the first sync is dropped), and the picture's timeline from its PES time
 * stamps (PTS), so a recording's index says where each piece starts in the file and in time whatever speed the bytes
 * came at. Pieces are cut about every SEGMENT_S seconds at a keyframe (a packet of the picture's stream with the
 * random-access flag), or at any picture start when the stream never flags one; a jump in the time stamps or a new
 * connection starts a new piece marked as a discontinuity.
 */

export const PACKET = 188;
export const SEGMENT_S = 4;
/** Without a keyframe flag in this long, a piece is cut at the next picture start anyway. */
const FORCE_S = 10;
const WRAP = 2 ** 33;

export interface Cut {
  /** Where the piece starts in the file (bytes, a whole number of packets). */
  off: number;
  /** Where it starts in time (seconds from the recording's start). */
  t: number;
  /** A discontinuity before it (a new connection, a jump in time). */
  disc?: boolean;
}

/** A PES packet's PTS (90 kHz), or -1 when it carries none. */
export function ptsOf(p: Uint8Array, at: number, end: number): number {
  if (end - at < 14 || p[at] !== 0 || p[at + 1] !== 0 || p[at + 2] !== 1) return -1;
  const sid = p[at + 3];
  // Streams with no optional PES header (padding, private 2, ECM, EMM, DSM-CC…).
  if (sid === 0xbc || sid === 0xbe || sid === 0xbf || sid === 0xf0 || sid === 0xf1 || sid === 0xff || sid === 0xf2 || sid === 0xf8) return -1;
  if ((p[at + 6] & 0xc0) !== 0x80 || (p[at + 7] & 0x80) === 0) return -1;
  const b = at + 9;
  return ((p[b] >> 1) & 0x07) * 2 ** 30 + p[b + 1] * 2 ** 22 + (p[b + 2] >> 1) * 2 ** 15 + p[b + 3] * 2 ** 7 + (p[b + 4] >> 1);
}

export class TsIndexer {
  /** Bytes taken so far (whole packets): the file's size. */
  size = 0;
  readonly cuts: Cut[] = [];
  /** The last time seen (seconds from the start). */
  time = 0;
  private carry: Uint8Array = new Uint8Array(0);
  private synced = false;
  private clockPid = -1;
  private clockIsVideo = false;
  private basePts = -1;
  private baseT = 0;
  private lastPts = -1;
  private lastCutT = 0;
  private pendingDisc = false;

  /**
   * Takes a chunk as it came, and gives back the bytes to write (whole packets). The index (cuts) grows as pieces are
   * found.
   */
  push(chunk: Uint8Array): Uint8Array {
    let buf: Uint8Array;
    if (this.carry.length) {
      buf = new Uint8Array(this.carry.length + chunk.length);
      buf.set(this.carry);
      buf.set(chunk, this.carry.length);
    } else buf = chunk;
    let at = 0;
    if (!this.synced) {
      at = this.findSync(buf);
      if (at < 0) {
        // Keep the tail in case a sync starts in it.
        this.carry = buf.slice(Math.max(0, buf.length - PACKET * 2));
        return new Uint8Array(0);
      }
      this.synced = true;
    }
    const whole = Math.floor((buf.length - at) / PACKET);
    const out = buf.subarray(at, at + whole * PACKET);
    for (let i = 0; i < whole; i++) {
      const p = at + i * PACKET;
      if (buf[p] !== 0x47) {
        // Lost sync: the packets before it kept, then sync found again after it.
        const kept = buf.slice(at, p);
        this.size += kept.length;
        this.synced = false;
        this.carry = new Uint8Array(0);
        const rest = this.push(buf.slice(p + 1));
        const both = new Uint8Array(kept.length + rest.length);
        both.set(kept);
        both.set(rest, kept.length);
        return both;
      }
      this.packet(buf, p, this.size + i * PACKET);
    }
    this.size += out.length;
    this.carry = buf.slice(at + whole * PACKET);
    return out;
  }

  /** A new connection: the next bytes start a new piece, marked as a discontinuity. */
  reconnect(): void {
    this.carry = new Uint8Array(0);
    this.synced = false;
    this.basePts = -1;
    this.lastPts = -1;
    this.pendingDisc = this.cuts.length > 0;
  }

  /** The first place two packets' sync bytes are a packet apart, or -1 (more bytes are needed). */
  private findSync(b: Uint8Array): number {
    for (let i = 0; i + PACKET < b.length; i++) if (b[i] === 0x47 && b[i + PACKET] === 0x47) return i;
    return -1;
  }

  private packet(b: Uint8Array, p: number, fileOff: number): void {
    const pusi = (b[p + 1] & 0x40) !== 0;
    const pid = ((b[p + 1] & 0x1f) << 8) | b[p + 2];
    const afc = (b[p + 3] >> 4) & 0x03;
    let payload = p + 4;
    let rai = false;
    if (afc === 2 || afc === 3) {
      const len = b[p + 4];
      if (len > 0) rai = (b[p + 5] & 0x40) !== 0;
      payload = p + 5 + len;
    }
    if (!pusi || afc === 2 || afc === 0 || payload >= p + PACKET) return;
    const pts = ptsOf(b, payload, p + PACKET);
    if (pts < 0) return;
    const sid = b[payload + 3];
    const video = sid >= 0xe0 && sid <= 0xef;
    if (this.clockPid < 0 || (video && !this.clockIsVideo)) {
      this.clockPid = pid;
      this.clockIsVideo = video;
    }
    if (pid !== this.clockPid) return;
    let jumped = false;
    if (this.basePts < 0) {
      this.basePts = pts;
      this.baseT = this.time;
    } else {
      let d = pts - this.lastPts;
      if (d < -WRAP / 2) d += WRAP;
      if (d < -90_000 || d > 10 * 90_000) {
        // A jump in time: the timeline carries on from where it was.
        jumped = true;
        this.basePts = pts;
        this.baseT = this.time + 0.04;
      }
    }
    this.lastPts = pts;
    let rel = pts - this.basePts;
    if (rel < -WRAP / 2) rel += WRAP;
    else if (rel < 0 && rel > -90_000) rel = 0;
    const t = this.baseT + rel / 90_000;
    if (t > this.time) this.time = t;
    const since = t - this.lastCutT;
    if (!this.cuts.length) {
      this.cut(fileOff, t, false);
    } else if (this.pendingDisc || jumped) {
      this.cut(fileOff, this.time, true);
      this.pendingDisc = false;
    } else if ((rai && since >= SEGMENT_S) || since >= FORCE_S) {
      this.cut(fileOff, t, false);
    }
  }

  private cut(off: number, t: number, disc: boolean): void {
    const last = this.cuts[this.cuts.length - 1];
    if (last && last.off === off) {
      if (disc) last.disc = true;
      return;
    }
    this.cuts.push(disc ? { off, t, disc: true } : { off, t });
    this.lastCutT = t;
  }
}

/**
 * A recording's playlist (HLS, the pieces as byte ranges of its one file): EVENT while it is being made (the last,
 * unfinished piece left out), VOD and ended once it is done.
 */
export function playlist(cuts: Cut[], size: number, endTime: number, done: boolean, file = "file"): string {
  const pieces: Array<{ off: number; len: number; dur: number; disc: boolean }> = [];
  for (let i = 0; i < cuts.length; i++) {
    const a = cuts[i];
    const b = cuts[i + 1];
    if (!b && !done) break;
    const end = b ? b.off : size;
    const dur = (b ? b.t : Math.max(endTime, a.t + 0.04)) - a.t;
    if (end <= a.off) continue;
    pieces.push({ off: a.off, len: end - a.off, dur: Math.max(0.04, dur), disc: !!a.disc && pieces.length > 0 });
  }
  const target = Math.max(SEGMENT_S, ...pieces.map((p) => Math.ceil(p.dur)));
  const lines = ["#EXTM3U", "#EXT-X-VERSION:4", `#EXT-X-TARGETDURATION:${target}`, "#EXT-X-MEDIA-SEQUENCE:0", `#EXT-X-PLAYLIST-TYPE:${done ? "VOD" : "EVENT"}`];
  for (const p of pieces) {
    if (p.disc) lines.push("#EXT-X-DISCONTINUITY");
    lines.push(`#EXTINF:${p.dur.toFixed(3)},`, `#EXT-X-BYTERANGE:${p.len}@${p.off}`, file);
  }
  if (done) lines.push("#EXT-X-ENDLIST");
  return lines.join("\n") + "\n";
}
