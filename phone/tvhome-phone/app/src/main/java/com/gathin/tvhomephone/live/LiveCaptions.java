package com.gathin.tvhomephone.live;

import android.app.Activity;
import android.content.Context;
import android.widget.Toast;

import androidx.annotation.OptIn;
import androidx.appcompat.app.AlertDialog;
import androidx.media3.common.Format;
import androidx.media3.common.Timeline;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;

import com.gathin.tvhomephone.R;
import com.gathin.tvhomephone.captions.CaptionView;
import com.gathin.tvhomephone.captions.Captioner;
import com.gathin.tvhomephone.captions.VoskModel;

/**
 * Automatic subtitles on live TV, in the full-screen player: on or off for every channel (Settings' Live TV, and the
 * player's Subtitles), the words made on the phone from what is said on the channel (captions.Captioner) and shown over
 * the picture in the family's subtitle look and size. A channel that sends subtitles of its own shows those instead.
 * Off while the channel is cast to a TV, in the small window and when the player isn't on screen.
 *
 * <p>The words are worked out ahead of the picture where they can be: once the family has ever switched them on, each
 * stream's sound is copied as the player loads it (Playback.sound(), captions.AudioTee), and the captioner is told
 * where the player is (Captioner.Deck). Switching them on says so at once in the words' place, before the first words.
 */
@OptIn(markerClass = UnstableApi.class)
final class LiveCaptions implements Captioner.Screen, Captioner.Deck {
    private static final String KEY = "auto_live", USED = "auto_live_used";
    /** How long "Subtitles on" stays when no words come to take its place. */
    private static final long CUE_MS = 2_500;

    /** On for every live channel (off unless switched on). */
    static boolean on(Context c) {
        return Subtitles.prefs(c).getBoolean(KEY, false);
    }

    static void setOn(Context c, boolean on) {
        android.content.SharedPreferences.Editor e = Subtitles.prefs(c).edit().putBoolean(KEY, on);
        // Once switched on, each stream's sound is copied as it loads from then on, so the words can be worked out ahead.
        if (on) e.putBoolean(USED, true);
        e.apply();
    }

    /** Whether a stream's sound should be copied as it loads: they are on, or have been. */
    static boolean wanted(Context c) {
        return on(c) || Subtitles.prefs(c).getBoolean(USED, false);
    }

    /** What the player says about the channel now: whether it sends subtitles of its own, and to show them. */
    interface Host {
        boolean channelHasOwn();

        void showOwn();

        boolean casting();
    }

    private final Activity a;
    private final CaptionView view;
    private final Host host;
    private final Captioner captioner;
    private final Playback playback;
    private final Timeline.Window window = new Timeline.Window();
    private final Runnable soundChanged = this::soundChanged, cueOff = this::cueOver;
    private boolean visible, asked;
    /** "Subtitles on" is up, until the first words or its time. */
    private boolean cue;

    LiveCaptions(Activity a, CaptionView view, Host host) {
        this.a = a;
        this.view = view;
        this.host = host;
        playback = Playback.get(a);
        captioner = new Captioner(a, this);
        captioner.deck(this);
        restyle();
    }

    /** Another stream went into the player (another channel, the same one opened again, the rewind): its sound's copy. */
    private void soundChanged() {
        captioner.source(visible ? playback.sound() : null);
    }

    private void cueOver() {
        if (!cue) return;
        cue = false;
        view.clear();
    }

    private void wipe() {
        cue = false;
        view.removeCallbacks(cueOff);
        view.clear();
    }

    // ---- the player, as the captioner asks ------------------------------------------------------------------------

    /** The picture's moment on the player's clock (its period's time, the time its samples carry; ms). */
    @Override public long positionMs() {
        ExoPlayer p = playback.player();
        if (p == null) return Long.MIN_VALUE;
        Timeline t = p.getCurrentTimeline();
        int i = p.getCurrentMediaItemIndex();
        if (t.isEmpty() || i < 0 || i >= t.getWindowCount()) return Long.MIN_VALUE;
        t.getWindow(i, window);
        return window.positionInFirstPeriodUs / 1000L + p.getCurrentPosition();
    }

    @Override public boolean playing() {
        ExoPlayer p = playback.player();
        return p != null && p.isPlaying();
    }

