/**
 * What Movies and TV Shows keep in the server's data folder (mode 600, never in the repository, never logged):
 *
 *   vod-keys.json    the keys the family entered in Settings (TMDB, TorBox, OpenSubtitles and its account), the
 *                    subtitles' languages and whether TorBox's copies come first. The UI is only told which are set.
 *   vod-state.json   resume points (tvapp engine/Resume.java), My List (MyList.java), and which copy each film or
 *                    episode was started on (Copies.java): title keys and source ids only, never an address. Each
 *                    profile has its own (Live TV's profiles, as the TV app's Profiles.key): vod-state.json for the
 *                    first, vod-state.p<id>.json for the others, removed with the profile.
 */

import fs from "node:fs";

import type { VodKeysInput, VodKeysStatus, VodResume } from "../../../shared/vod";
import type { DataDir } from "../config";
import { setSecretGroup } from "../redact";

export interface VodKeys {
  tmdb: string;
  torbox: string;
  torboxFirst: boolean;
  opensubtitles: string;
  osUser: string;
  osPass: string;
  subLanguages: string[];
}

const NO_KEYS: VodKeys = { tmdb: "", torbox: "", torboxFirst: true, opensubtitles: "", osUser: "", osPass: "", subLanguages: ["en"] };

/** Under this much in, a film starts from the beginning again; past FINISHED of the way through, it was watched. */
export const MIN_MS = 60_000;
export const FINISHED = 0.95;
/** Points kept: a film's, and each episode's (so a season shows how far each one was watched). */
const MAX_POINTS = 200;
const MAX_LIST = 300;

interface StateFile {
  resume: VodResume[];
  list: string[];
}

export function finished(p: { position: number; duration: number }): boolean {
  return p.duration > 0 && (p.position >= p.duration * FINISHED || p.duration - p.position < 30_000);
}

/** The file a profile's resume points and My List are kept in. */
export function stateFile(profile: number): string {
  return profile === 0 ? "vod-state.json" : `vod-state.p${profile}.json`;
}

export class VodState {
  private keys: VodKeys;
  /** Each profile's, read when first asked for. */
  private states = new Map<number, StateFile>();

  /** profile: the profile in use (0 when there is only the first). */
  constructor(private data: DataDir, private profile: () => number = () => 0) {
    const k = data.readJson<Partial<VodKeys>>("vod-keys.json") ?? {};
    const str = (v: unknown) => (typeof v === "string" ? v : "");
    this.keys = {
      tmdb: str(k.tmdb),
      torbox: str(k.torbox),
      torboxFirst: k.torboxFirst !== false,
      opensubtitles: str(k.opensubtitles),
      osUser: str(k.osUser),
      osPass: str(k.osPass),
      subLanguages: Array.isArray(k.subLanguages) && k.subLanguages.length ? k.subLanguages.map(String).slice(0, 6) : NO_KEYS.subLanguages,
    };
    this.secrets();
  }

  /** The profile in use's resume points and My List. */
  private get state(): StateFile {
    const id = this.profile();
    let st = this.states.get(id);
    if (!st) {
      const s = this.data.readJson<Partial<StateFile>>(stateFile(id)) ?? {};
      st = {
        resume: Array.isArray(s.resume) ? s.resume.filter((p) => p && typeof p.key === "string") : [],
        list: Array.isArray(s.list) ? s.list.map(String) : [],
      };
      this.states.set(id, st);
    }
    return st;
  }

  /** Profiles gone: their resume points and My List go too (a new profile may be given a removed one's number). */
  keepProfiles(ids: number[]): void {
    const keep = new Set(ids);
    let names: string[] = [];
    try {
      names = fs.readdirSync(this.data.dir);
    } catch {
      return;
    }
    for (const n of names) {
      const m = /^vod-state\.p(\d+)\.json$/.exec(n);
      if (m && !keep.has(Number(m[1]))) {
        this.data.remove(n);
        this.states.delete(Number(m[1]));
      }
    }
  }

  /** Every key is taken out of any message that might be shown (redact). */
  private secrets(): void {
    const k = this.keys;
    setSecretGroup("vod", [k.tmdb, k.torbox, k.opensubtitles, k.osPass]);
  }

