package com.gathin.tvhome;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.PowerManager;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.TextureView;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

/**
 * The Tapo camera live on Home (launcher v2): a small rounded tile in the top right corner, under the clock, the
 * camera's SD stream playing silently in it with its name and a red LIVE dot. OK on it opens the camera full screen
 * (TapoLiveActivity). The first camera that is set up, in the theme's "cameras" order; none set up, or "Camera on Home"
 * switched off (the Control Centre, or config.json's "tapo_home_tile": false), and there is no tile at all.
 *
 * It costs nothing while Home is not looked at: one player, made 1.5 s after Home comes up (Home itself opens at once)
 * and only while Home is in front with its own screen showing (no section's page, guide or Home style over it) and the
 * screen on (no screensaver). It is released the moment Home goes behind an app, the screen goes off or a screensaver
 * starts, and the full-screen view opens; made again when Home is back. A camera that can't be reached shows its last
 * picture dimmed with "Offline" (or the camera icon), and is tried again quietly every 30 to 60 s while Home shows; Home
 * never shows an error card for it.
 */
final class TapoHomeTile {
    /** The tile's size and place on Home, in the 1920-wide design: under the clock, its right edge on the clock's. */
    static final int W = 480, H = 270, X = 1864 - W, Y = 100;
    private static final int IDLE = 0, LIVE = 1, OFFLINE = 2;

    /** The camera the tile is playing now, while Home is in front (the motion card leaves that camera alone). */
    private static volatile String showing;
    /** The last picture the tile had of a camera, kept small (the Control Centre's camera tile shows it). */
    private static volatile Bitmap lastFrame;
    private static volatile String lastFrameOf;

    static String showing() {
        return showing;
    }

    static Bitmap lastFrame(String name) {
        String of = lastFrameOf;
        return of != null && of.equalsIgnoreCase(name) ? lastFrame : null;
    }

    private final Activity a;
    private final TapoLook look;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final FrameLayout view;
    private final TextureView picture;
    private final ImageView still, icon;
    private final TextView name, tag;
    private TapoCameras.Cam cam;
    private TapoStream stream;
    private boolean shows, resumed, homeScreen = true, screenOn = true, focused, scheduled, retrying;
    private int state = IDLE, fails;
    private BroadcastReceiver screen;
    private final Runnable startNow = this::startNow;

