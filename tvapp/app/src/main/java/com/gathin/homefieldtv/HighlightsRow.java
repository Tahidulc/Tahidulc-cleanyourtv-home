package com.gathin.homefieldtv;

import android.content.Context;

import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.History;
import com.gathin.homefieldtv.engine.Shelves;
import com.gathin.homefieldtv.sports.Espn;
import com.gathin.homefieldtv.sports.Game;
import com.gathin.homefieldtv.sports.Highlights;
import com.gathin.homefieldtv.sync.SyncItems;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Home's "Today's goals & highlights" (Editorial): once games are over today, a row of their clips from ESPN's free
 * summaries (sports.Highlights), each card the clip's still with NEW (over in the last three hours) or FT, the score
 * between the clubs' crests and the clip's length; and a full-time card at the front of the carousel for the most
 * relevant game (a club starred on the family's phone, else a game watched today, else the first competition's latest),
 * its button playing its highlights. OK plays a clip in the app's own player (VodActivity's clip). With no game over, or
 * none with a clip, there is no row and no card. EditorialPage asks for them after StartQuiet lets go, on the quiet
 * thread, and again every AGAIN_MS while Home is open.
 */
final class HighlightsRow {
    private HighlightsRow() {}

    static final String ID = "highlights.today", TITLE = "Today's goals & highlights";
    /** How long the games read are shown before they are read again (a game over since, a clip published since). */
    static final long AGAIN_MS = 10 * 60_000L;

    /** Previews and tests: the games as if read (null: ESPN asked, never while Exec.inline). */
    static volatile List<Highlights.Match> preview;

    /** The clubs starred on the family's phones (the sync's "clubs" item: ESPN's team ids); empty for none. */
    static Set<String> starred(Context c) {
        Set<String> out = new LinkedHashSet<>();
        try {
            JSONObject d = SyncItems.get(c, "clubs", "starred");
            JSONArray a = d == null ? null : d.optJSONArray("teams");
            for (int i = 0; a != null && i < a.length(); i++) {
                String id = a.optString(i);
                if (!id.isEmpty()) out.add(id);
            }
        } catch (RuntimeException ignored) {
            // none
        }
        return out;
    }

    /** The programmes watched today on this TV (History), their titles: a game among them is the one watched. */
    static List<String> watchedToday(Context c, long now) {
        List<String> out = new ArrayList<>();
        long from = LocalDate.now(ZoneId.systemDefault()).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
        for (History.Entry e : History.list(c, now)) if (e.at >= from && !e.title.isEmpty()) out.add(e.title);
        return out;
    }

    /** Today's games over with clips: off the main thread (the quiet thread). Never the network in a preview. */
    static List<Highlights.Match> read(Context c) {
        List<Highlights.Match> p = preview;
        if (p != null) return p;
        if (Exec.inline) return new ArrayList<>();
        long now = System.currentTimeMillis();
        return Highlights.read(starred(c), watchedToday(c, now));
    }

    /** The row (null: no game with a clip). */
    static Editorial.Row row(List<Highlights.Match> matches, long now) {
        if (matches == null || matches.isEmpty()) return null;
        List<Editorial.Card> cards = new ArrayList<>();
        for (Highlights.Match m : matches) {
            Editorial.Card card = card(m, now);
            if (card != null) cards.add(card);
        }
        if (cards.isEmpty()) return null;
        Editorial.Row r = new Editorial.Row(ID, TITLE, cards, cards.size());
        r.note = cards.size() == 1 ? "1 game" : cards.size() + " games";
        r.from = matches;
        return r;
    }

    /** A game's card: its first clip's still (none: no card), NEW or FT, the score with the crests, the clip's length. */
    static Editorial.Card card(Highlights.Match m, long now) {
        Highlights.Clip clip = m.first();
        if (clip == null || clip.url.isEmpty()) return null;
        Game g = m.game;
        Editorial.Card c = new Editorial.Card(Shelves.Pick.NONE, clip.still, clip.still);
        c.name = m.line();
        c.badge = Highlights.fresh(g, now) ? "NEW" : "FT";
        c.badgePlay = true;
        c.time = Highlights.length(clip.seconds);
        c.scoreLine = g.score();
        c.homeCrest = g.homeLogo == null ? "" : g.homeLogo;
        c.awayCrest = g.awayLogo == null ? "" : g.awayLogo;
        c.year = "FT";
        c.genre = league(g);
        c.length = what(clip);
        c.story = !clip.description.isEmpty() ? clip.description : clip.headline;
        c.clip = clip;
        return c;
    }

    /** The full-time card at the front of the carousel, for the most relevant game (null: none). */
    static Editorial.Card banner(List<Highlights.Match> matches, long now) {
        if (matches == null || matches.isEmpty()) return null;
        Highlights.Match m = matches.get(0);
        Highlights.Clip clip = m.first();
        if (clip == null || clip.url.isEmpty()) return null;
        Editorial.Card c = new Editorial.Card(Shelves.Pick.NONE, clip.still, clip.still);
        c.name = m.line();
        c.kicker = ("Full time · " + league(m.game)).toUpperCase(Locale.UK);
        c.year = "FT";
        c.genre = league(m.game);
        c.length = what(clip);
        c.story = !clip.description.isEmpty() ? clip.description : clip.headline;
        String mins = Highlights.minutes(clip.seconds);
        c.button = mins.isEmpty() ? "Play highlights" : "Play highlights · " + mins;
        c.buttonIcon = Icons07.PLAY;
        c.clip = clip;
        return c;
    }

    private static String league(Game g) {
        String n = g.leagueName == null || g.leagueName.isEmpty() ? (g.slug == null ? "" : Espn.name(g.slug)) : g.leagueName;
        return n == null ? "" : n;
    }

    /** What a clip is, under its card: "Highlights", "Goals", else "Reaction". */
    static String what(Highlights.Clip c) {
        String h = (c.headline + " " + c.description).toLowerCase(Locale.ROOT);
        if (h.contains("highlight")) return "Highlights";
        if (h.contains("goal")) return "Goals";
        return "Reaction";
    }
}
