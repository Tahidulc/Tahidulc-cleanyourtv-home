/**
 * The whole run: fixtures from ESPN -> kits, athletes -> people-free prompts -> plates (WebP, content-addressed)
 * -> REAL-photo pose cut-outs per athlete -> posters_manifest.json. Image models only ever get the compiled
 * people-free prompt and, optionally, people-free style references; never an athlete photo.
 */
import { resolve, sep } from "node:path";
import { renderPlates } from "./image/output.js";
import { hintsFor, type ImageGeneratorAdapter } from "./gen/adapter.js";
import {
  fixtureCacheKey,
  isFresh,
  iso,
  mergeFixture,
  plateHash,
  plateKeys,
  popupCacheKey,
  pruneFixtures,
  readManifest,
  writeManifest,
  MANIFEST_KEY,
  type Manifest,
  type ManifestAthlete,
  type ManifestFixture,
  type ManifestKit,
  type ManifestTheme,
} from "./manifest.js";
import type { PoseHelper } from "./poses/helper.js";
import type { AthletePhotoQuery } from "./poses/sources.js";
import { PoseStage } from "./poses/stage.js";
import type { AthletePoses } from "./poses/types.js";
import { compilePrompt } from "./prompt/compiler.js";
import { resolveAthletes, resolveTrophyPopup, type AthleteSource, type SidePool } from "./resolve/athletes.js";
import { fallbackSeason, type Competition } from "./resolve/competitions.js";
import { DynamicFixtureResolver, describeVenueAtNight, type ResolvedFixture } from "./resolve/fixtures.js";
import { FixtureKitResolver, loadKitDirectory } from "./resolve/kits.js";
import { seasonLabel } from "./sources/espnParse.js";
import type { EspnClient } from "./sources/espn.js";
import { CACHE_IMMUTABLE, type Storage } from "./store/storage.js";
import { fixtureThemesFor } from "./themes.js";
import type {
  CompiledPrompt,
  FetchLike,
  KitSpec,
  Logger,
  PosterTheme,
  ResolvedAthlete,
  ResolvedFixtureArtContext,
} from "./types.js";

export const ATHLETES_PER_SIDE = 4;

export interface PipelineOptions {
  store: Storage;
  /** Where pose cut-outs go (a local folder, or a PRIVATE bucket); null = no pose stage. */
  poseStore: Storage | null;
  poseHelper: PoseHelper | null;
  /** null = provider "none": themes carry no plate and the apps draw their own. */
  adapter: ImageGeneratorAdapter | null;
  espn: EspnClient;
  fetch: FetchLike;
  kitDir: string;
  cacheDir: string;
  venues?: Record<string, string>;
  /** People-free style references per theme (textures, light studies). Never photos of people. */
  styleRefs?: Partial<Record<PosterTheme, string[]>>;
  now: () => Date;
  log: Logger;
  /** Compile and report only: nothing generated, nothing written. */
  dryRun?: boolean;
}

export interface RunSummary {
  fixtures: number;
  generated: number;
  reused: number;
  fresh: number;
  failed: number;
  noPlate: number;
  posedAthletes: number;
  pruned: string[];
  manifestUrl: string;
  prompts: Array<{ fixtureId: string; theme: PosterTheme; compiled: CompiledPrompt; cacheKey: string }>;
}

function newSummary(): RunSummary {
  return { fixtures: 0, generated: 0, reused: 0, fresh: 0, failed: 0, noPlate: 0, posedAthletes: 0, pruned: [], manifestUrl: "", prompts: [] };
}

const BAD_REF = /(^|[\\/])(poses|photos|masks)([\\/]|$)|^https?:/i;

/** Style references may never be athlete photos or cut-outs: refuse anything from the photo or pose folders. */
export function checkStyleRefs(paths: readonly string[], cacheDir: string, outDir?: string): string[] {
  const cache = resolve(cacheDir) + sep;
  const out = outDir ? resolve(outDir) + sep : null;
  for (const p of paths) {
    const abs = resolve(p);
    if (BAD_REF.test(p) || abs.startsWith(cache) || (out && abs.startsWith(out)) || !/\.(png|jpe?g|webp)$/i.test(p)) {
      throw new Error(`style reference refused (people-free files only, never athlete photos): ${p}`);
    }
  }
  return [...paths].sort();
}

function kitOut(k: KitSpec): ManifestKit {
  return { kitId: k.kitId, type: k.type, primaryHex: k.primaryHex, secondaryHex: k.secondaryHex, colorName: k.colorName, description: k.description };
}

