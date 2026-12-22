/**
 * The pose stage: for each resolved athlete, find REAL photos (ESPN headshot + captioned ESPN news photos),
 * measure them with the MediaPipe helper, pick the best photo per pose and cut it out (original pixels + alpha).
 * Output: poses/<athleteDir>/<pose>.webp and one PoseEntry per pose for the manifest.
 *
 * Pose cut-outs come from news photos: keep them on the home network or in a PRIVATE bucket (README).
 */
import { mkdir, readFile, stat, writeFile } from "node:fs/promises";
import { join } from "node:path";
import { fetchImage, type EspnClient } from "../sources/espn.js";
import type { FetchLike, Logger } from "../types.js";
import { sha256Hex } from "../util/hash.js";
import { createLimiter, withRetry } from "../util/retry.js";
import { CACHE_POSES, type Storage } from "../store/storage.js";
import { analysePhoto, choosePoses, DEFAULT_GATES, type PhotoAnalysis, type PhotoInfo, type PoseGates } from "./classify.js";
import { renderCutout } from "./cutout.js";
import { POSE_HELPER_VERSION, type PoseHelper } from "./helper.js";
import { PhotoCollector, type AthletePhotoQuery, type PhotoCandidate } from "./sources.js";
import { POSE_KEYS, type AthletePoses, type HelperResult, type PoseEntry } from "./types.js";

export interface PoseStageOptions {
  espn: EspnClient;
  fetch: FetchLike;
  helper: PoseHelper;
  store: Storage;
  cacheDir: string;
  now: Date;
  log: Logger;
  gates?: PoseGates;
  maxNewsPhotos?: number;
  /** The helper report version whose cached analyses may be reused (default POSE_HELPER_VERSION). */
  helperVersion?: string;
}

/** "espn:296395" -> "espn-296395" (the folder under poses/). */
export function athleteDir(id: string): string {
  return id.replace(/[^A-Za-z0-9_-]+/g, "-");
}

interface CachedAnalysis {
  helper: string;
  result: HelperResult;
}

const EXT: Record<string, string> = { "image/jpeg": "jpg", "image/png": "png", "image/webp": "webp" };

export class PoseStage {
  private readonly o: PoseStageOptions;
  private readonly gates: PoseGates;

  constructor(opts: PoseStageOptions) {
    this.o = opts;
    this.gates = opts.gates ?? DEFAULT_GATES;
  }

  private async download(c: PhotoCandidate): Promise<PhotoInfo | null> {
    const dir = join(this.o.cacheDir, "photos");
    await mkdir(dir, { recursive: true });
    const urlKey = sha256Hex(c.url).slice(0, 16);
    for (const ext of ["jpg", "png", "webp"]) {
      const path = join(dir, `${urlKey}.${ext}`);
      try {
        const bytes = await readFile(path);
        return { id: sha256Hex(bytes).slice(0, 16), url: c.url, path, source: c.source, ...(c.date ? { date: c.date } : {}), ...(c.credit ? { credit: c.credit } : {}) };
      } catch {
        /* not cached */
      }
    }
    try {
      const { bytes, contentType } = await withRetry(() => fetchImage(this.o.fetch, c.url), { tries: 3, baseMs: 1000 });
      const ext = EXT[contentType.split(";")[0]!.trim()] ?? "jpg";
      const path = join(dir, `${urlKey}.${ext}`);
      await writeFile(path, bytes);
      return { id: sha256Hex(bytes).slice(0, 16), url: c.url, path, source: c.source, ...(c.date ? { date: c.date } : {}), ...(c.credit ? { credit: c.credit } : {}) };
    } catch (e) {
      this.o.log.debug?.(`photo skipped (${(e as Error).message}): ${c.url}`);
      return null;
    }
  }

