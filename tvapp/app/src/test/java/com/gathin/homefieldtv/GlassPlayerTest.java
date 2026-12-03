package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;

import com.gathin.homefieldtv.engine.Catalog;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.Resume;
import com.gathin.homefieldtv.engine.SkipDb;
import com.gathin.homefieldtv.engine.SkipTimes;
import com.gathin.homefieldtv.engine.Source;
import com.gathin.homefieldtv.engine.Sources;
import com.gathin.homefieldtv.prefs.Enhance;
import com.gathin.homefieldtv.prefs.PlayerPrefs;
import com.gathin.homefieldtv.subs.SubsPrefs;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The film player's Glass look (the family's "make the player look like this"): the overlay's places and its words'
 * readability over any picture, the tabs by the remote, the Subtitles menu choosing a track, the Info card's story,
 * marks and buttons, Episodes only for a series, and Chapters only where there is something to show. A made-up
 * playlist (invented names), no stream.
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class GlassPlayerTest {
    private static final String FILM = "p0|m|101", OTHER = "p0|m|102", SERIES = "p0|s|201";
    private Context app;
    private Object catalogueWas;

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
        rows.add("m\t102\tLantern Field (2021)\t1\t\t6.9\t" + now + "\tmkv\t2021\t\t\t");
        rows.add("s\t201\tThe Quiet Coast\t1\t\t8.1\t" + now / 1000 + "\t2022\tA made-up series by the sea.\t");
        Map<String, Catalog.Details> pages = new HashMap<>();
        pages.put(FILM, Catalog.previewDetails("A made-up story of a harbour, its lamps and the family who keep them lit through the"
                        + " longest winter the town has known, told over one night as the storm comes in and the boats are out.",
                "Drama", "Ada Lune, Bo Marsh", "Cy Reed", "2024-03-01", "", "7.8", "15", 125, null));
        String[][] eps = {{"e1", "1", "1", "Arrival", "", "", "45"}, {"e2", "1", "2", "The Lamp", "", "", "44"},
                {"e3", "2", "1", "Fog", "", "", "46"}};
        pages.put(SERIES, Catalog.previewDetails("A made-up series by the sea.", "Drama", "", "", "2022", "", "8.1", "12", 0, eps));
        Catalog.get(app).useForPreview(rows, pages);
        Resume.clear(app);
        app.getSharedPreferences("vod_subs", Context.MODE_PRIVATE).edit().clear().commit();
        SubsPrefs.forget(app);
        VodActivity.previewDur = 125 * 60_000L;
        VodActivity.previewPos = 52 * 60_000L;
        VodActivity.previewPlaying = true;
    }

    @After public void tearDown() throws Exception {
        catalogue().set(null, catalogueWas);
        SubsPrefs.forget(app);
        Exec.inline = false;
    }

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50));
        shadowOf(Looper.getMainLooper()).idle();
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
        return v;
    }

    /** Everything on screen drawn once into a picture (nothing must go wrong drawing it). */
    private static void draw(VodActivity v) {
        View root = v.getWindow().getDecorView();
        root.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 1920, 1080);
        root.draw(new Canvas(Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)));
    }

    // ---- the overlay's places, and its words readable over any picture --------------------------------------------------

    @Test public void theOverlaysLayout() {
        // The title large at the bottom left over the bar, the times under it, the tabs under them.
        assertTrue(VodOverlay.KICKER_Y < VodOverlay.TITLE_Y);
        assertTrue(VodOverlay.TITLE_Y < VodOverlay.SEEK_Y);
        assertTrue(VodOverlay.SEEK_Y < VodOverlay.TIME_Y - 20f);
        assertTrue(VodOverlay.TIME_Y < VodTabs.TABS_DOWN - 30f);
        assertTrue(VodTabs.TABS_DOWN < 1080f - 40f);
        assertTrue(VodOverlay.TITLE_SIZE >= 56f);
        // The round buttons at the right over the bar, the last one's edge at the bar's end.
        assertEquals(VodOverlay.SEEK_X1, VodOverlay.iconX(3, 4) + VodOverlay.ICON_D / 2f, 0.01f);
        assertTrue(VodOverlay.iconX(0, 5) > 960f);
        assertTrue(VodOverlay.ICON_CY + VodOverlay.ICON_D / 2f < VodOverlay.SEEK_Y - 20f);
        // The time left at the bar's end.
        assertEquals("-1:05:55", VodOverlay.left(3_955_000L));
        // The card: as high as a third of the screen, along its foot, under the tabs.
        assertTrue(VodTabs.CARD_H >= 330f && VodTabs.CARD_H <= 400f);
        assertTrue(VodTabs.TABS_UP < VodTabs.CARD_TOP);
        assertTrue(VodTabs.CARD_TOP + VodTabs.CARD_H <= 1040f);
        // The shade only at the foot.
        assertEquals(0, VodGlass.scrimAlpha(0f));
        assertEquals(0, VodGlass.scrimAlpha(VodGlass.SCRIM_TOP));
        assertTrue(VodGlass.scrimAlpha(1080f) > 0xC0);

        VodActivity v = play(FILM, "");
        assertTrue(v.overlayOn());
        assertEquals(VodActivity.ROW_SEEK, v.focusRow());
        assertEquals(6, v.buttons().length);
        draw(v);
        v.previewMenu(VodActivity.B_SUBTITLES, true);
        draw(v);
        v.previewTab(VodTabs.INFO, true);
        draw(v);
        v.previewTab(VodTabs.MORE, true);
        draw(v);
    }

    @Test public void theWordsOverThePictureReadOnAnyPicture() {
        // WCAG's 4.5:1 for every line of words over the picture, on the whitest picture, under the shade where it sits.
        float cap = Type.CAP_HEIGHT;
        assertTrue("title", VodGlass.inkOk(VodGlass.INK, VodOverlay.TITLE_Y - VodOverlay.TITLE_SIZE * cap));
        assertTrue("kicker", VodGlass.inkOk(VodGlass.INK_SOFT, VodOverlay.KICKER_Y - 24f * cap));
        assertTrue("times", VodGlass.inkOk(VodGlass.INK_SOFT, VodOverlay.TIME_Y - 25f * cap));
        assertTrue("tabs", VodGlass.inkOk(VodGlass.INK_DIM, VodTabs.TABS_DOWN - 27f * cap));
        // Over the card the tabs sit on a frosted strip of their own (higher than the shade reaches).
        assertTrue("tabs over the card", VodGlass.onPanel(0xFFFFFFFF, VodGlass.TINT) >= 4.5 && VodGlass.onPanel(0xFFFFFFFF, VodGlass.LITE) >= 4.5);
        assertTrue("buttons", VodGlass.inkOk(0xF2FFFFFF, VodOverlay.ICON_CY - 17f));
        // On the frosted panels (Full's tint over the copy, Lite's plain panel): the words and the quieter rows.
        for (int panel : new int[]{VodGlass.TINT, VodGlass.LITE}) {
            assertTrue(VodGlass.onPanel(0xFFFFFFFF, panel) >= 4.5);
            assertTrue(VodGlass.onPanel(0xC2FFFFFF, panel) >= 4.5);
            assertTrue(VodGlass.onPanel(0xC7FFFFFF, panel) >= 4.5);
        }
        assertFalse("a shade that faint wouldn't do", VodGlass.onWhite(0xFFFFFFFF, 0x40) >= 4.5);
    }

    // ---- the tabs by the remote ---------------------------------------------------------------------------------------

    @Test public void theTabsByTheRemote() {
        VodActivity v = play(FILM, "");
        VodTabs t = v.tabs();
        // A film: Info and More Like This (its category's other film); no Episodes, no Chapters (nothing known of it).
        assertEquals(Arrays.asList(VodTabs.INFO, VodTabs.MORE), t.tabs());
        assertEquals(1, v.likeThis().size());
        assertEquals(OTHER, v.likeThis().get(0).key);
        assertEquals(TitleScreen.likeThis(app, v.title()).size(), v.likeThis().size());
        // Down from the bar: the tabs, Info's card raised, the remote on its tab.
        press(v, KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals(VodActivity.ROW_TABS, v.focusRow());
        assertTrue(t.raised() && t.onTabs());
        assertEquals(VodTabs.INFO, t.shown());
        // Right: More Like This, the same card; Right again stays (the last tab); Left back to Info.
        press(v, KeyEvent.KEYCODE_DPAD_RIGHT);
        assertEquals(VodTabs.MORE, t.shown());
        press(v, KeyEvent.KEYCODE_DPAD_RIGHT);
        assertEquals(VodTabs.MORE, t.shown());
        press(v, KeyEvent.KEYCODE_DPAD_LEFT);
        assertEquals(VodTabs.INFO, t.shown());
        // Down into the card (From Beginning), Down to View Details, Up, Up back to the tabs.
        press(v, KeyEvent.KEYCODE_DPAD_DOWN);
        assertFalse(t.onTabs());
        assertEquals(VodTabs.I_BEGIN, t.infoItem());
        press(v, KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals(VodTabs.I_DETAILS, t.infoItem());
        press(v, KeyEvent.KEYCODE_DPAD_UP);
        press(v, KeyEvent.KEYCODE_DPAD_UP);
        assertTrue(t.onTabs());
        // Nothing hides the card while it is up.
        assertTrue(v.overlayOn());
        // Up off the tabs: the card lowered, the remote on the bar.
        press(v, KeyEvent.KEYCODE_DPAD_UP);
        assertFalse(t.raised());
        assertEquals(VodActivity.ROW_SEEK, v.focusRow());
        // More Like This: OK on a poster opens its page in the app (TvActivity), the player gone.
        press(v, KeyEvent.KEYCODE_DPAD_DOWN);
        press(v, KeyEvent.KEYCODE_DPAD_RIGHT);
        press(v, KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals(0, t.likeAt());
        press(v, KeyEvent.KEYCODE_DPAD_CENTER);
        Intent next = shadowOf(v).getNextStartedActivity();
        assertNotNull(next);
        assertEquals(TvActivity.class.getName(), next.getComponent().getClassName());
        assertEquals(OTHER, next.getStringExtra(VodActivity.DETAILS));
        assertTrue(v.isFinishing());
    }

    // ---- the Subtitles menu -------------------------------------------------------------------------------------------

    @Test public void theSubtitlesMenuChoosesATrack() {
        VodActivity v = play(FILM, "");
        v.subs().previewOwn(Arrays.asList(new VodSubs.Own(null, 0, "eng", "", false, false),
                new VodSubs.Own(null, 1, "fre", "", false, false)));
        // Up from the bar to Subtitles: its menu shows (not entered), Off in use; Up goes into it on Off.
        press(v, KeyEvent.KEYCODE_DPAD_UP);
        VodMenu m = v.menu();
        assertEquals(VodActivity.B_SUBTITLES, m.kind());
        assertFalse(m.inside());
        assertEquals("SUBTITLES", m.head());
        List<String> words = new ArrayList<>();
        for (VodMenu.Row r : m.rows()) words.add(r.words);
        assertEquals(Arrays.asList("Off", "English", "French", "More…"), words);
        assertTrue(m.rows().get(0).checked);
        press(v, KeyEvent.KEYCODE_DPAD_UP);
        assertTrue(m.inside());
        assertEquals(0, m.focus());
        // Down to French, OK: chosen, kept for the title, the menu stays with its tick on French.
        press(v, KeyEvent.KEYCODE_DPAD_DOWN);
        press(v, KeyEvent.KEYCODE_DPAD_DOWN);
        press(v, KeyEvent.KEYCODE_DPAD_CENTER);
        assertEquals(SubsPrefs.Choice.OWN, v.subs().kind());
        assertEquals(1, v.subs().ownChosen());
        assertTrue(SubsPrefs.choice(app, FILM).lang, SubsPrefs.choice(app, FILM).lang.startsWith("fr"));
        assertTrue(m.rows().get(2).checked);
        assertFalse(m.rows().get(0).checked);
        assertEquals(2, m.focus());
        draw(v);
        // Down past its foot: back to the button; Back: off the buttons to the bar; Back: the overlay gone.
        press(v, KeyEvent.KEYCODE_DPAD_DOWN);
        press(v, KeyEvent.KEYCODE_DPAD_DOWN);
        assertFalse(m.inside());
        assertTrue(m.showing());
        press(v, KeyEvent.KEYCODE_BACK);
        assertEquals(VodActivity.ROW_SEEK, v.focusRow());
        assertFalse(m.showing());
        press(v, KeyEvent.KEYCODE_BACK);
        assertFalse(v.overlayOn());
        assertFalse(v.isFinishing());
    }

    // ---- IMAX and Enhance -----------------------------------------------------------------------------------------------

    @Test public void imaxAndEnhanceButtons() {
        PlayerPrefs.setEnhance(app, Enhance.OFF);
        VodActivity v = play(FILM, "");
        // Next to Subtitles and Audio.
        int[] b = v.buttons();
        assertEquals(VodActivity.B_IMAX, b[v.buttonAt(VodActivity.B_AUDIO) + 1]);
        assertEquals(VodActivity.B_ENHANCE, b[v.buttonAt(VodActivity.B_AUDIO) + 2]);
        // IMAX: OK on it turns it on for this film (its dot), with a word at the top; OK again back to normal.
        press(v, KeyEvent.KEYCODE_DPAD_UP);
        press(v, KeyEvent.KEYCODE_DPAD_RIGHT);
        press(v, KeyEvent.KEYCODE_DPAD_RIGHT);
        assertEquals(VodActivity.B_IMAX, v.buttons()[v.focusItem()]);
        assertEquals("IMAX", v.menu().head());
        assertFalse(v.buttonOn(VodActivity.B_IMAX));
        press(v, KeyEvent.KEYCODE_DPAD_CENTER);
        assertEquals(PlayerPrefs.IMAX, PlayerPrefs.vodAspectFor(app, FILM));
        assertTrue(v.buttonOn(VodActivity.B_IMAX));
        assertEquals("IMAX on", v.note());
        draw(v);
        press(v, KeyEvent.KEYCODE_DPAD_CENTER);
        assertFalse(PlayerPrefs.isImax(PlayerPrefs.vodAspectFor(app, FILM)));
        assertEquals("IMAX off", v.note());
        // Its menu offers IMAX Full.
        press(v, KeyEvent.KEYCODE_DPAD_UP);
        assertTrue(v.menu().inside());
        press(v, KeyEvent.KEYCODE_DPAD_DOWN);
        press(v, KeyEvent.KEYCODE_DPAD_DOWN);
        press(v, KeyEvent.KEYCODE_DPAD_CENTER);
        assertEquals(PlayerPrefs.IMAX_FULL, PlayerPrefs.vodAspectFor(app, FILM));
        assertTrue(v.menu().rows().get(2).checked);
        PlayerPrefs.setVodAspectFor(app, FILM, PlayerPrefs.FIT);
        // Enhance: OK goes Off, Auto, Strong, Off; its menu lists the three, the one on ticked.
        v.previewMenu(VodActivity.B_ENHANCE, false);
        assertEquals("ENHANCE", v.menu().head());
        assertEquals(3, v.menu().rows().size());
        assertTrue(v.menu().rows().get(Enhance.OFF).checked);
        press(v, KeyEvent.KEYCODE_DPAD_CENTER);
        assertEquals(Enhance.AUTO, PlayerPrefs.enhance(app));
        assertEquals("Enhance: Auto", v.note());
        assertTrue(v.buttonOn(VodActivity.B_ENHANCE));
        assertTrue(v.menu().rows().get(Enhance.AUTO).checked);
        press(v, KeyEvent.KEYCODE_DPAD_CENTER);
        assertEquals(Enhance.STRONG, PlayerPrefs.enhance(app));
        press(v, KeyEvent.KEYCODE_DPAD_CENTER);
        assertEquals(Enhance.OFF, PlayerPrefs.enhance(app));
        assertEquals("Enhance: Off", v.note());
        // An HDR picture: Enhance can't be on, and says so.
        androidx.media3.common.Format hdr = new androidx.media3.common.Format.Builder().setSampleMimeType(androidx.media3.common.MimeTypes.VIDEO_H265)
                .setWidth(1920).setHeight(1080).setColorInfo(new androidx.media3.common.ColorInfo.Builder()
                        .setColorTransfer(androidx.media3.common.C.COLOR_TRANSFER_ST2084).setColorSpace(androidx.media3.common.C.COLOR_SPACE_BT2020).build())
                .build();
        v.previewTracks(hdr, null, 1920, 1080);
        press(v, KeyEvent.KEYCODE_DPAD_CENTER);
        assertEquals("Enhance not available for HDR", v.note());
        PlayerPrefs.setEnhance(app, Enhance.OFF);
    }

    // ---- Info ---------------------------------------------------------------------------------------------------------

    @Test public void infoHasTheStoryTheMarksAndBothButtons() {
        VodActivity v = play(FILM, "");
        Catalog.Play torbox = Catalog.previewPlay("torbox:1:2", "");
        torbox.picture = Catalog.PICTURE_4K;
        torbox.hdr = "Dolby Vision";
        torbox.sound = "Dolby Atmos";
        torbox.name = "Glass.Harbour.2024.2160p.DV.Atmos.mkv";
        Catalog.Play home = Catalog.previewPlay("http://a.example/1.mkv", "Home");
        v.previewSources(Arrays.asList(torbox, home), 0, false);
        press(v, KeyEvent.KEYCODE_INFO);
        VodTabs t = v.tabs();
        assertEquals(VodTabs.INFO, t.shown());
        assertFalse(t.onTabs());
        // Its line: kind, length, age, rating and year; the marks of what plays (the badge row) beside where it plays from.
        assertEquals("Drama  ·  2h 5m  ·  15  ·  ★ 7.8  ·  2024", VodTabs.meta(v.title(), v.details(), null));
        assertEquals(Arrays.asList("2160p", "DOLBY VISION", "DOLBY ATMOS"), v.chips());
        assertEquals("1 of 2 sources", v.copiesWords());
        // The story runs on: MORE, to its left from the buttons; OK shows the whole of it, with the cast and director.
        assertTrue(t.moreShown());
        assertEquals(VodTabs.I_BEGIN, t.infoItem());
        press(v, KeyEvent.KEYCODE_DPAD_LEFT);
        assertEquals(VodTabs.I_MORE, t.infoItem());
        press(v, KeyEvent.KEYCODE_DPAD_CENTER);
        assertTrue(t.about());
        assertTrue(t.sideWords(), t.sideWords().contains("Cast: Ada Lune, Bo Marsh"));
        assertTrue(t.sideWords(), t.sideWords().contains("Director: Cy Reed"));
        draw(v);
        press(v, KeyEvent.KEYCODE_BACK);
        assertFalse(t.about());
        assertTrue(t.raised());
        // From Beginning: back to the start, playing, the card and overlay gone.
        press(v, KeyEvent.KEYCODE_DPAD_RIGHT);
        assertEquals(VodTabs.I_BEGIN, t.infoItem());
        VodActivity.previewPlaying = false;
        press(v, KeyEvent.KEYCODE_DPAD_CENTER);
        assertEquals(0, VodActivity.previewPos);
        assertTrue(VodActivity.previewPlaying);
        assertFalse(v.overlayOn());
        assertFalse(t.raised());
        // View Details: the title's own page in the app.
        press(v, KeyEvent.KEYCODE_INFO);
        press(v, KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals(VodTabs.I_DETAILS, t.infoItem());
        press(v, KeyEvent.KEYCODE_DPAD_CENTER);
        Intent next = shadowOf(v).getNextStartedActivity();
        assertNotNull(next);
        assertEquals(FILM, next.getStringExtra(VodActivity.DETAILS));
        assertTrue(v.isFinishing());
    }

    // ---- Episodes only for a series; Chapters only with something to show -------------------------------------------

    @Test public void episodesOnlyForASeries() {
        VodActivity film = play(FILM, "");
        assertFalse(film.tabs().tabs().contains(VodTabs.EPISODES));
        film.previewTab(VodTabs.EPISODES, true);
        assertEquals("a film has none: Info instead", VodTabs.INFO, film.tabs().shown());
        film.finish();
        VodActivity.previewDur = 45 * 60_000L;
        VodActivity.previewPos = 60_000L;
        VodActivity ep = play(SERIES, "e2");
        assertEquals(Arrays.asList(VodTabs.INFO, VodTabs.EPISODES), ep.tabs().tabs());
        ep.previewTab(VodTabs.EPISODES, true);
        assertEquals(VodTabs.EPISODES, ep.tabs().shown());
        assertEquals("on the one playing", 1, ep.tabs().episodeAt());
        draw(ep);
        // An episode's Info: its own line under the series' name.
        assertEquals("Drama  ·  44m  ·  12  ·  ★ 8.1  ·  2022", VodTabs.meta(ep.title(), ep.details(), ep.episode()));
    }

    @Test public void chaptersHiddenWithNothingToShow() {
        VodActivity.previewDur = 45 * 60_000L;
        VodActivity.previewPos = 60_000L;
        VodActivity v = play(SERIES, "e1");
        // Nothing known but the credits' guess: no Chapters.
        SkipTimes.Times guess = new SkipTimes.Times();
        guess.credits = new SkipDb.Range(44 * 60_000L, 45 * 60_000L, SkipTimes.GUESS);
        v.previewSkips(guess);
        assertTrue(v.chapters().isEmpty());
        assertFalse(v.tabs().tabs().contains(VodTabs.CHAPTERS));
        assertTrue(VodActivity.marks(null, true).isEmpty());
        assertTrue(VodActivity.marks(guess, true).isEmpty());
        // Its intro really known: the start, the intro, the episode after it and the credits once known.
        SkipTimes.Times known = new SkipTimes.Times();
        known.intro = new SkipDb.Range(65_000L, 125_000L, "IntroDB");
        known.credits = new SkipDb.Range(43 * 60_000L, 45 * 60_000L, SkipTimes.LEARNED);
        v.previewSkips(known);
        List<String> names = new ArrayList<>();
        for (VodActivity.Chapter c : v.chapters()) names.add(c.name);
        assertEquals(Arrays.asList("Beginning", "Intro", "The episode", "Credits"), names);
        assertTrue(v.tabs().tabs().contains(VodTabs.CHAPTERS));
        // OK on one goes there.
        v.previewTab(VodTabs.CHAPTERS, true);
        assertEquals(VodTabs.CHAPTERS, v.tabs().shown());
        draw(v);
        press(v, KeyEvent.KEYCODE_DPAD_RIGHT);
        press(v, KeyEvent.KEYCODE_DPAD_CENTER);
        assertEquals("the intro, the one after the remote's start (the beginning)", 65_000L, VodActivity.previewPos);
        assertFalse(v.overlayOn());
    }
}
