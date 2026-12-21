/**
 * A game and the family's own playlist channels, both ways, as the TV app does it (tvapp sports/Matching.java,
 * Channels.java): every channel that shows a game (an event channel named for it, a channel with it in its guide now,
 * the broadcasters it is on as the playlist has them, a broadcaster's 4K/UHD version before its HD one), English
 * channels first; and the game a channel shows now (its name, else its guide's programme, else the game Sky's guide
 * lists live on it when it is one of the British football channels). Pure: the tests call it with made-up channels.
 */

import type { Game, GameChannel } from "../../../shared/sports";
import type { Programme } from "../../../shared/types";

/** What matching needs of a channel. */
export interface ChannelLike {
  key: string;
  name: string;
  group: string;
  logo: string;
}

/** What is on a channel now and next (the library's nowNext). */
export type NowNext = Record<string, [Programme | null, Programme | null]>;

// ---- words ----------------------------------------------------------------------------------------------------------

export function fold(s: string): string {
  return (s ?? "").normalize("NFKD").replace(/[\u0300-\u036f]/g, "").toLowerCase();
}

/** Words made comparable: lower case, accents and punctuation gone, a space either side (Matching.words). */
export function words(s: string): string {
  return " " + fold(s).replace(/&/g, " and ").replace(/[^a-z0-9]+/g, " ").trim() + " ";
}

/** Words in more than one club's name, never enough on their own (Matching.SHARED). */
const SHARED = new Set([
  "united", "city", "town", "county", "rovers", "athletic", "athletico", "atletico", "albion", "wanderers", "hotspur",
  "manchester", "sheffield", "bristol", "nottingham", "birmingham", "borussia", "sporting", "olympique", "olympic",
  "racing", "deportivo", "union", "dynamo", "dinamo", "inter", "internacional", "real", "royal", "young", "saint",
  "queens", "rangers", "celtic", "academy", "women", "ladies", "reserves", "under", "north", "south", "east", "west",
  "club", "football", "sport", "sports", "stade", "stadium", "park", "live", "team", "milan", "madrid", "paris", "london",
]);

/** The usual short forms (Channels.ALIASES): {short, whole}. */
const ALIASES: Array<[string, string]> = [
  ["spurs", "tottenham"], ["man utd", "manchester united"], ["man united", "manchester united"], ["man city", "manchester city"],
  ["c. palace", "crystal palace"], ["b. munich", "bayern munich"], ["b. dortmund", "borussia dortmund"],
  ["nott'm forest", "nottingham forest"], ["forest", "nottingham forest"], ["wolves", "wolverhampton"],
  ["psg", "paris saint-germain"], ["inter", "internazionale"], ["atletico", "atletico madrid"],
  ["sheff utd", "sheffield united"], ["sheff wed", "sheffield wednesday"], ["qpr", "queens park rangers"],
];

/** The short forms a club's name goes by (Channels.shortForms), as words. */
export function shortForms(name: string): string[] {
  const n = words(name).trim();
  const out: string[] = [];
  for (const [a, to] of ALIASES) {
    const t = words(to).trim();
    if (a.length >= 3 && (n === t || n.startsWith(t + " ")) && !out.includes(a)) out.push(words(a).trim());
  }
  return out;
}

/**
 * The words a club goes by in a channel's name or a guide (Matching.clubNames): ESPN's short name and its full one,
 * United as Utd, without FC, its own word when it has one ("Tottenham"), and the usual short forms ("Man United").
 */
export function clubNames(shortName: string, full: string): string[] {
  const out = new Set<string>();
  for (const name of [shortName, full]) {
    let w = words(name).trim();
    if (!w) continue;
    w = (" " + w + " ").replace(/ (fc|afc|cf|sc) /g, " ").trim();
    if (!w) continue;
    out.add(w);
    if ((" " + w + " ").includes(" united ")) out.add((" " + w + " ").replace(" united ", " utd ").trim());
    for (const part of w.split(" ")) {
      if (part.length >= 4 && !SHARED.has(part) && !/^\d+$/.test(part)) {
        out.add(part);
        break;
      }
    }
    for (const s of shortForms(name)) if (s) out.add(s);
  }
  return [...out];
}

