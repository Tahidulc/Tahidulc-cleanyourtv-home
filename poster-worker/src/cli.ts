/**
 * npm run posters -- <command> [--options]
 *
 *   generate-upcoming   --hours=48 --themes=all|A,B --sports=football,nba,nfl,f1,mma,tennis --leagues=PL,UCL
 *                       --out=./out [--dry-run] [--poses=auto|on|off]
 *   generate-goal-popups --competitions=PL,UCL,LALIGA,FACUP,SERIEA,BUNDESLIGA --out=./out [--poses=auto|on|off]
 *   dry-run             --input=test/fixtures/*.json [--out-dir=dry-run] [--render] [--quiet]   (no network)
 *   serve               --port=8790 [--host=0.0.0.0] --out=./out [--every=6h plus the generate-upcoming options]
 *   seed-kits           --leagues=PL [--force]   (ESPN colours into kits/<season>.json; hand edits are kept)
 *   check-poses         is the MediaPipe pose helper ready?
 *
 * Image provider: POSTER_IMAGE_PROVIDER=procedural (default) | gemini | openai | none. Keys only from the
 * environment (GEMINI_API_KEY, OPENAI_API_KEY); they are never printed.
 */
import { readdir } from "node:fs/promises";
import { existsSync } from "node:fs";
import { networkInterfaces } from "node:os";
import { basename, dirname, join, relative, resolve } from "node:path";
import { dryRun, type DryRunOutput } from "./dryrun.js";
import { selectImageAdapter } from "./gen/adapter.js";
import { MANIFEST_KEY } from "./manifest.js";
import { PosterPipeline, type RunSummary } from "./pipeline.js";
import { PythonPoseHelper, WORKER_ROOT } from "./poses/helper.js";
import { COMPETITIONS, findCompetition, selectCompetitions, SPORT_TOKENS, type SportToken } from "./resolve/competitions.js";
import { seedKits } from "./resolve/seed.js";
import { createPosterServer, parseEvery, SerialQueue } from "./serve.js";
import { EspnClient } from "./sources/espn.js";
import { LocalStorage, selectStorage, type Storage } from "./store/storage.js";
import { consoleLogger, isPosterTheme, POSTER_THEMES, type Logger, type PosterTheme } from "./types.js";

type Args = { _: string[]; [k: string]: string | boolean | string[] };

export function parseArgs(argv: string[]): Args {
  const out: Args = { _: [] };
  for (let i = 0; i < argv.length; i++) {
    const a = argv[i]!;
    if (a.startsWith("--")) {
      const eq = a.indexOf("=");
      if (eq > 0) out[a.slice(2, eq)] = a.slice(eq + 1);
      else out[a.slice(2)] = true;
    } else out._.push(a);
  }
  return out;
}

function opt(args: Args, key: string): string | undefined {
  const v = args[key];
  return typeof v === "string" ? v : undefined;
}

function list(v: string | undefined): string[] | null {
  if (!v) return null;
  const items = v
    .split(",")
    .map((s) => s.trim())
    .filter(Boolean);
  return items.length ? items : null;
}

export function parseThemes(v: string | undefined): PosterTheme[] | null {
  const items = list(v);
  if (!items || items.some((t) => t.toLowerCase() === "all")) return null;
  return items.map((t) => {
    const up = t.toUpperCase();
    if (!isPosterTheme(up)) throw new Error(`unknown theme "${t}" (known: ${POSTER_THEMES.join(", ")})`);
    return up;
  });
}

export function parseSports(v: string | undefined): SportToken[] | null {
  const items = list(v);
  if (!items) return null;
  return items.map((s) => {
    const k = s.toLowerCase() === "ufc" ? "mma" : s.toLowerCase();
    if (!(SPORT_TOKENS as readonly string[]).includes(k)) throw new Error(`unknown sport "${s}" (known: ${SPORT_TOKENS.join(", ")})`);
    return k as SportToken;
  });
}