  get(): VodKeys {
    return this.keys;
  }

  status(): VodKeysStatus {
    const k = this.keys;
    return {
      tmdb: !!k.tmdb,
      torbox: !!k.torbox,
      torboxFirst: k.torboxFirst,
      opensubtitles: !!k.opensubtitles,
      opensubtitlesAccount: !!(k.osUser && k.osPass),
      subLanguages: k.subLanguages,
    };
  }

  /** Keys given are set ("" removes one), absent ones kept. Returns which services changed. */
  setKeys(input: VodKeysInput): { tmdb: boolean; torbox: boolean; opensubtitles: boolean } {
    const k = { ...this.keys };
    const clean = (v: unknown) => (typeof v === "string" ? v.trim().slice(0, 2000) : undefined);
    const changed = { tmdb: false, torbox: false, opensubtitles: false };
    const t = clean(input.tmdb);
    if (t !== undefined && t !== k.tmdb) (k.tmdb = t), (changed.tmdb = true);
    const b = clean(input.torbox);
    if (b !== undefined && b !== k.torbox) (k.torbox = b), (changed.torbox = true);
    const o = clean(input.opensubtitles);
    if (o !== undefined && o !== k.opensubtitles) (k.opensubtitles = o), (changed.opensubtitles = true);
    const u = clean(input.opensubtitlesUser);
    if (u !== undefined) (k.osUser = u), (changed.opensubtitles = true);
    if (typeof input.opensubtitlesPassword === "string") (k.osPass = input.opensubtitlesPassword.slice(0, 500)), (changed.opensubtitles = true);
    if (typeof input.torboxFirst === "boolean") k.torboxFirst = input.torboxFirst;
    if (Array.isArray(input.subLanguages)) {
      const langs = input.subLanguages.map((l) => String(l).trim().toLowerCase()).filter((l) => /^[a-z]{2}(-[a-z]{2})?$/.test(l));
      if (langs.length) k.subLanguages = [...new Set(langs)].slice(0, 6);
    }
    this.keys = k;
    this.data.writeJson("vod-keys.json", k);
    this.secrets();
    return changed;
  }

  // ---- resume points, newest first: a film's, each episode's (a series' newest is the one it carries on from) ----------

  points(): VodResume[] {
    return this.state.resume;
  }

  /** A title's newest point (any episode of a series), or that episode's. */
  point(key: string, episode?: string): VodResume | null {
    return this.state.resume.find((p) => p.key === key && (episode === undefined || p.episode === episode)) ?? null;
  }

  /** Where it was left: kept first; the start or the very end forgets it (a film watched to the end is done). */
  save(p: VodResume, keep = p.position >= MIN_MS && !finished(p)): void {
    const out: VodResume[] = keep ? [p] : [];
    for (const o of this.state.resume) {
      if (o.key === p.key && o.episode === p.episode) continue;
      if (out.length < MAX_POINTS) out.push(o);
    }
    this.state.resume = out;
    this.flush();
  }

  /** Remove from Continue watching: every point of the title. */
  forget(key: string): void {
    this.state.resume = this.state.resume.filter((p) => p.key !== key);
    this.flush();
  }

  // ---- My List, the one added last first ----------------------------------------------------------------------------

  list(): string[] {
    return this.state.list;
  }

  inList(key: string): boolean {
    return this.state.list.includes(key);
  }

  setInList(key: string, on: boolean): void {
    const rest = this.state.list.filter((k) => k !== key);
    this.state.list = on ? [key, ...rest].slice(0, MAX_LIST) : rest;
    this.flush();
  }

  private flush(): void {
    this.data.writeJson(stateFile(this.profile()), this.state);
  }
}

/** Continue watching's choice: one card a title, the last watched first, nothing watched past FINISHED (Continuing.java). */
export function continuing(points: VodResume[], max: number): VodResume[] {
  const seen = new Set<string>();
  return [...points]
    .filter((p) => p.key && !(p.duration > 0 && p.position >= p.duration * FINISHED))
    .sort((a, b) => b.at - a.at)
    .filter((p) => (seen.has(p.key) ? false : (seen.add(p.key), true)))
    .slice(0, max);
}
