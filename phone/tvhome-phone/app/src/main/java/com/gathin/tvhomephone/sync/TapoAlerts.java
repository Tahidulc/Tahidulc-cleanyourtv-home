package com.gathin.tvhomephone.sync;

import android.app.Notification;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.util.Log;

import com.gathin.tvhomephone.App;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Camera alerts on the TVs: the Tapo app's notification that a camera saw movement goes to every paired TV (POST
 * /camera), whose launcher shows that camera's card. Only the Tapo app's notifications are looked at, and only while
 * this is on and notification access has been given; every other app's are left unread. The words go to the family's own
 * TVs only, and are never logged or kept.
 */
public class TapoAlerts extends NotificationListenerService {
    private static final String TAG = "TvHome.Tapo", TAPO = "com.tplink.iot", PREFS = "tapo_alerts";
    private static final Pattern PERSON = Pattern.compile("\\b(person|people|someone|human|face)\\b");
    private static final Pattern MOVED = Pattern.compile(
            "\\b(motion|movement|moving|person|people|someone|human|face|vehicle|car|pet|animal|line.crossing|crossed|intrusion|loitering)\\b");
    /** The Tapo app's other news, which is not movement even when it uses such a word. */
    private static final Pattern OTHER = Pattern.compile(
            "\\b(offline|online|firmware|battery|storage|sd card|subscription|tapo care|trial|offer|sale|log ?in|logged|turned (on|off)|disabled)\\b");

    private String lastWords = "";
    private long lastAt;

    // ---- what a notification says ------------------------------------------------------------------------------------

    /** Pure: "person" or "motion" for a notification about movement; null for anything else. */
    static String kind(String words) {
        String w = words == null ? "" : words.toLowerCase(Locale.ROOT);
        if (OTHER.matcher(w).find() || !MOVED.matcher(w).find()) return null;
        return PERSON.matcher(w).find() ? "person" : "motion";
    }

    // ---- the switch and its state ------------------------------------------------------------------------------------

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static boolean on(Context c) {
        return prefs(c).getBoolean("on", true);
    }

    static void setOn(Context c, boolean on) {
        prefs(c).edit().putBoolean("on", on).apply();
    }

    static boolean access(Context c) {
        String all = Settings.Secure.getString(c.getContentResolver(), "enabled_notification_listeners");
        if (all == null) return false;
        ComponentName me = new ComponentName(c, TapoAlerts.class);
        for (String s : all.split(":")) if (me.equals(ComponentName.unflattenFromString(s))) return true;
        return false;
    }

    /** Whether Android lets the app use the network with the phone asleep on the table. */
    static boolean background(Context c) {
        PowerManager pm = c.getSystemService(PowerManager.class);
        return pm == null || pm.isIgnoringBatteryOptimizations(c.getPackageName());
    }

    /** When the last alert came and what became of it, for the settings' line; "" before the first. */
    static String last(Context c) {
        long at = prefs(c).getLong("last_at", 0);
        if (at == 0) return "";
        return android.text.format.DateUtils.getRelativeTimeSpanString(at, System.currentTimeMillis(), 60_000L)
                + ": " + prefs(c).getString("last", "");
    }

    /** The phone may have stopped the listener to save battery: asked to be connected again (SyncWorker, every 15 minutes). */
    static void rebind(Context c) {
        if (!on(c) || !access(c)) return;
        try {
            requestRebind(new ComponentName(c, TapoAlerts.class));
        } catch (RuntimeException ignored) {
            // access taken away meanwhile
        }
    }

    // ---- the notifications ---------------------------------------------------------------------------------------------

    @Override public void onListenerDisconnected() {
        rebind(this);
    }

