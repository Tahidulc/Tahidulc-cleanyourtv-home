package com.gathin.homefieldtv;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Bundle;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.view.View;
import android.widget.FrameLayout;

import com.gathin.broadcast.PlaylistStatus;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.Sources;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * A playlist's problem told to the family, once, while Homefield TV is open: a card at the foot of whatever is on
 * screen ("Couldn't refresh Sofa TV: the server didn't answer. Still showing the channels from today at 14:05."),
 * there for a few seconds and gone by itself. It takes no key and no focus: what is on screen carries on under it,
 * and the place to act is Settings › Playlists, where the playlist's line says the same with an amber dot.
 *
 * <p>What there is to tell comes from PlaylistStatus (noted by the Library as each read ends): looked at when the
 * reads are noted and when the app comes to the front, off the main thread; one met while the app is out of sight
 * waits for then. Told, it is not told again until the playlist's state changes. Several are shown one after another.
 */
final class PlaylistNotice extends View {
    /** How long a notice stays. */
    static final long SHOW_MS = 10_000L;
    /** The card's widest words, its padding and its gap from the foot (design pixels). */
    private static final float TEXT_W = 1040f, PAD_X = 34f, PAD_Y = 24f, DOT = 34f, FOOT = 64f;
    private static final String WHERE = "Settings  ›  Playlists";

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint wordsP = Type.paint(Type.ROW, Type.MEDIUM, Palette.TEXT1), whereP = Type.paint(Type.SMALL, Type.REGULAR, Palette.TEXT2);
    private final RectF card = new RectF();
    /** The words on screen, laid out as they are shown (never in onDraw). */
    private StaticLayout words;
    private final ArrayDeque<String> waiting = new ArrayDeque<>();
    private final Runnable next = this::next;

    PlaylistNotice(Context c) {
        super(c);
        setVisibility(GONE);
        setFocusable(false);
        edge.setStyle(Paint.Style.STROKE);
    }

    /** These words shown now, or after the ones on screen have had their time. */
    void show(String text) {
        if (text == null || text.isEmpty()) return;
        waiting.add(text);
        if (words == null) next();
    }

    /** Tests and previews: the words on screen now ("" for none). */
    String showing() {
        return words == null ? "" : words.getText().toString();
    }

    private void next() {
        removeCallbacks(next);
        String text = waiting.poll();
        if (text == null) {
            words = null;
            setVisibility(GONE);
            return;
        }
        words = Ui.layout(text, wordsP, Math.round(Ui.f(TEXT_W)), 3);
        setVisibility(VISIBLE);
        invalidate();
        postDelayed(next, SHOW_MS);
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(next);
    }

    @Override protected void onDraw(Canvas c) {
        StaticLayout l = words;
        if (l == null) return;
        float textW = 0f;
        for (int i = 0; i < l.getLineCount(); i++) textW = Math.max(textW, l.getLineWidth(i));
        textW = Math.max(textW, whereP.measureText(WHERE));
        float w = Ui.f(PAD_X * 2 + DOT) + textW, h = Ui.f(PAD_Y * 2 + 10f) + l.getHeight() + whereP.getTextSize();
        float cx = getWidth() / 2f, bottom = Ui.f(1080f - FOOT), rad = Ui.f(Look07.R_ROW + 8f);
        card.set(cx - w / 2f, bottom - h, cx + w / 2f, bottom);
        Shadows.draw(c, card, rad, Look07.SH_PANEL, 1f);
        fill.setColor(Palette.PANEL);
        c.drawRoundRect(card, rad, rad, fill);
        edge.setStrokeWidth(Math.max(1f, Ui.f(1.5f)));
        edge.setColor(Look07.EDGE);
        c.drawRoundRect(card, rad, rad, edge);
        // The amber dot, as on the playlist's line in Settings.
        float tx = card.left + Ui.f(PAD_X + DOT), ty = card.top + Ui.f(PAD_Y);
        fill.setColor(Look07.AMBER);
        c.drawCircle(card.left + Ui.f(PAD_X + 8f), ty + l.getLineBaseline(0) - wordsP.getTextSize() * 0.34f, Ui.f(7f), fill);
        wordsP.setColor(Palette.TEXT1);
        Ui.draw(c, l, tx, ty);
        whereP.setColor(Palette.TEXT2);
        c.drawText(WHERE, tx, ty + l.getHeight() + Ui.f(10f) + whereP.getTextSize() * 0.86f, whereP);
    }

    // ---- told as the reads are noted, and as the app comes to the front ---------------------------------------------------

    /** The screen in front (null while the app is out of sight), and its notice once one has been shown on it. */
    private static TvActivity front;
    private static PlaylistNotice view;
    /** Tests: notices are shown under a test only when one asks (the screens' own tests never meet one). */
    static boolean inTests;

    /** What PlaylistStatus tells as reads are noted (kept, so a test's next app takes the last one's place). */
    private static Runnable noted;

    /** Once, as the app starts (HomefieldApp): nothing is read here. */
    static void install(Application app) {
        if (noted != null) PlaylistStatus.unlisten(noted);
        noted = () -> check(app);
        front = null;
        view = null;
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(Activity a) {
                if (!(a instanceof TvActivity)) return;
                front = (TvActivity) a;
                // After the screen has had its first moments: a start is never held up for it.
                Exec.main.postDelayed(() -> check(app), 4_000L);
            }

            @Override public void onActivityPaused(Activity a) {
                if (a == front) front = null;
            }

            @Override public void onActivityDestroyed(Activity a) {
                if (view != null && view.getContext() == a) view = null;
            }

            @Override public void onActivityCreated(Activity a, Bundle b) {}

            @Override public void onActivityStarted(Activity a) {}

            @Override public void onActivityStopped(Activity a) {}

            @Override public void onActivitySaveInstanceState(Activity a, Bundle b) {}
        });
        PlaylistStatus.listen(noted);
    }

    /** What there is to tell looked for off the main thread, then shown on the screen in front (any thread). */
    static void check(Context app) {
        if (Guard.underTest() && !inTests) return;
        Runnable look = () -> {
            List<String[]> due = due(app, System.currentTimeMillis());
            if (!due.isEmpty()) Exec.main(() -> tell(app, due));
        };
        if (Exec.inline) look.run();
        else Exec.io(look);
    }

    /** Each playlist in use with something to tell that hasn't been told: {its id, the words}. */
    static List<String[]> due(Context c, long now) {
        List<String[]> out = new ArrayList<>();
        for (Sources.Entry e : Sources.inUse(c)) {
            PlaylistStatus.Kept k = PlaylistStatus.kept(c, e.id);
            if (!PlaylistStatus.tell(k)) continue;
            String words = PlaylistStatus.notice(k, e.name, now);
            if (!words.isEmpty()) out.add(new String[]{e.id, words});
        }
        return out;
    }

    /** Shown on the screen in front and noted as told; with the app out of sight they wait for it to come back (main thread). */
    private static void tell(Context app, List<String[]> due) {
        TvActivity tv = front;
        if (tv == null || tv.isFinishing()) return;
        if (view == null || view.getContext() != tv) {
            view = new PlaylistNotice(tv);
            tv.addContentView(view, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        }
        for (String[] d : due) {
            // Looked at again here: two reads noted close together find it told by the first.
            if (!PlaylistStatus.tell(PlaylistStatus.kept(app, d[0]))) continue;
            PlaylistStatus.told(app, d[0]);
            view.show(d[1]);
        }
    }

    /** Tests: the notice on the screen in front, or null when none has been shown on it. */
    static PlaylistNotice shown() {
        return view;
    }
}
