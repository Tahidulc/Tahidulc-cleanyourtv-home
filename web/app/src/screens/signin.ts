/**
 * Sign in: the family's own IPTV provider, as the TV app's setup asks for it (tvapp engine/Setup.java, Source.java):
 * an Xtream Codes server, username and password, or an M3U playlist address and (optionally) its XMLTV guide address.
 * The server tries it before keeping it (in its own data folder, mode 600); the password never comes back to the UI.
 */

import type { SourceInput, SourceType } from "../../../shared/types";
import { api } from "../data/api";
import { store } from "../data/store";
import { forgetGuide } from "../data/epg";
import { h } from "../ui/dom";
import { focus } from "../ui/focus";
import type { ScreenDef } from "./screen";

export const signIn: ScreenDef = {
  tab: null,
  mount(root) {
    let type: SourceType = "xtream";
    const field = (label: string, name: string, attrs: Record<string, unknown> = {}) => {
      const input = h("input.field-input", { name, "data-nav": "", autocomplete: "off", spellcheck: false, ...attrs }) as HTMLInputElement;
      return { input, el: h("label.field", null, h("span.field-label", null, label), input) };
    };
    const server = field("Server", "server", { placeholder: "http://example.invalid:8080", inputmode: "url" });
    const user = field("Username", "username", { autocomplete: "username" });
    const pass = field("Password", "password", { type: "password", autocomplete: "current-password" });
    const m3u = field("Playlist address (M3U)", "m3uUrl", { placeholder: "http://example.invalid/playlist.m3u", inputmode: "url" });
    const guide = field("Guide address (XMLTV, optional)", "guideUrl", { placeholder: "http://example.invalid/guide.xml.gz", inputmode: "url" });
    const xtreamBox = h("div.fields", null, server.el, user.el, pass.el);
    const m3uBox = h("div.fields", null, m3u.el);
    const message = h("p.form-message", { role: "status" });
    const submit = h("button.button.button-primary", { type: "submit", "data-nav": "" }, "Sign in") as HTMLButtonElement;
    const pick = (t: SourceType) => {
      type = t;
      xtreamTab.classList.toggle("on", t === "xtream");
      m3uTab.classList.toggle("on", t === "m3u");
      xtreamBox.hidden = t !== "xtream";
      m3uBox.hidden = t !== "m3u";
      message.textContent = "";
    };
    const xtreamTab = h("button.segment.on", { type: "button", "data-nav": "", "data-autofocus": "", onclick: () => pick("xtream") }, "Xtream Codes");
    const m3uTab = h("button.segment", { type: "button", "data-nav": "", onclick: () => pick("m3u") }, "M3U playlist");

    const form = h(
      "form.signin-card",
      {
        onsubmit: async (e: Event) => {
          e.preventDefault();
          const input: SourceInput =
            type === "xtream"
              ? { type, server: server.input.value, username: user.input.value, password: pass.input.value, guideUrl: guide.input.value }
              : { type, m3uUrl: m3u.input.value, guideUrl: guide.input.value };
          submit.disabled = true;
          form.classList.add("busy");
          message.className = "form-message";
          message.textContent = "Checking with your provider…";
          try {
            const s = await api.signIn(input);
            pass.input.value = "";
            store.status = s;
            store.reset();
            forgetGuide();
            await store.ensure();
            location.hash = "#/guide";
          } catch (err) {
            message.className = "form-message error";
            message.textContent = (err as Error).message;
            submit.disabled = false;
            form.classList.remove("busy");
          }
        },
      },
      h("div.signin-brand", null, h("span.brand-mark.big", null, "H"), h("span.brand-name", null, "HOMEFIELD")),
      h("h1", null, "Sign in to your TV service"),
      h("p.lede", null, "Use the details your IPTV provider gave you. They stay on this computer, in Homefield's own folder."),
      h("div.segments", { role: "tablist" }, xtreamTab, m3uTab),
      xtreamBox,
      m3uBox,
      guide.el,
      message,
      submit,
    );
    pick("xtream");
    // Enter in a field goes on to the next one; in the last one it signs in (the form's own submit).
    form.addEventListener("keydown", (e) => {
      const t = e.target as HTMLElement;
      if (e.key !== "Enter" || t.tagName !== "INPUT") return;
      const inputs = [...form.querySelectorAll<HTMLInputElement>("input")].filter((i) => !i.closest("[hidden]"));
      const i = inputs.indexOf(t as HTMLInputElement);
      if (i >= 0 && i < inputs.length - 1) {
        e.preventDefault();
        e.stopPropagation();
        focus(inputs[i + 1]);
      }
    });
    const current = store.status?.source;
    root.append(
      h(
        "div.signin",
        null,
        form,
        current ? h("p.signin-note", null, `Signed in now: ${current.describe}. Signing in again replaces it.`) : null,
      ),
    );
    // Enter in the last field is the form's own submit (the router never clicks an input).
    return {};
  },
};
