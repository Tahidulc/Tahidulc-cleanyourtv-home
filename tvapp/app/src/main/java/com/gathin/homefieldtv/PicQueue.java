package com.gathin.homefieldtv;

import java.util.ArrayDeque;

/**
 * The programme pictures' look-ups waiting, in the order they are done (ProgrammePictures' few threads take them):
 * first what a screen asked for, the newest first (what is on screen now before what the remote went past); then,
 * unless paused (a stream starting, the remote moving fast), the warm-up (the programmes about to be shown: the channels
 * in view, the next hours, the favourites and the recent channels), in the order they were added; then the checks of the
 * pictures shown before they were checked (PicFinder.vet). The warm-up and the checks keep at most WARM_MAX and
 * CHECK_MAX (the oldest let go: asked for again when wanted). Pure; its users lock it and wait on it.
 */
final class PicQueue {
    static final int WARM_MAX = 400, CHECK_MAX = 200;

    private final ArrayDeque<Runnable> asked = new ArrayDeque<>(), warm = new ArrayDeque<>(), checks = new ArrayDeque<>();

    /** A look-up a screen asked for: done first, before those asked before it. */
    void ask(Runnable r) {
        asked.addFirst(r);
    }

    /** A look-up ahead of being asked for; the one let go to keep within WARM_MAX (null for none). */
    Runnable warm(Runnable r) {
        warm.addLast(r);
        return warm.size() > WARM_MAX ? warm.removeFirst() : null;
    }

    /** A picture shown before it was checked, to check; the one let go to keep within CHECK_MAX (null for none). */
    Runnable check(Runnable r) {
        checks.addLast(r);
        return checks.size() > CHECK_MAX ? checks.removeFirst() : null;
    }

    /** The next to do: what was asked for (the newest), else (not paused) the warm-up's oldest, then a check; null for none. */
    Runnable next(boolean paused) {
        if (!asked.isEmpty()) return asked.removeFirst();
        if (paused) return null;
        if (!warm.isEmpty()) return warm.removeFirst();
        return checks.pollFirst();
    }

    /** Whether something waits only for the pause to end. */
    boolean waitingForPause() {
        return asked.isEmpty() && (!warm.isEmpty() || !checks.isEmpty());
    }

    int size() {
        return asked.size() + warm.size() + checks.size();
    }

    /** Everything waiting let go (Android short of memory). */
    void clear() {
        warm.clear();
        checks.clear();
    }
}
