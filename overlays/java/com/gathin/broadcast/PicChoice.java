package com.gathin.broadcast;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The family's own say in programme pictures, the same in Homefield TV and the phone app, pure but for its file:
 *
 * <pre>
 *   Prefs     which pictures they prefer: an order of the sources (the guide, Sky, Freeview, Virgin Media, the series
 *             picture, the match picture, the title search, the keyword search, the generic picture) PicFinder ranks every version's
 *             pictures by, as it comes (Automatic: the order before; on Sky's family, every Sky channel and TNT Sports,
 *             Sky's episode picture, then Sky's series picture, then the guide's own),
 *             a preset (broadcasters', the guide's, match pictures first) or their own order
 *   Choices   a picture chosen by hand for one programme: for this airing (its channel's identity, every version of
 *             it, its time and its title) or every time the show is on (its title, on any channel); Reset to automatic
 *             takes either away
 * </pre>
 *
 * The sources' names are plain words (no broadcaster's logo or picture anywhere). Both apps keep Prefs in their own
 * preferences (Prefs.of, Prefs.toString) and Choices in a small file of their own (Choices.load, save).
 */
public final class PicChoice {
    private PicChoice() {}

    public static final String GUIDE = "guide", SKY = "sky", FREEVIEW = "freeview", VIRGIN = "virgin", SERIES = "series", MATCH = "match",
            TITLE = "title", KEYWORDS = "keywords", GENERIC = "generic";
    /** Every source, in the order the pictures were always looked for (Automatic's order). */
    public static final List<String> SOURCES = Collections.unmodifiableList(Arrays.asList(GUIDE, SKY, FREEVIEW, VIRGIN, SERIES, MATCH,
            TITLE, KEYWORDS, GENERIC));

    /** The presets, then the family's own order. */
    public static final int AUTO = 0, BROADCASTERS = 1, GUIDE_FIRST = 2, MATCH_FIRST = 3, CUSTOM = 4;
    public static final String[] PRESET_NAMES = {"Automatic", "Prefer broadcaster pictures (Sky, Freeview, Virgin Media)",
            "Prefer the guide's own pictures", "Prefer match pictures for football", "My own order"};
    public static final String[] PRESET_LINES = {"As it comes: the guide's own picture, with Sky's first on Sky's and TNT Sports channels",
            "Sky's, Freeview's and Virgin Media's pictures before the guide's", "The guide's picture wherever it has one",
            "A game's own picture or its crests before anything else", "The order below, as you arranged it"};

    /** Pure: a source's name in plain words, for the pickers and Settings. */
    public static String label(String source) {
        if (source == null) return "";
        switch (source) {
            case GUIDE: return "The guide";
            case SKY: return "Sky";
            case FREEVIEW: return "Freeview";
            case VIRGIN: return "Virgin Media";
            case SERIES: return "The series picture";
            case MATCH: return "The match picture";
            case TITLE: return "The title search";
            case KEYWORDS: return "The keyword search";
            case GENERIC: return "The generic picture";
            default: return source;
        }
    }

    /** Pure: the source of one of PicFinder's own ("epg", "sky-series", "tvmaze"...), as the family names it. */
    public static String sourceOf(String finder) {
        if (finder == null) return GENERIC;
        switch (finder) {
            case PicFinder.EPG: return GUIDE;
            case PicFinder.SKY: return SKY;
            case PicFinder.FREEVIEW: return FREEVIEW;
            case PicFinder.VIRGIN: return VIRGIN;
            case PicFinder.SKY_SERIES: return SERIES;
            case PicFinder.SPORTSDB:
            case PicFinder.CREST: return MATCH;
            case PicFinder.TVMAZE:
            case PicFinder.TMDB: return TITLE;
            case PicFinder.KEYWORDS: return KEYWORDS;
            default: return GENERIC;
        }
    }

    /** Pure: a preset's order of the sources (AUTO's and GUIDE_FIRST's the same; AUTO puts Sky first on Sky's channels). */
    public static List<String> preset(int p) {
        switch (p) {
            case BROADCASTERS: return list(SKY, FREEVIEW, VIRGIN, SERIES, GUIDE, MATCH, TITLE, KEYWORDS, GENERIC);
            case MATCH_FIRST: return list(MATCH, SKY, FREEVIEW, VIRGIN, SERIES, GUIDE, TITLE, KEYWORDS, GENERIC);
            default: return SOURCES;
        }
    }

    private static List<String> list(String... s) {
        return Collections.unmodifiableList(Arrays.asList(s));
    }

    /**
     * Pure: an order as kept ("sky,guide,..."), every source once: unknown ones left out, missing ones added in SOURCES'
     * order, each just after the source before it in SOURCES (an order kept before the keyword search was added has it
     * after its title search, before the generic picture).
     */
    public static List<String> parseOrder(String kept) {
        List<String> out = new ArrayList<>(SOURCES.size());
        if (kept != null) {
            for (String s : kept.split(",")) {
                String t = s.trim().toLowerCase(Locale.ROOT);
                if (SOURCES.contains(t) && !out.contains(t)) out.add(t);
            }
        }
        boolean given = !out.isEmpty();
        for (int k = 0; k < SOURCES.size(); k++) {
            String s = SOURCES.get(k);
            if (out.contains(s)) continue;
            int before = k == 0 || !given ? -1 : out.indexOf(SOURCES.get(k - 1));
            if (before >= 0 && KEYWORDS.equals(s)) out.add(before + 1, s);
            else out.add(s);
        }
        return Collections.unmodifiableList(out);
    }