/** Whether words (as words() makes them) name both clubs, each by one of its names (Matching.names). */
export function namesBoth(w: string, clubs: string[][]): boolean {
  if (!clubs.length) return false;
  return clubs.every((club) => club.some((n) => n && w.includes(" " + n + " ")));
}

const clubsOf = (g: Game) => [clubNames(g.home.name, g.home.full), clubNames(g.away.name, g.away.full)];

/** A guide title that reads as a fixture ("Arsenal v Chelsea", "Live: A vs B"): OnAir.looksLikeFixture. */
export function looksLikeFixture(t: string): boolean {
  return / (v|vs) /i.test(" " + (t ?? "").replace(/[.:]/g, " ") + " ");
}

// ---- English first ----------------------------------------------------------------------------------------------

const ENGLISH_TAGS = new Set(["uk", "gb", "en", "eng", "english", "england", "ie", "irl", "ireland", "us", "usa", "ca", "can", "au", "aus", "nz", "sco", "scotland", "wales", "nir"]);
const OTHER_TAGS = new Set([
  "de", "ger", "at", "ch", "fr", "fra", "es", "esp", "spa", "nl", "pt", "por", "be", "it", "ita", "pl", "pol", "tr", "tur", "ar",
  "arab", "arabic", "br", "bra", "mx", "lat", "latam", "latino", "gr", "ro", "hu", "cz", "sk", "se", "swe", "no", "nor", "dk",
  "den", "fi", "fin", "ru", "rus", "ua", "il", "ir", "kr", "jp", "cn", "al", "alb", "exyu", "yu", "hr", "rs", "srb", "ba", "si",
  "bg", "mk", "ma", "dz", "tn", "eg", "sa", "ae", "qa", "kw", "af", "pk", "bd", "ku", "vf", "vost",
]);
const OTHER_WORDS = [" arabic ", " french ", " german ", " spanish ", " italian ", " portuguese ", " turkish ", " polish ", " dutch ",
  " greek ", " russian ", " hindi ", " urdu ", " bangla ", " deutsch ", " espanol ", " francais ", " deportes ", " latino ", " latam "];
const ENGLISH_NETWORKS = [" sky sports ", " tnt sport ", " tnt sports ", " bt sport ", " bbc ", " itv ", " itv1 ", " itv4 ",
  " channel 4 ", " channel 5 ", " premier sports ", " viaplay sports ", " eurosport 1 ", " espn ", " fox sports ", " nbc ", " cbs ",
  " tsn ", " sportsnet ", " optus ", " stan sport ", " peacock ", " sky sport news ", " racing tv ", " free sports ", " s4c "];

/** How sure a channel (its name and group) is to be in English: 2 sure, 0 another language, 1 not known. */
export function english(nameAndGroup: string): number {
  const n = words(nameAndGroup);
  if (n.includes(" english ")) return 2;
  const toks = n.trim().split(" ");
  if (toks[0]) {
    if (ENGLISH_TAGS.has(toks[0])) return 2;
    if (OTHER_TAGS.has(toks[0])) return 0;
  }
  if (OTHER_WORDS.some((w) => n.includes(w))) return 0;
  if (n.includes(" eng ")) return 2;
  if (ENGLISH_NETWORKS.some((w) => n.includes(w))) return 2;
  if (toks.length > 1) {
    const last = toks[toks.length - 1];
    if (ENGLISH_TAGS.has(last)) return 2;
    if (OTHER_TAGS.has(last)) return 0;
  }
  return 1;
}

// ---- channel names ---------------------------------------------------------------------------------------------

const QUALITY: Record<string, number> = {
  "4k": 4, "8k": 4, uhd: 4, uhd4k: 4, hdr: 4, fhd: 3, "1080": 3, "1080p": 3, "1080i": 3, raw: 3, hd: 2, "720": 2, "720p": 2, hq: 2,
  sd: 0, "576p": 0, lq: 0, low: 0, hevc: 1, h265: 1, h264: 1, "50fps": 1, "60fps": 1, fps: 1, vip: 1, backup: 1, bk: 1, alt: 1, multi: 1,
};
const COUNTRY = new Set([...ENGLISH_TAGS, ...OTHER_TAGS]);

