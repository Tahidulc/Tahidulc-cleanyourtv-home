package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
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
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

/**
 * The phone's Coming up row (Sports: "Coming up on your channels") in the poster look, laid out for touch: poster cards a
 * little over half the screen wide and as tall as a poster (the next one peeking in), a tap on one doing what OK does;
 * the compact look's cards as before. Made-up clubs.
 *
 * <p>Previews, only when PREVIEW_OUT names a folder holding coming-up-posters.json (real games, crests and this season's
 * match photos as files of one's own: nothing is fetched, none of it is in the repo): the row in both looks on a phone
 * 411 dp wide. The channels' logos there are plain stand-in tiles with their names.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w411dp-h891dp-port-xxhdpi")
public class ComingUpPosterRowTest {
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

    @Test public void posterCardsAreALittleOverHalfTheScreenWideAndATapPressesOne() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        float dp = c.getResources().getDisplayMetrics().density;
        List<ComingUp.Panel> pressed = new ArrayList<>();
        int w = Math.round(411 * dp);
        float card = Math.max(ComingUpView.CARD_LEAST_DP, Math.min(ComingUpView.CARD_MOST_DP, 411 * 0.56f));
        List<ComingUp.Panel> games = madeUp();
        for (ComingUp.Panel p : games) photos(c, p, true, true);
        ComingUpPhotos.warm(games, games.size(), card * dp / ComingUpPoster.W, 0f);
        ComingUpView v = row(c, games, ComingUp.POSTER, new HashSet<>(), null, pressed);
        assertEquals("as tall as a poster card", Math.round(card * ComingUpPoster.H / ComingUpPoster.W * dp), v.getMeasuredHeight());
        assertTrue("a little over half the screen", card * dp > w * 0.5f && card * dp < w * 0.62f);
        // A tap in the first card's middle presses it.
        float x = 16f * dp + card * dp / 2f, y = v.getMeasuredHeight() / 2f;
        tap(v, x, y);
        assertEquals(1, pressed.size());
        assertEquals("football:0", pressed.get(0).key);
        // The compact look: its own cards.
        v.setLook(ComingUp.COMPACT);
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        assertEquals(Math.round(ComingUpArt.CARD_H * dp), v.getMeasuredHeight());
    }

    @Test public void aGameWithoutBothPlayersPhotosIsLeftOffThePosters() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        float dp = c.getResources().getDisplayMetrics().density;
        float k = Math.max(ComingUpView.CARD_LEAST_DP, Math.min(ComingUpView.CARD_MOST_DP, 411 * 0.56f)) * dp / ComingUpPoster.W;
        List<ComingUp.Panel> games = madeUp();
        photos(c, games.get(0), true, true);
        photos(c, games.get(1), true, false);
        photos(c, games.get(2), true, true);
        ComingUpPhotos.warm(games, games.size(), k, 0f);
        assertTrue(ComingUpPhotos.ready(games.get(0), k, 0f));
        assertFalse("one side without his photo: no crest in his place", ComingUpPhotos.ready(games.get(1), k, 0f));
        assertEquals(2, ComingUpPhotos.withPhotos(games).size());
        // A race (no clubs): as ever.
        ComingUp.Panel race = new ComingUp.Panel();
        race.sport = ComingUp.F1;
        assertTrue(ComingUpPhotos.ready(race, k, 0f));
        // The phone's row: only the games ready; the compact look (crests by design) all of them.
        int[] told = {-1};
        ComingUpView v = row(c, games, ComingUp.POSTER, new HashSet<>(), null, new ArrayList<>());
        assertEquals(java.util.Arrays.asList("football:0", "football:2"), keys(v.panels()));
        v.setLook(ComingUp.COMPACT);
        assertEquals(3, v.panels().size());
        v.setLook(ComingUp.POSTER);
        assertEquals(2, v.panels().size());
        // The missing photo comes and its half is made: the game comes in (the host told how many it shows).
        v.setHost(new ComingUpView.Host() {
            @Override public boolean isSet(ComingUp.Panel p) {
                return false;
            }

            @Override public void press(ComingUp.Panel p) {
            }

            @Override public void closed() {
            }

            @Override public void shown(int n) {
                told[0] = n;
            }
        });
        photos(c, games.get(1), false, true);
        ComingUpPhotos.warm(games, games.size(), k, 0f);
        v.setLook(ComingUp.COMPACT);
        v.setLook(ComingUp.POSTER);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(3, v.panels().size());
        assertEquals(3, told[0]);
        // Nothing ready: the pop-up doesn't come.
        ComingUp.Panel none = madeUp().get(0);
        ComingUpView pop = new ComingUpView(c, ComingUpView.POPUP, false);
        pop.setSound(false);
        pop.setLook(ComingUp.POSTER);
        assertFalse(pop.show(java.util.Collections.singletonList(none)));
        assertFalse(pop.isOut());
    }

    private static List<String> keys(List<ComingUp.Panel> list) {
        List<String> out = new ArrayList<>();
        for (ComingUp.Panel p : list) out.add(p.key);
        return out;
    }

    /** Made-up match photos (one colour each, his eyes in their middle) put on a panel's sides as asked. */
    private static void photos(Context c, ComingUp.Panel p, boolean home, boolean away) throws Exception {
        File dir = new File(c.getCacheDir(), "row-test");
        assertTrue(dir.isDirectory() || dir.mkdirs());
        for (int s = 0; s < 2; s++) {
            if (s == 0 ? !home : !away) continue;
            String name = p.key.replace(':', '-') + (s == 0 ? "-home" : "-away");
            File raw = new File(dir, name + "-raw.png");
            Bitmap b = Bitmap.createBitmap(1200, 1800, Bitmap.Config.ARGB_8888);
            b.eraseColor(s == 0 ? 0xFF00C000 : 0xFFC000C0);
            try (FileOutputStream o = new FileOutputStream(raw)) {
                b.compress(Bitmap.CompressFormat.PNG, 100, o);
            }
            b.recycle();
            ComingUpPhotos.Found f = ComingUpPhotos.prepareFile(raw, new File(dir, name + ".jpg"), "https://example.invalid/" + name + ".jpg",
                    true, "Made Up", ComingUpPhotos.MATCH, 0L, 1.6f, 600f, 500f, 120f);
            assertNotNull(f);
            if (s == 0) p.homePhoto = f;
            else p.awayPhoto = f;
        }
    }

    // ---- previews ----------------------------------------------------------------------------------------------------

    @Test public void previews() throws Exception {
        String dir = System.getProperty("preview.out", "");
        File root = new File(dir), data = new File(root, "coming-up-posters.json");
        assumeTrue(!dir.isEmpty() && data.isFile());
        Context c = RuntimeEnvironment.getApplication();
        float dp = c.getResources().getDisplayMetrics().density;
        JSONObject d = new JSONObject(new String(Files.readAllBytes(data.toPath()), StandardCharsets.UTF_8));
        Set<String> set = new HashSet<>();
        JSONArray s = d.optJSONArray("set");
        for (int i = 0; s != null && i < s.length(); i++) set.add(s.getString(i));
        // The photos made ready as the phone makes them (SportsStartup: the biggest card it draws on this screen).
        float kMax = ComingUpView.CARD_MOST_DP * dp / ComingUpArt.W;
        File kept = new File(root, "kept-phone");
        assertTrue(kept.isDirectory() || kept.mkdirs());
        List<ComingUp.Panel> games = games(d, root, kept, kMax);
        Pics pics = new Pics(root);
        int w = Math.round(411 * dp);
        for (String look : new String[]{ComingUp.COMPACT, ComingUp.POSTER}) {
            if (ComingUp.poster(look)) {
                // made ready first: the row shows a game only with its photos ready
                float card = Math.max(ComingUpView.CARD_LEAST_DP, Math.min(ComingUpView.CARD_MOST_DP, w / dp * 0.56f));
                ComingUpPhotos.warm(games, games.size(), card * dp / ComingUpPoster.W, 0f);
            }
            ComingUpView v = row(c, games, look, set, pics, new ArrayList<>());
            int vh = v.getMeasuredHeight(), head = Math.round(56 * dp), foot = Math.round(24 * dp);
            Bitmap b = Bitmap.createBitmap(w, head + vh + foot, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(b);
            Paint g = new Paint(Paint.DITHER_FLAG);
            g.setShader(new LinearGradient(0, 0, 0, b.getHeight(), 0xFF10131D, 0xFF07080D, Shader.TileMode.CLAMP));
            cv.drawRect(0, 0, w, b.getHeight(), g);
            Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
            t.setColor(0xFFFFFFFF);
            t.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            t.setTextSize(19 * dp);
            cv.drawText("Coming up on your channels", 16 * dp, 36 * dp, t);
            cv.save();
            cv.translate(0, head);
            v.draw(cv);
            cv.restore();
            try (FileOutputStream o = new FileOutputStream(new File(root, "comingup-phone-" + look + "-sports-row.png"))) {
                b.compress(Bitmap.CompressFormat.PNG, 100, o);
            }
            b.recycle();
        }
        // Each poster card alone, at the size this phone draws it.
        ComingUpPoster poster = new ComingUpPoster(c, java.time.ZoneId.of("Europe/London"));
        float card = Math.max(ComingUpView.CARD_LEAST_DP, Math.min(ComingUpView.CARD_MOST_DP, w / dp * 0.56f)), k = card * dp / ComingUpPoster.W;
        ComingUpPhotos.warm(games, games.size(), k, 0f);
        for (int i = 0; i < games.size(); i++) {
            Bitmap b = poster.card(games.get(i), k, set.contains(games.get(i).key), System.currentTimeMillis(), pics);
            try (FileOutputStream o = new FileOutputStream(new File(root, "comingup-phone-poster-card-" + (i + 1) + ".png"))) {
                b.compress(Bitmap.CompressFormat.PNG, 100, o);
            }
            b.recycle();
        }
    }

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

    private static ComingUpView row(Context c, List<ComingUp.Panel> list, String look, Set<String> set, ComingUpArt.Pics pics,
                                    List<ComingUp.Panel> pressed) {
        ComingUpView v = new ComingUpView(c, ComingUpView.ROW, false);
        v.setLook(look);
        if (pics != null) v.setPics(pics);
        v.setHost(new ComingUpView.Host() {
            @Override public boolean isSet(ComingUp.Panel p) {
                return set.contains(p.key);
            }

            @Override public void press(ComingUp.Panel p) {
                pressed.add(p);
            }

            @Override public void closed() {
            }
        });
        v.setPanels(list);
        float dp = c.getResources().getDisplayMetrics().density;
        int w = Math.round(411 * dp);
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        v.layout(0, 0, w, v.getMeasuredHeight());
        return v;
    }

    private static void tap(View v, float x, float y) {
        long t = SystemClock.uptimeMillis();
        MotionEvent down = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0);
        MotionEvent up = MotionEvent.obtain(t, t + 60, MotionEvent.ACTION_UP, x, y, 0);
        v.dispatchTouchEvent(down);
        v.dispatchTouchEvent(up);
        down.recycle();
        up.recycle();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100));
    }

    private static List<ComingUp.Panel> madeUp() {
        String[][] clubs = {{"Harbour Town", "Riverside"}, {"Northgate", "Eastbrook United"}, {"Westfield", "Hillcrest"}};
        List<ComingUp.Panel> out = new ArrayList<>();
        long now = System.currentTimeMillis();
        for (int i = 0; i < clubs.length; i++) {
            ComingUp.Panel p = new ComingUp.Panel();
            p.key = "football:" + i;
            p.comp = "Premier League";
            p.home = clubs[i][0];
            p.away = clubs[i][1];
            p.start = now + (i + 2) * 3_600_000L;
            p.channel = "Northgate Sports " + (i + 1);
            out.add(p);
        }
        return out;
    }

    /** The preview's pictures from files, each fitted to the size asked; "tile:NAME" a plain stand-in for a channel's logo. */
    private static final class Pics implements ComingUpArt.Pics {
        private final File root;
        private final Map<String, Bitmap> full = new HashMap<>(), fit = new HashMap<>();

        Pics(File root) {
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
                b = s >= 1f ? src : ComingUpPhotos.shrink(src.copy(Bitmap.Config.ARGB_8888, false),
                        Math.max(1, Math.round(src.getWidth() * s)), Math.max(1, Math.round(src.getHeight() * s)));
            }
            fit.put(key, b);
            return b;
        }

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
            String up = name.toUpperCase(java.util.Locale.UK);
            String[] words = up.split(" ");
            String[] lines = words.length < 3 ? new String[]{up} : new String[]{
                    String.join(" ", java.util.Arrays.copyOfRange(words, 0, (words.length + 1) / 2)),
                    String.join(" ", java.util.Arrays.copyOfRange(words, (words.length + 1) / 2, words.length))};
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
    }
}
