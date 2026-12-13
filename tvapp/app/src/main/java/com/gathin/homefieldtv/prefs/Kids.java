package com.gathin.homefieldtv.prefs;

import android.content.Context;
import android.content.SharedPreferences;

import com.gathin.homefieldtv.engine.Channel;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * What a Kids profile may watch, and nothing else: live channels in a category whose name says it is for children
 * (kids, children, cartoons, junior, family and the like, in a few languages, any case), the channels and categories
 * the parents allowed themselves (Settings › Profiles › the profile › Allowed), and films and series in such a
 * category, or with a family or children's genre where the catalogue gives one. A category the parents took away is
 * left out even when its name matches; one whose name says it is for adults never comes in by its name.
 *
 * <p>Shown applies it to every list while a Kids profile is in use: Live TV, the guide, search, channel up and down, a
 * number typed, Favourites and Recent, the mini TV. Kept per profile in Profiles' own file.
 */
public final class Kids {
    private Kids() {}

    /** The words that make a category a children's one (a word of its name, any case). */
    static final Pattern KIDS = Pattern.compile("(?iu)(^|[^\\p{L}])(kids?|kiddies|children'?s?|childrens|child|cartoons?|junior|jr"
            + "|family|families|toddlers?|pre-?school|preschoolers|nursery|bab(y|ies)|tweens?|kinder|kinderen|enfants?|jeunesse"
            + "|infantil|infantiles|ni[nñ]os|bambini|ragazzi|dzieci|lapset)([^\\p{L}]|$)");
    /** Words that keep a category out whatever else its name says. */
    static final Pattern ADULT = Pattern.compile("(?iu)(xxx|18\\s*\\+|adults?|porn|erotic|for\\s+grown)");
    /** A genre for the family or children (TMDB's "Family", a provider's "Kids", "Children's"). */
    static final Pattern GENRE = Pattern.compile("(?iu)(^|[^\\p{L}])(family|kids?|children'?s?)([^\\p{L}]|$)");

    private static final String ALLOW_CH = "allow_ch", DENY_CH = "deny_ch", ALLOW_G = "allow_g", DENY_G = "deny_g";

    /** Pure: whether a category's name says it is for children (and nothing says it is for adults). */
    public static boolean kidsName(String name) {
        if (name == null || name.isEmpty() || ADULT.matcher(name).find()) return false;
        return KIDS.matcher(name).find();
    }

    /** Pure: whether a genre line says family or children's. */
    public static boolean kidsGenre(String genre) {
        return genre != null && !genre.isEmpty() && GENRE.matcher(genre).find() && !ADULT.matcher(genre).find();
    }

    /** What one Kids profile allows, read once for a whole list. */
    public static final class Rules {
        final Set<String> allowChannels, denyChannels, allowGroups, denyGroups;

        public Rules(Set<String> allowChannels, Set<String> denyChannels, Set<String> allowGroups, Set<String> denyGroups) {
            this.allowChannels = allowChannels;
            this.denyChannels = denyChannels;
            this.allowGroups = allowGroups;
            this.denyGroups = denyGroups;
        }

        /**
         * Each category's answer, worked out once (its name's patterns) and kept with these rules: channel up and down and
         * the lists ask it of every channel, so none of them runs the patterns again. A few hundred entries at most.
         */
        private final java.util.concurrent.ConcurrentHashMap<String, Boolean> groups = new java.util.concurrent.ConcurrentHashMap<>();

        /** Whether a category is approved: allowed by the parents, or a children's one by its name and not taken away. */
        public boolean group(String g) {
            if (g == null) return false;
            Boolean known = groups.get(g);
            if (known != null) return known;
            boolean ok = allowGroups.contains(g) || !denyGroups.contains(g) && kidsName(g);
            groups.put(g, ok);
            return ok;
        }

        /** Every category's answer worked out now (the quiet thread), so none is on the main thread later. */
        public void warm(Iterable<String> all) {
            for (String g : all) group(g);
        }

        /** Whether the parents took a category away (one its name would let in). */
        public boolean groupTakenAway(String g) {
            return denyGroups.contains(g);
        }

        /** Whether the parents allowed a channel themselves (it, or one of its quality versions). */
        public boolean allowedHere(Channel ch) {
            return has(allowChannels, ch);
        }

        /** Whether a channel may be watched: allowed itself, or in an approved category and not taken away itself. */
        public boolean channel(Channel ch) {
            if (ch == null) return false;
            if (has(allowChannels, ch)) return true;
            return group(ch.group) && !has(denyChannels, ch);
        }

        /** Whether a film or series may be watched: in an approved category, or with a family or children's genre. */
        public boolean title(String category, String genre) {
            if (category != null && denyGroups.contains(category)) return false;
            if (category != null && ADULT.matcher(category).find() && !allowGroups.contains(category)) return false;
            return group(category) || kidsGenre(genre);
        }

        private static boolean has(Set<String> keys, Channel ch) {
            if (keys.isEmpty()) return false;
            if (keys.contains(ch.key)) return true;
            com.gathin.homefieldtv.engine.Versions v = ch.versions;
            if (v == null) return false;
            for (Channel o : v.all) if (keys.contains(o.key)) return true;
            return false;
        }
    }

