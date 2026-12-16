package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebView;
import android.widget.FrameLayout;

import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;

import com.gathin.homefieldtv.breaks.BreakPlan;
import com.gathin.homefieldtv.breaks.BreakWindows;
import com.gathin.homefieldtv.breaks.ClipFeeds;
import com.gathin.homefieldtv.breaks.Promo;
import com.gathin.homefieldtv.sports.Game;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowWebView;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A break's programme as it plays (BreakProgramme), its clock the test's: on its own after the break began (its dip), a
 * sting, the highlights in YouTube's player (a page of the app's identity, the player shown only while a clip plays and
 * nothing of the programme's over it), a clip the player refuses let go for the next, the stats after a sting, the
 * hand-back ending just as the programme is back, the live sound back exactly where it was; Back at once; the picture's
 * own sign of the return; the stats alone where the TV can't play two pictures; the intro handing on. Made-up clubs,
 * people and videos, stand-in pictures; YouTube's player is played by the test (what it says through the page's bridge).
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
@OptIn(markerClass = UnstableApi.class)
public class BreakProgrammeFlowTest {
    private static final String[] IDS = {"Aaaaaaaaaa1", "Bbbbbbbbbb2", "Cccccccccc3", "Dddddddddd4"};
    private Context app;
    private ExoPlayer live;
    private FrameLayout root;
    private final List<String> played = new ArrayList<>(), notes = new ArrayList<>();
    private String doneWhy;
    private long doneAt = -1;
    private boolean covering;

    /** The programme's wall clock, the test's: a day's time plus the looper's own clock (it moves as the test idles). */
    private static long now() {
        return BreakProgramme.wall.getAsLong();
    }

    @Before public void setUp() {
        BreakProgramme.wall = () -> 1_780_000_000_000L + android.os.SystemClock.uptimeMillis();
        app = RuntimeEnvironment.getApplication();
        Type.init(app);
        Ui.init(app);
        app.getSharedPreferences("scoreboard", Context.MODE_PRIVATE).edit().clear().commit();
        BoardPrefs.setSwishOn(app, false);
        live = new ExoPlayer.Builder(app).build();
        live.setVolume(0.7f);
        root = new FrameLayout(app);
    }

    @After public void after() {
        BreakProgramme.wall = System::currentTimeMillis;
        if (live != null) live.release();
        app.getSharedPreferences("scoreboard", Context.MODE_PRIVATE).edit().clear().commit();
    }

