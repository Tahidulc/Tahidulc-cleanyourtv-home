package com.gathin.tvhomephone.captions;

import java.util.ArrayList;
import java.util.List;

/**
 * The recogniser's words made into the lines on screen. It tells what is being said again and again as it hears more
 * (the words so far, the last of them still changing), then that it was said. Here each word gets its place and its
 * time once: words already on screen stay as they are (a finished sentence never shows its words a second time; only
 * the newest piece, still the last thing on screen, is put right as the recogniser changes its mind), and the words
 * not yet shown are laid out afresh each time, in lines that break where they read best (CaptionLines), one speaker to
 * a line with a dash where the speaker changes, a new piece after every pause, each piece due when its first word is
 * heard. With the sound read ahead of the picture those times are still to come and whole lines come on with their
 * first word; with the words running late each comes on as soon as it is known. Numbers are written in figures and
 * sentences ended at the pauses where the recogniser gives neither (CaptionText). Pure Java; the main thread.
 */
public final class CaptionFlow {
    /** What the flow asks of whoever runs it. */
    public interface Host {
        /** When the sound at this place (ms of the sound given to the recogniser) is heard, on the timeline's clock. */
        long due(long posMs);

        /** Who is talking at that place (0, 1, 2…; -1: not known), and which stretch of speech it is in (-1: none). */
        int speakerAt(long posMs);

        long stretchAt(long posMs);

        /** How many letters fit on a line. */
        int lineChars();

        /** Whether speakers are told apart (their colours, the dashes). */
        boolean colours();

        /** How long after a word is said the recogniser gives it (ms), for words it gives no times for. */
        long lagMs();
    }

    /** A pause this long inside a line and the words after it come on at their own time. */
    static final long PIECE_GAP_MS = 700;
    /** A pause this long in what the offline model hears is the end of a sentence, when it reads as one. */
    static final long SENTENCE_GAP_MS = 650;
    /** A piece stays this long after its last word is said, within these bounds. */
    static final long TAIL_MS = 2_000, HOLD_LEAST_MS = 2_200, HOLD_MOST_MS = 7_000;

    private static final class Word {
        String raw, text;
        long start, end;
        int speaker;
        long stretch = -1;
        /** From the offline model (no punctuation of its own); the last of something finished; a sentence ends here. */
        boolean plain, last, stop;
    }

    private static final class Made {
        final CaptionTimeline.Piece piece;
        int count;
        boolean lineEnd;
        final boolean dash;
        long stretch;

        Made(CaptionTimeline.Piece piece, boolean dash) {
            this.piece = piece;
            this.dash = dash;
        }
    }

    private final CaptionTimeline timeline;
    private final Host host;
    /** Words of what was finished that aren't settled on screen yet; and of what is being said now. */
    private final ArrayList<Word> kept = new ArrayList<>(), cur = new ArrayList<>();
    /** The pieces made for them, in order. */
    private final ArrayList<Made> made = new ArrayList<>();
    /** Of what is being said now: how many words are settled on screen, and when the last of those began. */
    private int curFrozen;
    private long curFrozenStart = Long.MIN_VALUE;
    /** Times guessed for the words of what is being said, where the recogniser gives none. */
    private final ArrayList<Long> guessed = new ArrayList<>();
    /** The words of the sentence so far that are settled (for the mark at its end). */
    private final ArrayList<String> sentence = new ArrayList<>();
    /** The newest settled line: its letters, whether it was cut for want of room, its last piece and its speaker. */
    private int lineLen;
    private boolean lineFull;
    private CaptionTimeline.Piece lineLast;
    private int lineSpeaker = -1;
    private boolean upNext = true;
    /** The stretch of speech last shown and the speaker it was shown as (it keeps that one to its end). */
    private long shownStretch = -1;
    private int shownSpeaker = -1;
    private long lastEnd = -1;