    private static final Rules NONE = new Rules(Collections.emptySet(), Collections.emptySet(), Collections.emptySet(),
            Collections.emptySet());
    private static volatile Rules cached;
    private static volatile int cachedFor = -1;
    /** The application the cached rules were read for (one on a TV; the JVM tests make one a test). */
    private static volatile Context cachedApp;

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(Profiles.PREFS, Context.MODE_PRIVATE);
    }

    /** Pure: the start of every key kept for one profile's rules. */
    static String prefixOf(int id) {
        return "kids" + id + ".";
    }

    /** The rules of the profile in use, or null when it isn't a Kids profile (nothing is held back). */
    public static Rules rules(Context c) {
        Profiles.Profile p = Profiles.active(c);
        return p.kids ? rulesOf(c, p.id) : null;
    }

    /** One profile's rules (Settings shows them for any profile). */
    public static synchronized Rules rulesOf(Context c, int id) {
        Rules r = cached;
        Context app = c.getApplicationContext();
        if (r != null && cachedFor == id && cachedApp == app) return r;
        long t0 = System.nanoTime();
        SharedPreferences p = prefs(c);
        String pre = prefixOf(id);
        r = new Rules(set(p, pre + ALLOW_CH), set(p, pre + DENY_CH), set(p, pre + ALLOW_G), set(p, pre + DENY_G));
        // Kept for the profile in use (or the first asked): Settings looking at another one's never takes it away.
        if (cached == null || id == Profiles.activeId(c)) {
            cached = r;
            cachedFor = id;
            cachedApp = app;
        }
        com.gathin.homefieldtv.engine.Perf.ms("kids.rules", (System.nanoTime() - t0) / 1_000_000L,
                "allowed=" + r.allowChannels.size() + "+" + r.allowGroups.size());
        return r;
    }

    /**
     * The Kids profile in use's rules made, and every category's answer worked out, off the main thread (the quiet
     * thread, once the stream has settled): channel up and down then only look them up. Nothing for an ordinary profile.
     */
    public static void warm(Context c, java.util.Collection<String> groups) {
        long t0 = System.nanoTime();
        Rules r = rules(c);
        if (r == null) return;
        r.warm(groups);
        com.gathin.homefieldtv.engine.Perf.ms("kids.filter", (System.nanoTime() - t0) / 1_000_000L, "groups=" + groups.size());
    }

    private static Set<String> set(SharedPreferences p, String k) {
        return Collections.unmodifiableSet(new HashSet<>(p.getStringSet(k, Collections.emptySet())));
    }

    /** Whether a channel may be watched now: always, unless a Kids profile is in use and doesn't allow it. */
    public static boolean allows(Context c, Channel ch) {
        Rules r = rules(c);
        return r == null || r.channel(ch);
    }

    /** Whether a film or series may be watched now (its category, and its genre when known). */
    public static boolean allowsTitle(Context c, String category, String genre) {
        Rules r = rules(c);
        return r == null || r.title(category, genre);
    }

    public static void forget() {
        cached = null;
        cachedFor = -1;
    }

    // ---- the parents' changes -------------------------------------------------------------------------------------

    /** A category allowed (on) or taken away (off) for a Kids profile, whatever its name says. */
    public static synchronized void setGroup(Context c, int id, String group, boolean on) {
        if (group == null) return;
        String pre = prefixOf(id);
        Set<String> allow = new HashSet<>(set(prefs(c), pre + ALLOW_G)), deny = new HashSet<>(set(prefs(c), pre + DENY_G));
        allow.remove(group);
        deny.remove(group);
        // Only what differs from the name's own answer is kept.
        if (on && !kidsName(group)) allow.add(group);
        if (!on && kidsName(group)) deny.add(group);
        prefs(c).edit().putStringSet(pre + ALLOW_G, allow).putStringSet(pre + DENY_G, deny).apply();
        changed();
    }

    /** A channel allowed (on) or taken away (off) for a Kids profile, with every one of its quality versions. */
    public static synchronized void setChannel(Context c, int id, Channel ch, boolean on) {
        if (ch == null) return;
        String pre = prefixOf(id);
        Set<String> allow = new HashSet<>(set(prefs(c), pre + ALLOW_CH)), deny = new HashSet<>(set(prefs(c), pre + DENY_CH));
        Set<String> keys = new HashSet<>();
        keys.add(ch.key);
        if (ch.versions != null) for (Channel o : ch.versions.all) keys.add(o.key);
        allow.removeAll(keys);
        deny.removeAll(keys);
        boolean byGroup = rulesOf(c, id).group(ch.group);
        if (on && !byGroup) allow.add(ch.key);
        if (!on && byGroup) deny.add(ch.key);
        prefs(c).edit().putStringSet(pre + ALLOW_CH, allow).putStringSet(pre + DENY_CH, deny).apply();
        changed();
    }

    /** The channels the parents allowed one by one, by key (Settings lists them). */
    public static Set<String> allowedChannels(Context c, int id) {
        return rulesOf(c, id).allowChannels;
    }

    private static void changed() {
        forget();
        Shown.changed();
    }
}
