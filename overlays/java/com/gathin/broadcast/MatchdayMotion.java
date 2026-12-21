package com.gathin.broadcast;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.RectF;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;

/** One short lighting cue per settled selection or match phase. Owned by the view, never a timer. */
public final class MatchdayMotion {
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private String key, look;
    private String phase;
    private Bitmap source, overlay;
    private final RectF bounds=new RectF();
    private final Paint layer=new Paint(Paint.FILTER_BITMAP_FLAG);
    private boolean usingArt;
    private long began;

    public MatchdayMotion() {
        glow.setShader(new RadialGradient(0,0,1,0xfffff5de,0x00fff5de, Shader.TileMode.CLAMP));
    }

    public void reset() { key = null; source = overlay = null; usingArt=false; }

    public boolean draw(Canvas canvas, ComingUp.Panel p, String style, long now,
                        float x, float y, float width, float height) {
        return draw(canvas,p,style,now,x,y,width,height,null,null,null);
    }

    public boolean draw(Canvas canvas, ComingUp.Panel p, String style, long now,
                        float x, float y, float width, float height,
                        Context context, Bitmap rendered, ComingUpArt.Pics pics) {
        if (width <= 0 || height <= 0 || p.key == null || !ValueAnimator.areAnimatorsEnabled()
                || canvas.quickReject(x,y,x+width,y+height,Canvas.EdgeType.AA)) return false;
        String next=MatchdayPosterCard.phase(p);
        PosterTheme t=MatchdayPlates.theme(style,p);
        if (t==null) return false;
        MatchdayPlates.Plate plate=rendered==null ? null : MatchdayPlates.peek(p,t);
        boolean ready=plate!=null && plate.base!=null && context!=null;
        if (!p.key.equals(key) || !next.equals(phase) || !style.equals(look) || ready!=usingArt) {
            usingArt=ready;
            source=overlay=null;
            key = p.key;
            phase = next;
            look = style;
            began = now;
        }
        long age = now - began;
        if (age < 0 || age >= 1450) {
            source=overlay=null;
            return false;
        }
        float time = age / 1450f;
        float pos = time * 1.6f - .3f;
        if (p.over && p.scoreA >= 0 && p.scoreB >= 0 && p.scoreA != p.scoreB)
            pos = p.scoreA > p.scoreB ? .22f : .78f;
        if(ready) {
            bounds.set(x,y,x+width,y+height);
            if(source!=rendered) {
                overlay=MatchdayPosterCard.railOverlay(context,p,t,plate,Math.max(4,Math.round(width)),pics);
                source=rendered;
            }
            canvas.drawBitmap(plate.base,null,bounds,null);
        }
        float horizon = t == PosterTheme.SPLIT_PANEL_CHIAROSCURO ? .68f
                : t == PosterTheme.EDITORIAL_CHESTERFIELD ? .66f : .50f;
        glow.setAlpha(Math.round(40 * (float)Math.sin(Math.PI*time)));
        canvas.save();
        canvas.clipRect(x,y,x+width,y+height);
        canvas.translate(x+pos*width,y+horizon*height);
        canvas.scale(.36f*width,.19f*height);
        canvas.drawCircle(0,0,1,glow);
        canvas.restore();
        if(overlay!=null) {
            // The stationary photograph stays sharp. Light passes behind the native marks and score.
            float reveal=Math.min(1f,age/340f);
            layer.setAlpha(Math.round(255*(.65f+.35f*reveal)));
            canvas.drawBitmap(overlay,null,bounds,layer);
        }
        return true;
    }
}
