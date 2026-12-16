package com.gathin.tvhome;

import static org.junit.Assume.assumeTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;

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

/**
 * The Tapo camera on Home, over an app and in the live view, drawn at 1920 x 1080 into the folder PREVIEW_OUT names:
 * the real Home (v2, corners) with the camera's tile live, focused and offline, the Control Centre with the camera's
 * tile, the motion card over a stand-in app, and the live view's move hint, arrows and options row. No player or motion
 * watcher is made (TapoStream.never, TapoMotion.never), so nothing tries to reach a camera; stand-in pictures only,
 * made-up camera, address and account. Skipped unless PREVIEW_OUT is set.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi", application = android.app.Application.class)
public class TapoHomePreviewTest {
    private static final TapoCameras.Cam CAM = new TapoCameras.Cam("Front Right", "192.168.1.50", "watcher", "made-up-1", false);
    private File out;

    @After public void after() {
        TapoStream.never = false;
        TapoMotion.never = false;
    }

    private static void idle(long ms) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
        shadowOf(Looper.getMainLooper()).idle();
    }

    private void shot(View root, String name) throws Exception {
        idle(400);
        root.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 1920, 1080);
        Bitmap b = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888);
        root.draw(new Canvas(b));
        try (FileOutputStream o = new FileOutputStream(new File(out, name + ".png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
    }

    @Test public void previews() throws Exception {
        String dir = System.getProperty("preview.out", "");
        assumeTrue("PREVIEW_OUT not set", !dir.isEmpty());
        out = new File(dir);
        out.mkdirs();
        TapoStream.never = true;
        TapoMotion.never = true;
        Context c = RuntimeEnvironment.getApplication();
        for (File d : new File[]{c.getExternalFilesDir(null), c.getFilesDir()}) {
            File cfg = new File(d, "config.json");
            cfg.getParentFile().mkdirs();
            try (FileOutputStream o = new FileOutputStream(cfg)) {
                o.write("{\"launcher\":\"v2\",\"cameras\":[\"Front Right\",\"Back Garden\"]}".getBytes(StandardCharsets.UTF_8));
            }
        }
        TapoCameras.save(c, null, CAM);

        home();
        alert();
        live();
    }

    // ---- Home ------------------------------------------------------------------------------------------------------

    private void home() throws Exception {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).create().start().resume().visible().get();
        idle(3000);
        HomeV2 v2 = (HomeV2) field(MainActivity.class, "v2").get(a);
        // A film's picture in the hero, as Home has once the row's posters are in.
        v2.heroA.setImageBitmap(film());
        v2.heroA.setScaleType(ImageView.ScaleType.CENTER_CROP);
        v2.heroA.setVisibility(View.VISIBLE);
        v2.heroA.setAlpha(1f);
        // Rounded as the tile's outline clips it on the TV (the previews draw without that clip).
        Bitmap cam = rounded(Bitmap.createScaledBitmap(camera(), 640, 360, true), 36);
        v2.camTile.preview(CAM, cam, true);
        View root = a.getWindow().getDecorView();
        shot(root, "home-1-tile-live");

        Field zone = field(HomeV2.class, "zone");
        Method paint = HomeV2.class.getDeclaredMethod("paint");
        paint.setAccessible(true);
        int was = zone.getInt(v2);
        zone.setInt(v2, 6); // Z_CAM
        paint.invoke(v2);
        idle(300);
        shot(root, "home-2-tile-focused");
        zone.setInt(v2, was);
        paint.invoke(v2);
        idle(300);

        v2.camTile.preview(CAM, cam, false);
        shot(root, "home-3-tile-offline");
        v2.camTile.preview(CAM, null, false);
        shot(root, "home-4-tile-offline-no-picture");

        // The Control Centre: the camera's own tile with its last picture, and the switches.
        v2.camTile.preview(CAM, cam, true);
        Field lf = field(TapoHomeTile.class, "lastFrame");
        Field lfo = field(TapoHomeTile.class, "lastFrameOf");
        lf.set(null, Bitmap.createScaledBitmap(cam, 640, 360, true));
        lfo.set(null, CAM.name);
        v2.openControlCentre();
        idle(800);
        shot(root, "home-5-control-centre");
    }

    // ---- the motion card over an app --------------------------------------------------------------------------------

    private void alert() throws Exception {
        Activity a = Robolectric.buildActivity(Activity.class).setup().get();
        TapoLook l = new TapoLook(a);
        FrameLayout root = new FrameLayout(a);
        ImageView app = new ImageView(a);
        app.setScaleType(ImageView.ScaleType.FIT_XY);
        app.setImageBitmap(appScreen());
        root.addView(app, new FrameLayout.LayoutParams(-1, -1));

        FrameLayout card = TapoAlert.card(a, l, CAM, "motion", "17:42", null);
        ImageView pic = new ImageView(a);
        pic.setScaleType(ImageView.ScaleType.CENTER_CROP);
        pic.setImageBitmap(camera());
        card.addView(pic, 1, new FrameLayout.LayoutParams(-1, -1));
        FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(l.px(TapoAlert.W), l.px(TapoAlert.H), Gravity.BOTTOM | Gravity.END);
        cl.rightMargin = cl.bottomMargin = l.px(TapoAlert.EDGE);
        card.setElevation(l.px(18));
        root.addView(card, cl);
        a.setContentView(root);
        shot(a.getWindow().getDecorView(), "motion-1-card-over-app");

        // The stream not (yet) playing: the camera's icon, and a person this time.
        root.removeView(card);
        FrameLayout bare = TapoAlert.card(a, l, CAM, "person", "17:43", null);
        bare.setElevation(l.px(18));
        root.addView(bare, cl);
        shot(a.getWindow().getDecorView(), "motion-2-card-no-picture");
    }

    // ---- the live view: moving the camera and the options row -------------------------------------------------------

    private void live() throws Exception {
        TapoLiveActivity a = Robolectric.buildActivity(TapoLiveActivity.class).create().visible().get();
        a.use(CAM, true);
        ImageView pic = new ImageView(a);
        pic.setScaleType(ImageView.ScaleType.CENTER_CROP);
        pic.setImageBitmap(camera());
        a.pictureFrame().addView(pic, 0, new FrameLayout.LayoutParams(-1, -1));
        a.showPlaying(true);
        a.previewControls(true, -1);
        a.previewArrow(3);
        shot(a.getWindow().getDecorView(), "live-1-move-hint-turning-right");
        a.previewControls(true, 0);
        shot(a.getWindow().getDecorView(), "live-2-options-row");
        a.previewControls(true, 1);
        shot(a.getWindow().getDecorView(), "live-3-options-sound");
        a.previewControls(false, -1);
        shot(a.getWindow().getDecorView(), "live-4-fixed-camera");

        // Talking: a camera with its TP-Link password given (made up) has Talk first in the row.
        TapoLiveActivity t = Robolectric.buildActivity(TapoLiveActivity.class).create().visible().get();
        t.use(new TapoCameras.Cam(CAM.name, CAM.host, CAM.user, CAM.password, "made-up-cloud-1", false), true);
        ImageView tp = new ImageView(t);
        tp.setScaleType(ImageView.ScaleType.CENTER_CROP);
        tp.setImageBitmap(camera());
        t.pictureFrame().addView(tp, 0, new FrameLayout.LayoutParams(-1, -1));
        t.showPlaying(true);
        t.previewControls(true, 0);
        shot(t.getWindow().getDecorView(), "live-5-options-talk");
        t.previewTalking(0.65f);
        shot(t.getWindow().getDecorView(), "live-6-talking");
        t.previewSay(TapoTalk.message(TapoTalk.NO_MIC));
        shot(t.getWindow().getDecorView(), "live-7-talk-no-microphone");
    }

    // ---- stand-in pictures ------------------------------------------------------------------------------------------

    private static Field field(Class<?> k, String name) throws Exception {
        Field f = k.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    private static Bitmap rounded(Bitmap src, float r) {
        Bitmap b = Bitmap.createBitmap(src.getWidth(), src.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new android.graphics.BitmapShader(src, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        c.drawRoundRect(0, 0, src.getWidth(), src.getHeight(), r, r, p);
        return b;
    }

    /** A film still for the hero: hills at dusk under a big sky. */
    static Bitmap film() {
        Bitmap b = Bitmap.createBitmap(1400, 720, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, 0, 720, new int[]{0xFF1B2450, 0xFF6B4A7A, 0xFFE08A5A}, null, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, 1400, 720, p);
        p.setShader(new RadialGradient(980, 470, 260, 0xFFFFD08A, 0x00FFD08A, Shader.TileMode.CLAMP));
        c.drawCircle(980, 470, 260, p);
        p.setShader(null);
        p.setColor(0xFF2A2140);
        Path hills = new Path();
        hills.moveTo(0, 560);
        hills.cubicTo(300, 430, 520, 600, 800, 500);
        hills.cubicTo(1000, 430, 1200, 540, 1400, 470);
        hills.lineTo(1400, 720);
        hills.lineTo(0, 720);
        hills.close();
        c.drawPath(hills, p);
        p.setColor(0xFF15112A);
        Path near = new Path();
        near.moveTo(0, 650);
        near.cubicTo(400, 560, 700, 700, 1400, 600);
        near.lineTo(1400, 720);
        near.lineTo(0, 720);
        near.close();
        c.drawPath(near, p);
        return b;
    }

    /** The camera's picture: a driveway and a house's front by day, with Tapo's timestamp. */
    static Bitmap camera() {
        Bitmap b = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, 0, 410, 0xFF6F8FB0, 0xFFC9C3B4, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, 1280, 410, p);
        p.setShader(new LinearGradient(0, 370, 0, 720, 0xFF5E625F, 0xFF2D302E, Shader.TileMode.CLAMP));
        c.drawRect(0, 370, 1280, 720, p);
        p.setShader(null);
        p.setColor(0xFF8C7A66);
        c.drawRect(790, 165, 1280, 425, p);
        p.setColor(0xFF4A3F36);
        Path roof = new Path();
        roof.moveTo(760, 175);
        roof.lineTo(1040, 60);
        roof.lineTo(1310, 175);
        roof.close();
        c.drawPath(roof, p);
        p.setColor(0xFF2B2A30);
        c.drawRect(870, 280, 950, 425, p);
        p.setColor(0xFFD9D2B8);
        c.drawRect(1010, 240, 1120, 315, p);
        c.drawRect(1160, 240, 1255, 315, p);
        p.setColor(0xFF39463A);
        c.drawCircle(170, 345, 130, p);
        c.drawCircle(315, 375, 100, p);
        p.setColor(0xFF7B8790);
        Path drive = new Path();
        drive.moveTo(470, 720);
        drive.lineTo(720, 400);
        drive.lineTo(835, 400);
        drive.lineTo(1000, 720);
        drive.close();
        c.drawPath(drive, p);
        p.setColor(0xFF3D4A5C);
        c.drawRoundRect(560, 470, 760, 560, 24, 24, p);
        p.setColor(Color.WHITE);
        p.setTextSize(24);
        c.drawText("2026-12-16 17:42:08", 1020, 694, p);
        return b;
    }

    /** A stand-in app: a streaming service's rows of posters. */
    static Bitmap appScreen() {
        Bitmap b = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFF0E0F13);
        c.drawRect(0, 0, 1920, 1080, p);
        p.setShader(new LinearGradient(0, 0, 1920, 560, 0xFF3A1D2E, 0xFF0E0F13, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, 1920, 560, p);
        p.setShader(null);
        p.setColor(Color.WHITE);
        p.setTextSize(72);
        p.setFakeBoldText(true);
        c.drawText("The Long Night", 120, 300, p);
        p.setFakeBoldText(false);
        p.setTextSize(30);
        p.setColor(0xCCFFFFFF);
        c.drawText("Season 2 · New episodes every Friday", 120, 360, p);
        int[] colours = {0xFF7A3B2E, 0xFF2E5A7A, 0xFF4B7A2E, 0xFF6A2E7A, 0xFF7A6A2E, 0xFF2E7A6A, 0xFF5A5A5A};
        for (int row = 0; row < 2; row++) {
            p.setColor(0xE6FFFFFF);
            p.setTextSize(30);
            c.drawText(row == 0 ? "Continue watching" : "Trending now", 120, 600 + row * 260, p);
            for (int i = 0; i < 7; i++) {
                p.setColor(colours[(i + row * 3) % colours.length]);
                c.drawRoundRect(120 + i * 250, 625 + row * 260, 350 + i * 250, 825 + row * 260, 14, 14, p);
            }
        }
        return b;
    }
}
