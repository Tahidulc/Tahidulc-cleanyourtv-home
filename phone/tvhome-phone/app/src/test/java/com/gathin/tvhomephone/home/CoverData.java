package com.gathin.tvhomephone.home;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;

import com.gathin.broadcast.ComingUp;
import com.gathin.tvhomephone.sports.Game;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Made-up clubs, games, titles and channels for the Cover's tests and previews (CoverHomeScreenTest, CoverPreviewTest): no
 * real club, competition, film or channel, and nothing read from the network. Their pictures are drawn here (plain
 * shields for crests, skies for the titles).
 */
final class CoverData {
    private CoverData() {}

    static final String COMP = "Harbour League";
    /** {id, name, short name, colour}. */
    static final String[][] CLUBS = {{"501", "Harbour City", "HAR", "c8102e"}, {"502", "Northfield", "NOR", "1b4fa0"},
            {"503", "Eastmoor", "EAS", "0b7a4b"}, {"504", "Valdora", "VAL", "f2b705"}, {"505", "Kestria", "KES", "6b2fa0"},
            {"506", "Lowmark", "LOW", "e85d04"}, {"507", "Sarnia", "SAR", "0aa5c2"}, {"508", "Tirol Vale", "TIR", "7a7f87"}};

    private static String save(Bitmap b, File f) throws IOException {
        try (FileOutputStream o = new FileOutputStream(f)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
        b.recycle();
        return f.getAbsolutePath();
    }

    /** A club's crest: a shield in its colour, drawn into dir once; null when dir is null. */
    static String crest(File dir, int club) throws IOException {
        if (dir == null) return null;
        File f = new File(dir, "crest" + club + ".png");
        if (f.exists()) return f.getAbsolutePath();
        Bitmap b = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Path shield = new Path();
        shield.moveTo(40, 30);
        shield.lineTo(216, 30);
        shield.lineTo(216, 140);
        shield.quadTo(216, 210, 128, 240);
        shield.quadTo(40, 210, 40, 140);
        shield.close();
        p.setColor(0xFF000000 | Integer.parseInt(CLUBS[club][3], 16));
        c.drawPath(shield, p);
        p.setColor(0xFFFFFFFF);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(10);
        c.drawPath(shield, p);
        p.setStyle(Paint.Style.FILL);
        c.drawRect(118, 60, 138, 200, p);
        return save(b, f);
    }

    /** A title's picture: a sky, a sun or moon and a shore in one of a few palettes; null when dir is null. */
    static String art(File dir, String name, int w, int h, int pal) throws IOException {
        if (dir == null) return null;
        File f = new File(dir, name + ".png");
        if (f.exists()) return f.getAbsolutePath();
        int[][] palettes = {{0xFF2B1F4A, 0xFFB5475C, 0xFFF4C7A1}, {0xFF0B2A3A, 0xFF1F7A8C, 0xFFE9D8A6}, {0xFF3A1414, 0xFFC8552B, 0xFFFFD27A},
                {0xFF14213D, 0xFF4A5FC1, 0xFFE0E6FF}, {0xFF10301F, 0xFF3F8F5F, 0xFFE8F3C2}};
        int[] p = palettes[pal % palettes.length];
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        fill.setShader(new LinearGradient(0, 0, w * 0.3f, h, new int[]{p[0], p[1], p[0]}, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, fill);
        float cx = w * (0.58f + 0.08f * (pal % 3)), cy = h * 0.3f, r = Math.min(w, h) * 0.2f;
        fill.setShader(new RadialGradient(cx, cy, r * 2.4f, new int[]{p[2] & 0x99FFFFFF, p[2] & 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, r * 2.4f, fill);
        fill.setShader(null);
        fill.setColor(p[2]);
        c.drawCircle(cx, cy, r, fill);
        fill.setColor(p[0]);
        Path shore = new Path();
        shore.moveTo(0, h);
        shore.lineTo(0, h * 0.72f);
        shore.cubicTo(w * 0.3f, h * 0.6f, w * 0.6f, h * 0.8f, w, h * 0.66f);
        shore.lineTo(w, h);
        shore.close();
        c.drawPath(shore, fill);
        return save(b, f);
    }

    static Pick pick(File dir, int id, boolean tv, String title, String genre) throws IOException {
        Pick p = new Pick();
        p.id = id;
        p.tv = tv;
        p.title = title;
        p.year = "2029";
        p.genre = genre;
        p.cert = "12A";
        p.length = tv ? "2 seasons" : "1h 50m";
        p.vote = 7.4;
        p.backdrop = art(dir, "wide" + id, 1280, 720, id);
        p.poster = art(dir, "tall" + id, 600, 900, id);
        return p;
    }

    /** A game between two of the clubs (crests drawn into dir; null: none). */
    static Game game(File dir, String id, int home, int away, int state, long kickoff) throws IOException {
        Game g = new Game();
        g.id = id;
        g.slug = "eng.1";
        g.leagueName = COMP;
        g.homeId = CLUBS[home][0];
        g.awayId = CLUBS[away][0];
        g.homeName = CLUBS[home][1];
        g.awayName = CLUBS[away][1];
        g.home = CLUBS[home][2];
        g.away = CLUBS[away][2];
        g.homeColor = CLUBS[home][3];
        g.awayColor = CLUBS[away][3];
        g.homeLogo = crest(dir, home);
        g.awayLogo = crest(dir, away);
        g.state = state;
        g.kickoff = kickoff;
        return g;
    }

    /** The game being played: its score, the minute as the feed gives it ("67'": the clock at 66:00) and its goals. */
    static void playing(Game g, int period, int minute, int home, int away) {
        g.state = Game.LIVE;
        g.halftime = false;
        g.period = period;
        g.clock = (minute - 1) * 60;
        g.displayClock = minute + "'";
        g.detail = minute + "'";
        g.homeScore = home;
        g.awayScore = away;
        g.goals = new ArrayList<>();
        String[] names = {"Vale", "Okoro", "Marsh", "Dunne", "Ashby"};
        for (int i = 0; i < home; i++) g.goals.add(new String[]{"h" + i, names[i % names.length], (9 + i * 11) + "'", "home", "", ""});
        for (int i = 0; i < away; i++) g.goals.add(new String[]{"a" + i, names[(i + 3) % names.length], (17 + i * 13) + "'", "away", "", ""});
    }

    /** A fixture on one of the family's channels, as Coming up reads it (its page opens from its game). */
    static ComingUp.Panel panel(Game g, String channel) {
        ComingUp.Panel p = new ComingUp.Panel();
        p.key = "game:" + g.id;
        p.sport = ComingUp.FOOTBALL;
        p.comp = COMP;
        p.start = g.kickoff;
        p.live = g.state == Game.LIVE;
        p.over = g.state == Game.POST;
        p.home = g.homeName;
        p.away = g.awayName;
        p.homeKit = Cover.kit(g.homeColor);
        p.awayKit = Cover.kit(g.awayColor);
        p.homeCrest = g.homeLogo == null ? "" : g.homeLogo;
        p.awayCrest = g.awayLogo == null ? "" : g.awayLogo;
        p.channel = channel;
        p.tag = g;
        return p;
    }

    static LiveNow live(File dir) throws IOException {
        LiveNow l = new LiveNow("ch1", "Harbour TV", "", 101, null);
        l.now = "The Evening Table";
        l.picture = art(dir, "now", 640, 360, 1);
        l.progress = 0.35f;
        return l;
    }

    static Resume.Card resume(File dir) throws IOException {
        Resume.Card k = new Resume.Card();
        k.title = "Harbour Lights";
        k.line = "S2 E4 · 21m left";
        k.poster = art(dir, "resume", 640, 360, 2);
        k.progress = 0.6f;
        k.tv = true;
        return k;
    }

    static List<Pick> list(File dir) throws IOException {
        List<Pick> out = new ArrayList<>();
        String[] names = {"Salt & Starlight", "Coldwater", "Glass River", "Lantern Hill"};
        for (int i = 0; i < names.length; i++) out.add(pick(dir, 40 + i, i % 2 == 1, names[i], "Drama"));
        return out;
    }
}
