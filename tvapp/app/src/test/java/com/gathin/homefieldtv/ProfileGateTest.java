package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;

import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.MadeUpChannels;
import com.gathin.homefieldtv.prefs.Kids;
import com.gathin.homefieldtv.prefs.Parental;
import com.gathin.homefieldtv.prefs.Profiles;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.time.Duration;
import java.util.List;

/**
 * The Kids profile's gate, on the real screens: it starts on Kids Home; the guide, search and a channel it doesn't allow
 * don't open; Settings and leaving ask for the parents' PIN every time (a wrong one opens nothing); after it, Who's
 * watching? to choose another. Who's watching? opens at start only with several profiles. Invented channels.
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class ProfileGateTest {
    private static final String[] FILES = {"profiles", "parental", "live_tv", "history", "resume", "my_list"};
    private Context app;
    private List<Channel> ch;
    private ActivityController<TvActivity> tv;

    @Before public void setUp() {
        Exec.inline = true;
        app = RuntimeEnvironment.getApplication();
        clear();
        ch = MadeUpChannels.load(app);
    }

    @After public void after() {
        if (tv != null) tv.pause().stop().destroy();
        tv = null;
        MadeUpChannels.unload(app);
        clear();
        Exec.inline = false;
    }

    private void clear() {
        for (String f : FILES) app.getSharedPreferences(f, Context.MODE_PRIVATE).edit().clear().commit();
        Profiles.forget();
        Kids.forget();
        Parental.forget();
        ProfileFlow.parentHere = false;
    }

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400));
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static void press(TvActivity a, int code) {
        long t = SystemClock.uptimeMillis();
        a.dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0));
        a.dispatchKeyEvent(new KeyEvent(t, t + 40, KeyEvent.ACTION_UP, code, 0));
        idle();
    }

    private static void type(TvActivity a, String pin) {
        for (char d : pin.toCharArray()) press(a, KeyEvent.KEYCODE_0 + (d - '0'));
        idle();
    }

    /** A Kids profile in use (the parents' PIN 2468) that allows the made-up "Entertainment" channels only. */
    private Profiles.Profile kidsInUse() {
        Parental.setPin(app, "2468");
        Parental.relock();
        Profiles.Profile k = Profiles.add(app, "Kids", 3, Profiles.KITE, true);
        Kids.setGroup(app, k.id, "Entertainment", true);
        Profiles.use(app, k.id);
        return k;
    }

    private static String stack(TvActivity a) {
        try {
            java.lang.reflect.Field f = TvActivity.class.getDeclaredField("stack");
            f.setAccessible(true);
            return String.valueOf(f.get(a));
        } catch (ReflectiveOperationException e) {
            return String.valueOf(a.top());
        }
    }

    private TvActivity start() {
        tv = Robolectric.buildActivity(TvActivity.class).setup();
        idle();
        return tv.get();
    }

    @Test public void oneProfileStartsAsBefore() {
        TvActivity a = start();
        assertTrue(String.valueOf(a.top()), a.top() instanceof HomeScreen);
    }

    @Test public void severalProfilesAskWhosWatchingUnlessSwitchedOff() {
        Profiles.add(app, "Sam", 0, Profiles.LETTER, false);
        TvActivity a = start();
        assertTrue(String.valueOf(a.top()), a.top() instanceof WhosWatchingScreen);
        // Right to Sam, OK: Sam's in use, and Home.
        press(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        assertEquals("Sam", Profiles.active(app).name);
        assertTrue(String.valueOf(a.top()), a.top() instanceof HomeScreen);
        tv.pause().stop().destroy();
        // The setting off: the last profile, straight to Home.
        Profiles.setAsks(app, false);
        a = start();
        assertTrue(String.valueOf(a.top()), a.top() instanceof HomeScreen);
        assertEquals("Sam", Profiles.active(app).name);
    }

    @Test public void aKidsProfileStartsOnKidsHomeAndOpensOnlyWhatItAllows() {
        kidsInUse();
        TvActivity a = start();
        assertTrue(a.top() instanceof KidsHomeScreen);
        Screen kids = a.top();
        // The guide, search, films and Settings' own screen don't open from it.
        a.push(new GuideScreen(a, null));
        assertSame(kids, a.top());
        a.push(new BrowseScreen(a, false));
        assertSame(kids, a.top());
        assertFalse(ProfileFlow.allows(a, new GuideScreen(a, null)));
        // A channel it allows plays; one it doesn't, never.
        Channel news = ch.get(6), allowed = ch.get(0);
        assertFalse(Kids.allows(app, news));
        assertTrue(Kids.allows(app, allowed));
        a.push(new LiveScreen(a, news));
        assertSame(kids, a.top());
        // Back on Kids Home stays on it (it never leaves the profile).
        press(a, KeyEvent.KEYCODE_BACK);
        assertSame(kids, a.top());
        assertTrue(Profiles.kids(app));
    }

    @Test public void settingsAndLeavingNeedTheParentsPinEveryTime() {
        kidsInUse();
        TvActivity a = start();
        Screen kids = a.top();
        assertTrue(kids instanceof KidsHomeScreen);
        // Settings: the PIN's pad; a wrong PIN opens nothing.
        a.openSettings();
        idle();
        assertTrue(a.top() instanceof PinScreen);
        type(a, "1111");
        assertTrue(a.top() instanceof PinScreen);
        press(a, KeyEvent.KEYCODE_BACK);
        assertSame(kids, a.top());
        // The right one: Settings, over Kids Home.
        a.openSettings();
        idle();
        type(a, "2468");
        assertTrue(a.top() instanceof SettingsScreen);
        // Back to Kids Home: the PIN is asked again next time.
        while (!(a.top() instanceof KidsHomeScreen)) press(a, KeyEvent.KEYCODE_BACK);
        assertFalse(ProfileFlow.parentHere);
        a.openSettings();
        idle();
        assertTrue(a.top() instanceof PinScreen);
        press(a, KeyEvent.KEYCODE_BACK);
        assertSame(kids, a.top());
        // Leaving: the PIN, then Who's watching?; the family's profile chosen, Home.
        ProfileFlow.leave(a);
        idle();
        assertTrue(a.top() instanceof PinScreen);
        type(a, "2468");
        assertTrue(String.valueOf(a.top()), a.top() instanceof WhosWatchingScreen);
        press(a, KeyEvent.KEYCODE_DPAD_LEFT);
        press(a, KeyEvent.KEYCODE_DPAD_LEFT);
        assertEquals(stack(a), 0, ((WhosWatchingScreen) a.top()).at());
        String before = stack(a);
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        assertEquals(Profiles.DEFAULT, Profiles.activeId(app));
        assertTrue(before + " → " + stack(a), a.top() instanceof HomeScreen);
        assertTrue(stack(a), a.top() instanceof HomeScreen);
        // Nothing of the Kids profile's gate is left.
        a.push(new GuideScreen(a, null));
        assertTrue(a.top() instanceof GuideScreen);
    }

    @Test public void noPinNoKidsGateNeeded() {
        // PinScreen.parent with no PIN set goes straight on (Settings › Profiles asks for one before a Kids profile).
        TvActivity a = start();
        boolean[] went = {false};
        PinScreen.parent(a, "test", () -> went[0] = true);
        assertTrue(went[0]);
        Parental.setPin(app, "1357");
        went[0] = false;
        PinScreen.parent(a, "test", () -> went[0] = true);
        idle();
        assertFalse(went[0]);
        assertTrue(a.top() instanceof PinScreen);
        type(a, "1357");
        assertTrue(went[0]);
    }

    @Test public void kidsHomeHasOnlyKidsFilmsAndSeries() {
        com.gathin.homefieldtv.engine.EditorialData.freshCatalog();
        com.gathin.homefieldtv.engine.Sources.put(app, "p0", "Riverside", new com.gathin.homefieldtv.engine.Source(
                com.gathin.homefieldtv.engine.Source.XTREAM, null, null, "http://provider.example:8080", "family", "test"));
        java.util.List<String> rows = new java.util.ArrayList<>();
        long added = System.currentTimeMillis();
        rows.add("c\tm\t1\tKids Movies");
        rows.add("c\tm\t2\tThrillers");
        rows.add("c\ts\t3\tCartoons");
        rows.add("c\ts\t4\tCrime Series");
        rows.add("m\t1\tPaper Kite Summer (2021)\t1\t\t7.1\t" + added + "\tmkv\t2021\t\t\t");
        rows.add("m\t2\tNight Shift (2023)\t2\t\t6.9\t" + added + "\tmkv\t2023\t\t\t");
        rows.add("s\t10\tRocket Garden\t3\t\t7.5\t" + added + "\t2022\t\t");
        rows.add("s\t11\tCold Harbour\t4\t\t7.9\t" + added + "\t2020\t\t");
        com.gathin.homefieldtv.engine.Catalog cat = com.gathin.homefieldtv.engine.Catalog.get(app);
        cat.useForPreview(rows, new java.util.HashMap<>());
        Profiles.Profile k = Profiles.add(app, "Kids", 3, Profiles.KITE, true);
        Kids.Rules r = Kids.rulesOf(app, k.id);
        List<KidsHomeScreen.Tile> films = KidsHomeScreen.titles(cat, false, r), shows = KidsHomeScreen.titles(cat, true, r);
        assertEquals(1, films.size());
        assertTrue(films.get(0).name, films.get(0).name.startsWith("Paper Kite Summer"));
        assertEquals(1, shows.size());
        assertTrue(shows.get(0).name, shows.get(0).name.startsWith("Rocket Garden"));
        // Thrillers allowed by the parents: its film joins.
        Kids.setGroup(app, k.id, "Thrillers", true);
        assertEquals(2, KidsHomeScreen.titles(cat, false, Kids.rulesOf(app, k.id)).size());
        // An ordinary profile has no Kids Home rows.
        assertTrue(KidsHomeScreen.titles(cat, false, null).isEmpty());
        com.gathin.homefieldtv.engine.EditorialData.freshCatalog();
    }

    @Test public void settingsPagesForProfiles() {
        assertEquals(3, ProfileSettings.idOf("profiles.p3"));
        assertEquals(3, ProfileSettings.idOf("profiles.p3.allowed"));
        assertEquals(12, ProfileSettings.idOf("kidsch:12|Kids & Family. HD"));
        assertEquals(4, ProfileSettings.idOf("pr.colour:4"));
        assertEquals(-1, ProfileSettings.idOf("pr.addcolour"));
        assertEquals("Kids & Family. HD", ProfileSettings.groupOf("kidsch:12|Kids & Family. HD"));
        assertEquals("profiles.add", ProfileSettings.pageOfKey("pr.addicon"));
        assertEquals("profiles.p2", ProfileSettings.pageOfKey("pr.icon:2"));
        assertEquals(java.util.Arrays.asList("profiles", "profiles.p12", "profiles.p12.allowed", "kidsch:12|Kids. HD"),
                SettingsScreen.chain("kidsch:12|Kids. HD"));
        assertEquals(java.util.Arrays.asList("profiles", "profiles.p2", "pick:pr.icon:2"), SettingsScreen.chain("pick:pr.icon:2"));
        assertEquals("In use  ·  Kids", ProfileSettings.about(new Profiles.Profile(2, "Kids", 0, "", true), 2));
        assertEquals("", ProfileSettings.about(new Profiles.Profile(1, "Sam", 0, "", false), 0));
    }
}
