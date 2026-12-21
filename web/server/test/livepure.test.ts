import { describe, expect, it } from "vitest";
import * as catchup from "../src/live/catchup";
import { kidsAllows, kidsName } from "../src/live/state";
import { playlist, ptsOf, TsIndexer } from "../src/live/tsindex";
import { badge, FHD, group, HD, key, level, PLAIN, SD, title, UHD } from "../src/live/versions";
import { preferred } from "../src/live/lineup";
import { titleKey } from "../src/live/pictures";
import { parseShortEpg } from "../src/live/shortepg";
import { prune } from "../src/live/reminders";
import { framePacket, makeTs } from "./tsMaker";

describe("versions", () => {
  it("reads a name's picture level", () => {
    expect(level("UK: ITV 1 FHD")).toBe(FHD);
    expect(level("Sky Sports F1 ᴴᴰ")).toBe(HD);
    expect(level("BBC One 4K")).toBe(UHD);
    expect(level("Ultra HD Channel")).toBe(UHD);
    expect(level("Channel 5 SD")).toBe(SD);
    expect(level("Channel 5")).toBe(PLAIN);
    expect(badge(FHD)).toBe("FHD");
    expect(badge(PLAIN)).toBe("");
  });

  it("makes a name comparable, keeping +1, numbers and regions apart", () => {
    expect(key("UK: ITV 1 FHD")).toBe("itv1");
    expect(key("|UK| ITV1 HD+")).toBe("itv1");
    expect(key("ITV 1 SD")).toBe("itv1");
    expect(key("ITV")).toBe("itv1");
    expect(key("ITV 1 +1")).toBe("itv1plus1");
    expect(key("BBC One Wales")).toBe("bbc1wales");
    expect(key("Sky Sports 1 HD")).not.toBe(key("Sky Sports 2 HD"));
  });

  it("takes the quality tags out of a name", () => {
    expect(title("UK: ITV 1 FHD")).toBe("UK: ITV 1");
    expect(title("BBC TWO (HD)")).toBe("BBC TWO");
    expect(title("Sky Sports F1 ᴴᴰ")).toBe("Sky Sports F1");
    expect(title("ITV 1 HD+")).toBe("ITV 1");
    expect(title("HD")).toBe("HD");
  });

  it("groups versions within a category, best first, never across guide ids", () => {
    const ch = (k: string, name: string, g = "UK", tvgId = "") => ({ key: k, name, group: g, tvgId });
    const m = group([
      ch("a", "ITV 1 HD"),
      ch("b", "ITV 1 FHD"),
      ch("c", "ITV 1 SD"),
      ch("d", "ITV 1 HD", "Other"),
      ch("e", "BBC One", "UK", "bbc1.uk"),
      ch("f", "BBC One HD", "UK", "bbc1.wales"),
      ch("g", "ITV 1 +1 HD"),
    ]);
    expect(m.get("a")).toEqual(["b", "a", "c"]);
    expect(m.get("c")).toBe(m.get("a"));
    expect(m.has("d")).toBe(false);
    expect(m.has("e")).toBe(false);
    expect(m.has("g")).toBe(false);
  });

  it("plays the version the family chose, or by the Quality setting", () => {
    const levels = new Map([
      ["u", UHD],
      ["f", FHD],
      ["h", HD],
      ["s", SD],
    ]);
    const v = ["u", "f", "h", "s"];
    expect(preferred(v, levels, undefined, "best")).toBe("u");
    expect(preferred(v, levels, undefined, "hd")).toBe("h");
    expect(preferred(["u", "f"], levels, undefined, "sd")).toBe("f");
    expect(preferred(v, levels, "s", "best")).toBe("s");
  });
});

describe("catch-up", () => {
  const start = Date.UTC(2026, 10, 4, 19, 30, 0);
  const end = start + 3600_000;
  const now = start + 2 * 3600_000;

  it("fills a template's fields", () => {
    expect(catchup.fill("http://example.invalid/a?s={utc}&e={utcend}&d={duration}&o={offset:60}", start, end, now)).toBe(
      `http://example.invalid/a?s=${start / 1000}&e=${end / 1000}&d=3600&o=120`,
    );
    expect(catchup.fill("/${start}-${end}/{Y}{m}{d}{H}{M}{S}/{start:Y-m-d:H-M}", start, end, now)).toBe(
      `/${start / 1000}-${end / 1000}/20261104193000/2026-11-04:19-30`,
    );
    expect(catchup.fill("{unknown}", start, end, now)).toBe("{unknown}");
  });

  it("makes each kind's archive address", () => {
    const live = "http://example.invalid:8080/live/user/pass/42.ts";
    expect(catchup.url("xc", "", live, "Europe/London", start, end, now)).toBe("http://example.invalid:8080/timeshift/user/pass/60/2026-11-04:19-30/42.ts");
    expect(catchup.url("xc", "", live, "America/New_York", start, end, now)).toContain("/2026-11-04:14-30/");
    expect(catchup.url("xc", "", live, "Not/AZone", start, end, now)).toContain("/2026-11-04:19-30/");
    expect(catchup.url("shift", "", "http://example.invalid/c.ts?x=1", "", start, end, now)).toBe(
      `http://example.invalid/c.ts?x=1&utc=${start / 1000}&lutc=${now / 1000}`,
    );
    expect(catchup.url("append", "?utc={utc}", "http://example.invalid/c.ts?x=1", "", start, end, now)).toBe(`http://example.invalid/c.ts?x=1&utc=${start / 1000}`);
    expect(catchup.url("flussonic", "", "http://example.invalid/ch/index.m3u8?token=t", "", start, end, now)).toBe(
      `http://example.invalid/ch/index-${start / 1000}-3600.m3u8?token=t`,
    );
    expect(catchup.url("flussonic", "", "http://example.invalid/ch/mpegts", "", start, end, now)).toBe(`http://example.invalid/ch/timeshift_abs-${start / 1000}.ts`);
    expect(catchup.url("default", "", live, "", start, end, now)).toBeNull();
  });

  it("works out a channel's kind and its archive's reach", () => {
    expect(catchup.channelKind("default", "", "http://example.invalid/live/u/p/1.ts")).toBe("xc");
    expect(catchup.channelKind("", "http://example.invalid/a?{utc}", "http://example.invalid/x")).toBe("default");
    expect(catchup.channelKind("default", "", "http://example.invalid/x.ts")).toBe("shift");
    expect(catchup.channelKind("flussonic", "", "http://example.invalid/x/mpegts")).toBe("flussonic");
    expect(catchup.inArchive(3, now - 86_400_000, now)).toBe(true);
    expect(catchup.inArchive(3, now - 4 * 86_400_000, now)).toBe(false);
    expect(catchup.inArchive(3, now + 1000, now)).toBe(false);
    expect(catchup.requestEnd(start, end)).toBe(end + 5 * 60_000);
    expect(catchup.requestEnd(start, start + 10 * 3600_000)).toBe(start + 4 * 3600_000);
  });
});

