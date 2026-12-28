package xyz.e3ndr.cactusjava;

import java.io.Closeable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.jetbrains.annotations.Nullable;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import xyz.e3ndr.cactusjava.types.transcription.CactusTranscription;
import xyz.e3ndr.cactusjava.types.transcription.CactusWord;

/**
 * Begins a streaming transcription session. This version avoids the native
 * streaming API and instead feeds the normal transcription engine in a rolling
 * preview fashion, finally committing the final transcription at the end.
 *
 * <p>
 * Feed audio with {@link #process(float[], int)}, then finalize with
 * {@link #stop()} — or let try-with-resources close the session (tail is
 * discarded).
 */
@SuppressWarnings("deprecation")
@RequiredArgsConstructor(access = AccessLevel.PROTECTED)
public class CactusTrickTranscriber implements Closeable {
    private static final int RATE = 16000;
    private static final int WINDOW = 5 * RATE;
    private static final int STEP = 3 * RATE;
    private static final double MATCH_S = 0.15;
    private static final double EDGE_S = 0.05;
    private static final double BACK_S = 0.6;

    private volatile boolean running = true;

    private final String language;
    private final String keywords;
    private final boolean wordTimestamps;

    private final List<float[]> accumulatedChunks = new ArrayList<>();
    private final List<OwnedWord> words = new ArrayList<>();

    private int totalSamples;
    private long nextPreviewEnd = STEP;

    @AllArgsConstructor
    static final class OwnedWord {
        final double start;
        String word;
    }

    /**
     * Feeds 16 kHz mono float32 PCM and synchronously updates the rolling preview.
     * Every three seconds of audio triggers a pass over up to the last five seconds (2 s overlap).
     * The returned text is the entire preview, including its mutable trailing
     * words; it is replaced by the full transcription returned by {@link #stop()}.
     * Consecutive duplicate words — a false start re-uttering the same word —
     * are collapsed in the returned text, rendered as a lowercased,
     * punctuation-stripped word stream — word identity is the surface the
     * preview guarantees; the final transcription is unaffected.
     *
     * @param  pcm             audio samples, normalized to -1..1
     * @param  length          number of samples to consume from {@code pcm}
     * 
     * @return                 the updated preview, or {@code null} if no preview
     *                         pass was due
     * 
     * @throws CactusException if a preview pass fails; the audio is retained and
     *                         the failed pass will be retried on the next call
     * 
     * @throws IndexOutOfBoundsException if {@code length} is out of bounds for
     *                         {@code pcm}
     */
    public synchronized @Nullable String process(@NonNull float[] pcm, int length) throws CactusException {
        if (!this.running) {
            throw new IllegalStateException("Transcriber is closed!");
        }

        if (length < 0 || length > pcm.length) {
            throw new IndexOutOfBoundsException("length out of bounds: " + length);
        }

        if (length > 0) {
            this.accumulatedChunks.add(Arrays.copyOf(pcm, length));
            this.totalSamples += length;
        }

        boolean updated = false;
        while (this.nextPreviewEnd <= this.totalSamples) {
            int end = (int) this.nextPreviewEnd;
            int start = Math.max(0, end - WINDOW);
            float[] window = this.copyAudio(start, end);

            String json = CactusNativeEngine.cactusTranscribe(window, this.language, this.keywords, true);
            CactusTranscription result = Cactus.parse(json, CactusTranscription.class);
            mergeWords(this.words, result.words, start / (double) RATE);

            this.nextPreviewEnd += STEP;
            updated = true;
        }

        if (!updated) {
            return null;
        }

        return renderWords(this.words);
    }

    /**
     * 
     * @apiNote This method will also close the transcriber, so it cannot be used
     *          again after this call.
     */
    public synchronized @Nullable CactusTranscription stop() throws CactusException {
        if (!this.running) {
            throw new IllegalStateException("Transcriber is closed!");
        }

        try {
            float[] pcm = this.copyAudio(0, this.totalSamples);
            String json = CactusNativeEngine.cactusTranscribe(pcm, this.language, this.keywords, this.wordTimestamps);
            return Cactus.parse(json, CactusTranscription.class);
        } finally {
            this.close();
        }
    }

    @Override
    public synchronized void close() {
        if (!this.running) {
            return;
        }
        this.running = false;
        this.accumulatedChunks.clear();
        this.words.clear();
        this.totalSamples = 0;
        Cactus.SESSION_RUNNING.set(false);
    }

    private float[] copyAudio(int start, int end) {
        // Crawl the accumulated chunks backwards to find the requested window. Then
        // copy it into a new array and return it.
        float[] window = new float[end - start];
        int chunkEnd = this.totalSamples;

        for (int i = this.accumulatedChunks.size() - 1; i >= 0 && chunkEnd > start; i--) {
            float[] chunk = this.accumulatedChunks.get(i);
            int chunkStart = chunkEnd - chunk.length;
            int from = Math.max(start, chunkStart);
            int to = Math.min(end, chunkEnd);

            if (from < to) {
                System.arraycopy(chunk, from - chunkStart, window, from - start, to - from);
            }
            chunkEnd = chunkStart;
        }

        return window;
    }

    /**
     * Renders the owned preview as a single string. A word that repeats the
     * previous word — same letters, case and punctuation ignored — within
     * {@link #BACK_S} of its start is a false start re-uttering the word and
     * is not rendered; the first copy's text wins. Each rendered word is the preview
     * form — lowercase with punctuation stripped. The owned list is untouched,
     * so the final transcription is unaffected.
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

    /** The preview word form: lowercase with punctuation stripped (letters, digits, apostrophes and hyphens survive). */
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

    /** Case- and punctuation-blind equality of the word content, allocation-free. */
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
     * Merges one preview pass's words into the owned preview at their global (session) timestamps.
     * A word matches the nearest owned word within {@link #MATCH_S} of its start, and the later
     * copy wins — except a word clipped at this window's left edge (starting within
     * {@link #EDGE_S} of the offset), which never replaces a full copy an earlier window owns.
     * A clipped tail with no near match is absorbed (not inserted) when an owned word starts
     * within {@link #BACK_S} behind it — that is the same word, seen whole — otherwise it is
     * inserted as new.
     */
    static void mergeWords(@NonNull List<OwnedWord> words, @Nullable List<CactusWord> incoming, double offset) {
        if (incoming == null) {
            return;
        }

        for (CactusWord word : incoming) {
            double start = offset + word.start;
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
                    words.add(insert, new OwnedWord(start, word.word));
                }
            } else {
                words.add(insert, new OwnedWord(start, word.word));
            }
        }
    }

}