function athleteOut(a: ResolvedAthlete, poses: Map<string, AthletePoses>): ManifestAthlete {
  const p = poses.get(a.id);
  return {
    id: a.id,
    fullName: a.fullName,
    shortName: a.shortName,
    role: a.role,
    ...(a.jerseyNumber ? { jersey: a.jerseyNumber } : {}),
    ...(a.position ? { position: a.position } : {}),
    ...(a.photoUrl ? { photo: a.photoUrl } : {}),
    ...(p ? { poses: p } : {}),
  };
}

function clubNames(name: string): string[] {
  const base = name.replace(/\s+(A\.?F\.?C\.?|F\.?C\.?|C\.?F\.?|S\.?C\.?)$/i, "").trim();
  return [...new Set([name, base].filter(Boolean))];
}

export class PosterPipeline {
  private readonly o: PipelineOptions;
  private readonly kitCache = new Map<string, FixtureKitResolver>();

  constructor(opts: PipelineOptions) {
    this.o = opts;
  }

  kitsFor(season: string): FixtureKitResolver {
    let k = this.kitCache.get(season);
    if (!k) {
      k = new FixtureKitResolver({ season, ...loadKitDirectory(this.o.kitDir, season) });
      this.kitCache.set(season, k);
    }
    return k;
  }

  resolver(): DynamicFixtureResolver {
    return new DynamicFixtureResolver({
      espn: this.o.espn,
      kitsFor: (s) => this.kitsFor(s),
      now: this.o.now,
      log: this.o.log,
      ...(this.o.venues ? { venues: this.o.venues } : {}),
    });
  }

  private refs(theme: PosterTheme): string[] {
    return checkStyleRefs(this.o.styleRefs?.[theme] ?? [], this.o.cacheDir);
  }

  /** One plate: reuse the content-addressed files when they exist, else generate them. */
  private async plate(theme: PosterTheme, ctx: ResolvedFixtureArtContext, cacheKey: string, prev: ManifestTheme | undefined, s: RunSummary): Promise<ManifestTheme> {
    const compiled = compilePrompt(theme, ctx, { referenceImages: this.refs(theme) });
    s.prompts.push({ fixtureId: ctx.fixtureId, theme, compiled, cacheKey });
    const adapter = this.o.adapter;
    if (!adapter || this.o.dryRun) {
      if (!adapter) s.noPlate++;
      return { cacheKey };
    }
    const keys = plateKeys(plateHash(adapter.provider, adapter.model, compiled.aspectRatio, compiled.prompt));
    const { store } = this.o;
    try {
      if ((await store.exists(keys.tv)) && (await store.exists(keys.phone))) {
        const meta = JSON.parse((await store.get(keys.meta))?.toString("utf8") ?? "{}") as Partial<ManifestTheme>;
        s.reused++;
        return {
          tvUrl: store.url(keys.tv),
          phoneUrl: store.url(keys.phone),
          ...(meta.dominantColorA ? { dominantColorA: meta.dominantColorA } : {}),
          ...(meta.dominantColorB ? { dominantColorB: meta.dominantColorB } : {}),
          cacheKey,
        };
      }
      const master = await adapter.generate({
        prompt: compiled.prompt,
        aspectRatio: compiled.aspectRatio,
        referenceImagePaths: compiled.referenceImages,
        outputFormat: "webp",
        hints: hintsFor(theme, ctx.sport, ctx.sideA.kit, ctx.sideB.kit),
      });
      const plates = await renderPlates(master, compiled.aspectRatio);
      await store.put(keys.tv, plates.tv, "image/webp", CACHE_IMMUTABLE);
      await store.put(keys.phone, plates.phone, "image/webp", CACHE_IMMUTABLE);
      const meta = { aspect: compiled.aspectRatio, provider: adapter.provider, model: adapter.model, dominantColorA: plates.dominantColorA, dominantColorB: plates.dominantColorB };
      await store.put(keys.meta, Buffer.from(JSON.stringify(meta)), "application/json", CACHE_IMMUTABLE);
      s.generated++;
      return { tvUrl: store.url(keys.tv), phoneUrl: store.url(keys.phone), dominantColorA: plates.dominantColorA, dominantColorB: plates.dominantColorB, cacheKey };
    } catch (e) {
      s.failed++;
      this.o.log.warn(`plate ${theme} for ${ctx.fixtureId} failed: ${(e as Error).message}`);
      // Keep yesterday's plate rather than none; the changed cache key makes the next run try again.
      return prev?.tvUrl ? prev : { cacheKey: "" };
    }
  }

