package com.gathin.homefieldtv;

import android.content.Context;
import android.net.wifi.WifiManager;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.media3.common.Player;

/**
 * The TV's Wi-Fi kept at full speed while a player plays (low latency on Android 10 and later: Wi-Fi power saving off
 * while the screen is on and the app in front; high performance before): with power saving on, a TV on Wi-Fi wakes its
 * radio only every few beacons and a live stream's packets queue up meanwhile. On a wired TV it holds nothing. One per
 * player (live TV's, the film player's): held while asked to play and opening or playing, let go when it pauses, ends,
 * fails or is released. Main thread.
 */
final class PlayLock {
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
            // no Wi-Fi on this TV: nothing to hold
        }
        wifi = l;
    }

    /** Pure: the Wi-Fi lock's mode on an Android version (low latency from Android 10; high performance before it). */
    @SuppressWarnings("deprecation")
    static int mode(int sdk) {
        return sdk >= 29 ? WifiManager.WIFI_MODE_FULL_LOW_LATENCY : WifiManager.WIFI_MODE_FULL_HIGH_PERF;
    }

    /** Pure: whether a player in this state wants the lock: asked to play, and opening, buffering or playing. */
    static boolean wanted(boolean playWhenReady, int playerState) {
        return playWhenReady && (playerState == Player.STATE_BUFFERING || playerState == Player.STATE_READY);
    }

    /** Held (true) or let go. */
    void set(boolean on) {
        if (on == held) return;
        held = on;
        // The automatic refreshes wait while anything plays (engine.Playing).
        com.gathin.homefieldtv.engine.Playing.set(on);
        if (wifi == null) return;
        try {
            if (on) wifi.acquire();
            else if (wifi.isHeld()) wifi.release();
        } catch (RuntimeException ignored) {
            // not allowed on this TV: the stream plays all the same
        }
    }

    /** Let go (the player is released). */
    void release() {
        set(false);
    }

    /** Whether the Wi-Fi lock is held now. */
    boolean held() {
        return held && (wifi == null || wifi.isHeld());
    }

    /** A listener that holds it while the player wants it (wanted()). */
    Player.Listener follow(@NonNull Player p) {
        return new Player.Listener() {
            @Override public void onEvents(@NonNull Player player, @NonNull Player.Events events) {
                if (events.containsAny(Player.EVENT_PLAY_WHEN_READY_CHANGED, Player.EVENT_PLAYBACK_STATE_CHANGED)) {
                    set(wanted(p.getPlayWhenReady(), p.getPlaybackState()));
                }
            }
        };
    }
}
