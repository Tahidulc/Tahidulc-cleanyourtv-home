package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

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
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Versa TV's row on Home: its tall posters whole, seven to a page, their words not covered once the picture is in; the
 * wide tiles back for every other row. And the camera's tile: never a broken green picture kept.
 * With PREVIEW_OUT set, Home is drawn there with it (posters from VERSA_POSTERS, a folder of PNGs, when given).
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi", application = android.app.Application.class)
public class VersaRowTest {
    @After public void after() {
        TapoStream.never = false;
        TapoMotion.never = false;
    }

    private static void idle(long ms) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static Object get(Object o, String n) throws Exception {
        Field f = HomeV2.class.getDeclaredField(n);
        f.setAccessible(true);
        return f.get(o);
    }

    private static void set(Object o, String n, int v) throws Exception {
        Field f = HomeV2.class.getDeclaredField(n);
        f.setAccessible(true);
        f.setInt(o, v);
    }

    private static Object call(Object o, String n, Class<?>[] t, Object... a) throws Exception {
        Method m = HomeV2.class.getDeclaredMethod(n, t);
        m.setAccessible(true);
        return m.invoke(o, a);
    }

    private static List<HomeV2.Tile> tiles(int n, boolean pictures) {
        List<HomeV2.Tile> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            HomeV2.Tile t = new HomeV2.Tile();
            t.title = "Reds v Blues " + (i + 1);
            t.heroTop = "VERSA TV";
            t.heroTitle = t.title;
            t.heroMeta = "Recommended";
            t.image = pictures ? "content://com.homefield.app.games/poster/" + i + ".png" : null;
            out.add(t);
        }
        return out;
    }

    @Test public void tallForVersaWideForTheRest() throws Exception {
        TapoStream.never = true;
        TapoMotion.never = true;
        Context c = RuntimeEnvironment.getApplication();
        for (File d : new File[]{c.getExternalFilesDir(null), c.getFilesDir()}) {
            d.mkdirs();
            try (FileOutputStream o = new FileOutputStream(new File(d, "config.json"))) {
                o.write("{\"launcher\":\"v2\"}".getBytes(StandardCharsets.UTF_8));
            }
        }
        MainActivity a = Robolectric.buildActivity(MainActivity.class).create().start().resume().visible().get();
        idle(3000);
        Field vf = MainActivity.class.getDeclaredField("v2");
        vf.setAccessible(true);
        HomeV2 v2 = (HomeV2) vf.get(a);

        // Pictures ready for ten of the twelve; the last two have none yet and keep their titles.
        BitmapCache cache = (BitmapCache) get(v2, "cache");
        List<HomeV2.Tile> games = tiles(12, true);
        File[] real = new File(System.getenv("VERSA_POSTERS") == null ? "/none" : System.getenv("VERSA_POSTERS")).listFiles((d, n) -> n.startsWith("p") && n.endsWith(".png"));
        for (int i = 0; i < 10; i++) {
            Bitmap b = real != null && real.length > 0 ? HomeV2.trim(BitmapFactory.decodeFile(real[i % real.length].getPath())) : Bitmap.createBitmap(300, 464, Bitmap.Config.ARGB_8888);
            if (real == null || real.length == 0) b.eraseColor(0xFF335577 + i * 9);
            cache.put(games.get(i).image + "@" + v2.px(HomeV2.TALL_W), b);
        }
        @SuppressWarnings("unchecked") Map<String, List<HomeV2.Tile>> rows = (Map<String, List<HomeV2.Tile>>) get(v2, "rows");
        rows.put(HomeV2.VERSA, games);
        rows.put("test.other.app", tiles(9, false));

        call(v2, "load", new Class<?>[]{String.class}, HomeV2.VERSA);
        idle(1000);
        LinearLayout row = (LinearLayout) get(v2, "row");
        assertTrue(v2.tallRow);
        assertEquals(12, row.getChildCount());
        assertEquals(v2.px(HomeV2.TALL_W), row.getChildAt(0).getLayoutParams().width);
        assertEquals(v2.px(HomeV2.TALL_H), row.getChildAt(0).getLayoutParams().height);
        // The foot of the row stays where the wide tiles' is, clear of the dock.
        FrameLayout.LayoutParams vp = (FrameLayout.LayoutParams) v2.viewport.getLayoutParams();
        assertEquals(v2.px(576 + HomeV2.WIDE_H + 52), vp.topMargin + vp.height, 2);
        // Seven whole ones fit in the window.
        assertTrue(12 + 7 * HomeV2.TALL_W + 6 * HomeV2.TILE_GAP < 1852);
        // and no sliver of the eighth.
        assertTrue(12 + 7 * (HomeV2.TALL_W + HomeV2.TILE_GAP) >= 1852);
        assertEquals(View.GONE, row.getChildAt(0).findViewWithTag("cap").getVisibility());
        assertEquals(View.VISIBLE, row.getChildAt(11).findViewWithTag("cap").getVisibility());

        set(v2, "zone", (int) Integer.valueOf(zone("Z_ROW")));
        set(v2, "rowIdx", 6);
        assertEquals(0, call(v2, "rowFirst", new Class<?>[0]));
        set(v2, "rowIdx", 7);
        assertEquals(7, call(v2, "rowFirst", new Class<?>[0]));
        set(v2, "rowIdx", 0);
        call(v2, "paint", new Class<?>[0]);
        idle(800);
        shot(a, "versa-row");
        // Match Day open above it: the posters make room.
        set(v2, "zone", zone("Z_MATCH"));
        call(v2, "roomForMatch", new Class<?>[]{boolean.class}, false);
        assertTrue(v2.viewport.getScaleY() < 0.85f);
        assertEquals(0f, v2.label.getTranslationY(), 0.01f);
        set(v2, "zone", zone("Z_ROW"));
        // Back to full size, whatever a section opening or closing does to the row's own animation at that moment.
        call(v2, "roomForMatch", new Class<?>[]{boolean.class}, true);
        v2.viewport.animate().cancel();
        v2.label.animate().cancel();
        idle(600);
        assertEquals(1f, v2.viewport.getScaleY(), 0.001f);
        assertEquals(-v2.px(HomeV2.TALL_H - HomeV2.WIDE_H), v2.label.getTranslationY(), 0.01f);
        // and from there straight to an app with wide tiles.
        set(v2, "zone", zone("Z_MATCH"));
        call(v2, "roomForMatch", new Class<?>[]{boolean.class}, true);

        call(v2, "load", new Class<?>[]{String.class}, "test.other.app");
        idle(1000);
        assertFalse(v2.tallRow);
        assertEquals(v2.px(HomeV2.WIDE_W), row.getChildAt(0).getLayoutParams().width);
        assertEquals(v2.px(576), ((FrameLayout.LayoutParams) v2.viewport.getLayoutParams()).topMargin);
        assertEquals(1f, v2.viewport.getScaleY(), 0.001f);
        assertEquals(0f, v2.label.getTranslationY(), 0.01f);
        set(v2, "rowIdx", 5);
        assertEquals(4, call(v2, "rowFirst", new Class<?>[0]));

        // Down from For you onto an app in the dock: its row comes up at once, with no Left and Right first.
        @SuppressWarnings("unchecked") List<FrameLayout> dock = (List<FrameLayout>) get(v2, "railViews");
        List<FrameLayout> had = new ArrayList<>(dock);
        dock.clear();
        for (String app : new String[]{HomeV2.VERSA, "test.other.app"}) {
            FrameLayout icon = new FrameLayout(a);
            icon.setTag(app);
            icon.addView(new View(a));
            icon.addView(new View(a));
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(v2.px(70), v2.px(70));
            lp.leftMargin = v2.px(dock.isEmpty() ? 160 : 1200);
            icon.setLayoutParams(lp);
            dock.add(icon);
        }
        rows.put("foryou", tiles(6, false));
        set(v2, "railSel", -1);
        set(v2, "rowIdx", 0);
        call(v2, "load", new Class<?>[]{String.class}, "foryou");
        idle(1000);
        assertFalse(v2.tallRow);
        set(v2, "zone", zone("Z_ROW"));
        call(v2, "downToDock", new Class<?>[0]);
        idle(1000);
        assertEquals(HomeV2.VERSA, get(v2, "mode"));
        assertTrue(v2.tallRow);
        // From an app's row, Down goes back to that app, whichever tile was in focus.
        set(v2, "zone", zone("Z_ROW"));
        set(v2, "rowIdx", 4);
        call(v2, "downToDock", new Class<?>[0]);
        assertEquals(0, get(v2, "railIdx"));
        assertEquals(HomeV2.VERSA, get(v2, "mode"));
        dock.clear();
        dock.addAll(had);
    }

    private static int zone(String n) throws Exception {
        Field f = HomeV2.class.getDeclaredField(n);
        f.setAccessible(true);
        return f.getInt(null);
    }

    @Test public void aBrokenCameraPictureIsNeverKept() {
        Bitmap b = Bitmap.createBitmap(480, 270, Bitmap.Config.ARGB_8888);
        b.eraseColor(0xFF00A000);
        Canvas cv = new Canvas(b);
        android.graphics.Paint p = new android.graphics.Paint();
        p.setColor(0xFF606468);
        cv.drawRect(0, 0, 160, 90, p);
        assertFalse(TapoHomeTile.clean(b));
        b.eraseColor(0xFF606468);
        assertTrue(TapoHomeTile.clean(b));
        b.eraseColor(Color.BLACK);
        assertFalse(TapoHomeTile.clean(b));
    }

    private static void shot(MainActivity a, String name) throws Exception {
        String dir = System.getProperty("preview.out", "");
        if (dir.isEmpty()) return;
        new File(dir).mkdirs();
        View root = a.getWindow().getDecorView();
        root.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 1920, 1080);
        Bitmap b = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888);
        root.draw(new Canvas(b));
        try (FileOutputStream o = new FileOutputStream(new File(dir, name + ".png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
    }
}
