/**
 * A channel name made into a key for matching a playlist channel with no tvg-id to the guide's display names: lower
 * case, accents and punctuation gone, quality tags dropped (a short form of the TV app's engine/Names.java, whose full
 * rules — country tags, number words, versions of one channel — are for a later port).
 */

const QUALITY = new Set([
  "hd", "fhd", "uhd", "4k", "8k", "sd", "raw", "hevc", "h265", "h264", "x265", "1080", "1080p", "1080i", "720", "720p",
  "576p", "50fps", "60fps", "fps", "hdr", "hq", "lq", "vip", "multi", "multiaudio", "backup", "bk", "alt", "ott",
  "direct", "low", "high", "uhd4k",
]);

export function nameKey(name: string): string {
  const plain = (name ?? "")
    .normalize("NFKD")
    .replace(/[\u0300-\u036f]/g, "")
    .toLowerCase()
    .replace(/\+/g, "plus")
    .replace(/[^a-z0-9]+/g, " ")
    .trim();
  const words = plain.split(" ").filter((w) => w && !QUALITY.has(w));
  return words.join("");
}
