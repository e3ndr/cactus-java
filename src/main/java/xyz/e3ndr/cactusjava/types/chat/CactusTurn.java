package xyz.e3ndr.cactusjava.types.chat;

import java.util.List;

import org.jetbrains.annotations.Nullable;

import co.casterlabs.rakurai.json.annotating.JsonClass;
import co.casterlabs.rakurai.json.annotating.JsonField;
import lombok.ToString;

@ToString
@JsonClass(exposeAll = true)
public final class CactusTurn {
    public final Type type = null;

    public static enum Type {
        CALL,
        RESPOND
    }

    // ------------------------------

    public final @Nullable String reasoning = null;

    @JsonField("text")
    public final @Nullable String response = null;

    /** the model's confidence score */
    public final Double confidence = null;

    // ------------------------------

    /** validated tool calls emitted by the model */
    @JsonField("function_calls")
    public final List<CactusToolCall> functionCalls = null;

    /** tool calls the validator suppressed */
    @JsonField("suppressed_calls")
    public final List<CactusToolCall> suppressedCalls = null;

    // ------------------------------

    /** the transcribed audio input ({@code null} if not an audio completion) */
    @JsonField("audio_text")
    public final @Nullable String audioTranscription = null;

    /**
     * the detected language of the audio input ({@code null} if not an audio
     * completion)
     */
    @JsonField("audio_language")
    public final @Nullable String audioLanguage = null;

    // ------------------------------

    /** prefill speed in tokens per second */
    @JsonField("prefill_tps")
    public final Double prefillTps = null;

    /** decode speed in tokens per second */
    @JsonField("decode_tps")
    public final Double decodeTps = null;

    /** peak RAM used by the completion, in MB */
    @JsonField("peak_ram_mb")
    public final Double peakRamMb = null;

    /**
     * time to first audio token in milliseconds ({@code null} if not an audio
     * completion)
     */
    @JsonField("audio_ttft_ms")
    public final Double audioTtftMs = null;

    /**
     * audio decode speed in tokens per second ({@code null} if not an audio
     * completion)
     */
    @JsonField("audio_decode_tps")
    public final Double audioDecodeTps = null;

}
