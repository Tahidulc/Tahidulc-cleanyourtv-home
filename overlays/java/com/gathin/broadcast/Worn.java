package com.gathin.broadcast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The kits the two sides wear in a game, the same on the TV and the phone. ESPN's line-ups name each side's kit for the
 * game ("uniform": home, away, third or fourth) with its colour and second colour, from when the line-ups are out (about
 * an hour before kick-off): Wales in their gold third kit in Oslo, Lazio in black at Napoli, Aston Villa in light blue at
 * Old Trafford. The scoreboards, their pop-outs, the shot map and the line-ups are coloured by them, not by the clubs'
 * own colours (ESPN's team colour, the same whichever kit is worn).
 *
 * <p>Until the line-ups are out, or where ESPN names no kit, the sides keep their clubs' colours, but for a clash: when
 * the away side's colour is too near the home side's, it takes its second colour (or a plain white or navy), as it
 * would change its shirt (pick).
 *
 * <p>Kept a game at a time in memory, the last forty, and as text the app keeps (save, restore), so a TV that restarts
 * mid-game still has them.
 */
public final class Worn {
    private Worn() { }

    /** One side's kit for the game: ESPN's name for it ("home", "away", "third", "fourth"), its colour and its second. */
    public static final class Kit {
        public final String type;
        public final int body, trim;

        public Kit(String type, int body, int trim) {
            this.type = type == null ? "" : type;
            this.body = body;
            this.trim = trim;
        }

        /** "Home kit", "Away kit", "Third kit", "Fourth kit" (or "Kit" for a name ESPN has not used before). */
        public String label() {
            switch (type) {
                case "home": return "Home kit";
                case "away": return "Away kit";
                case "third": return "Third kit";
                case "fourth": return "Fourth kit";
                default: return "Kit";
            }
        }
    }

    /** Pure: ESPN's colour ("e9af3a", "#E9AF3A") as an opaque colour; 0 for none. */
    public static int hex(String s) {
        if (s == null) return 0;
        String h = s.trim();
        if (h.startsWith("#")) h = h.substring(1);
        if (h.length() != 6) return 0;
        try {
            return 0xFF000000 | Integer.parseInt(h, 16);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** Pure: an opaque colour as ESPN writes one ("e9af3a"); "" for 0. */
    public static String hexOf(int c) {
        return c == 0 ? "" : String.format(java.util.Locale.ROOT, "%06x", c & 0xFFFFFF);
    }

    /**
     * Pure: {home, away} from a match summary's rosters (either null when ESPN names no kit for it). A side is the home
     * one by its "homeAway", else by its team's id against homeId, else by its place (the first home).
     */
    public static Kit[] of(JSONArray rosters, String homeId) {
        Kit[] out = new Kit[2];
        for (int i = 0; rosters != null && i < rosters.length(); i++) {
            JSONObject r = rosters.optJSONObject(i);
            if (r == null) continue;
            JSONObject u = r.optJSONObject("uniform");
            if (u == null) continue;
            int body = hex(u.optString("color", ""));
            if (body == 0) continue;
            String side = r.optString("homeAway", "");
            JSONObject team = r.optJSONObject("team");
            boolean home = "home".equals(side) || !"away".equals(side) && (homeId != null && !homeId.isEmpty() && team != null
                    ? homeId.equals(team.optString("id")) : i == 0);
            out[home ? 0 : 1] = new Kit(u.optString("type", ""), body, hex(u.optString("alternateColor", "")));
        }
        return out;
    }

    /** Pure: {home, away} from a match summary (its rosters); both null when it names no kits. */
    public static Kit[] of(JSONObject summary, String homeId) {
        return of(summary == null ? null : summary.optJSONArray("rosters"), homeId);
    }

    // ---- the games' kits --------------------------------------------------------------------------------------------

    private static final int KEEP = 40;
    private static final LinkedHashMap<String, Kit[]> games = new LinkedHashMap<String, Kit[]>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Kit[]> eldest) {
            return size() > KEEP;
        }
    };
    private static boolean changed;

    /** The kits named for a game (a side ESPN no longer names keeps the one it named); true when they changed. */
    public static synchronized boolean note(String gameId, Kit[] kits) {
        if (gameId == null || kits == null || kits.length < 2 || kits[0] == null && kits[1] == null) return false;
        Kit[] was = games.get(gameId);
        Kit h = kits[0] != null ? kits[0] : was == null ? null : was[0], a = kits[1] != null ? kits[1] : was == null ? null : was[1];
        boolean same = was != null && same(was[0], h) && same(was[1], a);
        if (same) return false;
        games.put(gameId, new Kit[]{h, a});
        changed = true;
        return true;
    }

    private static boolean same(Kit x, Kit y) {
        return x == null ? y == null : y != null && x.body == y.body && x.trim == y.trim && x.type.equals(y.type);
    }

    /** {home, away} named for the game, either null; null when none is known. */
    public static synchronized Kit[] get(String gameId) {
        Kit[] k = gameId == null ? null : games.get(gameId);
        return k == null ? null : k.clone();
    }

    /** Whether any game's kits changed since the last save. */
    public static synchronized boolean unsaved() {
        return changed;
    }

    /** Every game's kits as one line of text: "id=type,body,trim/type,body,trim;…" (a side not named left empty). */
    public static synchronized String save() {
        changed = false;
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, Kit[]> e : games.entrySet()) {
            if (b.length() > 0) b.append(';');
            b.append(e.getKey().replace(";", "").replace("=", "")).append('=').append(text(e.getValue()[0])).append('/').append(text(e.getValue()[1]));
        }
        return b.toString();
    }

    private static String text(Kit k) {
        return k == null ? "" : k.type.replace(",", "") + "," + hexOf(k.body) + "," + hexOf(k.trim);
    }

    /** What save gave, back again (games already known keep what they have). */
    public static synchronized void restore(String saved) {
        if (saved == null || saved.isEmpty()) return;
        for (String game : saved.split(";")) {
            int eq = game.indexOf('=');
            if (eq <= 0) continue;
            String id = game.substring(0, eq);
            if (games.containsKey(id)) continue;
            String[] sides = game.substring(eq + 1).split("/", -1);
            Kit h = sides.length > 0 ? kit(sides[0]) : null, a = sides.length > 1 ? kit(sides[1]) : null;
            if (h != null || a != null) games.put(id, new Kit[]{h, a});
        }
    }

    private static Kit kit(String s) {
        String[] f = s.split(",", -1);
        if (f.length < 3) return null;
        int body = hex(f[1]);
        return body == 0 ? null : new Kit(f[0], body, hex(f[2]));
    }

    /** Tests only: nothing known. */
    public static synchronized void forget() {
        games.clear();
        inferred.clear();
        changed = false;
    }

    // ---- the colours to show ----------------------------------------------------------------------------------------

    /** How near two colours may be before a second colour is used for contrast (0 to 441, as the line-ups' kit rule). */
    static final int CLASH = 120;

    /**
     * How near the two sides' kits may look before the away side changes (CIELAB delta E, CIEDE2000): under 28 they read as
     * the same colour on a TV (Arsenal's red and Manchester United's red), so the away side wears its change kit. The
     * same rule as the poster worker's FixtureKitResolver, so the posters and the boards agree.
     */
    public static final double KIT_CLASH_DE = 28;

    /** Pure: how far apart two colours are, straight across red, green and blue (0 to 441). */
    public static double distance(int a, int b) {
        int dr = ((a >> 16) & 0xFF) - ((b >> 16) & 0xFF), dg = ((a >> 8) & 0xFF) - ((b >> 8) & 0xFF), db = (a & 0xFF) - (b & 0xFF);
        return Math.sqrt(dr * dr + dg * dg + db * db);
    }

    /** Pure: CIELAB (D65) of an opaque sRGB colour, {L, a, b}. */
    public static double[] lab(int c) {
        double r = linear(((c >> 16) & 0xFF) / 255.0), g = linear(((c >> 8) & 0xFF) / 255.0), b = linear((c & 0xFF) / 255.0);
        double x = (0.4124564 * r + 0.3575761 * g + 0.1804375 * b) / 0.95047;
        double y = 0.2126729 * r + 0.7151522 * g + 0.0721750 * b;
        double z = (0.0193339 * r + 0.1191920 * g + 0.9503041 * b) / 1.08883;
        double fx = labF(x), fy = labF(y), fz = labF(z);
        return new double[]{116 * fy - 16, 500 * (fx - fy), 200 * (fy - fz)};
    }

    private static double linear(double v) {
        return v <= 0.04045 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
    }

    private static double labF(double t) {
        return t > 216.0 / 24389 ? Math.cbrt(t) : (24389.0 / 27 * t + 16) / 116;
    }

    /** Pure: how different two colours look, CIELAB delta E (CIEDE2000): about 2 is just visible, over 28 clearly apart. */
    public static double deltaE(int a, int b) {
        return deltaE2000(lab(a), lab(b));
    }

    /** Pure: CIEDE2000 between two CIELAB colours {L, a, b} (Sharma, Wu and Dalal's formula, kL = kC = kH = 1). */
    public static double deltaE2000(double[] p, double[] q) {
        double l1 = p[0], a1 = p[1], b1 = p[2], l2 = q[0], a2 = q[1], b2 = q[2];
        double cBar = (Math.hypot(a1, b1) + Math.hypot(a2, b2)) / 2, cBar7 = Math.pow(cBar, 7);
        double g = 0.5 * (1 - Math.sqrt(cBar7 / (cBar7 + 6103515625.0)));
        double a1p = (1 + g) * a1, a2p = (1 + g) * a2;
        double c1p = Math.hypot(a1p, b1), c2p = Math.hypot(a2p, b2);
        double h1p = hue(b1, a1p), h2p = hue(b2, a2p);
        double dLp = l2 - l1, dCp = c2p - c1p, dhp = 0;
        if (c1p * c2p != 0) {
            dhp = h2p - h1p;
            if (dhp > 180) dhp -= 360;
            else if (dhp < -180) dhp += 360;
        }
        double dHp = 2 * Math.sqrt(c1p * c2p) * Math.sin(Math.toRadians(dhp / 2));
        double lBarP = (l1 + l2) / 2, cBarP = (c1p + c2p) / 2, hBarP;
        if (c1p * c2p == 0) hBarP = h1p + h2p;
        else if (Math.abs(h1p - h2p) <= 180) hBarP = (h1p + h2p) / 2;
        else hBarP = (h1p + h2p + (h1p + h2p < 360 ? 360 : -360)) / 2;
        double t = 1 - 0.17 * Math.cos(Math.toRadians(hBarP - 30)) + 0.24 * Math.cos(Math.toRadians(2 * hBarP))
                + 0.32 * Math.cos(Math.toRadians(3 * hBarP + 6)) - 0.20 * Math.cos(Math.toRadians(4 * hBarP - 63));
        double dTheta = 30 * Math.exp(-Math.pow((hBarP - 275) / 25, 2));
        double cBarP7 = Math.pow(cBarP, 7), rc = 2 * Math.sqrt(cBarP7 / (cBarP7 + 6103515625.0));
        double l50 = (lBarP - 50) * (lBarP - 50);
        double sl = 1 + 0.015 * l50 / Math.sqrt(20 + l50), sc = 1 + 0.045 * cBarP, sh = 1 + 0.015 * cBarP * t;
        double rt = -Math.sin(Math.toRadians(2 * dTheta)) * rc;
        double x = dLp / sl, y = dCp / sc, z = dHp / sh;
        return Math.sqrt(x * x + y * y + z * z + rt * y * z);
    }

    private static double hue(double b, double a) {
        if (a == 0 && b == 0) return 0;
        double h = Math.toDegrees(Math.atan2(b, a));
        return h < 0 ? h + 360 : h;
    }

    /**
     * Pure: each side's {colour, second colour} for the game, {homeFirst, homeSecond, awayFirst, awaySecond}: the kit it
     * wears when ESPN names one (its second colour, else the club's), else the club's colours; when neither side's kit
     * is named and the away club's colour clashes with the home one's (delta E under KIT_CLASH_DE), its second colour
     * (else white, or navy against a light home side). 0 stays 0 (unknown).
     */
    public static int[] pick(Kit[] kits, int homeClub, int homeAlt, int awayClub, int awayAlt) {
        Kit h = kits == null ? null : kits[0], a = kits == null ? null : kits[1];
        int hf = h != null ? h.body : homeClub, hs = h != null ? (h.trim != 0 ? h.trim : homeAlt) : homeAlt;
        int af = a != null ? a.body : awayClub, as = a != null ? (a.trim != 0 ? a.trim : awayAlt) : awayAlt;
        if (a == null && hf != 0 && af != 0 && deltaE(hf, af) < KIT_CLASH_DE) {
            if (awayAlt != 0 && deltaE(hf, awayAlt) >= KIT_CLASH_DE) {
                af = awayAlt;
                as = awayClub;
            } else {
                af = light(hf) ? 0xFF1A2466 : 0xFFF4F5FA;
                as = awayClub;
            }
        }
        return new int[]{hf, hs, af, as};
    }

    /**
     * Pure: which kit each side wears, {home side's, away side's}: the type ESPN names for it ("home", "away", "third",
     * "fourth"), else "home", and "away" for the away side when neither side's kit is named and its colour clashed with the
     * home side's (pick changed it): it wears its change kit.
     */
    public static String[] types(Kit[] kits, int homeClub, int homeAlt, int awayClub, int awayAlt) {
        Kit h = kits == null ? null : kits[0], a = kits == null ? null : kits[1];
        String ht = h != null && !h.type.isEmpty() ? h.type : "home";
        String at = a != null && !a.type.isEmpty() ? a.type : "home";
        if (a == null && awayClub != 0 && pick(kits, homeClub, homeAlt, awayClub, awayAlt)[2] != awayClub) at = "away";
        return new String[]{ht, at};
    }

    private static final Map<String, String[]> inferred = new LinkedHashMap<String, String[]>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, String[]> eldest) {
            return size() > KEEP;
        }
    };

    /**
     * A game's colours as the clubs' own, before the kits are put on them (Espn.wornOn): remembers a clash (the away side's
     * change kit) for the game, which the coloured game no longer shows. Once away, away.
     */
    public static synchronized void infer(String gameId, int homeClub, int homeAlt, int awayClub, int awayAlt) {
        if (gameId == null) return;
        String[] t = types(games.get(gameId), homeClub, homeAlt, awayClub, awayAlt), was = inferred.get(gameId);
        if (was != null && "away".equals(was[1]) && !"third".equals(t[1]) && !"fourth".equals(t[1])) t[1] = "away";
        inferred.put(gameId, t);
    }

    /** The kits each side wears in a game: ESPN's names where it has them, else what infer worked out, else {home, home}. */
    public static synchronized String[] typesOf(String gameId) {
        Kit[] named = gameId == null ? null : games.get(gameId);
        String[] was = gameId == null ? null : inferred.get(gameId);
        String ht = named != null && named[0] != null && !named[0].type.isEmpty() ? named[0].type : "home";
        String at = named != null && named[1] != null && !named[1].type.isEmpty() ? named[1].type : was != null ? was[1] : "home";
        return new String[]{ht, at};
    }

    private static boolean light(int c) {
        return 0.299 * ((c >> 16) & 0xFF) + 0.587 * ((c >> 8) & 0xFF) + 0.114 * (c & 0xFF) > 150;
    }
}