  private photoQueries(f: ResolvedFixture, athletes: ResolvedAthlete[], pools: SidePool[]): AthletePhotoQuery[] {
    const ctx = f.context;
    const team = ctx.sport === "FOOTBALL" || ctx.sport === "NBA" || ctx.sport === "NFL";
    const everybody = pools.flatMap((p) => p.candidates.map((c) => c.fullName));
    return athletes.map((a) => ({
      athlete: a,
      sport: ctx.sport,
      sportPath: f.competition.sportPath,
      league: f.competition.league,
      season: ctx.season,
      clubs: team ? clubNames(a.teamName) : [],
      others: everybody.filter((n) => n !== a.fullName),
    }));
  }

  private async poses(queries: AthletePhotoQuery[]): Promise<Map<string, AthletePoses>> {
    const { poseHelper, poseStore } = this.o;
    if (!poseHelper || !poseStore || this.o.dryRun || queries.length === 0) return new Map();
    try {
      const stage = new PoseStage({
        espn: this.o.espn,
        fetch: this.o.fetch,
        helper: poseHelper,
        store: poseStore,
        cacheDir: this.o.cacheDir,
        now: this.o.now(),
        log: this.o.log,
      });
      return await stage.run(queries);
    } catch (e) {
      this.o.log.warn(`pose stage skipped: ${(e as Error).message}`);
      return new Map();
    }
  }

  private async fixtureEntry(f: ResolvedFixture, themes: PosterTheme[] | null, m: Manifest, poses: Map<string, AthletePoses>, s: RunSummary): Promise<ManifestFixture> {
    const ctx = f.context;
    const allowed = fixtureThemesFor(ctx.sport);
    const list = (themes ?? allowed).filter((t) => allowed.includes(t));
    const source: AthleteSource = { sport: ctx.sport, pools: f.pools };
    const prev = m.fixtures[ctx.fixtureId];
    const out: Partial<Record<PosterTheme, ManifestTheme>> = {};
    for (const theme of list) {
      const sel = resolveAthletes(source, theme);
      const cacheKey = fixtureCacheKey(ctx, theme, [...sel.sideA, ...sel.sideB].map((a) => a.id));
      const existing = prev?.themes?.[theme];
      if (isFresh(existing, cacheKey) && !this.o.dryRun) {
        out[theme] = existing!;
        s.fresh++;
        continue;
      }
      out[theme] = await this.plate(theme, ctx, cacheKey, existing, s);
    }
    return {
      league: ctx.competitionId,
      sport: ctx.sport,
      season: ctx.season,
      competition: f.competition.code,
      kickoff: ctx.kickoff,
      generatedAt: iso(this.o.now()),
      home: { id: ctx.sideA.id, name: ctx.sideA.name, abbr: ctx.sideA.abbr },
      away: { id: ctx.sideB.id, name: ctx.sideB.name, abbr: ctx.sideB.abbr },
      venue: { name: ctx.venue.name, city: ctx.venue.city },
      resolvedHomeKit: kitOut(ctx.sideA.kit),
      resolvedAwayKit: kitOut(ctx.sideB.kit),
      athletes: {
        home: ctx.sideA.athletes.slice(0, ATHLETES_PER_SIDE).map((a) => athleteOut(a, poses)),
        away: ctx.sideB.athletes.slice(0, ATHLETES_PER_SIDE).map((a) => athleteOut(a, poses)),
      },
      themes: out,
    };
  }

  private async finish(m: Manifest, s: RunSummary): Promise<RunSummary> {
    const now = this.o.now();
    s.pruned = pruneFixtures(m, now);
    s.manifestUrl = this.o.store.url(MANIFEST_KEY);
    if (!this.o.dryRun) await writeManifest(this.o.store, m, now);
    return s;
  }

  async processFixtures(fixtures: ResolvedFixture[], themes: PosterTheme[] | null, withPoses: boolean): Promise<RunSummary> {
    const s = newSummary();
    const m = await readManifest(this.o.store, this.o.now());
    const queries = withPoses
      ? fixtures.flatMap((f) =>
          this.photoQueries(
            f,
            [...f.context.sideA.athletes.slice(0, ATHLETES_PER_SIDE), ...f.context.sideB.athletes.slice(0, ATHLETES_PER_SIDE)],
            [f.pools.sideA, f.pools.sideB],
          ),
        )
      : [];
    const poses = await this.poses(queries);
    s.posedAthletes = poses.size;
    for (const f of fixtures) {
      mergeFixture(m, f.context.fixtureId, await this.fixtureEntry(f, themes, m, poses, s));
      s.fixtures++;
    }
    return this.finish(m, s);
  }

