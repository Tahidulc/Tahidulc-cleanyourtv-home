package com.gathin.homefieldtv;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Library;
import com.gathin.homefieldtv.engine.PlayRequest;
import com.gathin.homefieldtv.engine.Sources;
import com.gathin.homefieldtv.prefs.General;
import com.gathin.homefieldtv.prefs.Parental;
import com.gathin.homefieldtv.prefs.Profiles;
import com.gathin.homefieldtv.prefs.Shown;

/**
 * The last channel's picture first, as TiviMate does (Settings › General › Start on: Last channel): the stream that
 * played last is kept as it is tuned to (LiveTv.play: the channel's name, group and logo, and the address of the version
 * that started), so a fresh start plays it at once, before the channels, the guide or the catalogue are read (the
 * Streamer: 14 s to the first picture with 27,000 channels, the player made only once they were in). Once they are,
 * TvActivity checks it quietly: the same channel and stream, nothing restarts; changed in the playlist, the new stream;
 * gone, the channel Start on would have played (or Home).
 *
 * <p>Kept only in the app's own private settings, as the playlists themselves are (the address holds the login): never
 * logged. Never for a channel behind the PIN, a Kids profile, nor any start that asked for something of its own (the
 * launcher's channel, a reminder, a cast, a film's details), Who's watching?, or What's new: those start as before.
 */
final class QuickStart {
    private QuickStart() {}

    static final String PREFS = "quick_start";
    private static final String KEY = "key", NAME = "name", GROUP = "group", LOGO = "logo", URL = "url", TVG = "tvg", AGENT = "agent",
            REFERRER = "referrer", NUMBER = "number", CATCHUP = "catchup", CATCHUP_SOURCE = "catchupSource", DAYS = "days", ZONE = "zone",
            PROFILE = "profile", LOCKED = "locked";

    /** Tests: the quick start tried under Robolectric too (TvActivity skips it there otherwise, as it does StartUp). */
    static volatile boolean inTests;

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /**
     * A channel tuned to live (LiveTv.play): its row and the version that starts (stream) kept for the next start, in
     * this profile; a locked channel or a Kids profile keeps nothing (the next start then waits for the channels as before).
     */
    static void remember(Context c, Channel row, Channel stream) {
        if (row == null) return;
        if (stream == null) stream = row;
        boolean locked = Parental.locked(c, row) || Parental.locked(c, stream);
        if (Profiles.kids(c) || locked) {
            forget(c);
            return;
        }
        prefs(c).edit().putString(KEY, row.key).putString(NAME, row.name).putString(GROUP, row.group).putString(LOGO, row.logo)
                .putString(URL, stream.url).putString(TVG, row.tvgId).putString(AGENT, stream.userAgent).putString(REFERRER, stream.referrer)
                .putInt(NUMBER, row.number).putString(CATCHUP, row.catchup).putString(CATCHUP_SOURCE, row.catchupSource)
                .putInt(DAYS, row.archiveDays).putString(ZONE, row.zone).putInt(PROFILE, Profiles.activeId(c)).putBoolean(LOCKED, false)
                .apply();
    }

    static void forget(Context c) {
        if (prefs(c).contains(KEY)) prefs(c).edit().clear().apply();
    }

    /** What was kept: the channel as it starts (its row's key and facts, the stream's address), with its profile. */
    static final class Kept {
        final Channel channel;
        final int profile;
        final boolean locked;

        Kept(Channel channel, int profile, boolean locked) {
            this.channel = channel;
            this.profile = profile;
            this.locked = locked;
        }
    }

    /** The channel kept, or null for none (or one kept broken). */
    static Kept kept(Context c) {
        SharedPreferences p = prefs(c);
        String key = p.getString(KEY, null), url = p.getString(URL, null);
        if (key == null || key.isEmpty() || url == null || url.isEmpty()) return null;
        Channel ch = new Channel(key, p.getString(NAME, ""), p.getString(GROUP, ""), p.getString(LOGO, ""), url, p.getString(TVG, ""),
                p.getString(AGENT, ""), p.getString(REFERRER, ""), p.getInt(NUMBER, 0), p.getString(CATCHUP, ""),
                p.getString(CATCHUP_SOURCE, ""), p.getInt(DAYS, 0), p.getString(ZONE, ""));
        return new Kept(ch, p.getInt(PROFILE, -1), p.getBoolean(LOCKED, true));
    }

    /**
     * Pure: whether a start plays the kept channel at once. fresh: a start afresh (StartUp.atStart's); deepLink: it was
     * asked for something of its own; start: General's Start on; liveWasLast: no film or episode watched since; kids: a
     * Kids profile in use; asksWho: Who's watching? opens; news: What's new opens; then what is kept: for this profile,
     * the channel tuned to last (Library's), its playlist still in use, not locked when kept nor now, and not hidden now
     * (its category, the channel itself, Kids' rules).
     */
    static boolean plays(boolean fresh, boolean deepLink, int start, boolean liveWasLast, boolean kids, boolean asksWho, boolean news,
                         boolean keptForProfile, boolean keptIsLast, boolean playlistInUse, boolean lockedThen, boolean lockedNow,
                         boolean listedNow) {
        if (!fresh || deepLink || start != General.START_LIVE || !liveWasLast || kids || asksWho || news) return false;
        return keptForProfile && keptIsLast && playlistInUse && !lockedThen && !lockedNow && listedNow;
    }

    /** Whether an intent asks for something of its own (TvActivity's handlers: the launcher's channel, a cast, a reminder, a film). */
    static boolean deepLink(Intent i) {
        if (i == null) return false;
        if (PlayRequest.ACTION.equals(i.getAction())) return true;
        return i.hasExtra(Cast.EXTRA_KEY) || i.hasExtra(Cast.EXTRA_STOP) || i.hasExtra(ReminderCard.EXTRA_KEY)
                || i.hasExtra(ReminderCard.EXTRA_GAME) || i.hasExtra(VodActivity.DETAILS);
    }

    /**
     * The channel a start plays at once (TvActivity.onCreate, before anything else is read), or null to start as before.
     * Only settings and this small kept line are read: never the channels, the guide or the catalogue.
     */
    static Channel atStart(Context c, Intent i, boolean fresh, boolean news) {
        if (!fresh || deepLink(i) || General.start(c) != General.START_LIVE) return null;
        Kept k = kept(c);
        if (k == null) return null;
        Library lib = Library.get(c);
        boolean kids = Profiles.kids(c);
        boolean asks = Profiles.asksAtStart(Profiles.all(c).size(), Profiles.asks(c), kids);
        boolean inUse = false;
        String playlist = Library.playlistOf(k.channel.key);
        for (Sources.Entry e : Sources.inUse(c)) inUse |= e.id.equals(playlist);
        boolean ok = plays(true, false, General.START_LIVE, StartUp.liveWasLast(lib.lastChannelAt(), StartUp.filmAt(c)), kids, asks,
                news, k.profile == Profiles.activeId(c), k.channel.key.equals(lib.lastKey()), inUse, k.locked,
                Parental.locked(c, k.channel), Shown.listed(c, k.channel));
        return ok ? k.channel : null;
    }

    /** Pure: whether two copies of a channel play the very same stream (address, user agent, referrer). */
    static boolean sameStream(Channel a, Channel b) {
        return a != null && b != null && a.url.equals(b.url) && a.userAgent.equals(b.userAgent) && a.referrer.equals(b.referrer);
    }
}
