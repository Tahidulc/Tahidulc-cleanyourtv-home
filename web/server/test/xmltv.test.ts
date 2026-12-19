import { readFileSync } from "node:fs";
import { Readable } from "node:stream";
import zlib from "node:zlib";
import { describe, expect, it } from "vitest";
import { maybeGunzip } from "../src/upstream";
import { nowNext, parseXmltv, shortDesc, xmltvTime } from "../src/sources/xmltv";

const xml = readFileSync(new URL("./fixtures/sample.xml", import.meta.url));
const day = { from: Date.UTC(2026, 11, 19, 0), to: Date.UTC(2026, 11, 20, 0) };

describe("xmltvTime", () => {
  it("reads XMLTV times with and without an offset", () => {
    expect(xmltvTime("20261219100000 +0000")).toBe(Date.UTC(2026, 11, 19, 10));
    expect(xmltvTime("20261219123000 +0100")).toBe(Date.UTC(2026, 11, 19, 11, 30));
    expect(xmltvTime("20261219123000 -0230")).toBe(Date.UTC(2026, 11, 19, 15, 0));
    expect(xmltvTime("202612191230")).toBe(Date.UTC(2026, 11, 19, 12, 30));
    expect(xmltvTime("nonsense")).toBe(0);
    expect(xmltvTime(undefined)).toBe(0);
  });
});

describe("parseXmltv", () => {
  it("reads channels and programmes in the window", async () => {
    const r = await parseXmltv(xml, day);
    expect([...r.channels.keys()]).toEqual(["news.one", "arena", "unused"]);
    expect(r.channels.get("arena")!.names).toEqual(["Sport Arena HD"]);
    const news = r.programmes.get("news.one")!;
    expect(news.map((p) => p.title)).toEqual(["Morning News", "Midday <Live>"]);
    expect(news[0]).toMatchObject({
      desc: "Headlines & weather. With extra spaces.",
      category: "News | Weather",
      icon: "http://example.invalid/morning.jpg",
    });
    expect(r.programmes.get("arena")![0].start).toBe(Date.UTC(2026, 11, 19, 11, 30));
  });

  it("keeps only the channels it is asked for", async () => {
    const asked: Array<[string, string[]]> = [];
    const r = await parseXmltv(xml, {
      ...day,
      keep: (lid, names) => {
        asked.push([lid, names]);
        return lid !== "unused";
      },
    });
    expect(r.programmes.has("unused")).toBe(false);
    expect(r.count).toBe(3);
    expect(asked).toContainEqual(["arena", ["Sport Arena HD"]]);
  });

  it("reads a gzip'd guide from a stream", async () => {
    const gz = zlib.gzipSync(xml);
    const r = await parseXmltv(maybeGunzip(Readable.from([gz.subarray(0, 10), gz.subarray(10)])), day);
    expect(r.count).toBe(4);
  });

  it("keeps going past broken XML", async () => {
    const r = await parseXmltv(
      `<tv><programme start="20261219100000" stop="20261219110000" channel="a"><title>Fish & Chips</title></programme></tv>`,
      day,
    );
    expect(r.programmes.get("a")![0].title).toBe("Fish & Chips");
  });
});

describe("nowNext and shortDesc", () => {
  const list = [
    { start: 0, stop: 10, title: "a", desc: "", icon: "", category: "" },
    { start: 10, stop: 20, title: "b", desc: "", icon: "", category: "" },
    { start: 30, stop: 40, title: "c", desc: "", icon: "", category: "" },
  ];
  it("finds what is on now and next", () => {
    expect(nowNext(list, 12).map((p) => p?.title)).toEqual(["b", "c"]);
    expect(nowNext(list, 25).map((p) => p?.title)).toEqual([undefined, "c"]);
    expect(nowNext(list, 35).map((p) => p?.title)).toEqual(["c", undefined]);
    expect(nowNext([], 1)).toEqual([null, null]);
  });
  it("cuts a long description at a word", () => {
    const d = shortDesc("word ".repeat(200));
    expect(d.length).toBeLessThanOrEqual(361);
    expect(d.endsWith("word…")).toBe(true);
  });
});
