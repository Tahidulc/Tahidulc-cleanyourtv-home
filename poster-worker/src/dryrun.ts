/**
 * The offline dry run: a fixture bundle (ESPN-shaped responses recorded by URL, plus the time "now" and the kit
 * registries to use) goes through the real resolver and compiler with a fetch that never touches the network.
 * Output: the compiled context, the athletes per theme and every prompt, as stable JSON.
 */
import { mkdir, readFile, writeFile } from "node:fs/promises";
import { basename, join } from "node:path";
import { fixtureCacheKey, popupCacheKey } from "./manifest.js";
import { compilePrompt, PROMPT_VERSION } from "./prompt/compiler.js";
import { resolveAthletes, resolveTrophyPopup } from "./resolve/athletes.js";
import { findCompetition } from "./resolve/competitions.js";
import { DynamicFixtureResolver, type ResolvedFixture } from "./resolve/fixtures.js";
import { FixtureKitResolver, type CornerRegistry, type F1Registry, type KitRegistry, type TennisRegistry } from "./resolve/kits.js";
import { EspnClient, recordedFetch } from "./sources/espn.js";
import { fixtureThemesFor } from "./themes.js";
import type { CompiledPrompt, Logger, PosterTheme, ResolvedAthlete, ResolvedFixtureArtContext } from "./types.js";
import { silentLogger } from "./types.js";

export interface FixtureBundle {
  _about?: string;
  name: string;
  /** The moment the run pretends it is (ISO). */
  now: string;
  /** Competition code (PL, UCL, NBA, F1...). */
  competition: string;
  hours?: number;
  /** Season kit registry for this bundle only (the kits/ folder is not read, so the output stays stable). */
  kits?: KitRegistry;
  f1?: F1Registry;
  corners?: CornerRegistry;
  tennis?: TennisRegistry;
  venues?: Record<string, string>;
  /** Also resolve the competition's goal pop-up (football). */
  goalPopup?: boolean;
  /** URL -> JSON body. */
  responses: Record<string, unknown>;
}

export interface DryRunTheme {
  theme: PosterTheme;
  aspectRatio: CompiledPrompt["aspectRatio"];
  cacheKey: string;
  athletes: { sideA: string[]; sideB: string[] };
  prompt: string;
  negative: string;
  zones: CompiledPrompt["zones"];
  referenceImages: string[];
}

export interface DryRunFixture {
  fixtureId: string;
  competition: string;
  state: string;
  context: ResolvedFixtureArtContext;
  kitDecision: { deltaE: number; homeVsAwayHome: number; reason: string };
  themes: DryRunTheme[];
  goalPopup?: {
    cacheKey: string;
    clubs: string[];
    athletes: Array<Pick<ResolvedAthlete, "id" | "fullName" | "teamId" | "teamName" | "role">>;
    prompt: string;
    aspectRatio: CompiledPrompt["aspectRatio"];
  };
}

export interface DryRunOutput {
  _about: string;
  bundle: string;
  promptVersion: string;
  now: string;
  fixtures: DryRunFixture[];
}

const round = (n: number) => Math.round(n * 100) / 100;

function names(list: ResolvedAthlete[]): string[] {
  return list.map((a) => `${a.id} ${a.role}`);
}

