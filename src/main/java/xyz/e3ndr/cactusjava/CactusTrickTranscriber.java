package xyz.e3ndr.cactusjava;

import java.io.Closeable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.jetbrains.annotations.Nullable;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import xyz.e3ndr.cactusjava.types.transcription.CactusTranscription;
import xyz.e3ndr.cactusjava.types.transcription.CactusWord;

/**
 * A streaming transcription session. This version avoids the native streaming
 * API and instead feeds the normal transcription engine in a rolling preview
 * fashion over a bounded local window.
 *
 * <p>
 * Hybrid preview: a 1 s sliding fast pass puts words on screen within about a
 * second of speech, and a 5 s local window (3 s step, 2 s overlap) is
 * recomputed on top to refine them. All retained audio lives in one
 * preallocated 5 s ring filled with {@link System#arraycopy} - this class never
 * buffers the stream, and the local window is all it retains; the full audio is
 * the caller's responsibility (whole-utterance finalization is not done here).
 *
 * <p>
 * The session owns one time-ordered word list that accumulates across commits:
 * {@link #process} renders the whole list (accumulated + pending) and commits
 * the pending window automatically once the local window is full, and
 * {@link #commit} finalizes the pending window into it.
 *
 * <p>
 * When the #179 completion guard is enabled (the factory's {@code
 * degenerateGuard} arg), the session runs it: the engine mints
 * polite completions ({@code "thank you"} and friends) over quiet spans with
 * high confidence, and re-reads of the same quiet span re-mint them at drifting
 * offsets. A catalog phrase whose span energy sits far below the running
 * speech-level pivot is squelched and the guard arms - until the segment
 * commits, every further word is energy-tested the same way. The guard is off
 * (and costs nothing) for feeds pre-filtered by silero - the engine never sees
 * the silence it completes over.
 *
 * <p>
 * Feed audio with {@link #process(float[], int)} and flush a VAD segment with
 * {@link #commit()} - close the session with try-with-resources or
 * {@link #close()}, which performs a final flush of whatever is still pending.
 */
@SuppressWarnings("deprecation")
@RequiredArgsConstructor(access = AccessLevel.PROTECTED)
public class CactusTrickTranscriber implements Closeable {
    private static final int RATE = 16000;
    /** Fast pass window and step: one 1 s slice per second of audio. */
    private static final int FAST = 1 * RATE;
    /**
     * Refine window: 5 s - the clip-path cost regime's safe ceiling (see
     * AGENTS.md).
     */
    private static final int WINDOW = 5 * RATE;
    /** Refine step: 3 s (2 s overlap with the neighbouring window). */
    private static final int STEP = 3 * RATE;
    private static final double MATCH_S = 0.15;
    private static final double EDGE_S = 0.05;
    private static final double BACK_S = 0.6;
    /**
     * The #179 completion catalog - the engine's polite completions over quiet
     * spans.
     */
    private static final String[] CATALOG = {
            "thank you",
            "no no no",
            "break sweat",
            "oh my god",
            "hey hey",
            "i'm sorry",
            "alright alright alright"
    };
    /**
     * The squelch margin: a span this far below the running pivot is a completion,
     * not speech.
     */
    private static final double PG_MARGIN_DB = 6;
    private static final String[][] CATALOG_PARTS = new String[CATALOG.length][];
    private static final Set<String> CATALOG_WORDS = new HashSet<>();

    static {
        for (int i = 0; i < CATALOG.length; i++) {
            final String[] parts = CATALOG[i].split(" ");
            for (int j = 0; j < parts.length; j++) {
                parts[j] = norm(parts[j]);
                CATALOG_WORDS.add(parts[j]);
            }
            CATALOG_PARTS[i] = parts;
        }
    }

    private volatile boolean running = true;

    private final String language;
    private final String keywords;

    /** The #179 completion guard (see the class javadoc). */
    private final boolean degenerateGuard;

    /**
     * Running pivot: the EMA (alpha 0.1) over the merged non-catalog words' span
     * energies.
     */
    private double pivotDb = Double.NaN;
    /**
     * Armed after a squelch: the engine is completing in this segment - every new
     * word is energy-tested until commit().
     */
    private boolean pgArmed;

    /** Preallocated local window: the only audio this class retains. */
    private final float[] ring = new float[WINDOW];
    private final float[] fastScratch = new float[FAST];
    private final float[] refineScratch = new float[WINDOW];
    private int ringSize;
    private int ringHead;

    /** The session's word list - accumulated across commits, time-ordered. */
    private final List<OwnedWord> words = new ArrayList<>();

    private long totalSamples;
    private long nextFast = FAST;
    private long nextRefine = STEP;

    @AllArgsConstructor
    static final class OwnedWord {
        final double start;
        final double end;
        String word;
    }

