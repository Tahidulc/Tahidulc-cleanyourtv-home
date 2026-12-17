package com.gathin.homefieldtv;

import static org.junit.Assume.assumeTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Looper;
import android.view.View;

import com.gathin.homefieldtv.engine.Catalog;
import com.gathin.homefieldtv.engine.Copies;
import com.gathin.homefieldtv.engine.EditorialData;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.Library;
import com.gathin.homefieldtv.engine.Resume;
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
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;

import java.io.File;
import java.io.FileOutputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Previews of a title's page with its trailer playing and the page behind it blurred (TrailerVeil), drawn by the app
 * itself on a made-up film (invented names, a poster and a trailer frame painted here): preview.png, the page settled with
 * the trailer lifted and the page behind blurred, before.png the same page sharp, and frames.png the veil and the lift
 * coming in (0 to 320 ms). Written only where PREVIEW_OUT is set; nothing here goes into the app.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class TrailerVeilPreviewTest {
    private ActivityController<TvActivity> tv;
    private Context app;

    @After public void after() {
        CoverPage.previewVeil = -1f;
        Trailer.standIn = null;
        if (tv != null) tv.pause().stop().destroy();
        tv = null;
        EditorialData.clear();
        if (app != null) {
            Library.get(app).clear();
            Sources.clear(app);
            Resume.clear(app);
            Copies.clear(app);
        }
        Exec.inline = false;
        EditorialData.freshCatalog();
    }

    private static void rest(long ms) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
        shadowOf(Looper.getMainLooper()).idle();
    }

    /** A trailer's frame painted for the stand-in player: a dusk sky over a lake and a lit house. */
    static final class Frame extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        Frame(Context c) {
            super(c);
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), rad = Ui.f(Editorial.CARD_R);
            android.graphics.Path clip = new android.graphics.Path();
            r.set(0, 0, w, h);
            clip.addRoundRect(r, rad, rad, android.graphics.Path.Direction.CW);
            c.save();
            c.clipPath(clip);
            p.setShader(new LinearGradient(0, 0, 0, h * 0.62f, 0xFF1B2A5C, 0xFFE08A4B, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h * 0.62f, p);
            p.setShader(new LinearGradient(0, h * 0.62f, 0, h, 0xFF2B3E66, 0xFF0B1226, Shader.TileMode.CLAMP));
            c.drawRect(0, h * 0.62f, w, h, p);
            p.setShader(null);
            p.setColor(0xFFFFD9A0);
            c.drawCircle(w * 0.72f, h * 0.5f, h * 0.09f, p);
            p.setColor(0xFF0E1020);
            c.drawRect(w * 0.18f, h * 0.36f, w * 0.40f, h * 0.62f, p);
            android.graphics.Path roof = new android.graphics.Path();
            roof.moveTo(w * 0.15f, h * 0.37f);
            roof.lineTo(w * 0.29f, h * 0.2f);
            roof.lineTo(w * 0.43f, h * 0.37f);
            roof.close();
            c.drawPath(roof, p);
            p.setColor(0xFFFFC46B);
            c.drawRect(w * 0.22f, h * 0.44f, w * 0.26f, h * 0.51f, p);
            c.drawRect(w * 0.32f, h * 0.44f, w * 0.36f, h * 0.51f, p);
            p.setColor(0x55FFC46B);
            c.drawRect(w * 0.22f, h * 0.66f, w * 0.26f, h * 0.8f, p);
            c.drawRect(w * 0.32f, h * 0.66f, w * 0.36f, h * 0.8f, p);
            c.restore();
        }
    }

    /** A made-up poster, written to the app's own cache (never the repo). */
    private static String poster(Context c) throws Exception {
        Bitmap b = Bitmap.createBitmap(520, 780, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, 0, 780, 0xFF3A5A8C, 0xFF140C1E, Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, 520, 780, p);
        p.setShader(null);
        p.setColor(0xFFF2B36B);
        cv.drawCircle(360, 260, 90, p);
        p.setColor(0xFF0A0A14);
        cv.drawRect(90, 380, 300, 640, p);
        p.setColor(0xFFFFC46B);
        cv.drawRect(130, 450, 170, 500, p);
        cv.drawRect(220, 450, 260, 500, p);
        p.setColor(0xFFFFFFFF);
        p.setTextSize(52);
        p.setFakeBoldText(true);
        cv.drawText("THE LANTERN", 60, 720, p);
        cv.drawText("HOUSE", 60, 770 - 6, p);
        File f = new File(c.getCacheDir(), "veil-preview-poster.png");
        try (FileOutputStream o = new FileOutputStream(f)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
        return "file:" + f.getPath();
    }

    private Bitmap shot(View root) {
        FrameMeter.layout(root);
        Bitmap b = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888);
        root.draw(new Canvas(b));
        rest(50);
        b.eraseColor(0);
        FrameMeter.layout(root);
        root.draw(new Canvas(b));
        return b;
    }

    private static void save(Bitmap b, File f) throws Exception {
        try (FileOutputStream o = new FileOutputStream(f)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
    }

    @Test public void theTrailerWithThePageBlurredBehindIt() throws Exception {
        String dir = System.getProperty("preview.out", "");
        assumeTrue(!dir.isEmpty());
        File out = new File(dir);
        //noinspection ResultOfMethodCallIgnored
        out.mkdirs();
        EditorialPageTest.drain();
        app = RuntimeEnvironment.getApplication();
        EditorialData.freshCatalog();
        Exec.inline = true;
        Sources.clear(app);
        Sources.put(app, "p0", "Home", new Source(Source.XTREAM, null, null, "http://provider.invalid:8080", "family", "test"));
        List<String> rows = new ArrayList<>();
        rows.add("c\tm\t1\tDrama and mystery");
        long added = System.currentTimeMillis() / 1000;
        rows.add("m\t1\tThe Lantern House (2025) 4K\t1\t" + poster(app) + "\t7.9\t" + added * 1000L + "\tmkv\t2025\t\t\t");
        Map<String, Catalog.Details> details = new HashMap<>();
        details.put("p0|m|1", Catalog.previewDetails("A widow returns to the lakeside house her family left, and finds the lamp in "
                + "its window still lit every night at nine.", "Drama, Mystery", "Mara Ashby, Tom Reyes, Elin Lund, Ines Hale",
                "Vera Kosta", "2025", "", "7.9", "12A", 134, null, "MadeUpTrail"));
        Catalog.get(app).useForPreview(rows, details);
        Resume.clear(app);
        Copies.clear(app);
        EditorialData.none();
        TrailerTest.Stub stub = new TrailerTest.Stub();
        stub.v = new Frame(app);
        Trailer.standIn = stub;
        tv = Robolectric.buildActivity(TvActivity.class).setup();
        rest(TabBar.REST_MS + 100);
        tv.get().openTitle(Catalog.get(app).title("p0|m|1"));
        rest(TabBar.REST_MS + 100);
        if (tv.get().tabs() != null && tv.get().tabs().active()) tv.get().tabs().leave();
        rest(100);
        TitleScreen s = (TitleScreen) tv.get().top();
        CoverPage c = s.cover();
        // Its sources come after the trailer has started: still drawn sharp over the veil.
        View root = tv.get().getWindow().getDecorView();
        rest(1000);
        save(shot(root), new File(out, "before.png"));
        rest(Trailer.REST_MS + 100);
        TrailerTest.plays(stub, 150f);
        shot(root);
        s.previewCopies(copies());
        rest(100);
        Bitmap full = shot(root);
        save(full, new File(out, "preview.png"));
        // The frames: the veil and the lift coming in, as TrailerVeil eases them (the window fading in with them).
        long[] at = {0, 40, 80, 140, 220, TrailerVeil.MS};
        int fw = 640, fh = 360, gap = 16, label = 40;
        Bitmap strip = Bitmap.createBitmap(3 * fw + 4 * gap, 2 * (fh + label) + 3 * gap, Bitmap.Config.ARGB_8888);
        Canvas sc = new Canvas(strip);
        sc.drawColor(0xFF0B0B0F);
        Paint words = new Paint(Paint.ANTI_ALIAS_FLAG);
        words.setColor(0xFFE6E6EA);
        words.setTextSize(24);
        Paint filter = new Paint(Paint.FILTER_BITMAP_FLAG);
        View box = (View) stub.view().getParent();
        for (int i = 0; i < at.length; i++) {
            float v = TrailerVeil.ease(at[i] / (float) TrailerVeil.MS);
            CoverPage.previewVeil = v;
            box.setAlpha(v);
            box.setScaleX(TrailerVeil.lift(v));
            box.setScaleY(TrailerVeil.lift(v));
            c.invalidate();
            Bitmap f = shot(root);
            int x = gap + (i % 3) * (fw + gap), y = gap + (i / 3) * (fh + label + gap);
            sc.drawText(at[i] + " ms   veil " + Math.round(v * 100) + " %   lift " + String.format(java.util.Locale.UK, "%.3f",
                    TrailerVeil.lift(v)), x, y + 28, words);
            sc.drawBitmap(f, null, new RectF(x, y + label, x + fw, y + label + fh), filter);
            f.recycle();
        }
        save(strip, new File(out, "frames.png"));
    }

    private static List<Catalog.Play> copies() {
        Catalog.Play torbox = Catalog.previewPlay("torbox:1:2", "");
        torbox.picture = Catalog.PICTURE_4K;
        torbox.hdr = "Dolby Vision";
        torbox.sound = "Dolby Atmos";
        torbox.size = 58L << 30;
        Catalog.Play home = Catalog.previewPlay("http://a.example/1.mkv", "Home");
        home.picture = Catalog.PICTURE_1080;
        home.hdr = "HDR10";
        home.sound = "Dolby Digital+ 5.1";
        Catalog.Play spare = Catalog.previewPlay("http://b.example/1.mp4", "Spare");
        spare.picture = Catalog.PICTURE_720;
        spare.sound = "Stereo";
        return Arrays.asList(torbox, home, spare);
    }
}
