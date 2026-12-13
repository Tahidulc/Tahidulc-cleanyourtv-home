package com.gathin.homefieldtv;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.widget.FrameLayout;

import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.IdleClock;
import com.gathin.homefieldtv.engine.Playing;
import com.gathin.homefieldtv.engine.Weather;
import com.gathin.homefieldtv.prefs.AmbientPrefs;

/**
 * Ambient mode (Settings › Appearance › Ambient mode: Off as it comes, else after 5, 10, 15 or 30 minutes): with the
 * remote resting that long and nothing playing, the ambient screen (AmbientView) comes over whatever the app shows; any
 * key takes it away and is used for nothing else, so the remote is back where it was. Never while something plays (live
 * TV full screen or in Home's mini TV, starting or reconnecting; a film or an episode, in front or behind; a trailer):
 * IdleClock counts the wait from when the playing stops, and anything starting to play takes the ambient screen away.
 *
 * <p>Light: nothing at the start (the setting is read on the quiet thread once the start has settled: StartQuiet), and
 * with it Off nothing at all. The wait is one postDelayed for when it may be over (a key only notes the time); while a
 * channel plays nothing is waiting (the player's word that it stopped starts the wait again). The view is made only when
 * it comes and let go when it goes; nothing runs while the app is out of sight (paused). The clock's words are drawn again once a minute. The weather (Open-Meteo, for the city chosen in Settings) is
 * asked for off the main thread a minute before the ambient screen is due and every 30 minutes while it shows, never
 * otherwise; when it can't be had the weather is left off the screen until it can.
 */
final class Ambient {
    private final TvActivity tv;
    private final FrameLayout root;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final IdleClock clock;
    private AmbientView view;
    private boolean resumed;
    /** The key that took the ambient screen away: its repeats and its letting go are used for nothing. */
    private int swallow = -1;
    /** The last weather had, when, and for which city ("" for none). */
    private static volatile Weather.Now weather;
    private static volatile long weatherAt;
    private static volatile String weatherFor = "";
    private boolean asking;
    private final Runnable look = this::look;
    private final Runnable minute = this::minute;
    private final Runnable refresh = this::refreshWeather;
    private final LiveTv.Listener live = this::liveChanged;
    private boolean listening;
    /** The minutes chosen as last read (-1: not read yet: read quietly after the start). */
    private int minutes = -1;
    private boolean reading;

    /** Made with the activity: nothing read or started here. */
    Ambient(TvActivity tv, FrameLayout root) {
        this.tv = tv;
        this.root = root;
        clock = new IdleClock(0, SystemClock.elapsedRealtime());
    }

    /** Whether the ambient screen is up. */
    boolean showing() {
        return view != null;
    }

    /**
     * A key (TvActivity.dispatchKeyEvent, before anything else): with the ambient screen up it takes it away and is used
     * for nothing else (true); otherwise the wait starts again and the key goes on (false).
     */
    boolean key(KeyEvent e) {
        int code = e.getKeyCode();
        if (code == swallow) {
            if (e.getAction() == KeyEvent.ACTION_UP) swallow = -1;
            return true;
        }
        clock.touch(SystemClock.elapsedRealtime());
        if (view == null) return false;
        if (e.getAction() == KeyEvent.ACTION_DOWN) swallow = code;
        hide();
        return true;
    }

    /** The app in front again: the wait starts from now. */
    void resumed() {
        resumed = true;
        if (minutes >= 0) {
            arm(minutes);
            return;
        }
        if (reading) return;
        reading = true;
        // The setting read off the main thread, once the start's own work has settled.
        android.content.Context app = tv.getApplicationContext();
        com.gathin.homefieldtv.engine.StartQuiet.after(() -> {
            int m = AmbientPrefs.minutes(app);
            Exec.main(() -> {
                reading = false;
                minutes = m;
                if (resumed) arm(m);
            });
        });
    }

    /** The wait counted from now for these minutes; the player listened to only while it is on. */
    private void arm(int m) {
        clock.setMinutes(m, SystemClock.elapsedRealtime());
        if (clock.on() && !listening) tv.live.addListener(live);
        else if (!clock.on() && listening) tv.live.removeListener(live);
        listening = clock.on();
        schedule();
    }

    /** The app out of sight: the ambient screen goes, nothing runs. */
    void paused() {
        resumed = false;
        hide();
        h.removeCallbacksAndMessages(null);
    }

    void release() {
        paused();
        if (listening) tv.live.removeListener(live);
        listening = false;
    }

    /** Settings › Ambient mode changed: the wait counted again for the new choice. */
    void settingsChanged() {
        minutes = AmbientPrefs.minutes(tv);
        if (minutes <= 0) hide();
        arm(minutes);
    }

    /**
     * Whether something plays now, so the ambient screen must not come (or must go): live TV loading, playing or
     * reconnecting (full screen or Home's mini TV), any player holding its lock (the film player too, in front or
     * behind), a trailer on screen, or the full-screen player showing at all.
     */
    boolean playing() {
        if (livePlaying()) return true;
        if (Playing.busy() || Trailer.onScreen()) return true;
        Screen t = tv.top();
        return t instanceof LiveScreen || t instanceof CatchupScreen;
    }

