package com.gathin.broadcast;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The starting elevens before kick-off as the TV launcher's notification over apps shows them (its LineupCard), drawn
 * here once for all three apps so they stay the same: a band down the left (the competition, the club's crest, its
 * shape, the line the page is), beside it the pages turning behind a slanted wipe: the fixture (both crests big, the
 * ground, "Starts in 15 mins" and the kick-off), each side's eleven a line at a time (the keeper, the defence, the
 * midfield and attack), head and shoulders with his number above and his first name and surname below, then both
 * elevens on one pitch in their shapes. Sized from the screen's width (k: 1920 wide at 0.88), the same on every TV.
 *
 * <p>Its colours are a Look: the launcher's own navy (LAUNCHER), or a scoreboard style's (Look.of: its pop-outs' ground,
 * words and block), the words kept readable on each. Homefield TV and the phone give it their board's chosen style.
 *
 * <p>Nothing is measured or made in a frame: each page is laid out once as it comes in, its pictures made then; the
 * pages and the card move as layers on the graphics chip. Photos may come later (LineupPhotos): photoIn() puts them in.
 */
public final class LineupsCard extends FrameLayout {
    /** Everything it shows; photos may still come (a Player's from). */
    public static final class Data {
        public Team home, away;
        /** "20:00" (null for none), the channel's name (null), the ground (null), the competition's name (null). */
        public String kickoff, channel, venue, competition;
        public long kickoffAt;
        /** The competition's mark (the band's), the channel's logo (null for none). */
        public Bitmap leagueLogo, channelLogo;
        /** "Press OK to watch" on the fixture and the pitch (the launcher, with a channel to open). */
        public boolean watch;
        /** A player with no photo: a silhouette in his kit with his number (Homefield TV, the phone); else his crest and initials. */
        public boolean silhouettes;
        /** His number on a box in the kit his side wears today (Homefield TV, the phone); else plain over the page. */
        public boolean kitNumbers;
        /**
         * The players' poster (LineupsIntro) came just before: its crests and kick-off were said there, so the fixture
         * page is left out (kept when there would be no other page).
         */
        public boolean afterCover;
    }

    public static final class Team {
        public String name = "", formation = "";
        public Bitmap crest;
        /** The kit it wears today (0 when not known). */
        public int kit;
        public final List<Player> players = new ArrayList<>();
    }

    public static final class Player {
        public String first = "", last = "", number = "", position = "";
        public Bitmap photo, flag;
        /** A photo of the face alone (the launcher's Wikipedia ones), framed round on the kit. */
        public boolean framed;
        /** A head-and-shoulders tile (LineupPhotos'): upright as it is, whole in the pitch's ring. */
        public boolean tile;
        /** Where a photo still to come lands (LineupPhotos sets its photo), or null. */
        public LineupsBar.Player from;

        /** His photo now: his own, else the one come since (from), null for none. */
        public Bitmap photoNow() {
            Bitmap b = photo;
            if (!usable(b) && from != null) b = from.photo;
            return usable(b) ? b : null;
        }
    }

    /** Its colours: the card behind, the band and the dark pages, the accent, the wipe, the players' pale page and its words. */
    public static final class Look {
        public int card, band, accent, wipe, paper, paperInk, ink, dim, soft;
        /** The card's corners in the design's pixels (the launcher's 14). */
        public float radius;

        /** The launcher's own: Sky's line-ups navy, the lighter blue, the pale streaked page. */
        public static final Look LAUNCHER = new Look();

        static {
            LAUNCHER.card = 0xFF0D1360;
            LAUNCHER.band = 0xFF1B2591;
            LAUNCHER.accent = 0xFF3D4BD6;
            LAUNCHER.wipe = 0xFF151A63;
            LAUNCHER.paper = 0xFFF4F5FD;
            LAUNCHER.paperInk = 0xFF151A63;
            LAUNCHER.ink = 0xFFFFFFFF;
            LAUNCHER.dim = 0xC7FFFFFF;
            LAUNCHER.soft = 0xB3FFFFFF;
            LAUNCHER.radius = 14f;
        }

        /**
         * Pure: a scoreboard style's line-ups from its pop-outs' look (its StripLook): its ground (a see-through one laid
         * over the night), its words and quieter words kept readable on it, its block as the accent (lighter or darker
         * when it would not show), the players' page a pale tint of its ground with dark words, its corners its own.
         */
        public static Look of(int ground, int ink, int dim, int block, boolean light, float round) {
            Look l = new Look();
            int band = BoardColours.over(ground, BoardColours.NIGHT);
            boolean pale = light || BoardColours.luminance(band) > 0.45;
            l.band = band;
            l.card = pale ? BoardColours.mix(band, 0xFF000000, 0.10f) : BoardColours.mix(band, 0xFF000000, 0.45f);
            l.ink = BoardColours.legible(ink, band, 4.5);
            l.dim = BoardColours.legible(dim, band, 3.0);
            l.soft = BoardColours.legible(BoardColours.mix(l.ink, band, 0.25f), band, 3.0);
            int acc = BoardColours.alpha(block) == 0xFF ? block : BoardColours.over(block, band);
            if (BoardColours.contrast(acc, band) < 1.35) acc = pale ? BoardColours.mix(band, 0xFF000000, 0.30f) : BoardColours.mix(band, 0xFFFFFFFF, 0.35f);
            l.accent = acc;
            l.wipe = BoardColours.mix(band, l.card, 0.5f);
            l.paper = pale ? (BoardColours.luminance(band) > 0.8 ? band : BoardColours.mix(band, 0xFFFFFFFF, 0.85f))
                    : BoardColours.mix(band, 0xFFFFFFFF, 0.93f);
            int dark = pale ? l.ink : BoardColours.mix(band, 0xFF000000, 0.25f);
            l.paperInk = BoardColours.legible(dark, l.paper, 7.0);
            l.radius = Math.min(36f, Math.max(0f, Math.min(0.5f, round)) * 100f);
            return l;
        }

        @Override public boolean equals(Object o) {
            if (!(o instanceof Look)) return false;
            Look x = (Look) o;
            return card == x.card && band == x.band && accent == x.accent && wipe == x.wipe && paper == x.paper
                    && paperInk == x.paperInk && ink == x.ink && dim == x.dim && soft == x.soft && radius == x.radius;
        }

        @Override public int hashCode() {
            return band * 31 + paper;
        }
    }

    /** The app's own lettering (Inter): its semibold, its display semibold, its regular; else the shared assets'. */
    public static final class Faces {
        public Typeface semibold, display, regular;

        public static Faces of(Context c, Typeface semibold, Typeface display, Typeface regular) {
            Faces f = new Faces();
            f.semibold = semibold != null ? semibold : asset(c, "Inter-600.ttf");
            f.display = display != null ? display : f.semibold;
            f.regular = regular != null ? regular : asset(c, "Inter-500.ttf");
            return f;
        }

        private static Typeface asset(Context c, String name) {
            try {
                return Typeface.createFromAsset(c.getAssets(), "broadcast/fonts/" + name);
            } catch (RuntimeException e) {
                return Typeface.create("sans-serif-medium", Typeface.NORMAL);
            }
        }
    }

    /** The card in the design's pixels on a 1920-wide screen, and its scale there. */
    public static final int W = 700, H = 232, BAND = 84;
    public static final float SCALE = 0.88f;
    /** How long each page stays: the fixture, a keeper's, a line's (shorter when a side has four), the pitch. */
    public static final long FIRST_MS = 11_000L, KEEPER_MS = 5_000L, PLAYERS_MS = 8_000L, PITCH_MS = 16_000L;
    /** The wipe across, the card in and out. */
    public static final long WIPE_MS = 900L, IN_MS = 340L, OUT_MS = 260L;

    private final Data d;
    private final Look look;
    private final Faces faces;
    private final float k;
    private final FrameLayout band, stage;
    private final List<Runnable> swaps = new ArrayList<>();
    private final List<Long> times = new ArrayList<>();
    private final Handler main = new Handler(Looper.getMainLooper());
    /** The current page's faces: {ImageView, Team, Player}, filled again as photos come. */
    private final List<Object[]> shownFaces = new ArrayList<>();
    private Pitch pitchNow;
    /** Laid out still (previews, the tests): every page as it stands once in, nothing moving. */
    private boolean still;
    private int at = -1;
    private boolean playing;

