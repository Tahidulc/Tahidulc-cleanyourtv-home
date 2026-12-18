package com.gathin.tvhomephone.home;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.PagerSnapHelper;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.DecodeFormat;
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions;
import com.gathin.tvhomephone.R;
import com.gathin.tvhomephone.glass.Glass;
import com.gathin.tvhomephone.glass.Icons;
import com.gathin.tvhomephone.live.BreakingNews.Story;
import com.gathin.tvhomephone.live.SourceQuality;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The new Home, after the family's reference picture, on a phone: a deep dark ground with graphite surfaces and a soft
 * violet accent. At the top the profile's round avatar, "Welcome back," and its name, the time and the date; then the
 * spotlight, a carousel of wide cards that snaps a card at a time with its neighbours peeking either side (each with its
 * genre line, its title, pills for its age rating and picture, and a ring for TMDB's score), and its page dots; then
 * rows under small spaced capitals, each starting at the page's content edge: Continue watching (wide cards with the
 * time left and a thin violet bar), Live now (the channel's number, now and next, how far in), Recommended for you
 * (posters), My list, New in your playlist and Top stories. A bar of line icons floats at the foot (Home, Search, the
 * TV guide, Sports, My list, Settings), a small violet dot over Home. It only lays things out and shows what it is
 * given; NewHomeFragment reads and gives (and a test can give it made-up titles and draw it).
 */
final class NewHomeScreen {
    /** What the page's taps do. */
    interface Host {
        /** A title's page. */
        void open(Pick p);

        /** Continue watching's card: on from where it was left (a title on a TV: its page). */
        void resume(Resume.Card k);

        /** Continue watching's card held: taken off. */
        void forget(Resume.Card k);

        /** Live now's card: that channel in Live TV's player. */
        void tune(LiveNow l);

        void story(Story s);

        /** The bar's places: Watch with its search open, the TV guide, Sports, My list, Settings. */
        void search();

        void live();

        void sports();

        void myList();

        void settings();
    }

    /** The spotlight holds this many rounds of its cards, so it can be swiped either way from the middle one. */
    static final int LOOPS = 1000;
    /** The spotlight's most cards; the rows' gap and content edge (dp). */
    static final int SPOT_MAX = 6, GAP = 12, EDGE = 20;
    /** Coming up's poster cards' width (dp, before a tablet's scale): a poster big enough to read, the next peeking. */
    static final float COMING_W = 172f;
    /** The bar's places, in its order. */
    static final int NAV_HOME = 0, NAV_SEARCH = 1, NAV_GUIDE = 2, NAV_SPORTS = 3, NAV_LIST = 4, NAV_SETTINGS = 5;

    final Context c;
    final Host host;
    final FrameLayout root;
    final SwipeRefreshLayout swipe;
    final ScrollView scroll;
    final LinearLayout col, header, nav;
    final ImageView avatar;
    final TextView hello, name, time, date;
    final RecyclerView spot;
    final Graphite.Dots dots;
    final Section resumeS, liveS, recS, listS, freshS, newsS;
    /** Coming up on your channels: its row (Sports' posters, in the look chosen) under its label; hidden with no games. */
    final LinearLayout comingBox;
    final com.gathin.broadcast.ComingUpView coming;
    final LinearLayout note;
    private final View fade;
    private final Spot spotAdapter;
    private final Wide watching;
    private final Live live;
    private final Posters rec, mine, fresh;
    private final Stories stories;
    /** Sizes, in px: the spotlight's card and its side margin, the wide, live and poster cards. */
    final int spotW, spotH, spotM;
    private final int wideW, wideH, resumeW, resumeH, liveW, liveH, posterW, posterH;
    private final float scale;
    private int spinnerFor = -1;
    private final int navGap;

    NewHomeScreen(Context c, Host host) {
        this.c = c;
        this.host = host;
        android.content.res.Configuration conf = c.getResources().getConfiguration();
        boolean tablet = conf.screenWidthDp >= 600;
        scale = tablet ? 1.2f : 1f;
        int wDp = conf.screenWidthDp > 0 ? conf.screenWidthDp : 392, hDp = conf.screenHeightDp > 0 ? conf.screenHeightDp : 850;
        // The spotlight's card: the page less a peek each side, no wider than a tablet needs, no taller than half the page.
        float cardWDp = Math.min(wDp - 76, 560), cardHDp = Math.min(cardWDp * 0.64f, hDp * 0.5f);
        spotW = dp(cardWDp);
        spotH = dp(cardHDp);
        spotM = dp(GAP / 2f);
        wideW = dp(228 * scale);
        wideH = dp(118 * scale);
        resumeW = dp(240 * scale);
        resumeH = dp(136 * scale);
        liveW = dp(276 * scale);
        liveH = dp(82 * scale);
        posterW = dp(112 * scale);
        posterH = dp(168 * scale);
        navGap = dp(10);

        root = new FrameLayout(c);
        root.setBackground(Graphite.ground());
        swipe = new SwipeRefreshLayout(c);
        swipe.setColorSchemeColors(Graphite.VIOLET);
        swipe.setProgressBackgroundColorSchemeColor(Graphite.BAR_BOTTOM);
        scroll = new ScrollView(c);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.setClipToPadding(false);
        col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(col, new FrameLayout.LayoutParams(-1, -2));
        swipe.addView(scroll);
        root.addView(swipe, new FrameLayout.LayoutParams(-1, -1));

        // The profile's avatar, the welcome and its name; the time and the date at the right.
        header = new LinearLayout(c);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(EDGE), dp(4), dp(EDGE), 0);
        avatar = new ImageView(c);
        avatar.setImageDrawable(new Graphite.Avatar());
        avatar.setContentDescription("Profile and settings");
        avatar.setOnClickListener(v -> host.settings());
        header.addView(avatar, new LinearLayout.LayoutParams(dp(46), dp(46)));
        LinearLayout words = column();
        hello = text(14, Graphite.MUTED, Type.inter(c), 1);
        hello.setText("Welcome back,");
        name = text(19, Graphite.TEXT, Type.outfit(c, 600), 1);
        words.addView(hello);
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(-2, -2);
        np.topMargin = dp(3);
        words.addView(name, np);
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(0, -2, 1f);
        wp.leftMargin = dp(12);
        header.addView(words, wp);
        LinearLayout right = column();
        right.setGravity(Gravity.END);
        time = text(20, Graphite.TEXT, Type.outfit(c, 500), 1);
        time.setGravity(Gravity.END);
        date = text(12, Graphite.MUTED, Type.inter(c), 1);
        date.setGravity(Gravity.END);
        right.addView(time, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout.LayoutParams datep = new LinearLayout.LayoutParams(-2, -2);
        datep.topMargin = dp(4);
        right.addView(date, datep);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-2, -2);
        rp.leftMargin = dp(12);
        header.addView(right, rp);
        col.addView(header, new LinearLayout.LayoutParams(-1, -2));

        // The spotlight: wide cards a page at a time, the neighbours peeking; its dots under it.
        spot = new RecyclerView(c);
        spot.setLayoutManager(new LinearLayoutManager(c, RecyclerView.HORIZONTAL, false));
        int pad = Math.max(0, (dp(wDp) - spotW) / 2 - spotM);
        spot.setPadding(pad, 0, pad, 0);
        spot.setClipToPadding(false);
        spot.setNestedScrollingEnabled(false);
        spot.setOverScrollMode(View.OVER_SCROLL_NEVER);
        spot.setItemAnimator(null);
        spot.setHasFixedSize(true);
        spotAdapter = new Spot();
        spot.setAdapter(spotAdapter);
        new PagerSnapHelper().attachToRecyclerView(spot);
        spot.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrolled(@NonNull RecyclerView r, int dx, int dy) {
                follow();
            }
        });
        spot.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> follow());
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, spotH);
        sp.topMargin = dp(20);
        col.addView(spot, sp);
        dots = new Graphite.Dots(c);
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(-1, -2);
        dl.topMargin = dp(14);
        col.addView(dots, dl);

        // No playlist yet: what Home needs, on a graphite card, with the way to Settings.
        note = column();
        note.setBackground(Graphite.surface(c, 20));
        int np2 = dp(18);
        note.setPadding(np2, np2, np2, np2);
        TextView noteWords = text(14, Graphite.SOFT, Type.inter(c), 0);
        noteWords.setText("Homefield plays films and TV only from your own playlists. Add yours in Settings, Live TV, "
                + "and the films and shows picked for you come here, with what you're watching and what's on now.");
        noteWords.setLineSpacing(dp(3), 1f);
        note.addView(noteWords);
        TextView noteButton = text(15, 0xFF14121F, Type.outfit(c, 600), 1);
        noteButton.setText("Open Settings");
        noteButton.setGravity(Gravity.CENTER);
        noteButton.setPadding(dp(20), 0, dp(20), 0);
        noteButton.setBackground(Art.round(Graphite.VIOLET, dp(21)));
        noteButton.setOnClickListener(v -> host.settings());
        LinearLayout.LayoutParams nb = new LinearLayout.LayoutParams(-2, dp(42));
        nb.topMargin = dp(14);
        note.addView(noteButton, nb);
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(-1, -2);
        nl.setMargins(dp(EDGE), dp(24), dp(EDGE), 0);
        col.addView(note, nl);
        note.setVisibility(View.GONE);

        watching = new Wide();
        resumeS = section("Continue watching", watching);
        live = new Live();
        liveS = section("Live now", live);
        // Coming up on your channels: the games on the family's channels as Sports' posters (the look chosen: Collage
        // unless another), a tap a reminder or the game on now; shown at once as kept last (ComingUpShelf).
        comingBox = column();
        comingBox.addView(label("Coming up on your channels"), new LinearLayout.LayoutParams(-1, -2));
        coming = new com.gathin.broadcast.ComingUpView(c, com.gathin.broadcast.ComingUpView.ROW, false);
        coming.setLook(com.gathin.tvhomephone.sports.ComingUpPhone.look(c));
        coming.setShelf("phone-home");
        coming.setRowSizes(EDGE, GAP, COMING_W * scale);
        coming.setPics(new com.gathin.tvhomephone.live.ComingUpPics(c, coming::picturesChanged));
        coming.setHost(new com.gathin.broadcast.ComingUpView.Host() {
            @Override public boolean isSet(com.gathin.broadcast.ComingUp.Panel p) {
                return com.gathin.tvhomephone.sports.ComingUpPhone.isSet(c, p);
            }

            @Override public void press(com.gathin.broadcast.ComingUp.Panel p) {
                com.gathin.tvhomephone.sports.ComingUpPhone.press(c, p);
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
        col.addView(comingBox);
        comingBox.setVisibility(View.GONE);
        rec = new Posters(true);
        recS = section("Recommended for you", rec);
        mine = new Posters(false);
        listS = section("My list", mine);
        fresh = new Posters(false);
        freshS = section("New in your playlist", fresh);
        stories = new Stories();
        newsS = section("Top stories", stories);
        for (Section s : new Section[]{resumeS, liveS, listS, freshS, newsS}) s.box.setVisibility(View.GONE);

        // The foot: a fade so the rows slip under the bar, then the bar of line icons.
        fade = new View(c);
        fade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x0017171D, 0xE617171D, 0xFA17171D}));
        fade.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        root.addView(fade, new FrameLayout.LayoutParams(-1, dp(120), Gravity.BOTTOM));
        nav = navBar();
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(tablet ? dp(460) : -1, dp(64),
                Gravity.BOTTOM | (tablet ? Gravity.CENTER_HORIZONTAL : 0));
        bp.setMargins(dp(14), 0, dp(14), navGap);
        root.addView(nav, bp);
        // The app's own tab bar (the guide's) shows on Home too, so this one stays hidden: one bar on every page.
        nav.setVisibility(View.GONE);

        // Drawn under the status bar and over the navigation bar: room for both, the bar above the navigation bar.
        int barRoom = dp(Glass.BAR_DP + Glass.BAR_GAP_DP + 16);
        Glass.fitSides(root, (l, t, r, b) -> {
            int under = Math.max(0, b - barRoom);
            scroll.setPadding(l, t + dp(14), r, b + dp(8));
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) nav.getLayoutParams();
            lp.bottomMargin = under + navGap;
            lp.leftMargin = dp(14) + l;
            lp.rightMargin = dp(14) + r;
            nav.setLayoutParams(lp);
            ViewGroup.LayoutParams fl = fade.getLayoutParams();
            fl.height = under + dp(110);
            fade.setLayoutParams(fl);
            if (t == spinnerFor) return;
            spinnerFor = t;
            swipe.setProgressViewOffset(false, t - dp(40), t + dp(56));
        });
        stamp();
    }

    View view() {
        return root;
    }

    private int dp(float v) {
        return Graphite.dp(c, v);
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    /** A shade with the card's own corners (so it never shows past them, however the card is drawn). */
    private GradientDrawable rounded(GradientDrawable d, float radiusDp) {
        d.setCornerRadius(dp(radiusDp));
        return d;
    }

    private TextView text(float sp, int colour, android.graphics.Typeface face, int lines) {
        return Rows.text(c, sp, colour, face, lines);
    }

    // ---- sections -------------------------------------------------------------------------------------------------

    /** A row: its label in small spaced capitals, then its cards from the content edge. */
    static final class Section {
        final LinearLayout box;
        final RecyclerView row;

        Section(LinearLayout box, RecyclerView row) {
            this.box = box;
            this.row = row;
        }
    }

    /** A row's label: small spaced capitals from the content edge. */
    private TextView label(String title) {
        TextView label = text(11, Graphite.LABEL, Type.interSemi(c), 1);
        label.setText(title.toUpperCase(Locale.UK));
        label.setLetterSpacing(0.18f);
        androidx.core.view.ViewCompat.setAccessibilityHeading(label, true);
        label.setPadding(dp(EDGE), dp(26), dp(EDGE), dp(12));
        return label;
    }

    private Section section(String title, RecyclerView.Adapter<?> adapter) {
        LinearLayout box = column();
        box.addView(label(title), new LinearLayout.LayoutParams(-1, -2));
        RecyclerView r = new RecyclerView(c);
        r.setLayoutManager(new LinearLayoutManager(c, RecyclerView.HORIZONTAL, false));
        r.setPadding(dp(EDGE), 0, dp(EDGE - GAP), 0);
        r.setClipToPadding(false);
        r.setNestedScrollingEnabled(false);
        r.setOverScrollMode(View.OVER_SCROLL_NEVER);
        r.setHorizontalScrollBarEnabled(false);
        r.setItemAnimator(null);
        r.setHasFixedSize(true);
        r.setAdapter(adapter);
        box.addView(r, new LinearLayout.LayoutParams(-1, -2));
        col.addView(box);
        return new Section(box, r);
    }

    // ---- the bar --------------------------------------------------------------------------------------------------

    private LinearLayout navBar() {
        LinearLayout bar = new LinearLayout(c);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackground(Graphite.bar(c));
        bar.setElevation(dp(10));
        bar.setPadding(dp(6), 0, dp(6), 0);
        int off = 0xB3FFFFFF;
        android.graphics.drawable.Drawable[] icons = {
                new Icons(c, Icons.HOME, Graphite.VIOLET), new Icons(c, Icons.SEARCH, off),
                new Graphite.Glyph(c, Graphite.Glyph.GUIDE, off), new Icons(c, Icons.SPORTS, off),
                new Graphite.Glyph(c, Graphite.Glyph.BOOKMARK, off), new Icons(c, Icons.SETTINGS, off)};
        String[] said = {"Home", "Search", "TV guide", "Sports", "My list", "Settings"};
        for (int i = 0; i < icons.length; i++) {
            FrameLayout cell = new FrameLayout(c);
            ImageView v = new ImageView(c);
            v.setImageDrawable(icons[i]);
            v.setScaleType(ImageView.ScaleType.FIT_CENTER);
            v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            cell.addView(v, new FrameLayout.LayoutParams(dp(25), dp(25), Gravity.CENTER));
            if (i == NAV_HOME) {
                View dot = new View(c);
                GradientDrawable d = new GradientDrawable();
                d.setShape(GradientDrawable.OVAL);
                d.setColor(Graphite.VIOLET);
                dot.setBackground(d);
                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(5), dp(5), Gravity.CENTER_HORIZONTAL | Gravity.TOP);
                lp.topMargin = dp(8);
                cell.addView(dot, lp);
                cell.setSelected(true);
            }
            cell.setContentDescription(said[i]);
            cell.setBackground(ripple());
            int which = i;
            cell.setOnClickListener(v2 -> nav(which));
            bar.addView(cell, new LinearLayout.LayoutParams(0, -1, 1f));
        }
        return bar;
    }

    private android.graphics.drawable.Drawable ripple() {
        GradientDrawable mask = new GradientDrawable();
        mask.setShape(GradientDrawable.OVAL);
        mask.setColor(0xFFFFFFFF);
        return new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x33FFFFFF), null, mask);
    }

    private void nav(int which) {
        switch (which) {
            case NAV_SEARCH: host.search(); break;
            case NAV_GUIDE: host.live(); break;
            case NAV_SPORTS: host.sports(); break;
            case NAV_LIST: host.myList(); break;
            case NAV_SETTINGS: host.settings(); break;
            default: scroll.smoothScrollTo(0, 0);
        }
    }

    // ---- what it is given -----------------------------------------------------------------------------------------

    /** The profile's name, after "Welcome back,". */
    void name(String n) {
        name.setText(n == null || n.isEmpty() ? "Home" : n);
    }

    /** The time and the date as they are now (the clock's tick). */
    void stamp() {
        LocalTime t = LocalTime.now();
        time.setText(LiveNow.clock(t.getHour(), t.getMinute(), com.gathin.tvhomephone.live.Times.h24()));
        date.setText(Glass.date(LocalDate.now()));
    }

    private Feed.Result feed;
    private List<Resume.Card> resumeCards = new ArrayList<>();
    private boolean anyLive;

    /** The films and TV picks (null: still coming, shimmer). */
    void feed(Feed.Result r) {
        feed = r;
        if (r == null) {
            spotAdapter.set(null);
            rec.set(null);
            return;
        }
        boolean noPlaylist = Feed.NO_PLAYLIST.equals(r.note);
        List<Pick> lead = noPlaylist ? new ArrayList<>() : spotlight(r, SPOT_MAX);
        spotAdapter.set(lead);
        List<Pick> recs = noPlaylist ? new ArrayList<>() : recommended(r, lead);
        rec.set(recs);
        recS.box.setVisibility(recs.isEmpty() ? View.GONE : View.VISIBLE);
        List<Pick> n = noPlaylist || r.fresh == null ? new ArrayList<>() : r.fresh.picks;
        fresh.set(n);
        freshS.box.setVisibility(n.isEmpty() ? View.GONE : View.VISIBLE);
        noteShown();
    }

    /** Continue watching's cards, with the backdrops, logos and genres read so far (by key). */
    void resume(List<Resume.Card> cards, Map<String, Pick> art) {
        resumeCards = cards == null ? new ArrayList<>() : new ArrayList<>(cards);
        watching.set(resumeCards, art);
        resumeS.box.setVisibility(resumeCards.isEmpty() ? View.GONE : View.VISIBLE);
        noteShown();
    }

    /** One Continue watching title's backdrop and genre, read after its card showed. */
    void art(String key, Pick p) {
        if (key != null && p != null) watching.art(key, p);
    }

    /** Live now's channels (none: the row hidden). */
    void live(List<LiveNow> list) {
        List<LiveNow> l = list == null ? new ArrayList<>() : list;
        anyLive = !l.isEmpty();
        live.set(l);
        liveS.box.setVisibility(anyLive ? View.VISIBLE : View.GONE);
        noteShown();
    }

    /** Coming up's games (none: the row hidden; the poster look shows a game once its poster can be drawn or is kept). */
    void comingUp(List<com.gathin.broadcast.ComingUp.Panel> panels) {
        coming.setLook(com.gathin.tvhomephone.sports.ComingUpPhone.look(c));
        coming.setPanels(panels);
        comingBox.setVisibility(coming.panels().isEmpty() ? View.GONE : View.VISIBLE);
    }

    /** My list's titles (none: the row hidden). */
    void favourites(List<Pick> list) {
        List<Pick> l = list == null ? new ArrayList<>() : list;
        mine.set(l);
        listS.box.setVisibility(l.isEmpty() ? View.GONE : View.VISIBLE);
    }

    /** BBC News's and BBC Sport's headlines, by turns (none: the row hidden). */
    void news(Headlines.Read r) {
        List<Object[]> s = stories(r, 10);
        stories.set(s);
        newsS.box.setVisibility(s.isEmpty() ? View.GONE : View.VISIBLE);
    }

    /** The note to add a playlist: only with no playlist and nothing else to show for films, TV or channels. */
    private void noteShown() {
        boolean none = feed != null && Feed.NO_PLAYLIST.equals(feed.note) && !anyLive;
        note.setVisibility(none ? View.VISIBLE : View.GONE);
        boolean spotShown = spotAdapter.items == null || !spotAdapter.items.isEmpty();
        spot.setVisibility(spotShown ? View.VISIBLE : View.GONE);
        dots.setVisibility(spotShown ? View.VISIBLE : View.GONE);
    }

    // ---- pure: what goes where --------------------------------------------------------------------------------------

    private static String key(Pick p) {
        return (p.tv ? "tv:" : "mv:") + (p.id > 0 ? String.valueOf(p.id) : p.title.toLowerCase(Locale.ROOT));
    }

    /** Pure: the spotlight's cards: the picks chosen to lead, then the other picks that have a backdrop; at most max. */
    static List<Pick> spotlight(Feed.Result r, int max) {
        List<Pick> out = new ArrayList<>();
        if (r == null) return out;
        Set<String> once = new HashSet<>();
        List<Pick> all = new ArrayList<>(r.hero);
        for (Feed.Row row : new Feed.Row[]{r.films, r.shows, r.fresh}) if (row != null) all.addAll(row.picks);
        for (Pick p : all) {
            if (out.size() >= max) break;
            if (p == null || p.backdrop == null || p.backdrop.isEmpty() || !once.add(key(p))) continue;
            out.add(p);
        }
        return out;
    }

    /** Pure: Recommended for you: the films and TV picked, by turns, less those in the spotlight (unless that leaves none). */
    static List<Pick> recommended(Feed.Result r, List<Pick> lead) {
        List<Pick> all = new ArrayList<>();
        if (r == null) return all;
        List<Pick> f = r.films == null ? new ArrayList<>() : r.films.picks, s = r.shows == null ? new ArrayList<>() : r.shows.picks;
        Set<String> once = new HashSet<>();
        for (int i = 0; i < Math.max(f.size(), s.size()); i++) {
            if (i < f.size() && once.add(key(f.get(i)))) all.add(f.get(i));
            if (i < s.size() && once.add(key(s.get(i)))) all.add(s.get(i));
        }
        Set<String> led = new HashSet<>();
        if (lead != null) for (Pick p : lead) led.add(key(p));
        List<Pick> out = new ArrayList<>();
        for (Pick p : all) if (!led.contains(key(p))) out.add(p);
        return out.isEmpty() ? all : out;
    }

    /** Pure: the spotlight's pills from what is known of a title: its age rating, its picture (HD, 4K), HDR, Atmos. */
    static List<String> pills(Pick p) {
        List<String> out = new ArrayList<>();
        if (p.cert != null && !p.cert.trim().isEmpty()) out.add(p.cert.trim());
        String pic = SourceQuality.picture(p.quality);
        if ("4K".equals(pic)) out.add("4K");
        else if (!pic.isEmpty()) out.add("HD");
        String hdr = SourceQuality.hdr(p.quality);
        if (!hdr.isEmpty()) out.add(SourceQuality.dolbyVision(p.quality) ? "DV" : "HDR");
        if (SourceQuality.atmos(p.quality)) out.add("ATMOS");
        return out;
    }

    /** Pure: TMDB's score as a percentage (7.8 is 78), or -1 when it has none. */
    static int score(Pick p) {
        return p == null || p.vote < 1 ? -1 : (int) Math.round(p.vote * 10);
    }

    /** Pure: the line over a title: its genre, year and length or seasons ("Thriller · 2024 · 2h 10m"). */
    static String genreLine(Pick p) {
        StringBuilder b = new StringBuilder();
        for (String s : new String[]{p.genre, p.year, p.length}) {
            if (s == null || s.isEmpty()) continue;
            if (b.length() > 0) b.append("  ·  ");
            b.append(s);
        }
        return b.toString();
    }

    /** Pure: the headlines, BBC News's and BBC Sport's by turns, each with its source's name; at most max. */
    static List<Object[]> stories(Headlines.Read r, int max) {
        List<Object[]> out = new ArrayList<>();
        if (r == null) return out;
        List<Story> n = r.feeds.size() > 0 ? r.feeds.get(0) : new ArrayList<>(), s = r.feeds.size() > 1 ? r.feeds.get(1) : new ArrayList<>();
        for (int i = 0; out.size() < max && (i < n.size() || i < s.size()); i++) {
            if (i < n.size()) out.add(new Object[]{n.get(i), "BBC News"});
            if (i < s.size() && out.size() < max) out.add(new Object[]{s.get(i), "BBC Sport"});
        }
        return out;
    }

    // ---- the spotlight ------------------------------------------------------------------------------------------------

    /** Each card's scale and light by how far it is from the middle, and the dots where the carousel is. */
    private void follow() {
        int n = spotAdapter.items == null ? 0 : spotAdapter.items.size();
        float mid = spot.getWidth() / 2f, step = spotW + 2f * spotM;
        if (spot.getWidth() == 0) return;
        float nearest = Float.MAX_VALUE, at = 0;
        for (int i = 0; i < spot.getChildCount(); i++) {
            View v = spot.getChildAt(i);
            float centre = (v.getLeft() + v.getRight()) / 2f, d = (centre - mid) / step, k = Math.min(1f, Math.abs(d));
            float s = 1f - 0.06f * k;
            // A neighbour shrinks towards the middle card, so its edge still peeks in at the side.
            v.setPivotX(d > 0 ? 0f : v.getWidth());
            v.setPivotY(v.getHeight() / 2f);
            v.setScaleX(s);
            v.setScaleY(s);
            v.setAlpha(1f - 0.45f * k);
            if (v.getForeground() != null) v.getForeground().setAlpha(Math.round(255 * (1f - k)));
            int pos = spot.getChildAdapterPosition(v);
            if (pos != RecyclerView.NO_POSITION && Math.abs(d) < nearest) {
                nearest = Math.abs(d);
                at = pos - d;
            }
        }
        if (n > 0) dots.set(n, ((at % n) + n) % n);
        else dots.set(0, 0);
    }

    /** A spotlight card: its backdrop, a dark fade at its foot, the genre line, the title, the pills and the score ring. */
    final class SpotHolder extends RecyclerView.ViewHolder {
        final FrameLayout card;
        final ImageView picture;
        final TextView genre, title;
        final LinearLayout pills, rings;
        final Graphite.Ring ring;
        final View ringView;
        final GradientDrawable rim;

        SpotHolder() {
            super(new FrameLayout(c));
            card = (FrameLayout) itemView;
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(spotW, spotH);
            lp.leftMargin = lp.rightMargin = spotM;
            card.setLayoutParams(lp);
            Glass.round(card, dp(22));
            rim = Graphite.rim(c, 22);
            card.setForeground(rim);
            picture = new ImageView(c);
            picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
            picture.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            card.addView(picture, new FrameLayout.LayoutParams(-1, -1));
            View scrim = new View(c);
            scrim.setBackground(rounded(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{0x00000000, 0x00000000, 0x660E0C14, 0xE60E0C14}), 22));
            card.addView(scrim, new FrameLayout.LayoutParams(-1, -1));
            LinearLayout words = column();
            int in = dp(16);
            words.setPadding(in, 0, in, in);
            genre = text(12, 0xC8FFFFFF, Type.inter(c), 1);
            words.addView(genre);
            title = text(24, Graphite.TEXT, Type.outfit(c, 600), 2);
            title.setShadowLayer(dp(8), 0, dp(1), 0x99000000);
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-1, -2);
            tp.topMargin = dp(4);
            words.addView(title, tp);
            pills = new LinearLayout(c);
            pills.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(-2, dp(22));
            pp.topMargin = dp(10);
            words.addView(pills, pp);
            card.addView(words, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
            rings = new LinearLayout(c);
            ring = new Graphite.Ring(c, 40);
            ringView = new View(c);
            ringView.setBackground(ring);
            rings.addView(ringView, new LinearLayout.LayoutParams(dp(40), dp(40)));
            FrameLayout.LayoutParams rp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
            rp.topMargin = rp.rightMargin = dp(12);
            card.addView(rings, rp);
        }

        void loading() {
            Rows.clear(picture);
            card.setBackground(new Art.Shimmer(dp(22)));
            card.setForeground(null);
            genre.setText("");
            title.setText("");
            pills.removeAllViews();
            rings.setVisibility(View.GONE);
            card.setOnClickListener(null);
            card.setClickable(false);
            card.setContentDescription(null);
        }

        void bind(Pick p) {
            card.setBackground(Glass.placeholder(p.title, dp(22)));
            if (card.getForeground() == null) card.setForeground(rim);
            Rows.load(picture, p.backdrop, spotW, spotH);
            String g = genreLine(p);
            genre.setText(g);
            genre.setVisibility(g.isEmpty() ? View.GONE : View.VISIBLE);
            title.setText(p.title);
            pills.removeAllViews();
            List<String> ps = pills(p);
            for (int i = 0; i < ps.size(); i++) {
                TextView t = text(11, Graphite.TEXT, Type.interSemi(c), 1);
                t.setText(ps.get(i));
                t.setGravity(Gravity.CENTER);
                t.setPadding(dp(8), 0, dp(8), 0);
                t.setBackground(Graphite.pill(c));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -1);
                if (i > 0) lp.leftMargin = dp(6);
                pills.addView(t, lp);
            }
            pills.setVisibility(ps.isEmpty() ? View.GONE : View.VISIBLE);
            int s = score(p);
            rings.setVisibility(s < 0 ? View.GONE : View.VISIBLE);
            if (s >= 0) ring.set(s);
            StringBuilder said = new StringBuilder(p.title);
            if (!g.isEmpty()) said.append(", ").append(g);
            for (String x : ps) said.append(", ").append(x);
            if (s >= 0) said.append(", rated ").append(s).append(" percent");
            card.setContentDescription(said.toString());
            card.setOnClickListener(v -> host.open(p));
        }
    }

    /** The spotlight's cards, round and round: with two or more it holds LOOPS rounds (card p is p modulo their number). */
    final class Spot extends RecyclerView.Adapter<SpotHolder> {
        /** Null while the picks are still coming: three shimmer cards. */
        List<Pick> items;

        void set(List<Pick> list) {
            String was = sig(items), now = sig(list);
            int had = items == null ? -1 : items.size();
            items = list == null ? null : new ArrayList<>(list);
            if (was.equals(now) && list != null) return;
            notifyDataSetChanged();
            int n = items == null ? 0 : items.size();
            // A new number of cards: the middle round's first, so it can be swiped either way.
            if (n != had && spot.getLayoutManager() instanceof LinearLayoutManager) {
                ((LinearLayoutManager) spot.getLayoutManager()).scrollToPositionWithOffset(n >= 2 ? (LOOPS / 2) * n : 0, 0);
            }
            noteShown();
            spot.post(NewHomeScreen.this::follow);
        }

        private String sig(List<Pick> l) {
            if (l == null) return "null";
            StringBuilder b = new StringBuilder();
            for (Pick p : l) b.append(key(p)).append(p.backdrop).append(p.quality).append(';');
            return b.toString();
        }

        @Override public int getItemCount() {
            if (items == null) return 3;
            return items.size() < 2 ? items.size() : items.size() * LOOPS;
        }

        @NonNull @Override public SpotHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            return new SpotHolder();
        }

        @Override public void onBindViewHolder(@NonNull SpotHolder h, int i) {
            if (items == null) h.loading();
            else h.bind(items.get(i % items.size()));
        }
    }

    // ---- Continue watching and the headlines: wide cards ------------------------------------------------------------

    /** A wide card: its picture, a soft violet shade from the left, a small line, the title, the time left and a bar. */
    final class WideHolder extends RecyclerView.ViewHolder {
        final FrameLayout card;
        final ImageView picture;
        final TextView kicker, title, left;
        final Graphite.Progress bar;
        final View shade;
        final LinearLayout row;
        /** A portrait picture's width at the card's side (2:3, the card's height). */
        final int sideW = wideH * 2 / 3;

        WideHolder() {
            super(new FrameLayout(c));
            card = (FrameLayout) itemView;
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(wideW, wideH);
            lp.rightMargin = dp(GAP);
            card.setLayoutParams(lp);
            Glass.round(card, dp(16));
            picture = new ImageView(c);
            picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
            picture.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            card.addView(picture, new FrameLayout.LayoutParams(-1, -1));
            shade = new View(c);
            shade.setBackground(rounded(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                    new int[]{0xD9282246, 0x66282246, 0x00000000}), 16));
            card.addView(shade, new FrameLayout.LayoutParams(-1, -1));
            View foot = new View(c);
            GradientDrawable fg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x00000000, 0xB30E0C14});
            float r16 = dp(16);
            fg.setCornerRadii(new float[]{0, 0, 0, 0, r16, r16, r16, r16});
            foot.setBackground(fg);
            card.addView(foot, new FrameLayout.LayoutParams(-1, wideH / 2, Gravity.BOTTOM));
            row = new LinearLayout(c);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.BOTTOM);
            LinearLayout words = column();
            kicker = text(10, 0xBFFFFFFF, Type.inter(c), 1);
            words.addView(kicker);
            title = text(15, Graphite.TEXT, Type.outfit(c, 600), 2);
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-1, -2);
            tp.topMargin = dp(2);
            words.addView(title, tp);
            row.addView(words, new LinearLayout.LayoutParams(0, -2, 1f));
            left = text(10, 0xC8FFFFFF, Type.inter(c), 1);
            LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(-2, -2);
            ll.leftMargin = dp(8);
            ll.bottomMargin = dp(1);
            row.addView(left, ll);
            FrameLayout.LayoutParams rp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
            rp.setMargins(dp(12), 0, dp(10), dp(13));
            card.addView(row, rp);
            bar = new Graphite.Progress(c, false);
            card.addView(bar, new FrameLayout.LayoutParams(-1, dp(3), Gravity.BOTTOM));
        }

        /**
         * The card's picture: a landscape one (wide: known to be, a TMDB backdrop) across the whole card; any other read
         * first to see its shape, and a portrait one (a poster) kept whole at the card's left on a dark fill, the words
         * beside it, so the card stays landscape and nothing tall is cropped into it.
         */
        void show(String image, boolean wide, String seed, String line, String name, String right, float progress) {
            portrait(false, seed);
            picture.setTag(R.id.home_picture, null);
            if (image == null || image.isEmpty() || wide) Rows.load(picture, image, wideW, wideH);
            else probe(picture, image, sideW, wideH, tall -> {
                portrait(tall, seed);
                if (!tall) Rows.load(picture, image, wideW, wideH);
            });
            kicker.setText(line == null ? "" : line);
            kicker.setVisibility(line == null || line.isEmpty() ? View.GONE : View.VISIBLE);
            title.setText(name);
            left.setText(right == null ? "" : right);
            left.setVisibility(right == null || right.isEmpty() ? View.GONE : View.VISIBLE);
            bar.set(progress);
        }

        void portrait(boolean on, String seed) {
            FrameLayout.LayoutParams pl = (FrameLayout.LayoutParams) picture.getLayoutParams();
            int w = on ? sideW : -1;
            if (pl.width != w) {
                pl.width = w;
                pl.gravity = Gravity.START;
                picture.setLayoutParams(pl);
            }
            if (on) Glass.round(picture, dp(16));
            else picture.setClipToOutline(false);
            shade.setVisibility(on ? View.GONE : View.VISIBLE);
            card.setBackground(on ? rounded(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                    new int[]{0xFF2C2842, 0xFF1D1C27}), 16) : Glass.placeholder(seed, dp(16)));
            FrameLayout.LayoutParams rp = (FrameLayout.LayoutParams) row.getLayoutParams();
            int l = on ? sideW + dp(12) : dp(12);
            if (rp.leftMargin != l) {
                rp.leftMargin = l;
                row.setLayoutParams(rp);
            }
        }
    }

    interface Shape {
        void tall(boolean tall);
    }

    /**
     * Reads a picture of unknown shape whole into v (fitted inside w by h) and says whether it is portrait; a landscape
     * one is left to the caller to read again cropped to its place. Only the last picture asked for a view answers.
     */
    static void probe(ImageView v, String url, int w, int h, Shape shape) {
        v.setTag(R.id.home_picture, url);
        try {
            Glide.with(v).load(url).override(w, h).fitCenter().format(DecodeFormat.PREFER_RGB_565)
                    .listener(new com.bumptech.glide.request.RequestListener<android.graphics.drawable.Drawable>() {
                        @Override public boolean onLoadFailed(com.bumptech.glide.load.engine.GlideException e, Object model,
                                                              @NonNull com.bumptech.glide.request.target.Target<android.graphics.drawable.Drawable> t, boolean first) {
                            return false;
                        }

                        @Override public boolean onResourceReady(@NonNull android.graphics.drawable.Drawable d, @NonNull Object model,
                                                                 com.bumptech.glide.request.target.Target<android.graphics.drawable.Drawable> t,
                                                                 @NonNull com.bumptech.glide.load.DataSource source, boolean first) {
                            if (!url.equals(v.getTag(R.id.home_picture))) return true;
                            boolean tall = d.getIntrinsicHeight() > d.getIntrinsicWidth() * 0.9f;
                            // Told after Glide's callback (a load can't be started inside it), if still the one asked for.
                            v.post(() -> {
                                if (url.equals(v.getTag(R.id.home_picture))) shape.tall(tall);
                            });
                            // Portrait: shown as read; landscape: the caller reads it again cropped to fill.
                            return !tall;
                        }
                    }).into(v);
        } catch (RuntimeException ignored) {
            // the screen went away
        }
    }

    /**
     * Continue watching's card, after the family's second reference: the landscape backdrop filling a rounded card under
     * a faint light rim, darkened towards its lower left; there the title's logo (TMDB's, when known) or its name in
     * widely spaced capitals, and under it a small play mark, a short thin line of how far in (white on a dim track)
     * and the time left in plain words ("2hrs 29mins"). A title with only a portrait poster keeps it whole at the
     * card's left on a dark fill, the words beside it, so the card stays landscape.
     */
    final class ResumeHolder extends RecyclerView.ViewHolder {
        final FrameLayout card;
        final ImageView picture, logo;
        final TextView name, time;
        final Graphite.Line line;
        final View shade;
        final LinearLayout foot;
        final int sideW = resumeH * 2 / 3;

        ResumeHolder() {
            super(new FrameLayout(c));
            card = (FrameLayout) itemView;
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(resumeW, resumeH);
            lp.rightMargin = dp(GAP);
            card.setLayoutParams(lp);
            Glass.round(card, dp(18));
            picture = new ImageView(c);
            picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
            picture.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            card.addView(picture, new FrameLayout.LayoutParams(-1, -1));
            shade = new View(c);
            shade.setBackground(rounded(new GradientDrawable(GradientDrawable.Orientation.BL_TR,
                    new int[]{0xE6000000, 0x73000000, 0x14000000}), 18));
            card.addView(shade, new FrameLayout.LayoutParams(-1, -1));
            foot = column();
            logo = new ImageView(c);
            logo.setScaleType(ImageView.ScaleType.FIT_START);
            logo.setAdjustViewBounds(true);
            logo.setMaxHeight(dp(30));
            logo.setMaxWidth(dp(140));
            logo.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            foot.addView(logo, new LinearLayout.LayoutParams(-2, -2));
            name = text(13, Graphite.TEXT, Type.outfit(c, 600), 1);
            name.setLetterSpacing(0.3f);
            name.setShadowLayer(dp(4), 0, 0, 0x99000000);
            foot.addView(name, new LinearLayout.LayoutParams(-1, -2));
            LinearLayout row = new LinearLayout(c);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            ImageView play = new ImageView(c);
            play.setImageDrawable(new Icons(c, Icons.PLAY, Graphite.TEXT));
            play.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            row.addView(play, new LinearLayout.LayoutParams(dp(14), dp(14)));
            line = new Graphite.Line(c);
            LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(dp(40), dp(8));
            ll.leftMargin = dp(8);
            ll.rightMargin = dp(10);
            row.addView(line, ll);
            time = text(12, Graphite.TEXT, Type.inter(c), 1);
            row.addView(time, new LinearLayout.LayoutParams(0, -2, 1f));
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2);
            rp.topMargin = dp(7);
            foot.addView(row, rp);
            FrameLayout.LayoutParams fp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
            fp.setMargins(dp(14), 0, dp(12), dp(12));
            card.addView(foot, fp);
            GradientDrawable edge = new GradientDrawable();
            edge.setColor(0);
            edge.setCornerRadius(dp(18));
            edge.setStroke(Math.max(1, dp(0.75f)), 0x2EFFFFFF);
            card.setForeground(edge);
        }

        void bind(Resume.Card k, Pick a) {
            String tvBackdrop = k.tvTitle != null && k.tvTitle.backdrop != null && !k.tvTitle.backdrop.isEmpty() ? k.tvTitle.backdrop : null;
            String backdrop = a != null && a.backdrop != null ? a.backdrop : tvBackdrop;
            String image = backdrop != null ? backdrop : k.poster;
            portrait(false, k.title);
            picture.setTag(R.id.home_picture, null);
            if (image == null || image.isEmpty() || backdrop != null) Rows.load(picture, image, resumeW, resumeH);
            else probe(picture, image, sideW, resumeH, tall -> {
                portrait(tall, k.title);
                if (!tall) Rows.load(picture, image, resumeW, resumeH);
            });
            // The title's logo when TMDB's is known (read once when it isn't yet), else its name in spaced capitals.
            String key = k.key();
            card.setTag(key);
            String known = a != null && a.logo != null ? a.logo : k.tmdb > 0 ? com.gathin.tvhomephone.watch.Logos.known(k.tv, k.tmdb) : null;
            showLogo(known, k.title);
            if (known == null && k.tmdb > 0) com.gathin.tvhomephone.watch.Logos.ask(c, k.tv, k.tmdb, url -> {
                if (key.equals(card.getTag())) showLogo(url, k.title);
            });
            line.set(Math.max(0f, k.progress));
            line.setVisibility(k.progress < 0 ? View.GONE : View.VISIBLE);
            String left = plainLeft(k.line);
            if (left.isEmpty() && k.tvTitle != null) left = "On your TV";
            time.setText(left);
            card.setContentDescription("Resume " + k.title + (left.isEmpty() ? "" : ", " + left)
                    + (k.origin.isEmpty() ? "" : ", started on your TV"));
            card.setOnClickListener(v -> host.resume(k));
            card.setOnLongClickListener(k.entry == null ? null : v -> {
                host.forget(k);
                return true;
            });
        }

        private void showLogo(String url, String title) {
            boolean has = url != null && !url.isEmpty();
            logo.setVisibility(has ? View.VISIBLE : View.GONE);
            name.setVisibility(has ? View.GONE : View.VISIBLE);
            name.setText(title.toUpperCase(Locale.UK));
            if (has) NewHomeScreen.logo(logo, url, dp(140), dp(30));
            else Rows.clear(logo);
        }

        void portrait(boolean on, String seed) {
            FrameLayout.LayoutParams pl = (FrameLayout.LayoutParams) picture.getLayoutParams();
            int w = on ? sideW : -1;
            if (pl.width != w) {
                pl.width = w;
                pl.gravity = Gravity.START;
                picture.setLayoutParams(pl);
            }
            if (on) Glass.round(picture, dp(18));
            else picture.setClipToOutline(false);
            shade.setVisibility(on ? View.GONE : View.VISIBLE);
            card.setBackground(on ? rounded(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                    new int[]{0xFF2C2842, 0xFF1D1C27}), 18) : Glass.placeholder(seed, dp(18)));
            FrameLayout.LayoutParams fp = (FrameLayout.LayoutParams) foot.getLayoutParams();
            int l = on ? sideW + dp(12) : dp(14);
            if (fp.leftMargin != l) {
                fp.leftMargin = l;
                foot.setLayoutParams(fp);
            }
        }
    }

    /** Continue watching: each card over its backdrop when read (its poster until then), how far in and the time left. */
    final class Wide extends RecyclerView.Adapter<ResumeHolder> {
        private final List<Resume.Card> items = new ArrayList<>();
        private final Map<String, Pick> art = new HashMap<>();

        void set(List<Resume.Card> cards, Map<String, Pick> arts) {
            items.clear();
            if (cards != null) items.addAll(cards);
            art.clear();
            if (arts != null) art.putAll(arts);
            notifyDataSetChanged();
        }

        void art(String key, Pick p) {
            art.put(key, p);
            for (int i = 0; i < items.size(); i++) if (items.get(i).key().equals(key)) notifyItemChanged(i);
        }

        @Override public int getItemCount() {
            return items.size();
        }

        @NonNull @Override public ResumeHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            return new ResumeHolder();
        }

        @Override public void onBindViewHolder(@NonNull ResumeHolder h, int i) {
            Resume.Card k = items.get(i);
            h.bind(k, art.get(k.key()));
        }
    }

    private static final java.util.regex.Pattern LEFT = java.util.regex.Pattern.compile("(?:(\\d+)h\\s*)?(\\d+)m left");

    /**
     * Pure: Continue watching's line in plain words: "S2 E4 · 1h 05m left" gives "S2 E4 · 1hr 5mins", "2h 29m left"
     * "2hrs 29mins"; a line with no time left ("Next: S1 E7") as it is.
     */
    static String plainLeft(String line) {
        if (line == null) return "";
        java.util.regex.Matcher m = LEFT.matcher(line);
        if (!m.find()) return line.trim();
        int h = m.group(1) == null ? 0 : Integer.parseInt(m.group(1)), min = Integer.parseInt(m.group(2));
        StringBuilder b = new StringBuilder();
        if (h > 0) b.append(h).append(h == 1 ? "hr" : "hrs");
        if (min > 0 || h == 0) {
            if (b.length() > 0) b.append(' ');
            b.append(min).append(min == 1 ? "min" : "mins");
        }
        String before = line.substring(0, m.start()).trim();
        if (before.endsWith("·")) before = before.substring(0, before.length() - 1).trim();
        return before.isEmpty() ? b.toString() : before + "  ·  " + b;
    }

    /** Pure: the time-left part of Continue watching's line ("S2 E4 · 32m left" gives "32m left"), else the line. */
    static String timeLeft(String line) {
        if (line == null) return "";
        int dot = line.lastIndexOf('·');
        String tail = dot >= 0 ? line.substring(dot + 1).trim() : line.trim();
        return tail.endsWith("left") || dot < 0 ? tail : line.trim();
    }

    /** The headlines as wide cards: the story's picture, its source and how long ago, the headline. */
    final class Stories extends RecyclerView.Adapter<WideHolder> {
        private final List<Object[]> items = new ArrayList<>();

        void set(List<Object[]> list) {
            items.clear();
            items.addAll(list);
            notifyDataSetChanged();
        }

        @Override public int getItemCount() {
            return items.size();
        }

        @NonNull @Override public WideHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            WideHolder h = new WideHolder();
            h.title.setTextSize(14);
            h.title.setTypeface(Type.interSemi(c));
            return h;
        }

        @Override public void onBindViewHolder(@NonNull WideHolder h, int i) {
            Story s = (Story) items.get(i)[0];
            String source = (String) items.get(i)[1];
            String ago = Headlines.ago(s.at, System.currentTimeMillis());
            String line = source + (ago.isEmpty() ? "" : "  ·  " + ago);
            h.show(s.picture.isEmpty() ? null : s.picture, true, s.title, line, s.title, "", -1);
            h.card.setContentDescription(s.title + ", " + line);
            h.card.setOnClickListener(v -> host.story(s));
            h.card.setOnLongClickListener(null);
        }
    }

    // ---- Live now -----------------------------------------------------------------------------------------------------

    /** A Live now card: the programme's picture (or the channel's logo), the number and channel, now, next and a bar. */
    final class LiveHolder extends RecyclerView.ViewHolder {
        final LinearLayout card;
        final FrameLayout thumb;
        final ImageView picture;
        final TextView number, channel, now, next;
        final Graphite.Progress bar;
        final int thumbW, thumbH;

        LiveHolder() {
            super(new LinearLayout(c));
            card = (LinearLayout) itemView;
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(liveW, liveH);
            lp.rightMargin = dp(GAP);
            card.setLayoutParams(lp);
            card.setBackground(Graphite.surface(c, 16));
            int in = dp(8);
            card.setPadding(in, in, dp(12), in);
            thumbH = liveH - 2 * in;
            thumbW = Math.round(thumbH * 1.2f);
            thumb = new FrameLayout(c);
            Glass.round(thumb, dp(10));
            picture = new ImageView(c);
            picture.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            thumb.addView(picture, new FrameLayout.LayoutParams(-1, -1));
            card.addView(thumb, new LinearLayout.LayoutParams(thumbW, thumbH));
            LinearLayout words = column();
            LinearLayout top = new LinearLayout(c);
            top.setOrientation(LinearLayout.HORIZONTAL);
            top.setGravity(Gravity.CENTER_VERTICAL);
            number = text(10, Graphite.TEXT, Type.outfit(c, 700), 1);
            number.setGravity(Gravity.CENTER);
            number.setPadding(dp(5), 0, dp(5), 0);
            number.setMinWidth(dp(18));
            number.setBackground(Art.round(Graphite.VIOLET_DEEP, dp(4)));
            top.addView(number, new LinearLayout.LayoutParams(-2, dp(16)));
            channel = text(11, Graphite.MUTED, Type.interSemi(c), 1);
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, -2, 1f);
            cp.leftMargin = dp(6);
            top.addView(channel, cp);
            words.addView(top, new LinearLayout.LayoutParams(-1, -2));
            now = text(13, Graphite.TEXT, Type.interSemi(c), 1);
            LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(-1, -2);
            wp.topMargin = dp(4);
            words.addView(now, wp);
            next = text(10, 0x8CFFFFFF, Type.inter(c), 1);
            LinearLayout.LayoutParams xp = new LinearLayout.LayoutParams(-1, -2);
            xp.topMargin = dp(2);
            words.addView(next, xp);
            bar = new Graphite.Progress(c, true);
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, dp(3));
            bp.topMargin = dp(6);
            words.addView(bar, bp);
            LinearLayout.LayoutParams ww = new LinearLayout.LayoutParams(0, -2, 1f);
            ww.leftMargin = dp(10);
            card.addView(words, ww);
        }

        void thumbWidth(int w) {
            ViewGroup.LayoutParams lp = thumb.getLayoutParams();
            if (lp.width == w) return;
            lp.width = w;
            thumb.setLayoutParams(lp);
        }

        void bind(LiveNow l) {
            boolean pic = !l.picture.isEmpty();
            thumb.setBackground(pic ? Glass.placeholder(l.channel, dp(10)) : Art.round(0xFF2A2B34, dp(10)));
            thumbWidth(thumbW);
            picture.setTag(R.id.home_picture, null);
            if (pic) {
                picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
                picture.setPadding(0, 0, 0, 0);
                // A guide's picture may be a poster: kept whole in a narrower tile rather than cropped into the wide one.
                probe(picture, l.picture, thumbW, thumbH, tall -> {
                    if (tall) thumbWidth(thumbH * 2 / 3);
                    else Rows.load(picture, l.picture, thumbW, thumbH);
                });
            } else {
                picture.setScaleType(ImageView.ScaleType.FIT_CENTER);
                int p = dp(9);
                picture.setPadding(p, p, p, p);
                logo(picture, l.logo, thumbW, thumbH);
            }
            number.setText(l.number > 0 ? String.valueOf(l.number) : "•");
            channel.setText(l.channel);
            boolean known = !l.now.isEmpty();
            now.setText(known ? l.now : "Live now");
            next.setText(l.next);
            next.setVisibility(l.next.isEmpty() ? View.GONE : View.VISIBLE);
            bar.set(known ? l.progress : -1);
            card.setContentDescription(l.channel + (l.number > 0 ? ", channel " + l.number : "") + (known ? ", now " + l.now : "")
                    + (l.next.isEmpty() ? "" : ", " + l.next));
            card.setOnClickListener(v -> host.tune(l));
        }
    }

    /** Live now's channels. */
    final class Live extends RecyclerView.Adapter<LiveHolder> {
        private final List<LiveNow> items = new ArrayList<>();

        void set(List<LiveNow> list) {
            items.clear();
            items.addAll(list);
            notifyDataSetChanged();
        }

        @Override public int getItemCount() {
            return items.size();
        }

        @NonNull @Override public LiveHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            return new LiveHolder();
        }

        @Override public void onBindViewHolder(@NonNull LiveHolder h, int i) {
            h.bind(items.get(i));
        }
    }

    /** A channel's logo whole on its tile, read at the size shown. */
    static void logo(ImageView v, String url, int w, int h) {
        if (url == null || url.isEmpty()) {
            Rows.clear(v);
            return;
        }
        try {
            Glide.with(v).load(url).override(w, h).fitCenter().format(DecodeFormat.PREFER_ARGB_8888)
                    .transition(DrawableTransitionOptions.withCrossFade(180)).into(v);
        } catch (RuntimeException ignored) {
            // the screen went away
        }
    }

    // ---- posters ------------------------------------------------------------------------------------------------------

    /** A poster: the picture whole, the title over its own colours when it has none. */
    final class PosterHolder extends RecyclerView.ViewHolder {
        final FrameLayout card;
        final ImageView picture;
        final TextView title;

        PosterHolder() {
            super(new FrameLayout(c));
            card = (FrameLayout) itemView;
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(posterW, posterH);
            lp.rightMargin = dp(GAP);
            card.setLayoutParams(lp);
            Glass.round(card, dp(14));
            picture = new ImageView(c);
            picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
            picture.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            card.addView(picture, new FrameLayout.LayoutParams(-1, -1));
            title = text(14, Graphite.TEXT, Type.outfit(c, 600), 4);
            title.setGravity(Gravity.CENTER);
            title.setEllipsize(TextUtils.TruncateAt.END);
            int in = dp(10);
            title.setPadding(in, in, in, in);
            card.addView(title, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
        }

        void loading() {
            Rows.clear(picture);
            card.setBackground(new Art.Shimmer(dp(14)));
            title.setText("");
            card.setOnClickListener(null);
            card.setClickable(false);
            card.setContentDescription(null);
        }

        void bind(Pick p) {
            card.setBackground(Glass.placeholder(p.title, dp(14)));
            boolean has = p.poster != null && !p.poster.isEmpty();
            Rows.load(picture, has ? p.poster : null, posterW, posterH);
            title.setText(has ? "" : p.title);
            card.setContentDescription(Rows.spoken(p));
            card.setOnClickListener(v -> host.open(p));
        }
    }

    /** A row of posters; null while it loads (shimmer, for Recommended only). */
    final class Posters extends RecyclerView.Adapter<PosterHolder> {
        private List<Pick> items;

        Posters(boolean shimmer) {
            items = shimmer ? null : new ArrayList<>();
        }

        void set(List<Pick> list) {
            items = list == null ? null : new ArrayList<>(list);
            notifyDataSetChanged();
        }

        @Override public int getItemCount() {
            return items == null ? Rows.LOADING : items.size();
        }

        @NonNull @Override public PosterHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            return new PosterHolder();
        }

        @Override public void onBindViewHolder(@NonNull PosterHolder h, int i) {
            if (items == null) h.loading();
            else h.bind(items.get(i));
        }
    }
}
