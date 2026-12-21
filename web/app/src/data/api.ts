/** The server's JSON API (server/src/server.ts lists the routes). Errors come back as Error with the server's words. */

import type { ChannelsResponse, EpgResponse, NowNextResponse, Prefs, SourceInput, Status } from "../../../shared/types";

export async function call<T>(method: string, path: string, body?: unknown): Promise<T> {
  const r = await fetch(path, {
    method,
    headers: body === undefined ? undefined : { "content-type": "application/json" },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  const data = await r.json().catch(() => ({}));
  if (!r.ok) throw new Error((data as { error?: string }).error || `The server answered ${r.status}`);
  return data as T;
}

export const api = {
  status: () => call<Status>("GET", "/api/status"),
  signIn: (s: SourceInput) => call<Status>("POST", "/api/source", s),
  signOut: () => call<Status>("DELETE", "/api/source"),
  reload: () => call<Status>("POST", "/api/reload"),
  channels: () => call<ChannelsResponse>("GET", "/api/channels"),
  nowNext: () => call<NowNextResponse>("GET", "/api/nownext"),
  epg: (keys: string[], from: number, to: number) => call<EpgResponse>("POST", "/api/epg", { keys, from, to }),
  prefs: () => call<Prefs>("GET", "/api/prefs"),
  savePrefs: (p: Partial<Prefs>) => call<Prefs>("PUT", "/api/prefs", p),
};

/** An upstream picture (a logo, later a poster) through the server's proxy; "" stays "". */
export function viaProxy(url: string): string {
  return url ? "/proxy?url=" + encodeURIComponent(url) : "";
}

/** Where a channel plays from (the server adds the provider's address and login). */
export function streamUrl(key: string, alt = false): string {
  return new URL("/api/stream/" + encodeURIComponent(key) + (alt ? "?alt=1" : ""), location.href).toString();
}
