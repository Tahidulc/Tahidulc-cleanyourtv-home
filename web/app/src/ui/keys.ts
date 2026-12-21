/**
 * The remote, from a keyboard: the arrow keys are the D-pad, Enter is OK, Escape (or Backspace outside a text field)
 * is Back, PageUp/PageDown (or + and -) are CH+ and CH−, I is Info, L the last channel, F favourite, digits tune a
 * channel number, M (or the context-menu key) Menu, B the scoreboard, P picture-in-picture, U mute, G the guide, and /
 * opens Search. Screens get these names, never key codes.
 *
 * Settings › Remote control can give an action keys of its own (setKeyMap: they then stand for it instead of the ones
 * it comes with) and swap CH+ and CH−. The arrows, the digits and the media keys always keep their meaning.
 */

export type RemoteKey =
  | "up" | "down" | "left" | "right" | "ok" | "back"
  | "chup" | "chdown" | "info" | "last" | "fav" | "menu" | "board" | "search" | "guide" | "pip" | "mute"
  | `digit${0 | 1 | 2 | 3 | 4 | 5 | 6 | 7 | 8 | 9}`;

/** The keys each action comes with (the keyboard's names: KeyboardEvent.key, letters in lower case). */
export const DEFAULT_KEYS: Record<string, string[]> = {
  ok: [" "],
  back: ["Backspace"],
  chup: ["PageUp", "+", "="],
  chdown: ["PageDown", "-", "_"],
  info: ["i"],
  last: ["l"],
  fav: ["f"],
  menu: ["m", "ContextMenu"],
  board: ["b"],
  guide: ["g"],
  search: ["/"],
  pip: ["p"],
  mute: ["u"],
};

/** Keys that are always the same: the D-pad, OK and Back (so the remote can never be lost). */
export const FIXED_KEYS: Record<string, string> = {
  ArrowUp: "up", ArrowDown: "down", ArrowLeft: "left", ArrowRight: "right", Enter: "ok", Escape: "back",
};

/** Keys that keep working in a text field (the rest are typed into it). */
const WHILE_TYPING = new Set(["PageUp", "PageDown", "ContextMenu"]);

let table = new Map<string, RemoteKey>();
let reversed = false;

/** The keys as Settings has them: an action's own keys (in place of its defaults), and CH+/CH− swapped or not. */
export function setKeyMap(own: Record<string, string[]>, reverse: boolean): void {
  const t = new Map<string, RemoteKey>();
  for (const [action, keys] of Object.entries(DEFAULT_KEYS)) {
    if (own[action]?.length) continue;
    for (const k of keys) t.set(norm(k), action as RemoteKey);
  }
  // An action's own keys win over another's defaults.
  for (const [action, keys] of Object.entries(own)) for (const k of keys) t.set(norm(k), action as RemoteKey);
  table = t;
  reversed = reverse;
}
setKeyMap({}, false);

/** The actions' keys now (for Settings' page). */
export function keysOf(action: string): string[] {
  const fixed = Object.entries(FIXED_KEYS).filter(([, a]) => a === action).map(([k]) => k);
  return [...fixed, ...[...table.entries()].filter(([, a]) => a === action).map(([k]) => k)];
}

function norm(k: string): string {
  return k.length === 1 ? k.toLowerCase() : k;
}

/** A key's name for people: "Esc", "Page Up", "Space", "F". */
export function keyName(k: string): string {
  const names: Record<string, string> = {
    " ": "Space", Escape: "Esc", PageUp: "Page Up", PageDown: "Page Down", ContextMenu: "Menu key", Backspace: "Backspace",
    ArrowUp: "↑", ArrowDown: "↓", ArrowLeft: "←", ArrowRight: "→", Enter: "Enter",
  };
  return names[k] ?? (k.length === 1 ? k.toUpperCase() : k);
}

export function isTextField(el: Element | null): boolean {
  if (!el) return false;
  const tag = el.tagName;
  if (tag === "TEXTAREA") return true;
  if (tag !== "INPUT") return (el as HTMLElement).isContentEditable;
  const type = (el as HTMLInputElement).type;
  return !["checkbox", "radio", "button", "submit", "range", "file"].includes(type);
}

/** The remote key a keyboard event means, or null (left to the browser). */
export function remoteKey(e: KeyboardEvent): RemoteKey | null {
  if (e.ctrlKey || e.metaKey || e.altKey) return null;
  const typing = isTextField(document.activeElement);
  switch (e.key) {
    case "ArrowUp": return "up";
    case "ArrowDown": return "down";
    case "ArrowLeft": return typing ? null : "left";
    case "ArrowRight": return typing ? null : "right";
    case "Enter": return "ok";
    case "Escape": case "GoBack": case "BrowserBack": return "back";
    case "ChannelUp": return reversed ? "chdown" : "chup";
    case "ChannelDown": return reversed ? "chup" : "chdown";
  }
  if (typing && !WHILE_TYPING.has(e.key)) return null;
  const a = table.get(norm(e.key));
  if (a) {
    if (reversed && a === "chup") return "chdown";
    if (reversed && a === "chdown") return "chup";
    return a;
  }
  if (!typing && /^[0-9]$/.test(e.key)) return `digit${Number(e.key) as 0}`;
  return null;
}
