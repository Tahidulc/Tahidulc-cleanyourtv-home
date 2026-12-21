/** The sports routes (server/src/sports/routes.ts), and the board's settings kept on the server (sports.json). */

import {
  type BoardPrefs, type ChannelGameResponse, cleanBoardPrefs, DEFAULT_BOARD_PREFS, type GameResponse, type TeamResponse, type TodayResponse,
} from "../../../shared/sports";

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

const q = (o: Record<string, string>) => new URLSearchParams(o).toString();

export const sportsApi = {
  today: () => call<TodayResponse>("GET", "/api/sports/today"),
  game: (league: string, id: string) => call<GameResponse>("GET", `/api/sports/game?${q({ league, id })}`),
  team: (league: string, id: string) => call<TeamResponse>("GET", `/api/sports/team?${q({ league, id })}`),
  channel: (key: string) => call<ChannelGameResponse>("GET", `/api/sports/channel/${encodeURIComponent(key)}`),
  prefs: () => call<BoardPrefs>("GET", "/api/sports/prefs"),
  savePrefs: (p: BoardPrefs) => call<BoardPrefs>("PUT", "/api/sports/prefs", p),
};

/**
 * The board's settings, one copy for the overlay, the settings panel and the Sports page: loaded once, changed here
 * (listeners told at once, so the board and its preview follow a change as it is made) and saved shortly after.
 */
class BoardSettings {
  value: BoardPrefs = { ...DEFAULT_BOARD_PREFS };
  private loading: Promise<BoardPrefs> | null = null;
  private listeners = new Set<(p: BoardPrefs) => void>();
  private timer = 0;

  load(): Promise<BoardPrefs> {
    if (!this.loading) {
      this.loading = sportsApi
        .prefs()
        .then((p) => {
          this.value = cleanBoardPrefs(p);
          this.emit();
          return this.value;
        })
        .catch(() => this.value);
    }
    return this.loading;
  }

  on(fn: (p: BoardPrefs) => void): () => void {
    this.listeners.add(fn);
    return () => this.listeners.delete(fn);
  }

  set(change: Partial<BoardPrefs>): void {
    this.value = cleanBoardPrefs({ ...this.value, ...change }, this.value);
    this.emit();
    window.clearTimeout(this.timer);
    this.timer = window.setTimeout(() => void this.flush(), 400);
  }

  async flush(): Promise<void> {
    window.clearTimeout(this.timer);
    try {
      this.value = cleanBoardPrefs(await sportsApi.savePrefs(this.value), this.value);
    } catch {
      /* kept here; saved with the next change */
    }
  }

  private emit(): void {
    for (const fn of this.listeners) fn(this.value);
  }
}

export const boardSettings = new BoardSettings();