  async generateUpcoming(opts: { hours: number; competitions: Competition[]; themes: PosterTheme[] | null; poses: boolean }): Promise<RunSummary> {
    const fixtures = await this.resolver().upcoming({ hours: opts.hours, competitions: opts.competitions });
    this.o.log.info(`${fixtures.length} fixture(s) in the next ${opts.hours} h`);
    return this.processFixtures(fixtures, opts.themes, opts.poses);
  }

  /** The webhook: regenerate one fixture now. */
  async generateFixture(comp: Competition, eventId: string, poses: boolean): Promise<RunSummary> {
    const f = await this.resolver().fixtureById(comp, eventId);
    if (!f) throw new Error(`no fixture ${eventId} in ${comp.code}`);
    return this.processFixtures([f], null, poses);
  }

  /** SCOREBOARD_TROPHY_GOAL_POPUP per competition: six players from six clubs, one per club. */
  async generateGoalPopups(opts: { competitions: Competition[]; poses: boolean }): Promise<RunSummary> {
    const s = newSummary();
    const now = this.o.now();
    const m = await readManifest(this.o.store, now);
    const resolver = this.resolver();
    for (const comp of opts.competitions) {
      if (comp.sport !== "FOOTBALL") continue;
      try {
        const board = await this.o.espn.scoreboard(comp.sportPath, comp.league, new Date(now.getTime() - 86_400_000), now);
        const ls = board.league?.season;
        const season = ls && (ls.displayName || ls.year) ? seasonLabel(ls.displayName, ls.year) : fallbackSeason(comp.sport, now);
        const clubs = await resolver.competitionClubs(comp, { limit: 8 });
        const popup = resolveTrophyPopup(comp.sport, clubs);
        if (popup.athletes.length === 0) continue;
        const kits = this.kitsFor(season);
        const first = clubs[0];
        const second = clubs[1] ?? clubs[0];
        if (!first || !second) continue;
        const sideOf = (club: typeof first) => {
          const k = kits.teamKits(comp.sportKey, { id: club.teamId, name: club.teamName }).home;
          return { id: club.teamId, name: club.teamName, abbr: "", primaryColorName: k.colorName, primaryHex: k.primaryHex, secondaryHex: k.secondaryHex, kit: k, athletes: [] };
        };
        const ctx: ResolvedFixtureArtContext = {
          season,
          sport: comp.sport,
          competitionId: comp.league,
          competitionName: comp.name,
          trophyDescription: comp.trophy,
          fixtureId: comp.league,
          kickoff: iso(now),
          sideA: sideOf(first),
          sideB: sideOf(second),
          venue: { name: "", city: "", nightAerialDescription: describeVenueAtNight(comp.sport) },
        };
        const cacheKey = popupCacheKey(season, comp.sport, comp.league, popup.clubs);
        const prev = m.competitionGoalPopups[comp.league];
        let poses = new Map<string, AthletePoses>();
        if (opts.poses) {
          const fake: ResolvedFixture = {
            competition: comp,
            state: "pre",
            context: ctx,
            pools: { sideA: first.pool, sideB: second.pool },
            kitDecision: { home: ctx.sideA.kit, away: ctx.sideB.kit, deltaE: 100, homeVsAwayHome: 100, reason: "popup" },
            venueId: "",
          };
          poses = await this.poses(this.photoQueries(fake, popup.athletes, clubs.map((c) => c.pool)));
          s.posedAthletes += poses.size;
        }
        const plate = isFresh(prev, cacheKey) && !this.o.dryRun ? prev! : await this.plate("SCOREBOARD_TROPHY_GOAL_POPUP", ctx, cacheKey, prev, s);
        if (isFresh(prev, cacheKey)) s.fresh++;
        m.competitionGoalPopups[comp.league] = {
          ...(plate.tvUrl ? { tvUrl: plate.tvUrl } : {}),
          ...(plate.phoneUrl ? { phoneUrl: plate.phoneUrl } : {}),
          ...(plate.dominantColorA ? { dominantColorA: plate.dominantColorA } : {}),
          ...(plate.dominantColorB ? { dominantColorB: plate.dominantColorB } : {}),
          cacheKey: plate.cacheKey,
          season,
          sport: comp.sport,
          generatedAt: iso(now),
          clubs: popup.clubs,
          athletes: popup.athletes.map((a) => athleteOut(a, poses)),
        };
        s.fixtures++;
      } catch (e) {
        s.failed++;
        this.o.log.warn(`${comp.code} goal pop-up: ${(e as Error).message}`);
      }
    }
    return this.finish(m, s);
  }
}