    TapoHomeTile(Activity a) {
        this.a = a;
        look = new TapoLook(a);
        view = new FrameLayout(a);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF203046, 0xFF16192E});
        bg.setCornerRadius(look.px(18));
        view.setBackground(bg);
        view.setClipToOutline(true);
        view.setOutlineProvider(look.round(18));
        view.setVisibility(View.GONE);
        icon = new ImageView(a);
        icon.setImageResource(R.drawable.ic_camera);
        icon.setColorFilter(0x8CFFFFFF);
        view.addView(icon, new FrameLayout.LayoutParams(look.px(54), look.px(54), Gravity.CENTER));
        still = new ImageView(a);
        still.setScaleType(ImageView.ScaleType.CENTER_CROP);
        view.addView(still, new FrameLayout.LayoutParams(-1, -1));
        picture = new TextureView(a);
        picture.setAlpha(0f);
        view.addView(picture, new FrameLayout.LayoutParams(-1, -1));
        View foot = new View(a);
        GradientDrawable shade = new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[]{0xB3000000, 0x00000000});
        float r = look.px(18);
        shade.setCornerRadii(new float[]{0, 0, 0, 0, r, r, r, r});
        foot.setBackground(shade);
        view.addView(foot, new FrameLayout.LayoutParams(-1, look.px(110), Gravity.BOTTOM));
        name = look.text(24, true, Color.WHITE);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setShadowLayer(look.px(6), 0, look.px(1), 0x99000000);
        // The foot: "Tapo Camera" with the camera glyph, then the camera's name.
        android.widget.LinearLayout words = new android.widget.LinearLayout(a);
        words.setOrientation(android.widget.LinearLayout.VERTICAL);
        brand = look.brand(15);
        words.addView(brand, new android.widget.LinearLayout.LayoutParams(-2, -2));
        android.widget.LinearLayout.LayoutParams nameAt = new android.widget.LinearLayout.LayoutParams(-1, -2);
        nameAt.topMargin = look.px(4);
        words.addView(name, nameAt);
        FrameLayout.LayoutParams nl = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM | Gravity.START);
        nl.leftMargin = look.px(18);
        nl.rightMargin = look.px(14);
        nl.bottomMargin = look.px(16);
        view.addView(words, nl);
        view.setForeground(look.border(18, 0));
        tag = look.text(15, true, Color.WHITE);
        tag.setLetterSpacing(0.12f);
        tag.setPadding(look.px(9), look.px(5), look.px(10), look.px(5));
        FrameLayout.LayoutParams tl = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        tl.leftMargin = look.px(10);
        tl.topMargin = look.px(10);
        view.addView(tag, tl);
        tag.setVisibility(View.GONE);
        view.setContentDescription("Camera");
    }

    View view() {
        return view;
    }

    /** Whether the tile is on Home (a camera set up and Camera on Home on), whatever is over Home now. */
    boolean shows() {
        return shows;
    }

    TapoCameras.Cam camera() {
        return cam;
    }

    /** The camera and the switch read again (Home back, a camera added or changed, the switch turned). */
    void refresh() {
        TapoCameras.Cam was = cam;
        cam = TapoRules.homeCamera(TapoCameras.all(a));
        shows = TapoRules.tileShows(TapoCameras.homeTile(a), cam);
        boolean same = was != null && cam != null && was.name.equalsIgnoreCase(cam.name) && was.host.equals(cam.host)
                && was.user.equals(cam.user) && was.password.equals(cam.password);
        if (!same) {
            stopStream(false);
            fails = 0;
            state = IDLE;
            if (was == null || cam == null || !was.name.equalsIgnoreCase(cam.name)) still.setImageBitmap(null);
        }
        if (cam != null) {
            loadStill();
            showName(cam.name);
            view.setContentDescription(cam.label() + ", live");
        }
        paintState();
        view.setVisibility(shows && homeScreen ? View.VISIBLE : View.GONE);
        update();
    }

    /** Home is in front: the player a moment later. */
    void resume() {
        resumed = true;
        PowerManager pm = a.getSystemService(PowerManager.class);
        screenOn = pm == null || pm.isInteractive();
        listen(true);
        refresh();
    }

    /** Home has gone behind something (an app, the full-screen view, the screensaver): the player goes now. */
    void pause() {
        resumed = false;
        listen(false);
        update();
    }

    /** Whether Home's own screen is what shows (no section's page, guide or Home style over it). Cheap: every paint. */
    void homeScreen(boolean on) {
        if (on == homeScreen) return;
        homeScreen = on;
        view.setVisibility(shows && homeScreen ? View.VISIBLE : View.GONE);
        update();
    }

    /** The remote's focus on the tile: a white ring along its edge, and a little larger, growing away from the corner. */
    void focus(boolean on) {
        if (on == focused) return;
        focused = on;
        view.setPivotX(look.px(W));
        view.setPivotY(0);
        view.setForeground(on ? ring() : look.border(18, 0));
        view.animate().scaleX(on ? 1.06f : 1f).scaleY(on ? 1.06f : 1f).setDuration(150).setInterpolator(HomeV2.SKY).start();
    }

    /** The focus ring along the tile's edge, the white border kept just inside it. */
    private android.graphics.drawable.Drawable ring() {
        int w = Math.max(2, look.px(3));
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(Math.max(0, look.px(18) - w / 2f));
        g.setStroke(w, Color.WHITE);
        return new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{
                new android.graphics.drawable.InsetDrawable(g, (w + 1) / 2), look.border(18, w + 1)});
    }

    /** OK: the camera full screen; the tile's own player goes first, so the camera serves one stream, not two. */
    void open() {
        if (cam == null) return;
        stopStream(true);
        TapoCameras.open(a, cam.name);
    }

    // ---- the player ------------------------------------------------------------------------------------------------

    private boolean plays() {
        return TapoRules.tilePlays(shows, resumed, homeScreen, screenOn);
    }

    private void update() {
        if (!plays()) {
            main.removeCallbacks(startNow);
            scheduled = false;
            // Back on Home later: tried again 1.5 s after it settles, not on the offline wait.
            retrying = false;
            stopStream(true);
            return;
        }
        if ((stream == null || !stream.running()) && !scheduled) {
            scheduled = true;
            main.postDelayed(startNow, retrying ? TapoRules.retryMs(fails) : TapoRules.START_DELAY_MS);
        }
    }

    private View brand;

    /** The camera's name under "Tapo Camera", left out when it only says the same again (a camera named "Tapo Camera"). */
    private void showName(String n) {
        String plain = n == null ? "" : n.trim().replaceAll("\\s+", " ");
        boolean same = plain.isEmpty() || plain.equalsIgnoreCase("Tapo Camera") || plain.equalsIgnoreCase("Tapo");
        name.setText(plain);
        name.setVisibility(same ? View.GONE : View.VISIBLE);
    }

    private void startNow() {
        scheduled = false;
        if (!plays() || cam == null) return;
        if (stream != null && stream.running()) return;
        stream = new TapoStream(a, cam, picture, TapoRules.NO_PICTURE_MS, "home tile", new TapoStream.Listener() {
            @Override public void playing() {
                fails = 0;
                retrying = false;
                state = LIVE;
                showing = cam.name;
                // the last picture stays until the live one is clean and at its size (never a green half-decoded frame,
                // never the picture growing into place): then it fades over it
                revealAt = SystemClock.uptimeMillis();
                main.removeCallbacks(reveal);
                main.removeCallbacks(watch);
                main.postDelayed(reveal, REVEAL_FIRST_MS);
                paintState();
            }

            @Override public void failed(int kind) {
                fails++;
                showing = null;
                main.removeCallbacks(reveal);
                main.removeCallbacks(watch);
                if (picture.getAlpha() > 0.99f) grab();
                picture.animate().cancel();
                picture.setAlpha(0f);
                stream = null;
                state = OFFLINE;
                retrying = true;
                paintState();
                update();
            }
        });
        stream.window(a.getWindow());
        stream.start();
    }

    /** The player released; with keep, the picture it had stays on the tile (not dimmed) until it plays again. */
    private void stopStream(boolean keep) {
        TapoStream s = stream;
        stream = null;
        showing = null;
        if (s == null) return;
        main.removeCallbacks(reveal);
        main.removeCallbacks(watch);
        // only a picture that was on show is kept (never one still being checked)
        if (keep && s.pictured() && picture.getAlpha() > 0.99f) grab();
        s.release();
        picture.animate().cancel();
        picture.setAlpha(0f);
        if (state == LIVE) state = IDLE;
        paintState();
    }

    /** The picture on screen now, kept at the tile's size (a camera that goes offline shows it dimmed). */
    private void grab() {
        try {
            if (!picture.isAvailable() || picture.getWidth() <= 0) return;
            Bitmap b = picture.getBitmap(picture.getWidth(), picture.getHeight());
            if (b == null || cam == null) return;
            // only the picture's own part of a padded decoder copy is kept
            float[] box = stream == null ? new float[]{1f, 1f} : stream.decoderBox();
            if (box[0] < 1f || box[1] < 1f) {
                int cw = Math.max(1, Math.round(b.getWidth() * box[0]) - 1), ch = Math.max(1, Math.round(b.getHeight() * box[1]) - 1);
                Bitmap part = Bitmap.createBitmap(b, 0, 0, Math.min(cw, b.getWidth()), Math.min(ch, b.getHeight()));
                if (part != b) b.recycle();
                b = part;
            }
            // never a half-decoded green picture in place of the last good one
            if (!clean(b)) return;
            still.setImageBitmap(b);
            lastFrame = b;
            lastFrameOf = cam.name;
            save(b, cam.name);
        } catch (RuntimeException ignored) {
            // no picture to keep
        }
    }

    // ---- the live picture shown only once it is clean -----------------------------------------------------------------

    /**
     * The first look at the live picture this long after its first frame, then every REVEAL_EVERY_MS (every
     * REVEAL_SLOW_MS after REVEAL_MAX_MS): never shown until a look is clean. Once shown, looked at every WATCH_MS; two
     * unclean looks in a row and the last picture covers it again until it is clean.
     */
    static final long REVEAL_FIRST_MS = 300, REVEAL_EVERY_MS = 120, REVEAL_MAX_MS = 4_000, REVEAL_SLOW_MS = 600,
            WATCH_MS = 700;
    private int unclean;
    private final Runnable watch = this::watchStep;
    private long revealAt;
    private final Runnable reveal = this::revealStep;

    private void revealStep() {
        if (stream == null || state != LIVE) return;
        if (!stream.look()) {
            main.postDelayed(reveal, SystemClock.uptimeMillis() - revealAt < REVEAL_MAX_MS ? REVEAL_EVERY_MS : REVEAL_SLOW_MS);
            return;
        }
        boolean had = still.getDrawable() != null;
        picture.animate().alpha(1f).setDuration(had ? 220 : 320).start();
        unclean = 0;
        main.removeCallbacks(watch);
        main.postDelayed(watch, WATCH_MS);
    }

    /** The shown picture looked at now and then: one that turns green is covered by the last clean one again. */
    private void watchStep() {
        if (stream == null || state != LIVE || picture.getAlpha() < 0.99f) return;
        if (stream.look()) {
            unclean = 0;
            if (cam != null && SystemClock.uptimeMillis() - lastKept > 60_000) {
                lastKept = SystemClock.uptimeMillis();
                grab();
            }
        } else if (++unclean >= 2) {
            picture.animate().cancel();
            picture.setAlpha(0f);
            revealAt = SystemClock.uptimeMillis();
            main.postDelayed(reveal, REVEAL_EVERY_MS);
            return;
        }
        main.postDelayed(watch, WATCH_MS);
    }

    private long lastKept;


    /** Whether a picture to keep is a real one, by the test the live picture has to pass (TapoRules.cleanFrame). */
    static boolean clean(Bitmap b) {
        Bitmap small = Bitmap.createScaledBitmap(b, 64, 36, true);
        int[] px = new int[64 * 36];
        small.getPixels(px, 0, 64, 0, 0, 64, 36);
        if (small != b) small.recycle();
        return TapoRules.cleanFrame(px);
    }

    // ---- the last picture kept on disk, so Home opens with it (never an empty tile) -------------------------------------

    private java.io.File stillFile(String camName) {
        return new java.io.File(a.getCacheDir(), "tapo_last_" + Integer.toHexString(camName.toLowerCase(java.util.Locale.ROOT).hashCode()) + ".jpg");
    }

    private void save(Bitmap b, String camName) {
        java.io.File f = stillFile(camName);
        Bitmap copy = b.copy(Bitmap.Config.ARGB_8888, false);
        new Thread(() -> {
            try (java.io.FileOutputStream out = new java.io.FileOutputStream(f)) {
                copy.compress(Bitmap.CompressFormat.JPEG, 85, out);
            } catch (java.io.IOException | RuntimeException ignored) {
                // kept in memory only
            } finally {
                copy.recycle();
            }
        }, "tapo-still").start();
    }

    /** The camera's last picture on the tile at once: in memory, else from disk (first Home after the launcher starts). */
    private void loadStill() {
        if (cam == null || still.getDrawable() != null) return;
        Bitmap mem = lastFrame(cam.name);
        if (mem != null) {
            still.setImageBitmap(mem);
            return;
        }
        java.io.File f = stillFile(cam.name);
        if (!f.isFile()) return;
        try {
            Bitmap b = android.graphics.BitmapFactory.decodeFile(f.getPath());
            if (b != null && !clean(b)) {
                // kept by an earlier version: a broken picture is worse than none
                f.delete();
                return;
            }
            if (b != null) {
                still.setImageBitmap(b);
                lastFrame = b;
                lastFrameOf = cam.name;
            }
        } catch (RuntimeException | OutOfMemoryError ignored) {
            // the icon then
        }
    }

    /** The tag and the picture for the state: LIVE with its red dot, Offline over the last picture dimmed, or nothing. */
    private void paintState() {
        boolean havePicture = still.getDrawable() != null;
        icon.setVisibility(havePicture ? View.GONE : View.VISIBLE);
        icon.setAlpha(state == OFFLINE ? 0.5f : 1f);
        if (state == OFFLINE) still.setColorFilter(0x8C000000, PorterDuff.Mode.SRC_ATOP); else still.clearColorFilter();
        if (state == LIVE) {
            SpannableString s = new SpannableString("●  LIVE");
            s.setSpan(new ForegroundColorSpan(0xFFFF3B30), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            tag.setText(s);
            tag.setTextColor(Color.WHITE);
            tag.setBackground(look.fill(7, 0x8C000000));
            tag.setVisibility(View.VISIBLE);
        } else if (state == OFFLINE) {
            tag.setText("OFFLINE");
            tag.setTextColor(0xE6FFFFFF);
            tag.setBackground(look.fill(7, 0xB3363A4A));
            tag.setVisibility(View.VISIBLE);
        } else {
            tag.setVisibility(View.GONE);
        }
    }

    /** The screen off or a screensaver on: as good as Home gone (the player goes); back on: as Home back. */
    private void listen(boolean on) {
        if (on && screen == null) {
            screen = new BroadcastReceiver() {
                @Override public void onReceive(Context c, Intent i) {
                    String what = i.getAction();
                    screenOn = Intent.ACTION_SCREEN_ON.equals(what) || Intent.ACTION_DREAMING_STOPPED.equals(what);
                    update();
                }
            };
            IntentFilter f = new IntentFilter();
            f.addAction(Intent.ACTION_SCREEN_OFF);
            f.addAction(Intent.ACTION_SCREEN_ON);
            f.addAction(Intent.ACTION_DREAMING_STARTED);
            f.addAction(Intent.ACTION_DREAMING_STOPPED);
            try {
                if (Build.VERSION.SDK_INT >= 33) a.registerReceiver(screen, f, Context.RECEIVER_NOT_EXPORTED);
                else a.registerReceiver(screen, f);
            } catch (RuntimeException e) {
                screen = null;
            }
        } else if (!on && screen != null) {
            try { a.unregisterReceiver(screen); } catch (RuntimeException ignored) { }
            screen = null;
        }
    }

    // ---- previews (tests) ------------------------------------------------------------------------------------------

    /** For the previews: the tile showing cam, with pic as its picture, live or offline (pic null: the icon). */
    void preview(TapoCameras.Cam c, Bitmap pic, boolean live) {
        cam = c;
        shows = true;
        showName(c.name);
        still.setImageBitmap(pic);
        state = live ? LIVE : OFFLINE;
        paintState();
        view.setVisibility(View.VISIBLE);
    }
}
