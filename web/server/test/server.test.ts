import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { afterAll, beforeAll, describe, expect, it } from "vitest";
import type { ChannelsResponse, EpgResponse, NowNextResponse, Status } from "../../shared/types";
import { rewriteHls, unseal } from "../src/proxy";
import { startServer, Running } from "../src/server";
import { FakeProvider, PASS, startFakeProvider, USER } from "./fakeProvider";

describe("rewriteHls", () => {
  it("sends every address in a playlist through the proxy", () => {
    const out = rewriteHls('#EXTM3U\n#EXT-X-KEY:METHOD=AES-128,URI="k.key"\n#EXTINF:4,\nseg1.ts\nhttp://example.invalid/b/seg2.ts\n', "http://example.invalid/a/index.m3u8");
    expect(out).toContain('URI="/proxy?url=http%3A%2F%2Fexample.invalid%2Fa%2Fk.key"');
    expect(out).toContain("/proxy?url=http%3A%2F%2Fexample.invalid%2Fa%2Fseg1.ts");
    expect(out).toContain("/proxy?url=http%3A%2F%2Fexample.invalid%2Fb%2Fseg2.ts");
  });

  it("seals a channel's addresses", () => {
    const out = rewriteHls("#EXTM3U\nseg1.ts\n", "http://example.invalid/live/user/secret/1.m3u8", "x:1");
    expect(out).not.toContain("secret");
    const token = /s=([^&\n]+)/.exec(out)![1];
    expect(unseal(token)).toBe("http://example.invalid/live/user/secret/seg1.ts");
    expect(unseal("bm90LWEtdG9rZW4")).toBeNull();
  });
});

describe("server", () => {
  let fake: FakeProvider;
  let app: Running;
  let dir: string;
  const api = (p: string, init?: RequestInit) => fetch(app.url.replace(/\/$/, "") + p, init);
  const post = (p: string, body: unknown, method = "POST") =>
    api(p, { method, headers: { "content-type": "application/json" }, body: JSON.stringify(body) });

  beforeAll(async () => {
    fake = await startFakeProvider();
    dir = fs.mkdtempSync(path.join(os.tmpdir(), "homefield-test-"));
    app = await startServer({ port: 0, dataDir: dir, quiet: true, staticDir: path.join(dir, "no-ui") });
  });
  afterAll(async () => {
    await app.close();
    await fake.close();
    fs.rmSync(dir, { recursive: true, force: true });
  });

  it("starts with no source", async () => {
    const s = (await (await api("/api/status")).json()) as Status;
    expect(s.configured).toBe(false);
  });

  it("refuses a bad login and keeps nothing", async () => {
    const r = await post("/api/source", { type: "xtream", server: fake.base, username: USER, password: "wrong-pass" });
    expect(r.status).toBe(400);
    const body = await r.json();
    expect(body.error).toBe("The login wasn't accepted");
    expect(fs.existsSync(path.join(dir, "config.json"))).toBe(false);
  });

  it("signs in with Xtream, keeps the login with mode 600 and never shows it", async () => {
    const r = await post("/api/source", { type: "xtream", server: fake.base, username: USER, password: PASS });
    expect(r.status).toBe(200);
    const s = (await r.json()) as Status;
    expect(s.source?.describe).toBe("Xtream Codes · 127.0.0.1");
    expect(s.channels).toBe(12);
    const mode = fs.statSync(path.join(dir, "config.json")).mode & 0o777;
    expect(mode).toBe(0o600);
    const ch = await (await api("/api/channels")).text();
    expect(ch).not.toContain(PASS);
    const list = JSON.parse(ch) as ChannelsResponse;
    expect(list.groups).toEqual(["News", "Sport", "Movies", "Documentary", "Kids", "Music"]);
    expect(list.channels[0]).toMatchObject({ key: "x:1", kind: "ts", hasAlt: true, number: 1 });
  });

  it("plays a channel through /api/stream and its HLS fallback", async () => {
    const r = await api("/api/stream/" + encodeURIComponent("x:1"));
    expect(r.status).toBe(200);
    const b = Buffer.from(await r.arrayBuffer());
    expect(b[0]).toBe(0x47);
    const hls = await (await api("/api/stream/" + encodeURIComponent("x:1") + "?alt=1")).text();
    expect(hls).toContain("#EXTM3U");
    expect(hls).toContain("/proxy?s=");
    expect(hls).not.toContain(PASS);
    const seg = /^\/proxy\?s=.*$/m.exec(hls)![0];
    const sr = await api(seg);
    expect(sr.status).toBe(200);
    expect(Buffer.from(await sr.arrayBuffer())[0]).toBe(0x47);
  });

  it("loads the gzip'd M3U guide and answers now/next and the grid", async () => {
    const r = await post("/api/source", { type: "m3u", m3uUrl: fake.base + "/list.m3u" });
    expect(r.status).toBe(200);
    await app.library.loadGuide(false);
    const s = (await (await api("/api/status")).json()) as Status;
    expect(s.guide.programmes).toBeGreaterThan(50);
    expect(s.source?.hasGuide).toBe(true);
    const nn = (await (await api("/api/nownext")).json()) as NowNextResponse;
    const keys = Object.keys(nn.items);
    expect(keys.length).toBe(12); // the channel with no tvg-id matched by name
    expect(nn.items[keys[0]][0]?.title).toBeTruthy();
    const now = Date.now();
    const epg = (await (await post("/api/epg", { keys: keys.slice(0, 2), from: now, to: now + 3 * 3600_000 })).json()) as EpgResponse;
    expect(Object.keys(epg.programmes)).toHaveLength(2);
    expect(fs.existsSync(path.join(dir, "guide-cache.json"))).toBe(true);
  });

  it("proxies with redirects and Range", async () => {
    const r = await api("/proxy?url=" + encodeURIComponent(fake.base + "/redirect"), { headers: { range: "bytes=2-5" } });
    expect(r.status).toBe(206);
    expect(await r.text()).toBe("2345");
    expect(r.headers.get("content-range")).toBe("bytes 2-5/16");
    expect((await api("/proxy?url=file%3A%2F%2F%2Fetc%2Fpasswd")).status).toBe(400);
  });

  it("refuses other sites and other host names", async () => {
    expect((await api("/api/status", { headers: { "sec-fetch-site": "cross-site" } })).status).toBe(403);
    const http = await import("node:http");
    const status = await new Promise<number>((resolve) => {
      http.get({ host: "127.0.0.1", port: app.port, path: "/api/status", headers: { host: "evil.example.invalid" } }, (res) => {
        res.resume();
        resolve(res.statusCode ?? 0);
      });
    });
    expect(status).toBe(403);
  });

  it("keeps favourites and signs out", async () => {
    const p = await (await post("/api/prefs", { favourites: ["a", "b"] }, "PUT")).json();
    expect(p.favourites).toEqual(["a", "b"]);
    expect(fs.statSync(path.join(dir, "prefs.json")).mode & 0o777).toBe(0o600);
    await api("/api/source", { method: "DELETE" });
    expect(fs.existsSync(path.join(dir, "config.json"))).toBe(false);
  });
});