describe("the recorder's index", () => {
  it("reads a PES time stamp", () => {
    const p = framePacket(123_456, true, 0);
    expect(ptsOf(p, 188 - 16, 188)).toBe(123_456);
  });

  it("cuts pieces at keyframes about every four seconds, by time stamps, whatever the chunks", () => {
    const ts = makeTs(13);
    const ix = new TsIndexer();
    let written = 0;
    // Odd chunk sizes, and a little garbage first.
    const data = Buffer.concat([Buffer.from([1, 2, 3]), ts]);
    for (let i = 0; i < data.length; i += 1000) written += ix.push(data.subarray(i, i + 1000)).length;
    expect(written).toBe(ts.length);
    expect(ix.size).toBe(ts.length);
    expect(ix.cuts.map((c) => c.t)).toEqual([0, 4, 8, 12]);
    expect(ix.cuts.every((c) => c.off % 188 === 0)).toBe(true);
    expect(ix.time).toBeCloseTo(12.96, 1);
  });

  it("marks a new connection and a jump in time as discontinuities", () => {
    const ix = new TsIndexer();
    ix.push(makeTs(5));
    ix.reconnect();
    ix.push(makeTs(5, { startPts: 9_000_000 }));
    const disc = ix.cuts.filter((c) => c.disc);
    expect(disc).toHaveLength(1);
    expect(disc[0].t).toBeGreaterThan(4.9);
    expect(ix.time).toBeGreaterThan(9.8);
  });

  it("makes a playlist of byte ranges: an event while recording, a film once done", () => {
    const ix = new TsIndexer();
    ix.push(makeTs(9));
    const live = playlist(ix.cuts, ix.size, ix.time, false);
    expect(live).toContain("#EXT-X-PLAYLIST-TYPE:EVENT");
    expect(live).not.toContain("#EXT-X-ENDLIST");
    expect(live.match(/#EXT-X-BYTERANGE/g)).toHaveLength(2);
    const done = playlist(ix.cuts, ix.size, ix.time, true);
    expect(done).toContain("#EXT-X-ENDLIST");
    expect(done.match(/#EXT-X-BYTERANGE/g)).toHaveLength(3);
    expect(done).toMatch(/#EXTINF:4\.000,\n#EXT-X-BYTERANGE:\d+@0\nfile/);
  });
});

describe("Kids, pictures, reminders, the short guide", () => {
  it("knows a children's category, and the parents' choices", () => {
    expect(kidsName("Kids")).toBe(true);
    expect(kidsName("UK | Children's TV")).toBe(true);
    expect(kidsName("Family Movies")).toBe(true);
    expect(kidsName("Adult Kids")).toBe(false);
    expect(kidsName("Sport")).toBe(false);
    const p = { id: 1, name: "Kids", colour: 0, icon: "", kids: true, allowGroups: ["Documentary"], denyGroups: ["Family"], allowChannels: ["x"], denyChannels: ["y"] };
    expect(kidsAllows(p, "a", "Kids")).toBe(true);
    expect(kidsAllows(p, "y", "Kids")).toBe(false);
    expect(kidsAllows(p, "a", "Documentary")).toBe(true);
    expect(kidsAllows(p, "a", "Family")).toBe(false);
    expect(kidsAllows(p, "x", "Sport")).toBe(true);
    expect(kidsAllows(p, "a", "Sport")).toBe(false);
  });

  it("makes a programme's title comparable", () => {
    expect(titleKey("New: The Briefing (S2 E4)")).toBe("the briefing");
    expect(titleKey("LIVE - Matchday Live")).toBe("matchday live");
  });

  it("lets go of reminders whose card can no longer come", () => {
    const r = (start: number, again = 0) => ({ id: "k@" + start, key: "k", channel: "", logo: "", title: "", start, end: start + 1, again });
    const now = 10_000_000;
    expect(prune([r(now + 60_000), r(now - 4 * 60_000), r(now - 4 * 60_000, now + 60_000)], now).map((x) => x.start)).toEqual([now - 4 * 60_000, now + 60_000]);
  });

  it("reads Xtream's short guide", () => {
    const list = parseShortEpg({
      epg_listings: [{ title: Buffer.from("Héllo").toString("base64"), description: Buffer.from("About").toString("base64"), start_timestamp: "1000", stop_timestamp: "2800" }],
    });
    expect(list).toEqual([{ start: 1_000_000, stop: 2_800_000, title: "Héllo", desc: "About", icon: "", category: "" }]);
  });
});