/** Expands "dir/*.json" (a * in the file name only) and plain paths; the shell may already have expanded them. */
export async function expandInputs(patterns: string[]): Promise<string[]> {
  const out: string[] = [];
  for (const p of patterns) {
    if (!p.includes("*")) {
      out.push(p);
      continue;
    }
    const dir = dirname(p);
    const re = new RegExp(`^${basename(p).replace(/[.+?^${}()|[\]\\]/g, "\\$&").replace(/\*/g, ".*")}$`);
    for (const f of (await readdir(dir)).sort()) if (re.test(f)) out.push(join(dir, f));
  }
  return [...new Set(out)];
}

interface Ctx {
  log: Logger;
  env: NodeJS.ProcessEnv;
}

async function poseSetup(mode: string, store: Storage, outDir: string, c: Ctx): Promise<{ helper: PythonPoseHelper | null; poseStore: Storage | null }> {
  if (mode === "off") return { helper: null, poseStore: null };
  if (mode !== "on" && mode !== "auto") throw new Error(`--poses must be auto, on or off (got "${mode}")`);
  let poseStore: Storage | null = store;
  if (store.kind !== "local") {
    // Cut-outs come from news photos: never into the public plate bucket. They stay in the local out folder,
    // served on the home network by `serve`, under POSTER_POSES_BASE_URL.
    const base = c.env.POSTER_POSES_BASE_URL;
    if (!base) {
      const msg = "pose cut-outs stay private: set POSTER_POSES_BASE_URL (the LAN address of `serve`) to use them with a bucket";
      if (mode === "on") throw new Error(msg);
      c.log.warn(`pose stage off: ${msg}`);
      return { helper: null, poseStore: null };
    }
    poseStore = new LocalStorage(outDir, base);
  }
  const helper = new PythonPoseHelper();
  const check = await helper.check();
  if (!check.ok) {
    const msg = `pose helper not ready (${check.reason ?? "unknown"}); see README "Pose cut-outs"`;
    if (mode === "on") throw new Error(msg);
    c.log.info(`pose stage off: ${msg}`);
    return { helper: null, poseStore: null };
  }
  c.log.info(`pose stage on (mediapipe ${check.mediapipe ?? "?"})`);
  return { helper, poseStore };
}

async function makePipeline(args: Args, c: Ctx, dry: boolean): Promise<{ pipeline: PosterPipeline; outDir: string; store: Storage; poses: boolean }> {
  const outDir = resolve(opt(args, "out") ?? "./out");
  const store = selectStorage(c.env, outDir);
  const adapter = dry ? null : await selectImageAdapter(c.env, { log: c.log });
  const { helper, poseStore } = dry ? { helper: null, poseStore: null } : await poseSetup(opt(args, "poses") ?? c.env.POSTER_POSES ?? "auto", store, outDir, c);
  const espn = new EspnClient({ log: c.log });
  const pipeline = new PosterPipeline({
    store,
    poseStore,
    poseHelper: helper,
    adapter,
    espn,
    fetch: (input, init) => fetch(input, init),
    kitDir: resolve(opt(args, "kits") ?? join(WORKER_ROOT, "kits")),
    cacheDir: join(outDir, ".cache"),
    now: () => new Date(),
    log: c.log,
    dryRun: dry,
  });
  c.log.info(`storage: ${store.describe()}; images: ${adapter ? `${adapter.provider} (${adapter.model})` : dry ? "dry run" : "none (apps draw their own plates)"}`);
  return { pipeline, outDir, store, poses: !!helper };
}

function report(s: RunSummary, outDir: string, store: Storage, c: Ctx): void {
  const where = store.kind === "local" ? join(outDir, MANIFEST_KEY) : store.url(MANIFEST_KEY);
  c.log.info(
    `done: ${s.fixtures} fixture(s); plates generated ${s.generated}, reused ${s.reused}, up to date ${s.fresh}, failed ${s.failed}` +
      `${s.noPlate ? `, without plate ${s.noPlate}` : ""}; athletes with poses ${s.posedAthletes}; pruned ${s.pruned.length}; manifest ${where}`,
  );
}

function printPrompts(s: RunSummary, c: Ctx): void {
  for (const p of s.prompts) {
    c.log.info(`\n=== ${p.fixtureId} ${p.theme} ${p.compiled.aspectRatio} ${p.cacheKey}\n${p.compiled.prompt}`);
  }
}

