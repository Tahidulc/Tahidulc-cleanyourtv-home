package com.gathin.broadcast;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.widget.OverScroller;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The match centre, drawn the same on the TV and the phone: a live score header with the clock as the picture has it,
 * "Synced to picture · -38 s" with its nudges, and the tabs: Timeline (goals, cards, substitutions, VAR and each half's
 * end, each with its minute, player and assist), Stats (possession, shots, on target, corners, fouls, offsides, saves as
 * split bars), Line-ups (each formation on a small pitch, the players' photos where the app has them, the benches), Table
 * (around both clubs, the score as the picture has it counted in) and Other scores. Everything it is given is what the
 * picture has reached (PictureSync): it draws, it decides nothing about time.
 *
 * <p>Its shapes: TV_PIP, the TV's own (the default): the live picture squeezed back into a window top left
 * (MatchWindow, the app moves the picture), the tab's panel beside it, the header, the tabs and a second panel under it,
 * in frosted silver glass over a blurred still of the match (GlassBackdrop, behind this view); TV_FULL, over the whole
 * picture as the TV's see-through overlay (the overview's four cards as in the family's
 * mock-up, translucent so the match shows through); TV_COMPACT, a column down the right of the picture; PHONE, a column
 * filling its place (under the picture upright, beside it on its side). The TV's remote: Left and Right the tabs, Up and
 * Down scroll (Up at the top goes to the sync line, where Left and Right nudge the delay), OK the smaller or larger shape;
 * Back is the app's (it closes it). The phone's touch: the tabs, the nudges, a drag to scroll.
 *
 * <p>Its look is the launcher's Sports page (its Match Centre): the night's navy, glass panels with a faint white rim, the
 * stage in the two clubs' colours behind the score, the tabs in a dark track with the shown one lit, the small spaced
 * capitals over each part, the live red and the gold. The line-ups are the phone's Sports player cards (the panel cut at
 * its corners in the club's colours, the photo rising out of it, the number on its coin, the first name small and the
 * surname large), by the lines of each formation and the bench under them. A strip of the other scores runs under the
 * header (on the TV's larger shape along its foot) on every tab but their own.
 */
public final class MatchCentreView extends View {
    /** Its shapes. */
    public static final int TV_FULL = 0, TV_COMPACT = 1, PHONE = 2, TV_PIP = 3;
    /** The tabs, as each shape lists them. */
    public static final String OVERVIEW = "Overview", TIMELINE = "Timeline", STATS = "Stats", LINEUPS = "Line-ups",
            TABLE = "Table", OTHERS = "Other scores";
    static final String[] TV_TABS = {OVERVIEW, STATS, LINEUPS, TABLE, OTHERS, TIMELINE};
    static final String[] COLUMN_TABS = {TIMELINE, STATS, LINEUPS, TABLE, OTHERS};
    /** The two sides' colours on the bars and the pitch (as the mock-ups: home blue, away white); the launcher's live red and gold. */
    static final int HOME = 0xFF4D8DFF, AWAY = 0xFFE9ECF2, GOLD = 0xFFFFD04D, LIVE = 0xFFFF3B4A, GREEN = 0xFF3DDC84,
            YELLOW_CARD = 0xFFF7D31E, RED_CARD = 0xFFE5322D, DIM = 0xB3FFFFFF, FAINT = 0x8CFFFFFF;
    /** The launcher's Sports page: its night, the glass panels and their rim, the stage's middle, the tabs' track and chips. */
    static final int NIGHT = 0xFF11154A, NIGHT_MID = 0xFF1D2378, STAGE_MID = 0x4D171A5C, GLASS_TOP = 0x21FFFFFF,
            GLASS_FOOT = 0x0DFFFFFF, RIM = 0x3DFFFFFF, TRACK = 0x40000000, TAB_ON = 0x2EFFFFFF, TAB_FOCUS = 0x47FFFFFF,
            CHIP = 0x59000000, LIVE_CHIP = 0xE6E0263A, SLIM_TOP = 0x26FFFFFF, SLIM_FOOT = 0x0FFFFFFF, SLIM_RIM = 0x38FFFFFF;

    /** What the view is told it can do: nudge the delay a step (-1 sooner, +1 later); the shape changed; lineups wanted. */
    public interface Listener {
        void nudge(int steps);

        default void shapeChanged(int shape) { }

        /** The Line-ups tab was shown (its photos can be fetched now). */
        default void lineupsShown() { }

        /** The phone's: the panel's own hide (on its side). */
        default void hide() { }
    }

    private Listener listener;
    private int shape = PHONE;
    private String[] tabs = COLUMN_TABS;
    private int tab;
    /** The TV's remote on the tabs (0) or the sync line (1). */
    private int focus;
    private final Map<String, Float> scroll = new HashMap<>();
    private float contentH, viewportH;
    private boolean canHide;

    // ---- what it shows -------------------------------------------------------------------------------------------------

    private PictureSync.Shown shown = new PictureSync.Shown();
    private MatchFeed.Summary sum;
    private List<MatchFeed.Other> others = new ArrayList<>();
    private Bitmap homeCrest, awayCrest;
    private final Map<String, Bitmap> photos = new HashMap<>();
    private LineupsBar.Team homeTeam, awayTeam;
    private String teamsFor = "";
    private List<FullTime.Club> table;
    private boolean hasTable;
    /** What is worked out of the shown once it changes (not on each draw: the clock's tick draws only). */
    private String contentKey = "", describedFor = null;
    private List<String[]> rowsAll = new ArrayList<>(), rowsKey = new ArrayList<>();
    private Map<String, Marks> marks = new HashMap<>();
    private String scorersWords = "";
    private final List<String[]> lineWords = new ArrayList<>();
    /** The tabs' places (reused), the foot's fade and the photos' shaders (made once each). */
    private final List<RectF> tabPool = new ArrayList<>();
    private LinearGradient fade;
    private float fadeFor = -1;
    private int fadeShape = -1;
    private final Map<Bitmap, BitmapShader> shaders = new HashMap<>();
    /** The players' names under them on the pitch (not on the overview's small one). */
    private boolean namesOnPitch = true;
    /** The glass (a top-to-bottom gradient of 0 to 1, stretched to each panel), the slim cards' and the stage's ground. */
    private final LinearGradient glass = new LinearGradient(0, 0, 0, 1, GLASS_TOP, GLASS_FOOT, Shader.TileMode.CLAMP),
            slim = new LinearGradient(0, 0, 0, 1, SLIM_TOP, SLIM_FOOT, Shader.TileMode.CLAMP);
    private LinearGradient stage, ground;
    private float groundFor = -1;
    /** Each side's card colours, its players' names split (first, surname, in full) and the cards' shapes by size. */
    private SquadLook homeLook = SquadLook.of("", ""), awayLook = SquadLook.of("", "");
    private final java.util.IdentityHashMap<Object, String[]> names = new java.util.IdentityHashMap<>();
    private final Paint panelFill = new Paint(Paint.ANTI_ALIAS_FLAG), panelRim = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** Where the strip of other scores was drawn (a tap there opens their tab). */
    private final RectF stripRect = new RectF();

    // ---- drawing ------------------------------------------------------------------------------------------------------

    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG),
            photo = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    /** The words (the launcher's Inter once the app gives it: fonts()); the score and the cards' names in Outfit. */
    private Typeface w700, w600, w500;
    private final Typeface w800, nameBold, nameLight;
    private final RectF r = new RectF(), r2 = new RectF();
    private final Path path = new Path();
    private final Matrix matrix = new Matrix();
    /** Where the touchable parts were drawn: the tabs, the nudges, the hide. */
    private final List<RectF> tabRects = new ArrayList<>();
    private final RectF sooner = new RectF(), later = new RectF(), hideRect = new RectF(), contentRect = new RectF(),
            headerRect = new RectF();
    private float u;
    private final float density;
    private LinearGradient scrim;
    private float scrimFor = -1;

    public MatchCentreView(Context c) {
        super(c);
        density = c.getResources().getDisplayMetrics().density;
        w800 = Outfit.at(c, 800);
        w700 = Outfit.at(c, 700);
        w600 = Outfit.at(c, 600);
        w500 = Outfit.at(c, 500);
        nameBold = w700;
        nameLight = w500;
        line.setStyle(Paint.Style.STROKE);
        setFocusable(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        scroller = new OverScroller(c);
    }

    public void setListener(Listener l) {
        listener = l;
    }

    /** The app's own words (the launcher's Inter: regular and semibold); Outfit stays for the score and the cards' names. */
    public void fonts(Typeface regular, Typeface semi) {
        if (regular != null) w500 = regular;
        if (semi != null) {
            w600 = semi;
            w700 = semi;
        }
        invalidate();
    }

    /** Its shape (TV_PIP, TV_FULL, TV_COMPACT, PHONE); canHide: the phone's hide button (on its side). */
    public void shape(int s, boolean canHide) {
        int was = shape;
        shape = s;
        this.canHide = canHide;
        String now = tabs[Math.min(tab, tabs.length - 1)];
        tabs = s == TV_FULL || s == TV_PIP ? TV_TABS : COLUMN_TABS;
        tab = 0;
        // the tab chosen is kept across the shapes; until one is chosen, each shape opens on its first
        if (tabChosen) for (int i = 0; i < tabs.length; i++) if (tabs[i].equals(now)) tab = i;
        if (was != s) scroll.clear();
        invalidate();
    }

    public int shape() {
        return shape;
    }

    public String tab() {
        return tabs[tab];
    }

    /** The tab shown (by its name); false when this shape has none such. */
    public boolean tab(String name) {
        for (int i = 0; i < tabs.length; i++) {
            if (tabs[i].equals(name)) {
                setTab(i);
                return true;
            }
        }
        return false;
    }

    private boolean tabChosen;

    private void setTab(int i) {
        tabChosen = true;
        tab = Math.max(0, Math.min(tabs.length - 1, i));
        scroller.forceFinished(true);
        if (LINEUPS.equals(tabs[tab]) || OVERVIEW.equals(tabs[tab])) {
            if (listener != null) listener.lineupsShown();
        }
        invalidate();
    }

    /** The match centre as the picture has it now, and what never changes in a game (names, line-ups, the table as it stood). */
    public void show(PictureSync.Shown s, MatchFeed.Summary latest) {
        shown = s == null ? new PictureSync.Shown() : s;
        String key = contentKey(shown);
        if (!key.equals(contentKey)) {
            contentKey = key;
            rowsAll = statRows(shown.stats, true);
            rowsKey = statRows(shown.stats, false);
            marks = marks(shown.lines);
            scorersWords = scorers(shown.lines);
            lineWords.clear();
            for (PictureSync.Line l : shown.lines) {
                lineWords.add(MatchFeed.END.equals(l.e.kind) ? new String[]{endWords(l.e, l), ""} : words(l.e));
            }
        }
        if (latest != null) {
            sum = latest;
            String teamsKey = latest.gameId + "|" + latest.home.lineup.size() + "|" + latest.away.lineup.size() + "|"
                    + latest.home.formation + latest.away.formation;
            if (!teamsKey.equals(teamsFor)) {
                teamsFor = teamsKey;
                homeTeam = LineupsBar.team(latest.home.shortName, latest.home.formation, latest.home.lineup, null, null);
                awayTeam = LineupsBar.team(latest.away.shortName, latest.away.formation, latest.away.lineup, null, null);
                homeLook = SquadLook.of(latest.home.colour, latest.home.alt);
                awayLook = SquadLook.of(latest.away.colour, latest.away.alt);
                names.clear();
                nameAll(homeTeam, latest.home);
                nameAll(awayTeam, latest.away);
                // the stage behind the score: the home side's colour on the left, the away side's on the right, the night between
                int hc = SquadLook.hex(latest.home.colour), ac = SquadLook.hex(latest.away.colour);
                stage = new LinearGradient(0, 0, 1, 0, new int[]{hc != 0 ? (hc & 0xFFFFFF) | 0x8C000000 : 0x40243A9A,
                        STAGE_MID, STAGE_MID, ac != 0 ? (ac & 0xFFFFFF) | 0x73000000 : 0x40243A9A}, null, Shader.TileMode.CLAMP);
            }
            hasTable = latest.table != null;
            table = liveTable(latest, shown);
        }
        // what a screen reader says changes with the content (not each second of the clock)
        if (!key.equals(describedFor)) {
            describedFor = key;
            setContentDescription(describe());
        }
        invalidate();
    }

    /** Each player's names worked out once (first, surname, in full): the cards draw them every second of the clock. */
    private void nameAll(LineupsBar.Team t, MatchFeed.Side side) {
        for (String[] row : side.lineup) names.put(row, parts(row[LineupsBar.P_NAME], LineupsBar.label(row[LineupsBar.P_POSITION])));
        if (t == null) return;
        for (List<LineupsBar.Player> line : t.lines) {
            for (LineupsBar.Player p : line) {
                String full = p.name;
                for (String[] row : side.lineup) {
                    if (!p.espnId.isEmpty() && row[LineupsBar.P_ID].equals(p.espnId)) full = row[LineupsBar.P_NAME];
                }
                names.put(p, parts(full, p.pos));
            }
        }
    }

    /**
     * Pure: a player as his card has him: {first names, surname, in full, initials, position} ("Erling Haaland", "F":
     * "Erling", "Haaland", "Erling Haaland", "EH", "F").
     */
    static String[] parts(String full, String position) {
        String n = full == null ? "" : full.trim();
        String last = surname(n);
        String first = n.length() > last.length() ? n.substring(0, n.length() - last.length()).trim() : "";
        String initials = (first.isEmpty() ? "" : first.substring(0, 1)) + (last.isEmpty() ? "" : last.substring(0, 1));
        return new String[]{first, last, n, initials.toUpperCase(Locale.ROOT), position == null ? "" : position};
    }

    /** Pure: what of the shown changes more than the clock (the timeline, the score, the stats read). */
    static String contentKey(PictureSync.Shown s) {
        return s.lines.size() + "|" + (s.lines.isEmpty() ? "" : s.lines.get(0).e.id) + "|" + s.home + "-" + s.away + "|"
                + (s.stats == null ? 0 : System.identityHashCode(s.stats));
    }

    /** Pure: the table with the score as the picture has it counted in (ESPN keeps a game being played out of it). */
    static List<FullTime.Club> liveTable(MatchFeed.Summary s, PictureSync.Shown shown) {
        if (s == null || s.table == null) return null;
        if (shown == null || shown.phase == PictureSync.PRE) return FullTime.sorted(copy(s.table));
        boolean included = false;
        if (shown.phase == PictureSync.OVER && s.over()) {
            FullTime.Club h = FullTime.find(s.table, s.home.id);
            included = FullTime.included(FullTimeFeed.base(s.gameId), h == null ? -1 : h.p);
        }
        List<FullTime.Club> t = FullTime.after(s.table, s.home.id, s.away.id, shown.home, shown.away, included);
        return t != null ? t : FullTime.sorted(copy(s.table));
    }

    private static List<FullTime.Club> copy(List<FullTime.Club> t) {
        List<FullTime.Club> out = new ArrayList<>();
        for (FullTime.Club c : t) {
            FullTime.Club x = c.copy();
            x.before = c.rank;
            out.add(x);
        }
        return out;
    }

    public void others(List<MatchFeed.Other> list) {
        others = list == null ? new ArrayList<>() : list;
        stripWords.clear();
        for (MatchFeed.Other o : others) stripWords.add(stripWords(o));
        invalidate();
    }

    /** The strip's words for each other game, made when they come (not on each draw). */
    private final List<String[]> stripWords = new ArrayList<>();

    /** Pure: a game's words on the strip: {home's letters, the score (" v " before it), away's letters, its minute or time}. */
    static String[] stripWords(MatchFeed.Other o) {
        String ha = o.homeAbbr.isEmpty() ? LineupsBar.initialsOf(o.home) : o.homeAbbr;
        String aa = o.awayAbbr.isEmpty() ? LineupsBar.initialsOf(o.away) : o.awayAbbr;
        boolean pre = "pre".equals(o.state);
        return new String[]{ha, pre ? "  v  " : "  " + o.homeScore + "–" + o.awayScore + "  ", aa,
                pre ? kickoffWords(o.kickoff) : shortDetail(o.detail)};
    }

    public void crests(Bitmap home, Bitmap away) {
        homeCrest = home;
        awayCrest = away;
        invalidate();
    }

    /** The players' photos by ESPN's id (made small already). */
    public void photos(Map<String, Bitmap> byId) {
        if (byId != null) photos.putAll(byId);
        invalidate();
    }

    /** What a screen reader says of it. */
    String describe() {
        if (sum == null) return "Match centre";
        return "Match centre. " + sum.home.shortName + " " + shown.home + ", " + sum.away.shortName + " " + shown.away + ". "
                + clockWords() + ". " + PictureSync.words(shown.delayMs, shown.exact);
    }

    private String clockWords() {
        switch (shown.phase) {
            case PictureSync.PRE: return "Before kick-off";
            case PictureSync.OVER: return "Full time";
            case PictureSync.BREAK: return "Half time";
            default: return shown.clock + (shown.added.isEmpty() ? "" : " " + shown.added);
        }
    }

    // ---- the remote (the TV) ---------------------------------------------------------------------------------------------

    /** A key of the TV's remote while it is up: true when it took it. Back is the app's. */
    public boolean key(int code) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT: {
                int step = code == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1;
                if (focus == 1) {
                    if (listener != null) listener.nudge(step);
                } else {
                    setTab(Math.max(0, Math.min(tabs.length - 1, tab + step)));
                }
                invalidate();
                return true;
            }
            case KeyEvent.KEYCODE_DPAD_UP:
                if (focus == 1) return true;
                if (scrollOf() > 0) scrollBy(-scrollStep());
                else focus = 1;
                invalidate();
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (focus == 1) focus = 0;
                else scrollBy(scrollStep());
                invalidate();
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
                return ok();
            default:
                return false;
        }
    }

    /** OK: the TV's next shape (the picture in its window, the see-through overlay, the column down the right). */
    public boolean ok() {
        if (shape == PHONE) return false;
        shape(nextShape(shape), false);
        if (listener != null) listener.shapeChanged(shape);
        return true;
    }

    /** Pure: OK's next shape on the TV: the window, then the see-through overlay, then the column, then the window again. */
    static int nextShape(int s) {
        return s == TV_PIP ? TV_FULL : s == TV_FULL ? TV_COMPACT : TV_PIP;
    }

    /** Whether it is drawn as frosted glass over a backdrop (the TV's window shape, the phone upright). */
    public boolean glassy() {
        return shape == TV_PIP || shape == PHONE && !canHide;
    }

    /** Where the remote is: 0 the tabs, 1 the sync line. */
    public int focus() {
        return focus;
    }

    private float scrollStep() {
        return Math.max(80 * u, viewportH * 0.6f);
    }

    private float scrollOf() {
        Float f = scroll.get(tabs[tab]);
        return f == null ? 0 : f;
    }

    private void scrollBy(float dy) {
        float most = Math.max(0, contentH - viewportH);
        scroll.put(tabs[tab], Math.max(0, Math.min(most, scrollOf() + dy)));
    }

    // ---- touch (the phone) ---------------------------------------------------------------------------------------------

    private final OverScroller scroller;
    private float downX, downY, lastY;
    private boolean dragging;
    private android.view.VelocityTracker velocity;

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        if (shape != PHONE) return super.onTouchEvent(e);
        if (velocity == null) velocity = android.view.VelocityTracker.obtain();
        velocity.addMovement(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                scroller.forceFinished(true);
                downX = e.getX();
                downY = lastY = e.getY();
                dragging = false;
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!dragging && Math.abs(e.getY() - downY) > 8 * density) {
                    dragging = true;
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                if (dragging) {
                    scrollBy(lastY - e.getY());
                    lastY = e.getY();
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (dragging) {
                    velocity.computeCurrentVelocity(1000);
                    float v = -velocity.getYVelocity();
                    int most = (int) Math.max(0, contentH - viewportH);
                    scroller.fling(0, (int) scrollOf(), 0, (int) v, 0, 0, 0, most);
                    postInvalidateOnAnimation();
                } else {
                    tap(downX, downY);
                }
                velocity.recycle();
                velocity = null;
                return true;
            case MotionEvent.ACTION_CANCEL:
                if (velocity != null) {
                    velocity.recycle();
                    velocity = null;
                }
                return true;
            default:
                return true;
        }
    }

    @Override public boolean performClick() {
        return super.performClick();
    }

    /** A tap at (x, y): a tab, a nudge, the hide. */
    void tap(float x, float y) {
        performClick();
        for (int i = 0; i < tabRects.size(); i++) {
            if (tabRects.get(i).contains(x, y)) {
                setTab(i);
                return;
            }
        }
        if (stripRect.contains(x, y)) {
            tab(OTHERS);
        } else if (inflate(sooner).contains(x, y)) {
            if (listener != null) listener.nudge(-1);
        } else if (inflate(later).contains(x, y)) {
            if (listener != null) listener.nudge(1);
        } else if (canHide && inflate(hideRect).contains(x, y)) {
            if (listener != null) listener.hide();
        }
        invalidate();
    }

    private RectF inflate(RectF a) {
        r2.set(a.left - 6 * density, a.top - 8 * density, a.right + 6 * density, a.bottom + 8 * density);
        return r2;
    }

    @Override public void computeScroll() {
        if (scroller.computeScrollOffset()) {
            scroll.put(tabs[tab], (float) scroller.getCurrY());
            postInvalidateOnAnimation();
        }
    }

    // ---- drawing -------------------------------------------------------------------------------------------------------

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        tabRects.clear();
        sooner.setEmpty();
        later.setEmpty();
        hideRect.setEmpty();
        stripRect.setEmpty();
        if (shape == TV_FULL) {
            float s = h / 1080f;
            u = s * 1.6f;
            drawTvFull(c, w, h, s);
        } else if (shape == TV_PIP) {
            float s = h / 1080f;
            u = s * 1.6f;
            drawTvPip(c, w, h, s);
        } else if (shape == TV_COMPACT) {
            float s = h / 1080f;
            u = s * 1.5f;
            float pw = 600 * s, m = 36 * s;
            // the launcher's night under its glass, see-through enough that the match shows behind it
            r.set(w - pw - m, m, w - m, h - m);
            fill.setColor(0xD911154A);
            c.drawRoundRect(r, 30 * s, 30 * s, fill);
            glassPanel(c, r.left, r.top, r.right, r.bottom, 30 * s, Math.max(1, 1.5f * s));
            column(c, r.left + 22 * s, r.top + 18 * s, r.right - 22 * s, r.bottom - 14 * s, true);
        } else {
            u = density;
            if (!canHide) {
                // upright under the picture: glass over the backdrop behind this view (GlassBackdrop)
                phoneUnder(c, 16 * u, 10 * u, w - 16 * u, h);
                return;
            }
            // the night, a little lighter at the top as the launcher's page is
            if (ground == null || groundFor != h) {
                ground = new LinearGradient(0, 0, 0, h, NIGHT_MID, NIGHT, Shader.TileMode.CLAMP);
                groundFor = h;
            }
            fill.setShader(ground);
            c.drawRect(0, 0, w, h, fill);
            fill.setShader(null);
            column(c, 16 * u, 10 * u, w - 16 * u, h, false);
        }
    }

    // ---- the launcher's parts: the glass, the stage, the labels ------------------------------------------------------------

    /** A glass panel as the launcher's Sports page draws them: white a little at the top, less at the foot, a faint rim. */
    private void glassPanel(Canvas c, float l, float t, float rt, float b, float rad, float rim) {
        panel(c, glass, RIM, l, t, rt, b, rad, rim);
    }

    /** A slim card (the launcher's Tonight cards): a little more white than the panels, a brighter rim. */
    private void slimCard(Canvas c, float l, float t, float rt, float b, float rad, float rim) {
        panel(c, slim, SLIM_RIM, l, t, rt, b, rad, rim);
    }

    private void panel(Canvas c, LinearGradient g, int rimColour, float l, float t, float rt, float b, float rad, float rim) {
        r.set(l, t, rt, b);
        matrix.setScale(1, Math.max(1, b - t));
        matrix.postTranslate(0, t);
        g.setLocalMatrix(matrix);
        fill.setShader(g);
        c.drawRoundRect(r, rad, rad, fill);
        fill.setShader(null);
        line.setColor(rimColour);
        line.setStrokeWidth(rim);
        c.drawRoundRect(r, rad, rad, line);
    }

    /** The stage behind the score: the clubs' colours either side, the night between (the launcher's match of the day). */
    private void stagePanel(Canvas c, float l, float t, float rt, float b, float rad, float rim) {
        if (glassy()) {
            // the glass, the clubs' colours a little through it
            frost(c, l, t, rt, b, rad, rim);
            if (stage != null) {
                r.set(l, t, rt, b);
                matrix.setScale(Math.max(1, rt - l), 1);
                matrix.postTranslate(l, 0);
                stage.setLocalMatrix(matrix);
                fill.setShader(stage);
                fill.setAlpha(120);
                c.drawRoundRect(r, rad, rad, fill);
                fill.setShader(null);
                fill.setAlpha(255);
            }
            return;
        }
        r.set(l, t, rt, b);
        if (stage != null) {
            matrix.setScale(Math.max(1, rt - l), 1);
            matrix.postTranslate(l, 0);
            stage.setLocalMatrix(matrix);
            fill.setShader(stage);
        } else {
            fill.setColor(0x40243A9A);
        }
        c.drawRoundRect(r, rad, rad, fill);
        fill.setShader(null);
        line.setColor(RIM);
        line.setStrokeWidth(rim);
        c.drawRoundRect(r, rad, rad, line);
    }

    /** The small spaced capitals over a part ("MATCH STATS"), as the launcher names its rows; the line under it. */
    private float label(Canvas c, String s, float x, float y, float size) {
        text.setTypeface(w600);
        text.setTextSize(size);
        text.setLetterSpacing(0.11f);
        text.setColor(0xBFFFFFFF);
        c.drawText(s, x, y + size, text);
        text.setLetterSpacing(0f);
        return y + size * 1.9f;
    }

    // ---- the TV's full overlay ---------------------------------------------------------------------------------------------

    private void drawTvFull(Canvas c, int w, int h, float s) {
        // the launcher's night over the picture, deeper at the top behind the header, so the match shows through
        if (scrimFor != h) {
            scrim = new LinearGradient(0, 0, 0, h, new int[]{0xE611154A, 0x9911154A, 0x8C11154A},
                    new float[]{0f, 0.28f, 1f}, Shader.TileMode.CLAMP);
            scrimFor = h;
        }
        fill.setShader(scrim);
        c.drawRect(0, 0, w, h, fill);
        fill.setShader(null);
        float x0 = 90 * s, x1 = w - 90 * s;
        headerRect.set(x0, 30 * s, x1, 170 * s);
        tvHeader(c, x0, 30 * s, x1, s);
        // the tabs, and the way back
        float ty = 194 * s;
        tabsRow(c, x0, ty, 64 * s, s * 1.55f, true);
        text.setTypeface(w500);
        text.setTextSize(22 * s);
        text.setColor(0xB3FFFFFF);
        text.setTextAlign(Paint.Align.RIGHT);
        c.drawText("OK: smaller  ·  Back: the match", x1, ty + 41 * s, text);
        text.setTextAlign(Paint.Align.LEFT);
        String t = tabs[tab];
        boolean strip = !OTHERS.equals(t) && !OVERVIEW.equals(t) && !others.isEmpty();
        float top = 290 * s, bottom = h - (strip ? 128 : 60) * s;
        if (strip) strip(c, x0, h - 108 * s, x1, 60 * s, s * 1.5f);
        if (OVERVIEW.equals(t)) {
            float[][] cols = {{90, 430}, {540, 370}, {930, 500}, {1450, 380}};
            float k = w / 1920f;
            String[] titles = {"MATCH STATS", "LINE-UPS", "TABLE", "OTHER SCORES"};
            for (int i = 0; i < 4; i++) {
                float cx = cols[i][0] * k;
                float cw = cols[i][1] * k;
                card(c, cx, top, cx + cw, bottom, 30 * s);
                float iy = label(c, titles[i], cx + 30 * s, top + 26 * s, 19 * s) + 4 * s;
                float ix0 = cx + 30 * s, ix1 = cx + cw - 30 * s;
                c.save();
                c.clipRect(cx, top, cx + cw, bottom - 10 * s);
                switch (i) {
                    case 0: stats(c, ix0, iy + 8 * s, ix1, false); break;
                    case 1: lineups(c, ix0, iy, ix1, bottom - 24 * s, true); break;
                    case 2: table(c, ix0 - 16 * s, iy, ix1 + 16 * s, true); break;
                    default: othersList(c, ix0, iy + 4 * s, ix1, bottom - 20 * s); break;
                }
                c.restore();
            }
            contentH = viewportH = 0;
            return;
        }
        float cw = LINEUPS.equals(t) ? 1500 * s : 1060 * s, cx = (w - cw) / 2f;
        card(c, cx, top, cx + cw, bottom, 30 * s);
        contentRect.set(cx, top + 24 * s, cx + cw, bottom - 16 * s);
        content(c, t, cx + 40 * s, cx + cw - 40 * s, contentRect);
    }

    // ---- the frosted silver glass (the TV's window shape, the phone upright) ---------------------------------------------

    /** Under the white (text stays readable on a bright still), the white, the shadow's two steps; the window's silver rim. */
    static final int FROST_UNDER = 0x47000000, FROST_WHITE = 0x2BFFFFFF, SHADOW_NEAR = 0x1F000000, SHADOW_FAR = 0x14000000,
            WINDOW_RIM = 0xE6DDE3EC, WINDOW_EDGE = 0x8CFFFFFF;
    /** The sheen across it (top left to bottom right) and the rim's light (bright at the top and left, faint at the foot). */
    private final LinearGradient sheen = new LinearGradient(0, 0, 1, 1, new int[]{0x33FFFFFF, 0x08FFFFFF, 0x00FFFFFF, 0x12FFFFFF},
            new float[]{0f, 0.4f, 0.7f, 1f}, Shader.TileMode.CLAMP),
            edge = new LinearGradient(0, 0, 1, 1, new int[]{0xE6FFFFFF, 0x47FFFFFF, 0x1AFFFFFF}, new float[]{0f, 0.3f, 1f},
                    Shader.TileMode.CLAMP);

    /**
     * A frosted silver glass panel over the backdrop: a soft shadow, a little dark then white over what is behind it, a
     * sheen across it, and the liquid rim (a bright top and left edge, a fainter foot). Nothing made here.
     */
    private void frost(Canvas c, float l, float t, float rt, float b, float rad, float rim) {
        float sh = Math.max(2f, rad / 5f);
        r.set(l, t + sh, rt, b + sh);
        fill.setColor(SHADOW_FAR);
        c.drawRoundRect(r, rad, rad, fill);
        r.set(l, t + sh / 2, rt, b + sh / 2);
        fill.setColor(SHADOW_NEAR);
        c.drawRoundRect(r, rad, rad, fill);
        r.set(l, t, rt, b);
        fill.setColor(FROST_UNDER);
        c.drawRoundRect(r, rad, rad, fill);
        fill.setColor(FROST_WHITE);
        c.drawRoundRect(r, rad, rad, fill);
        matrix.setScale(Math.max(1, rt - l), Math.max(1, b - t));
        matrix.postTranslate(l, t);
        sheen.setLocalMatrix(matrix);
        fill.setShader(sheen);
        c.drawRoundRect(r, rad, rad, fill);
        fill.setShader(null);
        edge.setLocalMatrix(matrix);
        line.setShader(edge);
        line.setStrokeWidth(rim);
        r.inset(rim / 2, rim / 2);
        c.drawRoundRect(r, rad, rad, line);
        line.setShader(null);
    }

    // ---- the TV's window: the picture squeezed back, the match centre round it ---------------------------------------------

    private int[] pipWin = new int[4];
    private int pipFor = -1;
    private String pipTab;
    private String[] pipPanels = MatchWindow.panels(OVERVIEW);

    /** A part's title over its panel. */
    static String title(String part) {
        switch (part) {
            case STATS: return "MATCH STATS";
            case LINEUPS: return "LINE-UPS";
            case TABLE: return "TABLE";
            case OTHERS: return "OTHER SCORES";
            default: return "TIMELINE";
        }
    }

    /**
     * The picture in its window top left (the app's own, under this view: only its rim is drawn here), the tab's panel
     * beside it, the score's header, the tabs and a second panel under it. The backdrop behind is GlassBackdrop's.
     */
    private void drawTvPip(Canvas c, int w, int h, float s) {
        int key = w * 65536 + h;
        if (pipFor != key) {
            pipFor = key;
            pipWin = MatchWindow.window(w, h);
        }
        if (!tabs[tab].equals(pipTab)) {
            pipTab = tabs[tab];
            pipPanels = MatchWindow.panels(pipTab);
        }
        float m = MatchWindow.margin(h), gap = 30 * s, wl = pipWin[0], wt = pipWin[1], wr = pipWin[2], wb = pipWin[3];
        float rad = MatchWindow.RADIUS * h, rim = Math.max(2f, MatchWindow.RIM * h);
        // the window's cool silver rim, a thin bright edge inside it
        r.set(wl - rim / 2, wt - rim / 2, wr + rim / 2, wb + rim / 2);
        line.setColor(WINDOW_RIM);
        line.setStrokeWidth(rim);
        c.drawRoundRect(r, rad + rim / 2, rad + rim / 2, line);
        r.set(wl + 0.5f, wt + 0.5f, wr - 0.5f, wb - 0.5f);
        line.setColor(WINDOW_EDGE);
        line.setStrokeWidth(1f);
        c.drawRoundRect(r, rad, rad, line);
        float px0 = wr + gap, px1 = w - m, prad = 24 * s;
        // under the picture: the header, the tabs and the way back
        float hs = s * 0.74f, hy = wb + gap;
        headerRect.set(wl, hy, wr, hy + 140 * hs);
        tvHeader(c, wl, hy, wr, hs);
        float ty = hy + 140 * hs + 24 * s, th = 58 * s;
        tabsRow(c, wl, ty, th, s * 1.4f, true);
        float tabsEnd = lastTabRight();
        text.setTypeface(w500);
        text.setTextSize(20 * s);
        text.setColor(0xB3FFFFFF);
        String hint = "OK: see-through  ·  Back: full screen";
        if (tabsEnd + 24 * s + text.measureText(hint) <= wr) {
            text.setTextAlign(Paint.Align.RIGHT);
            OkKey.text(c, hint, wr, ty + th / 2 + 7 * s, text);
            text.setTextAlign(Paint.Align.LEFT);
        }
        // beside the picture: the tab's own panel, scrolled with Up and Down
        card(c, px0, wt, px1, wb, prad);
        float iy = label(c, title(pipPanels[0]), px0 + 30 * s, wt + 26 * s, 19 * s) + 4 * s;
        contentRect.set(px0, iy, px1, wb - 14 * s);
        content(c, pipPanels[0], px0 + 30 * s, px1 - 30 * s, contentRect);
        // under it: the second panel, as much as fits
        float ly = hy, lb = h - m;
        card(c, px0, ly, px1, lb, prad);
        float liy = label(c, title(pipPanels[1]), px0 + 28 * s, ly + 20 * s, 17 * s) + 2 * s;
        float was = u;
        u = 1.2f * s;
        c.save();
        c.clipRect(px0, liy - 4 * s, px1, lb - 8 * s);
        if (OTHERS.equals(pipPanels[1])) othersList(c, px0 + 22 * s, liy, px1 - 22 * s, lb - 10 * s);
        else timeline(c, px0 + 22 * s, liy, px1 - 22 * s);
        c.restore();
        u = was;
    }

    private float lastTabRight() {
        return tabRects.isEmpty() ? 0 : tabRects.get(tabRects.size() - 1).right;
    }

    // ---- the phone upright: the picture above, the header and the tabs right under it, the tab's panel below -------------

    private void phoneUnder(Canvas c, float x0, float y0, float x1, float y1) {
        float k = u, y = phoneHeader(c, x0, y0, x1, k);
        y = tabsRow(c, x0, y + 10 * k, 40 * k, k, false) + 12 * k;
        String t = tabs[tab];
        // the panel runs on under the foot (no corners there), scrolled by a drag
        frost(c, x0, y, x1, y1 + 30 * k, 20 * k, Math.max(1, k));
        float iy = label(c, title(t), x0 + 20 * k, y + 18 * k, 13 * k) + 2 * k;
        contentRect.set(x0, iy, x1, y1);
        content(c, t, x0 + 20 * k, x1 - 20 * k, contentRect);
    }

    /**
     * The phone's header on its glass: each crest at its edge, the names toward the score between; under them the clock's
     * chip on the left and the sync line with its nudges on the right (made smaller where the phone is narrow). Its bottom.
     */
    private float phoneHeader(Canvas c, float x0, float y, float x1, float k) {
        float hh = 92 * k;
        headerRect.set(x0, y, x1, y + hh);
        stagePanel(c, x0, y, x1, y + hh, 18 * k, Math.max(1, k));
        float mid = (x0 + x1) / 2f, cy = y + 30 * k, crest = 32 * k;
        if (sum == null) {
            text.setTypeface(w700);
            text.setTextSize(16 * k);
            text.setColor(0xFFFFFFFF);
            c.drawText("Reading the match…", x0 + 16 * k, cy + 6 * k, text);
        } else {
            text.setTypeface(w800);
            text.setTextSize(30 * k);
            text.setColor(0xFFFFFFFF);
            String sc = scoreWords();
            float sw = text.measureText(sc);
            text.setTextAlign(Paint.Align.CENTER);
            c.drawText(sc, mid, cy + 11 * k, text);
            crest(c, homeCrest, sum.home, x0 + 14 * k + crest / 2, cy, crest);
            crest(c, awayCrest, sum.away, x1 - 14 * k - crest / 2, cy, crest);
            text.setTypeface(w700);
            text.setTextSize(15 * k);
            float room = mid - sw / 2 - 10 * k - (x0 + 22 * k + crest);
            text.setTextAlign(Paint.Align.RIGHT);
            c.drawText(fit(sum.home.shortName, room), mid - sw / 2 - 10 * k, cy + 5.5f * k, text);
            text.setTextAlign(Paint.Align.LEFT);
            c.drawText(fit(sum.away.shortName, room), mid + sw / 2 + 10 * k, cy + 5.5f * k, text);
        }
        // the chips' unit: as large as the row lets them be
        float ck = 0.82f * k, need = (sum == null ? 0 : clockWidth(1f) + 10) + syncWidth(1f);
        float avail = x1 - x0 - 24 * k;
        if (need * ck > avail) ck = avail / need;
        float ry = y + hh - 34 * k;
        if (sum != null) clockChip(c, x0 + 12 * k, ry, ck);
        syncChip(c, x1 - 12 * k, ry, ck, true);
        return y + hh;
    }

    /** The clock's chip across at unit k (its words measured as clockChip draws them). */
    private float clockWidth(float k) {
        text.setTypeface(w800);
        text.setTextSize(15 * k);
        return text.measureText(chipWidthProbe()) + 20 * k + (shown.phase == PictureSync.PLAY ? 14 * k : 0);
    }

    /** The sync line across with its two nudges at unit k (as syncChip draws it). */
    private float syncWidth(float k) {
        text.setTypeface(w600);
        text.setTextSize(12.5f * k);
        return 14 * k + text.measureText(PictureSync.words(shown.delayMs, shown.exact)) + 12 * k + (44 * k + 6 * k) * 2;
    }

    /** One of the overlay's panels: the night under the launcher's glass (the picture still shows through). */
    private void card(Canvas c, float l, float t, float rt, float b, float rad) {
        if (glassy()) {
            frost(c, l, t, rt, b, rad, Math.max(1, rad / 24f));
            return;
        }
        r.set(l, t, rt, b);
        fill.setColor(0x8C11154A);
        c.drawRoundRect(r, rad, rad, fill);
        glassPanel(c, l, t, rt, b, rad, Math.max(1, rad / 20f));
    }

    /** The TV's header on its stage: crests, names and the score across, the clock's chip and the scorers, the sync line. */
    private void tvHeader(Canvas c, float x0, float y, float x1, float s) {
        stagePanel(c, x0, y, x1, y + 140 * s, 30 * s, Math.max(1, 1.5f * s));
        x0 += 32 * s;
        x1 -= 28 * s;
        y -= 10 * s;
        if (sum == null) {
            text.setTypeface(w700);
            text.setTextSize(44 * s);
            text.setColor(0xFFFFFFFF);
            c.drawText("Reading the match…", x0, y + 96 * s, text);
            syncChip(c, x1, y + 58 * s, s * 1.4f, true);
            return;
        }
        float cy = y + 80 * s, crest = 84 * s;
        float x = x0;
        crest(c, homeCrest, sum.home, x + crest / 2, cy, crest);
        x += crest + 24 * s;
        text.setTypeface(w800);
        text.setTextSize(52 * s);
        text.setColor(0xFFFFFFFF);
        String hn = fit(sum.home.shortName, 340 * s), an = fit(sum.away.shortName, 340 * s);
        c.drawText(hn, x, cy + 18 * s, text);
        x += text.measureText(hn) + 38 * s;
        text.setTextSize(80 * s);
        String score = scoreWords();
        c.drawText(score, x, cy + 28 * s, text);
        x += text.measureText(score) + 38 * s;
        text.setTextSize(52 * s);
        c.drawText(an, x, cy + 18 * s, text);
        x += text.measureText(an) + 24 * s;
        crest(c, awayCrest, sum.away, x + crest / 2, cy, crest);
        x += crest + 44 * s;
        float chipBottom = clockChip(c, x, cy - 42 * s, s * 1.4f);
        text.setTypeface(w500);
        text.setTextSize(23 * s);
        text.setColor(0xD9FFFFFF);
        String scorers = scorers();
        float room = x1 - x;
        if (!scorers.isEmpty() && room > 120 * s) {
            c.drawText(fit(scorers, room), x, chipBottom + 34 * s, text);
        }
        syncChip(c, x1, y + 40 * s, s * 1.4f, true);
    }

    private String fit(String s, float room) {
        String t = s == null ? "" : s;
        if (room <= 0) return "";
        if (text.measureText(t) <= room) return t;
        // cut to fit with an ellipsis (measured with the paint as it is set)
        float dots = text.measureText("…");
        int n = text.breakText(t, true, Math.max(0, room - dots), null);
        return n <= 0 ? "" : t.substring(0, n).trim() + "…";
    }

    private String scoreWords() {
        return shown.phase == PictureSync.PRE ? "v" : shown.home + " – " + shown.away;
    }

    /** Pure: the goals as the picture has them, each scorer and minute: "Okafor 12' · Brandt 58' (pen)". */
    static String scorers(List<PictureSync.Line> lines) {
        StringBuilder b = new StringBuilder();
        for (int i = lines.size() - 1; i >= 0; i--) {
            MatchFeed.Event e = lines.get(i).e;
            if (!e.goal()) continue;
            if (b.length() > 0) b.append(" · ");
            b.append(surname(e.player)).append(' ').append(e.minute);
            if (MatchFeed.OWN_GOAL.equals(e.kind)) b.append(" (og)");
            else if ("Penalty".equals(e.note)) b.append(" (pen)");
        }
        return b.toString();
    }

    private String scorers() {
        return scorersWords;
    }

    /** Pure: a name's last word ("Erling Haaland" to "Haaland"), as it is when it is one word. */
    static String surname(String name) {
        String n = name == null ? "" : name.trim();
        int sp = n.lastIndexOf(' ');
        return sp > 0 && sp < n.length() - 1 ? n.substring(sp + 1) : n;
    }

    /** The clock's chip at (x, y), the unit k: "● LIVE 67:12" red in play (with +N), HT, FT grey; its bottom. */
    private float clockChip(Canvas c, float x, float y, float k) {
        String words;
        int bg;
        boolean dot = false;
        switch (shown.phase) {
            case PictureSync.PLAY:
                words = "LIVE " + shown.clock + (shown.added.isEmpty() ? "" : " " + shown.added);
                bg = LIVE_CHIP;
                dot = true;
                break;
            case PictureSync.BREAK:
                words = "HT".equals(shown.clock) ? "HALF TIME" : "ET".equals(shown.clock) ? "BEFORE EXTRA TIME" : shown.clock;
                bg = CHIP;
                break;
            case PictureSync.OVER:
                words = "AET".equals(shown.clock) ? "FULL TIME · AET" : "FULL TIME";
                bg = CHIP;
                break;
            default:
                words = "BEFORE KICK-OFF";
                bg = CHIP;
        }
        text.setTypeface(w800);
        text.setTextSize(15 * k);
        float tw = text.measureText(words), pad = 10 * k, dw = dot ? 14 * k : 0;
        r.set(x, y, x + tw + pad * 2 + dw, y + 28 * k);
        fill.setColor(bg);
        c.drawRoundRect(r, 9 * k, 9 * k, fill);
        if (dot) {
            fill.setColor(0xFFFFFFFF);
            c.drawCircle(x + pad + 4 * k, r.centerY(), 4 * k, fill);
        }
        text.setColor(0xFFFFFFFF);
        c.drawText(words, x + pad + dw, r.centerY() + 5.4f * k, text);
        return r.bottom;
    }

    /** "● Synced to picture · -38 s  [−5 s] [+5 s]" ending at right (or starting at x when !rightAligned); its bottom. */
    private float syncChip(Canvas c, float edge, float y, float k, boolean rightAligned) {
        String words = PictureSync.words(shown.delayMs, shown.exact);
        text.setTypeface(w600);
        text.setTextSize(12.5f * k);
        float tw = text.measureText(words), h = 26 * k, bw = 44 * k, gap = 6 * k;
        float total = 14 * k + tw + 12 * k + (bw + gap) * 2;
        float x = rightAligned ? edge - total : edge;
        r.set(x, y, x + 14 * k + tw + 12 * k, y + h);
        boolean tv = shape != PHONE;
        fill.setColor(tv && focus == 1 ? TAB_FOCUS : TRACK);
        c.drawRoundRect(r, h / 2, h / 2, fill);
        if (tv && focus == 1) {
            line.setColor(0xFFFFFFFF);
            line.setStrokeWidth(2 * k / 1.4f);
            c.drawRoundRect(r, h / 2, h / 2, line);
        }
        fill.setColor(GREEN);
        c.drawCircle(x + 9 * k, r.centerY(), 3.5f * k, fill);
        text.setColor(0xFFFFFFFF);
        c.drawText(words, x + 16 * k, r.centerY() + 4.4f * k, text);
        float bx = r.right + gap;
        sooner.set(bx, y, bx + bw, y + h);
        later.set(bx + bw + gap, y, bx + bw * 2 + gap, y + h);
        nudgeButton(c, sooner, tv ? "◀ −5" : "−5 s", k, tv && focus == 1);
        nudgeButton(c, later, tv ? "+5 ▶" : "+5 s", k, tv && focus == 1);
        return y + h;
    }

    private void nudgeButton(Canvas c, RectF b, String s, float k, boolean lit) {
        fill.setColor(lit ? TAB_FOCUS : TAB_ON);
        c.drawRoundRect(b, b.height() / 2, b.height() / 2, fill);
        line.setColor(lit ? 0x80FFFFFF : RIM);
        line.setStrokeWidth(Math.max(1, k * 0.8f));
        c.drawRoundRect(b, b.height() / 2, b.height() / 2, line);
        text.setTypeface(w700);
        text.setTextSize(12 * k);
        text.setColor(0xFFFFFFFF);
        text.setTextAlign(Paint.Align.CENTER);
        c.drawText(s, b.centerX(), b.centerY() + 4.2f * k, text);
        text.setTextAlign(Paint.Align.LEFT);
    }

    /** A club's crest (or, without one, a disc in its colour with its letters) centred at (cx, cy), size across. */
    private void crest(Canvas c, Bitmap b, MatchFeed.Side side, float cx, float cy, float size) {
        if (b != null && !b.isRecycled()) {
            float sc = Math.min(size / b.getWidth(), size / b.getHeight());
            float bw = b.getWidth() * sc, bh = b.getHeight() * sc;
            r.set(cx - bw / 2, cy - bh / 2, cx + bw / 2, cy + bh / 2);
            c.drawBitmap(b, null, r, photo);
            return;
        }
        fill.setColor(colour(side.colour, side == (sum == null ? null : sum.home) ? HOME : 0xFF8A93A8));
        c.drawCircle(cx, cy, size * 0.42f, fill);
        line.setColor(0x66FFFFFF);
        line.setStrokeWidth(size * 0.04f);
        c.drawCircle(cx, cy, size * 0.42f, line);
        text.setTypeface(w800);
        String a = side.abbrev.isEmpty() ? LineupsBar.initialsOf(side.shortName) : side.abbrev;
        text.setTextSize(size * (a.length() > 2 ? 0.24f : 0.32f));
        text.setColor(TextInk.pick(fill.getColor()).ink);
        text.setTextAlign(Paint.Align.CENTER);
        c.drawText(a, cx, cy + size * 0.1f, text);
        text.setTextAlign(Paint.Align.LEFT);
    }

    /** "1a7f3c" as a colour, else the fallback; one too dark to see on the panels made lighter. */
    static int colour(String hex, int fallback) {
        try {
            if (hex == null || hex.length() != 6) return fallback;
            int c = 0xFF000000 | Integer.parseInt(hex, 16);
            int lum = (int) (0.2126 * ((c >> 16) & 0xFF) + 0.7152 * ((c >> 8) & 0xFF) + 0.0722 * (c & 0xFF));
            return lum < 50 ? fallback : c;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    // ---- the column: the phone's and the TV's smaller shape ---------------------------------------------------------------

    private void column(Canvas c, float x0, float y0, float x1, float y1, boolean tv) {
        float k = u, y = y0;
        headerRect.set(x0, y0, x1, y0);
        float right = x1;
        if (canHide && !tv) {
            // the phone on its side: the hide, top right, beside the stage
            hideRect.set(x1 - 30 * k, y + 2 * k, x1, y + 32 * k);
            line.setColor(0xCCFFFFFF);
            line.setStrokeWidth(2 * k);
            float cx = hideRect.centerX(), cy = hideRect.centerY();
            c.drawLine(cx - 5 * k, cy - 7 * k, cx + 4 * k, cy, line);
            c.drawLine(cx + 4 * k, cy, cx - 5 * k, cy + 7 * k, line);
            right = x1 - 36 * k;
        }
        y = columnHeader(c, x0, y, right, k);
        headerRect.bottom = y;
        y = syncChip(c, x0, y + 8 * k, k, false) + 8 * k;
        if (!OTHERS.equals(tabs[tab]) && !others.isEmpty()) y = strip(c, x0, y, x1, 34 * k, k) + 8 * k;
        y = tabsRow(c, x0, y, 40 * k, k, false) + 10 * k;
        contentRect.set(x0 - 16 * k, y, x1 + 16 * k, tv ? y1 - 16 * k : y1);
        content(c, tabs[tab], x0, x1, contentRect);
        if (tv) {
            text.setTypeface(w500);
            text.setTextSize(10.5f * k);
            text.setColor(0x99FFFFFF);
            text.setTextAlign(Paint.Align.CENTER);
            OkKey.text(c, "OK: larger  ·  Back: the match  ·  Up: the delay", (x0 + x1) / 2, y1, text);
            text.setTextAlign(Paint.Align.LEFT);
        }
    }

    /** The column's header on its stage: each crest over its name either side, the score and the clock's chip between; its bottom. */
    private float columnHeader(Canvas c, float x0, float y, float x1, float k) {
        float mid = (x0 + x1) / 2f, crest = 40 * k;
        stagePanel(c, x0, y, x1, y + crest + 46 * k, 22 * k, Math.max(1, k));
        if (sum == null) {
            text.setTypeface(w700);
            text.setTextSize(18 * k);
            text.setColor(0xFFFFFFFF);
            c.drawText("Reading the match…", x0 + 16 * k, y + 50 * k, text);
            return y + crest + 46 * k;
        }
        y += 6 * k;
        float side = (x1 - x0) / 3.2f;
        float hx = x0 + side / 2, ax = x1 - side / 2;
        crest(c, homeCrest, sum.home, hx, y + 6 * k + crest / 2, crest);
        crest(c, awayCrest, sum.away, ax, y + 6 * k + crest / 2, crest);
        text.setTypeface(w700);
        text.setTextSize(13.5f * k);
        text.setColor(0xFFFFFFFF);
        text.setTextAlign(Paint.Align.CENTER);
        c.drawText(fit(sum.home.shortName, side), hx, y + crest + 26 * k, text);
        c.drawText(fit(sum.away.shortName, side), ax, y + crest + 26 * k, text);
        text.setTypeface(w800);
        text.setTextSize(38 * k);
        c.drawText(scoreWords(), mid, y + 40 * k, text);
        text.setTextAlign(Paint.Align.LEFT);
        // the chip under the score, centred
        text.setTypeface(w800);
        text.setTextSize(15 * k * 0.82f);
        float cy = y + 50 * k;
        String probe = chipWidthProbe();
        float tw = text.measureText(probe) + 20 * k * 0.82f + (shown.phase == PictureSync.PLAY ? 14 * k * 0.82f : 0);
        clockChip(c, mid - tw / 2, cy, k * 0.82f);
        return y + crest + 40 * k;
    }

    private String chipWidthProbe() {
        switch (shown.phase) {
            case PictureSync.PLAY: return "LIVE " + shown.clock + (shown.added.isEmpty() ? "" : " " + shown.added);
            case PictureSync.BREAK: return "HT".equals(shown.clock) ? "HALF TIME" : "ET".equals(shown.clock) ? "BEFORE EXTRA TIME" : shown.clock;
            case PictureSync.OVER: return "AET".equals(shown.clock) ? "FULL TIME · AET" : "FULL TIME";
            default: return "BEFORE KICK-OFF";
        }
    }

    /**
     * The other scores as a strip at (x, y), height h, unit k: "SCORES" and each game as a chip ("ARS 2–1 CHE · 67'"),
     * live first, a goal just in with a gold rim; as many as fit, then how many more (a tap opens their tab); its bottom.
     */
    private float strip(Canvas c, float x0, float y, float x1, float h, float k) {
        stripRect.set(x0, y, x1, y + h);
        r.set(x0, y, x1, y + h);
        fill.setColor(TRACK);
        c.drawRoundRect(r, h / 2, h / 2, fill);
        float pad = 5 * k, x = x0 + 14 * k, cy = y + h / 2;
        text.setTypeface(w600);
        text.setTextSize(10.5f * k);
        text.setLetterSpacing(0.11f);
        text.setColor(FAINT);
        c.drawText("SCORES", x, cy + 3.8f * k, text);
        text.setLetterSpacing(0f);
        x += text.measureText("SCORES") + 2 * 0.11f * 10.5f * k + 10 * k;
        text.setTextSize(12.5f * k);
        float moreW = 64 * k;
        int shownN = 0;
        for (int oi = 0; oi < others.size() && oi < stripWords.size(); oi++) {
            MatchFeed.Other o = others.get(oi);
            String[] sw = stripWords.get(oi);
            String ha = sw[0], mid = sw[1], aa = sw[2], when = sw[3];
            boolean pre = "pre".equals(o.state);
            text.setTypeface(w700);
            float cw = text.measureText(ha) + text.measureText(mid) + text.measureText(aa);
            text.setTypeface(w500);
            float ww = when.isEmpty() ? 0 : text.measureText(when) + 8 * k;
            float chipW = cw + ww + 20 * k + (o.live() ? 10 * k : 0);
            boolean last = shownN == others.size() - 1;
            if (x + chipW > x1 - pad - (last ? 0 : moreW)) break;
            boolean goal = !o.goal.isEmpty();
            r.set(x, y + pad, x + chipW, y + h - pad);
            fill.setColor(goal ? 0x33FFD04D : TAB_ON);
            c.drawRoundRect(r, r.height() / 2, r.height() / 2, fill);
            if (goal) {
                line.setColor(GOLD);
                line.setStrokeWidth(Math.max(1, 1.5f * k));
                c.drawRoundRect(r, r.height() / 2, r.height() / 2, line);
            }
            float tx = x + 10 * k;
            if (o.live()) {
                fill.setColor(LIVE);
                c.drawCircle(tx + 3 * k, cy, 3 * k, fill);
                tx += 10 * k;
            }
            text.setTypeface(w700);
            text.setColor(0xFFFFFFFF);
            float base = cy + 4.4f * k;
            c.drawText(ha, tx, base, text);
            tx += text.measureText(ha);
            c.drawText(mid, tx, base, text);
            tx += text.measureText(mid);
            c.drawText(aa, tx, base, text);
            tx += text.measureText(aa) + 8 * k;
            if (!when.isEmpty()) {
                text.setTypeface(w500);
                text.setColor(goal ? GOLD : o.live() ? 0xFFFF6B76 : pre ? GOLD : DIM);
                c.drawText(when, tx, base, text);
            }
            x += chipW + 6 * k;
            shownN++;
        }
        int more = others.size() - shownN;
        if (more > 0) {
            text.setTypeface(w600);
            text.setColor(0xD9FFFFFF);
            text.setTextAlign(Paint.Align.RIGHT);
            c.drawText("+" + more + " ›", x1 - 14 * k, cy + 4.4f * k, text);
            text.setTextAlign(Paint.Align.LEFT);
        }
        return y + h;
    }

    /**
     * The tabs in the launcher's dark track at (x, y), height h, unit k: the one shown lit (white words, semibold), with a
     * white ring while the remote is on them; the others dimmer. Its bottom.
     */
    private float tabsRow(Canvas c, float x, float y, float h, float k, boolean tvFull) {
        text.setTypeface(w600);
        text.setTextSize((tvFull ? 17.5f : 13.5f) * k);
        float pad = (tvFull ? 18f : 12f) * k, inset = 4 * k;
        float total = inset;
        float[] ws = tabWidths(tabs.length);
        for (int i = 0; i < tabs.length; i++) {
            ws[i] = text.measureText(tabs[i]) + pad * 2;
            total += ws[i];
        }
        total += inset;
        boolean natural = shape == TV_FULL || shape == TV_PIP;
        float avail = natural ? total : (contentWidth(x));
        float extra = natural ? 0 : Math.max(0, (avail - total) / tabs.length);
        if (!natural && avail < total) {
            // narrow: smaller words, so every tab is seen
            float sc = avail / total;
            text.setTextSize(text.getTextSize() * sc);
            total = inset * 2;
            for (int i = 0; i < tabs.length; i++) {
                ws[i] = text.measureText(tabs[i]) + pad * 2 * sc;
                total += ws[i];
            }
        }
        r.set(x, y, x + Math.max(total, avail), y + h);
        fill.setColor(TRACK);
        c.drawRoundRect(r, h / 2, h / 2, fill);
        float tx = x + inset;
        boolean remote = shape != PHONE && focus == 0;
        for (int i = 0; i < tabs.length; i++) {
            float tw = ws[i] + extra;
            while (tabPool.size() <= i) tabPool.add(new RectF());
            RectF tr = tabPool.get(i);
            tr.set(tx, y + inset, tx + tw, y + h - inset);
            tabRects.add(tr);
            boolean sel = i == tab;
            if (sel) {
                fill.setColor(remote ? TAB_FOCUS : TAB_ON);
                c.drawRoundRect(tr, tr.height() / 2, tr.height() / 2, fill);
                if (remote) {
                    line.setColor(0xFFFFFFFF);
                    line.setStrokeWidth(Math.max(1.5f, 1.3f * k));
                    c.drawRoundRect(tr, tr.height() / 2, tr.height() / 2, line);
                }
            }
            text.setTypeface(sel ? w600 : w500);
            text.setColor(sel ? 0xFFFFFFFF : 0xA6FFFFFF);
            text.setTextAlign(Paint.Align.CENTER);
            c.drawText(tabs[i], tr.centerX(), tr.centerY() + text.getTextSize() * 0.36f, text);
            text.setTextAlign(Paint.Align.LEFT);
            tx += tw;
        }
        return y + h;
    }

    private float[] tabWidthsArr = new float[0];

    private float[] tabWidths(int n) {
        if (tabWidthsArr.length < n) tabWidthsArr = new float[n];
        return tabWidthsArr;
    }

    private float contentWidth(float x0) {
        if (shape == PHONE) return getWidth() - 2 * x0;
        float s = getHeight() / 1080f;
        return 600 * s - 44 * s;
    }

    /** One tab's content in area, scrolled; x0 and x1 its inner edges. */
    private void content(Canvas c, String t, float x0, float x1, RectF area) {
        viewportH = area.height();
        float sc = scrollOf();
        float most = Math.max(0, contentH - viewportH);
        if (sc > most) {
            sc = most;
            scroll.put(t, sc);
        }
        c.save();
        c.clipRect(area);
        c.translate(0, -sc);
        float y = area.top, end;
        switch (t) {
            case TIMELINE: end = timeline(c, x0, y + 6 * u, x1); break;
            case STATS: end = stats(c, x0, y + 6 * u, x1, true); break;
            case LINEUPS: end = lineups(c, x0, y, x1, Float.MAX_VALUE, false); break;
            case TABLE: end = table(c, x0 - 8 * u, y, x1 + 8 * u, false); break;
            default: end = othersList(c, x0, y + 4 * u, x1, Float.MAX_VALUE); break;
        }
        c.restore();
        contentH = end - area.top + 18 * u;
        if (contentH > viewportH && sc < most) {
            // more below: a soft fade at the foot
            int fadeKey = glassy() ? shape + 10 : shape;
            if (fade == null || fadeFor != area.bottom || fadeShape != fadeKey) {
                fade = new LinearGradient(0, area.bottom - 28 * u, 0, area.bottom, 0x0011154A,
                        glassy() ? 0x99101318 : shape == PHONE ? NIGHT : 0xB311154A, Shader.TileMode.CLAMP);
                fadeFor = area.bottom;
                fadeShape = fadeKey;
            }
            fill.setShader(fade);
            c.drawRect(area.left, area.bottom - 28 * u, area.right, area.bottom, fill);
            fill.setShader(null);
        }
    }

    // ---- Timeline ------------------------------------------------------------------------------------------------------

    private float timeline(Canvas c, float x0, float y, float x1) {
        float k = u, mid = (x0 + x1) / 2f, row = 52 * k;
        if (shown.lines.isEmpty()) {
            return note(c, shown.phase == PictureSync.PRE ? "The timeline starts at kick-off, in step with your picture"
                    : "Nothing yet · goals, cards and changes come as your picture shows them", x0, y + 16 * k, x1);
        }
        // the launcher's faint rule down the middle, the minutes on it
        fill.setColor(0x14FFFFFF);
        c.drawRect(mid - 0.75f * k, y, mid + 0.75f * k, y + row * shown.lines.size(), fill);
        for (int li = 0; li < shown.lines.size(); li++) {
            PictureSync.Line l = shown.lines.get(li);
            MatchFeed.Event e = l.e;
            String[] said = li < lineWords.size() ? lineWords.get(li) : words(e);
            float cy = y + row / 2;
            if (MatchFeed.END.equals(e.kind)) {
                String words = said[0];
                text.setTypeface(w700);
                text.setTextSize(12.5f * k);
                float tw = text.measureText(words) + 28 * k;
                r.set(mid - tw / 2, cy - 15 * k, mid + tw / 2, cy + 15 * k);
                fill.setColor(0xFF1F2766);
                c.drawRoundRect(r, 15 * k, 15 * k, fill);
                line.setColor(RIM);
                line.setStrokeWidth(Math.max(1, k));
                c.drawRoundRect(r, 15 * k, 15 * k, line);
                text.setColor(0xCCFFFFFF);
                text.setTextAlign(Paint.Align.CENTER);
                c.drawText(words, mid, cy + 4.5f * k, text);
                text.setTextAlign(Paint.Align.LEFT);
                y += row;
                continue;
            }
            boolean home = e.side != MatchFeed.AWAY;
            if (e.side == MatchFeed.NONE) home = true;
            // the minute by the line, the icon beside it on the side's own
            text.setTypeface(w700);
            text.setTextSize(13 * k);
            float mw = text.measureText(e.minute) + 12 * k;
            r.set(mid - mw / 2, cy - 11 * k, mid + mw / 2, cy + 11 * k);
            fill.setColor(e.goal() ? 0xFF3A3470 : 0xFF1F2766);
            c.drawRoundRect(r, 11 * k, 11 * k, fill);
            text.setColor(e.goal() ? GOLD : 0xD9FFFFFF);
            text.setTextAlign(Paint.Align.CENTER);
            c.drawText(e.minute, mid, cy + 4.6f * k, text);
            float ix = home ? mid - 46 * k : mid + 46 * k;
            icon(c, e, ix, cy, 15 * k);
            String[] words = said;
            text.setTextAlign(home ? Paint.Align.RIGHT : Paint.Align.LEFT);
            float tx = home ? ix - 24 * k : ix + 24 * k;
            float room = home ? tx - x0 : x1 - tx;
            text.setTypeface(w700);
            text.setTextSize(14.5f * k);
            text.setColor(0xFFFFFFFF);
            c.drawText(fit(words[0], room), tx, cy - (words[1].isEmpty() ? -5 * k : 2 * k), text);
            if (!words[1].isEmpty()) {
                text.setTypeface(w500);
                text.setTextSize(12 * k);
                text.setColor(DIM);
                c.drawText(fit(words[1], room), tx, cy + 15 * k, text);
            }
            text.setTextAlign(Paint.Align.LEFT);
            y += row;
        }
        return y;
    }

    /** Pure: an event's two lines on the timeline: who (bold), and what more ("Assist: Okafor", "Kowalczyk off", "Header"). */
    static String[] words(MatchFeed.Event e) {
        String who = e.player == null ? "" : e.player;
        switch (e.kind) {
            case MatchFeed.GOAL:
                return new String[]{surnameOr(who, "Goal"), !e.other.isEmpty() ? "Assist: " + surname(e.other) : e.note};
            case MatchFeed.OWN_GOAL:
                return new String[]{surnameOr(who, "Own goal"), "Own goal"};
            case MatchFeed.SUB:
                return new String[]{surnameOr(who, "Substitution") + " on", e.other.isEmpty() ? "" : surname(e.other) + " off"};
            case MatchFeed.YELLOW:
                return new String[]{surnameOr(who, "Yellow card"), "Yellow card"};
            case MatchFeed.RED:
                return new String[]{surnameOr(who, "Red card"), e.note.isEmpty() ? "Red card" : e.note};
            case MatchFeed.VAR:
                return new String[]{"VAR", e.note + (who.isEmpty() ? "" : " · " + surname(who))};
            case MatchFeed.PEN_MISS:
                return new String[]{surnameOr(who, "Penalty"), e.note};
            default:
                return new String[]{who, e.note};
        }
    }

    private static String surnameOr(String who, String or) {
        return who == null || who.isEmpty() ? or : surname(who);
    }

    /** Pure: a half's end on the timeline: "HALF TIME 1–1", "FULL TIME 3–3", "END OF NORMAL TIME 1–1". */
    static String endWords(MatchFeed.Event e, PictureSync.Line l) {
        String s = l.home + "–" + l.away;
        switch (e.period) {
            case 1: return "HALF TIME " + s;
            case 2: return "FULL TIME " + s;
            case 3: return "EXTRA TIME, HALF TIME " + s;
            default: return "END OF EXTRA TIME " + s;
        }
    }

    /** The icon of an event at (cx, cy), radius rad: a ball, a card, the change's arrows, VAR. */
    private void icon(Canvas c, MatchFeed.Event e, float cx, float cy, float rad) {
        switch (e.kind) {
            case MatchFeed.GOAL:
            case MatchFeed.OWN_GOAL:
                ball(c, cx, cy, rad, MatchFeed.OWN_GOAL.equals(e.kind));
                break;
            case MatchFeed.YELLOW:
            case MatchFeed.RED: {
                r.set(cx - rad * 0.55f, cy - rad * 0.8f, cx + rad * 0.55f, cy + rad * 0.8f);
                fill.setColor(MatchFeed.YELLOW.equals(e.kind) ? YELLOW_CARD : RED_CARD);
                c.drawRoundRect(r, rad * 0.15f, rad * 0.15f, fill);
                break;
            }
            case MatchFeed.SUB: {
                fill.setColor(0x26FFFFFF);
                c.drawCircle(cx, cy, rad, fill);
                line.setStrokeWidth(rad * 0.16f);
                line.setColor(GREEN);
                float a = rad * 0.45f;
                c.drawLine(cx - a * 0.6f, cy + a, cx - a * 0.6f, cy - a, line);
                c.drawLine(cx - a * 0.6f, cy - a, cx - a * 1.1f, cy - a * 0.5f, line);
                line.setColor(0xFFFF6B6B);
                c.drawLine(cx + a * 0.6f, cy - a, cx + a * 0.6f, cy + a, line);
                c.drawLine(cx + a * 0.6f, cy + a, cx + a * 1.1f, cy + a * 0.5f, line);
                break;
            }
            case MatchFeed.VAR: {
                r.set(cx - rad * 1.1f, cy - rad * 0.62f, cx + rad * 1.1f, cy + rad * 0.62f);
                fill.setColor(0xFF6E56CF);
                c.drawRoundRect(r, rad * 0.25f, rad * 0.25f, fill);
                text.setTypeface(w800);
                text.setTextSize(rad * 0.72f);
                text.setColor(0xFFFFFFFF);
                text.setTextAlign(Paint.Align.CENTER);
                c.drawText("VAR", cx, cy + rad * 0.26f, text);
                text.setTextAlign(Paint.Align.LEFT);
                break;
            }
            default: {
                fill.setColor(0x26FFFFFF);
                c.drawCircle(cx, cy, rad, fill);
                line.setColor(0xFFFF6B6B);
                line.setStrokeWidth(rad * 0.16f);
                float a = rad * 0.4f;
                c.drawLine(cx - a, cy - a, cx + a, cy + a, line);
                c.drawLine(cx + a, cy - a, cx - a, cy + a, line);
            }
        }
    }

    /** A football: a white disc, a dark pentagon at its heart and its seams (red rimmed for an own goal). */
    private void ball(Canvas c, float cx, float cy, float rad, boolean own) {
        fill.setColor(0xFFFFFFFF);
        c.drawCircle(cx, cy, rad, fill);
        if (own) {
            line.setColor(RED_CARD);
            line.setStrokeWidth(rad * 0.14f);
            c.drawCircle(cx, cy, rad, line);
        }
        fill.setColor(0xFF141826);
        path.reset();
        float pr = rad * 0.36f;
        for (int i = 0; i < 5; i++) {
            double a = -Math.PI / 2 + i * 2 * Math.PI / 5;
            float px = cx + (float) Math.cos(a) * pr, py = cy + (float) Math.sin(a) * pr;
            if (i == 0) path.moveTo(px, py);
            else path.lineTo(px, py);
        }
        path.close();
        c.drawPath(path, fill);
        line.setColor(0xFF141826);
        line.setStrokeWidth(rad * 0.1f);
        for (int i = 0; i < 5; i++) {
            double a = -Math.PI / 2 + i * 2 * Math.PI / 5;
            c.drawLine(cx + (float) Math.cos(a) * pr, cy + (float) Math.sin(a) * pr, cx + (float) Math.cos(a) * rad * 0.92f,
                    cy + (float) Math.sin(a) * rad * 0.92f, line);
        }
    }

    private float note(Canvas c, String s, float x0, float y, float x1) {
        text.setTypeface(w500);
        text.setTextSize(13.5f * u);
        text.setColor(DIM);
        text.setTextAlign(Paint.Align.CENTER);
        float room = x1 - x0;
        // two lines at most
        String a = s, b = "";
        if (text.measureText(s) > room) {
            int cut = s.lastIndexOf(' ', (int) (s.length() * room / text.measureText(s)));
            if (cut > 0) {
                a = s.substring(0, cut);
                b = s.substring(cut + 1);
            }
        }
        c.drawText(fit(a, room), (x0 + x1) / 2, y + 14 * u, text);
        if (!b.isEmpty()) c.drawText(fit(b, room), (x0 + x1) / 2, y + 34 * u, text);
        text.setTextAlign(Paint.Align.LEFT);
        return y + (b.isEmpty() ? 30 : 50) * u;
    }

    // ---- Stats ---------------------------------------------------------------------------------------------------------

    /** Pure: the stats' rows as shown: {words, home, away, home share 0..1} (possession whole per cent). */
    static List<String[]> statRows(Map<String, String[]> stats, boolean all) {
        List<String[]> out = new ArrayList<>();
        if (stats == null) return out;
        for (String[] want : MatchFeed.STATS) {
            String[] v = stats.get(want[0]);
            if (v == null) continue;
            if (!all && ("redCards".equals(want[0]))) continue;
            double h = num(v[0]), a = num(v[1]);
            boolean pct = "possessionPct".equals(want[0]);
            String hs = pct ? Math.round(h) + "%" : trim(v[0]), as = pct ? Math.round(a) + "%" : trim(v[1]);
            double share = h + a <= 0 ? 0.5 : h / (h + a);
            out.add(new String[]{want[1], hs, as, String.valueOf(share)});
        }
        return out;
    }

    private static String trim(String v) {
        double d = num(v);
        return d == Math.rint(d) ? String.valueOf((long) d) : v;
    }

    static double num(String v) {
        try {
            return Double.parseDouble(v == null ? "" : v.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private float stats(Canvas c, float x0, float y, float x1, boolean all) {
        float k = u;
        if (shown.stats == null) {
            long in = (shown.statsInMs + 999) / 1000;
            return note(c, in > 0 ? "The stats catch up with your picture in " + in + " s" : "No stats yet", x0, y + 10 * k, x1);
        }
        List<String[]> rows = all ? rowsAll : rowsKey;
        float row = 42 * k, mid = (x0 + x1) / 2f, gap = 3 * k, bh = 5 * k;
        for (String[] s : rows) {
            text.setTypeface(w700);
            text.setTextSize(16 * k);
            text.setColor(0xFFFFFFFF);
            c.drawText(s[1], x0, y + 16 * k, text);
            text.setTextAlign(Paint.Align.RIGHT);
            c.drawText(s[2], x1, y + 16 * k, text);
            text.setTextAlign(Paint.Align.CENTER);
            text.setTypeface(w500);
            text.setTextSize(13.5f * k);
            text.setColor(0xD9FFFFFF);
            c.drawText(s[0], mid, y + 15 * k, text);
            text.setTextAlign(Paint.Align.LEFT);
            float by = y + 25 * k, half = (x1 - x0) / 2f - gap;
            double share = Double.parseDouble(s[3]);
            r.set(x0, by, mid - gap, by + bh);
            fill.setColor(0x1FFFFFFF);
            c.drawRoundRect(r, bh / 2, bh / 2, fill);
            r.set(mid + gap, by, x1, by + bh);
            c.drawRoundRect(r, bh / 2, bh / 2, fill);
            // each side's bar from the middle out, as its share of the two
            float hw = (float) (half * share), aw = (float) (half * (1 - share));
            r.set(mid - gap - hw, by, mid - gap, by + bh);
            fill.setColor(HOME);
            c.drawRoundRect(r, bh / 2, bh / 2, fill);
            r.set(mid + gap, by, mid + gap + aw, by + bh);
            fill.setColor(AWAY);
            c.drawRoundRect(r, bh / 2, bh / 2, fill);
            y += row;
        }
        return y;
    }

    // ---- Line-ups ------------------------------------------------------------------------------------------------------

    /** What the picture has shown of a player: subbed off or on (the minute), a yellow or red card, his goals. */
    static final class Marks {
        String off = "", on = "";
        int goals;
        boolean yellow, red;
    }

    /** Pure: each player's marks by his full name, from the events as the picture has them. */
    static Map<String, Marks> marks(List<PictureSync.Line> lines) {
        Map<String, Marks> out = new HashMap<>();
        for (PictureSync.Line l : lines) {
            MatchFeed.Event e = l.e;
            switch (e.kind) {
                case MatchFeed.SUB:
                    mark(out, e.player).on = e.minute;
                    mark(out, e.other).off = e.minute;
                    break;
                case MatchFeed.GOAL:
                    mark(out, e.player).goals++;
                    break;
                case MatchFeed.YELLOW:
                    mark(out, e.player).yellow = true;
                    break;
                case MatchFeed.RED:
                    mark(out, e.player).red = true;
                    break;
                default:
                    break;
            }
        }
        return out;
    }

    private static Marks mark(Map<String, Marks> m, String name) {
        String n = name == null ? "" : name;
        Marks x = m.get(n);
        if (x == null) {
            x = new Marks();
            m.put(n, x);
        }
        return x;
    }

    private float lineups(Canvas c, float x0, float y, float x1, float bottom, boolean card) {
        float k = u;
        if (homeTeam == null || homeTeam.lines.isEmpty() && awayTeam.lines.isEmpty()) {
            return note(c, "The line-ups come about an hour before kick-off", x0, y + 10 * k, x1);
        }
        Map<String, Marks> m = marks;
        if (!card) return squads(c, x0, y, x1, m);
        // the overview's card: both elevens on one small pitch, the subs used under it
        namesOnPitch = false;
        text.setTypeface(w500);
        text.setTextSize(12.5f * k);
        float lx = x0;
        for (int s = 0; s < 2; s++) {
            MatchFeed.Side side = s == 0 ? sum.home : sum.away;
            String f = (s == 0 ? homeTeam : awayTeam).formation;
            line.setColor(s == 0 ? HOME : 0xFF2EC27E);
            line.setStrokeWidth(2.2f * k);
            c.drawCircle(lx + 5 * k, y + 10 * k, 4.5f * k, line);
            text.setColor(0xD9FFFFFF);
            String w = fit(side.shortName, (x1 - x0) * 0.32f) + (f.isEmpty() ? "" : " " + f);
            c.drawText(w, lx + 14 * k, y + 14.5f * k, text);
            lx += 14 * k + text.measureText(w) + 14 * k;
        }
        y += 26 * k;
        float pw = x1 - x0, ph = Math.min(pw * 1.48f, bottom - y - 70 * k);
        pitch(c, x0, y, pw, ph);
        // each side's eleven: the away side at the top attacking down, the home side at the foot attacking up
        team(c, awayTeam, x0, y, pw, ph, false, m);
        team(c, homeTeam, x0, y, pw, ph, true, m);
        float after = y + ph + 12 * k;
        int hu = used(sum.home, m), au = used(sum.away, m);
        text.setTypeface(w500);
        text.setTextSize(12.5f * k);
        text.setColor(DIM);
        c.drawText("Subs used: " + sum.home.shortName + " " + hu + " · " + sum.away.shortName + " " + au, x0, after + 12 * k, text);
        return after + 20 * k;
    }

    // ---- Line-ups as the Sports pages' player cards -----------------------------------------------------------------------

    /** A card's panel at one width: its outline (corners cut at 8.5 % of its width) and its slight rounding, made once. */
    static final class CardShape {
        final Path path = new Path();
        android.graphics.CornerPathEffect effect;
        float p = -1, h = -1;

        void ensure(float width, float height) {
            if (Math.abs(width - p) < 0.25f && Math.abs(height - h) < 0.25f) return;
            p = width;
            h = height;
            float cut = width * 0.085f;
            path.reset();
            path.moveTo(cut, 0);
            path.lineTo(width - cut, 0);
            path.lineTo(width, cut);
            path.lineTo(width, height - cut);
            path.lineTo(width - cut, height);
            path.lineTo(cut, height);
            path.lineTo(0, height - cut);
            path.lineTo(0, cut);
            path.close();
            effect = new android.graphics.CornerPathEffect(Math.max(2f, width * 0.035f));
        }
    }

    private final CardShape homeBig = new CardShape(), awayBig = new CardShape(), homeBench = new CardShape(),
            awayBench = new CardShape();
    private LinearGradient homePanel, awayPanel;
    private SquadLook panelsFor;
    private final LinearGradient rimShade = new LinearGradient(0, 0, 0, 1, 0x47FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP);

    /** Each side's panel gradient (made when the sides' colours are known, then reused). */
    private LinearGradient panelShade(boolean home) {
        if (panelsFor != homeLook) {
            panelsFor = homeLook;
            homePanel = shade(homeLook);
            awayPanel = shade(awayLook);
        }
        return home ? homePanel : awayPanel;
    }

    private static LinearGradient shade(SquadLook l) {
        return new LinearGradient(0, 0, 0, 1, new int[]{l.panelTop, l.panelMid, l.panelBottom}, new float[]{0f, 0.45f, 1f},
                Shader.TileMode.CLAMP);
    }

    /** Both sides' cards: side by side when there is room (the TV), else one under the other; its bottom. */
    private float squads(Canvas c, float x0, float y, float x1, Map<String, Marks> m) {
        float k = u, wide = x1 - x0, gap = 28 * k;
        boolean beside = wide > 600 * k;
        float bw = beside ? (wide - gap) / 2f : wide;
        float end = y;
        for (int s = 0; s < 2; s++) {
            float bx = beside ? x0 + s * (bw + gap) : x0;
            float by = beside || s == 0 ? y : end + 22 * k;
            end = Math.max(end, squad(c, s == 0, bx, by, bx + bw, m));
        }
        return end;
    }

    /**
     * One side: its crest, name and formation; its eleven as cards by the lines of the formation (the attack at the top,
     * the keeper at the foot) on a glass pitch; its bench under them as smaller cards. Its bottom.
     */
    private float squad(Canvas c, boolean home, float x0, float y, float x1, Map<String, Marks> m) {
        MatchFeed.Side side = home ? sum.home : sum.away;
        LineupsBar.Team t = home ? homeTeam : awayTeam;
        SquadLook look = home ? homeLook : awayLook;
        float k = u, w = x1 - x0;
        crest(c, home ? homeCrest : awayCrest, side, x0 + 12 * k, y + 12 * k, 24 * k);
        text.setTypeface(w700);
        text.setTextSize(15 * k);
        text.setColor(0xFFFFFFFF);
        String nm = fit(side.shortName, w * 0.6f);
        c.drawText(nm, x0 + 32 * k, y + 17 * k, text);
        if (!t.formation.isEmpty()) {
            float fx = x0 + 32 * k + text.measureText(nm) + 10 * k;
            text.setTypeface(w600);
            text.setTextSize(12 * k);
            text.setLetterSpacing(0.08f);
            text.setColor(FAINT);
            c.drawText(t.formation, fx, y + 16.5f * k, text);
            text.setLetterSpacing(0f);
        }
        y += 32 * k;
        int n = t.lines.size(), most = 1;
        for (List<LineupsBar.Player> row : t.lines) most = Math.max(most, row.size());
        float p = Math.min(w / (most * 1.1f + 0.3f), (shape == PHONE ? 92 : 68) * k), cardH = 1.58f * p, rowH = cardH + 8 * k;
        float ph = n * rowH + 18 * k;
        glassPanel(c, x0, y, x1, y + ph, 20 * k, Math.max(1, k));
        // the pitch's marks, faint: the centre circle's half at the top, the box at the foot
        line.setColor(0x1AFFFFFF);
        line.setStrokeWidth(Math.max(1, 1.4f * k));
        float mx = (x0 + x1) / 2f;
        r.set(mx - w * 0.15f, y - w * 0.15f, mx + w * 0.15f, y + w * 0.15f);
        c.drawArc(r, 0, 180, false, line);
        c.drawRect(mx - w * 0.3f, y + ph - cardH * 0.62f, mx + w * 0.3f, y + ph, line);
        CardShape cards = home ? homeBig : awayBig;
        LinearGradient shade = panelShade(home);
        float cy = y + 10 * k;
        for (int li = n - 1; li >= 0; li--) {
            List<LineupsBar.Player> row = t.lines.get(li);
            int cnt = row.size();
            float span = cnt * p + (cnt - 1) * p * 0.1f, sx = x0 + (w - span) / 2f;
            for (int i = 0; i < cnt; i++) {
                // the line runs right to left as the side plays: going up the screen, that is right to left here
                LineupsBar.Player pl = row.get(cnt - 1 - i);
                String[] who = names.get(pl);
                if (who == null) continue;
                playerCard(c, sx + i * p * 1.1f, cy, p, look, shade, cards, pl.number, who, pl.espnId, m.get(who[2]), false);
            }
            cy += rowH;
        }
        y += ph + 14 * k;
        // the bench: smaller cards, those who have come on with the minute
        y = label(c, "BENCH", x0 + 2 * k, y, 11 * k);
        float bp = Math.min(w / (6 * 1.1f), (shape == PHONE ? 62 : 50) * k), bh = 1.58f * bp + 8 * k;
        int perRow = Math.max(1, (int) ((w + bp * 0.1f) / (bp * 1.1f)));
        CardShape bench = home ? homeBench : awayBench;
        int at = 0;
        for (String[] row : side.lineup) {
            if ("1".equals(row[LineupsBar.P_STARTER])) continue;
            String[] who = names.get(row);
            if (who == null) continue;
            float bx = x0 + (at % perRow) * bp * 1.1f, by = y + (at / perRow) * bh;
            playerCard(c, bx, by, bp, look, shade, bench, row[LineupsBar.P_NUMBER], who, row[LineupsBar.P_ID], m.get(who[2]), true);
            at++;
        }
        if (at == 0) return note(c, "No bench named", x0, y, x1);
        return y + ((at + perRow - 1) / perRow) * bh;
    }

    /**
     * A player's card at (x, y), its panel p wide, as the Sports pages draw them: the panel in his club's colours with its
     * corners cut, his photo rising out of its top (or his initials in a faint ring), his number on a coin in the club's
     * colour, his first name small over his surname large, his position under; what the picture has shown of him
     * (a card, a goal, off or on with the minute) at its corners. Nothing is made here: every part is cached or reused.
     */
    private void playerCard(Canvas c, float x, float y, float p, SquadLook look, LinearGradient shade, CardShape cs,
                            String number, String[] who, String espnId, Marks mk, boolean benched) {
        float panelY = y + 0.18f * p, panelH = 1.40f * p;
        cs.ensure(p, panelH);
        c.save();
        c.translate(x, panelY);
        matrix.setScale(1, panelH);
        shade.setLocalMatrix(matrix);
        panelFill.setShader(shade);
        panelFill.setPathEffect(cs.effect);
        c.drawPath(cs.path, panelFill);
        matrix.setScale(1, panelH * 0.6f);
        rimShade.setLocalMatrix(matrix);
        panelRim.setStyle(Paint.Style.STROKE);
        panelRim.setStrokeWidth(Math.max(1f, p * 0.012f));
        panelRim.setShader(rimShade);
        panelRim.setPathEffect(cs.effect);
        c.drawPath(cs.path, panelRim);
        c.restore();
        // the photo, rising out of the panel's top; cut at the panel's sides and above the names
        Bitmap b = espnId == null || espnId.isEmpty() ? null : photos.get(espnId);
        float faceFoot = panelY + 0.86f * p, mid = x + p / 2f;
        if (b != null && !b.isRecycled() && b.getWidth() > 0) {
            float pw = 1.12f * p, phh = pw * b.getHeight() / b.getWidth();
            c.save();
            c.clipRect(x, y - 0.05f * p, x + p, faceFoot);
            r.set(mid - pw / 2f, y, mid + pw / 2f, y + phh);
            c.drawBitmap(b, null, r, photo);
            c.restore();
        } else {
            line.setColor(0x33FFFFFF);
            line.setStrokeWidth(Math.max(1, p * 0.015f));
            c.drawCircle(mid, panelY + 0.42f * p, 0.27f * p, line);
            text.setTypeface(nameBold);
            text.setTextSize(0.2f * p);
            text.setColor(0x8CFFFFFF);
            text.setTextAlign(Paint.Align.CENTER);
            c.drawText(who[3], mid, panelY + 0.49f * p, text);
            text.setTextAlign(Paint.Align.LEFT);
        }
        // the number on its coin
        if (number != null && !number.isEmpty()) {
            float cd = 0.30f * p, coinX = x + 0.86f * p, coinY = panelY + 0.30f * panelH;
            fill.setColor(look.coin);
            c.drawCircle(coinX, coinY, cd / 2f, fill);
            text.setTypeface(nameBold);
            text.setTextSize(cd * 0.48f);
            text.setColor(look.coinInk);
            text.setTextAlign(Paint.Align.CENTER);
            c.drawText(number, coinX, coinY + cd * 0.17f, text);
            text.setTextAlign(Paint.Align.LEFT);
        }
        // the names: the first small, the surname large (smaller when long), the position under
        float k = u;
        text.setTextAlign(Paint.Align.CENTER);
        if (!who[0].isEmpty()) {
            text.setTypeface(nameLight);
            text.setTextSize(Math.max(0.12f * p, 7.5f * k));
            text.setColor(0xD9FFFFFF);
            c.drawText(fit(who[0], p * 0.94f), mid, panelY + 0.99f * p, text);
        }
        text.setTypeface(nameBold);
        float size = Math.max(0.21f * p, 9.5f * k);
        text.setTextSize(size);
        float lw = text.measureText(who[1]);
        if (lw > p * 0.94f) text.setTextSize(Math.max(size * 0.62f, size * p * 0.94f / lw));
        text.setColor(0xFFFFFFFF);
        c.drawText(fit(who[1], p * 0.96f), mid, panelY + 1.18f * p, text);
        if (!who[4].isEmpty()) {
            text.setTypeface(w600);
            text.setTextSize(Math.max(0.095f * p, 7f * k));
            text.setLetterSpacing(0.08f);
            text.setColor(FAINT);
            c.drawText(who[4], mid, panelY + 1.32f * p, text);
            text.setLetterSpacing(0f);
        }
        text.setTextAlign(Paint.Align.LEFT);
        if (mk == null) return;
        // a card at the top left; his goals under the coin; off or on, with the minute, along the top
        float ix = x + 0.13f * p, iy = panelY + 0.13f * p;
        if (mk.red || mk.yellow) {
            r.set(ix - 0.06f * p, iy - 0.085f * p, ix + 0.06f * p, iy + 0.085f * p);
            fill.setColor(mk.red ? RED_CARD : YELLOW_CARD);
            c.drawRoundRect(r, 0.02f * p, 0.02f * p, fill);
            iy += 0.24f * p;
        }
        for (int g = 0; g < Math.min(3, mk.goals); g++) {
            ball(c, x + 0.86f * p - g * 0.13f * p, panelY + 0.30f * panelH + 0.27f * p, 0.075f * p, false);
        }
        String minute = benched ? mk.on : mk.off;
        if (!minute.isEmpty()) {
            boolean on = benched;
            float rad = 0.085f * p;
            // on a dark pill, so the minute reads over the photo
            text.setTypeface(w700);
            text.setTextSize(Math.max(0.1f * p, 7.5f * k));
            r.set(ix - rad - 0.03f * p, iy - rad - 0.025f * p, ix + rad + 0.07f * p + text.measureText(minute), iy + rad + 0.025f * p);
            fill.setColor(0xE611154A);
            c.drawRoundRect(r, r.height() / 2, r.height() / 2, fill);
            fill.setColor(on ? GREEN : 0xFFFF5A5F);
            c.drawCircle(ix, iy, rad, fill);
            line.setColor(0xFFFFFFFF);
            line.setStrokeWidth(Math.max(1, rad * 0.3f));
            float a = rad * 0.5f, dir = on ? -1 : 1;
            c.drawLine(ix, iy - a * dir, ix, iy + a * dir, line);
            c.drawLine(ix, iy + a * dir, ix - a * 0.7f, iy + a * 0.3f * dir, line);
            c.drawLine(ix, iy + a * dir, ix + a * 0.7f, iy + a * 0.3f * dir, line);
            text.setColor(on ? GREEN : 0xFFFF8A8E);
            c.drawText(minute, ix + rad + 0.03f * p, iy + text.getTextSize() * 0.36f, text);
        }
    }
    private static int used(MatchFeed.Side side, Map<String, Marks> m) {
        int n = 0;
        for (String[] p : side.lineup) {
            Marks mk = m.get(p[LineupsBar.P_NAME]);
            if (!"1".equals(p[LineupsBar.P_STARTER]) && mk != null && !mk.on.isEmpty()) n++;
        }
        return n;
    }

    private void pitch(Canvas c, float x, float y, float w, float h) {
        r.set(x, y, x + w, y + h);
        fill.setColor(0xFF2E8B45);
        c.drawRoundRect(r, 12 * u, 12 * u, fill);
        // the mown stripes
        fill.setColor(0xFF34964C);
        int bands = 12;
        c.save();
        path.reset();
        path.addRoundRect(r, 12 * u, 12 * u, Path.Direction.CW);
        c.clipPath(path);
        for (int i = 0; i < bands; i += 2) c.drawRect(x, y + h * i / bands, x + w, y + h * (i + 1) / bands, fill);
        c.restore();
        line.setColor(0x8CFFFFFF);
        line.setStrokeWidth(1.4f * u);
        float m = 8 * u;
        r.set(x + m, y + m, x + w - m, y + h - m);
        c.drawRect(r, line);
        c.drawLine(r.left, y + h / 2, r.right, y + h / 2, line);
        c.drawCircle(x + w / 2, y + h / 2, w * 0.14f, line);
        float bw = w * 0.5f, bd = h * 0.11f;
        c.drawRect(x + (w - bw) / 2, r.top, x + (w + bw) / 2, r.top + bd, line);
        c.drawRect(x + (w - bw) / 2, r.bottom - bd, x + (w + bw) / 2, r.bottom, line);
    }

    /** A side's eleven on its half of the pitch: its keeper by its own goal, each line further up. */
    private void team(Canvas c, LineupsBar.Team t, float x, float y, float w, float h, boolean home, Map<String, Marks> m) {
        if (t == null || t.lines.isEmpty()) return;
        int n = t.lines.size();
        float half = h / 2f, rad = Math.min(w / 14f, 15 * u);
        for (int li = 0; li < n; li++) {
            List<LineupsBar.Player> row = t.lines.get(li);
            // from its own goal line (the keeper) to near halfway (the attack)
            float depth = n == 1 ? 0 : (float) li / (n - 1);
            float py = home ? y + h - (half * 0.12f + depth * half * 0.74f) : y + (half * 0.12f + depth * half * 0.74f);
            for (int i = 0; i < row.size(); i++) {
                LineupsBar.Player p = row.get(i);
                // the list runs right to left as the side plays: on the screen that is right to left for the side going
                // up, and left to right for the side coming down
                float f = (i + 1f) / (row.size() + 1f);
                float px = home ? x + w * (1 - f) : x + w * f;
                player(c, p, px, py, rad, home, m.get(fullName(t, p, home)));
            }
        }
    }

    /** The full name of a player of a line-up as the events call him (they name players in full). */
    private String fullName(LineupsBar.Team t, LineupsBar.Player p, boolean home) {
        if (sum == null) return p.name;
        for (String[] row : (home ? sum.home : sum.away).lineup) {
            if (row[LineupsBar.P_ID].equals(p.espnId) && !p.espnId.isEmpty()) return row[LineupsBar.P_NAME];
        }
        return p.name;
    }

    private void player(Canvas c, LineupsBar.Player p, float cx, float cy, float rad, boolean home, Marks mk) {
        Bitmap b = p.espnId == null ? null : photos.get(p.espnId);
        int team = home ? HOME : 0xFF1F9D5C;
        if (b != null && !b.isRecycled()) {
            fill.setColor(0xFFE9ECF2);
            c.drawCircle(cx, cy, rad, fill);
            BitmapShader sh = shaders.get(b);
            if (sh == null) {
                sh = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                shaders.put(b, sh);
            }
            float sc = Math.max(2 * rad / b.getWidth(), 2 * rad / b.getHeight());
            matrix.setScale(sc, sc);
            matrix.postTranslate(cx - b.getWidth() * sc / 2, cy - rad);
            sh.setLocalMatrix(matrix);
            photo.setShader(sh);
            c.drawCircle(cx, cy, rad, photo);
            photo.setShader(null);
            line.setColor(team);
            line.setStrokeWidth(2.4f * u);
            c.drawCircle(cx, cy, rad, line);
        } else {
            fill.setColor(home ? 0xFF1B4FB8 : 0xFFF2F4F8);
            c.drawCircle(cx, cy, rad, fill);
            line.setColor(home ? 0xFFFFFFFF : 0xFF1F9D5C);
            line.setStrokeWidth(1.8f * u);
            c.drawCircle(cx, cy, rad, line);
            text.setTypeface(w700);
            text.setTextSize(rad * 0.82f);
            text.setColor(home ? 0xFFFFFFFF : 0xFF0E5E37);
            text.setTextAlign(Paint.Align.CENTER);
            c.drawText(p.number, cx, cy + rad * 0.3f, text);
            text.setTextAlign(Paint.Align.LEFT);
        }
        // the name under him, when there is room
        if (namesOnPitch && rad >= 11 * u) {
            text.setTypeface(w600);
            text.setTextSize(Math.max(8.5f * u, rad * 0.62f));
            text.setColor(0xFFFFFFFF);
            text.setTextAlign(Paint.Align.CENTER);
            text.setShadowLayer(3 * u, 0, 1 * u, 0xCC000000);
            c.drawText(fit(p.name, rad * 4.2f), cx, cy + rad + text.getTextSize() + 1 * u, text);
            text.clearShadowLayer();
            text.setTextAlign(Paint.Align.LEFT);
        }
        if (mk == null) return;
        float bx = cx + rad * 0.72f, by = cy - rad * 0.9f;
        if (mk.red || mk.yellow) {
            r.set(bx - rad * 0.22f, by - rad * 0.3f, bx + rad * 0.22f, by + rad * 0.3f);
            fill.setColor(mk.red ? RED_CARD : YELLOW_CARD);
            c.drawRoundRect(r, rad * 0.06f, rad * 0.06f, fill);
        }
        if (!mk.off.isEmpty()) {
            float ax = cx - rad * 0.8f, ay = cy - rad * 0.8f;
            fill.setColor(0xFFFF5A5F);
            c.drawCircle(ax, ay, rad * 0.36f, fill);
            line.setColor(0xFFFFFFFF);
            line.setStrokeWidth(rad * 0.12f);
            c.drawLine(ax, ay - rad * 0.18f, ax, ay + rad * 0.18f, line);
            c.drawLine(ax, ay + rad * 0.18f, ax - rad * 0.13f, ay + rad * 0.04f, line);
            c.drawLine(ax, ay + rad * 0.18f, ax + rad * 0.13f, ay + rad * 0.04f, line);
        }
        if (mk.goals > 0) ball(c, cx + rad * 0.78f, cy + rad * 0.72f, rad * 0.34f, false);
    }

    // ---- Table ---------------------------------------------------------------------------------------------------------

    private float table(Canvas c, float x0, float y, float x1, boolean slice) {
        float k = u;
        if (table == null || sum == null) {
            return note(c, hasTable || sum == null ? "Reading the table" : "No league table for this competition", x0 + 8 * k, y + 10 * k, x1 - 8 * k);
        }
        List<FullTime.Club> rows = slice ? FullTime.slice(table, sum.home.id, sum.away.id) : table;
        if (rows == null) rows = table;
        float row = 40 * k, pad = 12 * k;
        float cPts = x1 - pad, cGd = cPts - 56 * k, cP = cGd - 50 * k, cClub = x0 + pad + 52 * k;
        text.setTypeface(w600);
        text.setTextSize(11.5f * k);
        text.setColor(FAINT);
        c.drawText("POS", x0 + pad, y + 14 * k, text);
        c.drawText("CLUB", cClub, y + 14 * k, text);
        text.setTextAlign(Paint.Align.RIGHT);
        c.drawText("P", cP, y + 14 * k, text);
        c.drawText("GD", cGd, y + 14 * k, text);
        c.drawText("PTS", cPts, y + 14 * k, text);
        text.setTextAlign(Paint.Align.LEFT);
        y += 26 * k;
        for (FullTime.Club cl : rows) {
            if (cl == null) {
                text.setColor(FAINT);
                text.setTextAlign(Paint.Align.CENTER);
                c.drawText("···", (x0 + x1) / 2, y + 16 * k, text);
                text.setTextAlign(Paint.Align.LEFT);
                y += 24 * k;
                continue;
            }
            boolean ours = cl.id.equals(sum.home.id) || cl.id.equals(sum.away.id);
            if (ours) {
                r.set(x0, y + 2 * k, x1, y + row - 2 * k);
                fill.setColor(0x1FFFFFFF);
                c.drawRoundRect(r, 10 * k, 10 * k, fill);
            }
            float base = y + row / 2 + 5.5f * k;
            text.setTypeface(ours ? w800 : w600);
            text.setTextSize(15 * k);
            text.setColor(0xFFFFFFFF);
            c.drawText(String.valueOf(cl.rank), x0 + pad, base, text);
            int moved = cl.moved();
            if (moved != 0) {
                path.reset();
                float ax = x0 + pad + 30 * k, ay = y + row / 2, a = 5 * k;
                if (moved > 0) {
                    path.moveTo(ax - a, ay + a * 0.6f);
                    path.lineTo(ax + a, ay + a * 0.6f);
                    path.lineTo(ax, ay - a * 0.7f);
                } else {
                    path.moveTo(ax - a, ay - a * 0.6f);
                    path.lineTo(ax + a, ay - a * 0.6f);
                    path.lineTo(ax, ay + a * 0.7f);
                }
                path.close();
                fill.setColor(moved > 0 ? GREEN : RED_CARD);
                c.drawPath(path, fill);
            }
            text.setTypeface(ours ? w700 : w500);
            c.drawText(fit(cl.shortName.isEmpty() ? cl.name : cl.shortName, cP - 30 * k - cClub), cClub, base, text);
            text.setTextAlign(Paint.Align.RIGHT);
            text.setTypeface(w500);
            text.setColor(0xCCFFFFFF);
            c.drawText(String.valueOf(cl.p), cP, base, text);
            c.drawText(FullTime.gd(cl.gd()), cGd, base, text);
            text.setTypeface(w800);
            text.setColor(0xFFFFFFFF);
            c.drawText(String.valueOf(cl.pts), cPts, base, text);
            text.setTextAlign(Paint.Align.LEFT);
            y += row;
        }
        text.setTypeface(w500);
        text.setTextSize(12 * k);
        text.setColor(FAINT);
        c.drawText(shown.phase == PictureSync.PRE ? "The table as it stands" : "Live table · the score as your picture has it",
                x0 + pad, y + 22 * k, text);
        return y + 30 * k;
    }

    // ---- Other scores --------------------------------------------------------------------------------------------------

    private float othersList(Canvas c, float x0, float y, float x1, float bottom) {
        float k = u;
        if (others.isEmpty()) return note(c, "No other games in this competition today", x0, y + 10 * k, x1);
        float h = 72 * k, gap = 10 * k;
        for (MatchFeed.Other o : others) {
            if (y + h > bottom) break;
            boolean goal = !o.goal.isEmpty();
            // the launcher's Tonight cards: glass with a brighter rim, gold while a goal has just gone in
            slimCard(c, x0, y, x1, y + h, 16 * k, Math.max(1, k));
            if (goal) {
                fill.setColor(0x26FFD04D);
                c.drawRoundRect(r, 16 * k, 16 * k, fill);
                line.setColor(GOLD);
                line.setStrokeWidth(2 * k);
                c.drawRoundRect(r, 16 * k, 16 * k, line);
            }
            float right = x1 - 16 * k, sx = right - 70 * k;
            boolean pre = "pre".equals(o.state);
            for (int s = 0; s < 2; s++) {
                float base = y + (s == 0 ? 30 : 56) * k;
                text.setTypeface(w600);
                text.setTextSize(15 * k);
                text.setColor(0xFFFFFFFF);
                c.drawText(fit(s == 0 ? o.home : o.away, sx - x0 - 40 * k), x0 + 16 * k, base, text);
                if (!pre) {
                    text.setTypeface(w800);
                    text.setTextAlign(Paint.Align.RIGHT);
                    c.drawText(String.valueOf(s == 0 ? o.homeScore : o.awayScore), sx, base, text);
                    text.setTextAlign(Paint.Align.LEFT);
                }
            }
            text.setTypeface(w700);
            text.setTextSize(13 * k);
            text.setTextAlign(Paint.Align.RIGHT);
            if (goal) {
                text.setColor(GOLD);
                c.drawText("GOAL", right, y + 32 * k, text);
                c.drawText(o.detail, right, y + 52 * k, text);
            } else {
                // live in the launcher's red (its dot before the minute), to come in its gold, over dimmed
                text.setColor(o.live() ? 0xFFFF6B76 : pre ? GOLD : DIM);
                String when = pre ? kickoffWords(o.kickoff) : shortDetail(o.detail);
                c.drawText(when, right, y + h / 2 + 5 * k, text);
                if (o.live()) {
                    fill.setColor(LIVE);
                    c.drawCircle(right - text.measureText(when) - 9 * k, y + h / 2, 3.5f * k, fill);
                }
            }
            text.setTextAlign(Paint.Align.LEFT);
            y += h + gap;
        }
        return y;
    }

    /** Pure: a scoreboard's status as the card says it: "FT", "HT", "67'". */
    static String shortDetail(String d) {
        if (d == null) return "";
        String t = d.trim();
        if (t.equalsIgnoreCase("Halftime")) return "HT";
        if (t.equalsIgnoreCase("Full Time") || t.equalsIgnoreCase("Final")) return "FT";
        return t.length() > 8 ? t.substring(0, 8) : t;
    }

    private static String kickoffWords(long at) {
        if (at <= 0) return "";
        java.time.ZonedDateTime z = java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.systemDefault());
        return String.format(Locale.UK, "%02d:%02d", z.getHour(), z.getMinute());
    }
}
