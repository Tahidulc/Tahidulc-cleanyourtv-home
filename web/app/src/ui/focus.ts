/**
 * Spatial navigation, as a remote moves: elements marked data-nav can take focus, and an arrow moves it to the nearest
 * one in that direction on screen. A layer (an element with data-nav-scope, like a dialog) keeps focus inside it while
 * it is open. A screen that needs its own movement (the guide grid) handles the key itself before this runs.
 */

export type Dir = "up" | "down" | "left" | "right";

function visible(el: HTMLElement): boolean {
  if (el.closest("[hidden],[inert]")) return false;
  const r = el.getBoundingClientRect();
  return r.width > 0 && r.height > 0;
}

/** The layer focus stays in: the last open [data-nav-scope], else the document. */
export function scope(): ParentNode {
  const scopes = document.querySelectorAll<HTMLElement>("[data-nav-scope]");
  for (let i = scopes.length - 1; i >= 0; i--) if (visible(scopes[i])) return scopes[i];
  return document;
}

export function focusables(root: ParentNode = scope()): HTMLElement[] {
  return [...root.querySelectorAll<HTMLElement>("[data-nav]")].filter(visible);
}

export function focus(el: HTMLElement | null | undefined): boolean {
  if (!el) return false;
  if (!el.hasAttribute("tabindex") && !/^(INPUT|BUTTON|SELECT|TEXTAREA|A)$/.test(el.tagName)) el.tabIndex = -1;
  el.focus({ preventScroll: true });
  el.scrollIntoView({ block: "nearest", inline: "nearest" });
  return document.activeElement === el;
}

/** The nearest focusable from `from` in direction dir (null when there is none that way). */
export function nearest(from: HTMLElement, dir: Dir, candidates = focusables()): HTMLElement | null {
  const a = from.getBoundingClientRect();
  const ax = a.left + a.width / 2;
  const ay = a.top + a.height / 2;
  let best: HTMLElement | null = null;
  let bestScore = Infinity;
  for (const el of candidates) {
    if (el === from || el.contains(from)) continue;
    const b = el.getBoundingClientRect();
    const bx = b.left + b.width / 2;
    const by = b.top + b.height / 2;
    let main: number;
    let cross: number;
    switch (dir) {
      case "up":
        main = a.top - b.bottom;
        cross = Math.max(0, Math.max(a.left, b.left) - Math.min(a.right, b.right)) || Math.abs(ax - bx) * 0.1;
        if (by >= ay - 1) continue;
        break;
      case "down":
        main = b.top - a.bottom;
        cross = Math.max(0, Math.max(a.left, b.left) - Math.min(a.right, b.right)) || Math.abs(ax - bx) * 0.1;
        if (by <= ay + 1) continue;
        break;
      case "left":
        main = a.left - b.right;
        cross = Math.max(0, Math.max(a.top, b.top) - Math.min(a.bottom, b.bottom)) || Math.abs(ay - by) * 0.1;
        if (bx >= ax - 1) continue;
        break;
      case "right":
        main = b.left - a.right;
        cross = Math.max(0, Math.max(a.top, b.top) - Math.min(a.bottom, b.bottom)) || Math.abs(ay - by) * 0.1;
        if (bx <= ax + 1) continue;
        break;
    }
    const score = Math.max(main, -20) + cross * 3;
    if (score < bestScore) {
      bestScore = score;
      best = el;
    }
  }
  return best;
}

/** Moves focus one step; true when it moved. */
export function move(dir: Dir): boolean {
  const all = focusables();
  const cur = document.activeElement as HTMLElement | null;
  if (!cur || !all.includes(cur)) return focus(all[0]);
  return focus(nearest(cur, dir, all));
}

/** Focus the element marked data-autofocus in root, else root's first focusable. */
export function focusFirst(root: ParentNode): boolean {
  const auto = root.querySelector<HTMLElement>("[data-autofocus]");
  if (auto && visible(auto)) return focus(auto);
  return focus(focusables(root)[0]);
}
