import { mkdtempSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { describe, expect, it } from "vitest";
import { EMPTY_SHA256, sha256Hex, signingKey, signRequest } from "../src/store/sigv4.js";
import { LocalStorage, S3CompatibleStorage, selectStorage } from "../src/store/storage.js";

// AWS's published example credentials (documentation values, not secrets).
const IAM_SECRET = "wJalrXUtnFEMI/K7MDENG+bPxRfiCYEXAMPLEKEY";
const S3_SECRET = "wJalrXUtnFEMI/K7MDENG/bPxRfiCYEXAMPLEKEY";

describe("SigV4 against AWS's published examples", () => {
  it("IAM ListUsers (General Reference example)", () => {
    expect(signingKey(IAM_SECRET, "20150830", "us-east-1", "iam").toString("hex")).toBe(
      "c4afb1cc5771d871763a393e44b703571b55cc28424d1a5e86da6ed3c154a4b9",
    );
    const s = signRequest({
      method: "GET",
      url: "https://iam.amazonaws.com/?Action=ListUsers&Version=2010-05-08",
      headers: { "Content-Type": "application/x-www-form-urlencoded; charset=utf-8", "X-Amz-Date": "20150830T123600Z" },
      payloadHash: EMPTY_SHA256,
      region: "us-east-1",
      service: "iam",
      accessKeyId: "AKIDEXAMPLE",
      secretAccessKey: IAM_SECRET,
    });
    expect(s.canonicalRequest).toBe(
      [
        "GET",
        "/",
        "Action=ListUsers&Version=2010-05-08",
        "content-type:application/x-www-form-urlencoded; charset=utf-8",
        "host:iam.amazonaws.com",
        "x-amz-date:20150830T123600Z",
        "",
        "content-type;host;x-amz-date",
        EMPTY_SHA256,
      ].join("\n"),
    );
    expect(sha256Hex(s.canonicalRequest)).toBe("f536975d06c0309214f805bb90ccff089219ecd68b2577efef23edd43b7e1a59");
    expect(s.signature).toBe("5d672d79c15b13162d9279b0855cfba6789a8edb4c82c400e06b5924a6f2b5d7");
    expect(s.authorization).toBe(
      "AWS4-HMAC-SHA256 Credential=AKIDEXAMPLE/20150830/us-east-1/iam/aws4_request, SignedHeaders=content-type;host;x-amz-date, Signature=5d672d79c15b13162d9279b0855cfba6789a8edb4c82c400e06b5924a6f2b5d7",
    );
  });

  it("S3 GET Object with a Range header (S3 API example)", () => {
    const s = signRequest({
      method: "GET",
      url: "https://examplebucket.s3.amazonaws.com/test.txt",
      headers: { Range: "bytes=0-9", "x-amz-content-sha256": EMPTY_SHA256, "x-amz-date": "20130524T000000Z" },
      payloadHash: EMPTY_SHA256,
      region: "us-east-1",
      service: "s3",
      accessKeyId: "AKIAIOSFODNN7EXAMPLE",
      secretAccessKey: S3_SECRET,
    });
    expect(s.signedHeaders).toBe("host;range;x-amz-content-sha256;x-amz-date");
    expect(s.signature).toBe("f0e8bdb87c964420e857bd35b5d6ed310bd44f0170aba48dd91039c6036bdb41");
  });

  it("S3 PUT Object (S3 API example)", () => {
    const payload = "Welcome to Amazon S3.";
    const hash = sha256Hex(payload);
    expect(hash).toBe("44ce7dd67c959e0d3524ffac1771dfbba87d2b6b4b4e99e42034a8b803f8b072");
    const s = signRequest({
      method: "PUT",
      url: "https://examplebucket.s3.amazonaws.com/test$file.text",
      headers: {
        Date: "Fri, 24 May 2013 00:00:00 GMT",
        "x-amz-date": "20130524T000000Z",
        "x-amz-storage-class": "REDUCED_REDUNDANCY",
        "x-amz-content-sha256": hash,
      },
      payloadHash: hash,
      region: "us-east-1",
      service: "s3",
      accessKeyId: "AKIAIOSFODNN7EXAMPLE",
      secretAccessKey: S3_SECRET,
    });
    expect(s.canonicalRequest.split("\n")[1]).toBe("/test%24file.text");
    expect(s.signature).toBe("98ad721746da40c64f1a55b78f14c238d841ea1380cd77a1b5971af0ece108bd");
  });
});

describe("storage", () => {
  it("S3-compatible PUT carries the signature, content type and cache control, never the secret", async () => {
    const seen: Array<{ url: string; init: RequestInit }> = [];
    const store = new S3CompatibleStorage({
      endpoint: "https://storage.googleapis.com",
      bucket: "my-posters",
      region: "auto",
      accessKeyId: "GOOGEXAMPLEID",
      secretAccessKey: "do-not-leak-this-secret",
      publicBaseUrl: "https://posters.example.com/",
      fetch: async (url, init) => {
        seen.push({ url, init: init ?? {} });
        return new Response(null, { status: 200 });
      },
      now: () => new Date("2026-12-21T20:00:00Z"),
    });
    await store.put("plates/abc.tv.webp", Buffer.from("webp-bytes"), "image/webp", "public, max-age=31536000, immutable");
    expect(seen).toHaveLength(1);
    const { url, init } = seen[0]!;
    expect(url).toBe("https://storage.googleapis.com/my-posters/plates/abc.tv.webp");
    expect(init.method).toBe("PUT");
    const h = init.headers as Record<string, string>;
    expect(h["content-type"]).toBe("image/webp");
    expect(h["cache-control"]).toBe("public, max-age=31536000, immutable");
    expect(h["x-amz-content-sha256"]).toBe(sha256Hex("webp-bytes"));
    expect(h["x-amz-date"]).toBe("20261221T200000Z");
    expect(h.authorization).toMatch(/^AWS4-HMAC-SHA256 Credential=GOOGEXAMPLEID\/20261221\/auto\/s3\/aws4_request, SignedHeaders=cache-control;content-type;host;x-amz-content-sha256;x-amz-date, Signature=[0-9a-f]{64}$/);
    expect(JSON.stringify(seen)).not.toContain("do-not-leak-this-secret");
    expect(store.url("plates/abc.tv.webp")).toBe("https://posters.example.com/plates/abc.tv.webp");
    expect(store.describe()).not.toContain("secret");
  });

  it("retries 5xx and reads a 404 as missing", async () => {
    let n = 0;
    const store = new S3CompatibleStorage({
      endpoint: "https://s3.eu-west-2.amazonaws.com",
      bucket: "b",
      region: "eu-west-2",
      accessKeyId: "id",
      secretAccessKey: "secret",
      sleep: async () => undefined,
      fetch: async (_url, init) => {
        n++;
        if (init?.method === "PUT" && n < 3) return new Response("slow down", { status: 503 });
        return new Response(null, { status: init?.method === "GET" ? 404 : 200 });
      },
    });
    await store.put("posters_manifest.json", Buffer.from("{}"), "application/json", "no-cache");
    expect(n).toBe(3);
    expect(await store.get("posters_manifest.json")).toBeNull();
  });

  it("selects S3 only when a bucket is configured, and names what is missing", () => {
    const dir = mkdtempSync(join(tmpdir(), "store-"));
    expect(selectStorage({}, dir)).toBeInstanceOf(LocalStorage);
    expect(() => selectStorage({ POSTER_S3_BUCKET: "b" }, dir)).toThrow(/POSTER_S3_ENDPOINT, POSTER_S3_ACCESS_KEY_ID, POSTER_S3_SECRET_ACCESS_KEY/);
    const s3 = selectStorage(
      { POSTER_S3_BUCKET: "b", POSTER_S3_ENDPOINT: "https://acc.r2.cloudflarestorage.com", POSTER_S3_ACCESS_KEY_ID: "i", POSTER_S3_SECRET_ACCESS_KEY: "s" },
      dir,
    );
    expect(s3.kind).toBe("s3");
  });

  it("local storage refuses keys that leave the folder", async () => {
    const store = new LocalStorage(mkdtempSync(join(tmpdir(), "store-")));
    await expect(store.put("../escape.json", Buffer.from("x"), "application/json", "no-cache")).rejects.toThrow(/bad object key/);
    await expect(store.put("plates/../../x.webp", Buffer.from("x"), "image/webp", "")).rejects.toThrow(/bad object key/);
    await store.put("plates/ok.webp", Buffer.from("x"), "image/webp", "");
    expect(await store.exists("plates/ok.webp")).toBe(true);
    expect(store.url("plates/ok.webp")).toBe("plates/ok.webp");
  });
});
