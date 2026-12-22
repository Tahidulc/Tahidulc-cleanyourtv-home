package com.gathin.tvhomephone.live;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.gathin.tvhomephone.App;
import com.gathin.tvhomephone.MainActivity;
import com.gathin.tvhomephone.R;
import com.gathin.tvhomephone.glass.Glass;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.snackbar.Snackbar;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.TimeZone;

/**
 * Live TV as a TV guide: the family's own playlist as a grid of channels down and half hours across, with a red line at
 * now. Along the top two floating pills (TopPills): the playlist's mark and name (a tap picks the playlist), then History
 * (Recently watched), search (channels and programmes), the guide or list view, Cast, and More (the channels' count, Back
 * to now, Manage favourites, Hidden channels, Refresh); then "Your channels" (the favourites' logos: tap one to
 * watch). The categories are down the side (CategoryPanel): a button at the guide's top left, with their glyph and the
 * one showing, slides them in from the left over a scrim (Favourites first, chosen when there are any, then All, Recent,
 * Sport: SportGuide, today's games on the family's channels in place of the grid, and the playlist's own, its favourite
 * ones first); on a tablet on its side they can stay docked beside the guide, the button tucking them away and back as
 * it was last left. Above the grid the chosen
 * programme's details. Held upright, all that sits between the top bar and the guide folds away (Fold): a swipe up
 * gives the guide the whole height and a swipe down at its top brings it back. While a channel plays in the guide's
 * picture, the picture stays in sight (Pin): the rest folds away beneath it, then it shrinks to a small preview at the
 * top (a tap there is full screen) and grows again as the guide is scrolled back; with nothing playing it folds away
 * with the rest. Folded, the band with the channel line, the small picture and the categories' row sits on the
 * programme's own picture (PinBackdrop: "the background should be programme background", else the panel's colour),
 * fading into the guide. Folded, a later programme tapped shows its sheet in place of the details.
 * Tap a channel (or a programme that is on) to watch it in the guide's own picture, with sound (Inline): on a phone held
 * upright a 16:9 picture at the top with the guide still there under it, on a tablet held upright beside the details,
 * and on a tablet on its side in the pane beside the grid. Tap it again, its full screen button or swipe up for full
 * screen, which takes the same stream over and gives it back; turning the phone on its side while it plays goes full
 * screen too, and upright again comes back. A phone on its side goes straight to full screen. The tab opens again on the
 * category chosen last, and the channel played last plays again in the guide's picture as it opens (LastWatch: only
 * waiting, paused until tapped, when its picture was closed with ✕). A later programme shows its details and Remind me; the star makes
 * the channel a favourite; a long press opens the channel's menu (favourite, hide, similar channels, its info). The day
 * button at the grid's corner picks the day. The list view is the Now and Next list. The page fills the whole screen:
 * its ground runs up under the status bar and down under the floating tab bar, the guide's rows scrolling on under it.
 * The look is Homefield TV 2.0's 07 made for a finger (TvLook): a deep, softly lit ground (TvGround: the picture playing
 * in the guide, copied small and blurred once every few seconds, or the chosen channel's colour), panels of tinted
 * glass with a bright hairline, buttons and pills of glass (the chosen one white), Inter. Recently watched is the side
 * menu's Recent (CategoryPanel) and nowhere else here: its room went to the picture and the programme's panel.
 */
public class LiveTvFragment extends Fragment {
    private static final String S_GROUP = "group", S_KEY = "key", S_START = "start", S_LEFT = "left", S_UPRIGHT = "upright",
            S_FOLDED = "folded";
    private static final int COMPACT = 0, TOP = 1, SIDE = 2;
    private static final int SEARCH_CHANNELS = 60, SEARCH_PROGRAMMES = 120;

    private final Handler h = new Handler(Looper.getMainLooper());
    private Library lib;
    private Playback pb;
    private int mode;
    private boolean tablet, listView, searching;
    /** Upright phones: the picture is open at the top; turned on its side while it played (so: full screen). */
    private boolean inlineOpen, autoFull;
    /** The phone turned on its side with its rotation locked (watchTurns). */
    private final Turn turn = new Turn();
    private android.view.OrientationEventListener turner;
    /**
     * The header over the guide was folded away before the page was made again (turned round): kept only while the tab
     * is open, carried through a turn on its side, where nothing folds.
     */
    private boolean startFolded;
    /** Made fresh (not turned round): the first start plays the last channel again. */
    private boolean fresh;
    /** The tab has just opened (or come back): the channel played last plays again once the playlist is ready. */
    private boolean autoPlay, started;
    private String group;
    private String selKey;
    /** Opened afresh: the row kept from last time (or the channel played last) is put in sight once, as the channels come. */
    private boolean toPlace;
    private long selStart, restoreLeft = -1;
    private String query = "";
    private int searchSeq;
    private List<String> shownGroups;
    /** The categories' hidden and favourite ones as last drawn (Groups.version). */
    private int shownGroupsVersion = -1;
    private boolean shownFavs, shownRecent;

    private LinearLayout searchBar, stripRow, band, side;
    /** The top bar: the playlist's pill and the pill of icons (TopPills). */
    private TopPills toolbar;
    private EditText search;
    private ImageButton viewButton;
    private RecyclerView strip, list, results;
    private final Strip stripAdapter = new Strip();
    private final Rows listAdapter = new Rows(), resultsAdapter = new Rows();
    /**
     * The categories down the side (CategoryPanel, the family's ask): the bar over the guide with its button at the top
     * left (the categories' glyph and the one showing) and how many channels it has; the panel, sliding in over a scrim,
     * or on a tablet on its side docked beside the guide (dock), tucked away and back with the button, as last left.
     */
    private LinearLayout guideBar;
    private TextView catsButton, catsCount;
    private CategoryPanel cats;
    private List<String[]> catItems = new ArrayList<>();
    private boolean dock, dockedOpen, docking;
    /** Docked: the frame the guide's column (main) and the panel share, and that column, which slides beside it. */
    private FrameLayout stage;
    private View guideColumn;
    private OnBackPressedCallback catsBack;
    private FrameLayout body;
    /** Upright: the picture, Your channels, the categories and the details over the guide, folding away (null on its side). */
    private Fold fold;
    /** Upright: the picture (on a tablet, with the details beside it) over the rest, kept in sight while it plays (Fold). */
    private Pin pin;
    private GuideGrid grid;
    private Details details;
    private Inline inline;
    private View state, favHint;
    /** The playlist's wait as last made (kept while it still loads). */
    private View loadingView;
    /** The Sport choice: today's games on the family's channels, in place of the guide while it is chosen. */
    private SportGuide sport;
    /** On its side: the scrolling details beside the grid. */
    private ScrollView sideScroll;
    /** The room at the page's foot that the tab bar and the navigation bar cover (the keyboard's height while it is up). */
    private int foot;
    private OnBackPressedCallback back;
    /** The deep, softly lit ground behind the whole page (07's backdrop). */
    private TvGround ground;
    /** The guide's picture copied small for the ground, now and then while it plays (off the main thread). */
    private FrameSampler sampler;
    private final Runnable sample = this::sampleGround;
    private static final long SAMPLE_MS = 9_000;

