/**
 * Who's watching? (#/profiles; the TV app's ProfileFlow): up to five profiles, each with its own favourites and recent
 * channels, picked at the start when Ask at the start is on. Manage profiles (#/profiles/manage) adds, renames,
 * recolours and removes them; a Kids profile sees only children's categories (by their names, or the ones the
 * parents chose) and leaves only with the parents' PIN. Kids Home (#/kids) is where a Kids profile lands.
 */

import type { GroupInfo, Profile } from "../../../../shared/live";
import { kidsName, PROFILE_COLOURS, PROFILE_ICONS, PROFILE_MAX } from "../../../../shared/live";
import { ALL, store } from "../../data/store";
import { forgetGuide } from "../../data/epg";
import { live } from "../../player/live";
import type { ScreenDef } from "../../screens/screen";
import { append, h } from "../../ui/dom";
import { focus } from "../../ui/focus";
import { minutes } from "../../ui/time";
import { empty, loading, logo } from "../../ui/widgets";
import { liveApi, liveData } from "../api";
import { ask, openLayer, toast } from "../layer";
import { withPin } from "../pin";

export const CHOSEN = "homefield.profile-chosen";

const ICONS: Record<string, string> = {
  kite: '<path fill="currentColor" d="M12 2 19 9.5 12 19 5 9.5z"/><path d="M12 19c-1 2 1 2.6 0 4" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round"/>',
  star: '<path fill="currentColor" d="m12 2.8 2.8 5.9 6.4.8-4.7 4.4 1.2 6.4L12 17.1l-5.7 3.2 1.2-6.4-4.7-4.4 6.4-.8z"/>',
  heart: '<path fill="currentColor" d="M12 20.5s-7.6-4.6-9.5-9C1 8.1 3 4.5 6.7 4.5c2.2 0 3.7 1.2 5.3 3.1 1.6-1.9 3.1-3.1 5.3-3.1 3.7 0 5.7 3.6 4.2 7-1.9 4.4-9.5 9-9.5 9z"/>',
  rocket:
    '<path fill="currentColor" d="M12 2c3.2 2.2 5 5.8 5 10l-1.8 3.2H8.8L7 12c0-4.2 1.8-7.8 5-10zm0 6.2a1.9 1.9 0 1 0 0 3.8 1.9 1.9 0 0 0 0-3.8zM8.6 16.6 6 21l3.9-1.6zm6.8 0L18 21l-3.9-1.6z"/>',
};

/** A profile's round picture: its colour, with its icon or its name's first letter. */
export function avatar(p: Pick<Profile, "name" | "colour" | "icon">, cls = "avatar"): HTMLElement {
  const [a, b] = PROFILE_COLOURS[p.colour] ?? PROFILE_COLOURS[0];
  const el = h("span." + cls, { style: { background: `linear-gradient(135deg, ${a}, ${b})` } });
  if (p.icon && ICONS[p.icon]) {
    const s = document.createElementNS("http://www.w3.org/2000/svg", "svg");
    s.setAttribute("viewBox", "0 0 24 24");
    s.setAttribute("aria-hidden", "true");
    s.innerHTML = ICONS[p.icon];
    el.append(s);
  } else el.textContent = (p.name.trim()[0] ?? "?").toUpperCase();
  return el;
}

/** Puts a profile in use (the PIN asked when the server wants it), then reads its lists and goes to its Home. */
export async function useProfile(p: Profile): Promise<void> {
  const r = await withPin(() => liveApi.useProfile(p.id));
  if (!r) return;
  liveData.set({ profiles: r });
  try {
    sessionStorage.setItem(CHOSEN, "1");
  } catch {
    // A browser keeping no session storage: asked again next time.
  }
  live.stop();
  store.reset();
  forgetGuide();
  await store.ensure().catch(() => undefined);
  location.hash = p.kids ? "#/kids" : "#/home";
}