  private async analyses(photos: PhotoInfo[]): Promise<Map<string, HelperResult>> {
    const dir = join(this.o.cacheDir, "analysis");
    const maskDir = join(this.o.cacheDir, "masks");
    await mkdir(dir, { recursive: true });
    const out = new Map<string, HelperResult>();
    const todo: PhotoInfo[] = [];
    for (const p of photos) {
      if (out.has(p.id) || todo.some((t) => t.id === p.id)) continue;
      try {
        const cached = JSON.parse(await readFile(join(dir, `${p.id}.json`), "utf8")) as CachedAnalysis;
        if (cached.helper !== (this.o.helperVersion ?? POSE_HELPER_VERSION)) throw new Error("measured by another helper version");
        if (cached.result.mask?.path) await stat(cached.result.mask.path);
        out.set(p.id, cached.result);
      } catch {
        todo.push(p);
      }
    }
    if (todo.length) {
      this.o.log.info(`poses: measuring ${todo.length} photo(s) with the MediaPipe helper`);
      const rep = await this.o.helper.analyse(todo.map((p) => ({ id: p.id, path: p.path })), maskDir);
      for (const r of rep.results ?? []) {
        out.set(r.id, r);
        if (r.ok) await writeFile(join(dir, `${r.id}.json`), JSON.stringify({ helper: rep.helper ?? "?", result: r } satisfies CachedAnalysis));
      }
    }
    return out;
  }

  async run(queries: AthletePhotoQuery[]): Promise<Map<string, AthletePoses>> {
    const collector = new PhotoCollector(this.o.espn, this.o.now, this.o.log, this.o.maxNewsPhotos ?? 6);
    const limit = createLimiter(4);
    const perAthlete = new Map<string, PhotoInfo[]>();
    for (const q of queries) {
      if (perAthlete.has(q.athlete.id)) continue;
      const candidates = await collector.candidates(q);
      const photos = (await Promise.all(candidates.map((c) => limit(() => this.download(c))))).filter((p): p is PhotoInfo => !!p);
      perAthlete.set(q.athlete.id, photos);
    }
    const all = [...perAthlete.values()].flat();
    const results = all.length ? await this.analyses(all) : new Map<string, HelperResult>();

    const poses = new Map<string, AthletePoses>();
    for (const [athleteId, photos] of perAthlete) {
      const analysed: PhotoAnalysis[] = [];
      for (const p of photos) {
        const r = results.get(p.id);
        if (r) analysed.push(analysePhoto(p, r, this.gates));
      }
      const chosen = choosePoses(analysed, this.o.now, this.gates);
      const entries: AthletePoses = {};
      for (const key of POSE_KEYS) {
        const c = chosen[key];
        if (!c) continue;
        try {
          const cut = await renderCutout(c.analysis, c.crop, c.flipped);
          const objectKey = `poses/${athleteDir(athleteId)}/${key}.webp`;
          const existing = await this.o.store.get(objectKey);
          if (!existing || !existing.equals(cut.webp)) await this.o.store.put(objectKey, cut.webp, "image/webp", CACHE_POSES);
          const entry: PoseEntry = {
            url: `${this.o.store.url(objectKey)}?v=${sha256Hex(cut.webp).slice(0, 10)}`,
            w: cut.w,
            h: cut.h,
            ...cut.meta,
            source: c.analysis.photo.source,
            ...(c.analysis.photo.credit ? { credit: c.analysis.photo.credit } : {}),
          };
          entries[key] = entry;
        } catch (e) {
          this.o.log.warn(`pose ${key} for ${athleteId}: ${(e as Error).message}`);
        }
      }
      const usable = analysed.filter((a) => a.usable).length;
      this.o.log.info(`poses ${athleteId}: ${photos.length} photo(s), ${usable} usable -> ${Object.keys(entries).join(", ") || "none"}`);
      for (const a of analysed.filter((x) => !x.usable)) this.o.log.debug?.(`  skipped ${a.photo.id}: ${a.reasons.join("; ")}`);
      if (Object.keys(entries).length) poses.set(athleteId, entries);
    }
    return poses;
  }
}
