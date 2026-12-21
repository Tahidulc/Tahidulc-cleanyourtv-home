/**
 * What the family chose for their live channels, kept by the server in its data folder (each file mode 600), as the TV
 * app keeps prefs/ChannelEdits, Categories, Merges, Parental, Profiles and Kids:
 *
 *   live-edits.json   each channel's own name, logo and whether it is hidden (by its stable key); the groups hidden,
 *                     renamed and placed; manual orders; channels merged by hand; each channel's chosen version; settings
 *   parental.json     the PIN (a salted scrypt hash only), the channels and groups it locks, hide mode, Settings locked
 *   profiles.json     Who's watching: the profiles, the one in use, Ask at start, each Kids profile's allowed lists
 *
 * Every change bumps `rev`, so the channel lists (lineup.ts) are made again only when something changed.
 */

import crypto from "node:crypto";
import type { DataDir } from "../config";
import type { LiveSettings, ParentalChange, ParentalState, Profile, ProfilesResponse } from "../../../shared/live";
import { PROFILE_COLOURS, PROFILE_ICONS, PROFILE_MAX } from "../../../shared/live";

// The Kids rules are shared with the UI (its profile editor shows which categories a Kids profile gets).
export { kidsAllows, kidsName } from "../../../shared/live";

export interface ChannelRec {
  hidden?: boolean;
  name?: string;
  logo?: string;
}

export interface EditsFile {
  records: Record<string, ChannelRec>;
  groups: { hidden: string[]; order: string[]; names: Record<string, string> };
  /** group → its channels' keys in the family's order. */
  orders: Record<string, string[]>;
  /** merged key → the key it is merged into. */
  merges: Record<string, string>;
  /** a channel's row key → the version chosen to play. */
  quality: Record<string, string>;
  settings: LiveSettings;
}

interface ParentalFile {
  salt: string;
  hash: string;
  channels: string[];
  groups: string[];
  hide: boolean;
  settings: boolean;
}

interface ProfilesFile {
  list: Profile[];
  active: number;
  ask: boolean;
}

export const DEFAULT_SETTINGS: LiveSettings = {
  mergeVersions: true,
  quality: "best",
  sort: "playlist",
  guideShiftMin: 0,
  pictureLookup: true,
  recordBefore: 2,
  recordAfter: 5,
};

/** The PIN, once right, keeps everything open this long at most (until the server stops, as the TV until left). */
export const OPEN_MS = 4 * 3600_000;
export const TRIES = 5;
export const WAIT_MS = 30_000;
export const NAME_MAX = 60;

const strings = (v: unknown, max = 20000): string[] => (Array.isArray(v) ? v.map(String).slice(0, max) : []);
const bool = (v: unknown, d: boolean) => (typeof v === "boolean" ? v : d);
const clamp = (v: unknown, lo: number, hi: number, d: number) => {
  const n = Number(v);
  return Number.isFinite(n) ? Math.max(lo, Math.min(hi, Math.round(n))) : d;
};

export function cleanSettings(p: Partial<LiveSettings> | undefined, base: LiveSettings = DEFAULT_SETTINGS): LiveSettings {
  const s = p ?? {};
  return {
    mergeVersions: bool(s.mergeVersions, base.mergeVersions),
    quality: ["best", "uhd", "fhd", "hd", "sd"].includes(String(s.quality)) ? (s.quality as LiveSettings["quality"]) : base.quality,
    sort: ["playlist", "name", "number", "manual"].includes(String(s.sort)) ? (s.sort as LiveSettings["sort"]) : base.sort,
    guideShiftMin: clamp(s.guideShiftMin, -720, 720, base.guideShiftMin),
    pictureLookup: bool(s.pictureLookup, base.pictureLookup),
    recordBefore: clamp(s.recordBefore, 0, 30, base.recordBefore),
    recordAfter: clamp(s.recordAfter, 0, 60, base.recordAfter),
  };
}

function cleanProfile(p: Partial<Profile>, id: number): Profile {
  const name = String(p.name ?? "").trim().slice(0, 24);
  const kids = !!p.kids && id !== 0;
  const out: Profile = {
    id,
    name: name || (id === 0 ? "Family" : "Profile"),
    colour: clamp(p.colour, 0, PROFILE_COLOURS.length - 1, 0),
    icon: PROFILE_ICONS.includes(String(p.icon ?? "")) ? String(p.icon ?? "") : "",
    kids,
  };
  if (kids) {
    out.allowGroups = strings(p.allowGroups, 2000);
    out.denyGroups = strings(p.denyGroups, 2000);
    out.allowChannels = strings(p.allowChannels, 5000);
    out.denyChannels = strings(p.denyChannels, 5000);
  }
  return out;
}

