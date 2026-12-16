package com.gathin.broadcast;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.SoundPool;
import android.os.SystemClock;
import android.util.Log;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * The scoreboard's own short sounds (broadcast/sfx/NAME.ogg in the shared bundle), played by the app itself, outside the
 * overlays' pages: the line-ups' tab swish as anything slides out beside the board (the scorer, the stats, the alerts),
 * the goal's sound over the board's goal animation, and the family's swish as a goal's new score comes out. Loaded once
 * and kept; played on the media stream, so the TV's or phone's volume sets them with the channel. The same sound is
 * never started twice within AGAIN_MS (the same moment asked for twice); one asked for while it loads plays once loaded.
 */
public final class Sfx {
    private Sfx() { }

    private static final String TAG = "Sfx";
    /** The line-ups' tab swish. */
    public static final String SWISH = "swish-tab";
    /**
     * The owner's own pop-up sounds (made at the swish's loudness), each a pair: as a pop-out comes in and as it goes out.
     * Rush (2.8 s in, its loudest about 1.1 s in; 0.85 s out) and Matchday (3.3 s in, its loudest about 0.8 s in; 0.87 s
     * out). Played in the swish's place, at its gain and pan, as the pop-up sound chosen has it (POP_SOUNDS).
     */
    public static final String RUSH_IN = "rush-in", RUSH_OUT = "rush-out";
    public static final String MATCHDAY_IN = "matchday-in", MATCHDAY_OUT = "matchday-out";
    /**
     * The pop-up sound chosen (a pop-out beside the board, a pop-up on screen, the line-ups, Coming up). Mixed, the
     * default: Rush for the detailed pop-ups that stay up to be read (the stats pages and panels, the half-time and
     * full-time stats, the line-ups, Coming up) and the tab swish for the quick ones (a goal, a card, a substitution, VAR,
     * the minutes added, any other short alert). Or one for all: Rush, Matchday, or Whoosh (the tab swish, as before).
     * Synced as board.pop.sound; the swish's own switch still mutes it.
     */
    public static final String POP_MIXED = "mixed", POP_RUSH = "rush", POP_MATCHDAY = "matchday", POP_WHOOSH = "whoosh";
    public static final String[] POP_SOUNDS = {POP_MIXED, POP_RUSH, POP_MATCHDAY, POP_WHOOSH};
    public static final String[] POP_SOUND_NAMES = {"Mixed", "Rush for all", "Matchday for all", "Whoosh for all"};
    /** The pop-up sound unless another is chosen. */
    public static final String POP_DEFAULT = POP_MIXED;
    public static final String SYNC_POP = "board.pop.sound", KEY_POP = "pop_sound";
    /** Every pop-up sound there is. */
    public static final String[] POPS = {SWISH, RUSH_IN, RUSH_OUT, MATCHDAY_IN, MATCHDAY_OUT};

    private static int popIndex(String setting) {
        for (int i = 0; i < POP_SOUNDS.length; i++) if (POP_SOUNDS[i].equals(setting)) return i;
        return 0;
    }

    /** Pure: a pop-up sound setting as one known (Mixed for none or one not known). */
    public static String popSetting(String setting) {
        return POP_SOUNDS[popIndex(setting)];
    }

    /**
     * Pure: the sound a pop-out plays as it comes in (in) or goes out, for the pop-up sound setting: detailed, a pop-up
     * that stays up to be read (stats, line-ups, Coming up); else a quick one (a goal, a card, an alert).
     */
    public static String popSound(String setting, boolean detailed, boolean in) {
        switch (popSetting(setting)) {
            case POP_WHOOSH: return SWISH;
            case POP_MATCHDAY: return in ? MATCHDAY_IN : MATCHDAY_OUT;
            case POP_RUSH: return in ? RUSH_IN : RUSH_OUT;
            default: return detailed ? (in ? RUSH_IN : RUSH_OUT) : SWISH;
        }
    }

    /** Pure: the sounds a setting can play, to warm ahead of their first moment. */
    public static String[] popWarm(String setting) {
        switch (popSetting(setting)) {
            case POP_WHOOSH: return new String[]{SWISH};
            case POP_MATCHDAY: return new String[]{SWISH, MATCHDAY_IN, MATCHDAY_OUT};
            default: return new String[]{SWISH, RUSH_IN, RUSH_OUT};
        }
    }