    /**
     * Feeds 16 kHz mono float32 PCM and synchronously updates the rolling preview.
     * A fast pass over the last 1 s is due every second of audio, and a refine pass
     * over the last 5 s (3 s step, 2 s overlap) every three seconds; each pass
     * merges its words into the owned list (see {@link #mergeWords}). Once the
     * local window is full (5 s of uncommitted audio), the pending window is
     * committed before the new audio is appended, so a long unbroken utterance
     * finalizes in bounded 5 s blocks; audio older than the local window is
     * evicted, not buffered - a single call with more than 5 s of audio previews
     * only the retained tail. The returned text is the entire preview (accumulated
     * + pending), including its mutable trailing words; {@link #commit()} finalizes
     * the pending window into it. Consecutive duplicate words - a false start
     * re-uttering the same word - are collapsed in the returned text, rendered as a
     * lowercased, punctuation-stripped word stream; word identity is the surface
     * the preview guarantees.
     *
     * @param  pcm                       audio samples, normalized to -1..1
     * @param  length                    number of samples to consume from
     *                                   {@code pcm}
     * 
     * @return                           the updated preview, or {@code null} if no
     *                                   preview pass was due
     * 
     * @throws CactusException           if a preview pass fails; the audio is
     *                                   retained and the failed pass will be
     *                                   retried on the next call
     * 
     * @throws IndexOutOfBoundsException if {@code length} is out of bounds for
     *                                   {@code pcm}
     */
    public synchronized @Nullable String process(@NonNull float[] pcm, int length) throws CactusException {
        if (!this.running) {
            throw new IllegalStateException("Transcriber is closed!");
        }

        if (length < 0 || length > pcm.length) {
            throw new IndexOutOfBoundsException("length out of bounds: " + length);
        }

        if (this.ringSize == WINDOW) {
            this.commit(); // a full window finalizes before the next audio evicts it
        }

        if (length > 0) {
            this.append(pcm, length);
            this.totalSamples += length;
        }

        boolean updated = false;

        // Fast passes first (words on screen), then the local recompute (refine).
        while (this.nextFast <= this.totalSamples) {
            int end = (int) this.nextFast;
            int start = end - FAST;
            int count = this.ringInto(start, end, this.fastScratch);
            if (count > 0) {
                this.pass(this.fastScratch, count, start / (double) RATE);
                updated = true;
            }
            this.nextFast += FAST;
        }

        while (this.nextRefine <= this.totalSamples) {
            int end = (int) this.nextRefine;
            int start = Math.max(0, end - WINDOW);
            int count = this.ringInto(start, end, this.refineScratch);
            if (count > 0) {
                this.pass(this.refineScratch, count, start / (double) RATE);
                updated = true;
            }
            this.nextRefine += STEP;
        }

        return updated ? renderWords(this.words) : null;
    }

    /**
     * Flushes the pending local window: one final recompute pass over everything
     * retained, merged into the owned list, which is then rendered. The flushed
     * words are appended to the accumulated partial (the list keeps them); only the
     * audio ring is cleared, and the session stays open with the next passes
     * scheduled relative to the new audio. VAD callers fire this at a detected
     * segment boundary to get the "finalized" partial for what they have fed.
     *
     * <p>
     * Idempotent: a commit with nothing new pending re-renders the accumulated
     * partial without an engine pass. {@link #process} fires this automatically
     * once the local window is full, so the explicit call is the VAD
     * segment-boundary variant.
     *
     * @return                 the accumulated partial string, or {@code null} on a
     *                         session that has never seen audio
     * 
     * @throws CactusException if the flush pass fails; the audio is retained and
     *                         the window is not cleared (retry on the next call)
     */
    public synchronized @Nullable String commit() throws CactusException {
        if (!this.running) {
            throw new IllegalStateException("Transcriber is closed!");
        }

        if (this.words.isEmpty() && this.ringSize == 0) {
            return null;
        }

        if (this.ringSize > 0) {
            int start = (int) (this.totalSamples - this.ringSize);
            int count = this.ringInto(start, (int) this.totalSamples, this.refineScratch);
            if (count > 0) {
                this.pass(this.refineScratch, count, start / (double) RATE);
            }
        }

        this.ringSize = 0;
        this.ringHead = 0;
        this.nextFast = this.totalSamples + FAST;
        this.nextRefine = this.totalSamples + STEP;
        this.pgArmed = false; // a new segment: the completion mode ends at the boundary

        return renderWords(this.words);
    }

