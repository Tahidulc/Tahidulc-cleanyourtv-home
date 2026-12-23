package com.gathin.homefieldtv;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

import com.gathin.broadcast.ComingUp;
import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.sports.Game;
import com.gathin.homefieldtv.sports.Matching;
import com.gathin.homefieldtv.sports.SportsData;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Made-up clubs, games and fixtures for the Cover's tests and previews (FrontPageTest, FrontPreviewTest, FrameCostTest):
 * no real club, competition or channel, and nothing read from the network. Their crests are plain shields drawn here.
 */
final class FrontData {
    private FrontData() {}

    static final String COMP = "Harbour League";
    /** {ESPN-like id, name, short name, colour}. */
    static final String[][] CLUBS = {{"501", "Harbour City", "HAR", "c8102e"}, {"502", "Northfield", "NOR", "1b4fa0"},
            {"503", "Eastmoor", "EAS", "0b7a4b"}, {"504", "Valdora", "VAL", "f2b705"}, {"505", "Kestria", "KES", "6b2fa0"},
            {"506", "Lowmark", "LOW", "e85d04"}, {"507", "Sarnia", "SAR", "0aa5c2"}, {"508", "Tirol Vale", "TIR", "7a7f87"}};

    /** A club's crest: a shield in its colour, drawn into dir once ("file:..."); "" when dir is null. */
    static String crest(File dir, int club) throws IOException {
        if (dir == null) return "";
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        File f = new File(dir, "crest" + club + ".png");
        if (!f.exists()) {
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
            try (FileOutputStream o = new FileOutputStream(f)) {
                b.compress(Bitmap.CompressFormat.PNG, 100, o);
            }
            b.recycle();
        }
        return "file:" + f.getPath();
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
        g.venue = "Harbourside Arena";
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
        for (int i = 0; i < away; i++) g.goals.add(new String[]{"a" + i, names[(i + 3) % names.length], (17 + i * 13) + "'", "away", i == 1 ? "pen" : "", ""});
    }

    /** A fixture on one of the family's channels, as Coming up reads it (its page opens from its game). */
    static ComingUp.Panel panel(Game g, String channel) {
        SportsData.Item it = SportsData.item(g);
        ComingUp.Panel p = new ComingUp.Panel();
        p.key = it.key;
        p.sport = ComingUp.FOOTBALL;
        p.comp = COMP;
        p.start = g.kickoff;
        p.live = g.state == Game.LIVE;
        p.over = g.state == Game.POST;
        p.home = g.homeName;
        p.away = g.awayName;
        p.homeKit = Front.hex(g.homeColor);
        p.awayKit = Front.hex(g.awayColor);
        p.homeCrest = g.homeLogo;
        p.awayCrest = g.awayLogo;
        p.venue = g.venue;
        p.channel = channel;
        p.tag = it;
        return p;
    }

    /** The channel that has a game, as the hub's "Watch on" finds it. */
    static Map<String, Matching.Row> on(Game g, Channel ch, String name) {
        Map<String, Matching.Row> out = new HashMap<>();
        Matching.Row r = new Matching.Row();
        r.ch = ch;
        r.name = name;
        out.put(g.id, r);
        return out;
    }

    static List<String> clubs(int... followed) {
        List<String> out = new ArrayList<>();
        for (int i : followed) out.add(CLUBS[i][0]);
        return out;
    }
}
