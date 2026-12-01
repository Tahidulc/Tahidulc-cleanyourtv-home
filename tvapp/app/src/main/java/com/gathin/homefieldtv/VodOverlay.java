package com.gathin.homefieldtv;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.text.TextPaint;
import android.view.View;

import com.gathin.homefieldtv.engine.Catalog;
import com.gathin.homefieldtv.engine.Exec;

/**
 * What the film player draws over the picture (VodActivity), in the Glass look the family asked for ("make the player
 * look like this"): light and minimal, a soft shade only at the foot (VodGlass), the words white.
 *
 * <pre>
 *   the overlay        any key brings it up, a few seconds untouched take it away: the title large and bold at the
 *                      bottom left (an episode's "S1 E3 · Arrival", a film's year, length and kind, small above it); the
 *                      thin bar across under it (white up to where it is, lighter on to what is loaded), the time gone
 *                      under the playhead and the time left ("-1:05:55") at its right end; round buttons at the right
 *                      over the bar: Sources (with several), Subtitles, Audio, Speed and Picture, the remote's filled
 *                      white, its frosted menu over it (VodMenu); under the bar the tabs (Info, Episodes, More Like This,
 *                      Chapters: VodTabs) and at the right the clock and when it ends
 *   the card           a tab chosen: the tabs rise over a frosted card along the foot, the bar and title gone meanwhile
 *   the scrubber       Left and Right on the bar or the plain picture: the bar alone, a white bubble over the playhead
 *                      with where it will go ("1:12:05") and how far ("+2:30"), and over that the picture at the spot
 *                      (320 x 180, rounded: ScrubFrames), or the title's backdrop dimmed with the time over it; it goes
 *                      there by itself once the remote rests (VodActivity.SEEK_REST_MS)
 *   Up next            an episode's end: a frosted card at the right with the next one's picture, "UP NEXT · 8", its
 *                      number and name, "OK plays it now · Back cancels" and the countdown along its foot
 *   Skip Intro         Skip Intro, Skip Recap or Skip Credits (Skipper): a frosted pill at the bottom right, the remote
 *                      on it, above Up next's card when that counts down beside it
 *   a note             a short word at the top (a copy that stopped and the next one playing), gone after a while
 *   what went wrong    in the middle ("It didn't play. OK to try again.")
 * </pre>
 *
 * A frame makes nothing new: its paints and shade are made once (the shade again only for a new height), its words again
 * only when the second (or the minute) they show changes; nothing is drawn again while nothing on it moves.
 */
final class VodOverlay extends View {
    /** Places (design px): the bar's ends and middle, the times' baseline, the title's, the line over it, the buttons. */
    static final float SEEK_X0 = 96f, SEEK_X1 = 1824f, SEEK_Y = 912f, TIME_Y = 962f, TITLE_Y = 868f, KICKER_Y = 800f,
            ICON_CY = 842f, ICON_D = 66f, ICON_STEP = 86f;
    /** The title's size. */
    static final float TITLE_SIZE = 60f;
    /** Where the overlay's words begin: subtitles stay above this while it is up. */
    static final float TOP = 760f;
    /** The scrubber's bubble and the picture over it: their sizes, the gap, its top (subtitles stay above it). */
    static final float BUBBLE_H = 66f, BUBBLE_GAP = 22f, PREVIEW_W = 320f, PREVIEW_H = 180f, PREVIEW_GAP = 14f,
            PREVIEW_TOP = SEEK_Y - BUBBLE_GAP - BUBBLE_H - PREVIEW_GAP - PREVIEW_H;
    /** The skip pill: its right edge's margin, its height and its middle on the plain picture (design px). */
    static final float SKIP_RIGHT = 96f, SKIP_H = 68f, SKIP_CY = 1080f - 84f - SKIP_H / 2f;
    /** Up next's card. */
    static final float NEXT_X = 1184f, NEXT_W = 640f, NEXT_H = 214f, NEXT_FOOT = 1032f, NEXT_PIC_W = 228f;

