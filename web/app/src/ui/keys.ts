/**
 * The remote, from a keyboard: the arrow keys are the D-pad, Enter is OK, Escape (or Backspace outside a text field)
 * is Back, PageUp/PageDown (or + and -) are CH+ and CH−, I is Info, L the last channel, F favourite, digits tune a
 * channel number, M (or the context-menu key) Menu, B the scoreboard, P picture-in-picture, U mute, G the guide, and / opens Search. Screens get these names, never key codes.
 */

export type RemoteKey =
  | "up" | "down" | "left" | "right" | "ok" | "back"
  | "chup" | "chdown" | "info" | "last" | "fav" | "menu" | "board" | "search" | "guide" | "pip" | "mute"
  | `digit${0 | 1 | 2 | 3 | 4 | 5 | 6 | 7 | 8 | 9}`;

export function isTextField(el: Element | null): boolean {
  if (!el) return false;
  const tag = el.tagName;
  if (tag === "TEXTAREA") return true;
  if (tag !== "INPUT") return (el as HTMLElement).isContentEditable;
  const type = (el as HTMLInputElement).type;
  return !["checkbox", "radio", "button", "submit", "range"].includes(type);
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
    case "Backspace": return typing ? null : "back";
    case "PageUp": case "ChannelUp": return "chup";
    case "PageDown": case "ChannelDown": return "chdown";
    case "ContextMenu": return "menu";
  }
  if (typing) return null;
  switch (e.key) {
    case "+": case "=": return "chup";
    case "-": case "_": return "chdown";
    case "i": case "I": return "info";
    case "l": case "L": return "last";
    case "f": case "F": return "fav";
    case "m": case "M": return "menu";
    case "b": case "B": return "board";
    case "g": case "G": return "guide";
    case "p": case "P": return "pip";
    case "u": case "U": return "mute";
    case "/": return "search";
    case " ": return "ok";
  }
  if (/^[0-9]$/.test(e.key)) return `digit${Number(e.key) as 0}`;
  return null;
}
