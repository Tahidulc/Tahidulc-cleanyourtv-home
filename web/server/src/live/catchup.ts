/**
 * Catch-up, as the TV app's engine/Catchup.java: a past programme, or the one on now from its start, played from the
 * provider's own archive where a channel has one: an Xtream Codes stream marked tv_archive, or an M3U entry with
 * catchup, catchup-days and catchup-source. The archive's address is made here from the channel's live address, which
 * holds the login: it never leaves the server and is never logged.
 *
 * Kinds: default (catchup-source is the whole address), append (added to the live address), shift (utc and lutc
 * added), flussonic (the live address's name given the start and length) and xc (Xtream's /timeshift/). The template's
 * fields: {utc} ${start} {start} the start, {utcend} ${end} {end} the end, {lutc} ${now} {now} ${timestamp} now (Unix
 * seconds); {duration} and {offset} (seconds, {duration:60} divided); {Y} {m} {d} {H} {M} {S} the start in UTC, and
 * {start:Y-m-d:H-M} (or end, now) in a format of those letters. An Xtream server reads its archive's start in its own
 * time zone (server_info.timezone), to the minute.
 */

export const MOST_DAYS = 31;
const DAY = 86_400_000;

const XTREAM = /^(https?:\/\/[^/?#]+)\/(?:live\/)?([^/?#]+)\/([^/?#]+)\/(\d+)(?:\.([A-Za-z0-9]+))?$/;
const FIELD = /\$?\{([A-Za-z-]+)(?::([^}]*))?\}/g;

/** An M3U catchup attribute tidied: default, append, shift, flussonic, xc, or "" for none. */
export function kind(attr: string): string {
  const a = (attr ?? "").trim().toLowerCase();
  if (a === "shift" || a === "timeshift") return "shift";
  if (["flussonic", "flussonic-hls", "flussonic-ts", "fs"].includes(a)) return "flussonic";
  return ["default", "append", "xc"].includes(a) ? a : "";
}

/**
 * A channel's archive kind from what its playlist said: its kind when it names one with what it needs, a source
 * without a kind the default kind, days without either an Xtream archive when the live address is Xtream's, else shift.
 */
export function channelKind(catchup: string, source: string, live: string): string {
  let k = kind(catchup);
  if (k === "default" && !source) k = "";
  if (k === "xc" && !xtreamParts(live)) k = "";
  if (k) return k;
  if (source) return "default";
  return xtreamParts(live) ? "xc" : "shift";
}

/** Whether a programme starting at start is in an archive of this many days now (started, not too old). */
export function inArchive(days: number, start: number, now: number): boolean {
  return days > 0 && start < now && start >= now - Math.min(days, MOST_DAYS) * DAY;
}

/** How far to ask the archive for from start: past the programme's end (or half an hour), at most four hours. */
export function requestEnd(start: number, programmeEnd: number): number {
  return Math.min(Math.max(programmeEnd, start + 30 * 60_000) + 5 * 60_000, start + 4 * 3600_000);
}

/** An Xtream live address's parts {base, user, pass, id, ext}, or null. */
export function xtreamParts(live: string): { base: string; user: string; pass: string; id: string; ext: string } | null {
  const m = XTREAM.exec((live ?? "").trim());
  return m ? { base: m[1], user: m[2], pass: m[3], id: m[4], ext: m[5] ?? "" } : null;
}

/** An archive's start as Xtream servers read it: yyyy-MM-dd:HH-mm in the server's time zone (UTC when unknown). */
export function xtreamStart(ms: number, zone: string): string {
  let parts: Intl.DateTimeFormatPart[];
  try {
    parts = new Intl.DateTimeFormat("en-GB", {
      timeZone: zone || "UTC",
      year: "numeric",
      month: "2-digit",
      day: "2-digit",
      hour: "2-digit",
      minute: "2-digit",
      hourCycle: "h23",
    }).formatToParts(ms);
  } catch {
    return xtreamStart(ms, "UTC");
  }
  const p = (t: string) => parts.find((x) => x.type === t)?.value ?? "00";
  return `${p("year")}-${p("month")}-${p("day")}:${p("hour")}-${p("minute")}`;
}

export function minutes(start: number, end: number): number {
  return Math.max(1, Math.ceil((end - start) / 60_000));
}

export function xtream(live: string, start: number, mins: number, zone: string): string | null {
  const p = xtreamParts(live);
  if (!p) return null;
  const ext = p.ext.toLowerCase() === "m3u8" ? "m3u8" : "ts";
  return `${p.base}/timeshift/${p.user}/${p.pass}/${mins}/${xtreamStart(start, zone)}/${p.id}.${ext}`;
}

const pad = (n: number, w = 2) => String(n).padStart(w, "0");

/** A time in UTC in a format of Y m d H M S; other characters as they are. */
export function format(ms: number, fmt: string): string {
  const t = new Date(ms);
  let out = "";
  for (const ch of fmt) {
    switch (ch) {
      case "Y": out += pad(t.getUTCFullYear(), 4); break;
      case "m": out += pad(t.getUTCMonth() + 1); break;
      case "d": out += pad(t.getUTCDate()); break;
      case "H": out += pad(t.getUTCHours()); break;
      case "M": out += pad(t.getUTCMinutes()); break;
      case "S": out += pad(t.getUTCSeconds()); break;
      default: out += ch;
    }
  }
  return out;
}

/** A catch-up template's fields filled in; fields it doesn't know are left as they are. */
export function fill(template: string, start: number, end: number, now: number): string {
  const s = Math.floor(start / 1000), e = Math.floor(end / 1000), n = Math.floor(now / 1000);
  const divided = (sec: number, by?: string) => {
    const d = Number(by);
    return Number.isInteger(d) && d > 0 ? Math.floor(sec / d) : sec;
  };
  return (template ?? "").replace(FIELD, (all, rawName: string, arg?: string) => {
    const name = rawName.toLowerCase();
    const formatted = !!arg && !/^\d+$/.test(arg);
    switch (name) {
      case "utc":
      case "start":
        return formatted ? format(start, arg!) : String(s);
      case "utcend":
      case "end":
        return formatted ? format(end, arg!) : String(e);
      case "lutc":
      case "now":
      case "timestamp":
        return formatted ? format(now, arg!) : String(n);
      case "duration":
        return String(divided(e - s, arg));
      case "offset":
        return String(divided(n - s, arg));
      case "y":
      case "m":
      case "d":
      case "h":
      case "s":
        return format(start, rawName);
      case "catchup-id":
        return "";
      default:
        return all;
    }
  });
}

/** A Flussonic live address made into its archive's. */
export function flussonic(live: string, start: number, end: number): string {
  const s = Math.floor(start / 1000), len = Math.max(1, Math.floor((end - start) / 1000));
  const h = /^(.*\/)([^/?#]+)\.m3u8(\?.*)?$/.exec(live);
  if (h) return `${h[1]}${h[2]}-${s}-${len}.m3u8${h[3] ?? ""}`;
  const t = /^(.*\/)mpegts(\?.*)?$/.exec(live);
  if (t) return `${t[1]}timeshift_abs-${s}.ts${t[2] ?? ""}`;
  const q = live.indexOf("?");
  const path = q < 0 ? live : live.slice(0, q);
  return (path.endsWith("/") ? path : path + "/") + `timeshift_abs-${s}.ts` + (q < 0 ? "" : live.slice(q));
}

/** The archive address of a programme from start to end, by the channel's kind (null: none). */
export function url(k: string, source: string, live: string, zone: string, start: number, end: number, now: number): string | null {
  if (!k || !live) return null;
  switch (k) {
    case "xc":
      return xtream(live, start, minutes(start, end), zone);
    case "default":
      return source ? fill(source, start, end, now) : null;
    case "append": {
      let s = fill(source, start, end, now);
      if (!s) return null;
      if (s.startsWith("?") && live.includes("?")) s = "&" + s.slice(1);
      return live + s;
    }
    case "shift":
      return `${live}${live.includes("?") ? "&" : "?"}utc=${Math.floor(start / 1000)}&lutc=${Math.floor(now / 1000)}`;
    case "flussonic":
      return flussonic(live, start, end);
    default:
      return null;
  }
}
