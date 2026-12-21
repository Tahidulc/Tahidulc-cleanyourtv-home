/**
 * The parental PIN, as the TV app's PinScreen asks for it: four digits from the number keys (or the pad, with a
 * mouse), checked by the server (a salted hash there; five wrong tries wait half a minute). Right, everything locked
 * opens for a while (the server says until when); Lock now in Settings closes it again.
 */

import { h } from "../ui/dom";
import { liveApi, liveData, refreshChannels } from "./api";
import { openLayer, toast } from "./layer";

/** Asks for four digits; check throws with the server's words when they are wrong. True once check passed. */
export function askPin(title: string, words: string, check: (pin: string) => Promise<void>): Promise<boolean> {
  return new Promise((resolve) => {
    let typed = "";
    let busy = false;
    let done = false;
    const dots = h("div.pin-dots", { "aria-label": "PIN" });
    const message = h("p.pin-message", { role: "status" });
    const draw = () => dots.replaceChildren(...[0, 1, 2, 3].map((i) => h("span.pin-dot" + (i < typed.length ? ".on" : ""))));
    const finish = (ok: boolean) => {
      if (done) return;
      done = true;
      layer.close();
      resolve(ok);
    };
    const add = async (d: string) => {
      if (busy || typed.length >= 4) return;
      typed += d;
      message.textContent = "";
      draw();
      if (typed.length < 4) return;
      busy = true;
      try {
        await check(typed);
        finish(true);
      } catch (e) {
        message.textContent = (e as Error).message;
        box.classList.remove("shake");
        void box.offsetWidth;
        box.classList.add("shake");
        typed = "";
        draw();
      } finally {
        busy = false;
      }
    };
    const rub = () => {
      typed = typed.slice(0, -1);
      draw();
    };
    const pad = h(
      "div.pin-pad",
      null,
      ["1", "2", "3", "4", "5", "6", "7", "8", "9", "⌫", "0", "✕"].map((k) =>
        h(
          "button.pin-key",
          {
            "data-nav": "",
            "data-autofocus": k === "5" ? "" : undefined,
            "aria-label": k === "⌫" ? "Delete" : k === "✕" ? "Cancel" : k,
            onclick: () => (k === "⌫" ? rub() : k === "✕" ? finish(false) : add(k)),
          },
          k,
        ),
      ),
    );
    const box = h("div.menu.pin", null, h("div.menu-head", null, h("h2", null, title), words ? h("p", null, words) : null), dots, message, pad);
    draw();
    const layer = openLayer(box, {
      onClose: () => finish(false),
      onKey: (k) => {
        if (k.startsWith("digit")) {
          add(k.slice(5));
          return true;
        }
        // Back takes a digit off; with none typed it closes the pad.
        if (k === "back" && typed) {
          rub();
          return true;
        }
        return false;
      },
    });
  });
}

/**
 * Everything locked opened with the PIN (true), or already open, or no PIN set. The channel lists are read again,
 * since locked channels come back into them. refused: the server has just asked for the PIN, so it is asked whatever
 * this page thought (locked again meanwhile: Lock now elsewhere, or its time ran out).
 */
export async function unlock(title = "Enter the PIN", words = "The parents' PIN opens what is locked for a while.", refused = false): Promise<boolean> {
  await liveData.ensure().catch(() => undefined);
  if (refused) liveData.set({ parental: { ...liveData.parental, openUntil: 0 } });
  if (liveData.open) return true;
  const ok = await askPin(title, words, async (pin) => {
    liveData.set({ parental: await liveApi.enterPin(pin) });
  });
  if (ok) await refreshChannels().catch(() => undefined);
  return ok;
}

/** A new PIN chosen and confirmed (the old one entered first when there is one). True once kept. */
export async function choosePin(): Promise<boolean> {
  if (liveData.parental.hasPin && !(await unlock("Enter the PIN you have now"))) return false;
  let first = "";
  const chose = await askPin("Choose a PIN", "Four digits the children don't know.", async (pin) => {
    first = pin;
  });
  if (!chose) return false;
  const confirmed = await askPin("Enter it again", "To be sure of it.", async (pin) => {
    if (pin !== first) throw new Error("That isn't the same PIN. Try again.");
    liveData.set({ parental: await liveApi.changeParental({ newPin: pin }) });
  });
  if (confirmed) toast("The PIN is set");
  return confirmed;
}

/** Runs a change the server only takes with the PIN entered: asks for it when the server says so, then tries again. */
export async function withPin<T>(change: () => Promise<T>): Promise<T | null> {
  try {
    return await change();
  } catch (e) {
    if (!/Enter the PIN/i.test((e as Error).message)) throw e;
    if (!(await unlock(undefined, undefined, true))) return null;
    return await change();
  }
}
