/**
 * Edit channels (#/edit; the TV app's channel and category editing, MergeScreen and RenameScreen): every category and
 * every channel, hidden ones too. The categories down the left: OK offers to rename, hide, move or lock one, or give
 * it back the playlist's order. A category's channels on the right (or, with words in Find, every channel that
 * matches): OK offers to rename, hide, move, merge into another channel, change the logo, lock, or play this version.
 * Move picks a row up: Up and Down carry it, OK or Back puts it down. The lists elsewhere follow a moment later.
 */

import type { EditableChannel, EditOp, EditsResponse, GroupInfo } from "../../../../shared/live";
import { viaProxy } from "../../data/api";
import type { ScreenDef } from "../../screens/screen";
import { viewSwitch } from "../../screens/channels";
import { h } from "../../ui/dom";
import { focus } from "../../ui/focus";
import { empty, initials, loading } from "../../ui/widgets";
import { liveApi, liveData, refreshChannels } from "../api";
import { liveIcon, menu, MenuItem, pick, prompt, toast } from "../layer";
import { withPin } from "../pin";

export const editScreen: ScreenDef = {
  tab: "guide",
  async mount(root) {
    const page = h("div.edit");
    root.append(viewSwitch("edit"), page);
    page.append(loading("Reading your channels…"));
    let data: EditsResponse;
    try {
      [data] = await Promise.all([liveApi.edits(), liveData.ensure()]);
    } catch (e) {
      page.replaceChildren(empty("Channels can't be edited now", (e as Error).message));
      return {};
    }
    let group = data.groups[0]?.name ?? "";
    let moving: { kind: "group" | "channel"; key: string } | null = null;
    let refreshTimer = 0;

    const find = h("input.field-input.edit-find", { placeholder: "Find a channel", "data-nav": "", autocomplete: "off", spellcheck: false }) as HTMLInputElement;
    const groupsEl = h("div.edit-groups", { role: "list" });
    const channelsEl = h("div.edit-channels", { role: "list" });
    const hint = h("p.muted.edit-hint");
    page.replaceChildren(
      h("div.edit-top", null, h("h1", null, "Edit channels"), find),
      h("div.edit-body", null, h("div.edit-col", null, h("h2.row-title", null, "Categories"), groupsEl), h("div.edit-col", null, h("h2.row-title.edit-group-title"), channelsEl)),
      hint,
    );

    /** The lists elsewhere (guide, channel list, Home) read again once the edits pause. */
    const later = () => {
      window.clearTimeout(refreshTimer);
      refreshTimer = window.setTimeout(() => refreshChannels().catch(() => undefined), 700);
    };
    const apply = async (op: EditOp) => {
      try {
        data = await liveApi.edit(op);
        later();
        draw();
      } catch (e) {
        toast((e as Error).message, "error");
      }
    };
    const lock = async (change: { lockChannel?: { key: string; on: boolean }; lockGroup?: { name: string; on: boolean } }) => {
      const st = await withPin(() => liveApi.changeParental(change));
      if (!st) return;
      liveData.set({ parental: st });
      data = await liveApi.edits();
      later();
      draw();
    };

    const listedAt = () => new Map(data.listed.map((k, i) => [k, i]));
    const channelsOf = (g: string): EditableChannel[] => {
      const at = listedAt();
      const big = Number.MAX_SAFE_INTEGER;
      return data.channels.filter((c) => c.group === g).sort((a, b) => (at.get(a.row) ?? big) - (at.get(b.row) ?? big) || a.number - b.number);
    };

    const groupMenu = (g: GroupInfo) => {
      const items: MenuItem[] = [
        { label: "Rename", run: async () => {
          const shown = await prompt("Rename the category", { value: g.shown, words: `Leave it empty for the playlist's own name (${g.name}).` });
          if (shown !== null) await apply({ op: "group", name: g.name, shown });
        } },
        { label: g.hidden ? "Show it" : "Hide it", detail: g.hidden ? "Back in the lists" : "Out of the guide and the lists", run: () => apply({ op: "group", name: g.name, hidden: !g.hidden }) },
        { label: "Move", detail: "Up and Down move it, OK puts it down", run: () => startMoving("group", g.name) },
      ];
      if (g.ordered) items.push({ label: "Use the playlist's order", detail: "For its channels", run: () => apply({ op: "group", name: g.name, resetOrder: true }) });
      if (liveData.parental.hasPin) items.push({ label: g.locked ? "Unlock it" : "Lock it with the PIN", run: () => lock({ lockGroup: { name: g.name, on: !g.locked } }) });
      menu(g.shown, items, `${g.channels} channel${g.channels === 1 ? "" : "s"}`);
    };

    const channelMenu = (c: EditableChannel) => {
      const versions = data.channels.filter((x) => x.row === c.row);
      const items: MenuItem[] = [
        { label: "Rename", run: async () => {
          const name = await prompt("Rename the channel", { value: c.name, words: `Leave it empty for the playlist's own name (${c.original}).` });
          if (name !== null) await apply({ op: "channel", key: c.key, name });
        } },
        { label: c.hidden ? "Show it" : "Hide it", run: () => apply({ op: "channel", key: c.key, hidden: !c.hidden }) },
        { label: "Move", detail: "Up and Down move it, OK puts it down", run: () => startMoving("channel", c.key) },
      ];
      if (c.mergedInto) {
        const into = data.channels.find((x) => x.key === c.mergedInto);
        items.push({ label: "Unmerge", detail: into ? `From ${into.name}` : undefined, run: () => apply({ op: "merge", key: c.key, into: null }) });
      } else {
        items.push({
          label: "Merge into another channel",
          detail: "It leaves the lists and stands in when that one's stream drops",
          run: async () => {
            const into = await pick(
              `Merge ${c.name} into…`,
              data.channels.filter((x) => x.row !== c.row && !x.mergedInto).map((x) => ({ label: x.name, detail: `${x.number} · ${x.group}${x.quality ? " · " + x.quality : ""}`, value: x.key })),
            );
            if (into) await apply({ op: "merge", key: c.key, into });
          },
        });
      }
      if (versions.length > 1 && c.quality) items.push({ label: "Play this version", detail: `${c.quality}, for ${versions.find((v) => v.key === c.row)?.name ?? c.name}`, run: () => apply({ op: "quality", row: c.row, key: c.key }) });
      items.push({
        label: "Change the logo",
        run: async () => {
          const logo = await prompt("The channel's logo", { value: "", placeholder: "https://…", words: "A picture's address. Empty: back to the automatic logo." });
          if (logo !== null) await apply({ op: "channel", key: c.key, logo });
        },
      });
      if (liveData.parental.hasPin) items.push({ label: c.locked ? "Unlock it" : "Lock it with the PIN", run: () => lock({ lockChannel: { key: c.key, on: !c.locked } }) });
      menu(c.name, items, `${c.number} · ${c.group}${c.name !== c.original ? ` · ${c.original}` : ""}`);
    };

    const startMoving = (kind: "group" | "channel", key: string) => {
      moving = { kind, key };
      draw();
      toast("Up and Down move it. OK puts it down.");
    };

    const marks = (x: { hidden: boolean; locked: boolean }) => [
      x.hidden ? h("span.edit-mark", null, "Hidden") : null,
      x.locked ? h("span.edit-mark.edit-locked", null, liveIcon("lock", 13), "Locked") : null,
    ];

    const groupRow = (g: GroupInfo) =>
      h(
        "button.edit-group" + (g.name === group ? ".on" : "") + (moving?.kind === "group" && moving.key === g.name ? ".moving" : "") + (g.hidden ? ".is-hidden" : ""),
        {
          "data-nav": "",
          "data-group": g.name,
          role: "listitem",
          onfocus: () => {
            if (find.value || g.name === group) return;
            group = g.name;
            drawChannels();
            for (const el of groupsEl.querySelectorAll(".edit-group")) el.classList.toggle("on", (el as HTMLElement).dataset.group === group);
          },
          onclick: () => (moving ? stopMoving() : groupMenu(g)),
        },
        h("span.edit-name", null, g.shown, g.shown !== g.name ? h("span.edit-was", null, g.name) : null),
        h("span.edit-count", null, String(g.channels)),
        ...marks(g),
        g.ordered ? h("span.edit-mark", null, "Own order") : null,
      );

    const channelRow = (c: EditableChannel) =>
      h(
        "button.edit-row" + (moving?.kind === "channel" && moving.key === c.key ? ".moving" : "") + (c.hidden ? ".is-hidden" : ""),
        { "data-nav": "", "data-key": c.key, role: "listitem", onclick: () => (moving ? stopMoving() : channelMenu(c)) },
        h("span.num", null, String(c.number)),
        h("span.edit-logo", null, c.logo ? h("img", { src: viaProxy(c.logo), alt: "", loading: "lazy", decoding: "async" }) : h("span.logo-initials", null, initials(c.name))),
        h(
          "span.edit-name",
          null,
          c.name,
          c.name !== c.original ? h("span.edit-was", null, c.original) : null,
          find.value ? h("span.edit-was", null, c.group) : null,
        ),
        c.quality ? h("span.edit-mark.edit-quality", null, c.quality) : null,
        c.playlist !== "p0" ? h("span.edit-mark", null, "Playlist " + (Number(c.playlist.slice(1)) + 1)) : null,
        c.mergedInto ? h("span.edit-mark", null, "Merged") : null,
        ...marks(c),
      );

    const drawChannels = () => {
      const q = find.value.trim().toLowerCase();
      const title = page.querySelector(".edit-group-title")!;
      let list: EditableChannel[];
      if (q) {
        list = data.channels.filter((c) => c.name.toLowerCase().includes(q) || c.original.toLowerCase().includes(q)).slice(0, 300);
        title.textContent = `Channels matching “${find.value.trim()}”`;
      } else {
        list = channelsOf(group);
        title.textContent = data.groups.find((g) => g.name === group)?.shown ?? "Channels";
      }
      channelsEl.replaceChildren(...list.map(channelRow));
      if (!list.length) channelsEl.append(empty("No channels", q ? "Nothing matches." : "This category is empty."));
    };

    const draw = () => {
      const active = document.activeElement as HTMLElement | null;
      const hadKey = active?.dataset?.key;
      const hadGroup = active?.dataset?.group;
      groupsEl.replaceChildren(...data.groups.map(groupRow));
      drawChannels();
      hint.textContent = moving ? "Moving: Up and Down carry it, OK or Back puts it down." : "OK on a category or a channel: its options. Find looks through every category.";
      const back =
        (hadKey && channelsEl.querySelector<HTMLElement>(`[data-key="${CSS.escape(hadKey)}"]`)) ||
        (hadGroup && groupsEl.querySelector<HTMLElement>(`[data-group="${CSS.escape(hadGroup)}"]`));
      if (back) focus(back);
    };

    const stopMoving = () => {
      moving = null;
      draw();
    };

    find.addEventListener("input", () => drawChannels());
    draw();
    focus(groupsEl.querySelector<HTMLElement>(".edit-group"));

    return {
      unmount() {
        // Left before the lists followed: they read the edits now.
        if (refreshTimer) {
          window.clearTimeout(refreshTimer);
          refreshChannels().catch(() => undefined);
        }
      },
      onKey(k) {
        if (!moving) return false;
        if (k === "up" || k === "down") {
          const dir = k === "up" ? -1 : 1;
          const m = moving;
          if (m.kind === "group") apply({ op: "group", name: m.key, dir });
          else apply({ op: "move", key: m.key, dir });
          return true;
        }
        if (k === "ok" || k === "back") {
          stopMoving();
          return true;
        }
        return k === "left" || k === "right";
      },
    };
  },
};
