import { readFileSync } from "node:fs";
import { afterEach, describe, expect, it, vi } from "vitest";
import { LATEST, newer, RELEASES, showAtStart } from "../src/whatsnew";
import { keptRoute, startRoute, titleFor } from "../src/where";
import { BACK, CLICK, forKey, NONE } from "../src/ui/sounds";
import { keyName, keysOf, remoteKey, setKeyMap } from "../src/ui/keys";

describe("What's new (tvapp Updates, WhatsNewScreen)", () => {
  it("has this version's notes first", () => {
    const pkg = JSON.parse(readFileSync(new URL("../../package.json", import.meta.url), "utf8")) as { version: string };
    expect(LATEST).toBe(pkg.version);
    expect(RELEASES[0].notes.length).toBeGreaterThan(0);
    for (let i = 1; i < RELEASES.length; i++) expect(newer(RELEASES[i - 1].version, RELEASES[i].version)).toBe(true);
  });

  it("compares versions as numbers", () => {
    expect(newer("0.10.0", "0.9.1")).toBe(true);
    expect(newer("0.2.0", "0.2.0")).toBe(false);
    expect(newer("0.2", "0.2.0")).toBe(false);
    expect(newer("1.0.0", "0.99.99")).toBe(true);
    expect(newer("0.1.9", "0.2.0")).toBe(false);
  });

  it("shows once after an update, never on the very first start", () => {
    expect(showAtStart("", false, true, "0.2.0")).toBe(false); // the very first start
    expect(showAtStart("", true, true, "0.2.0")).toBe(true); // in use before, from 0.1 (which noted nothing)
    expect(showAtStart("0.1.0", true, true, "0.2.0")).toBe(true);
    expect(showAtStart("0.2.0", true, true, "0.2.0")).toBe(false); // seen
    expect(showAtStart("0.1.0", true, false, "0.2.0")).toBe(false); // What's new after updates: off
  });
});

describe("the window's title and where Homefield opens", () => {
  it("names the screen, or the channel being watched", () => {
    expect(titleFor("home")).toBe("Homefield");
    expect(titleFor(undefined)).toBe("Homefield");
    expect(titleFor("guide")).toBe("Guide — Homefield");
    expect(titleFor("settings")).toBe("Settings — Homefield");
    expect(titleFor("whatsnew")).toBe("What's new — Homefield");
    expect(titleFor("watch", "Homefield News")).toBe("Homefield News — Homefield");
    expect(titleFor("watch")).toBe("Homefield");
    expect(titleFor("nowhere")).toBe("Homefield");
    expect(titleFor("recordings")).toBe("Recordings — Homefield");
    expect(titleFor("sports")).toBe("Sports — Homefield");
  });

  it("keeps the pages worth coming back to, not sign-in or What's new", () => {
    expect(keptRoute("#/guide")).toBe(true);
    expect(keptRoute("#/settings/remote")).toBe(true);
    expect(keptRoute("#/watch/abc")).toBe(true);
    expect(keptRoute("#/signin")).toBe(false);
    expect(keptRoute("#/whatsnew")).toBe(false);
    expect(keptRoute("#/whatsnewer")).toBe(true);
    expect(keptRoute("#/profiles")).toBe(false);
    expect(keptRoute("#/profiles/manage")).toBe(false);
    expect(keptRoute("#/kids")).toBe(false);
    expect(keptRoute("#/replay/r/abc")).toBe(false);
    expect(keptRoute("#/edit")).toBe(true);
    expect(keptRoute("#/game/eng.1/123")).toBe(true);
    expect(keptRoute("")).toBe(false);
    expect(keptRoute("#/")).toBe(false);
  });

  it("opens as Settings › General › Start on says", () => {
    expect(startRoute("home", "#/guide", "k1")).toBe("#/home");
    expect(startRoute("guide", "#/settings", "k1")).toBe("#/guide");
    expect(startRoute("resume", "#/settings/remote", "k1")).toBe("#/settings/remote");
    expect(startRoute("resume", "#/signin", "k1")).toBe("#/home");
    expect(startRoute("resume", "", "")).toBe("#/home");
    expect(startRoute("channel", "#/guide", "a b/c")).toBe("#/watch/a%20b%2Fc");
    expect(startRoute("channel", "#/guide", "")).toBe("#/home");
  });
});

describe("button sounds (tvapp ButtonSound)", () => {
  it("clicks on OK, has its own sound for Back, and is silent otherwise or while held", () => {
    expect(forKey("ok", false)).toBe(CLICK);
    expect(forKey("back", false)).toBe(BACK);
    expect(forKey("ok", true)).toBe(NONE);
    expect(forKey("up", false)).toBe(NONE);
    expect(forKey(null, false)).toBe(NONE);
  });
});

describe("the remote's keys (Settings › Remote control)", () => {
  const press = (key: string, more: Partial<KeyboardEvent> = {}) => remoteKey({ key, ctrlKey: false, metaKey: false, altKey: false, ...more } as KeyboardEvent);

  afterEach(() => {
    setKeyMap({}, false);
    vi.unstubAllGlobals();
  });

  it("comes with the keyboard's keys for the remote's buttons", () => {
    vi.stubGlobal("document", { activeElement: null });
    expect(press("ArrowUp")).toBe("up");
    expect(press("Enter")).toBe("ok");
    expect(press("Escape")).toBe("back");
    expect(press("i")).toBe("info");
    expect(press("I")).toBe("info");
    expect(press("PageUp")).toBe("chup");
    expect(press("7")).toBe("digit7");
    expect(press("i", { ctrlKey: true })).toBe(null);
    expect(keysOf("ok")).toEqual(["Enter", " "]);
    expect(keyName(" ")).toBe("Space");
    expect(keyName("k")).toBe("K");
  });

  it("gives a button keys of its own in place of the ones it came with", () => {
    vi.stubGlobal("document", { activeElement: null });
    setKeyMap({ info: ["k"] }, false);
    expect(press("k")).toBe("info");
    expect(press("i")).toBe(null);
    expect(keysOf("info")).toEqual(["k"]);
    // An action's own key wins over another's default.
    setKeyMap({ fav: ["l"] }, false);
    expect(press("l")).toBe("fav");
  });

  it("swaps channel up and down when asked, the arrows and OK never moved", () => {
    vi.stubGlobal("document", { activeElement: null });
    setKeyMap({}, true);
    expect(press("PageUp")).toBe("chdown");
    expect(press("PageDown")).toBe("chup");
    expect(press("ChannelUp")).toBe("chdown");
    setKeyMap({ up: ["w"] } as Record<string, string[]>, false);
    expect(press("ArrowUp")).toBe("up");
    expect(press("Enter")).toBe("ok");
  });

  it("leaves letters to a text field being typed in", () => {
    vi.stubGlobal("document", { activeElement: { tagName: "INPUT", type: "text" } });
    expect(press("i")).toBe(null);
    expect(press("7")).toBe(null);
    expect(press("ArrowLeft")).toBe(null);
    expect(press("ArrowDown")).toBe("down");
    expect(press("PageUp")).toBe("chup");
  });
});
