package com.gathin.tvhome;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.VideoSize;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.rtsp.RtspMediaSource;

import java.util.List;

/**
 * A Tapo camera's live view, full screen: the picture filling the screen, with sound, and the camera's name and a LIVE
 * tag in the top corner that fade after a few seconds (any key brings them back). OK, Up or Down switch between the HD
 * stream and the SD one (remembered per camera); Menu opens the camera's setup form; Back closes. When the camera can't
 * be reached, a card says what went wrong (the password, the Wi-Fi, RTSP not set up) and what to check; OK tries again.
 *
 * The player is made when the view opens and released as soon as it closes or anything comes in front of it (the
 * launcher going to the background included), so nothing streams unseen. RTSP over UDP first, as the camera prefers;
 * Media3 moves to TCP by itself when no UDP packets come, and a stream that fails for any other reason than the password
 * or a refused connection is tried once more over TCP before the card shows. Logs name the host and stream only.
 */
public final class TapoLiveActivity extends Activity {
    private static final String TAG = "TvHome.Tapo";
    private static final long CORNER_MS = 4_000L, NO_PICTURE_MS = 20_000L;

    private final Handler main = new Handler(Looper.getMainLooper());
    private TapoLook look;
    private FrameLayout root, frame;
    private SurfaceView surface;
    private View scrim;
    private LinearLayout corner, connecting, problem, problemLines;
    private TextView liveTag, quality, sound, hint, problemTitle, connectingText;
    private ExoPlayer player;
    private TapoCameras.Cam cam;
    private boolean hd = true, tcp, noSound, pictured;
    private int videoW, videoH;
    private float videoRatio = 16f / 9f;

