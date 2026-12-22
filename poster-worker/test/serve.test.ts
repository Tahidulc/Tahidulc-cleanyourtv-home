import { mkdirSync, mkdtempSync, writeFileSync } from "node:fs";
import type { AddressInfo } from "node:net";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { afterEach, describe, expect, it } from "vitest";
import { createPosterServer, parseEvery, resolveServedPath, tokenMatches, type ServeOptions } from "../src/serve.js";

const servers: Array<{ close: () => void }> = [];
afterEach(() => {
  for (const s of servers.splice(0)) s.close();
});

function outDir(): string {
  const dir = mkdtempSync(join(tmpdir(), "serve-"));
  writeFileSync(join(dir, "posters_manifest.json"), '{"version":1}');
  mkdirSync(join(dir, "plates"));
  writeFileSync(join(dir, "plates", "abc.tv.webp"), Buffer.from("RIFF0000WEBP"));
  mkdirSync(join(dir, "poses", "espn-1"), { recursive: true });
  writeFileSync(join(dir, "poses", "espn-1", "frontal.webp"), Buffer.from("RIFF0000WEBP"));
  mkdirSync(join(dir, ".cache", "photos"), { recursive: true });
  writeFileSync(join(dir, ".cache", "photos", "a.jpg"), "jpg");
  writeFileSync(join(dir, "secret.env"), "KEY=1");
  return dir;
}

async function start(opts: ServeOptions): Promise<string> {
  const server = createPosterServer(opts);
  await new Promise<void>((r) => server.listen(0, "127.0.0.1", r));
  servers.push(server);
  return `http://127.0.0.1:${(server.address() as AddressInfo).port}`;
}

describe("serve: read-only files on the home network", () => {
  it("serves the manifest, plates and poses with the right types, cache rules and CORS", async () => {
    const base = await start({ root: outDir() });
    const m = await fetch(`${base}/posters_manifest.json`);
    expect(m.status).toBe(200);
    expect(m.headers.get("content-type")).toBe("application/json; charset=utf-8");
    expect(m.headers.get("cache-control")).toBe("no-cache");
    expect(m.headers.get("access-control-allow-origin")).toBe("*");
    expect(await m.json()).toEqual({ version: 1 });
    const etag = m.headers.get("etag")!;
    expect((await fetch(`${base}/posters_manifest.json`, { headers: { "if-none-match": etag } })).status).toBe(304);

    const p = await fetch(`${base}/plates/abc.tv.webp`);
    expect(p.headers.get("content-type")).toBe("image/webp");
    expect(p.headers.get("cache-control")).toContain("immutable");
    const pose = await fetch(`${base}/poses/espn-1/frontal.webp`);
    expect(pose.status).toBe(200);
    expect(pose.headers.get("cache-control")).toContain("private");

    const opt = await fetch(`${base}/posters_manifest.json`, { method: "OPTIONS" });
    expect(opt.status).toBe(204);
    expect(opt.headers.get("access-control-allow-methods")).toContain("GET");
  });

  it("refuses writes, traversal, dot folders and unknown file types", async () => {
    const base = await start({ root: outDir() });
    expect((await fetch(`${base}/posters_manifest.json`, { method: "PUT", body: "x" })).status).toBe(405);
    expect((await fetch(`${base}/.cache/photos/a.jpg`)).status).toBe(404);
    expect((await fetch(`${base}/%2e%2e/etc/passwd`)).status).toBe(404);
    expect((await fetch(`${base}/plates/..%2f..%2fsecret.env`)).status).toBe(404);
    expect((await fetch(`${base}/secret.env`)).status).toBe(404);
    expect((await fetch(`${base}/plates/missing.webp`)).status).toBe(404);
    expect(resolveServedPath("/srv/out", "/plates/../../x.json")).toBeNull();
    expect(resolveServedPath("/srv/out", "/a.json.tmp-1-2")).toBeNull();
    expect(resolveServedPath("/srv/out", "/plates/a.webp")).toBe("/srv/out/plates/a.webp");
  });
});

describe("serve: POST /hooks/fixture", () => {
  const body = JSON.stringify({ league: "PL", fixtureId: "761001" });

  it("is refused while POSTER_WEBHOOK_TOKEN is unset", async () => {
    let called = 0;
    const base = await start({ root: outDir(), onFixture: async () => void called++ });
    const r = await fetch(`${base}/hooks/fixture`, { method: "POST", body, headers: { "x-poster-token": "anything" } });
    expect(r.status).toBe(503);
    expect(called).toBe(0);
  });

  it("needs the exact token, validates the body, then regenerates that fixture", async () => {
    const asked: string[] = [];
    const base = await start({
      root: outDir(),
      token: "let-me-in",
      onFixture: async (league, id) => {
        asked.push(`${league}/${id}`);
        return { fixtures: 1 };
      },
    });
    expect((await fetch(`${base}/hooks/fixture`, { method: "POST", body })).status).toBe(401);
    expect((await fetch(`${base}/hooks/fixture`, { method: "POST", body, headers: { "x-poster-token": "let-me-i" } })).status).toBe(401);
    expect((await fetch(`${base}/hooks/fixture`, { method: "POST", body: "nope", headers: { "x-poster-token": "let-me-in" } })).status).toBe(400);
    expect(
      (await fetch(`${base}/hooks/fixture`, { method: "POST", body: JSON.stringify({ league: "PL", fixtureId: "../x" }), headers: { "x-poster-token": "let-me-in" } })).status,
    ).toBe(400);
    expect((await fetch(`${base}/hooks/fixture`, { headers: { "x-poster-token": "let-me-in" } })).status).toBe(405);
    const ok = await fetch(`${base}/hooks/fixture?wait=1`, { method: "POST", body, headers: { "x-poster-token": "let-me-in" } });
    expect(ok.status).toBe(200);
    expect(await ok.json()).toEqual({ ok: true, league: "PL", fixtureId: "761001", result: { fixtures: 1 } });
    const queued = await fetch(`${base}/hooks/fixture`, { method: "POST", body, headers: { "x-poster-token": "let-me-in" } });
    expect(queued.status).toBe(202);
    await new Promise((r) => setTimeout(r, 20));
    expect(asked).toEqual(["PL/761001", "PL/761001"]);
  });

  it("compares tokens in constant time and parses --every", () => {
    expect(tokenMatches("abc", "abc")).toBe(true);
    expect(tokenMatches("abc", "abcd")).toBe(false);
    expect(tokenMatches(undefined, "abc")).toBe(false);
    expect(tokenMatches("abc", undefined)).toBe(false);
    expect(parseEvery("6h")).toBe(6 * 3_600_000);
    expect(parseEvery("30m")).toBe(1_800_000);
    expect(parseEvery("1d")).toBe(86_400_000);
    expect(parseEvery("soon")).toBeNull();
  });
});
