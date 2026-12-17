package xyz.e3ndr.cactusjava;

import java.util.List;

import org.jetbrains.annotations.Nullable;

import co.casterlabs.rakurai.json.annotating.JsonField;
import lombok.NonNull;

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
 * {@code words} is present only when word timestamps were requested.
 */
public class CactusTranscription {

    @JsonField("text")
    private String text;

    @JsonField("language")
    private String language;

    @JsonField("words")
    private List<CactusWord> words;

    @JsonField("ttft_ms")
    private Double ttftMs;

    @JsonField("decode_tps")
    private Double decodeTps;

    /**
     * @return the transcribed text
     */
    public @NonNull String getText() {
        return text;
    }

    /**
     * @return the language used for (or detected by) the transcription
     */
    public @NonNull String getLanguage() {
        return language;
    }

    /**
     * @return per-word timestamps, or {@code null} when not requested
     */
    public @Nullable List<CactusWord> getWords() {
        return words;
    }

    /**
     * @return time to first token in milliseconds
     */
    public @Nullable Double getTtftMs() {
        return ttftMs;
    }

    /**
     * @return decode speed in tokens per second
     */
    public @Nullable Double getDecodeTps() {
        return decodeTps;
    }

}
