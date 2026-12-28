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
    private static final int WINDOW = 3 * RATE;
    private static final int STEP = 2 * RATE;
    private static final double MATCH_S = 0.15;

    private volatile boolean running = true;

    private final String language;
    private final String keywords;
    private final boolean wordTimestamps;

    private final List<float[]> accumulatedChunks = new ArrayList<>();
    private final List<OwnedWord> words = new ArrayList<>();

    private int totalSamples;
    private long nextPreviewEnd = STEP;

    @AllArgsConstructor
    private static final class OwnedWord {
        private final double start;
        private String word;
    }

    /**
     * Feeds 16 kHz mono float32 PCM and synchronously updates the rolling preview.
     * Every two seconds of audio triggers a pass over up to the last three seconds.
     * The returned text is the entire preview, including its mutable trailing
     * words; it is replaced by the full transcription returned by {@link #stop()}.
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
            this.mergeWords(result.words, start / (double) RATE);

            this.nextPreviewEnd += STEP;
            updated = true;
        }

        if (!updated) {
            return null;
        }

        StringBuilder preview = new StringBuilder();
        for (OwnedWord word : this.words) {
            if (preview.length() > 0) {
                preview.append(' ');
            }
            preview.append(word.word);
        }
        return preview.toString();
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

    private void mergeWords(@Nullable List<CactusWord> incoming, double offset) {
        if (incoming == null) {
            return;
        }

        for (CactusWord word : incoming) {
            double start = offset + word.start;
            int nearest = -1;
            double nearestDistance = Double.MAX_VALUE;
            int insert = this.words.size();

            for (int i = 0; i < this.words.size(); i++) {
                OwnedWord existing = this.words.get(i);
                double distance = Math.abs(existing.start - start);

                if (distance < nearestDistance) {
                    nearestDistance = distance;
                    nearest = i;
                }

                if (insert == this.words.size() && existing.start > start) {
                    insert = i;
                }
            }

            if (nearest >= 0 && nearestDistance < MATCH_S) {
                this.words.get(nearest).word = word.word;
            } else {
                this.words.add(insert, new OwnedWord(start, word.word));
            }
        }
    }

}
