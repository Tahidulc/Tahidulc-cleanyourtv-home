package com.gathin.tvhomephone.live;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.drawable.AnimatedVectorDrawable;
import android.os.Looper;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.media3.exoplayer.DefaultLoadControl;

import com.gathin.tvhomephone.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The family's three asks of 2 Dec: the channel preview wider (nearly edge to edge, so taller too) with the programme's
 * panel under it smaller (its description in three lines at most), the guide keeping its room; no Homefield logo on any
 * loader (the app's splash included), only the plain thin spinner when something is genuinely slow; and films with a
 * buffer of their own (2.5 s to start, a minute ahead) and the Wi-Fi held, the guide's rows kept by stable ids.
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w393dp-h852dp-port-xxhdpi")
public class WiderPreviewTest {
    private static Context c() {
        return RuntimeEnvironment.getApplication();
    }

    private static String read(String path) throws Exception {
        File f = new File("src/main/" + path);
        if (!f.exists()) f = new File("app/src/main/" + path);
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    // ---- the wider preview ---------------------------------------------------------------------------------------------

    @Test public void onA393dpPhoneThePreviewSpansNearlyTheWholeWidth() {
        Context c = c();
        assertEquals(8, Pin.SIDE_DP);
        assertEquals(377, Pin.phonePictureDp(393));
        assertTrue(Pin.phonePictureDp(393) >= 0.95f * 393);
        // Measured as the page lays it out: the phone's Pin across the screen, the picture in it.
        Library lib = Library.get(c);
        Inline picture = new Inline(c, lib, true);
        Pin pin = new Pin(c, lib, picture, () -> {});
        int screen = Ui.dp(c, 393);
        pin.measure(View.MeasureSpec.makeMeasureSpec(screen, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int pw = picture.getMeasuredWidth(), ph = picture.getMeasuredHeight();
        assertEquals(screen - 2 * Ui.dp(c, Pin.SIDE_DP), pw);
        assertTrue("at least 95 % of the screen: " + pw + " of " + screen, pw >= 0.95f * screen);
        // Its shape kept (16:9, Inline.TALLER as before), so wider is taller too: than at 12 dp a side.
        assertEquals(Math.round(pw * 9 / 16f * Inline.TALLER), ph);
        int before = Math.round((screen - 2 * Ui.dp(c, 12)) * 9 / 16f * Inline.TALLER);
        assertTrue(ph > before);
    }

    @Test public void thePreviewsVideoIsRoundedAsThePanelUnderIt() throws Exception {
        Context c = new android.view.ContextThemeWrapper(c(), R.style.Theme_TvHome);
        assertEquals(Details.PANEL_RADIUS_DP, Inline.CORNER_DP, 0f);
        for (boolean upright : new boolean[]{true, false}) {
            Inline in = new Inline(c, Library.get(c), upright);
            int w = Ui.dp(c, 377), h = Math.round(w * 9 / 16f * Inline.TALLER);
            in.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
            in.layout(0, 0, w, h);
            // Clipped to a rounded outline at the panel's radius, phone and tablet alike.
            assertTrue(in.getClipToOutline());
            android.graphics.Outline o = new android.graphics.Outline();
            in.getOutlineProvider().getOutline(in, o);
            assertEquals(Ui.dp(c, Details.PANEL_RADIUS_DP), o.getRadius(), 0.5f);
            android.graphics.Rect r = new android.graphics.Rect();
            assertTrue(o.getRect(r));
            assertEquals(new android.graphics.Rect(0, 0, w, h), r);
            // The video on a TextureView, which that outline clips (a SurfaceView's corners stay square), and every
            // overlay (the top line, the buttons, the spinner) inside the same rounded view.
            androidx.media3.ui.PlayerView video = in.view();
            assertTrue(video.getVideoSurfaceView() instanceof android.view.TextureView);
            List<View> all = new ArrayList<>();
            walk(in, all);
            boolean ring = false;
            for (View x : all) {
                assertFalse(x instanceof android.view.SurfaceView);
                ring |= x instanceof LoadingRing;
            }
            assertTrue(ring);
        }
        // The full screen and the film player keep their SurfaceView: only the preview is made on a TextureView.
        String dir = "java/com/gathin/tvhomephone/live/";
        assertTrue(read(dir + "Inline.java").contains("Video.texture(c, this)"));
        assertTrue(read("res/layout/live_preview_video.xml").contains("app:surface_type=\"texture_view\""));
        for (String p : new String[]{"PlayerActivity.java", "VodPlayerActivity.java", "TwoGamesActivity.java"}) {
            assertFalse(p, read(dir + p).contains("Video.texture") || read(dir + p).contains("texture_view"));
        }
    }

    @Test public void theProgrammesPanelIsSmallerWithThreeLinesOfDescriptionAtMost() throws Exception {
        Context c = new android.view.ContextThemeWrapper(c(), R.style.Theme_TvHome);
        Details d = new Details(c, Library.get(c), true, Details.DESC_LINES);
        TextView desc = (TextView) field(d, "desc"), title = (TextView) field(d, "title");
        assertEquals(3, Details.DESC_LINES);
        assertEquals(3, desc.getMaxLines());
        assertEquals(TextUtils.TruncateAt.END, desc.getEllipsize());
        assertEquals(1, title.getMaxLines());
        assertTrue("a smaller title", Details.TITLE_SP < 17f);
        assertEquals(Details.TITLE_SP, title.getTextSize() / c.getResources().getDisplayMetrics().scaledDensity, 0.01f);
        // The whole description is a tap away (the panel's sheet).
        assertTrue(d.hasOnClickListeners());
        assertTrue(read("java/com/gathin/tvhomephone/live/LiveTvFragment.java")
                .contains("new Details(c, lib, true, Details.DESC_LINES)"));
        // In the tablet's pane and band, the whole of it as before.
        Details pane = new Details(c, Library.get(c), false, Integer.MAX_VALUE);
        assertEquals(Integer.MAX_VALUE, ((TextView) field(pane, "desc")).getMaxLines());
    }

    @Test public void theGuideKeepsAboutTheRoomItHad() {
        // Upright on a 393 dp phone, the picture (6 over, 4 under) and the panel (its margins) over the guide: before, 12 dp
        // a side and a panel of at least 172 with 6 over and under; now SIDE_DP and DETAILS_MIN_DP with 4 over and under.
        float before = (393 - 24) * 9 / 16f * 1.18f + 10 + 172 + 12;
        float now = Pin.phonePictureDp(393) * 9 / 16f * Inline.TALLER + 10 + LiveTvFragment.DETAILS_MIN_DP + 8;
        assertTrue(LiveTvFragment.DETAILS_MIN_DP < 172);
        assertTrue("no less room for the guide: " + now + " over it, was " + before, now <= before);
        assertTrue("about the same: " + now + " vs " + before, before - now <= 24);
    }

    @Test public void aTabletsPictureIsWiderButCapped() {
        // 800 by 1280 dp at 2x: 70 % of the width less 8 dp (was 66 % less 12: 516 dp).
        int w = LiveTvFragment.tabletPicture(1600, 2560, 2f);
        assertEquals(1104, w);
        assertTrue(w > 1032);
        // A wide tablet: never past TABLET_PICTURE_MAX_DP.
        assertEquals(620 * 2, LiveTvFragment.tabletPicture(2400, 3200, 2f));
        // A short window: its height kept to 40 % of the screen's, so the guide under it stays usable.
        int s = LiveTvFragment.tabletPicture(1600, 1000, 2f);
        assertTrue(s * 9 / 16f <= 0.40f * 1000 + 1);
        // Never under the least.
        assertEquals(288 * 2, LiveTvFragment.tabletPicture(700, 500, 2f));
    }

    // ---- no Homefield logo on a loader ----------------------------------------------------------------------------------

    @Test public void noLoaderDrawsTheHomefieldLogo() throws Exception {
        String dir = "java/com/gathin/tvhomephone/live/";
        // The spinner and everything that shows it (the guide's picture, the full screen, films, two games, the playlist's
        // wait in the Live TV page) and the pull's dial: none of them names the app's icon.
        for (String p : new String[]{"LoadingRing.java", "Inline.java", "PlayerActivity.java", "VodPlayerActivity.java",
                "TwoGamesActivity.java", "TuningPull.java", "LiveTvFragment.java", "Pin.java", "Details.java"}) {
            String code = read(dir + p);
            assertFalse(p, code.contains("R.drawable.ic_app"));
        }
        assertFalse(read("res/drawable/loading_ring_arc.xml").contains("ic_app"));
        assertFalse(read("res/drawable/loading_ring.xml").contains("ic_app"));
        // The spinner is the arc alone.
        LoadingRing r = new LoadingRing(c());
        assertEquals(1, r.getChildCount());
        assertTrue(((ImageView) r.getChildAt(0)).getDrawable() instanceof AnimatedVectorDrawable);
    }

    @Test public void thePlaylistsWaitIsThePlainSpinnerOnlyOnceItIsSlow() {
        Context c = c();
        ViewGroup v = (ViewGroup) LiveTvFragment.loadingState(c);
        List<View> all = new ArrayList<>();
        walk(v, all);
        LoadingRing ring = null;
        TextView words = null;
        for (View x : all) {
            assertFalse("no stock spinner", x instanceof ProgressBar);
            if (x instanceof LoadingRing) ring = (LoadingRing) x;
            if (x instanceof TextView) words = (TextView) x;
            if (x instanceof ImageView) assertTrue(((ImageView) x).getDrawable() instanceof AnimatedVectorDrawable);
        }
        assertTrue(ring != null && words != null);
        // Nothing at all for the first four seconds.
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(LoadingRing.SWITCH_QUIET_MS - 100));
        assertFalse(ring.up());
        assertEquals(View.GONE, ring.getVisibility());
        assertEquals(0f, words.getAlpha(), 0f);
        // Then the spinner, its words with it.
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200));
        assertTrue(ring.up());
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(LoadingRing.FADE_IN_MS + 50));
        assertEquals(1f, words.getAlpha(), 0.01f);
    }

    @Test public void theAppStartsOnAPlainDarkSplashWithNoIcon() throws Exception {
        String v31 = read("res/values-v31/themes.xml");
        assertTrue(v31.contains("android:windowSplashScreenAnimatedIcon\">@drawable/splash_none"));
        assertTrue(v31.contains("android:windowSplashScreenBackground\">@color/ground"));
        assertFalse(read("res/drawable/splash_none.xml").contains("ic_app"));
        // As Android 12 and later read the app's theme.
        TypedArray a = c().obtainStyledAttributes(R.style.Theme_TvHome, new int[]{android.R.attr.windowSplashScreenAnimatedIcon});
        try {
            int icon = a.getResourceId(0, 0);
            assertEquals(R.drawable.splash_none, icon);
            assertNotEquals(R.drawable.ic_app, icon);
        } finally {
            a.recycle();
        }
    }

    // ---- films without buffering ----------------------------------------------------------------------------------------

    @Test public void filmsHaveABufferOfTheirOwnAndHoldTheWifi() throws Exception {
        assertEquals(2_500, Playback.FILM_START_MS);
        assertTrue(Playback.FILM_MAX_MS >= 50_000 && Playback.FILM_MAX_MS <= 60_000);
        assertTrue(Playback.FILM_START_MS < Playback.FILM_REBUFFER_MS && Playback.FILM_REBUFFER_MS < Playback.FILM_MIN_MS);
        assertTrue(Playback.FILM_MIN_MS < Playback.FILM_MAX_MS);
        DefaultLoadControl l = Playback.filmLoad();
        assertEquals(Playback.FILM_MIN_MS * 1000L, (long) field(l, "minBufferUs"));
        assertEquals(Playback.FILM_MAX_MS * 1000L, (long) field(l, "maxBufferUs"));
        assertEquals(2_500_000L, (long) field(l, "bufferForPlaybackUs"));
        assertEquals(Playback.FILM_REBUFFER_MS * 1000L, (long) field(l, "bufferForPlaybackAfterRebufferUs"));
        assertTrue((boolean) field(l, "prioritizeTimeOverSizeThresholds"));
        assertEquals(Playback.FILM_BACK_MS * 1000L, (long) field(l, "backBufferDurationUs"));
        // The film player is made with it, and holds the Wi-Fi while it plays; Two games uses Live TV's.
        String dir = "java/com/gathin/tvhomephone/live/";
        String vod = read(dir + "VodPlayerActivity.java");
        assertTrue(vod.contains(".setLoadControl(Playback.filmLoad())"));
        assertTrue(vod.contains("lock = new PlayLock(this, \"film\")"));
        assertTrue(vod.contains("player.addListener(lock.follow(player))"));
        assertTrue(read(dir + "TwoGamesActivity.java").contains(".setLoadControl(Playback.liveLoad())"));
        assertTrue(read(dir + "Playback.java").contains(".setLoadControl(liveLoad())"));
    }

    // ---- the guide's rows ----------------------------------------------------------------------------------------------

    @Test public void rowsKeepTheirIdsAcrossLists() {
        RowIds ids = new RowIds();
        ids.set(Arrays.asList("a", "b", "c"));
        long a = ids.at(0), b = ids.at(1);
        ids.set(Arrays.asList("c", "a", "d", "a", null));
        assertEquals(a, ids.at(1));
        assertNotEquals(b, ids.at(2));
        // Twice in one list, or with no key: by its place, never another row's.
        java.util.Set<Long> seen = new java.util.HashSet<>();
        for (int i = 0; i < 5; i++) assertTrue(seen.add(ids.at(i)));
        // Channels, programmes found and headings never share a key.
        Channel ch = new Channel("x:1", "One", "", "", "", "", "", "", 0);
        List<Object> items = Arrays.asList(ch, R.string.live_nothing_found, "x:1");
        assertEquals(Arrays.asList("cx:1", "r" + R.string.live_nothing_found, "tx:1"), LiveTvFragment.rowKeys(items));
    }

    @Test public void theGuideAndListsAreSetUpNotToLayOutAgainOrRebindNeedlessly() throws Exception {
        String dir = "java/com/gathin/tvhomephone/live/";
        String grid = read(dir + "GuideGrid.java"), frag = read(dir + "LiveTvFragment.java");
        assertTrue(grid.contains("rows.setHasFixedSize(true)"));
        assertTrue(grid.contains("adapter.setHasStableIds(true)"));
        // The names' expressions once per name, not on every bind.
        assertTrue(grid.contains("labels.get(c.name)"));
        assertFalse(read(dir + "GuideLook.java").contains(".replaceAll(\"^"));
        assertTrue(frag.contains("r.setHasFixedSize(true)"));
        assertTrue(frag.contains("strip.setHasFixedSize(true)"));
        assertTrue(read(dir + "CategoryPanel.java").contains("list.setHasFixedSize(true)"));
        assertEquals("BBC ONE", GuideLook.shortName("UK: BBC One HD"));
    }

    private static void walk(View v, List<View> out) {
        out.add(v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) walk(((ViewGroup) v).getChildAt(i), out);
    }

    private static Object field(Object o, String name) throws Exception {
        Class<?> k = o.getClass();
        while (k != null) {
            try {
                Field f = k.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(o);
            } catch (NoSuchFieldException e) {
                k = k.getSuperclass();
            }
        }
        throw new NoSuchFieldException(name);
    }
}
