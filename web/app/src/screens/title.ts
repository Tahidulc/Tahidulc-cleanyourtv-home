/**
 * A film's or a series' page (the TV app's TitleScreen over TitlePage), its first screen the family's cover B:
 *
 *   the cover    the poster at the left (it pops in; the page's ground glows in its colour), at the right the title as
 *                its logo (TMDB's) or in words, the facts (★ rating, year, length or seasons, certificate) with the
 *                buttons beside them (Trailer, My List, More like this, Remove from Continue watching), the story, the
 *                cast (round photos with names), then the rows:
 *                  a film     Resume ("1h 12m left", the copy it was started on) and From the start where it was left
 *                             part-way; then PLAY FROM, every source the best first (TorBox's and the playlist's, each
 *                             shown as it answers). OK plays at once.
 *                  a series   Resume S2 E8 (from the copy it was started on) or Play S1 E1, and From the start; Play and
 *                             an episode chosen open that episode's own cover with its sources (unless it has but one)
 *   the trailer  the remote resting on the cover a moment plays the trailer in the poster's place, widened to 16:9 and
 *                lifted, the page behind blurred and dimmed (vod/trailer.ts); the buttons bring the page back sharp,
 *                going down the page (or anything playing) stops it. The Trailer button plays it full screen.
 *   a series     its seasons and episodes: the season tabs over one row of every season's episodes (a 16:9 still with a
 *                line as far as it was watched, UP NEXT on the one to carry on with, "S2 E1", its name, two lines of
 *                story, its length and date); the tab follows the row, and a tab jumps the row to its season. Then its
 *                videos (TMDB's, on YouTube).
 *   More like    TMDB's recommendations that the playlist has.
 *   this
 *
 *   #/film/<key>, #/show/<key>[/<episode>]     (the episode: Continue watching's, landed on)
 *
 * Back from further down comes up to the cover; on the cover it goes back to where the page was opened from.
 */

import type { VodCard, VodEpisode, VodExtras, VodResume, VodSource, VodTitle } from "../../../shared/vod";
import { canGoBack } from "../router";
import { clear, h } from "../ui/dom";
import { focus } from "../ui/focus";
import { initials } from "../ui/widgets";
import { knownCard, playHash, vodApi } from "../vod/api";
import { colourOf, picture, sized, tint } from "../vod/art";
import { cssWidth, left, length, posterCard, shelf } from "../vod/cards";
import { vicon, VodIcon } from "../vod/icons";
import { SourceList } from "../vod/sources";
import { CardTrailer, fullTrailer, trailerId, trailersOn } from "../vod/trailer";
import type { Screen, ScreenDef } from "./screen";

/** How long the remote rests on the cover before its trailer plays. */
const REST_MS = 1400;

export function titleScreen(tab: "movies" | "shows"): ScreenDef {
  return { tab, mount: (root, params) => mountTitle(root, tab, params[0] ?? "", params[1] ?? "") };
}

const epLine = (e: { season: number; number: number; title?: string }) => `S${e.season} E${e.number}${e.title ? " · " + e.title : ""}`;

function row(o: { icon: VodIcon; accent?: boolean; title: string; sub?: string; fill?: number; onPick: () => void; cls?: string }): HTMLElement {
  return h(
    "button.trow" + (o.accent ? ".trow-accent" : "") + (o.cls ? "." + o.cls : ""),
    { "data-nav": "", onclick: o.onPick },
    h("span.trow-tile", null, vicon(o.icon, 24)),
    h("span.trow-words", null, h("b", null, o.title), o.sub ? h("span", null, o.sub) : null),
    typeof o.fill === "number" ? h("span.trow-bar", null, h("span", { style: { width: `${Math.round(o.fill * 100)}%` } })) : null,
  );
}

function pill(id: string, icon: VodIcon, label: string, onPick: () => void): HTMLElement {
  return h("button.tpill", { "data-nav": "", "data-pill": id, onclick: onPick }, vicon(icon, 18), h("span", null, label));
}

