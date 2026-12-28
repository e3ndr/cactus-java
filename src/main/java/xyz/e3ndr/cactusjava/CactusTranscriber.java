package xyz.e3ndr.cactusjava;

import java.io.Closeable;

import org.jetbrains.annotations.Nullable;

import co.casterlabs.rakurai.json.Rson;
import co.casterlabs.rakurai.json.element.JsonObject;
import co.casterlabs.rakurai.json.serialization.JsonParseException;
import lombok.AccessLevel;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import xyz.e3ndr.cactusjava.types.transcription.CactusStreamChunk;

/**
 * An active streaming transcription session (Whisper-class models).
 *
 * <p>
 * Feed audio with {@link #process(float[], int)}, then finalize with
 * {@link #stop()} — or let try-with-resources close the session (an unflushed
 * tail is discarded).
 */
@SuppressWarnings("deprecation")
@RequiredArgsConstructor(access = AccessLevel.PROTECTED)
public class CactusTranscriber implements Closeable {
    private volatile boolean running = true;

    private final String language;
    private final String keywords;

    /**
     * Feeds a chunk of float32 PCM audio into the streaming transcription session.
     *
     * <p>
     * Chunk length is arbitrary: the engine tracks the consumed audio internally
     * (the {@code received} field of the returned chunk is the running total in
     * seconds), and chunking does not change the result (verified 4.2.2). An empty
     * chunk ({@code float[0]}) is legal — it can flush the pending tail, so the
     * returned chunk may carry newly finalized text.
     *
     * @param  pcm             float32 PCM audio chunk (16 kHz mono, normalized to
     *                         -1..1)
     * @param  length          the number of samples in the {@code pcm} array to
     *                         process
     * 
     * @return                 the current streaming state (finalized text, pending
     *                         tail, word timestamps), or {@code null} when the
     *                         chunk carries no data (all of text, pending and words
     *                         empty — the shape an empty chunk returns when nothing
     *                         is pending)
     * 
     * @throws CactusException if processing fails
     */
    public synchronized @Nullable CactusStreamChunk process(@NonNull float[] pcm, int length) throws CactusException {
        if (!this.running) {
            throw new IllegalStateException("Transcriber is closed!");
        }

        String json = CactusNativeEngine.cactusStreamTranscribeProcess(pcm, length, this.language, this.keywords);
        return parseChunk(json);
    }

    /**
     * Stops the active streaming transcription session and flushes remaining audio.
     *
     * @return                  the final streaming chunk, or {@code null} when it
     *                          carries no data (e.g. the tail was already flushed
     *                          by an empty chunk)
     * 
     * @throws  CactusException if stopping fails
     * 
     * @apiNote                 This method will also close the transcriber, so it
     *                          cannot be used again after this call.
     */
    public synchronized @Nullable CactusStreamChunk stop() throws CactusException {
        if (!this.running) {
            throw new IllegalStateException("Transcriber is closed!");
        }

        try {
            String json = CactusNativeEngine.cactusStreamTranscribeStop();
            return parseChunk(json);
        } finally {
            this.closeInternal();
        }
    }

    /**
     * Parses a stream chunk — tree first, so a chunk that carries no data (all of
     * text, pending and words empty) is recognized without the POJO mapping and
     * yields {@code null}.
     */
    static @Nullable CactusStreamChunk parseChunk(String json) throws CactusException {
        JsonObject tree;
        try {
            tree = Rson.DEFAULT.fromJson(json, JsonObject.class);
        } catch (JsonParseException e) {
            throw new CactusException("Failed to parse native CactusStreamChunk JSON: " + e.getMessage(), e);
        }
        if (tree.getString("text").isEmpty() && tree.getString("pending").isEmpty() && tree.getArray("words").isEmpty()) {
            return null;
        }
        try {
            return Rson.DEFAULT.fromJson(tree, CactusStreamChunk.class);
        } catch (JsonParseException e) {
            throw new CactusException("Failed to parse native CactusStreamChunk JSON: " + e.getMessage(), e);
        }
    }

    @Override
    public synchronized void close() {
        if (!this.running) {
            return;
        }

        try {
            CactusNativeEngine.cactusStreamTranscribeStop(); // Throw away the result. We don't care.
        } catch (CactusException ignored) {} // We don't care if it fails, it probably means that the transcriber was already
                                             // stopped. We just want to make sure we clean up the native resources.

        this.closeInternal();
    }

    private void closeInternal() {
        this.running = false;
        Cactus.SESSION_RUNNING.set(false);
    }

}