    /**
     * Ends the session: a final {@link #commit()} flush of whatever is still
     * pending, then the engine guard is released. A failed final flush cannot be
     * retried (the session is ending) and is dropped - the words were already
     * visible in the {@link #process} previews. Idempotent: a second close is a
     * no-op.
     */
    @Override
    public synchronized void close() {
        if (!this.running) {
            return;
        }
        try {
            this.commit();
        } catch (CactusException e) {
            // the session is ending: release the guard regardless
        } finally {
            this.running = false;
            this.ringSize = 0;
            this.ringHead = 0;
            this.words.clear();
            this.totalSamples = 0;
            this.nextFast = FAST;
            this.nextRefine = STEP;
            Cactus.SESSION_RUNNING.set(false);
        }
    }

    /**
     * Runs one clip pass over {@code count} samples of {@code scratch} and merges
     * the words at the global offset.
     */
    private void pass(@NonNull float[] scratch, int count, double offset) throws CactusException {
        String json = CactusNativeEngine.cactusTranscribe(scratch, count, this.language, this.keywords, true);
        CactusTranscription result = Cactus.parse(json, CactusTranscription.class);
        int newFrom = this.words.size();
        mergeWords(this.words, result.words, offset);
        if (this.degenerateGuard) {
            this.degenerateGuard(newFrom);
        }
    }

    /**
     * Copies the global sample range [start, end) into {@code scratch} with at most
     * two arraycopy calls.
     */
    private int ringInto(int start, int end, @NonNull float[] scratch) {
        int length = end - start;
        int oldest = (int) (this.totalSamples - this.ringSize);
        if (start < oldest || end > this.totalSamples || length > scratch.length) {
            return -1;
        }

        int at = (this.ringHead - this.ringSize + WINDOW + (start - oldest)) % WINDOW;
        int first = Math.min(length, WINDOW - at);
        System.arraycopy(this.ring, at, scratch, 0, first);
        if (first < length) {
            System.arraycopy(this.ring, 0, scratch, first, length - first);
        }
        return length;
    }

    /** Copies the samples into the ring, evicting the oldest first. */
    private void append(@NonNull float[] pcm, int length) {
        int pos = 0;
        while (pos < length) {
            int n = Math.min(length - pos, WINDOW - this.ringHead);
            System.arraycopy(pcm, pos, this.ring, this.ringHead, n);
            this.ringHead = (this.ringHead + n) % WINDOW;
            pos += n;
        }
        this.ringSize = Math.min(this.ringSize + length, WINDOW);
    }

    /**
     * Renders the owned preview as a single string. A word that repeats the
     * previous word - same letters, case and punctuation ignored - within
     * {@link #BACK_S} of its start is a false start re-uttering the word and is not
     * rendered; the first copy's text wins. Each rendered word is the preview form
     * - lowercase with punctuation stripped.
     */
    static String renderWords(@NonNull List<OwnedWord> words) {
        final StringBuilder text = new StringBuilder();
        OwnedWord last = null;
        for (OwnedWord word : words) {
            if (last != null && word.start - last.start <= BACK_S && sameWord(last.word, word.word)) {
                last = word;
                continue;
            }
            if (text.length() > 0) {
                text.append(' ');
            }
            text.append(previewWord(word.word));
            last = word;
        }
        return text.toString();
    }

    /**
     * The preview word form: lowercase with punctuation stripped (letters, digits,
     * apostrophes and hyphens survive).
     */
    private static String previewWord(@NonNull String word) {
        final StringBuilder text = new StringBuilder(word.length());
        for (int i = 0; i < word.length(); i++) {
            final char c = Character.toLowerCase(word.charAt(i));
            if (isWordChar(c) || c == '\'' || c == '\u2019' || c == '-') {
                text.append(c);
            }
        }
        return text.toString();
    }

    /**
     * Case- and punctuation-blind equality of the word content, allocation-free.
     */
    private static boolean sameWord(@NonNull String a, @NonNull String b) {
        int ia = 0;
        int ib = 0;
        while (ia < a.length() && ib < b.length()) {
            final char ca = Character.toLowerCase(a.charAt(ia));
            final char cb = Character.toLowerCase(b.charAt(ib));
            if (!isWordChar(ca)) {
                ia++;
                continue;
            }
            if (!isWordChar(cb)) {
                ib++;
                continue;
            }
            if (ca != cb) {
                return false;
            }
            ia++;
            ib++;
        }
        while (ia < a.length()) {
            if (isWordChar(Character.toLowerCase(a.charAt(ia++)))) {
                return false;
            }
        }
        while (ib < b.length()) {
            if (isWordChar(Character.toLowerCase(b.charAt(ib++)))) {
                return false;
            }
        }
        return true;
    }