/** Draws again with the remote kept on the same thing (an episode, a season, a button) when it was in el. */
function keeping(el: HTMLElement, draw: () => void): void {
  const a = document.activeElement as HTMLElement | null;
  const sel = !a || !el.contains(a) ? null : a.dataset.ep ? `[data-ep="${CSS.escape(a.dataset.ep)}"]` : a.dataset.pill ? `[data-pill="${a.dataset.pill}"]` : a.classList.contains("tseason") ? `.tseason[data-season="${a.dataset.season}"]` : null;
  draw();
  if (sel) focus(el.querySelector<HTMLElement>(sel));
}

function face(name: string, part: string, photo: string): HTMLElement {
  const pic = photo ? picture(photo, cssWidth(4.4), "face", { cls: "tface-pic" }) : h("div.tface-pic.tface-none", { style: { background: tint(name) } }, initials(name));
  return h("div.tface", { title: part ? `${name} as ${part}` : name }, pic, h("span.tface-name", null, name), part ? h("span.tface-part", null, part) : null);
}

async function mountTitle(root: HTMLElement, tab: "movies" | "shows", key: string, landOn: string): Promise<Screen> {
  // The page opens at its top (the scroll the screen before it left would otherwise carry over).
  root.scrollTop = 0;
  const series = tab === "shows";
  const home = series ? "#/shows" : "#/movies";
  const known = knownCard(key);
  let alive = true;
  let moved = false;
  let title: VodTitle | null = null;
  let extras: VodExtras | null = null;
  // Set in closures (TypeScript can't follow that, so these aren't narrowed to null).
  let sources = null as SourceList | null;
  let epCover = null as EpisodeCover | null;
  /** The episode the row is on: where Up and Down come back to, as a TV row keeps its place. */
  let epAt = null as HTMLElement | null;
  let closeFull = null as (() => void) | null;
  let trailerDone = !trailersOn();
  let restTimer = 0;

  // ---- the skeleton, drawn at once from the card seen --------------------------------------------------------------
  const ground = h("div.tground.tveil");
  const posterBox = h("div.tposter.tveil", { style: { "--tint": tint(known?.name ?? "") } as never });
  const posterCol = h("div.tposter-col", null, posterBox);
  const nameEl = h("div.ttitle.tveil");
  const factsEl = h("div.tfacts");
  const pillsEl = h("div.tpills");
  const plotEl = h("p.tplot.tveil");
  const castEl = h("div.tcast.tveil");
  const rowsEl = h("div.trows");
  const sourcesEl = h("div.tsources");
  const words = h(
    "div.twords",
    null,
    h("a.vback.tveil", { href: home, "data-nav": "", onclick: (e: Event) => (e.preventDefault(), leave()) }, vicon("back", 18), series ? "TV Shows" : "Movies"),
    nameEl,
    h("div.tfacts-line.tveil", null, factsEl, pillsEl),
    plotEl,
    castEl,
    rowsEl,
    sourcesEl,
  );
  const cover = h("div.tcover", null, posterCol, words);
  const seasonsEl = h("section.tsection.tseasons.tveil", { hidden: true });
  const moreEl = h("section.tsection.tmore.tveil", { hidden: true });
  const pageEl = h("div.tpage", null, ground, cover, seasonsEl, moreEl);
  root.append(pageEl);

  const leave = () => {
    if (canGoBack()) history.back();
    else location.hash = home;
  };

  const drawName = (name: string, logo = "") => {
    clear(nameEl);
    if (logo) {
      const l = picture(logo, cssWidth(30), "logo", { eager: true, cls: "tlogo" });
      l.setAttribute("role", "img");
      l.setAttribute("aria-label", name);
      nameEl.append(l);
    } else nameEl.append(h("h1.tname", null, name));
  };

  let posterUrl = "";
  const drawPoster = (c: Pick<VodCard, "name" | "year">, url: string) => {
    if (!url || url === posterUrl) {
      if (!posterBox.childElementCount) posterBox.append(h("div.vart-words", null, h("span", null, c.name), c.year ? h("small", null, c.year) : null));
      return;
    }
    posterUrl = url;
    const pic = picture(url, cssWidth(22), "poster", {
      eager: true,
      cls: "tposter-pic",
      onLoad: (i) => {
        const glow = colourOf(i);
        if (glow) pageEl.style.setProperty("--glow", glow);
        posterBox.classList.add("loaded");
      },
    });
    posterBox.replaceChildren(h("div.vart-words", null, h("span", null, c.name), c.year ? h("small", null, c.year) : null), pic);
  };

  if (known) {
    drawName(known.name);
    drawPoster(known, known.poster);
    factsEl.append(...facts([known.rating ? `★ ${known.rating}` : "", known.year]));
  } else nameEl.append(h("div.spinner"));

  // ---- the trailer in the poster's place -----------------------------------------------------------------------------
  let trailer: CardTrailer | null = null;
  let trailerKey = "";
  const veil = (on: boolean) => pageEl.classList.toggle("veiled", on);
  const stopTrailer = (done = true) => {
    window.clearTimeout(restTimer);
    if (trailer?.playing) {
      trailer.hide();
      posterBox.classList.remove("away");
      if (done) trailerDone = true;
    }
    veil(false);
  };
  const rest = () => {
    window.clearTimeout(restTimer);
    if (trailerDone || !trailerKey || trailer?.playing) return;
    restTimer = window.setTimeout(() => {
      if (!alive || epCover || closeFull || !cover.contains(document.activeElement) || document.hidden) return;
      const backdrop = extras?.backdrop || title?.details?.backdrop || known?.backdrop || "";
      trailer = new CardTrailer(
        cover,
        () => {
          const a = posterBox.getBoundingClientRect();
          const b = cover.getBoundingClientRect();
          return { x: a.left - b.left, y: a.top - b.top, w: a.width, h: a.height };
        },
        backdrop ? sized(backdrop, cssWidth(40), "backdrop") : "",
        () => {
          trailerDone = true;
          posterBox.classList.remove("away");
          veil(false);
        },
      );
      trailer.show(trailerKey);
      posterBox.classList.add("away");
      veil(!pillsEl.contains(document.activeElement));
    }, REST_MS);
  };
  // Where the remote goes decides: down the page stops it; on the buttons the page is sharp; on the rows it is veiled.
  const onFocusIn = () => {
    const a = document.activeElement as HTMLElement | null;
    if (!cover.contains(a)) {
      if (trailer?.playing) stopTrailer();
      // Below the cover, the section the remote is in comes up whole under the top (its heading and season tabs with it).
      const sec = a?.closest<HTMLElement>(".tsection");
      if (a && sec)
        requestAnimationFrame(() => {
          const top = sec.getBoundingClientRect().top - root.getBoundingClientRect().top;
          const end = a.getBoundingClientRect().bottom - root.getBoundingClientRect().top;
          if (Math.abs(top) > 2 && end - top <= root.clientHeight) root.scrollBy({ top, behavior: "smooth" });
        });
      return;
    }
    if (trailer?.playing) veil(!pillsEl.contains(a));
    else rest();
  };
  pageEl.addEventListener("focusin", onFocusIn);

  // ---- the title's page -----------------------------------------------------------------------------------------------
  const play = (ep: string, copy: string, from: "resume" | "start") => {
    stopTrailer();
    location.hash = playHash(key, ep, copy, from);
  };

  const drawPills = () => {
    if (!title) return;
    clear(pillsEl);
    const id = trailerId(extras?.trailer || title.details?.trailer || "");
    trailerKey = trailersOn() ? id : "";
    if (id)
      pillsEl.append(
        pill("trailer", "film", "Trailer", () => {
          stopTrailer();
          closeFull = fullTrailer(id, () => (closeFull = null));
        }),
      );
    const inList = title.inList;
    const mine = pill("mylist", inList ? "check" : "plus", "My List", async () => {
      const on = await vodApi.setInList(key, !title!.inList).catch(() => title!.inList);
      title!.inList = on;
      mine.classList.toggle("on", on);
      mine.querySelector("svg")?.replaceWith(vicon(on ? "check" : "plus", 18));
    });
    mine.classList.toggle("on", inList);
    pillsEl.append(mine);
    if (extras?.more.length) pillsEl.append(pill("more", "down", "More like this", () => focus(moreEl.querySelector<HTMLElement>(".vcard"))));
    if (title.resume)
      pillsEl.append(
        pill("remove", "close", "Remove from Continue watching", async (): Promise<void> => {
          await vodApi.forgetResume(key).catch(() => undefined);
          title!.resume = null;
          drawRows();
          drawPills();
          drawSeasons();
          focus(rowsEl.querySelector<HTMLElement>(".trow") || sources?.first() || pillsEl.querySelector<HTMLElement>(".tpill"));
        }),
      );
  };

  const resumeOf = (r: VodResume | null) => (r && r.position > 0 && r.duration > 0 ? r : null);

  const drawRows = () => {
    if (!title) return;
    clear(rowsEl);
    const r = resumeOf(title.resume);
    if (!series) {
      if (r) {
        rowsEl.append(
          row({ icon: "play", accent: true, title: "Resume", sub: left(r.duration - r.position), fill: r.position / r.duration, onPick: () => play("", r.copy, "resume"), cls: "trow-resume" }),
          row({ icon: "restart", title: "From the start", sub: length(title.details?.minutes || extras?.minutes || 0), onPick: () => play("", r.copy, "start") }),
        );
      }
      return;
    }
    const eps = title.details?.seasons.flatMap((s) => s.episodes) ?? [];
    const next = eps.find((e) => e.id === title!.upNext) ?? eps[0];
    if (!next) {
      rowsEl.append(h("p.muted", null, title.error ?? "No episodes yet."));
      return;
    }
    if (r && r.episode === next.id)
      rowsEl.append(
        row({ icon: "play", accent: true, title: `Resume ${epLine({ season: next.season, number: next.number })}`, sub: `${left(r.duration - r.position)}${next.title ? " · " + next.title : ""}`, fill: r.position / r.duration, onPick: () => play(next.id, r.copy, "resume"), cls: "trow-resume" }),
      );
    else rowsEl.append(row({ icon: "play", accent: true, title: `Play ${epLine({ season: next.season, number: next.number })}`, sub: next.title || "", onPick: () => openEpisode(next), cls: "trow-resume" }));
    const first = eps[0];
    if (first && (first.id !== next.id || r)) rowsEl.append(row({ icon: "restart", title: "From the start", sub: epLine(first), onPick: () => openEpisode(first, true) }));
  };

  // ---- an episode's own cover, with its sources ------------------------------------------------------------------------
  const openEpisode = (e: VodEpisode, fromStart = false) => {
    stopTrailer();
    epCover?.close();
    const words = extras?.episodes[`${e.season}:${e.number}`];
    const point = title?.resume && title.resume.episode === e.id ? resumeOf(title.resume) : null;
    epCover = new EpisodeCover({
      key,
      e,
      words,
      show: title?.card.name ?? known?.name ?? "",
      logo: extras?.logo ?? "",
      still: e.still || words?.still || extras?.backdrop || title?.details?.backdrop || "",
      point: fromStart ? null : point,
      play,
      onClose: () => {
        epCover = null;
        const card = seasonsEl.querySelector<HTMLElement>(`[data-ep="${CSS.escape(e.id)}"]`);
        if (card) epAt = card;
        focus(card || rowsEl.querySelector<HTMLElement>(".trow"));
      },
    });
  };

  // ---- a series' seasons and episodes -----------------------------------------------------------------------------------
  const drawSeasons = () => {
    const d = title?.details;
    if (!series || !d || !d.seasons.length) return;
    seasonsEl.hidden = false;
    clear(seasonsEl);
    const tabs = h("div.tseason-tabs", { role: "tablist" });
    const eps = h("div.teps", { "data-art-row": "" });
    const tabFor = new Map<number, HTMLElement>();
    const light = (n: number) => {
      for (const [s, el] of tabFor) el.classList.toggle("on", s === n);
    };
    for (const s of d.seasons) {
      const t = h(
        "button.tseason",
        {
          "data-nav": "",
          "data-season": String(s.number),
          onclick: () => {
            light(s.number);
            const first = eps.querySelector<HTMLElement>(`[data-season="${s.number}"]`);
            if (first && epAt?.dataset.season !== String(s.number)) epAt = first;
            first?.scrollIntoView({ inline: "start", block: "nearest", behavior: "smooth" });
          },
        },
        s.name,
      );
      t.addEventListener("focus", () => t.click());
      tabFor.set(s.number, t);
      tabs.append(t);
      for (const e of s.episodes) {
        const w = extras?.episodes[`${e.season}:${e.number}`];
        const still = e.still || w?.still || "";
        const name = e.title || w?.title || `Episode ${e.number}`;
        const plot = e.plot || w?.plot || "";
        const mins = e.minutes || w?.minutes || 0;
        const aired = e.aired || w?.aired || "";
        const upNext = e.id === title!.upNext;
        const card = h(
          "div.tep",
          { "data-nav": "", "data-ep": e.id, "data-season": String(e.season), title: `${epLine(e)}${name ? " · " + name : ""}`, onclick: () => openEpisode(e) },
          h(
            "div.tep-still",
            { style: { "--tint": tint(name) } as never },
            still ? picture(still, cssWidth(19), "backdrop", { cls: "tep-pic" }) : h("div.tep-none", null, `E${e.number}`),
            upNext ? h("span.tep-next", null, "UP NEXT") : null,
            e.torbox ? h("span.vmark.vmark-torbox.tep-mark", { title: "In your TorBox" }, vicon("cloud", 14)) : null,
            typeof e.progress === "number" ? h("div.vbar", null, h("div.vbar-fill", { style: { width: `${Math.round(e.progress * 100)}%` } })) : null,
          ),
          h(
            "div.tep-words",
            null,
            h("span.tep-num", null, `S${e.season} E${e.number}`),
            h("b.tep-name", null, name),
            plot ? h("p.tep-plot", null, plot) : null,
            h("span.tep-meta", null, [length(mins), aired ? date(aired) : ""].filter(Boolean).join("  ·  ")),
          ),
        );
        card.addEventListener("focus", () => light(e.season));
        eps.append(card);
      }
    }
    const logo = extras?.logo;
    seasonsEl.append(
      h("div.tsec-title", null, logo ? picture(logo, cssWidth(16), "logo", { eager: true, cls: "tsec-logo" }) : h("h2", null, title!.card.name)),
      tabs,
      eps,
    );
    const videos = (extras?.videos ?? []).filter((v) => trailerId(v.key));
    if (videos.length)
      seasonsEl.append(
        h("h3.tsec-sub", null, "Videos"),
        h(
          "div.tvideos",
          { "data-art-row": "" },
          videos.slice(0, 20).map((v) =>
            h(
              "div.tvideo",
              { "data-nav": "", title: v.name, onclick: () => (closeFull = fullTrailer(v.key, () => (closeFull = null))) },
              h("div.tvideo-still", null, picture(`https://i.ytimg.com/vi/${encodeURIComponent(v.key)}/hqdefault.jpg`, cssWidth(16), "backdrop", { cls: "tep-pic" }), h("span.tvideo-kind", null, v.type || "Video"), h("span.tvideo-play", null, vicon("play", 18))),
              h("span.tvideo-name", null, v.name),
            ),
          ),
        ),
      );
    const target = landOn || title!.upNext;
    const start = eps.querySelector<HTMLElement>(`[data-ep="${CSS.escape(target)}"]`) ?? (eps.firstElementChild as HTMLElement | null);
    epAt = start;
    if (start) {
      light(Number(start.dataset.season));
      // The episode to carry on with first in the row, where the row's own gutter starts.
      requestAnimationFrame(() => {
        if (!eps.contains(document.activeElement)) eps.scrollLeft = Math.max(0, start.offsetLeft - (parseFloat(getComputedStyle(eps).paddingLeft) || 0));
      });
    }
    // Into the row from above or below: back on the episode it was on (the one to carry on with at first), not the
    // nearest one on screen. A click lands where it was clicked.
    let pointer = false;
    eps.addEventListener("pointerdown", () => (pointer = true));
    eps.addEventListener("focusin", (ev) => {
      const to = ev.target as HTMLElement;
      const from = ev.relatedTarget as Node | null;
      const inside = !!from && eps.contains(from);
      if (!inside && !pointer && from && epAt && epAt !== to && epAt.isConnected) {
        focus(epAt);
        return;
      }
      pointer = false;
      if (to.classList.contains("tep")) epAt = to;
    });
  };

  const drawMore = () => {
    const more = extras?.more ?? [];
    if (!more.length) return;
    moreEl.hidden = false;
    moreEl.replaceChildren(shelf("More like this", more.map((c) => posterCard(c))));
  };

  const drawFacts = () => {
    const d = title?.details;
    const c = title?.card ?? known;
    const nSeasons = d?.seasons.length ?? 0;
    clear(factsEl);
    factsEl.append(
      ...facts([
        extras?.rating || d?.rating || c?.rating ? `★ ${extras?.rating || d?.rating || c?.rating}` : "",
        (series && extras?.years) || c?.year || "",
        series ? (nSeasons ? `${nSeasons} ${nSeasons === 1 ? "Season" : "Seasons"}` : "") : length(extras?.minutes || d?.minutes || 0),
        extras?.age || d?.age || "",
        extras?.genre || d?.genre || "",
      ]),
    );
  };

  const drawWords = () => {
    const d = title?.details;
    plotEl.textContent = extras?.plot || d?.plot || "";
    clear(castEl);
    if (extras?.cast.length) castEl.append(...extras.cast.slice(0, 8).map((p) => face(p.name, p.part, p.photo)));
    else if (d?.cast)
      castEl.append(
        ...d.cast
          .split(",")
          .map((s) => s.trim())
          .filter(Boolean)
          .slice(0, 8)
          .map((n) => face(n, "", "")),
      );
    if (d?.director && !extras?.cast.length) castEl.append(h("div.tdirector", null, h("span", null, "Directed by"), d.director));
  };

  // ---- asking: the page, TMDB's extras and (a film) its sources, all at once ----------------------------------------
  const startSources = () => {
    if (series || sources) return;
    sources = new SourceList(key, "", {
      onPick: (s: VodSource) => play("", s.id, "resume"),
      onChange: (l) => {
        // The remote on the best source where nothing was started (once, before the family moves it).
        if (!moved && !resumeOf(title?.resume ?? null) && l.first() && !words.querySelector(".src:focus")) focus(l.first());
      },
    });
    sourcesEl.append(sources.el);
    sources.start();
  };
  startSources();
  const gotExtras = vodApi.extras(key).then((x) => {
    if (!alive) return;
    extras = x;
    if (!x) return;
    drawName(title?.card.name ?? known?.name ?? "", x.logo);
    if (!posterUrl && x.poster) drawPoster(title?.card ?? known ?? { name: "", year: "" }, x.poster);
    if (title) {
      drawFacts();
      drawWords();
      keeping(pillsEl, drawPills);
      keeping(seasonsEl, drawSeasons);
    }
    drawMore();
    rest();
  });
  try {
    title = await vodApi.title(key);
  } catch (e) {
    if (alive) {
      clear(nameEl);
      nameEl.append(h("h1.tname", null, known?.name ?? "Not found"));
      plotEl.textContent = (e as Error).message;
      sources?.close();
      sourcesEl.replaceChildren();
    }
    return { unmount: () => ((alive = false), pageEl.removeEventListener("focusin", onFocusIn)), onKey: (k) => (k === "back" ? (leave(), true) : false) };
  }
  if (!alive) return {};
  if (!extras) drawName(title.card.name);
  drawPoster(title.card, title.card.poster || title.details?.poster || "");
  drawFacts();
  drawWords();
  drawPills();
  drawRows();
  drawSeasons();
  // The remote starts on Resume where it was left part-way, else (a film) the best source as soon as it's there.
  const first = rowsEl.querySelector<HTMLElement>(".trow") ?? sources?.first();
  if (first) first.setAttribute("data-autofocus", "");
  else pillsEl.querySelector<HTMLElement>(".tpill:last-child")?.setAttribute("data-autofocus", "");
  void gotExtras;
  const onKeyDown = () => {
    moved = true;
    window.clearTimeout(restTimer);
  };
  window.addEventListener("keydown", onKeyDown);
  const onKeyUp = () => rest();
  window.addEventListener("keyup", onKeyUp);
  requestAnimationFrame(() => pageEl.classList.add("shown"));
  rest();

  return {
    unmount() {
      alive = false;
      stopTrailer();
      sources?.close();
      epCover?.close(true);
      closeFull?.();
      pageEl.removeEventListener("focusin", onFocusIn);
      window.removeEventListener("keydown", onKeyDown);
      window.removeEventListener("keyup", onKeyUp);
    },
    onKey(k) {
      if (k !== "back") return false;
      if (epCover) {
        epCover.close();
        return true;
      }
      if (!cover.contains(document.activeElement) && pageEl.contains(document.activeElement)) {
        (document.querySelector(".page") as HTMLElement | null)?.scrollTo({ top: 0, behavior: "smooth" });
        return focus(rowsEl.querySelector<HTMLElement>(".trow") ?? sources?.first() ?? pillsEl.querySelector<HTMLElement>(".tpill"));
      }
      leave();
      return true;
    },
  };
}

