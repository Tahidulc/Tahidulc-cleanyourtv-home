/**
 * What the screens share: the channels and groups, what is on now and next (refreshed every minute), and the family's
 * favourites and recent channels (kept by the server in prefs.json). Screens read it and subscribe to changes; nothing
 * here touches the DOM.
 */

import type { ChannelInfo, Prefs, Programme, Status } from "../../../shared/types";
import { api } from "./api";

type Listener = () => void;

export const FAVOURITES = "\u0001fav";
export const RECENT = "\u0001recent";
export const ALL = "\u0001all";

class Store {
  status: Status | null = null;
  channels: ChannelInfo[] = [];
  groups: string[] = [];
  byKey = new Map<string, ChannelInfo>();
  byNumber = new Map<number, ChannelInfo>();
  nowNext: Record<string, [Programme | null, Programme | null]> = {};
  prefs: Prefs = { favourites: [], recent: [], preferHls: false };
  loaded = false;
  private listeners = new Set<Listener>();
  private timer: number | undefined;

  on(fn: Listener): () => void {
    this.listeners.add(fn);
    return () => this.listeners.delete(fn);
  }

  emit(): void {
    for (const fn of this.listeners) fn();
  }

  async refreshStatus(): Promise<Status> {
    this.status = await api.status();
    return this.status;
  }

  private loadingP: Promise<void> | null = null;

  /** The channels loaded (started when not yet). */
  ensure(): Promise<void> {
    if (this.loaded) return Promise.resolve();
    if (!this.loadingP) this.loadingP = this.load().finally(() => (this.loadingP = null));
    return this.loadingP;
  }

  async load(): Promise<void> {
    const [c, p] = await Promise.all([api.channels(), api.prefs()]);
    this.channels = c.channels;
    this.groups = c.groups;
    this.byKey = new Map(c.channels.map((x) => [x.key, x]));
    this.byNumber = new Map();
    for (const x of c.channels) if (!this.byNumber.has(x.number)) this.byNumber.set(x.number, x);
    this.prefs = p;
    await this.refreshNowNext();
    // Loaded once what is on now is known too (screens drawn after ensure() have it).
    this.loaded = true;
    this.emit();
    window.clearInterval(this.timer);
    // Every minute, and again sooner while the guide is still loading on the server.
    this.timer = window.setInterval(() => this.refreshNowNext(), 60_000);
  }

  async refreshNowNext(): Promise<void> {
    try {
      const nn = await api.nowNext();
      this.nowNext = nn.items;
      await this.refreshStatus();
      this.emit();
      if (this.status?.guide.loading) window.setTimeout(() => this.refreshNowNext(), 4000);
    } catch {
      // The server is restarting: the next minute tries again.
    }
  }

  reset(): void {
    window.clearInterval(this.timer);
    this.channels = [];
    this.groups = [];
    this.byKey = new Map();
    this.byNumber = new Map();
    this.nowNext = {};
    this.loaded = false;
    this.loadingP = null;
  }

  /** The channels of a group, or of the favourites, recent or all. */
  list(group: string): ChannelInfo[] {
    if (group === ALL) return this.channels;
    if (group === FAVOURITES) return this.prefs.favourites.map((k) => this.byKey.get(k)).filter((c): c is ChannelInfo => !!c);
    if (group === RECENT) return this.prefs.recent.map((k) => this.byKey.get(k)).filter((c): c is ChannelInfo => !!c);
    return this.channels.filter((c) => c.group === group);
  }

  groupName(group: string): string {
    if (group === ALL) return "All channels";
    if (group === FAVOURITES) return "Favourites";
    if (group === RECENT) return "Recent";
    return group || "Other";
  }

  isFavourite(key: string): boolean {
    return this.prefs.favourites.includes(key);
  }

  async toggleFavourite(key: string): Promise<void> {
    const f = this.isFavourite(key) ? this.prefs.favourites.filter((k) => k !== key) : [...this.prefs.favourites, key];
    this.prefs = { ...this.prefs, favourites: f };
    this.emit();
    this.prefs = await api.savePrefs({ favourites: f });
  }

  /** A channel watched: to the front of recent. */
  watched(key: string): void {
    const r = [key, ...this.prefs.recent.filter((k) => k !== key)].slice(0, 20);
    this.prefs = { ...this.prefs, recent: r };
    api.savePrefs({ recent: r }).catch(() => undefined);
  }

  now(key: string): Programme | null {
    const nn = this.nowNext[key];
    if (!nn) return null;
    const t = Date.now();
    if (nn[0] && nn[0].stop > t) return nn[0];
    if (nn[1] && nn[1].start <= t && nn[1].stop > t) return nn[1];
    return null;
  }

  next(key: string): Programme | null {
    const nn = this.nowNext[key];
    if (!nn) return null;
    const t = Date.now();
    if (nn[0] && nn[0].stop > t) return nn[1];
    return nn[1] && nn[1].start > t ? nn[1] : null;
  }
}

export const store = new Store();
