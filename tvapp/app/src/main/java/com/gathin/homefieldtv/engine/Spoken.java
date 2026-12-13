package com.gathin.homefieldtv.engine;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * What was said into the remote's microphone, made comparable with the names on screen (voice search): case, accents and
 * punctuation gone, "&amp;" as "and", spoken numbers as figures ("sports one" finds "Sports 1", "twenty four" "24"), the
 * playlists' noise ("UK:", "HD", "FHD", "ᴴᴰ") dropped as Names drops it, and the words that only ask ("play", "watch",
 * "put on", "find") taken off the front. A name scores by how closely it reads as what was said: the same words, the
 * same letters run together, starting with them, having them as words, having them anywhere.
 *
 * <p>The single-match rule (tuneTo): a channel's name said alone, with exactly one channel that is that name and no film,
 * series or programme with that very name, is tuned straight to (after a short confirmation that Back cancels). Pure:
 * any thread, no Android.
 */
public final class Spoken {
    private Spoken() {}

    /** Scores: the same words; the same letters run together; starting with them; them as words; anywhere; every word. */
    public static final int SAME = 100, RUN_TOGETHER = 95, STARTS = 80, WORDS = 60, INSIDE = 40, ALL_WORDS = 30;

    private static final Map<String, Integer> UNITS = new HashMap<>();
    private static final Map<String, Integer> TENS = new HashMap<>();
    /** Words at the front that only ask for something ("play the Harbourside game"). */
    private static final List<String[]> ASKING = new ArrayList<>();
    /** Noise in a playlist's names: quality and country tags (as Names has them), dropped wherever they are. */
    private static final Set<String> NOISE = new HashSet<>(Arrays.asList("hd", "fhd", "uhd", "4k", "sd", "hevc", "raw", "ᴴᴰ",
            "hdr", "1080p", "720p", "50fps", "60fps"));
    private static final Set<String> COUNTRY = new HashSet<>(Arrays.asList("uk", "gb", "us", "usa", "ie", "eng"));

    static {
        String[] units = {"zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven",
                "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen"};
        for (int i = 0; i < units.length; i++) UNITS.put(units[i], i);
        String[] tens = {"twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety"};
        for (int i = 0; i < tens.length; i++) TENS.put(tens[i], (i + 2) * 10);
        for (String a : new String[]{"search for", "look for", "show me", "put on", "switch to", "change to", "turn on", "go to",
                "tune to", "i want to watch", "can you play", "play", "watch", "find", "open", "search", "show"}) {
            ASKING.add(a.split(" "));
        }
    }

    /** What was said, ready to compare: its words, those words run together, and its channel key (Names'). */
    public static final class Query {
        /** The words as said, plain ("sports 1"); "" when nothing is left. */
        public final String words;
        /** The words run together ("sports1"). */
        public final String run;
        /** As a channel's name compares (Names.key: "sport1"). */
        public final String key;
        public final List<String> tokens;

        Query(String words) {
            this.words = words;
            this.run = words.replace(" ", "");
            this.key = words.isEmpty() ? "" : Names.key(words);
            this.tokens = words.isEmpty() ? new ArrayList<>() : Arrays.asList(words.split(" "));
        }

        public boolean empty() {
            return words.isEmpty();
        }
    }

    /** What was said, ready to compare (the asking words taken off the front). */
    public static Query query(String said) {
        List<String> t = tokens(said);
        t = withoutAsking(t);
        return new Query(String.join(" ", t));
    }

    /** A name as voice search compares it: plain lower-case words, numbers as figures, "&amp;" as "and", no tags. */
    public static String words(String name) {
        return String.join(" ", tokens(name));
    }

