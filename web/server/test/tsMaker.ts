/**
 * Made-up MPEG-TS for the tests: one TS packet per "frame", a video PES with its PTS, the random-access flag on every
 * keyframe. No real picture: enough for the recorder's index (live/tsindex.ts) to find time and keyframes.
 */

const PID = 0x100;

function ptsBytes(pts: number): number[] {
  const hi = Math.floor(pts / 2 ** 30) & 0x07;
  const mid = Math.floor(pts / 2 ** 15) & 0x7fff;
  const lo = pts & 0x7fff;
  return [0x21 | (hi << 1), mid >> 7, ((mid & 0x7f) << 1) | 1, lo >> 7, ((lo & 0x7f) << 1) | 1];
}

/** One packet: a PES start with this PTS (90 kHz), keyframe or not. */
export function framePacket(pts: number, key: boolean, cc: number): Buffer {
  const pes = [0, 0, 1, 0xe0, 0, 0, 0x80, 0x80, 5, ...ptsBytes(pts), 0xaa, 0xbb];
  const b = Buffer.alloc(188, 0xff);
  b[0] = 0x47;
  b[1] = 0x40 | (PID >> 8);
  b[2] = PID & 0xff;
  b[3] = 0x30 | (cc & 0x0f);
  const afLen = 188 - 4 - 1 - pes.length;
  b[4] = afLen;
  b[5] = key ? 0x40 : 0x00;
  Buffer.from(pes).copy(b, 5 + afLen);
  return b;
}

/** seconds of "video" at fps, a keyframe every gop frames, PTS from startPts. */
export function makeTs(seconds: number, o: { fps?: number; gop?: number; startPts?: number } = {}): Buffer {
  const fps = o.fps ?? 25;
  const gop = o.gop ?? 25;
  const start = o.startPts ?? 90_000;
  const n = Math.round(seconds * fps);
  const out: Buffer[] = [];
  for (let i = 0; i < n; i++) out.push(framePacket(start + Math.round((i * 90_000) / fps), i % gop === 0, i));
  return Buffer.concat(out);
}
