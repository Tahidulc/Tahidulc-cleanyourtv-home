package com.gathin.tvhomephone.sports;

import android.animation.Keyframe;
import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.gathin.tvhomephone.R;
import com.gathin.tvhomephone.glass.Motion;
import com.gathin.tvhomephone.home.Type;

import java.util.HashMap;
import java.util.Map;

/**
 * P4, the goal burst (the PhoneGoal mock-up), on the game cards (Home's, Sports' featured game) and the scores box
 * (ScoreBug): as a poll brings a goal in, the card shakes briefly, the old score slides up and out while the new one
 * pops in gold (#f4c23d) to 1.25 and settles, ten dots in the clubs' colours fly out from it and fade, a GOAL bar with
 * the scorer and the minute comes in under the card for a few seconds, and the phone gives a light tick. Only for a
 * game whose goals the family wants: the Goals alerts on (Kinds) and the game not muted (Mute game). Only transforms
 * and alpha move; the dots are one drawable over the card, drawn from a fraction, nothing made per frame. With Remove
 * animations on, the new score is simply gold and the bar simply there, then gone.
 */
public final class GoalBurst {
    private GoalBurst() {}

    public static final int GOLD = 0xFFF4C23D, INK = 0xFF111111;
    /** From the mock-up's 4 s loop: the shake 25 to 37 %, the scores 25 to 45 %, the dots 26 to 55 %, the bar 30 to 44 %. */
    static final long SHAKE_MS = Motion.ms(0.48f), OLD_MS = Motion.ms(0.4f), NEW_MS = Motion.ms(0.8f), DOTS_MS = Motion.ms(1.16f),
            BAR_IN_MS = Motion.ms(0.56f), BAR_STAY_MS = 3500, BAR_OUT_MS = Motion.ms(0.4f);
    static final int DOTS = 10;
    static final float NEW_SCALE = 1.25f;

    /** What each kind of card last showed of each game (by ESPN's id), to see a goal come in. */
    public static final Memory CARDS = new Memory(), FEATURED = new Memory();

    /** The scores games were last shown with. */
    public static final class Memory {
        private final Map<String, int[]> seen = new HashMap<>();
        /** The score before the last call to scored, for its game. */
        public int beforeHome, beforeAway;

        /** Which side scored since this game was last shown (0 none or first seen, 1 home, 2 away); remembers now. */
        public synchronized int scored(String id, int home, int away) {
            if (id == null) return 0;
            int[] was = seen.put(id, new int[]{home, away});
            if (was == null) {
                beforeHome = home;
                beforeAway = away;
                return 0;
            }
            beforeHome = was[0];
            beforeAway = was[1];
            return side(was[0], was[1], home, away);
        }
    }

    /** Pure: which side's score went up (1 home, 2 away; both: the away side, as ESPN lists the later last); 0 none. */
    static int side(int oldHome, int oldAway, int home, int away) {
        if (away > oldAway) return 2;
        if (home > oldHome) return 1;
        return 0;
    }

    /** Whether the family wants this game's goals: Goals on (Settings, alerts) and the game not muted. */
    public static boolean wanted(Context c, Game g) {
        return g != null && Kinds.on(c, "goal") && (g.id == null || !MuteReceiver.muted(c, g.id));
    }

    /** Pure: the bar's words, "GOAL · R. Mendes 67′" (the latest goal of the side that scored), "GOAL · Northgate" without. */
    static String barWords(Context c, Game g, int side) {
        String which = side == 2 ? "away" : "home";
        for (int i = g.goals.size() - 1; i >= 0; i--) {
            String[] x = g.goals.get(i);
            if (x.length > 3 && which.equals(x[3]) && x[1] != null && !x[1].isEmpty()) {
                return c.getString(R.string.hf_goal_bar, x[1], x[2] == null ? "" : x[2].replace('\'', '′')).trim();
            }
        }
        String club = side == 2 ? g.awayName : g.homeName;
        return c.getString(R.string.hf_goal_bar_plain, club == null ? "" : club);
    }

