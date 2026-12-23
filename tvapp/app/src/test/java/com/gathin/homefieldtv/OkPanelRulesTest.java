package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;

import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.TrackGroup;
import androidx.media3.common.Tracks;

import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.Guide;
import com.gathin.homefieldtv.engine.Library;
import com.gathin.homefieldtv.engine.MadeUpGuide;
import com.gathin.homefieldtv.engine.RecentChannels;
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

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The OK panel's three asks: Recently Watched always the last ten channels watched (five seconds counts; across
 * playlists; kept over a restart; a phone's shorter list merged, never shrinking it), the date and the clock at the top
 * right while the panel is up, and the format boxes right (the selected tracks only, nothing stale after a change, Atmos
 * only when it is, nothing invented from a name, remembered for the guide, the same on the card and the guide). Invented
 * channels.
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class OkPanelRulesTest {
    private ActivityController<TvActivity> tv;
    private Context made;

    @After public void after() {
        if (tv != null) tv.pause().stop().destroy();
        if (made != null) {
            MadeUpGuide.unload(made);
            ChannelMarks.forget(made);
        }
        tv = null;
        made = null;
        Exec.inline = false;
    }

    private static void idle(long ms) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static Object field(Object o, String name) throws Exception {
        java.lang.reflect.Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }

    private static void press(TvActivity a, int code) {
        long t = SystemClock.uptimeMillis();
        a.dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0));
        a.dispatchKeyEvent(new KeyEvent(t, t + 40, KeyEvent.ACTION_UP, code, 0));
    }

    /** n channels, the odd ones from a second playlist; the first one playing. */
    private TvActivity open(List<Channel> out, int n) {
        Exec.inline = true;
        Context app = RuntimeEnvironment.getApplication();
        made = app;
        ChannelMarks.forget(app);
        Sources.clear(app);
        Sources.put(app, "p0", "Riverside", new Source(Source.XTREAM, null, null, "http://provider.example:8080", "family", "test"));
        Sources.put(app, "p1", "Hillside", new Source(Source.XTREAM, null, null, "http://other.example:8080", "family", "test"));
        long now = System.currentTimeMillis(), half = 30 * 60_000L;
        Map<String, Guide.Schedule> guide = new HashMap<>();
        for (int i = 0; i < n; i++) {
            String key = (i % 2 == 0 ? "" : "p1:") + "k:" + (500 + i);
            Channel c = new Channel(key, "Channel " + (char) ('A' + i), "Entertainment", "", "http://provider.example/live/" + i + ".ts", "", null,
                    null, 101 + i);
            out.add(c);
            long[] st = new long[4], en = new long[4];
            for (int k = 0; k < 4; k++) {
                st[k] = now - now % half - half + k * half;
                en[k] = st[k] + half;
            }
            guide.put(c.key, MadeUpGuide.schedule(st, en));
        }
        Library lib = Library.get(app);
        lib.useForPreview(out, guide);
        lib.setPicks(new ArrayList<>(), new ArrayList<>());
        tv = Robolectric.buildActivity(TvActivity.class).setup();
        TvActivity a = tv.get();
        idle(400);
        a.watch(lib.byKey(out.get(0).key));
        idle(RecentChannels.COUNT_MS + 500);
        return a;
    }

    private static List<String> keys(List<Channel> cs) {
        List<String> out = new ArrayList<>();
        for (Channel c : cs) out.add(c.key);
        return out;
    }

    // ---- Recently Watched -----------------------------------------------------------------------------------------------

    @Test public void zappingThroughTwelveChannelsEachPlayingFiveSecondsShowsTheLastTenAcrossPlaylists() {
        List<Channel> ch = new ArrayList<>();
        TvActivity a = open(ch, 13);
        Library lib = Library.get(a);
        List<String> watched = new ArrayList<>();
        watched.add(a.live.channel().key);
        // Each of the other twelve in turn, from one playlist then the other (Up and Down stay inside the playing
        // channel's playlist while several are shown, Library.step, so the channels here are picked as the guide would).
        for (int i = 0; i < 12; i++) {
            a.tune(ch.get(i + 1));
            idle(RecentChannels.COUNT_MS + 200);
            assertEquals(ch.get(i + 1).key, a.live.channel().key);
            watched.add(a.live.channel().key);
        }
        // Newest first, never the one playing: the ten watched before it.
        List<String> want = new ArrayList<>(watched.subList(watched.size() - 11, watched.size() - 1));
        Collections.reverse(want);
        List<String> shown = keys(lib.recent(a.live.channel()));
        assertEquals(10, shown.size());
        assertEquals(want, shown);
        // Both playlists among them, each as its own key (its playlist plays it).
        boolean p0 = false, p1 = false;
        for (String k : shown) {
            p1 |= k.startsWith("p1:");
            p0 |= !k.startsWith("p1:");
        }
        assertTrue(p0 && p1);
        // A channel passed in under five seconds doesn't count: the one settled on before it heads the row.
        String settled = a.live.channel().key;
        press(a, KeyEvent.KEYCODE_DPAD_DOWN);
        idle(1000);
        String passed = a.live.channel().key;
        press(a, KeyEvent.KEYCODE_DPAD_DOWN);
        idle(RecentChannels.COUNT_MS + 200);
        List<String> after = keys(lib.recent(a.live.channel()));
        assertEquals(settled, after.get(0));
        assertNotEquals(passed, after.get(0));
    }

    @Test public void theRowStillHasTenWhenSomeKeptAreGoneAndOverARestart() {
        List<Channel> ch = new ArrayList<>();
        TvActivity a = open(ch, 13);
        Library lib = Library.get(a);
        // Kept: five channels the playlists no longer have, newest, then twelve that are there.
        List<String> kept = new ArrayList<>();
        for (int i = 0; i < 5; i++) kept.add("gone:" + i);
        for (int i = 1; i <= 12; i++) kept.add(ch.get(i).key);
        lib.setPicks(null, kept);
        assertEquals("not capped before the gone ones are left out", 10, lib.recent(ch.get(0)).size());
        // A restart: the app made again, the row as it was (kept on the TV).
        tv.pause().stop().destroy();
        tv = Robolectric.buildActivity(TvActivity.class).setup();
        idle(400);
        assertEquals(10, Library.get(tv.get()).recent(ch.get(0)).size());
        assertTrue(RecentChannels.KEEP >= 20);
    }

    @Test public void aPhonesShorterListIsMergedNeverShrinkingTheRow() {
        List<String> had = new ArrayList<>();
        for (int i = 0; i < 12; i++) had.add("k:" + i);
        List<String> theirs = Arrays.asList("k:40", "k:3");
        List<String> merged = com.gathin.homefieldtv.sync.TvLiveSync.mergedRecent(theirs, had);
        assertEquals("theirs first", "k:40", merged.get(0));
        assertTrue("nothing of this TV's lost", merged.containsAll(had));
        assertEquals(13, merged.size());
    }

    // ---- the clock ---------------------------------------------------------------------------------------------------

    @Test public void theDateAndClockShowWithThePanelAndGoWithIt() throws Exception {
        List<Channel> ch = new ArrayList<>();
        TvActivity a = open(ch, 4);
        java.lang.reflect.Field f = LiveScreen.class.getDeclaredField("clock");
        f.setAccessible(true);
        CornerClock clock = (CornerClock) f.get(a.top());
        // The card that came with the channel gone by itself: no panel, no clock.
        idle(10_000);
        assertFalse("no panel, no clock", clock.shown());
        // Zapping: the card pops up on each change, with no clock on it.
        press(a, KeyEvent.KEYCODE_DPAD_DOWN);
        idle(300);
        assertEquals(LiveScreen.BANNER, (int) (Integer) field(a.top(), "mode"));
        assertFalse("not on the change's card", clock.shown());
        press(a, KeyEvent.KEYCODE_DPAD_DOWN);
        idle(300);
        assertFalse("not while zapping", clock.shown());
        // OK: the panel with Recently Watched, the date and the clock with it; Back: both gone.
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        idle(300);
        assertEquals(LiveScreen.OVERLAY, (int) (Integer) field(a.top(), "mode"));
        assertTrue(clock.shown());
        assertTrue(clock.said(), clock.said().matches("[A-Z][a-z]+ \\d{1,2} [A-Z][a-z]+.*"));
        // Down from Recently Watched (its second row, then past it) to the settings bar: the clock stays.
        press(a, KeyEvent.KEYCODE_DPAD_DOWN);
        idle(300);
        if ((Integer) field(a.top(), "mode") == LiveScreen.OVERLAY) {
            press(a, KeyEvent.KEYCODE_DPAD_DOWN);
            idle(300);
        }
        assertEquals(LiveScreen.BAR, (int) (Integer) field(a.top(), "mode"));
        assertTrue("on the settings bar", clock.shown());
        press(a, KeyEvent.KEYCODE_BACK);
        idle(400);
        assertFalse(clock.shown());
        // MENU straight to the settings: with it too; and a channel change's card again: none.
        press(a, KeyEvent.KEYCODE_MENU);
        idle(300);
        assertEquals(LiveScreen.BAR, (int) (Integer) field(a.top(), "mode"));
        assertTrue(clock.shown());
        press(a, KeyEvent.KEYCODE_BACK);
        idle(400);
        press(a, KeyEvent.KEYCODE_DPAD_DOWN);
        idle(300);
        assertEquals(LiveScreen.BANNER, (int) (Integer) field(a.top(), "mode"));
        assertFalse("not on the change's card", clock.shown());
        assertEquals("Tue 2 Dec 14:50", CornerClock.words("Tue 2 Dec", "14:50"));
    }

    // ---- the format boxes ----------------------------------------------------------------------------------------------

    private static Format sound(String mime, String codecs, int channels, String label) {
        return new Format.Builder().setSampleMimeType(mime).setCodecs(codecs).setChannelCount(channels).setLanguage("en").setLabel(label).build();
    }

    @Test public void onlyTheSelectedSoundTrackCounts() {
        FormatWatch w = new FormatWatch(RuntimeEnvironment.getApplication(), (n, t) -> { });
        w.tv();
        w.fresh("Kestrel One HD", 0);
        Format v = new Format.Builder().setSampleMimeType(MimeTypes.VIDEO_H264).setWidth(1920).setHeight(1080).build();
        Format dd = sound(MimeTypes.AUDIO_E_AC3, null, 6, null), aac = sound(MimeTypes.AUDIO_AAC, "mp4a.40.2", 2, null);
        // Two sound tracks, the AAC stereo one chosen: no DD+ 5.1 from the one not chosen.
        Tracks t = new Tracks(Arrays.asList(
                new Tracks.Group(new TrackGroup(v), false, new int[]{C.FORMAT_HANDLED}, new boolean[]{true}),
                new Tracks.Group(new TrackGroup(dd, aac), false, new int[]{C.FORMAT_HANDLED, C.FORMAT_HANDLED}, new boolean[]{false, true})));
        w.onTracksChanged(t);
        assertEquals(Arrays.asList("1080p", "STEREO"), w.badges(0));
        // The DD+ one chosen instead: its own.
        t = new Tracks(Arrays.asList(
                new Tracks.Group(new TrackGroup(v), false, new int[]{C.FORMAT_HANDLED}, new boolean[]{true}),
                new Tracks.Group(new TrackGroup(dd, aac), false, new int[]{C.FORMAT_HANDLED, C.FORMAT_HANDLED}, new boolean[]{true, false})));
        w.onTracksChanged(t);
        assertEquals(Arrays.asList("1080p", "DOLBY DIGITAL+", "5.1"), w.badges(0));
        // Another channel: nothing of the last one's left until its own tracks are known.
        w.fresh("Harbour One", 0);
        assertTrue(w.badges(0).isEmpty());
        assertFalse(w.shown().known());
    }

    @Test public void atmosOnlyWhenItIsAndTheSoundSaidAsItIs() {
        assertEquals("a DD+ channel called ATMOS is DD+", Arrays.asList("DOLBY DIGITAL+", "5.1"),
                TrackFormats.soundBoxes(MimeTypes.AUDIO_E_AC3, null, null, "SPORTS UHD ATMOS", 6));
        assertEquals(Collections.singletonList("ATMOS"), TrackFormats.soundBoxes(MimeTypes.AUDIO_E_AC3_JOC, null, null, "", 6));
        assertEquals(Collections.singletonList("ATMOS"), TrackFormats.soundBoxes(MimeTypes.AUDIO_E_AC3, "ec+3", null, "", 6));
        assertEquals(Collections.singletonList("ATMOS"), TrackFormats.soundBoxes(MimeTypes.AUDIO_TRUEHD, null, "English Atmos", "", 8));
        assertEquals(Arrays.asList("DOLBY TRUEHD", "7.1"), TrackFormats.soundBoxes(MimeTypes.AUDIO_TRUEHD, null, null, "", 8));
        assertEquals(Arrays.asList("DOLBY DIGITAL", "5.1"), TrackFormats.soundBoxes(MimeTypes.AUDIO_AC3, null, null, "", 6));
        assertEquals("AAC: its channels alone", Collections.singletonList("STEREO"), TrackFormats.soundBoxes(MimeTypes.AUDIO_AAC, null, null, "", 2));
        assertEquals("MP2 mono", Collections.singletonList("MONO"), TrackFormats.soundBoxes(MimeTypes.AUDIO_MPEG_L2, null, null, "", 1));
        assertEquals("7.1", Collections.singletonList("7.1"), TrackFormats.soundBoxes(MimeTypes.AUDIO_AAC, null, null, "", 8));
        assertTrue("a TS stream's channels not said yet: nothing", TrackFormats.soundBoxes(MimeTypes.AUDIO_AAC, null, null, "", Format.NO_VALUE).isEmpty());
        // The Dolby boxes as the marks draw them: Dolby's mark and DD or DD+.
        assertEquals("[logo:DOLBY, text:DD+]", FormatMarks.pieces("DOLBY DIGITAL+").toString());
        assertEquals("[logo:DOLBY, text:DD]", FormatMarks.pieces("DOLBY DIGITAL").toString());
    }

    @Test public void aNameOnlyChannelHasNoInventedSoundAndAPlayedOneIsRemembered() {
        Context app = RuntimeEnvironment.getApplication();
        made = app;
        ChannelMarks.forget(app);
        Channel hd = new Channel("k:701", "Kestrel One HD", "Entertainment", "", "http://provider.example/live/1.ts", "", null, null, 1);
        List<String> marks = ChannelMarks.of(app, null, hd);
        assertEquals(Collections.singletonList(FormatMarks.quality("HD", 0)), marks);
        for (String m : marks) assertFalse(m, m.contains("5.1") || m.contains("STEREO") || m.contains("DOLBY") || m.contains("ATMOS"));
        // What it played as, once played: shown for it afterwards (the guide's panel and the card alike).
        ChannelMarks.remember(app, hd.key, Arrays.asList("1080p", "50 FPS", "DOLBY DIGITAL+", "5.1"));
        assertEquals(Arrays.asList("1080p", "50 FPS", "DOLBY DIGITAL+", "5.1"), ChannelMarks.of(app, null, hd));
        // Never another channel's.
        Channel other = new Channel("k:702", "Harbour One", "Entertainment", "", "http://provider.example/live/2.ts", "", null, null, 2);
        assertTrue(ChannelMarks.of(app, null, other).isEmpty());
    }

    @Test public void theGuideAndTheCardShowTheSameMarksAndNothingStaleAfterAChange() {
        List<Channel> ch = new ArrayList<>();
        TvActivity a = open(ch, 4);
        Channel first = a.live.channel();
        List<String> playing = LiveScreen.chips(a.live);
        assertFalse(playing.isEmpty());
        assertEquals("the card's and the guide's rule", ChannelMarks.of(a, a.live, first), playing);
        // Remembered for it once known.
        assertEquals(playing, ChannelMarks.remembered(a, first.key));
        // Another channel: the card shows its own, never the first one's tracks.
        press(a, KeyEvent.KEYCODE_DPAD_DOWN);
        idle(200);
        Channel now = a.live.channel();
        assertNotEquals(first.key, now.key);
        assertEquals(ChannelMarks.of(a, a.live, now), LiveScreen.chips(a.live));
        Set<String> seen = new HashSet<>(ChannelMarks.of(a, a.live, now));
        assertEquals(seen, new HashSet<>(LiveScreen.chips(a.live)));
    }
}
