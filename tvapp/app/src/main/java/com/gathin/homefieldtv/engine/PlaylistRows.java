package com.gathin.homefieldtv.engine;

import android.content.Context;

import com.gathin.broadcast.VodRows;
import com.gathin.homefieldtv.prefs.Categories;
import com.gathin.homefieldtv.prefs.Parental;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * The rows of Home, Movies and TV Shows (Home style Editorial): the IPTV playlists' own categories and nothing made up
 * ("just get all the categories from the IPTV playlist"). Movies: its carousel of the playlists' newest films, then every
 * film category the playlists give, in each provider's order and with its names (Xtream's get_vod_categories, an M3U's
 * group-title); TV Shows the same with the series categories; Home its carousel, Continue Watching, My List (and Live now,
 * which the page puts in), then a mix of the same categories, a film one and a series one in turn (VodRows.home). With
 * several playlists, one playlist's categories after the other's, each row named for its playlist. A category for adults
 * is never a row, nor one the family hid or locked for the live channels by the same name (VodRows.shown). The family's
 * own TorBox titles that no playlist has keep their row at the foot. TMDB decides no row: it gives the cards' pictures,
 * logos, words and trailers only.
 *
 * <p>Each category's row is made off the main thread as the page opens (the first few) and as the remote goes down to
 * it (CategorySet.Entry.lazy), its first Shelves.ROW titles at first and more as the remote nears its end; only its count
 * is kept, never its list.
 */
public final class PlaylistRows {
    private PlaylistRows() {}

    /** Home's carousel, Continue Watching, My List and the family's own TorBox titles' rows (the ones not categories). */
    public static final String HERO = "hero", CONTINUE = "continue", MYLIST = "mylist", TORBOX = "torbox.new";

    /** The page's rows now, from the catalogue's categories as they are (the carousel first). Quick: the main thread. */
    public static List<CategorySet.Entry> of(Context c, String page) {
        Catalog cat = Catalog.get(c);
        List<VodRows.Cat> all = new ArrayList<>();
        // One playlist's categories after another's, in the order the family lists the playlists (Settings › Playlists):
        // the catalogue keeps them in the order the playlists were added, so moving one makes nothing again.
        List<Sources.Entry> listed = Sources.list(c);
        java.util.Map<String, Integer> place = new java.util.HashMap<>();
        for (int i = 0; i < listed.size(); i++) place.put(listed.get(i).id, i);
        for (int pass = 0; pass < 2; pass++) {
            boolean series = pass == 1;
            List<VodRows.Cat> part = new ArrayList<>();
            for (Catalog.Category k : cat.playlistCategories(series)) {
                Integer at = place.get(k.playlist);
                part.add(new VodRows.Cat(k.playlist, at == null ? k.playlist : listed.get(at).name, k.name, series, k.count));
            }
            all.addAll(inOrder(part, place));
        }
        Set<String> locked = Parental.hasPin(c) && !Parental.open() ? Parental.lockedGroups(c) : java.util.Collections.emptySet();
        return of(page, VodRows.shown(all, name -> Categories.isHidden(c, name) || locked.contains(name)));
    }

    /**
     * Pure: the categories with each playlist's together, the playlists in the family's order (place: a playlist's id to
     * where it is listed; one not listed last), each playlist's own as they came. The very list when it already is.
     */
    static List<VodRows.Cat> inOrder(List<VodRows.Cat> cats, java.util.Map<String, Integer> place) {
        boolean sorted = true;
        for (int i = 1; i < cats.size() && sorted; i++) sorted = rank(place, cats.get(i - 1)) <= rank(place, cats.get(i));
        if (sorted) return cats;
        List<VodRows.Cat> out = new ArrayList<>(cats);
        // (List.sort keeps equal ones as they were: a playlist's categories stay in its provider's order.)
        out.sort((a, b) -> Integer.compare(rank(place, a), rank(place, b)));
        return out;
    }

    private static int rank(java.util.Map<String, Integer> place, VodRows.Cat k) {
        Integer at = place.get(k.playlist);
        return at == null ? Integer.MAX_VALUE : at;
    }

    /** Pure: a page's rows from the categories that may show (VodRows.shown), the carousel first. */
    public static List<CategorySet.Entry> of(String page, List<VodRows.Cat> cats) {
        List<CategorySet.Entry> out = new ArrayList<>();
        boolean home = CategorySet.HOME.equals(page), shows = CategorySet.SHOWS.equals(page);
        String kind = home ? "all" : shows ? "tv" : "movie";
        int order = 0;
        out.add(new CategorySet.Entry(page, HERO, "", "fresh:" + kind + "|new:" + kind + "|index:" + kind, order, CategorySet.HERO, "first"));
        if (home) {
            out.add(new CategorySet.Entry(page, CONTINUE, "Continue Watching", "continue", order += 10, CategorySet.ROW, "first"));
            out.add(new CategorySet.Entry(page, MYLIST, "My List", "mylist", order += 10, CategorySet.ROW, "first"));
        }
        List<VodRows.Cat> rows = home ? VodRows.home(cats, VodRows.HOME_MAX) : VodRows.page(cats, shows);
        boolean several = VodRows.several(rows);
        for (VodRows.Cat k : rows) {
            out.add(new CategorySet.Entry(page, "cat." + k.id(), VodRows.label(k, several), Shelves.categorySource(k.series, k.playlist, k.name),
                    order += 10, CategorySet.ROW, ""));
        }
        out.add(new CategorySet.Entry(page, TORBOX, Catalog.TORBOX, "torbox:" + kind, order + 10, CategorySet.ROW, ""));
        return out;
    }

    /** Pure: what the page's rows were made from (their ids in order): the page is made again when it changes. */
    public static String key(List<CategorySet.Entry> entries) {
        StringBuilder b = new StringBuilder();
        for (CategorySet.Entry e : entries) b.append(e.id).append('\n');
        return b.toString();
    }
}
