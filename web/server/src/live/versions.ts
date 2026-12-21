/**
 * One channel's quality versions made one, as the TV app's engine/Versions.java: "ITV 1 FHD", "ITV 1 HD" and "ITV 1 SD"
 * in one category are one channel, its best version first (4K/UHD, FHD, HD, a name that says nothing of its picture,
 * then SD; ties in the playlist's order). Versions never leave their category, and two with different guide ids are
 * never one. A "+1" is another channel, as is another number (Sport 1 and 2) or a region.
 */

export const SD = 0, PLAIN = 1, HD = 2, FHD = 3, UHD = 4;

const QUALITY = new Set([
  "hd", "fhd", "uhd", "4k", "8k", "sd", "raw", "hevc", "h264", "h265", "x264", "x265", "avc", "1080", "1080p", "1080i", "720",
  "720p", "576", "576p", "576i", "2160", "2160p", "50fps", "60fps", "25fps", "30fps", "fps", "hdr", "sdr", "hq", "lq", "vip",
  "multiaudio", "backup", "bk", "uhd4k", "4khdr", "fullhd", "geo", "geoblocked", "orig", "original", "hd1080", "hd720",
]);
const LEVEL_UHD = new Set(["uhd", "4k", "8k", "uhd4k", "4khdr", "2160", "2160p"]);
const LEVEL_FHD = new Set(["fhd", "fullhd", "1080", "1080p", "1080i", "hd1080", "raw"]);
const LEVEL_HD = new Set(["hd", "720", "720p", "hd720", "hq"]);
const LEVEL_SD = new Set(["sd", "576", "576p", "576i", "lq", "low"]);
const COUNTRY = new Set(["uk", "gb", "eng", "ie", "irl", "us", "usa", "ca", "au", "nz", "de", "fr", "es", "nl", "pt", "be", "it", "pl", "tr", "ar", "in"]);
const WORDS: Record<string, string> = { one: "1", two: "2", three: "3", four: "4", five: "5", sports: "sport" };
const ALIASES: Record<string, string> = { itv: "itv1", c4: "channel4", ch4: "channel4", ch5: "channel5" };

/** Small capitals and superscripts made plain (ᴴᴰ → HD), accents gone. */
export function plain(s: string): string {
  return (s ?? "")
    .replace(/ᴴ/g, "H")
    .replace(/ᴰ/g, "D")
    .replace(/ᵁ/g, "U")
    .replace(/ˢ/g, "S")
    .normalize("NFKD")
    .replace(/[\u0300-\u036f]/g, "");
}

function words(s: string): string[] {
  return plain(s)
    .toLowerCase()
    .split(/[^\p{L}\p{N}]+/u)
    .filter(Boolean);
}

/** The level a name says (UHD, FHD, HD, SD; PLAIN when it says none). */
export function level(name: string): number {
  const t = words(name);
  let uhd = false, fhd = false, hd = false, sd = false;
  for (let i = 0; i < t.length; i++) {
    const w = t[i];
    const next = t[i + 1] ?? "";
    if (w === "ultra" && next === "hd") uhd = true;
    else if (w === "full" && next === "hd") fhd = true;
    else if (LEVEL_UHD.has(w)) uhd = true;
    else if (LEVEL_FHD.has(w)) fhd = true;
    else if (LEVEL_HD.has(w)) hd = true;
    else if (LEVEL_SD.has(w)) sd = true;
  }
  return uhd ? UHD : fhd ? FHD : hd ? HD : sd ? SD : PLAIN;
}

/** "4K", "FHD", "HD", "SD", or "" for a name that says none. */
export function badge(l: number): string {
  return l === UHD ? "4K" : l === FHD ? "FHD" : l === HD ? "HD" : l === SD ? "SD" : "";
}

/**
 * A name made comparable for its versions: "UK: ITV 1 FHD", "|UK| ITV1 HD+" and "ITV 1 SD" are all "itv1"; "ITV 1 +1"
 * is "itv1plus1", "BBC One Wales" "bbc1wales". "" when nothing is left.
 */
