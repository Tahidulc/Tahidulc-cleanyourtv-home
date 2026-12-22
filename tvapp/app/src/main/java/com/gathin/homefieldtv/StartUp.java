package com.gathin.homefieldtv;

import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Library;
import com.gathin.homefieldtv.prefs.General;

/**
 * Settings → General → Start on: the screen Homefield TV opens on. Last channel (as it comes): the channel watched last,
 * full screen with its card, when the app starts afresh (once the channels are read, a minute at most, and only while
 * nothing else was opened) and when the family comes back to it (opened again from the TV's Home, or after a while
 * away): never a channel behind the PIN lock, never a programme from catch-up or a film carried on (the live channel
 * instead). Films or TV shows: when it starts afresh.
 *
 * <p>The TV guide (the family: "if I have the option for the app to open on tv guide - it's not currently doing that.
 * Just make sure it's opening up straight away on the guide and it's fast"): the guide is the first page made when the
 * app starts afresh, Home left unbuilt under it (nothing of Home or of the films read or drawn before it: guideFirst;
 * Home is made out of sight once the guide has settled), and it is the guide again each time the family comes back to
 * the app (guideOnReturn, as Last channel's coming back), where it was left (GuideSpot).
 */
final class StartUp {
    private StartUp() {}

    /** Tests: the start's screen opened under Robolectric too (TvActivity skips it there otherwise). */
    static volatile boolean inTests;

    /**
     * Pure: whether a start makes the guide its first page, Home left unbuilt under it: a start afresh with Start on: TV
     * guide, not one that plays a channel first (the launcher's, the quick start's) nor one What's new comes up over.
     */
    static boolean guideFirst(boolean fresh, boolean channelFirst, boolean news, int start) {
        return fresh && !channelFirst && !news && start == General.START_GUIDE;
    }

    /**
     * Pure: coming back to Homefield TV (TvActivity.onResume) with Start on: TV guide, whether the guide opens: as
     * playOnReturn for the last channel (opened again from the TV's Home, or out of sight a while and not in one of its
     * own screens).
     */
    static boolean guideOnReturn(int start, boolean opened, long awayMs, boolean own) {
        if (start != General.START_GUIDE) return false;
        return opened || !own && awayMs >= AWAY_MS;
    }

    /** Come back with Start on: TV guide: the guide, every other page closed (it is what shows already: left as it is). True when it opened. */
    static boolean guideBack(TvActivity tv) {
        if (tv.top() instanceof GuideScreen) return false;
        tv.fromHome(new GuideScreen(tv, null));
        return tv.top() instanceof GuideScreen;
    }

    private static final long WAIT_MS = 60_000L;

    /**
     * Pure: whether a fresh start opens the screen Settings say (open): not when it was asked for something of its own
     * (a deep link: the launcher's channel, a film's or a Debrid card's details, a reminder's channel, an update), nor over
     * anything but Home.
     */
    static boolean atStart(boolean fresh, boolean askedForSomething, boolean homeOnTop) {
        return fresh && !askedForSomething && homeOnTop;
    }

    /**
     * Pure: whether Last channel plays it: the last thing watched was a live channel (a film or episode watched since:
     * Home, as before; when the channel was watched isn't known, it plays).
     */
    static boolean liveWasLast(long channelAt, long filmAt) {
        return channelAt <= 0 || filmAt <= channelAt;
    }

    /** When a film or episode was last watched (Continue watching's newest), 0 for none. */
    static long filmAt(android.content.Context c) {
        long at = 0;
        for (com.gathin.homefieldtv.engine.Resume.Point p : com.gathin.homefieldtv.engine.Resume.all(c)) at = Math.max(at, p.at);
        return at;
    }

    /** Over Home, just made: the screen Settings say. */
    static void open(TvActivity tv) {
        switch (General.start(tv)) {
            case General.START_LIVE:
                // The last thing watched a film or an episode: Home, as before.
                if (liveWasLast(Library.get(tv).lastChannelAt(), filmAt(tv))) live(tv);
                break;
            case General.START_GUIDE:
                tv.openGuide(null);
                break;
            case General.START_FILMS:
                tv.openBrowse(false);
                break;
            case General.START_SHOWS:
                tv.openBrowse(true);
                break;
            default:
                break;
        }
    }

    /** How long away counts as coming back when the app wasn't opened again from the TV's Home (via Recents, the TV waking). */
    static final long AWAY_MS = 2 * 60_000L;

    /**
     * Coming back to Homefield TV (TvActivity.onResume): whether the last channel should play now. opened: the app was
     * opened again from the TV's Home (its launcher's intent); awayMs: how long it was out of sight; own: it was away in one
     * of its own screens (a film, Android's installer or file chooser, voice search), which it goes back to.
     */
    static boolean playOnReturn(int start, boolean opened, long awayMs, boolean own) {
        if (start != General.START_LIVE) return false;
        return opened || !own && awayMs >= AWAY_MS;
    }

    /** Come back: the last channel full screen with its card (none, locked or hidden: the screen it was on). True when it plays. */
    static boolean cameBack(TvActivity tv) {
        Library lib = Library.get(tv);
        Channel c = lib.ready() ? tv.channelToPlay() : null;
        if (c == null) return false;
        tv.watch(c);
        return true;
    }

    /** The last channel full screen, now or once the channels are in, while Home is still all there is. */
    private static void live(TvActivity tv) {
        Library lib = Library.get(tv);
        if (lib.ready() && tv.channelToPlay() != null) {
            tv.watch(tv.channelToPlay());
            return;
        }
        long until = System.currentTimeMillis() + WAIT_MS;
        Runnable[] once = new Runnable[1];
        once[0] = () -> {
            Channel c = lib.ready() ? tv.channelToPlay() : null;
            if (c == null && System.currentTimeMillis() < until) return;
            lib.removeListener(once[0]);
            if (c != null && !tv.isFinishing() && tv.top() instanceof HomeScreen) tv.watch(c);
        };
        lib.addListener("StartUp", once[0]);
    }
}