    @Override public float speed() {
        ExoPlayer p = playback.player();
        return p == null ? 1f : p.getPlaybackParameters().speed;
    }

    @Override public Format audioFormat() {
        ExoPlayer p = playback.player();
        return p == null ? null : p.getAudioFormat();
    }

    /** The phone's player has no sound delay of its own: what its place says is what is heard. */
    @Override public long soundDelayMs() {
        return 0;
    }

    /** The family's subtitle look and size, as set for films. */
    void restyle() {
        int look = Subtitles.look(a);
        view.setLook(look == 1 ? CaptionView.LOOK_BOX : look == 2 ? CaptionView.LOOK_YELLOW : CaptionView.LOOK_OUTLINE,
                Subtitles.SIZES[Subtitles.size(a)]);
    }

    /** The player is on screen (or back): listening starts when they're on and the channel has none of its own. */
    void resume() {
        visible = true;
        playback.onSound(soundChanged);
        captioner.source(playback.sound());
        if (on(a)) captioner.warm();
        check();
    }

    /** Off screen, in the small window, or cast elsewhere: listening stops. */
    void pause() {
        visible = false;
        playback.offSound(soundChanged);
        captioner.stop();
        captioner.source(null);
        wipe();
    }

    /** Another channel: the last one's words go, and it is looked at again once it plays. */
    void channelChanged() {
        captioner.clear();
        captioner.stop();
        cue = false;
        // On: the speech model read in while the channel starts, so the words can start with it.
        if (visible && on(a)) captioner.warm();
    }

    /** The channel's tracks are known (it has started): its own subtitles, or listening. */
    void check() {
        if (!visible || !on(a) || host.casting()) {
            captioner.stop();
            if (!on(a)) wipe();
            return;
        }
        if (host.channelHasOwn()) {
            captioner.stop();
            wipe();
            host.showOwn();
            return;
        }
        if (!captioner.running() && !VoskModel.fetching()) captioner.start(Playback.TAP);
    }

    /** Turned on or off from the player. */
    void set(boolean on) {
        setOn(a, on);
        asked = false;
        if (on) {
            captioner.warm();
            // Turned on for the first time with a channel on: its stream wasn't copied as it loaded, so it is opened again.
            if (visible && !host.casting() && playback.sound() == null) playback.soundAgain();
            check();
            if (captioner.running()) {
                // Said at once, in the words' place: the first words take over as soon as there are any.
                cue = true;
                view.setText(a.getString(R.string.captions_on_cue));
                view.removeCallbacks(cueOff);
                view.postDelayed(cueOff, CUE_MS);
            }
        } else {
            captioner.stop();
            captioner.release();
            wipe();
        }
    }

    // ---- what the captioner says ------------------------------------------------------------------------------

    @Override public void words(CharSequence text) {
        if (cue) {
            // "Subtitles on" stays until there are words to take its place.
            if (text == null || text.length() == 0) return;
            cue = false;
            view.removeCallbacks(cueOff);
        }
        view.setText(text);
    }

    @Override public int lineChars() {
        return view.fitChars();
    }

    @Override public boolean yellow() {
        return Subtitles.look(a) == 2;
    }

    @Override public void notice(String words) {
        if (visible) Toast.makeText(a, words, Toast.LENGTH_LONG).show();
    }

    @Override public void needModel() {
        if (asked || a.isFinishing()) return;
        asked = true;
        new AlertDialog.Builder(a)
                .setTitle(R.string.captions_title)
                .setMessage(a.getString(R.string.captions_model_ask, VoskModel.SIZE_MB))
                .setPositiveButton(R.string.captions_model_get, (d, w) -> fetch())
                .setNegativeButton(R.string.captions_not_now, (d, w) -> { })
                .show();
    }

    private void fetch() {
        view.setText(a.getString(R.string.captions_model_getting, 0));
        VoskModel.download(a, new VoskModel.Progress() {
            @Override public void progress(int percent) {
                if (visible && percent >= 0) view.setText(a.getString(R.string.captions_model_getting, percent));
            }

            @Override public void done(boolean ok) {
                view.setText(ok ? a.getString(R.string.captions_model_ready) : "");
                if (!ok) {
                    if (visible) Toast.makeText(a, R.string.captions_model_failed, Toast.LENGTH_LONG).show();
                    return;
                }
                check();
            }
        });
    }
}
