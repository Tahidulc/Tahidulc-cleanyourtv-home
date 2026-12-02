package com.gathin.homefieldtv;

import android.content.Context;
import android.content.SharedPreferences;

import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.prefs.ChannelEdits;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A channel's format boxes, the same everywhere they show (the info card, the OK panel's card, the guide's programme
 * panel), by one rule (the family: "make sure it's showing the right information. And make sure it shows all of this on
 * the TV guide too"):
 *
 * <pre>
 *   playing, its tracks known   what really plays (LiveTv.badges: the selected video and sound tracks only)
 *   played before               what it really played as then, remembered for it (kept on the TV, lightweight)
 *   otherwise                   only what its name says outright (FormatMarks.fromName: UHD/FHD/HD/SD, HDR kinds,
 *                               50 FPS, ATMOS, 5.1, 7.1), with its frames a second as last measured; never a sound
 *                               that isn't written, and never another channel's tracks
 * </pre>
 *
 * A change of channel never shows the last channel's boxes: until the new one's tracks are known it is the remembered or
 * the name's. The remembered boxes are kept by channel key, MAX channels at most, written only when they change.
 */
final class ChannelMarks {
    private ChannelMarks() {}

    private static final String PREFS = "channel_marks";
    static final int MAX = 400;
    private static Map<String, List<String>> known;
    /** Bumped each time a channel's remembered boxes change (the guide's panel compares it). */
    static int version;

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** The preferences the map was read from (another app's, in the tests: read again). */
    private static SharedPreferences readFrom;

    private static synchronized Map<String, List<String>> known(Context c) {
        SharedPreferences p = prefs(c);
        if (known == null || p != readFrom) {
            readFrom = p;
            known = new HashMap<>();
            for (Map.Entry<String, ?> e : p.getAll().entrySet()) {
                if (e.getValue() instanceof String) known.put(e.getKey(), split((String) e.getValue()));
            }
        }
        return known;
    }

    private static List<String> split(String s) {
        return s.isEmpty() ? Collections.emptyList() : Collections.unmodifiableList(Arrays.asList(s.split("\t")));
    }

    /** A channel's boxes as it really played last (empty when it never has on this TV). */
    static synchronized List<String> remembered(Context c, String key) {
        if (key == null) return Collections.emptyList();
        List<String> l = known(c).get(key);
        return l == null ? Collections.emptyList() : l;
    }

    /** The channel playing's real boxes, kept for it (only when they changed). */
    static synchronized void remember(Context c, String key, List<String> boxes) {
        if (key == null || boxes == null || boxes.isEmpty()) return;
        Map<String, List<String>> k = known(c);
        List<String> was = k.get(key);
        if (boxes.equals(was)) return;
        List<String> copy = Collections.unmodifiableList(new ArrayList<>(boxes));
        k.put(key, copy);
        version++;
        SharedPreferences.Editor e = prefs(c).edit().putString(key, String.join("\t", copy));
        if (k.size() > MAX) {
            // Past MAX: one let go (any; the map keeps no order, and a channel played again is written back).
            String drop = null;
            for (String o : k.keySet()) if (!o.equals(key)) {
                drop = o;
                break;
            }
            if (drop != null) {
                k.remove(drop);
                e.remove(drop);
            }
        }
        e.apply();
    }

    /** Tests: nothing remembered. */
    static synchronized void forget(Context c) {
        known = new HashMap<>();
        prefs(c).edit().clear().apply();
        version++;
    }

    /**
     * Channel c's boxes into out: the real ones while it plays and they are known, else the remembered ones, else its
     * name's.
     */
    static void of(Context ctx, LiveTv live, Channel c, List<String> out) {
        out.clear();
        if (c == null) return;
        boolean playing = live != null && live.channel() != null && live.channel().key.equals(c.key);
        if (playing && live.formats().known()) {
            out.addAll(live.badges());
            if (!out.isEmpty()) return;
        }
        List<String> r = remembered(ctx, c.key);
        if (!r.isEmpty()) {
            out.addAll(r);
            return;
        }
        int fps = playing ? live.fps() : 0;
        FormatMarks.fromName(ChannelEdits.name(c), fps > 0 ? fps : FrameRates.of(ctx, c), out);
    }

    static List<String> of(Context ctx, LiveTv live, Channel c) {
        List<String> out = new ArrayList<>(7);
        of(ctx, live, c, out);
        return out;
    }
}
