package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;

import com.gathin.homefieldtv.engine.Catalog;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.Resume;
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

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * Moving through a film without OK (the family's "I want it to just go to that part automatically when I move it"):
 * the jump about SEEK_REST_MS after the last Left or Right, never while the key is held, OK at once, Back staying put; the
 * steps growing as the key is held; and the picture over the knob (ScrubFrames): the 10 s buckets and the ones read
 * ahead, the nearest copy of the playing picture within 15 s, the backdrop otherwise, the file read by a second reader
 * only for TorBox's copies, and a playlist's copy never opening a second connection (a fake gate counts them).
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class ScrubTest {
    private static final String FILM = "p0|m|101";
    private Context app;
    private Object catalogueWas;
    private ScrubFrames.Opener openerWas;
    /** The fake gate: every second connection the scrubber opens, and every frame read through one. */
    private final List<String> opened = new ArrayList<>();
    private final List<Long> read = new ArrayList<>();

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
        rows.add("m\t101\tGlass Harbour (2024) 4K\t1\t\t7.8\t" + now + "\tmkv\t2024\t\t\t");
        Map<String, Catalog.Details> pages = new HashMap<>();
        pages.put(FILM, Catalog.previewDetails("A made-up story of a harbour.", "Drama", "", "", "2024-03-01", "", "7.8", "15", 125, null));
        Catalog.get(app).useForPreview(rows, pages);
        Resume.clear(app);
        OtherPrefs.setSkip(app, 1);
        VodActivity.previewDur = 125 * 60_000L;
        VodActivity.previewPos = 52 * 60_000L;
        VodActivity.previewPlaying = true;
        openerWas = ScrubFrames.opener;
        ScrubFrames.opener = url -> {
            opened.add(url);
            return new ScrubFrames.Reader() {
                @Override public Bitmap frame(long ms, int w, int h) {
                    read.add(ms);
                    return Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565);
                }

                @Override public void close() {
                }
            };
        };
    }

    @After public void tearDown() throws Exception {
        catalogue().set(null, catalogueWas);
        ScrubFrames.opener = openerWas;
        Exec.inline = false;
    }

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50));
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static void wait(int ms) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
    }

    private static void key(VodActivity a, int action, int code, int repeat) {
        long t = SystemClock.uptimeMillis();
        a.dispatchKeyEvent(new KeyEvent(t, t, action, code, repeat));
    }

    private static void press(VodActivity a, int code) {
        key(a, KeyEvent.ACTION_DOWN, code, 0);
        key(a, KeyEvent.ACTION_UP, code, 0);
        idle();
    }

    private VodActivity film() {
        Intent i = new Intent(app, VodActivity.class).putExtra(VodActivity.TITLE, FILM).putExtra(VodActivity.EPISODE, "")
                .putExtra(VodActivity.START, 0L);
        VodActivity v = Robolectric.buildActivity(VodActivity.class, i).setup().get();
        idle();
        // The plain picture.
        press(v, KeyEvent.KEYCODE_BACK);
        return v;
    }

    private static Catalog.Play torbox() {
        Catalog.Play p = Catalog.previewPlay("torbox:torrent:1:2", "");
        p.name = "Glass.Harbour.2024.2160p.mkv";
        return p;
    }

    private static Catalog.Play playlist() {
        Catalog.Play p = Catalog.previewPlay("http://provider.example:8080/movie/made-up/made-up/101.mkv", "Home");
        p.name = "Glass Harbour (2024) 4K";
        return p;
    }

    // ---- going there once the remote rests ------------------------------------------------------------------------------

    @Test public void itGoesThereOnceTheRemoteRests() {
        VodActivity v = film();
        long pos = VodActivity.previewPos;
        // Held: the spot moves, the picture stays where it was, whatever the time.
        key(v, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, 0);
        for (int r = 1; r < 20; r++) {
            wait(50);
            key(v, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, r);
        }
        wait(1000);
        assertEquals("never while held", pos, VodActivity.previewPos);
        assertTrue(v.seekTarget() >= 0);
        // Let go: about 600 ms later, by itself.
        long target = v.seekTarget();
        key(v, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_LEFT, 0);
        wait(500);
        assertEquals(pos, VodActivity.previewPos);
        wait(150);
        assertEquals(target, VodActivity.previewPos);
        assertEquals(-1, v.seekTarget());
        // Pressed a few times: from the last press.
        pos = VodActivity.previewPos;
        press(v, KeyEvent.KEYCODE_DPAD_RIGHT);
        wait(400);
        press(v, KeyEvent.KEYCODE_DPAD_RIGHT);
        wait(400);
        assertEquals("rested only 400 ms", pos, VodActivity.previewPos);
        wait(250);
        assertEquals(pos + 20_000, VodActivity.previewPos);
        // OK at once.
        pos = VodActivity.previewPos;
        press(v, KeyEvent.KEYCODE_DPAD_RIGHT);
        press(v, KeyEvent.KEYCODE_DPAD_CENTER);
        assertEquals(pos + 10_000, VodActivity.previewPos);
        assertEquals(-1, v.seekTarget());
        assertFalse("OK jumped, no overlay", v.overlayOn());
        // Back: the move let go, the picture where it was, nothing later.
        pos = VodActivity.previewPos;
        press(v, KeyEvent.KEYCODE_DPAD_RIGHT);
        press(v, KeyEvent.KEYCODE_BACK);
        assertEquals(-1, v.seekTarget());
        wait(2000);
        assertEquals(pos, VodActivity.previewPos);
        assertFalse(v.isFinishing());
        // A key whose letting go never came: taken as let go once nothing has come from it for a while.
        key(v, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT, 0);
        wait(1000);
        assertEquals(pos, VodActivity.previewPos);
        wait(700);
        assertEquals(pos + 10_000, VodActivity.previewPos);
        // The rule.
        assertFalse(VodActivity.rests(false, 599));
        assertTrue(VodActivity.rests(false, 600));
        assertFalse(VodActivity.rests(true, 1000));
        assertTrue(VodActivity.rests(true, VodActivity.HELD_LOST_MS));
    }

    @Test public void theStepsGrowAsTheKeyIsHeld() {
        VodActivity v = film();
        long pos = VodActivity.previewPos;
        // 20 words from the held key: five of 10 s, ten of 30 s, five of a minute.
        key(v, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, 0);
        for (int r = 1; r < 20; r++) key(v, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, r);
        assertEquals(pos - 5 * 10_000 - 10 * 30_000 - 5 * 60_000, v.seekTarget());
        key(v, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_LEFT, 0);
        wait(700);
        assertEquals(pos - 650_000, VodActivity.previewPos);
        // And then five minutes a step.
        assertEquals(10_000, VodActivity.step(10_000, 5));
        assertEquals(30_000, VodActivity.step(10_000, 6));
        assertEquals(30_000, VodActivity.step(10_000, 15));
        assertEquals(60_000, VodActivity.step(10_000, 16));
        assertEquals(60_000, VodActivity.step(10_000, 29));
        assertEquals(300_000, VodActivity.step(10_000, 30));
        // A fresh press starts small again.
        pos = VodActivity.previewPos;
        press(v, KeyEvent.KEYCODE_DPAD_RIGHT);
        assertEquals(pos + 10_000, v.seekTarget());
    }

    // ---- the picture over the knob ------------------------------------------------------------------------------------

    @Test public void theBucketsAndTheNearestCopy() {
        assertEquals(0, ScrubFrames.bucket(0));
        assertEquals(0, ScrubFrames.bucket(9_999));
        assertEquals(1, ScrubFrames.bucket(10_000));
        assertEquals(312, ScrubFrames.bucket(52 * 60_000L + 5_000));
        assertEquals(0, ScrubFrames.bucket(-5));
        // The knob's first, then either side nearest first; none before the start or past the end.
        assertTrue(Arrays.equals(new long[]{5, 6, 4, 7, 3}, ScrubFrames.around(5, 2, 100)));
        assertTrue(Arrays.equals(new long[]{0, 1, 2}, ScrubFrames.around(0, 2, 100)));
        assertTrue(Arrays.equals(new long[]{10, 9, 8}, ScrubFrames.around(10, 2, 10)));
        // The nearest copy within 15 s either side (the earlier one when as near).
        TreeSet<Long> t = new TreeSet<>(Arrays.asList(100_000L, 130_000L));
        assertEquals(100_000L, ScrubFrames.nearest(t, 112_000L, ScrubFrames.NEAR_MS));
        assertEquals(130_000L, ScrubFrames.nearest(t, 118_000L, ScrubFrames.NEAR_MS));
        assertEquals(100_000L, ScrubFrames.nearest(t, 115_000L, ScrubFrames.NEAR_MS));
        assertEquals(130_000L, ScrubFrames.nearest(t, 145_000L, ScrubFrames.NEAR_MS));
        assertEquals(Long.MIN_VALUE, ScrubFrames.nearest(t, 145_001L, ScrubFrames.NEAR_MS));
        assertEquals(Long.MIN_VALUE, ScrubFrames.nearest(t, 84_000L, ScrubFrames.NEAR_MS));
        assertEquals(Long.MIN_VALUE, ScrubFrames.nearest(new TreeSet<>(), 0L, ScrubFrames.NEAR_MS));
        // Copied every ten seconds of playing (or when it moved away).
        assertTrue(ScrubFrames.due(Long.MIN_VALUE, 0));
        assertFalse(ScrubFrames.due(100_000L, 109_000L));
        assertTrue(ScrubFrames.due(100_000L, 110_000L));
        assertTrue(ScrubFrames.due(100_000L, 40_000L));
    }

    @Test public void aPlaylistsCopyShowsWhatPlayedElseTheBackdrop() {
        VodActivity v = film();
        v.previewSources(Arrays.asList(playlist()), 0, false);
        press(v, KeyEvent.KEYCODE_BACK);
        ScrubFrames f = v.scrubFrames();
        assertFalse(f.reads());
        // Nothing copied yet: the backdrop (the overlay's), dimmed with the time over it.
        assertNull(v.scrubFrame(52 * 60_000L));
        // The picture playing, copied at 52:10: shown for the spots within 15 s of it, not further.
        Bitmap at5210 = Bitmap.createBitmap(ScrubFrames.CAP_W, ScrubFrames.CAP_H, Bitmap.Config.RGB_565);
        f.keep(52 * 60_000L + 10_000L, at5210, false);
        assertSame(at5210, v.scrubFrame(52 * 60_000L + 20_000L));
        assertSame(at5210, v.scrubFrame(51 * 60_000L + 56_000L));
        assertNull(v.scrubFrame(53 * 60_000L));
        // Scrubbing up and down it: never a second connection (the fake gate saw none).
        for (int i = 0; i < 12; i++) {
            press(v, i % 2 == 0 ? KeyEvent.KEYCODE_DPAD_RIGHT : KeyEvent.KEYCODE_DPAD_LEFT);
            v.scrubFrame(v.seekTarget());
        }
        wait(700);
        assertTrue(opened.toString(), opened.isEmpty());
        assertTrue(read.isEmpty());
    }

    @Test public void torBoxsFileIsReadOnlyWhileScrubbing() {
        VodActivity v = film();
        v.previewSources(Arrays.asList(torbox(), playlist()), 0, false);
        press(v, KeyEvent.KEYCODE_BACK);
        ScrubFrames f = v.scrubFrames();
        assertTrue(f.reads());
        assertTrue("nothing read before scrubbing", opened.isEmpty());
        press(v, KeyEvent.KEYCODE_DPAD_RIGHT);
        long at = v.seekTarget();
        // The first ask reads the knob's bucket and those either side; the next draw has its frame.
        assertNull(v.scrubFrame(at));
        assertEquals(1, opened.size());
        assertEquals("the knob's bucket, then two either side", 5, read.size());
        assertEquals(ScrubFrames.bucket(at) * ScrubFrames.BUCKET_MS + ScrubFrames.BUCKET_MS / 2, (long) read.get(0));
        Bitmap shown = v.scrubFrame(at);
        assertNotNull(shown);
        assertEquals(ScrubFrames.GRAB_W, shown.getWidth());
        // The same spot again: nothing read again; another spot: only what isn't kept yet.
        v.scrubFrame(at + 1_000);
        assertEquals(5, read.size());
        v.scrubFrame(at + ScrubFrames.BUCKET_MS);
        assertEquals("one new bucket at the far side", 6, read.size());
        // It jumps once the remote rests: nothing more read, the reader closed.
        wait(700);
        int was = read.size();
        assertEquals(-1, v.seekTarget());
        assertEquals(was, read.size());
        assertEquals(1, opened.size());
        // Another copy, a playlist's: never the reader.
        v.previewSources(Arrays.asList(playlist(), torbox()), 0, false);
        press(v, KeyEvent.KEYCODE_BACK);
        press(v, KeyEvent.KEYCODE_DPAD_LEFT);
        v.scrubFrame(v.seekTarget());
        assertEquals(1, opened.size());
        assertEquals(was, read.size());
        // The rule.
        assertTrue(ScrubFrames.allowsSecond(torbox()));
        assertFalse(ScrubFrames.allowsSecond(playlist()));
        assertFalse(ScrubFrames.allowsSecond(null));
    }
}
