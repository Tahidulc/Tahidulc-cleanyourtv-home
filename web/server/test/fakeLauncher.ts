/**
 * A made-up TV launcher link (launcher DeliveryLink, port 47820) on 127.0.0.1 for the sync tests: /hello, /pair (its
 * code is always 4821 here), /pair/confirm (a token), and /sync with last-writer-wins merging, as SYNC.md describes it.
 * Nothing here is a real TV or token.
 */

import http from "node:http";
import type { AddressInfo } from "node:net";

export const CODE = "4821";

export interface FakeItem {
  type: string;
  key: string;
  data: Record<string, unknown>;
  updated: number;
  deleted: boolean;
  from: string;
}

export interface FakeLauncher {
  port: number;
  items: Map<string, FakeItem & { at: number }>;
  calls: Array<{ path: string; token: string | undefined; body: Record<string, unknown> }>;
  /** Put an item as if another device synced it. */
  put(x: FakeItem): void;
  close(): Promise<void>;
}

export function startFakeLauncher(name = "Living room TV"): Promise<FakeLauncher> {
  const items = new Map<string, FakeItem & { at: number }>();
  const tokens = new Set<string>();
  const calls: FakeLauncher["calls"] = [];
  let clock = 1_000;
  const put = (x: FakeItem) => {
    const k = x.type + "|" + x.key;
    const kept = items.get(k);
    if (kept && (kept.updated > x.updated || (kept.updated === x.updated && kept.from >= x.from))) return;
    items.set(k, { ...x, at: ++clock });
  };
  const server = http.createServer((req, res) => {
    const chunks: Buffer[] = [];
    req.on("data", (c) => chunks.push(c));
    req.on("end", () => {
      const body = chunks.length ? JSON.parse(Buffer.concat(chunks).toString("utf8")) : {};
      const token = req.headers["x-token"] as string | undefined;
      calls.push({ path: req.url ?? "", token, body });
      const json = (status: number, o: unknown) => res.writeHead(status, { "content-type": "application/json" }).end(JSON.stringify(o));
      switch (req.url) {
        case "/hello":
          return json(200, { tv: name, features: [] });
        case "/pair":
          return json(200, { ok: true });
        case "/pair/confirm": {
          if (body.code !== CODE) return json(403, { error: "wrong code" });
          const t = "ab".repeat(24);
          tokens.add(t);
          return json(200, { token: t, tv: name });
        }
        case "/sync": {
          if (!token || !tokens.has(token)) return json(401, { error: "not paired" });
          const since = Number(body.since) || 0;
          for (const x of body.items ?? []) put(x);
          const out = [...items.values()].filter((x) => x.at > since).map(({ at: _at, ...x }) => x);
          return json(200, { now: ++clock, items: out });
        }
        default:
          return json(404, { error: "no" });
      }
    });
  });
  return new Promise((resolve) =>
    server.listen(0, "127.0.0.1", () =>
      resolve({
        port: (server.address() as AddressInfo).port,
        items,
        calls,
        put,
        close: () => new Promise<void>((r) => server.close(() => r())),
      }),
    ),
  );
}
