package com.gathin.broadcast;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;

import org.json.JSONException;
import org.json.JSONObject;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * How each of the family's playlists did when it was last read again, kept so the app can say so in plain words: on its
 * line in Settings ("Refreshed today at 14:05", or what is wrong), and once for each problem in a notice while the app
 * is open. Homefield TV and the phone app keep it the same way: each one's Library notes how every read ended (note);
 * nothing here reads anything, or decides when a read happens.
 *
 * <pre>
 *   OK           read, and nothing to say
 *   EXPIRING     read, and its account ends within a week: a quiet line, and one notice for that date
 *   UNREACHABLE  couldn't be read (no answer, no connection, an answer that isn't a playlist): the channels from
 *                before stay
 *   REFUSED      the login wasn't accepted (Xtream's auth 0, HTTP 401 or 403): it may have changed
 *   ENDED        the account has run out, or its provider has banned or disabled it
 * </pre>
 *
 * A problem is told once: not at every read while it lasts, and again only after a read has worked in between or the
 * problem has become another (tell, told). One met while this device itself has no connection is kept for Settings'
 * line but not told: that is not the playlist's doing. Nothing of a login is ever kept or said here: no address, no
 * username, no password; only the playlist's own id, times, a state and a date.
 */
public final class PlaylistStatus {
    private PlaylistStatus() {}

    public static final int OK = 0, EXPIRING = 1, UNREACHABLE = 2, REFUSED = 3, ENDED = 4;
    /** Why a read failed. */
    public static final int NONE = 0, NO_ANSWER = 1, OFFLINE = 2, SERVER_ERROR = 3, NOT_A_PLAYLIST = 4, EMPTY = 5, BAD_ADDRESS = 6;
    static final long DAY = 86_400_000L;
    /** An account ending within this many days is said to be ending. */
    public static final int SOON_DAYS = 7;

    // ---- a read's end ------------------------------------------------------------------------------------------------

    /** How one read of a playlist ended, as the rules take it. */
    public static final class Outcome {
        /** Its channels were read (or its server said nothing had changed). */
        public final boolean read;
        /** Why not, when not read (NO_ANSWER…). */
        public final int why;
        /** The HTTP status the server gave, or 0. */
        public final int http;
        /** An Xtream account's auth flag: 1 accepted, 0 refused, -1 not said. */
        public final int auth;
        /** The account's status as its provider words it ("Active", "Expired", "Banned", "Disabled"), or "". */
        public final String status;
        /** When the account runs out (ms; 0 not known, -1 never). */
        public final long expires;

        Outcome(boolean read, int why, int http, int auth, String status, long expires) {
            this.read = read;
            this.why = why;
            this.http = http;
            this.auth = auth;
            this.status = status == null ? "" : status;
            this.expires = expires;
        }
    }

    /** Read: with what its provider says of the account (its status, when it runs out), when it says anything. */
    public static Outcome read(String status, long expires) {
        return new Outcome(true, NONE, 0, -1, status, expires);
    }

    public static Outcome failed(int why, int http, int auth, String status, long expires) {
        return new Outcome(false, why, http, auth, status, expires);
    }

    /**
     * Pure: a read's failure as an outcome: a PlaylistFault's own account of it; any other error counts as no answer
     * (a line dropped part-way). keptExpires: the account's date known from before, for a failure that gives none;
     * offline: this device had no connection, so nothing could have answered.
     */
    public static Outcome failed(Throwable e, long keptExpires, boolean offline) {
        if (e instanceof PlaylistFault) {
            PlaylistFault f = (PlaylistFault) e;
            int why = f.why == NO_ANSWER && offline ? OFFLINE : f.why;
            return new Outcome(false, why, f.http, f.auth, f.status, f.expires != 0 ? f.expires : keptExpires);
        }
        return new Outcome(false, offline ? OFFLINE : NO_ANSWER, 0, -1, "", keptExpires);
    }