export const profilesScreen: ScreenDef = {
  tab: null,
  async mount(root, params) {
    const page = h("div.profiles");
    root.append(page);
    page.append(loading("Reading the profiles…"));
    await liveData.ensure().catch(() => undefined);
    let manage = params[0] === "manage";

    const draw = () => {
      const had = (document.activeElement as HTMLElement | null)?.dataset?.id;
      const { list, active, ask: askAtStart } = liveData.profiles;
      const tiles = list.map((p) =>
        h(
          "button.profile" + (p.id === active ? ".active" : ""),
          { "data-nav": "", "data-id": String(p.id), onclick: () => (manage ? editProfile(p) : useProfile(p).catch((e) => toast((e as Error).message, "error"))) },
          avatar(p),
          h("span.profile-name", null, p.name),
          p.kids ? h("span.profile-kids", null, "Kids") : null,
          manage ? h("span.profile-edit", null, "Edit") : null,
        ),
      );
      if (manage && list.length < PROFILE_MAX && !liveData.kids)
        tiles.push(h("button.profile.add", { "data-nav": "", "data-id": "add", onclick: () => editProfile(null) }, h("span.avatar.avatar-add", null, "+"), h("span.profile-name", null, "Add a profile")));
      const askToggle = h(
        "button.settings-toggle" + (askAtStart ? ".on" : ""),
        {
          "data-nav": "",
          "data-id": "ask",
          role: "switch",
          "aria-checked": String(askAtStart),
          onclick: async () => {
            try {
              liveData.set({ profiles: await liveApi.setAsk(!askAtStart) });
              draw();
            } catch (e) {
              toast((e as Error).message, "error");
            }
          },
        },
        h("span.toggle-words", null, h("b", null, "Ask at the start"), h("span", null, "Who's watching? each time Homefield opens.")),
        h("span.toggle-knob"),
      );
      page.replaceChildren();
      append(page, [
        h("div.profiles-brand", null, h("span.brand-mark", null, "H"), h("span.brand-name", null, "HOMEFIELD")),
        h("h1", null, manage ? "Manage profiles" : "Who's watching?"),
        h("div.profile-row", null, ...tiles),
        h(
          "div.profiles-actions",
          null,
          liveData.kids ? null : h("button.button", { "data-nav": "", "data-id": "manage", onclick: () => ((manage = !manage), draw()) }, manage ? "Done" : "Manage profiles"),
          manage ? askToggle : null,
        ),
      ]);
      const back = had && page.querySelector<HTMLElement>(`[data-id="${CSS.escape(had)}"]`);
      focus(back || page.querySelector<HTMLElement>(".profile.active") || page.querySelector<HTMLElement>(".profile"));
    };

    const editProfile = (p: Profile | null) => {
      const draft: Partial<Profile> = p
        ? { ...p }
        : { id: -1, name: "", colour: liveData.profiles.list.length % PROFILE_COLOURS.length, icon: "", kids: false };
      const name = h("input.field-input", { value: draft.name ?? "", placeholder: "Name", "data-nav": "", "data-autofocus": "", autocomplete: "off", spellcheck: false, maxlength: 24 }) as HTMLInputElement;
      const preview = h("div.profile-preview");
      const swatches = h("div.swatches");
      const icons = h("div.swatches");
      const kidsBox = h("div");
      const drawEditor = () => {
        draft.name = name.value;
        preview.replaceChildren(avatar({ name: draft.name || "?", colour: draft.colour ?? 0, icon: draft.icon ?? "" }, "avatar.avatar-big"));
        swatches.replaceChildren(
          ...PROFILE_COLOURS.map(([a, b], i) =>
            h("button.swatch" + (draft.colour === i ? ".on" : ""), { type: "button", "data-nav": "", title: `Colour ${i + 1}`, style: { background: `linear-gradient(135deg, ${a}, ${b})` }, onclick: () => ((draft.colour = i), drawEditor()) }),
          ),
        );
        icons.replaceChildren(
          ...PROFILE_ICONS.map((ic) =>
            h(
              "button.swatch.swatch-icon" + ((draft.icon ?? "") === ic ? ".on" : ""),
              { type: "button", "data-nav": "", title: ic || "First letter", onclick: () => ((draft.icon = ic), drawEditor()) },
              avatar({ name: draft.name || "A", colour: draft.colour ?? 0, icon: ic }, "avatar.avatar-small"),
            ),
          ),
        );
        kidsBox.replaceChildren();
        append(kidsBox, [
          p?.id === 0
            ? h("p.muted", null, "The first profile is the parents' own.")
            : h(
                "button.settings-toggle" + (draft.kids ? ".on" : ""),
                { type: "button", "data-nav": "", role: "switch", "aria-checked": String(!!draft.kids), onclick: () => ((draft.kids = !draft.kids), drawEditor()) },
                h("span.toggle-words", null, h("b", null, "Kids profile"), h("span", null, "Only children's channels. Leaving it needs the parents' PIN.")),
                h("span.toggle-knob"),
              ),
          draft.kids ? h("button.button", { type: "button", "data-nav": "", onclick: () => kidsCategories(draft) }, "Choose its categories") : null,
        ]);
      };
      name.addEventListener("input", () => {
        draft.name = name.value;
        preview.replaceChildren(avatar({ name: draft.name || "?", colour: draft.colour ?? 0, icon: draft.icon ?? "" }, "avatar.avatar-big"));
      });
      const save = async () => {
        draft.name = name.value.trim();
        if (!draft.name) {
          toast("Give it a name", "error");
          focus(name);
          return;
        }
        try {
          const r = await withPin(() => liveApi.saveProfile(draft));
          if (!r) return;
          liveData.set({ profiles: r });
          layer.close();
          draw();
        } catch (e) {
          toast((e as Error).message, "error");
        }
      };
      const form = h(
        "form.menu.profile-editor",
        { onsubmit: (e: Event) => (e.preventDefault(), save()) },
        h("div.menu-head", null, h("h2", null, p ? "Edit profile" : "Add a profile")),
        h("div.profile-editor-top", null, preview, name),
        h("div.field-label", null, "Colour"),
        swatches,
        h("div.field-label", null, "Picture"),
        icons,
        kidsBox,
        h(
          "div.ask-buttons",
          null,
          h("button.button.button-primary", { type: "submit", "data-nav": "" }, "Save"),
          p && p.id !== 0
            ? h(
                "button.button.button-danger",
                {
                  type: "button",
                  "data-nav": "",
                  onclick: async () => {
                    if (!(await ask(`Remove ${p.name}?`, "Its favourites and recent channels go with it.", "Remove", true))) return;
                    try {
                      liveData.set({ profiles: await liveApi.deleteProfile(p.id) });
                      layer.close();
                      draw();
                    } catch (e) {
                      toast((e as Error).message, "error");
                    }
                  },
                },
                "Remove",
              )
            : null,
          h("button.button", { type: "button", "data-nav": "", onclick: () => layer.close() }, "Cancel"),
        ),
      );
      drawEditor();
      const layer = openLayer(form);
    };

    draw();
    return {
      onKey(k) {
        if (k === "back" && manage) {
          manage = false;
          draw();
          return true;
        }
        return false;
      },
    };
  },
};