    private static void idle(long ms) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
    }

    private final BreakProgramme.Host host = new BreakProgramme.Host() {
        @Override public ExoPlayer live() {
            return live;
        }

        @Override public boolean passedThrough() {
            return false;
        }

        @Override public void covering(boolean on) {
            covering = on;
        }

        @Override public void done(String why) {
            doneWhy = why;
            doneAt = now();
        }

        @Override public void played(String videoId) {
            played.add(videoId);
        }

        @Override public void note(String words) {
            notes.add(now() % 1_000_000L + ": " + words);
        }
    };

    private static Promo.Person person(String name) {
        return new Promo.Person(name, "https://photos.example/" + name.toLowerCase().replace(' ', '-') + ".png");
    }

    /** What a half-time break has: the clubs' clips (clips of them), the match so far's pages (stats) with their photos. */
    private static BreakPrep.Ready ready(int clips, boolean stats) {
        Game g = new Game();
        g.id = "770019";
        g.slug = "eng.1";
        g.league = g.leagueName = "Premier League";
        g.home = "WHI";
        g.away = "RIV";
        g.homeName = "Whitebrook";
        g.awayName = "Riverside";
        Promo.Facts f = new Promo.Facts();
        f.when = Promo.HALF;
        f.home.name = "Whitebrook";
        f.away.name = "Riverside";
        f.homeScore = 1;
        f.awayScore = 0;
        f.goals.add(new String[]{"23'", "Ada Stone", "h", ""});
        f.stats.add(new String[]{"Possession", "58%", "42%"});
        f.stats.add(new String[]{"Shots", "7", "3"});
        f.stats.add(new String[]{"Expected goals", "1.12", "0.31"});
        Promo.Person a = person("Ada Stone"), b = person("Bo Reed");
        a.role = "h";
        b.role = "a";
        a.rating = "8.1";
        b.rating = "7.2";
        f.standouts.add(a);
        f.standouts.add(b);
        Map<String, Bitmap> pics = new HashMap<>();
        for (String u : Promo.photos(f)) pics.put(u, Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888));
        List<Integer> pages = stats ? Promo.pages(f, pics.keySet(), null) : Collections.emptyList();
        List<ClipFeeds.Clip> list = new ArrayList<>();
        for (int i = 0; i < clips; i++) {
            list.add(new ClipFeeds.Clip(IDS[i], "Whitebrook v Riverside | Highlights " + i, "UCwhitebrookwhitebrook00",
                    ClipFeeds.CLUB_START, ClipFeeds.MEETING, 0L));
        }
        return new BreakPrep.Ready(g, stats ? f : null, pics, pages, new ArrayList<>(), list, null, "pl", "Premier League",
                new int[]{0xFF1F4BD8, 0xFF0B1E66});
    }

    @Nullable
    private static <T extends View> T find(View v, Class<T> k) {
        if (k.isInstance(v)) return k.cast(v);
        if (!(v instanceof ViewGroup)) return null;
        ViewGroup g = (ViewGroup) v;
        for (int i = 0; i < g.getChildCount(); i++) {
            T t = find(g.getChildAt(i), k);
            if (t != null) return t;
        }
        return null;
    }

    private ClipPlayer.Bridge bridge(WebView w) {
        ShadowWebView sw = shadowOf(w);
        Object b = sw.getJavascriptInterface("Homefield");
        assertNotNull("the page's bridge", b);
        return (ClipPlayer.Bridge) b;
    }

    /** Nothing of the programme's shows while YouTube's player does: the player the top view, everything else hidden. */
    private void onlyThePlayerShows(WebView w) {
        ViewGroup layer = (ViewGroup) root.getChildAt(0);
        assertEquals(View.VISIBLE, w.getVisibility());
        assertSame("the player on top", w, layer.getChildAt(layer.getChildCount() - 1));
        assertEquals(View.INVISIBLE, find(layer, BreakSting.class).getVisibility());
        assertEquals(View.INVISIBLE, find(layer, PromoView.class).getVisibility());
        assertEquals(0f, find(layer, IntroOverlay.SkipHint.class).getAlpha(), 0f);
    }

    @Test public void onItsOwnHighlightsThenTheStatsThenBackJustAsTheProgrammeIs() {
        long t0 = now();
        BreakProgramme prog = new BreakProgramme(app, root, ready(3, true), BreakWindows.HALF_TIME, t0, false, true, host);
        assertTrue(prog.waiting());
        assertNull("no web view before the break's programme begins", find(root, WebView.class));
        prog.startFresh();
        assertEquals(BreakProgramme.DIP, prog.phase());
        WebView w = find(root, WebView.class);
        assertNotNull("the player made as it begins", w);
        assertEquals("hidden until a clip plays", View.INVISIBLE, w.getVisibility());
        // the page is the app's: its address the app's identity, YouTube's own embed in it
        ShadowWebView.LoadDataWithBaseURL page = shadowOf(w).getLastLoadDataWithBaseURL();
        assertEquals("https://" + app.getPackageName() + "/", page.baseUrl);
        assertTrue(page.data.contains("https://www.youtube.com/embed/" + IDS[0] + "?"));
        ClipPlayer.Bridge yt = bridge(w);
        yt.ready();
        yt.state(ClipPlayer.CUED, 0, 600.0);
        idle(BreakProgramme.DIP_MS + 100);

        // on: the live sound at nothing under it, the picture covered, a sting into the highlights
        assertEquals(BreakProgramme.ON, prog.phase());
        assertTrue(covering);
        assertEquals(0f, live.getVolume(), 0f);
        assertEquals(View.VISIBLE, find(root, BreakSting.class).getVisibility());
        assertEquals(View.INVISIBLE, w.getVisibility());

        // the first clip, the player alone on the screen
        idle(BreakPlan.STING_MS + 50);
        onlyThePlayerShows(w);
        yt.state(ClipPlayer.PLAYING, 0, 600.0);
        idle(20);
        assertEquals(Collections.singletonList(IDS[0]), played);
        idle(30_000);
        // ended where it was cued to (the player's own end): the short sting, then the next
        yt.state(ClipPlayer.ENDED, 0, 0.0);
        idle(20);
        assertEquals(View.INVISIBLE, w.getVisibility());
        assertEquals(View.VISIBLE, find(root, BreakSting.class).getVisibility());
        idle(BreakPlan.GAP_MS + 20);
        onlyThePlayerShows(w);
        // its owner doesn't let it play here: the next, after the short sting
        yt.error(150, 0);
        idle(20);
        assertEquals(View.INVISIBLE, w.getVisibility());
        idle(BreakPlan.GAP_MS + 20);
        onlyThePlayerShows(w);
        yt.state(ClipPlayer.PLAYING, 0, 600.0);
        idle(20);
        assertEquals(java.util.Arrays.asList(IDS[0], IDS[2]), played);

        // the highlights' 75 s up: stopped, a sting, then the stats
        long clipsEnd = t0 + BreakProgramme.DIP_MS + BreakPlan.STING_MS + BreakPlan.FIRST_CLIPS_MS;
        idle(clipsEnd - now() + 50);
        assertEquals(View.INVISIBLE, w.getVisibility());
        assertEquals(String.join("\n", notes), View.VISIBLE, find(root, BreakSting.class).getVisibility());
        idle(BreakPlan.STING_MS + 50);
        assertEquals(View.VISIBLE, find(root, PromoView.class).getVisibility());
        assertEquals(View.INVISIBLE, w.getVisibility());

        // the programme seen ahead, back in 40 s: the hand-back ends just then, the channel's sound as it was
        long back = now() + 40_000L;
        prog.backAt(back);
        idle(back - BreakPlan.HAND_BACK_MS - now() + 50);
        assertEquals(View.VISIBLE, find(root, BreakSting.class).getVisibility());
        assertEquals(View.INVISIBLE, find(root, PromoView.class).getVisibility());
        assertTrue(prog.active());
        idle(BreakPlan.HAND_BACK_MS + 100);
        assertFalse(prog.active());
        assertEquals("handed back to the channel", doneWhy);
        assertTrue("gone as the programme is back: " + (doneAt - back), Math.abs(doneAt - back) <= 120);
        assertEquals(0.7f, live.getVolume(), 0f);
        assertFalse(covering);
        assertEquals(0, root.getChildCount());
        assertTrue("YouTube's player let go", shadowOf(w).wasDestroyCalled());
    }

    @Test public void backReturnsToTheChannelAtOnce() {
        long t0 = now();
        BreakProgramme prog = new BreakProgramme(app, root, ready(2, true), BreakWindows.BUILD_UP, t0, false, true, host);
        prog.startFresh();
        WebView w = find(root, WebView.class);
        idle(BreakProgramme.DIP_MS + BreakPlan.STING_MS + 100);
        onlyThePlayerShows(w);
        bridge(w).state(ClipPlayer.PLAYING, 0, 300.0);
        idle(5_000);
        prog.cancel("Back pressed");
        assertFalse(prog.active());
        assertEquals("Back pressed", doneWhy);
        assertEquals("the sound back exactly as it was", 0.7f, live.getVolume(), 0f);
        assertFalse(covering);
        assertEquals(0, root.getChildCount());
        assertTrue(shadowOf(w).wasDestroyCalled());
        // nothing left to come
        idle(120_000);
        assertEquals("Back pressed", doneWhy);
        assertEquals(0.7f, live.getVolume(), 0f);
    }

    @Test public void thePicturesOwnSignOfTheReturnEndsItThen() {
        BreakProgramme prog = new BreakProgramme(app, root, ready(2, true), BreakWindows.HALF_TIME, now(),
                false, true, host);
        prog.startFresh();
        idle(BreakProgramme.DIP_MS + BreakPlan.STING_MS + 5_000);
        long seen = now();
        prog.backNow("the channel's logo back");
        idle(BreakProgramme.BACK_MS + 50);
        assertFalse(prog.active());
        assertTrue(doneAt - seen <= BreakProgramme.BACK_MS + 50);
        assertEquals(0.7f, live.getVolume(), 0f);
    }

    @Test public void theStatsAloneWhereTheTvCantPlayTwoPictures() {
        BreakProgramme prog = new BreakProgramme(app, root, ready(3, true), BreakWindows.FULL_TIME, now(),
                false, false, host);
        prog.startFresh();
        assertNull("no web view made", find(root, WebView.class));
        idle(BreakProgramme.DIP_MS + BreakPlan.STING_MS + 100);
        assertEquals(View.VISIBLE, find(root, PromoView.class).getVisibility());
        assertTrue(played.isEmpty());
        prog.cancel("another channel");
        assertEquals(0.7f, live.getVolume(), 0f);
    }

    @Test public void threeClipsThatWontPlayTheStatsInstead() {
        BreakProgramme prog = new BreakProgramme(app, root, ready(4, true), BreakWindows.HALF_TIME, now(),
                false, true, host);
        prog.startFresh();
        WebView w = find(root, WebView.class);
        ClipPlayer.Bridge yt = bridge(w);
        idle(BreakProgramme.DIP_MS + BreakPlan.STING_MS + 50);
        for (int i = 0; i < BreakProgramme.MAX_FAILS; i++) {
            onlyThePlayerShows(w);
            // the page's own refusal of the embed
            yt.error(153, 0);
            idle(20);
        }
        // the rest left: a sting, then the stats, well before the highlights' time was up
        assertEquals(View.INVISIBLE, w.getVisibility());
        assertEquals(View.VISIBLE, find(root, BreakSting.class).getVisibility());
        idle(BreakPlan.STING_MS + 50);
        assertEquals(View.VISIBLE, find(root, PromoView.class).getVisibility());
        assertTrue(played.isEmpty());
        prog.cancel("Back pressed");
    }

    @Test public void aClipThatSaysNothingIsLetGo() {
        BreakProgramme prog = new BreakProgramme(app, root, ready(2, true), BreakWindows.HALF_TIME, now(),
                false, true, host);
        prog.startFresh();
        WebView w = find(root, WebView.class);
        idle(BreakProgramme.DIP_MS + BreakPlan.STING_MS + 50);
        onlyThePlayerShows(w);
        // no word from the player at all: let go after a while, the next at once (none has played: no short sting)
        idle(BreakProgramme.CLIP_START_MS + 50);
        onlyThePlayerShows(w);
        assertTrue(notes.toString(), String.join("\n", notes).contains(IDS[0] + " can't play here: no answer from the player"));
        // one on its way (an ad of YouTube's own first): given its time, never cut for ours
        bridge(w).state(ClipPlayer.BUFFERING, 0, 0.0);
        idle(BreakProgramme.CLIP_START_MS + 2_000);
        onlyThePlayerShows(w);
        assertFalse(String.join("\n", notes).contains(IDS[1] + " can't play here"));
        prog.cancel("Back pressed");
    }

    @Test public void afterTheIntroItTakesOverFromItsBlack() {
        BreakProgramme prog = new BreakProgramme(app, root, ready(2, true), BreakWindows.BUILD_UP, now(),
                false, true, host);
        // made while the intro plays: its first clip cued, hidden, nothing shown
        prog.arm();
        WebView w = find(root, WebView.class);
        assertNotNull(w);
        assertEquals(View.INVISIBLE, root.getChildAt(0).getVisibility());
        assertTrue(prog.waiting());
        // the intro played to its end, the live sound at nothing under it
        live.setVolume(0f);
        prog.handOn(0.7f, false);
        assertEquals(BreakProgramme.ON, prog.phase());
        assertEquals(View.VISIBLE, root.getChildAt(0).getVisibility());
        assertEquals(View.VISIBLE, find(root, BreakSting.class).getVisibility());
        assertTrue(covering);
        prog.cancel("Back pressed");
        assertEquals("the sound as it was before the intro", 0.7f, live.getVolume(), 0f);
    }
}
