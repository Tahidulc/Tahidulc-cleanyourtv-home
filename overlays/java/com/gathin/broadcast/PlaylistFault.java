package com.gathin.broadcast;

import java.io.IOException;

/**
 * What went wrong reading from a provider, with its kind kept beside its words, so a playlist's state can be told from
 * it (PlaylistStatus) without reading the words: no answer, an error from the server (its HTTP status), an answer that
 * isn't a playlist, or what an Xtream Codes account said of itself (its auth flag, its status, when it runs out). Thrown
 * where the apps threw a plain IOException with the same words, so everything that caught those still does. Never holds
 * an address or a login.
 */
public final class PlaylistFault extends IOException {
    /** Why (PlaylistStatus.NO_ANSWER and the rest). */
    public final int why;
    /** The HTTP status the server gave, or 0. */
    public final int http;
    /** An Xtream account's auth flag: 1 accepted, 0 refused, -1 not said. */
    public final int auth;
    /** The account's status as its provider words it ("Expired", "Banned", "Disabled"), or "". */
    public final String status;
    /** When the account runs out (ms; 0 not known, -1 never). */
    public final long expires;

    public PlaylistFault(String words, int why) {
        this(words, why, 0, -1, "", 0);
    }

    private PlaylistFault(String words, int why, int http, int auth, String status, long expires) {
        super(words);
        this.why = why;
        this.http = http;
        this.auth = auth;
        this.status = status == null ? "" : status;
        this.expires = expires;
    }

    /** The server answered with an error (401 and 403 are a login refused). */
    public static PlaylistFault http(String words, int code) {
        return new PlaylistFault(words, PlaylistStatus.SERVER_ERROR, code, -1, "", 0);
    }

    /** An Xtream account that answered, and said it can't be used: refused (auth 0), or run out, banned or disabled. */
    public static PlaylistFault account(String words, int auth, String status, long expires) {
        return new PlaylistFault(words, PlaylistStatus.NONE, 0, auth, status, expires);
    }
}
