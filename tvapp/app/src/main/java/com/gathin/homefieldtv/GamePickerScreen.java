package com.gathin.homefieldtv;

import com.gathin.broadcast.OkKey;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;

import com.gathin.broadcast.CompIcons;
import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.Library;
import com.gathin.homefieldtv.sports.Game;
import com.gathin.homefieldtv.sports.Matching;
import com.gathin.homefieldtv.sports.SportsData;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/**
 * Choose a game, from the scoreboard menu's "Choose a game" line (BoardMenu.M_HAND, OK): every game today, whatever the
 * channel shows (GamePick.rows), over the picture on the right: a search row (OK: a team's name typed in, RenameScreen's
 * keyboard), "Automatic: the channel's own game" (the pin let go), "On this channel" with the game the matcher found
 * there, then each competition under its badge with its games, both crests, the score or the kick-off and the minute.
 * Up and Down go along, OK picks (the board pinned to it: BoardPrefs.setHand), Back closes. Read off the main thread as
 * it opens and every half a minute while it is up.
 */
final class GamePickerScreen extends Screen {
    /** Design pixels: the panel at the right, its rows. */
    static final float PANEL_W = 860f, MARGIN = 48f, PAD = 28f, TOP_H = 118f, HEADER_H = 58f, GAME_H = 86f, ROW_H = 70f,
            CREST = 44f;
    static final long READ_MS = 30_000L;

    /** What a pick does to the board over the player (it reads its game again at once). */
    interface Picked {
        void picked();
    }

    private final Picked then;
    private final Channel playing;
    private List<Game> all = new ArrayList<>();
    private Game onChannel;
    private String query = "";
    List<GamePick.Row> rows = new ArrayList<>();
    int at;
    boolean read;
    private Panel panel;

    GamePickerScreen(TvActivity tv, Channel playing, Picked then) {
        super(tv);
        this.playing = playing;
        this.then = then;
        rows = GamePick.rows(all, null, query);
        at = firstPick();
    }

    @Override View build() {
        FrameLayout f = new FrameLayout(tv);
        panel = new Panel(tv);
        f.addView(panel, new FrameLayout.LayoutParams(-1, -1));
        return f;
    }

    @Override boolean overlay() {
        return true;
    }

    @Override boolean overVideo() {
        return true;
    }

    @Override void shown() {
        readNow();
    }

    @Override void tick() {
        if (System.currentTimeMillis() - readAt >= READ_MS) readNow();
    }

    private long readAt;
    /** The remote moved (or a search made): the list read again keeps it where it is. */
    private boolean moved;

    /** The day's whole list of games is read again this long after it was, while the list is open. */
    static final long WORLD_FRESH_MS = 3 * 60_000L;

    /** Today's games and the channel's own read again, off the main thread. */
    private void readNow() {
        readAt = System.currentTimeMillis();
        Library lib = Library.get(tv);
        Channel ch = playing;
        Exec.io(() -> {
            List<Game> got = new ArrayList<>();
            Game mine = null;
            try {
                long now = System.currentTimeMillis();
                // Every game of the day, in every competition the scores have: those read all day first, then the rest.
                List<Game> followed = SportsData.football(5 * 60_000L);
                got = new ArrayList<>(followed);
                got.addAll(SportsData.world(followed, WORLD_FRESH_MS));
                if (ch != null) mine = BoardLayer.channelGame(lib, ch, now, BoardLayer.relevant(followed, now), followed);
            } catch (RuntimeException ignored) {
                // what was read before stays
            }
            List<Game> games = got;
            Game own = mine;
            Exec.main(() -> show(games, own));
        });
    }

    /** The games read (main thread): the rows made again, the remote kept on the same game. */
    void show(List<Game> games, Game own) {
        // Read again: the remote stays where it was; not moved yet: on the game pinned, else the first game.
        String was = current() != null && current().game != null ? current().game.id : null;
        int kindWas = current() == null ? -1 : current().kind;
        if (!moved) {
            was = pinned();
            kindWas = -1;
        }
        all = games == null ? new ArrayList<>() : games;
        onChannel = own;
        read = true;
        remake(was, kindWas);
    }

    /** Tests and previews: what is searched for. */
    void search(String q) {
        query = q == null ? "" : q;
        moved = true;
        remake(null, -1);
        // on the first game found, or the search row again when none
        int g = -1;
        for (int i = 0; i < rows.size(); i++) if (rows.get(i).kind == GamePick.GAME) { g = i; break; }
        if (g >= 0) at = g;
        if (panel != null) panel.invalidate();
    }

