package com.gathin.homefieldtv;

import android.content.Context;

import com.gathin.broadcast.LogoPacks;
import com.gathin.broadcast.LogoSearch;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Change logo's Search the web: the free logo packs (TV Logos, iptv-org's database) and Wikimedia Commons searched by a
 * channel's name or any words (LogoSearch, shared with the phone). Each pack's index is read once a week with the apps'
 * generic user agent into a small file in this app's cache ("logo-packs", a line a logo) and searched from there a line
 * at a time, so no index is held in memory on a TV with 1 GB; Commons is asked for each search. All off the main thread,
 * and only while the picker is open. A source that can't be reached is said so, the others searched all the same. The
 * pictures go through Pics, as every logo does.
 */
final class LogoCatalogue {
    private LogoCatalogue() {}

    /** At most this many logos of each source in the results. */
    static final int PER_PACK = 12;
    /** Robolectric (the tests and previews): nothing is fetched; useForPreview gives the sources instead. */
    private static final boolean TESTS = "robolectric".equals(android.os.Build.FINGERPRINT);

    private static volatile Map<LogoPacks.Pack, List<LogoPacks.Logo>> preview;

    /** The sources searched for these words. Blocking: off the main thread. */
    static LogoSearch.Result search(Context c, String words) {
        Map<LogoPacks.Pack, List<LogoPacks.Logo>> p = preview;
        LogoSearch.Given given = null;
        if (p != null) {
            // A preview's sources: Commons' list as its answer to any words; one left out has none; none at all: offline.
            given = (pack, w) -> p.isEmpty() ? null : p.containsKey(pack) ? p.get(pack) : new ArrayList<>();
        } else if (TESTS) {
            given = (pack, w) -> null;
        }
        File dir = new File(c.getApplicationContext().getCacheDir(), "logo-packs");
        return LogoSearch.run(dir, words, PER_PACK, given);
    }

    /** The picker closed: Commons' last answers let go of (the packs are on disk, nothing of them in memory). */
    static void release() {
        LogoSearch.forget();
    }

    /** Previews and tests: these sources instead of the web (null: the web again). */
    static void useForPreview(Map<LogoPacks.Pack, List<LogoPacks.Logo>> p) {
        preview = p;
    }

    /** Previews: no source reached at all (as with no internet). */
    static void offlineForPreview() {
        preview = new java.util.EnumMap<>(LogoPacks.Pack.class);
    }

    /** Pure: the source a chosen logo's address is from, for Change logo's line. */
    static String packOf(String url) {
        String u = url == null ? "" : url;
        if (u.startsWith(LogoPacks.Pack.TV_LOGOS.base)) return LogoPacks.Pack.TV_LOGOS.label + " · catalogue";
        if (u.startsWith("https://upload.wikimedia.org/") || u.startsWith("https://thumb.wikimedia.org/")) return "Wikimedia Commons · web";
        return "From the catalogue";
    }

    /** Pure: the sources with logos found, in order, and their logos. */
    static List<LogoPacks.Pack> sources(LogoSearch.Result r, List<List<LogoPacks.Logo>> logos) {
        List<LogoPacks.Pack> out = new ArrayList<>();
        for (Map.Entry<LogoPacks.Pack, List<LogoPacks.Logo>> e : r.found.entrySet()) {
            if (e.getValue().isEmpty()) continue;
            out.add(e.getKey());
            logos.add(e.getValue());
        }
        return out;
    }
}
