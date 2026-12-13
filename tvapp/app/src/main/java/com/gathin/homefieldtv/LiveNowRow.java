package com.gathin.homefieldtv;

import android.content.Context;

import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Guide;
import com.gathin.homefieldtv.engine.History;
import com.gathin.homefieldtv.engine.Library;
import com.gathin.homefieldtv.engine.LogoPack;
import com.gathin.homefieldtv.engine.OnNowRank;
import com.gathin.homefieldtv.engine.Shelves;
import com.gathin.homefieldtv.prefs.ChannelEdits;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Home's "What's on now" row among the films and series (the family: "mix TV channels into the rows"): what is live now
 * on the channels the family watches most, ranked by how long each was watched lately (History, the most recent
 * counting most: OnNowRank), a favourite counting a little more, then the other favourites, the channels watched last
 * and the rest, up to MAX; each a card like a title's, its programme's picture (the guide's, else the channel's logo on
 * its colour), the channel's logo on its top left and LIVE on its top right, how far through the programme is as the
 * card's bar, the programme's name, the channel, its time and the time left under the row. OK on one watches it
 * (EditorialPage). The ranking (History read, the guide looked through) is done off the main thread (pick); the cards
 * are made on it (row: the programmes' pictures as far as they are known), again as a picture comes, each minute for
 * the bars, and as soon as one of its programmes ends (fresh).
 */
final class LiveNowRow {
    private LiveNowRow() {}

    static final String ID = "live.now", TITLE = "What's on now", NOTE = "On the channels you watch most";
    static final int MAX = 15;
    static final long FRESH_MS = 60_000L;

    /** A channel's programme on now: the channel, its guide and the programme's place in it. */
    static final class On {
        final Channel ch;
        final Guide.Schedule s;
        final int i;

        On(Channel ch, Guide.Schedule s, int i) {
            this.ch = ch;
            this.s = s;
            this.i = i;
        }
    }

    /** The row now (null: no channel has a programme on now), at once; whenKnown runs as a programme's picture comes. */
    static Editorial.Row make(Context c, Runnable whenKnown) {
        long now = System.currentTimeMillis();
        return row(c, pick(c, now), now, whenKnown);
    }

    /**
     * Off the main thread: the channels with a programme on now in the row's order (OnNowRank, then the rest), MAX at
     * most, one card a channel.
     */
    static List<On> pick(Context c, long now) {
        List<On> out = new ArrayList<>();
        Library lib = Library.get(c);
        List<Channel> all = lib.all();
        if (all.isEmpty()) return out;
        List<String> recent = new ArrayList<>();
        for (Channel ch : lib.recent(null)) recent.add(ch.key);
        Set<String> order = new LinkedHashSet<>(OnNowRank.rank(History.list(c, now), lib.favourites(), recent, now));
        for (Channel ch : all) {
            if (order.size() >= MAX * 4) break;
            order.add(ch.key);
        }
        Set<String> once = new LinkedHashSet<>();
        for (String k : order) {
            if (out.size() >= MAX) break;
            Channel ch = lib.byKey(k);
            if (ch == null || ChannelEdits.hidden(ch.key) || !once.add(ch.key)) continue;
            Guide.Schedule s = lib.schedule(ch.key);
            int i = s == null ? -1 : s.at(now);
            if (i >= 0) out.add(new On(ch, s, i));
        }
        return out;
    }

    /** On the main thread: the row of picks at now (null for none), whenKnown run as a programme's picture comes. */
    static Editorial.Row row(Context c, List<On> picks, long now, Runnable whenKnown) {
        if (picks == null || picks.isEmpty()) return null;
        List<Editorial.Card> cards = new ArrayList<>();
        long until = Long.MAX_VALUE;
        for (On o : picks) {
            // A programme over since they were picked: left for the next pick (made again once fresh() says so).
            if (o.s.stop[o.i] <= now) continue;
            until = Math.min(until, o.s.stop[o.i]);
            cards.add(card(c, o.ch, o.s, o.i, now, whenKnown));
        }
        if (cards.isEmpty()) return null;
        Editorial.Row r = new Editorial.Row(ID, TITLE, cards, cards.size());
        r.note = NOTE;
        r.from = new long[]{now, until};
        return r;
    }

    /** Whether a row made at its from is still fresh at now: under a minute old, and none of its programmes over. */
    static boolean fresh(Editorial.Row r, long now) {
        if (r == null || !(r.from instanceof long[])) return false;
        long[] f = (long[]) r.from;
        return now - f[0] < FRESH_MS && now < f[1];
    }

    private static Editorial.Card card(Context c, Channel ch, Guide.Schedule s, int i, long now, Runnable whenKnown) {
        String pic = ProgrammePictures.get(c, ch, s, i, whenKnown);
        if (pic == null || pic.isEmpty()) pic = ProgrammePictures.ownPicture(ch);
        Editorial.Card card = new Editorial.Card(Shelves.Pick.NONE, pic, pic);
        card.channel = ch;
        card.name = s.title[i];
        card.shortName = card.name;
        card.genre = ChannelEdits.name(ch);
        card.year = LiveText.span(s.start[i], s.stop[i]);
        card.length = InfoCard.minutes(Math.max(0, s.stop[i] - now)) + " left";
        card.story = s.desc == null || s.desc[i] == null ? "" : s.desc[i];
        // The channel's logo on the card's corner (the guide's: a new one, or the playlist's); the programme's name as
        // the wide card's lettering.
        String logo = LogoPack.url(ch);
        card.cornerLogo = logo == null ? "" : logo;
        card.corner = "LIVE";
        card.cornerLive = true;
        card.kicker = "LIVE";
        card.progress = LiveText.progress(now, s.start[i], s.stop[i]);
        return card;
    }
}