function facts(bits: string[]): HTMLElement[] {
  return bits.filter(Boolean).map((b) => h("span" + (b.startsWith("★") ? ".tstar" : /^\d+[A+]?$|^(U|PG|PG-13|R|NC-17|TV-\w+|1[2-8]A?)$/.test(b) ? ".tcert" : ""), null, b));
}

function date(s: string): string {
  const d = new Date(s);
  return isNaN(d.getTime()) ? s : d.toLocaleDateString(undefined, { day: "numeric", month: "short", year: "numeric" });
}

/**
 * An episode chosen: its own cover over the page (the episode's still and line, its story), Resume and From the start
 * where it was left part-way, then PLAY FROM with every source as each answers. With a single source and nothing to
 * resume it plays at once.
 */
class EpisodeCover {
  readonly el: HTMLElement;
  private list: SourceList;
  private had: HTMLElement | null;

  constructor(
    private o: {
      key: string;
      e: VodEpisode;
      words: VodExtras["episodes"][string] | undefined;
      show: string;
      logo: string;
      still: string;
      point: VodResume | null;
      play: (ep: string, copy: string, from: "resume" | "start") => void;
      onClose: () => void;
    },
  ) {
    this.had = document.activeElement as HTMLElement | null;
    const e = o.e;
    const name = e.title || o.words?.title || "";
    const plot = e.plot || o.words?.plot || "";
    const rows = h("div.trows");
    let landed = !!o.point;
    if (o.point)
      rows.append(
        row({ icon: "play", accent: true, title: "Resume", sub: left(o.point.duration - o.point.position), fill: o.point.position / o.point.duration, onPick: () => o.play(e.id, o.point!.copy, "resume"), cls: "trow-resume" }),
        row({ icon: "restart", title: "From the start", sub: length(e.minutes || o.words?.minutes || 0), onPick: () => o.play(e.id, o.point!.copy, "start") }),
      );
    this.list = new SourceList(o.key, e.id, {
      onPick: (s) => o.play(e.id, s.id, o.point ? "resume" : "start"),
      onChange: (l) => {
        // The remote on the best source as it comes (where the episode wasn't started), once.
        if (!landed && l.first()) {
          landed = true;
          focus(l.first());
        }
        if (l.done && l.sources.length === 1 && !o.point) o.play(e.id, l.sources[0].id, "start");
      },
    });
    this.el = h(
      "div.tepcover",
      { "data-nav-scope": "" },
      h("div.tepcover-ground", { style: o.still ? { backgroundImage: `url("${sized(o.still, window.innerWidth, "backdrop")}")` } : undefined }),
      h(
        "div.tepcover-card",
        null,
        h("button.vback", { "data-nav": "", onclick: () => this.close() }, vicon("back", 18), o.show),
        h(
          "div.tepcover-head",
          null,
          h("div.tepcover-still", { style: { "--tint": tint(name || o.show) } as never }, o.still ? picture(o.still, cssWidth(24), "backdrop", { eager: true, cls: "tep-pic" }) : h("div.tep-none", null, `E${e.number}`)),
          h(
            "div.tepcover-words",
            null,
            o.logo ? picture(o.logo, cssWidth(16), "logo", { eager: true, cls: "tepcover-logo" }) : h("div.tepcover-show", null, o.show),
            h("h2", null, epLine({ season: e.season, number: e.number, title: name })),
            h("div.tfacts", null, facts([length(e.minutes || o.words?.minutes || 0), e.aired || o.words?.aired ? date(e.aired || o.words!.aired) : ""])),
            plot ? h("p.tplot", null, plot) : null,
          ),
        ),
        rows,
        this.list.el,
      ),
    );
    document.body.append(this.el);
    requestAnimationFrame(() => this.el.classList.add("on"));
    focus(rows.querySelector<HTMLElement>(".trow") ?? this.el.querySelector<HTMLElement>(".vback"));
    this.list.start();
  }

  close(quiet = false): void {
    this.list.close();
    this.el.remove();
    if (!quiet) {
      focus(this.had);
      this.o.onClose();
    }
  }
}