    private final VodActivity a;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), ring = new Paint(Paint.ANTI_ALIAS_FLAG), track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint titleP = Type.paint(TITLE_SIZE, Type.BOLD, VodGlass.INK), kickerP = Type.paint(24f, Type.SEMIBOLD, VodGlass.INK_SOFT);
    private final TextPaint timeP = Type.clock(25f, Type.SEMIBOLD, VodGlass.INK_SOFT), endsP = Type.clock(24f, Type.MEDIUM, VodGlass.INK_DIM);
    private final TextPaint bubbleT = Type.clock(30f, Type.BOLD, Look07.INK), bubbleS = Type.clock(19f, Type.SEMIBOLD, 0xCC111111);
    private final TextPaint upP = Type.label(Type.LABEL, Look07.AMBER), nextP = Type.paint(26f, Type.SEMIBOLD, Look07.L1);
    private final TextPaint nextSub = Type.paint(20f, Type.REGULAR, 0xD9FFFFFF), hintP = Type.paint(19f, Type.MEDIUM, 0xC7FFFFFF);
    private final TextPaint noteP = Type.paint(22f, Type.MEDIUM, Look07.L1), errorP = Type.paint(32f, Type.MEDIUM, Look07.L1);
    private final TextPaint skipP = Type.paint(26f, Type.SEMIBOLD, 0xFFFFFFFF);
    private final Shaders previews = new Shaders();
    private final Paint previewFill = new Paint(Paint.ANTI_ALIAS_FLAG), previewRing = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint previewTimeP = Type.clock(34f, Type.BOLD, Look07.L1);
    private final RectF r = new RectF();
    private final Path tip = new Path();
    private final TextPaint aiP = Type.paint(17f, Type.EXTRABOLD, 0xFFFFFFFF);
    /** IMAX's mark, white and in the remote's dark ink (each tinted once). */
    private final android.graphics.drawable.Drawable imaxWhite, imaxInk;
    /** The words shown, made again only when what they say changes. */
    private long timeFor = Long.MIN_VALUE, leftFor = Long.MIN_VALUE, endsFor = Long.MIN_VALUE, bubbleFor = Long.MIN_VALUE;
    private String timeW = "", leftW = "", endsW = "", bubbleW = "", bubbleBy = "";
    private int countFor = -1;
    private String countW = "";
    private final Runnable redraw = this::invalidate;

    VodOverlay(Context c, VodActivity a) {
        super(c);
        this.a = a;
        ring.setStyle(Paint.Style.STROKE);
        previewRing.setStyle(Paint.Style.STROKE);
        titleP.setLetterSpacing(-0.015f);
        // A whisper of shadow under the words: the shade does the work (VodGlass.inkOk), this softens the edges.
        for (TextPaint p : new TextPaint[]{titleP, kickerP, timeP, endsP, errorP, previewTimeP}) p.setShadowLayer(Ui.f(4), 0, Ui.f(1), 0x66000000);
        Shadows.prepare(Look07.SH_BUTTON, ICON_D / 2f);
        Shadows.prepare(Look07.SH_CARD, Look07.R_TILE);
        Shadows.prepare(Look07.SH_PANEL, Look07.R_PANEL);
        Shadows.prepare(Look07.SH_PANEL, VodMenu.RADIUS);
        Shadows.prepare(Look07.SH_BUTTON, SKIP_H / 2f);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        imaxWhite = mark(c, 0xF2FFFFFF);
        imaxInk = mark(c, Look07.INK);
    }

    private static android.graphics.drawable.Drawable mark(Context c, int colour) {
        android.graphics.drawable.Drawable d = c.getDrawable(R.drawable.mark_imax);
        if (d == null) return null;
        d = d.mutate();
        d.setTint(colour);
        return d;
    }

    // ---- times in words -------------------------------------------------------------------------------------------------

    /** Pure: "0:05", "12:34", "1:12:05". */
    static String clock(long ms) {
        long s = Math.max(0, ms) / 1000, h = s / 3600, m = (s / 60) % 60, sec = s % 60;
        StringBuilder b = new StringBuilder(9);
        if (h > 0) b.append(h).append(':').append(m < 10 ? "0" : "").append(m);
        else b.append(m);
        b.append(':').append(sec < 10 ? "0" : "").append(sec);
        return b.toString();
    }

    /** Pure: how far a jump goes: "+2:30", "−0:30". */
    static String by(long ms) {
        return (ms >= 0 ? "+" : "−") + clock(Math.abs(ms));
    }

    /** Pure: the time left at the bar's right end: "-1:05:55". */
    static String left(long ms) {
        return "-" + clock(ms);
    }

    // ---- places -------------------------------------------------------------------------------------------------------

    /** The middle of the k-th of n round buttons (design px): right-aligned to the bar's end. */
    static float iconX(int k, int n) {
        return SEEK_X1 - ICON_D / 2f - (n - 1 - k) * ICON_STEP;
    }

    // ---- drawing --------------------------------------------------------------------------------------------------------

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), hh = getHeight();
        boolean again = false;
        String error = a.error();
        // Words only saying it is on its way ("Finding it…"): the ring instead (LoadingRing); real errors as they were.
        if (a.ring != null) a.ring.words(error, a.cover() != null && a.cover().isOpen());
        if (!error.isEmpty() && !LoadingRing.waiting(error)) {
            String m = Ui.fit(error, errorP, Ui.f(1600));
            c.drawText(m, (w - errorP.measureText(m)) / 2f, hh / 2f, errorP);
        }
        boolean over = a.overlayOn(), scrub = !over && a.seekTarget() >= 0 && a.ready();
        VodTabs tabs = a.tabs();
        boolean raised = over && tabs.raised();
        if (over || scrub) a.glass().shade(c, w, hh, scrub ? 0.8f : 1f);
        if (raised) {
            tabs.drawTabs(c, 1f, a.glass(), w, hh);
            again |= tabs.drawCard(c, a.glass(), w, hh);
        } else {
            if (over) drawTitle(c);
            if (over || scrub) drawSeek(c, over);
            if (over) {
                drawButtons(c, w, hh);
                tabs.drawTabs(c, 1f, a.glass(), w, hh);
                drawEnds(c);
            }
        }
        if (a.upNextShowing()) again |= drawUpNext(c, w, hh);
        String skip = a.skipWords();
        if (!skip.isEmpty()) drawSkip(c, w, hh, skip);
        String note = a.note();
        if (!note.isEmpty()) drawNote(c, w, hh, note);
        if (Exec.inline) return;
        if (again && raised) postInvalidateOnAnimation();
        else if (scrub || again) postInvalidateDelayed(100);
        else if (over && !raised && a.playingNow() || !note.isEmpty()) postInvalidateDelayed(500);
    }

    /** The title large at the bottom left, the line over it. */
    private void drawTitle(Canvas c) {
        float x = Ui.f(SEEK_X0), room = Ui.f(SEEK_X1 - SEEK_X0) - Ui.f(ICON_STEP) * a.buttons().length - Ui.f(40f);
        String sub = a.subWords(kickerP, room);
        if (!sub.isEmpty()) c.drawText(sub, x, Ui.f(KICKER_Y), kickerP);
        c.drawText(a.headWords(titleP, room), x - Ui.f(3f), Ui.f(TITLE_Y), titleP);
    }

    /** The bar, the time gone under the playhead and the time left at its end; the bubble while the spot is moved. */
    private void drawSeek(Canvas c, boolean over) {
        long dur = a.duration(), pos = a.position(), target = a.seekTarget();
        boolean known = dur > 0;
        long at = target >= 0 ? target : pos;
        float share = known ? Math.max(0f, Math.min(1f, at / (float) dur)) : 0f;
        float loaded = known ? Math.max(share, Math.min(1f, a.buffered() / (float) dur)) : 0f;
        boolean onLine = target >= 0 || over && a.focusRow() == VodActivity.ROW_SEEK;
        float x0 = Ui.f(SEEK_X0), x1 = Ui.f(SEEK_X1), y = Ui.f(SEEK_Y), bh = Ui.f(onLine ? 10f : 6f), kx = x0 + (x1 - x0) * share;
        r.set(x0, y - bh / 2f, x1, y + bh / 2f);
        track.setColor(0x47FFFFFF);
        c.drawRoundRect(r, bh / 2f, bh / 2f, track);
        if (loaded > share) {
            r.set(kx, y - bh / 2f, x0 + (x1 - x0) * loaded, y + bh / 2f);
            track.setColor(0x38FFFFFF);
            c.drawRoundRect(r, bh / 2f, bh / 2f, track);
        }
        r.set(x0, y - bh / 2f, Math.max(x0 + bh, kx), y + bh / 2f);
        track.setColor(0xFFFFFFFF);
        c.drawRoundRect(r, bh / 2f, bh / 2f, track);
        // The playhead: a fine upright line, as the family's picture has it.
        float th = Ui.f(onLine ? 30f : 22f), tw = Math.max(2f, Ui.f(3f));
        r.set(kx - tw / 2f, y - th / 2f, kx + tw / 2f, y + th / 2f);
        c.drawRoundRect(r, tw / 2f, tw / 2f, track);
        if (target >= 0) bubble(c, kx, at, pos);
        long sec = at / 1000;
        if (sec != timeFor) {
            timeFor = sec;
            timeW = clock(at);
        }
        long leftSec = known ? (dur - at) / 1000 : -1;
        if (leftSec != leftFor) {
            leftFor = leftSec;
            leftW = known ? left(dur - at) : "";
        }
        float base = Ui.f(TIME_Y), lw = timeP.measureText(leftW);
        if (!leftW.isEmpty()) c.drawText(leftW, x1 - lw, base, timeP);
        float ew = timeP.measureText(timeW);
        float tx = Math.max(x0, Math.min(x1 - lw - Ui.f(28f) - ew, kx - ew / 2f));
        c.drawText(timeW, tx, base, timeP);
    }

    /** The clock and when it ends, at the right of the tabs' line (made again each minute, or as the speed changes). */
    private void drawEnds(Canvas c) {
        long dur = a.duration();
        if (dur <= 0) return;
        long now = System.currentTimeMillis(), at = a.seekTarget() >= 0 ? a.seekTarget() : a.position();
        long ends = now + (long) ((dur - at) / Math.max(0.25f, a.speed()));
        long key = ends / 60_000L * 2 + (now / 60_000L) % 2;
        if (key != endsFor) {
            endsFor = key;
            endsW = Ui.clock(now) + "   ·   Ends " + Ui.clock(ends);
        }
        c.drawText(endsW, Ui.f(SEEK_X1) - endsP.measureText(endsW), Ui.f(VodTabs.TABS_DOWN), endsP);
    }

    /** Over the playhead the white bubble: where it will go and how far; over that the picture at the spot. */
    private void bubble(Canvas c, float kx, long at, long pos) {
        float x0 = Ui.f(SEEK_X0), x1 = Ui.f(SEEK_X1), y = Ui.f(SEEK_Y);
        fill.setColor(Look07.L1);
        long sec = at / 1000;
        if (sec != bubbleFor) {
            bubbleFor = sec;
            bubbleW = clock(at);
            bubbleBy = by(at - pos);
        }
        float tw = Math.max(bubbleT.measureText(bubbleW), bubbleS.measureText(bubbleBy)) + Ui.f(40f);
        float bh = Ui.f(BUBBLE_H), by = y - Ui.f(BUBBLE_GAP) - bh;
        preview(c, kx, by - Ui.f(PREVIEW_GAP), at);
        float bx = Math.max(x0 - Ui.f(20f), Math.min(x1 + Ui.f(20f) - tw, kx - tw / 2f));
        r.set(bx, by, bx + tw, by + bh);
        Shadows.draw(c, r, Ui.f(18f), Look07.SH_BUTTON, 1f);
        c.drawRoundRect(r, Ui.f(18f), Ui.f(18f), fill);
        tip.reset();
        tip.moveTo(kx - Ui.f(10f), by + bh - 1f);
        tip.lineTo(kx + Ui.f(10f), by + bh - 1f);
        tip.lineTo(kx, by + bh + Ui.f(10f));
        tip.close();
        c.drawPath(tip, fill);
        c.drawText(bubbleW, r.centerX() - bubbleT.measureText(bubbleW) / 2f, by + Ui.f(33f), bubbleT);
        c.drawText(bubbleBy, r.centerX() - bubbleS.measureText(bubbleBy) / 2f, by + Ui.f(56f), bubbleS);
    }

    /**
     * The scrubber's picture, its foot at bottom over the playhead at kx: 320 x 180 rounded, a hairline, the card's
     * shadow, the frame at the spot (ScrubFrames); with none of it, the title's backdrop dimmed with the time over it.
     */
    private void preview(Canvas c, float kx, float bottom, long at) {
        float w = Ui.f(PREVIEW_W), hh = Ui.f(PREVIEW_H), rad = Ui.f(Look07.R_TILE);
        float x = Math.max(Ui.f(SEEK_X0 - 20f), Math.min(Ui.f(SEEK_X1 + 20f) - w, kx - w / 2f)), top = bottom - hh;
        r.set(x, top, x + w, bottom);
        Shadows.draw(c, r, rad, Look07.SH_CARD, 1f);
        previewFill.setColor(Look07.CARD_FRAME);
        c.drawRoundRect(r, rad, rad, previewFill);
        Bitmap frame = a.scrubFrame(at);
        boolean exact = frame != null;
        if (frame == null) {
            String url = a.scrubBackdrop();
            frame = url.isEmpty() ? null : Pics.get(url, Math.round(w), Math.round(hh), Pics.CROP, redraw);
        }
        if (frame != null) {
            Paint p = previews.paint(frame, w, hh, 0f);
            c.save();
            c.translate(x, top);
            c.drawRoundRect(0, 0, w, hh, rad, rad, p);
            c.restore();
        }
        if (!exact) {
            // No picture of the spot: the backdrop dimmed, the time over it.
            previewFill.setColor(0x99000000);
            c.drawRoundRect(r, rad, rad, previewFill);
            String t = bubbleW;
            c.drawText(t, r.centerX() - previewTimeP.measureText(t) / 2f, Type.centred(previewTimeP, r.centerY()), previewTimeP);
        }
        previewRing.setColor(0x40FFFFFF);
        float sw = Math.max(1f, Ui.f(1.5f));
        previewRing.setStrokeWidth(sw);
        c.drawRoundRect(r.left + sw / 2f, r.top + sw / 2f, r.right - sw / 2f, r.bottom - sw / 2f, rad, rad, previewRing);
    }

    /** The round buttons over the bar's right end: the remote's filled white with dark ink; its menu over it. */
    private void drawButtons(Canvas c, int sw, int sh) {
        int[] items = a.buttons();
        boolean row = a.focusRow() == VodActivity.ROW_BUTTONS;
        float cy = Ui.f(ICON_CY), d = Ui.f(ICON_D);
        for (int k = 0; k < items.length; k++) {
            boolean lit = row && a.focusItem() == k;
            float cx = Ui.f(iconX(k, items.length));
            if (lit) {
                r.set(cx - d / 2f, cy - d / 2f, cx + d / 2f, cy + d / 2f);
                Shadows.draw(c, r, d / 2f, Look07.SH_BUTTON, 1f);
                fill.setColor(Look07.FOCUS_FILL);
                c.drawCircle(cx, cy, d / 2f, fill);
            }
            int ink = lit ? Look07.INK : 0xF2FFFFFF, b = items[k];
            if (b == VodActivity.B_IMAX) imaxMark(c, cx, cy, lit);
            else if (b == VodActivity.B_ENHANCE) enhanceMark(c, cx, cy, ink);
            else RoundButton.glyph(c, VodActivity.buttonIcon(b), cx, cy, Ui.f(34f), ink);
            // On (IMAX, Enhance): a filled dot at its shoulder.
            if (a.buttonOn(b)) {
                fill.setColor(lit ? Look07.INK : 0xFFFFFFFF);
                c.drawCircle(cx + d * 0.36f, cy - d * 0.36f, Ui.f(6f), fill);
            }
        }
        VodMenu menu = a.menu();
        if (row && menu.showing() && a.focusItem() < items.length) {
            float cx = Ui.f(iconX(a.focusItem(), items.length));
            float right = Math.min(Ui.f(SEEK_X1), cx + Ui.f(VodMenu.W) / 2f);
            menu.draw(c, a.glass(), right, cy - d / 2f - Ui.f(VodMenu.GAP), sw, sh);
        }
    }

    /** IMAX's button: the word drawn as its mark (res/drawable/mark_imax), white, or dark on the remote's white. */
    private void imaxMark(Canvas c, float cx, float cy, boolean lit) {
        android.graphics.drawable.Drawable m = lit ? imaxInk : imaxWhite;
        if (m == null) return;
        float w = Ui.f(44f), h = w / 4f;
        m.setBounds(Math.round(cx - w / 2f), Math.round(cy - h / 2f), Math.round(cx + w / 2f), Math.round(cy + h / 2f));
        m.draw(c);
    }

    /** Enhance's button: a four-pointed sparkle and "AI". */
    private void enhanceMark(Canvas c, float cx, float cy, int ink) {
        float s = Ui.f(11f), sx = cx - Ui.f(9f), sy = cy - Ui.f(1f);
        tip.reset();
        tip.moveTo(sx, sy - s);
        tip.quadTo(sx, sy, sx + s * 0.8f, sy);
        tip.quadTo(sx, sy, sx, sy + s);
        tip.quadTo(sx, sy, sx - s * 0.8f, sy);
        tip.quadTo(sx, sy, sx, sy - s);
        tip.close();
        fill.setColor(ink);
        c.drawPath(tip, fill);
        c.drawCircle(sx + s * 0.95f, sy - s * 0.85f, Ui.f(2.2f), fill);
        aiP.setColor(ink);
        c.drawText("AI", cx + Ui.f(1f), Type.centred(aiP, cy), aiP);
    }

    /** Up next's card; true while its countdown runs (draw again soon). */
    private boolean drawUpNext(Canvas c, int sw, int sh) {
        Catalog.Episode next = a.upNextEpisode();
        if (next == null) return false;
        float x = Ui.f(NEXT_X), y = Ui.f(NEXT_FOOT - NEXT_H), w = Ui.f(NEXT_W), h = Ui.f(NEXT_H);
        r.set(x, y, x + w, y + h);
        Shadows.draw(c, r, Ui.f(Look07.R_PANEL), Look07.SH_PANEL, 1f);
        a.glass().panel(c, r, Ui.f(Look07.R_PANEL), sw, sh, 1f);
        // Its picture at the left, 16:9.
        float pad = Ui.f(22f), pw = Ui.f(NEXT_PIC_W), ph = pw * 9f / 16f, px = x + pad, py = y + pad;
        String url = a.upNextPicture();
        Bitmap b = url.isEmpty() ? null : Pics.get(url, Math.round(pw), Math.round(ph), Pics.CROP, redraw);
        r.set(px, py, px + pw, py + ph);
        fill.setColor(0x33FFFFFF);
        c.drawRoundRect(r, Ui.f(14f), Ui.f(14f), fill);
        if (b != null) {
            Paint p = previews.paint(b, pw, ph, 0f);
            c.save();
            c.translate(px, py);
            c.drawRoundRect(0, 0, pw, ph, Ui.f(14f), Ui.f(14f), p);
            c.restore();
        }
        float tx = px + pw + Ui.f(22f), room = x + w - pad - tx;
        int left = a.upNextSeconds();
        if (left != countFor) {
            countFor = left;
            countW = left >= 0 ? "UP NEXT  ·  " + left : "UP NEXT";
        }
        c.drawText(countW, tx, py + Ui.f(20f), upP);
        c.drawText(a.upNextTitle(nextP, room), tx, py + Ui.f(58f), nextP);
        String sub = a.upNextSub(nextSub, room);
        if (!sub.isEmpty()) c.drawText(sub, tx, py + Ui.f(90f), nextSub);
        String hint = left >= 0 ? "OK plays it now  ·  Back cancels" : "OK plays it  ·  Back goes back";
        c.drawText(Ui.fit(hint, hintP, w - pad * 2), px, y + h - Ui.f(38f), hintP);
        float share = a.upNextShare();
        if (share >= 0f) Pills.progress(c, px, y + h - Ui.f(18f), w - pad * 2, share);
        return left >= 0;
    }

    /**
     * Skip Intro, Skip Recap or Skip Credits: a frosted pill with a bright rim (the remote is on it) at the bottom right,
     * above Up next's card when that shows beside it.
     */
    private void drawSkip(Canvas c, int w, int sh, String words) {
        float right = w - Ui.f(SKIP_RIGHT), h = Ui.f(SKIP_H);
        float cy = Ui.f(a.upNextShowing() ? NEXT_FOOT - NEXT_H - 24f - SKIP_H / 2f : SKIP_CY);
        float tw = skipP.measureText(words), gw = Ui.f(30f), pw = tw + gw + Ui.f(40f) * 2f - Ui.f(8f);
        r.set(right - pw, cy - h / 2f, right, cy + h / 2f);
        Shadows.draw(c, r, h / 2f, Look07.SH_BUTTON, 1f);
        a.glass().panel(c, r, h / 2f, w, sh, 1f);
        ring.setColor(0xD9FFFFFF);
        float sw = Math.max(1.5f, Ui.f(2.5f));
        ring.setStrokeWidth(sw);
        c.drawRoundRect(r.left + sw / 2f, r.top + sw / 2f, r.right - sw / 2f, r.bottom - sw / 2f, h / 2f, h / 2f, ring);
        float tx = r.left + Ui.f(40f);
        c.drawText(words, tx, Type.centred(skipP, cy), skipP);
        RoundButton.glyph(c, Dark.SKIP_NEXT, tx + tw + Ui.f(10f) + gw / 2f, cy, Ui.f(26f), 0xFFFFFFFF);
    }

    /** A short word at the top, on glass. */
    private void drawNote(Canvas c, int w, int sh, String note) {
        String n = Ui.fit(note, noteP, Ui.f(1400));
        float tw = noteP.measureText(n) + Ui.f(56f), hh = Ui.f(60f), x = (w - tw) / 2f, y = Ui.f(44f);
        r.set(x, y, x + tw, y + hh);
        a.glass().panel(c, r, hh / 2f, w, sh, 1f);
        c.drawText(n, x + Ui.f(28f), Type.centred(noteP, r.centerY()), noteP);
    }
}
