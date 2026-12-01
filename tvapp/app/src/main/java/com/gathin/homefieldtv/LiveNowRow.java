package com.gathin.homefieldtv;

import android.content.Context;

import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Guide;
import com.gathin.homefieldtv.engine.Library;
import com.gathin.homefieldtv.engine.LogoPack;
import com.gathin.homefieldtv.engine.Shelves;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Home's "Live now" row among the films and series (the family: "mix TV channels into the rows"): the channels with a
 * programme on now, their favourites first, then those watched lately, then the rest, up to MAX; each a card like a
 * title's, its programme's picture (the guide's, else the channel's logo on its colour), the channel's logo where a
 * title's logo goes, the programme's name, the channel, its time and the time left under the row, and how far through
 * it is as the card's bar. OK on one watches it (EditorialPage). Made again as the page is published, at most once a
 * minute (sooner when a programme's picture comes).
 */
final class LiveNowRow {
    private LiveNowRow() {}

    static final String ID = "live.now", TITLE = "Live now";
    static final int MAX = 15;
    static final long FRESH_MS = 60_000L;

    /** The row now (null: no channel has a programme on now), whenKnown run as a programme's picture comes. */
    static Editorial.Row make(Context c, Runnable whenKnown) {
        Library lib = Library.get(c);
        List<Channel> all = lib.all();
        if (all.isEmpty()) return null;
        Set<String> order = new LinkedHashSet<>(lib.favourites());
        for (Channel ch : lib.recent(null)) order.add(ch.key);
        for (Channel ch : all) {
            if (order.size() >= MAX * 4) break;
            order.add(ch.key);
        }
        long now = System.currentTimeMillis();
        List<Editorial.Card> cards = new ArrayList<>();
        for (String k : order) {
            if (cards.size() >= MAX) break;
            Channel ch = lib.byKey(k);
            Guide.Schedule s = ch == null ? null : lib.schedule(ch.key);
            int i = s == null ? -1 : s.at(now);
            if (i < 0) continue;
            cards.add(card(c, ch, s, i, now, whenKnown));
        }
        if (cards.isEmpty()) return null;
        Editorial.Row r = new Editorial.Row(ID, TITLE, cards, cards.size());
        r.from = now;
        return r;
    }

    /** Whether a row made at its from is still fresh at now. */
    static boolean fresh(Editorial.Row r, long now) {
        return r != null && r.from instanceof Long && now - (Long) r.from < FRESH_MS;
    }

    private static Editorial.Card card(Context c, Channel ch, Guide.Schedule s, int i, long now, Runnable whenKnown) {
        String pic = ProgrammePictures.get(c, ch, s, i, whenKnown);
        if (pic == null || pic.isEmpty()) pic = ProgrammePictures.ownPicture(ch);
        Editorial.Card card = new Editorial.Card(Shelves.Pick.NONE, pic, pic);
        card.channel = ch;
        card.name = s.title[i];
        card.shortName = card.name;
        card.genre = com.gathin.homefieldtv.prefs.ChannelEdits.name(ch);
        card.year = LiveText.span(s.start[i], s.stop[i]);
        card.length = InfoCard.minutes(Math.max(0, s.stop[i] - now)) + " left";
        card.story = s.desc[i];
        card.logo = LogoPack.url(ch);
        card.kicker = "LIVE";
        card.progress = LiveText.progress(now, s.start[i], s.stop[i]);
        return card;
    }
}