    public CaptionFlow(CaptionTimeline timeline, Host host) {
        this.timeline = timeline;
        this.host = host;
    }

    /**
     * What is being said, as far as it goes: the words, with when each begins and ends when the recogniser knows (ms
     * of the sound given; null when it doesn't), and how much sound it had heard when it said so.
     */
    public void partial(String text, long[] starts, long[] ends, long heardMs, boolean plain) {
        take(text, starts, ends, heardMs, plain, false);
    }

    /** What was said, finished ("" or only noise: nothing worth keeping, and what wasn't shown of it goes). */
    public void line(String text, long[] starts, long[] ends, long heardMs, boolean plain) {
        take(text, starts, ends, heardMs, plain, true);
    }

    /** Everything forgotten (another channel, a jump): the caller clears the timeline. */
    public void clear() {
        kept.clear();
        cur.clear();
        made.clear();
        guessed.clear();
        sentence.clear();
        curFrozen = 0;
        curFrozenStart = Long.MIN_VALUE;
        lineLen = 0;
        lineFull = false;
        lineLast = null;
        lineSpeaker = -1;
        upNext = true;
        shownStretch = -1;
        shownSpeaker = -1;
        lastEnd = -1;
    }

    /** When the last finished words ended (ms of the sound given; -1: none yet). */
    public long lastEnd() {
        return lastEnd;
    }

    private void take(String text, long[] starts, long[] ends, long heard, boolean plain, boolean fin) {
        reap();
        String t = CaptionText.tidy(text);
        String[] w = t.isEmpty() ? new String[0] : t.split(" ");
        // Times that don't go with the words one for one are no use.
        if (starts != null && starts.length != w.length) starts = null;
        if (starts == null || ends != null && ends.length != w.length) ends = null;
        cur.clear();
        if (CaptionText.worthShowing(t)) build(w, starts, ends, heard, plain);
        if (fin && !cur.isEmpty()) cur.get(cur.size() - 1).last = true;
        layout();
        if (!fin) return;
        if (!cur.isEmpty()) {
            Word last = cur.get(cur.size() - 1);
            lastEnd = last.end >= 0 ? last.end : last.start + sayMs(last.raw);
        }
        kept.addAll(cur);
        cur.clear();
        curFrozen = 0;
        curFrozenStart = Long.MIN_VALUE;
        guessed.clear();
    }

    /** How long a word takes to say, about (ms). */
    static long sayMs(String word) {
        return Math.max(160, Math.min(650, 60 + 70L * word.length()));
    }

    private static long gap(Word a, Word b) {
        return a.end >= 0 ? b.start - a.end : b.start - a.start - sayMs(a.raw);
    }

    /** The words of what is being said now, each with its time, less those already settled on screen. */
    private void build(String[] w, long[] starts, long[] ends, long heard, boolean plain) {
        String[] words = w;
        int[] from = null, to = null;
        if (plain) {
            CaptionText.Figures f = CaptionText.figures(w);
            words = f.words;
            from = f.from;
            to = f.to;
        }
        int n = words.length;
        long[] s = new long[n], e = new long[n];
        if (starts != null) {
            for (int k = 0; k < n; k++) {
                s[k] = starts[from == null ? k : from[k]];
                e[k] = ends == null ? -1 : ends[to == null ? k : to[k]];
            }
        } else {
            // No times from the recogniser: a word new in this answer was said just before the sound it had heard, less
            // its lag; several new at once are laid back from there, each as long as it takes to say.
            while (guessed.size() > n) guessed.remove(guessed.size() - 1);
            int known = guessed.size();
            if (known < n) {
                long at = heard - host.lagMs();
                long[] back = new long[n - known];
                for (int k = n - 1; k >= known; k--) {
                    at -= sayMs(words[k]);
                    back[k - known] = at;
                }
                long floor = known > 0 ? guessed.get(known - 1) + 120 : lastEnd;
                for (int k = known; k < n; k++) {
                    long v = Math.max(back[k - known], floor);
                    guessed.add(v);
                    floor = v + 120;
                }
            }
            for (int k = 0; k < n; k++) {
                s[k] = guessed.get(k);
                e[k] = -1;
            }
        }
        int skip = 0;
        if (curFrozen > 0 && starts != null) {
            while (skip < n && s[skip] <= curFrozenStart + 20) skip++;
        } else if (curFrozen > 0) {
            skip = Math.min(curFrozen, n);
        }
        for (int k = skip; k < n; k++) {
            if (words[k].isEmpty()) continue;
            Word x = new Word();
            x.raw = words[k];
            x.start = s[k];
            x.end = e[k];
            x.plain = plain;
            cur.add(x);
        }
    }