    private final Runnable changed = this::refreshAll;
    private final Runnable runSearch = this::searchNow;
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (grid != null) {
                grid.tick();
                Timeline tl = grid.timeline();
                if (tl != null && System.currentTimeMillis() + 3600_000L > tl.end) timeline(false);
            }
            if (details != null) details.refresh();
            if (inline != null) inline.refresh();
            if (pin != null) pin.refresh();
            if (sport != null && sport.getVisibility() == View.VISIBLE) sport.load();
            listAdapter.notifyItemRangeChanged(0, listAdapter.getItemCount());
            h.postDelayed(this, 60_000);
        }
    };

    @Override public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup parent, Bundle saved) {
        Context c = requireContext();
        lib = Library.get(c);
        pb = Playback.get(c);
        Configuration cfg = getResources().getConfiguration();
        tablet = cfg.smallestScreenWidthDp >= 600;
        boolean land = cfg.screenWidthDp > cfg.screenHeightDp;
        mode = land ? SIDE : tablet ? TOP : COMPACT;
        listView = ui(c).getBoolean("list", false);
        inlineOpen = ui(c).getBoolean("inline", false);
        fresh = saved == null;
        // A fresh visit (the tabs are made anew each time): the category chosen last time, checked once the playlist is in.
        if (saved == null) {
            group = ui(c).getString(LAST_GROUP, null);
            // And the row it was left on, while the same playlist is still the one in use; put in sight once the
            // channels are in (refreshAll).
            selKey = LastWatch.row(ui(c).getString(LAST_KEY, null), ui(c).getString(LAST_PLAYLIST, null), Sources.active(c));
            toPlace = true;
        }
        if (saved != null) {
            group = saved.getString(S_GROUP);
            selKey = saved.getString(S_KEY);
            selStart = saved.getLong(S_START);
            restoreLeft = saved.getLong(S_LEFT, -1);
            startFolded = saved.getBoolean(S_FOLDED, false);
            // A phone turned on its side while its picture played (no one showing it for the moment): full screen.
            autoFull = saved.getBoolean(S_UPRIGHT, false) && mode == SIDE && !tablet && pb.unattended() && pb.live();
        }

        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        // No ground of its own: the deep, softly lit one (TvGround) under it all shows through the glass.
        ground = new TvGround(c);

        buildToolbar(c, root);
        // While casting: "Casting to …" with Stop, under the top bar (it shows and hides itself).
        root.addView(new CastViews.Bar(c), new LinearLayout.LayoutParams(-1, -2));
        // Held upright (phone or tablet), everything between the top bar and the guide folds away (Fold); on its side,
        // the categories over the grid and the pane beside it stay.
        LinearLayout head = null;
        if (mode != SIDE) {
            head = new LinearLayout(c);
            head.setOrientation(LinearLayout.VERTICAL);
        }
        inline = new Inline(c, lib, mode == COMPACT);
        inline.setListener(inlineListener());
        if (mode == COMPACT) {
            // Upright phones: the picture across the top, over the guide, when something has been played; while it
            // plays, kept in sight as the guide scrolls, shrinking to a small preview (Pin).
            pin = new Pin(c, lib, inline, this::unfold);
            pin.setVisibility(View.GONE);
        }
        buildStrip(c);
        if (mode == SIDE) {
            // On its side, Your channels sits in the top bar, leaving the height to the grid.
            toolbar.setMiddle(stripRow);
        }
        // Upright, the order: the picture, the programme's details under it, then Your channels; all of it folds away
        // together (added after the details, below). No Recently watched here (the family, 25 Nov: "get rid of the recently
        // watched on the live tv section. Just keep that for a section in the side menu which it already has. Then use
        // that space for the information panel and preview screen"): it is the side menu's Recent.

        // The categories on the side: the bar at the guide's top (always in sight, the guide, the list or Sport under it)
        // with the button that slides the panel in; docked beside the guide on a tablet on its side with the room.
        guideBar = buildGuideBar(c);
        dock = CategoryPanel.docks(tablet, mode == SIDE, cfg.screenWidthDp, SIDE_TABLET_DP, GUIDE_MIN_DP);
        dockedOpen = dock && ui(c).getBoolean(DOCKED, true);
        cats = new CategoryPanel(c, dock);
        cats.setListener(catsListener());
        if (mode == SIDE) root.addView(guideBar, new LinearLayout.LayoutParams(-1, Ui.dp(c, 52)));

        // P2: pulled down past the top of the list or the guide, the playlist is read again under a tuning dial.
        TuningPull pull = new TuningPull(c);
        pull.setRefresher(new TuningPull.Refresher() {
            @Override public void refresh(java.util.function.IntConsumer done) {
                lib.refresh((n, error) -> done.accept(error == null ? n : -1));
            }

            @Override public int count() {
                return lib.count();
            }
        });
        body = pull;
        Details.Actions actions = actions();
        if (mode == COMPACT) {
            // At most Details.DESC_LINES of the description (the rest a tap away), so the wider picture keeps the guide's room.
            details = new Details(c, lib, true, Details.DESC_LINES);
            // A rounded panel with the programme's picture, in from the edges as the picture above it (Pin.SIDE_DP); at
            // least DETAILS_MIN_DP high, its picture showing.
            details.setMinimumHeight(Ui.dp(c, DETAILS_MIN_DP));
            LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(-1, -2);
            dp.setMargins(Ui.dp(c, Pin.SIDE_DP), Ui.dp(c, 4), Ui.dp(c, Pin.SIDE_DP), Ui.dp(c, 4));
            head.addView(details, dp);
            headTail(c, head);
        } else if (mode == TOP) {
            band = new LinearLayout(c);
            // A panel of tinted glass, rounded, a little in from the edges (07's mat).
            band.setBackground(TvLook.mat(c, 24));
            band.setElevation(Ui.dp(c, 4));
            band.setPadding(Ui.dp(c, 14), Ui.dp(c, 14), 0, Ui.dp(c, 6));
            // The picture over two thirds of the tablet's width, 16:9, the details beside it; wider than before (2 Dec)
            // but capped (TABLET_PICTURE_MAX_DP, and its height a share of the screen's) so the guide keeps its room.
            android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
            int iw = tabletPicture(dm.widthPixels, dm.heightPixels, dm.density);
            band.addView(inline, new LinearLayout.LayoutParams(iw, iw * 9 / 16));
            details = new Details(c, lib, false, Integer.MAX_VALUE);
            band.addView(details, new LinearLayout.LayoutParams(0, -2, 1f));
            // Kept in sight while it plays, the details giving way as the picture shrinks (Pin); a little in from the edges.
            pin = new Pin(c, lib, inline, band, details, this::unfold);
            headTail(c, head);
        } else {
            LinearLayout content = new LinearLayout(c);
            LinearLayout main = new LinearLayout(c);
            main.setOrientation(LinearLayout.VERTICAL);
            main.addView(body, new LinearLayout.LayoutParams(-1, 0, 1f));
            guideColumn = main;
            if (dock) {
                // The panel docked at the guide's left, the guide beside it (or across all of it, tucked away).
                stage = new FrameLayout(c);
                FrameLayout.LayoutParams mp = new FrameLayout.LayoutParams(-1, -1);
                mp.leftMargin = dockedOpen ? Ui.dp(c, CategoryPanel.DOCKED_DP) : 0;
                stage.addView(main, mp);
                stage.addView(cats, new FrameLayout.LayoutParams(Ui.dp(c, CategoryPanel.DOCKED_DP), -1, Gravity.START));
                cats.setVisibility(dockedOpen ? View.VISIBLE : View.GONE);
                if (dockedOpen) cats.open(false);
                content.addView(stage, new LinearLayout.LayoutParams(0, -1, 1f));
            } else {
                content.addView(main, new LinearLayout.LayoutParams(0, -1, 1f));
            }
            side = new LinearLayout(c);
            side.setOrientation(LinearLayout.VERTICAL);
            // The pane beside the guide: a rounded panel of tinted glass, standing off the edges (07's mat).
            side.setBackground(TvLook.mat(c, 24));
            side.setElevation(Ui.dp(c, 4));
            int sw = Ui.dp(c, tablet ? SIDE_TABLET_DP : 300);
            int pad = Ui.dp(c, 12), gap = Ui.dp(c, 8);
            side.setPadding(pad, pad, pad, 0);
            side.addView(inline, new LinearLayout.LayoutParams(-1, (sw - 2 * pad - gap) * 9 / 16));
            ScrollView ds = new ScrollView(c);
            ds.setVerticalScrollBarEnabled(false);
            sideScroll = ds;
            LinearLayout under = new LinearLayout(c);
            under.setOrientation(LinearLayout.VERTICAL);
            details = new Details(c, lib, false, Integer.MAX_VALUE);
            details.setPadding(Ui.dp(c, 4), Ui.dp(c, 12), Ui.dp(c, 4), Ui.dp(c, 12));
            under.addView(details, new LinearLayout.LayoutParams(-1, -2));
            ds.addView(under, new FrameLayout.LayoutParams(-1, -2));
            side.addView(ds, new LinearLayout.LayoutParams(-1, 0, 1f));
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(sw - gap, -1);
            sp.setMargins(0, Ui.dp(c, 4), gap, gap);
            content.addView(side, sp);
            root.addView(content, new LinearLayout.LayoutParams(-1, 0, 1f));
        }
        details.setActions(actions);
        if (head != null) {
            // Upright: the categories' bar at the top of what stays when the rest folds away, the guide under it.
            LinearLayout guideCol = new LinearLayout(c);
            guideCol.setOrientation(LinearLayout.VERTICAL);
            guideCol.addView(guideBar, new LinearLayout.LayoutParams(-1, Ui.dp(c, 52)));
            guideCol.addView(body, new LinearLayout.LayoutParams(-1, 0, 1f));
            // Folded, the programme's picture behind the small one goes on behind the categories' row (PinBackdrop).
            pin.under(guideBar);
            fold = new Fold(c, pin, head, guideCol);
            fold.setPicture(inline);
            fold.setListener(shown -> {
                centre(favHint);
                centre(state);
            });
            if (startFolded) fold.setShut(true, false);
            root.addView(fold, new LinearLayout.LayoutParams(-1, 0, 1f));
        }

        grid = new GuideGrid(c, lib, tablet);
        grid.setListener(gridListener());
        grid.corner.setOnClickListener(this::pickDay);
        body.addView(grid, new FrameLayout.LayoutParams(-1, -1));
        list = rowsView(c, listAdapter);
        body.addView(list, new FrameLayout.LayoutParams(-1, -1));
        results = rowsView(c, resultsAdapter);
        body.addView(results, new FrameLayout.LayoutParams(-1, -1));
        results.setVisibility(View.GONE);
        favHint = favouritesHint(c);
        body.addView(favHint, new FrameLayout.LayoutParams(-1, -1));
        favHint.setVisibility(View.GONE);
        sport = new SportGuide(c, this::play);
        // Its scrolling folds the header away as the guide's does.
        sport.setNestedScrollingEnabled(fold != null);
        body.addView(sport, new FrameLayout.LayoutParams(-1, -1));
        sport.setVisibility(View.GONE);
        // Over it all, the categories' panel and its scrim (docked, it is in the guide's frame instead); under it all,
        // the ground.
        FrameLayout frame = new FrameLayout(c);
        frame.addView(ground, new FrameLayout.LayoutParams(-1, -1));
        frame.addView(root, new FrameLayout.LayoutParams(-1, -1));
        if (!dock) frame.addView(cats, new FrameLayout.LayoutParams(-1, -1));
        // The whole screen (MainActivity leaves Live TV the window): the black up under the status bar, the top bar just
        // under it, clear of a navigation bar at a side; at the foot everything scrolls on under the tab bar.
        Glass.fitSides(frame, (left, top, right, bottom) -> {
            root.setPadding(left, top, right, 0);
            foot = bottom;
            feet();
            cats.fit(left, top, bottom);
        });
        return frame;
    }

    /** Upright, under the programme's details: Your channels (folding away with them). */
    private void headTail(Context c, LinearLayout head) {
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, Ui.dp(c, 60));
        sp.topMargin = Ui.dp(c, 2);
        head.addView(stripRow, sp);
    }

    /**
     * Upright on a phone, the programme's panel at least this high (dp); on a tablet upright, the picture at most this wide
     * (the family, 1 Dec: the panel a bit smaller, the preview a bit bigger: the phone's picture is Inline.TALLER; 2 Dec:
     * the picture wider still, nearly edge to edge (Pin.SIDE_DP), the panel 172 to 160 with its description in at most
     * Details.DESC_LINES, so the guide under them keeps the room it had).
     */
    static final int DETAILS_MIN_DP = 160, TABLET_PICTURE_MAX_DP = 620;
    /** A tablet upright: the picture's share of the width (it was 66 %), its least width (dp), its most height's share. */
    static final float TABLET_PICTURE_SHARE = 0.70f, TABLET_PICTURE_TALL_SHARE = 0.40f;
    static final int TABLET_PICTURE_MIN_DP = 288;

    /**
     * Pure: a tablet's picture across (px) on a screen w by h (px) at density: TABLET_PICTURE_SHARE of the width less
     * Pin.SIDE_DP, at least TABLET_PICTURE_MIN_DP, at most TABLET_PICTURE_MAX_DP and never taller (16:9) than
     * TABLET_PICTURE_TALL_SHARE of the height, so the guide under it stays usable.
     */
    static int tabletPicture(int w, int h, float density) {
        int wide = Math.round(w * TABLET_PICTURE_SHARE - Pin.SIDE_DP * density);
        int tall = Math.round(h * TABLET_PICTURE_TALL_SHARE * 16f / 9f);
        int most = Math.round(TABLET_PICTURE_MAX_DP * density), least = Math.round(TABLET_PICTURE_MIN_DP * density);
        return Math.min(most, Math.max(least, Math.min(wide, tall)));
    }

    /** A tablet's pane beside the guide on its side (the picture and the details), and the least the guide keeps. */
    private static final int SIDE_TABLET_DP = 380, GUIDE_MIN_DP = 560;
    /** Whether the categories stay docked beside the guide on a tablet on its side (as the button last left them). */
    private static final String DOCKED = "cats_docked";

    // ---- the categories on the side ---------------------------------------------------------------------------------

    /** The bar over the guide: the categories' button at its left, how many channels the one showing has at its right. */
    private LinearLayout buildGuideBar(Context c) {
        LinearLayout bar = new LinearLayout(c);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Ui.dp(c, 12), 0, Ui.dp(c, 16), 0);
        catsButton = Ui.text(c, "", 15, Ui.TEXT, true);
        catsButton.setTypeface(TvLook.guide(c, TvLook.NAME));
        catsButton.setGravity(Gravity.CENTER_VERTICAL);
        catsButton.setMinHeight(Ui.dp(c, 48));
        catsButton.setMaxLines(1);
        catsButton.setEllipsize(TextUtils.TruncateAt.END);
        catsButton.setMaxWidth(Ui.dp(c, tablet ? 380 : 270));
        android.graphics.drawable.Drawable glyph = androidx.core.content.ContextCompat.getDrawable(c, R.drawable.live_ic_categories);
        if (glyph != null) {
            glyph = glyph.mutate();
            int s = Ui.dp(c, 20);
            glyph.setBounds(0, 0, s, s);
            glyph.setTint(Ui.TEXT);
        }
        catsButton.setCompoundDrawablesRelative(glyph, null, null, null);
        catsButton.setCompoundDrawablePadding(Ui.dp(c, 10));
        catsButton.setOnClickListener(v -> openCats());
        paintCatsButton(c);
        bar.addView(catsButton, new LinearLayout.LayoutParams(-2, -1));
        catsCount = TvLook.guideText(c, "", 12.5f, TvLook.L3, TvLook.WORDS);
        catsCount.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        catsCount.setMaxLines(1);
        catsCount.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, -2, 1f);
        cp.leftMargin = Ui.dp(c, 12);
        bar.addView(catsCount, cp);
        return bar;
    }

    /** The button as a pill of glass, white (as 07's chosen pill) while the docked panel is out beside the guide. */
    private void paintCatsButton(Context c) {
        boolean lit = dock && dockedOpen;
        styleDark(c, catsButton, lit);
        int inset = Ui.dp(c, 4);
        catsButton.setPadding(Ui.dp(c, 14), inset, Ui.dp(c, 18), inset);
        android.graphics.drawable.Drawable[] d = catsButton.getCompoundDrawablesRelative();
        if (d[0] != null) d[0].setTint(lit ? TvLook.INK : Ui.TEXT);
    }

    /** The button's words: the category showing (its flag or star as the panel has it), and what a tap does. */
    private void showCatsButton() {
        if (catsButton == null || !isAdded()) return;
        String words = CategoryPanel.words(catItems, group);
        catsButton.setText(words);
        int say = !dock ? R.string.cats_button : dockedOpen ? R.string.cats_button_docked : R.string.cats_button_tucked;
        catsButton.setContentDescription(getString(say, words));
        paintCatsButton(requireContext());
    }

    /** The button: the panel slides in over the page (out again if it is in), or the docked one is tucked away or back. */
    private void openCats() {
        if (dock) {
            dockedOpen = !dockedOpen;
            ui(requireContext()).edit().putBoolean(DOCKED, dockedOpen).apply();
            slideDock(dockedOpen);
            showCatsButton();
            return;
        }
        if (cats.isOpen()) {
            cats.close(true);
            return;
        }
        cats.choose(group);
        cats.open(true);
        if (catsBack != null) catsBack.setEnabled(true);
    }

    private CategoryPanel.Listener catsListener() {
        return new CategoryPanel.Listener() {
            @Override public void onPick(String key) {
                pickGroup(key);
                // Shown in the guide: the panel slides away (docked, it stays).
                if (!cats.docked()) cats.close(true);
            }

            @Override public void onHold(View row, String key) {
                groupMenu(row, key);
            }

            @Override public void onManage() {
                if (!cats.docked()) cats.close(false);
                Sheets.categories(requireContext(), lib);
            }

            @Override public void onShut() {
                if (catsBack != null) catsBack.setEnabled(false);
            }
        };
    }

    /**
     * The docked panel out or tucked away, sliding: the panel and the guide's column move together (the column only
     * translated while it moves, laid out again once, at the end of the slide or the start of the tuck, where nothing
     * shows the difference), so the guide is never laid out mid-slide.
     */
    private void slideDock(boolean open) {
        if (stage == null || guideColumn == null) return;
        Context c = requireContext();
        View main = guideColumn, sheet = cats.sheet();
        int w = Ui.dp(c, CategoryPanel.DOCKED_DP);
        FrameLayout.LayoutParams mp = (FrameLayout.LayoutParams) main.getLayoutParams();
        main.animate().cancel();
        sheet.animate().cancel();
        android.view.animation.Interpolator ease = new android.view.animation.DecelerateInterpolator(1.6f);
        docking = true;
        if (open) {
            cats.setVisibility(View.VISIBLE);
            cats.open(false);
            sheet.setTranslationX(-w);
            main.animate().translationX(w).setDuration(CategoryPanel.SLIDE_MS).setInterpolator(ease).withEndAction(() -> {
                mp.leftMargin = w;
                main.setLayoutParams(mp);
                main.setTranslationX(0);
                docking = false;
            }).start();
            sheet.animate().translationX(0).setDuration(CategoryPanel.SLIDE_MS).setInterpolator(ease).withLayer().start();
        } else {
            mp.leftMargin = 0;
            main.setLayoutParams(mp);
            main.setTranslationX(w);
            cats.close(false);
            main.animate().translationX(0).setDuration(CategoryPanel.SLIDE_MS).setInterpolator(ease).start();
            sheet.animate().translationX(-w).setDuration(CategoryPanel.SLIDE_MS).setInterpolator(ease).withLayer().withEndAction(() -> {
                docking = false;
                if (!dockedOpen) {
                    cats.setVisibility(View.GONE);
                    sheet.setTranslationX(0);
                }
            }).start();
        }
    }

    /**
     * The docked panel as it should stand now, at once: out beside the guide when the button left it out and the guide
     * shows (not over a search, nor while there is no playlist); otherwise the guide across all of its frame.
     */
    private void layDock(boolean guideShows) {
        if (!dock || docking || stage == null || guideColumn == null) return;
        boolean out = dockedOpen && guideShows;
        FrameLayout.LayoutParams mp = (FrameLayout.LayoutParams) guideColumn.getLayoutParams();
        int margin = out ? Ui.dp(requireContext(), CategoryPanel.DOCKED_DP) : 0;
        if (mp.leftMargin != margin) {
            mp.leftMargin = margin;
            guideColumn.setLayoutParams(mp);
        }
        guideColumn.setTranslationX(0);
        cats.sheet().setTranslationX(0);
        cats.setVisibility(out ? View.VISIBLE : View.GONE);
        if (out && !cats.isOpen()) cats.open(false);
    }

    /**
     * Each part that scrolls (the guide's rows, the lists, Sport, the details on its side) runs on under the tab bar and
     * stops with its last row clear of it; anything centred in the body is centred in what the bars leave of it.
     */
    private void feet() {
        if (grid != null) grid.rows.setPadding(grid.rows.getPaddingLeft(), grid.rows.getPaddingTop(), grid.rows.getPaddingRight(), foot);
        for (RecyclerView r : new RecyclerView[]{list, results}) {
            if (r != null) r.setPadding(r.getPaddingLeft(), r.getPaddingTop(), r.getPaddingRight(), foot);
        }
        for (ScrollView v : new ScrollView[]{sport, sideScroll}) {
            if (v == null) continue;
            v.setClipToPadding(false);
            v.setPadding(v.getPaddingLeft(), v.getPaddingTop(), v.getPaddingRight(), foot);
        }
        centre(favHint);
        centre(state);
    }

    /**
     * Something centred in the body (a hint, loading, an error): centred in what shows of it, as the body runs on under
     * the screen's foot by as much of the header as shows, and its foot is under the tab bar.
     */
    private void centre(View v) {
        if (v != null) v.setTranslationY(-((fold == null ? 0 : fold.shown()) + foot) / 2f);
    }

    /** The header folded away (so the programme's details aren't in sight). */
    private boolean folded() {
        return fold != null && fold.isShut();
    }

    /** Whether the Sport choice shows (in place of the guide). */
    private boolean sportShown() {
        return SportGuide.GROUP.equals(group) && !searching;
    }

    private static SharedPreferences ui(Context c) {
        return c.getApplicationContext().getSharedPreferences("live_ui", Context.MODE_PRIVATE);
    }

    /** The category chosen last; the picture closed with ✕ (so the last channel waits instead of playing). */
    private static final String LAST_GROUP = "last_group", STOPPED = "stopped";
    /**
     * The guide's row as the tab was left, and the playlist it was in (the family: back from another section "it should
     * be on the last channel I was on with the same category I'm on in the same playlist"): LastWatch.row.
     */
    private static final String LAST_KEY = "last_key", LAST_PLAYLIST = "last_playlist";

    /** The tab left (another section, or the app): the row it was on is kept with its playlist. */
    private void keepPlace() {
        if (!isAdded()) return;
        Context c = requireContext();
        ui(c).edit().putString(LAST_KEY, selKey).putString(LAST_PLAYLIST, Sources.active(c)).apply();
    }

    private void stopped(boolean on) {
        if (isAdded()) ui(requireContext()).edit().putBoolean(STOPPED, on).apply();
    }

    private RecyclerView rowsView(Context c, Rows adapter) {
        RecyclerView r = new RecyclerView(c);
        r.setLayoutManager(new LinearLayoutManager(c));
        r.setClipToPadding(false);
        int pad = Ui.dp(c, 12);
        r.setPadding(pad, Ui.dp(c, 4), pad, Ui.dp(c, 16));
        // Its size is its place's, never its rows' (no measuring the list again as they change); each row keeps its view
        // when the list is put in again (RowIds).
        r.setHasFixedSize(true);
        if (!adapter.hasObservers()) adapter.setHasStableIds(true);
        r.setAdapter(adapter);
        r.setItemAnimator(null);
        return r;
    }

    // ---- the top bar ------------------------------------------------------------------------------------------

    private void buildToolbar(Context c, LinearLayout root) {
        // Two floating pills of the tab bar's glass (TopPills, the family's drawing): the playlist on the left (a tap
        // picks it), History, Search, the guide or list view, Cast and More on the right. Back to now and the channels'
        // count, which the bar had before, are in More.
        toolbar = new TopPills(c, new TopPills.Actions() {
            @Override public void playlist(View anchor) {
                if (!Sources.list(c).isEmpty()) playlistMenu(anchor);
            }

            @Override public void history() {
                showRecent();
            }

            @Override public void search() {
                openSearch();
            }

            @Override public void toggleView() {
                listView = !listView;
                ui(c).edit().putBoolean("list", listView).apply();
                showBody();
                refreshRows();
            }

            @Override public void cast() {
                CastSheet.show(requireActivity(), castChannel());
            }

            @Override public void more(View anchor) {
                moreMenu(anchor);
            }
        });
        viewButton = toolbar.view;
        showPlaylistName(c);
        root.addView(toolbar, new LinearLayout.LayoutParams(-1, -2));

        searchBar = new LinearLayout(c);
        searchBar.setGravity(Gravity.CENTER_VERTICAL);
        searchBar.setPadding(Ui.dp(c, 4), Ui.dp(c, 6), Ui.dp(c, 8), Ui.dp(c, 4));
        ImageButton close = Ui.icon(c, R.drawable.live_ic_back, R.string.live_search_close);
        close.setOnClickListener(v -> closeSearch());
        searchBar.addView(close, new LinearLayout.LayoutParams(Ui.dp(c, 48), Ui.dp(c, 48)));
        search = new EditText(c);
        search.setHint(R.string.live_search_hint);
        search.setHintTextColor(Ui.DIM);
        search.setTextColor(Ui.TEXT);
        search.setSingleLine(true);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setBackground(Ui.round(c, Ui.GLASS, 22));
        search.setPadding(Ui.dp(c, 18), 0, Ui.dp(c, 18), 0);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int d) {}

            @Override public void onTextChanged(CharSequence s, int a, int b, int d) {}

            @Override public void afterTextChanged(Editable s) {
                query = s.toString();
                h.removeCallbacks(runSearch);
                h.postDelayed(runSearch, 150);
            }
        });
        search.setOnEditorActionListener((v, id, e) -> {
            keyboard(false);
            return true;
        });
        searchBar.addView(search, new LinearLayout.LayoutParams(0, Ui.dp(c, 46), 1f));
        searchBar.setVisibility(View.GONE);
        root.addView(searchBar, new LinearLayout.LayoutParams(-1, -2));
    }

    /** All playlists, or just one: the choice kept, the channels read again for it. */
    private void playlistMenu(View anchor) {
        Context c = requireContext();
        List<Sources.Entry> all = Sources.list(c);
        PopupMenu m = new PopupMenu(c, anchor);
        Menu menu = m.getMenu();
        String active = Sources.active(c);
        menu.add(0, 0, 0, R.string.live_all_playlists).setCheckable(true).setChecked(active.isEmpty());
        for (int i = 0; i < all.size(); i++) {
            Sources.Entry e = all.get(i);
            int n = lib.countIn(e.id);
            String label = e.name + (active.isEmpty() && n > 0 ? " · " + n : "");
            menu.add(0, i + 1, i + 1, label).setCheckable(true).setChecked(e.id.equals(active));
        }
        menu.setGroupCheckable(0, true, true);
        m.setOnMenuItemClickListener(item -> {
            String id = item.getItemId() == 0 ? Sources.ALL : all.get(item.getItemId() - 1).id;
            if (!id.equals(Sources.active(c))) {
                Sources.setActive(c, id);
                lib.switched();
                refreshAll();
            }
            return true;
        });
        m.show();
    }

    /**
     * The left pill's words: the playlist chosen, "All playlists" when they are all together, the only one's name, or
     * Homefield's with none yet.
     */
    private void showPlaylistName(Context c) {
        List<Sources.Entry> all = Sources.list(c);
        String active = Sources.active(c);
        Sources.Entry e = all.size() == 1 ? all.get(0) : active.isEmpty() ? null : Sources.get(c, active);
        String words = e != null ? e.name : getString(all.isEmpty() ? R.string.app_name : R.string.live_all_playlists);
        toolbar.setName(words, getString(R.string.live_playlist_pill, words));
    }

    /** History: Recently watched (the side menu's Recent), shown in the guide. */
    private void showRecent() {
        if (searching) closeSearch();
        pickGroup(Library.RECENT);
    }

    /** Back to now is in More while the guide shows (not the list, Sport or a search). */
    private boolean nowShown() {
        return state == null && lib.ready() && !searching && !listView && !sportShown();
    }

    private void moreMenu(View anchor) {
        Context c = requireContext();
        PopupMenu m = new PopupMenu(c, anchor);
        Menu menu = m.getMenu();
        // What the top bar showed before its pills: the channels' count (Loading while they are read again), Back to now.
        if (lib.ready()) {
            int shown = lib.visibleCount(), hid = lib.count() - shown;
            String count = getString(R.string.live_count_short, hid > 0 ? shown : lib.count());
            menu.add(1, 0, 0, count + (lib.busy() ? " · " + getString(R.string.live_loading) : "")).setEnabled(false);
        }
        if (nowShown()) menu.add(1, 6, 0, R.string.live_now_hint);
        menu.add(2, 1, 0, R.string.live_manage_favourites);
        int hidden = Hidden.keys(c).size();
        menu.add(2, 4, 1, hidden > 0 ? getString(R.string.live_hidden_menu_count, hidden) : getString(R.string.live_hidden_title));
        int hiddenGroups = Groups.hidden(c).size();
        menu.add(2, 5, 2, hiddenGroups > 0 ? getString(R.string.groups_menu_count, hiddenGroups) : getString(R.string.groups_title));
        menu.add(2, 2, 3, listView ? R.string.live_view_grid : R.string.live_view_list);
        menu.add(2, 3, 4, R.string.live_refresh);
        m.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == 1) Sheets.favourites(c, lib);
            else if (item.getItemId() == 4) Sheets.hidden(c, lib);
            else if (item.getItemId() == 5) Sheets.categories(c, lib);
            else if (item.getItemId() == 2) viewButton.performClick();
            else if (item.getItemId() == 6) backToNow(true);
            else if (item.getItemId() == 0) return true;
            else lib.refresh(null);
            return true;
        });
        m.show();
    }

    // ---- Your channels ------------------------------------------------------------------------------------------

    private void buildStrip(Context c) {
        stripRow = new LinearLayout(c);
        stripRow.setGravity(Gravity.CENTER_VERTICAL);
        if (mode != SIDE) {
            stripRow.setPadding(Ui.dp(c, 16), 0, 0, 0);
            TextView label = Ui.text(c, getString(R.string.live_your_channels_label), 11, Ui.G_SELECT, true);
            label.setLetterSpacing(0.08f);
            label.setMaxLines(2);
            // A tablet's larger type: a little more room, so "CHANNELS" keeps its last letters.
            label.setWidth(Ui.dp(c, tablet ? 76 : 62));
            stripRow.addView(label);
        }
        strip = new RecyclerView(c);
        strip.setLayoutManager(new LinearLayoutManager(c, LinearLayoutManager.HORIZONTAL, false));
        strip.setHasFixedSize(true);
        if (!stripAdapter.hasObservers()) stripAdapter.setHasStableIds(true);
        strip.setAdapter(stripAdapter);
        strip.setClipToPadding(false);
        strip.setPadding(Ui.dp(c, 4), 0, Ui.dp(c, 12), 0);
        strip.setItemAnimator(null);
        strip.setContentDescription(getString(R.string.live_your_channels));
        stripRow.addView(strip, new LinearLayout.LayoutParams(0, -1, 1f));
    }

    private final class Strip extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        List<Channel> favs = new ArrayList<>();
        final RowIds ids = new RowIds();

        @Override public int getItemCount() { return favs.size() + 1; }

        @Override public long getItemId(int position) { return ids.at(position); }

        @NonNull @Override public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            Context c = parent.getContext();
            FrameLayout tile = new FrameLayout(c);
            boolean small = mode == SIDE;
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(Ui.dp(c, small ? 60 : 68), Ui.dp(c, small ? 44 : 48));
            lp.rightMargin = Ui.dp(c, 8);
            lp.topMargin = lp.bottomMargin = Ui.dp(c, small ? 4 : 6);
            tile.setLayoutParams(lp);
            tile.setBackground(Ui.touch(c, false, Ui.GLASS, 10));
            TextView ini = Ui.text(c, "", 12, Ui.SOFT, true);
            ini.setGravity(Gravity.CENTER);
            tile.addView(ini, new FrameLayout.LayoutParams(-1, -1));
            ImageView img = new ImageView(c);
            img.setScaleType(ImageView.ScaleType.FIT_CENTER);
            int p = Ui.dp(c, 6);
            img.setPadding(p, p, p, p);
            tile.addView(img, new FrameLayout.LayoutParams(-1, -1));
            tile.setTag(new View[]{ini, img});
            return new RecyclerView.ViewHolder(tile) {};
        }

        @Override public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            Context c = holder.itemView.getContext();
            View[] v = (View[]) holder.itemView.getTag();
            TextView ini = (TextView) v[0];
            ImageView img = (ImageView) v[1];
            if (position >= favs.size()) {
                // The last tile: Manage favourites (glass, not a channel's).
                holder.itemView.setBackground(Ui.touch(c, false, Ui.GLASS, 10));
                Glide.with(img).clear(img);
                img.setImageResource(R.drawable.live_ic_edit);
                img.setImageTintList(ColorStateList.valueOf(Ui.G_SELECT));
                img.setScaleType(ImageView.ScaleType.CENTER);
                ini.setText("");
                holder.itemView.setContentDescription(getString(R.string.live_manage_favourites));
                holder.itemView.setOnClickListener(x -> Sheets.favourites(c, lib));
                holder.itemView.setOnLongClickListener(null);
                return;
            }
            Channel ch = favs.get(position);
            img.setImageTintList(null);
            img.setScaleType(ImageView.ScaleType.FIT_CENTER);
            ini.setText(ch.logo.isEmpty() ? Ui.initials(ch.name) : "");
            // Its logo on a tile in its own colour, with nothing behind it, or on black (LogoTiles); no logo, its initials on glass.
            int p = LogoTiles.pad(c, 6);
            img.setPadding(p, p, p, p);
            if (ch.logo.isEmpty()) {
                holder.itemView.setBackground(Ui.touch(c, false, Ui.GLASS, 10));
                Glide.with(img).clear(img);
            } else {
                LogoTiles.show(holder.itemView, 10, true, img, ch.logo, LogoTiles.ON_BLACK, () -> {
                    ini.setText(Ui.initials(ch.name));
                    holder.itemView.setBackground(Ui.touch(c, false, Ui.GLASS, 10));
                });
            }
            holder.itemView.setContentDescription(getString(R.string.live_watch_named, ch.name));
            holder.itemView.setOnClickListener(x -> play(ch));
            holder.itemView.setOnLongClickListener(x -> {
                menu(ch);
                return true;
            });
        }
    }

    // ---- the groups ---------------------------------------------------------------------------------------------

    /** A pill of glass, as 07's (40dp to see, 48dp to touch): white with dark writing when on. */
    static void styleDark(Context c, TextView t, boolean on) {
        int inset = Ui.dp(c, 4);
        TvLook.pill(c, t, on);
        t.setPadding(Ui.dp(c, 16), inset, Ui.dp(c, 16), inset);
    }

    /** The categories for the panel, in the app's order: Favourites, All, Recent, Sport, then the playlist's own. */
    private void buildCats() {
        Context c = requireContext();
        java.util.Set<String> hiddenGroups = Groups.hidden(c);
        // Favourite categories first (a star), the hidden ones left out.
        // With several playlists shown: each one's own categories under its name, as TiviMate has them.
        List<Sources.Entry> shownLists = Sources.visible(c);
        java.util.Map<String, String> sections = new java.util.HashMap<>();
        List<String> order = new java.util.ArrayList<>();
        if (shownLists.size() > 1) {
            java.util.Map<String, String> names = new java.util.HashMap<>();
            for (Sources.Entry e : shownLists) {
                names.put(e.id, e.name);
                order.add(e.name);
            }
            for (java.util.Map.Entry<String, String> g : lib.groupPlaylists().entrySet()) {
                String n = names.get(g.getValue());
                if (n != null) sections.put(g.getKey(), n);
            }
        }
        catItems = CategoryPanel.items(getString(R.string.live_favourites), getString(R.string.live_all), getString(R.string.live_recent),
                getString(R.string.f1_sport), lib.groups(), hiddenGroups, Groups.favourites(c), sections, order);
        if (hiddenGroups.contains(group)) group = Library.ALL;
        shownGroups = lib.groups();
        shownGroupsVersion = Groups.version;
        cats.set(catItems, group);
        showCatsButton();
    }

    /**
     * A category held: make it a favourite (first in the panel) or not, hide it, or all the categories; then Homefield
     * TV's Rename category, its playlist's name again and Sort channels (EditSheets.categoryMenu).
     */
    private void groupMenu(View anchor, String g) {
        Context c = requireContext();
        boolean fav = Groups.isFavourite(c, g);
        EditSheets.categoryMenu(c, anchor, g, this::buildCatsSoon, menu -> {
            menu.add(0, 1, 0, fav ? R.string.groups_unfavourite : R.string.groups_favourite);
            menu.add(0, 2, 1, R.string.groups_hide);
            menu.add(0, 3, 2, R.string.groups_manage);
        }, id -> {
            if (id == 1) Groups.setFavourite(c, g, !fav);
            else if (id == 2) {
                Groups.setHidden(c, g, true);
                Toast.makeText(c, getString(R.string.groups_hidden_toast, Groups.label(g)), Toast.LENGTH_LONG).show();
            } else Sheets.categories(c, lib);
        });
    }

    /** A category renamed or sorted: the panel's words again (they show the family's names). */
    private void buildCatsSoon() {
        if (isAdded() && cats != null) buildCats();
    }

    /** The panel's rows drawn again (the one showing lit) and the button's words. */
    private void refreshCats() {
        cats.choose(group);
        showCatsButton();
    }

    private void pickGroup(String g) {
        if (g.equals(group)) return;
        group = g;
        ui(requireContext()).edit().putString(LAST_GROUP, g).apply();
        refreshCats();
        refreshRows();
        if (SportGuide.GROUP.equals(g)) sport.load();
        showBody();
        grid.rows.scrollToPosition(0);
        list.scrollToPosition(0);
        List<Channel> rows = grid.channels();
        selectDefault(rows);
    }

    // ---- lifecycle --------------------------------------------------------------------------------------------

    @Override public void onViewCreated(@NonNull View view, Bundle saved) {
        super.onViewCreated(view, saved);
        back = new OnBackPressedCallback(false) {
            @Override public void handleOnBackPressed() { closeSearch(); }
        };
        requireActivity().getOnBackPressedDispatcher().addCallback(getViewLifecycleOwner(), back);
        // The categories' panel over the page: Back slides it away first.
        catsBack = new OnBackPressedCallback(false) {
            @Override public void handleOnBackPressed() { cats.close(true); }
        };
        requireActivity().getOnBackPressedDispatcher().addCallback(getViewLifecycleOwner(), catsBack);
    }

    @Override public void onStart() {
        super.onStart();
        lib.addListener(changed);
        lib.ensure();
        // The picture is ours again: still playing (turned round, or back from full screen), or the last channel paused.
        inline.start();
        // Opened (or back in the app): the channel played last plays again, unless its picture was closed with ✕. Not
        // after a turn, which keeps whatever was playing.
        autoPlay = (started || fresh) && !ui(requireContext()).getBoolean(STOPPED, false);
        started = true;
        refreshAll();
        h.postDelayed(tick, 60_000);
        h.postDelayed(sample, 1_500);
        if (autoFull) {
            autoFull = false;
            if (pb.live() && inline.live()) fullScreen(pb.channel(), true);
        }
    }

    @Override public void onResume() {
        super.onResume();
        watchTurns(true);
        unmorph();
    }

    @Override public void onPause() {
        watchTurns(false);
        super.onPause();
    }

    @Override public void onStop() {
        keepPlace();
        lib.removeListener(changed);
        h.removeCallbacks(tick);
        h.removeCallbacks(sample);
        h.removeCallbacks(retint);
        h.removeCallbacks(runSearch);
        // Leaving the tab (or the app) stops the stream; turning round keeps it playing for the guide that comes next,
        // and full screen has already taken it over.
        inline.leave(requireActivity().isChangingConfigurations());
        super.onStop();
    }

    @Override public void onDestroyView() {
        if (sampler != null) {
            sampler.quit();
            sampler = null;
        }
        super.onDestroyView();
    }

    // ---- the ground ---------------------------------------------------------------------------------------------

    private Channel tinted;
    private final Runnable retint = () -> {
        if (tinted != null) tintGround(tinted, false);
    };

    /**
     * The ground glows in the chosen channel's colour (its logo's row colour, else its name's), the playing picture
     * over it when one has been copied. A logo whose colour isn't worked out yet is looked at again in a moment.
     */
    private void tintGround(Channel ch, boolean again) {
        if (ground == null || ch == null) return;
        tinted = ch;
        String logo = Ui.logo(ch);
        int[] cols = logo == null ? null : LogoTiles.known(logo);
        int colour;
        if (cols != null && (cols[2] != 0 || cols[3] != 0)) colour = cols[2];
        else if (cols != null && (cols[0] != 0 || cols[1] != 0)) colour = cols[0];
        else if (logo == null) colour = GuideLook.nameColour(ch.name);
        else colour = 0;
        ground.setTint(colour);
        h.removeCallbacks(retint);
        if (colour == 0 && again) h.postDelayed(retint, 900);
    }

    /**
     * The guide's picture, while it plays, copied a few dozen pixels across now and then (FrameSampler: the video alone),
     * made smooth and blurred off the main thread, and faded in as the ground (never a live blur). Stopped, the ground
     * goes back to the channel's colour.
     */
    private void sampleGround() {
        h.removeCallbacks(sample);
        if (!isResumed() || ground == null || inline == null) return;
        View surface = inline.surface();
        if (inline.live() && !pb.paused() && surface != null && surface.isShown()) {
            if (sampler == null) sampler = new FrameSampler();
            TvGround g = ground;
            android.graphics.Bitmap into = android.graphics.Bitmap.createBitmap(TvGround.COPY_W, TvGround.COPY_H,
                    android.graphics.Bitmap.Config.ARGB_8888);
            sampler.copy(surface, into, (b, at) -> {
                // A black frame (a channel starting) is no picture.
                android.graphics.Bitmap smooth = b == null || TvGround.dark(b) ? null : TvGround.smooth(b);
                if (smooth != null) App.main.post(() -> {
                    if (ground == g && isAdded()) g.setPicture(smooth);
                });
            });
        } else if (ground.hasPicture() && !inline.live()) {
            ground.setPicture(null);
        }
        h.postDelayed(sample, SAMPLE_MS);
    }

    @Override public void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putString(S_GROUP, group);
        out.putString(S_KEY, selKey);
        out.putLong(S_START, selStart);
        out.putBoolean(S_UPRIGHT, mode == COMPACT);
        out.putBoolean(S_FOLDED, fold != null ? fold.isShut() : startFolded);
        if (grid != null && grid.timeline() != null) out.putLong(S_LEFT, grid.leftTime());
    }

    // ---- what is shown ------------------------------------------------------------------------------------------

    /** The page as the library has it now: no source, loading, an error, or the guide. */
    private void refreshAll() {
        if (getView() == null) return;
        Context c = requireContext();
        boolean source = lib.hasSource(), ready = lib.ready();
        showPlaylistName(c);
        boolean loadingNow = source && !ready && (lib.busy() || lib.status().isEmpty());
        // Still loading: the same wait kept (its spinner's quiet time isn't started again by each change on the way).
        if (state != null && !(loadingNow && state == loadingView)) {
            body.removeView(state);
            state = null;
        }
        if (!source || !ready) {
            if (state == null) {
                state = !source ? empty(c) : loadingNow ? (loadingView = loadingState(c)) : failed(c);
                body.addView(state, new FrameLayout.LayoutParams(-1, -1));
            }
            centre(state);
            grid.setVisibility(View.GONE);
            list.setVisibility(View.GONE);
            results.setVisibility(View.GONE);
            favHint.setVisibility(View.GONE);
            sport.setVisibility(View.GONE);
            stripRow.setVisibility(mode == SIDE ? View.INVISIBLE : View.GONE);
            guideBar.setVisibility(View.GONE);
            if (cats.isOpen() && !dock) cats.close(false);
            layDock(false);
            details.setVisibility(View.GONE);
            if (band != null) pin.setVisibility(View.GONE);
            if (side != null) side.setVisibility(View.GONE);
            if (mode == COMPACT && !inline.live()) pin.setVisibility(View.GONE);
            syncPin();
            shownGroups = null;
            return;
        }
        inline.rebind();
        boolean again = autoPlay;
        autoPlay = false;
        if (inline.channel() == null || again && !inline.live()) {
            // The channel played last: playing again as the tab opens (LastWatch), else shown paused until tapped.
            Channel last = pb.last(lib);
            if (last != null && !lib.isHidden(last)) {
                if (again && !pb.live()) watchHere(last);
                else if (inline.channel() == null) inline.show(last);
            }
        }
        List<Channel> favs = lib.list(Library.FAVOURITES, "");
        boolean hasRecent = !Picks.recent(c).isEmpty();
        // The category kept from last time, while the playlist still has it.
        if (group != null && !LastWatch.known(group, lib.groups())) group = null;
        if (group == null) group = favs.isEmpty() ? Library.ALL : Library.FAVOURITES;
        if (shownGroups != lib.groups() || shownGroupsVersion != Groups.version) buildCats();
        else if (shownFavs != !favs.isEmpty() || shownRecent != hasRecent) refreshCats();
        shownFavs = !favs.isEmpty();
        shownRecent = hasRecent;
        setStrip(favs);
        timeline(true);
        refreshRows();
        grid.favouritesChanged();
        Channel sel = lib.byKey(selKey);
        if (sel == null || !grid.channels().contains(sel)) selectDefault(grid.channels());
        else if (toPlace && selStart == 0) selectOnNow(sel);
        else select(sel, selStart, false);
        if (toPlace) {
            // Opened afresh (back from another section): the row it was left on in sight, not the list's top.
            toPlace = false;
            showRow(selKey);
        }
        showInline();
        showBody();
        if (searching) searchNow();
    }

    @SuppressLint("NotifyDataSetChanged")
    private void setStrip(List<Channel> favs) {
        stripAdapter.favs = favs;
        List<String> keys = new ArrayList<>(favs.size() + 1);
        for (Channel ch : favs) keys.add(ch.key);
        // The last tile, Manage favourites: its own key, never a channel's.
        keys.add("\u0000manage");
        stripAdapter.ids.set(keys);
        stripAdapter.notifyDataSetChanged();
        // Upright phones with the picture open: the room goes to the guide (the Favourites chip has them).
        boolean show = !favs.isEmpty() && !searching && !(mode == COMPACT && inlineShown());
        stripRow.setVisibility(show ? View.VISIBLE : mode == SIDE ? View.INVISIBLE : View.GONE);
    }

    /** Upright phones: whether the picture is open at the top. */
    private boolean inlineShown() {
        return mode == COMPACT && (inline.live() || inlineOpen && inline.channel() != null);
    }

    private void showInline() {
        if (mode != COMPACT) return;
        boolean on = inlineShown();
        if (on == (pin.getVisibility() == View.VISIBLE)) return;
        pin.setVisibility(on ? View.VISIBLE : View.GONE);
        setStrip(stripAdapter.favs);
        syncPin();
    }

    /**
     * Upright: the picture kept in sight over the guide while a channel plays in it (Pin), the channel beside its small
     * preview as it is now; with nothing playing it folds away with the rest, as before.
     */
    private void syncPin() {
        if (fold == null || pin == null) return;
        fold.setPinned(Pin.kept(inline.live(), pin.getVisibility() == View.VISIBLE));
        pin.refresh();
    }

    /** The small preview's channel tapped: the picture and the details open out again. */
    private void unfold() {
        if (fold != null) fold.setShut(false, true);
    }

    private void openInline(boolean open) {
        if (inlineOpen == open) return;
        inlineOpen = open;
        ui(requireContext()).edit().putBoolean("inline", open).apply();
    }

    /** The rows for the chosen group, in the grid and the list. */
    private void refreshRows() {
        if (!lib.ready() || group == null) return;
        // Sport: the guide behind it keeps every channel (for the picture's swipes and the selection).
        List<Channel> rows = lib.list(SportGuide.GROUP.equals(group) ? Library.ALL : group, "");
        grid.setChannels(rows);
        List<Object> items = new ArrayList<>(rows);
        if (rows.isEmpty() && !Library.FAVOURITES.equals(group)) items.add(R.string.live_nothing_found);
        listAdapter.set(items);
        // How many channels the category has, at the bar's right (Sport's are its games, not counted here).
        int n = rows.size();
        catsCount.setText(n == 0 || SportGuide.GROUP.equals(group) ? "" : getResources().getQuantityString(R.plurals.groups_channels, n, n));
        favHint.setVisibility(rows.isEmpty() && Library.FAVOURITES.equals(group) && !searching ? View.VISIBLE : View.GONE);
    }

    /** Which of the grid, the list and the search's results is showing, and what goes with each. */
    private void showBody() {
        if (state != null) return;
        boolean sp = sportShown();
        if (sp && sport.getVisibility() != View.VISIBLE) sport.load();
        sport.setVisibility(sp ? View.VISIBLE : View.GONE);
        grid.setVisibility(!searching && !listView && !sp ? View.VISIBLE : View.GONE);
        list.setVisibility(!searching && listView && !sp ? View.VISIBLE : View.GONE);
        results.setVisibility(searching ? View.VISIBLE : View.GONE);
        // The categories' bar over the guide, the list and Sport (not over a search); docked, the panel beside them.
        guideBar.setVisibility(searching ? View.GONE : View.VISIBLE);
        layDock(!searching);
        viewButton.setImageResource(listView ? R.drawable.live_ic_guide : R.drawable.live_ic_list);
        String label = getString(listView ? R.string.live_view_grid : R.string.live_view_list);
        viewButton.setContentDescription(label);
        viewButton.setTooltipText(label);
        // Phones held upright: the details only over the grid (the list has its own now and next).
        details.setVisibility(searching || sp || (mode == COMPACT && listView) ? View.GONE : View.VISIBLE);
        // The pane stays while a search runs when it is playing (to watch while looking).
        boolean pane = !searching || inline.live();
        if (band != null) pin.setVisibility(pane ? View.VISIBLE : View.GONE);
        if (side != null) side.setVisibility(pane ? View.VISIBLE : View.GONE);
        syncPin();
        if (searching) favHint.setVisibility(View.GONE);
    }

    /** The grid's time across, from the guide's span; first time, at now (or where it was before turning). */
    private void timeline(boolean onlyIfChanged) {
        long now = System.currentTimeMillis();
        long[] span = lib.guideSpan();
        long from = span[1] == 0 ? now : Math.max(span[0], now - Guide.BEHIND_MS);
        long to = span[1] == 0 ? now + 3 * 3600_000L : Math.min(span[1], now + 2 * Timeline.DAY);
        float px = getResources().getDisplayMetrics().density * (tablet ? 5.5f : 3.6f);
        Timeline tl = Timeline.span(from, to, now, px, TimeZone.getDefault());
        Timeline old = grid.timeline();
        if (onlyIfChanged && old != null && old.origin == tl.origin && old.end == tl.end) return;
        grid.setTimeline(tl);
        if (old == null) {
            // Now just after the logos' column (GuideGrid.scrollToNow), or where it was left.
            long left = restoreLeft;
            restoreLeft = -1;
            if (left > 0) grid.scrollToTime(left, false);
            else grid.scrollToNow(false);
            grid.corner.setText(Ui.day(requireContext(), left > 0 ? left : now));
        }
    }

    private void backToNow(boolean animate) {
        grid.scrollToNow(animate);
        Channel sel = lib.byKey(selKey);
        if (sel != null) {
            Guide.Schedule s = lib.schedule(sel.key);
            int at = s == null ? -1 : s.at(System.currentTimeMillis());
            select(sel, at < 0 ? 0 : s.start[at], false);
        }
    }

    private void pickDay(View anchor) {
        Timeline tl = grid.timeline();
        if (tl == null) return;
        Context c = requireContext();
        List<Long> days = tl.days(ZoneId.systemDefault());
        PopupMenu m = new PopupMenu(c, anchor);
        for (int i = 0; i < days.size(); i++) m.getMenu().add(0, i, i, Ui.day(c, days.get(i)));
        m.setOnMenuItemClickListener(item -> {
            long now = System.currentTimeMillis();
            long t = tl.dayTarget(days.get(item.getItemId()), now);
            if (t == now) grid.scrollToNow(true);
            else grid.scrollToTime(t, true);
            return true;
        });
        m.show();
    }

    // ---- choosing, watching, favourites ----------------------------------------------------------------------

    private GuideGrid.Listener gridListener() {
        return new GuideGrid.Listener() {
            @Override public void onProgramme(Channel ch, int index) {
                Guide.Schedule s = lib.schedule(ch.key);
                long now = System.currentTimeMillis();
                if (s == null || s.start.length == 0) {
                    // No guide: the channel itself is what's on.
                    select(ch, 0, true);
                    play(ch);
                } else if (index < 0) {
                    select(ch, 0, true);
                } else if (s.start[index] <= now && now < s.stop[index]) {
                    select(ch, s.start[index], true);
                    // P5, on a tablet: the programme grows into the player.
                    if (!morph(ch, s, index)) play(ch);
                } else {
                    select(ch, s.start[index], true);
                    // The details are folded away: the programme's sheet (Remind me, Watch) in their place.
                    if (folded()) Sheets.programme(requireContext(), lib, ch, index, actions());
                }
            }

            @Override public void onChannel(Channel ch) {
                selectNow(ch);
                play(ch);
            }

            @Override public void onFavourite(Channel ch) { favourite(ch); }

            @Override public void onMenu(Channel ch) { menu(ch); }

            @Override public void onDay(long leftTime) {
                if (isAdded()) grid.corner.setText(Ui.day(requireContext(), leftTime));
            }
        };
    }

    private Details.Actions actions() {
        return new Details.Actions() {
            @Override public void watch(Channel ch) { play(ch); }

            @Override public void reminded(Channel ch, long start, boolean on) {
                if (details != null) details.refresh();
            }

            @Override public void favourite(Channel ch) { LiveTvFragment.this.favourite(ch); }

            @Override public void more(Channel ch, int index) {
                Sheets.programme(requireContext(), lib, ch, index, this);
            }
        };
    }

    /** The first channel's programme on now, when nothing (or something no longer listed) was chosen. */
    private void selectDefault(List<Channel> rows) {
        if (rows.isEmpty()) {
            selKey = null;
            selStart = 0;
            grid.select(null, 0);
            details.bind(null, -1);
            return;
        }
        // What plays in the guide's picture (opened afresh: the channel played last, playing again or waiting there),
        // when it is in the list; otherwise the first channel.
        Channel ch = rows.get(0);
        Channel shown = inline.live() || toPlace ? inline.channel() : null;
        if (shown != null) for (Channel r : rows) if (r.key.equals(shown.key)) ch = r;
        selectOnNow(ch);
    }

    /** A channel chosen with what is on it now, as the page chooses one itself (nothing tapped). */
    private void selectOnNow(Channel ch) {
        Guide.Schedule s = lib.schedule(ch.key);
        int at = s == null ? -1 : s.at(System.currentTimeMillis());
        select(ch, at < 0 ? 0 : s.start[at], false);
    }

    /** The row of a channel put in sight in the guide and the list, one row kept above it (not at the very top). */
    private void showRow(String key) {
        int row = LastWatch.index(keys(grid.channels()), key);
        if (row <= 0) return;
        toRow(grid.rows, row);
        toRow(list, row);
    }

    private static List<String> keys(List<Channel> rows) {
        List<String> out = new ArrayList<>(rows.size());
        for (Channel r : rows) out.add(r.key);
        return out;
    }

    private static void toRow(RecyclerView v, int row) {
        RecyclerView.LayoutManager m = v.getLayoutManager();
        if (m instanceof androidx.recyclerview.widget.LinearLayoutManager) {
            ((androidx.recyclerview.widget.LinearLayoutManager) m).scrollToPositionWithOffset(Math.max(0, row - 1), 0);
        } else {
            v.scrollToPosition(row);
        }
    }

    private void select(Channel ch, long start, boolean touched) {
        selKey = ch.key;
        selStart = start;
        grid.select(ch.key, start);
        Guide.Schedule s = lib.schedule(ch.key);
        int i = s == null || start == 0 ? -1 : s.at(start);
        details.bind(ch, i);
        tintGround(ch, true);
        // Stopped, the pane follows the choice (play to watch it), except to keep the last channel played on offer.
        if (mode != COMPACT && !inline.live()) {
            Channel shown = inline.channel(), last = pb.last(lib);
            if (shown == null || last == null || !last.key.equals(shown.key)) inline.show(ch);
        }
        if (touched && mode != COMPACT) listAdapter.notifyItemRangeChanged(0, listAdapter.getItemCount());
    }

    /** The channel with what is on it now. */
    private void selectNow(Channel ch) {
        Guide.Schedule s = lib.schedule(ch.key);
        int at = s == null ? -1 : s.at(System.currentTimeMillis());
        select(ch, at < 0 ? 0 : s.start[at], true);
    }

    /**
     * Watch a channel: in the guide's own picture (tapped again while it plays there: full screen); a phone on its
     * side goes straight to full screen.
     */
    private void play(Channel ch) {
        if (ch == null) return;
        if (com.gathin.tvhomephone.cast.Casting.active()) {
            // Casting: the channel goes to the TV or device instead.
            com.gathin.tvhomephone.cast.Casting.change(requireContext(), CastSheet.what(requireContext(), ch));
            return;
        }
        if (mode == SIDE && !tablet) {
            fullScreen(ch, false);
            return;
        }
        if (inline.playing(ch)) {
            fullScreen(ch, false);
            return;
        }
        watchHere(ch);
    }

    /** P5: the programme growing into the player (GuideMorph), and the cell it grew from (the fragment's pixels). */
    private GuideMorph morph;
    private final android.graphics.Rect morphCell = new android.graphics.Rect();
    /** Grown into the full-screen player: Back shrinks it into the cell again (onResume). */
    private boolean morphBack;

    /**
     * P5, on a tablet: the programme's card tapped grows into where it will play, the guide's picture (its controls
     * then fading in) or, when that already plays it, the whole screen (the full-screen player fading in over it, and
     * shrinking back into the card on the way out). False when it doesn't (a phone, Remove animations, casting, no card
     * in sight): play as before.
     */
    private boolean morph(Channel ch, Guide.Schedule s, int i) {
        if (!tablet || !isAdded() || !(getView() instanceof FrameLayout) || com.gathin.tvhomephone.cast.Casting.active()) return false;
        Context c = requireContext();
        if (com.gathin.tvhomephone.glass.Motion.reduced(c)) return false;
        FrameLayout frame = (FrameLayout) getView();
        android.graphics.Rect cell = new android.graphics.Rect(), player = new android.graphics.Rect();
        if (!grid.tapped(cell)) return false;
        int[] at = new int[2];
        frame.getLocationInWindow(at);
        cell.offset(-at[0], -at[1]);
        boolean full = inline.playing(ch);
        if (full) {
            player.set(0, 0, frame.getWidth(), frame.getHeight());
        } else {
            if (inline.getWidth() == 0 || !inline.isShown()) return false;
            int[] p = new int[2];
            inline.getLocationInWindow(p);
            player.set(p[0] - at[0], p[1] - at[1], p[0] - at[0] + inline.getWidth(), p[1] - at[1] + inline.getHeight());
        }
        String art = ProgArt.of(c, ch, s, i);
        int colour = art == null || art.isEmpty() ? 0 : ProgPics.colourOf(art);
        if (colour == 0) colour = GuideLook.nameColour(ch.name);
        if (morph != null) morph.gone();
        GuideMorph m = new GuideMorph(c, colour, Ui.clock(s.start[i]) + " – " + Ui.clock(s.stop[i]),
                s.title[i].isEmpty() ? ch.name : s.title[i]);
        morph = m;
        morphCell.set(cell);
        if (full) {
            m.grow(frame, cell, player, 0f, () -> {
                if (!isAdded()) return;
                morphBack = true;
                stopped(false);
                PlayerActivity.startGrown(requireActivity(), ch.key,
                        searching || group == null || SportGuide.GROUP.equals(group) ? Library.ALL : group);
            });
        } else {
            play(ch);
            m.grow(frame, cell, player, Ui.dp(c, 16), () -> {
                m.fadeAway();
                if (morph == m) morph = null;
                inline.fadeControlsIn();
            });
        }
        return true;
    }

    /** P5: back from the full-screen player it grew into, the programme shrinks into its card again. */
    private void unmorph() {
        if (!morphBack) return;
        morphBack = false;
        GuideMorph m = morph;
        morph = null;
        if (m == null || m.getParent() == null) return;
        if (com.gathin.tvhomephone.glass.Motion.reduced(requireContext())) m.gone();
        else m.shrink(morphCell, null);
    }

    /** What Cast sends first: the channel playing in the guide's picture, else the one chosen (null: none yet). */
    private Channel castChannel() {
        if (pb.live() && pb.channel() != null) return pb.channel();
        return selKey == null ? null : lib.byKey(selKey);
    }

    private void watchHere(Channel ch) {
        stopped(false);
        if (mode == COMPACT) openInline(true);
        inline.play(ch);
        showInline();
        // The ground takes the new picture soon after it starts.
        h.removeCallbacks(sample);
        h.postDelayed(sample, 2_500);
        // Folded away with nothing kept in sight: it opens again to show the picture asked for. Kept (Pin), it plays on
        // where it is, small over the guide still where it was.
        syncPin();
        if (fold != null && !fold.keeping()) fold.setShut(false, true);
    }

    /**
     * Full screen on this channel; the guide gets the stream back after. auto: opened by turning the phone on its side,
     * so it opens on its side; otherwise, from a phone held upright, it opens upright.
     */
    private void fullScreen(Channel ch, boolean auto) {
        if (ch == null || !isAdded()) return;
        stopped(false);
        PlayerActivity.start(requireContext(), ch.key, searching || group == null || SportGuide.GROUP.equals(group) ? Library.ALL : group,
                true, auto, !auto && mode == COMPACT && !tablet);
    }

    // ---- turning the phone on its side ----------------------------------------------------------------------------

    /**
     * With the phone's rotation locked the page doesn't turn round, so turning the phone on its side while a channel
     * plays in the guide's picture is watched for here (Turn) and goes full screen on its side, as it does when the
     * page turns round with rotation on.
     */
    private void watchTurns(boolean on) {
        if (!on || tablet) {
            if (turner != null) turner.disable();
            return;
        }
        Context c = requireContext();
        if (turner == null) {
            turner = new android.view.OrientationEventListener(c, android.hardware.SensorManager.SENSOR_DELAY_UI) {
                @Override public void onOrientationChanged(int angle) {
                    if (turn.feed(angle, android.os.SystemClock.elapsedRealtime()) != Turn.SIDEWAYS) return;
                    if (!isResumed() || mode != COMPACT || rotationOn()) return;
                    if (pb.live() && inline.live() && !pb.paused()) fullScreen(inline.channel(), true);
                }
            };
        }
        if (turner.canDetectOrientation()) turner.enable();
    }

    /** Whether the phone turns the screen round by itself (its auto-rotate is on). */
    private boolean rotationOn() {
        try {
            return android.provider.Settings.System.getInt(requireContext().getContentResolver(),
                    android.provider.Settings.System.ACCELEROMETER_ROTATION, 0) == 1;
        } catch (RuntimeException e) {
            return true;
        }
    }

    private Inline.Listener inlineListener() {
        return new Inline.Listener() {
            @Override public void onFullScreen() { fullScreen(inline.channel(), false); }

            @Override public void onStep(int by) { stepInline(by); }

            @Override public void onClose() {
                inline.halt();
                stopped(true);
                if (mode == COMPACT) {
                    openInline(false);
                    showInline();
                }
            }

            @Override public void onShowing(Channel ch) {
                if (lib.ready() && grid.channels().contains(ch)) selectNow(ch);
                syncPin();
            }

            @Override public void onLive(boolean live) {
                syncPin();
            }
        };
    }

    /** Swipe on the guide's picture: the next (or previous) channel in the list showing, hidden ones passed over. */
    private void stepInline(int by) {
        Channel at = inline.channel();
        if (at == null || !lib.ready()) return;
        List<Channel> rows = searching || group == null ? lib.list(Library.ALL, "") : grid.channels();
        int i = indexOf(rows, at);
        if (i < 0) {
            rows = lib.list(Library.ALL, "");
            i = indexOf(rows, at);
        }
        List<Channel> list = rows;
        int j = Hidden.step(list.size(), i, by, k -> lib.isHidden(list.get(k)));
        if (j < 0 || j == i) return;
        Channel next = list.get(j);
        watchHere(next);
        int row = grid.channels().indexOf(next);
        if (row >= 0) {
            selectNow(next);
            grid.rows.scrollToPosition(row);
        }
    }

    private static int indexOf(List<Channel> rows, Channel ch) {
        for (int i = 0; i < rows.size(); i++) if (rows.get(i).key.equals(ch.key)) return i;
        return -1;
    }

    private void favourite(Channel ch) {
        Context c = requireContext();
        boolean on = Picks.toggle(c, ch.key);
        Toast.makeText(c, getString(on ? R.string.live_fav_added : R.string.live_fav_removed, ch.name), Toast.LENGTH_SHORT).show();
        grid.favouritesChanged();
        details.refresh();
        listAdapter.notifyItemRangeChanged(0, listAdapter.getItemCount());
        resultsAdapter.notifyItemRangeChanged(0, resultsAdapter.getItemCount());
    }

    // ---- a channel's menu (a long press) --------------------------------------------------------------------

    private void menu(Channel ch) {
        if (ch == null || !isAdded()) return;
        Context c = requireContext();
        Sheets.channel(c, lib, ch, new Sheets.ChannelMenu() {
            @Override public void favourite(Channel x) { LiveTvFragment.this.favourite(x); }

            @Override public void hide(Channel x) { LiveTvFragment.this.hide(x); }

            @Override public void similar(Channel x) {
                Sheets.similar(c, lib, x, LiveTvFragment.this::play);
            }

            @Override public void info(Channel x) {
                Guide.Schedule s = lib.schedule(x.key);
                int at = s == null ? -1 : s.at(System.currentTimeMillis());
                Sheets.programme(c, lib, x, at, actions());
            }

            @Override public void quality(Channel v) {
                // The channel on in the guide's picture: the version picked plays at once (the guide's row follows).
                Channel on = inline.live() ? inline.channel() : null;
                if (on != null && lib.familyKeys(v.key).contains(on.key) && !on.key.equals(v.key)) play(v);
            }
        });
    }

    /** Hidden on this phone (Undo brings it back; More, Hidden channels lists them all). */
    private void hide(Channel ch) {
        Context c = requireContext();
        Hidden.hide(c, ch);
        View v = getView();
        if (v == null) return;
        Snackbar.make(v, getString(R.string.live_hidden_one, ch.name), Snackbar.LENGTH_LONG)
                .setAction(R.string.live_undo, x -> Hidden.unhide(c, ch))
                .show();
    }

    // ---- search -------------------------------------------------------------------------------------------------

    private void openSearch() {
        if (!lib.ready()) return;
        searching = true;
        back.setEnabled(true);
        toolbar.setVisibility(View.GONE);
        searchBar.setVisibility(View.VISIBLE);
        stripRow.setVisibility(View.GONE);
        search.requestFocus();
        keyboard(true);
        showBody();
        searchNow();
    }

    private void closeSearch() {
        searching = false;
        back.setEnabled(false);
        keyboard(false);
        search.setText("");
        searchBar.setVisibility(View.GONE);
        toolbar.setVisibility(View.VISIBLE);
        refreshAll();
    }

    private void keyboard(boolean show) {
        InputMethodManager im = (InputMethodManager) requireContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (im == null) return;
        if (show) search.post(() -> im.showSoftInput(search, InputMethodManager.SHOW_IMPLICIT));
        else im.hideSoftInputFromWindow(search.getWindowToken(), 0);
    }

    /** Channels by name and programmes by title or description, worked out off the main thread; the newest wins. */
    private void searchNow() {
        if (!searching) return;
        String q = query.trim();
        int seq = ++searchSeq;
        if (q.isEmpty()) {
            List<Object> items = new ArrayList<>();
            items.add(R.string.live_search_start);
            resultsAdapter.set(items);
            return;
        }
        long now = System.currentTimeMillis();
        App.io.execute(() -> {
            List<Channel> chans = lib.list(Library.ALL, q);
            List<ProgrammeSearch.Hit> progs = lib.searchProgrammes(q, now, SEARCH_PROGRAMMES);
            App.main.post(() -> {
                if (seq != searchSeq || !searching || getView() == null) return;
                List<Object> items = new ArrayList<>();
                if (!chans.isEmpty()) {
                    items.add(getString(R.string.live_search_channels, chans.size()));
                    items.addAll(chans.size() > SEARCH_CHANNELS ? chans.subList(0, SEARCH_CHANNELS) : chans);
                }
                if (!progs.isEmpty()) {
                    items.add(getString(R.string.live_search_programmes));
                    items.addAll(progs);
                }
                if (items.isEmpty()) items.add(R.string.live_search_none);
                resultsAdapter.set(items);
                results.scrollToPosition(0);
            });
        });
    }

    // ---- the list (Now and Next) and the search's results -------------------------------------------------------

    private final class Rows extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        List<Object> items = Collections.emptyList();
        final RowIds ids = new RowIds();

        @SuppressLint("NotifyDataSetChanged")
        void set(List<Object> list) {
            items = list;
            ids.set(rowKeys(list));
            notifyDataSetChanged();
        }

        @Override public int getItemCount() { return items.size(); }

        @Override public long getItemId(int position) { return ids.at(position); }

        @Override public int getItemViewType(int position) {
            Object o = items.get(position);
            return o instanceof Channel ? 1 : o instanceof ProgrammeSearch.Hit ? 2 : o instanceof Integer ? 3 : 0;
        }

        @NonNull @Override public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            Context c = parent.getContext();
            if (type == 1) return new ChannelRow(c);
            if (type == 2) return new ProgrammeRow(c);
            TextView t = Ui.text(c, "", type == 3 ? 15 : 12, type == 3 ? Ui.SOFT : Ui.G_SELECT, true);
            if (type == 3) {
                t.setGravity(Gravity.CENTER);
                t.setPadding(Ui.dp(c, 24), Ui.dp(c, 32), Ui.dp(c, 24), 0);
            } else {
                t.setLetterSpacing(0.12f);
                t.setPadding(Ui.dp(c, 4), Ui.dp(c, 16), 0, Ui.dp(c, 6));
            }
            t.setLayoutParams(new RecyclerView.LayoutParams(-1, -2));
            return new RecyclerView.ViewHolder(t) {};
        }

        @Override public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            Object o = items.get(position);
            if (holder instanceof ChannelRow) ((ChannelRow) holder).bind((Channel) o);
            else if (holder instanceof ProgrammeRow) ((ProgrammeRow) holder).bind((ProgrammeSearch.Hit) o);
            else if (o instanceof Integer) ((TextView) holder.itemView).setText((Integer) o);
            else ((TextView) holder.itemView).setText((String) o);
        }
    }

    /**
     * Pure: the list's rows' keys for their stable ids (RowIds): a channel by its key, a programme found by its channel
     * and start, a heading by its words; the type in front, so a channel and a heading never share one.
     */
    static List<String> rowKeys(List<Object> items) {
        List<String> keys = new ArrayList<>(items.size());
        for (Object o : items) {
            if (o instanceof Channel) keys.add("c" + ((Channel) o).key);
            else if (o instanceof ProgrammeSearch.Hit) {
                ProgrammeSearch.Hit h = (ProgrammeSearch.Hit) o;
                keys.add("p" + h.channel.key + "|" + h.start);
            } else if (o instanceof Integer) keys.add("r" + o);
            else keys.add(o == null ? null : "t" + o);
        }
        return keys;
    }

    /** A channel with its logo, the guide's now (with how far in) and next, and the star. */
    private final class ChannelRow extends RecyclerView.ViewHolder {
        final LinearLayout view;
        final FrameLayout box;
        final TextView initials, name, nowTag, nowTitle, next, uhd;
        final ImageView logo;
        final ProgressBar progress;
        final ImageButton star;
        Channel ch;

        ChannelRow(Context c) {
            super(new LinearLayout(c));
            view = (LinearLayout) itemView;
            view.setGravity(Gravity.CENTER_VERTICAL);
            view.setPadding(Ui.dp(c, 10), Ui.dp(c, 10), Ui.dp(c, 4), Ui.dp(c, 10));
            view.setMinimumHeight(Ui.dp(c, 76));
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(-1, -2);
            lp.bottomMargin = Ui.dp(c, 6);
            view.setLayoutParams(lp);
            box = new FrameLayout(c);
            box.setBackground(Ui.round(c, Ui.GLASS, 12));
            initials = Ui.text(c, "", 14, Ui.SOFT, true);
            initials.setGravity(Gravity.CENTER);
            box.addView(initials, new FrameLayout.LayoutParams(-1, -1));
            logo = new ImageView(c);
            logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
            int p = Ui.dp(c, 5);
            logo.setPadding(p, p, p, p);
            box.addView(logo, new FrameLayout.LayoutParams(-1, -1));
            // A 4K/UHD channel's mark, at the logo's foot.
            uhd = Ui.uhdBadge(c);
            FrameLayout.LayoutParams ul = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
            ul.setMargins(0, 0, Ui.dp(c, 2), Ui.dp(c, 2));
            box.addView(uhd, ul);
            view.addView(box, new LinearLayout.LayoutParams(Ui.dp(c, 52), Ui.dp(c, 52)));
            LinearLayout texts = new LinearLayout(c);
            texts.setOrientation(LinearLayout.VERTICAL);
            texts.setPadding(Ui.dp(c, 14), 0, Ui.dp(c, 6), 0);
            name = TvLook.guideText(c, "", 15.5f, Ui.TEXT, TvLook.TITLE);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(name);
            LinearLayout now = new LinearLayout(c);
            now.setGravity(Gravity.CENTER_VERTICAL);
            nowTag = Ui.text(c, getString(R.string.live_now), 11, Ui.RED, true);
            nowTag.setPadding(0, 0, Ui.dp(c, 6), 0);
            now.addView(nowTag);
            nowTitle = TvLook.guideText(c, "", 13.5f, Ui.SOFT, TvLook.WORDS);
            nowTitle.setSingleLine(true);
            nowTitle.setEllipsize(TextUtils.TruncateAt.END);
            now.addView(nowTitle, new LinearLayout.LayoutParams(0, -2, 1f));
            now.setPadding(0, Ui.dp(c, 3), 0, 0);
            texts.addView(now);
            progress = new ProgressBar(c, null, android.R.attr.progressBarStyleHorizontal);
            progress.setMax(1000);
            progress.setProgressTintList(ColorStateList.valueOf(Ui.RED));
            progress.setProgressBackgroundTintList(ColorStateList.valueOf(Ui.LINE));
            LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(-1, Ui.dp(c, 3));
            pp.topMargin = Ui.dp(c, 4);
            pp.bottomMargin = Ui.dp(c, 3);
            texts.addView(progress, pp);
            next = TvLook.guideText(c, "", 12, TvLook.L3, TvLook.WORDS);
            next.setSingleLine(true);
            next.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(next);
            view.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));
            view.setElevation(Ui.dp(c, 2));
            star = Ui.icon(c, R.drawable.live_ic_star_outline, R.string.live_favourite);
            view.addView(star, new LinearLayout.LayoutParams(Ui.dp(c, 48), Ui.dp(c, 48)));
            view.setOnClickListener(v -> {
                if (ch == null) return;
                if (!searching) selectNow(ch);
                play(ch);
            });
            view.setOnLongClickListener(v -> {
                if (ch != null) menu(ch);
                return true;
            });
            star.setOnClickListener(v -> {
                if (ch != null) favourite(ch);
            });
        }

        void bind(Channel c) {
            ch = c;
            Context ctx = view.getContext();
            boolean sel = mode != COMPACT && !searching && c.key.equals(selKey);
            view.setBackground(plain(ctx, sel));
            int n = lib.number(c);
            name.setText(n > 0 ? n + "  " + c.name : c.name);
            initials.setText(Ui.initials(c.name));
            // Its playlist's logo, else Sky's for its name (a 4K channel with none of its own shows its channel's): on a
            // tile in its own colour, the whole row (its number and name) in that colour too, a touch lighter; with
            // nothing behind it, or on black, on the plain row (LogoTiles); no logo, its initials on glass.
            String pic = Ui.logo(c);
            if (pic == null) {
                box.setBackground(Ui.round(ctx, Ui.GLASS, 12));
                Glide.with(logo).clear(logo);
                initials.setVisibility(View.VISIBLE);
            } else {
                int p = LogoTiles.pad(ctx, 5);
                logo.setPadding(p, p, p, p);
                initials.setVisibility(View.INVISIBLE);
                LogoTiles.show(box, 12, false, logo, pic, LogoTiles.ON_BLACK, cols -> {
                    if (ch != c) return;
                    android.graphics.drawable.Drawable row = LogoTiles.row(ctx, cols, sel, Ui.TEXT, 14);
                    view.setBackground(row != null ? row : plain(ctx, sel));
                    tinted(row != null);
                }, () -> {
                    if (ch != c) return;
                    box.setBackground(Ui.round(ctx, Ui.GLASS, 12));
                    view.setBackground(plain(ctx, sel));
                    tinted(false);
                    initials.setVisibility(View.VISIBLE);
                });
            }
            if (pic == null) tinted(false);
            uhd.setVisibility(Names.uhd(c.name) ? View.VISIBLE : View.GONE);
            boolean fav = Picks.isFavourite(ctx, c.key);
            star.setImageResource(fav ? R.drawable.live_ic_star : R.drawable.live_ic_star_outline);
            star.setImageTintList(ColorStateList.valueOf(fav ? Ui.STAR : 0x80FFFFFF));
            star.setContentDescription(getString(fav ? R.string.live_fav_remove : R.string.live_fav_add));
            Guide.Schedule s = lib.schedule(c.key);
            long now = System.currentTimeMillis();
            int at = s == null ? -1 : s.at(now), nx = s == null ? -1 : s.after(now);
            if (at >= 0) {
                nowTag.setVisibility(View.VISIBLE);
                nowTitle.setText(getString(R.string.live_until, s.title[at], Ui.clock(s.stop[at])));
                progress.setVisibility(View.VISIBLE);
                progress.setProgress((int) (1000 * (now - s.start[at]) / Math.max(1, s.stop[at] - s.start[at])));
            } else {
                nowTag.setVisibility(View.GONE);
                nowTitle.setText(c.group);
                progress.setVisibility(View.GONE);
            }
            if (nx >= 0) {
                next.setVisibility(View.VISIBLE);
                next.setText(getString(R.string.live_next_at, Ui.clock(s.start[nx]), s.title[nx]));
            } else next.setVisibility(View.GONE);
        }

        /** On a row in its logo's colour the red NOW turns white, so it shows on any colour; the line is white on both. */
        private void tinted(boolean coloured) {
            nowTag.setTextColor(coloured ? Ui.TEXT : TvLook.RED);
            TvLook.line(progress);
            next.setTextColor(coloured ? 0xB3FFFFFF : TvLook.L3);
        }
    }

    /** A row with no colour of its own: a card of glass (07's), ringed in white when it is the one chosen. */
    private static android.graphics.drawable.Drawable plain(Context c, boolean selected) {
        return selected ? Ui.touch(c, true, 0, 16) : TvLook.glass(c, 16);
    }

    /** A programme the search found: its title, the channel, the day and time, ON NOW when it is on. */
    private final class ProgrammeRow extends RecyclerView.ViewHolder {
        final TextView title, meta, badge, initials;
        final ImageView logo;
        final FrameLayout box;
        ProgrammeSearch.Hit hit;

        ProgrammeRow(Context c) {
            super(new LinearLayout(c));
            LinearLayout view = (LinearLayout) itemView;
            view.setGravity(Gravity.CENTER_VERTICAL);
            view.setPadding(Ui.dp(c, 10), Ui.dp(c, 8), Ui.dp(c, 12), Ui.dp(c, 8));
            view.setMinimumHeight(Ui.dp(c, 64));
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(-1, -2);
            lp.bottomMargin = Ui.dp(c, 6);
            view.setLayoutParams(lp);
            view.setBackground(TvLook.glass(c, 16));
            box = new FrameLayout(c);
            box.setBackground(Ui.round(c, Ui.GLASS, 10));
            initials = Ui.text(c, "", 12, Ui.SOFT, true);
            initials.setGravity(Gravity.CENTER);
            box.addView(initials, new FrameLayout.LayoutParams(-1, -1));
            logo = new ImageView(c);
            logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
            int p = Ui.dp(c, 4);
            logo.setPadding(p, p, p, p);
            box.addView(logo, new FrameLayout.LayoutParams(-1, -1));
            view.addView(box, new LinearLayout.LayoutParams(Ui.dp(c, 52), Ui.dp(c, 40)));
            LinearLayout texts = new LinearLayout(c);
            texts.setOrientation(LinearLayout.VERTICAL);
            texts.setPadding(Ui.dp(c, 14), 0, Ui.dp(c, 8), 0);
            title = Ui.text(c, "", 15, Ui.TEXT, true);
            title.setSingleLine(true);
            title.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(title);
            meta = Ui.text(c, "", 13, Ui.G_TIME, false);
            meta.setSingleLine(true);
            meta.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(meta);
            view.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));
            badge = Ui.text(c, getString(R.string.live_on_now), 11, Ui.TEXT, true);
            badge.setPadding(Ui.dp(c, 8), Ui.dp(c, 3), Ui.dp(c, 8), Ui.dp(c, 3));
            badge.setBackground(Ui.round(c, Ui.RED, 10));
            badge.setLetterSpacing(0.06f);
            view.addView(badge);
            view.setOnClickListener(v -> {
                if (hit == null) return;
                long now = System.currentTimeMillis();
                Guide.Schedule s = hit.schedule;
                int i = hit.programme;
                if (s.start[i] <= now && now < s.stop[i]) play(hit.channel);
                else Sheets.programme(requireContext(), lib, hit.channel, i, actions());
            });
            view.setOnLongClickListener(v -> {
                if (hit != null) menu(hit.channel);
                return true;
            });
        }

        void bind(ProgrammeSearch.Hit x) {
            hit = x;
            Context c = itemView.getContext();
            Channel ch = x.channel;
            Guide.Schedule s = x.schedule;
            int i = x.programme;
            long now = System.currentTimeMillis();
            boolean on = s.start[i] <= now && now < s.stop[i];
            title.setText(x.title().isEmpty() ? ch.name : x.title());
            meta.setText(getString(R.string.live_search_meta, ch.name, Ui.day(c, s.start[i]), Ui.range(s.start[i], s.stop[i])));
            badge.setVisibility(on ? View.VISIBLE : View.GONE);
            initials.setText(ch.logo.isEmpty() ? Ui.initials(ch.name) : "");
            // The channel's logo on a tile in its own colour, with nothing behind it, or on black (LogoTiles); no logo, its
            // initials on glass.
            int p = LogoTiles.pad(c, 4);
            logo.setPadding(p, p, p, p);
            if (ch.logo.isEmpty()) {
                box.setBackground(Ui.round(c, Ui.GLASS, 10));
                Glide.with(logo).clear(logo);
            } else {
                LogoTiles.show(box, 10, false, logo, ch.logo, LogoTiles.ON_BLACK, () -> {
                    if (hit != x) return;
                    box.setBackground(Ui.round(c, Ui.GLASS, 10));
                    initials.setText(Ui.initials(ch.name));
                });
            }
        }
    }

    // ---- states --------------------------------------------------------------------------------------------

    private View favouritesHint(Context c) {
        LinearLayout v = centred(c);
        ImageView icon = new ImageView(c);
        icon.setImageResource(R.drawable.live_ic_star_outline);
        icon.setImageTintList(ColorStateList.valueOf(Ui.STAR));
        v.addView(icon, new LinearLayout.LayoutParams(Ui.dp(c, 48), Ui.dp(c, 48)));
        TextView t = Ui.text(c, getString(R.string.live_fav_empty), 15, Ui.SOFT, false);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, Ui.dp(c, 12), 0, 0);
        v.addView(t);
        MaterialButton all = new MaterialButton(c);
        all.setText(R.string.live_show_all);
        all.setAllCaps(false);
        all.setTextColor(Ui.G_INK);
        all.setBackgroundTintList(ColorStateList.valueOf(Ui.G_SELECT));
        all.setCornerRadius(Ui.dp(c, 24));
        all.setOnClickListener(x -> pickGroup(Library.ALL));
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(-2, Ui.dp(c, 52));
        gp.topMargin = Ui.dp(c, 16);
        v.addView(all, gp);
        v.setBackgroundColor(0x00000000);
        v.setClickable(true);
        return v;
    }

    private View empty(Context c) {
        LinearLayout v = centred(c);
        ImageView icon = new ImageView(c);
        icon.setImageResource(R.drawable.live_ic_guide);
        icon.setImageTintList(ColorStateList.valueOf(Ui.SOFT));
        v.addView(icon, new LinearLayout.LayoutParams(Ui.dp(c, 64), Ui.dp(c, 64)));
        TextView t = Ui.text(c, getString(R.string.live_empty_title), 20, Ui.TEXT, true);
        t.setPadding(0, Ui.dp(c, 16), 0, Ui.dp(c, 8));
        v.addView(t);
        TextView b = Ui.text(c, getString(R.string.live_empty_body), 15, Ui.SOFT, false);
        b.setGravity(Gravity.CENTER);
        v.addView(b);
        MaterialButton go = new MaterialButton(c);
        go.setText(R.string.live_empty_button);
        go.setCornerRadius(Ui.dp(c, 24));
        go.setOnClickListener(x -> {
            if (getActivity() instanceof MainActivity) ((MainActivity) getActivity()).open(R.id.tab_settings);
        });
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(-2, Ui.dp(c, 52));
        gp.topMargin = Ui.dp(c, 20);
        v.addView(go, gp);
        return v;
    }

    /**
     * The playlist on its way: the players' plain thin white spinner (LoadingRing, no Homefield logo), and its words under
     * it, only once it has taken longer than LoadingRing.SWITCH_QUIET_MS; before that nothing at all.
     */
    static View loadingState(Context c) {
        LinearLayout v = centred(c);
        LoadingRing ring = new LoadingRing(c);
        // Room for the ring at its full size (it is a share of what it is given, at most LoadingRing.RING).
        int box = Math.round(Ui.dp(c, LoadingRing.RING) / LoadingRing.FIT) + 1;
        v.addView(ring, new LinearLayout.LayoutParams(box, box));
        TextView t = Ui.text(c, c.getString(R.string.live_loading), 15, Ui.SOFT, false);
        t.setGravity(Gravity.CENTER);
        t.setAlpha(0f);
        v.addView(t);
        ring.onChange(() -> t.animate().alpha(ring.up() ? 1f : 0f).setDuration(LoadingRing.FADE_IN_MS).start());
        ring.follow(v, true, false, false);
        return v;
    }

    private View failed(Context c) {
        LinearLayout v = centred(c);
        TextView t = Ui.text(c, lib.status(), 16, Ui.TEXT, true);
        t.setGravity(Gravity.CENTER);
        v.addView(t);
        MaterialButton again = new MaterialButton(c);
        again.setText(R.string.live_try_again);
        again.setCornerRadius(Ui.dp(c, 24));
        again.setOnClickListener(x -> lib.refresh(null));
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(-2, Ui.dp(c, 52));
        gp.topMargin = Ui.dp(c, 16);
        v.addView(again, gp);
        return v;
    }

    private static LinearLayout centred(Context c) {
        LinearLayout v = new LinearLayout(c);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setGravity(Gravity.CENTER);
        v.setPadding(Ui.dp(c, 32), 0, Ui.dp(c, 32), Ui.dp(c, 48));
        return v;
    }
}