export async function runBundle(bundle: FixtureBundle, log: Logger = silentLogger): Promise<DryRunOutput> {
  const comp = findCompetition(bundle.competition);
  if (!comp) throw new Error(`${bundle.name}: unknown competition ${bundle.competition}`);
  const now = new Date(bundle.now);
  if (!Number.isFinite(now.getTime())) throw new Error(`${bundle.name}: bad "now"`);
  const espn = new EspnClient({ fetch: recordedFetch(bundle.responses), log, tries: 1, sleep: async () => undefined });
  const kitCache = new Map<string, FixtureKitResolver>();
  const resolver = new DynamicFixtureResolver({
    espn,
    now: () => now,
    log,
    ...(bundle.venues ? { venues: bundle.venues } : {}),
    kitsFor: (season) => {
      let k = kitCache.get(season);
      if (!k) {
        k = new FixtureKitResolver({
          season,
          ...(bundle.kits ? { registry: bundle.kits } : {}),
          ...(bundle.f1 ? { f1: bundle.f1 } : {}),
          ...(bundle.corners ? { corners: bundle.corners } : {}),
          ...(bundle.tennis ? { tennis: bundle.tennis } : {}),
        });
        kitCache.set(season, k);
      }
      return k;
    },
  });
  const fixtures: ResolvedFixture[] = await resolver.upcoming({ hours: bundle.hours ?? 72, competitions: [comp] });
  const out: DryRunFixture[] = [];
  for (const f of fixtures) {
    const ctx = f.context;
    const themes: DryRunTheme[] = fixtureThemesFor(ctx.sport).map((theme) => {
      const sel = resolveAthletes({ sport: ctx.sport, pools: f.pools }, theme);
      const compiled = compilePrompt(theme, ctx);
      return {
        theme,
        aspectRatio: compiled.aspectRatio,
        cacheKey: fixtureCacheKey(ctx, theme, [...sel.sideA, ...sel.sideB].map((a) => a.id)),
        athletes: { sideA: names(sel.sideA), sideB: names(sel.sideB) },
        prompt: compiled.prompt,
        negative: compiled.negative,
        zones: compiled.zones,
        referenceImages: compiled.referenceImages,
      };
    });
    const entry: DryRunFixture = {
      fixtureId: ctx.fixtureId,
      competition: comp.code,
      state: f.state,
      context: ctx,
      kitDecision: { deltaE: round(f.kitDecision.deltaE), homeVsAwayHome: round(f.kitDecision.homeVsAwayHome), reason: f.kitDecision.reason },
      themes,
    };
    if (bundle.goalPopup && comp.sport === "FOOTBALL") {
      const clubs = await resolver.competitionClubs(comp, { limit: 6, prefer: [ctx.sideA.id, ctx.sideB.id] });
      const popup = resolveTrophyPopup(comp.sport, clubs, [f.pools.sideA, f.pools.sideB]);
      const compiled = compilePrompt("SCOREBOARD_TROPHY_GOAL_POPUP", ctx);
      entry.goalPopup = {
        cacheKey: popupCacheKey(ctx.season, ctx.sport, ctx.competitionId, popup.clubs),
        clubs: popup.clubs,
        athletes: popup.athletes.map((a) => ({ id: a.id, fullName: a.fullName, teamId: a.teamId, teamName: a.teamName, role: a.role })),
        prompt: compiled.prompt,
        aspectRatio: compiled.aspectRatio,
      };
    }
    out.push(entry);
  }
  return {
    _about:
      "Offline dry run of a test fixture bundle (npm run posters -- dry-run --input=test/fixtures/*.json). Athlete names are fictional test data; prompts never contain them.",
    bundle: bundle.name,
    promptVersion: PROMPT_VERSION,
    now: bundle.now,
    fixtures: out,
  };
}

export async function loadBundle(path: string): Promise<FixtureBundle> {
  const b = JSON.parse(await readFile(path, "utf8")) as FixtureBundle;
  if (!b || typeof b !== "object" || !b.responses || !b.now || !b.competition) throw new Error(`${path}: not a fixture bundle`);
  b.name ||= basename(path).replace(/\.json$/i, "");
  return b;
}

export function serializeDryRun(o: DryRunOutput): string {
  return `${JSON.stringify(o, null, 2)}\n`;
}

/** Runs every bundle and writes <outDir>/<bundle>.json; returns the outputs. */
export async function dryRun(paths: string[], outDir: string, log: Logger = silentLogger): Promise<DryRunOutput[]> {
  await mkdir(outDir, { recursive: true });
  const outs: DryRunOutput[] = [];
  for (const p of [...paths].sort()) {
    const bundle = await loadBundle(p);
    const o = await runBundle(bundle, log);
    await writeFile(join(outDir, `${bundle.name}.json`), serializeDryRun(o));
    outs.push(o);
  }
  return outs;
}