    @Override public void onNotificationPosted(StatusBarNotification sbn) {
        if (sbn == null || !TAPO.equals(sbn.getPackageName()) || !on(this)) return;
        Notification n = sbn.getNotification();
        if (n == null || (n.flags & Notification.FLAG_ONGOING_EVENT) != 0) return;
        Bundle x = n.extras;
        String words = (text(x, Notification.EXTRA_TITLE) + " " + text(x, Notification.EXTRA_TEXT) + " "
                + text(x, Notification.EXTRA_BIG_TEXT)).trim();
        if (words.isEmpty()) return;
        // The same one drawn again (a group's summary beside it).
        long now = SystemClock.elapsedRealtime();
        if (words.equals(lastWords) && now - lastAt < 5_000L) return;
        lastWords = words;
        lastAt = now;
        String kind = kind(words);
        if (kind == null) {
            note(this, "a Tapo notification that wasn't about movement");
            return;
        }
        send(this, words, kind, sbn.getPostTime(), false, null);
    }

    private static String text(Bundle x, String key) {
        CharSequence t = x == null ? null : x.getCharSequence(key);
        return t == null ? "" : t.toString().trim();
    }

    private static void note(Context c, String what) {
        prefs(c).edit().putLong("last_at", System.currentTimeMillis()).putString("last", what).apply();
        Tvs.changed();
    }

    /** To every paired TV at once, each on its own thread: a TV that is off keeps no other waiting. */
    static void send(Context c, String words, String kind, long at, boolean test, Runnable done) {
        Context a = c.getApplicationContext();
        java.util.List<JSONObject> tvs = new java.util.ArrayList<>();
        for (JSONObject t : Tvs.list(a)) if (!t.optString("token").isEmpty()) tvs.add(t);
        if (tvs.isEmpty()) {
            note(a, "no TV is paired yet");
            if (done != null) App.main.post(done);
            return;
        }
        PowerManager pm = a.getSystemService(PowerManager.class);
        PowerManager.WakeLock awake = pm == null ? null : pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "tvhome:camera");
        if (awake != null) awake.acquire(30_000L);
        java.util.Map<String, String> said = new java.util.TreeMap<>();
        java.util.concurrent.atomic.AtomicInteger left = new java.util.concurrent.atomic.AtomicInteger(tvs.size());
        for (JSONObject tv : tvs) {
            new Thread(() -> {
                String what;
                try {
                    JSONObject body = new JSONObject().put("words", words.length() > 200 ? words.substring(0, 200) : words)
                            .put("kind", kind).put("age", Math.max(0, System.currentTimeMillis() - at)).put("test", test);
                    what = said(Syncer.call(a, tv, "/camera", body, 5_000).optString("did"));
                } catch (IOException e) {
                    int s = Link.status(e);
                    what = s == 404 ? "needs the newer TV launcher" : s == 401 ? "needs pairing again" : "couldn't be reached";
                } catch (JSONException e) {
                    what = "couldn't be sent to";
                }
                synchronized (said) {
                    said.put(tv.optString("name"), what);
                }
                if (left.decrementAndGet() > 0) return;
                StringBuilder all = new StringBuilder();
                for (java.util.Map.Entry<String, String> e : said.entrySet()) {
                    all.append(all.length() == 0 ? "" : "; ").append(e.getKey()).append(' ').append(e.getValue());
                }
                note(a, all.toString());
                Log.i(TAG, "camera alert (" + kind + ") sent to " + tvs.size() + " TVs");
                if (awake != null && awake.isHeld()) awake.release();
                if (done != null) App.main.post(done);
            }, "camera-alert").start();
        }
    }

    /** Pure: the TV's answer (TapoMotion.fromPhone) in words, after its name. */
    static String said(String did) {
        switch (did == null ? "" : did) {
            case "ok": return "was sent it";
            case "no camera": return "has no Tapo camera set up";
            case "off": return "has Camera motion alerts off";
            case "asleep": return "is off";
            case "old": return "got it too late";
            case "on screen": return "already has the camera on screen";
            default: return "gave no answer";
        }
    }
}
