package com.gathin.broadcast;

import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.StringReader;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Search the web for a channel's logo, the same in Homefield TV and the phone: the channel's name made plain (its
 * playlist's country tag, HD, UHD, FHD, 4K and +1 left off), or the family's own words, looked for in the logo packs'
 * indexes on disk (LogoPacks: TV Logos, iptv-org's database with its channels' other names) and on Wikimedia Commons
 * (its API's file search for the words and "logo", each answer's PNG thumbnail at a tile's width). Each source's logos
 * best first (the name's whole match before a part, then a see-through PNG wide enough over a small or JPEG one), each
 * address once. No keys, no search engine's pages, the apps' generic user agents (never anything of the family's).
 * Blocking: never on the main thread. A chosen logo is kept by its address, as a hand-picked one from the catalogue.
 */
public final class LogoSearch {
    private LogoSearch() {
    }

    /** Commons' answers: its search API, PNG thumbnails this wide. */
    static final String COMMONS_API = "https://commons.wikimedia.org/w/api.php";
    static final int THUMB_WIDTH = 400, COMMONS_MAX = 20;
    /** As the overlays' other Wikimedia reader (Grounds) asks: a plain name for the app, nothing of the family's. */
    static final String COMMONS_UA = "TVHomeLauncher/1.0 (TV launcher; channel logos)";
    /** What stands in the way when nothing at all could be reached. */
    public static final String OFFLINE = "Couldn't reach the internet";

    /** What a search found: each source's logos, best first (sources in order), and what stood in the way ("": nothing). */
    public static final class Result {
        public final Map<LogoPacks.Pack, List<LogoPacks.Logo>> found;
        public final String problem;
        /** Whether no source could be reached at all. */
        public final boolean offline;

        public Result(Map<LogoPacks.Pack, List<LogoPacks.Logo>> found, String problem, boolean offline) {
            this.found = found;
            this.problem = problem == null ? "" : problem;
            this.offline = offline;
        }

        /** How many logos were found in all. */
        public int count() {
            int n = 0;
            for (List<LogoPacks.Logo> l : found.values()) n += l.size();
            return n;
        }

        /** Whether nothing was found. */
        public boolean empty() {
            return count() == 0;
        }
    }

    // ---- the words ----------------------------------------------------------------------------------------------------

    /**
     * Pure: a channel's name as it is searched for: its playlist's tags left off (a country first, "UK:" or "[UK]"),
     * HD, UHD, FHD, SD, 4K and the like, a +1 (an hour later) at its end, and punctuation but &amp;, ! and '.
     * "UK: Kestrel Sports 1 FHD +1" to "Kestrel Sports 1".
     */
    public static String clean(String name) {
        String s = LogoDesigner.plain(name == null ? "" : name);
        s = s.replaceAll("(?i)\\b(uhd|fhd|hd|sd|4k|8k|hdr|1080p?|720p?)\\b", " ");
        s = s.replaceAll("\\s*\\+\\s*\\d{1,2}\\s*$", " ");
        s = s.replaceAll("[^\\p{L}\\p{N}&!' ]+", " ").trim().replaceAll("\\s+", " ");
        return s.isEmpty() ? LogoDesigner.plain(name == null ? "" : name) : s;
    }

    // ---- Wikimedia Commons ----------------------------------------------------------------------------------------------

    /** Pure: Commons' API asked for files named for these words and "logo", with each one's thumbnail's address and size. */
    static String commonsUrl(String words) {
        String q = (words == null ? "" : words.trim()) + " logo";
        try {
            return COMMONS_API + "?action=query&format=json&formatversion=2&generator=search&gsrnamespace=6"
                    + "&gsrlimit=" + COMMONS_MAX + "&gsrsearch=" + URLEncoder.encode(q, "UTF-8")
                    + "&prop=imageinfo&iiprop=url%7Cmime%7Csize&iiurlwidth=" + THUMB_WIDTH;
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Pure: Commons' answer read: each file's PNG (or JPEG) thumbnail, in the search's order, named by its title
     * ("File:Kestrel One logo.svg" to "Kestrel One logo"). Pictures only: no PDF, video, sound or GIF; an address that is
     * not https left out, and the tracking words after its "?" taken off.
     */
    static List<LogoPacks.Logo> parseCommons(Reader json) {
        List<Object[]> pages = new ArrayList<>();
        List<Map<String, String>> info = new ArrayList<>(1);
        LogoPacks.FlatJson.objects(json, o -> {
            if (o.containsKey("thumburl") || o.containsKey("mime")) {
                // Its imageinfo, read before the page that holds it.
                info.clear();
                info.add(o);
                return;
            }
            String title = o.get("title");
            if (title == null || !title.startsWith("File:")) return;
            Map<String, String> i = info.isEmpty() ? null : info.get(0);
            info.clear();
            if (i == null) return;
            String mime = i.get("mime") == null ? "" : i.get("mime").toLowerCase(Locale.ROOT);
            if (!(mime.equals("image/png") || mime.equals("image/svg+xml") || mime.equals("image/jpeg") || mime.equals("image/webp"))) return;
            String url = i.get("thumburl");
            if (url == null || url.isEmpty()) url = mime.equals("image/svg+xml") ? null : i.get("url");
            if (url == null || !url.startsWith("https://")) return;
            int q = url.indexOf('?');
            if (q > 0) url = url.substring(0, q);
            String name = title.substring("File:".length());
            int dot = name.lastIndexOf('.');
            if (dot > 0) name = name.substring(0, dot);
            name = name.replace('_', ' ').trim();
            int w = LogoPacks.number(i.get("thumbwidth")), h = LogoPacks.number(i.get("thumbheight"));
            if (w <= 0) {
                w = LogoPacks.number(i.get("width"));
                h = LogoPacks.number(i.get("height"));
            }
            int at = LogoPacks.number(o.get("index"));
            pages.add(new Object[]{at, new LogoPacks.Logo(LogoPacks.Pack.COMMONS, name, "", url, null, w, h)});
        });
        Collections.sort(pages, (a, b) -> Integer.compare((Integer) a[0], (Integer) b[0]));
        List<LogoPacks.Logo> out = new ArrayList<>(pages.size());
        for (Object[] p : pages) out.add((LogoPacks.Logo) p[1]);
        return out;
    }

    static List<LogoPacks.Logo> parseCommons(String json) {
        return parseCommons(new StringReader(json == null ? "" : json));
    }

    /** The last few Commons searches' answers (small: a few dozen logos), so going back to a search asks nothing. */
    private static final Map<String, List<LogoPacks.Logo>> COMMONS_SEEN = new LinkedHashMap<String, List<LogoPacks.Logo>>(16, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, List<LogoPacks.Logo>> e) {
            return size() > 8;
        }
    };

    /** Commons searched for these words (blocking; the last few answers remembered). */
    static List<LogoPacks.Logo> commons(String words) throws IOException {
        String k = words.trim().toLowerCase(Locale.ROOT);
        synchronized (COMMONS_SEEN) {
            List<LogoPacks.Logo> l = COMMONS_SEEN.get(k);
            if (l != null) return l;
        }
        List<LogoPacks.Logo> got = Net.stream(commonsUrl(words), COMMONS_UA, 10_000, 15_000, 2 << 20,
                in -> parseCommons(new InputStreamReader(in, StandardCharsets.UTF_8)));
        synchronized (COMMONS_SEEN) {
            COMMONS_SEEN.put(k, got);
        }
        return got;
    }

    /** The picker closed: Commons' answers let go of. */
    public static void forget() {
        synchronized (COMMONS_SEEN) {
            COMMONS_SEEN.clear();
        }
    }

    // ---- the search -----------------------------------------------------------------------------------------------------

    /** What a search reads, for tests and previews in place of the web: a source's logos (Commons' as its answer). */
    public interface Given {
        /** The source's logos, or null when it can't be reached. */
        List<LogoPacks.Logo> logos(LogoPacks.Pack pack, String words);
    }

    /**
     * Every source searched for these words (blocking: off the main thread): the packs' indexes made ready in dir and
     * searched a line at a time, Commons asked; at most perPack logos of each, best first, each address once. given:
     * null for the web, else what tests and previews give in its place.
     */
    public static Result run(File dir, String words, int perPack, Given given) {
        Map<LogoPacks.Pack, List<LogoPacks.Logo>> found = new LinkedHashMap<>();
        List<String> want = LogoPacks.words(words);
        Set<String> seen = new HashSet<>();
        List<String> missed = new ArrayList<>();
        int reached = 0;
        for (LogoPacks.Pack p : LogoPacks.Pack.values()) {
            List<LogoPacks.Logo> got;
            try {
                if (given != null) {
                    List<LogoPacks.Logo> all = given.logos(p, words);
                    if (all == null) throw new IOException("not reached");
                    got = LogoPacks.rank(all, want, perPack, seen);
                } else if (want.isEmpty()) {
                    got = new ArrayList<>();
                } else if (p.indexed()) {
                    got = LogoPacks.searchFile(LogoPacks.ready(dir, p), p, want, perPack, seen);
                } else {
                    got = LogoPacks.rank(commons(words), want, perPack, seen);
                }
                reached++;
            } catch (IOException e) {
                missed.add(p.label);
                got = new ArrayList<>();
            } catch (OutOfMemoryError e) {
                missed.add(p.label);
                got = new ArrayList<>();
            }
            found.put(p, got);
        }
        boolean offline = reached == 0;
        String problem = offline ? OFFLINE : missed.isEmpty() ? "" : "Couldn't reach " + String.join(" or ", missed) + " just now";
        return new Result(found, problem, offline);
    }

    /** Pure: what a search's results say in a line ("" with some found and nothing in the way). */
    public static String says(Result r, String words) {
        if (r == null) return "Looking on the web…";
        if (r.empty()) return r.offline ? OFFLINE + ". Check the connection and try again." : "No logos found for \"" + words + "\"."
                + (r.problem.isEmpty() ? "" : " " + r.problem + ".");
        return r.problem;
    }
}
