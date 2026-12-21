/**
 * Live TV's own API (/api/live/*, server/src/live/routes.ts) and what the screens share of it: parental control,
 * profiles, reminders and recordings, loaded once and kept here as they change. Nothing here touches the DOM.
 */

import type {
  CatchupAnswer,
  EditOp,
  EditsResponse,
  LiveSettings,
  ParentalChange,
  ParentalState,
  PictureAnswer,
  PictureCandidate,
  PictureChoice,
  PlaylistInput,
  PlaylistsResponse,
  Profile,
  ProfilesResponse,
  RecordInput,
  Recording,
  Reminder,
} from "../../../shared/live";
import { forgetGuide } from "../data/epg";
import { store } from "../data/store";

async function call<T>(method: string, path: string, body?: unknown): Promise<T> {
  const r = await fetch(path, {
    method,
    headers: body === undefined ? undefined : { "content-type": "application/json" },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  const data = await r.json().catch(() => ({}));
  if (!r.ok) throw new Error((data as { error?: string }).error || `The server answered ${r.status}`);
  return data as T;
}

const enc = encodeURIComponent;

export const liveApi = {
  playlists: () => call<PlaylistsResponse>("GET", "/api/live/playlists"),
  addPlaylist: (p: PlaylistInput) => call<PlaylistsResponse>("POST", "/api/live/playlists", p),
  setActive: (id: string) => call<PlaylistsResponse>("POST", "/api/live/playlists/active", { id }),
  changePlaylist: (id: string, c: { name?: string; shown?: boolean }) => call<PlaylistsResponse>("POST", `/api/live/playlists/${enc(id)}`, c),
  removePlaylist: (id: string) => call<PlaylistsResponse>("DELETE", `/api/live/playlists/${enc(id)}`),
  edits: () => call<EditsResponse>("GET", "/api/live/edits"),
  edit: (op: EditOp) => call<EditsResponse>("POST", "/api/live/edit", op),
  settings: () => call<LiveSettings>("GET", "/api/live/settings"),
  saveSettings: (s: Partial<LiveSettings>) => call<LiveSettings>("POST", "/api/live/settings", s),
  parental: () => call<ParentalState>("GET", "/api/live/parental"),
  changeParental: (c: ParentalChange) => call<ParentalState>("POST", "/api/live/parental", c),
  enterPin: (pin: string) => call<ParentalState>("POST", "/api/live/pin", { pin }),
  lock: () => call<ParentalState>("POST", "/api/live/lock", {}),
  profiles: () => call<ProfilesResponse>("GET", "/api/live/profiles"),
  saveProfile: (p: Partial<Profile>) => call<ProfilesResponse>("POST", "/api/live/profiles", p),
  useProfile: (id: number) => call<ProfilesResponse>("POST", "/api/live/profiles/use", { id }),
  setAsk: (on: boolean) => call<ProfilesResponse>("POST", "/api/live/profiles/ask", { on }),
  deleteProfile: (id: number) => call<ProfilesResponse>("DELETE", `/api/live/profiles/${id}`),
  reminders: () => call<Reminder[]>("GET", "/api/live/reminders"),
  remind: (key: string, start: number) => call<Reminder[]>("POST", "/api/live/reminders", { key, start }),
  remindAgain: (id: string) => call<Reminder[]>("POST", `/api/live/reminders/${enc(id)}/again`, {}),
  forget: (id: string) => call<Reminder[]>("DELETE", `/api/live/reminders/${enc(id)}`),
  recordings: () => call<Recording[]>("GET", "/api/live/recordings"),
  record: (r: RecordInput) => call<Recording[]>("POST", "/api/live/recordings", r),
  stopRecording: (id: string) => call<Recording[]>("POST", `/api/live/recordings/${enc(id)}/stop`, {}),
  deleteRecording: (id: string) => call<Recording[]>("DELETE", `/api/live/recordings/${enc(id)}`),
  picture: (key: string, start: number) => call<PictureAnswer>("GET", `/api/live/picture?key=${enc(key)}&start=${start}`),
  candidates: (key: string, start: number, q: string) =>
    call<PictureCandidate[]>("GET", `/api/live/picture/candidates?key=${enc(key)}&start=${start}&q=${enc(q)}`),
  choosePicture: (c: PictureChoice) => call<PictureAnswer>("POST", "/api/live/picture", c),
  catchup: (key: string, start: number, end?: number) => call<CatchupAnswer>("POST", "/api/live/catchup", { key, start, end }),
};

/** A recording's HLS playlist (byte ranges of its one file). */
export function recordingUrl(id: string): string {
  return `/api/live/recordings/${enc(id)}/index.m3u8`;
}

const CLOSED: ParentalState = { hasPin: false, openUntil: 0, hide: false, settingsLocked: false, channels: [], groups: [], waitUntil: 0 };

class LiveData {
  parental: ParentalState = CLOSED;
  profiles: ProfilesResponse = { list: [], active: 0, ask: false };
  reminders: Reminder[] = [];
  recordings: Recording[] = [];
  loaded = false;
  private listeners = new Set<() => void>();
  private loading: Promise<void> | null = null;

  on(fn: () => void): () => void {
    this.listeners.add(fn);
    return () => this.listeners.delete(fn);
  }

  private emit(): void {
    for (const fn of this.listeners) fn();
  }

  /** Loaded (started when not yet). */
  ensure(): Promise<void> {
    if (this.loaded) return Promise.resolve();
    if (!this.loading) this.loading = this.load().finally(() => (this.loading = null));
    return this.loading;
  }

  async load(): Promise<void> {
    const [parental, profiles, reminders, recordings] = await Promise.all([liveApi.parental(), liveApi.profiles(), liveApi.reminders(), liveApi.recordings()]);
    Object.assign(this, { parental, profiles, reminders, recordings, loaded: true });
    this.emit();
  }

  set(part: Partial<Pick<LiveData, "parental" | "profiles" | "reminders" | "recordings">>): void {
    Object.assign(this, part);
    this.emit();
  }

  reset(): void {
    Object.assign(this, { parental: CLOSED, profiles: { list: [], active: 0, ask: false }, reminders: [], recordings: [], loaded: false });
  }

  get profile(): Profile | undefined {
    return this.profiles.list.find((p) => p.id === this.profiles.active) ?? this.profiles.list[0];
  }

  get kids(): boolean {
    return !!this.profile?.kids;
  }

  /** What is locked is open now (the PIN entered a moment ago, or there is no PIN). */
  get open(): boolean {
    return !this.parental.hasPin || this.parental.openUntil > Date.now();
  }

  reminder(key: string, start: number): Reminder | undefined {
    return this.reminders.find((r) => r.key === key && r.start === start);
  }

  recording(key: string, start: number): Recording | undefined {
    return this.recordings.find((r) => r.key === key && r.start === start && r.state !== "failed");
  }
}

export const liveData = new LiveData();

/** The channels read again after an edit, a profile or a PIN changed what is listed (and the guide when it moved). */
export async function refreshChannels(guideMoved = false): Promise<void> {
  if (guideMoved) forgetGuide();
  await store.load();
}