export function key(name: string): string {
  // A "+" straight after a quality tag ("HD+") is a better picture's mark; "+1" is a timeshift.
  let s = plain(name).toLowerCase().replace(/\+(\d+)/g, " plus$1 ").replace(/\+/g, " ");
  let t = s.split(/[^\p{L}\p{N}]+/u).filter(Boolean);
  t = t.filter((w) => !QUALITY.has(w));
  // "full hd" / "ultra hd" leave "full" / "ultra" behind.
  t = t.filter((w, i) => !((w === "full" || w === "ultra") && i === t.length - 1));
  while (t.length > 1 && COUNTRY.has(t[0])) t.shift();
  while (t.length > 1 && COUNTRY.has(t[t.length - 1])) t.pop();
  s = t.map((w) => WORDS[w] ?? w).join("");
  return ALIASES[s] ?? s;
}

/** A name without its quality tags, as the family reads it: "UK: ITV 1 FHD" → "UK: ITV 1", "BBC TWO (HD)" → "BBC TWO". */
export function title(name: string): string {
  const n = name ?? "";
  const out = n
    .replace(/(^|[^\p{L}\p{N}])(full|ultra)\s*hd\+?(?=$|[^\p{L}\p{N}])/giu, "$1")
    .replace(/(^|[^\p{L}\p{N}])([hx])\.?26[45](?=$|[^\p{L}\p{N}])/giu, "$1")
    .replace(/(^|[^\p{L}\p{N}])(\d+)\s*fps(?=$|[^\p{L}\p{N}])/giu, "$1")
    .replace(/ᴴᴰ/g, "")
    .replace(/[\p{L}\p{N}]+\+?(?![\p{L}\p{N}])/gu, (w) => {
      const bare = w.replace(/\+$/, "");
      return QUALITY.has(plain(bare).toLowerCase()) && !/\+\d/.test(w) ? "" : w;
    })
    .replace(/\(\s*\)|\[\s*\]|\{\s*\}/g, "")
    .replace(/\s+/g, " ")
    .replace(/[\s\-|/:·•_,.]+$/u, "")
    .replace(/^[\s\-/·•_,.]+/u, "")
    .trim();
  return /[\p{L}\p{N}]/u.test(out) ? out : n.trim();
}

export interface Versioned {
  key: string;
  name: string;
  group: string;
  tvgId: string;
}

/**
 * The channels' versions: each channel key in a channel of more than one version → that channel's keys, best first
 * (one array shared by all of them). Channels in one version are left out.
 */
export function group(channels: Versioned[]): Map<string, string[]> {
  const buckets = new Map<string, number[]>();
  channels.forEach((c, i) => {
    const k = key(c.name);
    if (!k) return;
    const b = c.group + "\u0001" + k;
    const l = buckets.get(b);
    if (l) l.push(i);
    else buckets.set(b, [i]);
  });
  const out = new Map<string, string[]>();
  for (const places of buckets.values()) {
    if (places.length < 2) continue;
    // By guide id: each id its own channel; those with none join the first (and give it theirs).
    const ids: string[] = [];
    const sets: number[][] = [];
    for (const i of places) {
      const id = channels[i].tvgId.trim().toLowerCase();
      let at: number;
      if (!id) at = sets.length ? 0 : -1;
      else {
        at = ids.indexOf(id);
        if (at < 0) at = ids.indexOf("");
        if (at >= 0) ids[at] = id;
      }
      if (at < 0) {
        ids.push(id);
        sets.push([]);
        at = sets.length - 1;
      }
      sets[at].push(i);
    }
    for (const s of sets) {
      if (s.length < 2) continue;
      const lv = new Map(s.map((i) => [i, level(channels[i].name)]));
      const keys = [...s].sort((a, b) => lv.get(b)! - lv.get(a)! || a - b).map((i) => channels[i].key);
      for (const k of keys) out.set(k, keys);
    }
  }
  return out;
}
