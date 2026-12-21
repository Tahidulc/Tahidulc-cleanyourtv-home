/**
 * Playlists (#/playlists; the TV app's Sources): the one signed in with and those added after, all together in the
 * lists (the same channel from two playlists one row, the other's stream its backup) or one at a time. Each can be
 * renamed, left out of the lists (still kept), or removed; Add a playlist asks as sign-in does. Logins stay on the
 * server, as the first one's do.
 */

import type { PlaylistInput, PlaylistsResponse } from "../../../../shared/live";
import type { SourceType } from "../../../../shared/types";
import type { ScreenDef } from "../../screens/screen";
import { append, h } from "../../ui/dom";
import { focus } from "../../ui/focus";
import { empty, loading } from "../../ui/widgets";
import { liveApi, refreshChannels } from "../api";
import { ask, openLayer, prompt, toast } from "../layer";

export const playlistsScreen: ScreenDef = {
  tab: "settings",
  async mount(root) {
    const page = h("div.settings.playlists");
    root.append(page);
    page.append(loading("Reading your playlists…"));
    let data: PlaylistsResponse;
    try {
      data = await liveApi.playlists();
    } catch (e) {
      page.replaceChildren(empty("Playlists can't be read now", (e as Error).message));
      return {};
    }

    const busy = async (words: string, fn: () => Promise<PlaylistsResponse>) => {
      toast(words);
      try {
        data = await fn();
        await refreshChannels(true);
      } catch (e) {
        toast((e as Error).message, "error");
      }
      draw();
    };

    const draw = () => {
      const had = (document.activeElement as HTMLElement | null)?.dataset?.act;
      const all = data.list.length > 1;
      page.replaceChildren();
      append(page, [
        h("h1", null, "Playlists"),
        h(
          "p.muted",
          null,
          "Channels from several playlists are listed together: the same channel from two of them is one row, the other's stream standing in when one drops.",
        ),
        all
          ? h(
              "section.settings-group",
              null,
              h("h2", null, "Show"),
              h(
                "div.chips",
                null,
                h("button.chip" + (data.active === "" ? ".on" : ""), { "data-nav": "", "data-act": "active:", onclick: () => busy("Showing every playlist…", () => liveApi.setActive("")) }, "Every playlist together"),
                ...data.list.map((p) =>
                  h("button.chip" + (data.active === p.id ? ".on" : ""), { "data-nav": "", "data-act": "active:" + p.id, onclick: () => busy(`Showing ${p.name} only…`, () => liveApi.setActive(p.id)) }, p.name + " only"),
                ),
              ),
            )
          : null,
        ...data.list.map((p) =>
          h(
            "section.settings-group.playlist",
            null,
            h("h2", null, p.name, p.id === "p0" ? h("span.muted", null, "  · signed in with") : null),
            h("div.settings-item", null, h("span.settings-label", null, "Source"), h("span.settings-value", null, p.describe)),
            h("div.settings-item", null, h("span.settings-label", null, "Channels"), h("span.settings-value", null, p.error ? p.error : p.shown ? p.channels.toLocaleString() : "Left out of the lists")),
            h(
              "div.settings-actions",
              null,
              h("button.button", {
                "data-nav": "",
                "data-act": "rename:" + p.id,
                onclick: async () => {
                  const name = await prompt("Name the playlist", { value: p.name });
                  if (name !== null) busy("Renamed", () => liveApi.changePlaylist(p.id, { name }));
                },
              }, "Rename"),
              all
                ? h("button.button", { "data-nav": "", "data-act": "shown:" + p.id, onclick: () => busy(p.shown ? "Leaving it out…" : "Bringing it back…", () => liveApi.changePlaylist(p.id, { shown: !p.shown })) }, p.shown ? "Leave out of the lists" : "Show in the lists")
                : null,
              p.id !== "p0"
                ? h("button.button.button-danger", {
                    "data-nav": "",
                    "data-act": "remove:" + p.id,
                    onclick: async () => {
                      if (await ask(`Remove ${p.name}?`, "Its channels leave Homefield; its login is forgotten.", "Remove", true)) busy("Removing…", () => liveApi.removePlaylist(p.id));
                    },
                  }, "Remove")
                : null,
            ),
          ),
        ),
        h("div.settings-actions", null, h("button.button.button-primary", { "data-nav": "", "data-act": "add", onclick: () => addPlaylist() }, "Add a playlist"), h("a.button", { href: "#/settings", "data-nav": "" }, "Back to Settings")),
      ]);
      const back = had && page.querySelector<HTMLElement>(`[data-act="${CSS.escape(had)}"]`);
      focus(back || page.querySelector<HTMLElement>("[data-act]"));
    };

    const addPlaylist = () => {
      let type: SourceType = "m3u";
      const field = (label: string, name: string, attrs: Record<string, unknown> = {}) => {
        const input = h("input.field-input", { name, "data-nav": "", autocomplete: "off", spellcheck: false, ...attrs }) as HTMLInputElement;
        return { input, el: h("label.field", null, h("span.field-label", null, label), input) };
      };
      const name = field("Name (optional)", "name", { placeholder: "Sports", "data-autofocus": "" });
      const m3u = field("Playlist address (M3U)", "m3uUrl", { placeholder: "http://example.invalid/playlist.m3u", inputmode: "url" });
      const guide = field("Guide address (XMLTV, optional)", "guideUrl", { placeholder: "http://example.invalid/guide.xml.gz", inputmode: "url" });
      const server = field("Server", "server", { placeholder: "http://example.invalid:8080", inputmode: "url" });
      const user = field("Username", "username");
      const pass = field("Password", "password", { type: "password", autocomplete: "new-password" });
      const m3uBox = h("div.fields", null, m3u.el);
      const xtreamBox = h("div.fields", null, server.el, user.el, pass.el);
      const message = h("p.form-message", { role: "status" });
      const tabs = (["m3u", "xtream"] as SourceType[]).map((t) =>
        h("button.segment", { type: "button", "data-nav": "", onclick: () => choose(t) }, t === "m3u" ? "M3U playlist" : "Xtream Codes"),
      );
      const choose = (t: SourceType) => {
        type = t;
        tabs.forEach((b, i) => b.classList.toggle("on", (i === 0) === (t === "m3u")));
        m3uBox.hidden = t !== "m3u";
        xtreamBox.hidden = t !== "xtream";
      };
      const submit = h("button.button.button-primary", { type: "submit", "data-nav": "" }, "Add") as HTMLButtonElement;
      const form = h(
        "form.menu.add-playlist",
        {
          onsubmit: async (e: Event) => {
            e.preventDefault();
            const input: PlaylistInput =
              type === "m3u"
                ? { type, name: name.input.value, m3uUrl: m3u.input.value, guideUrl: guide.input.value }
                : { type, name: name.input.value, server: server.input.value, username: user.input.value, password: pass.input.value, guideUrl: guide.input.value };
            submit.disabled = true;
            message.className = "form-message";
            message.textContent = "Checking it…";
            try {
              data = await liveApi.addPlaylist(input);
              pass.input.value = "";
              layer.close();
              toast("Playlist added");
              await refreshChannels(true);
              draw();
            } catch (err) {
              message.className = "form-message error";
              message.textContent = (err as Error).message;
              submit.disabled = false;
            }
          },
        },
        h("div.menu-head", null, h("h2", null, "Add a playlist"), h("p", null, "Its channels join the ones you have. The login stays on this computer.")),
        name.el,
        h("div.segments", null, ...tabs),
        m3uBox,
        xtreamBox,
        guide.el,
        message,
        h("div.ask-buttons", null, submit, h("button.button", { type: "button", "data-nav": "", onclick: () => layer.close() }, "Cancel")),
      );
      choose("m3u");
      const layer = openLayer(form);
    };

    draw();
    return {};
  },
};