    /** The pieces that have come on and are no longer the last thing on screen are settled: their words are done with. */
    private void reap() {
        while (!made.isEmpty()) {
            Made m = made.get(0);
            if (!m.piece.shown()) return;
            // The last words, still the newest on screen: they may yet change.
            if (made.size() == 1 && timeline.newest(m.piece)) return;
            settle(m);
            made.remove(0);
        }
    }

    private void settle(Made m) {
        for (int c = m.count; c > 0; c--) {
            Word w;
            if (!kept.isEmpty()) {
                w = kept.remove(0);
            } else if (!cur.isEmpty()) {
                w = cur.remove(0);
                curFrozen++;
                curFrozenStart = w.start;
            } else {
                break;
            }
            if (w.stop || w.last) sentence.clear();
            else if (sentence.size() < 16) sentence.add(w.raw);
            upNext = w.stop || w.last;
        }
        CaptionTimeline.Piece p = m.piece;
        int len = p.text().length();
        if (p.startedLine()) lineLen = len;
        else lineLen += (len > 0 ? 1 : 0) + len;
        lineFull = m.lineEnd;
        lineLast = p;
        lineSpeaker = p.speaker();
        shownStretch = m.stretch;
        shownSpeaker = p.speaker();
    }

    /** Who says each word, its capital, and the mark at a sentence's end. */
    private void dress(List<Word> all) {
        boolean up = upNext, colours = host.colours();
        ArrayList<String> said = new ArrayList<>(sentence);
        int who = Math.max(0, lineSpeaker);
        for (int i = 0; i < all.size(); i++) {
            Word w = all.get(i);
            if (colours) {
                long stretch = host.stretchAt(w.start);
                int sp = host.speakerAt(w.start);
                // A stretch of speech keeps the speaker it was first shown as, whatever is made of it later.
                if (stretch >= 0 && stretch == shownStretch && shownSpeaker >= 0) sp = shownSpeaker;
                if (sp >= 0) who = sp;
                w.stretch = stretch;
            }
            w.speaker = colours ? who : 0;
            String t = w.raw;
            if (up || CaptionText.named(t)) t = CaptionText.sentence(t);
            said.add(w.raw);
            Word next = i + 1 < all.size() ? all.get(i + 1) : null;
            boolean pause = w.plain && !w.last && next != null && gap(w, next) >= SENTENCE_GAP_MS;
            w.stop = false;
            if (w.last || pause) {
                String mark = CaptionText.ending(said.toArray(new String[0]));
                t += mark;
                w.stop = !mark.isEmpty();
            }
            char end = t.charAt(t.length() - 1);
            boolean ended = end == '.' || end == '?' || end == '!';
            if (ended || w.last) said.clear();
            // What was finished is followed by a new start, marked or not.
            up = ended || w.last;
            w.stop |= ended;
            w.text = t;
        }
    }

    private long hold(List<Word> all, int a, int b, int letters) {
        Word first = all.get(a), last = all.get(b - 1);
        long span = (last.end >= 0 ? last.end : last.start + sayMs(last.raw)) - first.start;
        return Math.max(HOLD_LEAST_MS, Math.min(HOLD_MOST_MS, Math.max(span + TAIL_MS, CaptionLines.holdMs(letters))));
    }

