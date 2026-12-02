package com.gathin.tvhomephone.live;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Stable ids for a list's rows (RecyclerView.setHasStableIds), so a list put in again (the guide's channels as the guide
 * is read, a search as it is typed) keeps each row's view where its item stays and only binds it again: one id per key,
 * the same across lists; a row with no key, or a key that comes twice in one list, gets one by its place (negative,
 * never a key's). Main thread.
 */
final class RowIds {
    private final Map<String, Long> ids = new HashMap<>();
    private long next = 1;
    private long[] now = new long[0];

    /** The ids for a list's keys, in order (null: a row with none). */
    void set(List<String> keys) {
        long[] out = new long[keys.size()];
        Set<String> seen = new HashSet<>(keys.size() * 2);
        for (int i = 0; i < out.length; i++) {
            String k = keys.get(i);
            if (k == null || !seen.add(k)) {
                out[i] = -(i + 1L);
                continue;
            }
            Long id = ids.get(k);
            if (id == null) ids.put(k, id = next++);
            out[i] = id;
        }
        now = out;
    }

    /** The row's id at a place in the list last set (by its place past the end). */
    long at(int position) {
        return position >= 0 && position < now.length ? now[position] : -(position + 1L);
    }
}
