package com.gathin.tvhomephone.live;

import java.util.List;

/**
 * The Live TV tab as it was left: the category chosen last is opened again while the playlist still has it, and the
 * channel played last plays again (LiveTvFragment). Pure, for the tests.
 */
final class LastWatch {
    private LastWatch() { }

    /**
     * The guide's row to open on again: the one kept as the tab was left, while the playlist in use is still the one it
     * was in (another playlist's channel is no place in this one; nothing kept: the page chooses, the channel played last).
     */
    static String row(String keptKey, String keptPlaylist, String playlistNow) {
        if (keptKey == null || keptKey.isEmpty() || keptPlaylist == null) return null;
        return keptPlaylist.equals(playlistNow == null ? "" : playlistNow) ? keptKey : null;
    }

    /** Where a channel is in the rows shown (-1: not among them). */
    static int index(List<String> keys, String key) {
        if (keys == null || key == null) return -1;
        for (int i = 0; i < keys.size(); i++) if (key.equals(keys.get(i))) return i;
        return -1;
    }

    /** Whether a kept category can be opened again: one of the tab's own, or a group the playlist still has. */
    static boolean known(String group, List<String> playlistGroups) {
        // All is the empty name (Library.ALL), so only null is no category.
        if (group == null) return false;
        if (Library.FAVOURITES.equals(group) || Library.ALL.equals(group) || Library.RECENT.equals(group) || SportGuide.GROUP.equals(group)) return true;
        return playlistGroups != null && playlistGroups.contains(group);
    }
}
