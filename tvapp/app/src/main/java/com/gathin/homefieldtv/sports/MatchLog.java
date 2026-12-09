package com.gathin.homefieldtv.sports;

import android.util.Log;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Why the board found the game it did on the channel playing, or none (Matching.gameOn): the channel's name, its guide's
 * programme, each game looked at and why it was not the one. Read with `adb logcat -s HFMatch`. Only names, titles and
 * times: never an address, a login or a key. Written again when what it says changes, else every five minutes.
 */
public final class MatchLog {
    private MatchLog() {}

    public static final String TAG = "HFMatch";
    static final long AGAIN_MS = 5 * 60_000L;
    private static final int KEEP = 32;

    /** Per channel: what was written last, and when. */
    private static final Map<String, Object[]> LAST = new LinkedHashMap<String, Object[]>(16, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Object[]> e) {
            return size() > KEEP;
        }
    };

    /** Tests: the last report made, written or not. */
    static volatile String last = "";

    /**
     * The report for a channel (its first line with the time; the rest, the steps), written when the steps say
     * something new, or five minutes on.
     */
    static void note(String channelKey, String head, String steps, long now) {
        last = head + "\n" + steps;
        String key = channelKey == null ? "" : channelKey;
        synchronized (LAST) {
            Object[] was = LAST.get(key);
            if (was != null && steps.equals(was[0]) && now - (Long) was[1] < AGAIN_MS) return;
            LAST.put(key, new Object[]{steps, now});
        }
        Log.i(TAG, head);
        for (String line : steps.split("\n")) if (!line.isEmpty()) Log.i(TAG, line);
    }

    /** Tests: nothing written yet. */
    static void forget() {
        synchronized (LAST) {
            LAST.clear();
        }
        last = "";
    }
}
