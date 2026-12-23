package com.gathin.broadcast;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/**
 * The order of the family's playlists, the pure parts Homefield TV and the phone app share. Two orders are kept apart.
 * The one the family arranged is how the playlists are listed everywhere (Settings, the guide's playlists, search):
 * the list is saved in it. The order they were added in (their ids' numbers: "p0", "p1"…) is the order they are read
 * and put together in, so moving a playlist changes no channel's number, no channel's backup and nothing that would
 * have to be read or made again.
 */
public final class PlaylistOrder {
    private PlaylistOrder() {}

    /** Pure: an id's number ("p3" is 3); Integer.MAX_VALUE for any other kind of id. */
    public static int number(String id) {
        if (id == null || id.length() < 2 || id.charAt(0) != 'p') return Integer.MAX_VALUE;
        try {
            return Integer.parseInt(id.substring(1));
        } catch (NumberFormatException e) {
            return Integer.MAX_VALUE;
        }
    }

    /** Pure: where each of n ids goes for the order they were added in: by number, the same number as they came. */
    public static int[] added(List<String> ids) {
        int n = ids.size();
        int[] at = new int[n];
        for (int i = 0; i < n; i++) at[i] = i;
        // A handful of playlists: an insertion sort, stable.
        for (int i = 1; i < n; i++) {
            int v = at[i], k = i - 1;
            while (k >= 0 && number(ids.get(at[k])) > number(ids.get(v))) {
                at[k + 1] = at[k];
                k--;
            }
            at[k + 1] = v;
        }
        return at;
    }

    /** Pure: the list with the one at from put at to (to kept within the list); the list as it was for a from outside it. */
    public static <T> List<T> moved(List<T> list, int from, int to) {
        List<T> out = new ArrayList<>(list);
        if (from < 0 || from >= out.size()) return out;
        T item = out.remove(from);
        out.add(Math.max(0, Math.min(out.size(), to)), item);
        return out;
    }

    /**
     * Pure: a device's playlists (ids, in its own order) put in the family's order. keys: each id's name among the
     * family (its sync key); want: the family's order, by those names. The playlists the family's order names take its
     * order, in the places they had between them; any it doesn't name (one only this device has) stay where they are.
     */
    public static List<String> arranged(List<String> ids, Map<String, String> keys, List<String> want) {
        List<String> named = new ArrayList<>();
        for (String id : ids) if (want.contains(keys.get(id))) named.add(id);
        // By their place in the family's order; two with one name (the same playlist added twice) as they were.
        List<String> sorted = new ArrayList<>(named);
        for (int i = 1; i < sorted.size(); i++) {
            String v = sorted.get(i);
            int k = i - 1;
            while (k >= 0 && want.indexOf(keys.get(sorted.get(k))) > want.indexOf(keys.get(v))) {
                sorted.set(k + 1, sorted.get(k));
                k--;
            }
            sorted.set(k + 1, v);
        }
        List<String> out = new ArrayList<>(ids.size());
        int next = 0;
        for (String id : ids) out.add(want.contains(keys.get(id)) ? sorted.get(next++) : id);
        return out;
    }

    /** Pure: whether two lists hold the very same ids, each once, in whatever order: an order is only ever taken of these. */
    public static boolean same(List<String> a, List<String> b) {
        return a != null && b != null && a.size() == b.size() && new HashSet<>(a).size() == a.size()
                && new HashSet<>(a).equals(new HashSet<>(b));
    }
}
