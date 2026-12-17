package com.gathin.tvhomephone.home;

import com.gathin.tvhomephone.live.Channel;
import com.gathin.tvhomephone.live.Guide;
import com.gathin.tvhomephone.live.Library;
import com.gathin.tvhomephone.live.Times;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The new Home's Live now row: one card a channel from the family's own playlists, its number, what is on now (with how
 * far in) and what is next, from the playlists' own guide. Their favourite channels first (Live TV's ★, in their own
 * order), then those watched lately, then the playlist's first channels that have something on now; at most MAX.
 */
final class LiveNow {
    static final int MAX = 12;

    final String key, channel, logo, group;
    final int number;
    /** Now's title ("" when the guide has nothing for the channel), its picture ("" for none), next's line ("" for none). */
    String now = "", picture = "", next = "";
    /** How far into now's programme, 0 to 1; -1 when not known. */
    float progress = -1;

    LiveNow(String key, String channel, String logo, int number, String group) {
        this.key = key;
        this.channel = channel == null ? "" : channel;
        this.logo = logo == null ? "" : logo;
        this.number = number;
        this.group = group == null ? Library.ALL : group;
    }

    /** The row from the playlists, at time now. Off the main thread (the guide's lookups). */
    static List<LiveNow> read(Library lib, long now) {
        List<LiveNow> out = new ArrayList<>();
        if (lib == null || !lib.ready()) return out;
        Set<String> once = new HashSet<>();
        add(out, once, lib, lib.list(Library.FAVOURITES, ""), Library.FAVOURITES, now, false);
        add(out, once, lib, lib.list(Library.RECENT, ""), Library.ALL, now, false);
        add(out, once, lib, lib.list(Library.ALL, ""), Library.ALL, now, true);
        return out;
    }

    private static void add(List<LiveNow> out, Set<String> once, Library lib, List<Channel> list, String group, long now, boolean onlyOn) {
        for (int i = 0; i < list.size() && out.size() < MAX; i++) {
            Channel ch = list.get(i);
            if (ch == null || !once.add(ch.key)) continue;
            Guide.Schedule s = lib.schedule(ch.key);
            int at = s == null ? -1 : s.at(now);
            // The playlist's first channels only when the guide says what's on (a hundred bare names say nothing).
            if (onlyOn && at < 0) continue;
            LiveNow l = new LiveNow(ch.key, ch.name, ch.logo, lib.number(ch), group);
            if (s != null) l.fill(s, at, now);
            out.add(l);
        }
    }

    /** Now and next from the channel's schedule (at: now's index, or -1). */
    void fill(Guide.Schedule s, int at, long time) {
        if (at >= 0) {
            now = s.title[at] == null ? "" : s.title[at];
            picture = s.pic(at);
            progress = progress(s.start[at], s.stop[at], time);
        }
        int n = at >= 0 && at + 1 < s.start.length && s.start[at + 1] >= s.stop[at] ? at + 1 : s.after(time);
        if (n >= 0 && n < s.title.length) next = nextLine(s.start[n], s.title[n], Times.h24());
    }

    /** Pure: how far through a programme from start to stop at now, 0 to 1 (-1 for a programme with no length). */
    static float progress(long start, long stop, long now) {
        if (stop <= start) return -1;
        return Math.max(0f, Math.min(1f, (now - start) / (float) (stop - start)));
    }

    /** Pure: "Next 21:45 Match of the Day" (or "Next 9.45pm …"); "" with no title. */
    static String nextLine(long start, String title, boolean h24) {
        if (title == null || title.trim().isEmpty()) return "";
        java.time.LocalTime t = java.time.Instant.ofEpochMilli(start).atZone(java.time.ZoneId.systemDefault()).toLocalTime();
        return "Next " + clock(t.getHour(), t.getMinute(), h24) + "  " + title.trim();
    }

    /** Pure: "21:45", or "9.45pm" as the app's 12-hour times are written. */
    static String clock(int hour, int minute, boolean h24) {
        int h = ((hour % 24) + 24) % 24;
        String mm = (minute < 10 ? "0" : "") + minute;
        if (h24) return (h < 10 ? "0" : "") + h + ":" + mm;
        int twelve = h % 12 == 0 ? 12 : h % 12;
        return twelve + "." + mm + (h < 12 ? "am" : "pm");
    }
}