/** A channel's picture: 4 for 4K/UHD, 3 FHD, 2 HD, 1 not said, 0 SD (Names.info's quality). */
export function quality(name: string): number {
  let q = 1;
  for (const t of fold(name).split(/[^a-z0-9]+/)) {
    if (!(t in QUALITY)) continue;
    q = Math.max(q, QUALITY[t]);
    if (t === "sd") q = Math.min(q, 0);
  }
  return q;
}

export const uhd = (name: string) => quality(name) >= 4;

/** A channel's name as a key for finding a broadcaster's channel ("UK: TNT SPORTS 1 FHD" → "tntsports1", Names.key). */
export function channelKey(name: string): string {
  const toks = fold(name).replace(/\+/g, "plus").split(/[^a-z0-9]+/).filter((t) => t && !(t in QUALITY));
  while (toks.length && COUNTRY.has(toks[0])) toks.shift();
  while (toks.length && COUNTRY.has(toks[toks.length - 1])) toks.pop();
  return toks.join("");
}

const LEAD = /^\s*[[(|]?\s*([A-Za-z]{2,7})\s*[\])|:\-]+\s*/;
const TAIL = /(\s+(?:hd|fhd|uhd|4k|sd|hevc|raw|h265|1080p|720p|50fps|60fps|backup|bk|alt|vip))+\s*$/i;
const ACRONYMS = new Set(["BBC", "ITV", "TNT", "ESPN", "NBC", "CBS", "TSN", "BT", "UK", "US", "USA", "RTE", "MUTV", "NFL", "NBA", "NHL", "MLB",
  "UFC", "WWE", "PGA", "DAZN", "HD", "UHD", "EPL", "SPL", "TV", "EFL", "NOW"]);

/** A playlist channel's name made plain: its country tag and picture tags gone, capitals made words (Matching.tidy). */
export function tidy(name: string): string {
  let n = (name ?? "").trim();
  const m = LEAD.exec(n);
  if (m && m[0].length < n.length && COUNTRY.has(m[1].toLowerCase())) n = n.slice(m[0].length);
  n = n.replace(TAIL, "").replace(/\s+/g, " ").trim();
  if (n && n === n.toUpperCase()) {
    n = n
      .split(" ")
      .map((w) => (/^\p{L}+$/u.test(w) && !ACRONYMS.has(w) ? w[0] + w.slice(1).toLowerCase() : w))
      .join(" ");
  }
  return n || (name ?? "").trim();
}

// ---- broadcasters ----------------------------------------------------------------------------------------------

/** Sky guide's football channels, {service id, name}, best first (Channels.FOOTBALL). */
export const FOOTBALL: Array<[string, string]> = [
  ["4002", "Sky Sports Main Event"], ["4010", "Sky Sports Premier League"], ["3625", "TNT Sports 1"], ["3939", "Sky Sports Football"],
  ["3627", "TNT Sports 2"], ["3629", "TNT Sports 3"], ["4040", "TNT Sports 4"], ["3940", "Sky Sports+"], ["4090", "Sky Sports Mix"],
  ["1289", "Premier Sports 1"], ["1290", "Premier Sports 2"], ["3007", "BBC One"], ["6504", "ITV1"], ["4075", "Channel 4"], ["4058", "5"],
];

