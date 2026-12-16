package com.gathin.homefieldtv.breaks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * A break's running order (BreakPlan), as BreakProgramme drives it: a sting, short highlights (75 s at most in the first
 * block), a sting, the stats with their proper time, then highlights and stats in turn, and the hand-back ending just as
 * the programme returns when that is known; with the return not known, each block its own time and the programme ended
 * by the channel's own signs (or the caps); Back stops it; clips that fail leave their time to the stats.
 */
public class BreakPlanTest {
    private static final long S = 1_000L, T = 1_800_000_000_000L;
    /** The whole stats set before kick-off (the approved mock-up's eleven pages). */
    private static final long STATS = Promo.length(java.util.Arrays.asList(Promo.COVER, Promo.KEY_HOME, Promo.MANAGERS,
            Promo.KEY_AWAY, Promo.H2H, Promo.LAST_FIVE, Promo.PLAYERS, Promo.SEASON, Promo.FORM, Promo.WIN, Promo.END));

    /** One step as it played: its kind (what a sting led to), from and to (s after the break began). */
    private static final class Played {
        final int kind, lead;
        final double from, to;
        final boolean first;
        int clips;

        Played(BreakPlan.Step s, long now, long until) {
            kind = s.kind;
            lead = s.lead;
            first = s.first;
            from = (now - T) / 1000.0;
            to = (until - T) / 1000.0;
        }

        @Override public String toString() {
            return BreakPlan.name(kind) + (kind == BreakPlan.STING ? ">" + BreakPlan.name(lead) : "") + " " + from + "-" + to
                    + (kind == BreakPlan.CLIPS ? " (" + clips + " clips)" : "");
        }
    }

    /**
     * The programme played from start (ms after the break began): each clip plays its whole slot or, where fails says so,
     * fails after 3 s; the return learnt at knownAt (the look-ahead's warning) to be at backAt (both after T, -1 never).
     */
    private static List<Played> run(BreakPlan p, long start, boolean[] fails, long knownAt, long backAt) {
        List<Played> out = new ArrayList<>();
        long now = T + start;
        int clip = 0;
        boolean known = false;
        BreakPlan.Step s = p.start(now);
        for (int guard = 0; s.kind != BreakPlan.END && guard < 100; guard++) {
            long end = s.until;
            Played x = new Played(s, now, end);
            if (s.kind == BreakPlan.CLIPS) {
                long t = now;
                while (t < end) {
                    long slot = p.clipSlot(t);
                    if (slot <= 0 || clip >= fails.length) break;
                    if (p.gapFirst()) t += BreakPlan.GAP_MS;
                    if (fails[clip++]) {
                        p.clipFailed();
                        t += 3 * S;
                        continue;
                    }
                    p.clipPlayed();
                    x.clips++;
                    long stop = t + slot;
                    if (!known && knownAt > 0 && T + knownAt < stop) {
                        // the return learnt while this clip plays (BreakProgramme.backAt): the block fitted to it
                        known = true;
                        p.backAt(T + backAt);
                        long until = Math.min(p.handBackAt(), p.refit(Math.max(t, T + knownAt)));
                        end = Math.min(end, until);
                        stop = Math.min(stop, Math.max(until, T + knownAt));
                    }
                    t = stop;
                }
                // the block over early when its clips are (BreakProgramme.blockOver)
                end = Math.min(end, Math.max(t, now));
            } else if (!known && knownAt > 0 && end > T + knownAt) {
                // the return learnt during this step: it ends by the hand-back
                known = true;
                p.backAt(T + backAt);
                end = Math.min(end, Math.max(T + knownAt, p.handBackAt()));
            }
            Played y = new Played(s, now, end);
            y.clips = x.clips;
            out.add(y);
            now = end;
            s = p.next(s.kind, now);
        }
        return out;
    }

    private static Played find(List<Played> steps, int kind, int nth) {
        int n = 0;
        for (Played p : steps) if (p.kind == kind && n++ == nth) return p;
        return null;
    }

    private static double total(List<Played> steps, int kind) {
        double t = 0;
        for (Played p : steps) if (p.kind == kind) t += p.to - p.from;
        return t;
    }

