package com.gathin.homefieldtv;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;

import java.util.Random;

/**
 * The ambient screen's pictures: abstract landscapes drawn in code (no photos, nothing downloaded, nothing decoded), each
 * a sky in three colours, a soft glow round its moon or sun, stars on the night ones, three layers of mountains, hills or
 * dunes, and on some a still lake that mirrors them with the moon's light on it, a dark hill across the foot so the clock
 * and the weather always read. Each scene is made once for its size (paths and shaders) and then only drawn: nothing is
 * made a frame. The same index always draws the same picture.
 */
final class Landscapes {
    private Landscapes() {}

    /** The ridges' shapes. */
    private static final int JAGGED = 0, ROLLING = 1, PINES = 2;

    /** One scene's palette and shapes. */
    private static final class Look {
        final String name;
        final int top, mid, horizon, glow, body;
        final int[] ridges;
        final int water, deep;
        final boolean stars, lake;
        final int style;
        final float bodyX, bodyY, horizonY;

        Look(String name, int top, int mid, int horizon, int glow, int body, int[] ridges, int water, int deep, boolean stars,
             boolean lake, int style, float bodyX, float bodyY, float horizonY) {
            this.name = name;
            this.top = top;
            this.mid = mid;
            this.horizon = horizon;
            this.glow = glow;
            this.body = body;
            this.ridges = ridges;
            this.water = water;
            this.deep = deep;
            this.stars = stars;
            this.lake = lake;
            this.style = style;
            this.bodyX = bodyX;
            this.bodyY = bodyY;
            this.horizonY = horizonY;
        }
    }

    private static final Look[] LOOKS = {
            new Look("Moonlit lake", 0xFF1A1838, 0xFF3B3170, 0xFFB86A8E, 0x88FFD9B0, 0xFFF8DDBA,
                    new int[]{0xFF7A5A9E, 0xFF4E3A78, 0xFF2D2350}, 0xFF7A5878, 0xFF2A1F3A, true, true, JAGGED, 0.62f, 0.29f, 0.69f),
            new Look("Dawn hills", 0xFF2C3E70, 0xFFB97A8A, 0xFFFFCF96, 0x99FFE6B8, 0xFFFFEBC4,
                    new int[]{0xFF8A6E9A, 0xFF5B4A7E, 0xFF33294F}, 0, 0, false, false, ROLLING, 0.30f, 0.50f, 0.74f),
            new Look("Night sea", 0xFF07141D, 0xFF12384A, 0xFF2E7E8A, 0x66D8F0FF, 0xFFEAF4FF,
                    new int[]{0xFF2A5865, 0xFF1A3E4A, 0xFF0F2730}, 0xFF1F5A66, 0xFF071820, true, true, JAGGED, 0.76f, 0.22f, 0.66f),
            new Look("Desert dunes", 0xFF3B2A5A, 0xFFC2607A, 0xFFF7B56A, 0x99FFE1A6, 0xFFFFE6B0,
                    new int[]{0xFFC9844E, 0xFF9A5A3A, 0xFF5E3426}, 0, 0, false, false, ROLLING, 0.52f, 0.56f, 0.70f),
            new Look("Blue-hour forest", 0xFF0E1A33, 0xFF24406B, 0xFF7FA6C9, 0x66E8F2FF, 0xFFF0F6FF,
                    new int[]{0xFF35557E, 0xFF223D60, 0xFF132640}, 0xFF3A5E86, 0xFF0D1B30, true, true, PINES, 0.28f, 0.24f, 0.70f),
            new Look("Northern lights", 0xFF04121A, 0xFF0B3B3A, 0xFF2A7A63, 0x7756FFC0, 0xFFE6FFF4,
                    new int[]{0xFF1C4A48, 0xFF0F2E30, 0xFF081A1E}, 0xFF124440, 0xFF04100F, true, true, JAGGED, 0.80f, 0.18f, 0.68f),
            new Look("Sunset bay", 0xFF3B1E4D, 0xFFE0607E, 0xFFFFB070, 0xAAFFD49A, 0xFFFFE2B0,
                    new int[]{0xFF8E4A6E, 0xFF5E2F52, 0xFF361B34}, 0xFFC2647A, 0xFF3A1C38, false, true, ROLLING, 0.50f, 0.61f, 0.70f),
            new Look("Misty morning", 0xFF9FB0C4, 0xFFD3DBE3, 0xFFF2E6D4, 0x88FFFFFF, 0xFFFFF8EA,
                    new int[]{0xFF8C9DB3, 0xFF6A7C95, 0xFF4A5A72}, 0, 0, false, false, ROLLING, 0.70f, 0.34f, 0.72f),
            new Look("Canyon night", 0xFF160C1E, 0xFF4A1E3A, 0xFFB5484A, 0x77FFC9A0, 0xFFFFDCC0,
                    new int[]{0xFF8A3A42, 0xFF5A2232, 0xFF2E1220}, 0, 0, true, false, JAGGED, 0.36f, 0.26f, 0.72f),
            new Look("Glacier", 0xFF0F2240, 0xFF3D6E9E, 0xFFBFD8EA, 0x88FFFFFF, 0xFFFFFFFF,
                    new int[]{0xFFDCE8F2, 0xFF9DB9D3, 0xFF5E7FA3}, 0xFF6F95BA, 0xFF1A3350, false, true, JAGGED, 0.24f, 0.30f, 0.67f),
            new Look("Amber fields", 0xFF2A2350, 0xFFA05A6A, 0xFFF0A55A, 0x99FFD8A0, 0xFFFFE4B4,
                    new int[]{0xFF9A6A5A, 0xFF6A4452, 0xFF3A2638}, 0, 0, false, false, ROLLING, 0.66f, 0.52f, 0.73f),
            new Look("Starry hills", 0xFF05060F, 0xFF12183A, 0xFF2E3466, 0x55C8D4FF, 0xFFEEF0FF,
                    new int[]{0xFF2A3060, 0xFF1A1E44, 0xFF0D0F26}, 0, 0, true, false, ROLLING, 0.46f, 0.20f, 0.74f),
    };

