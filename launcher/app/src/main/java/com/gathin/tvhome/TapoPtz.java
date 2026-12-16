package com.gathin.tvhome;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.security.SecureRandom;
import java.util.concurrent.ExecutorService;

/**
 * Turning a Tapo camera from the TV (its full-screen view, TapoLiveActivity): ONVIF PTZ on the camera's port 2020 with
 * the Camera Account, as the motion events are. probe() asks the camera whether it can turn (a PTZ service and a
 * profile with a PTZ configuration: the C200, C210, C220, C500...; a fixed C110 or C320WS has neither), and only then
 * does the view offer the arrows. A held arrow is a ContinuousMove at a modest speed, sent again while it is held (each
 * lasting a second at most, so a lost Stop never leaves the camera turning) and a Stop when it comes up; a camera that
 * turns ContinuousMove down gets RelativeMove steps instead. One request at a time, on a thread of its own; logs say the
 * host and what the camera can do, never the account.
 */
final class TapoPtz {
    private static final String TAG = "TvHome.Tapo";
    /** The speed of a held arrow, and the step when only steps will do (shares of the camera's whole range). */
    static final float SPEED = 0.5f, STEP = 0.08f;
    /** A held arrow's move sent again this often (each asks for at most MOVE_S seconds); steps no faster than this. */
    static final long RESEND_MS = 700L, STEP_MS = 350L;
    static final int MOVE_S = 1;

    interface Ready {
        void ready(boolean canMove);
    }

    private final TapoCameras.Cam cam;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService one = Workers.one("tapo-ptz");
    private final SecureRandom random = new SecureRandom();
    private volatile String ptzUrl, token;
    private volatile long offset;
    private volatile boolean relative, closed;
    private int dx, dy;
    private long sentAt;

    TapoPtz(TapoCameras.Cam cam) {
        this.cam = cam;
    }

    boolean canMove() {
        return token != null && ptzUrl != null;
    }

    private String security() {
        byte[] nonce = new byte[16];
        random.nextBytes(nonce);
        return TapoOnvif.security(cam.user, cam.password, nonce, TapoOnvif.created(System.currentTimeMillis() + offset));
    }

    /** Whether the camera can turn, answered on the main thread (false on any trouble: no arrows then). */
    void probe(Ready r) {
        one.execute(() -> {
            boolean can = false;
            try {
                String device = TapoOnvif.deviceUrl(cam.host);
                TapoOnvif.Answer t = TapoOnvif.post(device, TapoOnvif.ACT_TIME, TapoOnvif.getSystemDateAndTime(), 4_000, null);
                long camera = TapoOnvif.cameraTime(t.body);
                offset = camera > 0 ? camera - System.currentTimeMillis() : 0;
                TapoOnvif.Answer caps = TapoOnvif.post(device, TapoOnvif.ACT_CAPS, TapoOnvif.getCapabilitiesAll(security()), 5_000, null);
                String ptz = caps.ok() ? TapoOnvif.ptzAddress(caps.body) : null;
                String media = caps.ok() ? TapoOnvif.mediaAddress(caps.body) : null;
                if (ptz != null) {
                    TapoOnvif.Answer p = TapoOnvif.post(media != null ? media : TapoOnvif.defaultEventsUrl(cam.host), TapoOnvif.ACT_PROFILES,
                            TapoOnvif.getProfiles(security()), 5_000, null);
                    String tok = p.ok() ? TapoOnvif.ptzProfile(p.body) : null;
                    if (tok != null) {
                        token = tok;
                        ptzUrl = ptz;
                        can = true;
                    }
                }
                Log.i(TAG, "ptz " + cam.host + ": " + (can ? "can turn" : "fixed camera" + (caps.ok() ? "" : " (capabilities " + caps.code + ")")));
            } catch (Exception e) {
                Log.i(TAG, "ptz " + cam.host + ": not reached (" + e.getClass().getSimpleName() + ")");
            }
            boolean answer = can;
            main.post(() -> { if (!closed) r.ready(answer); });
        });
    }

    /**
     * An arrow pressed or still held (x, y: -1, 0 or 1; y up): the camera turning that way. Main thread; cheap, as the
     * remote repeats a held key many times a second.
     */
    void move(int x, int y) {
        if (!canMove() || closed) return;
        long now = System.currentTimeMillis();
        boolean same = x == dx && y == dy;
        if (same && now - sentAt < (relative ? STEP_MS : RESEND_MS)) return;
        dx = x;
        dy = y;
        sentAt = now;
        one.execute(() -> send(x, y));
    }

    private void send(int x, int y) {
        if (closed) return;
        try {
            if (!relative) {
                TapoOnvif.Answer a = TapoOnvif.post(ptzUrl, TapoOnvif.ACT_CONTINUOUS,
                        TapoOnvif.continuousMove(security(), token, x * SPEED, y * SPEED, MOVE_S), 4_000, null);
                if (a.ok()) return;
                // Turned down: steps from now on (many Tapo firmwares take only RelativeMove).
                relative = true;
                Log.i(TAG, "ptz " + cam.host + ": continuous move refused (" + a.code + "), moving in steps");
            }
            TapoOnvif.post(ptzUrl, TapoOnvif.ACT_RELATIVE, TapoOnvif.relativeMove(security(), token, x * STEP, y * STEP), 4_000, null);
        } catch (Exception e) {
            Log.i(TAG, "ptz " + cam.host + ": move failed (" + e.getClass().getSimpleName() + ")");
        }
    }

    /** The arrow let go: the camera stops (a step needs no stop). */
    void stop() {
        if (dx == 0 && dy == 0) return;
        dx = 0;
        dy = 0;
        sentAt = 0;
        if (!canMove() || relative) return;
        one.execute(() -> {
            try {
                TapoOnvif.post(ptzUrl, TapoOnvif.ACT_STOP, TapoOnvif.stop(security(), token), 4_000, null);
            } catch (Exception ignored) {
                // the move's own timeout stops it within a second
            }
        });
    }

    /** The view gone: a last Stop if it was turning, then the thread ends. */
    void close() {
        stop();
        closed = true;
        one.shutdown();
    }
}
