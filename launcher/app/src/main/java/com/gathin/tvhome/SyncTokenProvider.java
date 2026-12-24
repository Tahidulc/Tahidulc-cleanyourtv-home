package com.gathin.tvhome;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.Process;

/**
 * Hands Homefield TV on this TV its token for the link's /sync (phone/tvhome-phone/SYNC.md), so the two apps share the
 * family's playlists, favourites and the rest through this TV. call("token") answers only an app signed with this
 * app's own key: the caller's signing certificate is compared when it calls, which is what a signature permission
 * checks, without that permission's trap (one requested by an app installed before the app that defines it is never
 * granted). The token is only ever taken from the TV itself (DeliveryLink checks the caller is on loopback).
 * call("tmdb") answers the same apps with the theme's TMDB key (as /tmdb gives a paired phone). call("aikey") answers
 * Homefield TV alone (its package, signed with this app's key) with the family's Ask AI key as the phone's "Send key to
 * the TVs" left it here (AiKey's private preferences), so Homefield TV can take it when it has none of its own; the key is
 * never logged. call("alert_switches") answers the same apps with the family's Notifications switches for a game's
 * football alerts (BoardAlert.KINDS), so Homefield TV's scoreboard holds back what the launcher's would. call("board_claim")
 * takes Homefield TV's claim on the match alerts while its scoreboard is on (AlertRoute, HomefieldBoard.claim), from
 * Homefield TV alone, and Versa TV's on the alerts it says itself (VersaBoard.claim), from Versa TV signed with a
 * certificate listed there: the one call answered to an app that is not the family's own. Nothing else is served.
 */
public final class SyncTokenProvider extends ContentProvider {
    static final String AUTHORITY = "com.gathin.tvhome.sync";
    /** The one app the Ask AI key is handed to: Homefield TV, signed with this app's own key. */
    static final String HOMEFIELD_TV = "com.gathin.homefieldtv";

    @Override public boolean onCreate() {
        return true;
    }

    @Override public Bundle call(String method, String arg, Bundle extras) {
        if (!"token".equals(method) && !"tmdb".equals(method) && !"aikey".equals(method)
                && !com.gathin.broadcast.BoardAlert.ALERT_SWITCHES.equals(method) && !LOGO_EXTRAS.equals(method)
                && !com.gathin.broadcast.AlertRoute.BOARD_CLAIM.equals(method)) return null;
        Context c = getContext();
        int uid = Binder.getCallingUid();
        if (c != null && com.gathin.broadcast.AlertRoute.BOARD_CLAIM.equals(method)) {
            PackageManager pm = c.getPackageManager();
            String[] callers = pm.getPackagesForUid(uid);
            long ms = extras == null ? 0L : extras.getLong(com.gathin.broadcast.AlertRoute.CLAIM_MS, 0L);
            String game = extras == null ? null : extras.getString(com.gathin.broadcast.AlertRoute.CLAIM_GAME);
            int who = claimant(sameSigner(pm, uid), isHomefieldTv(callers), VersaBoard.versa(callers) != null && VersaBoard.caller(pm, callers));
            if (who == CLAIM_HOMEFIELD) {
                // Homefield TV's scoreboard claiming the match alerts for a few seconds, or letting them go (AlertRoute).
                HomefieldBoard.claim(ms, game);
                return new Bundle();
            }
            if (who == CLAIM_VERSA) {
                // Versa TV's scoreboard claiming the alerts it says itself (VersaBoard): its package, its certificate.
                VersaBoard.claim(ms, game, extras == null ? null : extras.getStringArray(VersaBoard.CLAIM_KINDS),
                        extras == null ? null : extras.getStringArray(VersaBoard.CLAIM_GAMES),
                        extras == null ? null : extras.getStringArray(VersaBoard.CLAIM_GAMES_KINDS));
                return new Bundle();
            }
            throw new SecurityException("the claim is a scoreboard's alone: Homefield TV's or Versa TV's");
        }
        if (c == null || !sameSigner(c.getPackageManager(), uid)) throw new SecurityException("not one of the family's own apps");
        if (com.gathin.broadcast.BoardAlert.ALERT_SWITCHES.equals(method)) return switches(c, extras);
        if (LOGO_EXTRAS.equals(method)) return logoExtras(c);
        Bundle b = new Bundle();
        if ("aikey".equals(method)) {
            // The family's Ask AI key, for Homefield TV only (its package and this app's signature, both checked): read from
            // AiKey's private preferences, handed over, never written to the log.
            b.putString("key", aiKeyFor(c.getPackageManager().getPackagesForUid(uid), true, com.gathin.broadcast.AiKey.get(c)));
            return b;
        }
        if ("tmdb".equals(method)) {
            // The theme's TMDB key, for Homefield TV's posters of titles only the family's TorBox has (as /tmdb gives a
            // paired phone); kept in its memory, never written out.
            b.putString("key", Config.themeString(c, "tmdb_key", "").trim());
            return b;
        }
        b.putString("token", SyncHub.appToken(c));
        b.putInt("port", DeliveryLink.PORT);
        return b;
    }