/** The competition's main British broadcasters (Channels.RIGHTS). */
const RIGHTS: Record<string, string[]> = {
  "eng.1": ["Sky Sports Premier League", "TNT Sports 1"],
  "eng.2": ["Sky Sports Football", "Sky Sports+"],
  "eng.league_cup": ["Sky Sports Football", "Sky Sports Main Event", "Sky Sports+"],
  "eng.fa": ["BBC One", "ITV1", "TNT Sports 1"],
  "uefa.champions": ["TNT Sports 1", "TNT Sports 2", "Amazon Prime Video"],
  "uefa.europa": ["TNT Sports 2", "TNT Sports 3"],
  "uefa.europa.conf": ["TNT Sports 3", "TNT Sports 4"],
  "esp.1": ["Premier Sports 1", "LaLiga TV"],
  "ita.1": ["TNT Sports 1"],
  "ger.1": ["Sky Sports Football", "Sky Sports Mix"],
  "sco.1": ["Sky Sports Main Event", "Sky Sports Football", "Premier Sports 1"],
  nba: ["Sky Sports Main Event", "Sky Sports Mix"],
  nfl: ["Sky Sports NFL", "Sky Sports Main Event"],
  nhl: ["Premier Sports 2"],
};

export function rights(g: Game): string[] {
  return RIGHTS[g.league] ?? [];
}

/** The name of Sky's football channel a playlist channel's name is ("UK: TNT Sports 1 FHD"), or null. */
export function skyChannel(playlistName: string): string | null {
  const k = channelKey(playlistName);
  if (!k) return null;
  return FOOTBALL.find(([, n]) => channelKey(n) === k)?.[1] ?? null;
}

// ---- both ways -----------------------------------------------------------------------------------------------------

export interface MatchInput {
  channels: ChannelLike[];
  nowNext: NowNext;
  favourites?: string[];
  /** Sky guide's British channels a game is live on (sky.ts), by game id; absent when not read. */
  onSky?: Map<string, string[]>;
  /** Where the channel's name is indexed by channelKey (made once for many games). */
  byKey?: Map<string, ChannelLike[]>;
  at?: number;
}

export function keyIndex(channels: ChannelLike[]): Map<string, ChannelLike[]> {
  const m = new Map<string, ChannelLike[]>();
  for (const c of channels) {
    const k = channelKey(c.name);
    if (!k) continue;
    const l = m.get(k);
    if (l) l.push(c);
    else m.set(k, [c]);
  }
  return m;
}

/** The programme on a channel at t, from now/next. */
function programmeAt(nn: NowNext, key: string, t: number): Programme | null {
  const pair = nn[key];
  if (!pair) return null;
  for (const p of pair) if (p && p.start <= t && p.stop > t) return p;
  return null;
}

/** Every channel showing g, best first (Matching.rows): named for it, in the guide, its broadcasters (4K and HD). */
export function channelsFor(g: Game, m: MatchInput): GameChannel[] {
  const at = m.at ?? Date.now();
  const fav = new Set(m.favourites ?? []);
  const rows = new Map<string, GameChannel>();
  const clubs = clubsOf(g);
  const add = (c: ChannelLike, why: string, score: number): GameChannel => {
    let r = rows.get(c.key);
    if (!r) {
      const u = uhd(c.name);
      r = { key: c.key, name: tidy(c.name), logo: c.logo, why, uhd: u, english: english(c.name + " " + c.group), score: (fav.has(c.key) ? 2 : 0) + (u ? 1 : 0) };
      rows.set(c.key, r);
    }
    r.score += score;
    return r;
  };
  // the playlists' event channels named for the game ("EPL 03: Arsenal v Chelsea 15:00"): the surest of all
  let named = 0;
  for (const c of m.channels) {
    if (named >= 12) break;
    if (!namesBoth(words(c.name), clubs)) continue;
    add(c, "Named for this game", 5);
    named++;
  }
  // the channels with the game in their guide now (or starting within the hour, a guide out by an hour)
  let guided = 0;
  for (const c of m.channels) {
    if (guided >= 24) break;
    const p = programmeAt(m.nowNext, c.key, at) ?? programmeAt(m.nowNext, c.key, Math.max(at, g.kickoff) + 5 * 60_000);
    if (!p) continue;
    const w = words(p.title + " " + p.desc);
    if (!namesBoth(w, clubs)) continue;
    add(c, "In the guide: " + p.title, 4);
    guided++;
  }
  // the broadcasters: the British channel Sky's guide has it on, ESPN's own names, the competition's
  const onSky = m.onSky?.get(g.id) ?? [];
  const names = [...onSky.slice(0, 1), ...g.broadcasts, ...rights(g)].filter((n, i, a) => n && a.indexOf(n) === i);
  const idx = m.byKey ?? keyIndex(m.channels);
  for (const name of names) {
    const same = idx.get(channelKey(name)) ?? [];
    // its best HD one and its best 4K one, English first
    const best: Array<ChannelLike | null> = [null, null];
    const bestScore = [-1, -1];
    for (const c of same) {
      const t = uhd(c.name) ? 1 : 0;
      const s = english(c.name + " " + c.group) * 10 + quality(c.name);
      if (s > bestScore[t]) {
        bestScore[t] = s;
        best[t] = c;
      }
    }
    for (const t of [1, 0]) {
      const c = best[t];
      if (!c) continue;
      const r = add(c, t === 1 ? "In 4K" : onSky.includes(name) ? "Live on " + name : "Listed for this game", 3);
      if (t === 1) r.uhd = true;
    }
  }
  const out = [...rows.values()];
  // English before not known before another language, then how sure; a broadcaster's 4K before its HD one
  out.sort((a, b) => b.english * 30 + b.score - (a.english * 30 + a.score));
  return out;
}

