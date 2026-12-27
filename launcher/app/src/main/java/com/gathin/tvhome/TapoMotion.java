package com.gathin.tvhome;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.util.Log;

import java.io.IOException;
import java.security.SecureRandom;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Motion at a Tapo camera, while the screen is on: the camera's own ONVIF events (TapoOnvif), a PullPoint subscription
 * long-polled on one background thread per camera, a minute or so at a time. Movement (IsMotion, people, Tapo's smart
 * events) becomes a card over whatever app is on (TapoAlert), at most one a minute for a camera, never while that
 * camera is already on screen (Home's tile or its full-screen view), never with the screen off.
 *
 * Small on purpose: one socket waiting per camera and nothing else (no decoder, no polling of pictures), started with the
 * launcher's process and whenever the screen comes on, stopped as it goes off. A camera that has no events to give
 * (older firmware) or turns the account down is left alone for an hour, logged once; one that can't be reached is tried
 * again after 30 s, doubling up to ten minutes. Logs name the camera's address only, never its account.
 */
final class TapoMotion {
    private static final String TAG = "TvHome.TapoMotion";
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static Context app;
    private static BroadcastReceiver screen;
    /** The cameras being watched, by name (lower case). Main thread. */
    private static final Map<String, Watcher> watchers = new HashMap<>();
    /** When each camera's last card showed, by name (lower case). Main thread. */
    private static final Map<String, Long> lastCard = new HashMap<>();
    /** What has been logged once already ("host why"): a camera without events is said once, not hourly. */
    private static final Set<String> told = new HashSet<>();

    private TapoMotion() { }

    /** The launcher's process has started: the watchers as the screen and the switches are now, and on each screen on. */
    static void start(Context c) {
        main.post(() -> {
            if (app == null) app = c.getApplicationContext();
            if (screen == null) {
                screen = new BroadcastReceiver() {
                    @Override public void onReceive(Context ctx, Intent i) {
                        refreshNow();
                    }
                };
                IntentFilter f = new IntentFilter();
                f.addAction(Intent.ACTION_SCREEN_ON);
                f.addAction(Intent.ACTION_SCREEN_OFF);
                try {
                    if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(screen, f, Context.RECEIVER_NOT_EXPORTED);
                    else app.registerReceiver(screen, f);
                } catch (RuntimeException e) {
                    Log.w(TAG, "no screen on/off: " + e.getClass().getSimpleName());
                }
            }
            refreshNow();
        });
    }

    /** The cameras or the switch changed (TapoCameras.save, the Control Centre): the watchers to match. */
    static void refresh(Context c) {
        main.post(() -> {
            if (app == null) app = c.getApplicationContext();
            refreshNow();
        });
    }

    private static boolean screenOn() {
        PowerManager pm = app == null ? null : app.getSystemService(PowerManager.class);
        return pm == null || pm.isInteractive();
    }

    /** For the previews (tests): no watcher is ever started, so nothing tries to reach a camera. */
    static volatile boolean never;

    private static void refreshNow() {
        if (app == null || never) return;
        // Not while a phone passes the Tapo app's own alerts on: the cameras are then never asked.
        boolean on = screenOn() && TapoCameras.motionAlerts(app) && !TapoCameras.phoneTells(app);
        Map<String, TapoCameras.Cam> want = new HashMap<>();
        if (on) {
            List<TapoCameras.Cam> cams = TapoCameras.all(app);
            for (TapoCameras.Cam c : cams) if (c.ready() && !TapoCameras.silent(app, c.host)) want.put(c.name.toLowerCase(Locale.ROOT), c);
        }
        for (String k : new HashSet<>(watchers.keySet())) {
            Watcher w = watchers.get(k);
            TapoCameras.Cam now = want.get(k);
            if (now == null || !same(now, w.cam)) {
                w.stop();
                watchers.remove(k);
            }
        }
        for (Map.Entry<String, TapoCameras.Cam> e : want.entrySet()) {
            if (watchers.containsKey(e.getKey())) continue;
            Watcher w = new Watcher(e.getValue());
            watchers.put(e.getKey(), w);
            w.begin();
        }
    }

    private static boolean same(TapoCameras.Cam a, TapoCameras.Cam b) {
        return a.host.equals(b.host) && a.user.equals(b.user) && a.password.equals(b.password);
    }

    /** Said once for a camera and a reason (until the launcher restarts). */
    private static synchronized boolean once(String what) {
        return told.add(what);
    }

    /**
     * An alert of the Tapo app's, passed on by a paired phone (DeliveryLink /camera): the camera's card, by the same
     * rules as the camera's own events. Any thread. The answer says what became of it: "ok", "no camera" here, "off"
     * (the switch), "asleep", "old", or "on screen" already. A test (asked for on the phone) skips the minute's gap.
     */
    static String fromPhone(Context c, String words, String kind, long ageMs, boolean test) {
        Context a = c.getApplicationContext();
        List<TapoCameras.Cam> cams = new java.util.ArrayList<>();
        List<String> names = new java.util.ArrayList<>();
        for (TapoCameras.Cam cam : TapoCameras.all(a)) {
            if (!cam.ready()) continue;
            cams.add(cam);
            names.add(cam.name);
        }
        int i = TapoRules.about(names, words);
        if (i < 0) return "no camera";
        String name = cams.get(i).name;
        if (!test && !TapoCameras.phoneTells(a)) {
            TapoCameras.phoneTold(a);
            refresh(a);   // the watchers, no longer needed, stopped
        } else if (!test) {
            TapoCameras.phoneTold(a);
        }
        if (!TapoCameras.motionAlerts(a)) return "off";
        PowerManager pm = a.getSystemService(PowerManager.class);
        if (pm != null && !pm.isInteractive()) return "asleep";
        if (ageMs > TapoRules.PHONE_AGE_MS) return "old";
        if (name.equalsIgnoreCase(TapoHomeTile.showing()) || name.equalsIgnoreCase(TapoLiveActivity.watching)) return "on screen";
        main.post(() -> {
            if (app == null) app = a;
            if (test) lastCard.remove(name.toLowerCase(Locale.ROOT));
        });
        seen(name, "person".equals(kind) ? "person" : "motion");
        return "ok";
    }

    /** Movement at a camera (a watcher's thread): its card, when the rules let it show. */
    private static void seen(String name, String kind) {
        main.post(() -> {
            if (app == null) return;
            TapoCameras.Cam cam = TapoCameras.get(app, name);
            if (cam == null || !cam.ready()) return;
            String key = cam.name.toLowerCase(Locale.ROOT);
            boolean onScreen = cam.name.equalsIgnoreCase(TapoHomeTile.showing()) || cam.name.equalsIgnoreCase(TapoLiveActivity.watching)
                    || TapoAlert.showing(cam.name);
            long now = System.currentTimeMillis();
            if (!TapoRules.alertNow(now, lastCard.get(key), TapoCameras.motionAlerts(app), screenOn(), onScreen)) return;
            // The Control Centre's Notifications: cameras off, or Do not disturb (as Tuya's motion cards).
            boolean home = NotifyPrefs.homeNow();
            if (!NotifyPrefs.allowed(app, "camera", home)) {
                NotifyPrefs.held(app, "camera", home, null, "tapo card " + cam.name + ": " + kind);
                return;
            }
            lastCard.put(key, now);
            Log.i(TAG, "motion " + cam.host + ": " + kind);
            TapoAlert.show(app, cam, kind);
        });
    }

    // ---- one camera's watcher ----------------------------------------------------------------------------------------

    /** Turned down: why (TapoRules.NO_EVENTS or PASSWORD). */
    private static final class Refused extends Exception {
        final int why;

        Refused(int why, String what) {
            super(what);
            this.why = why;
        }
    }

    private static final class Watcher implements Runnable {
        final TapoCameras.Cam cam;
        private final SecureRandom random = new SecureRandom();
        private volatile boolean stopped;
        private volatile java.net.Socket waiting;
        private Thread thread;
        private long offset, until;
        private String events, sub;
        private boolean subscribed;

        Watcher(TapoCameras.Cam cam) {
            this.cam = cam;
        }

        void begin() {
            thread = new Thread(this, "tapo-motion");
            thread.setDaemon(true);
            thread.start();
        }

        /** Stopped at once: the waiting pull cut off; the subscription ended on its own thread as it goes. */
        void stop() {
            stopped = true;
            java.net.Socket c = waiting;
            if (c != null) {
                // Off the main thread: disconnecting a socket may block for a moment.
                new Thread(() -> {
                    try {
                        c.close();
                    } catch (java.io.IOException ignored) {
                        // gone already
                    }
                }, "tapo-motion-stop").start();
            }
            if (thread != null) thread.interrupt();
        }

        private final TapoOnvif.Holder holder = c -> waiting = c;
        private int quickCloses;
        /** The pull way that works for this camera (TapoRules.PULL_WAYS), kept across subscriptions. */
        private int way;
        private boolean wayFound;

        @Override public void run() {
            Workers.lower();
            int fails = 0;
            while (!stopped) {
                int why = TapoRules.UNREACHABLE;
                String what = "";
                subscribed = false;
                try {
                    watch();
                } catch (Refused r) {
                    why = r.why;
                    what = r.getMessage();
                } catch (Exception e) {
                    String m = e.getMessage();
                    what = e.getClass().getSimpleName() + (m == null ? "" : ": " + (m.length() > 120 ? m.substring(0, 120) : m));
                } finally {
                    end();
                }
                if (stopped) break;
                if (why == TapoRules.SILENT) {
                    // It takes a subscription but answers no pull: left alone for days, not asked again and again.
                    Log.w(TAG, cam.host + ": answers no pull (" + what + "), left alone; its alerts can come from the phone");
                    TapoCameras.setSilent(app, cam.host);
                    return;
                }
                if (subscribed) fails = 0;
                fails = why == TapoRules.UNREACHABLE ? fails + 1 : 1;
                long wait = TapoRules.backoffMs(why, fails);
                if (why == TapoRules.NO_EVENTS) {
                    if (once(cam.host + " no events")) Log.w(TAG, cam.host + ": no motion events from this camera (" + what + "), trying again hourly");
                } else if (why == TapoRules.PASSWORD) {
                    if (once(cam.host + " account")) Log.w(TAG, cam.host + ": the camera turned the Camera Account down for its events, trying again hourly");
                } else if (fails == 1 || fails % 10 == 0) {
                    Log.i(TAG, cam.host + ": can't reach its events (" + what + "), again in " + wait / 1000 + " s");
                }
                try {
                    Thread.sleep(wait);
                } catch (InterruptedException e) {
                    // stopped, or the screen came on again: the loop decides
                }
            }
        }

        private String security() {
            byte[] nonce = new byte[16];
            random.nextBytes(nonce);
            return TapoOnvif.security(cam.user, cam.password, nonce, TapoOnvif.created(System.currentTimeMillis() + offset));
        }

        private String compactSecurity() {
            byte[] nonce = new byte[16];
            random.nextBytes(nonce);
            return TapoOnvif.compactSecurity(cam.user, cam.password, nonce, TapoOnvif.created(System.currentTimeMillis() + offset));
        }

        private void watch() throws Exception {
            String device = TapoOnvif.deviceUrl(cam.host);
            // The camera's clock first, without the account: the digest is refused when the TV's is out by much.
            TapoOnvif.Answer t = TapoOnvif.post(device, TapoOnvif.ACT_TIME, TapoOnvif.getSystemDateAndTime(), 5_000, holder);
            long camera = TapoOnvif.cameraTime(t.body);
            offset = camera > 0 ? camera - System.currentTimeMillis() : 0;
            if (stopped) return;
            if (events == null) {
                TapoOnvif.Answer caps = TapoOnvif.post(device, TapoOnvif.ACT_CAPS, TapoOnvif.getCapabilities(security()), 5_000, holder);
                if (!caps.ok() && TapoOnvif.refusal(caps.code, caps.body) == TapoRules.PASSWORD) {
                    throw new Refused(TapoRules.PASSWORD, "capabilities " + caps.code);
                }
                String at = caps.ok() ? TapoOnvif.eventsAddress(caps.body) : null;
                events = at != null ? at : TapoOnvif.defaultEventsUrl(cam.host);
            }
            if (stopped) return;
            TapoOnvif.Answer a = TapoOnvif.post(events, TapoOnvif.ACT_CREATE,
                    TapoOnvif.createPullPoint(security(), TapoRules.SUBSCRIPTION_S), 8_000, holder);
            if (!a.ok()) throw new Refused(TapoOnvif.refusal(a.code, a.body), "subscribe " + a.code);
            sub = TapoOnvif.subscriptionAddress(a.body);
            if (sub == null) throw new Refused(TapoRules.NO_EVENTS, "no subscription address");
            until = System.currentTimeMillis() + TapoRules.SUBSCRIPTION_S * 1000L;
            subscribed = true;
            quickCloses = 0;
            Log.i(TAG, cam.host + ": watching for motion at " + TapoOnvif.masked(sub) + " (events " + TapoOnvif.masked(events) + ")");
            Thread.sleep(1_000L);
            while (!stopped) {
                if (TapoRules.renewNow(System.currentTimeMillis(), until)) {
                    TapoOnvif.Answer r = TapoOnvif.post(sub, TapoOnvif.ACT_RENEW, TapoOnvif.renew(security(), sub, TapoRules.SUBSCRIPTION_S), 8_000, holder);
                    if (!r.ok()) throw new IOException("renew " + r.code);
                    until = System.currentTimeMillis() + TapoRules.SUBSCRIPTION_S * 1000L;
                }
                long asked = System.currentTimeMillis();
                TapoOnvif.Answer p;
                try {
                    int[] w = TapoRules.PULL_WAYS[way];
                    String body = w[1] == 2 ? TapoOnvif.compactPull(compactSecurity(), w[0], 10)
                            : TapoOnvif.pullMessages(w[1] == 1 ? security() : "", w[2] == 1, sub, w[0], 10);
                    if (!wayFound) Log.i(TAG, cam.host + ": pull way " + way + " is " + body.length() + " bytes");
                    p = TapoOnvif.post(sub, TapoOnvif.ACT_PULL, body, (w[0] + 20) * 1000, holder, w[3] == 1);
                    if (!wayFound && !p.ok()) {
                        Log.i(TAG, cam.host + ": pull way " + way + " answered " + p.code + ", trying the next");
                        way = TapoRules.nextPullWay(way);
                        if (++quickCloses >= TapoRules.PULL_WAYS.length + 2) throw new Refused(TapoRules.SILENT, "pull " + p.code);
                        Thread.sleep(1_000L);
                        continue;
                    }
                    if (!wayFound) {
                        wayFound = true;
                        Log.i(TAG, cam.host + ": pull answered (way " + way + ")");
                    }
                    quickCloses = 0;
                } catch (IOException e) {
                    // A Tapo ends a pull that found nothing by shutting the connection without an answer: that round had no
                    // motion. Only a camera that keeps doing it at once is given up on (and subscribed to again).
                    if (stopped || !String.valueOf(e.getMessage()).contains("without an answer")) throw e;
                    boolean quick = System.currentTimeMillis() - asked < 1_500L;
                    if (quick && !wayFound) {
                        Log.i(TAG, cam.host + ": pull way " + way + " closed at once, trying the next");
                        way = TapoRules.nextPullWay(way);
                    }
                    quickCloses = quick ? quickCloses + 1 : 0;
                    // Once a way has been answered, a camera that turns the next pulls away at once is given a little
                    // longer between them (it answers again after a pause), and only given up on after many in a row.
                    if (!wayFound && quickCloses >= TapoRules.PULL_WAYS.length + 2) throw new Refused(TapoRules.SILENT, "closed at once");
                    if (quickCloses >= 30) throw e;
                    if (quick) Thread.sleep(wayFound ? 2_000L : 1_000L);
                    continue;
                }
                if (stopped) return;
                if (!p.ok()) throw new IOException("pull " + p.code);
                List<TapoOnvif.Event> got = TapoOnvif.events(p.body);
                String kind = TapoOnvif.motion(got);
                if (kind != null) {
                    Log.i(TAG, cam.host + ": motion (" + kind + ")");
                    seen(cam.name, kind);
                }
                // A camera that answers at once with nothing (ignoring the wait it was given): not round again at once.
                if (got.isEmpty() && System.currentTimeMillis() - asked < 1_000L) Thread.sleep(2_000L);
            }
        }

        /** The subscription ended, so the camera's few places for them are not used up (best effort, quickly). */
        private void end() {
            String s = sub;
            sub = null;
            if (s == null) return;
            Thread.interrupted();
            try {
                TapoOnvif.post(s, TapoOnvif.ACT_UNSUBSCRIBE, TapoOnvif.unsubscribe(security(), s), 3_000, null);
            } catch (Exception ignored) {
                // it ends by itself within SUBSCRIPTION_S
            }
        }
    }
}
