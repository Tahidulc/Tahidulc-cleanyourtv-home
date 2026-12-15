package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.animation.AnimatorInflater;
import android.animation.ObjectAnimator;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.AnimatedVectorDrawable;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.media3.common.Player;

import com.gathin.homefieldtv.engine.Catalog;
import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.Guide;
import com.gathin.homefieldtv.engine.Library;
import com.gathin.homefieldtv.engine.MadeUpGuide;
import com.gathin.homefieldtv.engine.Source;
import com.gathin.homefieldtv.engine.Sources;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The plain spinner in place of "Reconnecting…" and "Loading…" (the family: no Homefield logo, "just have a normal loading
 * circle"): small and thin, nothing for a change of channel or a slow first frame before 4 s, only for a picture genuinely
 * stuck (no first frame after 4 s, a stall over 1.5 s), gone the moment frames flow; never while the picture plays on
 * (LiveHttp's silent reconnect); real failures keep their words, and no player says it is loading. Invented channels and
 * titles.
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class LoadingRingTest {
    private ActivityController<TvActivity> tv;
    private Context made;

    @After public void after() {
        if (tv != null) tv.pause().stop().destroy();
        if (made != null) MadeUpGuide.unload(made);
        tv = null;
        Exec.inline = false;
    }

    private static void idle(long ms) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
    }

    /** The live screen on a made-up channel (Exec.inline: no stream; the player's states come by hand). */
    private TvActivity live() {
        Exec.inline = true;
        Context app = RuntimeEnvironment.getApplication();
        made = app;
        Sources.clear(app);
        Sources.put(app, "p0", "Riverside", new Source(Source.XTREAM, null, null, "http://provider.invalid:8080", "family", "test"));
        long now = System.currentTimeMillis(), half = 30 * 60_000L;
        Map<String, Guide.Schedule> guide = new HashMap<>();
        List<Channel> out = new ArrayList<>();
        String[] names = {"Kestrel One", "Harbour One"};
        for (int i = 0; i < names.length; i++) {
            Channel c = new Channel("k:" + (800 + i), names[i], "Entertainment", "", "http://provider.invalid/live/" + i + ".ts", "", null,
                    null, 201 + i);
            out.add(c);
            long[] st = new long[6], en = new long[6];
            for (int k = 0; k < st.length; k++) {
                st[k] = now - now % half - half + k * half;
                en[k] = st[k] + half;
            }
            guide.put(c.key, MadeUpGuide.schedule(st, en));
        }
        Library.get(app).useForPreview(out, guide);
        tv = Robolectric.buildActivity(TvActivity.class).setup();
        TvActivity a = tv.get();
        idle(400);
        a.watch(Library.get(app).byKey(out.get(0).key));
        idle(400);
        return a;
    }

    private static String xml(String res) throws Exception {
        File f = new File("src/main/res/" + res);
        if (!f.exists()) f = new File("app/src/main/res/" + res);
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    // ---- the ring itself ----------------------------------------------------------------------------------------------

    @Test public void itIsAPlainSmallSpinnerWithNoLogo() throws Exception {
        assertEquals(48f, LoadingRing.RING, 0f);
        assertEquals(150, LoadingRing.FADE_IN_MS);
        // Full screen at 1080p: 48 across; over a small picture (the guide's), a share of its height.
        assertEquals(48, LoadingRing.across(1920, 1080, 48f));
        assertEquals(30, LoadingRing.across(160, 100, 48f));
        // The turn and the stretch as the drawable runs them: once round in 0.9 s, the tail's lag 1.2 s each way, for ever.
        Context c = RuntimeEnvironment.getApplication();
        ObjectAnimator turn = (ObjectAnimator) AnimatorInflater.loadAnimator(c, R.animator.loading_ring_turn);
        assertEquals(LoadingRing.TURN_MS, turn.getDuration());
        assertTrue(xml("animator/loading_ring_turn.xml").contains("android:repeatCount=\"-1\""));
        ObjectAnimator stretch = (ObjectAnimator) AnimatorInflater.loadAnimator(c, R.animator.loading_ring_stretch);
        assertEquals(LoadingRing.STRETCH_MS, stretch.getDuration());
        assertTrue(c.getDrawable(R.drawable.loading_ring) instanceof AnimatedVectorDrawable);
        // A thin arc 48 across, and nothing else: no Homefield logo, no halo, no words.
        String arc = xml("drawable/loading_ring_arc.xml");
        assertTrue(arc.contains("android:viewportWidth=\"48\""));
        assertTrue(arc.contains("android:strokeWidth=\"3\""));
        File src = new File("src/main/java/com/gathin/homefieldtv/LoadingRing.java");
        if (!src.exists()) src = new File("app/src/main/java/com/gathin/homefieldtv/LoadingRing.java");
        String code = new String(Files.readAllBytes(src.toPath()), StandardCharsets.UTF_8);
        assertFalse("no logo", code.contains("Dark.mark("));
        assertFalse("no halo", code.contains("RadialGradient"));
        assertFalse("draws nothing of its own", code.contains("onDraw("));
        LoadingRing r = new LoadingRing(c);
        assertEquals("the arc alone", 1, r.getChildCount());
    }

    @Test public void aStartShowsNothingForFourSecondsThenItComesAndGoesAtTheFirstFrame() {
        Exec.inline = false;
        LoadingRing r = new LoadingRing(RuntimeEnvironment.getApplication());
        Object stream = new Object();
        r.follow(stream, true, false, false);
        assertTrue(r.wanted());
        idle(LoadingRing.SWITCH_QUIET_MS - 50);
        assertFalse("nothing for a slow first frame before 4 s", r.up());
        assertEquals(View.GONE, r.getVisibility());
        idle(60);
        assertTrue(r.up());
        assertEquals(View.VISIBLE, r.getVisibility());
        // The first frame: gone at once (faded out, then stopped).
        r.firstFrame();
        assertFalse(r.wanted());
        assertFalse(r.up());
        idle(LoadingRing.FADE_OUT_MS + 50);
        assertEquals(View.GONE, r.getVisibility());
    }

    @Test public void aQuickChangeOfChannelShowsNothing() {
        Exec.inline = false;
        LoadingRing r = new LoadingRing(RuntimeEnvironment.getApplication());
        // Five channels a second apart, each still loading when the next is chosen: nothing at all.
        for (int i = 0; i < 5; i++) {
            r.follow(new Object(), true, false, false);
            idle(1000);
            assertFalse("channel " + i, r.up());
        }
        // A channel started quickly (its first frame within the wait) never shows it.
        LoadingRing q = new LoadingRing(RuntimeEnvironment.getApplication());
        q.follow(new Object(), true, false, false);
        idle(800);
        q.firstFrame();
        idle(5000);
        assertFalse(q.up());
    }

    @Test public void aLongStallShowsItAndItGoesWhenPlaybackResumes() {
        Exec.inline = false;
        LoadingRing r = new LoadingRing(RuntimeEnvironment.getApplication());
        Object stream = new Object();
        r.follow(stream, true, false, false);
        idle(300);
        r.firstFrame();
        r.follow(stream, false, false, false);
        idle(LoadingRing.SWITCH_QUIET_MS);
        // Stalled while it plays: nothing for 1.5 s, then the spinner.
        r.follow(stream, true, false, false);
        idle(LoadingRing.STALL_SHOW_MS - 50);
        assertFalse(r.up());
        idle(60);
        assertTrue(r.up());
        assertTrue(r.spinning());
        // Frames flowing again: gone.
        r.follow(stream, false, false, false);
        assertFalse(r.wanted());
        idle(LoadingRing.FADE_OUT_MS + 50);
        assertEquals(View.GONE, r.getVisibility());
        assertFalse(r.spinning());
    }

    @Test public void aStallAndATryAgainWaitButNotPausedFailedOrPlaying() {
        // Pure: starting until its first frame; a stall (loading again after it played); between tries.
        assertTrue(LoadingRing.waits(true, false, false, false, false, false));
        assertFalse(LoadingRing.waits(true, false, true, false, false, false));
        assertTrue(LoadingRing.waits(false, true, false, false, false, false));
        assertFalse(LoadingRing.waits(false, false, false, false, false, false));
        assertFalse(LoadingRing.waits(true, false, false, true, false, false));
        assertFalse(LoadingRing.waits(false, true, false, false, false, true));
        // The film player's words: only those saying it is on its way are a wait.
        assertTrue(LoadingRing.waiting("Finding it…"));
        assertTrue(LoadingRing.waiting("Looking in your TorBox…"));
        assertFalse(LoadingRing.waiting("It didn't play. OK to try again."));
        assertFalse(LoadingRing.waiting(""));
        // When: 1.5 s of stall, never within 4 s of a change or a start unless it failed outright.
        assertEquals(LoadingRing.SWITCH_QUIET_MS, LoadingRing.showAfter(0, false));
        assertEquals(LoadingRing.SWITCH_QUIET_MS - 1000, LoadingRing.showAfter(1000, false));
        assertEquals(LoadingRing.STALL_SHOW_MS, LoadingRing.showAfter(10_000, false));
        assertEquals("failed outright: the quiet is over", LoadingRing.STALL_SHOW_MS, LoadingRing.showAfter(0, true));
        assertEquals(1500, LoadingRing.STALL_SHOW_MS);
        assertEquals(4000, LoadingRing.SWITCH_QUIET_MS);
    }

    @Test public void itStopsTurningWhenHidden() {
        Exec.inline = false;
        LoadingRing r = new LoadingRing(RuntimeEnvironment.getApplication());
        r.follow(new Object(), false, true, false);
        idle(LoadingRing.SWITCH_QUIET_MS + 50);
        assertTrue(r.up());
        assertTrue(r.spinning());
        r.hide();
        assertEquals(View.GONE, r.getVisibility());
        assertFalse(r.spinning());
    }

    @Test public void aFilmsPlayerIsFollowed() {
        Exec.inline = false;
        LoadingRing r = new LoadingRing(RuntimeEnvironment.getApplication());
        Player.Listener l = r.follower();
        l.onPlaybackStateChanged(Player.STATE_BUFFERING);
        idle(1000);
        assertFalse("a film starting: nothing yet", r.up());
        idle(LoadingRing.SWITCH_QUIET_MS);
        assertTrue("its first frame not come after 4 s", r.up());
        l.onRenderedFirstFrame();
        assertFalse(r.wanted());
        // Moved on in it (a seek): buffering again until its picture, then ready.
        l.onPlaybackStateChanged(Player.STATE_READY);
        l.onPlaybackStateChanged(Player.STATE_BUFFERING);
        assertTrue(r.wanted());
        l.onPlaybackStateChanged(Player.STATE_READY);
        assertFalse(r.wanted());
        // Words: a failure's put it away; words that only say it is on its way are a wait.
        l.onPlaybackStateChanged(Player.STATE_BUFFERING);
        l.onPlaybackStateChanged(Player.STATE_IDLE);
        assertTrue(r.wanted());
        r.words("It didn't play. OK to try again.", false);
        assertFalse(r.wanted());
        LoadingRing f = new LoadingRing(RuntimeEnvironment.getApplication());
        f.words("Finding it…", false);
        assertTrue(f.wanted());
        f.words("Looking in your TorBox…", true);
        assertFalse(f.wanted());
    }

    // ---- the live picture ---------------------------------------------------------------------------------------------

    /** The note over the live picture (LiveTv's words), "" when it shows none. */
    private static String note(TvActivity a) {
        ViewGroup layer = a.video;
        for (int i = 0; i < layer.getChildCount(); i++) {
            View v = layer.getChildAt(i);
            if (v instanceof TextView && v.getVisibility() == View.VISIBLE) return ((TextView) v).getText().toString();
        }
        return "";
    }

    @Test public void aChannelChangeNeverShowsTheRing() {
        // Kept inline: no real stream on the JVM (the player's states come by hand); the ring's own timers run as ever.
        TvActivity a = live();
        LoadingRing r = a.live.ring();
        idle(5000);
        // Changed to the next channel, its picture slow to come: no ring in its first four seconds.
        long t = android.os.SystemClock.uptimeMillis();
        a.dispatchKeyEvent(new android.view.KeyEvent(t, t, android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_DPAD_DOWN, 0));
        a.dispatchKeyEvent(new android.view.KeyEvent(t, t, android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_DPAD_DOWN, 0));
        a.live.previewState(LiveTv.LOADING);
        for (int i = 0; i < 39; i++) {
            idle(100);
            assertFalse("no ring " + (i + 1) * 100 + " ms after the change", r.up());
        }
        // Still nothing after four seconds: a real stall by now, the ring.
        idle(200);
        assertTrue(r.up());
        // A ring up for a stall goes at once with the next change.
        t = android.os.SystemClock.uptimeMillis();
        a.dispatchKeyEvent(new android.view.KeyEvent(t, t, android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_DPAD_DOWN, 0));
        a.dispatchKeyEvent(new android.view.KeyEvent(t, t, android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_DPAD_DOWN, 0));
        a.live.previewState(LiveTv.LOADING);
        assertFalse("put away for the change", r.up());
        idle(2000);
        assertFalse(r.up());
        // That change failing outright (the player's error, then its tries): the ring after a stall's wait, inside 4 s.
        r.erred();
        a.live.previewState(LiveTv.RETRYING);
        idle(LoadingRing.STALL_SHOW_MS + 50);
        assertTrue(r.up());
    }

    @Test public void theLivePictureShowsTheRingAndNoWordsWhileItWaits() {
        TvActivity a = live();
        Exec.inline = false;
        LoadingRing r = a.live.ring();
        assertFalse(r.up());
        idle(LoadingRing.SWITCH_QUIET_MS);
        // Stalled while it plays: nothing for 1.5 s, then the ring over the middle of the picture; no words.
        a.live.previewState(LiveTv.LOADING);
        idle(LoadingRing.STALL_SHOW_MS - 50);
        assertFalse(r.up());
        idle(60);
        assertTrue(r.up());
        assertEquals("", note(a));
        // Playing again: gone.
        a.live.previewState(LiveTv.PLAYING);
        assertFalse(r.wanted());
        idle(300);
        assertEquals(View.GONE, r.getVisibility());
        // Dropped, between tries ("Reconnecting…" before): the ring after its wait, no words.
        a.live.previewState(LiveTv.RETRYING);
        idle(LoadingRing.STALL_SHOW_MS + 50);
        assertTrue(r.up());
        assertEquals("", note(a));
        // Given up after all its tries: the words, as before, and no ring.
        a.live.previewState(LiveTv.FAILED);
        assertFalse(r.wanted());
        assertEquals("This channel isn't working right now", note(a));
    }

    @Test public void theSilentReconnectShowsNoRing() {
        TvActivity a = live();
        Exec.inline = false;
        LoadingRing r = a.live.ring();
        // LiveHttp connecting a dropped stream again under the picture, which plays on from what was kept: the player
        // stays PLAYING throughout (StreamStats counts the reconnect), so nothing shows, however long it takes.
        assertEquals(LiveTv.PLAYING, a.live.state());
        com.gathin.homefieldtv.engine.StreamStats.reconnected(0, 0, 400);
        idle(3000);
        assertFalse(r.wanted());
        assertFalse(r.up());
        assertEquals("", note(a));
        // A stall once the buffer has run out is a wait: the ring after its delay.
        a.live.previewState(LiveTv.LOADING);
        idle(LoadingRing.STALL_SHOW_MS + 50);
        assertTrue(r.up());
        a.live.previewState(LiveTv.PLAYING);
        assertFalse(r.wanted());
    }

    @Test public void pausedBehindLiveShowsNoRing() {
        TvActivity a = live();
        Exec.inline = false;
        a.live.previewState(LiveTv.LOADING);
        a.live.hold(true);
        idle(600);
        assertFalse(a.live.ring().up());
        a.live.hold(false);
        idle(LoadingRing.SWITCH_QUIET_MS);
        assertTrue(a.live.ring().up());
    }

    // ---- the film player ----------------------------------------------------------------------------------------------

    /** A canvas that keeps the words drawn on it. */
    private static final class Words extends Canvas {
        final List<String> said = new ArrayList<>();

        Words() {
            super(Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888));
        }

        @Override public void drawText(String t, float x, float y, Paint p) {
            said.add(t);
        }

        /** A line drawn in parts around the OK key (OkKey.text): each part as it is drawn, the key as "OK". */
        @Override public void drawText(String t, int start, int end, float x, float y, Paint p) {
            said.add(t.substring(start, end));
        }
    }

    private static Object catalogueWas;

    private static java.lang.reflect.Field field(Class<?> c, String name) throws Exception {
        java.lang.reflect.Field f = c.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    @Test public void theFilmPlayerShowsTheRingForItsWaitingWordsAndKeepsItsErrors() throws Exception {
        Exec.inline = true;
        Context app = RuntimeEnvironment.getApplication();
        catalogueWas = field(Catalog.class, "instance").get(null);
        field(Catalog.class, "instance").set(null, null);
        try {
            Sources.clear(app);
            Sources.put(app, "p0", "Home", new Source(Source.XTREAM, null, null, "http://provider.example:8080", "made-up", "made-up"));
            List<String> rows = new ArrayList<>();
            rows.add("c\tm\t1\tFilms");
            rows.add("m\t101\tGlass Harbour (2024)\t1\t\t7.8\t" + System.currentTimeMillis() + "\tmkv\t2024\t\t\t");
            Catalog.get(app).useForPreview(rows, new HashMap<>());
            // A title no longer there: its words, as before, and no ring.
            Intent gone = new Intent(app, VodActivity.class).putExtra(VodActivity.TITLE, "p0|m|999");
            VodActivity v = Robolectric.buildActivity(VodActivity.class, gone).setup().get();
            idle(100);
            View overlay = overlay(v);
            Words w = new Words();
            overlay.draw(w);
            assertTrue(w.said.toString(), w.said.contains("That isn't in your playlist any more."));
            assertFalse(v.ring.wanted());
            // Still finding it: no words in the middle, the ring instead.
            field(VodActivity.class, "error").set(v, "Finding it…");
            Exec.inline = false;
            w = new Words();
            overlay.draw(w);
            assertFalse(w.said.toString(), w.said.contains("Finding it…"));
            assertTrue(v.ring.wanted());
            idle(LoadingRing.SWITCH_QUIET_MS + 50);
            assertTrue(v.ring.up());
            // It didn't play after every copy: the words, the ring gone.
            field(VodActivity.class, "error").set(v, "It didn't play. OK to try again.");
            w = new Words();
            overlay.draw(w);
            assertTrue(w.said.toString(), String.join("", w.said).contains("It didn't play. OK to try again."));
            assertFalse(v.ring.wanted());
        } finally {
            field(Catalog.class, "instance").set(null, catalogueWas);
        }
    }

    private static View overlay(VodActivity v) throws Exception {
        return (View) field(VodActivity.class, "overlay").get(v);
    }

    // ---- no words while waiting, anywhere in the players ----------------------------------------------------------------

    private static File source(String name) {
        File f = new File("src/main/java/com/gathin/homefieldtv/" + name);
        return f.exists() ? f : new File("app/src/main/java/com/gathin/homefieldtv/" + name);
    }

    /** The words a waiting player used to show: none of them is left in a player's code or the app's strings. */
    private static final Pattern WAITING = Pattern.compile("\"[^\"]*(Reconnecting|Loading|Tuning|Buffering|Connecting|Starting|Opening)…[^\"]*\"");

    @Test public void noPlayerSaysItIsLoading() throws Exception {
        String[] players = {"LiveTv.java", "LiveScreen.java", "CatchupScreen.java", "VodActivity.java", "VodOverlay.java",
                "PlayerScreen.java", "PlayerBar.java", "InfoCard.java", "ChannelListScreen.java", "PlayChannel.java"};
        for (String p : players) {
            File f = source(p);
            assertTrue(f.getPath(), f.exists());
            String code = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            Matcher m = WAITING.matcher(code);
            assertFalse(p + " says " + (m.find() ? m.group() : ""), WAITING.matcher(code).find());
        }
        File strings = new File("src/main/res/values/strings.xml");
        if (!strings.exists()) strings = new File("app/src/main/res/values/strings.xml");
        String s = new String(Files.readAllBytes(strings.toPath()), StandardCharsets.UTF_8);
        assertFalse(s.contains("Reconnecting") || s.contains("Loading…") || s.contains("Tuning"));
        // The film player's own words for finding it are all ones the ring takes the place of.
        String vod = new String(Files.readAllBytes(source("VodActivity.java").toPath()), StandardCharsets.UTF_8);
        Matcher m = Pattern.compile("error = [^;]*?\"([^\"]*…)\"").matcher(vod);
        int found = 0;
        while (m.find()) {
            found++;
            assertTrue(m.group(1), LoadingRing.waiting(m.group(1)));
        }
        assertTrue(found > 0);
    }
}
