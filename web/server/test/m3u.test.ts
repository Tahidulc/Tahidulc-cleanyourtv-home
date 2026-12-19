import { readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";
import { attributes, isVod, parseM3u, streamKind } from "../src/sources/m3u";

const sample = readFileSync(new URL("./fixtures/sample.m3u", import.meta.url), "utf8");

describe("parseM3u", () => {
  const r = parseM3u(sample);

  it("reads the guide address from the header (the first of a list)", () => {
    expect(r.guideUrl).toBe("http://example.invalid/guide.xml.gz");
  });

  it("keeps live channels and sets films and series apart", () => {
    expect(r.channels.map((c) => c.name)).toEqual(["News One HD", "Sport Arena", "Bare Channel", "News One HD"]);
    expect(r.skipped).toBe(2);
    expect(r.vod.map((v) => v.name)).toEqual(["A Film (2020)", "Show S01E01"]);
    expect(r.vod[0].type).toBe("movie");
  });

  it("reads attributes, groups, numbers and #EXTVLCOPT", () => {
    const [news, sport, bare] = r.channels;
    expect(news).toMatchObject({ tvgId: "news.one", group: "News", number: 101, logo: "http://example.invalid/logos/news1.png" });
    expect(sport).toMatchObject({ group: "Sport, Live", userAgent: "TestAgent/1.0", referrer: "http://example.invalid/" });
    expect(bare).toMatchObject({ group: "Misc", number: 0, tvgId: "" });
  });

  it("makes keys unique and stable", () => {
    expect(r.channels[0].key).toBe("news.one|News One HD");
    expect(r.channels[3].key).toBe("news.one|News One HD#2");
  });

  it("takes catch-up from the header for every entry", () => {
    expect(r.channels[0]).toMatchObject({ catchup: "default", archiveDays: 2 });
  });

  it("copes with an empty or headerless list", () => {
    expect(parseM3u("").channels).toEqual([]);
    expect(parseM3u("http://example.invalid/a.ts\n").channels[0].name).toBe("a.ts");
  });
});

describe("attributes", () => {
  it("reads quoted, single-quoted and bare values and the title after the first comma outside quotes", () => {
    const t: [string | null] = [null];
    const a = attributes(`-1 tvg-id="a,b" group-title='G' tvg-chno=7,Title, with comma`, t);
    expect(a).toEqual({ "tvg-id": "a,b", "group-title": "G", "tvg-chno": "7" });
    expect(t[0]).toBe("Title, with comma");
  });
});

describe("isVod and streamKind", () => {
  it("knows films from live channels", () => {
    expect(isVod("http://example.invalid/live/1.ts", undefined)).toBe(false);
    expect(isVod("http://example.invalid/x/1.mkv?x=1", undefined)).toBe(true);
    expect(isVod("http://example.invalid/1", "series")).toBe(true);
    expect(isVod("http://example.invalid/1", "live")).toBe(false);
  });

  it("picks the browser player for a stream", () => {
    expect(streamKind("http://example.invalid/a/index.m3u8?t=1")).toBe("hls");
    expect(streamKind("http://example.invalid/live/u/p/1.ts")).toBe("ts");
    expect(streamKind("http://192.168.1.50:8080/stream/7")).toBe("ts");
    expect(streamKind("http://example.invalid/v.mp4")).toBe("file");
  });
});