    /** Pure: an order moved: the source at from put at to (the others keep their order). */
    public static List<String> move(List<String> order, int from, int to) {
        List<String> out = new ArrayList<>(order);
        if (from < 0 || from >= out.size()) return parseOrder(String.join(",", out));
        String s = out.remove(from);
        out.add(Math.max(0, Math.min(out.size(), to)), s);
        return parseOrder(String.join(",", out));
    }

    /** Which pictures the family prefers: a preset, or their own order. */
    public static final class Prefs {
        public static final Prefs DEFAULT = new Prefs(AUTO, SOURCES);
        public final int preset;
        public final List<String> order;

        private Prefs(int preset, List<String> order) {
            this.preset = preset;
            this.order = order;
        }

        /** Pure: a preset (CUSTOM: the order kept, "sky,guide,..."). */
        public static Prefs of(int preset, String custom) {
            if (preset < AUTO || preset > CUSTOM) preset = AUTO;
            return new Prefs(preset, preset == CUSTOM ? parseOrder(custom) : preset(preset));
        }

        /** Pure: the family's own order (CUSTOM; the default's own order as Automatic). */
        public static Prefs custom(List<String> order) {
            List<String> o = parseOrder(order == null ? "" : String.join(",", order));
            return new Prefs(CUSTOM, o);
        }

        /** Whether a broadcaster's own picture of its own channel goes first, as it always did (Automatic only). */
        public boolean ownChannelFirst() {
            return preset == AUTO;
        }

        /**
         * Pure: the order a channel's pictures are ranked by (its key: Catalogues.channelKey or its identity): this order;
         * as it comes (Automatic) on Sky's family (every Sky channel, and TNT Sports: PicVersions.skyFamilyKey) Sky's
         * episode picture, then Sky's series picture, then the guide's own, then the rest in this order. A preset or an
         * order of the family's own is kept as it is.
         */
        public List<String> orderFor(String channelKey) {
            if (!ownChannelFirst() || !PicVersions.skyFamilyKey(channelKey)) return order;
            return SKY_FAMILY;
        }

        private static final List<String> SKY_FAMILY;

        static {
            List<String> o = new ArrayList<>(Arrays.asList(SKY, SERIES, GUIDE));
            for (String s : SOURCES) if (!o.contains(s)) o.add(s);
            SKY_FAMILY = Collections.unmodifiableList(o);
        }

        /** The order as kept ("sky,guide,..."). */
        public String orderString() {
            return String.join(",", order);
        }

        @Override public boolean equals(Object o) {
            return o instanceof Prefs && ((Prefs) o).preset == preset && ((Prefs) o).order.equals(order);
        }

        @Override public int hashCode() {
            return preset * 31 + order.hashCode();
        }

        @Override public String toString() {
            return preset + ":" + orderString();
        }
    }

    // ---- pictures chosen by hand ------------------------------------------------------------------------------------

    /** Where a picture chosen applies: this airing, or every time the show is on (any channel, any version). */
    public static final int THIS_AIRING = 0, EVERY_TIME = 1;
    public static final String[] SCOPE_NAMES = {"This programme", "Every time this show is on"};
    public static final String[] SCOPE_LINES = {"This airing, on every version of the channel",
            "Whenever it is on, on any channel and every version of it"};
    static final long HOUR = 3600_000L;
    /** A programme's own choice kept this long after it was on; a show's kept until reset. */
    static final long AIRING_KEEP_MS = 14L * 24 * HOUR;
    static final int MOST = 3000;

    /** Pure: where a programme starts on its channel itself (a +1's an hour back), so every version gives the same. */
    public static long baseStart(String channel, long start) {
        return start - Catalogues.plusHours(channel) * HOUR;
    }

    /** Pure: an airing's key: its channel's identity (every version of it), its time on the channel itself, its title. */
    public static String airingKey(String channel, long start, String title) {
        String id = PicVersions.identity(channel);
        if (id.isEmpty()) id = channel == null ? "" : channel.trim().toLowerCase(Locale.ROOT);
        return "a|" + id + "|" + Math.floorDiv(baseStart(channel, start), 60_000L) + "|" + Catalogues.tidyTitle(title);
    }

    /** Pure: a show's key: its title made plain (no "Live:", no episode, no year), the same on any channel. */
    public static String showKey(String title) {
        String n = Catalogues.tidyTitle(PicQuery.name(title));
        return n.isEmpty() ? "" : "s|" + n;
    }

    /** One picture chosen: its address and the source it came from. */
    public static final class Chosen {
        public final String url, source;
        public final int scope;
        final long at;