    /** Pure: whether a provider's word for an account means it can't be used ("Expired", "Banned", "Disabled"). */
    static boolean stopped(String status) {
        return status != null && !status.trim().isEmpty() && !status.trim().equalsIgnoreCase("Active");
    }

    /**
     * Pure: the state a read's end puts a playlist in. One that was read works, whatever its date says (a provider's
     * date can be wrong; its own word for the account is believed): it is only said to be ending when its date is
     * within the week. One that wasn't read has ended when its provider says so or its date has passed, was refused when
     * the login wasn't accepted, and otherwise couldn't be reached.
     */
    public static int state(Outcome o, long now) {
        if (stopped(o.status)) return ENDED;
        if (o.read) return o.expires > now && o.expires - now <= SOON_DAYS * DAY ? EXPIRING : OK;
        if (o.expires > 0 && o.expires <= now) return ENDED;
        if (o.auth == 0 || o.http == 401 || o.http == 403) return REFUSED;
        return UNREACHABLE;
    }

    // ---- what is kept of a playlist -----------------------------------------------------------------------------------

    /** What is kept of a playlist: its state, and the times and date its words need. */
    public static final class Kept {
        public static final Kept NONE = new Kept(OK, PlaylistStatus.NONE, 0, 0, 0, "", "", 0);
        public final int state, why;
        /** When it was last read properly, and when it was last tried (0: not yet). */
        public final long okAt, triedAt;
        /** The date the state is about (ENDED, EXPIRING), else 0. */
        public final long expires;
        /** The provider's word for an account that has ended ("Banned"), else "". */
        public final String status;
        /** The problem last told of ("" for none), and the date last told of as ending soon (0 for none). */
        final String told;
        final long toldExpiring;

        Kept(int state, int why, long okAt, long triedAt, long expires, String status, String told, long toldExpiring) {
            this.state = state;
            this.why = why;
            this.okAt = okAt;
            this.triedAt = triedAt;
            this.expires = expires;
            this.status = status == null ? "" : status;
            this.told = told == null ? "" : told;
            this.toldExpiring = toldExpiring;
        }

        /** Something is wrong with it now (Settings' amber dot): it couldn't be read, was refused or has ended. */
        public boolean troubled() {
            return state == UNREACHABLE || state == REFUSED || state == ENDED;
        }
    }

    /**
     * Pure: what is kept after a read ended so. since: when the channels the device has of it were read (0: it has
     * none), for the first failure of a playlist with no time of its own kept yet. A read that worked ends the problem
     * before it, so the next one is told of afresh.
     */
    public static Kept next(Kept before, Outcome o, long since, long now) {
        Kept b = before == null ? Kept.NONE : before;
        int st = state(o, now);
        long okAt = o.read ? now : b.okAt > 0 ? b.okAt : since;
        boolean dated = st == ENDED || st == EXPIRING;
        return new Kept(st, o.read ? NONE : o.why, okAt, now, dated ? Math.max(0, o.expires) : 0, st == ENDED ? o.status : "",
                o.read && st != ENDED ? "" : b.told, b.toldExpiring);
    }

    /**
     * Pure: what a problem is told by: the same again is the same problem, told once; "" when there is nothing to tell
     * (all is well, or this device was the one without a connection).
     */
    static String key(Kept k) {
        switch (k.state) {
            case UNREACHABLE: return k.why == OFFLINE ? "" : "unreachable";
            case REFUSED: return "refused";
            case ENDED: {
                // By what is said of it: a ban, an account switched off, or the day the subscription ended (a provider
                // that calls it "Expired" one day and refuses the login the next is saying the same thing).
                String s = k.status.trim().toLowerCase(Locale.ROOT);
                return s.equals("banned") || s.equals("disabled") ? "ended|" + s : "ended|" + k.expires / DAY;
            }
            default: return "";
        }
    }

    /** Pure: whether there is something to tell the family that they haven't been told. */
    public static boolean tell(Kept k) {
        if (k == null) return false;
        if (k.state == EXPIRING) return k.expires > 0 && k.expires != k.toldExpiring;
        String key = key(k);
        return !key.isEmpty() && !key.equals(k.told);
    }

