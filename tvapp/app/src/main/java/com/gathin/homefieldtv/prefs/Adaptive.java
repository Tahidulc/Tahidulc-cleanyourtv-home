package com.gathin.homefieldtv.prefs;

import android.content.Context;

import androidx.media3.common.PlaybackException;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Riding out a bad connection on the channel itself (Settings → Stream problems): the provider's HLS stream for a
 * channel its playlist gives as MPEG-TS (an Xtream /live/…/id.ts address), so the player can ride out a drop on its
 * segments and pick among its versions where it has several; kept only where it plays (a playlist whose HLS failed goes
 * back to MPEG-TS for a few days).
 */
public final class Adaptive {
    private Adaptive() {}

    private static final Pattern LIVE_TS = Pattern.compile("^(https?://[^?#]+/live/[^/?#]+/[^/?#]+/[^/?#]+)\\.ts(\\?.*)?$");
    private static final long FORGET_MS = 3L * 24 * 3600_000L;

    /** Pure: an Xtream live MPEG-TS address's HLS one (….ts → ….m3u8), or null for any other address. */
    public static String hlsFor(String url) {
        if (url == null) return null;
        Matcher m = LIVE_TS.matcher(url);
        if (!m.matches()) return null;
        return m.group(1) + ".m3u8" + (m.group(2) == null ? "" : m.group(2));
    }

    /** Whether a playlist's HLS stream failed lately (its MPEG-TS played instead for a few days). */
    public static boolean hlsFailed(Context c, String playlistId) {
        long at = PlayerPrefs.prefs(c).getLong("hls.failed." + playlistId, 0L);
        return at > 0 && System.currentTimeMillis() - at < FORGET_MS;
    }

    public static void markHlsFailed(Context c, String playlistId) {
        PlayerPrefs.prefs(c).edit().putLong("hls.failed." + playlistId, System.currentTimeMillis()).apply();
    }

    /** A second HLS session refused on a playlist within this long of the first: its HLS is left for a few days. */
    public static final long REFUSED_TWICE_MS = 60 * 60_000L;

    /**
     * Pure: whether a player's error says the provider has refused this HLS session (a status that a load tried again
     * never gets past: 401, 403, 410, 509 "too many connections", 511), not that a segment was a moment early (404) or
     * its server in trouble (500s). Seen on two TVs: an HLS form that had played for a minute answered 509 from then
     * on, a new session started at once, and that one was refused a minute later, over and over; the MPEG-TS stream,
     * one connection held open, has no session to refuse.
     */
    public static boolean sessionRefused(int errorCode, int http) {
        if (errorCode != PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS) return false;
        return http == 401 || http == 403 || http == 410 || http == 509 || http == 511;
    }

    /**
     * Pure: whether a session refused now (at) is the playlist's second within REFUSED_TWICE_MS of its last (lastAt on
     * lastPlaylist; 0: none yet), so its HLS is left for a few days and not only on this channel.
     */
    public static boolean refusedTwice(String playlist, long at, String lastPlaylist, long lastAt) {
        return playlist != null && playlist.equals(lastPlaylist) && lastAt > 0 && at - lastAt >= 0 && at - lastAt <= REFUSED_TWICE_MS;
    }

    /**
     * Pure: whether a player's error says the provider doesn't offer the HLS form at all (refused, not found, not HLS)
     * rather than that the connection dropped, so its playlist goes back to MPEG-TS for a few days.
     */
    public static boolean notOffered(int errorCode) {
        switch (errorCode) {
            case PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS:
            case PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND:
            case PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE:
            case PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED:
            case PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED:
            case PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED:
            case PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED:
                return true;
            default:
                return false;
        }
    }
}