    private static boolean isWordChar(char c) {
        return (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9');
    }

    /**
     * Merges one preview pass's words into the owned preview at their global
     * (session) timestamps. A word matches the nearest owned word within
     * {@link #MATCH_S} of its start, and the later copy wins - except a word
     * clipped at this window's left edge (starting within {@link #EDGE_S} of the
     * offset), which never replaces a full copy an earlier window owns. A clipped
     * tail with no near match is absorbed (not inserted) when an owned word starts
     * within {@link #BACK_S} behind it - that is the same word, seen whole -
     * otherwise it is inserted as new.
     */
    static void mergeWords(@NonNull List<OwnedWord> words, @Nullable List<CactusWord> incoming, double offset) {
        if (incoming == null) {
            return;
        }

        for (CactusWord word : incoming) {
            double start = offset + word.start;
            final double end = word.end != null ? offset + word.end : start + 0.35;
            final boolean leftClipped = offset > 0 && word.start < EDGE_S;
            int nearest = -1;
            double nearestDistance = Double.MAX_VALUE;
            int insert = words.size();

            for (int i = 0; i < words.size(); i++) {
                OwnedWord existing = words.get(i);
                double distance = Math.abs(existing.start - start);

                if (distance < nearestDistance) {
                    nearestDistance = distance;
                    nearest = i;
                }

                if (insert == words.size() && existing.start > start) {
                    insert = i;
                }
            }

            if (nearest >= 0 && nearestDistance < MATCH_S) {
                if (!leftClipped) {
                    words.get(nearest).word = word.word;
                }
            } else if (leftClipped) {
                boolean absorbed = false;
                for (OwnedWord existing : words) {
                    if (existing.start >= start - BACK_S && existing.start < start) {
                        absorbed = true;
                        break;
                    }
                }
                if (!absorbed) {
                    words.add(insert, new OwnedWord(start, end, word.word));
                }
            } else {
                words.add(insert, new OwnedWord(start, end, word.word));
            }
        }
    }

    /**
     * The #179 completion guard (see the class javadoc): the catalog phrase scan,
     * the armed energy test over the newly merged words, and the pivot fold.
     */
    private void degenerateGuard(int newFrom) {
        final List<OwnedWord> fresh = newFrom < this.words.size()
            ? new ArrayList<>(this.words.subList(newFrom, this.words.size()))
            : List.<OwnedWord>of();
        final Set<OwnedWord> squelched = new HashSet<>();

        for (String[] parts : CATALOG_PARTS) {
            for (int i = 0; i + parts.length <= this.words.size(); i++) {
                boolean hit = true;
                for (int j = 0; j < parts.length; j++) {
                    if (!parts[j].equals(norm(this.words.get(i + j).word))) {
                        hit = false;
                        break;
                    }
                }
                if (!hit) {
                    continue;
                }
                double t0 = this.words.get(i).start;
                double t1 = this.words.get(i + parts.length - 1).end;
                double spanDb = this.spanDb(t0, t1);
                double pivot = Double.isNaN(this.pivotDb) ? spanDb : this.pivotDb;
                if (spanDb < pivot - PG_MARGIN_DB) {
                    for (int j = i + parts.length - 1; j >= i; j--) {
                        squelched.add(this.words.remove(j));
                    }
                    this.pgArmed = true;
                    i -= parts.length;
                }
            }
        }

        if (this.pgArmed) {
            for (OwnedWord word : fresh) {
                if (squelched.contains(word)) {
                    continue;
                }
                double spanDb = this.spanDb(word.start, word.end);
                double pivot = Double.isNaN(this.pivotDb) ? spanDb : this.pivotDb;
                if (spanDb < pivot - PG_MARGIN_DB) {
                    this.words.remove(word);
                    squelched.add(word);
                } else {
                    this.pgArmed = false; // the audio is back at speech level
                }
            }
        }

        for (OwnedWord word : fresh) {
            if (squelched.contains(word) || CATALOG_WORDS.contains(norm(word.word))) {
                continue;
            }
            double e = this.spanDb(word.start, word.end);
            if (!Double.isNaN(e)) {
                this.pivotDb = Double.isNaN(this.pivotDb) ? e : 0.9 * this.pivotDb + 0.1 * e;
            }
        }
    }

    /**
     * The span energy in dBFS over the retained ring, or {@code NaN} when the span
     * is not fully retained (unjudgeable - keep).
     */
    private double spanDb(double t0, double t1) {
        int count = this.ringInto((int) (t0 * RATE), (int) (t1 * RATE), this.refineScratch);
        if (count < 160) {
            return Double.NaN;
        }
        double sum = 0;
        for (int i = 0; i < count; i++) {
            sum += this.refineScratch[i] * this.refineScratch[i];
        }
        return 20 * Math.log10(Math.sqrt(sum / count) + 1e-12);
    }

    /** The catalog match key: lowercase alphanumerics only. */
    private static String norm(String s) {
        return s.toLowerCase().replaceAll("[^a-z0-9]", "");
    }

}
