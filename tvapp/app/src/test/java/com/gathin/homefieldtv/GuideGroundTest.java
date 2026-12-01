package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;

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
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;

import java.io.File;
import java.io.FileOutputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The TV guide's page in one colour, as the family asked ("get rid of the colour change in the background depending on
 * what programme I go over on the tv guide. Just have one colour for the background that I can pick in the settings"),
 * on both tiers, frame by frame with channels of very different stand-in colours: the ground never changes as the remote
 * runs down the channels or rests on one; it is Settings › Colour theme's ground under the dim, and a new theme shows on
 * it at once; the frosted panel over it takes that same colour. And what stays of the calm work: the programme panel's
 * picture held through a run of presses, the cells' lifts never dropping flat, and the other screens' grounds
 * cross-fading from what is on screen rather than snapping.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class GuideGroundTest {
    /** Stand-in channel colours: neighbours as unlike as the family's channels' tiles and pictures are. */
    static final int[] COLOURS = {0xFFE53935, 0xFF1E88E5, 0xFFFDD835, 0xFF43A047, 0xFF8E24AA, 0xFFFB8C00, 0xFF00897B, 0xFFD81B60,
            0xFF1A237E, 0xFFC0CA33, 0xFFECEFF1, 0xFF00ACC1, 0xFFFF7043};

    private Context app;
    private org.robolectric.android.controller.ActivityController<TvActivity> tv;
    private TvActivity a;
    private View root;
    private Bitmap screen;
    private GuideScreen guide;
    /** Each channel's stand-in picture's address. */
    private final List<String> urls = new ArrayList<>();
    private int themeP = -1, themeA = -1;

    @After public void after() {
        if (tv != null) tv.pause().stop().destroy();
        tv = null;
        if (themeP >= 0) {
            Theme.save(app, themeP, themeA);
            Theme.apply(themeP, themeA);
            themeP = -1;
        }
        Exec.inline = false;
        Motion.force(false);
        GuideScreen.forgetList();
        if (app != null) {
            Library.get(app).clear();
            Sources.clear(app);
        }
    }

    // ---- the stand-in guide -------------------------------------------------------------------------------------------

    /** A picture of a stand-in colour, lighter at one side and darker at the other. */
    private static String picture(File dir, int i, int colour) throws Exception {
        File f = new File(dir, "ground-" + i + ".png");
        if (!f.exists()) {
            Bitmap b = Bitmap.createBitmap(480, 270, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(b);
            c.drawColor(colour);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setShader(new RadialGradient(310, 110, 180, 0x60FFFFFF, 0, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, 480, 270, p);
            p.setShader(new RadialGradient(110, 210, 150, 0x90000000, 0, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, 480, 270, p);
            try (FileOutputStream o = new FileOutputStream(f)) {
                b.compress(Bitmap.CompressFormat.PNG, 100, o);
            }
        }
        return "file:" + f.getPath();
    }

    /**
     * Thirteen channels of half-hour programmes from an hour back to four on, each with its own stand-in picture for every
     * programme (130 of them: within the 240 ProgrammePictures keeps).
     */
    private void load() throws Exception {
        app = RuntimeEnvironment.getApplication();
        File dir = new File(app.getCacheDir(), "ground-standins");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        Sources.clear(app);
        Sources.put(app, "p0", "Riverside", new Source(Source.XTREAM, null, null, "http://provider.invalid:8080", "family", "test"));
        long now = System.currentTimeMillis(), half = 30 * 60_000L, from = now - now % half - 2 * half;
        List<Channel> chans = new ArrayList<>();
        Map<String, Guide.Schedule> guideOf = new HashMap<>();
        for (int i = 0; i < COLOURS.length; i++) {
            Channel ch = new Channel("c:" + (8000 + i), "Stand-in " + (i + 1), "Entertainment", "", "http://provider.invalid/live/" + i + ".ts", "",
                    null, null, 100 + i);
            chans.add(ch);
            long[] st = new long[10], en = new long[10];
            for (int k = 0; k < 10; k++) {
                st[k] = from + k * half;
                en[k] = st[k] + half;
            }
            guideOf.put(ch.key, MadeUpGuide.schedule(st, en));
        }
        Library.get(app).useForPreview(chans, guideOf);
        urls.clear();
        for (int i = 0; i < chans.size(); i++) {
            Guide.Schedule s = Library.get(app).schedule(chans.get(i).key);
            String url = picture(dir, i, COLOURS[i]);
            urls.add(url);
            for (int k = 0; k < s.start.length; k++) ProgrammePictures.preview(chans.get(i), s, k, url);
        }
    }

    /** The guide opened on its first channel, every picture a run shows read once (inline), then left to settle. */
    private void open(boolean lite) throws Exception {
        load();
        themeP = Theme.primary();
        themeA = Theme.accent();
        Motion.force(lite);
        Exec.inline = true;
        tv = Robolectric.buildActivity(TvActivity.class).setup();
        a = tv.get();
        idle();
        a.fromHome(new GuideScreen(a, null));
        idle();
        if (a.tabs().active()) a.tabs().leave();
        idle();
        guide = (GuideScreen) a.top();
        root = a.getWindow().getDecorView();
        FrameMeter.layout(root);
        screen = Bitmap.createBitmap(FrameMeter.W, FrameMeter.H, Bitmap.Config.ARGB_8888);
        for (int k = 0; k < COLOURS.length - 1; k++) {
            press(KeyEvent.KEYCODE_DPAD_DOWN);
            frame();
        }
        for (int k = 0; k < COLOURS.length - 1; k++) {
            press(KeyEvent.KEYCODE_DPAD_UP);
            frame();
        }
        Exec.inline = false;
        frames(90);
    }

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50));
        shadowOf(Looper.getMainLooper()).idle();
    }

    private void frame() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16));
        FrameMeter.layout(root);
        screen.eraseColor(0xFF000000);
        root.draw(new Canvas(screen));
    }

    private void frames(int n) {
        for (int i = 0; i < n; i++) frame();
    }

    private void press(int code) {
        long t = SystemClock.uptimeMillis();
        a.dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0));
        a.dispatchKeyEvent(new KeyEvent(t, t + 30, KeyEvent.ACTION_UP, code, 0));
    }

    /** The mean colour of a part of a picture. */
    private static int mean(Bitmap b, int x0, int y0, int x1, int y1) {
        long r = 0, g = 0, bl = 0, n = 0;
        for (int y = y0; y < y1; y += 3) {
            for (int x = x0; x < x1; x += 3) {
                int c = b.getPixel(x, y);
                r += (c >> 16) & 0xFF;
                g += (c >> 8) & 0xFF;
                bl += c & 0xFF;
                n++;
            }
        }
        return 0xFF000000 | (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (bl / n);
    }

    /** Where the page's ground shows with nothing over it: the left margin beside the rows, and above the band. */
    private static final int[][] GROUND_AT = {{6, 600, 60, 1000}, {700, 118, 1800, 130}};

    private static int ground(Bitmap b, int k) {
        int[] r = GROUND_AT[k];
        return mean(b, r[0], r[1], r[2], r[3]);
    }

    /** The programme's frosted panel where nothing is on it (its foot at the left). */
    private int panelSeen() {
        return mean(screen, 708, 430, 728, 456);
    }

    /** What a solid ground of the theme's colour draws there now (a ground of its own, off the screen). */
    private static int expectedGround(int k) {
        Ground g = new Ground(new View(RuntimeEnvironment.getApplication()));
        g.solid();
        Bitmap b = Bitmap.createBitmap(FrameMeter.W, FrameMeter.H, Bitmap.Config.ARGB_8888);
        g.draw(new Canvas(b), FrameMeter.W, FrameMeter.H);
        return ground(b, k);
    }

    /** The largest difference of one channel between two colours (0-255). */
    static int apart(int c1, int c2) {
        return Math.max(Math.abs(((c1 >> 16) & 0xFF) - ((c2 >> 16) & 0xFF)),
                Math.max(Math.abs(((c1 >> 8) & 0xFF) - ((c2 >> 8) & 0xFF)), Math.abs((c1 & 0xFF) - (c2 & 0xFF))));
    }

    private static String tier(boolean lite) {
        return lite ? "Lite" : "Full";
    }

    // ---- one colour, whatever the remote is on ----------------------------------------------------------------------------

    @Test public void theGroundNeverChangesAsTheRemoteMoves() throws Exception {
        for (boolean lite : new boolean[]{false, true}) {
            open(lite);
            Ground g = guide.previewGround();
            assertTrue(g.isSolid());
            int[] was = {ground(screen, 0), ground(screen, 1)};
            int panel = panelSeen();
            for (int k = 0; k < 2; k++) {
                assertTrue(tier(lite) + ": the theme's ground under the dim (" + Integer.toHexString(was[k]) + " for "
                        + Integer.toHexString(expectedGround(k)) + ")", apart(was[k], expectedGround(k)) <= 3);
            }
            // Ten presses 100 ms apart, then five taps 350 ms apart, then a rest of a second and a half; and Left and Right.
            List<Integer> presses = new ArrayList<>();
            for (int k = 0; k < 10; k++) presses.add(6);
            for (int k = 0; k < 5; k++) presses.add(22);
            int frames = 0;
            for (int gap : presses) {
                press(KeyEvent.KEYCODE_DPAD_DOWN);
                for (int f = 0; f < gap; f++, frames++) {
                    frame();
                    for (int k = 0; k < 2; k++) assertTrue(tier(lite) + ": the ground as it was", apart(was[k], ground(screen, k)) <= 1);
                    assertTrue(tier(lite) + ": the frosted panel as it was", apart(panel, panelSeen()) <= 1);
                }
            }
            press(KeyEvent.KEYCODE_DPAD_RIGHT);
            frames(10);
            press(KeyEvent.KEYCODE_DPAD_LEFT);
            for (int f = 0; f < 90; f++, frames++) {
                frame();
                for (int k = 0; k < 2; k++) assertTrue(tier(lite) + ": the ground as it was, at rest", apart(was[k], ground(screen, k)) <= 1);
                assertTrue(tier(lite) + ": the frosted panel as it was, at rest", apart(panel, panelSeen()) <= 1);
            }
            assertEquals("down at the last channel", COLOURS.length - 1, Library.get(app).lineup().indexOf(guide.focusedChannel()));
            // Nothing asked of it: no picture, no address, nothing fading.
            assertEquals("", g.url());
            assertNull(g.picture());
            assertNull(g.shader());
            System.out.println(String.format(Locale.UK, "GUIDE GROUND (%s): %d frames, the ground %s throughout", tier(lite), frames,
                    Integer.toHexString(was[0])));
            after();
        }
    }

    @Test public void theColourThemeSetsItAndShowsAtOnce() throws Exception {
        open(false);
        int before = ground(screen, 0), panel = panelSeen();
        // Settings › Colour theme: another primary (each of a few), kept and taken at once.
        int[] tried = {0, 4, 8, Theme.PRIMARIES.length - 1};
        for (int p : tried) {
            if (p == themeP) continue;
            Theme.save(app, p, themeA);
            Theme.apply(app);
            assertEquals(Theme.PRIMARIES[p].ground, Palette.GROUND);
            Ground.redrawTree(root);
            frame();
            int now = ground(screen, 0);
            System.out.println("GUIDE GROUND: " + Theme.PRIMARIES[p].name + " " + Integer.toHexString(now) + " (was " + Integer.toHexString(before) + ")");
            assertTrue(Theme.PRIMARIES[p].name + ": its ground (" + Integer.toHexString(now) + ")", apart(now, expectedGround(0)) <= 1);
            assertTrue(Theme.PRIMARIES[p].name + ": the frosted panel in its colour",
                    apart(panelSeen(), expectedPanel()) <= 4);
            if (Theme.PRIMARIES[p].ground != Theme.PRIMARIES[themeP].ground) {
                assertTrue(Theme.PRIMARIES[p].name + ": not the one before", apart(now, before) > 1 || apart(panelSeen(), panel) > 1);
            }
            // And it stays as the remote moves.
            for (int k = 0; k < 4; k++) {
                press(KeyEvent.KEYCODE_DPAD_DOWN);
                frames(8);
                assertTrue(apart(now, ground(screen, 0)) <= 1);
            }
        }
        // Made again as Settings has it (TvActivity.restartLook): the new guide in the chosen colour too.
        Theme.save(app, 0, themeA);
        tv.recreate();
        a = tv.get();
        idle();
        a.fromHome(new GuideScreen(a, null));
        idle();
        guide = (GuideScreen) a.top();
        root = a.getWindow().getDecorView();
        frames(4);
        assertEquals(Theme.PRIMARIES[0].ground, Palette.GROUND);
        assertTrue("made again in Indigo", apart(ground(screen, 0), expectedGround(0)) <= 1);
    }

    /** The frosted panel (MAT) over the theme's ground at its foot, as Frost draws it: the colour, then the fill. */
    private static int expectedPanel() {
        int behind = Palette.over(Palette.GROUND | 0xFF000000, Look07.DIM[1]);
        // The fill's gradient at the patch (about 93 % of the way down the 330 px panel).
        float t = (443f - GuideBand.CARD_Y) / (GuideBand.CARD_B - GuideBand.CARD_Y);
        int top = Look07.MAT_TOP[Look07.MAT], foot = Look07.MAT_FOOT[Look07.MAT];
        int alpha = Math.round((top >>> 24) + ((foot >>> 24) - (top >>> 24)) * t);
        int rgb = Theme.mix(top | 0xFF000000, foot | 0xFF000000, t);
        return Palette.over(behind, Palette.alpha(rgb, alpha));
    }

    @Test public void theFrostedPanelsTakeTheSameColour() throws Exception {
        for (boolean lite : new boolean[]{false, true}) {
            open(lite);
            Ground g = guide.previewGround();
            assertEquals(Palette.over(Palette.GROUND | 0xFF000000, Look07.DIM[1]), g.tintBehind());
            assertNull("no picture behind a panel", g.shader());
            assertTrue(tier(lite) + ": the panel (" + Integer.toHexString(panelSeen()) + ", " + Integer.toHexString(expectedPanel()) + ")",
                    apart(panelSeen(), expectedPanel()) <= 4);
            for (int k = 0; k < 6; k++) {
                press(KeyEvent.KEYCODE_DPAD_DOWN);
                frames(6);
                assertEquals(Palette.over(Palette.GROUND | 0xFF000000, Look07.DIM[1]), g.tintBehind());
                assertTrue(apart(panelSeen(), expectedPanel()) <= 4);
            }
            after();
        }
    }

    // ---- the shelves' header: a long playlist name fits ----------------------------------------------------------------

    @Test public void theShelvesHeaderFitsALongPlaylistName() throws Exception {
        load();
        // A provider's own long names: the playlist's group the guide is on, and others beside it as the pills.
        String longName = "UK | ENTERTAINMENT FHD/HD/SD ★ PREMIUM IPTV SERVICE (BACKUP 2) ▶ VIP";
        List<Channel> named = new ArrayList<>();
        Map<String, Guide.Schedule> guideOf = new HashMap<>();
        for (int i = 0; i < COLOURS.length; i++) {
            String key = "c:" + (8000 + i);
            String group = i % 3 == 0 ? longName : i % 3 == 1 ? "UK | SPORTS & EVENTS FHD/HD (PREMIUM) ▶ VIP SERVICE" : "Kids";
            Channel c = new Channel(key, "Stand-in " + (i + 1), group, "", "http://provider.invalid/live/" + i + ".ts", "", null, null, 100 + i);
            named.add(c);
            guideOf.put(key, Library.get(app).schedule(key));
        }
        Library.get(app).useForPreview(named, guideOf);
        com.gathin.homefieldtv.prefs.Look.setGuideStyle(app, com.gathin.homefieldtv.prefs.Look.GUIDE_SHELVES);
        try {
            Exec.inline = true;
            tv = Robolectric.buildActivity(TvActivity.class).setup();
            a = tv.get();
            idle();
            a.fromHome(new GuideScreen(a, null));
            idle();
            if (a.tabs().active()) a.tabs().leave();
            idle();
            guide = (GuideScreen) a.top();
            root = a.getWindow().getDecorView();
            FrameMeter.layout(root);
            screen = Bitmap.createBitmap(FrameMeter.W, FrameMeter.H, Bitmap.Config.ARGB_8888);
            // Each list in turn on screen (its name in "what it shows", its pill first), from the groups.
            press(KeyEvent.KEYCODE_DPAD_LEFT);
            idle();
            for (int k = 0; k < 6; k++) {
                press(KeyEvent.KEYCODE_DPAD_DOWN);
                idle();
                frame();
                GuideShelves s = guide.previewShelves();
                float[] head = s.previewHead();
                List<String> pills = s.previewPills();
                System.out.println("SHELVES HEAD: what it shows ends at " + Math.round(head[0]) + ", the pills begin at " + Math.round(head[1])
                        + ": " + pills);
                assertTrue("what it shows ends before the pills (" + head[0] + ", " + head[1] + ")",
                        head[0] <= head[1] - GuideShelves.HEAD_GAP + 1f);
                assertTrue("the pills on the screen: " + head[1], head[1] >= GuideShelves.HEAD_X);
                assertFalse("at least the list on screen as a pill", pills.isEmpty());
                for (String p : pills) {
                    assertTrue(p + ": " + Pills.pillWidth(p, true) / Ui.s, Pills.pillWidth(p, true) / Ui.s <= GuideShelves.PILL_W + 1f);
                }
            }
        } finally {
            com.gathin.homefieldtv.prefs.Look.setGuideStyle(app, com.gathin.homefieldtv.prefs.Look.GUIDE_GRID);
        }
    }

    // ---- what stays of the calm work ------------------------------------------------------------------------------------

    @Test public void thePanelsPictureIsHeldThroughARun() throws Exception {
        for (boolean lite : new boolean[]{false, true}) {
            open(lite);
            PanelArt art = guide.previewBand().art;
            int brought = art.brought;
            for (int k = 0; k < 10; k++) {
                press(KeyEvent.KEYCODE_DPAD_DOWN);
                frames(6);
            }
            int passed = art.brought - brought;
            assertTrue(tier(lite) + ": at most the first press's picture brought in, not one a channel: " + passed, passed <= 1);
            frames(60);
            assertTrue(tier(lite) + ": the picture of where it rests", art.brought - brought >= passed + 1);
            after();
        }
    }

    @Test public void restsAndCurves() {
        assertEquals(PanelArt.REST_MS, PanelArt.restFor(Long.MAX_VALUE));
        assertEquals(PanelArt.REST_MS, PanelArt.restFor(PanelArt.RUN_GAP_MS));
        assertEquals(PanelArt.REST_MS, PanelArt.restFor(100));
        assertEquals(437, PanelArt.restFor(350));
        assertEquals(PanelArt.RUN_REST_MS, PanelArt.restFor(500));
        assertEquals(0f, PanelArt.inOut(0f), 1e-6f);
        assertEquals(0.5f, PanelArt.inOut(0.5f), 1e-6f);
        assertEquals(1f, PanelArt.inOut(1f), 1e-6f);
        assertTrue(PanelArt.inOut(0.05f) < 0.001f);
        assertEquals(1f - PanelArt.inOut(0.3f), PanelArt.inOut(0.7f), 1e-5f);
    }

    @Test public void theLiftsNeverDropFlatOnARun() {
        Lift07 lift = new Lift07();
        GuideGrid.CellLift cells = new GuideGrid.CellLift();
        Object[] items = new Object[8];
        for (int i = 0; i < items.length; i++) items[i] = new Object();
        float[] was = new float[items.length], wasCell = new float[items.length];
        for (int k = 0; k < items.length + 4; k++) {
            Object focus = k < items.length ? items[k] : null;
            for (int f = 0; f < 6; f++) {
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16));
                lift.step(focus);
                cells.step(k < items.length ? k : -1, k < items.length ? 1000L * k : Long.MIN_VALUE);
                for (int i = 0; i < items.length; i++) {
                    float v = lift.of(items[i]), cv = cells.of(i, 1000L * i);
                    assertFalse("card " + i + " dropped flat from " + was[i], was[i] > 0.04f && v == 0f);
                    assertFalse("cell " + i + " dropped flat from " + wasCell[i], wasCell[i] > 0.04f && cv == 0f);
                    assertTrue("card " + i + ": " + was[i] + " to " + v, Math.abs(v - was[i]) <= 0.3f);
                    assertTrue("cell " + i + ": " + wasCell[i] + " to " + cv, Math.abs(cv - wasCell[i]) <= 0.3f);
                    was[i] = v;
                    wasCell[i] = cv;
                }
            }
        }
        // Back to one it just left: it turns round from where it is.
        lift.step(items[3]);
        for (int f = 0; f < 30; f++) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16));
            lift.step(items[3]);
        }
        assertEquals(1f, lift.of(items[3]), 0.02f);
    }

    /** A ground on its own over a whole screen: its mean colour (a spread of points). */
    private static int whole(Bitmap b) {
        return mean(b, 0, 0, b.getWidth(), b.getHeight());
    }

    @Test public void theOtherScreensGroundsCrossFadeFromWhatIsOnScreen() throws Exception {
        load();
        Motion.force(false);
        Bitmap shot = Bitmap.createBitmap(FrameMeter.W, FrameMeter.H, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(shot);
        Ground g = new Ground(new View(app));
        String A = urls.get(0), B = urls.get(1), C = urls.get(2);
        Exec.inline = true;
        for (String u : new String[]{B, C}) assertNotNull(Pics.get(u, FrameMeter.W, FrameMeter.H, Pics.BLUR, null));
        g.set(A);
        g.draw(c, FrameMeter.W, FrameMeter.H);
        Exec.inline = false;
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16));
        g.draw(c, FrameMeter.W, FrameMeter.H);
        int was = whole(shot), biggest = 0, normal = 0;
        // To B, then, a sixth of the way in (07's ease-out), sent on to C: never A or B drawn whole again.
        g.set(B);
        int[] seen = new int[80];
        for (int f = 0; f < 80; f++) {
            if (f == 12) g.set(C);
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16));
            boolean fading = g.draw(c, FrameMeter.W, FrameMeter.H);
            seen[f] = whole(shot);
            if (f == 79) assertFalse("settled", fading);
        }
        int finalC = seen[79];
        for (int f = 0; f < 80; f++) {
            int step = apart(f == 0 ? was : seen[f - 1], seen[f]);
            if (f >= 1 && f <= 11) normal = Math.max(normal, step);
            biggest = Math.max(biggest, step);
        }
        int first = apart(was, seen[0]), sent = apart(seen[11], seen[12]), then = apart(seen[12], seen[13]);
        System.out.println(String.format(Locale.UK, "CROSS-FADE: first frame %d, sent on %d then %d (its steps up to %d), biggest %d, to go %d",
                first, sent, then, normal, biggest, apart(seen[12], finalC)));
        assertTrue("the fade to B starts where A was: " + first, first <= 2);
        assertTrue("sent on from the mix as it was: " + sent + " (its steps " + normal + ")", sent <= normal + 2);
        assertTrue("07's ease-out from the mix: " + then, then <= apart(seen[12], finalC) / 8 + 2);
        assertTrue("no frame jumps (" + biggest + ")", biggest <= Math.max(12, apart(was, finalC) / 4));
    }
}
