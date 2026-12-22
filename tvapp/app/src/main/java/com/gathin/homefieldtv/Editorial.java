package com.gathin.homefieldtv;

import com.gathin.broadcast.OkKey;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ComposeShader;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.view.KeyEvent;
import android.view.View;

import com.gathin.homefieldtv.engine.Catalog;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.Shelves;
import com.gathin.homefieldtv.engine.Tmdb;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The Editorial Home, Movies and TV Shows (Settings › Appearance › Home style), laid out as the family's other film app
 * lays them out, in 07's look, made for the remote (design px of a 1920 x 1080 screen): one row in focus at a time, its
 * title at the top left under the tab bar; whichever title the remote is on grows from its poster into a big wide card
 * (its backdrop, its TMDB logo or its name in big lettering, how far it was watched and its episode on Continue
 * Watching), the rest of the row posters bleeding off the right, the row sliding so the remote's card stays at the left;
 * under the row its score, year, genre and length (or its episode), then three lines of its story; the next row under it,
 * dimmed. Moving along, the card left shrinks back to a poster as the next one grows, its picture cross-fading from
 * poster to backdrop (Lite: the width alone, no cross-fade). Down goes to the next row, the page rising (past the last,
 * back to the first); Up to the one before. Home, Movies and TV Shows have a carousel above the rows: ONE card across the
 * page (1740 x 580, nothing of the next at its side, page dots under it): its picture, what it is, its logo or name, its
 * score, year, genre, age and length, its story and View Details; Left and Right along it as far as its ends, and its own
 * steps (heroNext, timed by EditorialPage) on round from its last to its first while it is in sight, the old card sliding
 * out as the new one slides in (Lite: cross-fading). Over the page's own blurred picture (Ground). Only what is in sight
 * is drawn; nothing is made while drawing but a card's words as they first show. Once the remote's wide card has settled, its trailer may play in it
 * (EditorialPage's Trailer, in a window over the card where trailerSpot says it is).
 *
 * <p>A frame is kept light for a slow graphics chip, the look as it was: the page's ground is one layer, also while it
 * cross-fades (Ground); a poster that hides the card's frame is drawn without the frame under it; a grown card's foot and
 * the carousel card's shade and foot go with their picture in one draw (Composed); under a card drawn whole the shadow's
 * middle it hides is left out (Shadows.underSolid). A direction held down (its repeats): the remote moves on with each
 * repeat, nothing is read for the titles it only passes (their backdrops, the page's picture, the read-ahead: the host is
 * told once it lands), and once it is let go the row or the page lands at once (Glide.land) rather than gliding on after
 * the remote; the carousel takes a held key's next step once its slide is nearly in (HERO_HELD), never piling slides up.
 */
final class Editorial extends View {
    interface Host {
        /** The remote moved: to a carousel card (row null) or a row's card. */
        void focused(Row row, Card card);

        /** OK on a card (row null: the carousel's). */
        void chosen(Row row, Card card);

        /** OK held on a card. */
        void held(Row row, Card card);

        /** The remote ran off the top (Ui.UP); true when the host took it. */
        boolean edge(int dir);

        /** The carousel moved by hand (Left or Right on it): its own steps wait a while. */
        void heroMoved();

        /** A carousel title came to the front with the remote on it or up over it (a move, a step or the remote arriving). */
        void heroOn();

        /** The remote is near the end of a row whose source has more (a TMDB row's next page). */
        void more(Row row);

        /**
         * A held key let go (no repeat for HOLD_GAP): the remote's card is where it landed. While a key is held the
         * pictures the remote passes are not read (focused tells the host of each card; holding() is true meanwhile).
         */
        void landed(Row row, Card card);
    }

    /** Where the remote is: the carousel, the rows. */
    static final int HERO = 0, ROWS = 1;

    /** A card: what it stands for, its pictures, its words (made as it is set, never while drawing). */
    static final class Card {
        final Shelves.Pick pick;
        /** Its poster and its wide picture (the backdrop). */
        final String poster, wide;
        /** Its name, and as cut for a card with no picture. */
        String name = "", shortName = "";
        /** The line under the row: its score ("74%"), year, genre, age, length ("1h 49m") or episode ("S2:E4"). */
        String score = "", year = "", genre = "", age = "", length = "";
        /** Its story, TMDB's logo ("" for its name in lettering), its episode's chip on Continue Watching. */
        String story = "", logo = "", episode = "";
        float progress = -1f;
        /**
         * Its logo is still being looked for (TMDB not yet asked or not yet answered): no mark is drawn meanwhile, never its
         * name; logoFade: it came after the card was first made, so it fades in.
         */
        boolean logoPending, logoFade;
        /** The carousel's: what it is ("FILM"), whether it is on My List, its page's details and TMDB's extras. */
        String kicker = "";
        boolean onList;
        Catalog.Details details;
        Tmdb.Extras extras;
        /** Home's Live now: the channel this card watches (null: a title's card). */
        com.gathin.homefieldtv.engine.Channel channel;
        /**
         * Home's own rows' marks over its picture: a chip at its top left (badge: "NEW", "FT"; badgePlay with the play
         * sign before it) or the channel's logo there (cornerLogo), a chip at its top right (corner: "From phone", or
         * LIVE in red: cornerLive), its length at its foot right (time: "9:12"); a game's crests either side of its score
         * at its foot left (scoreLine, in place of its mark). All "" as it comes: a title's card has none.
         */
        String badge = "", corner = "", cornerLogo = "", time = "", scoreLine = "", homeCrest = "", awayCrest = "";
        boolean badgePlay, cornerLive;
        /** The carousel's button ("" for View Details) and its icon (-1: none). */
        String button = "";
        int buttonIcon = -1;
        /** What OK plays (a highlight's clip: sports.Highlights.Clip), null for none. */
        Object clip;

        Card(Shelves.Pick pick, String poster, String wide) {
            this.pick = pick;
            this.poster = poster == null ? "" : poster;
            this.wide = wide == null || wide.isEmpty() ? this.poster : wide;
        }

        Catalog.Title title() {
            return pick.title;
        }
    }

    /** A row: its id (kept with the remote's place), title and cards. */
    static final class Row {
        final String id, title;
        final List<Card> cards;
        final int total;
        boolean more;
        int focus;
        /** Quieter words after its title ("8 games", "Synced with your phone"), "" for none. */
        String note = "";
        final Glide x = new Glide(Look07.SCROLL_MS);
        /** Made from this shelf (the page keeps a row while its shelf is the same). */
        Object from;

        Row(String id, String title, List<Card> cards, int total) {
            this.id = id;
            this.title = title;
            this.cards = cards == null ? Collections.emptyList() : cards;
            this.total = total;
        }
    }

    // ---- places (design px) ------------------------------------------------------------------------------------------
    static final float LEFT = 90f, ROW_Y = 150f, HEAD = 52f, CARD_H = 440f, WIDE_W = 760f, POSTER_W = 280f, GAP = 16f,
            BLOCK = 700f, INFO = 46f, STORY = 76f, STORY_W = 840f, CARD_R = 18f;
    /**
     * The carousel: ONE card across the page (the family: "the top card carousel should be one card that goes
     * automatically or I can scroll through"), nothing of the next peeking at its side; a move slides the old card out a
     * screen's width (HERO_TRAVEL) as the new one slides in (Lite: one cross-fades into the other), the dots under it.
     */
    static final float HERO_T = 150f, HERO_W = 1920f - 2 * LEFT, HERO_H = 580f, HERO_TRAVEL = 1920f, HERO_R = 40f, DOTS_Y = 762f,
            FIRST_ROW = 806f;
    /**
     * The boxes a title's logo (TMDB's title art) is fitted inside, whole and at its own shape, never cropped (Pics.FIT,
     * drawn at its own pixels, as the cover page draws it): the carousel's, at the foot left of its words, and a wide
     * card's, at its foot.
     */
    static final float HERO_LOGO_W = 760f, HERO_LOGO_H = 220f, CARD_LOGO_W = WIDE_W * 0.62f, CARD_LOGO_H = 120f;
    /** The next row's pictures: dimmed to this much. */
    static final int DIM = 107;
    /** How long the page takes to rise to a row, the carousel to slide, a card to grow, the words to come in after. */
    static final long DOWN_MS = 380, HERO_MS = 420, GROW_MS = 300, WORDS_DELAY = 110, WORDS_MS = 340;
    /**
     * A key held (its repeats, 20 a second): let go once no repeat has come for HOLD_GAP; the row (or the page) then
     * lands within LAND_MS from wherever its glide had got to, at its own speed (nothing glides on after the remote). The
     * carousel takes a held key's next step only once its slide is HERO_HELD of the way in (never a backlog of slides).
     */
    static final long HOLD_GAP = 130, LAND_MS = 110;
    static final float HERO_HELD = 96f;

    private final List<Card> hero = new ArrayList<>();
    private final List<Row> rows = new ArrayList<>();
    private int heroAt, row, area = HERO;
    private final Glide y = new Glide(DOWN_MS);
    /** The carousel's move: 0 to 100 of the way from the card it left (heroWas, -1: none) to heroAt, in heroDir. */
    private final Glide heroSlide = new Glide(HERO_MS, 100f);
    private int heroWas = -1, heroDir = 1, heroDrawn;
    /** The card growing in the remote's row (0 to 100 of the way to wide), and the one shrinking back (100 to 0). */
    private final Glide grow = new Glide(GROW_MS, 100f), shrink = new Glide(GROW_MS, 100f);
    private Card growing, shrinking;
    private Host host;
    private boolean active = true;
    private final Ground ground;
    private final Lift07 heroLift = new Lift07(), cardLift = new Lift07();
    private final Shaders shaders = new Shaders();

    // The words of the remote's card (its row's line and story, or the carousel's), laid out when it changes.
    private final Hero07.Mark heroMark = new Hero07.Mark(68f);
    private final Hero07.Mark[] marks = {new Hero07.Mark(46f), new Hero07.Mark(46f), new Hero07.Mark(46f)};
    private final Card[] marked = new Card[3];
    private int markNext;
    private StaticLayout story, heroStory;
    private Card storyFor, heroFor;
    private long wordsAt = -100_000L;
    private Object wordsKey;
    private String note = "", noteWhy = "";

    private final TextPaint headP, quietHead, lineP, scoreP, storyP, heroStoryP, kickP, nameP, chipP, noteP, whyP, noteRowP, scoreBigP;
    private final Paint markP = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), edge = new Paint(Paint.ANTI_ALIAS_FLAG),
            shade = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG), foot = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG),
            cardFoot = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG), thumbP = new Paint(Paint.ANTI_ALIAS_FLAG),
            chipFill = new Paint(Paint.ANTI_ALIAS_FLAG), frame = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path thumb = new Path();
    private final RectF r = new RectF();
    private final Runnable redraw = this::invalidate;
    /** A key is held (its repeats coming): the pictures passed are not read, the glides land once it is let go. */
    private boolean holding;
    private final Runnable letGo = this::letGo;
    /** The pictures with what is drawn over them as one shader (a wide card's foot, the carousel's shade and foot). */
    private final Composed overWide = new Composed(), overHero = new Composed();
    private Shader wideFootPx, heroShadePx;
    private float wideFootFor = -1f, heroShadeFor = -1f;
    /** The words under the remote's row laid out when they are first drawn (none made while a key is held). */
    private boolean storyDue;

    Editorial(Context c) {
        super(c);
        Cine.init(c);
        ground = new Ground(this);
        headP = Type.paint(Type.H3, Type.BOLD, Look07.L1);
        quietHead = Type.paint(Type.H3, Type.BOLD, Look07.L3);
        lineP = Type.paint(26f, Type.MEDIUM, Look07.L1);
        scoreP = Type.paint(24f, Type.SEMIBOLD, Look07.GREEN);
        storyP = Type.paint(24f, Type.REGULAR, Look07.L2);
        heroStoryP = Type.paint(24f, Type.REGULAR, Look07.L2);
        kickP = Type.label(Type.LABEL, Look07.L2);
        nameP = Type.paint(26f, Type.BOLD, Look07.L1);
        nameP.setShadowLayer(Ui.f(10f), 0, Ui.f(2f), 0x99000000);
        chipP = Type.paint(17f, Type.BOLD, Look07.L1);
        noteP = Type.paint(Type.H2, Type.BOLD, Look07.L1);
        whyP = Type.paint(Type.SUB, Type.MEDIUM, Look07.L2);
        noteRowP = Type.paint(24f, Type.MEDIUM, Look07.L3);
        scoreBigP = Type.paint(44f, Type.BOLD, Look07.L1);
        scoreBigP.setShadowLayer(Ui.f(10f), 0, Ui.f(2f), 0x99000000);
        edge.setStyle(Paint.Style.STROKE);
        frame.setColor(Look07.CARD_FRAME);
        chipFill.setColor(0xB3000000);
        thumbP.setColor(Look07.GREEN);
        // The carousel card's words' side: deep on the left, clear by 64 % of its width (over a unit width), and its foot.
        shade.setShader(new LinearGradient(0, 0, 1, 0, new int[]{0xF208080E, 0xD908080E, 0x6608080E, 0x0008080E},
                new float[]{0f, 0.35f, 0.7f, 1f}, Shader.TileMode.CLAMP));
        foot.setShader(new LinearGradient(0, 0, 0, 1, new int[]{0x00000000, 0x00000000, 0xA6000000},
                new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        // A wide card's foot under its logo.
        cardFoot.setShader(new LinearGradient(0, 0, 0, 1, new int[]{0x00000000, 0x00000000, 0xB3000000},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        // The score's thumb, 26 px: its cuff and its hand.
        float u = Ui.f(1f);
        thumb.addRoundRect(new RectF(0, 11 * u, 6 * u, 26 * u), 1.5f * u, 1.5f * u, Path.Direction.CW);
        thumb.moveTo(8 * u, 11 * u);
        thumb.lineTo(13 * u, 2 * u);
        thumb.quadTo(16.5f * u, 1 * u, 16.5f * u, 5 * u);
        thumb.lineTo(15.5f * u, 9.5f * u);
        thumb.lineTo(23.5f * u, 9.5f * u);
        thumb.quadTo(26.5f * u, 10 * u, 25.5f * u, 13.5f * u);
        thumb.lineTo(23 * u, 24 * u);
        thumb.quadTo(22.5f * u, 26 * u, 20 * u, 26 * u);
        thumb.lineTo(8 * u, 26 * u);
        thumb.close();
        Shadows.prepare(Look07.SH_HERO, HERO_R);
        Shadows.prepare(Look07.SH_BUTTON, 35f);
        Shadows.prepare(Look07.SH_GLASS, 13f);
        Shadows.prepare(Look07.SH_CARD, CARD_R);
        Shadows.prepare(Look07.SH_CARD_UP, CARD_R);
        Pills.prepare();
    }

    void setHost(Host h) {
        host = h;
    }

    /** Whether the remote is in the page (false: on the tab bar above it). */
    void setActive(boolean on) {
        active = on;
        invalidate();
    }

    boolean active() {
        return active;
    }

    /**
     * Where the remote's wide card is on the screen (screen px), lifted as it is drawn, once it has settled there: its
     * trailer's window. False while the card grows or another shrinks, the row slides or the page rises, or the remote
     * isn't in the rows.
     */
    boolean trailerSpot(RectF out) {
        if (active && area == HERO) {
            // The carousel's card, once it has slid into place: its trailer plays behind its words.
            if (heroAt >= hero.size() || heroSliding() || Math.abs(y.value()) > 0.5f) {
                return false;
            }
            // As lifted once it has settled (the remote has rested there long before a trailer starts): steady.
            float g = 1.018f;
            float x = Ui.f(LEFT), top = Ui.f(HERO_T), w = Ui.f(HERO_W), h = Ui.f(HERO_H);
            out.set(x + w / 2f - w * g / 2f, top + h / 2f - h * g / 2f, x + w / 2f + w * g / 2f, top + h / 2f + h * g / 2f);
            return true;
        }
        Row rw = active ? current() : null;
        Card on = rw == null ? null : focusCard();
        if (on == null || on != growing || grow.value() < 99.5f || shrinking != null && shrink.value() > 0.5f) return false;
        if (Math.abs(y.value() - rise(row)) > 0.5f || Math.abs(rw.x.value() - target(rw)) > 0.5f) return false;
        // As lifted once it has settled (a trailer starts long after): the window steady, never following the spring.
        float g = 1.02f;
        float x = Ui.f(LEFT), top = Ui.f(top(row) + HEAD) - Ui.f(y.value()), w = Ui.f(WIDE_W), h = Ui.f(CARD_H);
        out.set(x, top + h / 2f - h * g / 2f, x + w * g, top + h / 2f + h * g / 2f);
        return true;
    }

    // ---- what it shows ----------------------------------------------------------------------------------------------

    /**
     * The carousel's cards and the rows. The remote stays where it was: on the same carousel card (by its title), on the
     * row with the same id and its card; a row that comes in above it moves the page with it, so nothing jumps.
     */
    /** A row's cards' names fitted to their posters (as set() does for any it is given without). Main thread. */
    void fitNames(Row rw) {
        for (Card c : rw.cards) if (c.shortName.isEmpty()) c.shortName = Ui.fit(c.name, nameP, Ui.f(POSTER_W - 32f));
    }

    void set(List<Card> carousel, List<Row> list) {
        Object heroWas = heroAt < hero.size() ? key(hero.get(heroAt)) : null;
        String rowWas = row < rows.size() ? rows.get(row).id : null;
        float atWas = row < rows.size() ? top(row) : 0f;
        for (Row nw : list) {
            for (Row old : rows) {
                if (old == nw) break;
                if (old.id.equals(nw.id)) {
                    nw.focus = Math.min(focusIn(nw, old), Math.max(0, nw.cards.size() - 1));
                    break;
                }
            }
        }
        hero.clear();
        hero.addAll(carousel);
        heroAt = 0;
        for (int i = 0; i < hero.size() && heroWas != null; i++) if (key(hero.get(i)).equals(heroWas)) heroAt = i;
        heroWas = -1;
        heroSlide.jump(100f);
        List<Row> before = new ArrayList<>(rows);
        rows.clear();
        rows.addAll(list);
        int was = row;
        row = 0;
        for (int i = 0; i < rows.size(); i++) {
            Row rw = rows.get(i);
            if (!before.contains(rw)) {
                // A new row in place; one that replaces a row (its next page read) slides on from where that one was.
                Row old = null;
                for (Row o : before) if (o.id.equals(rw.id)) old = o;
                if (old == null) rw.x.jump(target(rw));
                else {
                    rw.x.jump(old.x.value());
                    rw.x.to(target(rw));
                }
            }
            if (rw.id.equals(rowWas)) row = i;
            fitNames(rw);
        }
        if (rowWas == null || row >= rows.size() || !rows.get(row).id.equals(rowWas)) row = Math.min(was, Math.max(0, rows.size() - 1));
        if (area == ROWS && rows.isEmpty() && !hero.isEmpty()) area = HERO;
        if (area == HERO && hero.isEmpty()) area = ROWS;
        if (area == ROWS && rowWas != null && row < rows.size()) y.shift(top(row) - atWas);
        else if (area == ROWS && row < rows.size()) y.jump(rise(row));
        if (area == HERO) y.jump(0f);
        // The remote's card wide at once (a row made again keeps its card grown).
        Card on = focusCard();
        if (on != growing) {
            growing = on;
            shrinking = null;
            grow.jump(100f);
            shrink.jump(0f);
        }
        if (hero.isEmpty() && rows.isEmpty()) ground.set("");
        told(false);
    }

    private static int focusIn(Row nw, Row old) {
        if (old.focus < old.cards.size()) {
            Object k = key(old.cards.get(old.focus));
            for (int i = 0; i < nw.cards.size(); i++) if (key(nw.cards.get(i)).equals(k)) return i;
        }
        return old.focus;
    }

    /** What a card is kept by: its title (a Coming Soon card's, TMDB's id). */
    private static Object key(Card c) {
        String k = c.pick.key();
        return k.isEmpty() ? c : k;
    }

    /** Nothing to show: its words (the playlists still being read, none yet). */
    void note(String head, String why) {
        note = head == null ? "" : head;
        noteWhy = why == null ? "" : why;
        invalidate();
    }

    /** A card's words again (its details, its logo, My List read since). */
    void refresh(Card c) {
        if (c == storyFor) storyFor = null;
        if (c == heroFor) heroFor = null;
        for (int i = 0; i < marked.length; i++) if (marked[i] == c) marked[i] = null;
        // Drawn again only where its words show (a wide card, the carousel's front): a poster's words aren't drawn, so
        // what is read ahead for the cards around the remote draws nothing (nor a still page under a trailer again).
        if (shows(c)) {
            invalidate();
            if (over != null && (heroTrailer || rowTrailer)) over.invalidate();
        }
    }

    /** Whether a card's words or mark are drawn now: its row's wide card, one growing or shrinking, the carousel's front. */
    private boolean shows(Card c) {
        if (c == growing || c == shrinking) return true;
        if (heroAt < hero.size() && hero.get(heroAt) == c) return true;
        if (heroWas >= 0 && heroWas < hero.size() && hero.get(heroWas) == c) return true;
        for (Row rw : rows) if (rw.focus < rw.cards.size() && rw.cards.get(rw.focus) == c) return true;
        return false;
    }

    boolean isEmpty() {
        return hero.isEmpty() && rows.isEmpty();
    }

    int area() {
        return area;
    }

    Row current() {
        return area == ROWS && row < rows.size() ? rows.get(row) : null;
    }

    /** The remote's row's card (whether the remote is on the rows or not). */
    private Card focusCard() {
        if (row >= rows.size()) return null;
        Row rw = rows.get(row);
        return rw.focus < rw.cards.size() ? rw.cards.get(rw.focus) : null;
    }

    /** The card the remote is on (the carousel's, or a row's). */
    Card card() {
        if (area == HERO) return heroAt < hero.size() ? hero.get(heroAt) : null;
        return current() == null ? null : focusCard();
    }

    /** A carousel card a few along from the remote's (to read its picture ahead), or null. */
    Card heroNear(int along) {
        int i = heroAt + along;
        return i < 0 || i >= hero.size() ? null : hero.get(i);
    }

    /** A card of the remote's row (or of the first, from the carousel) a few places along, or null. */
    Card near(int along) {
        if (row >= rows.size()) return null;
        Row rw = rows.get(row);
        int i = rw.focus + along;
        return i < 0 || i >= rw.cards.size() ? null : rw.cards.get(i);
    }

    List<Row> rows() {
        return rows;
    }

    /** The page's picture: the carousel's or the remote's card's. */
    void ground(String url) {
        ground.set(url);
    }

    // ---- places -------------------------------------------------------------------------------------------------------

    /** Where a row's top is on the page (design px, before it rises): the first under the carousel (or the tab bar). */
    private float top(int i) {
        return (hero.isEmpty() ? ROW_Y : FIRST_ROW) + i * BLOCK;
    }

    /** Where a row slides so its card in focus is at the left (the cards before it are posters). */
    private static float target(Row rw) {
        return -Math.max(0, rw.focus) * (POSTER_W + GAP);
    }

    /** How far the page rises for the row the remote is on: that row to the top, under the tab bar. */
    private float rise(int i) {
        return i < 0 || rows.isEmpty() ? 0f : top(i) - ROW_Y;
    }

    // ---- the remote ---------------------------------------------------------------------------------------------

    boolean key(int code) {
        return key(code, 0);
    }

    /**
     * A key, its repeat count as the remote's KeyEvent has it (0: pressed; 1 on: held). Held, the remote moves on each
     * repeat (the carousel once its slide is nearly in), the pictures it passes are not read, and once it is let go the
     * row or the page lands at once (letGo).
     */
    boolean key(int code, int repeat) {
        boolean arrow = code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT || code == KeyEvent.KEYCODE_DPAD_UP
                || code == KeyEvent.KEYCODE_DPAD_DOWN;
        if (arrow) {
            removeCallbacks(letGo);
            holding = repeat > 0 && !Exec.inline;
            if (holding) postDelayed(letGo, HOLD_GAP);
        }
        if (area == HERO) {
            switch (code) {
                case KeyEvent.KEYCODE_DPAD_LEFT:
                    // By hand: as far as its ends (its own steps go round), and its own steps wait.
                    if (heroAt > 0 && heroMay(repeat)) toHero(heroAt - 1, -1);
                    if (host != null) host.heroMoved();
                    return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (heroAt < hero.size() - 1 && heroMay(repeat)) toHero(heroAt + 1, 1);
                    if (host != null) host.heroMoved();
                    return true;
                case KeyEvent.KEYCODE_DPAD_UP:
                    return host != null && host.edge(Ui.UP);
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    if (!rows.isEmpty()) {
                        area = ROWS;
                        toRow(0);
                    }
                    return true;
                default:
                    return false;
            }
        }
        Row rw = current();
        if (rw == null) {
            // Nothing on the page yet: Up goes back to the tab bar, the rest wait.
            if (code == KeyEvent.KEYCODE_DPAD_UP) return host != null && host.edge(Ui.UP);
            return code == KeyEvent.KEYCODE_DPAD_DOWN || code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT;
        }
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (rw.focus > 0) move(rw, rw.focus - 1);
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (rw.focus < rw.cards.size() - 1) move(rw, rw.focus + 1);
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
                if (row > 0) toRow(row - 1);
                else if (!hero.isEmpty()) toTop();
                else return host != null && host.edge(Ui.UP);
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                // Past the last row, back to the first.
                toRow(row < rows.size() - 1 ? row + 1 : 0);
                return true;
            default:
                return false;
        }
    }

    /** Whether a key's repeat may move the carousel now: a press always; held, once its slide is nearly in. */
    private boolean heroMay(int repeat) {
        return repeat <= 0 || !heroSliding() || heroSlide.value() >= HERO_HELD;
    }

    /** To another of the carousel's titles, the old card going out on the side away from dir (+1: on, -1: back). */
    private void toHero(int i, int dir) {
        if (i == heroAt) return;
        // Nearly in (the one before it gone from sight): it goes on from just where it is, as the one going (no jump).
        float from = 0f;
        if (heroSliding() && heroSlide.value() >= HERO_HELD) from = (dir == heroDir ? -1f : 1f) * (100f - heroSlide.value());
        heroWas = heroAt;
        heroAt = i;
        heroDir = dir;
        heroSlide.jump(from);
        heroSlide.to(100f);
        told(true);
    }

    /** No repeat for HOLD_GAP: the held key was let go. The glide lands; the host told where the remote is. */
    private void letGo() {
        if (!holding) return;
        holding = false;
        Row rw = area == ROWS ? current() : null;
        if (rw != null) rw.x.land(LAND_MS);
        y.land(LAND_MS);
        Card c = card();
        if (host != null && c != null) host.landed(rw, c);
        invalidate();
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(letGo);
        holding = false;
    }

    /** Whether a key is held now (its repeats coming): nothing the remote passes is read meanwhile. */
    boolean holding() {
        return holding;
    }

    /** Whether the carousel's card is still on its way in. */
    private boolean heroSliding() {
        return heroWas >= 0 && heroSlide.value() < 99.5f;
    }

    /**
     * The carousel's own step: on to its next title (from its last, back round to its first), but only while it is in
     * sight with the remote on it or up on the tab bar over it, never while the remote is in the rows below. True when
     * it moved.
     */
    boolean heroNext() {
        if (!heroInSight() || hero.size() < 2) return false;
        toHero((heroAt + 1) % hero.size(), 1);
        return true;
    }

    /** Whether the carousel is what the page shows (the remote on it, or on the tab bar over it): not risen to the rows. */
    boolean heroInSight() {
        return !hero.isEmpty() && area == HERO && Math.abs(y.value()) < 0.5f;
    }

    /** Tests: how many of the carousel's cards the last frame drew (one at rest, two while one slides in). */
    int previewHeroDrawn() {
        return heroDrawn;
    }

    /** Tests: how many times a wide card's backdrop was asked for and not there yet (read). */
    int widesAsked;

    /** Tests: the page's picture (Ground), where the carousel's slide is (0 to 100), the remote's row's glide. */
    String previewGround() {
        return ground.url();
    }

    float previewHeroSlide() {
        return heroSlide.value();
    }

    Glide previewRowGlide() {
        Row rw = current();
        return rw == null ? null : rw.x;
    }

    Glide previewPageGlide() {
        return y;
    }

    /** Tests: the carousel's title art (or its name), as last drawn. */
    Hero07.Mark previewHeroMark() {
        return heroMark;
    }

    /** Tests: the carousel's title in front (its place), and how many it has. */
    int heroAt() {
        return heroAt;
    }

    int heroCount() {
        return hero.size();
    }

    /** Up to the carousel, the page back down to its top. */
    private void toTop() {
        area = HERO;
        y.to(0f);
        told(true);
    }

    private void move(Row rw, int to) {
        Card from = rw.focus < rw.cards.size() ? rw.cards.get(rw.focus) : null;
        rw.focus = to;
        rw.x.to(target(rw));
        // The card left shrinks back to a poster as the next one grows (from wherever each was).
        Card next = rw.cards.get(to);
        float fromNow = from == growing ? grow.value() : from == shrinking ? shrink.value() : 100f;
        float nextNow = next == shrinking ? shrink.value() : next == growing ? grow.value() : 0f;
        shrinking = from;
        growing = next;
        shrink.jump(fromNow);
        shrink.to(0f);
        grow.jump(nextNow);
        grow.to(100f);
        told(true);
    }

    private void toRow(int i) {
        row = i;
        y.to(rise(row));
        growing = focusCard();
        shrinking = null;
        grow.jump(100f);
        shrink.jump(0f);
        told(true);
    }

    /** The remote down from the tab bar: on the carousel (or the row it was on). */
    void fromAbove() {
        if (!hero.isEmpty() && (area == HERO || row == 0)) toTop();
        else if (!rows.isEmpty()) {
            area = ROWS;
            toRow(Math.min(row, rows.size() - 1));
        }
    }

    /** Previews and tests: the remote on the carousel's card i (row -1), or on row's card i, at once. */
    void focus(int rowIndex, int i) {
        if (rowIndex < 0) {
            if (hero.isEmpty()) return;
            area = HERO;
            heroAt = Math.max(0, Math.min(i, hero.size() - 1));
            heroWas = -1;
            heroSlide.jump(100f);
            y.jump(0f);
        } else {
            if (rowIndex >= rows.size()) return;
            area = ROWS;
            row = rowIndex;
            Row rw = rows.get(row);
            rw.focus = Math.max(0, Math.min(i, rw.cards.size() - 1));
            rw.x.jump(target(rw));
            y.jump(rise(row));
            growing = focusCard();
            shrinking = null;
            grow.jump(100f);
            shrink.jump(0f);
        }
        told(true);
    }

    private void told(boolean moved) {
        if (host == null) return;
        if (area == HERO) {
            if (heroAt < hero.size()) host.focused(null, hero.get(heroAt));
            if (moved) host.heroOn();
        } else {
            Row rw = current();
            if (rw != null && rw.focus < rw.cards.size()) {
                host.focused(rw, rw.cards.get(rw.focus));
                if (moved && rw.more && rw.focus >= rw.cards.size() - 6) host.more(rw);
            }
        }
        invalidate();
    }

    void ok() {
        if (host == null) return;
        if (area == HERO) {
            if (heroAt < hero.size()) host.chosen(null, hero.get(heroAt));
            return;
        }
        Row rw = current();
        if (rw != null && rw.focus < rw.cards.size()) host.chosen(rw, rw.cards.get(rw.focus));
    }

    /**
     * T3: where the remote's card is on the screen now (screen px), with its own picture, for the poster's flight into
     * its cover; null when the remote is on none.
     */
    CoverFlight flight() {
        float lift = Ui.f(y.value());
        if (area == HERO) {
            if (heroAt >= hero.size()) return null;
            Card cd = hero.get(heroAt);
            float x = Ui.f(LEFT), top = Ui.f(HERO_T) - lift, w = Ui.f(HERO_W), h = Ui.f(HERO_H);
            return new CoverFlight(x, top, x + w, top + h, Ui.f(HERO_R), cd.wide, Math.round(w), Math.round(h), Pics.FACE, 1f);
        }
        Row rw = current();
        if (rw == null || rw.focus >= rw.cards.size()) return null;
        float x = Ui.f(LEFT) + Ui.f(rw.x.value());
        for (int k = 0; k < rw.focus; k++) x += Ui.f(widthOf(rw, rw.cards.get(k), k, true)) + Ui.f(GAP);
        Card cd = rw.cards.get(rw.focus);
        float w = Ui.f(widthOf(rw, cd, rw.focus, true)), top = Ui.f(top(row) + HEAD) - lift, h = Ui.f(CARD_H);
        float g = Math.max(0f, Math.min(1f, (w - Ui.f(POSTER_W)) / Ui.f(WIDE_W - POSTER_W)));
        return new CoverFlight(x, top, x + w, top + h, Ui.f(CARD_R), cd.wide, Math.round(Ui.f(WIDE_W)), Math.round(h), Pics.CROP, g);
    }

    void okLong() {
        Card c = card();
        if (host != null && c != null) host.held(current(), c);
    }

    // ---- drawing ----------------------------------------------------------------------------------------------------

    @Override protected void onDraw(Canvas c) {
        draws++;
        missing = 0;
        cardsDrawn = 0;
        int w = getWidth(), h = getHeight();
        boolean moving = ground.draw(c, w, h);
        moving |= y.step();
        moving |= heroSlide.step();
        moving |= grow.step();
        moving |= shrink.step();
        Card on = active && area == ROWS ? focusCard() : null;
        moving |= cardLift.step(on);
        moving |= heroLift.step(active && area == HERO && heroAt < hero.size() ? hero.get(heroAt) : null);
        float risen = Ui.f(y.value());
        long now = SystemClock.uptimeMillis();
        float k = Math.max(0f, Math.min(1f, (now - wordsAt - WORDS_DELAY) / (float) WORDS_MS));
        if (wordsAt > 0 && k < 1f) moving = true;
        int words = Math.round(255 * Fade.ease(wordsAt < 0 ? 1f : k));
        if (!hero.isEmpty()) {
            // The carousel rises away with the page.
            float away = Math.max(0f, Math.min(1f, y.value() / (FIRST_ROW - ROW_Y)));
            if (away < 0.999f) {
                c.save();
                c.translate(0, -risen);
                drawHero(c, w, Math.round(255 * (1f - away * away)), words);
                c.restore();
            }
        }
        float rowY = Ui.f(ROW_Y), faded = Ui.f(HEAD + CARD_H * 0.6f);
        for (int i = 0; i < rows.size(); i++) {
            float top = Ui.f(top(i)) - risen;
            if (top > h) break;
            if (top + Ui.f(BLOCK) < 0) continue;
            boolean here = area == ROWS && i == row;
            // The remote's row whole; the next dimmed; one going up fades as it passes under the tab bar.
            float fade = top >= rowY - 1f ? 1f : Math.max(0f, Math.min(1f, (top + faded - rowY) / faded));
            if (fade <= 0.01f) continue;
            if (Probe.off(Probe.ROWS)) continue;
            moving |= drawRow(c, rows.get(i), top, here, here ? 255 : DIM, Math.round(255 * fade));
            if (here && !Probe.off(Probe.WORDS)) drawInfo(c, top, Math.min(words, Math.round(255 * fade)));
        }
        if (hero.isEmpty() && rows.isEmpty()) drawNote(c);
        if (cardsDrawn > 0 && missing == 0 && allPictures != null) {
            // Every card in sight drawn with its picture (RowClock: how long the family waited for the page whole).
            Runnable r = allPictures;
            allPictures = null;
            r.run();
        }
        if (moving) postInvalidateOnAnimation();
    }

    /** Told once, the first frame every card in sight is drawn with its picture (RowClock). */
    Runnable allPictures;
    /** This frame: the cards drawn, and those drawn still waiting for their picture. */
    private int cardsDrawn, missing;

    // ---- the carousel -------------------------------------------------------------------------------------------------

    private void drawHero(Canvas c, int screenW, int alpha, int words) {
        float cw = Ui.f(HERO_W), ch = Ui.f(HERO_H), travel = Ui.f(HERO_TRAVEL), top = Ui.f(HERO_T), left = Ui.f(LEFT);
        heroDrawn = 0;
        if (heroAt < hero.size()) {
            // One card: the one in front; while it comes, the one it left going (no other card is ever drawn).
            boolean going = heroSliding() && heroWas < hero.size() && heroWas != heroAt;
            // (Below 0 at first when a held key's step went on from a card nearly in: the one going starts where it was.)
            float at = going ? Math.min(1f, heroSlide.value() / 100f) : 1f, k = Math.max(0f, at);
            if (Motion.light()) {
                // Light: the one in front at once, nothing sliding or fading.
                heroCard(c, hero.get(heroAt), left, top, cw, ch, true, alpha, words);
            } else if (Motion.lite()) {
                // Lite: one cross-fades into the other in place, nothing sliding.
                if (going) heroCard(c, hero.get(heroWas), left, top, cw, ch, false, Math.round(alpha * (1f - k)), words);
                heroCard(c, hero.get(heroAt), left, top, cw, ch, true, going ? Math.round(alpha * k) : alpha, words);
            } else {
                if (going) heroCard(c, hero.get(heroWas), left - heroDir * at * travel, top, cw, ch, false, alpha, words);
                heroCard(c, hero.get(heroAt), left + heroDir * (1f - at) * travel, top, cw, ch, true, alpha, words);
            }
        }
        // Its dots, on glass under it.
        int n = Math.min(hero.size(), 12);
        if (n > 1) {
            float d = Ui.f(10f), gap = Ui.f(12f), lit = Ui.f(26f), pad = Ui.f(16f);
            float wd = (n - 1) * (d + gap) + lit + pad * 2, cx = Ui.f(LEFT + HERO_W / 2f), cy = Ui.f(DOTS_Y), hh = Ui.f(13f);
            r.set(cx - wd / 2f, cy - hh, cx + wd / 2f, cy + hh);
            Frost.glass(c, r, hh, alpha / 255f);
            float x = r.left + pad;
            int at = Math.min(heroAt, n - 1);
            for (int i = 0; i < n; i++) {
                boolean here = i == at;
                int colour = here ? Look07.L1 : Look07.L3;
                fill.setColor(Palette.alpha(colour, (colour >>> 24) * alpha / 255));
                float dw = here ? lit : d;
                r.set(x, cy - d / 2f, x + dw, cy + d / 2f);
                c.drawRoundRect(r, d / 2f, d / 2f, fill);
                x += dw + gap;
            }
        }
    }

    /** One carousel card at (x, y); the remote's (here) with its words and View Details. */
    private void heroCard(Canvas c, Card card, float x, float y, float w, float h, boolean here, int alpha, int words) {
        heroDrawn++;
        if (Probe.off(Probe.HERO)) return;
        float rad = Ui.f(HERO_R);
        float up = here ? Math.max(0f, Math.min(1.1f, heroLift.of(card))) : 0f;
        c.save();
        if (up > 0.001f) c.scale(1f + 0.018f * up, 1f + 0.018f * up, x + w / 2f, y + h / 2f);
        r.set(x, y, x + w, y + h);
        Bitmap b = card.wide.isEmpty() ? null : Pics.get(card.wide, Math.round(w), Math.round(h), Pics.FACE, redraw);
        cardsDrawn++;
        if (b == null && !card.wide.isEmpty() && !Pics.failed(card.wide)) missing++;
        float k = (here ? 0.7f + 0.3f * Math.min(1f, up) : 0.5f) * alpha / 255f;
        // Under a card drawn whole and opaque, the shadow's middle it hides is left out (only its foot shows past it).
        if (alpha >= 255) Shadows.underSolid(c, r, rad, Look07.SH_HERO, k);
        else Shadows.under(c, r, rad, Look07.SH_HERO, k);
        c.translate(x, y);
        // The card in front, whole: its picture with its words' shade and its foot over it, in one draw.
        boolean shaded = here && b != null && alpha >= 255 && Composed.able() && !Probe.off(Probe.SHADE);
        if (b != null) {
            Paint p = shaders.paint(b, w, h, 0f);
            if (shaded) p = overHero.paint(b, p, heroShade(w, h));
            p.setAlpha(alpha);
            c.drawRoundRect(0, 0, w, h, rad, rad, p);
            p.setAlpha(255);
        } else {
            fill.setColor(Palette.alpha(PosterArt.blank(card.name), alpha));
            c.drawRoundRect(0, 0, w, h, rad, rad, fill);
        }
        if (!here) {
            // The card going out: its picture alone (its words went with it).
            c.restore();
            return;
        }
        heroOver(c, card, w, h, up, alpha, words, !shaded);
        c.restore();
    }

    /**
     * The carousel card's shade and foot as one shader in its own px (w x h): the words' side deep on the left, clear by
     * 64 % of its width, and its foot, as heroOver draws them (made when the size changes).
     */
    private Shader heroShade(float w, float h) {
        if (heroShadeFor != w * 10_000f + h) {
            heroShadeFor = w * 10_000f + h;
            Shader side = new LinearGradient(0, 0, w * 0.64f, 0, new int[]{0xF208080E, 0xD908080E, 0x6608080E, 0x0008080E},
                    new float[]{0f, 0.35f, 0.7f, 1f}, Shader.TileMode.CLAMP);
            Shader foot = new LinearGradient(0, 0, 0, h, new int[]{0x00000000, 0x00000000, 0xA6000000}, new float[]{0f, 0.45f, 1f},
                    Shader.TileMode.CLAMP);
            // The foot over the side's shade, as heroOver draws them.
            heroShadePx = new ComposeShader(side, foot, PorterDuff.Mode.SRC_OVER);
        }
        return heroShadePx;
    }

    /**
     * The carousel card's words over its picture (card px, at its top left): its words' shade and its foot (unless they
     * were drawn with its picture), what it is, its mark, facts and story and View Details, and its edge as it lifts.
     * Drawn again over its trailer (Over).
     */
    private void heroOver(Canvas c, Card card, float w, float h, float up, int alpha, int words, boolean shadeToo) {
        float rad = Ui.f(HERO_R);
        float fadeEnd = w * 0.64f;
        if (shadeToo && !Probe.off(Probe.SHADE)) {
            shade.setAlpha(alpha);
            foot.setAlpha(alpha);
            c.save();
            c.scale(fadeEnd, 1f);
            c.drawRoundRect(0, 0, 1f, h, rad / fadeEnd, rad, shade);
            c.restore();
            c.save();
            c.scale(w, h);
            c.drawRoundRect(0, 0.45f, 1f, 1f, rad / w, rad / h, foot);
            c.restore();
        }
        heroWords(card);
        int a = Probe.off(Probe.WORDS) ? 0 : Math.min(alpha, words);
        if (a > 2) {
            float tx = Ui.f(64f), rise = Ui.f(14f) * (1f - a / 255f);
            // From the foot up: View Details, the story, the facts, the mark, what it is.
            float by = h - Ui.f(70f) + rise;
            String bt = card.button.isEmpty() ? "View Details" : card.button;
            int bi = card.button.isEmpty() ? -1 : card.buttonIcon;
            float bw = Hero07.buttonWidth(bt, "", bi);
            float g = 1f + 0.05f * Math.max(0f, Math.min(1.1f, up));
            c.save();
            c.scale(g, g, tx + bw / 2f, by);
            Hero07.button(c, tx, by, bt, "", bi, true, a);
            c.restore();
            float lh = Ui.f(24f * 1.42f), ty = by - Ui.f(35f) - Ui.f(30f);
            if (heroStory != null) {
                ty -= heroStory.getLineCount() * lh;
                heroStoryP.setAlpha((Look07.L2 >>> 24) * a / 255);
                Ui.draw(c, heroStory, tx, ty + (lh - (heroStoryP.descent() - heroStoryP.ascent())) / 2f);
                ty -= Ui.f(22f);
            }
            float fh = Ui.f(30f);
            facts(c, tx, ty - fh / 2f, card, a, true);
            ty -= fh + Ui.f(20f);
            float mh = heroMark.height(redraw);
            ty -= mh;
            heroMark.draw(c, tx, ty, a, redraw);
            if (!card.kicker.isEmpty()) {
                kickP.setAlpha((Look07.L2 >>> 24) * a / 255);
                OkKey.text(c, card.kicker, tx, ty - Ui.f(14f), kickP);
            }
        }
        if (up > 0.01f) {
            edge.setStrokeWidth(Math.max(1f, Ui.f(2f)));
            edge.setColor(Palette.alpha(0x59FFFFFF, Math.round(0x59 * Math.min(1f, up) * alpha / 255f)));
            r.set(0, 0, w, h);
            c.drawRoundRect(r, rad, rad, edge);
        }
    }

    // ---- the carousel's trailer: its words over it ----------------------------------------------------------------

    private boolean heroTrailer, rowTrailer;
    private Over over;

    /** Whether a trailer plays in the carousel's card now (its words are then drawn again over it). */
    void heroTrailer(boolean on) {
        heroTrailer = on;
        if (over != null) over.invalidate();
    }

    /** Whether a trailer plays in the remote's card in its row now (its logo, episode and progress drawn over it). */
    void rowTrailer(boolean on) {
        rowTrailer = on;
        if (over != null) over.invalidate();
    }

    /**
     * A trailer's window is up over the remote's card (hidden while it starts, then shown), or gone. Meanwhile nothing on
     * the page moves, so it is kept as one picture of itself (a hardware layer): each of the video's frames then costs the
     * TV one picture of the page, not the page drawn again (its ground, shadows, cards and words). Let go the moment the
     * remote moves (the trailer goes first), so nothing moving is ever drawn into a layer.
     */
    void still(boolean on) {
        int want = on ? LAYER_TYPE_HARDWARE : LAYER_TYPE_NONE;
        if (getLayerType() != want) setLayerType(want, null);
    }

    /** Tests: how many times the page has been drawn. */
    int draws;

    /**
     * A view over the trailer's window for the carousel's words and a row card's logo, episode and progress: the trailer
     * plays behind them, as the picture did. It draws only while one plays there (nothing else, nothing made while
     * drawing).
     */
    View over(Context c) {
        if (over == null) over = new Over(c);
        return over;
    }

    private final class Over extends View {
        Over(Context c) {
            super(c);
            setWillNotDraw(false);
        }

        @Override protected void onDraw(Canvas c) {
            if (rowTrailer && area == ROWS && active) {
                Card card = focusCard();
                if (card == null || card != growing) return;
                float w = Ui.f(WIDE_W), h = Ui.f(CARD_H), x = Ui.f(LEFT), y = Ui.f(top(row) + HEAD) - Ui.f(Editorial.this.y.value());
                float up = Math.max(0f, Math.min(1.1f, cardLift.of(card)));
                c.save();
                if (up > 0.001f) c.scale(1f + 0.02f * up, 1f + 0.02f * up, x, y + h / 2f);
                c.translate(x, y);
                cardWords(c, card, w, h, 255, 255, true, up);
                c.restore();
                return;
            }
            if (!heroTrailer || area != HERO || heroAt >= hero.size()) return;
            Card card = hero.get(heroAt);
            float w = Ui.f(HERO_W), h = Ui.f(HERO_H), x = Ui.f(LEFT), y = Ui.f(HERO_T) - Ui.f(Editorial.this.y.value());
            float up = Math.max(0f, Math.min(1.1f, heroLift.of(card)));
            c.save();
            if (up > 0.001f) c.scale(1f + 0.018f * up, 1f + 0.018f * up, x + w / 2f, y + h / 2f);
            c.translate(x, y);
            heroOver(c, card, w, h, up, 255, 255, true);
            c.restore();
        }
    }

    /** The carousel card's words laid out once each time it changes (or its details or logo arrive). */
    private void heroWords(Card card) {
        if (card == heroFor) return;
        heroFor = card;
        heroMark.set(card.name, card.logo, Ui.f(HERO_LOGO_W), Ui.f(HERO_LOGO_H), Ui.f(820f), card.logoPending, card.logoFade, Pics.MARK);
        heroStory = card.story.isEmpty() ? null : Hero07.lines(card.story, heroStoryP, Ui.px(780f), 2, Ui.f(24f * 1.42f));
    }

    /**
     * A card's facts on one line from x, its middle on cy: its score in green (with the thumb under a row), then its year,
     * genre, age and length; dots: " · " between them, as the carousel has them, else spaced, as under a row.
     */
    private void facts(Canvas c, float x, float cy, Card card, int a, boolean dots) {
        float gap = Ui.f(dots ? 14f : 26f);
        boolean first = true;
        if (!card.score.isEmpty()) {
            if (!dots) {
                thumbP.setAlpha(a);
                c.save();
                c.translate(x, cy - Ui.f(14f));
                c.drawPath(thumb, thumbP);
                c.restore();
                x += Ui.f(26f) + Ui.f(10f);
            }
            scoreP.setAlpha(a);
            OkKey.text(c, card.score, x, Type.centred(scoreP, cy), scoreP);
            x += scoreP.measureText(card.score) + gap;
            first = false;
        }
        lineP.setColor(Look07.L1);
        lineP.setAlpha(a);
        x = word(c, card.year, x, cy, gap, dots && !first);
        first &= card.year.isEmpty();
        x = word(c, card.genre, x, cy, gap, dots && !first);
        first &= card.genre.isEmpty();
        if (!card.age.isEmpty()) {
            if (dots && !first) x = dot(c, x, cy);
            x += Hero07.certificate(c, x, cy, card.age, a) + gap;
            first = false;
        }
        word(c, card.length, x, cy, gap, dots && !first);
    }

    /** A word of the facts at x (a dot before it), and where the next one goes. */
    private float word(Canvas c, String w, float x, float cy, float gap, boolean dot) {
        if (w.isEmpty()) return x;
        if (dot) x = dot(c, x, cy);
        OkKey.text(c, w, x, Type.centred(lineP, cy), lineP);
        return x + lineP.measureText(w) + gap;
    }

    private float dot(Canvas c, float x, float cy) {
        OkKey.text(c, "·", x - Ui.f(8f), Type.centred(lineP, cy), lineP);
        return x + Ui.f(12f);
    }

    // ---- the rows ---------------------------------------------------------------------------------------------------

    /** How wide a card is now: the row's card in focus wide, the rest posters; in the remote's row, growing and shrinking. */
    private float widthOf(Row rw, Card card, int k, boolean here) {
        if (!here) return k == rw.focus ? WIDE_W : POSTER_W;
        if (card == growing) return POSTER_W + (WIDE_W - POSTER_W) * grow.value() / 100f;
        if (card == shrinking) return POSTER_W + (WIDE_W - POSTER_W) * shrink.value() / 100f;
        return k == rw.focus ? WIDE_W : POSTER_W;
    }

    /** One row at top (screen px): its title, its cards (pictures at alpha pics), the whole faded by fade. */
    private boolean drawRow(Canvas c, Row rw, float top, boolean here, int pics, int fade) {
        boolean moving = rw.x.step();
        float left = Ui.f(LEFT);
        TextPaint tp = here ? headP : quietHead;
        tp.setAlpha(((here ? Look07.L1 : Look07.L3) >>> 24) * fade / 255);
        float base = Hero07.baseline(top, Hero07.normal(Ui.f(30f)), Ui.f(30f));
        OkKey.text(c, rw.title, left, base, tp);
        if (!rw.note.isEmpty()) {
            noteRowP.setAlpha((Look07.L3 >>> 24) * fade / 255);
            OkKey.text(c, rw.note, left + tp.measureText(rw.title) + Ui.f(18f), base, noteRowP);
        }
        int a = pics * fade / 255;
        float yy = top + Ui.f(HEAD), hh = Ui.f(CARD_H), screenW = getWidth(), gap = Ui.f(GAP), stepP = Ui.f(POSTER_W + GAP);
        // From the row's slide, each card's place: the cards before the one in focus are posters (but one shrinking).
        float x = left + Ui.f(rw.x.value());
        int k = 0;
        int busy = here ? Math.min(rw.cards.indexOf(shrinking) < 0 ? Integer.MAX_VALUE : rw.cards.indexOf(shrinking),
                rw.cards.indexOf(growing) < 0 ? Integer.MAX_VALUE : rw.cards.indexOf(growing)) : Integer.MAX_VALUE;
        // Whole posters off the left skipped at once.
        int skip = Math.max(0, Math.min(Math.min(rw.focus, busy) - 1, (int) Math.floor(-x / stepP) - 1));
        if (skip > 0) {
            k = skip;
            x += skip * stepP;
        }
        Card lifted = null;
        float liftedX = 0f, liftedW = 0f;
        for (; k < rw.cards.size(); k++) {
            if (x > screenW) break;
            Card card = rw.cards.get(k);
            float w = Ui.f(widthOf(rw, card, k, here));
            if (x + w > -Ui.f(40f)) {
                if (here && card == growing && active && area == ROWS) {
                    lifted = card;
                    liftedX = x;
                    liftedW = w;
                } else {
                    card(c, card, x, yy, w, hh, a, 0f);
                }
            }
            x += w + gap;
        }
        if (lifted != null) card(c, lifted, liftedX, yy, liftedW, hh, a, Math.max(0f, Math.min(1.1f, cardLift.of(lifted))));
        return moving;
    }

    /**
     * One card: as wide as w (a poster at POSTER_W, the wide card at WIDE_W, between them while it grows), its poster and
     * its backdrop cross-fading by how wide it is (Lite: one or the other, no cross-fade), lifted by up.
     */
    private void card(Canvas c, Card card, float x, float y, float w, float h, int a, float up) {
        float pw = Ui.f(POSTER_W), ww = Ui.f(WIDE_W), rad = Ui.f(CARD_R);
        float g = Math.max(0f, Math.min(1f, (w - pw) / (ww - pw)));
        c.save();
        if (up > 0.001f) c.scale(1f + 0.02f * up, 1f + 0.02f * up, x, y + h / 2f);
        r.set(x, y, x + w, y + h);
        if (a > 200) {
            float[] spec = up > 0.001f ? Look07.SH_CARD_UP : Look07.SH_CARD;
            float k = up > 0.001f ? Math.min(1f, up) : 1f;
            // Whole and opaque: the shadow's middle under it left out (but for the foot of a lifted card's, showing past it).
            if (a >= 255) Shadows.underSolid(c, r, rad, spec, k);
            else Shadows.under(c, r, rad, spec, k);
        }
        c.translate(x, y);
        if (Probe.off(Probe.CARDS)) {
            fill.setColor(Palette.alpha(PosterArt.blank(card.name), a));
            c.drawRoundRect(0, 0, w, h, rad, rad, fill);
            cardsDrawn++;
            c.restore();
            return;
        }
        // A key held: the backdrops of the cards the remote passes are not read (only those read already are drawn);
        // the one it lands on is, once it is let go.
        Bitmap wide = null;
        if (g > 0.001f && !card.wide.isEmpty()) {
            if (holding) {
                wide = Pics.cached(card.wide, Math.round(ww), Math.round(h), Pics.CROP);
            } else {
                wide = Pics.get(card.wide, Math.round(ww), Math.round(h), Pics.CROP, redraw);
                if (wide == null) widesAsked++;
            }
        }
        Bitmap poster = (g < 0.999f || wide == null) && !card.poster.isEmpty()
                ? Pics.get(card.poster, Math.round(pw), Math.round(h), Pics.CROP, redraw) : null;
        cardsDrawn++;
        if (poster == null && wide == null && (!card.poster.isEmpty() && !Pics.failed(card.poster)
                || !card.wide.isEmpty() && !Pics.failed(card.wide))) {
            missing++;
        }
        if ((poster != null || wide != null) && firstPicture != null) {
            // The page's first picture drawn (RowClock: how long the family waited for one).
            Runnable r = firstPicture;
            firstPicture = null;
            r.run();
        }
        float posterA, wideA;
        if (Motion.lite()) {
            // Lite: no cross-fade, one picture: the backdrop once it is growing (and read), else the poster.
            boolean showWide = wide != null && (card == growing || g >= 0.999f);
            wideA = showWide ? 1f : 0f;
            posterA = showWide ? 0f : 1f;
        } else {
            wideA = wide == null ? 0f : g;
            posterA = poster == null ? 0f : wide == null ? 1f : 1f - g;
        }
        frame.setAlpha(a);
        // The frame shows only where the pictures over it let it: not under an opaque poster drawn whole at its own width.
        boolean posterWhole = poster != null && !poster.hasAlpha() && a >= 255 && posterA >= 0.999f && wideA <= 0.001f
                && Math.abs(w - pw) < 0.5f;
        if (wideA < 0.999f && !posterWhole) c.drawRoundRect(0, 0, w, h, rad, rad, frame);
        if (posterA > 0.001f && poster != null) {
            // The poster at its own width, in the middle of the card as it grows.
            Paint p = shaders.paint(poster, pw, h, 0f);
            p.setAlpha(Math.round(a * posterA));
            float dx = (w - pw) / 2f;
            c.save();
            c.translate(dx, 0);
            c.drawRoundRect(Math.max(0f, -dx), 0, Math.min(pw, w - dx), h, rad, rad, p);
            c.restore();
            p.setAlpha(255);
        } else if (poster == null && wide == null) {
            fill.setColor(Palette.alpha(PosterArt.blank(card.name), a));
            c.drawRoundRect(0, 0, w, h, rad, rad, fill);
            // A poster's own name, only while the card is a poster: it fades out as the card grows (by half-way it has
            // gone) and the wide card's mark (its logo, or its name in lettering) fades in after it, so the name is drawn
            // once, never twice over each other.
            int na = Math.round(a * Math.max(0f, 1f - 2f * g));
            if (na > 0) {
                nameP.setAlpha(na);
                OkKey.text(c, card.shortName, Ui.f(16f), h - Ui.f(24f), nameP);
            }
        }
        // Grown and whole: its backdrop with its foot darkened over it, in one draw.
        boolean footed = wide != null && wideA >= 0.999f && a >= 255 && g >= 0.999f && Math.abs(w - ww) < 0.5f && Composed.able();
        if (wideA > 0.001f && wide != null) {
            // The backdrop at the wide card's width, its middle shown while it is narrower.
            Paint p = shaders.paint(wide, ww, h, 0f);
            if (footed) p = overWide.paint(wide, p, wideFoot(h));
            p.setAlpha(Math.round(a * wideA));
            float dx = (w - ww) / 2f;
            c.save();
            c.translate(dx, 0);
            c.drawRoundRect(-dx, 0, w - dx, h, rad, rad, p);
            c.restore();
            p.setAlpha(255);
        }
        if (!Probe.off(Probe.WORDS)) {
            cardWords(c, card, w, h, g > 0.5f ? Math.round(a * Math.min(1f, (g - 0.5f) * 2f)) : 0, a, !footed, up);
            marks(c, card, w, h, a);
        }
        c.restore();
    }

    /**
     * Home's own rows' marks over a card (card px, at its top left), on the poster and the wide card alike: its badge or
     * its channel's logo at the top left, its corner chip at the top right, its length at the foot right.
     */
    private void marks(Canvas c, Card card, float w, float h, int a) {
        if (a <= 2) return;
        float in = Ui.f(14f), ch = Ui.f(34f);
        if (!card.cornerLogo.isEmpty()) {
            // The channel's logo on a dark tile, whole (Pics.FIT), at the size it is drawn.
            float tw = Ui.f(104f), th = Ui.f(58f);
            r.set(in, in, in + tw, in + th);
            chipFill.setAlpha(0xCC * a / 255);
            c.drawRoundRect(r, Ui.f(12f), Ui.f(12f), chipFill);
            Bitmap logo = Pics.get(card.cornerLogo, Math.round(tw - Ui.f(20f)), Math.round(th - Ui.f(14f)), Pics.FIT, redraw);
            if (logo != null) {
                float s = Math.min((tw - Ui.f(20f)) / logo.getWidth(), (th - Ui.f(14f)) / logo.getHeight());
                float lw = logo.getWidth() * s, lh = logo.getHeight() * s;
                r.set(in + (tw - lw) / 2f, in + (th - lh) / 2f, in + (tw + lw) / 2f, in + (th + lh) / 2f);
                markP.setAlpha(a);
                c.drawBitmap(logo, null, r, markP);
            }
        } else if (!card.badge.isEmpty()) {
            tag(c, in, in, ch, card.badge, card.badgePlay, false, false, a);
        }
        if (!card.corner.isEmpty()) tag(c, w - in, in, ch, card.corner, false, card.cornerLive, true, a);
        if (!card.time.isEmpty()) {
            float bottom = h - Ui.f(card.progress >= 0f ? 30f : 16f);
            tag(c, w - in, bottom - ch, ch, card.time, false, false, true, a);
        }
    }

    /** A chip from x (its right edge when right) at top, ch tall: dark (or LIVE's red with its dot), a play sign first. */
    private void tag(Canvas c, float x, float top, float ch, String words, boolean play, boolean live, boolean right, int a) {
        float pad = Ui.f(12f), sign = play || live ? Ui.f(18f) : 0f;
        float cw = pad * 2 + sign + chipP.measureText(words);
        float left = right ? x - cw : x;
        r.set(left, top, left + cw, top + ch);
        int fillColour = live ? Look07.RED : 0xB3000000;
        chipFill.setColor(fillColour);
        chipFill.setAlpha((fillColour >>> 24) * a / 255);
        c.drawRoundRect(r, Ui.f(8f), Ui.f(8f), chipFill);
        chipFill.setColor(0xB3000000);
        float cy = r.centerY(), tx = left + pad;
        if (live) {
            markP.setColor(Look07.L1);
            markP.setAlpha(a);
            c.drawCircle(tx + Ui.f(5f), cy, Ui.f(5f), markP);
        } else if (play) {
            Icons07.draw(c, Icons07.PLAY, tx + Ui.f(6f), cy, Ui.f(14f), Palette.alpha(Look07.L1, a));
        }
        chipP.setAlpha(a);
        OkKey.text(c, words, tx + sign, Type.centred(chipP, cy), chipP);
    }

    /** A game's crests either side of its score at the wide card's foot left (in place of its mark). */
    private void crests(Canvas c, Card card, float h, int a) {
        float d = Ui.f(64f), x = Ui.f(26f), cy = h - Ui.f(card.progress >= 0f ? 40f : 28f) - d / 2f;
        x = crest(c, card.homeCrest, x, cy, d, a);
        scoreBigP.setAlpha(a);
        OkKey.text(c, card.scoreLine, x, Type.centred(scoreBigP, cy), scoreBigP);
        x += scoreBigP.measureText(card.scoreLine) + Ui.f(14f);
        crest(c, card.awayCrest, x, cy, d, a);
    }

    private float crest(Canvas c, String url, float x, float cy, float d, int a) {
        Bitmap b = url.isEmpty() ? null : Pics.get(url, Math.round(d), Math.round(d), Pics.FIT, redraw);
        if (b == null) return x + (url.isEmpty() ? 0f : d + Ui.f(14f));
        float s = Math.min(d / b.getWidth(), d / b.getHeight()), bw = b.getWidth() * s, bh = b.getHeight() * s;
        r.set(x + (d - bw) / 2f, cy - bh / 2f, x + (d + bw) / 2f, cy + bh / 2f);
        markP.setAlpha(a);
        c.drawBitmap(b, null, r, markP);
        return x + d + Ui.f(14f);
    }

    /**
     * What a card has over its picture (card px, at its top left): the wide card's foot darkened (unless drawn with its
     * picture), its logo (or name) and its episode at ga; its progress at a; its edge as it lifts. Drawn again over its
     * trailer (Over), so the trailer plays behind them.
     */
    private void cardWords(Canvas c, Card card, float w, float h, int ga, int a, boolean foot, float up) {
        float rad = Ui.f(CARD_R);
        if (ga > 0) {
            // The wide card: its foot darkened, its logo (or name), its episode.
            if (foot) {
                cardFoot.setAlpha(ga);
                c.save();
                c.scale(w, h);
                c.drawRoundRect(0, 0, 1f, 1f, rad / w, rad / h, cardFoot);
                c.restore();
            }
            if (!card.scoreLine.isEmpty()) {
                crests(c, card, h, ga);
            } else {
                Hero07.Mark m = markOf(card);
                float mh = m.height(redraw);
                m.draw(c, Ui.f(26f), h - Ui.f(card.progress >= 0f ? 40f : 28f) - mh, ga, redraw);
            }
            if (!card.episode.isEmpty()) chip(c, w, h, card.episode, ga);
        }
        if (card.progress >= 0f && a > 0) {
            Pills.progressOn(c, Ui.f(16f), h - Ui.f(9f) - Ui.f(5f), w - Ui.f(32f), card.progress);
            progressDrawn++;
        }
        if (up > 0.01f) {
            edge.setStrokeWidth(Math.max(1.5f, Ui.f(3f)));
            edge.setColor(Palette.alpha(Look07.L1, Math.round(0xE6 * Math.min(1f, up))));
            r.set(0, 0, w, h);
            c.drawRoundRect(r, rad, rad, edge);
        }
    }

    /** Told once, as the first poster or backdrop of a card is drawn (RowClock). */
    Runnable firstPicture;

    /** Tests: how many times a card's progress has been drawn (on the page, or over its trailer). */
    int progressDrawn;

    /** A wide card's foot as cardFoot draws it, in the card's own px (h tall): made when the size changes. */
    private Shader wideFoot(float h) {
        if (wideFootFor != h) {
            wideFootFor = h;
            wideFootPx = new LinearGradient(0, 0, 0, h, new int[]{0x00000000, 0x00000000, 0xB3000000}, new float[]{0f, 0.5f, 1f},
                    Shader.TileMode.CLAMP);
        }
        return wideFootPx;
    }

    /** "S2:E4" on a dark chip at the wide card's foot right. */
    private void chip(Canvas c, float w, float h, String words, int a) {
        float tw = chipP.measureText(words), ch = Ui.f(30f), cw = tw + Ui.f(20f);
        r.set(w - Ui.f(18f) - cw, h - Ui.f(26f) - ch, w - Ui.f(18f), h - Ui.f(26f));
        chipFill.setAlpha(0xB3 * a / 255);
        c.drawRoundRect(r, Ui.f(8f), Ui.f(8f), chipFill);
        chipP.setAlpha(a);
        OkKey.text(c, words, r.left + Ui.f(10f), Type.centred(chipP, r.centerY()), chipP);
    }

    /** Tests: a wide card's mark as it is drawn. */
    Hero07.Mark previewMark(Card card) {
        return markOf(card);
    }

    /** The mark (logo or lettering) for a wide card: one of three kept, set for a card when it first needs one. */
    private Hero07.Mark markOf(Card card) {
        for (int i = 0; i < marked.length; i++) if (marked[i] == card) return marks[i];
        int i = markNext;
        for (int k = 0; k < marked.length; k++) {
            // Never the one growing, nor the one shrinking.
            if (marked[i] != growing && marked[i] != shrinking) break;
            i = (i + 1) % marks.length;
        }
        markNext = (i + 1) % marks.length;
        marked[i] = card;
        marks[i].set(card.name, card.logo, Ui.f(CARD_LOGO_W), Ui.f(CARD_LOGO_H), Ui.f(WIDE_W - 60f), card.logoPending, card.logoFade,
                Pics.MARK);
        return marks[i];
    }

    /** Under the remote's row: the score, year, genre and length (or episode), then its story's three lines. */
    private void drawInfo(Canvas c, float top, int a) {
        Card card = focusCard();
        if (card == null) return;
        if (card != storyFor) {
            storyFor = card;
            Object k = key(card);
            if (!k.equals(wordsKey)) {
                // Another title: its words fade and rise in (its details or logo arriving later don't).
                wordsKey = k;
                wordsAt = Exec.inline ? -100_000L : SystemClock.uptimeMillis();
                a = Exec.inline ? a : 0;
                invalidate();
            }
            // Laid out as they are first drawn (a held key passing titles lays out none of them).
            story = null;
            storyDue = true;
        }
        if (a <= 2) return;
        if (storyDue) {
            storyDue = false;
            story = card.story.isEmpty() ? null : Hero07.lines(card.story, storyP, Ui.px(STORY_W), 3, Ui.f(24f * 1.4f));
        }
        float x = Ui.f(LEFT), cy = top + Ui.f(HEAD + CARD_H + INFO);
        facts(c, x, cy, card, a, false);
        if (story != null) {
            storyP.setAlpha((Look07.L2 >>> 24) * a / 255);
            Ui.draw(c, story, x, top + Ui.f(HEAD + CARD_H + STORY));
        }
    }

    private void drawNote(Canvas c) {
        if (note.isEmpty() && noteWhy.isEmpty()) return;
        float x = Ui.f(LEFT + 40f), yy = Ui.f(470f);
        if (!note.isEmpty()) OkKey.text(c, note, x, yy, noteP);
        if (!noteWhy.isEmpty()) OkKey.text(c, noteWhy, x, yy + Ui.f(56f), whyP);
    }

    /** Previews and tests: a card's line under its row as it reads (its score, year, genre, age and length). */
    static String line(Card c) {
        StringBuilder b = new StringBuilder();
        for (String w : new String[]{c.score, c.year, c.genre, c.age, c.length}) {
            if (w.isEmpty()) continue;
            if (b.length() > 0) b.append(' ');
            b.append(w);
        }
        return b.toString();
    }

    /** Previews: the remote's row caught k of the way (0 to 1) through its last move along it, a card growing, one shrinking. */
    void previewBetween(float k) {
        Row rw = current();
        if (rw == null || shrinking == null) return;
        int from = rw.cards.indexOf(shrinking);
        grow.jump(100f * k);
        shrink.jump(100f * (1f - k));
        rw.x.jump(target(rw) + (1f - k) * (POSTER_W + GAP) * (from < rw.focus ? 1f : -1f));
        invalidate();
    }

    /**
     * A picture's paint with a shade composed over it (Shaders' paint, then the shade over it, as one shader: one draw
     * fills the card once where two or three did), for a card drawn whole and opaque: made when its picture changes,
     * the last few kept, so a frame makes nothing. The picture in it is smoothed as its own paint smooths it (Android 13
     * on: its shader set to; Android 12 leaves a composed picture unsmoothed whatever the paint says, so there it is
     * not composed: able()).
     */
    static final class Composed {
        private static final int COUNT = 3;
        private final Bitmap[] bitmaps = new Bitmap[COUNT];
        private final Shader[] overs = new Shader[COUNT];
        private final Paint[] paints = new Paint[COUNT];
        private final android.graphics.Matrix m = new android.graphics.Matrix();
        private int next;

        /** Whether a picture composed with a shade is drawn smoothed here (not on Android 12, 12L). */
        static boolean able() {
            return android.os.Build.VERSION.SDK_INT >= 33 || android.os.Build.VERSION.SDK_INT <= 30;
        }

        /** The picture b as its paint draws it (Shaders: placed by its shader), with over composed over it (card px). */
        Paint paint(Bitmap b, Paint picture, Shader over) {
            for (int i = 0; i < COUNT; i++) if (bitmaps[i] == b && overs[i] == over && paints[i] != null) return paints[i];
            int i = next;
            next = (next + 1) % COUNT;
            Paint p = paints[i] != null ? paints[i] : new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
            android.graphics.BitmapShader s = new android.graphics.BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            m.reset();
            picture.getShader().getLocalMatrix(m);
            s.setLocalMatrix(m);
            // A composed picture takes no smoothing from the paint: its own (as the paint's: bilinear).
            if (android.os.Build.VERSION.SDK_INT >= 33) s.setFilterMode(android.graphics.BitmapShader.FILTER_MODE_LINEAR);
            p.setShader(new ComposeShader(s, over, PorterDuff.Mode.SRC_OVER));
            p.setAlpha(255);
            paints[i] = p;
            bitmaps[i] = b;
            overs[i] = over;
            return p;
        }
    }

    /** Tests: how wide the remote's card is now, and the card before it (design px). */
    float[] previewWidths() {
        Row rw = row < rows.size() ? rows.get(row) : null;
        if (rw == null || rw.cards.isEmpty()) return new float[]{0f, 0f};
        Card on = rw.cards.get(rw.focus), before = rw.focus > 0 ? rw.cards.get(rw.focus - 1) : null;
        return new float[]{widthOf(rw, on, rw.focus, true), before == null ? 0f : widthOf(rw, before, rw.focus - 1, true)};
    }
}
