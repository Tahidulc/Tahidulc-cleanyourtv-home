package com.gathin.homefieldtv;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;
import android.view.animation.AnimationUtils;

import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.Guide;
import com.gathin.homefieldtv.engine.LogoPack;

/**
 * The picture of what a panel is about, behind its words, as the family asked for the guide's details and the player's
 * info card: the programme's own picture (ProgrammePictures: the guide's own, Sky's, TMDB's, a game's crests, its kind's,
 * else the channel's own; placed by PicPlace, the whole picture seen, never zoomed in), else the channel's logo on a
 * deep ground tinted by its own colour with a soft glow of it (Pics.LOGO_ART). Either is
 * read off the main thread, at the size it is drawn (or a share of it), darkened a little, its left part and its foot
 * already faded to nothing and its right-hand corners rounded (Pics.ART), so it sinks into the panel's own colour and the
 * words over it stay readable; drawing it is one picture (two while they cross).
 *
 * <p>Moving to another programme or channel cross-fades to its picture in FADE_MS. Pictures queue rather than cut in:
 * a new one waits for the one fading in to finish (only the newest waits), so a held key cross-fades smoothly from
 * picture to picture and never pops. While a programme's picture is still to come, the channel's stand-in shows if it
 * is ready, the last picture stays for another programme on the same channel, and another channel's panel is left
 * plain rather than showing the wrong picture.
 *
 * <p>Calm (the guide's panel: restFor): a press on its own changes the picture at once, as above,
 * but in a run of presses no new picture is brought in for the programmes passed; what is there for another channel
 * fades out from where it is (never one picture after another), and the picture of where the remote rests comes in
 * once it has rested. Its fades are eased in and out over CALM_FADE_MS.
 *
 * <pre>
 *   PanelArt art = new PanelArt(view, 840f, 360f, 0.75f);   its box (design pixels) and the share it is read at
 *   art.show(channel, schedule, i, settled)                  what the panel is about; settled: the remote has rested, so
 *                                                            its picture may be asked for (else only what is known)
 *   art.prefetch(channel, schedule, i)                       a programme it may be about next, read ahead
 *   if (art.draw(canvas, x, y)) postInvalidateOnAnimation(); in the owner's onDraw (screen pixels); true while fading
 * </pre>
 */
final class PanelArt {
    static final long FADE_MS = 200, CALM_FADE_MS = 300;
    /**
     * Calm: the rest the remote takes before a new picture comes in, after a press on its own; after a run of presses
     * (each within RUN_GAP_MS of the one before), a quarter longer than the run's own pace, up to RUN_REST_MS (restFor).
     */
    static final long REST_MS = 280, RUN_GAP_MS = 600, RUN_REST_MS = 450;

    /** Pure: the rest after a move that came gap ms after the one before (calm). */
    static long restFor(long gap) {
        if (gap >= RUN_GAP_MS || gap < 0) return REST_MS;
        return Math.max(REST_MS, Math.min(RUN_REST_MS, gap + gap / 4));
    }

    /** Pure: the calm fades' curve, eased in and out (0 to 1). */
    static float inOut(float x) {
        float t = Math.max(0f, Math.min(1f, x));
        if (t < 0.5f) return 4f * t * t * t;
        float u = 1f - t;
        return 1f - 4f * u * u * u;
    }

    private final View owner;
    private final Runnable redraw;
    /** Its box (design pixels), and the size it is read at (screen pixels). */
    final float w, h;
    final int pw, ph;
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF dst = new RectF();
    /** What it is about: the channel, and its programme's picture (its address; "" none; null: not known yet). */
    private Channel channel;
    private String pic = "";
    /** The pictures: the one fully in, the one fading in since inAt (null: fading to nothing), the one waiting its turn. */
    private Bitmap base, incoming, next;
    private String baseFor = "", incomingFor = "", nextFor = "";
    private boolean fading, queued;
    private long inAt;
    /** The programme last shown, asked again when its picture is known. */
    private Guide.Schedule askedS;
    private int askedI = -1;
    private final Runnable known = this::known;
    /** decide()'s answer: the picture to show (null: none), or keep what is shown. */
    private Bitmap want;
    private boolean keep;
    /**
     * How the programme's picture is read (Pics.ART as it came; the 07 panel's Pics.PANEL: at its own shape, fitted round
     * its faces, its left edge faded to nothing, no darkening), and whether the channel's logo stands in for a programme
     * with no picture (07's panel: no, its words then take the room).
     */
    int mode = Pics.ART;
    boolean standIn = true;
    /** Calm (the guide's panel): held through a run of presses, its fades eased in and out (see the class note). */
    boolean calm;
    /** Calm: the programme last moved to (its channel and start), when, and the gap before that move. */
    private Channel movedCh;
    private long movedStart = Long.MIN_VALUE, movedAt = -100_000L, moveGap = Long.MAX_VALUE;
    /** Calm: the whole picture going (true) from where it was (goneFrom, since goneAt), or coming back. */
    private boolean goneTo;
    private float goneFrom;
    private long goneAt;
    /** Calm: a redraw once the remote has rested. */
    private final Runnable restCheck;
    /** Tests: how many pictures have begun to fade in. */
    int brought;