    static final int COUNT = LOOKS.length;

    /** A scene's name ("Moonlit lake"). */
    static String name(int index) {
        return LOOKS[Math.floorMod(index, COUNT)].name;
    }

    /** One scene made for a size: its paths and shaders, drawn as many times as asked with nothing new made. */
    static final class Scene {
        final int index, w, h;
        private final Paint sky = new Paint(), glow = new Paint(Paint.ANTI_ALIAS_FLAG), body = new Paint(Paint.ANTI_ALIAS_FLAG),
                star = new Paint(Paint.ANTI_ALIAS_FLAG), dim = new Paint(Paint.ANTI_ALIAS_FLAG), water = new Paint(),
                shine = new Paint(Paint.ANTI_ALIAS_FLAG), foot = new Paint(Paint.ANTI_ALIAS_FLAG), aurora = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint[] ridge;
        private final Path[] ridges;
        private final Path hill = new Path(), band = new Path();
        private final float[] stars, faint;
        private final float bx, by, br, horizon;
        private final Look look;

        Scene(int index, int w, int h) {
            this.index = Math.floorMod(index, COUNT);
            this.w = Math.max(1, w);
            this.h = Math.max(1, h);
            look = LOOKS[this.index];
            Random r = new Random(0x5EED + this.index * 7919L);
            horizon = this.h * look.horizonY;
            sky.setShader(new LinearGradient(0, 0, 0, horizon, new int[]{look.top, look.mid, look.horizon},
                    new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            bx = this.w * look.bodyX;
            by = this.h * look.bodyY;
            br = this.h * 0.067f;
            glow.setShader(new RadialGradient(bx, by, this.h * 0.42f, new int[]{look.glow, look.glow & 0x33FFFFFF, 0},
                    new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
            body.setColor(look.body);
            // Stars: two sizes in the upper sky, never under the ridges.
            int n = look.stars ? 90 : 0;
            stars = new float[n];
            faint = new float[n * 2];
            for (int i = 0; i < n; i += 2) {
                stars[i] = r.nextFloat() * this.w;
                stars[i + 1] = r.nextFloat() * horizon * 0.62f;
            }
            for (int i = 0; i < faint.length; i += 2) {
                faint[i] = r.nextFloat() * this.w;
                faint[i + 1] = r.nextFloat() * horizon * 0.75f;
            }
            star.setColor(0xD9FFFFFF);
            star.setStrokeWidth(Math.max(2f, this.h / 480f));
            star.setStrokeCap(Paint.Cap.ROUND);
            dim.setColor(0x73FFFFFF);
            dim.setStrokeWidth(Math.max(1.2f, this.h / 900f));
            dim.setStrokeCap(Paint.Cap.ROUND);
            // The ridges, far to near: each lower, darker and with its own rhythm.
            int layers = look.ridges.length;
            ridges = new Path[layers];
            ridge = new Paint[layers];
            for (int i = 0; i < layers; i++) {
                float base = horizon, top = horizon - this.h * (0.34f - i * 0.085f), low = horizon - this.h * (0.16f - i * 0.05f);
                ridges[i] = ridge(r, look.style, base, top, low, 5 + i * 2);
                ridge[i] = new Paint(Paint.ANTI_ALIAS_FLAG);
                ridge[i].setColor(look.ridges[i]);
            }
            if (look.lake) {
                water.setShader(new LinearGradient(0, horizon, 0, this.h, new int[]{look.water, look.deep},
                        null, Shader.TileMode.CLAMP));
                shine.setColor((look.body & 0x00FFFFFF) | 0x8C000000);
                shine.setStrokeWidth(Math.max(2f, this.h / 400f));
                shine.setStrokeCap(Paint.Cap.ROUND);
            }
            // The hill across the foot, nearly black, curving up at the right.
            hill.moveTo(0, this.h * 0.86f);
            hill.cubicTo(this.w * 0.28f, this.h * 0.80f, this.w * 0.62f, this.h * 0.95f, this.w, this.h * 0.86f);
            hill.lineTo(this.w, this.h);
            hill.lineTo(0, this.h);
            hill.close();
            foot.setShader(new LinearGradient(0, this.h * 0.80f, 0, this.h, 0xF00A0814, 0xFF05040A, Shader.TileMode.CLAMP));
            // Northern lights: a soft wavy band across the sky.
            if (this.index == 5) {
                band.moveTo(0, this.h * 0.30f);
                band.cubicTo(this.w * 0.3f, this.h * 0.12f, this.w * 0.55f, this.h * 0.42f, this.w, this.h * 0.18f);
                band.lineTo(this.w, this.h * 0.34f);
                band.cubicTo(this.w * 0.55f, this.h * 0.56f, this.w * 0.3f, this.h * 0.26f, 0, this.h * 0.44f);
                band.close();
                aurora.setShader(new LinearGradient(0, this.h * 0.12f, 0, this.h * 0.56f, new int[]{0, 0x6656FFB0, 0x2240C0FF, 0},
                        null, Shader.TileMode.CLAMP));
            }
        }

        /** A ridge's outline from the left edge to the right, closed along base. */
        private Path ridge(Random r, int style, float base, float top, float low, int peaks) {
            Path p = new Path();
            p.moveTo(0, base);
            float step = (float) w / peaks;
            if (style == ROLLING) {
                float phase = r.nextFloat() * 6.28f, amp = (low - top) * 0.5f, mid = (top + low) / 2f;
                p.lineTo(0, mid);
                for (int i = 1; i <= 48; i++) {
                    float x = w * i / 48f;
                    double t = x / w * Math.PI * (1.2 + peaks * 0.18) + phase;
                    float y = (float) (mid + amp * Math.sin(t) + amp * 0.35 * Math.sin(t * 2.3 + phase));
                    p.lineTo(x, y);
                }
            } else {
                float x = -step * r.nextFloat() * 0.5f;
                p.lineTo(0, low);
                boolean up = true;
                while (x < w + step) {
                    float y = up ? top + (low - top) * r.nextFloat() * 0.45f : low - (low - top) * r.nextFloat() * 0.2f;
                    float dx = step * (0.42f + r.nextFloat() * 0.25f);
                    if (style == PINES) {
                        // A row of firs: narrow points over a gentle swell.
                        dx = step * 0.22f;
                        y = up ? low - (low - top) * (0.35f + r.nextFloat() * 0.4f) : low - (low - top) * 0.08f;
                    }
                    x += dx;
                    p.lineTo(Math.min(x, w + step), y);
                    up = !up;
                }
            }
            p.lineTo(w, base);
            p.close();
            return p;
        }

        void draw(Canvas c) {
            c.drawRect(0, 0, w, horizon + 1, sky);
            if (index == 5) c.drawPath(band, aurora);
            if (stars.length > 0) {
                c.drawPoints(faint, dim);
                c.drawPoints(stars, star);
            }
            c.drawRect(0, 0, w, horizon, glow);
            c.drawCircle(bx, by, br, body);
            for (int i = 0; i < ridges.length; i++) c.drawPath(ridges[i], ridge[i]);
            if (look.lake) {
                c.drawRect(0, horizon, w, h, water);
                boolean shines = look.bodyX >= 0.45f;
                // The ridges mirrored in the still water, faint.
                int save = c.save();
                c.clipRect(0, horizon, w, h);
                c.scale(1f, -1f, 0, horizon);
                for (int i = 0; i < ridges.length; i++) {
                    int a = ridge[i].getAlpha();
                    ridge[i].setAlpha(70);
                    c.drawPath(ridges[i], ridge[i]);
                    ridge[i].setAlpha(a);
                }
                c.restoreToCount(save);
                // The moon's light on the water: lines shortening as they go down (not under the clock at the left).
                float gap = h * 0.0145f, half = br * 1.7f;
                for (int i = 0; i < 9 && shines; i++) {
                    float y = horizon + gap * (1.5f + i * 1.05f);
                    float hw = half * (1f - i * 0.085f);
                    c.drawLine(bx - hw, y, bx + hw, y, shine);
                }
            }
            c.drawPath(hill, foot);
        }
    }
}