    /** Live TV loading, playing or reconnecting (full screen or Home's mini TV). */
    private boolean livePlaying() {
        int s = tv.live.state();
        return s == LiveTv.LOADING || s == LiveTv.PLAYING || s == LiveTv.RETRYING;
    }

    /**
     * One postDelayed for when the wait may be over (a minute sooner when there is a city, for its weather); a key
     * pressed meanwhile only moves the clock, and look() posts again for what is left.
     */
    private void schedule() {
        h.removeCallbacks(look);
        if (!resumed || !clock.on() || view != null) return;
        long until = clock.untilDue(SystemClock.elapsedRealtime());
        long wait = until > IdleClock.WEATHER_AHEAD_MS && AmbientPrefs.hasCity(tv) ? until - IdleClock.WEATHER_AHEAD_MS : until;
        h.postDelayed(look, Math.max(1_000L, wait));
    }

    private void look() {
        if (!resumed || view != null) return;
        long now = SystemClock.elapsedRealtime();
        if (clock.due(now, playing())) {
            show();
            return;
        }
        // A channel playing: nothing waits (liveChanged starts the wait again when it stops).
        if (livePlaying()) return;
        if (clock.weatherSoon(now, false)) weatherIfDue();
        schedule();
    }

    /** The ambient screen up, over everything, the slideshow going. */
    void show() {
        if (view != null) return;
        view = new AmbientView(tv, (int) (SystemClock.elapsedRealtime() / 1000L));
        view.weather(weatherNow(), AmbientPrefs.cityName(tv));
        root.addView(view, new FrameLayout.LayoutParams(-1, -1));
        view.setAlpha(0f);
        view.animate().alpha(1f).setDuration(Motion.lite() ? 0 : 900L).start();
        view.start();
        h.removeCallbacks(look);
        minuteAhead();
        weatherIfDue();
        h.removeCallbacks(refresh);
        h.postDelayed(refresh, Weather.REFRESH_MS);
    }

    /** The ambient screen taken away and let go; the wait starts again. */
    void hide() {
        h.removeCallbacks(minute);
        h.removeCallbacks(refresh);
        AmbientView v = view;
        view = null;
        if (v != null) {
            v.stop();
            v.animate().cancel();
            root.removeView(v);
        }
        clock.touch(SystemClock.elapsedRealtime());
        schedule();
    }

    /** Something started or stopped playing: up comes nothing, and what is up goes. */
    private void liveChanged() {
        if (view != null) {
            if (playing()) hide();
            return;
        }
        h.removeCallbacks(look);
        if (livePlaying()) return;
        // Stopped: the whole wait from now.
        clock.touch(SystemClock.elapsedRealtime());
        schedule();
    }

    private void minuteAhead() {
        h.removeCallbacks(minute);
        long now = System.currentTimeMillis();
        h.postDelayed(minute, 60_000L - now % 60_000L + 50);
    }

    private void minute() {
        if (view == null) return;
        if (playing()) {
            hide();
            return;
        }
        view.refresh();
        minuteAhead();
    }

    private void refreshWeather() {
        if (view == null) return;
        weatherIfDue();
        h.postDelayed(refresh, Weather.REFRESH_MS);
    }

    /** The weather had now, unless it is for another city or older than an hour and a half (then none is shown). */
    private Weather.Now weatherNow() {
        Weather.Now w = weather;
        if (w == null || !AmbientPrefs.city(tv).equals(weatherFor)) return null;
        return System.currentTimeMillis() - weatherAt > 3 * Weather.REFRESH_MS ? null : w;
    }

    /** The weather asked for (off the main thread) when a city is chosen and the last answer is old or for another one. */
    private void weatherIfDue() {
        if (!AmbientPrefs.hasCity(tv) || asking) {
            if (!AmbientPrefs.hasCity(tv) && view != null) view.weather(null, "");
            return;
        }
        String city = AmbientPrefs.city(tv);
        long now = System.currentTimeMillis();
        if (weather != null && city.equals(weatherFor) && now - weatherAt < Weather.REFRESH_MS) return;
        double lat = AmbientPrefs.lat(tv), lon = AmbientPrefs.lon(tv);
        String name = AmbientPrefs.cityName(tv);
        asking = true;
        Exec.io(() -> {
            Weather.Now got = Weather.fetch(lat, lon);
            Exec.main(() -> {
                asking = false;
                if (got != null) {
                    weather = got;
                    weatherAt = System.currentTimeMillis();
                    weatherFor = city;
                }
                // Not had: no weather on the screen (rather than an old one).
                if (view != null) view.weather(got, name);
            });
        });
    }

    /** Tests: the idle clock. */
    IdleClock clock() {
        return clock;
    }

    /** Tests: the posted check run now. */
    void lookNow() {
        look();
    }
}