    /** Pure: the same, noted as told. */
    static Kept told(Kept k) {
        if (k.state == EXPIRING) return new Kept(k.state, k.why, k.okAt, k.triedAt, k.expires, k.status, k.told, k.expires);
        return new Kept(k.state, k.why, k.okAt, k.triedAt, k.expires, k.status, key(k), k.toldExpiring);
    }

    // ---- the words ----------------------------------------------------------------------------------------------------

    /** Pure: why a read failed, to follow "Couldn't refresh Name: ". */
    static String reason(int why) {
        switch (why) {
            case OFFLINE: return "there's no internet connection";
            case SERVER_ERROR: return "the server answered with an error";
            case NOT_A_PLAYLIST: return "what came back isn't a playlist";
            case EMPTY: return "it came back with no channels";
            case BAD_ADDRESS: return "its address isn't valid";
            default: return "the server didn't answer";
        }
    }

    /** Pure: "today at 14:05", "yesterday at 09:12", "Tue 15 Dec at 20:31". */
    static String when(long at, long now, ZoneId zone) {
        ZonedDateTime t = Instant.ofEpochMilli(at).atZone(zone);
        long days = ChronoUnit.DAYS.between(t.toLocalDate(), Instant.ofEpochMilli(now).atZone(zone).toLocalDate());
        String time = t.format(DateTimeFormatter.ofPattern("HH:mm", Locale.UK));
        if (days == 0) return "today at " + time;
        if (days == 1) return "yesterday at " + time;
        return t.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.UK)) + " at " + time;
    }

    /** Pure: a day: "Sun 27 Dec" in this year or within half a year of now, else "27 Dec 2024". */
    static String day(long at, long now, ZoneId zone) {
        LocalDate d = Instant.ofEpochMilli(at).atZone(zone).toLocalDate(), n = Instant.ofEpochMilli(now).atZone(zone).toLocalDate();
        boolean near = d.getYear() == n.getYear() || Math.abs(ChronoUnit.DAYS.between(d, n)) < 183;
        return d.format(DateTimeFormatter.ofPattern(near ? "EEE d MMM" : "d MMM yyyy", Locale.UK));
    }

    /** Pure: "today", "tomorrow", "in 5 days, on Sun 27 Dec": when a date still to come is, by the calendar. */
    static String comes(long at, long now, ZoneId zone) {
        long days = ChronoUnit.DAYS.between(Instant.ofEpochMilli(now).atZone(zone).toLocalDate(), Instant.ofEpochMilli(at).atZone(zone).toLocalDate());
        if (days <= 0) return "today";
        if (days == 1) return "tomorrow";
        return "in " + days + " days, on " + day(at, now, zone);
    }

    /** Pure: the state as it is at now: an account that was ending and whose date has since passed has ended. */
    static int stateAt(Kept k, long now) {
        return k.state == EXPIRING && k.expires > 0 && k.expires <= now ? ENDED : k.state;
    }

    private static String ended(Kept k, String name, long now, ZoneId zone) {
        String s = k.status.trim().toLowerCase(Locale.ROOT);
        if (s.equals("banned")) return "Your " + name + " account has been banned by its provider.";
        if (s.equals("disabled")) return "Your " + name + " account has been switched off by its provider.";
        // Its date only once it has passed (a provider can call an account expired before the date it gives).
        return k.expires > 0 && k.expires <= now ? "Your " + name + " subscription ended on " + day(k.expires, now, zone) + "."
                : "Your " + name + " subscription has ended.";
    }

    /** The notice for a playlist's state, in full, with its name; "" when there is nothing to say. */
    public static String notice(Kept k, String name, long now) {
        return notice(k, name, now, ZoneId.systemDefault());
    }

    /** Pure: the same, for a time zone. */
    static String notice(Kept k, String name, long now, ZoneId zone) {
        if (k == null) return "";
        switch (stateAt(k, now)) {
            case UNREACHABLE:
                // (okAt 0: it has never been read, so there are no channels of its own to speak of.)
                return "Couldn't refresh " + name + ": " + reason(k.why) + "."
                        + (k.okAt > 0 ? " Still showing the channels from " + when(k.okAt, now, zone) + "." : "");
            case REFUSED:
                return "The login for " + name + " was refused. It may have changed: edit it in Settings.";
            case ENDED:
                return ended(k, name, now, zone);
            case EXPIRING:
                return "Your " + name + " subscription ends " + comes(k.expires, now, zone) + ".";
            default:
                return "";
        }
    }

    /**
     * Pure: a problem in a few words, for a notification's first line ("Couldn't refresh Sofa TV"); "" when nothing
     * is wrong.
     */
    public static String heading(Kept k, String name) {
        switch (k.state) {
            case UNREACHABLE: return "Couldn't refresh " + name;
            case REFUSED: return "The login for " + name + " was refused";
            case ENDED: {
                String s = k.status.trim().toLowerCase(Locale.ROOT);
                return s.equals("banned") ? name + " has been banned" : s.equals("disabled") ? name + " has been switched off"
                        : "Your " + name + " subscription has ended";
            }
            default: return "";
        }
    }

    /**
     * Pure: how a login tried out ended, for Settings to say before anything is kept: {a title ("The login was
     * refused"), a sentence under it}. Nothing of the login is in either.
     */
    public static String[] tried(Outcome o, long now) {
        switch (state(o, now)) {
            case REFUSED:
                return new String[]{"The login was refused", "The server didn't accept it. Check the username and the password."};
            case ENDED: {
                String s = o.status.trim().toLowerCase(Locale.ROOT);
                String title = s.equals("banned") ? "This account has been banned" : s.equals("disabled") ? "This account has been switched off"
                        : "This subscription has ended";
                return new String[]{title, "That is what its provider says."};
            }
            default: {
                String r = reason(o.why);
                return new String[]{"Couldn't check the login", Character.toUpperCase(r.charAt(0)) + r.substring(1) + "."};
            }
        }
    }

    // ---- an address shown ----------------------------------------------------------------------------------------------

    /**
     * Pure: an address as it may be shown: its scheme and server only ("http://provider.example:8080"), with "/…" for
     * whatever follows, since a path or a query can hold the login (and a name and password before an @ are left
     * out). "" for none.
     */
    public static String addressShown(String url) {
        String u = url == null ? "" : url.trim();
        if (u.isEmpty()) return "";
        int s = u.indexOf("://");
        String scheme = s >= 0 ? u.substring(0, s + 3) : "", rest = s >= 0 ? u.substring(s + 3) : u;
        int end = rest.length();
        for (char ch : new char[]{'/', '?', '#'}) {
            int i = rest.indexOf(ch);
            if (i >= 0) end = Math.min(end, i);
        }
        String host = rest.substring(0, end), after = rest.substring(end);
        int at = host.lastIndexOf('@');
        boolean more = at >= 0 || !(after.isEmpty() || after.equals("/"));
        return scheme + (at >= 0 ? host.substring(at + 1) : host) + (more ? "/…" : "");
    }

    /** Pure: whether an address is its scheme and server and nothing more, so that showing it whole shows no login. */
    public static boolean plain(String url) {
        return !addressShown(url).endsWith("/…");
    }

    /** A playlist's line in Settings: "Refreshed today at 14:05", or what is wrong; "" when nothing is known yet. */
    public static String line(Kept k, long now) {
        return line(k, now, ZoneId.systemDefault());
    }

    /** Pure: the same, for a time zone. */
    static String line(Kept k, long now, ZoneId zone) {
        if (k == null) return "";
        String refreshed = k.okAt > 0 ? "Refreshed " + when(k.okAt, now, zone) : "";
        switch (stateAt(k, now)) {
            case UNREACHABLE:
                return "Couldn't refresh: " + reason(k.why) + (k.okAt > 0 ? "  ·  Channels from " + when(k.okAt, now, zone) : "");
            case REFUSED:
                return "Login refused: it may have changed";
            case ENDED: {
                String s = k.status.trim().toLowerCase(Locale.ROOT);
                if (s.equals("banned")) return "Account banned by its provider";
                if (s.equals("disabled")) return "Account switched off by its provider";
                return "Subscription ended" + (k.expires > 0 && k.expires <= now ? " on " + day(k.expires, now, zone) : "");
            }
            case EXPIRING:
                return "Ends " + comes(k.expires, now, zone) + (refreshed.isEmpty() ? "" : "  ·  " + refreshed);
            default:
                return refreshed;
        }
    }

    // ---- kept on the device --------------------------------------------------------------------------------------------

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences("playlist_status", Context.MODE_PRIVATE);
    }

    /** What is kept of a playlist (by its Sources id); Kept.NONE when nothing has been noted. */
    public static synchronized Kept kept(Context c, String id) {
        String raw = prefs(c).getString("s." + id, null);
        if (raw == null) return Kept.NONE;
        try {
            JSONObject o = new JSONObject(raw);
            return new Kept(o.optInt("state"), o.optInt("why"), o.optLong("ok"), o.optLong("tried"), o.optLong("exp"), o.optString("status"),
                    o.optString("told"), o.optLong("toldExp"));
        } catch (JSONException e) {
            return Kept.NONE;
        }
    }

    private static void keep(Context c, String id, Kept k) {
        try {
            prefs(c).edit().putString("s." + id, new JSONObject().put("state", k.state).put("why", k.why).put("ok", k.okAt)
                    .put("tried", k.triedAt).put("exp", k.expires).put("status", k.status).put("told", k.told)
                    .put("toldExp", k.toldExpiring).toString()).apply();
        } catch (JSONException ignored) {
            // not kept: the next read notes it
        }
    }

    /** A read of a playlist ended so: kept (see next). Any thread. */
    public static synchronized Kept note(Context c, String id, Outcome o, long since, long now) {
        Kept k = next(kept(c, id), o, since, now);
        keep(c, id, k);
        return k;
    }

    /** The family has been told of this playlist's problem as it is now: not again until it changes. */
    public static synchronized void told(Context c, String id) {
        Kept k = kept(c, id);
        if (tell(k)) keep(c, id, told(k));
    }

    /**
     * The family already knows a read of this playlist would end so (they were just asked, and chose to keep the login
     * as it is): when the next read does end so, it is not told again; ending any other way, it is.
     */
    public static synchronized void known(Context c, String id, Outcome o, long now) {
        Kept b = kept(c, id);
        String key = key(next(b, o, b.okAt, now));
        keep(c, id, new Kept(b.state, b.why, b.okAt, b.triedAt, b.expires, b.status, key, b.toldExpiring));
    }

    /** A playlist removed: nothing kept of it. */
    public static synchronized void forget(Context c, String id) {
        prefs(c).edit().remove("s." + id).apply();
    }

    /** Every playlist removed. */
    public static synchronized void clear(Context c) {
        prefs(c).edit().clear().apply();
    }

    /** Whether this device has no connection at all now (so a read that got no answer says nothing of its playlist). */
    public static boolean offline(Context c) {
        try {
            ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
            return cm != null && cm.getActiveNetwork() == null;
        } catch (RuntimeException e) {
            return false;
        }
    }

    // ---- who wants to know ---------------------------------------------------------------------------------------------

    private static final List<Runnable> LISTENERS = new CopyOnWriteArrayList<>();

    /** Told (on the thread that noted it) each time the playlists' reads have ended and been noted. */
    public static void listen(Runnable r) {
        if (r != null && !LISTENERS.contains(r)) LISTENERS.add(r);
    }

    public static void unlisten(Runnable r) {
        LISTENERS.remove(r);
    }

    /** The playlists' reads have ended and been noted: those listening are told. */
    public static void changed() {
        for (Runnable r : LISTENERS) {
            try {
                r.run();
            } catch (RuntimeException ignored) {
                // one listener's trouble is not the others'
            }
        }
    }
}