async function generateUpcoming(args: Args, c: Ctx): Promise<RunSummary> {
  const hours = Number(opt(args, "hours") ?? 48);
  if (!Number.isFinite(hours) || hours <= 0 || hours > 24 * 14) throw new Error("--hours must be between 1 and 336");
  const competitions = selectCompetitions(parseSports(opt(args, "sports")), list(opt(args, "leagues")));
  const themes = parseThemes(opt(args, "themes"));
  const dry = args["dry-run"] === true;
  const { pipeline, outDir, store, poses } = await makePipeline(args, c, dry);
  c.log.info(`competitions: ${competitions.map((x) => x.code).join(", ")}; themes: ${themes ? themes.join(", ") : "all"}`);
  const s = await pipeline.generateUpcoming({ hours, competitions, themes, poses });
  if (dry) printPrompts(s, c);
  report(s, outDir, store, c);
  return s;
}

async function generateGoalPopups(args: Args, c: Ctx): Promise<RunSummary> {
  const codes = list(opt(args, "competitions")) ?? ["PL", "UCL", "LALIGA", "FACUP", "SERIEA", "BUNDESLIGA"];
  const competitions = codes.map((code) => {
    const comp = findCompetition(code);
    if (!comp || comp.sport !== "FOOTBALL") throw new Error(`goal pop-ups are for football competitions; "${code}" is not one`);
    return comp;
  });
  const dry = args["dry-run"] === true;
  const { pipeline, outDir, store, poses } = await makePipeline(args, c, dry);
  const s = await pipeline.generateGoalPopups({ competitions, poses });
  if (dry) printPrompts(s, c);
  report(s, outDir, store, c);
  return s;
}

async function runDry(args: Args, c: Ctx): Promise<DryRunOutput[]> {
  const patterns = [...(list(opt(args, "input")) ?? []), ...args._.slice(1)];
  if (patterns.length === 0) throw new Error("dry-run needs --input=test/fixtures/*.json");
  const paths = await expandInputs(patterns);
  if (paths.length === 0) throw new Error(`no fixture bundle matches ${patterns.join(" ")}`);
  const outDir = resolve(opt(args, "out-dir") ?? join(WORKER_ROOT, "dry-run"));
  const outs = await dryRun(paths, outDir, c.log);
  const quiet = args.quiet === true;
  for (const o of outs) {
    for (const f of o.fixtures) {
      const ctx = f.context;
      c.log.info(
        `\n### ${o.bundle}: ${f.competition} ${ctx.fixtureId} ${ctx.sideA.name} v ${ctx.sideB.name} ${ctx.kickoff} ` +
          `(kits ${ctx.sideA.kit.kitId} / ${ctx.sideB.kit.kitId}, deltaE ${f.kitDecision.homeVsAwayHome}: ${f.kitDecision.reason})`,
      );
      if (quiet) continue;
      for (const t of f.themes) c.log.info(`\n--- ${t.theme} ${t.aspectRatio} ${t.cacheKey}\n${t.prompt}`);
      if (f.goalPopup) c.log.info(`\n--- SCOREBOARD_TROPHY_GOAL_POPUP ${f.goalPopup.cacheKey}\n${f.goalPopup.prompt}`);
    }
  }
  if (args.render === true) {
    const { renderDryRun } = await import("./dryrender.js");
    await renderDryRun(outs, join(outDir, "renders"), c.log);
  }
  c.log.info(`\nwrote ${outs.length} file(s) to ${outDir}`);
  return outs;
}

function lanUrls(port: number): string[] {
  const urls: string[] = [];
  for (const addrs of Object.values(networkInterfaces())) {
    for (const a of addrs ?? []) if (a.family === "IPv4" && !a.internal) urls.push(`http://${a.address}:${port}/${MANIFEST_KEY}`);
  }
  return urls.length ? urls : [`http://localhost:${port}/${MANIFEST_KEY}`];
}