    /** The words not settled laid out again: the newest piece on screen put right, the rest waiting for their times. */
    private void layout() {
        Made tail = null;
        for (Made m : made) {
            if (m.piece.shown()) tail = m;
            else timeline.remove(m.piece);
        }
        made.clear();
        ArrayList<Word> all = new ArrayList<>(kept.size() + cur.size());
        all.addAll(kept);
        all.addAll(cur);
        if (tail != null) {
            shownStretch = tail.stretch;
            shownSpeaker = tail.piece.speaker();
        }
        dress(all);
        int n = all.size(), max = host.lineChars();
        if (n == 0) {
            // Nothing left of the words that were the newest on screen (the recogniser took them back).
            if (tail != null) timeline.set(tail.piece, "", 0);
            return;
        }
        boolean colours = host.colours();
        // Where the first words go: on the newest line after what is there, when there is such a line to go on.
        Made open = tail;
        CaptionTimeline.Piece after = null;
        int col = 0, who = -1;
        boolean onNewest = false;
        if (tail != null) {
            col = tail.piece.startedLine() ? 0 : lineLen;
            who = tail.piece.speaker();
            onNewest = true;
        } else if (lineLast != null && !lineFull && timeline.newest(lineLast)) {
            after = lineLast;
            col = lineLen;
            who = lineSpeaker;
            onNewest = true;
        }
        int before = tail != null ? tail.piece.speaker() : lineSpeaker;
        int i = 0;
        while (i < n) {
            int speaker = open != null ? who : all.get(i).speaker;
            boolean cont = onNewest && (open != null || speaker == who);
            boolean dash = false;
            int j = i;
            if (cont) {
                // What fits after what is there; the piece on screen keeps its first word whatever its length.
                int len = col + (open != null && open.dash ? 2 : 0);
                while (j < n && (all.get(j).speaker == speaker || open != null && j == i)) {
                    int add = all.get(j).text.length() + (len > 0 ? 1 : 0);
                    if (len + add > max && !(open != null && j == i)) break;
                    len += add;
                    j++;
                }
                if (j == i) {
                    onNewest = false;
                    after = null;
                    continue;
                }
            } else {
                // A new line: cut where it reads best, with what the same speaker goes on to say.
                int k = i;
                while (k < n && all.get(k).speaker == speaker) k++;
                dash = colours && before >= 0 && speaker != before;
                String[] texts = new String[k - i];
                for (int x = i; x < k; x++) texts[x - i] = all.get(x).text;
                j = i + CaptionLines.counts(texts, dash ? max - 2 : max)[0];
            }
            boolean cut = j < n && all.get(j).speaker == speaker;
            // The line's words in pieces: a new one after every pause, due when its own first word is heard.
            int a = i;
            while (a < j) {
                int b = a + 1;
                while (b < j && gap(all.get(b - 1), all.get(b)) < PIECE_GAP_MS) b++;
                StringBuilder text = new StringBuilder();
                boolean dashed = open != null && a == i ? open.dash : dash && a == i;
                if (dashed) text.append("- ");
                for (int x = a; x < b; x++) text.append(x > a ? " " : "").append(all.get(x).text);
                long hold = hold(all, a, b, text.length());
                Made m;
                if (open != null && a == i) {
                    m = open;
                    timeline.set(m.piece, text.toString(), hold);
                    open = null;
                } else {
                    boolean joins = cont || a > i;
                    m = new Made(timeline.add(text.toString(), speaker, host.due(all.get(a).start), hold, joins ? after : null),
                            dashed);
                }
                m.count = b - a;
                m.lineEnd = cut && b == j;
                m.stretch = all.get(b - 1).stretch;
                made.add(m);
                after = m.piece;
                a = b;
            }
            before = speaker;
            i = j;
            onNewest = false;
        }
    }
}
