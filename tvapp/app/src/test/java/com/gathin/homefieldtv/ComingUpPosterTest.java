package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Looper;
import android.view.View;

import com.gathin.broadcast.ComingUp;
import com.gathin.broadcast.ComingUpArt;
import com.gathin.broadcast.ComingUpPhotos;
import com.gathin.broadcast.ComingUpPoster;
import com.gathin.broadcast.ComingUpShots;
import com.gathin.broadcast.ComingUpView;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

/**
 * Coming up's poster look on Homefield TV, drawn by the app's own code (ComingUpPoster, ComingUpPhotos, ComingUpView):
 * each side's photo placed by his eyes and kept in its own half (clipped at the centre line, fading into the ground
 * lower down), the channel's logo under the time, a photo too small for the poster refused. Made-up clubs, channels and
 * pictures, made here.
 *
 * <p>Previews, only when PREVIEW_OUT names a folder holding coming-up-posters.json: real games, the clubs' crests and
 * this season's match photos as files of one's own (nothing is fetched, and none of it is in the repo), the pop-up and
 * the Sports row in both looks at 1080p and 4K, and each poster as big as the TV draws it. The channels' logos there
 * are plain stand-in tiles with the channels' names.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class ComingUpPosterTest {
    private static final int HOME = 0xFF00C000, AWAY = 0xFFC000C0, LOGO = 0xFFFFD000;
    private TimeZone was;

    @Before public void before() {
        was = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/London"));
        ComingUpPhotos.forgetHalves();
    }

    @After public void after() {
        ComingUpPhotos.forgetHalves();
        TimeZone.setDefault(was);
    }

    @Test public void eachPhotoStaysInItsHalfAndTheChannelsLogoIsUnderTheTime() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        File dir = new File(c.getCacheDir(), "poster-test");
        assertTrue(dir.isDirectory() || dir.mkdirs());
        ComingUp.Panel p = madeUp(System.currentTimeMillis());
        p.homePhoto = photo(dir, "home", HOME, 120f, 1f);
        p.awayPhoto = photo(dir, "away", AWAY, 120f, 1f);
        assertNotNull(p.homePhoto);
        assertNotNull(p.awayPhoto);
        float k = 1f, pad = ComingUpArt.RING * k;
        ComingUpPhotos.warm(Collections.singletonList(p), 1, k, pad);
        Map<String, Bitmap> pics = new HashMap<>();
        pics.put("logo", solid(LOGO, 240, 100));
        ComingUpPoster poster = new ComingUpPoster(c, ZoneId.of("Europe/London"));
        Bitmap b = poster.panel(p, k, false, false, true, System.currentTimeMillis(), (url, w, h) -> pics.get(url), false);
        assertFalse("both halves were made before it was drawn", poster.waiting());
        int ring = Math.round(pad), homeLeft = 0, homeRight = 0, awayLeft = 0, awayRight = 0;
        for (int y = 10; y < 300; y += 2) {
            for (int x = 2; x < ComingUpPoster.W - 2; x += 2) {
                int px = b.getPixel(ring + x, ring + y);
                if (near(px, HOME)) {
                    if (x < ComingUpPoster.CX) homeLeft++;
                    else homeRight++;
                }
                if (near(px, AWAY)) {
                    if (x > ComingUpPoster.CX) awayRight++;
                    else awayLeft++;
                }
            }
        }
        assertTrue("the home photo fills its half: " + homeLeft, homeLeft > 9000);
        assertTrue("the away photo fills its half: " + awayRight, awayRight > 9000);
        assertEquals("nothing of the home photo past the centre line", 0, homeRight);
        assertEquals("nothing of the away photo before the centre line", 0, awayLeft);
        // Lower down it fades into the ground (beside the column, where nothing is drawn over it).
        assertTrue(green(b.getPixel(ring + 30, ring + 120)) > green(b.getPixel(ring + 30, ring + 520)) + 80);
        // The channel's logo: in the column, under the time, nowhere else.
        int logoIn = 0, logoOut = 0;
        float colL = ComingUpPoster.CX - ComingUpPoster.COL_W / 2f, colR = ComingUpPoster.CX + ComingUpPoster.COL_W / 2f;
        for (int y = 0; y < ComingUpPoster.H; y++) {
            for (int x = 0; x < ComingUpPoster.W; x++) {
                if (!near(b.getPixel(ring + x, ring + y), LOGO)) continue;
                if (x > colL && x < colR && y > 440 && y < ComingUpPoster.COL_BOTTOM) logoIn++;
                else logoOut++;
            }
        }
        assertTrue("the logo drawn under the time: " + logoIn, logoIn > 600);
        assertEquals(0, logoOut);
        b.recycle();
        // The compact look shows the same logo.
        Bitmap compact = new ComingUpArt(c, ZoneId.of("Europe/London"))
                .panel(p, 1f, false, false, true, System.currentTimeMillis(), (url, w, h) -> pics.get(url), false);
        int logo = 0;
        for (int y = 0; y < compact.getHeight(); y += 2) {
            for (int x = 0; x < compact.getWidth(); x += 2) if (near(compact.getPixel(x, y), LOGO)) logo++;
        }
        assertTrue("the compact panel's logo: " + logo, logo > 100);
        compact.recycle();
    }

    @Test public void aCrestLostInItsKitsColourSitsOnADisc() {
        Context c = RuntimeEnvironment.getApplication();
        ComingUp.Panel p = madeUp(System.currentTimeMillis());
        p.homeCrest = "red";
        p.awayCrest = "red";
        p.homeKit = 0xFFD11317;
        p.awayKit = 0xFF1B3F8F;
        Map<String, Bitmap> pics = new HashMap<>();
        pics.put("red", solid(0xFFC8102E, 200, 200));
        Bitmap b = new ComingUpPoster(c, ZoneId.of("Europe/London"))
                .panel(p, 1f, false, false, true, System.currentTimeMillis(), (url, w, h) -> pics.get(url), false);
        int ring = Math.round(ComingUpArt.RING);
        // The home block (red on red): a light disc round the crest. The away block (red on blue): none.
        float home = 168f + 58f + 78f / 2f, away = home + 78f;
        assertTrue(near(b.getPixel(ring + Math.round(ComingUpPoster.CX), ring + Math.round(home - 31f)), 0xFFF7F7F7));
        assertTrue(near(b.getPixel(ring + Math.round(ComingUpPoster.CX - 31f), ring + Math.round(home)), 0xFFF7F7F7));
        assertFalse(near(b.getPixel(ring + Math.round(ComingUpPoster.CX), ring + Math.round(away - 30f)), 0xFFF7F7F7));
        assertTrue("the crest itself", near(b.getPixel(ring + Math.round(ComingUpPoster.CX), ring + Math.round(home)), 0xFFC8102E));
        b.recycle();
    }

    @Test public void aPhotoTooSmallForTheBiggestPosterIsRefused() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        File dir = new File(c.getCacheDir(), "poster-test");
        assertTrue(dir.isDirectory() || dir.mkdirs());
        // On a 4K screen the Sports row draws a poster 1.56 px a design px: his eyes 58 px apart there. Eyes 36 px apart
        // in the photo would be enlarged 1.6 times: refused (ComingUpShots.MAX_UP), the crest stays.
        float big = 2160f / 1080f * SportsScreen.COMING_K;
        assertNull(photo(dir, "small", HOME, 36f, big));
        assertNotNull("sharp enough on a 1080p screen", photo(dir, "small", HOME, 36f, big / 2f));
        assertNotNull(photo(dir, "big", HOME, 120f, big));
        // A photo cut off above his chin or at his brow is no poster's either.
        assertNull(ComingUpPhotos.prepareFile(raw(dir, "edge", HOME), new File(dir, "edge.jpg"), "https://example.invalid/edge.jpg",
                true, "Made Up", "test", 0L, 1f, 600f, 60f, 120f));
    }

    // ---- previews ----------------------------------------------------------------------------------------------------

    @Test public void previews() throws Exception {
        String dir = System.getProperty("preview.out", "");
        File root = new File(dir), data = new File(root, "coming-up-posters.json");
        assumeTrue(!dir.isEmpty() && data.isFile());
        Context c = RuntimeEnvironment.getApplication();
        JSONObject d = new JSONObject(new String(Files.readAllBytes(data.toPath()), StandardCharsets.UTF_8));
        Set<String> set = new HashSet<>();
        JSONArray s = d.optJSONArray("set");
        for (int i = 0; s != null && i < s.length(); i++) set.add(s.getString(i));
        // The photos made ready as this TV makes them: sharp enough for the biggest it draws (the Sports row, at 4K).
        float kMax = 2160f / 1080f * SportsScreen.COMING_K;
        File kept = new File(root, "kept");
        assertTrue(kept.isDirectory() || kept.mkdirs());
        List<ComingUp.Panel> games = games(d, root, kept, kMax);
        assertEquals(3, games.size());
        FilePics pics = new FilePics(root);
        StringBuilder notes = new StringBuilder();
        for (ComingUp.Panel p : games) {
            for (Object o : new Object[]{p.homePhoto, p.awayPhoto}) {
                ComingUpPhotos.Found f = (ComingUpPhotos.Found) o;
                notes.append(f.player).append(": kept ").append(f.w).append(" x ").append(f.h).append(", eyes ").append(Math.round(f.ed))
                        .append(" px apart, drawn at ").append(String.format(java.util.Locale.UK, "%.2f", ComingUpShots.up(f.ed, kMax)))
                        .append(" of its size on the 4K Sports row\n");
            }
        }
        Files.write(new File(root, "comingup-photos.txt").toPath(), notes.toString().getBytes(StandardCharsets.UTF_8));
        int[][] sizes = {{1920, 1080}, {3840, 2160}};
        for (String look : new String[]{ComingUp.COMPACT, ComingUp.POSTER}) {
            for (int[] size : sizes) {
                String tag = look + "-" + (size[1] == 2160 ? "4k" : "1080p");
                float k = size[1] / 1080f * ComingUp.POP_SCALE;
                if (ComingUp.poster(look)) ComingUpPhotos.warm(games, ComingUp.ACROSS, k, ComingUpArt.RING * k);
                ComingUpView v = popUp(c, games, look, set, pics, size[0], size[1]);
                save(over(frame(v, size[0], size[1])), new File(root, "comingup-" + tag + "-popup.png"));
                save(row(c, games, look, set, pics, size[1]), new File(root, "comingup-" + tag + "-sports-row.png"));
            }
        }
        // Each poster alone, as big as the TV draws it (the Sports row on a 4K screen), the first one the remote's.
        ComingUpPoster poster = new ComingUpPoster(c, ZoneId.of("Europe/London"));
        ComingUpPhotos.warm(games, games.size(), kMax, ComingUpArt.RING * kMax);
        for (int i = 0; i < games.size(); i++) {
            ComingUp.Panel p = games.get(i);
            Bitmap b = poster.panel(p, kMax, i == 0, set.contains(p.key), true, System.currentTimeMillis(), pics, true);
            save(b, new File(root, "comingup-poster-4k-" + (i + 1) + ".png"));
        }
    }

    /** The games of the preview's file as panels, each side's photo made ready from its file (his eyes as measured). */
    private static List<ComingUp.Panel> games(JSONObject d, File root, File kept, float kMax) throws Exception {
        List<ComingUp.Panel> out = new ArrayList<>();
        JSONArray a = d.getJSONArray("games");
        for (int i = 0; i < a.length(); i++) {
            JSONObject g = a.getJSONObject(i);
            ComingUp.Panel p = new ComingUp.Panel();
            p.key = g.getString("key");
            p.comp = g.getString("comp");
            p.compSlug = g.getString("compSlug");
            p.compLogo = g.getString("compLogo");
            p.home = g.getString("home");
            p.away = g.getString("away");
            p.homeTeam = g.getString("homeTeam");
            p.awayTeam = g.getString("awayTeam");
            p.homeCrest = g.getString("homeCrest");
            p.awayCrest = g.getString("awayCrest");
            p.homeKit = 0xFF000000 | Integer.parseInt(g.getString("homeKit"), 16);
            p.awayKit = 0xFF000000 | Integer.parseInt(g.getString("awayKit"), 16);
            p.start = Instant.parse(g.getString("start")).toEpochMilli();
            p.channel = g.getString("channel");
            p.channelLogo = "tile:" + p.channel;
            p.homePhoto = made(g.getJSONObject("homePhoto"), root, kept, kMax);
            p.awayPhoto = made(g.getJSONObject("awayPhoto"), root, kept, kMax);
            assertNotNull(p.home + "'s photo", p.homePhoto);
            assertNotNull(p.away + "'s photo", p.awayPhoto);
            out.add(p);
        }
        return out;
    }

    private static ComingUpPhotos.Found made(JSONObject o, File root, File kept, float kMax) throws Exception {
        String url = o.getString("url");
        File raw = new File(root, o.getString("file"));
        String name = raw.getName().replaceAll("\\.[a-z]+$", "");
        return ComingUpPhotos.prepareFile(raw, new File(kept, name + ".jpg"), url, true, o.getString("player"), "ESPN match photo",
                ComingUpShots.photoDay(url), kMax, (float) o.getDouble("cx"), (float) o.getDouble("cy"), (float) o.getDouble("ed"));
    }

    /** The pop-up in a look over a made-up pitch, at w x h, the first panel the remote's. */
    private static ComingUpView popUp(Context c, List<ComingUp.Panel> list, String look, Set<String> set, ComingUpArt.Pics pics,
                                      int w, int h) {
        ComingUpView v = new ComingUpView(c, ComingUpView.POPUP, true);
        v.setSound(false);
        v.setLook(look);
        v.setPics(pics);
        v.setHost(new ComingUpView.Host() {
            @Override public boolean isSet(ComingUp.Panel p) {
                return set.contains(p.key);
            }

            @Override public void press(ComingUp.Panel p) {
            }

            @Override public void closed() {
            }
        });
        // laid out first: the posters' photos are ready at the size it draws them (ComingUpPhotos.ready)
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, w, h);
        assertTrue(v.show(list));
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, w, h);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1500));
        return v;
    }

    /**
     * The Sports page's Coming up row as the hub draws it (SportsScreen.Hub.drawComing): its heading, three panels
     * across at COMING_K, the first the remote's (its ring and lift), on the page's dark ground; a screen h px high.
     */
    private static Bitmap row(Context c, List<ComingUp.Panel> list, String look, Set<String> set, ComingUpArt.Pics pics, int h) {
        float u = h / 1080f, k = u * SportsScreen.COMING_K, ring = ComingUpArt.RING * k;
        float slot = (ComingUpArt.W + 2f * ComingUpArt.RING) * SportsScreen.COMING_K, gap = 26f;
        int w = Math.round((60f + 3f * slot + 2f * gap + 60f) * u), hh = Math.round((50f + (ComingUpArt.H + 2f * ComingUpArt.RING) * SportsScreen.COMING_K + 70f) * u);
        Bitmap b = Bitmap.createBitmap(w, hh, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Paint g = new Paint(Paint.DITHER_FLAG);
        g.setShader(new LinearGradient(0, 0, 0, hh, 0xFF141B33, 0xFF080B16, Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, w, hh, g);
        Paint head = new Paint(Paint.ANTI_ALIAS_FLAG);
        head.setColor(0xFFFFFFFF);
        head.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        head.setTextSize(22f * u);
        head.setLetterSpacing(0.08f);
        cv.drawText("COMING UP ON YOUR CHANNELS", 70f * u, 46f * u, head);
        boolean poster = ComingUp.poster(look);
        if (poster) ComingUpPhotos.warm(list, list.size(), k, ring);
        ComingUpPoster pp = new ComingUpPoster(c, ZoneId.of("Europe/London"));
        ComingUpArt art = new ComingUpArt(c, ZoneId.of("Europe/London"));
        long now = System.currentTimeMillis();
        float top = 64f * u;
        for (int i = 0; i < list.size() && i < 3; i++) {
            ComingUp.Panel p = list.get(i);
            boolean focused = i == 0;
            Bitmap one = poster ? pp.panel(p, k, focused, set.contains(p.key), true, now, pics, false)
                    : art.panel(p, k, focused, set.contains(p.key), true, now, pics, false);
            float x = (60f + i * (slot + gap)) * u;
            cv.save();
            if (focused) cv.scale(1f + ComingUp.LIFT, 1f + ComingUp.LIFT, x + one.getWidth() / 2f, top + ring);
            cv.drawBitmap(one, x, top, null);
            if (focused) art.ring(cv, x, top, k, 1f);
            cv.restore();
            one.recycle();
        }
        return b;
    }

    // ---- made-up panels and pictures -----------------------------------------------------------------------------------

    private static ComingUp.Panel madeUp(long now) {
        ComingUp.Panel p = new ComingUp.Panel();
        p.key = "football:1";
        p.comp = "Premier League";
        p.compSlug = "eng.1";
        p.home = "Harbour Town";
        p.away = "Riverside";
        p.homeTeam = "9001";
        p.awayTeam = "9002";
        p.homeKit = 0xFFC8102E;
        p.awayKit = 0xFF1B3F8F;
        p.start = now + 26 * 3_600_000L;
        p.channel = "Northgate Sports 1";
        p.channelLogo = "logo";
        return p;
    }

    /** A made-up photo of one colour, his eyes ed px apart in its middle, made ready for posters drawn up to kMax. */
    private static ComingUpPhotos.Found photo(File dir, String name, int colour, float ed, float kMax) throws Exception {
        File raw = raw(dir, name, colour);
        return ComingUpPhotos.prepareFile(raw, new File(dir, name + ".jpg"), "https://example.invalid/" + name + ".jpg", true, "Made Up",
                "test", 0L, kMax, 600f, 500f, ed);
    }

    private static File raw(File dir, String name, int colour) throws Exception {
        File f = new File(dir, name + "-raw.png");
        Bitmap b = solid(colour, 1200, 1800);
        try (FileOutputStream o = new FileOutputStream(f)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
        b.recycle();
        return f;
    }

    private static Bitmap solid(int colour, int w, int h) {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        b.eraseColor(colour);
        return b;
    }

    private static boolean near(int px, int colour) {
        return (px >>> 24) > 240 && Math.abs(((px >> 16) & 0xFF) - ((colour >> 16) & 0xFF)) < 40
                && Math.abs(((px >> 8) & 0xFF) - ((colour >> 8) & 0xFF)) < 40 && Math.abs((px & 0xFF) - (colour & 0xFF)) < 40;
    }

    private static int green(int px) {
        return ((px >> 8) & 0xFF) - Math.max((px >> 16) & 0xFF, px & 0xFF);
    }

    /**
     * The preview's pictures from files (its folder's dl/), each decoded to fit the size asked (as the app's own cache
     * does); "tile:NAME" a plain stand-in for a channel's logo with its name on it.
     */
    static final class FilePics implements ComingUpArt.Pics {
        private final File root;
        private final Map<String, Bitmap> full = new HashMap<>(), fit = new HashMap<>();

        FilePics(File root) {
            this.root = root;
        }

        @Override public Bitmap get(String url, int w, int h) {
            String key = url + "|" + w + "x" + h;
            Bitmap had = fit.get(key);
            if (had != null && !had.isRecycled()) return had;
            Bitmap b;
            if (url.startsWith("tile:")) {
                b = tile(url.substring(5), w, h);
            } else {
                Bitmap src = full.get(url);
                if (src == null) {
                    src = BitmapFactory.decodeFile(new File(root, url).getPath());
                    if (src == null) return null;
                    full.put(url, src);
                }
                float s = Math.min(1f, Math.min(w / (float) src.getWidth(), h / (float) src.getHeight()));
                b = s >= 1f ? src : shrink(src, Math.max(1, Math.round(src.getWidth() * s)), Math.max(1, Math.round(src.getHeight() * s)));
            }
            fit.put(key, b);
            return b;
        }

        /** A plain tile about twice as wide as high, fitting w x h, the name in white on a slate ground. */
        private static Bitmap tile(String name, int w, int h) {
            int th = Math.max(8, Math.min(h, Math.round(w / 2.2f))), tw = Math.round(th * 2.2f);
            Bitmap b = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(b);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(0xFF33415E);
            RectF r = new RectF(0, 0, tw, th);
            c.drawRoundRect(r, th * 0.18f, th * 0.18f, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1f, th * 0.04f));
            p.setColor(0x99FFFFFF);
            r.inset(th * 0.03f, th * 0.03f);
            c.drawRoundRect(r, th * 0.16f, th * 0.16f, p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFFFFFFFF);
            p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            String[] lines = twoLines(name.toUpperCase(java.util.Locale.UK));
            float size = th * (lines.length == 1 ? 0.36f : 0.27f);
            p.setTextSize(size);
            float widest = 0f;
            for (String l : lines) widest = Math.max(widest, p.measureText(l));
            if (widest > tw * 0.86f) {
                size *= tw * 0.86f / widest;
                p.setTextSize(size);
            }
            float lineH = size * 1.15f, y = th / 2f - lineH * (lines.length - 1) / 2f + size * 0.35f;
            for (String l : lines) {
                c.drawText(l, (tw - p.measureText(l)) / 2f, y, p);
                y += lineH;
            }
            return b;
        }

        private static String[] twoLines(String s) {
            String[] w = s.split(" ");
            if (w.length < 3) return new String[]{s};
            int half = (w.length + 1) / 2;
            return new String[]{String.join(" ", java.util.Arrays.copyOfRange(w, 0, half)),
                    String.join(" ", java.util.Arrays.copyOfRange(w, half, w.length))};
        }

        private static Bitmap shrink(Bitmap src, int w, int h) {
            Bitmap b = src;
            while (b.getWidth() / 2 >= w && b.getHeight() / 2 >= h) {
                Bitmap half = Bitmap.createScaledBitmap(b, b.getWidth() / 2, b.getHeight() / 2, true);
                if (b != src) b.recycle();
                b = half;
            }
            Bitmap out = Bitmap.createScaledBitmap(b, w, h, true);
            if (b != src && out != b) b.recycle();
            return out;
        }
    }

    private static Bitmap frame(ComingUpView v, int w, int h) {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(b));
        return b;
    }

    /** The frame over a made-up pitch (the picture being watched). */
    private static Bitmap over(Bitmap top) {
        Bitmap b = Bitmap.createBitmap(top.getWidth(), top.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint g = new Paint();
        g.setShader(new LinearGradient(0, 0, 0, b.getHeight(), 0xFF2E7D32, 0xFF1B5E20, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, b.getWidth(), b.getHeight(), g);
        Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        line.setColor(0x66FFFFFF);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(b.getHeight() / 270f);
        for (int i = 1; i < 8; i++) c.drawLine(b.getWidth() * i / 8f, 0, b.getWidth() * i / 8f, b.getHeight(), line);
        c.drawCircle(b.getWidth() / 2f, b.getHeight() / 2f, b.getHeight() * 0.17f, line);
        c.drawBitmap(top, 0, 0, null);
        top.recycle();
        return b;
    }

    private static void save(Bitmap b, File f) throws Exception {
        try (FileOutputStream o = new FileOutputStream(f)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
        b.recycle();
    }
}
