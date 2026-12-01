package com.gathin.tvhomephone.live;

import android.content.Context;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.media3.common.Player;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * What a player holds while it plays, and what waits for it. The Wi-Fi kept awake and at full speed (low latency on
 * Android 10 and later, high performance before): without it a tablet's Wi-Fi drops into power saving as the screen dims
 * or the app is left in the small window, and the stream falls behind and buffers. One per player (Live TV's, the
 * film player's, Two games' two), held only while asked to play and opening or playing, let go when it pauses, fails or
 * stops.
 *
 * <p>While any player holds one, busy() is true: the work that can wait (the playlists' and guide's automatic refresh,
 * the programme pictures' warm-up and catalogue checks) waits, and whenQuiet() runs it once nothing plays, so nothing
 * else takes the line (or the account's one connection) from the stream. Main thread for the instances; busy() and
 * whenQuiet() from any thread.
 */
public final class PlayLock {
    private static final Set<PlayLock> PLAYING = new LinkedHashSet<>();
    private static final Set<Runnable> WAITING = new LinkedHashSet<>();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private final WifiManager.WifiLock wifi;
    private boolean held;

    PlayLock(Context c, String name) {
        WifiManager.WifiLock l = null;
        try {
            WifiManager wm = (WifiManager) c.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wm != null) {
                l = wm.createWifiLock(mode(Build.VERSION.SDK_INT), "Homefield:" + name);
                l.setReferenceCounted(false);
            }
        } catch (RuntimeException ignored) {
            // no Wi-Fi on this device: nothing to hold
        }
        wifi = l;
    }

    /** Pure: the Wi-Fi lock's mode on an Android version (low latency from Android 10; high performance before it). */
    @SuppressWarnings("deprecation")
    static int mode(int sdk) {
        return sdk >= 29 ? WifiManager.WIFI_MODE_FULL_LOW_LATENCY : WifiManager.WIFI_MODE_FULL_HIGH_PERF;
    }

    /** Pure: whether a Media3 player in this state wants the lock: asked to play, and opening, buffering or playing. */
    static boolean wanted(boolean playWhenReady, int playerState) {
        return playWhenReady && (playerState == Player.STATE_BUFFERING || playerState == Player.STATE_READY);
    }

    /** Held (true) or let go. */
    void set(boolean on) {
        if (on == held) return;
        held = on;
        if (wifi != null) {
            try {
                if (on) wifi.acquire();
                else if (wifi.isHeld()) wifi.release();
            } catch (RuntimeException ignored) {
                // not allowed on this device: the stream plays all the same
            }
        }
        List<Runnable> run = null;
        synchronized (PLAYING) {
            if (on) {
                PLAYING.add(this);
            } else {
                PLAYING.remove(this);
                if (PLAYING.isEmpty() && !WAITING.isEmpty()) {
                    run = new ArrayList<>(WAITING);
                    WAITING.clear();
                }
            }
        }
        if (run != null) for (Runnable r : run) MAIN.post(r);
    }

    /** Let go (the player is released). */
    void release() {
        set(false);
    }

    /** Whether the Wi-Fi lock is held now. */
    boolean held() {
        return held && (wifi == null || wifi.isHeld());
    }

    /** A listener that holds it while the player wants it (wanted()), for a player used as it is. */
    Player.Listener follow(@NonNull Player p) {
        return new Player.Listener() {
            @Override public void onEvents(@NonNull Player player, @NonNull Player.Events events) {
                if (events.containsAny(Player.EVENT_PLAY_WHEN_READY_CHANGED, Player.EVENT_PLAYBACK_STATE_CHANGED)) {
                    set(wanted(p.getPlayWhenReady(), p.getPlaybackState()));
                }
            }
        };
    }

    /** Whether any player is playing (or opening) now. */
    static boolean busy() {
        synchronized (PLAYING) {
            return !PLAYING.isEmpty();
        }
    }

    /** r on the main thread once nothing plays: at once (posted) when nothing does now; each runnable once. */
    static void whenQuiet(Runnable r) {
        synchronized (PLAYING) {
            if (!PLAYING.isEmpty()) {
                WAITING.add(r);
                return;
            }
        }
        MAIN.post(r);
    }

    /** Tests: nothing playing, nothing waiting. */
    static void reset() {
        synchronized (PLAYING) {
            for (PlayLock l : new ArrayList<>(PLAYING)) {
                l.held = false;
                if (l.wifi != null && l.wifi.isHeld()) l.wifi.release();
            }
            PLAYING.clear();
            WAITING.clear();
        }
    }
}