    /**
     * Plain lower-case words: accents and small capitals made plain (Names.plain), punctuation a gap, "&amp;" as "and",
     * spoken numbers as figures ("twenty four" 24), quality tags and a country tag at either end dropped, a leading "the"
     * kept off.
     */
    static List<String> tokens(String s) {
        List<String> out = new ArrayList<>();
        if (s == null) return out;
        String t = Names.plain(s).toLowerCase(Locale.ROOT);
        StringBuilder cur = new StringBuilder();
        List<String> raw = new ArrayList<>();
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (c == '&') {
                flush(cur, raw);
                raw.add("and");
            } else if (c == '+') {
                flush(cur, raw);
                raw.add("plus");
            } else if (Character.isLetterOrDigit(c) || c == 'ᴴ' || c == 'ᴰ') {
                cur.append(c);
            } else {
                flush(cur, raw);
            }
        }
        flush(cur, raw);
        for (int i = 0; i < raw.size(); i++) {
            String w = raw.get(i);
            Integer ten = TENS.get(w);
            if (ten != null) {
                Integer unit = i + 1 < raw.size() ? UNITS.get(raw.get(i + 1)) : null;
                if (unit != null && unit > 0 && unit < 10) {
                    out.add(String.valueOf(ten + unit));
                    i++;
                } else {
                    out.add(String.valueOf(ten));
                }
                continue;
            }
            Integer unit = UNITS.get(w);
            if (unit != null) {
                out.add(String.valueOf(unit));
                continue;
            }
            if (NOISE.contains(w)) continue;
            out.add(w);
        }
        while (!out.isEmpty() && COUNTRY.contains(out.get(0)) && out.size() > 1) out.remove(0);
        while (out.size() > 1 && COUNTRY.contains(out.get(out.size() - 1))) out.remove(out.size() - 1);
        if (out.size() > 1 && out.get(0).equals("the")) out.remove(0);
        return out;
    }

    private static void flush(StringBuilder cur, List<String> out) {
        if (cur.length() > 0) {
            out.add(cur.toString());
            cur.setLength(0);
        }
    }

    private static List<String> withoutAsking(List<String> t) {
        List<String> out = new ArrayList<>(t);
        boolean took = true;
        while (took && out.size() > 1) {
            took = false;
            for (String[] a : ASKING) {
                if (out.size() <= a.length) continue;
                boolean same = true;
                for (int i = 0; i < a.length && same; i++) same = out.get(i).equals(a[i]);
                if (same) {
                    out = new ArrayList<>(out.subList(a.length, out.size()));
                    took = true;
                    break;
                }
            }
            if (out.size() > 1 && out.get(0).equals("the")) out.remove(0);
        }
        // "... please", "... channel" at the end say nothing of the name.
        while (out.size() > 1 && (out.get(out.size() - 1).equals("please"))) out.remove(out.size() - 1);
        return out;
    }

    /** How closely a name reads as what was said (0: not at all). */
    public static int score(Query q, String name) {
        if (q == null || q.empty() || name == null) return 0;
        String n = words(name);
        if (n.isEmpty()) return 0;
        if (n.equals(q.words)) return SAME;
        String run = n.replace(" ", "");
        if (run.equals(q.run)) return RUN_TOGETHER;
        if (n.startsWith(q.words + " ")) return STARTS;
        if ((" " + n + " ").contains(" " + q.words + " ")) return WORDS;
        if (q.run.length() >= 3 && run.contains(q.run)) return INSIDE;
        if (q.tokens.size() > 1) {
            Set<String> have = new HashSet<>(Arrays.asList(n.split(" ")));
            for (String t : q.tokens) if (!have.contains(t)) return 0;
            return ALL_WORDS;
        }
        return 0;
    }

    /** A channel's name: as score(), and by Names' key too ("Sky Sports Main Event FHD" is "skysportmainevent"). */
    public static int channelScore(Query q, String name) {
        int s = score(q, name);
        if (q == null || q.empty() || s >= SAME) return s;
        String k = Names.key(name);
        if (k.isEmpty() || q.key.isEmpty()) return s;
        if (k.equals(q.key)) return SAME;
        if (k.startsWith(q.key) && q.key.length() >= 2) return Math.max(s, STARTS);
        if (q.key.length() >= 3 && k.contains(q.key)) return Math.max(s, INSIDE);
        return s;
    }

    /** One result and its score, kept in the order found among those that score the same. */
    public static final class Hit<T> {
        public final T item;
        public final int score;
        final int order;

        Hit(T item, int score, int order) {
            this.item = item;
            this.score = score;
            this.order = order;
        }
    }

    /**
     * The items that read as what was said, best first (ties in the order given), each once (by id), at most max. Pure.
     */
    public static <T> List<Hit<T>> rank(Query q, List<T> items, Function<T, String> name, Function<T, String> id,
                                        boolean channels, int max) {
        List<Hit<T>> out = new ArrayList<>();
        if (q == null || q.empty() || items == null) return out;
        Set<String> seen = new HashSet<>();
        int order = 0;
        for (T t : items) {
            String n = name.apply(t);
            int s = channels ? channelScore(q, n) : score(q, n);
            if (s <= 0) continue;
            if (!seen.add(id.apply(t))) continue;
            out.add(new Hit<>(t, s, order++));
        }
        out.sort((a, b) -> a.score != b.score ? Integer.compare(b.score, a.score) : Integer.compare(a.order, b.order));
        return out.size() > max ? new ArrayList<>(out.subList(0, max)) : out;
    }

    /** The hits' items, in their order. */
    public static <T> List<T> items(List<Hit<T>> hits) {
        List<T> out = new ArrayList<>(hits.size());
        for (Hit<T> h : hits) out.add(h.item);
        return out;
    }

    /** What voice search found, as its three columns: Channels, Live now (on now and called that), Films and series. */
    public static final class Groups<C, A, T> {
        public final Query query;
        public final List<C> channels;
        public final List<A> live;
        public final List<T> titles;
        /** The channel to tune to straight away (tuneTo), or null. */
        public final C tune;

        public Groups(Query query, List<C> channels, List<A> live, List<T> titles, C tune) {
            this.query = query;
            this.channels = channels;
            this.live = live;
            this.titles = titles;
            this.tune = tune;
        }

        public boolean empty() {
            return channels.isEmpty() && live.isEmpty() && titles.isEmpty();
        }
    }

    /** At most this many of each in voice search's columns. */
    public static final int CHANNELS_MAX = 6, LIVE_MAX = 6, TITLES_MAX = 12;

    /**
     * Voice search's columns from what each kind of search found (each list in its own search's order): ranked by how
     * closely each reads as what was said, each once, cut to its column's size; and the channel to tune to straight away
     * when the words said were one channel's name alone (tuneTo). Pure.
     */
    public static <C, A, T> Groups<C, A, T> group(Query q, List<C> channels, Function<C, String> channelName, Function<C, String> channelId,
                                                  List<A> live, Function<A, String> liveTitle, Function<A, String> liveId,
                                                  List<T> titles, Function<T, String> titleName, Function<T, String> titleId) {
        List<Hit<C>> ch = rank(q, channels, channelName, channelId, true, CHANNELS_MAX);
        List<Hit<A>> on = rank(q, live, liveTitle, liveId, false, LIVE_MAX);
        List<Hit<T>> ti = rank(q, titles, titleName, titleId, false, TITLES_MAX);
        List<String> others = new ArrayList<>();
        for (Hit<A> h : on) others.add(liveTitle.apply(h.item));
        for (Hit<T> h : ti) others.add(titleName.apply(h.item));
        int at = tuneTo(q, namesOf(ch, channelName), others);
        return new Groups<>(q, items(ch), items(on), items(ti), at < 0 ? null : ch.get(at).item);
    }

    private static <C> List<String> namesOf(List<Hit<C>> hits, Function<C, String> name) {
        List<String> out = new ArrayList<>();
        for (Hit<C> h : hits) out.add(name.apply(h.item));
        return out;
    }

    /**
     * The single-match rule: the index of the channel to tune to straight away, or -1. Only when what was said is one
     * channel's name alone (the same name once the playlists' tags are dropped: "sky sports main event" is "UK: Sky
     * Sports Main Event FHD"), every channel of that name being one channel (its copies in other qualities or playlists
     * read the same; a "+1" does not), and nothing else found is called exactly that (a film, a series, a programme).
     */
    public static int tuneTo(Query q, List<String> channelNames, List<String> otherNames) {
        if (q == null || q.empty() || q.key.isEmpty() || channelNames == null) return -1;
        int first = -1;
        for (int i = 0; i < channelNames.size() && first < 0; i++) {
            if (Names.key(channelNames.get(i)).equals(q.key)) first = i;
        }
        if (first < 0) return -1;
        if (otherNames != null) {
            for (String o : otherNames) if (score(q, o) >= RUN_TOGETHER) return -1;
        }
        return first;
    }
}
