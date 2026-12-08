package com.gathin.broadcast;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Reader;
import java.io.StringReader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The logo catalogue: free, openly shared channel logo packs and Wikimedia Commons, searched by a channel's name (the
 * apps' "Search the web" for a logo). Each pack's index is read once a week with the apps' generic user agent (never on
 * the main thread), streamed as it comes (never held whole: iptv-org's files are megabytes) into a small file in the
 * app's cache (a line a logo: its name, its country, its address, its other names, its size), and searched from that
 * file a line at a time, so no index stays in memory; the pictures themselves go through each app's own picture cache.
 * The sources:
 *
 * <ul>
 *   <li>TV Logos (github.com/tv-logo/tv-logos), the logos the apps already use: "free high quality TV logos for dark
 *   backgrounds", by Tapio Sinnertwin; its file list from GitHub's tree of the repository.</li>
 *   <li>iptv-org's database (github.com/iptv-org/database, The Unlicense): each channel's logos as the project lists
 *   them (iptv-org.github.io/api/logos.json, SVGs left out: the apps draw pictures, not vectors), under the channel's
 *   name and other names from its channels.json.</li>
 *   <li>Wikimedia Commons: its files searched live for the words and "logo" (LogoSearch), each as a PNG thumbnail.</li>
 * </ul>
 *
 * The logos remain their channels' own marks; LICENCES says so for the licences page.
 */
public final class LogoPacks {
    private LogoPacks() {
    }

    public enum Pack {
        TV_LOGOS("TV Logos", "tv-logo/tv-logos on GitHub",
                "https://api.github.com/repos/tv-logo/tv-logos/git/trees/main?recursive=1",
                "https://raw.githubusercontent.com/tv-logo/tv-logos/main/", "logo-pack-tv_logos.txt"),
        IPTV_ORG("iptv-org", "the iptv-org database (The Unlicense)", "https://iptv-org.github.io/api/logos.json", "",
                "logo-pack-iptv_org-2.txt"),
        /** Searched live for each search (LogoSearch), no index. */
        COMMONS("Wikimedia Commons", "Wikimedia Commons (each file under its own licence)", "", "", "");

        public final String label, credit, index, base;
        /** Its index's file in the cache ("" for none). */
        final String file;

        Pack(String label, String credit, String index, String base, String file) {
            this.label = label;
            this.credit = credit;
            this.index = index;
            this.base = base;
            this.file = file;
        }

        /** Whether it has an index read once a week (else it is searched live). */
        public boolean indexed() {
            return !index.isEmpty();
        }
    }

    /** iptv-org's channels: their names and other names, for its logos. */
    static final String IPTV_CHANNELS = "https://iptv-org.github.io/api/channels.json";

    /** One logo in a pack: its channel's name as the pack has it, its country ("" not known) and its picture's address. */
    public static final class Logo {
        public final Pack pack;
        public final String name, country, url;
        /** The channel's other names (none known: empty), and the picture's size (0: not known). */
        public final String[] alts;
        public final int width, height;
        /** Its names' words as the search reads them, worked out once. */
        final String[] words;
        final String joined;
        final String[][] altWords;

        public Logo(Pack pack, String name, String country, String url) {
            this(pack, name, country, url, null, 0, 0);
        }

        public Logo(Pack pack, String name, String country, String url, String[] alts, int width, int height) {
            this.pack = pack;
            this.name = name;
            this.country = country == null ? "" : country;
            this.url = url;
            this.alts = alts == null ? new String[0] : alts;
            this.width = Math.max(0, width);
            this.height = Math.max(0, height);
            this.words = fast(name);
            this.joined = String.join("", words);
            this.altWords = new String[this.alts.length][];
            for (int i = 0; i < this.alts.length; i++) altWords[i] = fast(this.alts[i]);
        }
    }

    /** For the licences page: each pack, what it is and its terms, and that the logos are their channels' own. */
    public static final String LICENCES = "Channel logo catalogue (Search the web)\n\n"
            + "TV Logos (github.com/tv-logo/tv-logos) by Tapio Sinnertwin: free high quality TV logos for dark backgrounds, "
            + "shared freely by its author for use like this.\n\n"
            + "iptv-org database (github.com/iptv-org/database and iptv-org.github.io/api): released under The Unlicense "
            + "(public domain). The logos it lists are hosted by their channels and others.\n\n"
            + "Wikimedia Commons (commons.wikimedia.org): searched for the words typed; each file is under its own licence, "
            + "shown on its page there.\n\n"
            + "Every channel logo remains the trademark of its channel. The apps show them only to mark the family's own "
            + "channels, at home, and never change or sell them.\n\n"
            + "Logos made in the app (Make my own, and Ask AI with Claude by Anthropic, with the family's own key) are drawn "
            + "by the app from a design: the bundled typefaces are under the SIL Open Font Licence 1.1.";

    /** At most this much of an index is read. */
    static final int INDEX_MAX = 24 << 20;
    /** An index is read again after a week. */
    public static final long FRESH_MS = 7L * 24 * 3600_000L;

    // ---- reading the packs' indexes ---------------------------------------------------------------------------------

    /** Pure: TV Logos' entries from GitHub's tree of the repository (its PNGs under countries/). */
    static List<Logo> parseTvLogos(String tree) {
        return parseTvLogos(new StringReader(tree == null ? "" : tree));
    }

    static List<Logo> parseTvLogos(Reader tree) {
        List<Logo> out = new ArrayList<>();
        FlatJson.objects(tree, o -> {
            String path = o.get("path");
            if (path == null || !"blob".equals(o.get("type"))) return;
            String low = path.toLowerCase(Locale.ROOT);
            if (!low.startsWith("countries/") || !low.endsWith(".png") || low.contains("mosaic")) return;
            String[] parts = path.split("/");
            if (parts.length < 3) return;
            String country = parts[1];
            String file = parts[parts.length - 1];
            out.add(new Logo(Pack.TV_LOGOS, tvLogosName(file), country, Pack.TV_LOGOS.base + encodePath(path)));
        });
        return out;
    }

    /** "sky-sports-main-event-uk.png" to "Sky Sports Main Event" (its country code at the end left off). */
    static String tvLogosName(String file) {
        String b = file.replaceAll("(?i)\\.png$", "");
        String[] w = b.split("[-_]+");
        int n = w.length;
        if (n > 1 && w[n - 1].length() <= 3 && w[n - 1].matches("[A-Za-z]+")) n--;
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < n; i++) {
            if (w[i].isEmpty()) continue;
            if (s.length() > 0) s.append(' ');
            s.append(Character.toUpperCase(w[i].charAt(0))).append(w[i].substring(1));
        }
        return s.toString();
    }

    private static String encodePath(String path) {
        StringBuilder b = new StringBuilder();
        for (char ch : path.toCharArray()) {
            if (ch == ' ') b.append("%20");
            else if (ch == '+') b.append("%2B");
            else if (ch == '&') b.append("%26");
            else b.append(ch);
        }
        return b.toString();
    }

    /** Pure: iptv-org's entries from its logos.json (an SVG or an address that is not https left out), named by the id. */
    static List<Logo> parseIptvOrg(String json) {
        return parseIptvOrg(new StringReader(json == null ? "" : json), Collections.emptyMap());
    }

    /**
     * Pure: iptv-org's entries from its logos.json as it comes, each under its channel's name and other names from
     * channels.json (names: id to {name, other names...}), else its id made into words.
     */
    static List<Logo> parseIptvOrg(Reader json, Map<String, String[]> names) {
        List<Logo> out = new ArrayList<>();
        FlatJson.objects(json, o -> {
            String ch = o.get("channel"), url = o.get("url"), format = o.get("format");
            if (ch == null || url == null || !url.startsWith("https://")) return;
            if ("SVG".equalsIgnoreCase(format) || url.toLowerCase(Locale.ROOT).endsWith(".svg")) return;
            int dot = ch.lastIndexOf('.');
            String id = dot > 0 ? ch.substring(0, dot) : ch, country = dot > 0 ? ch.substring(dot + 1) : "";
            String[] n = names.get(ch);
            String name = n != null && n.length > 0 && !n[0].isEmpty() ? n[0] : iptvName(id);
            String[] alts = n == null || n.length < 2 ? null : java.util.Arrays.copyOfRange(n, 1, n.length);
            out.add(new Logo(Pack.IPTV_ORG, name, country, url, alts, number(o.get("width")), number(o.get("height"))));
        });
        return out;
    }

    /** Pure: iptv-org's channels.json as it comes: each channel's id to {its name, its other names...}. */
    static Map<String, String[]> parseIptvChannels(Reader json) {
        Map<String, String[]> out = new HashMap<>();
        FlatJson.objects(json, o -> {
            String id = o.get("id"), name = o.get("name");
            if (id == null || name == null) return;
            String alts = o.get("alt_names");
            List<String> all = new ArrayList<>(3);
            all.add(name);
            if (alts != null && !alts.isEmpty()) {
                for (String a : alts.split(FlatJson.SEP)) if (!a.trim().isEmpty() && !a.trim().equals(name)) all.add(a.trim());
            }
            out.put(id, all.toArray(new String[0]));
        });
        return out;
    }

    static int number(String s) {
        if (s == null || s.isEmpty()) return 0;
        try {
            return (int) Math.round(Double.parseDouble(s));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** "SkySportsPremierLeague" to "Sky Sports Premier League"; "BBCOne" to "BBC One"; "Channel4" to "Channel 4". */
    static String iptvName(String id) {
        String s = id.replaceAll("([a-z])([A-Z])", "$1 $2").replaceAll("([A-Z]+)([A-Z][a-z])", "$1 $2")
                .replaceAll("([A-Za-z])([0-9])", "$1 $2").replaceAll("([0-9])([A-Za-z])", "$1 $2");
        return s.trim().replaceAll("\\s+", " ");
    }

    /** Pure: the cache's lines (name, country, address, other names by |, width, height; tabs and line ends taken out). */
    static String toLines(List<Logo> logos) {
        StringBuilder b = new StringBuilder(logos.size() * 80);
        for (Logo l : logos) line(b, l);
        return b.toString();
    }

    private static void line(StringBuilder b, Logo l) {
        b.append(clean(l.name)).append('\t').append(clean(l.country)).append('\t').append(clean(l.url));
        if (l.alts.length > 0 || l.width > 0 || l.height > 0) {
            b.append('\t');
            for (int i = 0; i < l.alts.length; i++) {
                if (i > 0) b.append('|');
                b.append(clean(l.alts[i]).replace('|', ' '));
            }
            b.append('\t').append(l.width).append('\t').append(l.height);
        }
        b.append('\n');
    }

    private static String clean(String s) {
        return s == null ? "" : s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ');
    }

    static List<Logo> fromLines(String text, Pack pack) {
        List<Logo> out = new ArrayList<>();
        if (text == null) return out;
        try {
            eachLine(new StringReader(text), pack, null, l -> {
                out.add(l);
                return true;
            });
        } catch (IOException e) {
            // a string reader never fails
        }
        return out;
    }

    /** One logo read from the cache. */
    interface Each {
        /** False to stop. */
        boolean logo(Logo l);
    }

    /**
     * The cache's logos a line at a time; with want, only the lines holding one of its words (or all of them joined) are
     * made into logos at all, so a search over tens of thousands of lines makes few.
     */
    static void eachLine(Reader in, Pack pack, List<String> want, Each each) throws IOException {
        BufferedReader r = in instanceof BufferedReader ? (BufferedReader) in : new BufferedReader(in, 16384);
        String joinedWant = want == null ? "" : String.join("", want);
        for (String line; (line = r.readLine()) != null; ) {
            if (want != null && !mayMatch(line, want, joinedWant)) continue;
            int a = line.indexOf('\t'), b = a < 0 ? -1 : line.indexOf('\t', a + 1);
            if (a <= 0 || b < 0) continue;
            int c = line.indexOf('\t', b + 1);
            String url = c < 0 ? line.substring(b + 1) : line.substring(b + 1, c);
            if (!url.startsWith("https://")) continue;
            String[] alts = null;
            int w = 0, h = 0;
            if (c >= 0) {
                String[] rest = line.substring(c + 1).split("\t", -1);
                if (rest.length > 0 && !rest[0].isEmpty()) alts = rest[0].split("\\|");
                if (rest.length > 2) {
                    w = number(rest[1]);
                    h = number(rest[2]);
                }
            }
            if (!each.logo(new Logo(pack, line.substring(0, a), line.substring(a + 1, b), url, alts, w, h))) return;
        }
    }

    /** Pure: whether a cache line can answer the search at all (one of its words in its names, any case): a quick look. */
    static boolean mayMatch(String line, List<String> want, String joinedWant) {
        int a = line.indexOf('\t'), b = a < 0 ? -1 : line.indexOf('\t', a + 1), c = b < 0 ? -1 : line.indexOf('\t', b + 1);
        // The name and country (before the address) and the other names (after it); never the address.
        String names = (b < 0 ? line : line.substring(0, b)) + (c < 0 ? "" : " " + line.substring(c + 1));
        names = names.toLowerCase(Locale.ROOT);
        for (String w : want) if (names.contains(w)) return true;
        if (joinedWant.isEmpty()) return false;
        StringBuilder squeezed = new StringBuilder(names.length());
        for (int i = 0; i < names.length(); i++) {
            char ch = names.charAt(i);
            if ((ch >= 'a' && ch <= 'z') || (ch >= '0' && ch <= '9')) squeezed.append(ch);
        }
        return squeezed.indexOf(joinedWant) >= 0;
    }

    /** The cache file of an indexed pack. */
    static File file(File dir, Pack pack) {
        return new File(dir, pack.file);
    }

    /**
     * A pack's index made ready on disk (blocking: never the main thread): the cache in dir while it is under a week
     * old, else read again (with the generic user agent, streamed) and kept; the old cache when the pack can't be
     * reached. The file, or an IOException when there is none.
     */
    public static File ready(File dir, Pack pack) throws IOException {
        if (!pack.indexed()) throw new IOException("no index for " + pack.label);
        File f = file(dir, pack);
        if (f.exists() && System.currentTimeMillis() - f.lastModified() < FRESH_MS) return f;
        try {
            List<Logo> logos;
            if (pack == Pack.TV_LOGOS) {
                logos = Net.stream(pack.index, Net.UA, 15_000, 60_000, INDEX_MAX, in -> parseTvLogos(reader(in)));
            } else {
                Map<String, String[]> names;
                try {
                    names = Net.stream(IPTV_CHANNELS, Net.UA, 15_000, 60_000, INDEX_MAX, in -> parseIptvChannels(reader(in)));
                } catch (IOException e) {
                    // Its logos still, named by their ids.
                    names = Collections.emptyMap();
                }
                Map<String, String[]> n = names;
                logos = Net.stream(pack.index, Net.UA, 15_000, 60_000, INDEX_MAX, in -> parseIptvOrg(reader(in), n));
            }
            if (!logos.isEmpty()) write(dir, f, logos);
            else if (!f.exists()) throw new IOException("nothing in " + pack.label);
            return f;
        } catch (IOException e) {
            if (f.exists()) return f;
            throw e;
        }
    }

    private static Reader reader(java.io.InputStream in) {
        return new InputStreamReader(in, StandardCharsets.UTF_8);
    }

    /** The logos kept in the cache file (through a file beside it, so a half-written one is never read). */
    static void write(File dir, File f, List<Logo> logos) throws IOException {
        if (!dir.exists() && !dir.mkdirs()) throw new IOException("no cache folder");
        File tmp = new File(dir, f.getName() + ".tmp");
        try (Writer w = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(tmp), StandardCharsets.UTF_8), 16384)) {
            StringBuilder b = new StringBuilder(256);
            for (Logo l : logos) {
                b.setLength(0);
                line(b, l);
                w.write(b.toString());
            }
        }
        if (!tmp.renameTo(f)) {
            if (f.exists() && !f.delete()) throw new IOException("can't replace " + f.getName());
            if (!tmp.renameTo(f)) throw new IOException("can't keep " + f.getName());
        }
    }

    /** A pack's index as a list (the whole of it in memory: for tests; the apps search the file with searchFile). */
    public static List<Logo> index(File dir, Pack pack) throws IOException {
        File f = ready(dir, pack);
        List<Logo> out = new ArrayList<>();
        try (Reader r = new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8)) {
            eachLine(r, pack, null, l -> {
                out.add(l);
                return true;
            });
        }
        return out;
    }

    /**
     * A pack's cache file searched a line at a time: the best perPack logos for these words, best first, none whose
     * address is in seen (each one found added to it). Blocking: off the main thread.
     */
    static List<Logo> searchFile(File f, Pack pack, List<String> want, int perPack, Set<String> seen) throws IOException {
        List<Logo> hits = new ArrayList<>();
        if (want.isEmpty()) return hits;
        try (Reader r = new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8)) {
            eachLine(r, pack, want, l -> {
                if (score(want, l) > 0) hits.add(l);
                // Enough to rank: a search that matches thousands is too vague to read further.
                return hits.size() < 2000;
            });
        }
        return rank(hits, want, perPack, seen);
    }

    // ---- searching ----------------------------------------------------------------------------------------------------

    /** A name as the search reads it: lower case words, & as "and", + as "plus", the playlists' tags left out. */
    static List<String> words(String s) {
        String t = LogoDesigner.plain(s == null ? "" : s).toLowerCase(Locale.ROOT).replace("&", " and ").replace("+", " plus ");
        t = t.replaceAll("[^a-z0-9 ]+", " ").trim();
        List<String> out = new ArrayList<>();
        for (String w : t.split("\\s+")) {
            if (w.isEmpty() || (w.equals("tv") || w.equals("hd") || w.equals("channel")) && t.contains(" ")) continue;
            out.add(w);
        }
        return out;
    }

    /** A pack's name in words, quickly (no patterns: thousands of them are read): lower case letters and digits. */
    static String[] fast(String name) {
        List<String> out = new ArrayList<>(6);
        StringBuilder b = new StringBuilder();
        String s = name == null ? "" : name;
        for (int i = 0; i <= s.length(); i++) {
            char ch = i < s.length() ? Character.toLowerCase(s.charAt(i)) : ' ';
            if (ch == '&') {
                if (b.length() > 0) out.add(b.toString());
                b.setLength(0);
                out.add("and");
            } else if (ch == '+') {
                if (b.length() > 0) out.add(b.toString());
                b.setLength(0);
                out.add("plus");
            } else if ((ch >= 'a' && ch <= 'z') || (ch >= '0' && ch <= '9')) {
                b.append(ch);
            } else if (b.length() > 0) {
                String w = b.toString();
                b.setLength(0);
                if (!w.equals("tv") && !w.equals("hd") && !w.equals("channel")) out.add(w);
            }
        }
        if (out.isEmpty() && s.toLowerCase(Locale.ROOT).contains("tv")) out.add("tv");
        return out.toArray(new String[0]);
    }

    /** Pure: how well a logo's name answers the search (0: not at all). */
    static int score(List<String> want, String name) {
        return score(want, new Logo(Pack.TV_LOGOS, name, "", "https://x"));
    }

    /** Pure: how well a logo answers the search by its name or its best other name (0: not at all). */
    static int score(List<String> want, Logo l) {
        int best = score(want, l.words, l.joined);
        for (String[] a : l.altWords) best = Math.max(best, score(want, a, String.join("", a)));
        return best;
    }

    static int score(List<String> want, String[] words, String joinedHave) {
        if (want.isEmpty()) return 0;
        List<String> have = java.util.Arrays.asList(words);
        if (have.isEmpty()) return 0;
        String joinedWant = String.join("", want);
        int hit = 0, s = 0;
        for (String w : want) {
            boolean exact = have.contains(w), prefix = false;
            if (!exact) for (String h : have) if (h.startsWith(w) && w.length() >= 2) prefix = true;
            if (exact) { hit++; s += 10; } else if (prefix) { hit++; s += 6; }
        }
        boolean joined = joinedHave.contains(joinedWant);
        if (joined) s += 8;
        int need = want.size() <= 2 ? want.size() : want.size() - 1;
        if (hit < need && !joined) return 0;
        if (joinedHave.equals(joinedWant)) s += 20;
        s -= Math.max(0, have.size() - want.size()) * 2;
        return Math.max(1, s);
    }

    /**
     * Pure: what a logo's picture is worth beside another as good a match: a see-through PNG (or a vector's PNG
     * thumbnail) over a photo's JPEG, wide enough to stay sharp on a tile over a tiny one.
     */
    static int quality(Logo l) {
        String u = l.url.toLowerCase(Locale.ROOT);
        int q = 0;
        if (u.contains(".svg.png") || u.contains(".svg/")) q += 2;
        else if (u.endsWith(".png") || u.contains(".png?")) q += 1;
        if (u.endsWith(".jpg") || u.endsWith(".jpeg") || u.contains(".jpg?") || u.contains(".jpeg?")) q -= 4;
        if (l.width > 0) {
            if (l.width < 100) q -= 6;
            else if (l.width >= 300) q += 2;
        }
        return q;
    }

    /**
     * Pure: logos ranked for the words: the name's match first (the whole name before a part of one), then the picture's
     * worth, then the order they came in; each address once (seen: across the packs), at most perPack.
     */
    static List<Logo> rank(List<Logo> all, List<String> want, int perPack, Set<String> seen) {
        List<int[]> ranked = new ArrayList<>();
        for (int i = 0; i < all.size(); i++) {
            Logo l = all.get(i);
            int sc = score(want, l);
            // Commons' own search found it for these words: kept, after the ones named so.
            if (sc <= 0 && l.pack == Pack.COMMONS && !want.isEmpty()) sc = 1;
            if (sc > 0) ranked.add(new int[]{sc * 4 + quality(l), i});
        }
        Collections.sort(ranked, (a, b) -> a[0] != b[0] ? Integer.compare(b[0], a[0]) : Integer.compare(a[1], b[1]));
        List<Logo> best = new ArrayList<>();
        for (int[] r : ranked) {
            Logo l = all.get(r[1]);
            if (!seen.add(l.url)) continue;
            best.add(l);
            if (best.size() >= perPack) break;
        }
        return best;
    }

    /**
     * Pure: the logos answering a search, best first, grouped by pack (at most perPack each), packs in order, each
     * address once across them.
     */
    public static Map<Pack, List<Logo>> search(Map<Pack, List<Logo>> packs, String query, int perPack) {
        List<String> want = words(query);
        Map<Pack, List<Logo>> out = new LinkedHashMap<>();
        Set<String> seen = new HashSet<>();
        for (Map.Entry<Pack, List<Logo>> e : packs.entrySet()) out.put(e.getKey(), rank(e.getValue(), want, perPack, seen));
        return out;
    }

    // ---- a small streaming reader for the packs' big JSON -------------------------------------------------------------

    /**
     * Pure: every JSON object's plain values (strings, numbers, true, false; null as absent), handed over in turn as
     * the text comes (a character at a time from a Reader: never the whole of it in memory). An array of strings is
     * kept as its strings joined by SEP ("alt_names": ["a", "b"] to "a" SEP "b").
     */
    static final class FlatJson {
        private FlatJson() {
        }

        /** Between an array's strings. */
        static final String SEP = "\u001F";

        interface Each {
            void object(Map<String, String> values);
        }

        static void objects(String s, Each each) {
            if (s == null) return;
            objects(new StringReader(s), each);
        }

        /** A reader's characters with one to look at before taking it. */
        private static final class Chars {
            private final Reader in;
            private final char[] buf = new char[16384];
            private int n, i;
            private boolean end;

            Chars(Reader in) {
                this.in = in;
            }

            int peek() {
                if (i >= n) {
                    if (end) return -1;
                    try {
                        n = in.read(buf, 0, buf.length);
                    } catch (IOException e) {
                        n = -1;
                    }
                    i = 0;
                    if (n <= 0) {
                        n = 0;
                        end = true;
                        return -1;
                    }
                }
                return buf[i];
            }

            int next() {
                int c = peek();
                if (c >= 0) i++;
                return c;
            }
        }

        /** The objects of the JSON a reader gives (a reader that fails is read as ending there). */
        static void objects(Reader r, Each each) {
            if (r == null) return;
            Chars s = new Chars(r);
            List<Map<String, String>> stack = new ArrayList<>();
            List<String> pendingKey = new ArrayList<>();
            List<Boolean> isObject = new ArrayList<>();
            String key = null;
            boolean expectKey = false;
            StringBuilder b = new StringBuilder();
            for (int ch; (ch = s.peek()) >= 0; ) {
                if (ch == '{') {
                    stack.add(new LinkedHashMap<>());
                    isObject.add(true);
                    pendingKey.add(key);
                    key = null;
                    expectKey = true;
                    s.next();
                } else if (ch == '[') {
                    stack.add(null);
                    isObject.add(false);
                    pendingKey.add(key);
                    key = null;
                    expectKey = false;
                    s.next();
                } else if (ch == '}' || ch == ']') {
                    if (!stack.isEmpty()) {
                        Map<String, String> m = stack.remove(stack.size() - 1);
                        isObject.remove(isObject.size() - 1);
                        pendingKey.remove(pendingKey.size() - 1);
                        if (m != null && !m.isEmpty()) each.object(m);
                    }
                    key = null;
                    expectKey = !isObject.isEmpty() && isObject.get(isObject.size() - 1);
                    s.next();
                } else if (ch == '"') {
                    b.setLength(0);
                    s.next();
                    for (int c; (c = s.next()) >= 0; ) {
                        if (c == '"') break;
                        if (c == '\\') {
                            int e = s.next();
                            if (e < 0) break;
                            switch (e) {
                                case 'n': b.append('\n'); break;
                                case 't': b.append('\t'); break;
                                case 'r': b.append('\r'); break;
                                case 'b': b.append('\b'); break;
                                case 'f': b.append('\f'); break;
                                case 'u': {
                                    int v = 0;
                                    boolean ok = true;
                                    for (int k = 0; k < 4; k++) {
                                        int d = Character.digit(s.next(), 16);
                                        if (d < 0) ok = false;
                                        else v = v * 16 + d;
                                    }
                                    b.append(ok ? (char) v : '?');
                                    break;
                                }
                                default: b.append((char) e);
                            }
                        } else {
                            b.append((char) c);
                        }
                    }
                    boolean inObject = !isObject.isEmpty() && isObject.get(isObject.size() - 1);
                    if (inObject && expectKey) {
                        key = b.toString();
                        expectKey = false;
                    } else if (inObject) {
                        if (key != null) stack.get(stack.size() - 1).put(key, b.toString());
                        key = null;
                    } else {
                        inArray(stack, pendingKey, b.toString());
                    }
                } else if (ch == ',') {
                    expectKey = !isObject.isEmpty() && isObject.get(isObject.size() - 1);
                    key = null;
                    s.next();
                } else if (ch == ':' || Character.isWhitespace(ch)) {
                    s.next();
                } else {
                    b.setLength(0);
                    for (int c; (c = s.peek()) >= 0 && ",}] \n\r\t".indexOf(c) < 0; ) b.append((char) s.next());
                    String v = b.toString();
                    boolean inObject = !isObject.isEmpty() && isObject.get(isObject.size() - 1);
                    if (inObject && key != null && !"null".equals(v)) stack.get(stack.size() - 1).put(key, v);
                    key = null;
                }
            }
        }

        /** A string in an array that is an object's value: kept on that object, after the array's strings before it. */
        private static void inArray(List<Map<String, String>> stack, List<String> pendingKey, String v) {
            int top = stack.size() - 1;
            if (top < 1 || stack.get(top) != null) return;
            Map<String, String> owner = stack.get(top - 1);
            String k = pendingKey.get(top);
            if (owner == null || k == null) return;
            String was = owner.get(k);
            owner.put(k, was == null ? v : was + SEP + v);
        }
    }
}
