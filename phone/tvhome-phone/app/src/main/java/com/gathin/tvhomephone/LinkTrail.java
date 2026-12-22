package com.gathin.tvhomephone;

import java.util.ArrayList;
import java.util.List;

/**
 * The sections links were followed from (the family: "if I click on a link from the home section and it takes me to
 * another section, I should be able to click back and it will take me back to the home section ... the same logic for
 * every section where you click a link that takes you to another section"). A link on one tab's page that opens another
 * tab leaves the tab it was on here; Back goes to the last of them. A tab tapped on the bar is the family's own choice
 * of section: nothing is left to go back along. Pure, for the tests (MainActivity holds one).
 */
final class LinkTrail {
    /** No more than this many steps are kept (a link back and forth would otherwise grow it for ever). */
    static final int MAX = 8;
    private final List<Integer> from = new ArrayList<>();

    /** A link on the tab showing opened another: Back from there is the tab it was on. */
    void followed(int shown, int to) {
        if (shown == 0 || to == 0 || shown == to) return;
        // A link straight back to where the last one came from: that step is undone, not added to.
        if (!from.isEmpty() && from.get(from.size() - 1) == to) {
            from.remove(from.size() - 1);
            return;
        }
        from.add(shown);
        if (from.size() > MAX) from.remove(0);
    }

    /** Back: the tab the last link was followed from, taken off the trail (0: none, Back is Android's own). */
    int back() {
        return from.isEmpty() ? 0 : from.remove(from.size() - 1);
    }

    /** Whether Back has a tab to go to. */
    boolean any() {
        return !from.isEmpty();
    }

    /** A tab chosen on the bar (or the app opened somewhere by a notification): no link to go back along. */
    void clear() {
        from.clear();
    }

    /** Kept while the screen is made again (turned on its side). */
    int[] save() {
        int[] out = new int[from.size()];
        for (int i = 0; i < out.length; i++) out[i] = from.get(i);
        return out;
    }

    void restore(int[] kept) {
        from.clear();
        if (kept == null) return;
        for (int id : kept) if (id != 0 && from.size() < MAX) from.add(id);
    }
}
