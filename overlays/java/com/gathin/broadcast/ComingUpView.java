package com.gathin.broadcast;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Coming up on screen (ComingUp: what and when; ComingUpArt: how it looks), the same view on Homefield TV and the phone.
 *
 * <p>As the pop-up (POPUP): on the TV, out of the way in the picture's bottom-left corner (ComingUp.corner): the panels at
 * ComingUp.POP_SCALE of their size side by side, at most three in sight (more slide into sight as the remote moves),
 * COMING UP with the lockup and the hint just over them, the picture darkened only behind that corner; on the phone the
 * picture dimmed under it and COMING UP along the top. Each panel rising and fading in one after another with a swish,
 * and going out all together with another. Left and Right move between them, OK sets a reminder (or watches one on now), Back closes it; it goes by itself 20 seconds after the last
 * key. Left and Right glide: the focus's ring and its lift slide to the next panel and the row slides to keep it in
 * sight (ComingUp.Slide: SLIDE_MS, slowing to a stop), the panels drawn once and only moved each frame (the render
 * thread draws the moved bitmaps; nothing is laid out or drawn anew as they go). On the phone the same panels slide
 * under a finger (one in the middle, the next peeking in), each snapping into place with the same glide, and a tap does
 * what OK does.
 *
 * <p>As a row (ROW, the phone's Sports): the phone's own cards (ComingUpArt.card), about three quarters of the screen
 * wide, sliding the same way, a tap setting a reminder or watching. Each panel is drawn onto a bitmap once a state (and
 * again when its pictures, the clubs' crests and the logos, come); nothing is made while it moves.
 *
 * <p>In the poster look (setLook: ComingUp.POSTER) the panels are ComingUpPoster's, the same size and in the same places;
 * the phone's row has poster cards a little over half the screen wide (as tall as a poster is), a tap on one the same.
 * A panel is drawn again when a side's photo comes (ComingUpPhotos tells it), never while it moves. A football game is
 * shown there only once both its players' match photos are ready (ComingUpPhotos.ready), never with a crest in a player's
 * place: the pop-up leaves the others out (none left: it doesn't come), the row takes each in as its photos come.
 */
public final class ComingUpView extends View {
    /** What it asks of the app. */
    public interface Host {
        /** Whether a reminder is set for it. */
        boolean isSet(ComingUp.Panel p);

        /** OK on it, or a tap: a reminder set or taken off (changed() after), or a game on now watched. */
        void press(ComingUp.Panel p);

        /** It has gone (Back, its time, a game watched). */
        void closed();

        /** The row's panels shown changed (the poster look takes a game in once its photos are ready): n now. */
        default void shown(int n) {
            // nothing to do
        }
    }

    public static final int POPUP = 0, ROW = 1;
    /** A poster card's width in a row (dp): a little over half the screen, between these. */
    public static final float CARD_LEAST_DP = 190f, CARD_MOST_DP = 250f;
    /** The TV corner's heading at this share of its full size (a 1080-high screen's px). */
    static final float HEAD_SCALE = 0.8f;

    private final int mode;
    private final boolean tv;
    private final ComingUpArt art;
    /** The poster look's drawing (made the first time it is needed), and whether it is the look. */
    private ComingUpPoster poster;
    private boolean posterLook, collageLook;
    /** The look's name (ComingUp.LOOKS), and the row it is on Coming up's shelf as (null: not kept there; ComingUpShelf). */
    private String lookName = ComingUp.COMPACT, shelfRow;
    private final MatchdayMotion light = new MatchdayMotion();
    private final Paint matchdayFocus = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Runnable shelved = this::photosCame;
    private final ComingUpPhotos.Listener photos = this::photosCame;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Paint bmp = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG), dim = new Paint(Paint.DITHER_FLAG);
    private final Map<Integer, Bitmap> drawn = new HashMap<>();
    private final Map<Integer, String> drawnFor = new HashMap<>();
    private final java.util.Set<Integer> missing = new java.util.HashSet<>();
    /** The panels given, and those shown of them (the poster look: the ones ready, ComingUpPhotos.ready). */
    private List<ComingUp.Panel> given = new ArrayList<>(), panels = new ArrayList<>();
    private Host host;
    private ComingUpArt.Pics pics;
    private ComingUp.Run run;
    private boolean sound = true, still, out, going;
    /** The pop-up sound chosen (Sfx.POP_SOUNDS; null until set: the default). */
    private String popSound;
    private long shownAt, goneAt;
    private int first;
    /** Where the row is slid to (px): gliding to where it is going, or under the finger. */
    private float offset;
    private final ComingUp.Slide scroll = new ComingUp.Slide(0f);
    /** The remote's panel as it glides (its place in the row, between two while it moves): the ring's and the lift's. */
    private final ComingUp.Slide ringAt = new ComingUp.Slide(0f);
    private Bitmap header;
    private int headerW = -1;
    private final Runnable plateChanged = this::invalidate;
    private final Runnable check = this::check;
    /** The phone card's width (dp) and the px a dp; a TV panel's px a design px. */
    private float cardW = 300f, dp;
    /** Whether the row has been measured (cardW its own; before then: from the screen's width). */
    private boolean measuredCard;

    public ComingUpView(Context c, int mode, boolean tv) {
        super(c);
        this.mode = mode;
        this.tv = tv;
        art = new ComingUpArt(c, ZoneId.systemDefault());
        dp = c.getResources().getDisplayMetrics().density;
        setFocusable(false);
        setWillNotDraw(false);
        if (mode == POPUP) setVisibility(GONE);
    }

    public void setHost(Host host) {
        this.host = host;
    }

    /** Where the pictures (the crests, the logos) come from: the app's own cache, decoded at the size shown. */
    public void setPics(ComingUpArt.Pics pics) {
        this.pics = pics;
    }

    /** The look (ComingUp.COMPACT or POSTER, each app's "Coming up look"): the panels drawn anew in it. */
    public void setLook(String look) {
        boolean p = ComingUp.poster(look), cl = ComingUp.collage(look);
        if (lookName.equals(ComingUp.look(look)) && p == posterLook && cl == collageLook) return;
        lookName = ComingUp.look(look);
        posterLook = p;
        collageLook = cl;
        forget();
        if (mode == ROW) {
            refilter();
            requestLayout();
        } else if (PosterTheme.active(lookName)) {
            MatchdayPlates.prefetch(getContext(), lookName, panels, plateChanged);
        }
        invalidate();
    }

    /**
     * A row whose posters are kept on Coming up's shelf as row ("phone-row", "phone-home"; ComingUpShelf): each drawn in
     * its final look is kept, and shown from there the moment the row opens, until it is drawn anew (no jump: the same size).
     */
    public void setShelf(String row) {
        shelfRow = row;
    }

    /** A row's first card's left and the gap between its cards (dp), and its poster cards' width (dp; 0: its own). */
    public void setRowSizes(float leadDp, float gapDp, float posterDp) {
        rowLeadDp = leadDp;
        rowGapDp = gapDp;
        rowCardDp = posterDp;
        measuredCard = false;
        forget();
        requestLayout();
    }

    private float rowLeadDp = 16f, rowGapDp = 12f, rowCardDp;

    /** Whether it shows the collage look (ComingUp.COLLAGE: its panels' collages made where they can be). */
    public boolean collageLook() {
        return collageLook;
    }

    /** Whether it shows the poster look. */
    public boolean posterLook() {
        return posterLook && !PosterTheme.active(lookName);
    }

    /** The swish as it comes and goes (the board's swishes' switch). */
    public void setSound(boolean on) {
        sound = on;
    }

    /** Which sound it comes and goes with (Sfx.POP_SOUNDS: Mixed unless another is chosen; Coming up is a detailed pop-up). */
    public void setPopSound(String setting) {
        String was = popSound;
        popSound = Sfx.popSetting(setting);
        // ready before it is first heard
        if (!popSound.equals(was)) Sfx.warm(getContext(), Sfx.popWarm(popSound));
    }

    /** The lighter tier: a plain fade, nothing rising. */
    public void setStill(boolean still) {
        this.still = still;
    }

    /** The panels shown (the row's, or the pop-up's before show()). */
    public void setPanels(List<ComingUp.Panel> list) {
        given = list == null ? new ArrayList<>() : new ArrayList<>(list);
        panels = shown(given);
        forget();
        if (run != null) run = new ComingUp.Run(panels.size(), SystemClock.uptimeMillis());
        first = 0;
        offset = 0f;
        scroll.jump(0f);
        ringAt.jump(0f);
        if (mode == ROW) requestLayout();
        invalidate();
    }

    public List<ComingUp.Panel> panels() {
        return new ArrayList<>(panels);
    }

    /** Pure of the network: the panels of list that are shown now (the poster look: ready, their halves asked for). */
    private List<ComingUp.Panel> shown(List<ComingUp.Panel> list) {
        MatchdayPlates.prefetch(getContext(), lookName, list, plateChanged);
        if (PosterTheme.active(lookName) || !posterLook) return new ArrayList<>(list);
        float pk = panelK(), pad = mode == ROW ? 0f : ComingUpArt.RING * pk;
        List<ComingUp.Panel> out = new ArrayList<>();
        // ready now, or kept on the shelf as last drawn (shown from there till it is ready)
        for (ComingUp.Panel p : list) if (ComingUpPhotos.ready(p, pk, pad) || shelf(p, pk) != null) out.add(p);
        return out;
    }

    /** A panel's poster as kept on the shelf at pk (null: none, or not a row kept there; read from disk when it is there). */
    private Bitmap shelf(ComingUp.Panel p, float pk) {
        if (shelfRow == null || !posterLook) return null;
        boolean set = host != null && host.isSet(p);
        float w = mode == ROW ? ComingUpPoster.W : ComingUpPoster.W + 2 * ComingUpPoster.RING;
        float hh = mode == ROW ? ComingUpPoster.H : ComingUpPoster.H + 2 * ComingUpPoster.RING;
        return ComingUpShelf.picture(getContext(), ComingUpShelf.name(lookName, p, shelfRow, set), Math.max(1, Math.round(w * pk)),
                Math.max(1, Math.round(hh * pk)));
    }

    /** A side's photo found or its half made: the row takes in the games now ready (or lets go of one no longer); drawn again. */
    private void photosCame() {
        if (mode == ROW && posterLook) refilter();
        invalidate();
    }

    /** The row's panels shown again from those given, where they changed: the card in sight kept in sight. */
    private void refilter() {
        List<ComingUp.Panel> next = shown(given);
        if (next.equals(panels)) return;
        float step = slotW() + gap();
        int at = step > 0f ? Math.round(offset / step) : 0;
        ComingUp.Panel was = at >= 0 && at < panels.size() ? panels.get(at) : null;
        panels = next;
        forget();
        int keep = was == null ? -1 : panels.indexOf(was);
        offset = Math.max(0, Math.min(panels.size() - 1, keep >= 0 ? keep : at)) * step;
        scroll.jump(offset);
        if (run != null) {
            run = new ComingUp.Run(panels.size(), SystemClock.uptimeMillis());
            run.focus = Math.max(0, Math.round(offset / Math.max(1f, step)));
        }
        ringAt.jump(run == null ? 0f : run.focus);
        // told after (it may be in the middle of measuring: the host shows or hides the row)
        int n = panels.size();
        if (host != null) h.post(() -> {
            if (host != null) host.shown(n);
        });
    }

    /** A panel's state changed (a reminder set or taken off): drawn again. */
    public void changed(ComingUp.Panel p) {
        int i = panels.indexOf(p);
        if (i >= 0) drop(i);
        invalidate();
    }

    /** Pictures came: the panels drawn without one of theirs drawn again. */
    public void picturesChanged() {
        for (Integer i : new ArrayList<>(missing)) drop(i);
        missing.clear();
        invalidate();
    }

    private void drop(int i) {
        Bitmap b = drawn.remove(i);
        drawnFor.remove(i);
        if (b != null) b.recycle();
    }

    private void forget() {
        for (Bitmap b : drawn.values()) b.recycle();
        drawn.clear();
        drawnFor.clear();
        missing.clear();
        if (header != null) header.recycle();
        header = null;
        headerW = -1;
    }

    // ---- the pop-up -------------------------------------------------------------------------------------------------

    /** Up now with these (nothing to show: nothing happens; false). */
    public boolean show(List<ComingUp.Panel> list) {
        if (list == null || list.isEmpty() || shown(list).isEmpty()) return false;
        setPanels(list);
        long now = SystemClock.uptimeMillis();
        run = new ComingUp.Run(panels.size(), now);
        out = true;
        going = false;
        shownAt = now;
        setVisibility(VISIBLE);
        if (sound) Sfx.play(getContext(), Sfx.popSound(popSound, true, true), 0f, 0.7f);
        h.removeCallbacks(check);
        h.postDelayed(check, 500);
        invalidate();
        return true;
    }

    /** Whether it is up (or going). */
    public boolean isOut() {
        return mode == POPUP && (out || getVisibility() == VISIBLE);
    }

    /** Going away now (Back, its time): every panel fading out together. */
    public boolean closing() {
        return out && going;
    }

    /** The panel the remote is on (-1: none). */
    public int focus() {
        return run == null ? -1 : run.focus;
    }

    /** Away, all together, with a swish (Back, its time). */
    public void close() {
        if (!out || going) return;
        if (run != null) run.back();
        going = true;
        goneAt = SystemClock.uptimeMillis();
        h.removeCallbacks(check);
        if (sound) Sfx.play(getContext(), Sfx.popSound(popSound, true, false), 0f, 0.6f);
        invalidate();
    }

    /** Away at once (the channel changed, something else came up): nothing heard. */
    public void gone() {
        h.removeCallbacks(check);
        boolean was = out;
        out = false;
        going = false;
        setVisibility(mode == POPUP ? GONE : VISIBLE);
        forget();
        if (was && host != null) host.closed();
    }

    private void check() {
        if (!out || going) return;
        if (run != null && run.over(SystemClock.uptimeMillis())) close();
        else h.postDelayed(check, 500);
    }

    /** The remote (TV): Left and Right, OK, Back; true when it took the key. */
    public boolean key(int code) {
        if (mode != POPUP || !out || going || run == null) return false;
        long now = SystemClock.uptimeMillis();
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (run.move(code == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1, now)) slide(now);
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_BUTTON_A:
                run.touch(now);
                press(run.focus);
                return true;
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_ESCAPE:
            case KeyEvent.KEYCODE_BUTTON_B:
                close();
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
                run.touch(now);
                return true;
            default:
                return false;
        }
    }

    /** The remote moved: the ring and the row glide to the new panel (at once in the lighter tier). */
    private void slide(long now) {
        int focus = run == null ? 0 : run.focus;
        float step = slotW() + gap();
        float to;
        if (tv) {
            first = ComingUp.first(focus, panels.size(), ComingUp.ACROSS, first);
            to = first * step;
        } else {
            to = focus * step;
        }
        if (still) {
            ringAt.jump(focus);
            scroll.jump(to);
        } else {
            ringAt.to(focus, now);
            scroll.to(to, now);
        }
        postInvalidateOnAnimation();
    }

    /** OK on the panel the remote is on. */
    public boolean ok() {
        return key(KeyEvent.KEYCODE_DPAD_CENTER);
    }

    /** Back (the phone's button or gesture, the TV's key): closed; false when it wasn't up. */
    public boolean back() {
        if (!isOut()) return false;
        close();
        return true;
    }

    private void press(int i) {
        if (i < 0 || i >= panels.size() || host == null) return;
        host.press(panels.get(i));
        drop(i);
        invalidate();
    }

    // ---- sizes ------------------------------------------------------------------------------------------------------

    /** The TV pop-up's corner pop-up: its panels small, in the bottom-left corner. */
    private boolean corner() {
        return tv && mode == POPUP;
    }

    /** The panels in sight in the TV's corner: {left, top, right, bottom} (ComingUp.corner). */
    private float[] cornerBox() {
        return ComingUp.corner(getWidth(), getHeight(), panels.size(), ComingUpArt.W, ComingUpArt.H, ComingUpArt.RING);
    }

    /**
     * A TV panel's px a design px: the screen's height over 1080 at ComingUp.POP_SCALE (on a phone, so the panels fill 62 %
     * of it).
     */
    private float k() {
        // not laid out yet (the pop-up before it comes): the screen's size
        float w = getWidth() > 0 ? getWidth() : getResources().getDisplayMetrics().widthPixels;
        float hh = getHeight() > 0 ? getHeight() : getResources().getDisplayMetrics().heightPixels;
        if (tv) return hh / 1080f * ComingUp.POP_SCALE;
        return Math.min(hh * 0.62f / (ComingUpArt.H + 2 * ComingUpArt.RING), w * 0.6f / (ComingUpArt.W + 2 * ComingUpArt.RING));
    }

    /** A panel's px a design px as drawn (the row's card's, else the pop-up's): what a host makes its photos ready at. */
    public float panelK() {
        return mode == ROW ? cardK() : k();
    }

    private float slotW() {
        return mode == ROW ? cardW * dp : (ComingUpArt.W + 2 * ComingUpArt.RING) * k();
    }

    /** The phone's poster card's px a design px (its width cardW dp). */
    private float cardK() {
        if (!measuredCard) cardW = cardWide(getResources().getDisplayMetrics().widthPixels);
        return cardW * dp / ComingUpPoster.W;
    }

    /** A poster card's width (dp) in a row w px wide: a little over half of it, between CARD_LEAST_DP and CARD_MOST_DP. */
    private float cardWide(int w) {
        if (rowCardDp > 0f) return rowCardDp;
        return Math.max(CARD_LEAST_DP, Math.min(CARD_MOST_DP, w / dp * 0.56f));
    }

    private float gap() {
        return mode == ROW ? rowGapDp * dp : ComingUp.GAP * k();
    }

    /** The row's first card's left (px). */
    private float lead() {
        if (mode == ROW) return rowLeadDp * dp;
        if (tv) return cornerBox()[0] - ComingUpArt.RING * k();
        // The phone's pop-up. Upright, the panel sits in the middle with its neighbours peeking; on its side,
        // as many as fit are centred, and when there are more they start at the margin and scroll in.
        float side = 16f * dp, room = getWidth() - 2f * side;
        int fit = Math.max(1, (int) ((room + gap()) / (slotW() + gap())));
        if (fit <= 1) return (getWidth() - slotW()) / 2f;
        if (panels.size() > fit) return side;
        int across = panels.size();
        return (getWidth() - across * slotW() - (across - 1) * gap()) / 2f;
    }

    @Override protected void onMeasure(int ws, int hs) {
        if (mode == ROW) {
            int w = MeasureSpec.getSize(ws);
            if (posterLook) {
                // a poster a little over half the screen wide, as tall as a poster is (the next one peeking in)
                float was = cardW;
                cardW = cardWide(w);
                boolean first = !measuredCard;
                measuredCard = true;
                // the cards' size known (or changed): the games ready at it
                if (first || was != cardW) refilter();
                setMeasuredDimension(w, Math.round(cardW * rowRatio() * dp));
                return;
            }
            cardW = Math.max(220f, Math.min(380f, w / dp * 0.76f));
            setMeasuredDimension(w, Math.round(ComingUpArt.CARD_H * dp));
            return;
        }
        super.onMeasure(ws, hs);
    }

    @Override protected void onSizeChanged(int w, int hh, int ow, int oh) {
        super.onSizeChanged(w, hh, ow, oh);
        forget();
        if (corner()) {
            // Darkened only behind the corner (rising from the bottom-left, gone by the screen's middle): the picture
            // stays clear.
            float u = hh / 1080f;
            RadialGradient g = new RadialGradient(0f, hh, 1250f * u, new int[]{0xB8000000, 0x8C000000, 0x00000000},
                    new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP);
            Matrix m = new Matrix();
            m.setScale(1f, 0.62f, 0f, hh);
            g.setLocalMatrix(m);
            dim.setShader(g);
        } else {
            dim.setShader(new LinearGradient(0, 0, 0, hh, 0x33000000, 0xA6000000, Shader.TileMode.CLAMP));
        }
    }

    // ---- drawing ----------------------------------------------------------------------------------------------------

    private float rowRatio() {
        if (!PosterTheme.active(lookName)) return ComingUpPoster.H / ComingUpPoster.W;
        float ratio = 1.25f;
        for (ComingUp.Panel item : panels) ratio = Math.max(ratio, MatchdayPlates.theme(lookName, item).height());
        return ratio;
    }

    private Bitmap bitmap(int i, boolean focused) {
        ComingUp.Panel p = panels.get(i);
        boolean set = host != null && host.isSet(p);
        float pk = mode == ROW ? cardK() : k(), pad = mode == ROW ? 0f : ComingUpArt.RING * pk;
        // the collage look: the panel's collage once made (ComingUpCollages, off the main thread), the poster's till then
        Bitmap collage = collageLook ? ComingUpCollages.get(getContext(), p, pk) : null;
        boolean themed = PosterTheme.active(lookName);
        String state = MatchdayPosterCard.state(p, lookName) + focused + "|" + set + "|" + getWidth() + "x" + getHeight() + "|" + posterLook
                + (posterLook ? "|" + ComingUpPhotos.state(p, pk, pad) : "") + "|" + (collage != null);
        Bitmap b = drawn.get(i);
        if (b != null && state.equals(drawnFor.get(i)) && !b.isRecycled()) return b;
        boolean ready = themed || !posterLook || ComingUpPhotos.ready(p, pk, pad), last = collageLook && ComingUpCollages.can(p) ? collage != null : ready;
        if (!last && (b == null || b.isRecycled())) {
            // not in its final look yet: as kept on the shelf (the row just opened), till it is drawn anew
            Bitmap kept = shelf(p, pk);
            if (kept != null) return kept;
        }
        if (posterLook && collage == null && !ready) {
            // a player's half being made again (a new size): the poster as drawn kept till it is, else nothing yet
            return b != null && !b.isRecycled() ? b : null;
        }
        if (b != null) b.recycle();
        boolean[] miss = {false};
        ComingUpArt.Pics noted = pics == null ? null : (url, w, hh) -> {
            Bitmap got = pics.get(url, w, hh);
            if (got == null) miss[0] = true;
            return got;
        };
        long now = System.currentTimeMillis();
        if (themed) {
            b = MatchdayPosterCard.card(getContext(), p, lookName, pk, pad, focused, noted);
        } else if (posterLook) {
            if (poster == null) poster = new ComingUpPoster(getContext(), ZoneId.systemDefault());
            if (collage != null) {
                b = mode == ROW ? poster.collageCard(collage, p, pk, set) : poster.collagePanel(collage, p, pk, focused, set, tv, !tv);
            } else {
                b = mode == ROW ? poster.card(p, pk, set, now, noted) : poster.panel(p, pk, focused, set, tv, now, noted, !tv);
            }
        } else {
            b = mode == ROW ? art.card(p, cardW, dp, set, now, noted) : art.panel(p, k(), focused, set, tv, now, noted, !tv);
        }
        drawn.put(i, b);
        drawnFor.put(i, state);
        // in its final look with every picture in: kept on the shelf for the next time the row opens
        if (!themed && shelfRow != null && posterLook && last && !miss[0] && !focused) {
            ComingUpShelf.put(getContext(), ComingUpShelf.name(lookName, p, shelfRow, set), b);
        }
        if (miss[0]) missing.add(i);
        else missing.remove(i);
        return b;
    }

    @Override protected void onDraw(Canvas c) {
        if (panels.isEmpty() || getWidth() <= 0) return;
        long t = SystemClock.uptimeMillis();
        boolean moving = false;
        float fade = 1f;
        if (mode == POPUP) {
            if (!out) return;
            if (going) {
                fade = ComingUp.out(t - goneAt);
                if (fade <= 0f) {
                    out = false;
                    going = false;
                    setVisibility(GONE);
                    forget();
                    if (host != null) host.closed();
                    return;
                }
                moving = true;
            }
            float in = Math.min(1f, (t - shownAt) / (float) ComingUp.IN_MS);
            dim.setAlpha(Math.round(255 * Math.min(in, fade)));
            c.drawRect(0, 0, getWidth(), getHeight(), dim);
            // COMING UP, the hint and the Homefield sports lockup over the panels (the TV's at its place, the phone's just
            // above the panel, its sides at the screen's margins).
            float k = tv ? getHeight() / 1080f : Math.min(k() * 1.15f, 1.6f * dp);
            float hx = 0f, hy;
            if (tv) {
                // Over the row, as wide as three panels, its foot just over the panels' rings.
                float[] full = ComingUp.corner(getWidth(), getHeight(), ComingUp.ACROSS, ComingUpArt.W, ComingUpArt.H, ComingUpArt.RING);
                float hk = k * HEAD_SCALE;
                if (header == null || headerW != getWidth()) {
                    if (header != null) header.recycle();
                    header = Bitmap.createBitmap(Math.max(1, Math.round(full[2] - full[0])), Math.round(ComingUpArt.CORNER_HEAD * hk),
                            Bitmap.Config.ARGB_8888);
                    art.cornerHeader(new Canvas(header), 0f, header.getWidth(), 0f, hk, true);
                    headerW = getWidth();
                }
                hx = full[0];
                hy = full[1] - ComingUpArt.RING * k() - 6f * k - header.getHeight();
            } else {
                if (header == null || headerW != getWidth()) {
                    if (header != null) header.recycle();
                    header = Bitmap.createBitmap(getWidth(), Math.round(70f * k), Bitmap.Config.ARGB_8888);
                    float side = 16f * dp;
                    art.header(new Canvas(header), side, getWidth() - side, 35f * k, k, false);
                    headerW = getWidth();
                }
                hy = Math.max(8f * dp, (getHeight() - (ComingUpArt.H + 2 * ComingUpArt.RING) * k()) / 2f - 76f * k);
            }
            bmp.setAlpha(Math.round(255 * Math.min(Math.max(0f, (t - shownAt - 200f) / 300f), fade)));
            c.drawBitmap(header, hx, hy, bmp);
            if (t - shownAt < 520L) moving = true;
        }
        int focus = run == null ? -1 : run.focus;
        // Where the row is slid to: the remote's panel kept in sight (TV), or the finger's place / its glide (phone).
        float step = slotW() + gap();
        if (mode == POPUP && tv) {
            int want = ComingUp.first(focus, panels.size(), ComingUp.ACROSS, first);
            if (want != first) {
                first = want;
                if (still) scroll.jump(first * step);
                else scroll.to(first * step, t);
            }
        }
        if (!dragging) {
            offset = scroll.at(t);
            moving |= scroll.moving(t);
        }
        float ring = focus < 0 ? -1f : ringAt.at(t);
        if (focus >= 0 && ringAt.moving(t)) moving = true;
        float lead = lead(), top = mode == ROW ? 0f : tv ? cornerBox()[1] - ComingUpArt.RING * k() : (getHeight() - (ComingUpArt.H + 2 * ComingUpArt.RING) * k()) / 2f;
        if (corner()) {
            // Only the panels in the corner's row show (more slide in from its edges): room for the rings and the lift.
            float[] box = cornerBox();
            float room = (ComingUpArt.RING + 14f) * k();
            c.save();
            c.clipRect(box[0] - room, 0f, box[2] + room, getHeight());
        }
        float rise = still ? 0f : ComingUp.RISE * (mode == ROW ? 0f : tv ? k() : k());
        boolean glide = mode == POPUP && tv && !going;
        float ringA = 0f, ringDy = 0f;
        boolean themed = PosterTheme.active(lookName);
        int cue = focus >= 0 ? focus : Math.round(offset / Math.max(1f,step));
        boolean settled = themed && !still && !going && !dragging && !moving && isShown() && hasWindowFocus();
        if (!settled) light.reset();
        for (int i = 0; i < panels.size(); i++) {
            float x = lead + i * step - offset;
            if (x > getWidth() || x + slotW() < 0) continue;
            float e = mode == POPUP ? ComingUp.in(i, panels.size(), t - shownAt) : 1f;
            if (mode == POPUP && e < 1f) moving = true;
            float a = Math.min(e, fade);
            if (a <= 0f) continue;
            boolean selected = tv && i == focus && !going;
            Bitmap b = bitmap(i, !themed && selected);
            if (b == null) continue;
            bmp.setAlpha(Math.round(255 * a));
            float dy = going ? (1f - fade) * rise * 0.5f : (1f - e) * rise;
            float lift = glide ? 1f + ComingUp.LIFT * ComingUp.lit(i, ring) : 1f;
            if (lift != 1f) {
                // The remote's panel a little bigger, growing and shrinking as the focus glides (a transform: the render
                // thread scales the bitmap it already has).
                c.save();
                // Grown from its top edge, so it never reaches up into the line over the panels.
                c.scale(lift, lift, x + b.getWidth() / 2f, top + dy + ComingUpArt.RING * k());
            }
            c.drawBitmap(b, x, top + dy, bmp);
            if (settled && i == cue && a >= 1f) {
                float edge = mode == ROW ? 0 : Math.round(ComingUpArt.RING * k());
                moving |= light.draw(c,panels.get(i),lookName,t,x+edge,top+dy+edge,
                        b.getWidth()-2*edge,b.getHeight()-2*edge,getContext(),b,pics);
            }
            if (themed && selected) {
                // Keep focus outside the bitmap cache as the remote moves between cards.
                float pad = mode == ROW ? 0 : Math.round(ComingUpArt.RING * k());
                float stroke = Math.max(1f, (b.getWidth() - 2 * pad) * .01f);
                float inset = pad + stroke / 2;
                matchdayFocus.setColor(0xffffffff);
                matchdayFocus.setAlpha(bmp.getAlpha());
                matchdayFocus.setStyle(Paint.Style.STROKE);
                matchdayFocus.setStrokeWidth(stroke);
                c.drawRect(x + inset, top + dy + inset, x + b.getWidth() - inset,
                        top + dy + b.getHeight() - inset, matchdayFocus);
            }
            if (lift != 1f) c.restore();
            if (i == focus) {
                ringA = a;
                ringDy = dy;
            }
        }
        if (!themed && glide && focus >= 0 && ringA > 0f) {
            // The ring, gliding from the panel it was on to the remote's.
            float rx = lead + ring * step - offset, s = 1f + ComingUp.LIFT;
            float bw = (ComingUpArt.W + 2 * ComingUpArt.RING) * k();
            c.save();
            c.scale(s, s, rx + bw / 2f, top + ringDy + ComingUpArt.RING * k());
            art.ring(c, rx, top + ringDy, k(), ringA);
            c.restore();
        }
        if (corner()) c.restore();
        if (moving || dragging) postInvalidateOnAnimation();
    }

    // ---- the finger (the phone) -------------------------------------------------------------------------------------

    private boolean dragging;
    private float downX, downY, downOffset;
    private VelocityTracker vt;

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (tv || panels.isEmpty() || mode == POPUP && (!out || going)) return mode == POPUP && out;
        int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
        float step = slotW() + gap(), max = Math.max(0f, (panels.size() - 1) * step);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downY = e.getY();
                downOffset = offset;
                if (vt != null) vt.recycle();
                vt = VelocityTracker.obtain();
                vt.addMovement(e);
                if (run != null) run.touch(SystemClock.uptimeMillis());
                return true;
            case MotionEvent.ACTION_MOVE: {
                if (vt != null) vt.addMovement(e);
                float dx = e.getX() - downX;
                if (!dragging && Math.abs(dx) > slop && Math.abs(dx) > Math.abs(e.getY() - downY)) {
                    dragging = true;
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                }
                if (dragging) {
                    offset = Math.max(-step * 0.3f, Math.min(max + step * 0.3f, downOffset - dx));
                    scroll.jump(offset);
                    invalidate();
                }
                return true;
            }
            case MotionEvent.ACTION_UP: {
                if (run != null) run.touch(SystemClock.uptimeMillis());
                if (!dragging) {
                    // A tap: the panel under it.
                    int i = (int) Math.floor((e.getX() - lead() + offset) / step);
                    float within = e.getX() - (lead() + i * step - offset);
                    if (i >= 0 && i < panels.size() && within <= slotW()) {
                        performClick();
                        press(i);
                    } else if (mode == POPUP && out) {
                        close();
                    }
                    release();
                    return true;
                }
                float v = 0f;
                if (vt != null) {
                    vt.addMovement(e);
                    vt.computeCurrentVelocity(1000);
                    v = vt.getXVelocity();
                }
                int at = Math.round(offset / step);
                if (Math.abs(v) > 600f * dp) at = Math.round(downOffset / step) + (v < 0 ? 1 : -1);
                at = Math.max(0, Math.min(panels.size() - 1, at));
                if (run != null) run.focus = at;
                // The snap glides from where the finger left it, slowing to a stop (the TV's feel).
                scroll.jump(offset);
                scroll.to(at * step, SystemClock.uptimeMillis());
                ringAt.jump(at);
                release();
                postInvalidateOnAnimation();
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                scroll.jump(offset);
                scroll.to(Math.max(0f, Math.min(max, Math.round(offset / step) * step)), SystemClock.uptimeMillis());
                release();
                postInvalidateOnAnimation();
                return true;
            default:
                return true;
        }
    }

    private void release() {
        dragging = false;
        if (vt != null) {
            vt.recycle();
            vt = null;
        }
    }

    @Override public boolean performClick() {
        return super.performClick();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        ComingUpPhotos.addListener(photos);
        ComingUpShelf.addListener(shelved);
    }

    @Override protected void onDetachedFromWindow() {
        h.removeCallbacks(check);
        ComingUpPhotos.removeListener(photos);
        ComingUpShelf.removeListener(shelved);
        super.onDetachedFromWindow();
    }
}