async function serve(args: Args, c: Ctx): Promise<void> {
  const port = Number(opt(args, "port") ?? 8790);
  const host = opt(args, "host") ?? "0.0.0.0";
  const { pipeline, outDir, poses } = await makePipeline(args, c, false);
  const queue = new SerialQueue();
  const token = c.env.POSTER_WEBHOOK_TOKEN?.trim() || undefined;
  const server = createPosterServer(
    {
      root: outDir,
      ...(token ? { token } : {}),
      log: c.log,
      onFixture: async (league, fixtureId) => {
        const comp = findCompetition(league);
        if (!comp) throw new Error(`unknown league ${league} (known: ${COMPETITIONS.map((x) => x.code).join(", ")})`);
        const s = await pipeline.generateFixture(comp, fixtureId, poses);
        return { fixtures: s.fixtures, generated: s.generated, reused: s.reused, fresh: s.fresh, failed: s.failed };
      },
    },
    queue,
  );
  server.listen(port, host, () => {
    c.log.info(`serving ${outDir} read-only on port ${port}; manifest URL for the apps:`);
    for (const u of lanUrls(port)) c.log.info(`  ${u}`);
    c.log.info(token ? "webhook POST /hooks/fixture is on (x-poster-token)" : "webhook off: set POSTER_WEBHOOK_TOKEN to enable POST /hooks/fixture");
  });
  const every = parseEvery(opt(args, "every"));
  if (opt(args, "every") && every === null) throw new Error("--every takes 30m, 6h or 1d");
  if (every !== null) {
    if (every < 15 * 60_000) throw new Error("--every must be at least 15m");
    const hours = Number(opt(args, "hours") ?? 48);
    const competitions = selectCompetitions(parseSports(opt(args, "sports")), list(opt(args, "leagues")));
    const themes = parseThemes(opt(args, "themes"));
    const tick = () =>
      queue
        .run(() => pipeline.generateUpcoming({ hours, competitions, themes, poses }))
        .then((s) => c.log.info(`scheduled run: ${s.fixtures} fixture(s), ${s.generated} new plate(s), ${s.failed} failed`))
        .catch((e: Error) => c.log.warn(`scheduled run failed: ${e.message}`));
    void tick();
    setInterval(tick, every).unref();
  }
}

async function main(argv: string[]): Promise<number> {
  const args = parseArgs(argv);
  const c: Ctx = { log: consoleLogger, env: process.env };
  const cmd = args._[0];
  switch (cmd) {
    case "generate-upcoming":
      await generateUpcoming(args, c);
      return 0;
    case "generate-goal-popups":
      await generateGoalPopups(args, c);
      return 0;
    case "dry-run":
      await runDry(args, c);
      return 0;
    case "serve":
      await serve(args, c);
      return 0;
    case "seed-kits": {
      const leagues = list(opt(args, "leagues")) ?? ["PL"];
      const dir = resolve(opt(args, "kits") ?? join(WORKER_ROOT, "kits"));
      const r = await seedKits({ espn: new EspnClient({ log: c.log }), leagues, kitDir: dir, force: args.force === true, log: c.log });
      c.log.info(`seed-kits: ${r.added} added, ${r.kept} kept, ${r.updated} updated in ${r.paths.map((p) => relative(process.cwd(), p) || p).join(", ")}`);
      return 0;
    }
    case "check-poses": {
      const check = await new PythonPoseHelper().check();
      c.log.info(check.ok ? `pose helper ready: mediapipe ${check.mediapipe}; models ${JSON.stringify(check.models ?? {})}` : `pose helper not ready: ${check.reason}`);
      return check.ok ? 0 : 1;
    }
    default:
      c.log.info(
        "usage: npm run posters -- generate-upcoming | generate-goal-popups | dry-run | serve | seed-kits | check-poses [--options]\n" +
          "see the comment at the top of src/cli.ts or README.md",
      );
      return cmd ? 2 : 0;
  }
}

const invoked = process.argv[1] ? resolve(process.argv[1]) : "";
if (invoked && (invoked.endsWith(`${join("src", "cli.ts")}`) || invoked.endsWith(`${join("src", "cli.js")}`)) && existsSync(invoked)) {
  main(process.argv.slice(2)).then(
    (code) => {
      if (code !== 0) process.exitCode = code;
    },
    (e: Error) => {
      consoleLogger.error(`error: ${e.message}`);
      process.exitCode = 1;
    },
  );
}
