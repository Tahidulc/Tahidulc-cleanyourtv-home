package com.gathin.tvhomephone.live;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import com.gathin.broadcast.PlaylistStatus;
import com.gathin.tvhomephone.App;
import com.gathin.tvhomephone.MainActivity;
import com.gathin.tvhomephone.R;
import com.google.android.material.snackbar.Snackbar;

import java.util.ArrayList;
import java.util.List;

/**
 * A playlist's problem told to the family, once per problem (PlaylistStatus, noted by the Library as each of this
 * phone's own reads ends): it couldn't be refreshed, its login was refused, its subscription has ended. With the app
 * open, a line at the foot of the screen with Edit, which opens Settings at the playlists; with the app away (the
 * daily refresh), a notification on the "Your playlists" channel that opens the same place. Told, it is not told again
 * until the playlist's state changes. Each playlist's card in Settings says the same for as long as it lasts.
 *
 * <p>A subscription about to end already has its warnings (Expiry: a week before, a day before), so that is not told
 * a second time here. Nothing of a login is in any of the words.
 */
public final class PlaylistNotices {
    private PlaylistNotices() {}

    /** How long the line stays at the foot of the screen. */
    static final int SHOW_MS = 10_000;

    /** The app's main screen while it is in front (null otherwise), and how many of its screens are in view. */
    private static Activity front;
    private static int started;
    private static Runnable noted;

    /** Once, with the playlists' care (PlaylistCare.start): nothing is read here. */
    static void start(Context c) {
        Application app = (Application) c.getApplicationContext();
        if (noted != null) PlaylistStatus.unlisten(noted);
        noted = () -> check(app);
        front = null;
        started = 0;
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityStarted(Activity a) {
                started++;
            }

            @Override public void onActivityStopped(Activity a) {
                started = Math.max(0, started - 1);
            }

            @Override public void onActivityResumed(Activity a) {
                if (!(a instanceof MainActivity)) return;
                front = a;
                // What was met while the app was away and couldn't be said then, a moment after it is back.
                App.main.postDelayed(() -> check(app), 2_500L);
            }

            @Override public void onActivityPaused(Activity a) {
                if (a == front) front = null;
            }

            @Override public void onActivityCreated(Activity a, Bundle b) {}

            @Override public void onActivitySaveInstanceState(Activity a, Bundle b) {}

            @Override public void onActivityDestroyed(Activity a) {}
        });
        PlaylistStatus.listen(noted);
    }

    /** One thing to tell: the playlist, a short heading and the words. */
    static final class Due {
        final String id, title, words;

        Due(String id, String title, String words) {
            this.id = id;
            this.title = title;
            this.words = words;
        }
    }

    /**
     * Each playlist in use with a problem that hasn't been told. One whose subscription is about to end is noted as
     * told here without a word: Expiry's warnings are its notice.
     */
    static List<Due> due(Context c, long now) {
        List<Due> out = new ArrayList<>();
        for (Sources.Entry e : Sources.inUse(c)) {
            PlaylistStatus.Kept k = PlaylistStatus.kept(c, e.id);
            if (!PlaylistStatus.tell(k)) continue;
            if (!k.troubled()) {
                PlaylistStatus.told(c, e.id);
                continue;
            }
            String words = PlaylistStatus.notice(k, e.name, now);
            if (!words.isEmpty()) out.add(new Due(e.id, PlaylistStatus.heading(k, e.name), words));
        }
        return out;
    }

    /** Tests: notices are told under a test only when one asks (the other tests never meet one). */
    static boolean inTests;

    /** What there is to tell looked for off the main thread, then told (any thread). */
    static void check(Context app) {
        if ("robolectric".equals(android.os.Build.FINGERPRINT) && !inTests) return;
        App.io.execute(() -> {
            try {
                List<Due> due = due(app, System.currentTimeMillis());
                if (!due.isEmpty()) App.main.post(() -> tell(app, due));
            } catch (RuntimeException ignored) {
                // told at the next read
            }
        });
    }

    /** Told on the screen in front, or by a notification with the app away; noted as told only when it was (main thread). */
    static void tell(Context app, List<Due> due) {
        Activity a = front;
        for (Due d : due) {
            // Looked at again here: two reads noted close together find it told by the first.
            if (!PlaylistStatus.tell(PlaylistStatus.kept(app, d.id))) continue;
            if (a != null && !a.isFinishing()) {
                show(a, d);
            } else if (started > 0 || !notify(app, d)) {
                // Another of the app's screens is in front (a film, a channel), or notifications are off: it waits
                // for the app's main screen.
                continue;
            }
            PlaylistStatus.told(app, d.id);
        }
    }

    private static void show(Activity a, Due d) {
        View root = a.findViewById(android.R.id.content);
        if (root == null) return;
        Snackbar bar = Snackbar.make(root, d.words, SHOW_MS).setAction(R.string.live_edit, v -> a.startActivity(settings(a)));
        TextView text = bar.getView().findViewById(com.google.android.material.R.id.snackbar_text);
        if (text != null) text.setMaxLines(5);
        bar.show();
    }

    /** Settings at Live TV's playlists (as the expiry warning's tap opens). */
    static Intent settings(Context c) {
        return new Intent(c, MainActivity.class).putExtra(MainActivity.EXTRA_OPEN, MainActivity.OPEN_PLAYLISTS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
    }

    /** A notification on the "Your playlists" channel; false when this phone doesn't allow them. */
    static boolean notify(Context c, Due d) {
        NotificationManagerCompat m = NotificationManagerCompat.from(c);
        if (!m.areNotificationsEnabled()) return false;
        Expiry.channel(c);
        NotificationCompat.Builder b = new NotificationCompat.Builder(c, Expiry.CHANNEL)
                .setSmallIcon(R.drawable.live_ic_guide)
                .setContentTitle(d.title)
                .setContentText(d.words)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(d.words))
                .setColor(0xFFFFC93C)
                .setAutoCancel(true)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setContentIntent(Expiry.settings(c));
        try {
            m.notify(("playlist:" + d.id).hashCode(), b.build());
            return true;
        } catch (SecurityException e) {
            return false;
        }
    }
}
