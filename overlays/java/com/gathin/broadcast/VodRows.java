package com.gathin.broadcast;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * The rows of Movies, TV Shows and Home as both apps make them: the IPTV playlists' own categories and nothing else
 * ("for movies and TV shows and the home section, just get all the categories from the IPTV playlist"). Movies is every
 * film category a playlist gives (Xtream's get_vod_categories, an M3U's group-title), in the provider's order and with the
 * provider's names; TV Shows the same with the series categories; Home a mix of the two, a film category and a series
 * one in turn. With several playlists in use, one playlist's categories after the other's, each named for its playlist
 * ("Riverside · Action"), as the guide shows one playlist at a time. A category whose name says it is for adults is never
 * a row, nor one the family hid or locked (the apps say which); an empty one never shows. TMDB decides nothing here: it
 * only gives the pictures, the words and the trailers of the titles in them. Pure.
 */
public final class VodRows {
    private VodRows() {}

    /** Home's mix: at most this many categories. */
    public static final int HOME_MAX = 16;

    /** One playlist's category: its playlist (id and name), its name as the provider gives it, films or series, how many. */
    public static final class Cat {
        public final String playlist, playlistName, name;
        public final boolean series;
        public final int size;

        public Cat(String playlist, String playlistName, String name, boolean series, int size) {
            this.playlist = playlist == null ? "" : playlist;
            this.playlistName = playlistName == null ? "" : playlistName;
            this.name = name == null ? "" : name;
            this.series = series;
            this.size = size;
        }

        /** What its row is kept by: films or series, its playlist and its name. */
        public String id() {
            return (series ? "s" : "m") + "." + playlist + "." + name;
        }

        @Override public String toString() {
            return id();
        }
    }

    /** The words that make a category one for adults (whole words, any case; "18+" and "+18" as they are). */
    private static final Set<String> ADULT = new java.util.HashSet<>(java.util.Arrays.asList(
            "adult", "adults", "xxx", "porn", "porno", "erotic", "erotica", "hentai", "nsfw"));

    /** Pure: whether a category's name says it is for adults ("XXX Adult", "FOR ADULTS", "18+ Movies", "[XXX]"). */
    public static boolean adult(String name) {
        if (name == null || name.isEmpty()) return false;
        String n = name.toLowerCase(Locale.ROOT);
        if (n.contains("18+") || n.contains("+18") || n.contains("xxx")) return true;
        for (String w : n.split("[^a-z0-9]+")) if (ADULT.contains(w)) return true;
        return false;
    }

    /**
     * Pure: the categories that may be rows, in their order: none for adults, none hidden (hidden says which, by name: those
     * the family hid or locked), none empty.
     */
    public static List<Cat> shown(List<Cat> all, Predicate<String> hidden) {
        List<Cat> out = new ArrayList<>();
        if (all == null) return out;
        for (Cat c : all) {
            if (c == null || c.size <= 0 || c.name.isEmpty() || adult(c.name)) continue;
            if (hidden != null && hidden.test(c.name)) continue;
            out.add(c);
        }
        return out;
    }

    /** Pure: whether the categories come from more than one playlist (their rows then say which). */
    public static boolean several(List<Cat> cats) {
        Set<String> ids = new LinkedHashSet<>();
        for (Cat c : cats) ids.add(c.playlist);
        return ids.size() > 1;
    }

    /** Pure: a category's row's name: the provider's own, its playlist's name before it when there are several. */
    public static String label(Cat c, boolean several) {
        if (!several || c.playlistName.isEmpty()) return c.name;
        return c.playlistName + " · " + c.name;
    }

    /** Pure: Movies' (series false) or TV Shows' rows: that kind's categories, playlist by playlist, each in its order. */
    public static List<Cat> page(List<Cat> cats, boolean series) {
        Map<String, List<Cat>> by = byPlaylist(cats);
        List<Cat> out = new ArrayList<>();
        for (List<Cat> l : by.values()) for (Cat c : l) if (c.series == series) out.add(c);
        return out;
    }

    /**
     * Pure: Home's rows: playlist by playlist, a film category and then a series one in turn (each in its order), at most
     * max in all; a playlist with only one kind gives that kind's.
     */
    public static List<Cat> home(List<Cat> cats, int max) {
        List<Cat> out = new ArrayList<>();
        for (List<Cat> l : byPlaylist(cats).values()) {
            List<Cat> films = new ArrayList<>(), shows = new ArrayList<>();
            for (Cat c : l) (c.series ? shows : films).add(c);
            for (int i = 0; i < Math.max(films.size(), shows.size()); i++) {
                if (i < films.size()) out.add(films.get(i));
                if (i < shows.size()) out.add(shows.get(i));
            }
        }
        return out.size() > max ? new ArrayList<>(out.subList(0, Math.max(0, max))) : out;
    }

    /** The categories by playlist, the playlists in the order they first come, each one's in its own order. */
    private static Map<String, List<Cat>> byPlaylist(List<Cat> cats) {
        Map<String, List<Cat>> by = new LinkedHashMap<>();
        if (cats == null) return by;
        for (Cat c : cats) {
            List<Cat> l = by.get(c.playlist);
            if (l == null) by.put(c.playlist, l = new ArrayList<>());
            l.add(c);
        }
        return by;
    }
}