/** The game a channel shows at, among games (Matching.gameOn), with why (the match log). */
export function gameOn(c: ChannelLike, games: Game[], m: MatchInput): { game: Game | null; why: string } {
  const at = m.at ?? Date.now();
  const why: string[] = [];
  const near = games.filter((g) => g.state === "in" || (g.state === "pre" && g.kickoff - at < 3 * 3600_000 && g.kickoff - at > -3600_000) || (g.state === "post" && at - g.kickoff < 3 * 3600_000));
  if (!near.length) return { game: null, why: "no games live or kicking off soon" };
  const cw = words(c.name);
  for (const g of near) if (namesBoth(cw, clubsOf(g))) return { game: g, why: "found by the channel's name" };
  why.push("name: names no game's two clubs");
  const p = programmeAt(m.nowNext, c.key, at);
  if (p) {
    const w = words(p.title + " " + p.desc);
    const hits = near.filter((g) => namesBoth(w, clubsOf(g)));
    if (hits.length) return { game: best(hits, at), why: `found by the guide: "${p.title}"` };
    why.push(`guide: "${p.title}" names no game`);
  } else why.push("guide: nothing on now");
  const next = m.nowNext[c.key]?.[1];
  if (next && next.start > at && next.start - at <= 3600_000) {
    const hits = near.filter((g) => namesBoth(words(next.title + " " + next.desc), clubsOf(g)) && g.kickoff <= next.start);
    if (hits.length) return { game: best(hits, at), why: `found by the guide's next programme "${next.title}" (the guide is out by up to an hour)` };
  }
  const sky = skyChannel(c.name);
  if (!sky) {
    why.push("broadcaster: not one of Sky's guide's football channels");
    return { game: null, why: why.join("; ") };
  }
  if (english(c.name + " " + c.group) === 0) return { game: null, why: why.concat(`broadcaster: ${sky}, but another country's channel`).join("; ") };
  if (p && looksLikeFixture(p.title)) return { game: null, why: why.concat(`broadcaster: ${sky}, but its guide shows another fixture`).join("; ") };
  const on = near.filter((g) => (m.onSky?.get(g.id) ?? []).includes(sky));
  if (on.length) return { game: best(on, at), why: `found by Sky's guide: live on ${sky}` };
  return { game: null, why: why.concat(`broadcaster: ${sky}, Sky's guide lists none of these games on it`).join("; ") };
}

/** Of games on one channel, the one live, else the nearer kick-off (Matching.better). */
function best(gs: Game[], at: number): Game {
  return gs.reduce((a, b) => {
    if ((a.state === "in") !== (b.state === "in")) return a.state === "in" ? a : b;
    return Math.abs(a.kickoff - at) <= Math.abs(b.kickoff - at) ? a : b;
  });
}