    /** The scale on a screen sw pixels wide. */
    public static float scaleFor(int sw) {
        return sw / 1920f * SCALE;
    }

    /** Pure: the card's size {w, h} at scale k. */
    public static int[] size(float k) {
        return new int[]{px(W, k), px(H, k)};
    }

    private static int px(float v, float k) {
        return Math.max(1, Math.round(v * k));
    }

    private int px(float v) {
        return px(v, k);
    }

    public LineupsCard(Context c, Data data, Look lk, Faces f, float scale) {
        super(c);
        d = data;
        look = lk == null ? Look.LAUNCHER : lk;
        faces = f == null ? Faces.of(c, null, null, null) : f;
        k = scale;
        int w = px(W), h = px(H);
        float r = px(look.radius);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), r); }
        });
        setClipToOutline(true);
        setBackgroundColor(look.card);
        // The band down the left, its contents changed with each page; the stage beside it, where pages slide.
        band = new FrameLayout(c);
        band.setBackgroundColor(look.band);
        addView(band, new LayoutParams(px(BAND), h));
        stage = new FrameLayout(c);
        stage.setClipChildren(true);
        LayoutParams sl = new LayoutParams(w - px(BAND), h);
        sl.leftMargin = px(BAND);
        addView(stage, sl);
        plan();
    }

    /**
     * The pages: the fixture (not after the players' poster: fixture), each eleven a line a page (the keeper and defence
     * first), then both on one pitch.
     */
    private void plan() {
        Context c = getContext();
        if (fixture(d)) {
            swaps.add(() -> { band.removeAllViews(); league(c, true); stage.addView(first(c), full()); });
            times.add(FIRST_MS);
        }
        for (Team t : new Team[]{d.home, d.away}) {
            if (t == null || t.players.isEmpty()) continue;
            List<String> captions = new ArrayList<>();
            List<List<Player>> lines = byLines(t, captions);
            for (int i = 0; i < lines.size(); i++) {
                List<Player> ps = lines.get(i);
                String caption = captions.get(i);
                swaps.add(() -> { teamBand(c, t, caption); stage.addView(players(c, t, ps), full()); });
                times.add(pageMs(caption, lines.size()));
            }
        }
        if (bothElevens(d)) {
            swaps.add(() -> { pitchBand(c); stage.addView(pitch(c), full()); });
            times.add(PITCH_MS);
        }
    }

    /** Pure: a line's page time: the keeper's short, the rest a little shorter with three lines after him than with two. */
    static long pageMs(String caption, int lines) {
        return "GOALKEEPER".equals(caption) ? KEEPER_MS : lines > 3 ? PLAYERS_MS - 1_500L : PLAYERS_MS;
    }

    /**
     * Pure: whether the card opens on the fixture page (both crests, the ground, "Starts in 15 mins"): not when the players'
     * poster has just said it (afterCover), unless there would be no other page; always otherwise (line-ups opened later,
     * from the LINE-UPS IN tab, with no poster first).
     */
    public static boolean fixture(Data d) {
        if (!d.afterCover) return true;
        for (Team t : new Team[]{d.home, d.away}) if (t != null && !t.players.isEmpty()) return false;
        return true;
    }

    private static boolean bothElevens(Data d) {
        return d.home != null && d.away != null && !d.home.players.isEmpty() && !d.away.players.isEmpty();
    }

    /** Pure: every page's time, in order (as the card plans them). */
    public static List<Long> times(Data d) {
        List<Long> out = new ArrayList<>();
        if (fixture(d)) out.add(FIRST_MS);
        for (Team t : new Team[]{d.home, d.away}) {
            if (t == null || t.players.isEmpty()) continue;
            List<String> captions = new ArrayList<>();
            List<List<Player>> lines = byLines(t, captions);
            for (String cap : captions) out.add(pageMs(cap, lines.size()));
        }
        if (bothElevens(d)) out.add(PITCH_MS);
        return out;
    }

    /** Pure: how long it is up: in, every page, then out. */
    public static long showFor(Data d) {
        long s = IN_MS + OUT_MS;
        for (long t : times(d)) s += t;
        return s;
    }

    public int pageCount() {
        return swaps.size();
    }

    /** The colours it is drawn in. */
    public Look look() {
        return look;
    }

    public long pageTime(int i) {
        return times.get(i);
    }

    /** The page on now (-1 before the first). */
    public int pageNow() {
        return at;
    }

    /** Page i in behind the wipe (the first at once). */
    public void page(int i) {
        if (i < 0 || i >= swaps.size()) return;
        at = i;
        turn(swaps.get(i));
    }

    /** Page i at once, still as it stands once in (previews, the tests). */
    public void pageStill(int i) {
        if (i < 0 || i >= swaps.size()) return;
        at = i;
        still = true;
        try {
            for (int j = stage.getChildCount() - 1; j >= 0; j--) stage.removeViewAt(j);
            swaps.get(i).run();
        } finally {
            still = false;
        }
    }

    /** Page i at once, moving in as it does after the wipe (the launcher's photographs). */
    public void pageNow(int i) {
        if (i < 0 || i >= swaps.size()) return;
        at = i;
        stage.removeAllViews();
        swaps.get(i).run();
    }

    /** What runs as each page comes in. */
    public interface OnPage {
        void page(int i);
    }

    /**
     * In from its side (fromRight), then page after page by their times; after the last, done (it does not close itself),
     * or round again from the fixture when loop.
     */
    public void play(boolean fromRight, boolean loop, OnPage onPage, Runnable done) {
        playing = true;
        setAlpha(0f);
        setTranslationX(fromRight ? px(40) : -px(40));
        animate().alpha(1f).translationX(0f).setDuration(IN_MS).setInterpolator(new DecelerateInterpolator(2f)).withLayer().start();
        int[] next = {0};
        Runnable step = new Runnable() {
            @Override public void run() {
                if (!playing) return;
                int i = next[0];
                page(i);
                if (onPage != null) onPage.page(i);
                if (i == swaps.size() - 1) {
                    if (loop) {
                        next[0] = 0;
                        main.postDelayed(this, times.get(i));
                    } else {
                        main.postDelayed(() -> { if (playing) { playing = false; if (done != null) done.run(); } }, times.get(i));
                    }
                    return;
                }
                next[0]++;
                main.postDelayed(this, times.get(i));
            }
        };
        step.run();
    }

    /** Stops turning (nothing more runs); the card stays as it is. */
    public void stop() {
        playing = false;
        main.removeCallbacksAndMessages(null);
    }

    /** Out: faded and slid back left (byBack: as the launcher's own), then after. */
    public void leave(Runnable after) {
        stop();
        animate().alpha(0f).translationX(-px(30)).setDuration(OUT_MS).withLayer().withEndAction(after).start();
    }

    /** A player's photo has come (LineupPhotos): put in where he is on now. Main thread. */
    public void photoIn() {
        for (Object[] f : shownFaces) face((ImageView) f[0], (Team) f[1], (Player) f[2]);
        if (pitchNow != null) pitchNow.photosIn();
    }

    private static LayoutParams full() {
        return new LayoutParams(-1, -1);
    }

    /** One of the moves in: from tx across, alpha0 faint, scale0 small, after delay over dur; nothing when still. */
    private void ease(View v, float tx, float scale0, long delay, long dur, float decel) {
        if (still) return;
        v.setAlpha(0f);
        v.setTranslationX(tx);
        if (scale0 != 1f) {
            v.setScaleX(scale0);
            v.setScaleY(scale0);
        }
        v.animate().alpha(1f).translationX(0f).scaleX(1f).scaleY(1f).setStartDelay(delay).setDuration(dur)
                .setInterpolator(new DecelerateInterpolator(decel)).withLayer().start();
    }

    /**
     * The next page: the first at once; the rest behind a wipe, a slanted panel in the look's colours sweeping across
     * the stage, the new page put in while it is covered and uncovered as it goes on.
     */
    private void turn(Runnable swap) {
        if (stage.getChildCount() == 0 || stage.getWidth() <= 0) {
            stage.removeAllViews();
            swap.run();
            return;
        }
        // The panel is drawn once (a layer on the graphics chip) and slid across: no page is redrawn while it moves.
        int w = stage.getWidth(), h = stage.getHeight();
        float slant = h * 0.42f;
        int pw = Math.round(w + 2 * slant);
        Wipe wipe = new Wipe(getContext(), look.wipe, look.accent, px(10));
        wipe.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        stage.addView(wipe, new LayoutParams(pw, h));
        wipe.setTranslationX(-pw);
        boolean[] swapped = {false};
        // Half way it covers the whole stage: the new page goes in under it then, and its back uncovers it.
        wipe.animate().translationX(w).setDuration(WIPE_MS).setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator())
                .setUpdateListener(a -> {
                    if (swapped[0] || a.getAnimatedFraction() < 0.5f) return;
                    swapped[0] = true;
                    for (int i = stage.getChildCount() - 1; i >= 0; i--) if (stage.getChildAt(i) != wipe) stage.removeViewAt(i);
                    swap.run();
                    wipe.bringToFront();
                })
                .withEndAction(() -> stage.removeView(wipe)).start();
    }

    /** The wipe: a slanted panel edged in the accent and white, its front then its back crossing the stage. */
    static final class Wipe extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int body, edgeColour;
        private final float edge;

        Wipe(Context c, int body, int edgeColour, float edge) {
            super(c);
            this.body = body;
            this.edgeColour = edgeColour;
            this.edge = edge;
        }

        @Override protected void onDraw(Canvas cv) {
            int w = getWidth(), h = getHeight();
            float slant = h * 0.42f, b = w - slant;
            panel(cv, 0, b, h, slant, body);
            panel(cv, b - edge, b, h, slant, edgeColour);
            panel(cv, b - edge * 0.35f, b, h, slant, 0xFFFFFFFF);
            panel(cv, 0, edge, h, slant, edgeColour);
            panel(cv, 0, edge * 0.35f, h, slant, 0xE6FFFFFF);
        }

        private void panel(Canvas cv, float from, float to, int h, float slant, int colour) {
            if (to <= from) return;
            Path path = new Path();
            path.moveTo(from, h);
            path.lineTo(to, h);
            path.lineTo(to + slant, 0);
            path.lineTo(from + slant, 0);
            path.close();
            p.setColor(colour);
            cv.drawPath(path, p);
        }
    }

    // ---- the band ------------------------------------------------------------------------------------------------------

    /** The competition's mark: big in the middle on the fixture page, small at the top over the crests on the rest. */
    private void league(Context c, boolean big) {
        if (d.leagueLogo == null) return;
        ImageView league = new ImageView(c);
        league.setImageBitmap(sharp(d.leagueLogo));
        league.setScaleType(ImageView.ScaleType.FIT_CENTER);
        if (big) {
            band.addView(league, new LayoutParams(px(58), px(58), Gravity.CENTER));
            return;
        }
        LayoutParams ll = new LayoutParams(px(28), px(28), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        ll.topMargin = px(12);
        band.addView(league, ll);
    }

    private static ImageView crest(Context c, Bitmap b) {
        ImageView v = new ImageView(c);
        v.setImageBitmap(sharp(b));
        v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        v.setOutlineProvider(null);
        return v;
    }

    /** A side's page: the competition, its crest big, its shape under it, the little pitch with the page's line lit. */
    private void teamBand(Context c, Team t, String caption) {
        band.removeAllViews();
        league(c, false);
        LinearLayout club = new LinearLayout(c);
        club.setOrientation(LinearLayout.VERTICAL);
        club.setGravity(Gravity.CENTER_HORIZONTAL);
        club.addView(crest(c, t.crest), new LinearLayout.LayoutParams(px(58), px(58)));
        if (t.formation != null && !t.formation.isEmpty()) {
            TextView f = text(c, t.formation, 14, look.ink, Typeface.create("sans-serif-condensed", Typeface.BOLD));
            f.setLetterSpacing(0.1f);
            f.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams fl = new LinearLayout.LayoutParams(-2, -2);
            fl.topMargin = px(10);
            club.addView(f, fl);
        }
        if (caption != null && !caption.isEmpty()) {
            int iw = px(26), ih = px(36);
            ImageView line = new ImageView(c);
            line.setImageBitmap(lineIcon(caption, iw, ih, look.ink));
            LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(iw, ih);
            ll.topMargin = px(8);
            club.addView(line, ll);
            boolean longOne = caption.length() > 8 && !caption.contains("\n");
            TextView name = text(c, caption, longOne ? 8.5f : 9.5f, BoardColours.withAlpha(look.ink, 0xD9),
                    Typeface.create("sans-serif-condensed", Typeface.BOLD));
            name.setLetterSpacing(longOne ? 0.02f : 0.1f);
            name.setSingleLine(false);
            name.setMaxLines(2);
            name.setEllipsize(null);
            name.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(px(BAND) - px(6), -2);
            nl.topMargin = px(5);
            club.addView(name, nl);
        }
        LayoutParams cl = new LayoutParams(-1, -2, Gravity.CENTER);
        cl.topMargin = px(20);
        band.addView(club, cl);
    }

    /** For the pitch: both crests, each with its eleven's shape under it. */
    private void pitchBand(Context c) {
        band.removeAllViews();
        league(c, false);
        int y = 50;
        for (Team t : new Team[]{d.home, d.away}) {
            LayoutParams cl = new LayoutParams(px(54), px(54), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            cl.topMargin = px(y);
            band.addView(crest(c, t.crest), cl);
            TextView f = text(c, t.formation, 12.5f, look.ink, Typeface.create("sans-serif-condensed", Typeface.BOLD));
            f.setLetterSpacing(0.1f);
            f.setGravity(Gravity.CENTER);
            LayoutParams fl = new LayoutParams(-1, -2, Gravity.TOP);
            fl.topMargin = px(y + 57);
            band.addView(f, fl);
            y += 88;
        }
    }

    // ---- a page of players ---------------------------------------------------------------------------------------------

    private View players(Context c, Team t, List<Player> ps) {
        shownFaces.clear();
        pitchNow = null;
        FrameLayout page = new FrameLayout(c);
        page.setBackgroundColor(look.paper);
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(px(6), 0, px(6), 0);
        for (int i = 0; i < ps.size(); i++) {
            View col = player(c, t, ps.get(i));
            row.addView(col, new LinearLayout.LayoutParams(0, -1, 1f));
            // In from the right one after another, as the wipe uncovers them; each drawn once into a layer that moves.
            ease(col, px(46), 1f, 120L + 70L * i, 420, 2.2f);
        }
        page.addView(row, new LayoutParams(-1, -1));
        return page;
    }

    /** One player: his number and flag on a line above him, head and shoulders, first name and surname below. */
    private View player(Context c, Team t, Player p) {
        FrameLayout col = new FrameLayout(c);
        col.setClipChildren(true);
        FrameLayout frame = new FrameLayout(c);
        frame.setClipChildren(true);
        ImageView photo = new ImageView(c);
        frame.addView(photo, new LayoutParams(px(150), px(150), Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        face(photo, t, p);
        shownFaces.add(new Object[]{photo, t, p});
        LayoutParams fl = new LayoutParams(-1, -1);
        fl.topMargin = px(36);
        fl.bottomMargin = px(46);
        col.addView(frame, fl);

        LinearLayout top = new LinearLayout(c);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView number = text(c, p.number, 24, look.paperInk, Typeface.create("sans-serif-black", Typeface.NORMAL));
        if (d.kitNumbers && t.kit != 0 && p.number != null && !p.number.isEmpty()) {
            // on a box in the kit his side wears today (its away kit when it is in it), in the ink that reads on it
            int kit = 0xFF000000 | t.kit;
            android.graphics.drawable.GradientDrawable box = new android.graphics.drawable.GradientDrawable();
            box.setColor(kit);
            box.setCornerRadius(px(5));
            if (BoardColours.contrast(kit, 0xFF000000 | look.paper) < 1.6) box.setStroke(Math.max(1, px(1.5f)), BoardColours.withAlpha(look.paperInk, 0x59));
            number.setBackground(box);
            number.setTextColor(TextInk.pick(kit).ink);
            number.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(19));
            number.setGravity(Gravity.CENTER);
            number.setMinWidth(px(30));
            number.setPadding(px(5), 0, px(5), 0);
            number.setIncludeFontPadding(false);
            top.addView(number, new LinearLayout.LayoutParams(-2, px(25)));
        } else {
            top.addView(number);
        }
        if (p.flag != null) {
            ImageView flag = new ImageView(c);
            flag.setImageBitmap(sharp(p.flag));
            flag.setScaleType(ImageView.ScaleType.CENTER_CROP);
            LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(px(23), px(15));
            gl.leftMargin = px(7);
            top.addView(flag, gl);
        }
        LayoutParams tl = new LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        tl.leftMargin = px(8);
        tl.topMargin = px(8);
        col.addView(top, tl);

        LinearLayout nm = new LinearLayout(c);
        nm.setOrientation(LinearLayout.VERTICAL);
        nm.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView first = text(c, p.first.isEmpty() ? " " : p.first, 11, look.paperInk, Typeface.create("sans-serif-medium", Typeface.NORMAL));
        first.setGravity(Gravity.CENTER);
        nm.addView(first, new LinearLayout.LayoutParams(-1, -2));
        TextView last = text(c, p.last, 17, look.paperInk, Typeface.create("sans-serif-black", Typeface.NORMAL));
        last.setGravity(Gravity.CENTER);
        // A long surname fits by getting smaller, never cut short.
        last.setSingleLine(false);
        last.setMaxLines(1);
        last.setEllipsize(null);
        last.setAutoSizeTextTypeUniformWithConfiguration(px(9), px(17), 1, TypedValue.COMPLEX_UNIT_PX);
        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(-1, px(22));
        ll.topMargin = px(1);
        nm.addView(last, ll);
        LayoutParams nl = new LayoutParams(-1, -2, Gravity.BOTTOM);
        nl.bottomMargin = px(8);
        nl.leftMargin = nl.rightMargin = px(2);
        col.addView(nm, nl);
        return col;
    }

    /**
     * A player's picture in its place: a cut-out square 150 wide; an upright photo (the Premier League's, a
     * head-and-shoulders tile) 128 wide at its own height, so the faces come out the same size; none: his silhouette in
     * the kit (or his crest and initials).
     */
    private void face(ImageView photo, Team t, Player p) {
        Bitmap got = p.photoNow();
        Bitmap shown = got == null ? (d.silhouettes ? silhouette(t.kit, p.number) : mark(t.crest, initials(p.first, p.last), look.paperInk))
                : p.framed ? framed(got, t.kit) : got;
        photo.setImageBitmap(sharp(shown));
        boolean upright = shown != null && shown.getHeight() > shown.getWidth() * 1.05f;
        int pw = upright ? px(128) : px(150), ph = upright ? Math.round(pw * shown.getHeight() / (float) shown.getWidth()) : px(150);
        photo.setScaleType(upright ? ImageView.ScaleType.FIT_XY : ImageView.ScaleType.FIT_START);
        android.view.ViewGroup.LayoutParams lp = photo.getLayoutParams();
        if (lp != null && (lp.width != pw || lp.height != ph)) {
            lp.width = pw;
            lp.height = ph;
            photo.setLayoutParams(lp);
        }
    }

    // ---- both elevens on one pitch -------------------------------------------------------------------------------------

    private View pitch(Context c) {
        shownFaces.clear();
        FrameLayout page = new FrameLayout(c);
        page.setBackgroundColor(look.band);
        Pitch field = new Pitch(c, this);
        pitchNow = field;
        LayoutParams fl = new LayoutParams(-1, -1);
        fl.setMargins(px(8), px(8), px(8), px(30));
        page.addView(field, fl);
        // Under the pitch, in one line: the kick-off ("Kick-off 20:00 · Starts in 14 mins") and the channel and OK.
        LinearLayout foot = new LinearLayout(c);
        foot.setOrientation(LinearLayout.HORIZONTAL);
        foot.setGravity(Gravity.CENTER_VERTICAL);
        String when = footLine(d.kickoff, startsIn(d.kickoffAt));
        if (!when.isEmpty()) foot.addView(text(c, when, 12.5f, look.ink, faces.semibold), new LinearLayout.LayoutParams(-2, -2));
        View logo = channel(c, 15);
        if (logo != null) {
            LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(-2, px(15));
            ll.leftMargin = px(when.isEmpty() ? 0 : 16);
            foot.addView(logo, ll);
        }
        if (d.watch) {
            LinearLayout.LayoutParams ol = new LinearLayout.LayoutParams(-2, px(20));
            ol.leftMargin = px(10);
            foot.addView(okPill(c, 10.5f, 15), ol);
        }
        if (foot.getChildCount() > 0) {
            LayoutParams fl2 = new LayoutParams(-2, px(22), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            fl2.bottomMargin = px(4);
            page.addView(foot, fl2);
            if (!still) {
                foot.setAlpha(0f);
                foot.animate().alpha(1f).setStartDelay(900).setDuration(900).withLayer().start();
            }
        }
        if (!still) field.reveal();
        return page;
    }

    /** Pure: the pitch's foot: "Kick-off 20:00  ·  Starts in 14 mins", or either alone, or "" for neither. */
    static String footLine(String kickoff, String starts) {
        StringBuilder when = new StringBuilder();
        if (kickoff != null && !kickoff.isEmpty()) when.append("Kick-off ").append(kickoff);
        if (starts != null && !starts.startsWith("Kick-off")) when.append(when.length() > 0 ? "  ·  " : "").append(starts);
        else if (starts != null && when.length() == 0) when.append(starts);
        return when.toString();
    }

    /** Pure: each player's place: x along the pitch (0 his own goal, 1 the other), y across it (0 top), for one team. */
    static float[][] places(Team t, boolean names) {
        int n = t.players.size();
        float[][] at = new float[n][2];
        if (n == 0) return at;
        List<Integer> lines = new ArrayList<>();
        lines.add(1);
        int total = 1;
        for (String part : (t.formation == null ? "" : t.formation).split("-")) {
            try { int v = Integer.parseInt(part.trim()); lines.add(v); total += v; } catch (NumberFormatException ignored) { }
        }
        if (total != n) {
            lines.clear();
            lines.add(1);
            int[] count = new int[4];
            for (int i = 1; i < n; i++) {
                int dp = depth(t.players.get(i).position);
                count[dp <= 1 ? 1 : dp <= 4 ? 2 : 3]++;
            }
            for (int g = 1; g < 4; g++) if (count[g] > 0) lines.add(count[g]);
        }
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < n; i++) order.add(i);
        int keeper = 0;
        for (int i = 0; i < n; i++) if (depth(t.players.get(i).position) == 0) { keeper = i; break; }
        order.remove(Integer.valueOf(keeper));
        List<Integer> outfield = new ArrayList<>(order);
        outfield.sort((a, b) -> Integer.compare(depth(t.players.get(a).position), depth(t.players.get(b).position)));
        at[keeper] = new float[]{0.06f, 0.5f};
        int next = 0;
        float[] xs = xFor(lines.size() - 1);
        for (int li = 1; li < lines.size(); li++) {
            int kk = lines.get(li);
            List<Integer> line = new ArrayList<>();
            for (int j = 0; j < kk && next < outfield.size(); j++) line.add(outfield.get(next++));
            line.sort((a, b) -> Integer.compare(side(t.players.get(a).position), side(t.players.get(b).position)));
            float span = names ? (kk == 4 ? 0.92f : 0.88f) : 0.80f;
            float top0 = (1 - span) / 2;
            if (names) { span -= 0.08f; top0 += 0.08f; }
            for (int j = 0; j < line.size(); j++) {
                float x = xs[Math.min(xs.length - 1, li - 1)];
                // A line of four: the two wide players a step forward, so no name hides another.
                if (names && line.size() == 4) x += (j == 0 || j == 3) ? 0.06f : -0.02f;
                at[line.get(j)] = new float[]{x, top0 + (j + 0.5f) / line.size() * span};
            }
        }
        while (next < outfield.size()) at[outfield.get(next++)] = new float[]{0.5f, 0.5f};
        return at;
    }

    /** The lines' places along the pitch, for three, four or five lines. */
    static float[] xFor(int lines) {
        if (lines <= 3) return new float[]{0.30f, 0.60f, 0.90f};
        if (lines == 4) return new float[]{0.27f, 0.47f, 0.70f, 0.92f};
        return new float[]{0.26f, 0.42f, 0.58f, 0.75f, 0.92f};
    }

    /** Pure: how far forward a position plays (ESPN's G, CD-L, LB, DM, CM-R, AM-L, F; the chips' GK, CB, ST and the rest). */
    static int depth(String pos) {
        String p = pos == null ? "" : pos.toUpperCase(Locale.ROOT);
        if (p.equals("G") || p.equals("GK")) return 0;
        if (p.startsWith("CD") || p.equals("CB") || p.equals("LB") || p.equals("RB") || p.equals("D") || p.equals("DEF")
                || p.startsWith("SW") || p.endsWith("WB")) return 1;
        if (p.startsWith("DM") || p.equals("CDM")) return 2;
        if (p.startsWith("CM") || p.equals("LM") || p.equals("RM") || p.equals("M") || p.equals("MID")) return 3;
        if (p.startsWith("AM")) return 4;
        if (p.equals("LW") || p.equals("RW")) return 5;
        return 6;
    }

    /** Pure: where across a position plays: 0 wide left (LB, LM, LW), 1 left of centre (CD-L, AM-L), 2 centre, 3, 4. */
    static int side(String pos) {
        String p = pos == null ? "" : pos.toUpperCase(Locale.ROOT);
        if (p.startsWith("L") && p.length() <= 3) return 0;
        if (p.endsWith("-L")) return 1;
        if (p.endsWith("-R")) return 3;
        if (p.startsWith("R") && p.length() <= 3) return 4;
        return 2;
    }

    /**
     * The pitch, drawn: stripes, lines, every player as a face in a ring with his number and name. Players whose names
     * would touch are eased apart up or down the pitch, so every name reads. Its places, sizes and faces are worked out
     * once for its size (again only as a photo comes); a frame only draws them.
     */
    static final class Pitch extends View {
        private final LineupsCard card;
        private final Data d;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final List<Team> teams = new ArrayList<>();
        private final List<Player> who = new ArrayList<>();
        private float[] xs = new float[0], ys = new float[0], tws = new float[0], sizes = new float[0];
        private BitmapShader[] shaders = new BitmapShader[0];
        private Bitmap[] shaderOf = new Bitmap[0];
        private final Typeface black = Typeface.create("sans-serif-black", Typeface.NORMAL), bold = Typeface.create("sans-serif", Typeface.BOLD);
        /** The players coming on, left to right (0 none yet, 1 all). */
        private float shown = 1f;

        Pitch(Context c, LineupsCard card) {
            super(c);
            this.card = card;
            this.d = card.d;
        }

        void reveal() {
            shown = 0f;
            android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(0f, 1f);
            a.setDuration(1300);
            a.setStartDelay(150);
            a.setInterpolator(new DecelerateInterpolator(1.4f));
            a.addUpdateListener(v -> { shown = (float) v.getAnimatedValue(); invalidate(); });
            a.start();
        }

        void photosIn() {
            invalidate();
        }

        private float px(float v) {
            return card.px(v);
        }

        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            float[][] home = places(d.home, true), away = places(d.away, true);
            teams.clear();
            who.clear();
            int n = d.home.players.size() + d.away.players.size();
            xs = new float[n]; ys = new float[n]; tws = new float[n]; sizes = new float[n];
            shaders = new BitmapShader[n];
            shaderOf = new Bitmap[n];
            int i = 0;
            for (int j = 0; j < d.home.players.size(); j++, i++) {
                teams.add(d.home); who.add(d.home.players.get(j));
                xs[i] = w * (0.04f + (0.02f + home[j][0] * 0.46f) * 0.92f);
                ys[i] = h * home[j][1];
            }
            for (int j = 0; j < d.away.players.size(); j++, i++) {
                // Attacking the other way: its left side at the bottom.
                teams.add(d.away); who.add(d.away.players.get(j));
                xs[i] = w * (0.04f + (0.52f + (1 - away[j][0]) * 0.46f) * 0.92f);
                ys[i] = h * (1 - away[j][1]);
            }
            p.setTypeface(bold);
            for (i = 0; i < n; i++) {
                String name = who.get(i).last;
                p.setTextSize(px(name.length() > 8 ? 8.5f : 9.5f));
                float tw = p.measureText(name), maxW = px(62);
                sizes[i] = tw > maxW ? p.getTextSize() * maxW / tw : p.getTextSize();
                tws[i] = Math.min(tw, maxW);
            }
            settle(h);
        }

        /** The space a player takes: his ring and number above, his name below. */
        private RectF box(int i) {
            float half = Math.max(px(19), tws[i] / 2 + px(5));
            return new RectF(xs[i] - half, ys[i] - px(17), xs[i] + half, ys[i] + px(29));
        }

        /** Players eased apart up or down until none touches another. */
        private void settle(int h) {
            float top = px(18), bottom = h - px(30);
            for (int round = 0; round < 60; round++) {
                boolean moved = false;
                for (int i = 0; i < xs.length; i++) {
                    for (int j = i + 1; j < xs.length; j++) {
                        RectF a = box(i), b = box(j);
                        if (!RectF.intersects(a, b)) continue;
                        float overlap = Math.min(a.bottom - b.top, b.bottom - a.top) / 2f + 1;
                        if (ys[i] <= ys[j]) { ys[i] -= overlap; ys[j] += overlap; }
                        else { ys[i] += overlap; ys[j] -= overlap; }
                        moved = true;
                    }
                }
                for (int i = 0; i < ys.length; i++) ys[i] = Math.max(top, Math.min(bottom, ys[i]));
                if (!moved) break;
            }
        }

        @Override protected void onDraw(Canvas cv) {
            int w = getWidth(), h = getHeight();
            Path round = new Path();
            round.addRoundRect(new RectF(0, 0, w, h), px(8), px(8), Path.Direction.CW);
            cv.save();
            cv.clipPath(round);
            int stripes = 12;
            p.setStyle(Paint.Style.FILL);
            for (int i = 0; i < stripes; i++) {
                p.setColor(i % 2 == 0 ? 0xFF2F8D3C : 0xFF36994A);
                cv.drawRect(w * i / (float) stripes, 0, w * (i + 1) / (float) stripes, h, p);
            }
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1f, px(1.6f)));
            p.setColor(0x99FFFFFF);
            float in = px(6);
            cv.drawRect(in, in, w - in, h - in, p);
            cv.drawLine(w / 2f, in, w / 2f, h - in, p);
            cv.drawCircle(w / 2f, h / 2f, px(26), p);
            cv.drawRect(in, h / 2f - px(48), in + px(46), h / 2f + px(48), p);
            cv.drawRect(w - in - px(46), h / 2f - px(48), w - in, h / 2f + px(48), p);
            p.setStyle(Paint.Style.FILL);
            for (int i = 0; i < xs.length; i++) {
                // Each player pops up in his place as the reveal crosses the pitch.
                float t = Math.max(0f, Math.min(1f, (shown * 1.35f - xs[i] / w) / 0.3f));
                if (t <= 0f) continue;
                float kk = 0.55f + 0.45f * (1f - (1f - t) * (1f - t));
                cv.save();
                cv.scale(kk, kk, xs[i], ys[i]);
                draw(cv, i, teams.get(i), who.get(i), xs[i], ys[i], tws[i], sizes[i]);
                cv.restore();
            }
            cv.restore();
        }

        /** The ring's picture for player i: his photo, else his initials on his kit; made once (again when a photo comes). */
        private BitmapShader shader(int i, Team t, Player pl, float cx, float cy, float r) {
            Bitmap photo = pl.photoNow();
            Bitmap key = photo != null ? photo : null;
            if (shaders[i] != null && shaderOf[i] == key) return shaders[i];
            Bitmap face = photo != null ? photo
                    : mark(null, initials(pl.first, pl.last), lum(t.kit != 0 ? t.kit : card.look.paperInk) > 0.62 ? card.look.paperInk : 0xFFFFFFFF);
            boolean cut = photo != null && !pl.framed && !pl.tile;
            float zoom = cut ? 1.9f : 1f;
            Matrix m = new Matrix();
            float s = 2 * r * zoom / face.getWidth();
            m.setScale(s, s);
            m.postTranslate(cx - face.getWidth() * s / 2f, cut ? cy - r - 2 * r * 0.04f : cy - r);
            BitmapShader shader = new BitmapShader(face, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            shader.setLocalMatrix(m);
            shaders[i] = shader;
            shaderOf[i] = key;
            return shader;
        }

        private void draw(Canvas cv, int i, Team t, Player pl, float cx, float cy, float tw, float size) {
            float r = px(13);
            int kit = t.kit != 0 ? t.kit : card.look.paperInk;
            BitmapShader shader = shader(i, t, pl, cx, cy, r);
            p.setColor(kit);
            cv.drawCircle(cx, cy, r, p);
            p.setShader(shader);
            cv.drawCircle(cx, cy, r, p);
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1f, px(1.6f)));
            p.setColor(0xFFFFFFFF);
            cv.drawCircle(cx, cy, r, p);
            p.setStyle(Paint.Style.FILL);
            float nx = cx + px(12), ny = cy - px(9), nr = px(7);
            p.setColor(kit);
            cv.drawCircle(nx, ny, nr, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1f, px(1.2f)));
            p.setColor(0xFFFFFFFF);
            cv.drawCircle(nx, ny, nr, p);
            p.setStyle(Paint.Style.FILL);
            p.setTypeface(black);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(px(8.5f));
            p.setColor(TextInk.pick(kit).ink);
            Paint.FontMetrics fm = p.getFontMetrics();
            cv.drawText(pl.number, nx, ny - (fm.ascent + fm.descent) / 2f, p);
            p.setTypeface(bold);
            p.setTextSize(size);
            fm = p.getFontMetrics();
            float ly = cy + r + px(2), lh = px(13);
            p.setColor(0xA0000000);
            cv.drawRoundRect(new RectF(cx - tw / 2 - px(4), ly, cx + tw / 2 + px(4), ly + lh), px(6), px(6), p);
            p.setColor(0xFFFFFFFF);
            cv.drawText(pl.last, cx, ly + lh / 2f - (fm.ascent + fm.descent) / 2f, p);
        }
    }

    // ---- the first page --------------------------------------------------------------------------------------------------

    /** Pure: "Starts in 15 mins", "Starts in 1 hr 5 mins", or "Kick-off now", from the kick-off and now; null without one. */
    public static String startsIn(long kickoff) {
        return startsIn(kickoff, System.currentTimeMillis());
    }

    public static String startsIn(long kickoff, long now) {
        if (kickoff <= 0) return null;
        long min = Math.round((kickoff - now) / 60_000.0);
        if (min <= 0) return "Kick-off now";
        if (min < 60) return "Starts in " + min + (min == 1 ? " min" : " mins");
        long h = min / 60, m = min % 60;
        return "Starts in " + h + (h == 1 ? " hr" : " hrs") + (m > 0 ? " " + m + (m == 1 ? " min" : " mins") : "");
    }

    /**
     * The first page: the two crests big on either side, and between them the competition and the ground, "Starts in …"
     * and the kick-off, and the channel showing it with "Press OK to watch" (where there is one).
     */
    private View first(Context c) {
        shownFaces.clear();
        pitchNow = null;
        FrameLayout page = new FrameLayout(c);
        page.setBackgroundColor(look.band);
        int sideW = px(150);
        View home = club(c, d.home, px(116));
        LayoutParams hl = new LayoutParams(sideW, -2, Gravity.START | Gravity.CENTER_VERTICAL);
        hl.leftMargin = px(8);
        page.addView(home, hl);
        View away = club(c, d.away, px(116));
        LayoutParams al = new LayoutParams(sideW, -2, Gravity.END | Gravity.CENTER_VERTICAL);
        al.rightMargin = px(8);
        page.addView(away, al);

        LinearLayout mid = new LinearLayout(c);
        mid.setOrientation(LinearLayout.VERTICAL);
        mid.setGravity(Gravity.CENTER_HORIZONTAL);
        StringBuilder where = new StringBuilder();
        if (d.competition != null && !d.competition.isEmpty()) where.append(d.competition);
        if (d.venue != null && !d.venue.isEmpty()) where.append(where.length() > 0 ? "  ·  " : "").append(d.venue);
        TextView top = text(c, where.toString(), 13.5f, look.dim, faces.semibold);
        top.setGravity(Gravity.CENTER);
        mid.addView(top, new LinearLayout.LayoutParams(-1, -2));
        String starts = startsIn(d.kickoffAt);
        TextView when = text(c, starts != null ? starts : "v", starts != null ? 25 : 34, look.ink, faces.display);
        when.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(-1, -2);
        wl.topMargin = px(10);
        mid.addView(when, wl);
        // "Starts in 15 mins" fades in slowly once the crests are in, then the kick-off time under it.
        if (!still) {
            when.setAlpha(0f);
            when.animate().alpha(1f).setStartDelay(950).setDuration(1_400).setInterpolator(new DecelerateInterpolator(1.2f)).withLayer().start();
        }
        if (d.kickoff != null && !d.kickoff.isEmpty()) {
            TextView ko = text(c, "Kick-off " + d.kickoff, 13.5f, look.soft, faces.regular);
            ko.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams kol = new LinearLayout.LayoutParams(-1, -2);
            kol.topMargin = px(4);
            mid.addView(ko, kol);
            if (!still) {
                ko.setAlpha(0f);
                ko.animate().alpha(1f).setStartDelay(1_650).setDuration(1_200).setInterpolator(new DecelerateInterpolator(1.2f)).withLayer().start();
            }
        }
        View ch = channel(c, 26);
        if (ch != null || d.watch) {
            LinearLayout foot = new LinearLayout(c);
            foot.setOrientation(LinearLayout.VERTICAL);
            foot.setGravity(Gravity.CENTER_HORIZONTAL);
            if (ch != null) foot.addView(ch, new LinearLayout.LayoutParams(-2, px(26)));
            if (d.watch) {
                LinearLayout.LayoutParams ol = new LinearLayout.LayoutParams(-2, px(30));
                ol.topMargin = px(ch != null ? 9 : 0);
                foot.addView(okPill(c, 13, 22), ol);
            }
            LinearLayout.LayoutParams fl = new LinearLayout.LayoutParams(-1, -2);
            fl.topMargin = px(14);
            mid.addView(foot, fl);
        }
        LayoutParams ml = new LayoutParams(px(W - BAND) - 2 * sideW - px(16), -2, Gravity.CENTER);
        page.addView(mid, ml);

        // The crests come in from either side, then the block between them, each drawn once into a layer that moves.
        ease(home, -px(60), 1f, 250, 520, 2.2f);
        ease(away, px(60), 1f, 250, 520, 2.2f);
        ease(mid, 0f, 0.9f, 520, 420, 2f);
        return page;
    }

    /** A club: its crest big, its name under it (on two lines when long). */
    private View club(Context c, Team t, int crestPx) {
        LinearLayout v = new LinearLayout(c);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setGravity(Gravity.CENTER_HORIZONTAL);
        v.addView(crest(c, t == null ? null : t.crest), new LinearLayout.LayoutParams(crestPx, crestPx));
        TextView n = text(c, t == null ? "" : t.name, 14.5f, look.ink, faces.semibold);
        n.setGravity(Gravity.CENTER);
        n.setSingleLine(false);
        n.setMaxLines(2);
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(-1, -2);
        nl.topMargin = px(6);
        v.addView(n, nl);
        return v;
    }

    /** "Press [OK] to watch", on a white pill. */
    private View okPill(Context c, float textPx, int keyPx) {
        LinearLayout pill = new LinearLayout(c);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xF2FFFFFF);
        bg.setCornerRadius(px(keyPx));
        pill.setBackground(bg);
        pill.setPadding(px(keyPx * 0.55f), 0, px(keyPx * 0.55f), 0);
        pill.addView(text(c, "Press", textPx, 0xFF111214, faces.semibold));
        // the remote's OK key, drawn (OkKey)
        View key = new View(c);
        key.setBackground(new OkKey(0xFF111214, 0xFFFFFFFF));
        LinearLayout.LayoutParams kl = new LinearLayout.LayoutParams(px(keyPx * 1.15f), px(keyPx * 1.15f));
        kl.leftMargin = kl.rightMargin = px(keyPx * 0.22f);
        pill.addView(key, kl);
        pill.addView(text(c, "to watch", textPx, 0xFF111214, faces.semibold));
        return pill;
    }

    /** The channel's logo as it is; its name when there is no logo; null without either. */
    private View channel(Context c, int height) {
        if (d.channelLogo != null) {
            ImageView logo = new ImageView(c);
            logo.setImageBitmap(sharp(d.channelLogo));
            logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
            logo.setAdjustViewBounds(true);
            logo.setMaxWidth(px(height * 11f));
            return logo;
        }
        if (d.channel == null || d.channel.isEmpty()) return null;
        TextView name = text(c, d.channel, height * 0.62f, look.ink, Typeface.create("sans-serif-black", Typeface.NORMAL));
        name.setShadowLayer(px(3), 0, px(1), 0x99000000);
        name.setGravity(Gravity.CENTER_VERTICAL);
        return name;
    }

    private TextView text(Context c, String s, float sizePx, int colour, Typeface face) {
        TextView v = new TextView(c);
        v.setText(s);
        v.setTextSize(TypedValue.COMPLEX_UNIT_PX, sizePx * k);
        v.setTextColor(colour);
        v.setTypeface(face);
        v.setSingleLine(true);
        v.setEllipsize(TextUtils.TruncateAt.END);
        v.setIncludeFontPadding(false);
        return v;
    }

    // ---- the eleven by its lines (pure) ----------------------------------------------------------------------------------

    /**
     * The eleven by its lines, from each player's position: the keeper on his own; the defence; the midfield; the
     * attack, or the midfield and attack together when the attack is one or two. Without positions, the formation's
     * numbers in order; without those, two halves.
     */
    public static List<List<Player>> byLines(Team t, List<String> captions) {
        List<Player> back = new ArrayList<>(), mid = new ArrayList<>(), front = new ArrayList<>();
        boolean known = true;
        for (Player p : t.players) {
            String pos = p.position == null ? "" : p.position.toUpperCase(Locale.ROOT);
            if (pos.isEmpty()) { known = false; break; }
            if (pos.equals("G") || pos.equals("GK")) back.add(0, p);
            else if (pos.startsWith("CD") || pos.startsWith("CB") || pos.equals("LB") || pos.equals("RB") || pos.endsWith("WB")
                    || pos.equals("D") || pos.equals("DEF") || pos.equals("SW") || pos.startsWith("D-")) back.add(p);
            else if (pos.equals("F") || pos.startsWith("CF") || pos.equals("LF") || pos.equals("RF") || pos.equals("ST")
                    || pos.equals("SS") || pos.equals("LW") || pos.equals("RW") || pos.startsWith("F-")) front.add(p);
            else mid.add(p);
        }
        if (!known || back.size() < 2 || mid.isEmpty() && front.isEmpty()) {
            back.clear(); mid.clear(); front.clear();
            int[] n = formationLines(t.formation);
            if (n != null && 1 + sum(n) == t.players.size()) {
                back.addAll(t.players.subList(0, 1 + n[0]));
                mid.addAll(t.players.subList(1 + n[0], t.players.size() - n[n.length - 1]));
                front.addAll(t.players.subList(t.players.size() - n[n.length - 1], t.players.size()));
            } else {
                int split = (t.players.size() + 1) / 2;
                List<List<Player>> halves = new ArrayList<>();
                halves.add(new ArrayList<>(t.players.subList(0, split)));
                if (split < t.players.size()) halves.add(new ArrayList<>(t.players.subList(split, t.players.size())));
                for (int i = 0; i < halves.size(); i++) captions.add("");
                return halves;
            }
        }
        List<List<Player>> out = new ArrayList<>();
        Player keeper = back.get(0);
        String kp = keeper.position == null ? "" : keeper.position.toUpperCase(Locale.ROOT);
        if (kp.equals("G") || kp.equals("GK") || !known) {
            List<Player> alone = new ArrayList<>();
            alone.add(keeper);
            out.add(alone);
            captions.add("GOALKEEPER");
            back = new ArrayList<>(back.subList(1, back.size()));
        }
        out.add(back);
        captions.add("DEFENCE");
        if (front.size() <= 2 && mid.size() + front.size() <= 7 || mid.isEmpty() || front.isEmpty()) {
            List<Player> rest = new ArrayList<>(mid);
            rest.addAll(front);
            if (!rest.isEmpty()) {
                out.add(rest);
                captions.add(mid.isEmpty() ? "ATTACK" : front.isEmpty() ? "MIDFIELD" : "MIDFIELD\n& ATTACK");
            }
        } else {
            out.add(mid);
            captions.add("MIDFIELD");
            out.add(front);
            captions.add("ATTACK");
        }
        return out;
    }

    private static int[] formationLines(String formation) {
        if (formation == null || !formation.matches("\\d+(-\\d+)+")) return null;
        String[] parts = formation.split("-");
        int[] n = new int[parts.length];
        for (int i = 0; i < parts.length; i++) n[i] = Integer.parseInt(parts[i]);
        return n;
    }

    private static int sum(int[] n) {
        int s = 0;
        for (int x : n) s += x;
        return s;
    }

    /**
     * A little upright pitch (the side attacking upwards) with the line's part lit: GOALKEEPER the goal area at its foot,
     * DEFENCE the back third, MIDFIELD the middle, ATTACK the front, both for the midfield and attack together. In ink.
     */
    public static Bitmap lineIcon(String caption, int w, int h, int ink) {
        Bitmap b = Bitmap.createBitmap(Math.max(1, w), Math.max(1, h), Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float s = Math.max(1f, w / 16f), in = s / 2f;
        RectF field = new RectF(in, in, w - in, h - in);
        float third = field.height() / 3f;
        p.setStyle(Paint.Style.FILL);
        p.setColor(BoardColours.withAlpha(ink, 0xE6));
        float r = s * 1.5f;
        switch (caption) {
            case "GOALKEEPER": {
                float bw = field.width() * 0.5f, bh = field.height() * 0.16f;
                cv.drawRoundRect(new RectF(w / 2f - bw / 2, field.bottom - bh, w / 2f + bw / 2, field.bottom), r, r, p);
                break;
            }
            case "DEFENCE":
                cv.drawRoundRect(new RectF(field.left, field.bottom - third, field.right, field.bottom), r, r, p);
                break;
            case "MIDFIELD":
                cv.drawRect(new RectF(field.left, field.top + third, field.right, field.bottom - third), p);
                break;
            case "ATTACK":
                cv.drawRoundRect(new RectF(field.left, field.top, field.right, field.top + third), r, r, p);
                break;
            default:
                cv.drawRoundRect(new RectF(field.left, field.top, field.right, field.bottom - third), r, r, p);
        }
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(s);
        p.setColor(BoardColours.withAlpha(ink, 0x99));
        cv.drawRoundRect(field, r, r, p);
        cv.drawLine(field.left, h / 2f, field.right, h / 2f, p);
        cv.drawCircle(w / 2f, h / 2f, field.width() * 0.18f, p);
        float boxW = field.width() * 0.5f, boxH = field.height() * 0.16f;
        cv.drawRect(w / 2f - boxW / 2, field.top, w / 2f + boxW / 2, field.top + boxH, p);
        cv.drawRect(w / 2f - boxW / 2, field.bottom - boxH, w / 2f + boxW / 2, field.bottom, p);
        return b;
    }

    // ---- pictures for a player without a photo ------------------------------------------------------------------------

    /** No picture of him: his club's crest large and his initials under it, in ink, 300 square; the initials alone without a crest. */
    public static Bitmap mark(Bitmap crest, String initials, int ink) {
        int s = 300;
        Bitmap b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        String ini = initials == null ? "" : initials;
        float textSize = crest != null ? 70 : 128, textY;
        if (crest != null && crest.getWidth() > 0 && crest.getHeight() > 0) {
            float side = 176, kk = Math.min(side / crest.getWidth(), side / crest.getHeight());
            float cw = crest.getWidth() * kk, ch = crest.getHeight() * kk;
            cv.drawBitmap(crest, null, new RectF(150 - cw / 2f, 14 + (side - ch) / 2f, 150 + cw / 2f, 14 + (side + ch) / 2f), p);
            textY = 14 + side + 76;
        } else {
            textY = 150 + textSize * 0.36f;
        }
        if (!ini.isEmpty()) {
            p.setColor(ink);
            p.setTypeface(Typeface.create("sans-serif-black", Typeface.NORMAL));
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(textSize);
            cv.drawText(ini, 150, textY, p);
        }
        return b;
    }

    /**
     * No photo of him yet: a head and shoulders in his kit (a collar in white or navy as reads on it) with his number on
     * the chest, upright as a photo tile is, so the faces stand at the same size; 138 by 160.
     */
    public static Bitmap silhouette(int kit, String number) {
        return silhouette(kit, number, LineupPhotos.TILE_W, LineupPhotos.TILE_H);
    }

    /** The same silhouette drawn w by h (the cover's, as large as it stands there: never a small one blown up). */
    public static Bitmap silhouette(int kit, String number, int w, int h) {
        Bitmap b = Bitmap.createBitmap(Math.max(1, w), Math.max(1, h), Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        int body = kit != 0 ? 0xFF000000 | kit : 0xFF2A3452;
        boolean lightKit = BoardColours.luminance(body) > 0.45;
        int head = lightKit ? BoardColours.mix(body, 0xFF2A3452, 0.55f) : BoardColours.mix(body, 0xFFFFFFFF, 0.55f);
        p.setColor(head);
        cv.drawCircle(w / 2f, h * 0.31f, h * 0.16f, p);
        Path shirt = new Path();
        float tl = 0, tr = w, t = 0, bt = h;
        shirt.moveTo(tl + w * 0.05f, bt);
        shirt.lineTo(tl + w * 0.05f, t + h * 0.78f);
        shirt.cubicTo(tl + w * 0.05f, t + h * 0.64f, tl + w * 0.17f, t + h * 0.56f, tl + w * 0.36f, t + h * 0.55f);
        shirt.lineTo(tr - w * 0.36f, t + h * 0.55f);
        shirt.cubicTo(tr - w * 0.17f, t + h * 0.56f, tr - w * 0.05f, t + h * 0.64f, tr - w * 0.05f, t + h * 0.78f);
        shirt.lineTo(tr - w * 0.05f, bt);
        shirt.close();
        p.setColor(body);
        cv.drawPath(shirt, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1f, h * 0.022f));
        p.setColor(lightKit ? 0x66000000 : 0x8CFFFFFF);
        Path collar = new Path();
        collar.moveTo(w / 2f - w * 0.12f, h * 0.55f);
        collar.lineTo(w / 2f, h * 0.64f);
        collar.lineTo(w / 2f + w * 0.12f, h * 0.55f);
        cv.drawPath(collar, p);
        if (number != null && !number.isEmpty()) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(TextInk.pick(body).ink);
            p.setTypeface(Typeface.create("sans-serif-black", Typeface.NORMAL));
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(h * 0.2f);
            Paint.FontMetrics fm = p.getFontMetrics();
            cv.drawText(number, w / 2f, h * 0.81f - (fm.ascent + fm.descent) / 2f, p);
        }
        return b;
    }

    /** Pure: a player's initials: his first name's and surname's first letters. */
    public static String initials(String first, String last) {
        StringBuilder b = new StringBuilder();
        for (String w : new String[]{first, last}) {
            String t = w == null ? "" : w.trim();
            if (!t.isEmpty()) b.appendCodePoint(Character.toUpperCase(t.codePointAt(0)));
        }
        return b.toString();
    }

    /** A photo of his face alone as a portrait: round, in a white ring, as large as the frame allows, on his kit. */
    public static Bitmap framed(Bitmap face, int kit) {
        int s = 300;
        float cx = 150, cy = 134, r = 120;
        Bitmap b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        p.setColor(kit != 0 ? kit : Look.LAUNCHER.paperInk);
        cv.drawCircle(cx, cy, r, p);
        Matrix m = new Matrix();
        float sc = 2 * r / Math.min(face.getWidth(), face.getHeight());
        m.setScale(sc, sc);
        m.postTranslate(cx - face.getWidth() * sc / 2f, cy - face.getHeight() * sc / 2f);
        BitmapShader shader = new BitmapShader(face, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        shader.setLocalMatrix(m);
        p.setShader(shader);
        cv.drawCircle(cx, cy, r, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(7);
        p.setColor(0xFFFFFFFF);
        cv.drawCircle(cx, cy, r, p);
        return b;
    }

    private static double lum(int c) {
        return (0.299 * ((c >> 16) & 0xFF) + 0.587 * ((c >> 8) & 0xFF) + 0.114 * (c & 0xFF)) / 255.0;
    }

    /** Drawn smaller than it came: with mip-maps it scales down smoothly instead of jagged. */
    private static Bitmap sharp(Bitmap b) {
        if (b != null && !b.isRecycled()) b.setHasMipMap(true);
        return b;
    }

    static boolean usable(Bitmap b) {
        return b != null && !b.isRecycled() && b.getWidth() > 0 && b.getHeight() > 0;
    }

    // ---- where it goes, and Homefield TV's and the phone's line-ups as it draws them (pure) -----------------------------

    /** A player's last name, the largest of the names, in the design's pixels (text(..., 17, ...) in a player's page). */
    static final float NAME_PX = 17f;

    /**
     * Pure: the card's scale before a game on a screen sw x sh: k, or smaller in proportion where the card would take more
     * than the bottom-left corner's share of the screen (LineupsCorner.fit), never with its names under
     * LineupsCorner.MIN_TEXT at 1080 lines (they are under it at k already: then never smaller than k).
     */
    public static float fit(float k, int sw, int sh) {
        return LineupsCorner.fit(k, W, H, NAME_PX, sw, sh);
    }

    /**
     * Pure: where the card goes, {x, y} of its top left, at scale k on a screen sw x sh with the board at (bl, bt) bw x bh:
     * the bottom-left corner as the cover before it (LineupsCorner.at): just above a board in that corner, else right of it.
     */
    public static int[] corner(int sw, int sh, int bl, int bt, int bw, int bh, float k) {
        int[] size = size(k);
        return LineupsCorner.at(sw, sh, bl, bt, bw, bh, size[0], size[1]);
    }

    /**
     * Pure: where the card goes beside a board at (bl, bt, br, bb) on an sw by sh screen, as the launcher's beside its
     * board: on its right, its top level with the board's; else on its left; else under it. {x, y} of the card's top left.
     */
    public static int[] beside(int bl, int bt, int br, int bb, int sw, int sh, int w, int h) {
        int gap = Math.max(4, Math.round((bb - bt) * 0.2f)), margin = Math.round(sw * 0.02f);
        int right = sw - margin, left = margin;
        int top = Math.max(0, Math.min(bt, sh - h));
        if (br + gap + w <= right) return new int[]{br + gap, top};
        if (bl - gap - w >= left) return new int[]{bl - gap - w, top};
        return new int[]{Math.max(margin, Math.min(bl, sw - margin - w)), Math.max(0, Math.min(bb + gap, sh - h))};
    }

    /**
     * Pure: the card's data from the line-ups as Homefield TV and the phone read them (LineupsBar.Data): each side's
     * eleven, the keeper first and each line left to right as the side plays, with its kit's colour and crest; each
     * player's photo and flag as the launcher's sources found them (LineupSources), a silhouette in the kit without one;
     * the competition's icon in the band.
     */
    public static Data from(LineupsBar.Data b, String venue, long kickoffAt) {
        Data d = new Data();
        d.home = team(b.home);
        d.away = team(b.away);
        d.kickoff = b.kickoff == null || b.kickoff.isEmpty() ? null : b.kickoff;
        d.kickoffAt = kickoffAt;
        d.venue = venue;
        d.leagueLogo = b.compIcon;
        d.silhouettes = true;
        d.kitNumbers = true;
        return d;
    }

    private static Team team(LineupsBar.Team s) {
        Team t = new Team();
        if (s == null) return t;
        t.name = s.name == null ? "" : s.name;
        t.formation = s.formation == null ? "" : s.formation;
        t.crest = s.crest;
        t.kit = LineupsBar.wornColour(s, 0);
        for (List<LineupsBar.Player> line : s.lines) {
            // The bar's lines run right to left as the side plays: the card reads each left to right.
            for (int i = line.size() - 1; i >= 0; i--) t.players.add(player(line.get(i)));
        }
        return t;
    }

    private static Player player(LineupsBar.Player s) {
        Player p = new Player();
        String full = s.fullName != null && !s.fullName.trim().isEmpty() ? s.fullName.trim() : s.name == null ? "" : s.name.trim();
        int sp = full.lastIndexOf(' ');
        p.first = sp > 0 ? full.substring(0, sp) : "";
        p.last = sp > 0 ? full.substring(sp + 1) : full;
        p.number = s.number == null ? "" : s.number;
        String pos = s.pos == null ? "" : s.pos;
        // The bar's back line is the defence whatever its chips say (a holder dropped into a back three).
        p.position = s.line == LineupsBar.GK ? "GK" : s.line == LineupsBar.DEF && depth(pos) != 1 ? "DEF" : pos;
        // The launcher's sources (LineupSources) give a whole cut-out, drawn as the launcher's; else a tile (LineupPhotos').
        p.tile = !s.cutout;
        p.flag = s.flag;
        p.from = s;
        return p;
    }
}
