package com.gathin.tvhomephone.live;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.view.View;
import android.widget.FrameLayout;

import com.gathin.broadcast.RedCards;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * The red cards on every look of the phone's board (the TV's own test's twin), a made-up game (Whitebrook v Riverside): none, one for the home
 * side, two for the away side, one each, and five (three drawn and "×5"). The board keeps its width; the cards are drawn
 * for each side sent off, and never over the score or the clock (where, with the same cards, the score's and the clock's
 * own pixels change when they do). Drawn into pictures only when PREVIEW_OUT names a folder.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34)
public class RedCardBoardsTest {
    private static final int H = 60;
    private static final int[][] STATES = {{0, 0}, {1, 0}, {0, 2}, {1, 1}};
    private static final String[] STATE_NAMES = {"no reds", "1 red home", "2 reds away", "1 each"};

    private static OverlayBug.Look look(String score, String clock, int home, int away) {
        OverlayBug.Look l = new OverlayBug.Look();
        l.home = "WHI";
        l.away = "RIV";
        l.score = score;
        l.clock = clock;
        l.live = true;
        l.tag = "PL";
        // kits far from card red, so a card's pixels are its own
        l.homeColour = 0xFF1B458F;
        l.awayColour = 0xFF1E7B3C;
        l.homeReds = home;
        l.awayReds = away;
        return l;
    }

    private static OverlayBug board(Context ctx, OverlayBug.Style st) {
        OverlayBug b = new OverlayBug(ctx);
        b.style(st);
        b.competition("eng.1", "Premier League");
        b.names("Whitebrook", "Riverside");
        return b;
    }

    @Test public void everyLookShowsItsRedCardsClearOfTheScoreAndClock() throws Exception {
        Context ctx = RuntimeEnvironment.getApplication();
        List<Bitmap> sheets = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (OverlayBug.Style st : OverlayBug.Style.values()) {
            String name = st.name();
            int bh = Math.round(H * board(ctx, st).tall());
            Bitmap base = draw(ctx, board(ctx, st), look("0–0", "12:34", 0, 0), bh);
            int width = base.getWidth();
            List<Bitmap> rows = new ArrayList<>();
            for (int s = 0; s < STATES.length; s++) {
                int[] reds = STATES[s];
                RedCards.noted = new ArrayList<>();
                Bitmap b = draw(ctx, board(ctx, st), look("0–0", "12:34", reds[0], reds[1]), bh);
                int groups = RedCards.noted.size();
                RedCards.noted = null;
                // where the score and the clock are with these cards: what changes when they do
                List<Rect> score = differ(b, draw(ctx, board(ctx, st), look("8–8", "12:34", reds[0], reds[1]), bh));
                List<Rect> clock = differ(b, draw(ctx, board(ctx, st), look("0–0", "88:59", reds[0], reds[1]), bh));
                check(!score.isEmpty(), name + " has a score");
                String what = name + " " + STATE_NAMES[s];
                check(width == b.getWidth(), what + " keeps its width" + ": " + b.getWidth());
                int sides = (reds[0] > 0 ? 1 : 0) + (reds[1] > 0 ? 1 : 0);
                check(sides == groups, what + ": a group of cards a side sent off" + ": " + groups);
                Rect cards = cardPixels(base, b);
                if (sides == 0) {
                    check(cards.isEmpty(), what + " draws no card");
                } else {
                    check(!cards.isEmpty(), what + " draws its cards");
                    assertNoCardIn(what + " score", base, b, score);
                    if (!clock.isEmpty()) assertNoCardIn(what + " clock", base, b, clock);
                }
                rows.add(b);
            }
            // five for a side: three cards and "×5", still its width
            RedCards.noted = new ArrayList<>();
            Bitmap five = draw(ctx, board(ctx, st), look("0–0", "12:34", 5, 0), bh);
            check(1 == RedCards.noted.size(), name + " five" + ": " + RedCards.noted.size());
            RedCards.noted = null;
            check(width == five.getWidth(), name + " five keeps its width" + ": " + five.getWidth());
            assertNoCardIn(name + " five, score", base, five, differ(five, draw(ctx, board(ctx, st), look("8–8", "12:34", 5, 0), bh)));
            sheets.add(sheet(rows, five));
            names.add(name);
        }
        String out = System.getProperty("preview.out", "");
        if (!out.isEmpty()) previews(out, sheets, names);
        assertTrue(String.join("\n", problems), problems.isEmpty());
    }

    private static void previews(String out, List<Bitmap> sheets, List<String> names) throws Exception {
        new File(out).mkdirs();
        int w = 0, h = 16;
        for (Bitmap b : sheets) {
            w = Math.max(w, b.getWidth());
            h += b.getHeight() + 16;
        }
        int label = 190;
        Bitmap all = Bitmap.createBitmap(label + w + 16, h, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(all);
        cv.drawColor(0xFF2E5E3A);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.WHITE);
        p.setTextSize(16);
        float y = 16;
        for (int i = 0; i < sheets.size(); i++) {
            cv.drawText(names.get(i), 16, y + 22, p);
            cv.drawBitmap(sheets.get(i), label, y, null);
            save(sheets.get(i), new File(out, "phone-redcards-" + names.get(i).toLowerCase(java.util.Locale.ROOT) + ".png"));
            y += sheets.get(i).getHeight() + 16;
        }
        save(all, new File(out, "phone-redcards-every-look.png"));
    }

