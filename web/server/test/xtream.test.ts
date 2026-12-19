import { describe, expect, it } from "vitest";
import * as x from "../src/sources/xtream";

const login = { base: "http://example.invalid:8080", user: "demo user", pass: "p@ss" };

describe("xtream addresses", () => {
  it("makes a base from what was typed", () => {
    expect(x.base("example.invalid:8080")).toBe("http://example.invalid:8080");
    expect(x.base(" https://example.invalid/player_api.php?username=a ")).toBe("https://example.invalid");
    expect(x.base("")).toBe("");
  });

  it("builds the API, stream and guide addresses as the TV app does", () => {
    expect(x.api(login.base, login.user, login.pass, "get_live_streams")).toBe(
      "http://example.invalid:8080/player_api.php?username=demo+user&password=p%40ss&action=get_live_streams",
    );
    expect(x.stream(login.base, login.user, login.pass, "12", "ts")).toBe("http://example.invalid:8080/live/demo%20user/p%40ss/12.ts");
    expect(x.xmltv(login.base, "u", "p")).toBe("http://example.invalid:8080/xmltv.php?username=u&password=p");
  });

  it("prefers TS with HLS as the fallback", () => {
    expect(x.pickFormat(["m3u8", "ts"])).toEqual({ ext: "ts", alt: "m3u8" });
    expect(x.pickFormat(["m3u8"])).toEqual({ ext: "m3u8", alt: "" });
    expect(x.pickFormat([])).toEqual({ ext: "ts", alt: "m3u8" });
    expect(x.pickFormat(["ts"])).toEqual({ ext: "ts", alt: "" });
  });

  it("reads a get.php address as a login", () => {
    expect(x.fromM3uUrl("http://example.invalid/get.php?username=a&password=b&type=m3u_plus")).toEqual({
      base: "http://example.invalid",
      user: "a",
      pass: "b",
    });
    expect(x.fromM3uUrl("http://example.invalid/list.m3u")).toBeNull();
  });
});

describe("xtream answers", () => {
  it("checks the account", () => {
    const a = x.account({ user_info: { auth: 1, status: "Active", allowed_output_formats: ["m3u8", "ts"], exp_date: "1800000000" }, server_info: { timezone: "Europe/London" } });
    expect(a).toMatchObject({ formats: ["m3u8", "ts"], zone: "Europe/London", expires: 1800000000000 });
    expect(() => x.account({ user_info: { auth: 0 } })).toThrow("The login wasn't accepted");
    expect(() => x.account({ user_info: { auth: 1, status: "Expired" } })).toThrow("The account says it is expired");
    expect(() => x.account(null)).toThrow();
  });

  it("orders channels by category and then num, keeping only live streams", () => {
    const cats = x.categories([
      { category_id: "2", category_name: "Sport" },
      { category_id: "1", category_name: "News" },
    ]);
    const rows = x.liveRows([
      { stream_id: 10, name: "News B", category_id: "1", num: 5, stream_type: "live", epg_channel_id: "nb" },
      { stream_id: 11, name: "Sport A", category_id: "2", num: 9, stream_type: "live", tv_archive: 1, tv_archive_duration: "3" },
      { stream_id: 12, name: "News A", category_id: "1", num: 2, stream_type: "live", stream_icon: "http://example.invalid/a.png" },
      { stream_id: 13, name: "A Film", category_id: "1", num: 1, stream_type: "movie" },
      "junk",
    ]);
    const ch = x.channels(rows, cats, login, { ext: "ts", alt: "m3u8" });
    expect(ch.map((c) => c.name)).toEqual(["Sport A", "News A", "News B"]);
    expect(ch[0]).toMatchObject({ key: "x:11", group: "Sport", archiveDays: 3, catchup: "xc" });
    expect(ch[1]).toMatchObject({ logo: "http://example.invalid/a.png", number: 2 });
    expect(ch[2]).toMatchObject({ tvgId: "nb", url: "http://example.invalid:8080/live/demo%20user/p%40ss/10.ts" });
    expect(ch[2].altUrl.endsWith("/10.m3u8")).toBe(true);
  });

  it("refuses an answer that isn't a list", () => {
    expect(() => x.liveRows({ error: "nope" })).toThrow("didn't answer as Xtream Codes does");
  });
});
