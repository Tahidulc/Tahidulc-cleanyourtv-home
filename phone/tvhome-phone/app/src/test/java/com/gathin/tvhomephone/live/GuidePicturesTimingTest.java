package com.gathin.tvhomephone.live;

import static org.junit.Assert.assertEquals;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.os.Looper;

import com.gathin.broadcast.FakeHttp;
import com.gathin.broadcast.GuideWorld;
import com.gathin.broadcast.PicFetch;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The timing harness for one screen of the phone's guide pictures (GuideWorld: eight UK channels over three hours, the UK
 * catalogues and the pictures on a made-up server as slow as a home line: 60 ms to first byte, 120 ms to set up a
 * connection, 4 MB/s a connection, 12 MB/s the line): each card's picture found (ProgArt), then fetched, decoded and
 * placed at a card's size (ProgPics.FILL), from cold (nothing kept), from warm (the disk kept, nothing in memory: the app
 * opened again) and hot (in memory). Printed for the report.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34)
public class GuidePicturesTimingTest {
    /** A guide card: an hour's programme, a row's height on a phone (62 dp at 3x). */
    static final int CARD_W = 720, CARD_H = 186;
    private final Map<String, Long> times = new LinkedHashMap<>();
    private FakeHttp http;

    @After public void after() throws Exception {
        PicFetch.route = null;
        StringBuilder b = new StringBuilder("\nPHONE: ONE GUIDE SCREEN'S PICTURES (ms)\n");
        for (Map.Entry<String, Long> e : times.entrySet()) b.append(String.format(Locale.ROOT, "  %-58s %8d%n", e.getKey(), e.getValue()));
        System.out.println(b);
        if (http != null) http.close();
    }

