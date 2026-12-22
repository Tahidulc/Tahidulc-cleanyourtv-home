/**
 * Takes logins out of anything that might be shown or logged: an Xtream username and password wherever they appear
 * (query string or /live/user/pass/ path), and any URL's query string and user info. Every error the UI sees goes
 * through here.
 */

const secrets = new Set<string>();

/** The current login's words, to be taken out of every message (set when a source is loaded). */
export function setSecrets(words: Array<string | undefined>): void {
  secrets.clear();
  for (const w of words) if (w && w.length >= 3) secrets.add(w);
}

/** Other words to take out, kept by name (Movies' API keys: "vod"), so setting the login never drops them. */
const groups = new Map<string, string[]>();

export function setSecretGroup(name: string, words: Array<string | undefined>): void {
  groups.set(name, words.filter((w): w is string => !!w && w.length >= 3));
}

export function redact(message: string): string {
  let m = String(message ?? "");
  for (const s of [...secrets, ...[...groups.values()].flat()]) {
    m = m.split(s).join("***");
    const e = encodeURIComponent(s);
    if (e !== s) m = m.split(e).join("***");
  }
  // URLs: keep scheme, host and path only.
  m = m.replace(/(https?:\/\/)([^\s/@]*@)?([^\s/?#]+)([^\s?#]*)(\?[^\s#]*)?/gi, (_all, scheme, _user, host, path, query) => {
    return scheme + host + path + (query ? "?…" : "");
  });
  return m;
}

/** Host of a URL, without login or port details beyond the host itself ("" when not a URL). */
export function hostOf(url: string): string {
  try {
    return new URL(url.includes("://") ? url : "http://" + url).hostname;
  } catch {
    return "";
  }
}
