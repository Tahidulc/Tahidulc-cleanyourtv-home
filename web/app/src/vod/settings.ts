/**
 * Settings › Movies and TV Shows: the keys the family enters for TMDB (posters, cast, trailers, Top 10 and Trending),
 * TorBox (their own files as sources, and titles only it has) and OpenSubtitles (subtitles for every film and episode),
 * whether TorBox's copies come first, the subtitles' languages, and whether trailers play by themselves.
 *
 * A key goes one way, to this computer's Homefield server (vod-keys.json in its data folder, readable by the family's
 * account alone): the page is told only whether each is set, so a field is never filled in with one.
 */

import type { VodKeysStatus } from "../../../shared/vod";
import { append, h } from "../ui/dom";
import { vodApi } from "./api";
import { setTrailersOn, trailersOn } from "./trailer";

type Service = "tmdb" | "torbox" | "opensubtitles";

function toggle(label: string, words: string, on: boolean, change: (on: boolean) => void): HTMLElement {
  const el = h(
    "button.settings-toggle" + (on ? ".on" : ""),
    {
      "data-nav": "",
      role: "switch",
      "aria-checked": String(on),
      onclick: () => {
        on = !on;
        el.classList.toggle("on", on);
        el.setAttribute("aria-checked", String(on));
        change(on);
      },
    },
    h("span.toggle-words", null, h("b", null, label), h("span", null, words)),
    h("span.toggle-knob"),
  );
  return el;
}

function secret(name: string, label: string, set: boolean, auto = "off"): HTMLInputElement {
  return h("input.field-input", {
    type: "password",
    name,
    autocomplete: auto,
    spellcheck: "false",
    "aria-label": label,
    placeholder: set ? `${label}: set · enter a new one to replace it` : `${label}: not set`,
    "data-nav": "",
  }) as HTMLInputElement;
}

export function vodSettings(): HTMLElement {
  const box = h("section.settings-group.vset", null, h("h2", null, "Movies and TV Shows"), h("p.muted", null, "Loading…"));
  vodApi
    .keys(true)
    .then((s) => draw(box, s))
    .catch((e: Error) => box.replaceChildren(h("h2", null, "Movies and TV Shows"), h("p.form-message.error", null, e.message)));
  return box;
}