    /** A made-up photo w wide (16:9) as a JPEG. */
    static byte[] photo(int w) {
        int h = w * 9 / 16;
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, w, h, Color.rgb(60, 120, 200), Color.rgb(230, 160, 90), Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);
        java.util.Random r = new java.util.Random(w);
        for (int i = 0; i < 300; i++) {
            p.setColor(Color.argb(90, r.nextInt(256), r.nextInt(256), r.nextInt(256)));
            c.drawCircle(r.nextInt(w), r.nextInt(h), 2 + r.nextInt(Math.max(3, w / 16)), p);
        }
        p.setColor(Color.rgb(40, 80, 40));
        c.drawOval(-w / 6f, h * 2 / 3f, w * 7 / 6f, h * 5 / 3f, p);
        p.setColor(Color.rgb(240, 200, 170));
        c.drawCircle(w * 0.65f, h * 0.35f, h / 6f, p);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.JPEG, 85, o);
        b.recycle();
        return o.toByteArray();
    }

    private static long ms(long t0) {
        return (System.nanoTime() - t0) / 1_000_000L;
    }

    private static void wipe(File d) {
        File[] all = d.listFiles();
        if (all != null) for (File f : all) {
            if (f.isDirectory()) wipe(f);
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
    }

    /** What the app holds in memory let go, as a new start of it would have it (the disk kept). */
    static void newSession(Context app) throws Exception {
        ProgArt.newSessionForTests(app);
        java.lang.reflect.Field mem = ProgPics.class.getDeclaredField("MEM");
        mem.setAccessible(true);
        ((android.util.LruCache<?, ?>) mem.get(null)).evictAll();
        java.lang.reflect.Field failed = ProgPics.class.getDeclaredField("FAILED");
        failed.setAccessible(true);
        ((Map<?, ?>) failed.get(null)).clear();
        com.bumptech.glide.Glide.get(app).clearMemory();
    }

    private static void idle() throws InterruptedException {
        shadowOf(Looper.getMainLooper()).idle();
        Thread.sleep(2);
    }

    private static List<Guide.Schedule> schedules(GuideWorld w) {
        List<Guide.Schedule> out = new ArrayList<>();
        for (int c = 0; c < GuideWorld.CHANNELS.length; c++) {
            Guide.Builder b = new Guide.Builder();
            long first = w.from - w.from % GuideWorld.HOUR - GuideWorld.HOUR;
            for (int k = 0; k < 7; k++) {
                long s = first + k * GuideWorld.HOUR;
                b.add(s, s + GuideWorld.HOUR, GuideWorld.title(c, s), "Made up for the pictures' timing.");
            }
            out.add(b.build());
        }
        return out;
    }

    /** The screen's pictures, its schedules as a new read of the guide makes them: {found (ms), on screen (ms)}. */
    private static long[] screen(Context app, List<Channel> chans, GuideWorld w) throws Exception {
        List<Guide.Schedule> sched = schedules(w);
        long t0 = System.nanoTime();
        int n = w.screen.size();
        String[] url = new String[n];
        int[] at = new int[n];
        while (true) {
            int left = 0;
            for (int k = 0; k < n; k++) {
                GuideWorld.Programme p = w.screen.get(k);
                Guide.Schedule s = sched.get(p.channel);
                at[k] = s.at(p.start + 1);
                if (url[k] == null) url[k] = ProgArt.of(app, chans.get(p.channel), s, at[k]);
                if (url[k] == null) left++;
            }
            if (left == 0) break;
            if (ms(t0) > 120_000) throw new AssertionError("the pictures were never found");
            idle();
        }
        long found = ms(t0);
        ProgPics.Made[] got = new ProgPics.Made[n];
        while (true) {
            int left = 0;
            for (int k = 0; k < n; k++) {
                if (got[k] == null) got[k] = ProgPics.get(app, url[k], CARD_W, CARD_H, ProgPics.FILL, null);
                if (got[k] == null) left++;
            }
            if (left == 0) break;
            if (ms(t0) > 180_000) throw new AssertionError("the pictures never came");
            idle();
        }
        // NONE: the card shows the channel's own (its logo on its colour) until a picture is found, never a blank.
        int shown = 0;
        for (ProgPics.Made m : got) if (m != ProgPics.NONE) shown++;
        return new long[]{found, ms(t0), shown};
    }

    @Test public void aGuideScreensPicturesTimed() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        http = new FakeHttp(60, 120, 4_000_000L, 12_000_000L);
        GuideWorld w = new GuideWorld(http, System.currentTimeMillis(), GuidePicturesTimingTest::photo);
        PicFetch.route = w.route();
        List<Channel> chans = new ArrayList<>();
        for (int c = 0; c < GuideWorld.CHANNELS.length; c++) {
            chans.add(new Channel("g:" + (7000 + c), GuideWorld.CHANNELS[c][0], "UK| Entertainment", "", "http://provider.invalid/" + c + ".ts",
                    "", null, null, 100 + c));
        }
        times.put("programmes on the screen", (long) w.screen.size());
        wipe(new File(app.getCacheDir(), "guide-pictures"));
        //noinspection ResultOfMethodCallIgnored
        new File(new File(app.getFilesDir(), "live"), "pictures.tsv").delete();
        Thread clear = new Thread(() -> com.bumptech.glide.Glide.get(app).clearDiskCache());
        clear.start();
        clear.join();
        newSession(app);
        http.resetCounts();
        long[] cold = screen(app, chans, w);
        times.put("cold: found", cold[0]);
        times.put("cold: on screen (" + http.requests.get() + " requests, " + http.bytes.get() / 1024 + " KB, " + cold[2]
                + " pictures, the rest the channel's own)", cold[1]);
        // The checks of what was shown unchecked, done in the background meanwhile (a placeholder replaced).
        long t0 = System.nanoTime(), quiet = t0;
        int seen = -1;
        while (ms(t0) < 30_000) {
            int n = http.requests.get();
            if (n != seen) {
                seen = n;
                quiet = System.nanoTime();
            } else if (ms(quiet) > 1_500) {
                break;
            }
            idle();
        }
        times.put("cold: checked afterwards, in the background (" + http.requests.get() + " requests in all)", ms(t0));
        times.put("cold: the log's line: " + PerfLog.last, 0L);
        newSession(app);
        http.resetCounts();
        long[] warm = screen(app, chans, w);
        times.put("warm: found", warm[0]);
        times.put("warm: on screen (" + http.requests.get() + " requests, " + warm[2] + " pictures)", warm[1]);
        assertEquals("every programme its picture once checked", w.screen.size(), warm[2]);
        http.resetCounts();
        long[] hot = screen(app, chans, w);
        times.put("hot: on screen (" + http.requests.get() + " requests)", hot[1]);
    }
}