    PanelArt(View owner, float w, float h, float read) {
        this.owner = owner;
        this.redraw = owner::invalidate;
        this.restCheck = owner::invalidate;
        this.w = w;
        this.h = h;
        this.pw = Math.max(1, Ui.px(w * read));
        this.ph = Math.max(1, Ui.px(h * read));
    }

    /**
     * What the panel is about now: programme i of channel ch's schedule s (i -1: none), or no channel at all. settled:
     * the remote has rested on it, so its picture is asked for when it isn't known yet (previews and tests only use
     * what is known: nothing is fetched there).
     */
    void show(Channel ch, Guide.Schedule s, int i, boolean settled) {
        show(ch, s, i, settled, true);
    }

    /** As show(), drawing again only when redraw says (not from inside the owner's own drawing). */
    void show(Channel ch, Guide.Schedule s, int i, boolean settled, boolean redraw) {
        if (Motion.light()) {
            // Light: no picture behind the panel's words (its own colour; the words take the room).
            channel = ch;
            askedS = s;
            askedI = i;
            pic = "";
            if (redraw) owner.invalidate();
            return;
        }
        if (calm) {
            long start = ch == null || s == null || i < 0 || i >= s.start.length ? Long.MIN_VALUE : s.start[i];
            if (ch != movedCh || start != movedStart) {
                // A move: how long since the last one tells a run of presses from a press on its own.
                long now = AnimationUtils.currentAnimationTimeMillis();
                moveGap = now - movedAt;
                movedAt = now;
                movedCh = ch;
                movedStart = start;
                if (!Exec.inline) {
                    owner.removeCallbacks(restCheck);
                    owner.postDelayed(restCheck, restFor(moveGap) + 8);
                }
            }
        }
        channel = ch;
        askedS = s;
        askedI = i;
        if (ch == null || s == null || i < 0 || i >= s.start.length) pic = "";
        else if (settled && !Exec.inline) pic = ProgrammePictures.get(owner.getContext(), ch, s, i, known);
        else pic = ProgrammePictures.peek(ch, s, i);
        if (redraw) owner.invalidate();
    }

    /** A programme's picture became known: the one shown now, if it still is. */
    private void known() {
        if (channel == null || askedS == null || askedI < 0 || askedI >= askedS.start.length) return;
        pic = ProgrammePictures.peek(channel, askedS, askedI);
        owner.invalidate();
    }

    /**
     * A programme the panel may be about next (the one after, the channel below): its picture's address asked for and
     * the picture read, and its channel's stand-in, after everything on screen, and kept; nothing is drawn.
     */
    void prefetch(Channel ch, Guide.Schedule s, int i) {
        if (ch == null || Exec.inline || Motion.light()) return;
        String logoUrl = LogoPack.url(ch);
        if (standIn && !logoUrl.isEmpty()) Pics.prefetch(logoUrl, pw, ph, Pics.LOGO_ART);
        if (s == null || i < 0 || i >= s.start.length) return;
        String u = ProgrammePictures.get(owner.getContext(), ch, s, i, () -> {
            String got = ProgrammePictures.peek(ch, s, i);
            if (got != null && !got.isEmpty()) Pics.prefetch(got, pw, ph, mode);
        });
        if (u != null && !u.isEmpty()) Pics.prefetch(u, pw, ph, mode);
    }

    /** The programme shown is known to have no picture (Sky has none, or it could not be read): its words take the room. */
    boolean none() {
        return Motion.light() || channel == null || pic != null && (pic.isEmpty() || Pics.failed(pic));
    }

    /** What it should show now (want, or keep what is shown); the pictures it needs asked for. */
    private void decide() {
        keep = false;
        want = null;
        if (channel == null) return;
        boolean coming = pic == null || !pic.isEmpty() && !Pics.failed(pic);
        if (pic != null && !pic.isEmpty() && !Pics.failed(pic)) {
            Bitmap b = Pics.get(pic, pw, ph, mode, redraw);
            if (b != null) {
                want = b;
                return;
            }
        }
        boolean same = channel.key.equals(newestFor());
        if (!standIn) {
            // No stand-in: nothing for a programme with no picture; the last picture stays while this one's comes.
            keep = coming && same;
            return;
        }
        String logo = LogoPack.url(channel);
        if (!logo.isEmpty() && !Pics.failed(logo)) {
            // The channel's stand-in: asked for at once when the programme has no picture, else read ahead quietly.
            Bitmap l;
            if (coming) {
                l = Pics.cached(logo, pw, ph, Pics.LOGO_ART);
                if (l == null) Pics.prefetch(logo, pw, ph, Pics.LOGO_ART);
            } else {
                l = Pics.get(logo, pw, ph, Pics.LOGO_ART, redraw);
            }
            if (l != null) {
                want = l;
                return;
            }
            if (!coming) {
                keep = same;
                return;
            }
        }
        // Still to come: the last picture stays for another of this channel's programmes, never for another channel.
        keep = coming && same;
    }

