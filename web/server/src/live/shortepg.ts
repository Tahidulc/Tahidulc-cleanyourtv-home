/**
 * What is on an Xtream channel now and next, from the server itself (player_api.php's get_short_epg), for a channel the
 * guide says nothing about or has no description for (the TV app's engine/ShortEpg.java). Asked only for the channel
 * the family is looking at, at most every 20 minutes a channel, and kept in memory; the address holds the login and is
 * never shown or logged.
 */

import type { Programme } from "../../../shared/types";
import type { Channel } from "../sources/m3u";
import * as up from "../upstream";
import { xtreamParts } from "./catchup";

const ASK_AGAIN_MS = 20 * 60_000;
const MOST_KEPT = 64;
const kept = new Map<string, { at: number; list: Programme[] }>();

function b64(s: unknown): string {
  if (typeof s !== "string" || !s) return "";
  try {
    return Buffer.from(s, "base64").toString("utf8").trim();
  } catch {
    return "";
  }
}

/** get_short_epg's listings as programmes (times in ms). */
export function parseShortEpg(json: unknown): Programme[] {
  const rows = (json as { epg_listings?: unknown[] } | null)?.epg_listings;
  if (!Array.isArray(rows)) return [];
  const out: Programme[] = [];
  for (const r of rows as Array<Record<string, unknown>>) {
    const start = Number(r.start_timestamp) * 1000;
    const stop = Number(r.stop_timestamp) * 1000;
    if (!Number.isFinite(start) || !Number.isFinite(stop) || stop <= start) continue;
    out.push({ start, stop, title: b64(r.title), desc: b64(r.description).slice(0, 360), icon: "", category: "" });
  }
  return out.sort((a, b) => a.start - b.start);
}

export async function shortEpg(c: Channel, now = Date.now()): Promise<Programme[]> {
  const had = kept.get(c.key);
  if (had && now - had.at < ASK_AGAIN_MS) return had.list;
  const x = xtreamParts(c.url);
  if (!x) return [];
  const url = `${x.base}/player_api.php?username=${encodeURIComponent(decodeURIComponent(x.user))}&password=${encodeURIComponent(
    decodeURIComponent(x.pass),
  )}&action=get_short_epg&stream_id=${x.id}&limit=4`;
  const list = parseShortEpg(await up.json(url, { timeoutMs: 10_000, userAgent: c.userAgent, referrer: c.referrer }).catch(() => null));
  kept.set(c.key, { at: now, list });
  if (kept.size > MOST_KEPT) kept.delete(kept.keys().next().value!);
  return list;
}
