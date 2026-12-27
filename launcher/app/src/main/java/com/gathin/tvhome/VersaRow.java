package com.gathin.tvhome;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Versa TV's row on Home: its games, with what is on live TV now mixed in among them (the owner, 26 December: "can you
 * include live channels too with posters of whats on"), each channel's card drawn as one of Versa TV's
 * own posters (VersaNow). OK on one opens Versa TV straight on that channel (its PLAY_CHANNEL).
 */
final class VersaRow {
    private VersaRow() { }

    static final String ACTION = "com.homefield.tv.action.PLAY_CHANNEL";
    private static final String EXTRA = "com.homefield.tv.extra.";
    /** At most this many channels, one after every two games. */
    static final int MOST = 8, EVERY = 2;

    /**
     * Pure: the channels shown, from live TV's own row (the main five, sport, news): live sport and the main channels in
     * turn, then the rest; each programme once (Main Event and its twin), only those with a picture.
     */
    static List<HomeV2.Tile> pick(List<HomeV2.Tile> live) {
        List<HomeV2.Tile> sport = new ArrayList<>(), other = new ArrayList<>(), rest = new ArrayList<>(), out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (HomeV2.Tile t : live) {
            if (t.image == null || t.title == null || !seen.add(t.title.toLowerCase(Locale.ROOT))) continue;
            // Drawn as one of Versa TV's own posters (VersaNow).
            t.image = VersaNow.spec(VersaNow.NOW, t.image, t.badge, t.sub == null ? "" : t.sub.replaceFirst("^On now \u00b7 ", ""), t.title);
            t.progress = -1;
            // The poster alone: no picture-in-picture preview in a tall tile (the family's account has one connection).
            t.stream = null;
            String c = t.channel == null ? "" : t.channel.toLowerCase(Locale.ROOT);
            if (c.contains("news")) rest.add(t);
            else if (c.contains("sport")) sport.add(t);
            else other.add(t);
        }
        for (int i = 0; out.size() < MOST && (i < sport.size() || i < other.size()); i++) {
            if (i < sport.size()) out.add(sport.get(i));
            if (i < other.size() && out.size() < MOST) out.add(other.get(i));
        }
        for (HomeV2.Tile t : rest) if (out.size() < MOST) out.add(t);
        return out;
    }

    /** Pure: films and series in turn, each made one of the row's posters: its title's logo, its year and genre. */
    static List<HomeV2.Tile> titles(List<HomeV2.Tile> in, List<String> about) {
        List<HomeV2.Tile> films = new ArrayList<>(), series = new ArrayList<>(), out = new ArrayList<>();
        for (int i = 0; i < in.size(); i++) {
            HomeV2.Tile t = in.get(i);
            if (t.image == null || t.title == null || t.tmdbId == 0) continue;
            t.image = VersaNow.spec(t.tv ? "NEW SERIES" : "NEW FILM", t.image, "tmdb:" + t.tmdbId + ":" + t.tv, about.get(i), t.title);
            t.progress = -1;
            (t.tv ? series : films).add(t);
        }
        for (int i = 0; out.size() < MOST && (i < films.size() || i < series.size()); i++) {
            if (i < films.size()) out.add(films.get(i));
            if (i < series.size() && out.size() < MOST) out.add(series.get(i));
        }
        return out;
    }

    /** Pure: after every two games a channel, then a film or a series; those left over in turn at the end. */
    static List<HomeV2.Tile> mix(List<HomeV2.Tile> games, List<HomeV2.Tile> live, List<HomeV2.Tile> titles) {
        List<HomeV2.Tile> out = new ArrayList<>();
        int l = 0, f = 0;
        for (int i = 0; i < games.size() || l < live.size() || f < titles.size(); i++) {
            if (i < games.size()) out.add(games.get(i));
            if (i < games.size() && i % EVERY != EVERY - 1) continue;
            if (l < live.size()) out.add(live.get(l++));
            if (f < titles.size()) out.add(titles.get(f++));
        }
        return out;
    }

    static final String OPEN_TITLE = "com.homefield.tv.action.OPEN_TITLE";

    /** Versa TV on a film's or a series' page; false when this Versa TV has no such way in (yet). */
    static boolean openTitle(Context c, String name, String year, boolean tv, int tmdb) {
        Intent i = new Intent(OPEN_TITLE).setPackage(HomeV2.VERSA).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(EXTRA + "TITLE_NAME", name).putExtra(EXTRA + "TITLE_TV", tv).putExtra(EXTRA + "TITLE_TMDB", tmdb)
                .putExtra(EXTRA + "AT", System.currentTimeMillis());
        if (year != null) i.putExtra(EXTRA + "TITLE_YEAR", year);
        try {
            if (c.getPackageManager().queryIntentActivities(i, 0).isEmpty()) return false;
            c.startActivity(i);
        } catch (RuntimeException e) {
            return false;
        }
        GoalWatchService.onAppOpened(c, HomeV2.VERSA);
        return true;
    }

    /** Whether the Versa TV on this TV can be asked for a channel. */
    static boolean answers(Context c) {
        try {
            return !c.getPackageManager().queryIntentActivities(new Intent(ACTION).setPackage(HomeV2.VERSA), 0).isEmpty();
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Versa TV straight on the channel; false when it couldn't be asked. */
    static boolean open(Context c, String channel) {
        if (channel == null || channel.trim().isEmpty()) return false;
        // One connection on the family's account: the launcher's own live channel is let go first.
        LivePreviews.stopAll();
        try {
            c.startActivity(new Intent(ACTION).setPackage(HomeV2.VERSA).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra(EXTRA + "CHANNEL_NAME", channel.trim()).putExtra(EXTRA + "AT", System.currentTimeMillis()));
        } catch (ActivityNotFoundException | SecurityException e) {
            return false;
        }
        InStep.tuned(c, Collections.singletonList(channel.trim()));
        GoalWatchService.onAppOpened(c, HomeV2.VERSA);
        return true;
    }
}
