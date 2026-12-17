package xyz.e3ndr.cactusjava;

import java.util.List;

import org.jetbrains.annotations.Nullable;

import co.casterlabs.rakurai.json.annotating.JsonField;
import lombok.NonNull;

/**
 * Partial state of a streaming transcription session, as returned by
 * {@code cactus_stream_transcribe_process} and
 * {@code cactus_stream_transcribe_stop}.
 *
 * <p>
 * Wire shape (cactus_runtime 4.2.2, verified live):
 *
 * <pre>
 * {"text":"...","words":[...],"pending":"...","language":"en","received":2.89,"pass_ms":133.7}
 * </pre>
 */
public class CactusStreamChunk {

    @JsonField("text")
    private String text;

    @JsonField("words")
    private List<CactusWord> words;

    @JsonField("pending")
    private String pending;

    @JsonField("language")
    private String language;

    @JsonField("received")
    private Double received;

    @JsonField("pass_ms")
    private Double passMs;

    /**
     * @return the text finalized so far (may be empty on the first chunk)
     */
    public @NonNull String getText() {
        return text;
    }

    /**
     * @return word timestamps for the finalized text
     */
    public @NonNull List<CactusWord> getWords() {
        return words;
    }

    /**
     * @return the in-flight tail that has not been finalized yet
     */
    public @NonNull String getPending() {
        return pending;
    }

    /**
     * @return the language used for (or detected by) the transcription
     */
    public @Nullable String getLanguage() {
        return language;
    }

    /**
     * @return seconds of audio consumed so far
     */
    public @Nullable Double getReceived() {
        return received;
    }

    /**
     * @return duration of this pass in milliseconds
     */
    public @Nullable Double getPassMs() {
        return passMs;
    }

}
