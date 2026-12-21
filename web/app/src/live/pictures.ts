/**
 * Programme pictures in the guide's band and the player's banner (the TV app's ProgrammePictures): the family's own
 * choice for this airing or for the show, else the guide's own picture, else one looked up by title (TVMaze) by the
 * server. Asked only once the remote rests on a programme a moment, so going quickly down the guide asks for nothing,
 * and kept for the session. Change picture offers the guide's and TVMaze's pictures to choose from.
 */

import type { Programme } from "../../../shared/types";
import { viaProxy } from "../data/api";
import { h } from "../ui/dom";
import { focus } from "../ui/focus";
import { liveApi } from "./api";
import { menu, openLayer, toast } from "./layer";

const known = new Map<string, Promise<string>>();
const KEEP = 600;

/** The programme's picture's address ("" none). */
export function picture(key: string, p: Programme): Promise<string> {
  const id = key + "@" + p.start;
  let got = known.get(id);
  if (!got) {
    got = liveApi
      .picture(key, p.start)
      .then((a) => a.url)
      .catch(() => {
        known.delete(id);
        return p.icon;
      });
    known.set(id, got);
    if (known.size > KEEP) known.delete(known.keys().next().value as string);
  }
  return got;
}

const waiting = new WeakMap<HTMLElement, number>();

/** Shows the programme's picture in host once the remote has rested on it (host is emptied at once). */
export function pictureInto(host: HTMLElement, key: string, p: Programme | null, rest = 200): void {
  window.clearTimeout(waiting.get(host));
  const id = p ? `${key}@${p.start}` : "";
  if (host.dataset.picture === id && host.firstChild) return;
  host.dataset.picture = id;
  host.replaceChildren();
  host.classList.remove("has-picture");
  if (!p) return;
  waiting.set(
    host,
    window.setTimeout(async () => {
      const url = await picture(key, p);
      if (host.dataset.picture !== id || !url) return;
      const img = h("img", { src: viaProxy(url), alt: "", decoding: "async", draggable: "false" }) as HTMLImageElement;
      img.addEventListener("load", () => host.dataset.picture === id && host.classList.add("has-picture"), { once: true });
      img.addEventListener("error", () => img.remove(), { once: true });
      host.replaceChildren(img);
    }, rest),
  );
}

/** Change picture: the guide's and TVMaze's pictures for it (a search for another title too), then this airing or every time. */
export async function changePicture(key: string, p: Programme, changed?: () => void): Promise<void> {
  const grid = h("div.picture-grid");
  const q = h("input.field-input", { value: p.title, "data-nav": "", autocomplete: "off", spellcheck: false, placeholder: "Search by title" }) as HTMLInputElement;
  const message = h("p.muted.picture-message", null, "Looking…");
  const keep = async (scope: "airing" | "show" | "reset", url?: string) => {
    await liveApi.choosePicture({ key, start: p.start, scope, url });
    // Every airing of the show may have changed: what is held is asked again.
    known.clear();
    toast(scope === "reset" ? "Back to the automatic picture" : "Picture changed");
    layer.close();
    changed?.();
  };
  const find = async () => {
    message.textContent = "Looking…";
    grid.replaceChildren();
    try {
      const list = await liveApi.candidates(key, p.start, q.value.trim());
      message.textContent = list.length ? "" : "No pictures found. Try another title.";
      grid.replaceChildren(
        ...list.map((c) =>
          h(
            "button.picture-choice",
            {
              "data-nav": "",
              title: c.source,
              onclick: () =>
                menu("Use this picture", [
                  { label: "For this airing only", run: () => keep("airing", c.url) },
                  { label: `Every time ${p.title || "it"} is on`, run: () => keep("show", c.url) },
                ]),
            },
            h("img", { src: viaProxy(c.url), alt: "", loading: "lazy", decoding: "async", draggable: "false" }),
            h("span", null, c.source),
          ),
        ),
      );
      focus(grid.querySelector<HTMLElement>(".picture-choice"));
    } catch (e) {
      message.textContent = (e as Error).message;
    }
  };
  const form = h(
    "form.menu.picture-picker",
    { onsubmit: (e: Event) => (e.preventDefault(), find()) },
    h("div.menu-head", null, h("h2", null, "Change picture"), h("p", null, p.title)),
    h("div.picture-search", null, q, h("button.button", { type: "submit", "data-nav": "" }, "Search")),
    message,
    grid,
    h("div.ask-buttons", null, h("button.button", { type: "button", "data-nav": "", onclick: () => keep("reset").catch((e) => toast(e.message, "error")) }, "Back to automatic")),
  );
  const layer = openLayer(form);
  await find();
}