    /** Homefield TV's logo's extras' question (LogoExtras over its own player). */
    static final String LOGO_EXTRAS = "logo_extras";

    /**
     * What the family's logo says besides on Homefield TV, as on the launcher's (LogoExtras, LogoExtrasHere): whether the
     * prayer times are on, the next prayer (its label, when it begins, its time) and Home's last weather reading (its
     * temperature, code and whether by day, under three hours old) with its icon as a small picture. Nothing else.
     */
    private static Bundle logoExtras(Context c) {
        Bundle b = new Bundle();
        long now = System.currentTimeMillis();
        boolean on = false;
        try {
            on = Prayer.on(c);
            Object[] p = on ? LogoExtrasHere.prayer(c) : null;
            if (p != null) {
                b.putString("prayer", (String) p[0]);
                b.putLong("prayer_at", (Long) p[1]);
                b.putString("prayer_time", (String) p[2]);
            }
        } catch (RuntimeException ignored) {
            // no prayer times this time
        }
        b.putBoolean("prayer_on", on);
        long[] w = LogoExtrasHere.weather(c, now);
        if (w != null) {
            b.putLong("temp", w[0]);
            b.putInt("code", (int) w[1]);
            b.putBoolean("day", w[2] == 1);
            b.putLong("weather_at", now);
            b.putByteArray("icon", iconPng(c, WeatherLine.icon((int) w[1], w[2] == 1)));
        }
        return b;
    }

    /** A weather icon as a small PNG (64 px), for Homefield TV's clock on its logo; null when it can't be drawn. */
    private static byte[] iconPng(Context c, int res) {
        try {
            android.graphics.drawable.Drawable d = c.getDrawable(res);
            if (d == null) return null;
            android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(64, 64, android.graphics.Bitmap.Config.ARGB_8888);
            d.setBounds(0, 0, 64, 64);
            d.draw(new android.graphics.Canvas(b));
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out);
            return out.toByteArray();
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * The family's alert switches (Settings › Notifications) for Homefield TV's scoreboard, so one switch controls both
     * apps: for each football kind (BoardAlert.KINDS) whether an alert of it may show over an app now, for the game and
     * competition asked about (extras' game and slug), exactly as the launcher's own check has it (NotifyPrefs.allowed:
     * Over apps, the kind's own switch and the competition's, Do not disturb, Match mode's quiet, a film night's).
     * Nothing else of the launcher is read.
     */
    private static Bundle switches(Context c, Bundle extras) {
        String game = extras == null ? null : extras.getString(com.gathin.broadcast.BoardAlert.GAME);
        String slug = extras == null ? null : extras.getString(com.gathin.broadcast.BoardAlert.SLUG);
        Bundle b = new Bundle();
        for (String kind : com.gathin.broadcast.BoardAlert.KINDS) b.putBoolean(kind, NotifyPrefs.allowed(c, kind, false, slug, game));
        return b;
    }

    /**
     * Pure: the Ask AI key handed to a caller (its packages, and whether it is signed with this app's key): the key ("" for
     * none here) to Homefield TV alone; a SecurityException for any other app, the family's own included.
     */
    static String aiKeyFor(String[] callerPackages, boolean sameSigner, String key) {
        if (!sameSigner || !isHomefieldTv(callerPackages)) throw new SecurityException("the Ask AI key is for Homefield TV only");
        return key == null ? "" : key.trim();
    }

    /** Whose claim on the match alerts a caller's is. */
    static final int CLAIM_NOBODY = 0, CLAIM_HOMEFIELD = 1, CLAIM_VERSA = 2;

    /**
     * Pure: whose claim a caller's is: Homefield TV's (its package, signed with this app's key), Versa TV's (its package,
     * signed with a certificate VersaBoard lists), or nobody's. Homefield TV first; a package name alone is never enough.
     */
    static int claimant(boolean sameSigner, boolean homefieldTv, boolean versaTrusted) {
        if (sameSigner && homefieldTv) return CLAIM_HOMEFIELD;
        return versaTrusted ? CLAIM_VERSA : CLAIM_NOBODY;
    }

    /** Pure: whether a caller's packages (by its uid) are Homefield TV's. */
    static boolean isHomefieldTv(String[] callerPackages) {
        if (callerPackages == null) return false;
        for (String p : callerPackages) if (HOMEFIELD_TV.equals(p)) return true;
        return false;
    }

    /** Whether the app calling (by its uid) is signed with the same certificate as this one. */
    static boolean sameSigner(PackageManager pm, int callingUid) {
        return pm != null && pm.checkSignatures(Process.myUid(), callingUid) == PackageManager.SIGNATURE_MATCH;
    }

    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        return null;
    }

    @Override public String getType(Uri uri) {
        return null;
    }

    @Override public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }
}
