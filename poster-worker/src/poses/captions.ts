/**
 * Which ESPN photos may stand for an athlete. Identity comes ONLY from ESPN's own data: the athlete's ESPN
 * headshot, or a news photo whose caption names him first (as his club's player, in team sports). Faces are
 * never matched. Only ESPN-hosted, un-watermarked editorial images from this season are used; if unsure, skip.
 */
import type { SportType } from "../types.js";

const ESPN_IMAGE = /^https:\/\/a[1-4]?\.espncdn\.com\//;
const NEWS_PHOTO = /^https:\/\/a[1-4]?\.espncdn\.com\/photo\/(\d{4})\/(\d{2})(\d{2})\/[^?#]+\.(?:jpe?g|png|webp)$/i;
const HEADSHOT = /^https:\/\/a[1-4]?\.espncdn\.com\/i\/headshots\/[a-z0-9_/-]+\.(?:png|jpe?g|webp)$/i;
/** Anything that hints at a stock or watermarked preview: never fetched, never "cleaned". */
const WATERMARK_HINT = /getty(?:images)?\.|watermark|\/comp\/|istock|shutterstock|alamy|imago-images|dreamstime|123rf/i;

export type PhotoUrlVerdict = { ok: true; kind: "headshot" | "news"; date?: string } | { ok: false; reason: string };

export function checkPhotoUrl(url: string): PhotoUrlVerdict {
  if (WATERMARK_HINT.test(url)) return { ok: false, reason: "watermark or stock host" };
  if (!ESPN_IMAGE.test(url)) return { ok: false, reason: "not an ESPN image host" };
  if (HEADSHOT.test(url)) return { ok: true, kind: "headshot" };
  const m = NEWS_PHOTO.exec(url);
  if (m) return { ok: true, kind: "news", date: `${m[1]}-${m[2]}-${m[3]}` };
  return { ok: false, reason: "not an ESPN photo or headshot path" };
}

/** The first day photos count as "this season" for a sport (photos older than this are skipped). */
export function seasonPhotoSince(sport: SportType, season: string, now: Date): string {
  const year = Number(/^(\d{4})/.exec(season)?.[1] ?? now.getUTCFullYear());
  switch (sport) {
    case "FOOTBALL":
    case "NBA":
    case "NFL":
      return `${year}-07-01`;
    case "F1":
    case "TENNIS":
      return `${year}-01-01`;
    default: {
      const d = new Date(now.getTime() - 365 * 86_400_000);
      return d.toISOString().slice(0, 10);
    }
  }
}

const TRANSLIT: Record<string, string> = {
  Ø: "O", ø: "o", Æ: "AE", æ: "ae", ß: "ss", Ł: "L", ł: "l", Đ: "D", đ: "d", Þ: "Th", þ: "th", ð: "d", ı: "i",
  Œ: "OE", œ: "oe", "\u2019": "'", "\u2018": "'", "\u00a0": " ",
};

/** ASCII-folded, single-spaced text (case kept: proper names are matched case-sensitively). */
export function foldText(s: string): string {
  return s
    .replace(/[ØøÆæßŁłĐđÞþðıŒœ\u2019\u2018\u00a0]/g, (c) => TRANSLIT[c] ?? c)
    .normalize("NFKD")
    .replace(/[\u0300-\u036f]/g, "")
    .replace(/[^\x20-\x7e]/g, "")
    .replace(/\s+/g, " ")
    .trim();
}

const escapeRe = (s: string) => s.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
const DATELINE = /^[A-Z][A-Z .,'\-]+ - [A-Z]+\.? \d{1,2}(?:, \d{4})?:\s+/;
const SIZE_TAG = /\s*\[\d+x\d+\]\s*$/;
const STOP = new Set(["and", "with", "as", "by", "of", "v", "vs", "against", "during", "after", "before", "between", "on", "in", "at", "for", "from", "to", "&"]);
const TEAMMATES = /\bteam-?mates?\b/i;

export interface CaptionPeople {
  /** The athlete's name as ESPN writes it (full and display names). */
  names: string[];
  /** His club in team sports (display names, short names); empty for F1, fighters and tennis players. */
  clubs: string[];
  /** Everybody else we know in this event (both squads, coaches, opponents): a caption naming them is a group photo. */
  others: string[];
}

/** Words that may stand between a club and the player's name: positions and roles, never people or crowds. */
const POSITION_WORDS = new Set(
  (
    "forward guard center centre midfielder midfield defender goalkeeper keeper striker winger wing captain back " +
    "fullback quarterback receiver wide running tight end linebacker cornerback safety tackle lineman kicker punter " +
    "rookie star superstar player playmaker point shooting small power attacker attacking defensive offensive " +
    "holding veteran new signing loanee teenager youngster academy graduate international number no left right"
  ).split(" "),
);

/**
 * "<Club>'s Portuguese midfielder #07 <Name>": only positions, jersey numbers and single capitalised words
 * (a nationality) between club and name; two capitalised words in a row would be another person's name.
 */
export function descriptorsOnly(words: string[]): boolean {
  let prevCap = false;
  for (const w of words) {
    if (/^(?:#|no\.?)?\d{1,2}$/i.test(w) || /^no\.$/i.test(w)) {
      prevCap = false;
      continue;
    }
    if (STOP.has(w.toLowerCase())) return false;
    if (/^[A-Z][a-z]+(?:-[A-Za-z]+)?$/.test(w) && !POSITION_WORDS.has(w.toLowerCase())) {
      if (prevCap) return false;
      prevCap = true;
      continue;
    }
    if (!w.toLowerCase().split("-").every((part) => POSITION_WORDS.has(part))) return false;
    prevCap = false;
  }
  return true;
}

function clean(text: string): string {
  return foldText(text).replace(SIZE_TAG, "").replace(DATELINE, "").trim();
}

/** True when the caption is about a group (team-mates, or any other known person named). */
export function namesSomebodyElse(text: string, people: CaptionPeople): boolean {
  const t = clean(text);
  if (TEAMMATES.test(t)) return true;
  const own = new Set(people.names.map(foldText).flatMap((n) => n.split(" ")));
  for (const other of people.others) {
    const full = foldText(other);
    if (!full || people.names.some((n) => foldText(n) === full)) continue;
    if (new RegExp(`\\b${escapeRe(full)}\\b`).test(t)) return true;
    const last = full.split(" ").pop() ?? "";
    if (last.length >= 4 && !own.has(last) && new RegExp(`\\b${escapeRe(last)}\\b`).test(t)) return true;
  }
  return false;
}

/** The caption starts by naming the athlete (as his club's player when clubs are given). */
export function namesAthleteFirst(text: string, people: CaptionPeople): boolean {
  const t = clean(text);
  const clubs = people.clubs.map(foldText).filter(Boolean).map(escapeRe).join("|");
  for (const raw of people.names) {
    const name = foldText(raw);
    if (name.split(" ").length < 1 || name.length < 3) continue;
    const n = escapeRe(name);
    // "<Name> of <Club> ...", "<Name> #10 of the <Club>", "<Name> centre-forward of <Club>", "<Name> (<Club>)"
    const head = new RegExp(`^${n}\\b(.*)$`, "i").exec(t);
    if (head) {
      const rest = head[1] ?? "";
      if (!clubs) return /^(?:\s|$|,|\s+of\s+[A-Z])/.test(rest) && !/^\s*(?:and|&)\s/i.test(rest);
      if (new RegExp(`^\\s*(?:#\\d{1,2}\\s+)?(?:[a-z][a-z\\-]*\\s+){0,2}of\\s+(?:the\\s+)?(?:${clubs})\\b`).test(rest)) return true;
      if (new RegExp(`^\\s*\\((?:${clubs})\\)`).test(rest)) return true;
      continue;
    }
    // "<Club>'s <Name>", "<Club>'s Portuguese midfielder #07 <Name>", "<Club> guard <Name> (77)"
    if (clubs) {
      const m = new RegExp(`^(?:the\\s+)?(?:${clubs})(?:'s|')?\\s+((?:\\S+\\s+){0,4}?)${n}\\b`, "i").exec(t);
      if (m) {
        if (descriptorsOnly((m[1] ?? "").trim().split(/\s+/).filter(Boolean))) return true;
      }
    }
  }
  return false;
}

export interface ImageCaption {
  url: string;
  alt?: string;
  caption?: string;
  name?: string;
  credit?: string;
}

export type CaptionVerdict = { ok: true; date: string; text: string } | { ok: false; reason: string };

/** A news photo counts for the athlete only when every rule passes. */
export function judgeNewsPhoto(img: ImageCaption, people: CaptionPeople, since: string): CaptionVerdict {
  const u = checkPhotoUrl(img.url);
  if (!u.ok) return u;
  if (u.kind !== "news" || !u.date) return { ok: false, reason: "not a news photo" };
  if (u.date < since) return { ok: false, reason: `photo from ${u.date}, before ${since}` };
  if (img.credit && WATERMARK_HINT.test(img.credit) && /comp|preview|watermark/i.test(img.credit)) {
    return { ok: false, reason: "credit marks a preview" };
  }
  const texts = [img.alt, img.caption, img.name].filter((x): x is string => !!x && x.trim().length > 0);
  if (texts.length === 0) return { ok: false, reason: "no caption" };
  if (texts.some((x) => namesSomebodyElse(x, people))) return { ok: false, reason: "caption names somebody else too" };
  const hit = texts.find((x) => namesAthleteFirst(x, people));
  if (!hit) return { ok: false, reason: "caption does not name him first as his club's player" };
  return { ok: true, date: u.date, text: clean(hit) };
}