    private void remake(String gameId, int kind) {
        rows = GamePick.rows(all, onChannel, query);
        int to = -1;
        for (int i = 0; i < rows.size() && gameId != null; i++) {
            GamePick.Row r = rows.get(i);
            if (r.game != null && gameId.equals(r.game.id)) { to = i; break; }
        }
        for (int i = 0; i < rows.size() && to < 0 && kind >= 0; i++) if (rows.get(i).kind == kind && rows.get(i).game == null) to = i;
        at = to >= 0 ? to : firstPick();
        if (panel != null) panel.invalidate();
    }

    /** The first game in the list (the channel's own when found), else the search row. */
    private int firstPick() {
        for (int i = 0; i < rows.size(); i++) if (rows.get(i).kind == GamePick.GAME) return i;
        return 0;
    }

    GamePick.Row current() {
        return at >= 0 && at < rows.size() ? rows.get(at) : null;
    }

    @Override boolean key(int code, KeyEvent e) {
        if (code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN) {
            int step = code == KeyEvent.KEYCODE_DPAD_DOWN ? 1 : -1;
            moved = true;
            for (int i = at + step; i >= 0 && i < rows.size(); i += step) {
                if (rows.get(i).pickable()) {
                    at = i;
                    break;
                }
            }
            if (panel != null) panel.invalidate();
            return true;
        }
        if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT) return true;
        return false;
    }

    @Override void ok() {
        GamePick.Row r = current();
        if (r == null) return;
        Context c = tv;
        switch (r.kind) {
            case GamePick.SEARCH:
                tv.push(new RenameScreen(tv, "Search for a team", query, this::search));
                return;
            case GamePick.AUTO:
                BoardPrefs.setHand(c, false, null, null);
                break;
            case GamePick.GAME:
                pin(c, r.game);
                break;
            default:
                return;
        }
        tv.pop();
        if (then != null) then.picked();
    }

    /** The board pinned to g on every channel (BoardPrefs.setHand), its full time watched afresh. */
    static void pin(Context c, Game g) {
        // One from a competition not read all day: followed from now, so the board reads it as any other game.
        com.gathin.homefieldtv.sports.Espn.follow(g.slug);
        BoardPrefs.setHand(c, true, g.id, GamePick.label(g));
    }

    /** Pinned now (the hand line's game), or null. */
    private String pinned() {
        if (!BoardPrefs.handOn(tv)) return null;
        String id = BoardPrefs.handGame(tv);
        return id.isEmpty() || BoardPrefs.NO_GAME.equals(id) ? null : id;
    }

    // ---- drawn (design pixels, Ui.f) --------------------------------------------------------------------------------

    private final class Panel extends View {
        private final TextPaint titleP = Dark.text(30, Type.BOLD, 0xFFFFFFFF), subP = Dark.text(17, Type.REGULAR, 0x99FFFFFF),
                headP = Dark.text(17, Type.SEMIBOLD, 0xCCFFFFFF), teamP = Dark.text(22, Type.SEMIBOLD, 0xFFFFFFFF),
                scoreP = Dark.text(26, Type.BOLD, 0xFFFFFFFF), statusP = Dark.text(17, Type.SEMIBOLD, 0xB3FFFFFF),
                rowP = Dark.text(21, Type.SEMIBOLD, 0xFFFFFFFF), hintP = Dark.text(19, Type.REGULAR, 0x80FFFFFF),
                monoP = Dark.text(13, Type.BOLD, 0xFFFFFFFF), abbrP = Dark.text(14, Type.BOLD, 0xFFFFFFFF);
        private final Paint dim = Dark.fill(0x99000000), sheet = Dark.fill(0xF2141822), hi = Dark.fill(0x33FFFFFF),
                ring = Dark.line(0xFFFFFFFF, 3f), edge = Dark.line(0x40FFFFFF, 1f), disc = Dark.fill(0xFF444444),
                live = Dark.fill(0xFFE53935), field = Dark.fill(0x1FFFFFFF), pinP = Dark.fill(0xFF32D74B);
        private final RectF r = new RectF();
        private float scroll;

        Panel(Context c) {
            super(c);
            setWillNotDraw(false);
        }

        private float h(GamePick.Row row) {
            return row.kind == GamePick.HEADER || row.kind == GamePick.CHANNEL ? HEADER_H : row.kind == GamePick.GAME ? GAME_H : ROW_H;
        }

        @Override protected void onDraw(Canvas c) {
            float W = getWidth(), H = getHeight();
            c.drawRect(0, 0, W, H, dim);
            float left = W - Ui.f(PANEL_W + MARGIN), top = Ui.f(MARGIN), right = W - Ui.f(MARGIN), bottom = H - Ui.f(MARGIN);
            r.set(left, top, right, bottom);
            float rad = Ui.f(28);
            c.drawRoundRect(r, rad, rad, sheet);
            c.drawRoundRect(r, rad, rad, edge);
            float x = left + Ui.f(PAD), w = right - left - 2 * Ui.f(PAD);
            OkKey.text(c, "Choose a game", x, top + Ui.f(52), titleP);
            String sub = read ? "Any game today, whatever the channel  ·  the board stays on it until full time" : "Reading today's games";
            OkKey.text(c, sub, x, top + Ui.f(86), subP);
            // the rows, the remote's kept in sight
            float y0 = top + Ui.f(TOP_H), y1 = bottom - Ui.f(PAD);
            float yAt = 0, hAt = 0, total = 0;
            for (int i = 0; i < rows.size(); i++) {
                if (i == at) { yAt = total; hAt = Ui.f(h(rows.get(i))); }
                total += Ui.f(h(rows.get(i)));
            }
            float view = y1 - y0;
            if (yAt - scroll < 0) scroll = yAt;
            if (yAt + hAt - scroll > view) scroll = yAt + hAt - view;
            scroll = Math.max(0, Math.min(scroll, Math.max(0, total - view)));
            c.save();
            c.clipRect(left, y0, right, y1);
            float y = y0 - scroll;
            String pin = pinned();
            for (int i = 0; i < rows.size(); i++) {
                GamePick.Row row = rows.get(i);
                float rh = Ui.f(h(row));
                if (y + rh >= y0 && y <= y1) drawRow(c, row, x, y, w, rh, i == at, pin);
                y += rh;
            }
            c.restore();
            if (total - scroll > view) OkKey.text(c, "⌄", right - Ui.f(PAD + 16), bottom - Ui.f(10), hintP);
        }

        private void drawRow(Canvas c, GamePick.Row row, float x, float y, float w, float rh, boolean focus, String pin) {
            float pad = Ui.f(6), rad = Ui.f(16);
            r.set(x - Ui.f(10), y + pad, x + w + Ui.f(10), y + rh - pad);
            if (focus) {
                c.drawRoundRect(r, rad, rad, hi);
                c.drawRoundRect(r, rad, rad, ring);
            }
            float mid = y + rh / 2f;
            switch (row.kind) {
                case GamePick.SEARCH: {
                    if (!focus) c.drawRoundRect(r, rad, rad, field);
                    String t = row.title.isEmpty() ? "Search for a team  ·  OK to type" : "Search: " + row.title;
                    OkKey.text(c, t, x + Ui.f(16), baseline(mid, row.title.isEmpty() ? hintP : rowP), row.title.isEmpty() ? hintP : rowP);
                    break;
                }
                case GamePick.AUTO: {
                    OkKey.text(c, "Automatic: the channel's own game", x + Ui.f(16), baseline(mid, rowP), rowP);
                    if (pin == null) drawPinMark(c, x + w - Ui.f(20), mid);
                    break;
                }
                case GamePick.CHANNEL:
                case GamePick.HEADER: {
                    float bx = x + Ui.f(4), s = Ui.f(30);
                    drawBadge(c, row.slug, row.title, bx, mid - s / 2f, s);
                    String t = row.kind == GamePick.CHANNEL ? "ON THIS CHANNEL" : row.title.toUpperCase(java.util.Locale.ROOT);
                    headP.setColor(row.kind == GamePick.CHANNEL ? 0xFF32D74B : 0xCCFFFFFF);
                    OkKey.text(c, t, bx + s + Ui.f(14), baseline(mid, headP), headP);
                    break;
                }
                case GamePick.GAME:
                    drawGame(c, row.game, x, mid, w, row.game.id.equals(pin));
                    break;
                default: {
                    OkKey.text(c, row.title, x + Ui.f(16), baseline(mid, hintP), hintP);
                }
            }
        }

        private void drawGame(Canvas c, Game g, float x, float mid, float w, boolean pinned) {
            float crest = Ui.f(CREST), statusW = Ui.f(110), centre = x + (w - statusW) / 2f, scoreW = Ui.f(120);
            String score = GamePick.middle(g, ZoneId.systemDefault());
            OkKey.text(c, score, centre - scoreP.measureText(score) / 2f, baseline(mid, scoreP), scoreP);
            // home: its name up to the score, its crest at the left
            float hx = x + Ui.f(8);
            drawCrest(c, g.homeLogo, g.home, g.homeColor, hx, mid - crest / 2f, crest);
            float nameRight = centre - scoreW / 2f, nameLeft = hx + crest + Ui.f(12);
            String hn = ellipsize(g.homeName, nameRight - nameLeft);
            OkKey.text(c, hn, nameRight - teamP.measureText(hn), baseline(mid, teamP), teamP);
            // away: from the score, its crest before the status
            float ax = x + w - statusW - crest - Ui.f(8);
            drawCrest(c, g.awayLogo, g.away, g.awayColor, ax, mid - crest / 2f, crest);
            float aLeft = centre + scoreW / 2f;
            OkKey.text(c, ellipsize(g.awayName, ax - Ui.f(12) - aLeft), aLeft, baseline(mid, teamP), teamP);
            // the minute, HT, FT or the kick-off's day; a red dot for live, the pin's green
            String st = GamePick.status(g);
            float sx = x + w - statusW + Ui.f(14);
            if (g.state == Game.LIVE) {
                c.drawCircle(sx + Ui.f(6), mid, Ui.f(6), live);
                sx += Ui.f(18);
            }
            statusP.setColor(g.state == Game.LIVE ? 0xFFFFFFFF : 0xB3FFFFFF);
            OkKey.text(c, ellipsizeP(st, statusP, x + w - sx - (pinned ? Ui.f(26) : 0)), sx, baseline(mid, statusP), statusP);
            if (pinned) drawPinMark(c, x + w - Ui.f(8), mid);
        }

        private void drawPinMark(Canvas c, float cx, float cy) {
            c.drawCircle(cx, cy, Ui.f(9), pinP);
        }

        /** A club's crest (its picture once read), else a disc of its colour with its letters. */
        private void drawCrest(Canvas c, String url, String abbr, String colour, float x, float y, float s) {
            Bitmap b = url == null || url.isEmpty() ? null : Pics.get(url, Math.round(s), Math.round(s), Pics.FIT, this::invalidate);
            if (b != null) {
                r.set(x, y, x + s, y + s);
                c.drawBitmap(b, null, r, null);
                return;
            }
            int bg = colourOf(colour, 0xFF3A3F4B);
            disc.setColor(bg);
            c.drawCircle(x + s / 2f, y + s / 2f, s / 2f, disc);
            abbrP.setColor(ink(bg));
            String a = abbr == null ? "" : abbr.length() > 4 ? abbr.substring(0, 4) : abbr;
            OkKey.text(c, a, x + s / 2f - abbrP.measureText(a) / 2f, baseline(y + s / 2f, abbrP), abbrP);
        }

        /** A competition's badge: its monogram on its colour (CompIcons), as the board's own drawn badge. */
        private void drawBadge(Canvas c, String slug, String name, float x, float y, float s) {
            disc.setColor(CompIcons.colour(slug, name) | 0xFF000000);
            r.set(x, y, x + s, y + s);
            c.drawRoundRect(r, s * 0.25f, s * 0.25f, disc);
            String m = CompIcons.monogram(slug, name);
            if (m == null) m = "";
            if (m.length() > 3) m = m.substring(0, 3);
            OkKey.text(c, m, x + s / 2f - monoP.measureText(m) / 2f, baseline(y + s / 2f, monoP), monoP);
        }

        private String ellipsize(String s, float room) {
            return ellipsizeP(s, teamP, room);
        }

        private String ellipsizeP(String s, TextPaint p, float room) {
            return TextUtils.ellipsize(s == null ? "" : s, p, Math.max(0, room), TextUtils.TruncateAt.END).toString();
        }

        private float baseline(float mid, Paint p) {
            Paint.FontMetrics fm = p.getFontMetrics();
            return mid - (fm.ascent + fm.descent) / 2f;
        }
    }

    private static int colourOf(String hex, int fallback) {
        if (hex == null || hex.length() != 6) return fallback;
        try {
            return 0xFF000000 | Integer.parseInt(hex, 16);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    /** Pure: the letters' colour on a club's disc: dark on a light colour, white on the rest. */
    static int ink(int bg) {
        return Color.luminance(bg) > 0.6f ? 0xFF111111 : 0xFFFFFFFF;
    }
}