    private final Runnable fade = () -> {
        if (corner == null) return;
        corner.animate().alpha(0f).setDuration(600).start();
        hint.animate().alpha(0f).setDuration(600).start();
        scrim.animate().alpha(0f).setDuration(600).start();
    };
    private final Runnable noPicture = () -> {
        if (player != null && !pictured) {
            Log.w(TAG, "live " + TapoCameras.logName(cam, hd) + ": no picture after " + NO_PICTURE_MS / 1000 + " s");
            release();
            showProblem(TapoCameras.OTHER);
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        String name = getIntent().getStringExtra("name");
        cam = name == null ? null : TapoCameras.get(this, name);
        if (cam == null || !cam.ready()) {
            TapoCameras.edit(this, name);
            finish();
            return;
        }
        hd = TapoCameras.hd(this, cam.name);
        look = new TapoLook(this);
        build();
    }

    /** For the previews (tests): the view as built for a camera, without opening it. */
    void use(TapoCameras.Cam c, boolean hd) {
        cam = c;
        this.hd = hd;
        if (look == null) look = new TapoLook(this);
        if (root == null) build();
        quality.setText(hd ? "HD" : "SD");
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (cam != null) start();
    }

    @Override
    protected void onStop() {
        super.onStop();
        release();
        // Nothing to come back to: the next OK on the tile opens it afresh.
        if (!isChangingConfigurations()) finish();
    }

    @Override
    protected void onDestroy() {
        main.removeCallbacksAndMessages(null);
        release();
        super.onDestroy();
    }

    // ---- the screen ------------------------------------------------------------------------------------------------

    private void build() {
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        frame = new FrameLayout(this);
        root.addView(frame, new FrameLayout.LayoutParams(-1, -1));
        surface = new SurfaceView(this);
        frame.addView(surface, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));

        // A soft shade at the top so the name reads over a bright picture; it fades with the corner.
        scrim = new View(this);
        scrim.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x8C000000, 0x00000000}));
        root.addView(scrim, new FrameLayout.LayoutParams(-1, look.px(260), Gravity.TOP));

        corner = new LinearLayout(this);
        corner.setOrientation(LinearLayout.VERTICAL);
        TextView name = look.text(40, true, Color.WHITE);
        name.setText(cam.label());
        name.setShadowLayer(look.px(10), 0, look.px(2), 0x99000000);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        corner.addView(name);
        LinearLayout tags = new LinearLayout(this);
        tags.setGravity(Gravity.CENTER_VERTICAL);
        liveTag = look.tag("●  LIVE", TapoLook.RED, Color.WHITE);
        LinearLayout.LayoutParams lvl = new LinearLayout.LayoutParams(-2, -2);
        lvl.rightMargin = look.px(10);
        tags.addView(liveTag, lvl);
        quality = look.tag(hd ? "HD" : "SD", 0x59000000, Color.WHITE);
        tags.addView(quality);
        sound = look.text(17, false, 0xD9FFFFFF);
        sound.setText("No sound");
        sound.setVisibility(View.GONE);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-2, -2);
        sl.leftMargin = look.px(14);
        tags.addView(sound, sl);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-2, -2);
        tl.topMargin = look.px(12);
        corner.addView(tags, tl);
        FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(look.px(1100), -2, Gravity.TOP | Gravity.START);
        cl.leftMargin = look.px(72);
        cl.topMargin = look.px(56);
        root.addView(corner, cl);

        hint = look.text(18, false, 0xCCFFFFFF);
        Keys.set(hint, "OK or ▲ ▼  HD / SD    ·    Menu  change the camera    ·    Back  close");
        hint.setShadowLayer(look.px(8), 0, look.px(1), 0xCC000000);
        hint.setPadding(look.px(20), look.px(10), look.px(20), look.px(10));
        hint.setBackground(look.fill(24, 0x66000000));
        FrameLayout.LayoutParams hl = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        hl.bottomMargin = look.px(48);
        root.addView(hint, hl);

        connecting = new LinearLayout(this);
        connecting.setOrientation(LinearLayout.VERTICAL);
        connecting.setGravity(Gravity.CENTER_HORIZONTAL);
        ProgressBar spin = new ProgressBar(this);
        spin.setIndeterminate(true);
        spin.setIndeterminateTintList(ColorStateList.valueOf(Color.WHITE));
        connecting.addView(spin, new LinearLayout.LayoutParams(look.px(64), look.px(64)));
        connectingText = look.text(22, false, 0xE6FFFFFF);
        connectingText.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams ctl = new LinearLayout.LayoutParams(-2, -2);
        ctl.topMargin = look.px(18);
        connecting.addView(connectingText, ctl);
        root.addView(connecting, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));

        problem = new LinearLayout(this);
        problem.setOrientation(LinearLayout.VERTICAL);
        problem.setPadding(look.px(48), look.px(40), look.px(48), look.px(40));
        GradientDrawable card = look.fill(34, TapoLook.NAVY);
        card.setStroke(Math.max(1, look.px(1.5f)), 0x2EFFFFFF);
        problem.setBackground(card);
        TextView kicker = look.text(15, true, 0xA6FFFFFF);
        kicker.setLetterSpacing(0.2f);
        kicker.setText("TAPO CAMERA");
        problem.addView(kicker);
        problemTitle = look.text(36, true, Color.WHITE);
        LinearLayout.LayoutParams ptl = new LinearLayout.LayoutParams(-1, -2);
        ptl.topMargin = look.px(10);
        problem.addView(problemTitle, ptl);
        problemLines = new LinearLayout(this);
        problemLines.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams pll = new LinearLayout.LayoutParams(-1, -2);
        pll.topMargin = look.px(18);
        problem.addView(problemLines, pll);
        TextView keys = look.text(17, false, 0x8CFFFFFF);
        Keys.set(keys, "OK  try again    ·    ▲ ▼  HD / SD    ·    Menu  change the camera    ·    Back  close");
        LinearLayout.LayoutParams kl = new LinearLayout.LayoutParams(-1, -2);
        kl.topMargin = look.px(28);
        problem.addView(keys, kl);
        problem.setVisibility(View.GONE);
        root.addView(problem, new FrameLayout.LayoutParams(look.px(1040), -2, Gravity.CENTER));

        setContentView(root);
        showCorner();
    }

    /** The name, the tags and the keys back on screen, fading again in a few seconds. */
    private void showCorner() {
        if (corner == null) return;
        main.removeCallbacks(fade);
        corner.animate().cancel();
        hint.animate().cancel();
        scrim.animate().cancel();
        corner.setAlpha(1f);
        hint.setAlpha(1f);
        scrim.setAlpha(1f);
        main.postDelayed(fade, CORNER_MS);
    }

    /** The picture is on: LIVE in the corner. */
    private void live(boolean on) {
        liveTag.setVisibility(on ? View.VISIBLE : View.GONE);
    }

    private void showConnecting() {
        problem.setVisibility(View.GONE);
        hint.setVisibility(View.VISIBLE);
        live(false);
        connecting.setVisibility(View.VISIBLE);
        connectingText.setText("Connecting to " + cam.label() + (hd ? " · HD" : " · SD"));
    }

    /** The card for a kind of trouble (TapoCameras.kind), with what to check. */
    void showProblem(int kind) {
        connecting.setVisibility(View.GONE);
        live(false);
        // The card has the keys: not twice.
        hint.setVisibility(View.GONE);
        problemTitle.setText(TapoCameras.title(kind, cam.name));
        problemLines.removeAllViews();
        List<String> lines = TapoCameras.checks(kind, cam.host);
        for (int i = 0; i < lines.size(); i++) {
            LinearLayout row = new LinearLayout(this);
            TextView n = look.text(20, true, 0xFFFFD66B);
            n.setText(String.valueOf(i + 1));
            row.addView(n, new LinearLayout.LayoutParams(look.px(34), -2));
            TextView t = look.text(21, false, TapoLook.INK);
            t.setText(lines.get(i));
            row.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
            LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, -2);
            if (i > 0) rl.topMargin = look.px(12);
            problemLines.addView(row, rl);
        }
        problem.setVisibility(View.VISIBLE);
        problem.setAlpha(0f);
        problem.animate().alpha(1f).setDuration(220).start();
        showCorner();
    }

    /** For the previews: the corner over a picture (playing), or the connecting state. */
    void showPlaying(boolean playing) {
        problem.setVisibility(View.GONE);
        hint.setVisibility(View.VISIBLE);
        connecting.setVisibility(playing ? View.GONE : View.VISIBLE);
        live(playing);
        if (!playing) showConnecting();
    }

    FrameLayout pictureFrame() {
        return frame;
    }

    /** The picture filling the screen at the camera's own shape: as wide or as tall as needed, the rest cut off. */
    private void cover() {
        DisplayMetrics m = getResources().getDisplayMetrics();
        int w = root != null && root.getWidth() > 0 ? root.getWidth() : m.widthPixels;
        int h = root != null && root.getHeight() > 0 ? root.getHeight() : m.heightPixels;
        if (videoW <= 0 || videoH <= 0 || w <= 0 || h <= 0) return;
        float screen = w / (float) h;
        int sw, sh;
        if (screen > videoRatio) { sw = w; sh = Math.round(w / videoRatio); }
        else { sh = h; sw = Math.round(h * videoRatio); }
        surface.setLayoutParams(new FrameLayout.LayoutParams(sw, sh, Gravity.CENTER));
    }

    // ---- the player ------------------------------------------------------------------------------------------------

    private void start() {
        release();
        pictured = false;
        showConnecting();
        quality.setText(hd ? "HD" : "SD");
        sound.setVisibility(noSound ? View.VISIBLE : View.GONE);
        Log.i(TAG, "live " + TapoCameras.logName(cam, hd) + (tcp ? " tcp" : ""));
        DefaultLoadControl load = new DefaultLoadControl.Builder()
                // Live: play as soon as a little has come, and keep little, so the picture stays close to real time.
                .setBufferDurationsMs(500, 2_000, 250, 500)
                .build();
        ExoPlayer p = new ExoPlayer.Builder(this).setLoadControl(load).build();
        player = p;
        if (noSound) {
            p.setTrackSelectionParameters(p.getTrackSelectionParameters().buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).build());
        }
        p.setVideoSurfaceView(surface);
        p.addListener(new Player.Listener() {
            @Override public void onVideoSizeChanged(VideoSize v) {
                if (v.width <= 0 || v.height <= 0) return;
                videoW = v.width;
                videoH = v.height;
                videoRatio = v.width * (v.pixelWidthHeightRatio > 0 ? v.pixelWidthHeightRatio : 1f) / v.height;
                cover();
            }

            @Override public void onRenderedFirstFrame() {
                pictured = true;
                main.removeCallbacks(noPicture);
                connecting.setVisibility(View.GONE);
                live(true);
                Log.i(TAG, "live " + TapoCameras.logName(cam, hd) + ": playing" + (tcp ? " over tcp" : ""));
            }

            @Override public void onPlayerError(PlaybackException e) {
                if (player != p) return;
                failed(e);
            }
        });
        RtspMediaSource source = new RtspMediaSource.Factory()
                .setForceUseRtpTcp(tcp)
                .setTimeoutMs(8_000)
                .createMediaSource(MediaItem.fromUri(TapoCameras.streamUrl(cam, hd)));
        p.setMediaSource(source);
        p.setPlayWhenReady(true);
        p.prepare();
        main.removeCallbacks(noPicture);
        main.postDelayed(noPicture, NO_PICTURE_MS);
    }

    private void failed(PlaybackException e) {
        StringBuilder said = new StringBuilder(e.getErrorCodeName());
        for (Throwable t = e; t != null; t = t.getCause()) {
            said.append(" | ").append(t.getClass().getSimpleName()).append(": ").append(t.getMessage());
        }
        int kind = TapoCameras.kind(said.toString());
        // Only the kind and the player's own code: the causes' words could carry more than the host.
        Log.w(TAG, "live " + TapoCameras.logName(cam, hd) + (tcp ? " tcp" : "") + " failed: kind " + kind + ", " + e.getErrorCodeName());
        release();
        String lower = said.toString().toLowerCase(java.util.Locale.ROOT);
        if (!noSound && (lower.contains("audio") || lower.contains("alaw") || lower.contains("mlaw"))) {
            // The camera's sound is what the TV can't play: the picture without it.
            noSound = true;
            start();
            return;
        }
        boolean connectFailed = e.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED;
        if (!tcp && kind != TapoCameras.AUTH && kind != TapoCameras.REFUSED && !connectFailed) {
            tcp = true;
            start();
            return;
        }
        showProblem(kind);
    }

    private void release() {
        main.removeCallbacks(noPicture);
        ExoPlayer p = player;
        player = null;
        if (p != null) {
            p.clearVideoSurface();
            p.release();
        }
    }

    // ---- the remote ------------------------------------------------------------------------------------------------

    @Override
    public boolean onKeyDown(int code, KeyEvent e) {
        if (cam == null) return super.onKeyDown(code, e);
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_MENU:
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                return true;
            default:
                return super.onKeyDown(code, e);
        }
    }

    @Override
    public boolean onKeyUp(int code, KeyEvent e) {
        if (cam == null) return super.onKeyUp(code, e);
        boolean trouble = problem != null && problem.getVisibility() == View.VISIBLE;
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
                if (trouble) {
                    tcp = false;
                    start();
                } else {
                    switchQuality();
                }
                showCorner();
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
                switchQuality();
                showCorner();
                return true;
            case KeyEvent.KEYCODE_MENU:
                TapoCameras.edit(this, cam.name);
                finish();
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                showCorner();
                return true;
            default:
                return super.onKeyUp(code, e);
        }
    }

    private void switchQuality() {
        hd = !hd;
        TapoCameras.hd(this, cam.name, hd);
        tcp = false;
        start();
    }
}
