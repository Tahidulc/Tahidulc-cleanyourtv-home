package com.gathin.homefieldtv;

import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.prefs.Kids;
import com.gathin.homefieldtv.prefs.Profiles;

/**
 * Going between profiles (prefs.Profiles), and the Kids profile's gate:
 *
 * <pre>
 *   atStart        a Kids profile in use opens Kids Home; several profiles (Ask at start on) open Who's watching?
 *   switchTo       a profile put in use: its own favourites, History and Continue watching; a Kids one opens Kids Home
 *   allows         while a Kids profile is in use only Kids Home, the PIN, an allowed channel full screen (its channel
 *                  list and picture settings over it) open; the guide, search, films' and series' pages, catch-up,
 *                  History and the rest don't. After the parents' PIN (leaving, or Settings), anything may until
 *                  Kids Home is back.
 *   settings / leave   Settings, or Who's watching?, from a Kids profile: after the parents' PIN every time
 * </pre>
 */
final class ProfileFlow {
    private ProfileFlow() {}

    /** Set by the parents' PIN from a Kids profile (Settings, leaving it): anything opens until Kids Home shows again. */
    static boolean parentHere;

    /** As the app starts (after Home is made): Kids Home for a Kids profile in use. */
    static void kidsAtStart(TvActivity tv) {
        if (!Profiles.kids(tv)) return;
        tv.enterKids();
        // Every category's answer worked out on the quiet thread once the start has settled (StartQuiet).
        com.gathin.homefieldtv.engine.StartQuiet.after(warm(tv));
    }

    private static Runnable warmKids;

    /** The Kids filter's work (Kids.warm), one Runnable so StartQuiet holds it once. */
    private static synchronized Runnable warm(TvActivity tv) {
        if (warmKids == null) {
            android.content.Context app = tv.getApplicationContext();
            warmKids = () -> Kids.warm(app, com.gathin.homefieldtv.engine.Library.get(app).groups());
        }
        return warmKids;
    }

    /** A fresh start asked for nothing of its own: Who's watching? when there are several profiles. True when it opened. */
    static boolean askAtStart(TvActivity tv) {
        if (!Profiles.asksAtStart(Profiles.all(tv).size(), Profiles.asks(tv), Profiles.kids(tv))) return false;
        tv.push(new WhosWatchingScreen(tv, true));
        return true;
    }

    /** Who's watching? from the tab bar's avatar or Settings: out of a Kids profile only after the parents' PIN. */
    static void choose(TvActivity tv) {
        if (Profiles.kids(tv) && !parentHere) {
            leave(tv);
            return;
        }
        tv.push(new WhosWatchingScreen(tv, false));
    }

    /** A profile put in use, from Who's watching? (atStart: then the screen General › Start on names opens too). */
    static void switchTo(TvActivity tv, Profiles.Profile p, boolean atStart) {
        boolean wasKids = Profiles.kids(tv);
        Profiles.use(tv, p.id);
        com.gathin.homefieldtv.sync.TvSync.changed();
        if (p.kids) {
            tv.enterKids();
            com.gathin.homefieldtv.engine.Exec.quiet(warm(tv));
            return;
        }
        if (wasKids) tv.leaveKids();
        tv.home();
        if (atStart && !Guard.underTest()) StartUp.open(tv);
    }

    /** Manage profiles: Settings › Profiles (adding: on its Add profile line). */
    static void manage(TvActivity tv, boolean adding) {
        tv.push(new SettingsScreen(tv, adding ? "profiles.add" : "profiles"));
    }

    // ---- the Kids profile's gate ------------------------------------------------------------------------------------

    /** Whether a screen may open now (anything, unless a Kids profile is in use: see the class's note). */
    static boolean allows(TvActivity tv, Screen s) {
        if (parentHere || !Profiles.kids(tv)) return true;
        // Home is the floor every screen sits on (made as the app starts, under Kids Home, and never shown from it).
        if (s instanceof HomeScreen && tv.top() == null) return true;
        if (s instanceof KidsHomeScreen || s instanceof PinScreen || s instanceof WhatsNewScreen) return true;
        if (s instanceof LiveScreen) {
            Channel c = ((LiveScreen) s).asked();
            return c == null || Kids.allows(tv, c);
        }
        return s instanceof ChannelListScreen || s instanceof PictureScreen;
    }

    /** A screen a Kids profile can't open: the guide asked for from the player (its key, or Back) is Kids Home instead. */
    static void refused(TvActivity tv, Screen s) {
        if (s instanceof GuideScreen && tv.top() instanceof LiveScreen) tv.home();
    }

    /** Settings from a Kids profile: after the parents' PIN, every time. */
    static boolean settings(TvActivity tv) {
        if (!Profiles.kids(tv) || parentHere) return false;
        PinScreen.parent(tv, "Settings are for grown-ups", () -> {
            parentHere = true;
            tv.push(new SettingsScreen(tv));
        });
        return true;
    }

    /** Leaving a Kids profile: after the parents' PIN, Who's watching? to choose another. */
    static void leave(TvActivity tv) {
        PinScreen.parent(tv, "To leave " + Profiles.active(tv).name, () -> {
            parentHere = true;
            tv.push(new WhosWatchingScreen(tv, false));
        });
    }
}
