package com.gathin.broadcast;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

/**
 * The poster engine's compositor: one game drawn in one of the eleven looks (PosterTheme.POSTERS), the artwork behind
 * (the worker's plate, PosterArt, else the app's own: PosterPlates), the real players' photos on it (MatchdayPoster.Pic:
 * only photos the app's own sources found, PosterPlayers; never a made-up person), and every word, crest and logo on top.
 * The photos are only styled the way a designer would style a real photo (toned in a kit's colours, made sepia,
 * posterised, lit at the edge); nothing is added to them.
 *
 * <p>Each look is laid out in a design 1080 wide and as tall as its shape (4:5: 1350; the face-off's 2:3: 1620), at the
 * places the contract gives (POSTER_CONTRACT.md); drawn into a frame of another shape (Coming up's taller panels) its
 * quiet bands stretch (Frame.y: the wall above the sofa, the ground below the split panels), never the photos or the
 * words. Before kick-off it says VS (or the day), at half and full time the score, as FixturePoster does.
 *
 * <p>Kind to a TV: everything is drawn once, off the main thread, into a bitmap that is kept (Coming up's panels:
 * MatchdayPanels; the card reveal: Reveal, whose frames only move and fade what is made). Photos are decoded at the size
 * drawn before they come here (PosterPlayers).
 */
public final class MatchdayPoster {
    private MatchdayPoster() {}

    /** The moments: before kick-off, half time, full time (FixturePoster's). */
    public static final String PRE = FixturePoster.PRE, HT = FixturePoster.HT, FT = FixturePoster.FT;
    /** The design width every look is laid out in. */
    static final float W = 1080f;

    // ---- the data ---------------------------------------------------------------------------------------------------

    /**
     * One real photo of a player, as one of the app's sources found it: the picture (decoded about the size it is drawn),
     * his eyes in it (FaceDetector's, in its pixels), and whether it is a cut-out (see-through round him) or a match
     * photo with its own ground.
     */
    public static final class Pic {
        public String name = "", id = "", url = "";
        public Bitmap photo;
        /** His eyes' middle and how far apart they are, in the photo's pixels. */
        public float cx, cy, ed;
        /** A cut-out (see-through round him), else a photo with its own ground. */
        public boolean cutout;
        /** How far he shows below his eyes, in the photo's pixels (the lowest solid row of a cut-out; a photo's foot). */
        public float below;
        /**
         * The pose it shows, as the poster worker names its cut-outs (POSES: frontal, threeQuarterLeft and Right, profileLeft
         * and Right, roaring, celebrating, seated; Left and Right the way his face turns as we look at him); "" for the
         * app's own photos (a headshot, a match photo).
         */
        public String pose = "";
        /** The same player in the worker's other poses (by pose name), when its manifest has them (PosterArt). */
        public final Map<String, Pic> poses = new HashMap<>();

        /** Its photo's see-through mask (for the glow round a cut-out), made once. */
        private Bitmap mask;
        /** His face's mean light (0 to 1), measured once; below 0 until then. */
        private float face = -1f;

        /**
         * His face's mean light (0 to 1): the solid pixels of a coarse grid over his face (from his brows to his mouth, an
         * eye-width either side of his eyes), measured once; 0.5 without a photo.
         */
        float faceLight() {
            if (face >= 0f) return face;
            float sum = 0f;
            int n = 0;
            if (photo != null && !photo.isRecycled() && ed > 0f) {
                int w = photo.getWidth(), h = photo.getHeight();
                for (int j = 0; j < 12; j++) {
                    for (int i = 0; i < 12; i++) {
                        int x = Math.round(cx - ed * 1.1f + ed * 2.2f * i / 11f), y = Math.round(cy - ed * 0.4f + ed * 1.9f * j / 11f);
                        if (x < 0 || y < 0 || x >= w || y >= h) continue;
                        int c = photo.getPixel(x, y);
                        if ((c >>> 24) < 200) continue;
                        sum += (0.299f * ((c >> 16) & 0xFF) + 0.587f * ((c >> 8) & 0xFF) + 0.114f * (c & 0xFF)) / 255f;
                        n++;
                    }
                }
            }
            face = n < 12 ? 0.5f : sum / n;
            return face;
        }

        Bitmap mask() {
            if (mask == null && photo != null && !photo.isRecycled()) mask = photo.extractAlpha();
            return mask;
        }

        void recycle() {
            FixturePoster.free(photo);
            FixturePoster.free(mask);
            photo = null;
            mask = null;
            for (Pic p : poses.values()) p.recycle();
            poses.clear();
        }
    }

    /** The worker's pose names (PosterArt reads them from a manifest's athletes[i].poses). */
    public static final String FRONTAL = "frontal", THREE_QUARTER_LEFT = "threeQuarterLeft", THREE_QUARTER_RIGHT = "threeQuarterRight",
            PROFILE_LEFT = "profileLeft", PROFILE_RIGHT = "profileRight", ROARING = "roaring", CELEBRATING = "celebrating", SEATED = "seated";
    public static final String[] POSES = {FRONTAL, THREE_QUARTER_LEFT, THREE_QUARTER_RIGHT, PROFILE_LEFT, PROFILE_RIGHT, ROARING, CELEBRATING, SEATED};

    /**
     * Pure: the poses a look wants for a side's player, best first (then the photo the app found, whatever its pose): the
     * sofa a seated player (else one standing behind it); the split panels and the pop art face on; the glow's players
     * three-quarter facing in (the home side, on the left, turned to our right); the grunge profiles facing out; the
     * face-off's leads in profile facing in and its two more face on or three-quarter; the slices roaring or celebrating;
     * the beams roaring or face on.
     */
    public static String[] wanted(PosterTheme t, boolean home, int i) {
        switch (t) {
            case EDITORIAL_CHESTERFIELD: return new String[]{SEATED, FRONTAL};
            case MATCHDAY_GLOW_SPLIT: return new String[]{home ? THREE_QUARTER_RIGHT : THREE_QUARTER_LEFT, FRONTAL};
            case SPLIT_GRUNGE_PROFILE: return new String[]{home ? PROFILE_LEFT : PROFILE_RIGHT, FRONTAL};
            case MONOCHROME_FACEOFF:
                return i == 0 ? new String[]{home ? PROFILE_RIGHT : PROFILE_LEFT, FRONTAL}
                        : new String[]{FRONTAL, home ? THREE_QUARTER_RIGHT : THREE_QUARTER_LEFT};
            case DIAGONAL_SIX_SLICE: return new String[]{CELEBRATING, ROARING, FRONTAL};
            case BROADCAST_CHEVRON:
            case NEON_ENERGY_BEAM: return new String[]{ROARING, FRONTAL};
            default: return new String[]{FRONTAL};
        }
    }

    /** One side: its names, the colours it wears (Worn.pick), its crest and its players' photos, best first. */
    public static final class Side {
        /** The home side (drawn on the left), else the away side. */
        final boolean home;
        public String name = "", shortName = "", code = "";
        public int kit = 0xFF8A8F99, trim = 0xFFFFFFFF;
        public Bitmap crest;
        public final List<Pic> pics = new ArrayList<>();
        /** The crest in white (FixturePoster.whiten), and in white lines (lineArt), each made once. */
        private Bitmap white, lines;

        public Side(boolean home) {
            this.home = home;
        }

        Bitmap white() {
            if (white == null && crest != null && !crest.isRecycled()) white = whiteOf(crest);
            return white;
        }

        /** The crest in white lines for a dark ground (lineArt): the full-art posters' white crests. */
        Bitmap lines() {
            if (lines == null && crest != null && !crest.isRecycled()) {
                try {
                    int w = crest.getWidth(), h = crest.getHeight();
                    int[] px = new int[w * h];
                    crest.getPixels(px, 0, w, 0, 0, w, h);
                    lines = Bitmap.createBitmap(lineArt(px), w, h, Bitmap.Config.ARGB_8888);
                } catch (RuntimeException | OutOfMemoryError e) {
                    return white();
                }
            }
            return lines;
        }

        void recycle() {
            FixturePoster.free(crest);
            FixturePoster.free(white);
            FixturePoster.free(lines);
            crest = null;
            white = null;
            lines = null;
            for (Pic p : pics) p.recycle();
            pics.clear();
        }
    }

    /** What a poster shows. Its bitmaps are its own, let go with recycle. */
    public static final class Data {
        /** The look it is made in (the card reveal's choice; Coming up's: MatchdayPanels'). */
        public PosterTheme theme = PosterTheme.EDITORIAL_CHESTERFIELD;
        public String fixtureId = "", sport = ComingUp.FOOTBALL;
        public final Side home = new Side(true), away = new Side(false);
        /** The round of the competition ("MATCHDAY 16"), when the app knows it; 0 for not known. */
        public int round;
        /**
         * The competition (or a race's Grand Prix): its name and slug; its whole logo for light grounds (compLogo, in its
         * own colours) and for dark ones (compDark); its icon alone (CompIcons.icon: the Premier League's lion, never its
         * name) in its colours (compIcon) and in white (compLight).
         */
        public String comp = "", compSlug = "";
        public Bitmap compLogo, compDark, compIcon, compLight;
        public int[] compShades = {KitBoards.SKY_TOP, KitBoards.SKY_FOOT};
        public String venue = "", city = "";
        public long start;
        public ZoneId zone = ZoneId.systemDefault();
        /** On now (Coming up's panel of a game being played): LIVE NOW in its day's place. */
        public boolean live;
        /** The channel: its logo (the 4K one where there is one), else its name in words. */
        public String channel = "";
        public Bitmap channelLogo;
        /** The channel's logo for a light wall (onLight) in channelInk, made once from channelOf; null when it is the logo as it is. */
        private Bitmap channelLight, channelOf;
        private int channelInk;
        /** The ground at night (Stadiums), and the worker's plate for this look (PosterArt); null for none. */
        public Bitmap stadium, plate;
        /**
         * The plate is a full-art one (people: the user's own poster picture with the players in it, its lettering taken
         * off): the look draws only its words over it, in the picture's own places; its size (the picture's; kept for the
         * card reveal's moment, drawn when the picture is let go) and the part of it to keep in sight when a poster's shape
         * crops it (keep: x0, y0, x1, y1 fractions; null: the look's words).
         */
        public boolean people;
        /** The full-art plate was drawn by the poster service (PosterArt.Plate.drawn): its words get the ground they need (guard). */
        public boolean drawn;
        public int plateW, plateH;
        public float[] keep;
        /**
         * The sofa's words fitted to this game's drawn picture (MatchdayPoster.sofaFit: their scale, their top), measured
         * once a picture and kept for the moment made after the picture is let go (words).
         */
        float[] fit;
        Bitmap fitFor;

        public void recycle() {
            home.recycle();
            away.recycle();
            for (Bitmap b : new Bitmap[]{compLogo, compDark, compIcon, compLight, channelLogo, channelLight, stadium, plate}) FixturePoster.free(b);
            compLogo = compDark = compIcon = compLight = channelLogo = channelLight = channelOf = stadium = plate = null;
            fitFor = null;
        }

        /**
         * The channel's logo for a light wall, see-through as it is (no pill under it): its light lettering on nothing in
         * ink (onLight), read at most ON_LIGHT_MOST across; the logo itself when it has none, or cannot be read.
         */
        Bitmap channelOnLight(int ink) {
            Bitmap b = channelLogo;
            if (b == null || b.isRecycled()) return b;
            if (channelOf == b && channelInk == ink) return channelLight != null && !channelLight.isRecycled() ? channelLight : b;
            FixturePoster.free(channelLight);
            channelLight = null;
            channelOf = b;
            channelInk = ink;
            try {
                Bitmap soft = b.getConfig() == Bitmap.Config.HARDWARE ? b.copy(Bitmap.Config.ARGB_8888, false) : b;
                if (soft == null) return b;
                int w = Math.min(ON_LIGHT_MOST, soft.getWidth()), h = Math.max(1, Math.round(soft.getHeight() * w / (float) soft.getWidth()));
                Bitmap small = soft.getWidth() == w ? soft : Bitmap.createScaledBitmap(soft, w, h, true);
                int[] px = new int[w * h];
                small.getPixels(px, 0, w, 0, 0, w, h);
                if (small != b) small.recycle();
                if (soft != b && soft != small) soft.recycle();
                int[] out = onLight(px, w, h, ink);
                if (out != px) channelLight = Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888);
            } catch (RuntimeException | OutOfMemoryError e) {
                channelLight = null;
            }
            return channelLight != null ? channelLight : b;
        }

        /** The competition's mark for a dark ground: its icon in white, else its whole logo for dark grounds. */
        Bitmap markLight() {
            return compLight != null ? compLight : compDark != null ? compDark : compLogo;
        }

        /** Its whole logo for a dark ground, else its icon in white. */
        Bitmap logoDark() {
            return compDark != null ? compDark : compLight != null ? compLight : compLogo;
        }

        /** Its whole logo for a light ground (its own colours), else its icon in its colours. */
        Bitmap logoLight() {
            return compLogo != null ? compLogo : compIcon != null ? compIcon : compDark;
        }

