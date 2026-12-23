package com.gathin.tvhomephone.home;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.bumptech.glide.Glide;
import com.bumptech.glide.RequestBuilder;
import com.bumptech.glide.load.DecodeFormat;
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions;
import com.gathin.broadcast.ComingUp;
import com.gathin.broadcast.ComingUpView;
import com.gathin.broadcast.MatchdayTakeover;
import com.gathin.tvhomephone.glass.Glass;
import com.gathin.tvhomephone.glass.Icons;
import com.gathin.tvhomephone.sports.ComingUpPhone;
import com.gathin.tvhomephone.sports.Game;
import com.gathin.tvhomephone.sports.GameClock;
import com.gathin.tvhomephone.sports.LiveClock;
import com.gathin.tvhomephone.sports.LiveGames;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Home style Cover on the phone, laid out (Cover chooses what it shows, CoverHomeFragment reads and gives it, and a test
 * can give it made-up titles and games and draw it). One tall picture at the top of the page: the featured thing's
 * picture darkened towards its foot, a small gold rule and label, its big title, a line under it, its channel, two
 * buttons (Play and My List for a film or series; Remind me and Match page for a game) and the dots of up to five
 * featured things (a swipe across the picture goes to the next or the one before; left alone it moves on every twelve
 * seconds). Under it a row of tiles: Live now, Continue watching, Coming up, My list. The page scrolls; the tab bar at its
 * foot is the app's own.
 *
 * While a club the family follows plays (Cover.takeover), the Matchday card has the picture's place: the competition,
 * LIVE and the game's clock in minutes and seconds, going on second by second (LiveClock), the crests round the score,
 * each side's latest scorer and "Watch on" its channel; before kick-off its time and the count to it, in minutes and
 * seconds inside the last hour; after it, full time and the score. Then Scores (the other games being played, their
 * clocks ticking too), Coming up on your channels (the posters Sports makes) and the tiles.
 *
 * Pictures are the ones the app already shows (a title's backdrop or poster, the guide's picture of a programme, the
 * fixture's own poster, crests and logos), read at the size shown and off the main thread, the one before left in place
 * until the next has come. Nothing ticks while Home is not showing (setShowing).
 */
final class CoverHomeScreen {
    /** What the page's taps do. */
    interface Host {
        /** A film or series: its page with Play pressed. */
        void play(Pick p);

        /** A film or series: its page. */
        void open(Pick p);

        /** A film or series put on My list or taken off; true when it is on it now. */
        boolean list(Pick p);

        /** A game coming up: its reminder set or taken off, or its channel when it is on now; true when a reminder is set now. */
        boolean remind(ComingUp.Panel p);

        /** A game coming up: its page. */
        void matchPage(ComingUp.Panel p);

        /** A game: its page. */
        void game(Game g);

        /** "Watch on": the channel in the player. */
        void watch(String channel);

        void tune(LiveNow l);

        void resume(Resume.Card k);

        void myList();

        void sports();
    }

    /** How a picture gets into its place (tests give their own). */
    interface Pictures {
        void into(ImageView v, String url, int w, int h, boolean crop);
    }

    /** Glide: read at the size shown, off the main thread, the picture before kept until this one has come. */
    static final Pictures GLIDE = (v, url, w, h, crop) -> {
        if (url == null || url.isEmpty()) {
            Rows.clear(v);
            return;
        }
        try {
            RequestBuilder<Drawable> r = Glide.with(v).load(url).override(w, h).placeholder(v.getDrawable());
            (crop ? r.centerCrop().format(DecodeFormat.PREFER_RGB_565) : r.fitCenter().format(DecodeFormat.PREFER_ARGB_8888))
                    .transition(DrawableTransitionOptions.withCrossFade(220)).into(v);
        } catch (RuntimeException ignored) {
            // the screen went away
        }
    };

    static final int GROUND = 0xFF0F0F14, GOLD = 0xFFFFB547, LIVE_RED = 0xFFE5392F, INK = 0xFF14141A;
    static final int EDGE = 16, CENTRE = 108;
    static final long HOLD_MS = 12_000L;

    private final Context c;
    private final Host host;
    Pictures pictures = GLIDE;
    private final ZoneId zone = ZoneId.systemDefault();
    private final float scale;

    final FrameLayout root;
    final SwipeRefreshLayout swipe;
    final ScrollView scroll;
    final LinearLayout col;

    // the tall picture
    final FrameLayout hero;
    final ImageView picture;
    final FrameLayout crests;
    final ImageView crestA, crestB, channelLogo;
    final TextView brand, date, label, title, sub, facts, channel, first, second;
    final LinearLayout dots, words;
    private final int heroH;
    private final List<Cover.Feature> features = new ArrayList<>();
    private int at;
    private boolean touched;

    // Matchday
    final LinearLayout matchBox;
    final TextView matchTitle, matchDate;
    final LinearLayout card;
    final ImageView compLogo, homeCrest, awayCrest;
    final TextView comp, pill, clock, score, period, kick, count, homeName, awayName, homeScorer, awayScorer, watch, page;
    private Game match;
    private String matchChannel = "";

    // Scores, Coming up, the tiles
    final LinearLayout scoresBox, scoresList, comingBox, tilesRow;
    final HorizontalScrollView tilesScroll;
    final ComingUpView coming;
    private final List<Game> scores = new ArrayList<>();
    private final List<TextView> scoreClocks = new ArrayList<>();
    private List<Cover.Tile> tiles = new ArrayList<>();

    private boolean showing;
    private long previewNow, previewAt;

    /** The count to kick-off, once a second while Home shows and a count is inside its last hour. */
    private final Runnable everySecond = new Runnable() {
        @Override public void run() {
            ticking = false;
            counts();
            tickLater();
        }
    };
    private boolean ticking, holding;
    private int dotsFor = -1;
    /** The picture's own change, HOLD_MS after it was last changed, while Home shows and nobody has swiped it. */
    private final Runnable advance = new Runnable() {
        @Override public void run() {
            holding = false;
            if (!showing || touched || match != null || features.size() < 2) return;
            show((at + 1) % features.size());
        }
    };

    CoverHomeScreen(Context c, Host host) {
        this.c = c;
        this.host = host;
        android.content.res.Configuration conf = c.getResources().getConfiguration();
        scale = conf.screenWidthDp >= 600 ? 1.2f : 1f;
        int hDp = conf.screenHeightDp > 0 ? conf.screenHeightDp : 780;
        heroH = dp(Math.max(430, Math.min(620, hDp * 0.7f)));

        root = new FrameLayout(c);
        root.setBackground(new ColorDrawable(GROUND));
        swipe = new SwipeRefreshLayout(c);
        swipe.setColorSchemeColors(Graphite.VIOLET);
        swipe.setProgressBackgroundColorSchemeColor(Graphite.BAR_BOTTOM);
        scroll = new ScrollView(c);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.setClipToPadding(false);
        col = column();
        scroll.addView(col, new FrameLayout.LayoutParams(-1, -2));
        swipe.addView(scroll);
        root.addView(swipe, new FrameLayout.LayoutParams(-1, -1));

        // ---- the tall picture: under the status bar, the app's name and the date over its top
        hero = new FrameLayout(c);
        picture = new ImageView(c);
        picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
        picture.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        hero.addView(picture, new FrameLayout.LayoutParams(-1, -1));
        // a game with no poster of its own: the two crests on the clubs' colours
        crests = new FrameLayout(c);
        crestA = crest();
        crestB = crest();
        FrameLayout.LayoutParams ca = new FrameLayout.LayoutParams(dp(118), dp(118), Gravity.CENTER_HORIZONTAL | Gravity.TOP);
        ca.topMargin = heroH / 5;
        ca.rightMargin = dp(84);
        crests.addView(crestA, ca);
        FrameLayout.LayoutParams cb = new FrameLayout.LayoutParams(dp(118), dp(118), Gravity.CENTER_HORIZONTAL | Gravity.TOP);
        cb.topMargin = heroH / 5;
        cb.leftMargin = dp(84);
        crests.addView(crestB, cb);
        crests.setVisibility(View.GONE);
        hero.addView(crests, new FrameLayout.LayoutParams(-1, -1));
        View shade = new View(c);
        shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x990F0F14, 0x000F0F14, 0x260F0F14, 0xB30F0F14, 0xF20F0F14, GROUND}));
        shade.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        hero.addView(shade, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout head = new LinearLayout(c);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(EDGE), 0, dp(EDGE), 0);
        brand = text(21, Graphite.TEXT, Type.outfit(c, 700), 1);
        brand.setText(c.getApplicationInfo().loadLabel(c.getPackageManager()));
        head.addView(brand, new LinearLayout.LayoutParams(0, -2, 1f));
        date = text(15, Graphite.SOFT, Type.inter(c), 1);
        head.addView(date);
        hero.addView(head, new FrameLayout.LayoutParams(-1, dp(44), Gravity.TOP));

        words = column();
        words.setPadding(dp(EDGE), 0, dp(EDGE), dp(10));
        View rule = new View(c);
        rule.setBackground(rounded(GOLD, 2));
        words.addView(rule, new LinearLayout.LayoutParams(dp(26), dp(3)));
        label = text(11.5f, GOLD, Type.interSemi(c), 1);
        label.setLetterSpacing(0.18f);
        words.addView(label, top(-1, -2, 10));
        title = text(44 * scale, Graphite.TEXT, Type.outfit(c, 800), 2);
        title.setLineSpacing(0, 0.94f);
        title.setLetterSpacing(-0.02f);
        words.addView(title, top(-1, -2, 8));
        sub = text(15.5f, Graphite.SOFT, Type.inter(c), 1);
        words.addView(sub, top(-1, -2, 8));
        facts = text(13, Graphite.MUTED, Type.inter(c), 1);
        facts.setFontFeatureSettings("tnum");
        words.addView(facts, top(-1, -2, 5));
        LinearLayout on = new LinearLayout(c);
        on.setOrientation(LinearLayout.HORIZONTAL);
        on.setGravity(Gravity.CENTER_VERTICAL);
        channelLogo = new ImageView(c);
        channelLogo.setScaleType(ImageView.ScaleType.FIT_START);
        channelLogo.setAdjustViewBounds(true);
        on.addView(channelLogo, new LinearLayout.LayoutParams(-2, dp(18)));
        channel = text(13, Graphite.SOFT, Type.interSemi(c), 1);
        on.addView(channel);
        words.addView(on, top(-1, dp(18), 9));
        LinearLayout buttons = new LinearLayout(c);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.CENTER_VERTICAL);
        first = button(true);
        buttons.addView(first, new LinearLayout.LayoutParams(-2, dp(46)));
        second = button(false);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-2, dp(46));
        sp.leftMargin = dp(8);
        buttons.addView(second, sp);
        dots = new LinearLayout(c);
        dots.setOrientation(LinearLayout.HORIZONTAL);
        dots.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        buttons.addView(dots, new LinearLayout.LayoutParams(0, dp(46), 1f));
        words.addView(buttons, top(-1, -2, 14));
        hero.addView(words, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        col.addView(hero, new LinearLayout.LayoutParams(-1, heroH));

        first.setOnClickListener(v -> {
            Cover.Feature f = current();
            if (f == null) return;
            if (f.kind == Cover.GAME) {
                f.reminded = host.remind(f.panel);
                bind();
            } else {
                host.play(f.pick);
            }
        });
        second.setOnClickListener(v -> {
            Cover.Feature f = current();
            if (f == null) return;
            if (f.kind == Cover.GAME) {
                host.matchPage(f.panel);
            } else {
                f.listed = host.list(f.pick);
                bind();
            }
        });
        // a tap on the picture: its page; a swipe across it: the next, or the one before
        GestureDetector swipes = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(@NonNull MotionEvent e) {
                return true;
            }

            @Override public boolean onSingleTapUp(@NonNull MotionEvent e) {
                Cover.Feature f = current();
                if (f == null) return false;
                if (f.kind == Cover.GAME) host.matchPage(f.panel);
                else host.open(f.pick);
                return true;
            }

            @Override public boolean onFling(MotionEvent a, @NonNull MotionEvent b, float vx, float vy) {
                if (Math.abs(vx) < Math.abs(vy) * 1.5f || Math.abs(vx) < dp(300)) return false;
                touched = true;
                show(vx < 0 ? at + 1 : at - 1);
                return true;
            }
        });
        hero.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_UP) v.performClick();
            return swipes.onTouchEvent(e);
        });

        // ---- Matchday: its title and the date, then the card
        matchBox = column();
        LinearLayout mh = new LinearLayout(c);
        mh.setOrientation(LinearLayout.HORIZONTAL);
        mh.setGravity(Gravity.BOTTOM);
        mh.setPadding(dp(EDGE), dp(6), dp(EDGE), dp(14));
        matchTitle = text(36 * scale, Graphite.TEXT, Type.outfit(c, 800), 1);
        matchTitle.setText("Matchday");
        matchTitle.setLetterSpacing(-0.02f);
        androidx.core.view.ViewCompat.setAccessibilityHeading(matchTitle, true);
        mh.addView(matchTitle, new LinearLayout.LayoutParams(0, -2, 1f));
        matchDate = text(15, Graphite.SOFT, Type.inter(c), 1);
        matchDate.setPadding(0, 0, 0, dp(6));
        mh.addView(matchDate);
        matchBox.addView(mh);

        card = column();
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(12), dp(14), dp(12), dp(12));
        LinearLayout compRow = new LinearLayout(c);
        compRow.setOrientation(LinearLayout.HORIZONTAL);
        compRow.setGravity(Gravity.CENTER);
        compLogo = new ImageView(c);
        compLogo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        compRow.addView(compLogo, new LinearLayout.LayoutParams(dp(22), dp(22)));
        comp = text(15, Graphite.SOFT, Type.inter(c), 1);
        comp.setPadding(dp(8), 0, 0, 0);
        compRow.addView(comp);
        card.addView(compRow, new LinearLayout.LayoutParams(-1, dp(24)));
        LinearLayout status = new LinearLayout(c);
        status.setOrientation(LinearLayout.HORIZONTAL);
        status.setGravity(Gravity.CENTER);
        pill = text(11.5f, Graphite.TEXT, Type.interSemi(c), 1);
        pill.setLetterSpacing(0.06f);
        pill.setPadding(dp(9), dp(4), dp(9), dp(4));
        status.addView(pill);
        clock = text(18, Graphite.TEXT, Type.outfit(c, 600), 1);
        clock.setFontFeatureSettings("tnum");
        clock.setPadding(dp(8), 0, 0, 0);
        status.addView(clock);
        card.addView(status, top(-1, dp(26), 10));

        LinearLayout middle = new LinearLayout(c);
        middle.setOrientation(LinearLayout.HORIZONTAL);
        middle.setBaselineAligned(false);
        homeCrest = crest();
        awayCrest = crest();
        homeName = text(19, Graphite.TEXT, Type.outfit(c, 700), 2);
        awayName = text(19, Graphite.TEXT, Type.outfit(c, 700), 2);
        homeScorer = text(13, Graphite.MUTED, Type.inter(c), 1);
        awayScorer = text(13, Graphite.MUTED, Type.inter(c), 1);
        middle.addView(side(homeCrest, homeName, homeScorer), new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout centre = column();
        centre.setGravity(Gravity.CENTER_HORIZONTAL);
        score = text(60 * scale, Graphite.TEXT, Type.outfit(c, 800), 0);
        score.setFontFeatureSettings("tnum");
        score.setSingleLine(true);
        // (each as wide as its own words: a column's children are as wide as the column otherwise, and the score was cut)
        centre.addView(score, new LinearLayout.LayoutParams(-2, -2));
        kick = text(13, Graphite.MUTED, Type.inter(c), 1);
        centre.addView(kick, new LinearLayout.LayoutParams(-2, -2));
        count = text(20, Graphite.TEXT, Type.outfit(c, 600), 1);
        count.setFontFeatureSettings("tnum");
        centre.addView(count, top(-2, -2, 2));
        period = text(13, Graphite.MUTED, Type.inter(c), 1);
        centre.addView(period, top(-2, -2, 2));
        // (a set width, so the two crests stand level whatever the score's and the names' lengths)
        LinearLayout.LayoutParams mid = new LinearLayout.LayoutParams(dp(CENTRE * scale), -2);
        mid.gravity = Gravity.CENTER_VERTICAL;
        middle.addView(centre, mid);
        middle.addView(side(awayCrest, awayName, awayScorer), new LinearLayout.LayoutParams(0, -2, 1f));
        card.addView(middle, top(-1, -2, 6));

        watch = button(true);
        card.addView(watch, top(-1, dp(48), 14));
        page = button(false);
        card.addView(page, top(-1, dp(44), 8));
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, -2);
        cp.leftMargin = cp.rightMargin = dp(14);
        matchBox.addView(card, cp);
        col.addView(matchBox);
        matchBox.setVisibility(View.GONE);
        card.setOnClickListener(v -> {
            if (match != null) host.game(match);
        });
        watch.setOnClickListener(v -> {
            if (match == null) return;
            if (matchChannel.isEmpty()) host.game(match);
            else host.watch(matchChannel);
        });
        page.setOnClickListener(v -> {
            if (match != null) host.game(match);
        });

        // ---- Scores: the other games being played
        scoresBox = column();
        LinearLayout sl = new LinearLayout(c);
        sl.setOrientation(LinearLayout.HORIZONTAL);
        sl.setGravity(Gravity.CENTER_VERTICAL);
        sl.setPadding(dp(EDGE), dp(24), dp(EDGE), dp(10));
        sl.addView(caps("Scores"));
        View liveDot = new View(c);
        liveDot.setBackground(rounded(LIVE_RED, 4));
        LinearLayout.LayoutParams dp8 = new LinearLayout.LayoutParams(dp(7), dp(7));
        dp8.leftMargin = dp(8);
        sl.addView(liveDot, dp8);
        sl.setOnClickListener(v -> host.sports());
        scoresBox.addView(sl);
        scoresList = column();
        GradientDrawable panel = rounded(0xFF1B1B22, 18);
        panel.setStroke(dp(1), 0x24FFFFFF);
        scoresList.setBackground(panel);
        scoresList.setPadding(dp(12), dp(2), dp(12), dp(2));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.leftMargin = lp.rightMargin = dp(14);
        scoresBox.addView(scoresList, lp);
        col.addView(scoresBox);
        scoresBox.setVisibility(View.GONE);

        // ---- the tiles
        tilesScroll = new HorizontalScrollView(c);
        tilesScroll.setHorizontalScrollBarEnabled(false);
        tilesScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        tilesScroll.setClipToPadding(false);
        tilesScroll.setPadding(dp(14), 0, dp(14), 0);
        tilesRow = new LinearLayout(c);
        tilesRow.setOrientation(LinearLayout.HORIZONTAL);
        tilesScroll.addView(tilesRow, new FrameLayout.LayoutParams(-2, -2));

        // ---- Coming up on your channels: Sports' posters, as the other Home shows them
        comingBox = column();
        TextView cl = caps("Coming up on your channels");
        cl.setPadding(dp(EDGE), dp(24), dp(EDGE), dp(10));
        comingBox.addView(cl);
        coming = new ComingUpView(c, ComingUpView.ROW, false);
        coming.setLook(ComingUpPhone.look(c));
        coming.setShelf("phone-home");
        coming.setRowSizes(EDGE, NewHomeScreen.GAP, NewHomeScreen.COMING_W * scale);
        coming.setPics(new com.gathin.tvhomephone.live.ComingUpPics(c, coming::picturesChanged));
        coming.setHost(new ComingUpView.Host() {
            @Override public boolean isSet(ComingUp.Panel p) {
                return ComingUpPhone.isSet(c, p);
            }

            @Override public void press(ComingUp.Panel p) {
                host.remind(p);
                coming.changed(p);
            }

            @Override public void closed() {
                // a row: always there
            }

            @Override public void shown(int n) {
                comingBox.setVisibility(n == 0 ? View.GONE : View.VISIBLE);
            }
        });
        comingBox.addView(coming, new LinearLayout.LayoutParams(-1, -2));
        comingBox.setVisibility(View.GONE);
        // On an ordinary day the tiles sit under the picture and the fixtures after them; on a matchday the fixtures first.
        col.addView(tilesScroll, top(-1, -2, 6));
        col.addView(comingBox);

        // Drawn under the status bar and behind the app's tab bar: room for both.
        Glass.fitSides(root, (l, t, r, b) -> {
            scroll.setPadding(l, 0, r, b + dp(8));
            ((FrameLayout.LayoutParams) head.getLayoutParams()).topMargin = t + dp(6);
            head.requestLayout();
            matchBox.setPadding(0, t + dp(10), 0, 0);
            swipe.setProgressViewOffset(false, t - dp(40), t + dp(56));
        });
        stamp();
        bind();
    }

    View view() {
        return root;
    }

    // ---- small parts ----------------------------------------------------------------------------------------------------

    private int dp(float v) {
        return Graphite.dp(c, v);
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private TextView text(float sp, int colour, android.graphics.Typeface face, int lines) {
        return Rows.text(c, sp, colour, face, lines);
    }

    private TextView caps(String words) {
        TextView t = text(11.5f, Graphite.LABEL, Type.interSemi(c), 1);
        t.setText(words.toUpperCase(Locale.UK));
        t.setLetterSpacing(0.2f);
        androidx.core.view.ViewCompat.setAccessibilityHeading(t, true);
        return t;
    }

    private GradientDrawable rounded(int colour, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(colour);
        d.setCornerRadius(dp(radiusDp));
        return d;
    }

    private LinearLayout.LayoutParams top(int w, int h, float marginDp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.topMargin = dp(marginDp);
        return p;
    }

    private ImageView crest() {
        ImageView v = new ImageView(c);
        v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        return v;
    }

    /** A pill: the white one (the thing to do) or the glass one beside it. */
    private TextView button(boolean white) {
        TextView b = text(15, white ? INK : Graphite.TEXT, Type.interSemi(c), 1);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(18), 0, dp(20), 0);
        b.setCompoundDrawablePadding(dp(8));
        GradientDrawable d = rounded(white ? 0xFFFFFFFF : 0x33FFFFFF, 24);
        if (!white) d.setStroke(dp(1), 0x47FFFFFF);
        b.setBackground(d);
        b.setMinWidth(dp(104));
        return b;
    }

    private void icon(TextView b, int kind, int colour) {
        Drawable d = kind < 0 ? null : new Icons(c, kind, colour);
        if (d != null) d.setBounds(0, 0, dp(18), dp(18));
        b.setCompoundDrawables(d, null, null, null);
    }

    private LinearLayout side(ImageView crest, TextView name, TextView scorer) {
        LinearLayout l = column();
        l.setGravity(Gravity.CENTER_HORIZONTAL);
        l.addView(crest, new LinearLayout.LayoutParams(dp(74 * scale), dp(74 * scale)));
        name.setGravity(Gravity.CENTER);
        l.addView(name, top(-1, -2, 8));
        scorer.setGravity(Gravity.CENTER);
        l.addView(scorer, top(-1, dp(18), 2));
        return l;
    }

    private long now() {
        return previewNow > 0 ? previewNow + android.os.SystemClock.uptimeMillis() - previewAt : System.currentTimeMillis();
    }

    /** Previews and tests: the time the page takes it to be from here on (0: the clock's own again). */
    void previewNow(long t) {
        previewNow = t;
        previewAt = android.os.SystemClock.uptimeMillis();
        stamp();
    }

    /** The date at the top right: "Tue 22 Dec". */
    void stamp() {
        ZonedDateTime d = java.time.Instant.ofEpochMilli(now()).atZone(zone);
        String s = d.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.UK) + " " + d.getDayOfMonth() + " "
                + d.getMonth().getDisplayName(TextStyle.SHORT, Locale.UK);
        date.setText(s);
        matchDate.setText(s);
        counts();
    }

    // ---- the tall picture -----------------------------------------------------------------------------------------------

    /** The featured things (Cover.featured); the one on show kept when it is still among them, a game that newly leads shown. */
    void features(List<Cover.Feature> list) {
        String was = current() == null ? null : current().key, led = features.isEmpty() ? null : features.get(0).key;
        features.clear();
        if (list != null) features.addAll(list);
        int keep = 0;
        for (int i = 0; i < features.size(); i++) if (features.get(i).key.equals(was)) keep = i;
        if (!features.isEmpty() && features.get(0).kind == Cover.GAME && !features.get(0).key.equals(led)) keep = 0;
        at = keep;
        bind();
        // (a reading that leaves the same thing on show does not put its change off)
        if (!holding || current() == null || !current().key.equals(was)) held();
    }

    List<Cover.Feature> features() {
        return features;
    }

    Cover.Feature current() {
        return at < features.size() ? features.get(at) : null;
    }

    int at() {
        return at;
    }

    /** Featured thing i shown (past the last or before the first: stays). */
    void show(int i) {
        if (i < 0 || i >= features.size() || i == at) return;
        at = i;
        bind();
        held();
    }

    private Bitmap gamePicture;
    private String gamePictureKey = "";

    /** A game's own poster, made off the main thread (null: it has none, its crests stand in). */
    void gamePicture(String key, Bitmap b) {
        gamePictureKey = key == null ? "" : key;
        gamePicture = b;
        bind();
    }

    private String shownPicture = "";

    private void bind() {
        Cover.Feature f = current();
        hero.setVisibility(match == null && f != null ? View.VISIBLE : View.GONE);
        if (f == null) return;
        label.setText(f.label);
        title.setText(f.title);
        title.setTextSize(titleSize(f.title));
        sub.setText(f.sub);
        sub.setVisibility(f.sub.isEmpty() ? View.GONE : View.VISIBLE);
        first.setText(f.first());
        second.setText(f.second());
        boolean game = f.kind == Cover.GAME;
        // (a reminder that is set says so in words: with a tick as well the dots have no room beside the two buttons)
        icon(first, game && !f.live ? -1 : Icons.PLAY, INK);
        icon(second, game ? -1 : f.listed ? Icons.CHECK : Icons.PLUS, Graphite.TEXT);
        first.setContentDescription(f.first() + ", " + f.title.replace('\n', ' '));
        // the channel: its logo when the playlist has one, else its name
        boolean logo = game && !f.channelLogo.isEmpty();
        channelLogo.setVisibility(logo ? View.VISIBLE : View.GONE);
        channel.setVisibility(game && !logo && !f.channel.isEmpty() ? View.VISIBLE : View.GONE);
        ((View) channel.getParent()).setVisibility(game && !f.channel.isEmpty() ? View.VISIBLE : View.GONE);
        if (logo) pictures.into(channelLogo, f.channelLogo, dp(160), dp(18), false);
        channel.setText(f.channel);
        counts();
        // the picture: a title's, or the game's own poster, or its crests on the clubs' colours
        Bitmap own = game && f.key.equals(gamePictureKey) ? gamePicture : null;
        if (game && own == null) {
            ComingUp.Panel p = f.panel;
            String key = "crests:" + f.key;
            if (!key.equals(shownPicture)) {
                shownPicture = key;
                Rows.clear(picture);
                picture.setImageDrawable(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                        new int[]{deep(p.homeKit), GROUND, deep(p.awayKit)}));
                pictures.into(crestA, p.homeCrest, dp(118), dp(118), false);
                pictures.into(crestB, p.awayCrest, dp(118), dp(118), false);
            }
            crests.setVisibility(View.VISIBLE);
        } else {
            crests.setVisibility(View.GONE);
            String key = game ? "poster:" + f.key : String.valueOf(f.picture);
            if (!key.equals(shownPicture)) {
                shownPicture = key;
                if (game) {
                    Rows.clear(picture);
                    picture.setImageBitmap(own);
                } else {
                    pictures.into(picture, f.picture, c.getResources().getDisplayMetrics().widthPixels, heroH, true);
                }
            }
        }
        // the dots: the one on show long and white
        int want = features.size() * 16 + at;
        if (want == dotsFor) return;
        dotsFor = want;
        dots.removeAllViews();
        for (int i = 0; features.size() > 1 && i < features.size(); i++) {
            View d = new View(c);
            d.setBackground(rounded(i == at ? 0xFFFFFFFF : 0x59FFFFFF, 2));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(i == at ? 14 : 5), dp(3));
            p.leftMargin = dp(3);
            dots.addView(d, p);
        }
        dots.setContentDescription(features.size() > 1 ? (at + 1) + " of " + features.size() : null);
        // (a narrow phone has no room for them beside the buttons: a swipe still goes to the next)
        dots.setVisibility(c.getResources().getConfiguration().screenWidthDp < 340 ? View.GONE : View.VISIBLE);
    }

    /**
     * The title's size: the biggest at which it is two lines at most (a game's two lines each whole), down to a floor
     * under which the longest are cut short.
     */
    private float titleSize(String words) {
        float most = 44 * scale, least = 26 * scale;
        float room = c.getResources().getDisplayMetrics().widthPixels - dp(EDGE) * 2f;
        title.setTextSize(most);
        android.graphics.Paint p = title.getPaint();
        float need;
        int cut = words.indexOf('\n');
        if (cut >= 0) {
            need = Math.max(p.measureText(words, 0, cut), p.measureText(words, cut + 1, words.length()));
        } else {
            // two lines break at a word: a little under twice the room
            need = p.measureText(words) / 1.8f;
        }
        if (cut < 0 && p.measureText(words) <= room) return most;
        return need <= room ? most : Math.max(least, most * room / need);
    }

    /** t's words at most sp, made smaller (to least at the smallest) until they, or the longest word of them, fit room. */
    private static void fit(TextView t, float most, float least, float room, boolean whole) {
        t.setTextSize(most);
        android.graphics.Paint p = t.getPaint();
        CharSequence s = t.getText();
        float need = 0;
        if (whole) {
            need = p.measureText(s, 0, s.length());
        } else {
            int from = 0;
            for (int i = 0; i <= s.length(); i++) {
                if (i < s.length() && s.charAt(i) != ' ') continue;
                need = Math.max(need, p.measureText(s, from, i));
                from = i + 1;
            }
        }
        if (need > room) t.setTextSize(Math.max(least, most * room / need));
    }

    /** A club's colour, deepened for the ground behind white words. */
    private static int deep(int kit) {
        int r = (kit >> 16 & 0xFF) * 55 / 100, g = (kit >> 8 & 0xFF) * 55 / 100, b = (kit & 0xFF) * 55 / 100;
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    // ---- the tiles ------------------------------------------------------------------------------------------------------

    /** A tile's own views, kept so a later reading changes its words, line and picture in place. */
    private static final class TileViews {
        int kind;
        String shown = "";
        ImageView pic, a, b;
        Graphite.Line line;
        TextView head, detail;
        LinearLayout box;
    }

    private final List<TileViews> tileViews = new ArrayList<>();

    /**
     * The row under the picture (Cover.tiles: only those with something to show). The same kinds of tile as before keep
     * their views: the words and the line change, a picture only when it is another.
     */
    void tiles(List<Cover.Tile> list) {
        tiles = list == null ? new ArrayList<>() : list;
        boolean same = tiles.size() == tileViews.size();
        for (int i = 0; same && i < tiles.size(); i++) same = tiles.get(i).kind == tileViews.get(i).kind;
        if (!same) {
            tilesRow.removeAllViews();
            tileViews.clear();
            for (int i = 0; i < tiles.size(); i++) tileViews.add(tile(tiles.get(i), i));
        }
        for (int i = 0; i < tiles.size(); i++) fill(tileViews.get(i), tiles.get(i));
        tilesScroll.setVisibility(tiles.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private TileViews tile(Cover.Tile t, int index) {
        TileViews v = new TileViews();
        v.kind = t.kind;
        int w = dp(138 * scale), ph = dp(70 * scale);
        v.box = column();
        GradientDrawable bg = rounded(0xFF1B1B22, 16);
        bg.setStroke(dp(1), 0x24FFFFFF);
        v.box.setBackground(bg);
        v.box.setClipToOutline(true);
        FrameLayout top = new FrameLayout(c);
        v.pic = new ImageView(c);
        v.pic.setScaleType(ImageView.ScaleType.CENTER_CROP);
        top.addView(v.pic, new FrameLayout.LayoutParams(-1, -1));
        if (t.kind == Cover.T_COMING) {
            v.a = crest();
            v.b = crest();
            FrameLayout.LayoutParams ap = new FrameLayout.LayoutParams(dp(38), dp(38), Gravity.CENTER);
            ap.rightMargin = dp(26);
            top.addView(v.a, ap);
            FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(dp(38), dp(38), Gravity.CENTER);
            bp.leftMargin = dp(26);
            top.addView(v.b, bp);
        } else {
            v.pic.setBackgroundColor(0xFF24242C);
        }
        View fade = new View(c);
        fade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x001B1B22, 0x001B1B22, 0xFF1B1B22}));
        top.addView(fade, new FrameLayout.LayoutParams(-1, -1));
        v.line = new Graphite.Line(c);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-1, dp(6), Gravity.BOTTOM);
        lp.leftMargin = lp.rightMargin = dp(8);
        lp.bottomMargin = dp(4);
        top.addView(v.line, lp);
        v.box.addView(top, new LinearLayout.LayoutParams(-1, ph));
        TextView lab = text(9, t.kind == Cover.T_LIVE ? 0xFFFF8A80 : Graphite.LABEL, Type.interSemi(c), 1);
        lab.setLetterSpacing(0.1f);
        lab.setText(t.kind == Cover.T_LIVE ? "●  " + t.label : t.label);
        lab.setPadding(dp(10), dp(6), dp(10), 0);
        v.box.addView(lab);
        v.head = text(14.5f, Graphite.TEXT, Type.outfit(c, 600), 1);
        v.head.setPadding(dp(10), dp(4), dp(10), 0);
        v.box.addView(v.head);
        v.detail = text(11.5f, Graphite.MUTED, Type.inter(c), 1);
        v.detail.setPadding(dp(10), dp(3), dp(10), dp(11));
        v.box.addView(v.detail);
        v.box.setOnClickListener(x -> {
            if (index < tiles.size()) press(tiles.get(index));
        });
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(w, -2);
        tp.leftMargin = tp.rightMargin = dp(4);
        tilesRow.addView(v.box, tp);
        return v;
    }

    private void fill(TileViews v, Cover.Tile t) {
        ComingUp.Panel p = t.kind == Cover.T_COMING && t.what instanceof ComingUp.Panel ? (ComingUp.Panel) t.what : null;
        String key = p != null ? "crests:" + p.key : String.valueOf(t.picture);
        if (!key.equals(v.shown)) {
            v.shown = key;
            if (p != null) {
                v.pic.setImageDrawable(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{deep(p.homeKit), 0xFF1B1B22, deep(p.awayKit)}));
                pictures.into(v.a, p.homeCrest, dp(38), dp(38), false);
                pictures.into(v.b, p.awayCrest, dp(38), dp(38), false);
            } else {
                pictures.into(v.pic, t.picture, dp(138 * scale), dp(70 * scale), true);
            }
        }
        v.line.setVisibility(t.progress >= 0 ? View.VISIBLE : View.GONE);
        if (t.progress >= 0) v.line.set(t.progress);
        if (!t.head.contentEquals(v.head.getText())) v.head.setText(t.head);
        if (!t.detail.contentEquals(v.detail.getText())) v.detail.setText(t.detail);
        v.box.setContentDescription(t.label + ", " + t.head + (t.detail.isEmpty() ? "" : ", " + t.detail));
    }

    List<Cover.Tile> tiles() {
        return tiles;
    }

    private void press(Cover.Tile t) {
        if (t.kind == Cover.T_LIVE) host.tune((LiveNow) t.what);
        else if (t.kind == Cover.T_CONTINUE) host.resume((Resume.Card) t.what);
        else if (t.kind == Cover.T_COMING) host.matchPage((ComingUp.Panel) t.what);
        else host.myList();
    }

    // ---- Matchday -------------------------------------------------------------------------------------------------------

    /** The game that has the picture's place (null: the Cover again) and the family's channel that has it ("" for none). */
    void match(Game g, String channelName) {
        boolean was = match != null;
        match = g;
        matchChannel = channelName == null ? "" : channelName;
        matchBox.setVisibility(g == null ? View.GONE : View.VISIBLE);
        if (was != (g != null)) order();
        bind();
        if (g == null) {
            LiveClock.unbind(clock);
            held();
            tickLater();
            return;
        }
        int home = Cover.kit(g.homeColor), away = Cover.kit(g.awayColor);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{deep(home), 0xFF1A1A22, deep(away)});
        bg.setCornerRadius(dp(22));
        bg.setStroke(dp(1), 0x38FFFFFF);
        card.setBackground(bg);
        comp.setText(g.leagueName == null ? "" : g.leagueName);
        compLogo.setVisibility(g.leagueLogo == null || g.leagueLogo.isEmpty() ? View.GONE : View.VISIBLE);
        pictures.into(compLogo, g.leagueLogo, dp(22), dp(22), false);
        pictures.into(homeCrest, LiveGames.homeCrest(g), dp(74 * scale), dp(74 * scale), false);
        pictures.into(awayCrest, LiveGames.awayCrest(g), dp(74 * scale), dp(74 * scale), false);
        homeName.setText(g.homeName != null ? g.homeName : g.home);
        awayName.setText(g.awayName != null ? g.awayName : g.away);
        // a long word of a name is made smaller rather than broken across the lines
        float side = (c.getResources().getDisplayMetrics().widthPixels - dp(14) * 2 - dp(12) * 2 - dp(CENTRE * scale)) / 2f;
        fit(homeName, 19, 13, side, false);
        fit(awayName, 19, 13, side, false);
        homeScorer.setText(Cover.scorer(g, "home"));
        awayScorer.setText(Cover.scorer(g, "away"));
        int state = Cover.state(g);
        boolean before = state == MatchdayTakeover.BEFORE, live = state == MatchdayTakeover.LIVE;
        pill.setText(before ? "KICK-OFF" : live ? "LIVE" : "FULL TIME");
        pill.setTextColor(before ? GOLD : Graphite.TEXT);
        pill.setBackground(rounded(before ? 0x33FFB547 : live ? LIVE_RED : 0x33FFFFFF, 7));
        score.setText(before ? ComingUp.clock(g.kickoff, zone) : g.homeScore + "–" + g.awayScore);
        fit(score, 60 * scale, 30, dp(CENTRE * scale), true);
        period.setText(Cover.period(g));
        period.setVisibility(live ? View.VISIBLE : View.GONE);
        kick.setVisibility(before ? View.VISIBLE : View.GONE);
        count.setVisibility(before ? View.VISIBLE : View.GONE);
        clock.setVisibility(live && !g.halftime ? View.VISIBLE : View.GONE);
        if (live && showing) LiveClock.bind(clock, g, w -> w);
        else LiveClock.unbind(clock);
        if (live && !showing) clock.setText(LiveClock.words(g, now()));
        boolean on = !matchChannel.isEmpty();
        watch.setText(on ? "Watch on " + matchChannel : "Match page");
        icon(watch, on ? Icons.PLAY : -1, INK);
        page.setVisibility(on ? View.VISIBLE : View.GONE);
        page.setText("Match page");
        card.setContentDescription((g.homeName != null ? g.homeName : g.home) + " " + (before ? "v" : g.homeScore + " " + g.awayScore) + " "
                + (g.awayName != null ? g.awayName : g.away) + ", " + (before ? "kicks off " + ComingUp.clock(g.kickoff, zone) : Cover.period(g)));
        counts();
        tickLater();
    }

    Game match() {
        return match;
    }

    /** On a matchday the fixtures come before the tiles; on an ordinary day the tiles sit under the picture. */
    private void order() {
        col.removeView(tilesScroll);
        col.removeView(comingBox);
        if (match != null) {
            col.addView(comingBox);
            col.addView(tilesScroll, top(-1, -2, 22));
        } else {
            col.addView(tilesScroll, top(-1, -2, 6));
            col.addView(comingBox);
        }
    }

    /** The other games being played (Cover.others); none: the list hidden. */
    void scores(List<Game> list) {
        for (TextView t : scoreClocks) LiveClock.unbind(t);
        scoreClocks.clear();
        scores.clear();
        if (list != null) scores.addAll(list);
        scoresList.removeAllViews();
        for (int i = 0; i < scores.size(); i++) {
            Game g = scores.get(i);
            LinearLayout row = new LinearLayout(c);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            TextView k = text(13.5f, g.halftime ? Graphite.MUTED : GOLD, Type.interSemi(c), 1);
            k.setFontFeatureSettings("tnum");
            k.setMinWidth(dp(44));
            k.setPadding(0, 0, dp(6), 0);
            row.addView(k, new LinearLayout.LayoutParams(-2, -2));
            TextView h = text(14.5f, Graphite.TEXT, Type.inter(c), 1);
            h.setText(g.homeName != null ? g.homeName : g.home);
            h.setGravity(Gravity.END);
            row.addView(h, new LinearLayout.LayoutParams(0, -2, 1f));
            ImageView hc = crest(), ac = crest();
            LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(dp(20), dp(20));
            hp.leftMargin = hp.rightMargin = dp(6);
            row.addView(hc, hp);
            TextView s = text(16, Graphite.TEXT, Type.outfit(c, 700), 1);
            s.setFontFeatureSettings("tnum");
            s.setText(g.homeScore + " – " + g.awayScore);
            s.setBackground(rounded(0x1FFFFFFF, 8));
            s.setPadding(dp(8), dp(4), dp(8), dp(4));
            row.addView(s);
            LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(dp(20), dp(20));
            ap.leftMargin = ap.rightMargin = dp(6);
            row.addView(ac, ap);
            TextView a = text(14.5f, Graphite.TEXT, Type.inter(c), 1);
            a.setText(g.awayName != null ? g.awayName : g.away);
            row.addView(a, new LinearLayout.LayoutParams(0, -2, 1f));
            pictures.into(hc, LiveGames.homeCrest(g), dp(22), dp(22), false);
            pictures.into(ac, LiveGames.awayCrest(g), dp(22), dp(22), false);
            if (showing) LiveClock.bind(k, g, w -> w);
            else k.setText(LiveClock.words(g, now()));
            scoreClocks.add(k);
            row.setContentDescription(h.getText() + " " + g.homeScore + ", " + a.getText() + " " + g.awayScore);
            row.setOnClickListener(v -> host.game(g));
            if (i > 0) {
                View line = new View(c);
                line.setBackgroundColor(0x14FFFFFF);
                scoresList.addView(line, new LinearLayout.LayoutParams(-1, dp(1)));
            }
            scoresList.addView(row, new LinearLayout.LayoutParams(-1, dp(46)));
        }
        scoresBox.setVisibility(scores.isEmpty() ? View.GONE : View.VISIBLE);
    }

    List<Game> scores() {
        return scores;
    }

    TextView scoreClock(int i) {
        return scoreClocks.get(i);
    }

    /** Coming up's games (none: the row hidden; a game is shown once its poster can be drawn or is kept). */
    void comingUp(List<ComingUp.Panel> panels) {
        coming.setLook(ComingUpPhone.look(c));
        coming.setPanels(panels);
        comingBox.setVisibility(coming.panels().isEmpty() ? View.GONE : View.VISIBLE);
    }

    // ---- the seconds ----------------------------------------------------------------------------------------------------

    /** The counts to kick-off as they stand now: Matchday's, and the featured game's under its day and time. */
    private void counts() {
        long now = now();
        if (match != null && Cover.state(match) == MatchdayTakeover.BEFORE) {
            String in = Cover.countdown(match.kickoff, now), far = Cover.until(match.kickoff, now);
            kick.setText(in.isEmpty() && far.isEmpty() ? "Kicking off" : "Kicks off in");
            count.setText(in.isEmpty() ? far : in);
        }
        Cover.Feature f = current();
        if (f == null) return;
        if (f.kind != Cover.GAME) {
            facts.setText(f.facts);
        } else if (f.live) {
            Game g = f.panel.tag instanceof Game ? (Game) f.panel.tag : null;
            facts.setText(g == null ? "" : g.homeScore + "–" + g.awayScore + "  ·  " + LiveClock.words(g, now));
        } else {
            String in = Cover.countdown(f.kickOff, now), far = Cover.until(f.kickOff, now);
            facts.setText(in.isEmpty() ? (far.isEmpty() ? "" : "Kicks off in " + far) : "Kicks off in " + in);
        }
        facts.setVisibility(facts.getText().length() == 0 ? View.GONE : View.VISIBLE);
    }

    /** Whether a time on the page is going on second by second (LiveClock keeps the live games' own). */
    private boolean counting(long now) {
        if (match != null) {
            return Cover.state(match) == MatchdayTakeover.BEFORE && !Cover.countdown(match.kickoff, now).isEmpty();
        }
        Cover.Feature f = current();
        if (f == null || f.kind != Cover.GAME) return false;
        if (f.live) return f.panel.tag instanceof Game && GameClock.show((Game) f.panel.tag, now) != null;
        return !Cover.countdown(f.kickOff, now).isEmpty();
    }

    private void tickLater() {
        if (ticking || !showing) return;
        long now = now();
        if (!counting(now)) return;
        ticking = true;
        root.postDelayed(everySecond, 1000L - now % 1000L + 15L);
    }

    boolean ticking() {
        return ticking;
    }

    private void held() {
        root.removeCallbacks(advance);
        holding = showing && !touched && match == null && features.size() > 1;
        if (holding) root.postDelayed(advance, HOLD_MS);
    }

    /**
     * Home on the screen or off it (the fragment's resume and pause): off it nothing ticks and the picture stays; on it
     * the clocks go on from where the games are now.
     */
    void setShowing(boolean on) {
        if (on == showing) return;
        showing = on;
        root.removeCallbacks(everySecond);
        root.removeCallbacks(advance);
        ticking = false;
        holding = false;
        if (on) {
            stamp();
            if (match != null && Cover.state(match) == MatchdayTakeover.LIVE) LiveClock.bind(clock, match, w -> w);
            for (int i = 0; i < scoreClocks.size(); i++) LiveClock.bind(scoreClocks.get(i), scores.get(i), w -> w);
            tickLater();
            held();
        } else {
            LiveClock.unbind(clock);
            for (TextView t : scoreClocks) LiveClock.unbind(t);
        }
    }

    boolean showing() {
        return showing;
    }
}
