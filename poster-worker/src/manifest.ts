/**
 * posters_manifest.json (CONTRACT.md): read, merge, prune and write it. Writes are atomic (LocalStorage writes a
 * temporary file and renames it; an object store replaces the object in one PUT).
 */
import { PROMPT_VERSION } from "./prompt/compiler.js";
import { seasonSlug } from "./resolve/kits.js";
import { CACHE_MANIFEST, type Storage } from "./store/storage.js";
import type { AthletePoses } from "./poses/types.js";
import type { AspectRatio, KitSpec, PosterTheme, ResolvedFixtureArtContext, SportType } from "./types.js";
import { idsHash, sha256Hex } from "./util/hash.js";

export const MANIFEST_KEY = "posters_manifest.json";
export const MANIFEST_VERSION = 1;
export const PRUNE_DAYS = 7;

export interface ManifestTeam {
  id: string;
  name: string;
  abbr: string;
}

export interface ManifestKit {
  kitId: string;
  type: KitSpec["type"];
  primaryHex: string;
  secondaryHex: string;
  colorName: string;
  description: string;
}

export interface ManifestAthlete {
  id: string;
  fullName: string;
  shortName: string;
  role: string;
  jersey?: string;
  position?: string;
  photo?: string;
  poses?: AthletePoses;
}

export interface ManifestTheme {
  tvUrl?: string;
  phoneUrl?: string;
  dominantColorA?: string;
  dominantColorB?: string;
  cacheKey: string;
}

export interface ManifestFixture {
  league: string;
  sport: SportType;
  season: string;
  competition: string;
  kickoff: string;
  generatedAt: string;
  home: ManifestTeam;
  away: ManifestTeam;
  venue: { name: string; city: string };
  resolvedHomeKit: ManifestKit;
  resolvedAwayKit: ManifestKit;
  athletes: { home: ManifestAthlete[]; away: ManifestAthlete[] };
  themes: Partial<Record<PosterTheme, ManifestTheme>>;
}

export interface ManifestPopup extends ManifestTheme {
  season: string;
  sport: SportType;
  generatedAt: string;
  clubs: string[];
  athletes: ManifestAthlete[];
}

export interface Manifest {
  version: number;
  promptVersion: string;
  generatedAt: string;
  fixtures: Record<string, ManifestFixture>;
  competitionGoalPopups: Record<string, ManifestPopup>;
}

export function emptyManifest(now: Date): Manifest {
  return { version: MANIFEST_VERSION, promptVersion: PROMPT_VERSION, generatedAt: iso(now), fixtures: {}, competitionGoalPopups: {} };
}

export function iso(d: Date): string {
  return d.toISOString().replace(/\.\d{3}Z$/, "Z");
}

/** {season}_{theme}_{sport}_{fixtureId}_{homeKitId}_{awayKitId}_{athleteHash}_{promptVersion} */
export function fixtureCacheKey(ctx: ResolvedFixtureArtContext, theme: PosterTheme, athleteIds: readonly string[]): string {
  return [seasonSlug(ctx.season), theme, ctx.sport, ctx.fixtureId, ctx.sideA.kit.kitId, ctx.sideB.kit.kitId, idsHash(athleteIds), PROMPT_VERSION].join("_");
}

/** {season}_SCOREBOARD_TROPHY_GOAL_POPUP_{sport}_{competitionId}_{clubsHash}_{promptVersion} */
export function popupCacheKey(season: string, sport: SportType, competitionId: string, clubIds: readonly string[]): string {
  return [seasonSlug(season), "SCOREBOARD_TROPHY_GOAL_POPUP", sport, competitionId, idsHash(clubIds), PROMPT_VERSION].join("_");
}

/** Plate files are content-addressed: sha256 of provider + model + aspect + compiled prompt. */
export function plateHash(provider: string, model: string, aspect: AspectRatio, prompt: string): string {
  return sha256Hex(`${provider}\n${model}\n${aspect}\n${prompt}`);
}

export function plateKeys(hash: string): { tv: string; phone: string; meta: string } {
  return { tv: `plates/${hash}.tv.webp`, phone: `plates/${hash}.phone.webp`, meta: `plates/${hash}.json` };
}

/** Skip generation when this exact cache key already has its plates. */
export function isFresh(entry: ManifestTheme | undefined, cacheKey: string): boolean {
  return !!entry && entry.cacheKey === cacheKey && !!entry.tvUrl && !!entry.phoneUrl;
}

export async function readManifest(store: Storage, now: Date): Promise<Manifest> {
  const raw = await store.get(MANIFEST_KEY);
  if (!raw) return emptyManifest(now);
  try {
    const m = JSON.parse(raw.toString("utf8")) as Partial<Manifest>;
    if (m.version !== MANIFEST_VERSION) return emptyManifest(now);
    return {
      version: MANIFEST_VERSION,
      promptVersion: PROMPT_VERSION,
      generatedAt: m.generatedAt ?? iso(now),
      fixtures: m.fixtures ?? {},
      competitionGoalPopups: m.competitionGoalPopups ?? {},
    };
  } catch {
    return emptyManifest(now);
  }
}

/** Puts one fixture in, keeping the plates of themes this run did not touch. */
export function mergeFixture(m: Manifest, id: string, next: ManifestFixture): void {
  const prev = m.fixtures[id];
  m.fixtures[id] = { ...next, themes: { ...(prev?.themes ?? {}), ...next.themes } };
}

/** Drops fixtures that kicked off more than `days` ago. Returns the ids removed. */
export function pruneFixtures(m: Manifest, now: Date, days = PRUNE_DAYS): string[] {
  const cutoff = now.getTime() - days * 86_400_000;
  const gone: string[] = [];
  for (const [id, f] of Object.entries(m.fixtures)) {
    const t = Date.parse(f.kickoff);
    if (Number.isFinite(t) && t < cutoff) {
      delete m.fixtures[id];
      gone.push(id);
    }
  }
  return gone.sort();
}

/** Stable JSON: fixtures in kick-off order, then id. */
export function serializeManifest(m: Manifest): string {
  const ids = Object.keys(m.fixtures).sort((a, b) => {
    const fa = m.fixtures[a]!;
    const fb = m.fixtures[b]!;
    return fa.kickoff.localeCompare(fb.kickoff) || a.localeCompare(b);
  });
  const fixtures: Record<string, ManifestFixture> = {};
  for (const id of ids) fixtures[id] = m.fixtures[id]!;
  const popups: Record<string, ManifestPopup> = {};
  for (const k of Object.keys(m.competitionGoalPopups).sort()) popups[k] = m.competitionGoalPopups[k]!;
  return `${JSON.stringify({ ...m, fixtures, competitionGoalPopups: popups }, null, 2)}\n`;
}

export async function writeManifest(store: Storage, m: Manifest, now: Date): Promise<void> {
  m.generatedAt = iso(now);
  await store.put(MANIFEST_KEY, Buffer.from(serializeManifest(m), "utf8"), "application/json", CACHE_MANIFEST);
}