    @Test public void theReturnKnownFromTheStart() {
        // the look-ahead timed the intro to end as the break began, and the return seen 150 s on
        BreakPlan p = new BreakPlan(T, 6, STATS, false);
        p.backAt(T + 150 * S);
        List<Played> steps = run(p, 0, new boolean[6], -1, -1);
        Played first = steps.get(0);
        assertEquals(BreakPlan.STING, first.kind);
        assertEquals(BreakPlan.CLIPS, first.lead);
        assertEquals(0.0, first.from, 0.01);
        assertEquals(2.4, first.to, 0.01);
        Played clips = find(steps, BreakPlan.CLIPS, 0);
        assertTrue(clips.first);
        // the first highlights: 75 s at most
        assertEquals(75.0, clips.to - clips.from, 0.01);
        assertEquals("two clips: 40 s, then what is left after the short sting", 2, clips.clips);
        // then a sting into the stats, which get the rest up to the hand-back: their proper time
        Played statsSting = steps.get(steps.indexOf(clips) + 1);
        assertEquals(BreakPlan.STING, statsSting.kind);
        assertEquals(BreakPlan.STATS, statsSting.lead);
        Played stats = find(steps, BreakPlan.STATS, 0);
        assertTrue(stats.first);
        assertTrue(stats.to - stats.from >= BreakPlan.MIN_STATS_MS / 1000.0);
        // the hand-back ends exactly as the programme returns
        Played back = steps.get(steps.size() - 1);
        assertEquals(BreakPlan.HAND_BACK, back.kind);
        assertEquals(150.0, back.to, 0.01);
        assertEquals(147.8, back.from, 0.01);
        assertEquals(BreakPlan.END, p.next(BreakPlan.HAND_BACK, T + 150 * S).kind);
    }

    @Test public void aShortBreakCutsTheHighlightsSoTheStatsKeepTheirTime() {
        // the break seen as it showed: the intro played over its first 10.5 s, the return known at 70 s
        BreakPlan p = new BreakPlan(T, 6, STATS, false);
        p.backAt(T + 70 * S);
        List<Played> steps = run(p, 10_500L, new boolean[6], -1, -1);
        Played clips = find(steps, BreakPlan.CLIPS, 0);
        Played stats = find(steps, BreakPlan.STATS, 0);
        assertTrue(clips.to - clips.from < 75.0);
        assertTrue(clips.to - clips.from >= BreakPlan.MIN_CLIPS_MS / 1000.0);
        assertEquals(BreakPlan.MIN_STATS_MS / 1000.0, stats.to - stats.from, 0.01);
        assertEquals(70.0, steps.get(steps.size() - 1).to, 0.01);
    }

    @Test public void tooShortForHighlightsTheStatsAlone() {
        BreakPlan p = new BreakPlan(T, 6, STATS, false);
        p.backAt(T + 40 * S);
        List<Played> steps = run(p, 0, new boolean[6], -1, -1);
        assertEquals(BreakPlan.STATS, steps.get(0).lead);
        assertEquals(0.0, total(steps, BreakPlan.CLIPS), 0.0);
        assertTrue(total(steps, BreakPlan.STATS) > 30.0);
        assertEquals(40.0, steps.get(steps.size() - 1).to, 0.01);
    }

    @Test public void nothingFitsTheChannelAsItIs() {
        BreakPlan p = new BreakPlan(T, 6, STATS, false);
        p.backAt(T + 3 * S);
        assertEquals(BreakPlan.END, p.start(T).kind);
        assertTrue(p.ended());
    }

    @Test public void theReturnNotKnownBlocksTakeTurnsUntilItIsSeen() {
        BreakPlan p = new BreakPlan(T, 8, STATS, false);
        // the return learnt (the look-ahead, a cue) 200 s in, to be at 220 s
        List<Played> steps = run(p, 0, new boolean[8], 200 * S, 220 * S);
        Played clips = find(steps, BreakPlan.CLIPS, 0);
        assertEquals(75.0, clips.to - clips.from, 0.01);
        Played stats = find(steps, BreakPlan.STATS, 0);
        // the whole set when it fits
        assertEquals(STATS / 1000.0, stats.to - stats.from, 0.01);
        // then more highlights (45 s at most), cut by the return learnt as they play, and the hand-back to it
        Played more = find(steps, BreakPlan.CLIPS, 1);
        assertFalse(more.first);
        assertTrue(more.to - more.from <= BreakPlan.MORE_CLIPS_MS / 1000.0 + 0.01);
        Played last = steps.get(steps.size() - 1);
        assertEquals(BreakPlan.HAND_BACK, last.kind);
        assertEquals(220.0, last.to, 0.01);
        // every step after the one before
        for (int i = 1; i < steps.size(); i++) assertEquals(steps.get(i - 1).to, steps.get(i).from, 0.01);
    }

    @Test public void theReturnLearntDuringTheFirstHighlightsLeavesTheStatsTheirTime() {
        BreakPlan p = new BreakPlan(T, 8, STATS, false);
        // known 30 s in: back at 75 s
        List<Played> steps = run(p, 0, new boolean[8], 30 * S, 75 * S);
        Played stats = find(steps, BreakPlan.STATS, 0);
        assertEquals(BreakPlan.MIN_STATS_MS / 1000.0, stats.to - stats.from, 0.01);
        assertEquals(75.0, steps.get(steps.size() - 1).to, 0.01);
    }

