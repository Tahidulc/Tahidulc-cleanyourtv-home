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
import android.widget.ImageView;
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
 * tag in the top corner that fade after a few seconds (any key brings them back).
 *
 * The remote: on a camera that can turn (TapoPtz: the C200, C210, C500...), the arrows move it, as long as they are held,
 * a small arrow flashing at that edge of the screen; on a fixed camera they only bring the corner back. OK opens a row of
 * options at the foot: Talk (only when the camera's TP-Link password is given: TapoTalk), HD or SD (remembered per
 * camera), Sound on or off (remembered per camera, on at first; the speaker in the corner says which), and Change
 * details (the setup form); Left and Right along it, OK to pick, Back, Up or Down to close it. While talking a red pill
 * shows how loud the TV hears you, the camera's own sound is off, and OK or Back stops (it stops by itself after 60 s). Menu opens the setup form straight away; Back closes. When the camera can't be reached, a
 * card says what went wrong (the password, the Wi-Fi, RTSP not set up) and what to check; OK tries again, Up or Down
 * try the other quality.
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
    private boolean hd = true, tcp, noSound, pictured, soundOn = true, canMove;
    /** Moving the camera (null in the previews). */
    private TapoPtz ptz;
    /** The options row at the foot (HD/SD, sound, change details) and which is focused; the corner's speaker. */
    private LinearLayout options;
    private int optIdx;
    private ImageView speaker;
    /** The arrows at the screen's edges, flashing while the camera turns: up, down, left, right. */
    private final ImageView[] arrows = new ImageView[4];
    private final Runnable closeOptions = () -> showOptions(false);
    /** The options, in the row's order: Talk first when this camera can talk (a TP-Link password given). */
    private static final int OPT_TALK = 0, OPT_QUALITY = 1, OPT_SOUND = 2, OPT_DETAILS = 3;
    /** Talking through the camera: its session (null when not talking), the red pill with its meter, a short message. */
    private TapoTalk talk;
    private boolean talking;
    private LinearLayout talkPill;
    private TextView talkWords, notice;
    private final View[] bars = new View[5];
    private final Runnable hideNotice = () -> { if (notice != null) notice.setVisibility(View.GONE); };
    private static final int ASK_MIC = 41;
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

    /** The picture stopped moving with no error: started again, HD through the software decoder from now on. */
    private final TapoVideo.Watch watch = new TapoVideo.Watch(() -> {
        if (player == null) return;
        boolean own = TapoVideo.blameOwn(hd);
        Log.w(TAG, "live " + TapoCameras.logName(cam, hd) + ": the picture stood still, starting again" + (own ? " in software" : ""));
        start();
    });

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
        soundOn = TapoCameras.sound(this, cam.name);
        look = new TapoLook(this);
        build();
        // Whether this camera can turn: the arrows and their hint only once it says so.
        ptz = new TapoPtz(cam);
        ptz.probe(can -> {
            canMove = can;
            hintWords();
        });
    }

    /** For the previews: the view as on a camera that can turn (or not), and the options row open at idx (-1: shut). */
    void previewControls(boolean move, int idx) {
        canMove = move;
        hintWords();
        if (idx >= 0) {
            optIdx = idx;
            showOptions(true);
        } else showOptions(false);
    }

    /** For the previews: the arrow at an edge as it flashes while the camera turns (0 up, 1 down, 2 left, 3 right). */
    void previewArrow(int which) {
        arrows[which].setAlpha(1f);
    }

    /** For the previews (tests): the view as built for a camera, without opening it. */
    void use(TapoCameras.Cam c, boolean hd) {
        cam = c;
        this.hd = hd;
        if (look == null) look = new TapoLook(this);
        if (root == null) build();
        quality.setText(hd ? "HD" : "SD");
    }

    /** The camera this view is showing while it is on screen (its motion card is not shown over it); else null. */
    static volatile String watching;

    @Override
    protected void onStart() {
        super.onStart();
        if (cam != null) {
            watching = cam.name;
            // Its motion card, if up, goes: the camera is on the whole screen now.
            TapoAlert.close(false);
            start();
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        watching = null;
        stopTalk();
        if (ptz != null) ptz.stop();
        release();
        // Nothing to come back to: the next OK on the tile opens it afresh.
        if (!isChangingConfigurations()) finish();
    }

    @Override
    protected void onDestroy() {
        main.removeCallbacksAndMessages(null);
        stopTalk();
        if (ptz != null) ptz.close();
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
        // The sound: a speaker, struck through when it is off.
        speaker = new ImageView(this);
        speaker.setColorFilter(Color.WHITE);
        int sp = look.px(7);
        speaker.setPadding(sp, sp, sp, sp);
        speaker.setBackground(look.fill(8, 0x59000000));
        LinearLayout.LayoutParams spl = new LinearLayout.LayoutParams(look.px(38), look.px(34));
        spl.leftMargin = look.px(10);
        tags.addView(speaker, spl);
        paintSpeaker();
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
        hint.setShadowLayer(look.px(8), 0, look.px(1), 0xCC000000);
        hint.setPadding(look.px(20), look.px(10), look.px(20), look.px(10));
        hint.setBackground(look.fill(24, 0x66000000));
        FrameLayout.LayoutParams hl = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        hl.bottomMargin = look.px(48);
        root.addView(hint, hl);
        hintWords();

        // The arrows at the edges, seen only while the camera turns that way.
        float[] turn = {180f, 0f, 90f, -90f};
        int[] where = {Gravity.TOP | Gravity.CENTER_HORIZONTAL, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL,
                Gravity.START | Gravity.CENTER_VERTICAL, Gravity.END | Gravity.CENTER_VERTICAL};
        for (int i = 0; i < 4; i++) {
            ImageView ar = new ImageView(this);
            ar.setImageResource(R.drawable.ic_chevron_down);
            ar.setRotation(turn[i]);
            int ap = look.px(14);
            ar.setPadding(ap, ap, ap, ap);
            ar.setBackground(look.fill(36, 0x66000000));
            ar.setAlpha(0f);
            FrameLayout.LayoutParams al = new FrameLayout.LayoutParams(look.px(72), look.px(72), where[i]);
            al.setMargins(look.px(28), look.px(28), look.px(28), look.px(i == 1 ? 120 : 28));
            root.addView(ar, al);
            arrows[i] = ar;
        }

        // The options row at the foot: HD or SD, the sound, change details.
        options = new LinearLayout(this);
        options.setGravity(Gravity.CENTER_VERTICAL);
        options.setPadding(look.px(12), look.px(12), look.px(12), look.px(12));
        options.setBackground(look.fill(34, TapoLook.NAVY));
        for (int i = 0; i < 4; i++) {
            LinearLayout b = new LinearLayout(this);
            b.setGravity(Gravity.CENTER_VERTICAL);
            b.setPadding(look.px(22), look.px(12), look.px(26), look.px(12));
            ImageView ic = new ImageView(this);
            b.addView(ic, new LinearLayout.LayoutParams(look.px(26), look.px(26)));
            TextView t = look.text(20, true, Color.WHITE);
            LinearLayout.LayoutParams tl2 = new LinearLayout.LayoutParams(-2, -2);
            tl2.leftMargin = look.px(10);
            b.addView(t, tl2);
            LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-2, -2);
            if (i > 0) bl.leftMargin = look.px(10);
            options.addView(b, bl);
        }
        options.setVisibility(View.GONE);
        FrameLayout.LayoutParams ol = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        ol.bottomMargin = look.px(44);
        root.addView(options, ol);

        // While talking: a red pill at the foot, "Talking…", a meter of how loud, and the keys that stop it.
        talkPill = new LinearLayout(this);
        talkPill.setGravity(Gravity.CENTER_VERTICAL);
        talkPill.setPadding(look.px(22), look.px(14), look.px(26), look.px(14));
        talkPill.setBackground(look.fill(32, TapoLook.RED));
        ImageView mic = new ImageView(this);
        mic.setImageResource(R.drawable.ic_mic);
        mic.setColorFilter(Color.WHITE);
        talkPill.addView(mic, new LinearLayout.LayoutParams(look.px(28), look.px(28)));
        talkWords = look.text(21, true, Color.WHITE);
        LinearLayout.LayoutParams twl = new LinearLayout.LayoutParams(-2, -2);
        twl.leftMargin = look.px(12);
        talkPill.addView(talkWords, twl);
        LinearLayout meter = new LinearLayout(this);
        meter.setGravity(Gravity.CENTER_VERTICAL);
        for (int i = 0; i < bars.length; i++) {
            View bar = new View(this);
            bar.setBackground(look.fill(3, Color.WHITE));
            bar.setAlpha(0.3f);
            LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(look.px(6), look.px(10 + i * 4));
            bl.leftMargin = look.px(i == 0 ? 16 : 5);
            meter.addView(bar, bl);
            bars[i] = bar;
        }
        talkPill.addView(meter, new LinearLayout.LayoutParams(-2, look.px(28)));
        TextView stopKeys = look.text(17, false, 0xE6FFFFFF);
        Keys.set(stopKeys, "OK or Back  stop");
        LinearLayout.LayoutParams skl = new LinearLayout.LayoutParams(-2, -2);
        skl.leftMargin = look.px(20);
        talkPill.addView(stopKeys, skl);
        talkPill.setVisibility(View.GONE);
        FrameLayout.LayoutParams tpl = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        tpl.bottomMargin = look.px(48);
        root.addView(talkPill, tpl);

        notice = look.text(19, false, Color.WHITE);
        notice.setPadding(look.px(24), look.px(12), look.px(24), look.px(12));
        notice.setBackground(look.fill(24, 0xCC000000));
        notice.setVisibility(View.GONE);
        FrameLayout.LayoutParams nl = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        nl.bottomMargin = look.px(120);
        root.addView(notice, nl);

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

    /** The keys at the foot, as this camera has them: the arrows move it only when it can turn. */
    private void hintWords() {
        if (hint == null) return;
        Keys.set(hint, canMove ? "◀ ▲ ▼ ▶  move the camera    ·    OK  options    ·    Back  close"
                : (cam != null && cam.canTalk() ? "OK  options (talk, HD / SD, sound)" : "OK  options (HD / SD, sound)")
                        + "    ·    Menu  change the camera    ·    Back  close");
    }

    private void paintSpeaker() {
        if (speaker == null) return;
        // The camera's sound is off while talking, whatever the choice.
        boolean on = soundOn && !talking;
        speaker.setImageResource(on ? R.drawable.ic_speaker : R.drawable.ic_speaker_off);
        speaker.setContentDescription(on ? "Sound on" : "Sound off");
    }

    /** The options row up or away; its buttons say what each would do now, the focused one white. */
    private void showOptions(boolean on) {
        if (options == null) return;
        main.removeCallbacks(closeOptions);
        if (!on) {
            options.setVisibility(View.GONE);
            if (problem.getVisibility() != View.VISIBLE) hint.setVisibility(View.VISIBLE);
            return;
        }
        hint.setVisibility(View.GONE);
        options.setVisibility(View.VISIBLE);
        int[] order = optionOrder();
        if (optIdx >= order.length) optIdx = order.length - 1;
        for (int i = 0; i < options.getChildCount(); i++) {
            LinearLayout b = (LinearLayout) options.getChildAt(i);
            if (i >= order.length) {
                b.setVisibility(View.GONE);
                continue;
            }
            b.setVisibility(View.VISIBLE);
            String[] words = {"Talk", hd ? "Switch to SD" : "Switch to HD", soundOn ? "Sound off" : "Sound on", "Change details"};
            int[] icons = {R.drawable.ic_mic, R.drawable.ic_v2_play, soundOn ? R.drawable.ic_speaker_off : R.drawable.ic_speaker,
                    R.drawable.ic_settings};
            int o = order[i];
            boolean f = i == optIdx;
            b.setBackground(look.fill(24, f ? 0xF2FFFFFF : 0x00000000));
            ImageView ic = (ImageView) b.getChildAt(0);
            ic.setImageResource(icons[o]);
            ic.setColorFilter(f ? 0xFF111214 : Color.WHITE);
            TextView t = (TextView) b.getChildAt(1);
            t.setText(words[o]);
            t.setTextColor(f ? 0xFF111214 : Color.WHITE);
        }
        // Left alone, it goes again after a while.
        main.postDelayed(closeOptions, 8_000L);
    }

    /** The options the row has for this camera, in its order. */
    private int[] optionOrder() {
        return cam != null && cam.canTalk() ? new int[]{OPT_TALK, OPT_QUALITY, OPT_SOUND, OPT_DETAILS}
                : new int[]{OPT_QUALITY, OPT_SOUND, OPT_DETAILS};
    }

    private boolean optionsOpen() {
        return options != null && options.getVisibility() == View.VISIBLE;
    }

    /** OK on an option. */
    private void pickOption() {
        int[] order = optionOrder();
        switch (order[Math.min(optIdx, order.length - 1)]) {
            case OPT_TALK:
                showOptions(false);
                askTalk();
                break;
            case OPT_QUALITY:
                switchQuality();
                showOptions(true);
                break;
            case OPT_SOUND:
                soundOn = !soundOn;
                TapoCameras.sound(this, cam.name, soundOn);
                if (player != null) player.setVolume(soundOn && !talking ? 1f : 0f);
                paintSpeaker();
                showOptions(true);
                break;
            default:
                showOptions(false);
                TapoCameras.edit(this, cam.name);
                finish();
        }
    }

    /** An arrow held: the camera turning that way, the arrow at that edge flashing. */
    private void turn(int code) {
        int x = code == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : code == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : 0;
        int y = code == KeyEvent.KEYCODE_DPAD_UP ? 1 : code == KeyEvent.KEYCODE_DPAD_DOWN ? -1 : 0;
        if (ptz != null) ptz.move(x, y);
        int which = y > 0 ? 0 : y < 0 ? 1 : x < 0 ? 2 : 3;
        ImageView ar = arrows[which];
        ar.animate().cancel();
        ar.setAlpha(1f);
        ar.animate().alpha(0f).setStartDelay(250).setDuration(400).start();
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

    /** Media3's RTSP source and load control are marked unstable API; the launcher pins Media3's version. */
    @androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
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
        ExoPlayer.Builder make = new ExoPlayer.Builder(this, TapoVideo.renderers(this, hd)).setLoadControl(load);
        android.os.Looper own = TapoLooper.get();
        if (own != null) make.setPlaybackLooper(own);
        ExoPlayer p = make.build();
        player = p;
        p.setVolume(soundOn && !talking ? 1f : 0f);
        if (noSound) {
            p.setTrackSelectionParameters(p.getTrackSelectionParameters().buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).build());
        }
        p.setVideoSurfaceView(surface);
        watch.follow(p);
        p.addListener(new Player.Listener() {
            @Override public void onVideoSizeChanged(VideoSize v) {
                if (v.width <= 0 || v.height <= 0) return;
                videoW = v.width;
                videoH = v.height;
                videoRatio = v.width * (v.pixelWidthHeightRatio > 0 ? v.pixelWidthHeightRatio : 1f) / v.height;
                cover();
            }

            @Override public void onRenderedFirstFrame() {
                if (player != p) return;
                pictured = true;
                main.removeCallbacks(noPicture);
                watch.begin();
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
        boolean decoding = e.errorCode == PlaybackException.ERROR_CODE_DECODING_FAILED
                || e.errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED;
        if (decoding && TapoVideo.blameOwn(hd)) {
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
        watch.stop();
        ExoPlayer p = player;
        player = null;
        if (p != null) {
            p.clearVideoSurface();
            p.release();
        }
    }

    // ---- the remote ------------------------------------------------------------------------------------------------

    private static boolean isOk(int code) {
        return code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER;
    }

    private static boolean isArrow(int code) {
        return code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN || code == KeyEvent.KEYCODE_DPAD_LEFT
                || code == KeyEvent.KEYCODE_DPAD_RIGHT;
    }

    @Override
    public boolean onKeyDown(int code, KeyEvent e) {
        if (cam == null) return super.onKeyDown(code, e);
        boolean trouble = problem != null && problem.getVisibility() == View.VISIBLE;
        if (talking && (code == KeyEvent.KEYCODE_BACK || isOk(code))) return true;
        if (code == KeyEvent.KEYCODE_BACK) return optionsOpen() || super.onKeyDown(code, e);
        if (isArrow(code) && !optionsOpen() && !trouble) {
            // A held arrow turns the camera, the remote repeating the key while it is held.
            if (canMove) turn(code);
            showCorner();
            return true;
        }
        if (isOk(code) || isArrow(code) || code == KeyEvent.KEYCODE_MENU) return true;
        return super.onKeyDown(code, e);
    }

    @Override
    public boolean onKeyUp(int code, KeyEvent e) {
        if (cam == null) return super.onKeyUp(code, e);
        boolean trouble = problem != null && problem.getVisibility() == View.VISIBLE;
        if (talking && (code == KeyEvent.KEYCODE_BACK || isOk(code))) {
            stopTalk();
            return true;
        }
        if (optionsOpen()) {
            switch (code) {
                case KeyEvent.KEYCODE_DPAD_LEFT:
                    if (optIdx > 0) optIdx--;
                    showOptions(true);
                    return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (optIdx < options.getChildCount() - 1) optIdx++;
                    showOptions(true);
                    return true;
                case KeyEvent.KEYCODE_DPAD_UP:
                case KeyEvent.KEYCODE_DPAD_DOWN:
                case KeyEvent.KEYCODE_BACK:
                    showOptions(false);
                    return true;
                default:
                    if (isOk(code)) { pickOption(); return true; }
            }
        }
        if (isOk(code)) {
            if (trouble) {
                tcp = false;
                start();
            } else {
                optIdx = 0;
                showOptions(true);
            }
            showCorner();
            return true;
        }
        if (isArrow(code)) {
            if (trouble && (code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN)) switchQuality();
            else if (ptz != null) ptz.stop();
            showCorner();
            return true;
        }
        if (code == KeyEvent.KEYCODE_MENU) {
            TapoCameras.edit(this, cam.name);
            finish();
            return true;
        }
        return super.onKeyUp(code, e);
    }

    // ---- talking through the camera (TapoTalk) ---------------------------------------------------------------------

    /** Talk picked: the microphone asked for the first time, then the talk. */
    private void askTalk() {
        if (cam == null || !cam.canTalk() || talking) return;
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, ASK_MIC);
            return;
        }
        startTalk();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] asked, int[] given) {
        super.onRequestPermissionsResult(code, asked, given);
        if (code != ASK_MIC) return;
        if (given.length > 0 && given[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) startTalk();
        else say("The TV didn't let the launcher use the microphone");
    }

    private void startTalk() {
        if (talking || cam == null) return;
        talking = true;
        if (player != null) player.setVolume(0f);
        showTalk("Connecting…", 0f);
        talk = new TapoTalk(cam, new TapoTalk.Listener() {
            @Override public void talking() {
                if (talking) showTalk("Talking…", 0f);
            }

            @Override public void level(float l) {
                if (talking) meter(l);
            }

            @Override public void ended(int why) {
                talk = null;
                endTalk();
                if (why != TapoTalk.DONE) say(TapoTalk.message(why));
            }
        });
        talk.start();
    }

    /** Stops talking now (OK, Back, the view closing); the 60 s limit ends it the same way. */
    private void stopTalk() {
        TapoTalk t = talk;
        talk = null;
        if (t != null) t.stop();
        endTalk();
    }

    private void endTalk() {
        if (!talking) return;
        talking = false;
        if (player != null) player.setVolume(soundOn ? 1f : 0f);
        if (talkPill != null) talkPill.setVisibility(View.GONE);
        paintSpeaker();
        if (hint != null && (problem == null || problem.getVisibility() != View.VISIBLE)) hint.setVisibility(View.VISIBLE);
        showCorner();
    }

    private void showTalk(String words, float level) {
        if (talkPill == null) return;
        talkWords.setText(words);
        hint.setVisibility(View.GONE);
        talkPill.setVisibility(View.VISIBLE);
        paintSpeaker();
        meter(level);
    }

    private void meter(float level) {
        for (int i = 0; i < bars.length; i++) bars[i].setAlpha(level * bars.length > i + 0.2f ? 1f : 0.3f);
    }

    /** A short message at the foot, gone in a few seconds; nothing else stops. */
    private void say(String words) {
        if (notice == null || words == null || words.isEmpty()) return;
        notice.setText(words);
        notice.setVisibility(View.VISIBLE);
        main.removeCallbacks(hideNotice);
        main.postDelayed(hideNotice, 6_000L);
    }

    /** For the previews: the view while talking, at this level (no microphone, no camera). */
    void previewTalking(float level) {
        talking = true;
        showOptions(false);
        showTalk("Talking…", level);
    }

    /** For the previews: a message at the foot. */
    void previewSay(String words) {
        say(words);
    }

    private void switchQuality() {
        hd = !hd;
        TapoCameras.hd(this, cam.name, hd);
        tcp = false;
        start();
    }
}
