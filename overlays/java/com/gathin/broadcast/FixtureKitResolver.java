package com.gathin.broadcast;

/** Reported strips, then club colours. No invented third kit. */
public final class FixtureKitResolver {
    private FixtureKitResolver() {}

    public static boolean clash(int a, int b) {
        if (a == 0 || b == 0) return false;
        int r = (a >> 16 & 255) - (b >> 16 & 255);
        int g = (a >> 8 & 255) - (b >> 8 & 255);
        int blue = (a & 255) - (b & 255);
        double mean = ((a >> 16 & 255) + (b >> 16 & 255)) / 2.0;
        return (2 + mean / 256) * r*r + 4*g*g + (3 - mean / 256) * blue*blue < 14400;
    }

    public static int select(int home, int scheduled, int away, int third) {
        if (scheduled != 0 && !clash(home, scheduled)) return scheduled;
        if (away != 0 && !clash(home, away)) return away;
        if (third != 0 && !clash(home, third)) return third;
        return scheduled;
    }

    // A late lineup can change the strip after the fixture was added to the rail.
    static String reported(String id) {
        Worn.Kit[] kits = Worn.get(id);
        if (kits == null) return "";
        StringBuilder key = new StringBuilder();
        for (Worn.Kit k : kits) {
            key.append('|');
            if (k != null) key.append(k.type).append(':').append(k.body).append(':').append(k.trim);
        }
        return key.toString();
    }

    public static void bind(ComingUp.Panel p, String id, String altA, String altB) {
        p.fixtureId = id;
        Worn.Kit[] kits = Worn.get(id);
        int[] resolved = Worn.pick(kits, p.homeKit, Worn.hex(altA), p.awayKit, Worn.hex(altB));
        p.homeKit = resolved[0];
        p.awayKit = select(p.homeKit, resolved[2], Worn.hex(altB), 0);
    }
}