    private String newestFor() {
        return queued ? nextFor : fading ? incomingFor : baseFor;
    }

    /** The picture to show offered: it fades in now, or after the one fading in (only the newest waits). */
    private void offer(Bitmap b, String forKey, long now) {
        Bitmap newest = queued ? next : fading ? incoming : base;
        if (b == newest && (b == null || forKey.equals(newestFor()))) return;
        if (!fading) {
            if (b == base && b != null) {
                baseFor = forKey;
                return;
            }
            incoming = b;
            incomingFor = forKey;
            fading = true;
            inAt = now;
            if (b != null) brought++;
        } else {
            next = b;
            nextFor = forKey;
            queued = true;
        }
    }

    /** Whether a cross-fade is going on (the owner draws again next frame). */
    boolean busy() {
        return fading || goneTo || goneFrom > 0f;
    }

    /** Calm: whether the remote is in a run of presses and hasn't rested yet (nothing new is brought in). */
    boolean running(long now) {
        return calm && !Exec.inline && moveGap < RUN_GAP_MS && now - movedAt < restFor(moveGap);
    }

    /** Calm: whether anything drawn (or waiting) is another channel's than the one the remote is on. */
    private boolean another() {
        String k = channel == null ? "" : channel.key;
        return base != null && !baseFor.equals(k) || fading && incoming != null && !incomingFor.equals(k)
                || queued && next != null && !nextFor.equals(k);
    }

    /** Calm: how far the whole picture has gone (0 there, 1 gone) at now; once gone, everything let go. */
    private float gone(long now) {
        if (!goneTo && goneFrom <= 0f) return 0f;
        float p = Exec.inline ? 1f : inOut((now - goneAt) / (float) CALM_FADE_MS);
        float g = goneFrom + ((goneTo ? 1f : 0f) - goneFrom) * p;
        if (p >= 1f) {
            if (goneTo) {
                base = incoming = next = null;
                baseFor = incomingFor = nextFor = "";
                fading = queued = false;
            }
            goneTo = false;
            goneFrom = 0f;
            return 0f;
        }
        return g;
    }

    /** Calm: the whole picture sent away (or back) from where it is now. */
    private void go(boolean away, long now) {
        if (goneTo == away) return;
        goneFrom = gone(now);
        goneTo = away;
        goneAt = now;
    }

    /**
     * Draws the panel's picture with its box's top left at (x, y) (screen pixels): the one fully in, and the one fading
     * in over it. True while a cross-fade goes on (the owner draws again next frame).
     */
    boolean draw(Canvas c, float x, float y) {
        if (Motion.light()) return false;
        long now = Exec.inline ? 0 : AnimationUtils.currentAnimationTimeMillis();
        boolean going = goneTo;
        if (running(now)) {
            // A run of presses: nothing new read or brought in; another channel's picture goes, from where it is.
            if (another()) go(true, now);
        } else {
            decide();
            if (goneTo) {
                // Rested while it was going: back again if it is this one's after all, else the new one once it has gone.
                String key = channel == null ? "" : channel.key;
                if (want != null && (want == base && baseFor.equals(key) || want == incoming && incomingFor.equals(key))) go(false, now);
            } else if (!keep) {
                offer(want, channel == null ? "" : channel.key, now);
            }
        }
        float g = calm ? gone(now) : 0f;
        // Gone this frame: another frame, for the picture of where the remote rests to come in.
        boolean again = going && !goneTo;
        long len = calm ? CALM_FADE_MS : FADE_MS;
        float k = !fading || Exec.inline ? 1f : (now - inAt) / (float) len;
        if (fading && k >= 1f) {
            base = incoming;
            baseFor = incomingFor;
            incoming = null;
            incomingFor = "";
            fading = false;
            if (queued) {
                queued = false;
                Bitmap n = next;
                String f = nextFor;
                next = null;
                nextFor = "";
                if (n != base) {
                    incoming = n;
                    incomingFor = f;
                    fading = true;
                    inAt = now;
                    if (n != null) brought++;
                    k = Exec.inline ? 1f : 0f;
                }
                if (Exec.inline && fading) {
                    base = incoming;
                    baseFor = incomingFor;
                    incoming = null;
                    fading = false;
                }
            }
        }
        dst.set(x, y, x + Ui.f(w), y + Ui.f(h));
        float in = fading ? calm ? inOut(k) : Fade.ease(k) : 1f;
        // (Calm: the whole picture going as it is, base and incoming alike, so nothing jumps.)
        float there = 1f - g;
        if (base != null) {
            paint.setAlpha(Math.round(255 * there * (fading && incoming == null ? 1f - in : 1f)));
            c.drawBitmap(base, null, dst, paint);
        }
        if (fading && incoming != null) {
            paint.setAlpha(Math.round(255 * there * in));
            c.drawBitmap(incoming, null, dst, paint);
        }
        paint.setAlpha(255);
        return fading || goneTo || goneFrom > 0f || again;
    }
}
