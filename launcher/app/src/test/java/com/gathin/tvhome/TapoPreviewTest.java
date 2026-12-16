package com.gathin.tvhome;

import static org.junit.Assume.assumeTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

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

/**
 * The Tapo screens drawn at 1920 x 1080, each saved as a PNG in the folder PREVIEW_OUT names: the cameras row of the
 * smart home panel, the setup form (new, changed, a mistake), and the live view's corner over a stand-in picture, its
 * connecting state and its message cards. Skipped unless PREVIEW_OUT is set; nothing here goes into the app.
 * Made-up camera, address and account only.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi", application = android.app.Application.class)
public class TapoPreviewTest {
    private File out;

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50));
        shadowOf(Looper.getMainLooper()).idle();
    }

    private void shot(View root, String name) throws Exception {
        idle();
        root.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 1920, 1080);
        Bitmap b = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888);
        root.draw(new Canvas(b));
        try (FileOutputStream o = new FileOutputStream(new File(out, name + ".png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
    }

    @Test public void tapoScreens() throws Exception {
        String dir = System.getProperty("preview.out", "");
        assumeTrue("PREVIEW_OUT not set", !dir.isEmpty());
        out = new File(dir);
        out.mkdirs();
        Context c = RuntimeEnvironment.getApplication();

        panel(c);
        form(c);
        live();
    }

    // ---- the smart home panel's cameras row ----------------------------------------------------------------------

    private void panel(Context c) throws Exception {
        Activity a = Robolectric.buildActivity(Activity.class).setup().get();
        TapoLook l = new TapoLook(a);
        FrameLayout root = new FrameLayout(a);
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF16245A, 0xFF0A0F2E, 0xFF231338}));
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(l.px(32), l.px(28), l.px(32), l.px(28));
        GradientDrawable bg = l.fill(34, TapoLook.NAVY);
        bg.setStroke(Math.max(1, l.px(1.5f)), 0x2EFFFFFF);
        card.setBackground(bg);
        TextView title = l.text(40, true, Color.WHITE);
        title.setText("Home");
        card.addView(title);
        LinearLayout head = new LinearLayout(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView k = l.text(15, true, 0xA6FFFFFF);
        k.setLetterSpacing(0.2f);
        k.setText("CAMERAS");
        head.addView(k, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView held = l.text(15, false, 0x99FFFFFF);
        held.setText("Hold OK on a Tapo camera to change it");
        head.addView(held);
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(-1, -2);
        hl.topMargin = l.px(22);
        card.addView(head, hl);

        TapoCameras.Cam ready = new TapoCameras.Cam("Front Right", "192.168.1.50", "watcher", "made-up-1", false);
        TapoCameras.Cam unset = new TapoCameras.Cam("Garden", "", "", "", true);
        LinearLayout row = new LinearLayout(a);
        row.setClipChildren(false);
        FrameLayout focused = l.tile(ready);
        row.addView(cell(a, l, focused, TapoLook.tileLabel(ready)), new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams second = new LinearLayout.LayoutParams(0, -2, 1f);
        second.leftMargin = l.px(14);
        row.addView(cell(a, l, l.tile(unset), TapoLook.tileLabel(unset)), second);
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, -2);
        rl.topMargin = l.px(12);
        card.addView(row, rl);
        // The focus ring as the panel draws it, on the first tile.
        GradientDrawable ring = new GradientDrawable();
        ring.setCornerRadius(l.px(20) - 1.5f);
        ring.setStroke(Math.max(2, l.px(3)), Color.WHITE);
        focused.setForeground(ring);
        focused.setScaleX(1.05f);
        focused.setScaleY(1.05f);

        LinearLayout row2 = new LinearLayout(a);
        row2.addView(cell(a, l, l.tile(null), TapoLook.tileLabel(null)), new LinearLayout.LayoutParams(0, -2, 1f));
        row2.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1f));
        LinearLayout.LayoutParams r2 = new LinearLayout.LayoutParams(-1, -2);
        r2.topMargin = l.px(16);
        card.addView(row2, r2);
        TextView note = l.text(15, false, 0x8CFFFFFF);
        note.setText("The + tile shows only while no Tapo camera is set up (here beside one for the picture's sake).");
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(-1, -2);
        nl.topMargin = l.px(20);
        card.addView(note, nl);

        FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(l.px(660), -2, Gravity.TOP | Gravity.END);
        cl.rightMargin = l.px(78);
        cl.topMargin = l.px(196);
        root.addView(card, cl);
        a.setContentView(root);
        shot(a.getWindow().getDecorView(), "tapo-1-panel-tiles");
    }

    private static LinearLayout cell(Context c, TapoLook l, FrameLayout tile, String words) {
        LinearLayout cell = new LinearLayout(c);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setClipChildren(false);
        cell.addView(tile, new LinearLayout.LayoutParams(-1, l.px(166)));
        TextView label = l.text(19, true, Color.WHITE);
        label.setText(words);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(-1, -2);
        ll.topMargin = l.px(8);
        cell.addView(label, ll);
        return cell;
    }

    // ---- the setup form --------------------------------------------------------------------------------------------

    private void form(Context c) throws Exception {
        Intent i = new Intent(c, TapoSetupActivity.class).putExtra("name", "Front Right");
        Activity a = Robolectric.buildActivity(TapoSetupActivity.class, i).setup().get();
        shot(a.getWindow().getDecorView(), "tapo-2-setup-new");

        // A mistake in the address: Save says so.
        ViewGroup root = (ViewGroup) a.getWindow().getDecorView();
        android.widget.EditText host = find(root, "192.168.1.50");
        host.setText("192.168.1");
        android.widget.EditText user = find(root, "From the Tapo app");
        user.setText("watcher");
        host.requestFocus();
        clickSave(root);
        shot(a.getWindow().getDecorView(), "tapo-3-setup-mistake");

        TapoCameras.save(c, null, new TapoCameras.Cam("Front Right", "192.168.1.50", "watcher", "made-up-1", false));
        Activity b = Robolectric.buildActivity(TapoSetupActivity.class, new Intent(i)).setup().get();
        shot(b.getWindow().getDecorView(), "tapo-4-setup-change");
    }

    private static android.widget.EditText find(ViewGroup g, String hint) {
        for (int i = 0; i < g.getChildCount(); i++) {
            View v = g.getChildAt(i);
            if (v instanceof android.widget.EditText && hint.contentEquals(((android.widget.EditText) v).getHint())) {
                return (android.widget.EditText) v;
            }
            if (v instanceof ViewGroup) {
                android.widget.EditText e = find((ViewGroup) v, hint);
                if (e != null) return e;
            }
        }
        return null;
    }

    private static boolean clickSave(ViewGroup g) {
        for (int i = 0; i < g.getChildCount(); i++) {
            View v = g.getChildAt(i);
            if (v instanceof TextView && "Save and watch".contentEquals(((TextView) v).getText())) {
                v.performClick();
                return true;
            }
            if (v instanceof ViewGroup && clickSave((ViewGroup) v)) return true;
        }
        return false;
    }

    // ---- the live view ---------------------------------------------------------------------------------------------

    private void live() throws Exception {
        TapoCameras.Cam cam = new TapoCameras.Cam("Front Right", "192.168.1.50", "watcher", "made-up-1", false);
        TapoLiveActivity a = Robolectric.buildActivity(TapoLiveActivity.class).create().visible().get();
        a.use(cam, true);
        ImageView pic = new ImageView(a);
        pic.setScaleType(ImageView.ScaleType.CENTER_CROP);
        pic.setImageBitmap(standIn());
        a.pictureFrame().addView(pic, 0, new FrameLayout.LayoutParams(-1, -1));
        a.showPlaying(true);
        shot(a.getWindow().getDecorView(), "tapo-5-live-corner");
        a.showPlaying(false);
        shot(a.getWindow().getDecorView(), "tapo-6-live-connecting");
        a.pictureFrame().removeView(pic);
        a.showProblem(TapoCameras.UNREACHABLE);
        shot(a.getWindow().getDecorView(), "tapo-7-live-unreachable");
        a.showProblem(TapoCameras.AUTH);
        shot(a.getWindow().getDecorView(), "tapo-8-live-password");
    }

    /** A stand-in for the camera's picture: a driveway at dusk, a house's front, a timestamp as Tapo prints one. */
    private static Bitmap standIn() {
        Bitmap b = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, 0, 620, 0xFF6F8FB0, 0xFFC9C3B4, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, 1920, 620, p);
        p.setShader(new LinearGradient(0, 560, 0, 1080, 0xFF5E625F, 0xFF2D302E, Shader.TileMode.CLAMP));
        c.drawRect(0, 560, 1920, 1080, p);
        p.setShader(null);
        p.setColor(0xFF8C7A66);
        c.drawRect(1180, 250, 1920, 640, p);
        p.setColor(0xFF4A3F36);
        android.graphics.Path roof = new android.graphics.Path();
        roof.moveTo(1140, 260);
        roof.lineTo(1560, 90);
        roof.lineTo(1960, 260);
        roof.close();
        c.drawPath(roof, p);
        p.setColor(0xFF2B2A30);
        c.drawRect(1300, 420, 1420, 640, p);
        p.setColor(0xFFD9D2B8);
        c.drawRect(1520, 360, 1680, 470, p);
        c.drawRect(1740, 360, 1880, 470, p);
        p.setColor(0xFF39463A);
        c.drawCircle(260, 520, 190, p);
        c.drawCircle(470, 560, 150, p);
        p.setColor(0xFF7B8790);
        android.graphics.Path drive = new android.graphics.Path();
        drive.moveTo(700, 1080);
        drive.lineTo(1080, 600);
        drive.lineTo(1250, 600);
        drive.lineTo(1500, 1080);
        drive.close();
        c.drawPath(drive, p);
        p.setColor(Color.WHITE);
        p.setTextSize(34);
        c.drawText("2026-12-16 17:42:08", 1530, 1040, p);
        return b;
    }
}
