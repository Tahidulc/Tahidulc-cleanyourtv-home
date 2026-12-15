package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.view.KeyEvent;

import java.util.ArrayDeque;
import java.util.function.IntConsumer;

/**
 * Tests: the remote walked through the scoreboard menu (BoardMenu) to a setting, with the keys a person presses: Back to
 * the home page, the arrows across the cards and tiles (never Left or Right on a card that is a choice: they change it),
 * OK into a tile's page or a size's editor, Up and Down along its rows.
 */
final class MenuWalk {
    private MenuWalk() {}

    /** The remote on line (a setting, or TILE + a page for a tile), pressed there with press. */
    static void to(BoardMenu m, int line, IntConsumer press) {
        assertTrue("the menu is up", m.open);
        int page = BoardMenu.pageOf(line);
        boolean inEditor = page == BoardMenu.P_BOARD_SIZE || page == BoardMenu.P_LOGO_SIZE;
        // already on the page: along its rows
        if (page != BoardMenu.HOME && m.page == page) {
            along(m, line, press);
            return;
        }
        while (m.page != BoardMenu.HOME) press.accept(KeyEvent.KEYCODE_BACK);
        int target = page == BoardMenu.HOME ? line : inEditor ? BoardMenu.backTo(page) : BoardMenu.TILE + page;
        across(m, target, press);
        if (page != BoardMenu.HOME) {
            press.accept(KeyEvent.KEYCODE_DPAD_CENTER);
            assertEquals(page, m.page);
            along(m, line, press);
        }
        assertEquals(line, m.at);
    }

    private static void along(BoardMenu m, int line, IntConsumer press) {
        int[] rows = BoardMenu.PAGES[m.page];
        int want = -1;
        for (int i = 0; i < rows.length; i++) if (rows[i] == line) want = i;
        for (int guard = 0; m.at != line && guard < 40; guard++) {
            int now = -1;
            for (int i = 0; i < rows.length; i++) if (rows[i] == m.at) now = i;
            press.accept(now < want ? KeyEvent.KEYCODE_DPAD_DOWN : KeyEvent.KEYCODE_DPAD_UP);
        }
        assertEquals(line, m.at);
    }

    /** Pure: the arrows from one place on the home page to another, Left and Right never pressed on a choice card. */
    static int[] path(int fromAt, int toAt) {
        int n = BoardMenu.QUICK.length + BoardMenu.TILES, start = BoardMenu.homeIndex(fromAt), goal = BoardMenu.homeIndex(toAt);
        int[] prev = new int[n], how = new int[n];
        java.util.Arrays.fill(prev, -2);
        prev[start] = -1;
        ArrayDeque<Integer> q = new ArrayDeque<>();
        q.add(start);
        int[] keys = {KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT};
        while (!q.isEmpty()) {
            int i = q.poll();
            if (i == goal) break;
            for (int k : keys) {
                boolean side = k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT;
                if (side && BoardMenu.stepsOnHome(BoardMenu.homeAt(i))) continue;
                int j = BoardMenu.homeIndex(BoardMenu.gridMove(BoardMenu.homeAt(i), k));
                if (prev[j] != -2) continue;
                prev[j] = i;
                how[j] = k;
                q.add(j);
            }
        }
        int len = 0;
        for (int i = goal; prev[i] >= 0; i = prev[i]) len++;
        int[] out = new int[len];
        for (int i = goal, k = len - 1; prev[i] >= 0; i = prev[i], k--) out[k] = how[i];
        return out;
    }

    private static void across(BoardMenu m, int target, IntConsumer press) {
        for (int k : path(m.at, target)) press.accept(k);
        assertEquals(target, m.at);
    }
}