        /** Its icon in its own colours (a light ground beside its name), else its whole logo. */
        Bitmap iconLight() {
            return compIcon != null ? compIcon : compLogo;
        }
    }

    // ---- whether a look can be made ------------------------------------------------------------------------------------

    /** A cut-out for the sofa shows him this many eye-widths below his eyes at least (his shoulders: the sofa hides the cut). */
    static final float SOFA_BELOW = 2.2f;

    /** Pure: whether a photo will do for a look (a cut-out where the look needs one; the sofa's with his shoulders in it). */
    public static boolean usable(PosterTheme t, Pic p) {
        if (p == null || p.photo == null || p.photo.isRecycled() || p.ed <= 0f) return false;
        if (PosterLooks.cutoutsOnly(t) && !p.cutout) return false;
        return t != PosterTheme.EDITORIAL_CHESTERFIELD || p.below >= SOFA_BELOW * p.ed;
    }

    /**
     * Pure: a side's photos for a look, best player first, at most its players a side: for each player the pose the look
     * wants (wanted) when the worker sent it and it will do, else the photo the app found (usable either way).
     */
    static List<Pic> pics(PosterTheme t, Side s) {
        List<Pic> out = new ArrayList<>();
        boolean home = s.home;
        for (Pic p : s.pics) {
            if (out.size() >= t.perSide) break;
            Pic use = null;
            for (String pose : wanted(t, home, out.size())) {
                Pic alt = pose.equals(p.pose) ? p : p.poses.get(pose);
                if (usable(t, alt)) {
                    use = alt;
                    break;
                }
            }
            if (use == null && usable(t, p)) use = p;
            if (use != null) out.add(use);
        }
        return out;
    }

    /** Pure: whether a game has the photos a look needs (its players a side, each one that will do: usable). */
    public static boolean enough(PosterTheme t, Data d) {
        return t != null && d != null && t.poster() && pics(t, d.home).size() >= t.perSide && pics(t, d.away).size() >= t.perSide;
    }

    /** Pure: whether a game's poster has a full-art plate to draw its words on (people, its picture there). */
    public static boolean fullArt(Data d) {
        return d != null && d.people && d.plate != null && !d.plate.isRecycled() && d.plate.getWidth() > 0 && d.plate.getHeight() > 0;
    }

    /** Pure: whether a game's poster can be made in its look (d.theme): a full-art plate there, else the photos it needs (enough). */
    public static boolean ready(Data d) {
        return d != null && d.theme != null && d.theme.poster() && (fullArt(d) || enough(d.theme, d));
    }

    // ---- making ------------------------------------------------------------------------------------------------------

    /**
     * The poster at a moment (PRE, HT, FT, with the score as the picture shows it: -1 for not known) as a bitmap w by h,
     * its look laid out in the top contentH (the rest its ground carried on: Coming up's bar sits there). On a full-art
     * plate (fullArt) only the look's words, the plate covering the frame (cropped, never stretched: Frame's full-art
     * shape). Null when the look has neither that nor its photos. Off the main thread.
     */
    public static Bitmap make(Context c, PosterTheme t, Data d, String moment, int hs, int as, int w, int h, int contentH) {
        boolean art = t != null && t.poster() && fullArt(d);
        if (!art && !enough(t, d)) return null;
        Bitmap b = Bitmap.createBitmap(Math.max(1, w), Math.max(1, h), Bitmap.Config.ARGB_8888);
        Frame f = art ? Frame.art(c, new Canvas(b), t, d, w, h, contentH) : new Frame(c, new Canvas(b), t, d, w, h, contentH);
        f.moment = moment == null ? PRE : moment;
        f.hs = hs;
        f.as = as;
        draw(f);
        return b;
    }

    /** The look drawn into its frame: the plate, then the look's own drawing (players, words, its moment). */
    static void draw(Frame f) {
        if (f.art) {
            drawArt(f);
            return;
        }
        Canvas cv = f.cv;
        cv.save();
        cv.scale(f.s, f.s);
        if (f.base) {
            if (f.d.plate != null && !f.d.plate.isRecycled()) f.plate(f.d.plate);
            else PosterPlates.draw(f);
        }
        switch (f.t) {
            case EDITORIAL_CHESTERFIELD: sofa(f); break;
            case SPLIT_PANEL_CHIAROSCURO: split(f); break;
            case MATCHDAY_GLOW_SPLIT: glow(f); break;
            case SPLIT_GRUNGE_PROFILE: grunge(f); break;
            case MONOCHROME_FACEOFF: mono(f); break;
            case DIAGONAL_SIX_SLICE: slices(f); break;
            case WPAP_POP_ART: popArt(f); break;
            case BROADCAST_CHEVRON: chevron(f); break;
            case NEON_ENERGY_BEAM: neon(f); break;
            case BOKEH_TIERED_COLLAGE: bokeh(f); break;
            case ARENA_SPOTLIGHT_DUEL: arena(f); break;
            default: break;
        }
        cv.restore();
    }

    // ---- the frame ---------------------------------------------------------------------------------------------------

    /**
     * Where a look draws: the canvas (scaled to the design: 1080 across), the game, the moment, and the look's places from
     * its shape to the frame's (y: its quiet bands stretched for a taller frame, squeezed for a shorter one). Shared with
     * PosterPlates, which draws the plate in the same places.
     */
    static final class Frame {
        final Context c;
        final Canvas cv;
        final PosterTheme t;
        final Data d;
        final int w, h, contentH;
        /** Pixels a design unit; the look's own height, the frame's content height and its whole height, in design units. */
        final float s, lookH, hd, full;
        private final float[] fx, fy;
        String moment = PRE;
        int hs = -1, as = -1;
        /** What is drawn: everything but the moment (base), the moment (top); both for a poster made whole. */
        boolean base = true, top = true;
        /** Where the moment is drawn (design units), noted as the look is drawn. */
        final RectF slot = new RectF();
        final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG),
                pic = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        /** The game's own randomness (the same plate every time for the same game). */
        final long seed;
        /**
         * A full-art frame (art: a plate with the players in it, only the look's words drawn): its places are the plate's
         * own (1080 across it, straight down it: lookH its height), the frame's top left at (ox, oy) on it (the crop).
         */
        final boolean art;
        final float ox, oy;
        /** Design units of frame past a full-art plate before it is given a soft backdrop (less: its edges carried on), and its edges' shadow. */
        static final float MARGIN = 12f, SHADOW = 22f;

        Frame(Context c, Canvas cv, PosterTheme t, Data d, int w, int h, int contentH) {
            this.c = c;
            this.cv = cv;
            this.t = t;
            this.d = d;
            this.w = Math.max(1, w);
            this.h = Math.max(1, h);
            this.contentH = Math.max(1, Math.min(this.h, contentH));
            art = false;
            ox = oy = 0f;
            s = this.w / W;
            lookH = t.heightFor((int) W);
            hd = this.contentH / s;
            full = this.h / s;
            float[][] bands = bands(t);
            fx = new float[bands.length * 2 + 2];
            fy = new float[fx.length];
            float extra = hd - lookH, wsum = 0f;
            for (float[] b : bands) wsum += b[2];
            float q = 0f, prev = 0f;
            int n = 0;
            fx[n] = 0f;
            fy[n++] = 0f;
            for (float[] b : bands) {
                q += (b[0] - prev) * lookH;
                fx[n] = b[0];
                fy[n++] = q;
                float len = (b[1] - b[0]) * lookH;
                q += Math.max(len * 0.2f, len + (wsum > 0f ? extra * b[2] / wsum : 0f));
                fx[n] = b[1];
                fy[n++] = q;
                prev = b[1];
            }
            q += (1f - prev) * lookH;
            fx[n] = 1f;
            fy[n] = q;
            float k = q > 0f ? hd / q : 1f;
            for (int i = 0; i < fy.length; i++) fy[i] *= k;
            seed = PosterLooks.stable(d.fixtureId + "|" + t.name());
        }

        /**
         * A full-art frame w by h (its content the top contentH) for a plate with the players in it: cover (Pure: cover)
         * gives its pixels a unit, its crop's top left on the plate and the plate's height, in design units.
         */
        private Frame(Context c, Canvas cv, PosterTheme t, Data d, int w, int h, int contentH, float[] cover) {
            this.c = c;
            this.cv = cv;
            this.t = t;
            this.d = d;
            this.w = Math.max(1, w);
            this.h = Math.max(1, h);
            this.contentH = Math.max(1, Math.min(this.h, contentH));
            art = true;
            s = cover[0];
            ox = cover[1];
            oy = cover[2];
            lookH = cover[3];
            hd = oy + this.contentH / s;
            full = oy + this.h / s;
            fx = new float[]{0f, 1f};
            fy = new float[]{0f, lookH};
            seed = PosterLooks.stable(d.fixtureId + "|" + t.name());
        }

        /**
         * The full-art frame of a game's look (its plate's own shape: the picture's size, else plateW by plateH, else the
         * look's), covering w by contentH and cropped round the part to keep (the plate's, with the look's words: cover).
         */
        static Frame art(Context c, Canvas cv, PosterTheme t, Data d, int w, int h, int contentH) {
            boolean pic = d.plate != null && !d.plate.isRecycled();
            float pw = pic ? d.plate.getWidth() : d.plateW, ph = pic ? d.plate.getHeight() : d.plateH;
            if (pw <= 0f || ph <= 0f) {
                pw = t.aspectW;
                ph = t.aspectH;
            }
            int ch = Math.max(1, Math.min(Math.max(1, h), contentH));
            return new Frame(c, cv, t, d, w, h, ch, cover(t, pw, ph, Math.max(1, w), ch, keepFor(t, d)));
        }

        /** The part of a game's full-art plate to keep in sight: its own, and the sofa's words where they were moved up a drawn picture. */
        static float[] keepFor(PosterTheme t, Data d) {
            if (t != PosterTheme.EDITORIAL_CHESTERFIELD || !d.drawn) return d.keep;
            float[] fit = sofaFit(d);
            if (fit[1] >= WORDS_TOP) return d.keep;
            float[] k = d.keep == null ? wordsBox(t) : d.keep;
            return new float[]{k[0], Math.min(k[1], fit[1]), k[2], k[3]};
        }

        /**
         * A full-art plate drawn whole in its places (never stretched, never mirrored), over the whole frame. Where the frame
         * shows more of the screen than the plate has (a plate narrower or shorter than a fixed panel's shape, Coming up's
         * bar below it), the plate itself made soft behind (backdrop) with a shadow at its edges; a sliver less than that,
         * its edge rows and columns carried on (a clamped shader).
         */
        void fullPlate(Bitmap p) {
            if (p == null || p.isRecycled()) return;
            float x0 = ox, y0 = oy, x1 = ox + w / s, y1 = oy + h / s;
            boolean wider = x0 < -MARGIN || x1 > W + MARGIN, longer = y0 < -MARGIN || y1 > lookH + MARGIN;
            Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
            if ((wider || longer) && backdrop(p, x0, y0, x1, y1)) {
                cv.drawBitmap(p, null, new RectF(0f, 0f, W, lookH), paint);
                if (x0 < -MARGIN) edgeShadow(0f, 0f, -SHADOW, lookH, true);
                if (x1 > W + MARGIN) edgeShadow(W, 0f, W + SHADOW, lookH, true);
                if (y1 > lookH + MARGIN) edgeShadow(0f, lookH, W, lookH + SHADOW, false);
                if (y0 < -MARGIN) edgeShadow(0f, 0f, W, -SHADOW, false);
                return;
            }
            BitmapShader sh = new BitmapShader(p, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            Matrix m = new Matrix();
            m.setScale(W / p.getWidth(), lookH / p.getHeight());
            sh.setLocalMatrix(m);
            paint.setShader(sh);
            cv.drawRect(x0, y0, x1, y1, paint);
        }

        /**
         * The plate made soft behind itself, over x0..x1 by y0..y1 (design units): shrunk to a few dozen pixels and drawn
         * back large (a blur for next to nothing), covering the frame, a little darker. False when it cannot be made.
         */
        private boolean backdrop(Bitmap p, float x0, float y0, float x1, float y1) {
            Bitmap small = null, tiny = null;
            try {
                int sw = Math.max(8, p.getWidth() / 8), sh = Math.max(8, p.getHeight() / 8);
                small = Bitmap.createScaledBitmap(p, sw, sh, true);
                tiny = Bitmap.createScaledBitmap(small, Math.max(4, sw / 4), Math.max(4, sh / 4), true);
                float fw = x1 - x0, fh = y1 - y0, k = Math.max(fw / tiny.getWidth(), fh / tiny.getHeight());
                float dw = tiny.getWidth() * k, dh = tiny.getHeight() * k, cx = (x0 + x1) / 2f, cy = (y0 + y1) / 2f;
                cv.drawBitmap(tiny, null, new RectF(cx - dw / 2f, cy - dh / 2f, cx + dw / 2f, cy + dh / 2f), new Paint(Paint.FILTER_BITMAP_FLAG));
                fill.setShader(null);
                fill.setColor(0x80000000);
                cv.drawRect(x0, y0, x1, y1, fill);
                return true;
            } catch (RuntimeException | OutOfMemoryError e) {
                return false;
            } finally {
                if (tiny != null && tiny != small && tiny != p) tiny.recycle();
                if (small != null && small != p) small.recycle();
            }
        }

        /**
         * A soft shadow cast out from the plate's edge: the strip (ax, ay) to (bx, by), darkest at a (the edge), clear at b;
         * along x (sideways: a side edge) or along y (the top or the foot).
         */
        private void edgeShadow(float ax, float ay, float bx, float by, boolean sideways) {
            LinearGradient g = sideways ? new LinearGradient(ax, 0f, bx, 0f, 0x73000000, 0, Shader.TileMode.CLAMP)
                    : new LinearGradient(0f, ay, 0f, by, 0x73000000, 0, Shader.TileMode.CLAMP);
            fill.setShader(g);
            cv.drawRect(Math.min(ax, bx), Math.min(ay, by), Math.max(ax, bx), Math.max(ay, by), fill);
            fill.setShader(null);
        }

        /** A height on a full-art plate: a fraction of it, in design units. */
        float hy(float frac) {
            return frac * lookH;
        }

        /** The look's place f (a fraction of its own height) in the frame, design units. */
        float y(float f) {
            int last = fx.length - 1;
            if (f <= 0f) return f * (fy[1] - fy[0]) / Math.max(1e-6f, fx[1] - fx[0]);
            if (f >= 1f) return fy[last] + (f - 1f) * (fy[last] - fy[last - 1]) / Math.max(1e-6f, fx[last] - fx[last - 1]);
            for (int i = 1; i <= last; i++) {
                if (f <= fx[i]) {
                    float span = fx[i] - fx[i - 1];
                    return span <= 0f ? fy[i] : fy[i - 1] + (f - fx[i - 1]) / span * (fy[i] - fy[i - 1]);
                }
            }
            return fy[last];
        }

        /** The look's place across (a fraction of its width), design units. */
        float x(float f) {
            return f * W;
        }

        /** The worker's plate, its rows laid along the frame's places (its quiet bands stretched as the look's), and below. */
        void plate(Bitmap p) {
            Rect src = new Rect();
            RectF dst = new RectF();
            int ph = p.getHeight(), pw = p.getWidth();
            pic.setAlpha(255);
            pic.setColorFilter(null);
            for (int i = 1; i < fx.length; i++) {
                int a = Math.round(fx[i - 1] * ph), b = Math.round(fx[i] * ph);
                if (b <= a) continue;
                src.set(0, a, pw, b);
                dst.set(0f, fy[i - 1], W, fy[i]);
                cv.drawBitmap(p, src, dst, pic);
            }
            if (full > hd + 0.5f) {
                // below the look (Coming up's bar): its foot row carried on
                src.set(0, ph - 2, pw, ph);
                dst.set(0f, hd - 1f, W, full);
                cv.drawBitmap(p, src, dst, pic);
            }
        }

        /** Whether the moment is drawn now, its place noted (design units, from the frame's top left) either way. */
        boolean moment(float l, float t0, float r, float b) {
            if (slot.isEmpty()) slot.set(l - ox, t0 - oy, r - ox, b - oy);
            else slot.union(l - ox, t0 - oy, r - ox, b - oy);
            return top;
        }

        // ---- words ----

        /**
         * Words drawn on one line at a baseline: in a face at a size, shrunk to fit maxW (0: as they are); align -1 left
         * of x, 0 about it, 1 right of it. Their width as drawn.
         */
        float text(String s0, float x0, float y0, float size, String font, int colour, int align, float spacing, float maxW) {
            if (s0 == null || s0.isEmpty()) return 0f;
            set(size, font, colour, spacing);
            float tw = ink.measureText(s0);
            if (maxW > 0f && tw > maxW) {
                ink.setTextSize(size * maxW / tw);
                tw = ink.measureText(s0);
            }
            float left = align < 0 ? x0 : align == 0 ? x0 - tw / 2f : x0 - tw;
            cv.drawText(s0, left, y0, ink);
            return tw;
        }

        /** The words' width in a face at a size. */
        float measure(String s0, float size, String font, float spacing) {
            if (s0 == null || s0.isEmpty()) return 0f;
            set(size, font, 0xFF000000, spacing);
            return ink.measureText(s0);
        }

        void set(float size, String font, int colour, float spacing) {
            ink.setTypeface(face(c, font));
            ink.setTextSize(size);
            ink.setLetterSpacing(spacing);
            ink.setColor(colour);
            ink.setTextSkewX(0f);
            ink.setTextScaleX(1f);
            ink.setStyle(Paint.Style.FILL);
            ink.setShader(null);
        }

        /** A soft shadow (or glow) under the words drawn next; radius 0 takes it off. */
        void shadow(float radius, float dy, int colour) {
            if (radius <= 0f) ink.clearShadowLayer();
            else ink.setShadowLayer(radius, 0f, dy, colour);
        }

        // ---- pictures ----

        /**
         * A picture (a crest, a logo) fitted inside maxW by maxH about (cx, cy), its see-through edges left off; the place
         * drawn, or null without one.
         */
        RectF fit(Bitmap b, float cx, float cy, float maxW, float maxH, int alpha, ColorFilter cf) {
            if (b == null || b.isRecycled()) return null;
            Rect src = solid(b);
            if (src == null) return null;
            float k = Math.min(maxW / src.width(), maxH / src.height());
            float dw = src.width() * k, dh = src.height() * k;
            RectF dst = new RectF(cx - dw / 2f, cy - dh / 2f, cx + dw / 2f, cy + dh / 2f);
            pic.setAlpha(alpha);
            pic.setColorFilter(cf);
            cv.drawBitmap(b, src, dst, pic);
            pic.setColorFilter(null);
            pic.setAlpha(255);
            return dst;
        }

        /** Its size if fitted inside maxW by maxH ({w, h}; {0, 0} without one). */
        float[] fitSize(Bitmap b, float maxW, float maxH) {
            if (b == null || b.isRecycled()) return new float[]{0f, 0f};
            Rect src = solid(b);
            if (src == null) return new float[]{0f, 0f};
            float k = Math.min(maxW / src.width(), maxH / src.height());
            return new float[]{src.width() * k, src.height() * k};
        }

        /** A photo placed by his eyes: their middle at (ex, ey), gap apart (design units). */
        Matrix at(Pic p, float ex, float ey, float gap) {
            float k = gap / p.ed;
            Matrix m = new Matrix();
            m.setScale(k, k);
            m.postTranslate(ex - p.cx * k, ey - p.cy * k);
            return m;
        }

        /** A photo drawn where m puts it, in a colour look (null: as it is), at alpha. */
        void photo(Pic p, Matrix m, ColorFilter cf, int alpha) {
            pic.setColorFilter(cf);
            pic.setAlpha(alpha);
            cv.drawBitmap(p.photo, m, pic);
            pic.setColorFilter(null);
            pic.setAlpha(255);
        }

        /** A soft glow round a cut-out (its shape blurred, in a colour) where m puts it; nothing for a match photo. */
        void glowBehind(Pic p, Matrix m, int colour, float radius, float dx, float dy) {
            if (!p.cutout) return;
            Bitmap mk = p.mask();
            if (mk == null) return;
            float k = p.ed > 0f ? m.mapRadius(1f) : 1f;
            Paint g = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            g.setColor(colour);
            g.setMaskFilter(new BlurMaskFilter(Math.max(0.5f, radius / Math.max(1e-3f, k)), BlurMaskFilter.Blur.NORMAL));
            Matrix mm = new Matrix(m);
            mm.postTranslate(dx, dy);
            cv.drawBitmap(mk, mm, g);
        }

        /** The layer drawn since saveLayer faded out from y0 (solid) to y1 (gone), top to bottom (or up when y1 < y0). */
        void fade(float l, float t0, float r, float b, float y0, float y1) {
            Paint p = new Paint();
            p.setShader(new LinearGradient(0f, y0, 0f, y1, 0xFFFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
            p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
            // a little past the place's edges: no fraction of a pixel left unfaded at a layer's edge
            cv.drawRect(l - 2f, t0 - 2f, r + 2f, b + 2f, p);
        }

        /** The layer drawn since saveLayer faded out across, from x0 (solid) to x1 (gone). */
        void fadeAcross(float l, float t0, float r, float b, float x0, float x1) {
            Paint p = new Paint();
            p.setShader(new LinearGradient(x0, 0f, x1, 0f, 0xFFFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
            p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
            cv.drawRect(l - 2f, t0 - 2f, r + 2f, b + 2f, p);
        }

        /**
         * The channel's logo with LIVE ON before it, about cx at y (its middle). light: on a light wall, where the logo is
         * see-through as it is, its light lettering in the wall's dark ink (Data.channelOnLight), never on a pill.
         */
        void liveOn(float cx, float cy, float logoH, int ink0, boolean light, float maxW) {
            String lead = "LIVE ON";
            float size = logoH * 0.46f;
            float lw = measure(lead, size, MONT6, 0.06f);
            Bitmap mark = light ? d.channelOnLight(ON_LIGHT_INK) : d.channelLogo;
            float[] ls = fitSize(mark, logoH * 4.2f, logoH);
            boolean logo = ls[0] > 0f;
            String name = logo ? "" : d.channel.toUpperCase(Locale.ROOT);
            float nw = logo ? ls[0] : measure(name, size * 1.1f, MONT8, 0.02f);
            float gap = logoH * 0.3f, total = lw + gap + nw;
            float k = maxW > 0f && total > maxW ? maxW / total : 1f;
            float x0 = cx - total * k / 2f;
            text(lead, x0, cy + size * k * 0.36f, size * k, MONT6, ink0, -1, 0.06f, 0f);
            float nx = x0 + (lw + gap) * k;
            if (logo) {
                fit(mark, nx + ls[0] * k / 2f, cy, ls[0] * k, logoH * k, 255, null);
            } else if (!name.isEmpty()) {
                text(name, nx, cy + size * k * 0.4f, size * 1.1f * k, MONT8, ink0, -1, 0.02f, 0f);
            }
        }

        /**
         * LIVE ON (size, in font and ink0, a little narrower) then the channel's logo fitted in logoW by logoH, the two about
         * cx at cy (their middle), no wider than maxW; the channel's name without a logo. wall: the dark ink a logo's light
         * lettering takes on a light wall (Data.channelOnLight: the logo see-through, never on a pill); 0 on a dark ground,
         * the logo as it is. The full-art posters'.
         */
        void liveOnArt(float cx, float cy, float size, String font, float logoW, float logoH, int ink0, int wall, float maxW) {
            String lead = "LIVE ON";
            float sx = 0.92f;
            float lw = squeezedWidth(lead, size, font, sx);
            Bitmap mark = wall != 0 ? d.channelOnLight(wall) : d.channelLogo;
            float[] ls = fitSize(mark, logoW, logoH);
            boolean logo = ls[0] > 0f;
            String name = logo ? "" : d.channel.toUpperCase(Locale.ROOT);
            float nw = logo ? ls[0] : measure(name, size * 1.05f, MONT8, 0.02f);
            float gap = size * 0.55f, total = lw + gap + nw;
            float k = maxW > 0f && total > maxW ? maxW / total : 1f;
            float x0 = cx - total * k / 2f;
            squeezed(lead, x0, cy + size * k * 0.36f, size * k, font, ink0, -1, sx, 0f, 0f);
            float nx = x0 + (lw + gap) * k;
            if (logo) {
                fit(mark, nx + ls[0] * k / 2f, cy, ls[0] * k, ls[1] * k, 255, null);
            } else if (!name.isEmpty()) {
                text(name, nx, cy + size * k * 0.38f, size * 1.05f * k, MONT8, ink0, -1, 0.02f, 0f);
            }
        }

        /**
         * Words squeezed across (scaleX of their width, the height kept) and made bolder (bold: a stroke round them, that
         * share of their size; 0 for none), about x (align as text), squeezed further to maxW; their width. The full-art
         * posters' words, in the narrower letters of the pictures' own.
         */
        float squeezed(String s0, float x0, float y0, float size, String font, int colour, int align, float scaleX, float bold, float maxW) {
            if (s0 == null || s0.isEmpty()) return 0f;
            set(size, font, colour, 0f);
            ink.setTextScaleX(scaleX);
            if (bold > 0f) {
                ink.setStyle(Paint.Style.FILL_AND_STROKE);
                ink.setStrokeWidth(size * bold);
            }
            float tw = ink.measureText(s0);
            if (maxW > 0f && tw > maxW) {
                ink.setTextScaleX(scaleX * maxW / tw);
                tw = maxW;
            }
            float x = align < 0 ? x0 : align > 0 ? x0 - tw : x0 - tw / 2f;
            cv.drawText(s0, x, y0, ink);
            ink.setTextScaleX(1f);
            ink.setStyle(Paint.Style.FILL);
            return tw;
        }

        /** How wide squeezed draws words (no maxW). */
        float squeezedWidth(String s0, float size, String font, float scaleX) {
            if (s0 == null || s0.isEmpty()) return 0f;
            set(size, font, 0xFF000000, 0f);
            ink.setTextScaleX(scaleX);
            float tw = ink.measureText(s0);
            ink.setTextScaleX(1f);
            return tw;
        }

        /** The channel's logo alone (else its name) fitted in a box about (cx, cy). */
        void channel(float cx, float cy, float maxW, float maxH, int ink0) {
            if (fit(d.channelLogo, cx, cy, maxW, maxH, 255, null) == null && !d.channel.isEmpty()) {
                text(d.channel.toUpperCase(Locale.ROOT), cx, cy + maxH * 0.3f, maxH * 0.8f, MONT8, ink0, 0, 0.02f, maxW);
            }
        }

        Random random(int salt) {
            return new Random(seed * 31 + salt);
        }
    }

    /**
     * The quiet bands of each look ({from, to, weight}, fractions of its height, in order) that take up a taller frame
     * (the weights share it), or give up a shorter one: never across the photos' faces or the words.
     */
    static float[][] bands(PosterTheme t) {
        switch (t) {
            case EDITORIAL_CHESTERFIELD: return new float[][]{{0.00f, 0.04f, 0.40f}, {0.442f, 0.452f, 0.60f}};
            case SPLIT_PANEL_CHIAROSCURO: return new float[][]{{0.78f, 0.92f, 1f}};
            case MATCHDAY_GLOW_SPLIT: return new float[][]{{0.27f, 0.31f, 0.4f}, {0.84f, 0.96f, 0.6f}};
            case SPLIT_GRUNGE_PROFILE: return new float[][]{{0.00f, 0.06f, 0.3f}, {0.66f, 0.76f, 0.7f}};
            case MONOCHROME_FACEOFF: return new float[][]{{0.60f, 0.68f, 1f}};
            case DIAGONAL_SIX_SLICE: return new float[][]{{0.00f, 0.03f, 0.3f}, {0.74f, 0.84f, 0.7f}};
            case WPAP_POP_ART: return new float[][]{{0.12f, 0.15f, 0.5f}, {0.82f, 0.86f, 0.5f}};
            case BROADCAST_CHEVRON: return new float[][]{{0.62f, 0.70f, 1f}};
            case NEON_ENERGY_BEAM: return new float[][]{{0.03f, 0.06f, 0.3f}, {0.72f, 0.78f, 0.7f}};
            case BOKEH_TIERED_COLLAGE: return new float[][]{{0.00f, 0.03f, 0.3f}, {0.70f, 0.78f, 0.7f}};
            case ARENA_SPOTLIGHT_DUEL: return new float[][]{{0.03f, 0.08f, 0.3f}, {0.72f, 0.80f, 0.7f}};
            default: return new float[][]{{0.40f, 0.60f, 1f}};
        }
    }

    // ---- fonts, words, colours ---------------------------------------------------------------------------------------

    static final String BARLOW8 = "BarlowCondensed-800.ttf", BARLOW7 = "BarlowCondensed-700.ttf", SEMI7 = "BarlowSemiCondensed-700.ttf",
            MONT8 = "Montserrat-800.ttf", MONT7 = "Montserrat-700.ttf", MONT6 = "Montserrat-600.ttf", MONT5 = "Montserrat-500.ttf",
            KHAND7 = "Khand-700.ttf", INTER6 = "Inter-600.ttf", INTER5 = "Inter-500.ttf";
    private static final Map<String, Typeface> FACES = new HashMap<>();

    /** One of the broadcast fonts (overlays/assets/broadcast/fonts), read once; the system's bold if it cannot be. */
    static synchronized Typeface face(Context c, String file) {
        Typeface t = FACES.get(file);
        if (t != null) return t;
        try {
            t = Typeface.createFromAsset(c.getAssets(), "broadcast/fonts/" + file);
        } catch (RuntimeException e) {
            t = Typeface.DEFAULT_BOLD;
        }
        FACES.put(file, t);
        return t;
    }

    /** Pure: the words in capitals (the UK's way). */
    static String up(String s) {
        return s == null ? "" : s.trim().toUpperCase(Locale.UK);
    }

    private static ZonedDateTime when(Data d) {
        return Instant.ofEpochMilli(d.start).atZone(d.zone == null ? ZoneId.systemDefault() : d.zone);
    }

    /** Pure: the day in full ("SUNDAY, DECEMBER 20"); LIVE NOW for a game on now; "" without a time. */
    static String dayLong(Data d) {
        if (d.live) return "LIVE NOW";
        if (d.start <= 0) return "";
        ZonedDateTime z = when(d);
        return up(z.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.UK) + ", " + z.getMonth().getDisplayName(TextStyle.FULL, Locale.UK)
                + " " + z.getDayOfMonth());
    }

    /** Pure: the month and day ("DECEMBER 20"). */
    static String monthDay(Data d) {
        if (d.start <= 0) return "";
        ZonedDateTime z = when(d);
        return up(z.getMonth().getDisplayName(TextStyle.FULL, Locale.UK) + " " + z.getDayOfMonth());
    }

    /** Pure: the short date ("DEC 20") and the day of the week ("SUNDAY"). */
    static String[] dayStack(Data d) {
        if (d.start <= 0) return new String[]{"", ""};
        ZonedDateTime z = when(d);
        return new String[]{up(z.getMonth().getDisplayName(TextStyle.SHORT, Locale.UK) + " " + z.getDayOfMonth()),
                up(z.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.UK))};
    }

    /** Pure: the start on the 24-hour clock ("21:00"), as the UK's posters have it; "" without a time. */
    static String clock(Data d) {
        if (d.start <= 0) return "";
        ZonedDateTime z = when(d);
        return String.format(Locale.UK, "%02d:%02d", z.getHour(), z.getMinute());
    }

    /** Pure: what a sport's start is called (KICK OFF, TIP OFF, LIGHTS OUT...). */
    static String startWord(String sport) {
        if (ComingUp.NBA.equals(sport)) return "TIP OFF";
        if (ComingUp.F1.equals(sport)) return "LIGHTS OUT";
        if (ComingUp.FIGHT.equals(sport)) return "MAIN EVENT";
        if (ComingUp.TENNIS.equals(sport) || ComingUp.GOLF.equals(sport) || ComingUp.CRICKET.equals(sport)) return "START";
        return "KICK OFF";
    }

    /** Pure: the day and the start in one line ("SUNDAY, DECEMBER 20 • 21:00 KICK OFF"); LIVE NOW for a game on now. */
    static String dayAndStart(Data d) {
        if (d.live) return "LIVE NOW";
        String day = dayLong(d), c = clock(d);
        if (day.isEmpty()) return c.isEmpty() ? "" : c + " " + startWord(d.sport);
        return day + "  \u2022  " + c + " " + startWord(d.sport);
    }

    /** Pure: a side's name as a poster says it at most chars long: its name, else its short name, else its code. */
    static String nameFor(Side s, int chars) {
        String n = up(s.name);
        if (n.length() <= chars || s.shortName.isEmpty() && s.code.isEmpty() && shortened(n).equals(n)) return n;
        String sh = up(s.shortName.isEmpty() ? shortened(s.name) : s.shortName);
        if (!sh.isEmpty() && sh.length() <= chars) return sh;
        return s.code.isEmpty() ? (sh.isEmpty() ? n : sh) : up(s.code);
    }

    /** Pure: a club's name as broadcasters shorten it ("Manchester United" -> "Man United"); the name as it is otherwise. */
    static String shortened(String name) {
        String n = name == null ? "" : name.trim();
        return n.regionMatches(true, 0, "Manchester ", 0, 11) && n.length() > 11 ? n.substring(0, 3) + n.substring(10) : n;
    }

    /** Pure: a side's short code ("LIV"): its own, else its name's first three letters. */
    static String codeOf(Side s) {
        if (!s.code.isEmpty()) return up(s.code);
        String n = up(s.name).replaceAll("[^A-Z]", "");
        return n.length() <= 3 ? n : n.substring(0, 3);
    }

    /**
     * A game being played, for Sports' stills (FixturePoster.setLive; never the scoreboard's card): the moment is this
     * and then its label ("live:LIVE 67'"), drawn where HALF TIME goes.
     */
    static final String LIVE = "live:";

    /** Pure: the label of a moment (HALF TIME, FULL TIME, a live game's own), null before kick-off. */
    static String label(String moment) {
        if (moment != null && moment.startsWith(LIVE)) return moment.length() > LIVE.length() ? moment.substring(LIVE.length()) : "LIVE";
        return HT.equals(moment) ? "HALF TIME" : FT.equals(moment) ? "FULL TIME" : null;
    }

    /** Pure: the score as the posters say it ("1 – 0"), null when it is not known. */
    static String score(int hs, int as) {
        return hs >= 0 && as >= 0 ? FixturePoster.scoreWords(hs, as) : null;
    }

    /** Pure: a colour with an alpha. */
    static int a(int c, int alpha) {
        return Math.max(0, Math.min(255, alpha)) << 24 | (c & 0xFFFFFF);
    }

    static int mix(int x, int y, float k) {
        return FixturePoster.mix(x, y, k);
    }

    /** Pure: a colour's relative luminance (WCAG's, 0 to 1). */
    static double lum(int c) {
        double[] ch = {((c >> 16) & 0xFF) / 255.0, ((c >> 8) & 0xFF) / 255.0, (c & 0xFF) / 255.0};
        for (int i = 0; i < 3; i++) ch[i] = ch[i] <= 0.03928 ? ch[i] / 12.92 : Math.pow((ch[i] + 0.055) / 1.055, 2.4);
        return 0.2126 * ch[0] + 0.7152 * ch[1] + 0.0722 * ch[2];
    }

    /** Pure: the contrast of two colours (WCAG's, 1 to 21). */
    static double contrast(int x, int y) {
        double a = lum(x), b = lum(y);
        return (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05);
    }

    /** Pure: a kit's colour made readable on a ground (lifted toward white on a dark one, deepened on a light one). */
    static int readable(int c, int ground, double least) {
        int out = 0xFF000000 | c;
        boolean dark = lum(ground) < 0.4;
        for (int i = 0; i < 12 && contrast(out, ground) < least; i++) out = mix(out, dark ? 0xFFFFFFFF : 0xFF000000, 0.18f);
        return out;
    }

    /** Pure: whether a colour is light (a white or yellow kit). */
    static boolean light(int c) {
        return lum(c) > 0.45;
    }

    /** Share of a crest's solid area its whitened version may cover before it reads as a white blob. */
    static final float BLOB = 0.6f;

    /**
     * Pure: a crest in white lines for a dark ground, as the designers' posters draw one: whitened as the app's other
     * posters (FixturePoster.whiten), unless that covers over BLOB of it (a crest filled light, City's sky-blue disc in its
     * white ring, comes out a white blob with its lettering cut out of it). Then one of two, each only when it makes between
     * a tenth and half of the crest: its dark lines and lettering in white over a see-through fill, or everything off its
     * commonest colour in white (offGround) when that keeps more of it: Villa's yellow lion on sky blue is no dark line, and
     * dark lines alone leave its shield empty. A one-colour mark stays solid white.
     */
    static int[] lineArt(int[] argb) {
        int[] white = FixturePoster.whiten(argb);
        if (FixturePoster.lightShare(argb) < FixturePoster.MARK || cover(white, argb) <= BLOB) return white;
        int[] dark = new int[argb.length];
        for (int i = 0; i < argb.length; i++) {
            int a = argb[i] >>> 24;
            int keep = Math.max(0, Math.min(255, Math.round((150 - FixturePoster.luma(argb[i])) * 2.2f)));
            dark[i] = (a * keep / 255) << 24 | 0xFFFFFF;
        }
        int[] off = offGround(argb);
        float cd = cover(dark, argb), co = off == null ? 0f : cover(off, argb);
        boolean okd = cd >= 0.1f && cd <= 0.5f, oko = co >= 0.1f && co <= 0.5f;
        if (oko && (!okd || co > cd)) return off;
        return okd ? dark : white;
    }

    /**
     * Pure: a crest in white wherever its colour is away from its commonest colour (its ground, found to 4 bits a channel
     * among its solid pixels), that ground see-through; a colour 40 or nearer the ground (a shaded fill) is ground too, and
     * the white is whole from 104 away. Null for a crest with no solid pixel.
     */
    static int[] offGround(int[] argb) {
        int[] n = new int[4096];
        for (int c : argb) if ((c >>> 24) > 128) n[bucket(c)]++;
        int most = -1;
        for (int i = 0; i < n.length; i++) if (n[i] > 0 && (most < 0 || n[i] > n[most])) most = i;
        if (most < 0) return null;
        long r = 0, g = 0, b = 0;
        for (int c : argb) {
            if ((c >>> 24) <= 128 || bucket(c) != most) continue;
            r += (c >> 16) & 0xFF;
            g += (c >> 8) & 0xFF;
            b += c & 0xFF;
        }
        float gr = r / (float) n[most], gg = g / (float) n[most], gb = b / (float) n[most];
        int[] out = new int[argb.length];
        for (int i = 0; i < argb.length; i++) {
            int c = argb[i];
            float dr = ((c >> 16) & 0xFF) - gr, dg = ((c >> 8) & 0xFF) - gg, db = (c & 0xFF) - gb;
            int keep = Math.max(0, Math.min(255, Math.round(((float) Math.sqrt(dr * dr + dg * dg + db * db) - 40f) * 4f)));
            out[i] = ((c >>> 24) * keep / 255) << 24 | 0xFFFFFF;
        }
        return out;
    }

    /** Pure: a colour's place among 4,096, by the top 4 bits of each channel. */
    private static int bucket(int c) {
        return ((c >> 20) & 0xF) << 8 | ((c >> 12) & 0xF) << 4 | ((c >> 4) & 0xF);
    }

    /** Pure: how much of a crest's solid pixels (argb's, alpha over 128) its white version covers, by its alpha (0 to 1). */
    static float cover(int[] white, int[] argb) {
        long solid = 0, sum = 0;
        for (int i = 0; i < argb.length; i++) {
            if ((argb[i] >>> 24) <= 128) continue;
            solid += 255;
            sum += white[i] >>> 24;
        }
        return solid == 0 ? 0f : sum / (float) solid;
    }

    /**
     * Pure: whether a logo has light lettering on nothing (a channel's logo for dark grounds: TNT's white SPORTS 1 beside
     * its disc, DAZN's white lines, Sky's white words), which needs a dark pill on a light wall: under 72% of its box solid
     * (not a logo with its own ground, Premier Sports' black box), a fifth or more of its solid pixels light and under a
     * quarter near black (not dark lettering with a light touch).
     */
    static boolean lightLogo(int[] argb, int w, int h) {
        int x0 = w, y0 = h, x1 = -1, y1 = -1, solid = 0, light = 0, dark = 0;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int c = argb[y * w + x];
                if ((c >>> 24) <= 128) continue;
                solid++;
                int l = FixturePoster.luma(c);
                if (l > 160) light++;
                else if (l < 60) dark++;
                x0 = Math.min(x0, x);
                y0 = Math.min(y0, y);
                x1 = Math.max(x1, x);
                y1 = Math.max(y1, y);
            }
        }
        if (solid == 0) return false;
        float box = (x1 - x0 + 1f) * (y1 - y0 + 1f);
        return solid / box < 0.72f && light >= solid * 0.2f && dark < solid * 0.25f;
    }

    /** The widest a channel's logo is read to make its light-wall version, the dark ink its light lettering takes there. */
    static final int ON_LIGHT_MOST = 480, ON_LIGHT_INK = 0xFF101830;
    /** Share of what borders a light part of a logo that must be clear for it to be lettering on nothing. */
    static final float ON_NOTHING = 0.6f;

    /**
     * Pure: a channel's logo for a light wall, see-through as it is: each light part of it (white or light grey, joined
     * up) that stands on nothing, ON_NOTHING or more of what borders it clear (Sky's "main event", TNT's SPORTS, DAZN's
     * lines: lost on a light wall), in ink instead, its own alpha kept. Light lettering on the logo's own colour (Sky's
     * SPORTS in its red box), a shine inside a coloured letter and everything else stay as they are. The same array when
     * nothing in it changes.
     */
    static int[] onLight(int[] argb, int w, int h, int ink) {
        int n = w * h;
        if (argb == null || n <= 0 || argb.length < n) return argb;
        byte[] kind = new byte[n];                    // 0 clear, 1 light and without colour, 2 anything else there
        boolean any = false;
        for (int i = 0; i < n; i++) {
            int c = argb[i];
            if ((c >>> 24) <= 24) continue;
            int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
            boolean light = FixturePoster.luma(c) > 165 && Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b)) <= 48;
            kind[i] = (byte) (light ? 1 : 2);
            any |= light;
        }
        if (!any) return argb;
        int[] out = null, queue = new int[n];
        boolean[] seen = new boolean[n];
        for (int s = 0; s < n; s++) {
            if (kind[s] != 1 || seen[s]) continue;
            int head = 0, tail = 0, clear = 0, other = 0;
            queue[tail++] = s;
            seen[s] = true;
            while (head < tail) {
                int i = queue[head++], x = i % w, y = i / w;
                for (int k = 0; k < 4; k++) {
                    int nx = x + (k == 0 ? -1 : k == 1 ? 1 : 0), ny = y + (k == 2 ? -1 : k == 3 ? 1 : 0);
                    if (nx < 0 || ny < 0 || nx >= w || ny >= h) {
                        clear++;
                        continue;
                    }
                    int j = ny * w + nx;
                    if (kind[j] == 0) clear++;
                    else if (kind[j] == 2) other++;
                    else if (!seen[j]) {
                        seen[j] = true;
                        queue[tail++] = j;
                    }
                }
            }
            if (clear < (clear + other) * ON_NOTHING) continue;
            if (out == null) out = argb.clone();
            for (int q = 0; q < tail; q++) out[queue[q]] = (argb[queue[q]] & 0xFF000000) | (ink & 0xFFFFFF);
        }
        return out == null ? argb : out;
    }

    /** lightLogo of a bitmap, read at most about 160 pixels across (false for none). */
    static boolean lightLogo(Bitmap b) {
        if (b == null || b.isRecycled()) return false;
        try {
            Bitmap s = b;
            if (b.getWidth() > 160 || b.getConfig() == Bitmap.Config.HARDWARE) {
                int w = Math.min(160, b.getWidth()), h = Math.max(1, Math.round(b.getHeight() * w / (float) b.getWidth()));
                Bitmap soft = b.getConfig() == Bitmap.Config.HARDWARE ? b.copy(Bitmap.Config.ARGB_8888, false) : b;
                s = Bitmap.createScaledBitmap(soft, w, h, true);
                if (soft != b && soft != s) soft.recycle();
            }
            int w = s.getWidth(), h = s.getHeight();
            int[] px = new int[w * h];
            s.getPixels(px, 0, w, 0, 0, w, h);
            if (s != b) s.recycle();
            return lightLogo(px, w, h);
        } catch (RuntimeException | OutOfMemoryError e) {
            return false;
        }
    }

    /**
     * Pure: a logo's own ink, the average of its solid pixels that are not near white (its lettering's colour beside it:
     * LaLiga's red, the Premier League's purple); fallback when it has none.
     */
    static int inkOf(int[] argb, int fallback) {
        long r = 0, g = 0, b = 0, n = 0;
        for (int c : argb) {
            if ((c >>> 24) < 200 || FixturePoster.luma(c) > 215) continue;
            r += (c >> 16) & 0xFF;
            g += (c >> 8) & 0xFF;
            b += c & 0xFF;
            n++;
        }
        return n == 0 ? fallback : 0xFF000000 | (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n);
    }

    /** inkOf a bitmap, read at most about 96 pixels across. */
    static int inkOf(Bitmap bm, int fallback) {
        if (bm == null || bm.isRecycled()) return fallback;
        try {
            int w = Math.min(96, bm.getWidth()), h = Math.max(1, Math.round(bm.getHeight() * w / (float) bm.getWidth()));
            Bitmap soft = bm.getConfig() == Bitmap.Config.HARDWARE ? bm.copy(Bitmap.Config.ARGB_8888, false) : bm;
            Bitmap s = soft.getWidth() == w ? soft : Bitmap.createScaledBitmap(soft, w, h, true);
            int[] px = new int[s.getWidth() * s.getHeight()];
            s.getPixels(px, 0, s.getWidth(), 0, 0, s.getWidth(), s.getHeight());
            if (s != bm) s.recycle();
            if (soft != bm && soft != s) soft.recycle();
            return inkOf(px, fallback);
        } catch (RuntimeException | OutOfMemoryError e) {
            return fallback;
        }
    }

    /** A crest in white, its own light lines kept (FixturePoster.whiten). */
    static Bitmap whiteOf(Bitmap b) {
        int w = b.getWidth(), h = b.getHeight();
        int[] px = new int[w * h];
        b.getPixels(px, 0, w, 0, 0, w, h);
        return Bitmap.createBitmap(FixturePoster.whiten(px), w, h, Bitmap.Config.ARGB_8888);
    }

    /**
     * The competition's mark in white for a dark ground, a bitmap of the caller's own, from its icon (CompIcons.icon): the
     * icon all in white where that leaves its shape (the Premier League's lion, its mane and crown see-through), else its
     * own light lines kept white over a see-through fill (whiteOf). A badge filled edge to edge (the NBA's: a white player
     * on red and blue in one rounded box) would come out all in white as a plain white box, its player gone. Null for none.
     */
    static Bitmap lightMark(CompIcons.Icon ic) {
        if (ic == null || ic.bitmap == null || ic.bitmap.isRecycled()) return null;
        try {
            Bitmap white = ic.white ? ic.solidWhite() : null;
            if (white != null && !white.isRecycled()) {
                int w = white.getWidth(), h = white.getHeight();
                int[] px = new int[w * h];
                white.getPixels(px, 0, w, 0, 0, w, h);
                if (!filled(px, w, h)) return white.copy(Bitmap.Config.ARGB_8888, false);
            }
            Bitmap src = ic.bitmap.getConfig() == Bitmap.Config.HARDWARE ? ic.bitmap.copy(Bitmap.Config.ARGB_8888, false) : ic.bitmap;
            return whiteOf(src);
        } catch (RuntimeException | OutOfMemoryError e) {
            return null;
        }
    }

    /**
     * Pure: whether a picture is one shape filled edge to edge, nothing see-through inside it: nine in ten of the rows across
     * its solid part (over half opaque) one unbroken run. All in white it shows its outline and nothing more.
     */
    static boolean filled(int[] argb, int w, int h) {
        if (argb == null || w <= 0 || h <= 0 || argb.length < w * h) return false;
        int rows = 0, single = 0;
        for (int y = 0; y < h; y++) {
            int runs = 0;
            boolean in = false;
            for (int x = 0; x < w; x++) {
                boolean on = (argb[y * w + x] >>> 24) > 128;
                if (on && !in) runs++;
                in = on;
            }
            if (runs == 0) continue;
            rows++;
            if (runs == 1) single++;
        }
        return rows > 0 && single >= rows * 0.9f;
    }

    private static final Map<Bitmap, Rect> SOLID = new java.util.WeakHashMap<>();

    /** A picture's solid part (its see-through edges left off), found once; null for none. */
    static Rect solid(Bitmap b) {
        synchronized (SOLID) {
            Rect had = SOLID.get(b);
            if (had != null) return had;
        }
        int w = b.getWidth(), h = b.getHeight();
        int[] px = new int[w * h];
        b.getPixels(px, 0, w, 0, 0, w, h);
        int x1 = w, y1 = h, x2 = -1, y2 = -1;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if ((px[y * w + x] >>> 24) > 8) {
                    if (x < x1) x1 = x;
                    if (x > x2) x2 = x;
                    if (y < y1) y1 = y;
                    if (y > y2) y2 = y;
                }
            }
        }
        Rect r = x2 < 0 ? null : new Rect(x1, y1, x2 + 1, y2 + 1);
        if (r != null) synchronized (SOLID) {
            SOLID.put(b, r);
        }
        return r;
    }

    // ---- the photos' looks (on the real photo only) ----------------------------------------------------------------

    /** Pure: a photo's colour at sat and its contrast round the middle (a little punch for a poster). */
    static ColorMatrix grade(float sat, float contrast, float lift) {
        ColorMatrix m = new ColorMatrix();
        m.setSaturation(sat);
        float off = 128f * (1f - contrast) + lift;
        ColorMatrix c = new ColorMatrix(new float[]{contrast, 0, 0, 0, off, 0, contrast, 0, 0, off, 0, 0, contrast, 0, off, 0, 0, 0, 1, 0});
        m.postConcat(c);
        return m;
    }

    /** Pure: a duotone: the photo's light from dark to light in a kit's colours (its shadows the dark, its lights the light). */
    static ColorMatrix duotone(int dark, int light, float contrast) {
        float lr = 0.299f, lg = 0.587f, lb = 0.114f;
        float[] d0 = {(dark >> 16) & 0xFF, (dark >> 8) & 0xFF, dark & 0xFF}, l0 = {(light >> 16) & 0xFF, (light >> 8) & 0xFF, light & 0xFF};
        float[] m = new float[20];
        for (int r = 0; r < 3; r++) {
            float span = (l0[r] - d0[r]) / 255f * contrast;
            m[r * 5] = lr * span;
            m[r * 5 + 1] = lg * span;
            m[r * 5 + 2] = lb * span;
            m[r * 5 + 4] = d0[r] - 128f * (contrast - 1f) * (l0[r] - d0[r]) / 255f;
        }
        m[18] = 1f;
        return new ColorMatrix(m);
    }

    /** Pure: sepia: the photo's light in warm browns, a little more contrast. */
    static ColorMatrix sepia(float contrast) {
        return duotone(0xFF1C140C, 0xFFF3E2C2, contrast);
    }

    // ---- 1. the Studio sofa ------------------------------------------------------------------------------------------

    /** The sofa's back's top (its roll), as a fraction of the look's height: the players stand behind it. */
    static final float SOFA_TOP = 0.64f;
    /** The foot of the words on the wall: the players' heads stay below it. */
    static final float SOFA_HEADER = 0.452f;
    /**
     * How much of a standing player shows above the sofa's back at most, in eye-widths below his eyes (to the foot of his
     * chest: a poster's sofa back is high, and the faces stay big).
     */
    static final float SOFA_WAIST = 5.6f;
    /** The sofa look's ink: navy words, a red V, the ground in a deeper red. */
    static final int SOFA_INK = 0xFF1B2440, SOFA_RED = 0xFFC8102E, SOFA_VENUE = 0xFFA51A2D;

    /**
     * The Studio sofa (the family's first reference): on the plaster wall the competition's icon and name, the two crests
     * big with a red V between them, the day and the kick-off, the ground in red italics, LIVE ON and the channel; below,
     * a player of each side standing behind the split leather sofa, the sofa's back hiding him below the waist (or sitting
     * on it, where the worker sent him seated).
     */
    private static void sofa(Frame f) {
        Data d = f.d;
        float cx = W / 2f;
        if (f.base) {
            // the competition: its icon in its own colours and its name
            float rowY = f.y(0.098f), logoH = 64f;
            Bitmap icon = d.iconLight();
            float[] ls = f.fitSize(icon, logoH * 1.4f, logoH);
            String comp = up(d.comp);
            float size = 44f, tw = f.measure(comp, size, MONT7, 0.01f), gap = ls[0] > 0f ? 18f : 0f;
            float total = Math.min(W * 0.86f, ls[0] + gap + tw), x0 = cx - total / 2f;
            if (ls[0] > 0f) f.fit(icon, x0 + ls[0] / 2f, rowY, ls[0], logoH, 255, null);
            f.text(comp, x0 + ls[0] + gap, rowY + size * 0.36f, size, MONT7, SOFA_INK, -1, 0.01f, total - ls[0] - gap);
            // the crests, big, either side of the V
            float crestY = f.y(0.232f);
            crest(f, d.home, cx - 236f, crestY, 214f, false);
            crest(f, d.away, cx + 236f, crestY, 214f, false);
            // the day and kick-off, the ground in red italics, LIVE ON and the channel
            f.text(dayAndStart(d), cx, f.y(0.357f), 35f, MONT5, SOFA_INK, 0, 0.005f, W * 0.86f);
            if (!d.venue.isEmpty()) {
                f.set(32f, MONT5, SOFA_VENUE, 0.01f);
                f.ink.setTextSkewX(-0.21f);
                String v = up(d.venue);
                float vw = f.ink.measureText(v);
                if (vw > W * 0.8f) {
                    f.ink.setTextSize(32f * W * 0.8f / vw);
                    vw = f.ink.measureText(v);
                }
                f.cv.drawText(v, cx - vw / 2f, f.y(0.392f), f.ink);
                f.ink.setTextSkewX(0f);
            }
            f.liveOn(cx, f.y(0.428f), 50f, SOFA_INK, true, W * 0.6f);
            // the players: standing behind the sofa (drawn before it, so its back and arms hide them below the waist)
            List<Pic> hp = pics(f.t, d.home), ap = pics(f.t, d.away);
            float top = PosterPlates.sofaTop(f);
            Pic a = hp.get(0), b = ap.get(0);
            if (!SEATED.equals(a.pose)) standing(f, a, W * 0.285f, top);
            if (!SEATED.equals(b.pose)) standing(f, b, W * 0.715f, top);
            PosterPlates.sofa(f);
            // or sitting on it, in front
            if (SEATED.equals(a.pose)) seated(f, a, W * 0.285f);
            if (SEATED.equals(b.pose)) seated(f, b, W * 0.715f);
        }
        // the V between the crests: red; at half and full time the score in its place
        float vy = f.y(0.232f);
        if (f.moment(cx - 130f, vy - 90f, cx + 130f, vy + 80f)) {
            String lab = label(f.moment), sc = score(f.hs, f.as);
            if (lab == null) {
                f.fill.setShader(null);
                f.fill.setColor(SOFA_RED);
                f.cv.drawPath(vee(cx, vy, 96f), f.fill);
            } else {
                f.text(lab, cx, vy - (sc == null ? -10f : 38f), 26f, MONT7, SOFA_RED, 0, 0.12f, 250f);
                if (sc != null) f.text(sc, cx, vy + 46f, 78f, MONT8, SOFA_INK, 0, 0f, 250f);
            }
        }
    }

    /** Pure: the sofa poster's V, h tall about (cx, cy): slanted, its right stroke the thicker, as the reference draws it. */
    /**
     * Pure: the sofa picture's V, w by h about (cx, cy): two slanted bars, a short one on the left stopping just short of
     * the long one from the top right to the foot (as the picture draws it).
     */
    static Path sofaVee(float cx, float cy, float w, float h) {
        float[][] bars = {{0f, 0.183f, 0.244f, 0.183f, 0.452f, 0.640f, 0.340f, 0.983f},
                {0.737f, 0f, 1f, 0f, 0.618f, 0.987f, 0.355f, 0.987f}};
        Path p = new Path();
        float l = cx - w / 2f, t = cy - h / 2f;
        for (float[] b : bars) {
            p.moveTo(l + b[0] * w, t + b[1] * h);
            for (int i = 2; i < b.length; i += 2) p.lineTo(l + b[i] * w, t + b[i + 1] * h);
            p.close();
        }
        return p;
    }

    static Path vee(float cx, float cy, float h) {
        Path p = new Path();
        float t = cy - h / 2f, b = cy + h / 2f;
        p.moveTo(cx - 0.40f * h, t);
        p.lineTo(cx - 0.25f * h, t);
        p.lineTo(cx - 0.02f * h, cy + 0.22f * h);
        p.lineTo(cx + 0.27f * h, t);
        p.lineTo(cx + 0.50f * h, t);
        p.lineTo(cx + 0.03f * h, b);
        p.lineTo(cx - 0.12f * h, b);
        p.close();
        return p;
    }

    /**
     * Pure: a standing player's eyes apart behind the sofa (design units): as a person stands behind a sofa, the back at
     * his waist (SOFA_WAIST eye-widths below his eyes, or the photo's foot when it shows less of him), his head's top
     * under the words (limit) and his photo's foot behind the back's top (foot).
     */
    static float standingGap(float below, float ed, float limit, float foot) {
        return Math.max(20f, Math.min(84f, (foot - limit) / (hidden(below, ed) + 1.95f)));
    }

    /**
     * Pure: where the sofa's back meets a standing player, in eye-widths below his eyes: a little above his photo's foot (so
     * its cut is hidden), at most SOFA_WAIST, at least 2.4 (his shoulders).
     */
    static float hidden(float below, float ed) {
        float rel = below / Math.max(1e-3f, ed);
        return Math.max(2.4f, Math.min(rel - 0.4f, SOFA_WAIST));
    }

    /**
     * One player standing behind the sofa: his head's top at the words' foot (SOFA_HEADER), his waist (else the photo's
     * foot) just behind the sofa's back, his eyes over his half; a soft shadow on the wall behind him. Over the worker's
     * plate (its sofa painted in) he is cut at the back's top; otherwise the sofa drawn after him hides him.
     */
    private static void standing(Frame f, Pic p, float ex, float top) {
        float limit = f.y(SOFA_HEADER), foot = top + 16f;
        float gap = standingGap(p.below, p.ed, limit, foot);
        float ey = Math.max(limit + 1.95f * gap, foot - hidden(p.below, p.ed) * gap);
        Matrix m = f.at(p, ex, ey, gap);
        Canvas cv = f.cv;
        boolean plate = f.d.plate != null && !f.d.plate.isRecycled();
        cv.save();
        cv.clipRect(0f, 0f, W, plate ? top + 6f : f.y(0.86f));
        f.glowBehind(p, m, 0x38000000, 22f, ex < W / 2f ? -12f : 12f, 10f);
        f.photo(p, m, new ColorMatrixColorFilter(grade(1.02f, 1.06f, 0f)), 255);
        cv.restore();
    }

    /** One player sitting on the sofa (the worker's seated pose): his eyes below the words, his feet on the floor. */
    private static void seated(Frame f, Pic p, float ex) {
        float ey = f.y(SOFA_HEADER) + 70f, feet = f.y(0.975f);
        float gap = Math.max(20f, Math.min(84f, (feet - ey) / Math.max(1f, p.below / p.ed)));
        Matrix m = f.at(p, ex, ey, gap);
        f.glowBehind(p, m, 0x50000000, 18f, 0f, 10f);
        f.photo(p, m, new ColorMatrixColorFilter(grade(1.02f, 1.06f, 0f)), 255);
    }

    /** A side's crest in its own colours (white: whitened) fitted in a box size across about (cx, cy); its initials without one. */
    static void crest(Frame f, Side s, float cx, float cy, float size, boolean white) {
        Bitmap b = white ? s.white() : s.crest;
        if (f.fit(b, cx, cy, size, size, 255, null) != null) return;
        // no crest: the side's initials in a disc of its colour
        f.fill.setShader(null);
        f.fill.setColor(0xFF000000 | s.kit);
        f.cv.drawCircle(cx, cy, size * 0.42f, f.fill);
        int ink = light(s.kit) ? 0xFF14182A : 0xFFFFFFFF;
        f.text(codeOf(s), cx, cy + size * 0.12f, size * 0.32f, MONT8, ink, 0, 0f, size * 0.7f);
    }

    /** A photo's foot (the last of him, below his eyes) faded out over a little more than an eye-width (in a layer). */
    static void footFade(Frame f, Pic p, Matrix m, RectF layer) {
        float[] pt = {p.cx, Math.min(p.photo.getHeight(), p.cy + p.below)};
        m.mapPoints(pt);
        float k = m.mapRadius(1f), soft = p.ed * k * 1.1f;
        f.fade(layer.left, layer.top, layer.right, layer.bottom, pt[1] - soft, pt[1] - 1f);
    }

    /**
     * Words in runs on one line about cx at a baseline, each run its own size (the slices' "AT" and "GMT" smaller), shrunk
     * together to fit maxW.
     */
    static void runs(Frame f, String[] parts, float[] sizes, float cx, float y0, String font, int colour, float spacing, float maxW) {
        float total = 0f;
        for (int i = 0; i < parts.length; i++) total += f.measure(parts[i], sizes[i], font, spacing);
        float k = maxW > 0f && total > maxW ? maxW / total : 1f, x = cx - total * k / 2f;
        for (int i = 0; i < parts.length; i++) x += f.text(parts[i], x, y0, sizes[i] * k, font, colour, -1, spacing, 0f);
    }

    // ---- 2. the split panels -----------------------------------------------------------------------------------------

    /**
     * The split panels (the second reference): two half-cut faces a side in kit-coloured columns with angular streaks, the
     * crests white down a midnight spine with VS between them, the competition's logo, the day and kick-off and LIVE ON in
     * a white mist, the ground at night below, its name and the fixture at the foot. No names at the top.
     */
    private static void split(Frame f) {
        Data d = f.d;
        float cx = W / 2f;
        if (f.base) {
            List<Pic> hp = pics(f.t, d.home), ap = pics(f.t, d.away);
            float foot = f.y(0.71f);
            column(f, hp.get(0), 0f, foot, d.home, true, 0.80f);
            column(f, hp.get(1), 216f, foot, d.home, true, 0.5f);
            column(f, ap.get(0), 648f, foot, d.away, false, 0.5f);
            column(f, ap.get(1), 864f, foot, d.away, false, 0.17f);
            // the spine's thin lines, the crests white
            Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
            line.setColor(0xB3FFFFFF);
            line.setStrokeWidth(1.8f);
            f.cv.drawLine(cx, f.y(0.075f), cx, f.y(0.124f), line);
            f.cv.drawLine(cx, f.y(0.452f), cx, f.y(0.60f), line);
            crest(f, d.home, cx, f.y(0.215f), 124f, true);
            crest(f, d.away, cx, f.y(0.368f), 124f, true);
            // in the mist: the competition's logo in its colours, the day and kick-off, LIVE ON and the channel
            f.fit(d.logoLight(), cx, f.y(0.651f), 130f, 58f, 255, null);
            f.text(dayAndStart(d), cx, f.y(0.703f), 31f, MONT8, 0xFF1C2452, 0, -0.01f, W * 0.68f);
            f.liveOn(cx, f.y(0.729f), 28f, 0xFF1C2452, true, W * 0.5f);
            // the foot: the ground left, the fixture right
            float fy = f.y(0.955f);
            f.shadow(6f, 2f, 0xAA000000);
            f.text(up(d.venue), 84f, fy, 21f, MONT6, 0xFFFFFFFF, -1, 0.02f, W * 0.4f);
            f.text(nameFor(d.home, 12) + " V " + nameFor(d.away, 12), W - 80f, fy, 21f, MONT6, 0xFFFFFFFF, 1, 0.02f, W * 0.46f);
            f.shadow(0f, 0f, 0);
        }
        float my = f.y(0.287f);
        if (f.moment(cx - 105f, my - 50f, cx + 105f, my + 50f)) {
            String lab = label(f.moment), sc = score(f.hs, f.as);
            if (lab == null) {
                f.text("VS", cx, my + 15f, 42f, MONT8, 0xFFFFFFFF, 0, 0.02f, 0f);
            } else {
                f.text(lab, cx, my - (sc == null ? -8f : 18f), 20f, MONT7, 0xC8FFFFFF, 0, 0.12f, 190f);
                if (sc != null) f.text(sc, cx, my + 36f, 50f, MONT8, 0xFFFFFFFF, 0, 0f, 190f);
            }
        }
    }

    /**
     * One split column, 216 across from x, from the top to foot: his face filling it (his eyes 0.43 of it apart, their
     * middle at share of it across, a quarter of the way down: the outer columns cut him down his nose), a little more
     * contrast and a touch of his kit's colour, a shade on the side away from the light, his foot fading into the mist.
     */
    private static void column(Frame f, Pic p, float x, float foot, Side s, boolean home, float share) {
        Canvas cv = f.cv;
        float cw = 216f, gap = cw * 0.43f;
        float ex = x + cw * share, ey = f.y(0.318f);
        RectF r = new RectF(x, 0f, x + cw, foot);
        int layer = cv.saveLayer(r, null);
        cv.clipRect(r);
        Matrix m = f.at(p, ex, ey, gap);
        ColorMatrix g = grade(0.92f, 1.14f, -6f);
        if (!p.cutout) g.postConcat(tint(s.kit, 0.10f));
        f.photo(p, m, new ColorMatrixColorFilter(g), 255);
        footFade(f, p, m, r);
        // the chiaroscuro: one side in shade
        Paint shade = new Paint();
        shade.setShader(new LinearGradient(x, 0f, x + cw, 0f, home ? 0x00000000 : 0x70000000, home ? 0x70000000 : 0x00000000, Shader.TileMode.CLAMP));
        shade.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP));
        cv.drawRect(r, shade);
        f.fade(r.left, r.top, r.right, r.bottom, f.y(0.60f), foot);
        cv.restoreToCount(layer);
    }

    /** Pure: a colour wash over a photo (k of the kit's colour mixed in). */
    static ColorMatrix tint(int c, float k) {
        float r = ((c >> 16) & 0xFF), g = ((c >> 8) & 0xFF), b = (c & 0xFF);
        return new ColorMatrix(new float[]{1 - k, 0, 0, 0, r * k, 0, 1 - k, 0, 0, g * k, 0, 0, 1 - k, 0, b * k, 0, 0, 0, 1, 0});
    }

    // ---- 3. the matchday glow ----------------------------------------------------------------------------------------

    /**
     * The matchday glow (the third reference): the competition's logo at the top, both names in their kits' colours with
     * a white V, the day and the kick-off, the crests stacked white between two big portraits facing in, over a dark
     * stadium lit in the two kits' colours.
     */
    private static void glow(Frame f) {
        Data d = f.d;
        float cx = W / 2f;
        if (f.base) {
            List<Pic> hp = pics(f.t, d.home), ap = pics(f.t, d.away);
            portrait(f, hp.get(0), W * 0.235f, d.home);
            portrait(f, ap.get(0), W * 0.765f, d.away);
            f.fit(d.logoDark(), cx, f.y(0.098f), 300f, 76f, 255, null);
            // the names in their kits' colours, V between: both halves inside the poster
            int hc = readable(d.home.kit, 0xFF0B0C14, 3.4), ac = readable(d.away.kit, 0xFF0B0C14, 3.4);
            String hn = up(d.home.name), an = up(d.away.name);
            float size = 47f, hw = f.measure(hn, size, MONT6, 0.01f), aw = f.measure(an, size, MONT6, 0.01f), half = 26f + 22f;
            float k = Math.min(1f, (W / 2f - half - 34f) / Math.max(1f, Math.max(hw, aw)));
            float ny = f.y(0.19f);
            f.shadow(12f, 0f, 0x99000000);
            f.text(hn, cx - half * k, ny, size * k, MONT6, hc, 1, 0.01f, 0f);
            f.text(an, cx + half * k, ny, size * k, MONT6, ac, -1, 0.01f, 0f);
            f.set(size * k * 1.1f, MONT6, 0xFFFFFFFF, 0f);
            f.ink.setTextSkewX(-0.24f);
            float vv = f.ink.measureText("V");
            f.cv.drawText("V", cx - vv / 2f + 4f * k, ny, f.ink);
            f.ink.setTextSkewX(0f);
            f.shadow(0f, 0f, 0);
            // the crests stacked between them, white, the competition's mark between the two
            crest(f, d.home, cx, f.y(0.384f), 112f, true);
            float my = f.y(0.469f);
            if (f.fit(d.compLight, cx, my, 58f, 58f, 255, null) == null) f.text("V", cx, my + 16f, 44f, MONT7, 0xFFFFFFFF, 0, 0f, 0f);
            crest(f, d.away, cx, f.y(0.563f), 120f, true);
        }
        // the day and kick-off (LIVE NOW, or the half or full time score)
        float dy = f.y(0.25f);
        if (f.moment(W * 0.08f, dy - 30f, W * 0.92f, dy + 10f)) {
            String lab = label(f.moment), sc = score(f.hs, f.as);
            if (lab != null) {
                f.text(lab + (sc == null ? "" : "   " + sc), cx, dy, 28f, MONT7, 0xFFFFFFFF, 0, 0.06f, W * 0.8f);
            } else if (d.live) {
                f.text("LIVE NOW", cx, dy, 26f, MONT7, 0xFFFFFFFF, 0, 0.04f, 0f);
            } else {
                String[] day = dayParts(d);
                float a = f.measure(day[0], 25f, MONT5, 0f), b = f.measure(day[1], 25f, MONT7, 0f);
                float x0 = W * 0.37f - (a + b) / 2f;
                f.text(day[0], x0, dy, 25f, MONT5, 0xFFFFFFFF, -1, 0f, 0f);
                f.text(day[1], x0 + a, dy, 25f, MONT7, 0xFFFFFFFF, -1, 0f, 0f);
                f.text(clock(d) + " " + startWord(d.sport), W * 0.68f, dy, 25f, MONT5, 0xFFFFFFFF, 0, 0f, W * 0.3f);
            }
        }
    }

    /** Pure: the day in two parts, as the glow writes it ("SATURDAY, " regular then "DECEMBER 05" bold). */
    static String[] dayParts(Data d) {
        if (d.start <= 0) return new String[]{"", ""};
        ZonedDateTime z = when(d);
        return new String[]{up(z.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.UK)) + ", ",
                up(z.getMonth().getDisplayName(TextStyle.FULL, Locale.UK)) + String.format(Locale.UK, " %02d", z.getDayOfMonth())};
    }

    /** A big portrait for the glow: his eyes 0.098 of the poster apart below the date; a cut-out lit by his kit's glow, a match photo faded in. */
    private static void portrait(Frame f, Pic p, float ex, Side s) {
        Canvas cv = f.cv;
        float gap = 0.098f * W, ey = f.y(0.462f);
        Matrix m = f.at(p, ex, ey, gap);
        boolean home = ex < W / 2f;
        RectF r = new RectF(home ? -0.02f * W : 0.46f * W, f.y(0.27f), home ? 0.54f * W : 1.02f * W, f.full);
        int layer = cv.saveLayer(r, null);
        f.glowBehind(p, m, a(readable(s.kit, 0xFF000000, 2.5), 190), 40f, 0f, 0f);
        f.photo(p, m, new ColorMatrixColorFilter(grade(1.0f, 1.1f, -4f)), 255);
        if (!p.cutout) {
            // a match photo's own ground faded into the dark: an oval round his face
            Paint mask = new Paint(Paint.ANTI_ALIAS_FLAG);
            mask.setShader(new RadialGradient(ex, ey + gap * 1.6f, gap * 4.4f, new int[]{0xFFFFFFFF, 0xFFFFFFFF, 0x00FFFFFF},
                    new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            mask.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
            cv.drawRect(r, mask);
        } else {
            footFade(f, p, m, r);
        }
        // his top fading into the names' dark
        f.fade(r.left, r.top, r.right, r.bottom, f.y(0.32f), f.y(0.27f));
        cv.restoreToCount(layer);
    }

    // ---- 4. the grunge profiles --------------------------------------------------------------------------------------

    /**
     * The grunge profiles (the fourth reference): each side's player huge on a peeling wall in its kit's colour, toned in
     * it, meeting at the crack down the middle; the competition's icon, its name on a white slanted banner and the city
     * between them; at the foot the date big, the fixture spaced out, the time and the channel.
     */
    private static void grunge(Frame f) {
        Data d = f.d;
        float cx = W / 2f;
        if (f.base) {
            List<Pic> hp = pics(f.t, d.home), ap = pics(f.t, d.away);
            profile(f, hp.get(0), d.home, true);
            profile(f, ap.get(0), d.away, false);
            // the emblem: the competition's icon in white, its name on a white banner, the city
            f.shadow(18f, 4f, 0xAA000000);
            f.fit(d.markLight(), cx, f.y(0.42f), 190f, 178f, 255, null);
            f.shadow(0f, 0f, 0);
            String comp = up(d.comp);
            float bw = Math.min(W * 0.48f, f.measure(comp, 36f, MONT8, 0.01f) + 64f), by = f.y(0.51f);
            Path ban = new Path();
            ban.moveTo(cx - bw / 2f + 12f, by - 25f);
            ban.lineTo(cx + bw / 2f + 4f, by - 25f);
            ban.lineTo(cx + bw / 2f - 12f, by + 23f);
            ban.lineTo(cx - bw / 2f - 4f, by + 23f);
            ban.close();
            f.fill.setShader(null);
            f.fill.setColor(0xF5F2F2EF);
            f.cv.drawPath(ban, f.fill);
            f.text(comp, cx, by + 12.5f, 34f, MONT8, 0xFF17191F, 0, 0.01f, bw - 44f);
            String city = up(d.city.isEmpty() ? d.venue : d.city);
            f.shadow(8f, 2f, 0xCC000000);
            f.text(city, cx, f.y(0.548f), 22f, MONT7, 0xFFFFFFFF, 0, 0.22f, W * 0.4f);
            // the foot: the fixture spaced out, the time and the channel
            f.text(nameFor(d.home, 14) + "  v  " + nameFor(d.away, 14), cx, f.y(0.94f), 31f, MONT7, 0xFFFFFFFF, 0, 0.2f, W * 0.84f);
            String time = clock12(d);
            float lw = f.measure(time, 25f, MONT7, 0.02f);
            float[] cs = f.fitSize(d.channelLogo, 170f, 34f);
            boolean logo = cs[0] > 0f;
            String ch = logo ? "" : up(d.channel);
            float chw = logo ? cs[0] : f.measure(ch, 24f, MONT8, 0.02f), sq = 9f, gapX = 16f;
            float total = lw + gapX * 2f + sq + chw, x0 = cx - total / 2f, ty = f.y(0.968f);
            f.text(time, x0, ty, 25f, MONT7, 0xFFFFFFFF, -1, 0.02f, 0f);
            f.fill.setColor(0xFFFFFFFF);
            f.cv.drawRect(x0 + lw + gapX, ty - 13f, x0 + lw + gapX + sq, ty - 4f, f.fill);
            if (logo) f.fit(d.channelLogo, x0 + lw + gapX * 2f + sq + cs[0] / 2f, ty - 9f, cs[0], 34f, 255, null);
            else f.text(ch, x0 + lw + gapX * 2f + sq, ty, 24f, MONT8, 0xFFFFFFFF, -1, 0.02f, 0f);
            f.shadow(0f, 0f, 0);
        }
        // the date, big; at half and full time the score
        float my = f.y(0.905f);
        if (f.moment(80f, my - 92f, W - 80f, my + 8f)) {
            String lab = label(f.moment), sc = score(f.hs, f.as);
            String big = lab == null ? (d.live ? "LIVE NOW" : monthDay(d)) : sc == null ? lab : lab + "  " + sc;
            f.shadow(16f, 4f, 0xAA000000);
            f.text(big, W / 2f, my, 116f, BARLOW8, 0xFFFFFFFF, 0, 0f, W * 0.84f);
            f.shadow(0f, 0f, 0);
        }
    }

    /**
     * Pure: a kit colour's light tone for a duotone: its own hue, fairly pale and bright (a navy kit's light is a clear
     * pale blue, not a grey).
     */
    static int lightTone(int c) {
        float[] hsv = new float[3];
        android.graphics.Color.colorToHSV(c | 0xFF000000, hsv);
        if (hsv[1] < 0.12f) return mix(c, 0xFFFFFFFF, 0.75f);
        hsv[1] = Math.min(hsv[1], 0.55f);
        hsv[2] = 0.96f;
        return android.graphics.Color.HSVToColor(hsv);
    }

    /**
     * One profile for the grunge: his face huge in his half (his eyes 0.15 of the poster apart, 0.4 down), toned in his
     * kit's colours (the home side keeping more of its own colour, the away side more of the kit's, as the reference),
     * cut at the crack, his foot faded into the dark.
     */
    private static void profile(Frame f, Pic p, Side s, boolean home) {
        Canvas cv = f.cv;
        RectF r = new RectF(home ? 0f : W / 2f + 2f, 0f, home ? W / 2f - 2f : W, f.y(0.86f));
        float gap = 0.15f * W, ex = home ? W * 0.255f : W * 0.745f, ey = f.y(0.40f);
        if (PROFILE_LEFT.equals(p.pose) || PROFILE_RIGHT.equals(p.pose)) ex = home ? W * 0.20f : W * 0.80f;
        int layer = cv.saveLayer(r, null);
        cv.clipRect(r);
        Matrix m = f.at(p, ex, ey, gap);
        int dark = mix(s.kit | 0xFF000000, 0xFF000000, 0.82f), lit = lightTone(s.kit);
        ColorMatrix tone = duotone(dark, lit, 1.18f), keep = grade(0.8f, 1.16f, 4f);
        float[] ta = tone.getArray(), kb = keep.getArray(), mm = new float[20];
        float own = home ? 0.74f : 0.22f;
        for (int i = 0; i < 20; i++) mm[i] = ta[i] * (1f - own) + kb[i] * own;
        ColorMatrix all = exposure(p, 0.46f);
        all.postConcat(new ColorMatrix(mm));
        f.photo(p, m, new ColorMatrixColorFilter(all), 255);
        if (!p.cutout) {
            // a match photo: its own ground let go round his head
            Paint mask = new Paint(Paint.ANTI_ALIAS_FLAG);
            mask.setShader(new RadialGradient(ex, ey + gap, gap * 4.6f, new int[]{0xFFFFFFFF, 0xFFFFFFFF, 0x00FFFFFF},
                    new float[]{0f, 0.6f, 1f}, Shader.TileMode.CLAMP));
            mask.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
            cv.drawRect(r, mask);
        } else {
            footFade(f, p, m, r);
        }
        f.fade(r.left, r.top, r.right, r.bottom, f.y(0.74f), r.bottom);
        cv.restoreToCount(layer);
    }

    // ---- 5. the monochrome face-off ----------------------------------------------------------------------------------

    static final int CREAM = 0xFFF1E4CB, SEPIA_INK = 0xFF2A2017;

    /**
     * Pure: a photo's light scaled so his face comes to a look's own light (a dark face lifted, a bright one calmed, at
     * most twice or two thirds), before it is toned: the toned looks keep every face readable.
     */
    static ColorMatrix exposure(Pic p, float target) {
        float k = Math.max(0.67f, Math.min(2f, target / Math.max(0.05f, p.faceLight())));
        ColorMatrix m = new ColorMatrix();
        m.setScale(k, k, k, 1f);
        return m;
    }

    /** Pure: the face-off's sepia: low key (the mid-tones pushed down to the charcoal, the lights kept), as the reference. */
    static ColorMatrix sepiaLow(Pic p) {
        ColorMatrix m = exposure(p, 0.5f);
        m.postConcat(duotone(0xFF0E0A06, 0xFFF4E2BE, 1.36f));
        m.postConcat(new ColorMatrix(new float[]{1, 0, 0, 0, -26, 0, 1, 0, 0, -26, 0, 0, 1, 0, -24, 0, 0, 0, 1, 0}));
        return m;
    }

    /**
     * The monochrome face-off (the fifth reference, 2:3): sepia throughout; the two leads huge at the edges facing in, two
     * more between them; a bar of light down the middle under the day, LIVE ON and the channel; below, the competition and
     * the round, the two names big with "vs", the competition's mark, the ground and the time.
     */
    private static void mono(Frame f) {
        Data d = f.d;
        float cx = W / 2f;
        Canvas cv = f.cv;
        if (f.base) {
            List<Pic> hp = pics(f.t, d.home), ap = pics(f.t, d.away);
            lead(f, hp.get(0), true);
            lead(f, ap.get(0), false);
            // the two more, in front of the leads' shoulders: their chins clear of the title (a shorter frame, Coming up's
            // panel, draws the title higher: they rise with it, where the poster's own shape leaves them as they are)
            float fy = Math.min(f.y(0.545f), f.y(0.69f) - FAINT_GAP * 3.0f);
            faint(f, hp.get(1), W * 0.355f, fy, true);
            faint(f, ap.get(1), W * 0.655f, fy, false);
            // the bar of light
            float bl = W * 0.452f, br = W * 0.548f, bt = f.y(0.292f), bb = f.y(0.685f);
            Paint bar = new Paint();
            bar.setShader(new LinearGradient(0f, bt, 0f, bb, new int[]{0x26E9D8BC, 0xC8E9D8BC, 0xFFF2E3C6},
                    new float[]{0f, 0.38f, 1f}, Shader.TileMode.CLAMP));
            cv.drawRect(bl, bt, br, bb, bar);
            PosterPlates.texture(f, PosterPlates.noise(40, 160, f.seed + 9), new RectF(bl, bt, br, bb), 0xFF6B5A44, 0.16f);
            // the competition and the round, the names, the competition's mark, the ground and the time
            f.shadow(10f, 0f, 0xCC000000);
            String title = up(d.comp) + (d.round > 0 ? "  \u2022  MATCHDAY " + d.round : "");
            f.text(title, cx, f.y(0.703f), 27f, SEMI7, CREAM, 0, 0.1f, W * 0.7f);
            String hn = nameFor(d.home, 11), an = nameFor(d.away, 11);
            f.shadow(26f, 0f, 0x90E6B870);
            f.text(hn, cx, f.y(0.771f), 118f, BARLOW8, CREAM, 0, 0f, W * 0.6f);
            float aw = Math.min(W * 0.52f, f.measure(an, 118f, BARLOW8, 0f));
            f.text(an, cx + 22f, f.y(0.846f), 118f, BARLOW8, CREAM, 0, 0f, W * 0.52f);
            f.set(32f, BARLOW8, CREAM, 0f);
            f.ink.setTextSkewX(-0.18f);
            float vsw = f.ink.measureText("vs");
            cv.drawText("vs", cx + 22f - aw / 2f - 10f - vsw, f.y(0.812f), f.ink);
            f.ink.setTextSkewX(0f);
            f.shadow(0f, 0f, 0);
            f.fit(d.markLight(), cx, f.y(0.90f), 84f, 76f, 255, null);
            // LIVE ON and the channel over the bar's top
            f.shadow(8f, 0f, 0xCC000000);
            f.text("LIVE ON", cx, f.y(0.268f), 40f, BARLOW7, CREAM, 0, 0f, W * 0.2f);
            if (f.fit(d.channelLogo, cx, f.y(0.281f), W * 0.13f, 30f, 255, new ColorMatrixColorFilter(cream())) == null)
                f.channel(cx, f.y(0.281f), W * 0.12f, 26f, CREAM);
            String venue = up(d.venue) + (d.city.isEmpty() ? "" : " / " + up(d.city));
            f.text(venue, 52f, f.y(0.944f), 22f, SEMI7, CREAM, -1, 0.03f, W * 0.36f);
            f.text(clock12(d) + " " + timeZone(d), cx, f.y(0.944f), 22f, SEMI7, CREAM, 0, 0.03f, W * 0.26f);
            f.shadow(0f, 0f, 0);
        }
        // above the bar: the day (or the half or full time score)
        if (f.moment(W * 0.38f, f.y(0.196f), W * 0.62f, f.y(0.25f))) {
            String lab = label(f.moment), sc = score(f.hs, f.as);
            String[] day = dayStack(d);
            String one = lab == null ? (d.live ? "LIVE" : day[0]) : lab, two = lab == null ? (d.live ? "NOW" : day[1]) : sc == null ? "" : sc;
            f.shadow(8f, 0f, 0xCC000000);
            f.text(one, cx, f.y(0.218f), 40f, BARLOW7, CREAM, 0, 0f, W * 0.22f);
            f.text(two, cx, f.y(0.243f), 40f, BARLOW7, CREAM, 0, 0f, W * 0.22f);
            f.shadow(0f, 0f, 0);
        }
    }

    /** Pure: a logo in the face-off's cream (its light parts cream, its dark ones the sepia's dark), its alpha kept. */
    static ColorMatrix cream() {
        ColorMatrix m = grade(0f, 1.25f, 18f);
        m.postConcat(duotone(0xFF2A2017, CREAM, 1f));
        return m;
    }

    /** Pure: the time zone's own short name at the start ("GMT", "BST", "CET"); "" without a time. */
    static String timeZone(Data d) {
        if (d.start <= 0) return "";
        return java.time.format.DateTimeFormatter.ofPattern("zzz", Locale.UK).format(when(d));
    }

    /** Pure: the start on the 12-hour clock ("4:30 PM"), as the face-off and the grunge write it; "" without a time. */
    static String clock12(Data d) {
        if (d.start <= 0) return "";
        ZonedDateTime z = when(d);
        int h = z.getHour() % 12;
        return (h == 0 ? 12 : h) + String.format(Locale.UK, ":%02d ", z.getMinute()) + (z.getHour() < 12 ? "AM" : "PM");
    }

    /** A lead of the face-off: his head huge at the poster's edge facing in, low-key sepia, lit amber at its inner edge. */
    private static void lead(Frame f, Pic p, boolean home) {
        Canvas cv = f.cv;
        float gap = 0.19f * W, ex = home ? W * 0.20f : W * 0.80f, ey = f.y(0.26f);
        if (PROFILE_LEFT.equals(p.pose) || PROFILE_RIGHT.equals(p.pose)) ex = home ? W * 0.24f : W * 0.77f;
        RectF r = new RectF(home ? -0.08f * W : 0.54f * W, 0f, home ? 0.46f * W : 1.08f * W, f.y(0.99f));
        int layer = cv.saveLayer(r, null);
        Matrix m = f.at(p, ex, ey, gap);
        f.glowBehind(p, m, 0x60E0A860, 26f, home ? 8f : -8f, 0f);
        f.photo(p, m, new ColorMatrixColorFilter(sepiaLow(p)), 255);
        if (!p.cutout) {
            Paint mask = new Paint(Paint.ANTI_ALIAS_FLAG);
            mask.setShader(new RadialGradient(ex, ey + gap, gap * 4.2f, new int[]{0xFFFFFFFF, 0xFFFFFFFF, 0x00FFFFFF},
                    new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            mask.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
            cv.drawRect(r, mask);
        } else {
            footFade(f, p, m, r);
        }
        // the inner edge toward the bar fading, the foot into the dark
        if (home) f.fadeAcross(r.left, r.top, r.right, r.bottom, W * 0.41f, W * 0.455f);
        else f.fadeAcross(r.left, r.top, r.right, r.bottom, W * 0.59f, W * 0.545f);
        f.fade(r.left, r.top, r.right, r.bottom, f.y(0.62f), f.y(0.82f));
        cv.restoreToCount(layer);
    }

    /** How far apart the face-off's two more players' eyes are drawn (design units). */
    static final float FAINT_GAP = 0.072f * W;

    /** One of the face-off's two more players: smaller, in front of his lead's shoulder, sepia, fading at his foot and at the bar. */
    private static void faint(Frame f, Pic p, float ex, float ey, boolean home) {
        Canvas cv = f.cv;
        float gap = FAINT_GAP;
        RectF r = new RectF(ex - W * 0.26f, ey - gap * 4f, ex + W * 0.26f, ey + gap * 6f);
        int layer = cv.saveLayer(r, null);
        Matrix m = f.at(p, ex, ey, gap);
        f.glowBehind(p, m, 0x90000000, 20f, 0f, 0f);
        f.photo(p, m, new ColorMatrixColorFilter(sepiaLow(p)), 255);
        if (!p.cutout) {
            Paint mask = new Paint(Paint.ANTI_ALIAS_FLAG);
            mask.setShader(new RadialGradient(ex, ey + gap, gap * 3.6f, new int[]{0xFFFFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
            mask.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
            cv.drawRect(r, mask);
        } else {
            footFade(f, p, m, r);
        }
        // his side toward the bar let go, his outer shoulder into his lead, and his foot into the words' dark
        if (home) {
            f.fadeAcross(r.left, r.top, r.right, r.bottom, W * 0.43f, W * 0.455f);
            f.fadeAcross(r.left, r.top, r.right, r.bottom, ex - W * 0.12f, r.left + 4f);
        } else {
            f.fadeAcross(r.left, r.top, r.right, r.bottom, W * 0.57f, W * 0.545f);
            f.fadeAcross(r.left, r.top, r.right, r.bottom, ex + W * 0.12f, r.right - 4f);
        }
        // gone by the title's band: the fade's start always above its end (never turned over, his face let go)
        float gone = Math.min(r.bottom, f.y(0.69f));
        f.fade(r.left, r.top, r.right, r.bottom, Math.min(ey + gap * 2.6f, gone - gap * 0.4f), gone);
        cv.restoreToCount(layer);
    }

    // ---- 6. the six slices -------------------------------------------------------------------------------------------

    /** The slices' slant: how far right their edges move for each unit down (the reference's "\"). */
    static final float SLANT_X = 0.43f;

    /** Pure: the line between the two sides, rising to the right: its y (a fraction of the look's height) at x (of its width). */
    static float divider(float x) {
        return 0.674f - 0.374f * x;
    }

    /**
     * Pure: the six slices as the reference has them: side A's three above the divider, its lead first, then side B's
     * three below it, its lead first. Each is {its left edge's x and its right edge's x where they meet the look's top (of
     * its width; they run down along SLANT_X), the player's eyes x and y (fractions), his eyes apart (of the width), 1 for a
     * lead (a cut-out steps out of his slice)}.
     */
    static final float[][] SLICES = {
            {-0.10f, 0.22f, 0.204f, 0.189f, 0.062f, 1f},
            {0.22f, 0.46f, 0.456f, 0.199f, 0.045f, 0f},
            {0.46f, 0.70f, 0.623f, 0.127f, 0.040f, 0f},
            {0.226f, 1.60f, 0.766f, 0.325f, 0.062f, 1f},
            {0.044f, 0.226f, 0.452f, 0.582f, 0.045f, 0f},
            {-0.290f, 0.044f, 0.265f, 0.607f, 0.050f, 0f}};

    /**
     * The six slices (the sixth reference): side A's three players in slanted slices up to the left, side B's three down
     * to the right, white strips between the slices and a white line between the sides; side A's lead steps out of his
     * slice under side B's slices, side B's lead over everything; the home crest top left, the competition's logo top
     * right, the away crest bottom right; at the foot the fixture, the day and time, the ground and the channel.
     */
    private static void slices(Frame f) {
        Data d = f.d;
        Canvas cv = f.cv;
        float lx = W * 0.25f;
        if (f.base) {
            List<Pic> hp = pics(f.t, d.home), ap = pics(f.t, d.away);
            Paint strip = new Paint(Paint.ANTI_ALIAS_FLAG), halo = new Paint(Paint.ANTI_ALIAS_FLAG);
            strip.setColor(0xF2FFFFFF);
            strip.setStrokeWidth(6f);
            strip.setStyle(Paint.Style.STROKE);
            halo.setColor(0x70FFFFFF);
            halo.setStrokeWidth(16f);
            halo.setStyle(Paint.Style.STROKE);
            halo.setMaskFilter(new BlurMaskFilter(6f, BlurMaskFilter.Blur.NORMAL));
            // side A: its slices with their back players, the strips between, its lead stepping out
            for (int i = 0; i < 3; i++) slice(f, i, d.home, i == 0 && hp.get(0).cutout ? null : hp.get(i));
            for (float e : new float[]{0.22f, 0.46f, 0.70f}) edge(f, e, true, halo, strip);
            if (hp.get(0).cutout) leadOut(f, hp.get(0), SLICES[0]);
            // side B over side A's foot: its slices, its back players stepping up over the line, the strips and the line
            for (int i = 3; i < 6; i++) slice(f, i, d.away, i == 3 && ap.get(0).cutout ? null : ap.get(i - 3));
            for (float e : new float[]{0.044f, 0.226f}) edge(f, e, false, halo, strip);
            Path div = new Path();
            for (int i = 0; i <= 24; i++) {
                float x = i / 24f;
                if (i == 0) div.moveTo(x * W, f.y(divider(x)));
                else div.lineTo(x * W, f.y(divider(x)));
            }
            cv.drawPath(div, halo);
            cv.drawPath(div, strip);
            if (ap.get(0).cutout) leadOut(f, ap.get(0), SLICES[3]);
            // the crests in the corners, the competition's logo top right
            crest(f, d.home, W * 0.11f, f.y(0.091f), 124f, false);
            f.fit(d.logoLight(), W * 0.913f, f.y(0.065f), 108f, 100f, 255, null);
            crest(f, d.away, W * 0.88f, f.y(0.918f), 116f, false);
            // the foot, on a light haze
            Paint haze = new Paint();
            haze.setShader(new LinearGradient(0f, f.y(0.83f), 0f, f.y(0.905f), 0x00EBEDEC, 0xF5EBEDEC, Shader.TileMode.CLAMP));
            cv.drawRect(0f, f.y(0.83f), W * 0.56f, f.full, haze);
            Paint side = new Paint();
            side.setShader(new LinearGradient(W * 0.50f, 0f, W * 0.60f, 0f, 0xF5EBEDEC, 0x00EBEDEC, Shader.TileMode.CLAMP));
            cv.drawRect(W * 0.50f, f.y(0.905f), W * 0.60f, f.full, side);
            Paint flat = new Paint();
            flat.setColor(0xF5EBEDEC);
            cv.drawRect(0f, f.y(0.905f), W * 0.50f, f.full, flat);
            String fixture = up(d.home.name) + "  \u2014  " + up(d.away.name);
            float fw = f.text(fixture, lx, f.y(0.942f), 31f, MONT7, 0xFF1B1F2E, 0, 0.04f, W * 0.46f);
            f.fill.setShader(null);
            f.fill.setColor(0xFF1B1F2E);
            cv.drawRect(lx - fw / 2f, f.y(0.942f) + 9f, lx + fw / 2f, f.y(0.942f) + 11f, f.fill);
            // the ground and the channel
            String venue = up(d.venue);
            float vw = f.measure(venue + "  \u2022  ", 16f, MONT6, 0.06f);
            float[] cs = f.fitSize(d.channelLogo, 120f, 22f);
            float cw = cs[0] > 0f ? cs[0] + 14f : f.measure(up(d.channel), 16f, MONT6, 0.06f);
            float x0 = lx - (vw + cw) / 2f, vy = f.y(0.982f);
            f.text(venue + (venue.isEmpty() ? "" : "  \u2022  "), x0, vy, 16f, MONT6, 0xFF2A3042, -1, 0.06f, 0f);
            if (cs[0] > 0f) {
                RectF pill = new RectF(x0 + vw, vy - 19f, x0 + vw + cw, vy + 6f);
                f.fill.setColor(0xFF1B1F2E);
                cv.drawRoundRect(pill, 5f, 5f, f.fill);
                f.fit(d.channelLogo, pill.centerX(), pill.centerY(), cs[0], 19f, 255, null);
            } else {
                f.text(up(d.channel), x0 + vw, vy, 16f, MONT6, 0xFF2A3042, -1, 0.06f, 0f);
            }
        }
        float my = f.y(0.962f);
        if (f.moment(lx - W * 0.24f, my - 22f, lx + W * 0.24f, my + 6f)) {
            String lab = label(f.moment), sc = score(f.hs, f.as);
            if (lab != null) {
                f.text(sc == null ? lab : lab + "  " + sc, lx, my, 19f, MONT6, 0xFF1B1F2E, 0, 0.04f, W * 0.47f);
            } else if (d.live || d.start <= 0) {
                f.text(d.live ? "LIVE NOW" : "", lx, my, 19f, MONT6, 0xFF1B1F2E, 0, 0.04f, W * 0.47f);
            } else {
                runs(f, new String[]{dayLong(d), "  AT  ", clock(d), "  " + timeZone(d)}, new float[]{19f, 14f, 19f, 14f},
                        lx, my, MONT6, 0xFF1B1F2E, 0.04f, W * 0.47f);
            }
        }
    }

    /**
     * A slice's outline: between its two edges, on its side of the divider moved by lift (a fraction of the look's
     * height: side A's reaching further down, side B's further up), inside the look.
     */
    private static Path slicePath(Frame f, int i, float lift) {
        float[] sl = SLICES[i];
        boolean a = i < 3;
        Path band = new Path();
        float top = -200f, foot = f.full + 200f;
        band.moveTo(sl[0] * W + SLANT_X * top, top);
        band.lineTo(sl[1] * W + SLANT_X * top, top);
        band.lineTo(sl[1] * W + SLANT_X * foot, foot);
        band.lineTo(sl[0] * W + SLANT_X * foot, foot);
        band.close();
        Path half = new Path();
        if (a) {
            half.moveTo(-10f, -10f);
            half.lineTo(W + 10f, -10f);
        } else {
            half.moveTo(-10f, f.full + 10f);
            half.lineTo(W + 10f, f.full + 10f);
        }
        for (int k = 24; k >= 0; k--) {
            float x = k / 24f;
            half.lineTo(x * W, f.y(divider(x) + (a ? lift : -lift)));
        }
        half.close();
        band.op(half, Path.Op.INTERSECT);
        return band;
    }

    /** Pure: a slice's two colours, deep then light: a light kit's in a cool grey (the reference's white kit on grey-green). */
    static int[] sliceColours(Side s) {
        int body = 0xFF000000 | s.kit, trim = 0xFF000000 | (s.trim == 0 ? mix(s.kit, 0xFF000000, 0.4f) : s.trim);
        if (lum(body) > 0.55) return new int[]{mix(trim, 0xFF4C625B, 0.7f), 0xFFDCE1DF};
        int deepC = mix(body, 0xFF000000, 0.35f);
        int lightC = lum(trim) > 0.6 ? mix(body, 0xFFFFFFFF, 0.12f) : mix(body, trim, 0.6f);
        return new int[]{deepC, lightC};
    }

    /**
     * One slanted slice: its side's colours, fine speed lines along it, its player cut to it (side B's reaching up over
     * the line between the sides by a little, as the reference's heads do; null: its lead, drawn later stepping out).
     */
    private static void slice(Frame f, int i, Side s, Pic p) {
        Canvas cv = f.cv;
        float[] sl = SLICES[i];
        boolean a = i < 3;
        Path path = slicePath(f, i, 0f);
        RectF b = new RectF();
        path.computeBounds(b, true);
        b.intersect(-4f, -4f, W + 4f, f.full + 4f);
        int[] cs = sliceColours(s);
        int trim = 0xFF000000 | (s.trim == 0 ? s.kit : s.trim);
        int layer = cv.saveLayer(-4f, -4f, W + 4f, f.full + 4f, null);
        cv.save();
        cv.clipPath(path);
        float mid = (sl[0] + sl[1]) / 2f * W + SLANT_X * (b.centerY());
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        fill.setShader(new LinearGradient(mid - b.width() * 0.35f, 0f, mid + b.width() * 0.35f, 0f, cs[0], cs[1], Shader.TileMode.CLAMP));
        cv.drawRect(b, fill);
        // fine lines along the slant
        Paint lines = new Paint(Paint.ANTI_ALIAS_FLAG);
        lines.setStrokeWidth(2f);
        Random rnd = f.random(140 + i);
        for (int k = 0; k < 14; k++) {
            float x = b.left + rnd.nextFloat() * b.width() - SLANT_X * b.height();
            lines.setColor(k % 3 == 0 ? a(mix(trim, 0xFFFFFFFF, 0.45f), 110) : 0x22000000);
            cv.drawLine(x, b.top, x + SLANT_X * b.height(), b.bottom, lines);
        }
        cv.restore();
        if (p != null) {
            cv.save();
            cv.clipPath(slicePath(f, i, a ? 0.25f : 0.10f));
            Matrix m = f.at(p, f.x(sl[2]), f.y(sl[3]), sl[4] * W);
            f.photo(p, m, new ColorMatrixColorFilter(grade(1.05f, 1.08f, 0f)), 255);
            if (p.cutout) footFade(f, p, m, new RectF(-4f, -4f, W + 4f, f.full + 4f));
            cv.restore();
        }
        // the slices fade toward the foot of the look (the words' haze)
        f.fade(-4f, -4f, W + 4f, f.full + 4f, f.y(0.86f), f.y(0.99f));
        cv.restoreToCount(layer);
    }

    /** A white strip down one slice edge, on its side of the divider. */
    private static void edge(Frame f, float x0, boolean above, Paint halo, Paint strip) {
        Canvas cv = f.cv;
        cv.save();
        Path half = new Path();
        if (above) {
            half.moveTo(-10f, -10f);
            half.lineTo(W + 10f, -10f);
        } else {
            half.moveTo(-10f, f.full + 10f);
            half.lineTo(W + 10f, f.full + 10f);
        }
        for (int k = 24; k >= 0; k--) half.lineTo(k / 24f * W, f.y(divider(k / 24f)));
        half.close();
        cv.clipPath(half);
        float t = -10f, b = Math.min(f.full + 10f, f.y(0.97f));
        cv.drawLine(x0 * W + SLANT_X * t, t, x0 * W + SLANT_X * b, b, halo);
        cv.drawLine(x0 * W + SLANT_X * t, t, x0 * W + SLANT_X * b, b, strip);
        cv.restore();
    }

    /** A lead stepping out of his slice (a cut-out): drawn over the strips, his foot faded out. */
    private static void leadOut(Frame f, Pic p, float[] sl) {
        Canvas cv = f.cv;
        Matrix m = f.at(p, f.x(sl[2]), f.y(sl[3]), sl[4] * W);
        RectF r = new RectF(0f, 0f, W, f.full);
        int layer = cv.saveLayer(r, null);
        f.glowBehind(p, m, 0x55000000, 14f, 0f, 6f);
        f.photo(p, m, new ColorMatrixColorFilter(grade(1.05f, 1.08f, 0f)), 255);
        footFade(f, p, m, r);
        f.fade(r.left, r.top, r.right, r.bottom, f.y(0.84f), f.y(0.97f));
        cv.restoreToCount(layer);
    }

    // ---- 7. pop art --------------------------------------------------------------------------------------------------

    private static void popArt(Frame f) {
        Data d = f.d;
        float cx = W / 2f;
        Canvas cv = f.cv;
        if (f.base) {
            // the players (a full-art plate has its own: only the words then)
            if (!f.art) {
                List<Pic> hp = pics(f.t, d.home), ap = pics(f.t, d.away);
                for (int i = 0; i < 4; i++) {
                    facet(f, hp.get(i), PosterTheme.WPAP_POP_ART.slot(0, i), d.home);
                    facet(f, ap.get(i), PosterTheme.WPAP_POP_ART.slot(1, i), d.away);
                }
            }
            // the title wedge: the competition
            f.shadow(8f, 2f, 0xCC000000);
            f.text(up(d.comp), cx, f.y(0.06f), 40f, BARLOW8, 0xFFFFFFFF, 0, 0.06f, W * 0.5f);
            f.text("MATCHDAY", cx, f.y(0.115f), 54f, BARLOW8, 0xFFFFD84A, 0, 0.08f, W * 0.4f);
            f.shadow(0f, 0f, 0);
            // the fixture bar
            String when = dayLong(d) + "  \u2022  " + clock(d);
            f.text(when, cx, f.y(0.965f), 28f, MONT7, 0xFFFFFFFF, 0, 0.04f, W * 0.6f);
            f.channel(W - 130f, f.y(0.935f), 170f, 52f, 0xFFFFFFFF);
            crest(f, d.home, 90f, f.y(0.93f), 92f, false);
        }
        float my = f.y(0.905f);
        if (f.moment(200f, my - 50f, W - 260f, my + 16f)) {
            String lab = label(f.moment), sc = score(f.hs, f.as);
            String mid = lab == null ? "  VS  " : sc == null ? "  " + lab + "  " : "  " + sc + "  ";
            String line = codeOf(d.home) + mid + codeOf(d.away);
            f.text(line, cx, my, 66f, BARLOW8, 0xFFFFFFFF, 0, 0.04f, W * 0.56f);
            if (lab != null && sc != null) f.text(lab, cx, my - 62f, 22f, MONT7, 0xFFFFD84A, 0, 0.14f, 0f);
        }
    }

    /** One pop-art player: his head and shoulders posterised into his side's colours, in his stack's place. */
    private static void facet(Frame f, Pic p, float[] slot, Side s) {
        float l = f.x(slot[0]), t0 = f.y(slot[1]), r = f.x(slot[2]), b = f.y(slot[3]);
        float gap = (b - t0) * 0.21f, ex = (l + r) / 2f, ey = t0 + (b - t0) * 0.42f;
        int[] pal = palette(s);
        float drawn = gap * f.s;
        Bitmap post = posterise(p, Math.max(8f, drawn), pal);
        if (post == null) return;
        float k = gap / (p.ed * (post.getWidth() / (float) p.photo.getWidth()));
        Matrix m = new Matrix();
        float px = p.cx * post.getWidth() / (float) p.photo.getWidth(), py = p.cy * post.getHeight() / (float) p.photo.getHeight();
        m.setScale(k, k);
        m.postTranslate(ex - px * k, ey - py * k);
        Canvas cv = f.cv;
        int layer = cv.saveLayer(l - W * 0.1f, t0 - gap * 3f, r + W * 0.1f, b + gap, null);
        Pic tmp = new Pic();
        tmp.photo = post;
        tmp.cutout = true;
        f.glowBehind(tmp, m, 0xFFFFFFFF, 6f, 0f, 0f);
        f.pic.setAlpha(255);
        cv.drawBitmap(post, m, f.pic);
        f.fade(l - W * 0.1f, t0 - gap * 3f, r + W * 0.1f, b + gap, b - (b - t0) * 0.12f, b + gap * 0.4f);
        cv.restoreToCount(layer);
        post.recycle();
        if (tmp.mask != null) tmp.mask.recycle();
    }

    /** Pure: a side's pop-art palette, darkest first: its kit deep, its kit, its trim, light, white. */
    static int[] palette(Side s) {
        int k = 0xFF000000 | s.kit, t = 0xFF000000 | (s.trim == 0 ? 0xFFFFFFFF : s.trim);
        return new int[]{mix(k, 0xFF000000, 0.72f), mix(k, 0xFF000000, 0.35f), k, mix(k, t, 0.55f), mix(t, 0xFFFFFFFF, 0.6f)};
    }

    /** A photo posterised in a palette (its light in as many steps), about px between his eyes; null without it. */
    static Bitmap posterise(Pic p, float px, int[] pal) {
        if (p.photo == null || p.photo.isRecycled()) return null;
        float k = Math.min(1f, px / p.ed);
        int w = Math.max(2, Math.round(p.photo.getWidth() * k)), h = Math.max(2, Math.round(p.photo.getHeight() * k));
        Bitmap small = Bitmap.createScaledBitmap(p.photo, w, h, true);
        Bitmap out = small.isMutable() && small != p.photo ? small : small.copy(Bitmap.Config.ARGB_8888, true);
        if (out != small && small != p.photo) small.recycle();
        int[] px0 = new int[w * h];
        out.getPixels(px0, 0, w, 0, 0, w, h);
        int n = pal.length;
        for (int i = 0; i < px0.length; i++) {
            int c = px0[i], al = c >>> 24;
            if (al == 0) continue;
            int lv = FixturePoster.luma(c);
            int step = Math.min(n - 1, lv * n / 256);
            px0[i] = al << 24 | (pal[step] & 0xFFFFFF);
        }
        out.setPixels(px0, 0, w, 0, 0, w, h);
        return out;
    }

    // ---- 8. the chevron glow -----------------------------------------------------------------------------------------

    private static void chevron(Frame f) {
        Data d = f.d;
        float cx = W / 2f;
        if (f.base) {
            if (!f.art) {
                List<Pic> hp = pics(f.t, d.home), ap = pics(f.t, d.away);
                lit(f, hp.get(0), W * 0.27f, f.y(0.29f), 0.10f * W, d.home, f.y(0.62f), f.y(0.71f), 0f, W / 2f);
                lit(f, ap.get(0), W * 0.73f, f.y(0.29f), 0.10f * W, d.away, f.y(0.62f), f.y(0.71f), W / 2f, W);
            }
            // the channel's round badge, the day and kick-off
            float by = f.y(0.885f);
            Paint ring = f.fill;
            ring.setShader(new LinearGradient(cx - 70f, by - 70f, cx + 70f, by + 70f, 0xFFF4F6FA, 0xFF8C94A6, Shader.TileMode.CLAMP));
            f.cv.drawCircle(cx, by, 66f, ring);
            ring.setShader(null);
            ring.setColor(0xFF0B0E18);
            f.cv.drawCircle(cx, by, 58f, ring);
            f.channel(cx, by, 92f, 40f, 0xFFFFFFFF);
            f.text(d.live ? "LIVE NOW" : dayLong(d) + "  \u2022  " + clock(d) + " " + startWord(d.sport), cx, f.y(0.965f), 28f, MONT7,
                    0xFFE6EAF2, 0, 0.06f, W * 0.86f);
        }
        float my = f.y(0.785f);
        if (f.moment(60f, my - 110f, W - 60f, my + 20f)) {
            String lab = label(f.moment), sc = score(f.hs, f.as);
            String mid = lab == null ? (ComingUp.FOOTBALL.equals(d.sport) ? "v" : "at") : sc == null ? "" : sc;
            metal(f, codeOf(d.home), mid, codeOf(d.away), cx, my);
            if (lab != null) f.text(lab, cx, my - 118f, 26f, MONT7, 0xFFFFFFFF, 0, 0.16f, 0f);
        }
    }

    /** The teams' codes in metal ("ARS v MUN"): white to steel, a dark edge, the word between them smaller. */
    private static void metal(Frame f, String a, String mid, String b, float cx, float base) {
        float size = 136f, ms = mid.length() > 2 ? 84f : 64f;
        float aw = f.measure(a, size, BARLOW8, 0.02f), bw = f.measure(b, size, BARLOW8, 0.02f), mw = f.measure(mid, ms, BARLOW8, 0f), gap = 26f;
        float total = aw + bw + mw + gap * 2f, k = Math.min(1f, W * 0.9f / total);
        float x = cx - total * k / 2f;
        Shader sh = new LinearGradient(0f, base - size * k * 0.75f, 0f, base, new int[]{0xFFFFFFFF, 0xFFD5DAE4, 0xFF8D96AA, 0xFFE8ECF2},
                new float[]{0f, 0.45f, 0.55f, 1f}, Shader.TileMode.CLAMP);
        for (String[] part : new String[][]{{a, "1"}, {mid, "0"}, {b, "1"}}) {
            boolean big = "1".equals(part[1]);
            float sz = (big ? size : ms) * k;
            f.set(sz, BARLOW8, 0xFFFFFFFF, big ? 0.02f : 0f);
            f.ink.setShadowLayer(10f, 0f, 3f, 0xCC000000);
            f.ink.setShader(sh);
            float w = f.ink.measureText(part[0]);
            f.cv.drawText(part[0], x, base, f.ink);
            f.ink.setShader(null);
            f.ink.clearShadowLayer();
            x += w + gap * k;
        }
    }

    /** A lit player for the beam looks: a glow of his side's colour round him, then him, his foot fading out. */
    private static void lit(Frame f, Pic p, float ex, float ey, float gap, Side s, float fade0, float fade1, float l, float r) {
        Canvas cv = f.cv;
        Matrix m = f.at(p, ex, ey, gap);
        int layer = cv.saveLayer(l, 0f, r, fade1, null);
        f.glowBehind(p, m, a(readable(s.kit, 0xFF000000, 3.0), 230), 28f, 0f, 0f);
        f.photo(p, m, new ColorMatrixColorFilter(grade(1.0f, 1.1f, 0f)), 255);
        f.fade(l, 0f, r, fade1, fade0, fade1);
        cv.restoreToCount(layer);
    }

    // ---- 9. the neon beam --------------------------------------------------------------------------------------------

    private static void neon(Frame f) {
        Data d = f.d;
        float cx = W / 2f;
        if (f.base) {
            if (!f.art) {
                List<Pic> hp = pics(f.t, d.home), ap = pics(f.t, d.away);
                lit(f, hp.get(0), W * 0.26f, f.y(0.34f), 0.10f * W, d.home, f.y(0.68f), f.y(0.78f), 0.03f * W, W / 2f - 6f);
                lit(f, ap.get(0), W * 0.74f, f.y(0.34f), 0.10f * W, d.away, f.y(0.68f), f.y(0.78f), W / 2f + 6f, 0.97f * W);
            }
            // the competition at the top
            f.fit(d.logoDark(), cx, f.y(0.065f), 220f, 70f, 255, null);
            // the names in neon, the day, the channel
            int hc = readable(d.home.kit, 0xFF05060A, 4.0), ac = readable(d.away.kit, 0xFF05060A, 4.0);
            float ny = f.y(0.855f);
            f.shadow(18f, 0f, hc);
            f.text(nameFor(d.home, 12), cx - 80f, ny, 62f, KHAND7, mix(hc, 0xFFFFFFFF, 0.35f), 1, 0.02f, W * 0.38f);
            f.shadow(18f, 0f, ac);
            f.text(nameFor(d.away, 12), cx + 80f, ny, 62f, KHAND7, mix(ac, 0xFFFFFFFF, 0.35f), -1, 0.02f, W * 0.38f);
            f.shadow(0f, 0f, 0);
            f.text(dayAndStart(d), cx, f.y(0.905f), 28f, MONT6, 0xFFD8DEEA, 0, 0.06f, W * 0.84f);
            f.channel(cx, f.y(0.948f), 200f, 46f, 0xFFFFFFFF);
        }
        float my = f.y(0.85f);
        if (f.moment(cx - 76f, my - 66f, cx + 76f, my + 12f)) {
            String lab = label(f.moment), sc = score(f.hs, f.as);
            f.shadow(16f, 0f, 0xFFFFFFFF);
            if (lab == null) f.text("VS", cx, my, 50f, KHAND7, 0xFFFFFFFF, 0, 0.04f, 0f);
            else f.text(sc == null ? (HT.equals(f.moment) ? "HT" : "FT") : sc, cx, my, 50f, KHAND7, 0xFFFFFFFF, 0, 0f, 150f);
            f.shadow(0f, 0f, 0);
            if (lab != null) f.text(lab, cx, my - 58f, 18f, MONT7, 0xFFFFFFFF, 0, 0.14f, 0f);
        }
    }

    // ---- 10. the bokeh layers ----------------------------------------------------------------------------------------

    private static void bokeh(Frame f) {
        Data d = f.d;
        float cx = W / 2f;
        if (f.base) {
            if (!f.art) {
                List<Pic> hp = pics(f.t, d.home), ap = pics(f.t, d.away);
                // the back ones first, smaller and softer
                float[][] tiers = {{0.29f, 0.12f, 0.052f, 170f}, {0.21f, 0.27f, 0.066f, 215f}, {0.245f, 0.445f, 0.092f, 255f}};
                for (int i = 2; i >= 0; i--) {
                    float[] tr = tiers[2 - i];
                    tier(f, hp.get(i), W * tr[0], f.y(tr[1]), tr[2] * W, d.home, Math.round(tr[3]), true);
                    tier(f, ap.get(i), W * (1f - tr[0]), f.y(tr[1]), tr[2] * W, d.away, Math.round(tr[3]), false);
                }
            }
            crest(f, d.home, cx - 160f, f.y(0.86f), 100f, false);
            crest(f, d.away, cx + 160f, f.y(0.86f), 100f, false);
            f.text(nameFor(d.home, 14) + "  v  " + nameFor(d.away, 14), cx, f.y(0.925f), 36f, MONT7, 0xFFFFFFFF, 0, 0.06f, W * 0.86f);
            f.text(dayAndStart(d), cx, f.y(0.958f), 24f, MONT6, 0xFFD6DBE6, 0, 0.06f, W * 0.8f);
            f.liveOn(cx, f.y(0.985f), 30f, 0xFFFFFFFF, false, W * 0.6f);
        }
        float my = f.y(0.86f);
        if (f.moment(cx - 90f, my - 48f, cx + 90f, my + 40f)) {
            String lab = label(f.moment), sc = score(f.hs, f.as);
            if (lab == null) f.text("VS", cx, my + 18f, 52f, MONT8, 0xFFFFFFFF, 0, 0.04f, 0f);
            else {
                f.text(lab, cx, my - 18f, 18f, MONT7, 0xFFFFFFFF, 0, 0.14f, 170f);
                if (sc != null) f.text(sc, cx, my + 30f, 46f, MONT8, 0xFFFFFFFF, 0, 0f, 170f);
            }
        }
    }

    /** One tier of the bokeh: a player at a size and alpha, a glow of his colour, his foot fading. */
    private static void tier(Frame f, Pic p, float ex, float ey, float gap, Side s, int alpha, boolean home) {
        Canvas cv = f.cv;
        Matrix m = f.at(p, ex, ey, gap);
        float l = home ? 0f : W / 2f, r = home ? W / 2f : W, foot = ey + gap * 4.6f;
        int layer = cv.saveLayer(l, 0f, r, Math.min(f.full, foot + 2f), null);
        f.glowBehind(p, m, a(readable(s.kit, 0xFF000000, 2.4), 150), 22f, 0f, 0f);
        f.photo(p, m, new ColorMatrixColorFilter(grade(1.0f, 1.06f, 0f)), alpha);
        f.fade(l, 0f, r, foot + 2f, foot - gap * 1.6f, foot);
        cv.restoreToCount(layer);
    }

    // ---- 11. the arena spotlights ------------------------------------------------------------------------------------

    private static void arena(Frame f) {
        Data d = f.d;
        float cx = W / 2f;
        Canvas cv = f.cv;
        if (f.base) {
            List<Pic> hp = f.art ? null : pics(f.t, d.home), ap = f.art ? null : pics(f.t, d.away);
            float floor = f.y(0.82f);
            // the players (a full-art plate has its own: only the words then)
            for (int side = 0; side < 2 && !f.art; side++) {
                Pic p = (side == 0 ? hp : ap).get(0);
                float ex = side == 0 ? W * 0.28f : W * 0.72f, ey = f.y(0.33f), gap = 0.10f * W;
                Matrix m = f.at(p, ex, ey, gap);
                float l = side == 0 ? 0f : W / 2f, r = side == 0 ? W / 2f : W;
                // his reflection on the glossy floor: upside down, faint, fading
                int layer = cv.saveLayer(l, floor, r, f.full, null);
                Matrix mr = new Matrix(m);
                mr.postScale(1f, -1f, 0f, floor);
                f.photo(p, mr, new ColorMatrixColorFilter(grade(0.8f, 1f, -30f)), 70);
                f.fade(l, floor, r, f.full, floor, floor + (f.full - floor) * 0.7f);
                cv.restoreToCount(layer);
                // him, lit from above (warm on his head and shoulders), standing to the floor
                int l2 = cv.saveLayer(l, 0f, r, floor, null);
                f.glowBehind(p, m, 0x80FFE2A0, 24f, 0f, -6f);
                f.photo(p, m, new ColorMatrixColorFilter(grade(1.0f, 1.12f, 4f)), 255);
                Paint warm = new Paint();
                warm.setShader(new LinearGradient(0f, ey - gap * 3f, 0f, ey + gap * 5f, 0x40FFD890, 0x00FFD890, Shader.TileMode.CLAMP));
                warm.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP));
                cv.drawRect(l, 0f, r, floor, warm);
                f.fade(l, 0f, r, floor, floor - gap * 1.4f, floor);
                cv.restoreToCount(l2);
            }
            // the competition and MATCHDAY at the top
            f.fit(d.logoDark(), cx, f.y(0.055f), 200f, 66f, 255, null);
            f.text("MATCHDAY", cx, f.y(0.125f), 30f, MONT7, 0xFFE8C77A, 0, 0.3f, 0f);
            // the names on the floor, the day, the channel
            f.shadow(10f, 0f, 0xCC000000);
            f.text(nameFor(d.home, 12), W * 0.28f, f.y(0.875f), 54f, BARLOW8, 0xFFFFFFFF, 0, 0.02f, W * 0.42f);
            f.text(nameFor(d.away, 12), W * 0.72f, f.y(0.875f), 54f, BARLOW8, 0xFFFFFFFF, 0, 0.02f, W * 0.42f);
            f.shadow(0f, 0f, 0);
            f.text(dayAndStart(d), cx, f.y(0.925f), 26f, MONT6, 0xFFEADFC6, 0, 0.06f, W * 0.84f);
            f.channel(cx, f.y(0.965f), 190f, 44f, 0xFFFFFFFF);
        }
        float my = f.y(0.47f);
        if (f.moment(cx - 110f, my - 70f, cx + 110f, my + 40f)) {
            String lab = label(f.moment), sc = score(f.hs, f.as);
            f.shadow(20f, 0f, 0xFFB98A2E);
            if (lab == null) {
                f.set(96f, MONT8, 0xFFF3D58A, 0f);
                f.ink.setTextSkewX(-0.15f);
                float vw = f.ink.measureText("VS");
                cv.drawText("VS", cx - vw / 2f, my + 30f, f.ink);
                f.ink.setTextSkewX(0f);
            } else {
                f.text(lab, cx, my - 26f, 22f, MONT7, 0xFFF3D58A, 0, 0.14f, 200f);
                if (sc != null) f.text(sc, cx, my + 34f, 64f, MONT8, 0xFFFFFFFF, 0, 0f, 200f);
            }
            f.shadow(0f, 0f, 0);
        }
    }

    // ---- full-art plates: only the words, where the user's own picture had its lettering ------------------------------

    /**
     * Pure: how a full-art plate pw by ph (its picture's pixels) sits in a frame w by contentH: {pixels a design unit (the
     * plate 1080 across), the frame's top left on the plate (design units; below 0 where the frame is wider than the plate
     * shows), the plate's height (design units)}. Never stretched: as big as keeps the part to keep wholly in the frame
     * (keep: the manifest's, with the look's words, wordsBox; [0, 0, 1, 1]: the whole picture, nothing cropped) and no bigger
     * than covers it; the crop as near the plate's middle as keeps that part in. A plate narrower or shorter than the frame
     * stands in its middle; the rest of the frame shows the plate made soft behind it (Frame.fullPlate).
     */
    static float[] cover(PosterTheme t, float pw, float ph, int w, int contentH, float[] keep) {
        float plateH = W * ph / Math.max(1f, pw);
        float[] words = wordsBox(t);
        float[] box = keep == null ? words : new float[]{Math.min(keep[0], words[0]), Math.min(keep[1], words[1]),
                Math.max(keep[2], words[2]), Math.max(keep[3], words[3])};
        float bw = Math.max(1f, (box[2] - box[0]) * W), bh = Math.max(1f, (box[3] - box[1]) * plateH);
        float k = Math.min(Math.max(w / W, contentH / plateH), Math.min(w / bw, contentH / bh));
        float vw = w / k, vh = contentH / k;
        float ox = vw >= W ? (W - vw) / 2f : place(W, vw, box[0] * W, box[2] * W);
        float oy = vh >= plateH ? (plateH - vh) / 2f : place(plateH, vh, box[1] * plateH, box[3] * plateH);
        return new float[]{k, ox, oy, plateH};
    }

    /** Pure: where a window win long starts along a plate len long (longer) to keep a..b in it, as near the middle as that allows. */
    static float place(float len, float win, float a, float b) {
        float mid = (len - win) / 2f;
        float o = b - a <= win ? Math.max(b - win, Math.min(a, mid)) : (a + b - win) / 2f;
        return Math.max(0f, Math.min(len - win, o));
    }

    /** Pure: the part of a look's full-art plate its words take ({x0, y0, x1, y1}, fractions, a little room round them). */
    static float[] wordsBox(PosterTheme t) {
        switch (t) {
            case EDITORIAL_CHESTERFIELD: return new float[]{0.06f, 0.115f, 0.94f, 0.505f};
            case SPLIT_PANEL_CHIAROSCURO: return new float[]{0.06f, 0.16f, 0.94f, 0.965f};
            case MATCHDAY_GLOW_SPLIT: return new float[]{0.05f, 0.07f, 0.95f, 0.615f};
            case SPLIT_GRUNGE_PROFILE: return new float[]{0.12f, 0.36f, 0.88f, 0.97f};
            case MONOCHROME_FACEOFF: return new float[]{0.02f, 0.20f, 0.98f, 0.96f};
            case DIAGONAL_SIX_SLICE: return new float[]{0.05f, 0.04f, 0.94f, 0.975f};
            default: return new float[]{0.04f, 0.03f, 0.96f, 0.99f};
        }
    }

    /**
     * A full-art plate's poster (Frame.art): the plate (its edges carried on past it), then only the look's words, where
     * the user's picture had its lettering: the six looks of the reference pictures by their own words (measured from the
     * pictures, as fractions of them); the other five by their usual words, their photos and drawn art left out (the
     * picture has its players). No cut-outs, no drawn sofa, no wall tint, no kit recolour: the plate as it is.
     */
    static void drawArt(Frame f) {
        Canvas cv = f.cv;
        cv.save();
        cv.scale(f.s, f.s);
        cv.translate(-f.ox, -f.oy);
        if (f.base) {
            f.fullPlate(f.d.plate);
            if (f.d.drawn) guard(f);
        }
        switch (f.t) {
            case EDITORIAL_CHESTERFIELD: sofaWords(f); break;
            case SPLIT_PANEL_CHIAROSCURO: splitWords(f); break;
            case MATCHDAY_GLOW_SPLIT: glowWords(f); break;
            case SPLIT_GRUNGE_PROFILE: grungeWords(f); break;
            case MONOCHROME_FACEOFF: faceoffWords(f); break;
            case DIAGONAL_SIX_SLICE: slicesWords(f); break;
            case WPAP_POP_ART: popArt(f); break;
            case BROADCAST_CHEVRON: chevron(f); break;
            case NEON_ENERGY_BEAM: neon(f); break;
            case BOKEH_TIERED_COLLAGE: bokeh(f); break;
            case ARENA_SPOTLIGHT_DUEL: arena(f); break;
            default: break;
        }
        f.shadow(0f, 0f, 0);
        cv.restore();
    }

    // ---- a drawn plate's light, and the ground its words need (the poster service's pictures) --------------------------

    /**
     * A ground as light as one may be under light words (GROUND_DARK) and as dark as one may be under dark words
     * (GROUND_LIGHT), 0..1 (luma). Set from the household's own six pictures, whose words read well where the pictures
     * had them: the lightest there is under 0.34 behind white words, the darkest over 0.7 behind dark ones, so a picture
     * that left the room as they do is not touched. The most a ground is laid on (SCRIM_MAX, VEIL_MAX), and the least
     * worth laying (GROUND_LEAST), as alphas.
     */
    static final float GROUND_DARK = 0.34f, GROUND_LIGHT = 0.68f;
    /** As light as a ground may be under names in their kits' colours (they are made readable on near-black: the glow's, the neon's). */
    static final float GROUND_DEEP = 0.14f;
    static final int SCRIM_MAX = 214, VEIL_MAX = 224, GROUND_LEAST = 26;
    /** Places a part of a plate is looked at, each way. */
    private static final int LOOKS = 28;
    /** A spot's ground past the part measured (the words' ends are inside it), and how far out it is whole before it melts. */
    private static final float SPREAD = 1.6f, CORE = 0.62f;

    /** Pure: a colour's light, 0..1 (as the eye weighs its red, green and blue). */
    static float luma(int c) {
        return (0.299f * ((c >> 16) & 0xFF) + 0.587f * ((c >> 8) & 0xFF) + 0.114f * (c & 0xFF)) / 255f;
    }

    /** Pure: of the first n lights (sorted here): {the darkest third's mean, the brightest third's}; with none: {0, 1}. */
    static float[] thirds(float[] a, int n) {
        if (a == null || n <= 0) return new float[]{0f, 1f};
        n = Math.min(n, a.length);
        java.util.Arrays.sort(a, 0, n);
        int k = Math.max(1, n / 3);
        float lo = 0f, hi = 0f;
        for (int i = 0; i < k; i++) {
            lo += a[i];
            hi += a[n - 1 - i];
        }
        return new float[]{lo / k, hi / k};
    }

    /**
     * A picture's light in a part of it (x0, y0 to x1, y1, fractions of it), looked at in LOOKS places each way: {its
     * darkest third, its brightest third}. Null when the picture cannot be read (let go, or held by the graphics chip).
     */
    static float[] lightIn(Bitmap p, float x0, float y0, float x1, float y1) {
        if (p == null || p.isRecycled()) return null;
        int pw = p.getWidth(), ph = p.getHeight();
        if (pw <= 0 || ph <= 0) return null;
        int l = Math.max(0, Math.min(pw - 1, Math.round(x0 * pw))), r = Math.max(l + 1, Math.min(pw, Math.round(x1 * pw)));
        int t = Math.max(0, Math.min(ph - 1, Math.round(y0 * ph))), b = Math.max(t + 1, Math.min(ph, Math.round(y1 * ph)));
        int nx = Math.min(LOOKS, r - l), ny = Math.min(LOOKS, b - t), n = 0;
        int[] row = new int[r - l];
        float[] lights = new float[nx * ny];
        try {
            for (int j = 0; j < ny; j++) {
                p.getPixels(row, 0, r - l, l, t + (int) ((j + 0.5f) * (b - t) / ny), r - l, 1);
                for (int i = 0; i < nx; i++) lights[n++] = luma(row[(int) ((i + 0.5f) * (r - l) / nx)]);
            }
        } catch (RuntimeException e) {
            return null;
        }
        return thirds(lights, n);
    }

    /**
     * Pure: the black (its alpha, 0 to SCRIM_MAX) to lay under light words on a ground whose brightest third is this
     * light: enough to bring it down to the light the words can stand on (GROUND_DARK for white ones, GROUND_DEEP for
     * names in their kits' colours), none when it is about that dark already.
     */
    static int darkFor(float bright, float target) {
        if (!(bright > target)) return 0;
        int a = Math.round(255f * (1f - target / Math.min(1f, bright)));
        return a < GROUND_LEAST ? 0 : Math.min(SCRIM_MAX, a);
    }

    static int darkFor(float bright) {
        return darkFor(bright, GROUND_DARK);
    }

    /**
     * Pure: the veil of a light colour (its alpha, 0 to VEIL_MAX) to lay under dark words where the ground's darkest
     * third is this dim: enough to lift it to GROUND_LIGHT, none when it is about that light already.
     */
    static int paleFor(float dim, int veil) {
        if (!(dim < GROUND_LIGHT)) return 0;
        float d = Math.max(0f, dim), v = Math.max(GROUND_LIGHT + 0.1f, luma(veil));
        int a = Math.round(255f * (GROUND_LIGHT - d) / (v - d));
        return a < GROUND_LEAST ? 0 : Math.min(VEIL_MAX, a);
    }

    /**
     * A ground across the plate from y0 to y1 (fractions of it), melting away above and below it (not past the plate's own
     * top or foot, where it runs on with the plate's carried-on edge).
     */
    private static void band(Frame f, float y0, float y1, int colour) {
        float m = f.hy(0.045f), top = f.hy(y0), bot = f.hy(y1);
        boolean fromTop = y0 <= 0f, toFoot = y1 >= 1f;
        // a sliver of frame past the plate's top or foot shows its edge carried on: the ground goes with it (not onto a backdrop)
        float a = fromTop ? (f.oy < top && f.oy >= top - Frame.MARGIN ? f.oy : top) : top - m;
        float b = toFoot ? (f.full > bot && f.full <= bot + Frame.MARGIN ? f.full : bot) : bot + m, h = Math.max(1f, b - a);
        int clear = colour & 0xFFFFFF;
        float p1 = Math.max(0f, Math.min(1f, (top - a) / h)), p2 = Math.max(p1, Math.min(1f, (bot - a) / h));
        Paint p = new Paint();
        p.setShader(new LinearGradient(0f, a, 0f, b, new int[]{fromTop ? colour : clear, colour, colour, toFoot ? colour : clear},
                new float[]{0f, p1, p2, 1f}, Shader.TileMode.CLAMP));
        float right = f.ox + f.w / f.s;
        f.cv.drawRect(f.ox >= -Frame.MARGIN ? Math.min(0f, f.ox) : 0f, a, right <= W + Frame.MARGIN ? Math.max(W, right) : W, b, p);
    }

    /** A soft oval ground about (cx, cy), rx by ry (design units): whole to CORE of the way out, melting away from there. */
    private static void oval(Frame f, float cx, float cy, float rx, float ry, int colour) {
        RadialGradient g = new RadialGradient(0f, 0f, 1f, new int[]{colour, colour, colour & 0xFFFFFF}, new float[]{0f, CORE, 1f},
                Shader.TileMode.CLAMP);
        Matrix m = new Matrix();
        m.setScale(rx, ry);
        m.postTranslate(cx, cy);
        g.setLocalMatrix(m);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(g);
        f.cv.drawRect(cx - rx, cy - ry, cx + rx, cy + ry, p);
    }

    /** A dark ground for light words across the plate from y0 to y1, as dark as the plate there needs (none where it is dark already). */
    private static void darkBand(Frame f, float y0, float y1, float target) {
        float[] l = lightIn(f.d.plate, 0f, y0, 1f, y1);
        int a = l == null ? SCRIM_MAX : darkFor(l[1], target);
        if (a > 0) band(f, y0, y1, a << 24);
    }

    private static void darkBand(Frame f, float y0, float y1) {
        darkBand(f, y0, y1, GROUND_DARK);
    }

    /** A light ground for dark words across the plate from y0 to y1, as light as the plate there needs (none where it is light already). */
    private static void paleBand(Frame f, float y0, float y1, int rgb) {
        float[] l = lightIn(f.d.plate, 0f, y0, 1f, y1);
        int a = l == null ? VEIL_MAX : paleFor(l[0], rgb);
        if (a > 0) band(f, y0, y1, a << 24 | (rgb & 0xFFFFFF));
    }

    /**
     * A soft ground for words in the middle of the picture: the plate measured mx by my either side of (cx, cy) (fractions
     * of it), the ground laid spread times that wide and tall; dark for light words (rgb 0), else a veil of that colour.
     */
    private static void spot(Frame f, float cx, float cy, float mx, float my, float spread, boolean dark, int rgb) {
        float[] l = lightIn(f.d.plate, cx - mx, cy - my, cx + mx, cy + my);
        int a = dark ? (l == null ? SCRIM_MAX : darkFor(l[1])) : (l == null ? VEIL_MAX : paleFor(l[0], rgb));
        if (a > 0) oval(f, cx * W, f.hy(cy), mx * W * spread, f.hy(my) * spread, a << 24 | (dark ? 0 : rgb & 0xFFFFFF));
    }

    /**
     * Over a plate the poster service drew (Data.drawn): the ground each look's words need where the picture did not leave
     * it (a white kit under white names, a bright sky behind the competition's mark, a dark wall behind the sofa's dark
     * words). The service asks its pictures for room for the words and cannot promise it, so the room is measured here,
     * part by part, where this look's words go; a part that is right already is left exactly as it was drawn. Before the
     * words, once (with the plate: the moment's words sit on the same grounds). The household's own pictures never come
     * here: their words are in the places and colours the pictures themselves had them.
     */
    static void guard(Frame f) {
        if (f.d.plate == null || f.d.plate.isRecycled()) return;
        switch (f.t) {
            case EDITORIAL_CHESTERFIELD: {
                // everything on the wall is dark: the heading, the crests' line and the V, the day, the ground, LIVE ON
                float[] fit = sofaFit(f.d);
                paleBand(f, fit[1], fit[1] + (WORDS_FOOT - WORDS_TOP) * fit[0], 0xEEEAE4);
                break;
            }
            case SPLIT_PANEL_CHIAROSCURO:
                // the crests in white lines and VS down the spine; the lockup, the day and LIVE ON, dark in the mist; the foot's line
                spot(f, 0.5013f, 0.2877f, 0.075f, 0.125f, SPREAD, true, 0);
                spot(f, 0.5f, 0.6825f, 0.16f, 0.0475f, 2.5f, false, 0xE6E8EC);
                darkBand(f, 0.93f, 1f);
                break;
            case MATCHDAY_GLOW_SPLIT:
                // the lockup, the names (in their kits' colours) and the day along the top; the crests and the mark stacked down the middle
                darkBand(f, 0.06f, 0.275f, GROUND_DEEP);
                spot(f, 0.5035f, 0.47f, 0.07f, 0.145f, SPREAD, true, 0);
                break;
            case SPLIT_GRUNGE_PROFILE:
                // the mark over the seam, the city under the banner (its own ground), then the foot (under its own soft dark)
                spot(f, 0.4983f, 0.4257f, 0.075f, 0.065f, SPREAD, true, 0);
                spot(f, 0.5f, 0.545f, 0.21f, 0.024f, 1.35f, true, 0);
                darkBand(f, 0.865f, 1f);
                break;
            case MONOCHROME_FACEOFF:
                // the stack in cream; the competition, the names, the mark, the ground and the time (under their own soft dark)
                spot(f, 0.5f, 0.245f, 0.09f, 0.05f, SPREAD, true, 0);
                darkBand(f, 0.685f, 1f);
                break;
            case DIAGONAL_SIX_SLICE:
                // the competition top right and the fixture's lines foot left, dark on the plaster
                spot(f, 0.9128f, 0.077f, 0.085f, 0.045f, SPREAD, false, 0xF2F3F5);
                spot(f, 0.2513f, 0.953f, 0.2f, 0.03f, SPREAD, false, 0xF2F3F5);
                break;
            case WPAP_POP_ART:
                darkBand(f, 0f, 0.135f);
                darkBand(f, 0.855f, 1f);
                break;
            case BROADCAST_CHEVRON:
                darkBand(f, 0.685f, 1f);
                break;
            case NEON_ENERGY_BEAM:
                // the competition at the top; the names in neon (their kits' colours), the day and the channel at the foot
                spot(f, 0.5f, 0.065f, 0.12f, 0.04f, SPREAD, true, 0);
                darkBand(f, 0.785f, 1f, GROUND_DEEP);
                break;
            case BOKEH_TIERED_COLLAGE:
                darkBand(f, 0.8f, 1f);
                break;
            case ARENA_SPOTLIGHT_DUEL:
                darkBand(f, 0f, 0.14f);
                spot(f, 0.5f, 0.47f, 0.11f, 0.06f, SPREAD, true, 0);
                darkBand(f, 0.83f, 1f);
                break;
            default:
                break;
        }
    }

    /** A crest fitted in a box bw by bh about (cx, cy) (white: in white lines, Side.lines); its initials in a disc without one. */
    static void crestIn(Frame f, Side s, float cx, float cy, float bw, float bh, boolean white) {
        if (f.fit(white ? s.lines() : s.crest, cx, cy, bw, bh, 255, null) == null) crest(f, s, cx, cy, Math.min(bw, bh), white);
    }

    /** A soft dark oval (rx by ry about cx, cy) under words the picture's own lettering had on a busy part. */
    static void scrim(Frame f, float cx, float cy, float rx, float ry, int colour) {
        RadialGradient g = new RadialGradient(0f, 0f, 1f, new int[]{colour, a(colour, (colour >>> 24) * 3 / 5), a(colour, 0)},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP);
        Matrix m = new Matrix();
        m.setScale(rx, ry);
        m.postTranslate(cx, cy);
        g.setLocalMatrix(m);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(g);
        f.cv.drawRect(cx - rx, cy - ry, cx + rx, cy + ry, p);
    }

    /**
     * The sofa picture's colours: its heading's navy, its day line's charcoal, the ground's maroon, LIVE ON's grey, the V's
     * red and its darker edge; the dark ink a channel logo's light lettering takes on a light wall.
     */
    static final int ART_SOFA_HEAD = 0xFF141B2C, ART_SOFA_DAY = 0xFF24252C, ART_SOFA_GROUND = 0xFF76343F, ART_SOFA_LIVE = 0xFF46474B,
            ART_SOFA_V = 0xFFBF1C39, ART_SOFA_V_EDGE = 0xFF8A1026, ART_PILL = 0xFF16181D;

    /**
     * The Studio sofa's words over its picture (the sofa triptych's places, sizes and colours): the competition, its icon in
     * the heading's navy then its name; the crests standing on one line either side of the V (at half and full time the
     * label and the score in its place); the day and kick-off; the ground in maroon italics; LIVE ON and the channel's logo.
     * The picture's letters are narrower than the app's fonts: Inter, squeezed to their widths.
     */
    private static void sofaWords(Frame f) {
        Data d = f.d;
        float cx = W / 2f;
        // On a picture the service drew the people sit as it drew them: the words are fitted in the wall above their heads
        // (sofaFit), all of them together, smaller and higher; as the reference has them otherwise.
        float[] fit = sofaFit(d);
        float k = fit[0], y0 = f.y(WORDS_TOP), yT = f.y(fit[1]);
        boolean fitted = k != 1f || fit[1] != WORDS_TOP;
        if (fitted) {
            f.cv.save();
            f.cv.translate(cx * (1f - k), yT - y0 * k);
            f.cv.scale(k, k);
        }
        if (f.base) {
            float iconH = f.hy(0.0427f);
            Bitmap icon = d.compLight != null ? d.compLight : d.iconLight();
            ColorFilter navy = d.compLight != null ? new PorterDuffColorFilter(ART_SOFA_HEAD, PorterDuff.Mode.SRC_IN) : null;
            float[] is = f.fitSize(icon, iconH * 1.8f, iconH);
            String comp = up(d.comp);
            float size = 0.0441f * W, gap = is[0] > 0f ? 0.02f * W : 0f, bold = 0.022f, sx = 0.96f;
            float tw = Math.min(f.squeezedWidth(comp, size, INTER6, sx) + size * bold, W * 0.88f - is[0] - gap);
            float x0 = cx - (is[0] + gap + tw) / 2f;
            if (is[0] > 0f) f.fit(icon, x0 + is[0] / 2f, f.y(0.153f), is[0], iconH, 255, navy);
            f.squeezed(comp, x0 + is[0] + gap, f.y(0.1625f), size, INTER6, ART_SOFA_HEAD, -1, sx, bold, tw);
            float bw = 0.263f * W, bh = f.hy(0.18f), foot = f.y(0.36f);
            crestOnLine(f, d.home, 0.275f * W, foot, bw, bh);
            crestOnLine(f, d.away, 0.727f * W, foot, bw, bh);
            f.squeezed(dayAndStart(d), cx, f.y(0.4164f), 0.0386f * W, INTER6, ART_SOFA_DAY, 0, 0.9f, 0f, W * 0.8f);
            if (!d.venue.isEmpty()) {
                f.set(0.0386f * W, INTER5, ART_SOFA_GROUND, 0f);
                f.ink.setTextSkewX(-0.21f);
                f.ink.setTextScaleX(0.87f);
                String v = up(d.venue);
                float vw = f.ink.measureText(v);
                if (vw > W * 0.8f) {
                    f.ink.setTextScaleX(0.87f * W * 0.8f / vw);
                    vw = W * 0.8f;
                }
                f.cv.drawText(v, cx - vw / 2f, f.y(0.446f), f.ink);
                f.ink.setTextSkewX(0f);
                f.ink.setTextScaleX(1f);
            }
            f.liveOnArt(cx, f.y(0.4816f), 0.0275f * W, INTER6, 0.27f * W, f.hy(0.04f), ART_SOFA_LIVE, ART_PILL, W * 0.6f);
        }
        float vy = f.y(0.2824f), vh = f.hy(0.0569f);
        // the moment's place as it lands on the poster (fitted with the rest)
        float mw = 0.095f * W * k, mt = yT + (vy - f.hy(0.07f) - y0) * k, mb = yT + (vy + f.hy(0.07f) - y0) * k;
        if (f.moment(cx - mw, mt, cx + mw, mb)) {
            String lab = label(f.moment), sc = score(f.hs, f.as);
            if (lab == null) {
                Path v = sofaVee(0.501f * W, vy, 0.0855f * W, vh);
                f.fill.setShader(null);
                f.fill.setColor(ART_SOFA_V);
                f.cv.drawPath(v, f.fill);
                Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
                edge.setStyle(Paint.Style.STROKE);
                edge.setStrokeWidth(1.6f);
                edge.setColor(ART_SOFA_V_EDGE);
                f.cv.drawPath(v, edge);
            } else {
                float ls = 0.024f * W;
                f.text(lab, cx, sc == null ? vy + ls * 0.35f : vy - vh * 0.5f, ls, MONT7, ART_SOFA_V, 0, 0.12f, 0.18f * W);
                if (sc != null) f.text(sc, cx, vy + vh * 0.75f, 0.068f * W, MONT8, ART_SOFA_HEAD, 0, 0f, 0.18f * W);
            }
        }
        if (fitted) f.cv.restore();
    }

    // ---- the sofa's words fitted to a picture the service drew --------------------------------------------------------

    /** The sofa's words' block on its picture as the reference has it: its top and its foot (fractions of the picture). */
    static final float WORDS_TOP = 0.115f, WORDS_FOOT = 0.505f;
    /**
     * Fitting that block over a drawn picture: the wall kept clear between the words and the heads; as high as the block's
     * top may go; as small as the words may get (less room than that is no room: they stay as the reference has them).
     */
    static final float SOFA_CLEAR = 0.02f, SOFA_HIGH = 0.075f, SOFA_SMALL = 0.62f;
    /** The block as the reference picture has it: {its scale, its top}. */
    private static final float[] SOFA_AS_IS = {1f, WORDS_TOP};
    /** The part of a sofa picture looked at for its people (fractions of it), in so many places across and rows down. */
    static final float FIG_X0 = 0.07f, FIG_X1 = 0.93f, FIG_Y0 = 0.03f, FIG_Y1 = 0.62f;
    static final int FIG_NX = 96, FIG_NY = 148;
    /**
     * A place is something on the wall when it is unlike the wall by more than FIG_UNLIKE (the largest of its red, green
     * and blue's differences, of 255); a row has a figure in it with FIG_NEED such places side by side (a head is many;
     * a crack is one); the figures begin where FIG_RUN rows on end have one.
     */
    static final int FIG_UNLIKE = 38, FIG_NEED = 3, FIG_RUN = 4;

    private static int unlike(int c, float r, float g, float b) {
        return Math.round(Math.max(Math.abs(((c >> 16) & 0xFF) - r), Math.max(Math.abs(((c >> 8) & 0xFF) - g), Math.abs((c & 0xFF) - b))));
    }

    /**
     * Pure: the row where figures begin down a wall, in a grid of colours nx across by ny down (row by row, the top
     * first); ny when nothing stands on it. The wall is known two ways, and a place is a figure's only when it is unlike
     * both: the colour its own column had above (followed as the wall slowly changes down the picture: a wall darker
     * at its sides is still wall) and the middle colour of its own row (a wall that changes all the way across, a shadow
     * line or a second paint, is still wall).
     */
    static int figuresRow(int[] px, int nx, int ny) {
        if (px == null || nx < FIG_NEED || ny <= 1 || px.length < nx * ny) return Math.max(0, ny);
        float[] r = new float[nx], g = new float[nx], b = new float[nx];
        for (int i = 0; i < nx; i++) {
            r[i] = (px[i] >> 16) & 0xFF;
            g[i] = (px[i] >> 8) & 0xFF;
            b[i] = px[i] & 0xFF;
        }
        int[] sr = new int[nx], sg = new int[nx], sb = new int[nx];
        int run = 0;
        for (int j = 1; j < ny; j++) {
            for (int i = 0; i < nx; i++) {
                int c = px[j * nx + i];
                sr[i] = (c >> 16) & 0xFF;
                sg[i] = (c >> 8) & 0xFF;
                sb[i] = c & 0xFF;
            }
            java.util.Arrays.sort(sr);
            java.util.Arrays.sort(sg);
            java.util.Arrays.sort(sb);
            float mr = sr[nx / 2], mg = sg[nx / 2], mb = sb[nx / 2];
            int side = 0, most = 0;
            for (int i = 0; i < nx; i++) {
                int c = px[j * nx + i];
                boolean column = unlike(c, r[i], g[i], b[i]) > FIG_UNLIKE, row = unlike(c, mr, mg, mb) > FIG_UNLIKE;
                if (column && row) {
                    most = Math.max(most, ++side);
                    continue;
                }
                side = 0;
                // wall: its column follows it (at once where the column's colour was out of date)
                float q = column ? 1f : 0.25f;
                r[i] += (((c >> 16) & 0xFF) - r[i]) * q;
                g[i] += (((c >> 8) & 0xFF) - g[i]) * q;
                b[i] += ((c & 0xFF) - b[i]) * q;
            }
            if (most < FIG_NEED) run = 0;
            else if (++run >= FIG_RUN) return j - FIG_RUN + 1;
        }
        return ny;
    }

    /**
     * Where the people begin down a sofa picture (the top of their heads), a fraction of its height: the picture read in
     * FIG_NY rows of FIG_NX places (each the mean of the pixels across it: a speck or a hairline crack is nothing). 1 when
     * nothing stands on its wall as far down as it is looked at, or it cannot be read (let go, or held by the graphics chip).
     */
    static float figuresTop(Bitmap p) {
        if (p == null || p.isRecycled()) return 1f;
        int pw = p.getWidth(), ph = p.getHeight();
        int l = Math.round(FIG_X0 * pw), span = Math.round(FIG_X1 * pw) - l;
        if (span < FIG_NX || ph < FIG_NY) return 1f;
        int[] row = new int[span], grid = new int[FIG_NX * FIG_NY];
        try {
            for (int j = 0; j < FIG_NY; j++) {
                int y = Math.min(ph - 1, Math.round((FIG_Y0 + (FIG_Y1 - FIG_Y0) * j / (FIG_NY - 1)) * ph));
                p.getPixels(row, 0, span, l, y, span, 1);
                for (int i = 0; i < FIG_NX; i++) {
                    int a = i * span / FIG_NX, z = Math.max(a + 1, (i + 1) * span / FIG_NX), n = z - a;
                    int tr = 0, tg = 0, tb = 0;
                    for (int x = a; x < z; x++) {
                        tr += (row[x] >> 16) & 0xFF;
                        tg += (row[x] >> 8) & 0xFF;
                        tb += row[x] & 0xFF;
                    }
                    grid[j * FIG_NX + i] = 0xFF000000 | (tr / n) << 16 | (tg / n) << 8 | (tb / n);
                }
            }
        } catch (RuntimeException e) {
            return 1f;
        }
        int at = figuresRow(grid, FIG_NX, FIG_NY);
        return at >= FIG_NY ? 1f : FIG_Y0 + (FIG_Y1 - FIG_Y0) * at / (FIG_NY - 1);
    }

    /**
     * Pure: the sofa's words fitted above people whose heads begin at top (a fraction of the picture): {their scale, their
     * block's top}. As the reference has them when they clear the heads already; moved up when that is enough; then made
     * smaller as well, from as high as they may go. With less room than their smallest takes they stay as the reference
     * has them (whatever was measured is in their way wherever they go).
     */
    static float[] sofaFit(float top) {
        float foot = top - SOFA_CLEAR, block = WORDS_FOOT - WORDS_TOP;
        if (!(foot < WORDS_FOOT)) return SOFA_AS_IS.clone();
        float k = (foot - SOFA_HIGH) / block;
        if (k < SOFA_SMALL) return SOFA_AS_IS.clone();
        return k >= 1f ? new float[]{1f, foot - block} : new float[]{k, SOFA_HIGH};
    }

    /**
     * The sofa's words' fit over a game's picture: measured once a picture the service drew (the household's own pictures
     * have their words where the pictures had them), and kept for the moment made when the picture is gone.
     */
    static float[] sofaFit(Data d) {
        if (!d.drawn) return SOFA_AS_IS;
        if (d.plate != null && !d.plate.isRecycled() && (d.fit == null || d.fitFor != d.plate)) {
            d.fit = sofaFit(figuresTop(d.plate));
            d.fitFor = d.plate;
        }
        return d.fit != null ? d.fit : SOFA_AS_IS;
    }

    /** A crest in its own colours fitted in bw by bh about cx, standing on foot (the sofa picture's crests share one line). */
    static void crestOnLine(Frame f, Side s, float cx, float foot, float bw, float bh) {
        float[] fs = f.fitSize(s.crest, bw, bh);
        if (fs[1] <= 0f || f.fit(s.crest, cx, foot - fs[1] / 2f, bw, bh, 255, null) == null) {
            crest(f, s, cx, foot - Math.min(bw, bh) / 2f, Math.min(bw, bh), false);
        }
    }

    /**
     * Pure: a name in two halves at its space nearest the middle ("Premier League": "Premier", "League"); the name whole
     * when it has no space or a half would be under three letters ("Serie A", "LaLiga").
     */
    static String[] halves(String name) {
        String n = name == null ? "" : name.trim();
        float mid = n.length() / 2f;
        int best = -1;
        for (int i = n.indexOf(' '); i >= 0; i = n.indexOf(' ', i + 1)) {
            if (best < 0 || Math.abs(i - mid) < Math.abs(best - mid)) best = i;
        }
        if (best < 3 || n.length() - best - 1 < 3) return new String[]{n};
        return new String[]{n.substring(0, best).trim(), n.substring(best + 1).trim()};
    }

    /**
     * The competition's stacked lockup about (cx, cy), as the split picture has the Premier League's: its icon in its own
     * colours iconH tall, then its name beside it in two lines (halves) in the icon's own ink darkened.
     */
    static void stackedLockup(Frame f, float cx, float cy, float iconH) {
        Data d = f.d;
        Bitmap icon = d.iconLight();
        float[] is = f.fitSize(icon, iconH * 1.4f, iconH);
        String[] lines = halves(d.comp);
        float size = iconH * 0.38f, lead = size * 1.16f, gap = is[0] > 0f ? iconH * 0.15f : 0f, bold = 0.03f, tw = 0f;
        for (String l : lines) tw = Math.max(tw, f.squeezedWidth(l, size, INTER6, 1f) + size * bold);
        float total = is[0] + gap + tw, k = Math.min(1f, W * 0.3f / Math.max(1f, total)), x0 = cx - total * k / 2f;
        if (is[0] > 0f) f.fit(icon, x0 + is[0] * k / 2f, cy, is[0] * k, iconH * k, 255, null);
        int ink = mix(inkOf(icon, 0xFF231F3A), 0xFF000000, 0.35f);
        float s = size * k, tx = x0 + (is[0] + gap) * k;
        float first = lines.length == 2 ? cy + (0.728f * s - lead * k) / 2f : cy + 0.364f * s;
        for (int i = 0; i < lines.length; i++) f.squeezed(lines[i], tx, first + i * lead * k, s, INTER6, ink, -1, 1f, bold, 0f);
    }

    /**
     * The competition's lockup across about (cx, cy) in white, as the glow picture has the Premier League's: the first half
     * of its name, its icon iconH tall, the second half ("Premier", the lion, "League"); its icon then its name when the name
     * does not halve.
     */
    static void acrossLockup(Frame f, float cx, float cy, float iconH) {
        Data d = f.d;
        Bitmap icon = d.markLight();
        float[] is = f.fitSize(icon, iconH * 1.4f, iconH);
        String[] parts = halves(d.comp);
        float size = iconH * 0.65f, sx = 0.88f, bold = 0.03f, gl = iconH * 0.16f, gr = iconH * 0.21f;
        boolean two = parts.length == 2 && is[0] > 0f;
        String a = two ? parts[0] : "", b = two ? parts[1] : parts[0];
        float aw = two ? f.squeezedWidth(a, size, INTER6, sx) + size * bold : 0f, bw = f.squeezedWidth(b, size, INTER6, sx) + size * bold;
        float total = aw + (two ? gl : 0f) + is[0] + (is[0] > 0f ? gr : 0f) + bw;
        float k = Math.min(1f, W * 0.6f / Math.max(1f, total)), x = cx - total * k / 2f, base = cy + 0.364f * size * k;
        if (two) {
            f.squeezed(a, x, base, size * k, INTER6, 0xFFFFFFFF, -1, sx, bold, 0f);
            x += (aw + gl) * k;
        }
        if (is[0] > 0f) {
            f.fit(icon, x + is[0] * k / 2f, cy, is[0] * k, iconH * k, 255, null);
            x += (is[0] + gr) * k;
        }
        f.squeezed(b, x, base, size * k, INTER6, 0xFFFFFFFF, -1, sx, bold, 0f);
    }

    /** The split picture's colours: its day line's navy, LIVE ON's charcoal. */
    static final int ART_SPLIT_DAY = 0xFF12112A, ART_SPLIT_LIVE = 0xFF34333E;

    /**
     * The split panels' words over their picture: the crests in white lines down the navy spine with VS between them (the
     * label and the score at half and full time), the competition's lockup, the day and kick-off in navy and LIVE ON with
     * the channel in the mist, the ground and the fixture small at the foot. No names at the top.
     */
    private static void splitWords(Frame f) {
        Data d = f.d;
        float cx = 0.5013f * W;
        if (f.base) {
            crestIn(f, d.home, cx, f.y(0.2074f), 0.0935f * W, f.hy(0.0793f), true);
            crestIn(f, d.away, cx, f.y(0.368f), 0.095f * W, f.hy(0.077f), true);
            stackedLockup(f, 0.5021f * W, f.y(0.65f), f.hy(0.0267f));
            f.text(dayAndStart(d), W / 2f, f.y(0.6995f), 0.025f * W, MONT8, ART_SPLIT_DAY, 0, -0.005f, W * 0.46f);
            f.liveOnArt(W / 2f, f.y(0.72f), 0.0143f * W, MONT6, 0.2f * W, 0.028f * W, ART_SPLIT_LIVE, ART_PILL, W * 0.4f);
            float fs = 0.0175f * W, fy = f.y(0.9547f);
            f.shadow(6f, 0f, 0x99000000);
            f.text(up(d.venue), 0.0768f * W, fy, fs, MONT6, 0xFFD6D8D7, -1, 0.04f, W * 0.4f);
            f.text(nameFor(d.home, 12) + " V " + nameFor(d.away, 12), 0.9257f * W, fy, fs, MONT6, 0xFFD6D8D7, 1, 0.04f, W * 0.44f);
            f.shadow(0f, 0f, 0);
        }
        if (f.moment(cx - 0.1f * W, f.y(0.252f), cx + 0.1f * W, f.y(0.326f))) {
            String lab = label(f.moment), sc = score(f.hs, f.as);
            if (lab == null) {
                float vs = 0.026f * W;
                f.text("VS", cx, f.y(0.2877f) + vs * 0.35f, vs, MONT8, 0xFFFFFFFF, 0, 0.02f, 0f);
            } else {
                f.text(lab, cx, sc == null ? f.y(0.2877f) + 6f : f.y(0.268f), 0.0145f * W, MONT7, 0xD8FFFFFF, 0, 0.12f, 0.17f * W);
                if (sc != null) f.text(sc, cx, f.y(0.3175f), 0.044f * W, MONT8, 0xFFFFFFFF, 0, 0f, 0.17f * W);
            }
        }
    }

    /**
     * The matchday glow's words over its picture: the competition's lockup in white at the top, the two names in their
     * kits' colours with a white V between them, the day and kick-off below (the label and the score at half and full
     * time), the crests in white lines stacked down the middle with the competition's mark between them.
     */
    private static void glowWords(Frame f) {
        Data d = f.d;
        float cx = W / 2f;
        if (f.base) {
            acrossLockup(f, 0.497f * W, f.y(0.097f), f.hy(0.038f));
            int hc = readable(d.home.kit, 0xFF0B0C14, 3.4), ac = readable(d.away.kit, 0xFF0B0C14, 3.4);
            String hn = up(d.home.name), an = up(d.away.name);
            float size = 0.046f * W, gap = 0.046f * W;
            float hw = f.measure(hn, size, MONT6, 0f), aw = f.measure(an, size, MONT6, 0f), vw = f.measure("V", size * 1.2f, MONT6, 0f);
            float total = hw + gap + vw + gap + aw, k = Math.min(1f, W * 0.862f / total), x0 = 0.4952f * W - total * k / 2f, ny = f.y(0.1907f);
            f.shadow(12f, 0f, 0x99000000);
            f.text(hn, x0, ny, size * k, MONT6, hc, -1, 0f, 0f);
            f.set(size * 1.2f * k, MONT6, 0xFFFFFFFF, 0f);
            f.ink.setTextSkewX(-0.24f);
            f.cv.drawText("V", x0 + (hw + gap) * k, ny + size * 0.06f * k, f.ink);
            f.ink.setTextSkewX(0f);
            f.text(an, x0 + (hw + gap + vw + gap) * k, ny, size * k, MONT6, ac, -1, 0f, 0f);
            f.shadow(0f, 0f, 0);
            crestIn(f, d.home, 0.5035f * W, f.y(0.3794f), 0.11f * W, f.hy(0.091f), true);
            float my = f.y(0.4703f);
            if (f.fit(d.markLight(), 0.505f * W, my, 0.05f * W, f.hy(0.047f), 255, null) == null) {
                f.text("V", 0.505f * W, my + 14f, 40f, MONT7, 0xFFFFFFFF, 0, 0f, 0f);
            }
            crestIn(f, d.away, 0.5026f * W, f.y(0.563f), 0.113f * W, f.hy(0.092f), true);
        }
        float dy = f.y(0.2573f), ds = 0.0216f * W;
        if (f.moment(W * 0.08f, dy - ds * 1.2f, W * 0.92f, dy + ds * 0.3f)) {
            String lab = label(f.moment), sc = score(f.hs, f.as);
            if (lab != null) {
                f.squeezed(lab + (sc == null ? "" : "   " + sc), cx, dy, ds * 1.15f, INTER6, 0xFFFFFFFF, 0, 0.94f, 0.02f, W * 0.8f);
            } else if (d.live) {
                f.squeezed("LIVE NOW", cx, dy, ds * 1.1f, INTER6, 0xFFFFFFFF, 0, 0.94f, 0.02f, 0f);
            } else {
                String[] day = dayParts(d);
                float sx = 0.94f, a = f.squeezedWidth(day[0], ds, INTER5, sx), b = f.squeezedWidth(day[1], ds, INTER6, sx) + ds * 0.03f;
                float x0 = 0.365f * W - (a + b) / 2f;
                f.squeezed(day[0], x0, dy, ds, INTER5, 0xFFC9CCD3, -1, sx, 0f, 0f);
                f.squeezed(day[1], x0 + a, dy, ds, INTER6, 0xFFFFFFFF, -1, sx, 0.03f, 0f);
                f.squeezed(clock(d) + " " + startWord(d.sport), 0.681f * W, dy, ds, INTER5, 0xFFC9CCD3, 0, sx, 0f, W * 0.3f);
            }
        }
    }

    /**
     * The grunge profiles' words over their picture: the competition's icon in white between the two, its name on a white
     * slanted banner, the city spaced out; at the foot (a soft dark under it: the picture's shirts are busy there) the
     * date big (the label and the score at half and full time), the fixture spaced out, the time and the channel.
     */
    private static void grungeWords(Frame f) {
        Data d = f.d;
        float cx = W / 2f;
        if (f.base) {
            scrim(f, cx, f.y(0.94f), 0.52f * W, f.hy(0.1f), 0xC8000000);
            f.shadow(18f, 4f, 0xAA000000);
            f.fit(d.markLight(), 0.4983f * W, f.y(0.4257f), 0.122f * W, f.hy(0.12f), 255, null);
            f.shadow(0f, 0f, 0);
            String comp = up(d.comp);
            float bs = 0.024f * W, bt = f.y(0.498f), bb = f.y(0.5253f), sl = (bb - bt) * 0.26f;
            float bw = Math.min(W * 0.5f, Math.max(0.28f * W, f.measure(comp, bs, MONT8, 0.01f) + 0.06f * W));
            Path ban = new Path();
            ban.moveTo(cx - bw / 2f + sl, bt);
            ban.lineTo(cx + bw / 2f + sl * 0.3f, bt);
            ban.lineTo(cx + bw / 2f - sl, bb);
            ban.lineTo(cx - bw / 2f - sl * 0.3f, bb);
            ban.close();
            f.fill.setShader(null);
            f.fill.setColor(0xF5F2F2EF);
            f.cv.drawPath(ban, f.fill);
            f.text(comp, cx, f.y(0.512f) + bs * 0.35f, bs, MONT8, 0xFF181B24, 0, 0.01f, bw - 0.04f * W);
            String city = up(d.city.isEmpty() ? d.venue : d.city);
            float cs = 0.0185f * W;
            f.shadow(8f, 2f, 0xCC000000);
            f.text(city, cx, f.y(0.542f) + cs * 0.35f, cs, MONT7, 0xFFFFFFFF, 0, 0.28f, W * 0.4f);
            f.text(nameFor(d.home, 14) + " v " + nameFor(d.away, 14), cx, f.y(0.94f), 0.0262f * W, MONT7, 0xFFFFFFFF, 0, 0.18f, W * 0.84f);
            String time = clock12(d);
            float ts = 0.024f * W, lw = f.measure(time, ts, MONT7, 0.02f), lh = f.hy(0.026f);
            float[] chs = f.fitSize(d.channelLogo, 0.13f * W, lh);
            boolean logo = chs[0] > 0f;
            String ch = logo ? "" : up(d.channel);
            float chw = logo ? chs[0] : f.measure(ch, ts, MONT8, 0.02f), sq = ts * 0.36f, gapX = ts * 0.6f;
            float total = lw + gapX * 2f + sq + chw, x0 = cx - total / 2f, ty = f.y(0.9585f) + ts * 0.35f;
            f.text(time, x0, ty, ts, MONT7, 0xFFFFFFFF, -1, 0.02f, 0f);
            f.fill.setColor(0xFFFFFFFF);
            f.cv.drawRect(x0 + lw + gapX, ty - ts * 0.52f, x0 + lw + gapX + sq, ty - ts * 0.16f, f.fill);
            if (logo) f.fit(d.channelLogo, x0 + lw + gapX * 2f + sq + chs[0] / 2f, f.y(0.9585f), chs[0], lh, 255, null);
            else f.text(ch, x0 + lw + gapX * 2f + sq, ty, ts, MONT8, 0xFFFFFFFF, -1, 0.02f, 0f);
            f.shadow(0f, 0f, 0);
        }
        float my = f.y(0.916f), size = 0.0844f * W;
        if (f.moment(0.1f * W, my - size * 0.78f, 0.9f * W, my + 8f)) {
            String lab = label(f.moment), sc = score(f.hs, f.as);
            String big = lab == null ? (d.live ? "LIVE NOW" : monthDay(d)) : sc == null ? lab : lab + "  " + sc;
            f.shadow(16f, 4f, 0xAA000000);
            f.squeezed(big, cx, my, size, BARLOW8, 0xFFFFFFFF, 0, 0.87f, 0f, W * 0.8f);
            f.shadow(0f, 0f, 0);
        }
    }

    /** The face-off picture's creams: its small words', its names'. */
    static final int ART_CREAM = 0xFFE9DCC6, ART_CREAM_NAME = 0xFFF8F0D9;

    /**
     * The monochrome face-off's words over its picture: the date, the day, LIVE ON and the channel stacked in cream over
     * the bar of light (the label and the score at half and full time); the competition and the round small, the names
     * huge in the picture's narrow letters (a soft dark behind them: the picture's shirts are busy there), "vs" before the
     * second, the competition's mark; the ground and the time at the foot.
     */
    private static void faceoffWords(Frame f) {
        Data d = f.d;
        float cx = W / 2f;
        float stackW = 0.094f * W;
        if (f.base) {
            scrim(f, cx, f.y(0.785f), 0.5f * W, f.hy(0.135f), 0xB4000000);
            f.shadow(8f, 0f, 0xCC000000);
            f.text("LIVE ON", cx, f.y(0.272f), 0.0167f * f.lookH / 0.7f, BARLOW7, ART_CREAM, 0, 0f, stackW);
            if (f.fit(d.channelLogo, cx, f.y(0.2835f), 0.1f * W, f.hy(0.019f), 255, new ColorMatrixColorFilter(cream())) == null) {
                f.channel(cx, f.y(0.2835f), 0.1f * W, f.hy(0.014f), ART_CREAM);
            }
            String title = up(d.comp) + (d.round > 0 ? "  \u2022  MATCHDAY " + d.round : "");
            f.text(title, cx, f.y(0.708f), 0.0254f * W, SEMI7, ART_CREAM, 0, 0.03f, W * 0.42f);
            String hn = nameFor(d.home, 11), an = nameFor(d.away, 11);
            float n1 = 0.1369f * W, n2 = 0.1284f * W, sx = 0.68f;
            f.shadow(26f, 0f, 0x90E6B870);
            f.squeezed(hn, cx, f.y(0.7807f), n1, BARLOW8, ART_CREAM_NAME, 0, sx, 0f, W * 0.62f);
            // "vs" small before the second name, the two centred together
            float vsSize = 0.061f * W, vsx = 0.6f, gap = 0.012f * W;
            float vsw = f.squeezedWidth("vs", vsSize, BARLOW8, vsx), aw = Math.min(W * 0.6f, f.squeezedWidth(an, n2, BARLOW8, sx));
            float left = 0.501f * W - (vsw + gap + aw) / 2f;
            f.squeezed(an, left + vsw + gap, f.y(0.8553f), n2, BARLOW8, ART_CREAM_NAME, -1, sx, 0f, aw);
            f.set(vsSize, BARLOW8, ART_CREAM_NAME, 0f);
            f.ink.setTextSkewX(-0.12f);
            f.ink.setTextScaleX(vsx);
            f.cv.drawText("vs", left, f.y(0.814f), f.ink);
            f.ink.setTextSkewX(0f);
            f.ink.setTextScaleX(1f);
            f.shadow(0f, 0f, 0);
            f.fit(d.markLight(), 0.5f * W, f.y(0.8974f), 0.066f * W, f.hy(0.0455f), 255, null);
            float fs = 0.024f * W, fy = f.y(0.9493f);
            f.shadow(8f, 0f, 0xCC000000);
            String venue = up(d.venue) + (d.city.isEmpty() ? "" : " / " + up(d.city));
            f.text(venue, 0.0287f * W, fy, fs, SEMI7, ART_CREAM, -1, 0.03f, W * 0.36f);
            f.text((clock12(d) + " " + timeZone(d)).trim(), 0.499f * W, fy, fs, SEMI7, ART_CREAM, 0, 0.03f, W * 0.24f);
            f.shadow(0f, 0f, 0);
        }
        if (f.moment(cx - stackW, f.y(0.204f), cx + stackW, f.y(0.25f))) {
            String lab = label(f.moment), sc = score(f.hs, f.as);
            String[] day = dayStack(d);
            String one = lab == null ? (d.live ? "LIVE" : day[0]) : lab, two = lab == null ? (d.live ? "NOW" : day[1]) : sc == null ? "" : sc;
            float s1 = 0.0187f * f.lookH / 0.7f, s2 = 0.0153f * f.lookH / 0.7f;
            if (lab != null) {
                // the label smaller, the score the bigger line
                s1 = s2;
                s2 = 0.0175f * f.lookH / 0.7f;
            }
            f.shadow(8f, 0f, 0xCC000000);
            f.text(one, cx, f.y(0.2267f), s1, BARLOW7, ART_CREAM, 0, 0f, stackW);
            f.text(two, cx, f.y(0.2473f) + (lab != null ? f.hy(0.002f) : 0f), s2, BARLOW7, ART_CREAM, 0, 0f, stackW);
            f.shadow(0f, 0f, 0);
        }
    }

    /**
     * The six slices' words over their picture: the home crest top left, the competition's icon top right in its colours
     * with its name under it in the icon's ink, the away crest bottom right; at the foot left the fixture in bold with a
     * rule under it (the score between the names at half and full time), the day and the time (the label then), the
     * ground and the channel.
     */
    private static void slicesWords(Frame f) {
        Data d = f.d;
        Canvas cv = f.cv;
        float lx = 0.2513f * W;
        if (f.base) {
            crestIn(f, d.home, 0.111f * W, f.y(0.0855f), 0.085f * W, f.hy(0.082f), false);
            if (d.compIcon != null) {
                f.fit(d.compIcon, 0.9128f * W, f.y(0.0545f), 0.066f * W, f.hy(0.047f), 255, null);
                f.squeezed(up(d.comp), 0.9128f * W, f.y(0.0987f), 0.0286f * W, MONT8, inkOf(d.compIcon, 0xFF1B1B1B), 0, 0.75f, 0f, 0.16f * W);
            } else {
                f.fit(d.logoLight(), 0.912f * W, f.y(0.0643f), 0.075f * W, f.hy(0.065f), 255, null);
            }
            crestIn(f, d.away, 0.88f * W, f.y(0.917f), 0.095f * W, f.hy(0.08f), false);
            String venue = up(d.venue);
            float vs = 0.013f * W, vy = f.y(0.972f), lh = vs * 1.25f;
            float vw = f.measure(venue + (venue.isEmpty() ? "" : "  \u2022  "), vs, MONT6, 0.06f);
            float[] cs = f.fitSize(d.channelLogo, 0.12f * W, lh);
            float cw = cs[0] > 0f ? cs[0] + vs * 0.8f : f.measure(up(d.channel), vs, MONT6, 0.06f);
            float k = Math.min(1f, 0.376f * W / Math.max(1f, vw + cw)), x0 = lx - (vw + cw) * k / 2f;
            f.text(venue + (venue.isEmpty() ? "" : "  \u2022  "), x0, vy, vs * k, MONT6, 0xFF2B2B2B, -1, 0.06f, 0f);
            if (cs[0] > 0f) {
                RectF pill = new RectF(x0 + vw * k, vy - vs * k * 1.0f, x0 + (vw + cw) * k, vy + vs * k * 0.42f);
                f.fill.setShader(null);
                f.fill.setColor(0xFF1B1F2E);
                cv.drawRoundRect(pill, 4f, 4f, f.fill);
                f.fit(d.channelLogo, pill.centerX(), pill.centerY(), cs[0] * k, pill.height() * 0.8f, 255, null);
            } else {
                f.text(up(d.channel), x0 + vw * k, vy, vs * k, MONT6, 0xFF2B2B2B, -1, 0.06f, 0f);
            }
        }
        float my = f.y(0.942f), ms = 0.0227f * W;
        if (f.moment(0.05f * W, my - ms, 0.46f * W, f.y(0.962f))) {
            String lab = label(f.moment), sc = score(f.hs, f.as);
            String mid = lab != null && sc != null ? "  " + sc + "  " : "  \u2014  ";
            String fixture = up(d.home.name) + mid + up(d.away.name);
            float fw = f.text(fixture, lx, my, ms, MONT7, 0xFF1B1B1B, 0, 0.04f, 0.376f * W);
            f.fill.setShader(null);
            f.fill.setColor(0xFF1B1B1B);
            float ry = f.y(0.9465f);
            cv.drawRect(lx - fw / 2f, ry, lx + fw / 2f, ry + 2f, f.fill);
            float ds = 0.0145f * W, dy = f.y(0.9593f);
            if (lab != null) {
                f.text(lab, lx, dy, ds, MONT7, 0xFF2B2B2B, 0, 0.12f, 0.376f * W);
            } else if (d.live) {
                f.text("LIVE NOW", lx, dy, ds, MONT7, 0xFF2B2B2B, 0, 0.12f, 0.376f * W);
            } else {
                runs(f, new String[]{dayLong(d), "  at  ", clock(d), "  " + timeZone(d)}, new float[]{ds, ds * 0.8f, ds, ds * 0.72f},
                        lx, dy, MONT6, 0xFF2B2B2B, 0.04f, 0.376f * W);
            }
        }
    }

    // ---- the card reveal ---------------------------------------------------------------------------------------------

    /**
     * A look played as the card reveal (in FixturePoster's place, FixturePoster.prepare with a model's matchday data): the
     * poster made once for the screen (as tall as it allows, in its shape, in the middle), over a backdrop in its
     * competition's and kits' colours; its moment (VS, or the half or full time score) made small at setMoment. Each
     * frame only moves and fades what is made, for FixturePoster.DURATION_MS with its sound.
     */
    public static final class Reveal {
        final int w, h;
        private Bitmap poster, overlay;
        /** Where the poster is on the screen; its moment's place in the poster (design units) and on the screen. */
        private final RectF at = new RectF(), slot = new RectF(), slotAt = new RectF();
        private final float s;
        private final Data text;
        private final PosterTheme t;
        private final Paint sky = new Paint(), glowA = new Paint(), glowB = new Paint(),
                pic = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Matrix m = new Matrix();
        private boolean recycled;

        /** The look it was made in. */
        PosterTheme theme() {
            return t;
        }

        Reveal(int w, int h, Bitmap poster, RectF at, RectF slot, float s, Data text, PosterTheme t) {
            this.w = w;
            this.h = h;
            this.poster = poster;
            this.at.set(at);
            this.slot.set(slot);
            this.s = s;
            this.text = text;
            this.t = t;
            slotAt.set(at.left + slot.left * s, at.top + slot.top * s, at.left + slot.right * s, at.top + slot.bottom * s);
            int top = mix(text.compShades[1], 0xFF000000, 0.7f), foot = mix(text.compShades[0], 0xFF000000, 0.45f);
            sky.setShader(new LinearGradient(0f, 0f, 0f, h, top, foot, Shader.TileMode.CLAMP));
            glowA.setShader(new RadialGradient(0f, h * 0.55f, w * 0.55f, a(text.home.kit, 150), 0, Shader.TileMode.CLAMP));
            glowB.setShader(new RadialGradient(w, h * 0.55f, w * 0.55f, a(text.away.kit, 150), 0, Shader.TileMode.CLAMP));
        }

        /** The moment it plays at (main thread, before play): only its moment is made here, a small picture. */
        public void setMoment(Context c, String moment, int hs, int as) {
            if (recycled) return;
            FixturePoster.free(overlay);
            overlay = null;
            int ow = Math.max(1, Math.round(slot.width() * s) + 8), oh = Math.max(1, Math.round(slot.height() * s) + 8);
            Bitmap b = Bitmap.createBitmap(ow, oh, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(b);
            cv.translate(4f - slot.left * s, 4f - slot.top * s);
            int fw = Math.round(at.width()), fh = Math.round(at.height());
            // a full-art plate's words in its own places (its picture let go: its size kept in the words)
            Frame f = text.people ? Frame.art(c, cv, t, text, fw, fh, fh) : new Frame(c, cv, t, text, fw, fh, fh);
            f.base = false;
            f.top = true;
            f.moment = moment == null ? PRE : moment;
            f.hs = hs;
            f.as = as;
            MatchdayPoster.draw(f);
            overlay = b;
        }

        /** Where the poster stands on the screen (a copy), the tests'. */
        RectF placed() {
            return new RectF(at);
        }

        /** Its bitmaps' bytes, for the memory log. */
        public long bytes() {
            long n = 0;
            for (Bitmap b : new Bitmap[]{poster, overlay}) if (b != null && !b.isRecycled()) n += b.getByteCount();
            return n;
        }

        public void recycle() {
            recycled = true;
            FixturePoster.free(poster);
            FixturePoster.free(overlay);
            poster = overlay = null;
        }

        /** The reveal at ms: the backdrop in, the poster rising in and settling, its moment popping in, then all away. */
        public void draw(Canvas cv, long ms) {
            if (recycled || poster == null) return;
            float t0 = ms / 1000f;
            float bd = FixturePoster.backdrop(t0);
            if (bd > 0f) {
                int al = Math.round(255 * bd);
                sky.setAlpha(al);
                cv.drawRect(0, 0, w, h, sky);
                glowA.setAlpha(al);
                glowB.setAlpha(al);
                cv.drawRect(0, 0, w, h, glowA);
                cv.drawRect(0, 0, w, h, glowB);
            }
            float in = FixturePoster.easeOut(FixturePoster.ph(0.05f, 0.6f, t0)), out = FixturePoster.outK(t0);
            float alpha = Math.min(1f, FixturePoster.clamp(FixturePoster.ph(0.05f, 0.3f, t0))) * (1f - out);
            if (alpha <= 0f) return;
            float k = (0.94f + 0.06f * in) * (1f + 0.03f * out), dy = (1f - in) * h * 0.06f + out * h * 0.04f;
            m.reset();
            m.postScale(k, k, at.width() / 2f, at.height() / 2f);
            m.postTranslate(at.left, at.top + dy);
            pic.setAlpha(Math.round(255 * alpha));
            cv.drawBitmap(poster, m, pic);
            float pop = FixturePoster.middlePop(t0) * (1f - out);
            if (overlay != null && pop > 0.01f) {
                float mx = slotAt.centerX(), my = slotAt.centerY();
                // the moment about its own middle, on the poster as it moves
                float px = at.left + (mx - at.left - at.width() / 2f) * k + at.width() / 2f, py = at.top + dy + (my - at.top - at.height() / 2f) * k + at.height() / 2f;
                m.reset();
                m.postTranslate(-overlay.getWidth() / 2f, -overlay.getHeight() / 2f);
                m.postScale(pop * k, pop * k);
                m.postTranslate(px, py);
                pic.setAlpha(Math.round(255 * alpha));
                cv.drawBitmap(overlay, m, pic);
            }
            pic.setAlpha(255);
        }

        /** Checks only: where the poster stands on the screen. */
        public RectF place() {
            return new RectF(at);
        }
    }

    /**
     * The look made for the card reveal on a screen w by h (off the main thread): the poster as tall as the screen allows
     * in its shape (a full-art plate's: its picture's own, nothing cropped), in the middle; null when the look has neither
     * its full-art plate nor its photos. Its words for the moment are copied (the model's pictures are let go before the
     * moment is set).
     */
    public static Reveal reveal(Context c, Data d, int w, int h) {
        PosterTheme t = d == null ? null : d.theme;
        if (t == null || !ready(d) || w <= 0 || h <= 0) return null;
        boolean art = fullArt(d);
        float aw = art ? d.plate.getWidth() : t.aspectW, ah = art ? d.plate.getHeight() : t.aspectH;
        float ph = h * 0.92f, pw = ph * aw / ah;
        if (pw > w * 0.94f) {
            pw = w * 0.94f;
            ph = pw * ah / aw;
        }
        int iw = Math.max(1, Math.round(pw)), ih = Math.max(1, Math.round(ph));
        Bitmap b = Bitmap.createBitmap(iw, ih, Bitmap.Config.ARGB_8888);
        Frame f = art ? Frame.art(c, new Canvas(b), t, d, iw, ih, ih) : new Frame(c, new Canvas(b), t, d, iw, ih, ih);
        f.top = false;
        draw(f);
        RectF at = new RectF((w - iw) / 2f, (h - ih) / 2f, (w + iw) / 2f, (h + ih) / 2f);
        return new Reveal(w, h, b, at, f.slot, f.s, words(d), t);
    }

    /** The game's words and colours alone (no pictures), for the moment made later. */
    static Data words(Data d) {
        Data o = new Data();
        o.theme = d.theme;
        o.fixtureId = d.fixtureId;
        o.sport = d.sport;
        for (Side[] s : new Side[][]{{d.home, o.home}, {d.away, o.away}}) {
            s[1].name = s[0].name;
            s[1].shortName = s[0].shortName;
            s[1].code = s[0].code;
            s[1].kit = s[0].kit;
            s[1].trim = s[0].trim;
        }
        o.round = d.round;
        o.comp = d.comp;
        o.compSlug = d.compSlug;
        o.compShades = d.compShades.clone();
        o.venue = d.venue;
        o.city = d.city;
        o.start = d.start;
        o.zone = d.zone;
        o.live = d.live;
        o.channel = d.channel;
        // a full-art plate's shape and part to keep (its words are drawn in its places; the picture itself not copied)
        o.people = fullArt(d);
        o.drawn = d.drawn;
        o.plateW = o.people ? d.plate.getWidth() : d.plateW;
        o.plateH = o.people ? d.plate.getHeight() : d.plateH;
        o.keep = d.keep == null ? null : d.keep.clone();
        o.fit = d.fit == null ? null : d.fit.clone();
        return o;
    }
}
