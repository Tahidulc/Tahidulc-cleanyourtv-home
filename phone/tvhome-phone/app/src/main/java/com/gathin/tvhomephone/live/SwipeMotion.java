package com.gathin.tvhomephone.live;

import android.annotation.SuppressLint;
import android.content.Context;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.gathin.tvhomephone.glass.Motion;

/**
 * P1, swipe to the next channel (the PhoneSwipe mock-up): the picture slides out the way the finger went, shrinking a
 * little (to 0.9) under a veil, then the next comes in from the other side with a gentle bounce (a touch past and back),
 * and the new channel's logo and name rise in at the picture's foot on the left (Badge; in the full-screen player its
 * channel card does). There is one picture, so out and in follow each other rather than overlap. Only the picture's
 * transform and the veil's alpha move. The swipe itself is still ChannelSwipe's (and Gestures'): nothing here takes a
 * touch, so the hold, the double tap and the board's layer over the picture work as before.
 */
final class SwipeMotion {
    private SwipeMotion() {}

    /** The mock-up's phases (5 s loop): out 18 to 40 %, in the same, settled by 46 %; the logo 30 to 44 %, held to 80 %. */
    static final long OUT_MS = Motion.ms(0.55f), IN_MS = Motion.ms(0.8f), BADGE_DELAY_MS = Motion.ms(0.6f),
            BADGE_IN_MS = Motion.ms(0.7f), BADGE_STAY_MS = 1600, BADGE_OUT_MS = Motion.ms(0.6f);
    /** The picture's size on its way out and in. */
    static final float SHRUNK = 0.9f;
    /** How dark the veil goes as the picture changes. */
    static final float VEIL = 0.6f;
    /** How far the badge rises (dp). */
    static final float RISE_DP = 16f;

    /** Pure: which way the picture leaves (-1 left, 1 right): the way the finger went (NEXT: a swipe to the left). */
    static int outSign(int direction) {
        return direction == ChannelSwipe.NEXT ? -1 : 1;
    }

    /**
     * The picture out and the next one in, as a swipe changes channel. width: how far it travels (the picture's own
     * width); veil may be null. With Remove animations on, everything is simply back in place.
     */
    static void slide(View picture, View veil, int direction, float width) {
        picture.animate().cancel();
        if (veil != null) veil.animate().cancel();
        if (Motion.reduced(picture.getContext())) {
            rest(picture, veil);
            return;
        }
        float d = outSign(direction) * Math.max(1f, width);
        if (veil != null) {
            veil.setVisibility(View.VISIBLE);
            veil.animate().alpha(VEIL).setStartDelay(0).setDuration(OUT_MS).setInterpolator(Motion.OUT).start();
        }
        picture.animate().translationX(d).scaleX(SHRUNK).scaleY(SHRUNK).setDuration(OUT_MS).setInterpolator(Motion.OUT)
                .withEndAction(() -> {
                    picture.setTranslationX(-d);
                    picture.animate().translationX(0f).scaleX(1f).scaleY(1f).setDuration(IN_MS).setInterpolator(Motion.BOUNCE).start();
                    if (veil != null) {
                        veil.animate().alpha(0f).setStartDelay(IN_MS / 3).setDuration(IN_MS).setInterpolator(Motion.EASE_OUT)
                                .withEndAction(() -> veil.setVisibility(View.GONE)).start();
                    }
                }).start();
    }

    /** Everything back in place at once (the small window, Remove animations). */
    static void rest(View picture, View veil) {
        picture.animate().cancel();
        picture.setTranslationX(0f);
        picture.setScaleX(1f);
        picture.setScaleY(1f);
        if (veil != null) {
            veil.animate().cancel();
            veil.setAlpha(0f);
            veil.setVisibility(View.GONE);
        }
    }

    /** The new channel's logo and its number and name, rising in at the picture's foot on the left (Live TV's picture). */
    @SuppressLint("ViewConstructor")
    static final class Badge extends LinearLayout {
        private final FrameLayout tile;
        private final ImageView logo;
        private final TextView initials, name;
        private final Runnable away = this::out;

        Badge(Context c) {
            super(c);
            setGravity(Gravity.CENTER_VERTICAL);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            tile = new FrameLayout(c);
            tile.setClipToOutline(true);
            initials = TvLook.guideText(c, "", 15, TvLook.L1, 800);
            initials.setGravity(Gravity.CENTER);
            tile.addView(initials, new FrameLayout.LayoutParams(-1, -1));
            logo = new ImageView(c);
            logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
            int p = Ui.dp(c, 5);
            logo.setPadding(p, p, p, p);
            tile.addView(logo, new FrameLayout.LayoutParams(-1, -1));
            addView(tile, new LayoutParams(Ui.dp(c, 44), Ui.dp(c, 44)));
            name = TvLook.guideText(c, "", 15, TvLook.L1, TvLook.TITLE);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            name.setShadowLayer(6, 0, 1, 0xCC000000);
            LayoutParams np = new LayoutParams(-2, -2);
            np.leftMargin = Ui.dp(c, 10);
            addView(name, np);
            setAlpha(0f);
            setVisibility(GONE);
        }

        /** Shows the channel (number as Library numbers it, 0 for none), rising in after the picture has turned. */
        void show(Channel ch, int number) {
            if (ch == null) return;
            Context c = getContext();
            name.setText(SwipeMotion.words(ch.name, number));
            String pic = Ui.logo(ch);
            if (pic == null) {
                tile.setBackground(LogoTiles.ground(c, GuideLook.nameColour(ch.name), GuideLook.nameColour(ch.name), 11));
                initials.setText(Ui.initials(ch.name));
                logo.setImageDrawable(null);
            } else {
                initials.setText("");
                tile.setBackground(TvLook.glass(c, 11));
                LogoTiles.show(tile, 11, false, logo, pic, TvLook.GROUND, () -> initials.setText(Ui.initials(ch.name)));
            }
            removeCallbacks(away);
            animate().cancel();
            setVisibility(VISIBLE);
            if (Motion.reduced(c)) {
                setAlpha(1f);
                setTranslationY(0f);
            } else {
                setAlpha(0f);
                setTranslationY(Ui.dp(c, RISE_DP));
                animate().alpha(1f).translationY(0f).setStartDelay(BADGE_DELAY_MS).setDuration(BADGE_IN_MS)
                        .setInterpolator(Motion.EASE_OUT).start();
            }
            postDelayed(away, BADGE_DELAY_MS + BADGE_IN_MS + BADGE_STAY_MS);
        }

        void out() {
            removeCallbacks(away);
            animate().cancel();
            if (getVisibility() != VISIBLE) return;
            if (Motion.reduced(getContext())) {
                setVisibility(GONE);
                return;
            }
            animate().alpha(0f).setStartDelay(0).setDuration(BADGE_OUT_MS).setInterpolator(Motion.EASE_OUT)
                    .withEndAction(() -> setVisibility(GONE)).start();
        }

        CharSequence words() {
            return name.getText();
        }

        @Override protected void onDetachedFromWindow() {
            removeCallbacks(away);
            super.onDetachedFromWindow();
        }
    }

    /** Pure: the badge's words, "104 · News 24" (the name alone without a number). */
    static String words(String name, int number) {
        return number > 0 ? number + " · " + name : name;
    }
}