/** A Kids profile's categories: children's ones by their names unless taken away, others only when allowed. */
async function kidsCategories(draft: Partial<Profile>): Promise<void> {
  let groups: GroupInfo[];
  try {
    groups = (await liveApi.edits()).groups;
  } catch (e) {
    toast((e as Error).message, "error");
    return;
  }
  const list = h("div.menu-items.kids-groups");
  const allowed = (g: string) => !!draft.allowGroups?.includes(g) || (!draft.denyGroups?.includes(g) && kidsName(g));
  const flip = (g: string) => {
    const on = !allowed(g);
    const allow = new Set(draft.allowGroups ?? []);
    const deny = new Set(draft.denyGroups ?? []);
    allow.delete(g);
    deny.delete(g);
    if (on && !kidsName(g)) allow.add(g);
    if (!on && kidsName(g)) deny.add(g);
    draft.allowGroups = [...allow];
    draft.denyGroups = [...deny];
  };
  const draw = () => {
    const had = (document.activeElement as HTMLElement | null)?.dataset?.group;
    list.replaceChildren(
      ...groups.map((g) =>
        h(
          "button.settings-toggle" + (allowed(g.name) ? ".on" : ""),
          { type: "button", "data-nav": "", "data-group": g.name, role: "switch", "aria-checked": String(allowed(g.name)), onclick: () => (flip(g.name), draw()) },
          h("span.toggle-words", null, h("b", null, g.shown), h("span", null, `${g.channels} channel${g.channels === 1 ? "" : "s"}${kidsName(g.name) ? " · for children, by its name" : ""}`)),
          h("span.toggle-knob"),
        ),
      ),
    );
    const back = had && list.querySelector<HTMLElement>(`[data-group="${CSS.escape(had)}"]`);
    if (back) focus(back);
  };
  draw();
  const layer = openLayer(
    h(
      "div.menu.kids-picker",
      null,
      h("div.menu-head", null, h("h2", null, "Kids' categories"), h("p", null, "Saved with the profile.")),
      list,
      h("div.ask-buttons", null, h("button.button.button-primary", { "data-nav": "", onclick: () => layer.close() }, "Done")),
    ),
  );
}

/** Kids Home (#/kids): big tiles of the channels a Kids profile may watch, and the way back to Who's watching. */
export const kidsScreen: ScreenDef = {
  tab: null,
  async mount(root) {
    const page = h("div.kids");
    root.append(page);
    page.append(loading());
    await Promise.all([store.ensure(), liveData.ensure()]).catch(() => undefined);
    const draw = () => {
      const p = liveData.profile;
      const had = (document.activeElement as HTMLElement | null)?.dataset?.key;
      const tiles = store.channels.map((c) => {
        const now = store.now(c.key);
        return h(
          "button.kids-tile",
          { "data-nav": "", "data-key": c.key, onclick: () => (location.hash = `#/watch/${encodeURIComponent(c.key)}/${encodeURIComponent(ALL)}`) },
          logo(c, "card-logo"),
          h("span.kids-name", null, c.name),
          h("span.kids-now", null, now ? `${now.title} · ${minutes(now.stop - Date.now())} left` : ""),
        );
      });
      page.replaceChildren(
        h(
          "header.kids-head",
          null,
          p ? avatar(p) : null,
          h("h1", null, p ? `Hi, ${p.name}!` : "Kids"),
          h("div.spacer"),
          h("a.button", { href: "#/profiles", "data-nav": "", "data-key": "profiles" }, "Who's watching?"),
        ),
        tiles.length ? h("div.kids-grid", null, ...tiles) : empty("No channels here yet", "A parent can choose this profile's categories in Manage profiles."),
      );
      const back = had && page.querySelector<HTMLElement>(`[data-key="${CSS.escape(had)}"]`);
      focus(back || page.querySelector<HTMLElement>(".kids-tile") || page.querySelector<HTMLElement>("[data-nav]"));
    };
    draw();
    const off = store.on(draw);
    return {
      unmount: off,
      // Back stays here: Kids Home is as far as a Kids profile goes.
      onKey: (k) => k === "back",
    };
  },
};
