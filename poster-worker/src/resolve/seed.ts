/**
 * seed-kits: writes ESPN's team colours into kits/<season>.json as defaults (home = color, away = alternateColor).
 * Entries already in the file are kept unless --force, so hand edits survive. No kit is described beyond its colours.
 */
import { existsSync, readFileSync } from "node:fs";
import { join } from "node:path";
import { normalizeHex } from "../color/lab.js";
import { str, seasonLabel, teamRefFrom } from "../sources/espnParse.js";
import type { EspnClient } from "../sources/espn.js";
import { atomicWrite } from "../store/storage.js";
import type { Logger } from "../types.js";
import { findCompetition } from "./competitions.js";
import { seasonSlug, teamKey, type KitRegistryEntry } from "./kits.js";

export const SEED_ABOUT =
  "Season kit registry: teamKey (<sport>/<ESPN team id>) -> home/away/third colours. Seeded from ESPN's team colours " +
  "(home = color, away = alternateColor) by `npm run posters -- seed-kits`; edit any entry by hand (it is kept on the " +
  "next seed). Optional per kit: secondaryHex, colorName, manufacturer, description. Without a description the worker " +
  "says '<colour> kit with <trim> trim'. Kit words go to the manifest only, never into an image prompt.";

export interface SeedOptions {
  espn: EspnClient;
  leagues: string[];
  kitDir: string;
  force?: boolean;
  now?: Date;
  log: Logger;
}

export async function seedKits(o: SeedOptions): Promise<{ paths: string[]; added: number; kept: number; updated: number }> {
  const now = o.now ?? new Date();
  let path = "";
  const paths: string[] = [];
  let file: Record<string, unknown> = {};
  let added = 0;
  let kept = 0;
  let updated = 0;
  for (const code of o.leagues) {
    const comp = findCompetition(code);
    if (!comp || !["soccer", "basketball", "football"].includes(comp.sportPath)) {
      o.log.warn(`seed-kits: ${code} is not a team competition, skipped`);
      continue;
    }
    const board = await o.espn.scoreboard(comp.sportPath, comp.league, now, now);
    const season = seasonLabel(board.league?.season?.displayName, board.league?.season?.year);
    const target = join(o.kitDir, `${seasonSlug(season)}.json`);
    if (target !== path) {
      if (path) await atomicWrite(path, serialize(file));
      path = target;
      if (!paths.includes(target)) paths.push(target);
      file = existsSync(target) ? (JSON.parse(readFileSync(target, "utf8")) as Record<string, unknown>) : {};
    }
    const teams = (await o.espn.teams(comp.sportPath, comp.league))?.sports?.[0]?.leagues?.[0]?.teams ?? [];
    for (const t of teams) {
      const ref = teamRefFrom(t?.team);
      const home = normalizeHex(ref.color);
      if (!ref.id || !home) continue;
      const alt = normalizeHex(ref.alternateColor);
      const key = teamKey(comp.sportKey, ref.id);
      const entry: KitRegistryEntry = {
        name: ref.name || str(t?.team?.name),
        source: "espn team colours",
        home: alt && alt !== home ? { primaryHex: home, secondaryHex: alt } : { primaryHex: home },
        ...(alt && alt !== home ? { away: { primaryHex: alt, secondaryHex: home } } : {}),
      };
      if (file[key] && !o.force) {
        kept++;
        continue;
      }
      if (file[key]) updated++;
      else added++;
      file[key] = entry;
    }
  }
  if (path) await atomicWrite(path, serialize(file));
  return { paths, added, kept, updated };
}

function serialize(file: Record<string, unknown>): string {
  const out: Record<string, unknown> = { _about: SEED_ABOUT };
  for (const k of Object.keys(file).filter((k) => k !== "_about").sort()) out[k] = file[k];
  return `${JSON.stringify(out, null, 2)}\n`;
}
