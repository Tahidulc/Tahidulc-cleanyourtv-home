package com.gathin.homefieldtv;

import com.gathin.broadcast.OkKey;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;

import com.gathin.broadcast.LowerThird;

/**
 * An alert sliding out sideways from the scoreboard over the channel (BoardLayer, as the launcher's BoardCover over TiviMate), in line with it and as high as it
 * (BoardSide), as broadcasters' captions come out of their score bug, in the board's own look (BoardBug's StripLook):
 * the kind's chip, the crests and the words, the colour of the club it is about at its far end (the scorers' alone for
 * a goal, the club's for a red card), and as the cards over the apps have it, the player's picture (head and
 * shoulders, standing on its foot and rising above its top where there is room) by the board for a goal, a red card or
 * a penalty. For the board's own game the
 * board beside it already shows the clubs and the score, so the alert says the rest (the scorer's crest, who and
 * when); another game's has both clubs and the score between their crests. The line-ups: each club's eleven in turn,
 * led by its crest and its name and shape in its colour. Words too long for their room run along to their end. Beside a
 * taller board (Stacked, Card) the words sit in two rows. Sized from the board's height, so it reads from the sofa at
 * any size the board is.
 */
final class BoardDrop extends BoardSide {
    /** One alert as it comes out: its chip, title, line (and the away side's eleven), and the game's clubs it is about. */
    static final class Drop {
        String chip = "", title = "", line = "", line2 = "";
        /** Pictures asked for and not yet come (the alert waits a little for them when it is due). */
        final java.util.concurrent.atomic.AtomicInteger facesLeft = new java.util.concurrent.atomic.AtomicInteger();
        /** The kind's colour (PLAIN: none of its own, the board's block). */
        int colour = PLAIN;
        /** The game's clubs' colours (0 when it is no game's), and the side it is about: 1 home, 2 away, 0 both or neither. */
        int homeColour, awayColour, side;
        /** Both starting elevens, the home side's in line and the away side's in line2, each led by its club and shape. */
        boolean lineups;
        /** A panel saying the quick line after a card or a substitution: a quick pop-up for its sound, not a detailed one. */
        boolean quick;
        /** The board's own game: the board beside it already shows the clubs and the score. */
        boolean own;
        /** Handed over by the TV launcher (BoardInbox): already through the family's Notifications switches there. */
        boolean checked;
        /** The game it is about (null: none), what Today's alerts and the log call it. */
        String gameId, what = "";
        /** A goal's "game|score": it is captioned once, from its card or from the scores (null: not a goal). */
        String key;
        /** The player's picture (a cut-out, head and shoulders), and both clubs' crests (for a dark ground); each may be null. */
        Bitmap photo, homeCrest, awayCrest;
        /**
         * Pages turned one after another ({bold words, line}), each with its own picture (photos, by page; null for
         * none): the ratings' three best, the weather, the predictions' table. Null for one page as before.
         */
        String[][] pages;
        Bitmap[] photos;
        /** A substitution (or several at once): its OFF page, then its ON page, each player with picture and name. */
        SubsPage.Subs subs;
        /**
         * A card's place among its side's cards of its colour, or a substitution's count of its side's changes, as the
         * summary had them up to it (the quick line after it, SideStats.afterCard and afterSubs); 0: not known.
         */
        int nth;
        /** The minutes added (an ADDED TIME alert): a big +N counting up to them as it comes out, MINUTES ADDED by it. */
        int addedMins;
        /**
         * A player's milestone after the line, as a small tag in its colour (Milestones): a goal's place in his season
         * (gold, with a star), a yellow card's ban near (with a little card); null for none.
         */
        String tag;
        int tagColour = BoardPrefs.GOLD;
        /** The tag's mark: STAR, CARD or none (0). */
        int tagMark;
        /** VAR explained: a check under way (its title, three dots beating beside it), out until its decision. */
        boolean varCheck;
        /** The penalty card: out until its kick is taken (Penalty), PENALTY_MAX_MS at most. */
        boolean penalty;
        /** VAR explained: the decision's WHY, folding down under it (null for any other alert). */
        VarExplained.Why why;
        /**
         * For the lower third on screen (LowerThird): the player's ESPN id, how a goal went (the scores' "pen", "og"), who
         * made it and his photo; each empty (null) where not known.
         */
        String playerId = "", mark = "", assist = "";
        Bitmap assistPhoto;
        /**
         * The board's own goal or full time standing on its own (a pop-up on screen, no board beside it to say the clubs
         * and the score): the score it says between both crests, as another game's does (null: as it is).
         */
        String alone;
        /**
         * A panel of its own in the broadcast look (BroadcastPop: the stats, the match card's stats after it), popping up
         * on screen whatever it says; null: an alert as above.
         */
        com.gathin.broadcast.BroadcastPop.Spec panel;
        /**
         * A card's or a substitution's quick facts ("3rd booking · 12 fouls", "2 of 5 subs used", SideStats.afterCard and
         * afterSubs), said in its own broadcast pop-up (null: none); and whether it popped up in the broadcast look, so no
         * quick line comes after it.
         */
        String quickNote;
        boolean broadcastShown;
    }

    /** A tag's marks: a star (a goal's milestone), a little yellow card (a ban near). */
    static final int STAR = 1, CARD = 2;

    /** Each step of the minutes added counting up (+1, +2 ... +N), after the first half of its slide out. */
    static final long COUNT_STEP_MS = 150L;

    /** Pure: the number the minutes added show, since ms after it began to come out: from 1 up to n, one a step. */
    static int countUp(int n, long since) {
        if (n <= 1) return Math.max(1, n);
        if (since < 0) return n;
        return (int) Math.min(n, 1 + Math.max(0L, since - SLIDE_MS / 2) / COUNT_STEP_MS);
    }

    /** Pure: how many pages an alert turns through (the line-ups' two, its own pages, else one). */
    static int pageCount(Drop d) {
        if (d == null) return 1;
        if (d.subs != null) return d.subs.pages();
        if (d.lineups) return 2;
        return d.pages != null && d.pages.length > 0 ? d.pages.length : 1;
    }

    /** The colour of the kinds with none of their own (half time, kick-off, the line-ups): the board's block instead. */
    static final int PLAIN = 0xFFDDE3FF;
    private static final long TURN_MS = 320L, RUN_WAIT_MS = 1400L, RUN_END_MS = 1800L, PAGE_MS = 6000L;
    /** Words too long for their room run along at this many board heights a second. */
    private static final float RUN_SPEED = 1.7f;

    /** One page's words: the bold ones (with a crest before them, and after them for another game's score), the line. */
    private static final class Part {
        Bitmap crestA, crestB;
        String head = "", line = "";
        int headColour, lineColour;
        boolean lineBold;
        /** The bold words this much bigger (the minutes added's +N). */
        float headScale = 1f;
        /** The milestone's tag after the line (null: none), its colour and mark. */
        String tag;
        int tagColour, tagMark;
        /** Three dots beating after the bold words (a VAR check under way). */
        boolean dots;
    }

    /** The alert out now and when it began to come out (the minutes added count up from then). */
    private Drop shownDrop;
    private long shownAt;

    private Drop drop;

    /**
     * A panel of its own (the stats, the match card's stats) or the line-ups: detailed, for the pop-up sound; every other
     * alert (a goal, a card, a substitution, VAR, the minutes added) and the quick line after a card or a sub is quick.
     */
    @Override protected boolean detailed() {
        return detailed(drop);
    }