export class LiveState {
  rev = 1;
  edits: EditsFile;
  private parental: ParentalFile;
  private profiles: ProfilesFile;
  private openUntil = 0;
  private wrong = 0;
  private waitUntil = 0;
  private listeners = new Set<() => void>();

  constructor(readonly data: DataDir, private readonly now: () => number = Date.now) {
    const e = data.readJson<Partial<EditsFile>>("live-edits.json") ?? {};
    const g = (e.groups ?? {}) as Partial<EditsFile["groups"]>;
    this.edits = {
      records: e.records && typeof e.records === "object" ? e.records : {},
      groups: { hidden: strings(g.hidden), order: strings(g.order), names: g.names && typeof g.names === "object" ? g.names : {} },
      orders: e.orders && typeof e.orders === "object" ? e.orders : {},
      merges: e.merges && typeof e.merges === "object" ? e.merges : {},
      quality: e.quality && typeof e.quality === "object" ? e.quality : {},
      settings: cleanSettings(e.settings),
    };
    const p = data.readJson<Partial<ParentalFile>>("parental.json") ?? {};
    this.parental = {
      salt: String(p.salt ?? ""),
      hash: String(p.hash ?? ""),
      channels: strings(p.channels),
      groups: strings(p.groups),
      hide: !!p.hide,
      settings: !!p.settings,
    };
    const pr = data.readJson<Partial<ProfilesFile>>("profiles.json") ?? {};
    const list = Array.isArray(pr.list) ? pr.list.map((x) => cleanProfile(x, clamp(x.id, 0, 99, 0))) : [];
    if (!list.some((x) => x.id === 0)) list.unshift(cleanProfile({ name: "Family" }, 0));
    this.profiles = { list: list.slice(0, PROFILE_MAX), active: Number(pr.active) || 0, ask: pr.ask !== false };
    if (!this.profiles.list.some((x) => x.id === this.profiles.active)) this.profiles.active = 0;
    this.applyProfilePrefs();
  }

  on(fn: () => void): () => void {
    this.listeners.add(fn);
    return () => this.listeners.delete(fn);
  }

  private changed(): void {
    this.rev++;
    for (const fn of this.listeners) fn();
  }

  saveEdits(): void {
    this.data.writeJson("live-edits.json", this.edits);
    this.changed();
  }

  get settings(): LiveSettings {
    return this.edits.settings;
  }

  // ---- parental control -------------------------------------------------------------------------------------------

  hasPin(): boolean {
    return !!this.parental.hash;
  }

  /** Whether everything locked is open now (no PIN at all, or the PIN entered within OPEN_MS). */
  open(): boolean {
    return !this.hasPin() || this.now() < this.openUntil;
  }

  parentalState(): ParentalState {
    return {
      hasPin: this.hasPin(),
      openUntil: this.hasPin() && this.open() ? this.openUntil : 0,
      hide: this.parental.hide,
      settingsLocked: this.parental.settings,
      channels: [...this.parental.channels],
      groups: [...this.parental.groups],
      waitUntil: this.waitUntil > this.now() ? this.waitUntil : 0,
    };
  }

  isLocked(key: string, group: string): boolean {
    if (!this.hasPin()) return false;
    return this.parental.channels.includes(key) || this.parental.groups.includes(group);
  }

  get hideLocked(): boolean {
    return this.parental.hide;
  }

  private hashOf(pin: string, salt: string): string {
    return crypto.scryptSync(pin, salt, 32).toString("hex");
  }

  /** The PIN tried: right opens everything locked; five wrong in a row wait 30 seconds. An Error in plain words. */
  enterPin(pin: string): void {
    if (!this.hasPin()) return;
    const t = this.now();
    if (t < this.waitUntil) throw new Error(`Too many tries. Try again in ${Math.ceil((this.waitUntil - t) / 1000)} seconds`);
    const right = crypto.timingSafeEqual(Buffer.from(this.hashOf(String(pin ?? ""), this.parental.salt), "hex"), Buffer.from(this.parental.hash, "hex"));
    if (!right) {
      this.wrong++;
      if (this.wrong >= TRIES) {
        this.wrong = 0;
        this.waitUntil = t + WAIT_MS;
      }
      throw new Error("That PIN isn't right");
    }
    this.wrong = 0;
    this.openUntil = t + OPEN_MS;
    this.changed();
  }

  /** Locked again (Lock now). */
  lock(): void {
    this.openUntil = 0;
    this.changed();
  }

