import { createHash } from "node:crypto";

export function sha256Hex(data: string | Buffer): string {
  return createHash("sha256").update(data).digest("hex");
}

/** First 10 hex of sha256 of the sorted ids joined by "," (CONTRACT.md athleteHash / clubsHash). */
export function idsHash(ids: readonly string[]): string {
  return sha256Hex([...ids].sort().join(",")).slice(0, 10);
}

/** A small deterministic PRNG (mulberry32) seeded from a string, for the procedural plates. */
export function seededRandom(seed: string): () => number {
  let a = parseInt(sha256Hex(seed).slice(0, 8), 16) >>> 0;
  return () => {
    a = (a + 0x6d2b79f5) >>> 0;
    let t = a;
    t = Math.imul(t ^ (t >>> 15), t | 1);
    t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}