    /** Pure: a club's colour from ESPN's "1b458f", else the given one. */
    static int colour(String hex, int fallback) {
        if (hex == null || hex.length() != 6) return fallback;
        try {
            return 0xFF000000 | Integer.parseInt(hex, 16);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    /** What to play it on. */
    public static final class Spec {
        /** The card that shakes; the score in it; the dots' view (the card, or its parent so they fly past its edges). */
        public View card, dotsOver;
        public TextView score;
        public CharSequence oldScore;
        /** Where the GOAL bar goes, with its place there; null for none. */
        public ViewGroup barParent;
        public ViewGroup.LayoutParams barPlace;
    }

    /** What is under way on a card (to finish it at once, or for the tests). */
    public static final class Running {
        public TextView bar;
        public TextView ghost;
        public Dots dots;
        public int restColour;
    }

    /** Plays it: the shake, the scores, the dots, the bar and the tick. Returns what it put up. */
    public static Running play(Context c, Game g, int side, Spec s) {
        Running r = new Running();
        float d = c.getResources().getDisplayMetrics().density;
        boolean reduced = Motion.reduced(c);
        TextView score = s.score;
        r.restColour = score.getCurrentTextColor();
        score.setTextColor(GOLD);
        if (s.card != null) s.card.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        if (s.barParent != null) r.bar = bar(c, g, side, s, reduced);
        Runnable rest = () -> score.setTextColor(r.restColour);
        if (reduced) {
            score.postDelayed(rest, BAR_STAY_MS);
            return r;
        }
        score.postDelayed(rest, BAR_IN_MS + BAR_STAY_MS);
        if (s.card != null) {
            ObjectAnimator shake = ObjectAnimator.ofFloat(s.card, View.TRANSLATION_X, 0f, -6 * d, 6 * d, -4 * d, 0f);
            shake.setDuration(SHAKE_MS);
            shake.setInterpolator(Motion.EASE_OUT);
            shake.start();
        }
        // The old score up and out, from the card's overlay (it is drawn, not laid out).
        if (s.oldScore != null && score.getParent() instanceof ViewGroup && score.getWidth() > 0) {
            ViewGroup host = (ViewGroup) score.getParent();
            TextView ghost = new TextView(c);
            ghost.setText(s.oldScore);
            ghost.setTypeface(score.getTypeface());
            ghost.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, score.getTextSize());
            ghost.setTextColor(r.restColour);
            ghost.setGravity(score.getGravity());
            ghost.setIncludeFontPadding(score.getIncludeFontPadding());
            ghost.setLetterSpacing(score.getLetterSpacing());
            ghost.measure(View.MeasureSpec.makeMeasureSpec(score.getWidth(), View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(score.getHeight(), View.MeasureSpec.EXACTLY));
            ghost.layout(score.getLeft(), score.getTop(), score.getRight(), score.getBottom());
            host.getOverlay().add(ghost);
            r.ghost = ghost;
            ghost.animate().translationY(-40 * d).alpha(0f).setDuration(OLD_MS).setInterpolator(Motion.OUT)
                    .withEndAction(() -> host.getOverlay().remove(ghost)).start();
        }
        // The new one pops in: up from below, past to 1.25, settling.
        PropertyValuesHolder ty = PropertyValuesHolder.ofKeyframe(View.TRANSLATION_Y, Keyframe.ofFloat(0f, 40 * d),
                Keyframe.ofFloat(0.5f, -6 * d), Keyframe.ofFloat(1f, 0f));
        PropertyValuesHolder sx = PropertyValuesHolder.ofKeyframe(View.SCALE_X, Keyframe.ofFloat(0f, 1f),
                Keyframe.ofFloat(0.5f, NEW_SCALE), Keyframe.ofFloat(1f, 1f));
        PropertyValuesHolder sy = PropertyValuesHolder.ofKeyframe(View.SCALE_Y, Keyframe.ofFloat(0f, 1f),
                Keyframe.ofFloat(0.5f, NEW_SCALE), Keyframe.ofFloat(1f, 1f));
        PropertyValuesHolder al = PropertyValuesHolder.ofKeyframe(View.ALPHA, Keyframe.ofFloat(0f, 0f),
                Keyframe.ofFloat(0.5f, 1f), Keyframe.ofFloat(1f, 1f));
        ObjectAnimator pop = ObjectAnimator.ofPropertyValuesHolder(score, ty, sx, sy, al);
        pop.setDuration(NEW_MS);
        pop.setInterpolator(Motion.POP);
        pop.start();
        // The burst, from the score's middle.
        View over = s.dotsOver != null ? s.dotsOver : s.card;
        if (over instanceof ViewGroup && over.getWidth() > 0) {
            ViewGroup og = (ViewGroup) over;
            Rect at = new Rect(0, 0, score.getWidth(), score.getHeight());
            try {
                og.offsetDescendantRectToMyCoords(score, at);
            } catch (IllegalArgumentException e) {
                at.set(0, 0, og.getWidth(), og.getHeight());
            }
            Dots dots = new Dots(colour(g.homeColor, 0xFF1F6FD8), colour(g.awayColor, 0xFFB8302A), 5 * d, 64 * d);
            dots.setBounds(0, 0, og.getWidth(), og.getHeight());
            dots.centre(at.exactCenterX(), at.exactCenterY());
            og.getOverlay().add(dots);
            r.dots = dots;
            ValueAnimator fly = ValueAnimator.ofFloat(0f, 1f);
            fly.setDuration(DOTS_MS);
            fly.setInterpolator(Motion.EASE_OUT);
            fly.addUpdateListener(a -> dots.at(a.getAnimatedFraction()));
            fly.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(android.animation.Animator a) {
                    og.getOverlay().remove(dots);
                }
            });
            fly.start();
        }
        return r;
    }