  /** A change to parental control: needs the PIN (given now, or entered within OPEN_MS) once one is set. */
  changeParental(c: ParentalChange): void {
    if (this.hasPin() && !this.open()) {
      if (typeof c.pin !== "string") throw new Error("Enter the PIN first");
      this.enterPin(c.pin);
    }
    const p = this.parental;
    if (typeof c.newPin === "string") {
      if (c.newPin === "") {
        p.salt = p.hash = "";
        p.channels = [];
        p.groups = [];
        p.hide = p.settings = false;
      } else {
        if (!/^\d{4}$/.test(c.newPin)) throw new Error("The PIN is four numbers");
        p.salt = crypto.randomBytes(16).toString("hex");
        p.hash = this.hashOf(c.newPin, p.salt);
        this.openUntil = this.now() + OPEN_MS;
      }
    }
    if (!this.hasPin() && (c.lockChannel?.on || c.lockGroup?.on || c.hide || c.settingsLocked)) throw new Error("Set a PIN first");
    if (typeof c.hide === "boolean") p.hide = c.hide;
    if (typeof c.settingsLocked === "boolean") p.settings = c.settingsLocked;
    const toggle = (list: string[], v: string, on: boolean) => (on ? (list.includes(v) ? list : [...list, v]) : list.filter((x) => x !== v));
    if (c.lockChannel) p.channels = toggle(p.channels, String(c.lockChannel.key), !!c.lockChannel.on);
    if (c.lockGroup) p.groups = toggle(p.groups, String(c.lockGroup.name), !!c.lockGroup.on);
    this.data.writeJson("parental.json", p);
    this.changed();
  }

  // ---- profiles ---------------------------------------------------------------------------------------------------

  profilesState(): ProfilesResponse {
    return { list: this.profiles.list.map((p) => ({ ...p })), active: this.profiles.active, ask: this.profiles.ask };
  }

  activeProfile(): Profile {
    return this.profiles.list.find((p) => p.id === this.profiles.active) ?? this.profiles.list[0];
  }

  /** The profile in use's favourites and recent channels: prefs.json for the first, prefs.p<id>.json for the others. */
  private applyProfilePrefs(): void {
    const id = this.profiles.active;
    this.data.prefsFile = id === 0 ? "prefs.json" : `prefs.p${id}.json`;
  }

  private saveProfiles(): void {
    this.data.writeJson("profiles.json", this.profiles);
    this.applyProfilePrefs();
    this.changed();
  }

  /**
   * A profile put in use. Leaving a Kids profile (or going into one from a profile the parents' PIN protects) asks for
   * the PIN when one is set.
   */
  useProfile(id: number, pin?: string): void {
    const p = this.profiles.list.find((x) => x.id === id);
    if (!p) throw new Error("No such profile");
    if (this.activeProfile().kids && !p.kids && this.hasPin() && !this.open()) {
      if (typeof pin !== "string") throw new Error("Enter the PIN first");
      this.enterPin(pin);
    }
    this.profiles.active = id;
    this.saveProfiles();
  }

  /** A profile added (id < 0) or changed; the parents' PIN is needed to change a Kids profile or make one. */
  saveProfile(input: Partial<Profile>, pin?: string): Profile {
    const id = Number(input.id ?? -1);
    const had = this.profiles.list.find((x) => x.id === id);
    if ((input.kids || had?.kids) && this.hasPin() && !this.open()) {
      if (typeof pin !== "string") throw new Error("Enter the PIN first");
      this.enterPin(pin);
    }
    if (this.activeProfile().kids) throw new Error("Leave the Kids profile first");
    if (had) {
      const next = cleanProfile({ ...had, ...input }, id);
      this.profiles.list = this.profiles.list.map((x) => (x.id === id ? next : x));
      this.saveProfiles();
      return next;
    }
    if (this.profiles.list.length >= PROFILE_MAX) throw new Error(`Homefield keeps ${PROFILE_MAX} profiles at most`);
    const nextId = Math.max(0, ...this.profiles.list.map((x) => x.id)) + 1;
    const made = cleanProfile(input, nextId);
    this.profiles.list.push(made);
    this.saveProfiles();
    return made;
  }

  deleteProfile(id: number): void {
    if (id === 0) throw new Error("The first profile stays");
    if (this.activeProfile().kids) throw new Error("Leave the Kids profile first");
    this.profiles.list = this.profiles.list.filter((x) => x.id !== id);
    if (this.profiles.active === id) this.profiles.active = 0;
    this.data.remove(`prefs.p${id}.json`);
    this.saveProfiles();
  }

  setAsk(on: boolean): void {
    this.profiles.ask = on;
    this.saveProfiles();
  }
}

/** A name of the family's own, tidied (at most NAME_MAX characters); "" for the playlist's. */
export function cleanName(s: unknown): string {
  return String(s ?? "").replace(/\s+/g, " ").trim().slice(0, NAME_MAX);
}