function draw(box: HTMLElement, s: VodKeysStatus): void {
  const redraw = (n: VodKeysStatus) => draw(box, n);
  const key = (service: Service, name: string, words: string, set: boolean, extra?: (form: HTMLFormElement) => HTMLElement[]) => {
    const message = h("p.form-message", { role: "status" });
    const say = (m: string, bad = false) => {
      message.textContent = m;
      message.classList.toggle("error", bad);
    };
    const input = secret(service, `${name} key`, set);
    const form = h("form.vset-form", null, input) as HTMLFormElement;
    const more = extra ? extra(form) : [];
    const check = async () => {
      say("Checking…");
      const r = await vodApi.checkKey(service).catch((e: Error) => ({ ok: false, message: e.message }));
      say(r.message, !r.ok);
    };
    form.addEventListener("submit", async (e) => {
      e.preventDefault();
      const v = input.value.trim();
      const fields = Object.fromEntries(more.filter((m): m is HTMLInputElement => m instanceof HTMLInputElement).map((m) => [m.name, m.value]));
      if (!v && !Object.values(fields).some(Boolean)) return say("Enter the key first.", true);
      say("Saving…");
      try {
        const n = await vodApi.setKeys({
          ...(v ? { [service]: v } : {}),
          ...(fields.osUser !== undefined && fields.osUser !== "" ? { opensubtitlesUser: fields.osUser } : {}),
          ...(fields.osPass ? { opensubtitlesPassword: fields.osPass } : {}),
        });
        input.value = "";
        for (const m of more) if (m instanceof HTMLInputElement) m.value = "";
        redraw(n);
        const again = box.querySelector<HTMLElement>(`[data-service="${service}"] .form-message`);
        if (again) {
          again.textContent = "Saved. Checking…";
          const r = await vodApi.checkKey(service).catch((err: Error) => ({ ok: false, message: err.message }));
          again.textContent = r.message;
          again.classList.toggle("error", !r.ok);
        }
      } catch (err) {
        say((err as Error).message, true);
      }
    });
    append(form, [
      ...more,
      h("button.button", { type: "submit", "data-nav": "" }, "Save"),
      set ? h("button.button", { type: "button", "data-nav": "", onclick: check }, "Check") : null,
      set
        ? h(
            "button.button.button-danger",
            {
              type: "button",
              "data-nav": "",
              onclick: async () => redraw(await vodApi.setKeys(service === "opensubtitles" ? { opensubtitles: "", opensubtitlesUser: "", opensubtitlesPassword: "" } : { [service]: "" })),
            },
            "Remove",
          )
        : null,
    ]);
    return h(
      "div.vset-key",
      { dataset: { service } },
      h("div.vset-head", null, h("b", null, name), h("span.vset-state" + (set ? ".on" : ""), null, set ? "Set" : "Not set")),
      h("p.vset-words", null, words),
      form,
      message,
    );
  };

  const langs = h("input.field-input", { name: "langs", value: s.subLanguages.join(", "), spellcheck: "false", "aria-label": "Subtitle languages", "data-nav": "" }) as HTMLInputElement;
  const langMessage = h("p.form-message", { role: "status" });
  const langForm = h("form.vset-form", null, langs, h("button.button", { type: "submit", "data-nav": "" }, "Save")) as HTMLFormElement;
  langForm.addEventListener("submit", async (e) => {
    e.preventDefault();
    const list = langs.value.split(/[\s,]+/).filter(Boolean);
    try {
      const n = await vodApi.setKeys({ subLanguages: list });
      langs.value = n.subLanguages.join(", ");
      langMessage.textContent = "Saved.";
    } catch (err) {
      langMessage.textContent = (err as Error).message;
    }
  });

  const reloadMessage = h("p.form-message", { role: "status" });
  box.replaceChildren(
    h("h2", null, "Movies and TV Shows"),
    h(
      "p.muted.vset-words",
      null,
      "Keys stay on this computer, in Homefield's own data folder, readable by you alone. They are never shown again, sent to this page, or logged.",
    ),
    key("tmdb", "TMDB", "Posters, backdrops, logos, cast, trailers, Top 10 and Trending for every film and show. A free API key (or read access token) from themoviedb.org.", s.tmdb),
    key("torbox", "TorBox", "Your own finished TorBox files of a film or episode as sources (marked green), and the films and shows only your TorBox has.", s.torbox),
    toggle("TorBox's copies first", "Offer your TorBox files before the playlist's copies.", s.torboxFirst, async (on) => {
      await vodApi.setKeys({ torboxFirst: on }).catch(() => undefined);
    }),
    key(
      "opensubtitles",
      "OpenSubtitles",
      `Subtitles for every film and episode, in your languages. An API key from opensubtitles.com${s.opensubtitlesAccount ? "; your account is set" : "; your account (optional) allows more downloads a day"}.`,
      s.opensubtitles,
      () => [
        h("input.field-input", { name: "osUser", autocomplete: "off", spellcheck: "false", placeholder: s.opensubtitlesAccount ? "Username: set" : "Username (optional)", "aria-label": "OpenSubtitles username", "data-nav": "" }),
        secret("osPass", "Password", s.opensubtitlesAccount, "new-password"),
      ],
    ),
    h(
      "div.vset-key",
      null,
      h("div.vset-head", null, h("b", null, "Subtitle languages")),
      h("p.vset-words", null, "Two-letter codes, your first choice first: en, fr, es…"),
      langForm,
      langMessage,
    ),
    toggle("Trailers play on title pages", "The trailer plays in the poster's place, without sound, when you rest on a title's page (this browser).", trailersOn(), setTrailersOn),
    h(
      "div.settings-actions",
      null,
      h(
        "button.button",
        {
          "data-nav": "",
          onclick: async () => {
            reloadMessage.textContent = "Reading your films and shows again…";
            const b = await vodApi.reload(false).catch((e: Error) => ({ error: e.message, total: 0 }));
            reloadMessage.textContent = b.error ? b.error : "Up to date.";
          },
        },
        "Read films and shows again",
      ),
    ),
    reloadMessage,
  );
}