    /** Runs r once v has been laid out (now when it has): the burst needs the score's place. */
    public static void whenLaidOut(View v, Runnable r) {
        if (v.isLaidOut() && v.getWidth() > 0) {
            r.run();
            return;
        }
        v.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override public void onLayoutChange(View x, int l, int t, int rr, int b, int ol, int ot, int or, int ob) {
                x.removeOnLayoutChangeListener(this);
                x.post(r);
            }
        });
    }

    /** The GOAL bar under the card: in, kept a few seconds, out and gone. */
    private static TextView bar(Context c, Game g, int side, Spec s, boolean reduced) {
        TextView b = new TextView(c);
        b.setText(barWords(c, g, side));
        b.setTextColor(INK);
        b.setTextSize(16);
        b.setTypeface(Type.jakarta(c, 800));
        b.setGravity(Gravity.CENTER);
        b.setSingleLine(true);
        b.setEllipsize(android.text.TextUtils.TruncateAt.END);
        float d = c.getResources().getDisplayMetrics().density;
        GradientDrawable ground = new GradientDrawable();
        ground.setColor(GOLD);
        ground.setCornerRadius(14 * d);
        b.setBackground(ground);
        b.setMinHeight(Math.round(44 * d));
        b.setPadding(Math.round(12 * d), 0, Math.round(12 * d), 0);
        b.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        s.barParent.addView(b, s.barPlace);
        Runnable gone = () -> {
            if (b.getParent() instanceof ViewGroup) ((ViewGroup) b.getParent()).removeView(b);
        };
        if (reduced) {
            b.postDelayed(gone, BAR_STAY_MS);
            return b;
        }
        b.setAlpha(0f);
        b.setScaleX(0.6f);
        b.setScaleY(0.6f);
        PropertyValuesHolder sx = PropertyValuesHolder.ofKeyframe(View.SCALE_X, Keyframe.ofFloat(0f, 0.6f),
                Keyframe.ofFloat(0.57f, 1.1f), Keyframe.ofFloat(1f, 1f));
        PropertyValuesHolder sy = PropertyValuesHolder.ofKeyframe(View.SCALE_Y, Keyframe.ofFloat(0f, 0.6f),
                Keyframe.ofFloat(0.57f, 1.1f), Keyframe.ofFloat(1f, 1f));
        PropertyValuesHolder al = PropertyValuesHolder.ofKeyframe(View.ALPHA, Keyframe.ofFloat(0f, 0f),
                Keyframe.ofFloat(0.57f, 1f), Keyframe.ofFloat(1f, 1f));
        ObjectAnimator in = ObjectAnimator.ofPropertyValuesHolder(b, sx, sy, al);
        in.setDuration(BAR_IN_MS);
        in.setStartDelay(Motion.ms(0.2f));
        in.setInterpolator(Motion.EASE_OUT);
        in.start();
        b.postDelayed(() -> b.animate().alpha(0f).setDuration(BAR_OUT_MS).withEndAction(gone).start(), BAR_IN_MS + BAR_STAY_MS);
        return b;
    }

    /** The ten dots flying out from the score and fading, drawn from how far along they are (nothing made per frame). */
    public static final class Dots extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int home, away;
        private final float radius, reach;
        private final float[] cos = new float[DOTS], sin = new float[DOTS];
        private float cx, cy, t;

        Dots(int home, int away, float radius, float reach) {
            this.home = home;
            this.away = away;
            this.radius = radius;
            this.reach = reach;
            for (int i = 0; i < DOTS; i++) {
                double a = Math.PI * 2 * i / DOTS + 0.3;
                // A little further every other dot, so it reads as a burst rather than a ring.
                float k = i % 2 == 0 ? 1f : 0.72f;
                cos[i] = (float) Math.cos(a) * k;
                sin[i] = (float) Math.sin(a) * k;
            }
        }

        void centre(float x, float y) {
            cx = x;
            cy = y;
        }

        /** How far along (0 to 1). */
        public void at(float f) {
            t = f;
            invalidateSelf();
        }

        public float at() {
            return t;
        }

        @Override public void draw(@NonNull Canvas cv) {
            if (t <= 0f || t >= 1f) return;
            // In over the first 14 %, out over the rest (the mock-up's 26 to 30 %, then to 55 %).
            float alpha = t < 0.14f ? t / 0.14f : 1f - (t - 0.14f) / 0.86f;
            float scale = 0.2f + 0.8f * t;
            for (int i = 0; i < DOTS; i++) {
                paint.setColor(i % 2 == 0 ? home : away);
                paint.setAlpha(Math.round(255 * Math.max(0f, Math.min(1f, alpha))));
                cv.drawCircle(cx + cos[i] * reach * t, cy + sin[i] * reach * t, radius * scale, paint);
            }
        }

        @Override public void setAlpha(int a) {}

        @Override public void setColorFilter(ColorFilter f) {}

        @Override public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