    /** Pure: the pop-up sound setting's name as offered. */
    public static String popWords(String setting) {
        return POP_SOUND_NAMES[popIndex(setting)];
    }

    /** Pure: the pop-up sound setting step (1 or -1) away, round. */
    public static String nextPop(String setting, int step) {
        return POP_SOUNDS[Math.floorMod(popIndex(setting) + step, POP_SOUNDS.length)];
    }

    /** The family's own swish (a stock sound they picked), as a goal's new score comes out from under its band. */
    public static final String SCORE = "score-swish";
    /** Its loudest moment, in ms from its start: put on the new score's pop. */
    public static final long SCORE_PEAK_MS = 500;
    /**
     * The Tiles board's swish as it pops in and as it pops out: the family's own swoosh (goal-swoosh), cut to 1 s from its
     * 0.2 s for the coming in (its loudest moment 0.45 s in, as the tiles slide apart and the panel opens) and its swell
     * reversed to 0.6 s for the going out. Played softly (QUIET), behind the swish's switch.
     */
    public static final String TILES_IN = "tiles-in", TILES_OUT = "tiles-out";
    /** Its loudest moment, in ms from its start. */
    public static final long TILES_IN_PEAK_MS = 450;
    /**
     * The Scoreboard Lab moments' own sounds (overlays/tools/lab_synth.py, made from maths, nobody's audio): the net
     * shivering after a goal, the scorer's crest bursting, the score rolling up like an odometer, the new digit
     * flipping in, the red card swinging up, VAR checking, and a substitution's two players crossing over.
     */
    public static final String NET = "lab-net", BURST = "lab-burst", ROLL = "lab-roll", FLIP = "lab-flip", CARD = "lab-card",
            VAR = "lab-var", SWAP = "lab-swap";
    /** Every Lab sound at once, to warm them ahead of their first moment. */
    public static final String[] LAB = {NET, BURST, ROLL, FLIP, CARD, VAR, SWAP};
    /**
     * How loud the Lab's sounds are played: under the tab swish (0.7), and each is made a few dB quieter than it too, so
     * they sit under the commentary and never get in the way.
     */
    public static final float QUIET = 0.6f;
    /**
     * The goal sounds over the board's goal animation (goal-KEY.ogg), and their names, in the order offered. "swoosh" is
     * the family's own pick (a stock swoosh they supplied), cut so its loudest moment lands as the GOAL band does; the
     * last six (tools/reveal_goal_synth.py) are timed to the new goal animations' stages (GoalReveal: the sweep, the
     * crest's turn, the motif, GOAL!'s burst, the sweep off), the rest (tools/goal_synth.py) to the GOAL band's.
     */
    public static final String[] GOALS = {"off", "swoosh", "roar", "hit", "horn", "swish", "drums", "stab", "boom", "rumble", "sting",
            "ting", "brass", "crowd", "riser", "bells", "thunder"};
    public static final String[] GOAL_NAMES = {"Off", "Your swoosh", "Stadium roar", "Broadcast hit", "Goal horn", "Swish and chime",
            "Drum hit", "Synth stab", "Broadcast boom", "Swipe and rumble", "Score sting", "Whoosh and ting", "Brass swell",
            "Crowd rise", "Riser and drop", "Bells", "Thunder and sparkle"};
    /** The goal sounds made for the new goal animations (GoalReveal), timed to their stages. */
    public static final String[] REVEAL_GOALS = {"ting", "brass", "crowd", "riser", "bells", "thunder"};
    /** The goal sound unless another is chosen: the family's swoosh. */
    public static final String GOAL_DEFAULT = "swoosh";
    /**
     * Every scoreboard sound's level under the programme (the family: "too loud over the commentary"): 0.4, about -8 dB,
     * for an app that sets level to it (Homefield TV). The sounds never ask for audio focus, so the programme is never
     * ducked under them: they sit under it.
     */
    public static final float UNDER_PROGRAMME = 0.4f;
    /** What every sound here and in the pop-ups' pages (BroadcastView) is scaled by: 1 as made, or UNDER_PROGRAMME. */
    public static volatile float level = 1f;
    /** Its loudest moment, in ms from its start (it starts with the goal): the GOAL band landing across the board. */
    public static final long SWOOSH_PEAK_MS = 650;