        Chosen(String url, String source, int scope, long at) {
            this.url = url;
            this.source = source == null ? "" : source;
            this.scope = scope;
            this.at = at;
        }
    }

    /** The pictures chosen by hand, by airing and by show. Thread-safe; version() changes with every change. */
    public static final class Choices {
        private final Map<String, Chosen> map = new LinkedHashMap<>();
        private volatile int version;

        public synchronized boolean isEmpty() {
            return map.isEmpty();
        }

        public synchronized int size() {
            return map.size();
        }

        public int version() {
            return version;
        }

        /** A programme's picture chosen by hand (this airing's first, then the show's), else null. */
        public Chosen of(String channel, long start, String title) {
            if (map.isEmpty()) return null;
            String a = airingKey(channel, start, title), s = showKey(title);
            synchronized (this) {
                Chosen c = map.get(a);
                if (c == null && !s.isEmpty()) c = map.get(s);
                return c;
            }
        }

        /** A picture chosen for a programme (scope: THIS_AIRING or EVERY_TIME); a show's replaces this airing's own. */
        public void choose(String channel, long start, String title, String url, String source, int scope, long now) {
            if (url == null || url.isEmpty()) return;
            String a = airingKey(channel, start, title), s = showKey(title);
            synchronized (this) {
                if (scope == EVERY_TIME && !s.isEmpty()) {
                    map.remove(a);
                    map.put(s, new Chosen(url, source, EVERY_TIME, now));
                } else {
                    map.put(a, new Chosen(url, source, THIS_AIRING, now));
                }
                while (map.size() > MOST) map.remove(map.keySet().iterator().next());
                version++;
            }
        }

        /** Reset to automatic: this airing's choice and the show's taken away; true when there was one. */
        public boolean reset(String channel, long start, String title) {
            String a = airingKey(channel, start, title), s = showKey(title);
            synchronized (this) {
                boolean had = map.remove(a) != null;
                if (!s.isEmpty()) had |= map.remove(s) != null;
                if (had) version++;
                return had;
            }
        }

        /** Every choice taken away. */
        public synchronized void clear() {
            if (map.isEmpty()) return;
            map.clear();
            version++;
        }

        /** Pure: as kept, a line each (key, address, source, scope, when), airings long past left out. */
        public synchronized String format() {
            StringBuilder b = new StringBuilder();
            for (Map.Entry<String, Chosen> e : map.entrySet()) {
                Chosen c = e.getValue();
                b.append(e.getKey()).append('\t').append(clean(c.url)).append('\t').append(clean(c.source)).append('\t')
                        .append(c.scope).append('\t').append(c.at).append('\n');
            }
            return b.toString();
        }

        /** Pure: read back from format()'s lines (now: airings over AIRING_KEEP_MS ago left out). */
        public synchronized void parse(String text, long now) {
            map.clear();
            if (text != null) {
                for (String line : text.split("\n")) {
                    String[] f = line.split("\t", -1);
                    if (f.length < 5 || f[0].isEmpty() || f[1].isEmpty()) continue;
                    int scope = f[3].equals("1") ? EVERY_TIME : THIS_AIRING;
                    long at;
                    try {
                        at = Long.parseLong(f[4]);
                    } catch (NumberFormatException e) {
                        at = now;
                    }
                    if (scope == THIS_AIRING && airingStart(f[0]) < now - AIRING_KEEP_MS) continue;
                    map.put(f[0], new Chosen(f[1], f[2], scope, at));
                }
            }
            version++;
        }

        /** Read from its file (nothing there: none). */
        public void load(File f, long now) {
            if (f == null || !f.isFile()) return;
            StringBuilder b = new StringBuilder();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
                for (String line; (line = r.readLine()) != null; ) b.append(line).append('\n');
            } catch (IOException e) {
                return;
            }
            parse(b.toString(), now);
        }

        /** Written to its file (off the main thread). */
        public void save(File f) {
            if (f == null) return;
            String text = format();
            File tmp = new File(f.getPath() + ".tmp");
            try (Writer w = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(tmp), StandardCharsets.UTF_8))) {
                w.write(text);
            } catch (IOException e) {
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
                return;
            }
            //noinspection ResultOfMethodCallIgnored
            tmp.renameTo(f);
        }

        private static String clean(String s) {
            return s == null ? "" : s.replace('\t', ' ').replace('\n', ' ');
        }

        /** Pure: an airing key's start (ms), 0 when it can't be read. */
        static long airingStart(String key) {
            int b = key.lastIndexOf('|'), a = b <= 0 ? -1 : key.lastIndexOf('|', b - 1);
            if (a < 0) return 0;
            try {
                return Long.parseLong(key.substring(a + 1, b)) * 60_000L;
            } catch (NumberFormatException e) {
                return 0;
            }
        }
    }

    /**
     * Pure: a programme's pictures with the one chosen by hand first (the rest after it, in case it can't be read), or
     * as they were with none chosen.
     */
    public static String apply(Chosen chosen, String chain) {
        if (chosen == null) return chain;
        return PicSources.chain(chosen.url, chain);
    }
}