    /** Pure: whether d is a detailed pop-up (above). */
    static boolean detailed(Drop d) {
        return d != null && !d.quick && (d.panel != null || d.lineups);
    }
    /** The alert this one turned from in place (a VAR check into its decision), and its page, while the turn goes on. */
    private Drop prevDrop;
    private int prevPage;

    /** Whether the line-ups are out beside the board now (Back folds them away). */
    boolean showingLineups() {
        return isOut() && drop != null && drop.lineups;
    }
    private int chipColour;
    /** The line-ups: whose eleven it shows (0 home, 1 away), and the turn to it (0 the last, 1 this one). */
    private int page;
    private float turn = 1f;
    /** How far the line has run along, in pixels. */
    private float run;
    /** The size BoardLayer gave it, for the runs' lengths before it is laid out. */
    private int givenW, givenH;
    private ValueAnimator turning, running;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), chipText = new Paint(Paint.ANTI_ALIAS_FLAG),
            bold = new Paint(Paint.ANTI_ALIAS_FLAG), plain = new Paint(Paint.ANTI_ALIAS_FLAG),
            image = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF r = new RectF();
    private final Runnable nextPage = this::nextPage, startRun = this::startRun;
    /** The Scoreboard Lab's moments on an alert: the red card's swing, VAR's pulse, the substitution's swap (BoardFx). */
    private final com.gathin.broadcast.BoardFx fx = new com.gathin.broadcast.BoardFx();
    /** When the page out now came in (uptime): the substitution's players brighten and slide in from then. */
    private long pageAt;
    private final Runnable cardSound = () -> lab(com.gathin.broadcast.Sfx.CARD), varSound = () -> lab(com.gathin.broadcast.Sfx.VAR),
            swapSound = () -> lab(com.gathin.broadcast.Sfx.SWAP);

    BoardDrop(Context c) {
        super(c);
        chipText.setTypeface(BoardPrefs.outfit(c, 800));
        chipText.setLetterSpacing(0.08f);
        bold.setTypeface(BoardPrefs.outfit(c, 700));
        plain.setTypeface(BoardPrefs.outfit(c, 500));
    }

    /** Pure: a club's colour as words on the strip: one too dark for a dark ground lightened, too light for a light one darkened. */
    static int legible(int c, boolean light) {
        int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF, lum = (r * 299 + g * 587 + b * 114) / 1000;
        if (!light && lum < 90) {
            r += (255 - r) * 11 / 20;
            g += (255 - g) * 11 / 20;
            b += (255 - b) * 11 / 20;
        } else if (light && lum > 150) {
            r = r * 2 / 5 + 0x0B * 3 / 5;
            g = g * 2 / 5 + 0x16 * 3 / 5;
            b = b * 2 / 5 + 0x40 * 3 / 5;
        }
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    /** Its width for this alert at height h (after place()): what its words need, up to room. Kept for its runs. */
    int widthFor(Drop d, int h, int room) {
        Drop was = drop;
        drop = d;
        float most = 0;
        for (int p = 0; p < pages(d); p++) {
            most = Math.max(most, d.subs != null ? subsLay(null, p, 0, h, 0, 255, false) : lay(null, part(p), 0, h, 0, 255, 1e6f, 0)[0]);
        }
        drop = was;
        givenH = h;
        nameCap = 0f;
        // (on screen too, the same strip as out of the board: a place for the logo only where the look has one)
        float natural = most + ends(look, unit, h, tuck, true), res = look.flush ? markWidth(h) + unit * 0.3f : 0f;
        // the logo only where it has a place of its own beside the words: never over them
        markOn = res > unit * 0.3f && natural + res <= room;
        givenW = Math.round(Math.min(room, natural + (markOn ? res : 0f)));
        // VAR's explanation growing under it: room enough across for its words in a few lines
        if (explains(d)) givenW = Math.max(givenW, Math.min(room, Math.round(unit * WHY_UNITS)));
        return givenW;
    }

    // ---- VAR's explanation under a pop-up on screen ------------------------------------------------------------------

    /** The explanation's panel is at least this many board heights across. */
    static final float WHY_UNITS = 13f;
    /** The decision on its own first for this long once it is in, then its explanation grows down under it over GROW_MS. */
    static final long STEP_MS = 2_000L, GROW_MS = 380L;
    /** The explanation's words laid out once for the panel (null: none). */
    private android.text.StaticLayout whyLines;
    private Drop whyFor;
    private final android.text.TextPaint whyText = new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG);
    private ValueAnimator growing;
    private final Runnable growRun = this::growDown;

    /** Pure: the words that explain a VAR decision (its WHY, or its page after the decision; null: none). */
    static String whyOf(Drop d) {
        if (d == null || d.varCheck) return null;
        if (d.why != null && d.why.text != null && !d.why.text.isEmpty()) return d.why.text;
        if ("VAR".equals(d.chip) && d.pages != null && d.pages.length > 1 && d.pages[1].length > 1 && "Why".equals(d.pages[1][0])
                && d.pages[1][1] != null && !d.pages[1][1].isEmpty()) return d.pages[1][1];
        return null;
    }

    /** Whether d's explanation grows under it here (a pop-up on screen) rather than turning up as its next page. */
    boolean explains(Drop d) {
        return detached && whyOf(d) != null;
    }

    /** Whether d's explanation is laid out ready under it (explain()). */
    private boolean explained(Drop d) {
        return whyLines != null && whyFor == d && explains(d);
    }

    /** The pages d turns through here: a decision explained under it has one. */
    private int pages(Drop d) {
        return explains(d) ? 1 : pageCount(d);
    }

    /**
     * The panel for d's explanation under its strip, w wide, laid out once now (after widthFor): its height, px, kept as
     * the room under the strip (0: none, d not explained here).
     */
    int explain(Drop d, int w) {
        String why = explains(d) ? whyOf(d) : null;
        whyFor = d;
        if (why == null || w <= 0) {
            whyLines = null;
            panel(0);
            return 0;
        }
        float pad = unit * 0.3f;
        whyText.setTypeface(plain.getTypeface());
        whyText.setTextSize(unit * 0.36f);
        int textW = Math.max(1, Math.round(w - 2 * pad - (look.apart ? givenH * 0.3f : 0f)));
        whyLines = android.text.StaticLayout.Builder.obtain(why, 0, why.length(), whyText, textW)
                .setAlignment(android.text.Layout.Alignment.ALIGN_NORMAL).setLineSpacing(0f, 1.12f).setIncludePad(false).build();
        int px = Math.round(pad * 0.7f + unit * 0.42f + unit * 0.1f + whyLines.getHeight() + pad * (look.apart ? 1.6f : 1f));
        panel(px);
        return px;
    }

    /** The explanation's words as laid out (tests): null when none is. */
    android.text.StaticLayout whyLines() {
        return whyLines;
    }

    /** The explanation growing down under the decision, with the swish as a page turns. */
    private void growDown() {
        if (!isOut() || !explained(drop) || panel <= 0) return;
        if (growing != null) growing.cancel();
        pageSwish();
        ValueAnimator va = ValueAnimator.ofFloat(grow, 1f);
        va.setDuration(GROW_MS);
        va.addUpdateListener(a -> {
            grow = (float) a.getAnimatedValue();
            invalidate();
        });
        growing = va;
        va.start();
    }

    /** Previews and tests: the explanation grown this far (0 to 1) at once. */
    void growNow(float g) {
        removeCallbacks(growRun);
        if (growing != null) growing.cancel();
        grow = Math.max(0f, Math.min(1f, g));
        invalidate();
    }

    /** How far the explanation has grown (tests). */
    float grown() {
        return grow;
    }

    @Override protected void under(Canvas cv, int w, int h, float below) {
        if (whyLines == null) return;
        float pad = unit * 0.3f, x = start, y = h + pad * 0.7f;
        int a = 255;
        // a hairline between the decision and why, in its quieter ink
        fill.setColor(look.dim);
        fill.setAlpha(Math.round(((look.dim >>> 24) / 255f) * 70));
        cv.drawRect(x, h, w - pad, h + Math.max(1f, unit * 0.03f), fill);
        fill.setAlpha(255);
        chipText.setTextSize(unit * 0.3f);
        chipText.setColor(look.light ? VarExplained.CYAN_ON_LIGHT : VarExplained.CYAN);
        chipText.setAlpha(a);
        chipText.setTextAlign(Paint.Align.LEFT);
        Paint.FontMetrics fm = chipText.getFontMetrics();
        OkKey.text(cv, "WHY", x, y + unit * 0.21f - (fm.ascent + fm.descent) / 2f, chipText);
        whyText.setColor(look.ink);
        cv.save();
        cv.translate(x, y + unit * 0.42f + unit * 0.1f);
        whyLines.draw(cv);
        cv.restore();
    }

    /**
     * This alert in place of the one out (a VAR check turning into its decision), its words turning over as a page does,
     * with the swish; out as usual when none is. After widthFor() and its size set.
     */
    void turnTo(Drop d) {
        if (!isOut() || drop == null) {
            show(d);
            return;
        }
        onFolding();
        ltTake(d, true);
        if (bpTake(d)) {
            // the broadcast pop-up out now becomes this one at once (a VAR check into its decision), with the swish
            drop = d;
            shownDrop = d;
            shownAt = android.os.SystemClock.uptimeMillis();
            page = 0;
            swish();
            invalidate();
            return;
        }
        prevDrop = drop;
        prevPage = page;
        drop = d;
        shownDrop = d;
        shownAt = android.os.SystemClock.uptimeMillis();
        chipColour = d.colour == PLAIN ? look.block : d.colour;
        page = 0;
        run = 0f;
        swish();
        turn = 0f;
        ValueAnimator va = ValueAnimator.ofFloat(0f, 1f);
        va.setDuration(TURN_MS);
        va.addUpdateListener(a -> {
            turn = (float) a.getAnimatedValue();
            if (turn >= 1f) prevDrop = null;
            invalidate();
        });
        turning = va;
        va.start();
        postDelayed(startRun, TURN_MS + RUN_WAIT_MS);
        grow = 0f;
        if (explained(d)) postDelayed(growRun, TURN_MS + STEP_MS);
    }

    /** The alert out now (null when none is). */
    Drop showing() {
        return isOut() ? drop : null;
    }

    /** Out with this alert (after widthFor() and its size set): the line-ups' second eleven turning up after the first. */
    void show(Drop d) {
        onFolding();
        ltTake(d, false);
        bpTake(d);
        prevDrop = null;
        drop = d;
        shownDrop = d;
        shownAt = android.os.SystemClock.uptimeMillis();
        chipColour = d.colour == PLAIN ? look.block : d.colour;
        page = 0;
        turn = 1f;
        run = 0f;
        pageAt = shownAt + SLIDE_MS;
        grow = 0f;
        slideOut();
        postDelayed(startRun, SLIDE_MS + RUN_WAIT_MS);
        if (bp != null) return;
        if (lt == null && pages(d) > 1) postDelayed(nextPage, SLIDE_MS + pageFor(0));
        // VAR's decision on its own first, then its explanation growing down under it
        if (explained(d)) postDelayed(growRun, SLIDE_MS + STEP_MS);
        // The red card's swing and VAR's check each with their own quiet sound as they come out.
        removeCallbacks(cardSound);
        removeCallbacks(varSound);
        removeCallbacks(swapSound);
        if (red(d)) postDelayed(cardSound, SLIDE_MS / 2);
        else if (d.varCheck) postDelayed(varSound, SLIDE_MS / 2);
    }

    /** Pure: whether an alert is a red card's (its card swings up by its chip). */
    static boolean red(Drop d) {
        return d != null && "RED CARD".equals(d.chip);
    }

    /**
     * Pure: the red card's moment since ms after the alert began to come out: up from half way through its slide, then
     * standing by its chip (BoardFx's swing, held once it lands rather than tucked away).
     */
    static long cardT(long since) {
        long t = since - SLIDE_MS / 2;
        return Math.max(1, Math.min(t, com.gathin.broadcast.BoardFx.RED_AWAY - 1));
    }

    /**
     * Pure: a substitution page's players since ms after it came in, as the Lab's swap: {strength 0.35 to 1, slide in ems
     * (-0.33 to 0), the arrow's pop (1 to 1.25 and back)}, played once and held (never dimming again as the Lab's loop does).
     */
    static float[] swapNow(long since) {
        long t = Math.max(0, Math.min(since, (long) (com.gathin.broadcast.BoardFx.SWAP_MS * 0.6f)));
        float[] s = com.gathin.broadcast.BoardFx.swapAt(t);
        return new float[]{s[com.gathin.broadcast.BoardFx.SW_IN_ALPHA], s[com.gathin.broadcast.BoardFx.SW_IN_SHIFT],
                s[com.gathin.broadcast.BoardFx.SW_IN_POP]};
    }

    /** How long it stays out: at least least, long enough for a long line to run to its end, each eleven its page. */
    long showFor(long least) {
        if (drop == null) return least;
        if (bp != null) return Math.max(least, com.gathin.broadcast.BroadcastPop.IN_MS + bp.hold);
        if (lt != null) return Math.max(least, LowerThird.showFor(lt) - LowerThird.OUT_MS);
        // VAR's decision explained under it: the decision, then its explanation for as long as its words take to read
        if (explained(drop)) {
            return Math.max(least, SLIDE_MS + STEP_MS + GROW_MS + com.gathin.broadcast.PopUps.reading(whyOf(drop)));
        }
        int n = pages(drop);
        if (n == 1) return Math.max(least, SLIDE_MS + RUN_WAIT_MS + runTime(0) + RUN_END_MS);
        long all = SLIDE_MS;
        for (int p = 0; p < n; p++) all += pageFor(p) + (p > 0 ? TURN_MS : 0);
        return all;
    }

    /** Previews: shown at once, this far out, on this page, its line this far along. */
    void showNow(Drop d, int pg, float along, float howFar) {
        onFolding();
        ltTake(d, false);
        bpTake(d);
        removeCallbacks(ltNext);
        drop = d;
        chipColour = d.colour == PLAIN ? look.block : d.colour;
        page = Math.max(0, Math.min((lt != null ? lt.pageCount() : pages(d)) - 1, pg));
        turn = 1f;
        run = along;
        pageAt = 0;
        shownAt = 0;
        outNow(howFar);
    }

    @Override protected void onFolding() {
        removeCallbacks(ltNext);
        removeCallbacks(nextPage);
        removeCallbacks(startRun);
        removeCallbacks(growRun);
        if (turning != null) turning.cancel();
        if (running != null) running.cancel();
        turn = 1f;
    }

    @Override protected void onGone() {
        drop = null;
        prevDrop = null;
        if (bp != null) bp.recycle();
        bp = null;
        lt = null;
        ltPrev = null;
        removeCallbacks(cardSound);
        removeCallbacks(varSound);
        removeCallbacks(swapSound);
    }

    private long pageFor(int p) {
        return Math.max(PAGE_MS, RUN_WAIT_MS + runTime(p) + RUN_END_MS);
    }

    /** How far page p's line has to run to show its end, in pixels (0: it fits). */
    private float runMax(int p) {
        if (drop == null || drop.subs != null || givenW <= 0 || lt != null || bp != null) return 0;
        float room = givenW - ends(look, unit, givenH, tuck, true);
        float[] m = lay(null, part(p), 0, givenH, 0, 255, room, 0);
        return Math.max(0, m[1] + m[2] - room);
    }

    private long runTime(int p) {
        float m = runMax(p);
        return m <= 0 ? 0 : Math.round(m * 1000f / (RUN_SPEED * unit));
    }

    private void startRun() {
        if (!isOut() || drop == null) return;
        float to = runMax(page);
        if (to <= 0) return;
        if (running != null) running.cancel();
        ValueAnimator va = ValueAnimator.ofFloat(0f, to);
        va.setDuration(Math.max(1, Math.round(to * 1000f / (RUN_SPEED * unit))));
        va.setInterpolator(null);
        va.addUpdateListener(a -> {
            run = (float) a.getAnimatedValue();
            invalidate();
        });
        running = va;
        va.start();
    }

    private void nextPage() {
        if (!isOut() || drop == null || page >= pages(drop) - 1) return;
        if (running != null) running.cancel();
        page++;
        pageSwish();
        run = 0f;
        pageAt = android.os.SystemClock.uptimeMillis() + TURN_MS / 2;
        // A substitution turning from the players off to those on: the swap's quiet crossing.
        if (drop.subs != null && drop.subs.offPage(page - 1) && !drop.subs.offPage(page)) postDelayed(swapSound, TURN_MS / 2);
        if (turning != null) turning.cancel();
        ValueAnimator va = ValueAnimator.ofFloat(0f, 1f);
        va.setDuration(TURN_MS);
        va.addUpdateListener(a -> {
            turn = (float) a.getAnimatedValue();
            invalidate();
        });
        turning = va;
        va.start();
        postDelayed(startRun, TURN_MS + RUN_WAIT_MS);
        if (page < pages(drop) - 1) postDelayed(nextPage, TURN_MS + pageFor(page));
    }

    // ---- the broadcast lower third (Pop up on screen) -----------------------------------------------------------------

    /**
     * What the host reads an alert into for the lower third (LowerThird: its kind, player, minute, score, assist, crests
     * and photos as the board has them), and the look the board wears now. Null: the strip as before.
     */
    interface Notes {
        LowerThird.Note note(Drop d);

        LowerThird.Skin skin();
    }

    Notes notes;
    private LowerThird painter;
    /** The lower third out now (null: the strip as before), the one it turned from (a VAR check's), and the next, drawn ready. */
    private LowerThird.Frames lt, ltPrev, ltReady;
    private Drop ltFor;
    private final float[] ltStage = new float[4];
    private final Paint ltPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Runnable ltNext = this::ltNextPage;

    /** Pure: whether an alert pops up on screen as the lower third: all but the line-ups, which keep their own bar. */
    static boolean lowerThird(Drop d) {
        return d != null && !d.lineups;
    }

    /**
     * d's lower third drawn for a screen sw by sh, all of it, before it comes (show() and turnTo() then only move it): its
     * size {w, h}; null when it has none (no notes, the line-ups).
     */
    int[] lowerThird(Drop d, int sw, int sh) {
        ltReady = null;
        ltFor = null;
        if (notes == null || !lowerThird(d)) return null;
        LowerThird.Note n = notes.note(d);
        LowerThird.Skin s = notes.skin();
        if (n == null || s == null) return null;
        if (painter == null) painter = new LowerThird(getContext());
        ltReady = painter.render(n, s, sw, sh);
        ltFor = d;
        return new int[]{ltReady.width, ltReady.height};
    }

    /** The lower third out now (null: none, or the strip). */
    LowerThird.Frames lowerThirdNow() {
        return isOut() ? lt : null;
    }

    /** Takes d's lower third drawn ready (a pop-up on screen only); turning: the one out now kept to turn from. */
    private void ltTake(Drop d, boolean turning) {
        LowerThird.Frames f = detached && ltFor == d ? ltReady : null;
        ltReady = null;
        ltFor = null;
        ltPrev = turning && f != null ? lt : null;
        lt = f;
        removeCallbacks(ltNext);
        if (lt != null && lt.pageCount() > 1) postDelayed(ltNext, (turning ? LowerThird.TURN_MS : LowerThird.IN_MS) + LowerThird.pageMs(lt, 0));
    }

    /** The lower third's next page, its words crossing over (the shapes stay). */
    private void ltNextPage() {
        if (!isOut() || lt == null || page >= lt.pageCount() - 1) return;
        ltPrev = null;
        page++;
        pageSwish();
        if (turning != null) turning.cancel();
        ValueAnimator va = ValueAnimator.ofFloat(0f, 1f);
        va.setDuration(LowerThird.turnMs(lt, page));
        va.addUpdateListener(a -> {
            turn = (float) a.getAnimatedValue();
            invalidate();
        });
        turning = va;
        turn = 0f;
        va.start();
        if (page < lt.pageCount() - 1) postDelayed(ltNext, LowerThird.turnMs(lt, page) + LowerThird.pageMs(lt, page));
    }

    // ---- the broadcast pop-ups (Pop up on screen, Pop-up look: Broadcast) ------------------------------------------------

    /** The broadcast pop-up out now (null: none) and the next, drawn ready for its alert. */
    private com.gathin.broadcast.BroadcastPop.Frames bp, bpReady;
    private Drop bpFor;

    /** Pure: whether an alert pops up in the broadcast look: a panel of its own, or any alert but the line-ups (their own bar). */
    static boolean broadcastable(Drop d) {
        return d != null && (d.panel != null || !d.lineups);
    }

    /**
     * d drawn ready in the broadcast look for a screen sw by sh at the Pop-up size's factor (BroadcastPop.sizeFactor),
     * everything made now so show() and turnTo() only move it: its size {w, h}; null when it has none (the line-ups, no
     * notes for an alert).
     */
    int[] broadcast(Drop d, int sw, int sh, float factor) {
        if (bpReady != null && bpReady != bp) bpReady.recycle();
        bpReady = null;
        bpFor = null;
        if (!broadcastable(d)) return null;
        com.gathin.broadcast.BroadcastPop.Spec s = d.panel;
        if (s == null) {
            LowerThird.Note n = notes == null ? null : notes.note(d);
            if (n == null) return null;
            s = com.gathin.broadcast.BroadcastPop.of(n);
            com.gathin.broadcast.BroadcastPop.note(s, d.quickNote);
        }
        com.gathin.broadcast.BroadcastPop.Frames f = com.gathin.broadcast.BroadcastPop.render(getContext(), s, sw, sh, factor);
        if (f == null || !f.usable()) return null;
        bpReady = f;
        bpFor = d;
        return new int[]{f.width, f.height};
    }

    /** The broadcast pop-up out now (null: none). */
    com.gathin.broadcast.BroadcastPop.Frames broadcastNow() {
        return isOut() ? bp : null;
    }

    /** Takes d's broadcast pop-up drawn ready (a pop-up on screen only), letting the one out go: whether it has one. */
    private boolean bpTake(Drop d) {
        com.gathin.broadcast.BroadcastPop.Frames f = detached && bpFor == d ? bpReady : null;
        bpReady = null;
        bpFor = null;
        if (bp != null && bp != f) bp.recycle();
        bp = f;
        return bp != null;
    }

    @Override protected long timelineMs(boolean coming) {
        if (bp == null || !detached) return 0L;
        return coming ? com.gathin.broadcast.BroadcastPop.IN_MS : com.gathin.broadcast.BroadcastPop.OUT_MS;
    }

    @Override protected int slideHeight() {
        // the lower third slides as far as its strip's height would (about 24 px at 1080p), as the mock-ups do
        return lt != null && detached ? Math.round(LowerThird.STRIP_H * lt.k) : super.slideHeight();
    }

    @Override protected void onDraw(Canvas cv) {
        if (bp != null && detached) {
            // its own timeline: out runs evenly 0 to 1 coming in (IN_MS) and back going (OUT_MS); fading, all of it
            if (out > 0f) com.gathin.broadcast.BroadcastPop.draw(cv, bp, plainFade() ? 1f : out);
            return;
        }
        if (lt == null || !detached) {
            super.onDraw(cv);
            return;
        }
        if (out <= 0f) return;
        boolean in = comingIn();
        LowerThird.stage(in ? out : -1f, in ? -1f : 1f - out, plainFade(), ltStage);
        LowerThird.draw(cv, lt, ltPrev, page, turn, ltStage, popDy(), ltPaint, SystemClock.uptimeMillis());
        // a VAR check's light running along its track while it checks
        if (lt.scanning && page == 0) postInvalidateDelayed(33);
    }

    // ---- what it says --------------------------------------------------------------------------------------------------

    /** Page p's words: an eleven; the board's own game's who and when; another game's score and what happened. */
    private Part part(int p) {
        return partOf(drop, p);
    }

    private Part partOf(Drop d, int p) {
        Part o = new Part();
        o.headColour = look.ink;
        o.lineColour = look.dim;
        if (d.varCheck || d.why != null) {
            // VAR explained: what is checked or decided, big; what and who, or whether the call stood, small.
            o.head = d.title;
            o.line = d.line;
            o.dots = d.varCheck;
            return o;
        }
        if (d.addedMins > 0) {
            // ADDED TIME: the minutes counting up to them as it comes out (+1, +2 ... +4), big after its chip, and no more
            // words: the chip says what they are, and the board keeps no tab of its own while this is out.
            int n = d.addedMins;
            o.head = "+" + countUp(n, d == shownDrop ? android.os.SystemClock.uptimeMillis() - shownAt : -1);
            o.headScale = 1.3f;
            return o;
        }
        if (!d.lineups && d.pages != null && d.pages.length > 0) {
            String[] pg = d.pages[Math.max(0, Math.min(d.pages.length - 1, p))];
            o.head = pg.length > 0 && pg[0] != null ? pg[0] : "";
            o.line = pg.length > 1 && pg[1] != null ? pg[1] : "";
            o.lineColour = look.ink;
            o.crestA = d.own ? null : d.homeCrest;
            o.crestB = d.own ? null : d.awayCrest;
            return o;
        }
        if (d.lineups) {
            String s = p == 0 ? d.line : d.line2;
            int colon = s.indexOf(": "), club = p == 0 ? d.homeColour : d.awayColour;
            o.crestA = p == 0 ? d.homeCrest : d.awayCrest;
            o.head = colon > 0 ? s.substring(0, colon) : "";
            o.headColour = legible(club == 0 ? look.ink : club, look.light);
            o.line = colon > 0 ? s.substring(colon + 2) : s;
        } else if (d.own && detached && d.alone != null) {
            // On its own away from the board: both crests round the score, as another game's, and who and when.
            o.crestA = d.homeCrest;
            o.head = d.alone;
            o.crestB = d.awayCrest;
            o.line = d.line;
        } else if (d.own) {
            o.crestA = d.side == 1 ? d.homeCrest : d.side == 2 ? d.awayCrest : null;
            if (d.line.isEmpty()) {
                o.head = d.title;
            } else {
                o.line = d.line;
                o.lineColour = look.ink;
                o.lineBold = true;
            }
        } else {
            o.crestA = d.homeCrest;
            o.head = d.title;
            o.crestB = d.awayCrest;
            o.line = d.line;
        }
        if (d.tag != null && !d.tag.isEmpty() && !o.line.isEmpty()) {
            o.tag = d.tag;
            o.tagColour = d.tagColour;
            o.tagMark = d.tagMark;
        }
        return o;
    }

    @Override protected int stripe() {
        if (drop == null) return 0;
        if (drop.lineups) return club(page == 0 ? drop.homeColour : drop.awayColour);
        if (drop.homeColour == 0 && drop.awayColour == 0) return chipColour;
        if (drop.side == 1 || drop.side == 2) return club(drop.side == 1 ? drop.homeColour : drop.awayColour);
        return club(drop.homeColour);
    }

    @Override protected int stripeLow() {
        if (drop == null || drop.lineups || drop.side == 1 || drop.side == 2 || (drop.homeColour == 0 && drop.awayColour == 0)) return 0;
        return club(drop.awayColour);
    }

    /** A club's colour at the far end: on a light ground, one too light to show there darkened. */
    private int club(int c) {
        return look.light ? legible(0xFF000000 | c, true) : 0xFF000000 | c;
    }

    @Override protected void content(Canvas cv, int w, int h) {
        if (drop == null) return;
        float room = end - start;
        if (drop.subs != null) {
            subsK = subsFit(h, room);
            subsPages(cv, h, false);
            // The swap's players brightening and sliding in: drawn again until they are in.
            if (pageAt > 0 && android.os.SystemClock.uptimeMillis() - pageAt < com.gathin.broadcast.BoardFx.SWAP_MS * 0.6f) postInvalidateOnAnimation();
            return;
        }
        // The red card swinging up: drawn again until it stands.
        if (red(drop) && shownAt > 0 && android.os.SystemClock.uptimeMillis() - shownAt < SLIDE_MS + com.gathin.broadcast.BoardFx.RED_UP + 100) {
            postInvalidateOnAnimation();
        }
        // The minutes added still counting up: drawn again until they reach theirs.
        if (drop.addedMins > 0 && drop == shownDrop && countUp(drop.addedMins, android.os.SystemClock.uptimeMillis() - shownAt) < drop.addedMins) {
            postInvalidateOnAnimation();
        }
        // A VAR check's dots beat while it is out (a frame now and then is enough).
        if (drop.varCheck) postInvalidateDelayed(50);
        // One page at a time, never two over each other (BoardPrefs.turnParts).
        float[] o = BoardPrefs.turnParts(turn);
        if (o[1] > 0f && prevDrop != null) lay(cv, partOf(prevDrop, prevPage), start, h, -h * 0.5f * o[0], Math.round(255 * o[1]), room, 0);
        else if (o[1] > 0f && page > 0) lay(cv, part(page - 1), start, h, -h * 0.5f * o[0], Math.round(255 * o[1]), room, 0);
        if (o[3] > 0f) lay(cv, part(page), start, h, h * 0.5f * o[2], Math.round(255 * o[3]), room, run);
    }

    /** Pure: a VAR check's three dots' brightness t ms on (each 0.3 to 1, one after another, softly). */
    static float[] dots(long t) {
        float[] a = new float[3];
        for (int i = 0; i < 3; i++) {
            double ph = ((t % 1200L) / 1200.0 - i * 0.18) * 2 * Math.PI;
            a[i] = (float) (0.3 + 0.7 * (0.5 + 0.5 * Math.cos(ph)));
        }
        return a;
    }

    private boolean twoRows(int h, Part o) {
        return h >= unit * 1.45f && !o.line.isEmpty() && (!drop.chip.isEmpty() || o.crestA != null || !o.head.isEmpty());
    }

    /** The player's picture's height: the strip's, and as far above it as there is room for, up to a little over half. */
    private float photoH(int h) {
        return h + Math.min(head, h * 0.6f);
    }

    private float photoW(int h) {
        if (drop.lineups || drop.subs != null) return 0;
        float ph = photoH(h), w = 0;
        // Room for the widest picture its pages have, so the words stay where they are as the pages turn.
        Bitmap[] all = drop.photos != null ? drop.photos : new Bitmap[]{drop.photo};
        for (Bitmap b : all) {
            if (b == null || b.getHeight() <= 0) continue;
            w = Math.max(w, Math.min(ph * 0.82f, ph * b.getWidth() / (float) b.getHeight()));
        }
        return w;
    }

    /** The picture standing by the board on this page: its page's own, else the alert's. */
    private Bitmap photoNow() {
        if (drop.photos != null) return page < drop.photos.length ? drop.photos[page] : null;
        return drop.photo;
    }

    /** The player, head and shoulders, standing on the strip's foot by the board and rising above its top. */
    @Override protected void over(Canvas cv, int w, int h) {
        if (drop != null && drop.subs != null) {
            subsPages(cv, h, true);
            return;
        }
        if (drop == null || turn < 1f) return;
        float pw = photoW(h);
        Bitmap now = photoNow();
        if (pw > 0 && now != null) photo(cv, now, start, 0, pw, h, 255);
    }

    /**
     * Page o laid out from x0 in room (drawn when cv is not null, at height offset dy and alpha a, its line run along by
     * runBy): returns {its width, where its line starts from x0, the line's width}.
     */
    private float[] lay(Canvas cv, Part o, float x0, int h, float dy, int a, float room, float runBy) {
        boolean two = twoRows(h, o);
        float x = x0;
        // Room for the player, head and shoulders, by the board (drawn over it all: over()).
        float pw = photoW(h);
        if (pw > 0) x += pw + unit * 0.14f;
        float rowY = two ? h * 0.08f : 0f, rowH = two ? h * 0.42f : h;
        float rx = x, headSize = unit * (two ? 0.42f : 0.44f), cs = unit * 0.62f;
        if (!drop.chip.isEmpty()) {
            // A VAR check's chip has the Lab's pulsing dot before its word.
            float lead = drop.varCheck ? unit * 0.3f : 0f, cw = chipW() + lead;
            if (cv != null) {
                chip(cv, drop.chip, chipColour, rx, dy + rowY, rowH, cw, a, lead);
                if (lead > 0) varPulse(cv, rx + unit * 0.2f, dy + rowY + rowH / 2f, a);
            }
            rx += cw + unit * 0.22f;
        }
        // A red card: the Lab's card swinging up by its chip as it comes out, then standing there.
        if (red(drop)) {
            float cardH = Math.min(rowH * 0.72f, unit * 0.56f) * 0.95f, cardW = cardH * 0.7f;
            if (cv != null) {
                long since = shownAt > 0 ? android.os.SystemClock.uptimeMillis() - shownAt : 10_000L;
                fx.redCard(cv, rx + cardW / 2f, dy + rowY + rowH / 2f + cardH / 2f, cardH, cardT(since));
            }
            rx += cardW + unit * 0.24f;
        }
        if (o.crestA != null) {
            if (cv != null) image(cv, o.crestA, rx, dy + rowY + (rowH - cs) / 2f, cs, a);
            rx += cs + unit * 0.16f;
        }
        if (!o.head.isEmpty()) {
            float hs = headSize * o.headScale;
            if (cv != null) words(cv, bold, o.head, rx, dy + rowY, rowH, hs, o.headColour, a);
            // A number's width as its widest (the minutes added count up through narrower ones).
            rx += o.headScale > 1f ? Math.max(measure(bold, o.head, hs), measure(bold, o.head.replaceAll("[0-9]", "8"), hs)) : measure(bold, o.head, hs);
        }
        if (o.dots) {
            // Three dots beating softly after the words: the check still going on.
            float dr = unit * 0.07f, gap = unit * 0.2f;
            rx += unit * 0.18f;
            if (cv != null) {
                float[] b = dots(android.os.SystemClock.uptimeMillis());
                for (int i = 0; i < 3; i++) {
                    fill.setColor(chipColour);
                    fill.setAlpha(Math.round(a * b[i]));
                    cv.drawCircle(rx + dr + i * gap, dy + rowY + rowH / 2f, dr, fill);
                }
                fill.setAlpha(255);
            }
            rx += 2 * gap + 2 * dr;
        }
        if (o.crestB != null) {
            rx += unit * 0.16f;
            if (cv != null) image(cv, o.crestB, rx, dy + rowY + (rowH - cs) / 2f, cs, a);
            rx += cs;
        }
        // Where the first row's parts end (no gap left after a chip or crest that ends it).
        float firstEnd = rx > x && o.head.isEmpty() && o.crestB == null
                ? rx - (o.crestA != null ? unit * 0.16f : unit * 0.22f) : rx;
        if (cv != null) {
            lineSpan[0] = lineSpan[1] = 0f;
            headEnd = firstEnd;
        }
        if (o.line.isEmpty()) return new float[]{firstEnd - x0, firstEnd - x0, 0};
        float lx = two ? x : firstEnd + (firstEnd > x ? unit * 0.3f : 0f);
        float lineY = two ? h * 0.5f : 0f, lineH = two ? h * 0.42f : h;
        Paint p = o.lineBold ? bold : plain;
        float ls = two ? unit * 0.4f : o.lineBold ? headSize : unit * 0.38f;
        float tw = tagW(o, lineH);
        String lineText = o.line;
        if (look.flush && !drop.lineups) {
            // Tiles: the whole line in its room, cut smaller by up to 15 % and then ended with an ellipsis, never run or clipped
            float[] sz = new float[1];
            lineText = fitLine(p, o.line, ls, x0 + room - lx - (tw > 0 ? unit * 0.22f + tw : 0f), sz);
            ls = sz[0];
            if (lineText != o.line) runBy = 0f;
        }
        float textW = measure(p, lineText, ls);
        // The milestone's tag runs along with the line, just after it.
        float lw = textW + (tw > 0 ? unit * 0.22f + tw : 0f);
        if (cv != null) {
            lineSpan[0] = lx;
            lineSpan[1] = lx + lw;
            headEnd = firstEnd;
        }
        if (cv != null) {
            cv.save();
            cv.clipRect(lx, dy + lineY, x0 + room, dy + lineY + lineH);
            words(cv, p, lineText, lx - runBy, dy + lineY, lineH, ls, o.lineColour, a);
            if (tw > 0) tag(cv, o, lx - runBy + textW + unit * 0.22f, dy + lineY, lineH, tw, a);
            cv.restore();
        }
        float total = two ? Math.max(firstEnd, lx + lw) : lx + lw;
        return new float[]{total - x0, lx - x0, lw};
    }

    private float chipW() {
        return chipW(drop.chip);
    }

    /** The tag's height in a row rowH high: a little under a chip's. */
    private float tagH(float rowH) {
        return Math.min(rowH * 0.66f, unit * 0.5f);
    }

    /** The milestone's tag's width (0: none): its mark, then its words. */
    private float tagW(Part o, float rowH) {
        if (o.tag == null || o.tag.isEmpty()) return 0;
        float th = tagH(rowH);
        chipText.setTextSize(unit * 0.28f);
        return unit * 0.16f + (o.tagMark != 0 ? th * 0.62f + unit * 0.1f : 0f) + chipText.measureText(o.tag) + unit * 0.16f;
    }

    /** The milestone's tag at x: a small pill in its colour, its mark (a star, a little card), its words. */
    private void tag(Canvas cv, Part o, float x, float y, float rowH, float tw, int a) {
        float th = tagH(rowH), top = y + (rowH - th) / 2f;
        fill.setColor(o.tagColour);
        fill.setAlpha(Math.round(a * ((o.tagColour >>> 24) / 255f)));
        r.set(x, top, x + tw, top + th);
        float rad = look.apart ? th / 2f : th * 0.26f;
        cv.drawRoundRect(r, rad, rad, fill);
        int ink = BoardBug.ink(o.tagColour);
        float tx = x + unit * 0.16f, ms = th * 0.62f;
        if (o.tagMark == STAR) {
            fill.setColor(ink);
            fill.setAlpha(a);
            cv.drawPath(star(tx + ms / 2f, top + th / 2f, ms / 2f), fill);
            tx += ms + unit * 0.1f;
        } else if (o.tagMark == CARD) {
            float cw = ms * 0.66f, ch = ms;
            r.set(tx + (ms - cw) / 2f, top + (th - ch) / 2f, tx + (ms + cw) / 2f, top + (th + ch) / 2f);
            cv.save();
            cv.rotate(12f, r.centerX(), r.centerY());
            fill.setColor(BoardPrefs.YELLOW);
            fill.setAlpha(a);
            cv.drawRoundRect(r, cw * 0.14f, cw * 0.14f, fill);
            fill.setColor(0xFF0B1033);
            fill.setAlpha(a / 3);
            fill.setStyle(Paint.Style.STROKE);
            fill.setStrokeWidth(Math.max(1f, cw * 0.1f));
            cv.drawRoundRect(r, cw * 0.14f, cw * 0.14f, fill);
            fill.setStyle(Paint.Style.FILL);
            cv.restore();
            tx += ms + unit * 0.1f;
        }
        fill.setAlpha(255);
        chipText.setTextSize(unit * 0.28f);
        chipText.setColor(ink);
        chipText.setAlpha(a);
        chipText.setTextAlign(Paint.Align.LEFT);
        Paint.FontMetrics fm = chipText.getFontMetrics();
        OkKey.text(cv, o.tag, tx, top + th / 2f - (fm.ascent + fm.descent) / 2f, chipText);
    }

    private final android.graphics.Path starPath = new android.graphics.Path();

    /** A five-pointed star of radius rad about (cx, cy). */
    private android.graphics.Path star(float cx, float cy, float rad) {
        starPath.reset();
        for (int i = 0; i < 10; i++) {
            double ang = -Math.PI / 2 + i * Math.PI / 5;
            float rr = i % 2 == 0 ? rad : rad * 0.45f;
            float px = cx + (float) Math.cos(ang) * rr, py = cy + (float) Math.sin(ang) * rr;
            if (i == 0) starPath.moveTo(px, py); else starPath.lineTo(px, py);
        }
        starPath.close();
        return starPath;
    }

    private float chipW(String text) {
        chipText.setTextSize(unit * 0.32f);
        return chipText.measureText(text) + unit * 0.3f;
    }

    /** The kind's chip: its own colour (a goal's green, a red card's red), else the board's block. */
    private void chip(Canvas cv, float x, float y, float rowH, float cw, int a) {
        chip(cv, drop.chip, chipColour, x, y, rowH, cw, a);
    }

    private void chip(Canvas cv, String text, int chipColour, float x, float y, float rowH, float cw, int a) {
        chip(cv, text, chipColour, x, y, rowH, cw, a, 0f);
    }

    /** VAR's dot at (cx, cy), pulsing a second's round (the Lab's), in the chip's ink so it shows on VAR's cyan. */
    private void varPulse(Canvas cv, float cx, float cy, int a) {
        float[] k = com.gathin.broadcast.BoardFx.varPulse(android.os.SystemClock.uptimeMillis());
        fill.setColor((chipColour >>> 24) < 0xC0 ? look.ink : BoardBug.ink(chipColour));
        fill.setAlpha(Math.round(a * k[1]));
        cv.drawCircle(cx, cy, unit * 0.085f * k[0], fill);
        fill.setAlpha(255);
    }

    /** The chip with lead pixels kept at its left (VAR's dot), its word centred in the rest. */
    private void chip(Canvas cv, String text, int chipColour, float x, float y, float rowH, float cw, int a, float lead) {
        float ch = Math.min(rowH * 0.72f, unit * 0.56f), top = y + (rowH - ch) / 2f;
        fill.setColor(chipColour);
        fill.setAlpha(Math.round(a * ((chipColour >>> 24) / 255f)));
        r.set(x, top, x + cw, top + ch);
        float rad = look.apart ? ch / 2f : ch * 0.22f;
        cv.drawRoundRect(r, rad, rad, fill);
        fill.setAlpha(255);
        chipText.setTextSize(unit * 0.32f);
        chipText.setColor((chipColour >>> 24) < 0xC0 ? look.ink : BoardBug.ink(chipColour));
        chipText.setAlpha(a);
        chipText.setTextAlign(Paint.Align.CENTER);
        Paint.FontMetrics fm = chipText.getFontMetrics();
        OkKey.text(cv, text, x + lead + (cw - lead) / 2f, top + ch / 2f - (fm.ascent + fm.descent) / 2f, chipText);
    }

    // ---- substitutions: OFF, then ON, each player with picture and name -------------------------------------------------

    /** How much smaller the substitutions are drawn to fit their room (1: as sized), the same for both pages. */
    private float subsK = 1f;

    private float subsFit(int h, float room) {
        float most = 0;
        for (int p = 0; p < pageCount(drop); p++) most = Math.max(most, subsLay(null, p, 0, h, 0, 255, false));
        nameCap = 0f;
        if (look.flush && most > room && most > 0) {
            // Tiles: smaller by up to 15 %, then the players' names ended with an ellipsis
            float k = Math.max(0.85f, room / most), over = most * k - room;
            if (over > 0f) {
                int n = 1;
                for (int p = 0; p < pageCount(drop); p++) {
                    SubsPage.Subs s0 = drop.subs;
                    n = Math.max(n, (s0.offPage(p) ? s0.off : s0.on).length);
                }
                float widest = 0f;
                for (String[] set : new String[][]{drop.subs.off, drop.subs.on}) for (String nm0 : set) widest = Math.max(widest, measure(bold, nm0, unit * 0.44f));
                nameCap = Math.max(unit * 1.2f, widest - over / k / n);
            }
            return k;
        }
        return most > room && most > 0 ? Math.max(0.45f, room / most) : 1f;
    }

    /** Both pages as they turn (the last going up and away, this one coming up), the words or the pictures. */
    private void subsPages(Canvas cv, int h, boolean faces) {
        cv.save();
        if (subsK < 1f) cv.scale(subsK, subsK, start, h);
        float[] o = BoardPrefs.turnParts(turn);
        if (o[1] > 0f && page > 0) subsLay(cv, page - 1, start, h, -h * 0.5f * o[0], Math.round(255 * o[1]), faces);
        if (o[3] > 0f) subsLay(cv, page, start, h, h * 0.5f * o[2], Math.round(255 * o[3]), faces);
        cv.restore();
    }

    /** The club's picture's width for each player: as tall as the board's pictures stand, a little narrower. */
    private float faceW(int h) {
        return photoH(h) * 0.78f;
    }

    /**
     * Page p of a substitution laid out from x0 (drawn when cv is not null: its words, or with faces its pictures, at
     * height offset dy and alpha a): the club's crest, OFF or ON, then each player's picture and name, then the minute.
     * Returns its width.
     */
    private float subsLay(Canvas cv, int p, float x0, int h, float dy, int a, boolean faces) {
        SubsPage.Subs s = drop.subs;
        boolean off = s.offPage(p);
        String[] names = off ? s.off : s.on;
        Bitmap[] pics = off ? s.offFaces : s.onFaces;
        boolean words = cv != null && !faces, pictures = cv != null && faces;
        float x = x0, cs = unit * 0.62f, size = unit * 0.44f, pw = faceW(h);
        Bitmap crest = drop.side == 1 ? drop.homeCrest : drop.side == 2 ? drop.awayCrest : null;
        if (crest != null) {
            if (words) image(cv, crest, x, dy + (h - cs) / 2f, cs, a);
            x += cs + unit * 0.2f;
        }
        String label = off ? "OFF" : "ON";
        float cw = chipW(label);
        if (words) chip(cv, label, off ? SubsPage.OFF_COLOUR : SubsPage.ON_COLOUR, x, dy, h, cw, a);
        x += cw + unit * 0.28f;
        // The Lab's swap: the page's arrow (▼ red off, ▲ green on) popping in, its players brightening and sliding in.
        float[] sw = p == page && pageAt > 0 ? swapNow(android.os.SystemClock.uptimeMillis() - pageAt) : new float[]{1f, 0f, 1f};
        float as = unit * 0.34f;
        if (words) com.gathin.broadcast.BoardFx.swapArrow(cv, x + as * 0.6f, dy + h / 2f, as * sw[2], !off, a / 255f);
        x += as * 1.2f + unit * 0.16f;
        int pa = Math.round(a * sw[0]);
        float shift = sw[1] * size;
        for (int i = 0; i < names.length; i++) {
            if (i > 0) x += unit * 0.45f;
            if (pictures) face(cv, i < pics.length ? pics[i] : null, names[i], x + shift, dy, pw, h, pa);
            x += pw + unit * 0.12f;
            String nm = nameCap > 0f ? ellipsize(bold, names[i], size, nameCap) : names[i];
            if (words) words(cv, bold, nm, x + shift, dy, h, size, look.ink, pa);
            x += measure(bold, nm, size);
        }
        if (!s.minute.isEmpty()) {
            String m = s.minute + "'";
            x += unit * 0.32f;
            if (words) words(cv, plain, m, x, dy, h, unit * 0.38f, look.dim, a);
            x += measure(plain, m, unit * 0.38f);
        }
        if (words) {
            lineSpan[0] = x0;
            lineSpan[1] = x;
            headEnd = 0f;
        }
        return x - x0;
    }

    /** A player's picture standing on the strip's foot; without one, their initials on a disc in the club's colour. */
    private void face(Canvas cv, Bitmap b, String name, float x, float dy, float pw, int h, int a) {
        if (b != null && b.getWidth() > 0 && b.getHeight() > 0) {
            photo(cv, b, x, dy, pw, h, a);
            return;
        }
        float d = h * 0.82f, cx = x + pw / 2f, cy = dy + h - d / 2f - h * 0.06f;
        int colour = drop.subs.colour != 0 ? 0xFF000000 | drop.subs.colour : look.block;
        fill.setColor(colour);
        fill.setAlpha(a);
        cv.drawCircle(cx, cy, d / 2f, fill);
        fill.setAlpha(255);
        String in = SubsPage.initials(name);
        chipText.setTextSize(d * 0.4f);
        chipText.setColor(BoardBug.ink(colour));
        chipText.setAlpha(a);
        chipText.setTextAlign(Paint.Align.CENTER);
        Paint.FontMetrics fm = chipText.getFontMetrics();
        OkKey.text(cv, in, cx, cy - (fm.ascent + fm.descent) / 2f, chipText);
    }

    /** Pure: s cut to fit max at size with "…" after it (s itself when it fits). */
    static String ellipsize(Paint p, String s, float size, float max) {
        if (s == null || measure(p, s, size) <= max) return s;
        for (int n = s.length() - 1; n > 0; n--) {
            String t = s.substring(0, n).trim() + "\u2026";
            if (measure(p, t, size) <= max) return t;
        }
        return measure(p, "\u2026", size) <= max ? "\u2026" : "";
    }

    /** The logo mark has a place beside the words (the strip is wide enough for both); else it is left out. */
    private boolean markOn = true;
    /** Where the line's words were drawn last ({left, right} in the strip's own coordinates; for tests). */
    final float[] lineSpan = {0f, 0f};
    /** Where the first row's words ended last (in the strip's own coordinates; for tests). */
    float headEnd;
    /** The width each substitution name is cut to when they do not fit even smaller (0: none cut). */
    private float nameCap;

    /** Where the drawn words end (right edge in the strip's own coordinates, after its own scaling), as last drawn; for tests. */
    float wordsEnd() {
        return start + (Math.max(lineSpan[1], headEnd) - start) * (drop != null && drop.subs != null ? subsK : 1f);
    }

    /** Where the logo mark was drawn last (strip coordinates; empty when it was not); for tests. */
    android.graphics.RectF markDrawn() {
        return markBox;
    }

    @Override protected boolean marksAllowed() {
        return markOn;
    }

    @Override protected float markRoom(float h) {
        float mw = markWidth(h);
        return markOn && mw > 0f && look.flush ? mw + unit * 0.3f : 0f;
    }

    /** Pure: the line's text size and text for the room it has (Tiles): the size cut up to 15 %, then the words ellipsised. */
    private String fitLine(Paint p, String line, float size, float avail, float[] outSize) {
        outSize[0] = size;
        float lw = measure(p, line, size);
        if (lw <= avail) return line;
        if (avail <= 0f) return "";
        outSize[0] = size * Math.max(0.85f, avail / lw);
        return ellipsize(p, line, outSize[0], avail);
    }

    private static float measure(Paint p, String s, float size) {
        p.setTextSize(size);
        return p.measureText(s == null ? "" : s);
    }

    /** Words from x along, in the middle of (y, rowH). */
    private static void words(Canvas cv, Paint p, String s, float x, float y, float rowH, float size, int colour, int a) {
        if (s == null || s.isEmpty()) return;
        p.setTextSize(size);
        p.setColor(colour);
        p.setAlpha(Math.round(a * ((colour >>> 24) / 255f)));
        p.setTextAlign(Paint.Align.LEFT);
        Paint.FontMetrics fm = p.getFontMetrics();
        OkKey.text(cv, s, x, y + rowH / 2f - (fm.ascent + fm.descent) / 2f, p);
    }

    /** A crest filling a square of side size at (x, y). */
    private void image(Canvas cv, Bitmap b, float x, float y, float size, int a) {
        float s = size / Math.max(b.getWidth(), b.getHeight());
        float bw = b.getWidth() * s, bh = b.getHeight() * s;
        r.set(x + (size - bw) / 2f, y + (size - bh) / 2f, x + (size + bw) / 2f, y + (size + bh) / 2f);
        image.setAlpha(a);
        cv.drawBitmap(b, null, r, image);
    }

    /** The player's picture pw wide, standing on the strip's foot, as tall as photoH. */
    private void photo(Canvas cv, Bitmap b, float x, float dy, float pw, int h, int a) {
        float s = Math.min(pw / b.getWidth(), photoH(h) * 0.98f / b.getHeight());
        float bw = b.getWidth() * s, bh = b.getHeight() * s;
        r.set(x + (pw - bw) / 2f, dy + h - bh, x + (pw + bw) / 2f, dy + h);
        image.setAlpha(a);
        cv.drawBitmap(b, null, r, image);
    }
}
