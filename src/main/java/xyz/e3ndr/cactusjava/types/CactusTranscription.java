package xyz.e3ndr.cactusjava.types;

import org.jetbrains.annotations.Nullable;

import co.casterlabs.rakurai.json.annotating.JsonClass;
import lombok.NoArgsConstructor;

/**
 * Result of a transcription call.
 *
 * <p>
 * Wire shape (cactus_runtime 4.2.2, verified live):
 *
 * <pre>
 * {"text":"...","language":"en","words":[...]?,"ttft_ms":46.9,"decode_tps":214.4}
 * </pre>
 *
 * <p>
 * {@code words} is present only when word timestamps were requested.
 */
@JsonClass(exposeAll = true)
@NoArgsConstructor
public final class CactusTranscription {

    /** the transcribed text */
    public final String text = null;

    /** the language used for (or detected by) the transcription */
    public final String language = null;

    /** per-word timestamps, or {@code null} when not requested */
    public final java.util.List<CactusWord> words = null;

    /** time to first token in milliseconds */
    public final Double ttft_ms = null;

    /** decode speed in tokens per second */
    public final Double decode_tps = null;

}
