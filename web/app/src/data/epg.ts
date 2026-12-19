/** The guide grid's programmes, asked of the server for the channels on screen and kept for the session. */

import type { Programme } from "../../../shared/types";
import { api } from "./api";
import { store } from "./store";

/** The guide read on the server when the cache was filled: a newer one empties it. */
let generation = 0;
const cache = new Map<string, { from: number; to: number; list: Programme[] }>();

/** Each key's programmes between from and to (those already held are not asked for again). */
export async function programmes(keys: string[], from: number, to: number): Promise<Map<string, Programme[]>> {
  const g = store.status?.guide.fetchedAt ?? 0;
  if (g !== generation) {
    cache.clear();
    generation = g;
  }
  const missing = keys.filter((k) => {
    const c = cache.get(k);
    return !c || c.from > from || c.to < to;
  });
  if (missing.length) {
    const wideFrom = from - 3 * 3600_000;
    const wideTo = to + 12 * 3600_000;
    const r = await api.epg(missing, wideFrom, wideTo);
    for (const k of missing) cache.set(k, { from: wideFrom, to: wideTo, list: r.programmes[k] ?? [] });
  }
  const out = new Map<string, Programme[]>();
  for (const k of keys) out.set(k, (cache.get(k)?.list ?? []).filter((p) => p.stop > from && p.start < to));
  return out;
}

export function forgetGuide(): void {
  cache.clear();
}
