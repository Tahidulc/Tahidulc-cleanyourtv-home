package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.content.Intent;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;

import com.gathin.homefieldtv.engine.Catalog;
import com.gathin.homefieldtv.engine.Chapters;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.Resume;
import com.gathin.homefieldtv.engine.SkipDb;
import com.gathin.homefieldtv.engine.SkipLearn;
import com.gathin.homefieldtv.engine.SkipTimes;
import com.gathin.homefieldtv.engine.Source;
import com.gathin.homefieldtv.engine.Sources;
import com.gathin.homefieldtv.prefs.OtherPrefs;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Skip Intro, Skip Recap and Skip Credits in the film player, on a made-up series of four episodes and a film: the
 * button as playback goes into a part, the remote on it (OK skips, Back puts it away), gone at the part's end or after
 * ten seconds untouched, back when the family moves back into it; never while the overlay has the remote; skipping by
 * itself when Settings say so; Skip Credits playing the next episode, ending a film (watched) or a series' last episode;
 * the file's own chapters read only from TorBox's copy, never by a second connection to a playlist's; and the season's
 * intro learned from the family's jumps. Nothing fetched.
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class SkipButtonsTest {
    private static final String FILM = "p0|m|101", SERIES = "p0|s|201";
    private static final long EP = 45 * 60_000L;
    private Context app;
    private Object catalogueWas;
    private SkipTimes.Opener openerWas;
    private SkipDb.Http httpWas;
    private final List<String> opened = new ArrayList<>(), asked = new ArrayList<>();

    private static java.lang.reflect.Field catalogue() throws Exception {
        java.lang.reflect.Field f = Catalog.class.getDeclaredField("instance");
        f.setAccessible(true);
        return f;
    }

    @Before public void setUp() throws Exception {
        Exec.inline = true;
        app = RuntimeEnvironment.getApplication();
        catalogueWas = catalogue().get(null);
        catalogue().set(null, null);
        Sources.clear(app);
        Sources.put(app, "p0", "Home", new Source(Source.XTREAM, null, null, "http://provider.example:8080", "made-up", "made-up"));
        long now = System.currentTimeMillis();
        List<String> rows = new ArrayList<>();
        rows.add("c\tm\t1\tFilms");
        rows.add("c\ts\t1\tDrama");
        rows.add("m\t101\tGlass Harbour (2024) 4K\t1\t\t7.8\t" + now + "\tmkv\t2024\t\t\t");
        rows.add("s\t201\tThe Quiet Coast\t1\t\t8.1\t" + now / 1000 + "\t2022\tA made-up series by the sea.\t");
        Map<String, Catalog.Details> pages = new HashMap<>();
        pages.put(FILM, Catalog.previewDetails("A made-up story of a harbour.", "Drama", "", "", "2024-03-01", "", "7.8", "15", 125, null));
        String[][] eps = {{"e1", "1", "1", "Arrival", "", "", "45"}, {"e2", "1", "2", "The Lamp", "", "", "45"},
                {"e3", "1", "3", "Fog", "", "", "45"}, {"e4", "1", "4", "Tides", "", "", "45"}};
        pages.put(SERIES, Catalog.previewDetails("A made-up series by the sea.", "Drama", "", "", "2022", "", "8.1", "12", 0, eps));
        Catalog.get(app).useForPreview(rows, pages);
        Resume.clear(app);
        SkipLearn.forget(app);
        OtherPrefs.setAutoplayNext(app, true);
        OtherPrefs.setSkip(app, 1);
        OtherPrefs.setSkipIntros(app, false);
        OtherPrefs.setSkipRecaps(app, false);
        VodActivity.previewDur = EP;
        VodActivity.previewPos = 30_000L;
        VodActivity.previewPlaying = true;
        openerWas = SkipTimes.opener;
        httpWas = SkipDb.http;
        SkipDb.http = url -> {
            asked.add(url);
            return null;
        };
    }

    @After public void tearDown() throws Exception {
        catalogue().set(null, catalogueWas);
        SkipTimes.opener = openerWas;
        SkipDb.http = httpWas;
        OtherPrefs.setSkipIntros(app, false);
        OtherPrefs.setSkipRecaps(app, false);
        SkipLearn.forget(app);
        Exec.inline = false;
    }

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50));
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static void wait(int ms) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
    }

    private static void press(VodActivity a, int code) {
        long t = SystemClock.uptimeMillis();
        a.dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0));
        a.dispatchKeyEvent(new KeyEvent(t, t + 40, KeyEvent.ACTION_UP, code, 0));
        idle();
    }

    private VodActivity play(String key, String episode) {
        Intent i = new Intent(app, VodActivity.class).putExtra(VodActivity.TITLE, key).putExtra(VodActivity.EPISODE, episode)
                .putExtra(VodActivity.START, 0L);
        VodActivity v = Robolectric.buildActivity(VodActivity.class, i).setup().get();
        idle();
        // The plain picture.
        press(v, KeyEvent.KEYCODE_BACK);
        return v;
    }

    private static SkipTimes.Times times(long introFrom, long introTo, long recapFrom, long recapTo, long creditsFrom) {
        SkipTimes.Times t = new SkipTimes.Times();
        if (introTo > introFrom) t.intro = new SkipDb.Range(introFrom, introTo, "IntroDB");
        if (recapTo > recapFrom) t.recap = new SkipDb.Range(recapFrom, recapTo, "IntroDB");
        if (creditsFrom > 0) t.credits = new SkipDb.Range(creditsFrom, -1, "TheIntroDB");
        return t;
    }

    /** Playback at ms (as it plays on), the player's clock looked at. */
    private static void at(long ms) {
        VodActivity.previewPos = ms;
        wait(600);
    }

    // ---- the button ------------------------------------------------------------------------------------------------

    @Test public void skipIntroComesTakesTheRemoteAndGoes() {
        VodActivity v = play(SERIES, "e1");
        v.previewSkips(times(65_000, 125_000, -1, -1, EP - 90_000));
        at(60_000);
        assertEquals("", v.skipWords());
        // Into the intro: the button, the remote on it.
        at(70_000);
        assertEquals("Skip Intro", v.skipWords());
        assertFalse(v.overlayOn());
        press(v, KeyEvent.KEYCODE_DPAD_CENTER);
        assertEquals("OK: to the intro's end", 125_000, VodActivity.previewPos);
        assertEquals("", v.skipWords());
        assertFalse("OK went to the button, not the overlay", v.overlayOn());
        // Played into again (not moved): not again this time through.
        at(80_000);
        assertEquals("", v.skipWords());
        // Moved back into it (five steps back of 10 s, the jump once the remote rests): it comes back.
        at(125_000);
        for (int i = 0; i < 5; i++) press(v, KeyEvent.KEYCODE_DPAD_LEFT);
        wait(700);
        assertEquals(75_000, VodActivity.previewPos);
        wait(600);
        assertEquals("Skip Intro", v.skipWords());
        // Untouched ten seconds: gone.
        wait((int) Skipper.SHOW_MS);
        assertEquals("", v.skipWords());
        // Back puts it away; the player stays.
        press(v, KeyEvent.KEYCODE_DPAD_RIGHT);
        wait(700);
        wait(600);
        assertEquals("Skip Intro", v.skipWords());
        press(v, KeyEvent.KEYCODE_BACK);
        assertEquals("", v.skipWords());
        assertFalse(v.isFinishing());
        assertFalse(v.overlayOn());
        // At the intro's end, by playing on: gone.
        press(v, KeyEvent.KEYCODE_DPAD_LEFT);
        wait(1300);
        assertEquals("Skip Intro", v.skipWords());
        at(125_000);
        assertEquals("", v.skipWords());
    }

    @Test public void neverWhileTheOverlayHasTheRemote() {
        VodActivity v = play(SERIES, "e1");
        v.previewSkips(times(65_000, 125_000, 0, 40_000, -1));
        at(10_000);
        assertEquals("Skip Recap", v.skipWords());
        // Down brings up the overlay's buttons: the pill waits.
        press(v, KeyEvent.KEYCODE_DPAD_DOWN);
        assertTrue(v.overlayOn());
        wait(600);
        assertEquals("", v.skipWords());
        press(v, KeyEvent.KEYCODE_BACK);
        assertFalse(v.overlayOn());
        wait(600);
        assertEquals("back once the overlay goes, still in the recap", "Skip Recap", v.skipWords());
        press(v, KeyEvent.KEYCODE_DPAD_CENTER);
        assertEquals(40_000, VodActivity.previewPos);
    }

    @Test public void bySettingsTheIntroAndRecapSkipThemselves() {
        OtherPrefs.setSkipIntros(app, true);
        OtherPrefs.setSkipRecaps(app, true);
        VodActivity v = play(SERIES, "e1");
        VodActivity.previewPos = 0;
        v.previewSkips(times(65_000, 125_000, 0, 50_000, -1));
        wait(600);
        assertEquals("the recap skipped as it starts", 50_000, VodActivity.previewPos);
        at(66_000);
        assertEquals("the intro too", 125_000, VodActivity.previewPos);
        assertEquals("", v.skipWords());
        assertTrue(v.note(), v.note().startsWith("Skipped the intro"));
        // Moved back into the intro: the button then, not the skip.
        for (int i = 0; i < 5; i++) press(v, KeyEvent.KEYCODE_DPAD_LEFT);
        wait(1300);
        assertEquals(75_000, VodActivity.previewPos);
        assertEquals("Skip Intro", v.skipWords());
    }

    // ---- Skip Credits ----------------------------------------------------------------------------------------------

    @Test public void skipCreditsOnAnEpisodePlaysTheNext() {
        VodActivity v = play(SERIES, "e1");
        v.previewSkips(times(-1, -1, -1, -1, EP - 90_000));
        at(EP - 80_000);
        assertEquals("Skip Credits", v.skipWords());
        press(v, KeyEvent.KEYCODE_DPAD_CENTER);
        assertEquals("e2", v.episode().id);
        // Where it was pressed, learned as the series' credits.
        assertEquals(80_000, SkipLearn.creditsBeforeEnd(app, SERIES));
    }

    @Test public void skipCreditsBesideUpNextsCountdown() {
        VodActivity v = play(SERIES, "e2");
        v.previewSkips(times(-1, -1, -1, -1, EP - 90_000));
        at(EP - 55_000);
        assertEquals("Skip Credits", v.skipWords());
        assertTrue("Up next counts down alongside", v.upNextShowing());
        // Back: the credits watched, the pill and Up next's countdown put away together; it plays on.
        press(v, KeyEvent.KEYCODE_BACK);
        assertEquals("", v.skipWords());
        assertEquals(VodActivity.NEXT_CANCELLED, v.upNextState());
        assertFalse(v.isFinishing());
        assertEquals("e2", v.episode().id);
        // Moved back into the credits: the pill again; OK plays the next one now.
        press(v, KeyEvent.KEYCODE_DPAD_LEFT);
        wait(1300);
        assertEquals("Skip Credits", v.skipWords());
        press(v, KeyEvent.KEYCODE_DPAD_CENTER);
        assertEquals("e3", v.episode().id);
    }

    @Test public void skipCreditsEndsAFilmAndASeriesLastEpisode() {
        VodActivity.previewDur = 125 * 60_000L;
        VodActivity f = play(FILM, "");
        f.previewSkips(times(-1, -1, -1, -1, 120 * 60_000L));
        at(121 * 60_000L);
        assertEquals("Skip Credits", f.skipWords());
        press(f, KeyEvent.KEYCODE_DPAD_CENTER);
        assertTrue("back to the page it came from", f.isFinishing());
        assertTrue("watched: off Continue watching", Resume.get(app, FILM, "") == null);
        // The last episode: it ends.
        VodActivity.previewDur = EP;
        VodActivity last = play(SERIES, "e4");
        last.previewSkips(times(-1, -1, -1, -1, EP - 90_000));
        at(EP - 60_000);
        assertEquals("Skip Credits", last.skipWords());
        press(last, KeyEvent.KEYCODE_DPAD_CENTER);
        assertTrue(last.isFinishing());
        assertEquals("e4", last.episode().id);
    }

    @Test public void theGuessForAnEpisodeAndAFilmNothingForAShortFilm() {
        // Nothing known: an episode's credits guessed as Up next comes.
        VodActivity v = play(SERIES, "e1");
        wait(600);
        assertEquals(SkipTimes.GUESS, v.skipTimes().credits.from);
        assertEquals(EP - 60_000, v.skipTimes().credits.start);
        assertEquals(null, v.skipTimes().intro);
        // A film of an hour: no button at all.
        VodActivity.previewDur = 60 * 60_000L;
        VodActivity f = play(FILM, "");
        wait(600);
        assertEquals(null, f.skipTimes().credits);
    }

    // ---- where the times come from -----------------------------------------------------------------------------------

    @Test public void chaptersFromTorBoxsCopyNeverASecondConnectionToAPlaylist() throws Exception {
        byte[] file = engineMkv();
        SkipTimes.opener = url -> {
            opened.add(url);
            return (offset, length) -> Arrays.copyOfRange(file, (int) Math.min(offset, file.length), (int) Math.min(file.length, offset + length));
        };
        // A playlist's copy: never opened a second time (the fake gate sees nothing).
        VodActivity v = play(SERIES, "e1");
        wait(600);
        assertTrue(opened.toString(), opened.isEmpty());
        // TorBox's copy: its chapters read once, the intro from them.
        Catalog.Play torbox = Catalog.previewPlay("torbox:torrent:7:8", "");
        torbox.name = "The.Quiet.Coast.S01E01.1080p.WEB-DL.mkv";
        v.previewSkipsFrom(torbox);
        wait(600);
        assertEquals(1, opened.size());
        assertEquals(SkipTimes.CHAPTERS, v.skipTimes().intro.from);
        assertEquals(65_000, v.skipTimes().intro.start);
        // Kept for the file: not read again.
        v.previewSkipsFrom(torbox);
        wait(600);
        assertEquals(1, opened.size());
        // The databases were asked by the title's ids only when it has them (this made-up one has none).
        assertTrue(asked.toString(), asked.isEmpty());
    }

    @Test public void theSeasonsIntroLearnedFromTheFamilysJumps() {
        VodActivity v = play(SERIES, "e1");
        // Episode 1: a minute in, on fifty seconds (Right five times).
        at(62_000);
        for (int i = 0; i < 5; i++) press(v, KeyEvent.KEYCODE_DPAD_RIGHT);
        wait(1300);
        assertEquals(112_000, VodActivity.previewPos);
        v.finish();
        VodActivity w = play(SERIES, "e2");
        at(64_000);
        for (int i = 0; i < 5; i++) press(w, KeyEvent.KEYCODE_DPAD_RIGHT);
        wait(1300);
        w.finish();
        // Episode 3: the season's intro offered.
        VodActivity x = play(SERIES, "e3");
        wait(600);
        assertEquals(SkipTimes.LEARNED, x.skipTimes().intro.from);
        at(70_000);
        assertEquals("Skip Intro", x.skipWords());
        press(x, KeyEvent.KEYCODE_DPAD_CENTER);
        assertEquals(113_000, VodActivity.previewPos);
    }

    /** A tiny Matroska file with an Intro chapter (the engine test's builder). */
    private static byte[] engineMkv() throws Exception {
        return com.gathin.homefieldtv.engine.SkipSourcesTest.mkvForOthers();
    }
}