    @Test public void oneMoreCardIsANewLook() {
        // a look with the same cards is the same look (nothing to draw again); one more card is not
        assertEquals(look("1–0", "9:00", 0, 1), look("1–0", "9:00", 0, 1));
        assertFalse(look("1–0", "9:00", 0, 1).equals(look("1–0", "9:00", 0, 2)));
    }

    /** What went wrong, all of it, said once the pictures are drawn. */
    private final List<String> problems = new ArrayList<>();

    private void check(boolean ok, String what) {
        if (!ok) problems.add(what);
    }

    private void assertNoCardIn(String what, Bitmap base, Bitmap b, List<Rect> areas) {
        for (Rect r : areas) assertNoCardIn(what + " " + r, base, b, r);
    }

    private void assertNoCardIn(String what, Bitmap base, Bitmap b, Rect r) {
        for (int y = Math.max(0, r.top); y < Math.min(b.getHeight(), r.bottom); y++) {
            for (int x = Math.max(0, r.left); x < Math.min(b.getWidth(), r.right); x++) {
                if (card(b.getPixel(x, y)) && !card(base.getPixel(x, y))) {
                    problems.add(what + ": a card at " + x + "," + y);
                    return;
                }
            }
        }
    }

    /** Whether a pixel is card red (or near it, at its anti-aliased edge inside). */
    private static boolean card(int c) {
        int r = Color.red(c), g = Color.green(c), bl = Color.blue(c);
        return Color.alpha(c) > 200 && r > 170 && g < 90 && bl < 90 && r - g > 120;
    }

    /** Where card red is drawn that was not before. */
    private static Rect cardPixels(Bitmap base, Bitmap b) {
        Rect r = new Rect();
        for (int y = 0; y < b.getHeight(); y++) {
            for (int x = 0; x < Math.min(base.getWidth(), b.getWidth()); x++) {
                int c = b.getPixel(x, y);
                if (card(c) && !card(base.getPixel(x, y))) r.union(x, y, x + 1, y + 1);
            }
        }
        return r;
    }

    /**
     * The bounds of what differs between two pictures of the board, each run of columns on its own (a look with a score in
     * each side's panel has two, the away name between them).
     */
    private static List<Rect> differ(Bitmap a, Bitmap b) {
        int w = Math.min(a.getWidth(), b.getWidth()), h = Math.min(a.getHeight(), b.getHeight());
        List<Rect> out = new ArrayList<>();
        Rect run = null;
        int quiet = 0;
        for (int x = 0; x < w; x++) {
            int top = -1, bottom = -1;
            for (int y = 0; y < h; y++) {
                if (a.getPixel(x, y) != b.getPixel(x, y)) {
                    if (top < 0) top = y;
                    bottom = y + 1;
                }
            }
            if (top < 0) {
                if (run != null && ++quiet > 6) {
                    out.add(run);
                    run = null;
                }
                continue;
            }
            quiet = 0;
            if (run == null) run = new Rect(x, top, x + 1, bottom);
            else run.union(x, top, x + 1, bottom);
        }
        if (run != null) out.add(run);
        return out;
    }

    private static Bitmap sheet(List<Bitmap> rows, Bitmap five) {
        int w = 0, h = 0, gap = 10;
        List<Bitmap> all = new ArrayList<>(rows);
        all.add(five);
        for (Bitmap b : all) {
            w = Math.max(w, b.getWidth());
            h += b.getHeight() + gap;
        }
        Bitmap s = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(s);
        float y = 0;
        for (Bitmap b : all) {
            cv.drawBitmap(b, 0, y, null);
            y += b.getHeight() + gap;
        }
        return s;
    }

    private static void save(Bitmap b, File f) throws Exception {
        try (FileOutputStream o = new FileOutputStream(f)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
    }

    /** The board in its look at its own width, as tall as the look is drawn, every animation done. */
    private static Bitmap draw(Context ctx, OverlayBug b, OverlayBug.Look l, int bh) {
        FrameLayout root = new FrameLayout(ctx);
        root.addView(b, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, bh));
        b.set(l);
        b.animAt(100_000L);
        b.shownAt(1f);
        root.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED), View.MeasureSpec.makeMeasureSpec(bh, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, root.getMeasuredWidth(), bh);
        Bitmap out = Bitmap.createBitmap(Math.max(1, b.getWidth()), bh, Bitmap.Config.ARGB_8888);
        b.draw(new Canvas(out));
        return out;
    }
}