    /** Pure: the goal sound after this one (off, then each in turn). */
    public static String nextGoal(String key) {
        for (int i = 0; i < GOALS.length; i++) if (GOALS[i].equals(key)) return GOALS[(i + 1) % GOALS.length];
        return GOALS[0];
    }

    /** Pure: the goal sound before this one (round from off to the last). */
    public static String previousGoal(String key) {
        for (int i = 0; i < GOALS.length; i++) if (GOALS[i].equals(key)) return GOALS[(i - 1 + GOALS.length) % GOALS.length];
        return GOALS[0];
    }

    /** Pure: a goal sound's name as offered ("Off" for none or one not known). */
    public static String goalName(String key) {
        for (int i = 0; i < GOALS.length; i++) if (GOALS[i].equals(key)) return GOAL_NAMES[i];
        return GOAL_NAMES[0];
    }

    /** The goal sound key over the board's goal animation now ("off": none). */
    public static void goal(Context c, String key) {
        if (key == null || "off".equals(key)) return;
        play(c, "goal-" + key, 0f, 0.9f);
    }

    private static SoundPool pool;
    private static final Map<String, Integer> ids = new HashMap<>();
    private static final Set<Integer> loaded = new HashSet<>();
    private static final Map<String, Long> lastAt = new HashMap<>();
    /** A sound asked for while it still loads: played as soon as it has (if still within PENDING_MS), never lost. */
    private static final Map<Integer, float[]> pending = new HashMap<>();
    private static final Map<Integer, Long> pendingAt = new HashMap<>();
    static final long PENDING_MS = 1500, AGAIN_MS = 120;

    /** These loaded now, ahead of their first moment (a sound played while it still loads is lost). Main thread. */
    public static synchronized void warm(Context c, String... names) {
        if (pool == null) {
            pool = new SoundPool.Builder().setMaxStreams(3).setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build();
            pool.setOnLoadCompleteListener((p, id, status) -> {
                synchronized (Sfx.class) {
                    if (status == 0) loaded.add(id);
                    float[] v = pending.remove(id);
                    Long at = pendingAt.remove(id);
                    if (status == 0 && v != null && at != null && SystemClock.uptimeMillis() - at <= PENDING_MS) {
                        p.play(id, v[0], v[1], 1, 0, 1f);
                    }
                }
            });
            // every pop-up sound ready from the start, whichever is chosen later: none lost to its first load
            String[] all = new String[POPS.length + 1];
            System.arraycopy(POPS, 0, all, 0, POPS.length);
            all[POPS.length] = SCORE;
            names = concat(all, names);
        }
        for (String n : names) {
            if (n == null || n.isEmpty() || ids.containsKey(n)) continue;
            try (AssetFileDescriptor fd = c.getApplicationContext().getAssets().openFd("broadcast/sfx/" + n + ".ogg")) {
                ids.put(n, pool.load(fd, 1));
            } catch (Exception e) {
                ids.put(n, -1);
                Log.w(TAG, "no " + n + ": " + e);
            }
        }
    }

    /** name now, pan -1 (left) to 1 (right), gain 0 to 1. Returns whether it played (false the first time it is asked for). */
    public static synchronized boolean play(Context c, String name, float pan, float gain) {
        warm(c, name);
        Integer id = ids.get(name);
        if (id == null || id < 0) return false;
        long now = SystemClock.uptimeMillis();
        Long was = lastAt.get(name);
        // only the very same sound twice at once is let go (one moment asked for twice), never the next pop-up's
        if (was != null && now - was < AGAIN_MS) return false;
        lastAt.put(name, now);
        float p = Math.max(-1f, Math.min(1f, pan)), g = Math.max(0f, Math.min(1f, gain)) * level;
        float[] v = {g * Math.min(1f, 1f - p), g * Math.min(1f, 1f + p)};
        if (!loaded.contains(id)) {
            // still loading: played the moment it is ready
            pending.put(id, v);
            pendingAt.put(id, now);
            return true;
        }
        pool.play(id, v[0], v[1], 1, 0, 1f);
        return true;
    }

    private static String[] concat(String[] a, String[] b) {
        String[] out = new String[a.length + (b == null ? 0 : b.length)];
        System.arraycopy(a, 0, out, 0, a.length);
        if (b != null) System.arraycopy(b, 0, out, a.length, b.length);
        return out;
    }
}