    @Test public void failingClipsLeaveTheirTimeToTheStats() {
        BreakPlan p = new BreakPlan(T, 3, STATS, false);
        p.backAt(T + 150 * S);
        List<Played> steps = run(p, 0, new boolean[]{true, true, true}, -1, -1);
        Played clips = find(steps, BreakPlan.CLIPS, 0);
        assertEquals(0, clips.clips);
        // three errors, 3 s each: the block over at once, the stats straight after their sting
        assertEquals(9.0, clips.to - clips.from, 0.01);
        Played stats = find(steps, BreakPlan.STATS, 0);
        assertEquals(clips.to + 2.4, stats.from, 0.01);
        assertEquals(STATS / 1000.0, stats.to - stats.from, 0.01);
        assertEquals(0, p.clipsLeft());
        // and no more highlights in this break
        assertEquals(1, steps.stream().filter(x -> x.kind == BreakPlan.CLIPS).count());
    }

    @Test public void oneClipFailingTheNextTakesItsPlace() {
        BreakPlan p = new BreakPlan(T, 4, STATS, false);
        p.backAt(T + 150 * S);
        List<Played> steps = run(p, 0, new boolean[]{true, false, false, false}, -1, -1);
        Played clips = find(steps, BreakPlan.CLIPS, 0);
        assertEquals(2, clips.clips);
        assertEquals(75.0, clips.to - clips.from, 0.01);
    }

    @Test public void noHighlightsWhereTheTvCantPlayTwoPictures() {
        // BreakIntros gives no clips when the TV can't decode YouTube's beside the live channel (IntroOverlay.budget)
        BreakPlan p = new BreakPlan(T, 0, STATS, false);
        p.backAt(T + 120 * S);
        List<Played> steps = run(p, 0, new boolean[0], -1, -1);
        assertEquals(BreakPlan.STATS, steps.get(0).lead);
        assertEquals(0.0, total(steps, BreakPlan.CLIPS), 0.0);
        assertEquals(120.0, steps.get(steps.size() - 1).to, 0.01);
    }

    @Test public void noStatsHighlightsAlone() {
        BreakPlan p = new BreakPlan(T, 8, 0, false);
        p.backAt(T + 150 * S);
        List<Played> steps = run(p, 0, new boolean[8], -1, -1);
        assertEquals(0.0, total(steps, BreakPlan.STATS), 0.0);
        assertTrue(total(steps, BreakPlan.CLIPS) > 100.0);
        assertEquals(150.0, steps.get(steps.size() - 1).to, 0.01);
    }

    @Test public void nothingToSeeTheReturnTwoMinutesAtMost() {
        BreakPlan p = new BreakPlan(T, 8, STATS, true);
        List<Played> steps = run(p, 10_500L, new boolean[8], -1, -1);
        assertEquals(BreakPlan.BLIND_MS / 1000.0, steps.get(steps.size() - 1).to, 0.01);
    }

    @Test public void neverLongerThanTheCap() {
        BreakPlan p = new BreakPlan(T, 8, STATS, false);
        List<Played> steps = run(p, 0, new boolean[8], -1, -1);
        assertEquals(BreakPlan.CAP_MS / 1000.0, steps.get(steps.size() - 1).to, 0.01);
        // a return beyond the cap is the cap
        BreakPlan q = new BreakPlan(T, 8, STATS, false);
        q.backAt(T + 9 * 60 * S);
        assertEquals(T + BreakPlan.CAP_MS, q.deadline());
    }

    @Test public void backStopsIt() {
        BreakPlan p = new BreakPlan(T, 8, STATS, false);
        BreakPlan.Step s = p.start(T);
        assertEquals(BreakPlan.STING, s.kind);
        s = p.next(BreakPlan.STING, T + 2_400L);
        assertEquals(BreakPlan.CLIPS, s.kind);
        // Back (or a key, or the programme seen back): nothing more
        p.stop();
        assertTrue(p.ended());
        assertEquals(BreakPlan.END, p.next(BreakPlan.CLIPS, T + 10 * S).kind);
        assertEquals(BreakPlan.END, p.next(BreakPlan.STING, T + 10 * S).kind);
    }

    @Test public void theStepsInWords() {
        assertEquals("a sting", BreakPlan.name(BreakPlan.STING));
        assertEquals("highlights", BreakPlan.name(BreakPlan.CLIPS));
        assertEquals("the stats", BreakPlan.name(BreakPlan.STATS));
        assertEquals("the hand-back", BreakPlan.name(BreakPlan.HAND_BACK));
        BreakPlan p = new BreakPlan(T, 2, STATS, false);
        assertTrue(p.any());
        assertFalse(new BreakPlan(T, 0, 0, false).any());
        assertEquals(BreakPlan.END, new BreakPlan(T, 0, 0, false).start(T).kind);
    }
}
