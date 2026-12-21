package com.gathin.broadcast;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;

/** One short lighting cue per settled selection or match phase. Owned by the view, never a timer. */
public final class MatchdayMotion {
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private String key, look;
    private int phase;
    private long began;

    public MatchdayMotion() {
        glow.setShader(new RadialGradient(0,0,1,0xfffff5de,0x00fff5de, Shader.TileMode.CLAMP));
    }

    public void reset() { key = null; }

    public boolean draw(Canvas canvas, ComingUp.Panel p, String style, long now,
                        float x, float y, float width, float height) {
        if (width <= 0 || height <= 0 || p.key == null || !ValueAnimator.areAnimatorsEnabled()
                || canvas.quickReject(x,y,x+width,y+height,Canvas.EdgeType.AA)) return false;
        int next = p.over ? 3 : (p.half || "HT".equalsIgnoreCase(p.status)) ? 2 : p.live ? 1 : 0;
        if (!p.key.equals(key) || next != phase || !style.equals(look)) {
            key = p.key;
            phase = next;
            look = style;
            began = now;
        }
        long age = now - began;
        if (age < 0 || age >= 1450) return false;
        float time = age / 1450f;
        float pos = time * 1.6f - .3f;
        if (p.over && p.scoreA >= 0 && p.scoreB >= 0 && p.scoreA != p.scoreB)
            pos = p.scoreA > p.scoreB ? .22f : .78f;
        PosterTheme t = MatchdayPlates.theme(style,p);
        float horizon = t == PosterTheme.SPLIT_PANEL_CHIAROSCURO ? .68f
                : t == PosterTheme.EDITORIAL_CHESTERFIELD ? .66f : .50f;
        glow.setAlpha(Math.round(40 * (float)Math.sin(Math.PI*time)));
        canvas.save();
        canvas.clipRect(x,y,x+width,y+height);
        canvas.translate(x+pos*width,y+horizon*height);
        canvas.scale(.36f*width,.19f*height);
        canvas.drawCircle(0,0,1,glow);
        canvas.restore();
        return true;
    }
}
