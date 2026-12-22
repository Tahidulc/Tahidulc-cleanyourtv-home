/**
 * Runs py/poses.py (MediaPipe) as `python3 -I`, one batch per call, JSON in on stdin and out on stdout.
 * The tests replace it with a fake that returns recorded reports.
 */
import { spawn } from "node:child_process";
import { existsSync } from "node:fs";
import { homedir } from "node:os";
import { join } from "node:path";
import { fileURLToPath } from "node:url";
import type { HelperReport } from "./types.js";

export interface PoseHelper {
  analyse(images: Array<{ id: string; path: string }>, maskDir: string): Promise<HelperReport>;
}

export const WORKER_ROOT = fileURLToPath(new URL("../../", import.meta.url));
export const HELPER_SCRIPT = join(WORKER_ROOT, "py", "poses.py");
/** The report version py/poses.py writes; cached analyses of another version are measured again. */
export const POSE_HELPER_VERSION = "poses-2";

/** POSTER_PYTHON, else the worker's own py/.venv, else python3 from PATH. */
export function defaultPython(env: NodeJS.ProcessEnv = process.env): string {
  if (env.POSTER_PYTHON) return env.POSTER_PYTHON;
  const venv = join(WORKER_ROOT, "py", ".venv", "bin", "python3");
  return existsSync(venv) ? venv : "python3";
}

export function defaultModelDir(env: NodeJS.ProcessEnv = process.env): string {
  if (env.POSTER_MODEL_DIR) return env.POSTER_MODEL_DIR;
  const base = env.XDG_CACHE_HOME || join(homedir(), ".cache");
  return join(base, "homefield-poster-worker", "mediapipe");
}

export interface PythonHelperOptions {
  python?: string;
  script?: string;
  modelDir?: string;
  /** Download missing models on first use (default true). */
  download?: boolean;
  timeoutMs?: number;
}

function run(cmd: string, args: string[], input: string, timeoutMs: number): Promise<{ code: number; stdout: string; stderr: string; timedOut: boolean }> {
  return new Promise((resolve, reject) => {
    const child = spawn(cmd, args, { stdio: ["pipe", "pipe", "pipe"] });
    const out: Buffer[] = [];
    const err: Buffer[] = [];
    let errBytes = 0;
    let timedOut = false;
    const timer = setTimeout(() => {
      timedOut = true;
      child.kill("SIGKILL");
    }, timeoutMs);
    child.stdout.on("data", (d: Buffer) => out.push(d));
    child.stderr.on("data", (d: Buffer) => {
      if (errBytes < 64 * 1024) err.push(d);
      errBytes += d.length;
    });
    child.on("error", (e) => {
      clearTimeout(timer);
      reject(e);
    });
    child.on("close", (code) => {
      clearTimeout(timer);
      resolve({ code: code ?? -1, stdout: Buffer.concat(out).toString("utf8"), stderr: Buffer.concat(err).toString("utf8"), timedOut });
    });
    child.stdin.on("error", () => undefined);
    child.stdin.end(input);
  });
}

class HelperCrash extends Error {}

function lastJson(stdout: string): HelperReport {
  const line = stdout.trim().split("\n").filter(Boolean).pop() ?? "";
  return JSON.parse(line) as HelperReport;
}

export class PythonPoseHelper implements PoseHelper {
  readonly python: string;
  readonly script: string;
  readonly modelDir: string;
  private readonly download: boolean;
  private readonly timeoutMs: number;

  constructor(opts: PythonHelperOptions = {}) {
    this.python = opts.python ?? defaultPython();
    this.script = opts.script ?? HELPER_SCRIPT;
    this.modelDir = opts.modelDir ?? defaultModelDir();
    this.download = opts.download ?? true;
    this.timeoutMs = opts.timeoutMs ?? 15 * 60_000;
  }

  /** Is python + mediapipe there? Never downloads anything. */
  async check(): Promise<{ ok: boolean; reason?: string; mediapipe?: string; models?: Record<string, boolean> }> {
    try {
      const r = await run(this.python, ["-I", this.script, "--models", this.modelDir, "--check"], "", 60_000);
      const rep = lastJson(r.stdout) as HelperReport & { models?: Record<string, boolean> };
      if (r.code !== 0 || rep.error) return { ok: false, reason: rep.error ?? `exit ${r.code}` };
      return { ok: true, ...(rep.mediapipe ? { mediapipe: rep.mediapipe } : {}), ...(rep.models ? { models: rep.models } : {}) };
    } catch (e) {
      return { ok: false, reason: (e as Error).message };
    }
  }

  private async once(images: Array<{ id: string; path: string }>, maskDir: string): Promise<HelperReport> {
    const args = ["-I", this.script, "--models", this.modelDir, ...(this.download ? ["--download"] : [])];
    const r = await run(this.python, args, JSON.stringify({ images, maskDir }), this.timeoutMs);
    let rep: HelperReport;
    try {
      rep = lastJson(r.stdout);
    } catch {
      const tail = r.stderr.trim().split("\n").slice(-3).join(" | ").slice(0, 400);
      if (r.timedOut) throw new Error(`pose helper timed out after ${Math.round(this.timeoutMs / 1000)} s`);
      throw new HelperCrash(`pose helper gave no report (exit ${r.code}): ${tail}`);
    }
    if (rep.error) throw new Error(`pose helper: ${rep.error}`);
    return rep;
  }

  /**
   * Measures a batch in one process. A native crash (MediaPipe can abort on a malformed photo) takes the whole
   * process down, so a crashed batch is split in halves and retried until the one bad photo is found; that
   * photo is reported as not usable and the others are measured as usual.
   */
  async analyse(images: Array<{ id: string; path: string }>, maskDir: string): Promise<HelperReport> {
    try {
      return await this.once(images, maskDir);
    } catch (e) {
      if (!(e instanceof HelperCrash)) throw e;
      if (images.length === 1) {
        return { helper: POSE_HELPER_VERSION, results: [{ id: images[0]!.id, ok: false, error: "the helper crashed on this photo" }] };
      }
      const mid = Math.ceil(images.length / 2);
      const a = await this.analyse(images.slice(0, mid), maskDir);
      const b = await this.analyse(images.slice(mid), maskDir);
      return { ...a, ...b, helper: a.helper ?? b.helper ?? POSE_HELPER_VERSION, results: [...(a.results ?? []), ...(b.results ?? [])] };
    }
  }
}
