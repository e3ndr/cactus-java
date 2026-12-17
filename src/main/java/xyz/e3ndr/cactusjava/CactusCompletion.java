package xyz.e3ndr.cactusjava;

import java.util.List;

import org.jetbrains.annotations.Nullable;

import co.casterlabs.rakurai.json.annotating.JsonField;
import lombok.NonNull;

/**
 * Result of a {@code cactus_complete} call (call {@code cactus_init} first).
 *
 * <p>
 * Wire shape (cactus_runtime 4.2.2, verified live):
 *
 * <pre>
 * {"type":"call","success":true,"error":null,"error_code":null,"reason":null,
 *  "function_calls":[...],"suppressed_calls":[...],"reasoning":null,
 *  "confidence":0.027,"prefill_tps":360.5,"decode_tps":220.9,"peak_ram_mb":193.2,
 *  "validation":{"ungrounded":[],"negation":false,"rules":["unstated optional"]}}
 * </pre>
 *
 * Needle 3 is an agentic model: with no tools declared, a completion
 * returns the empty-call envelope ({@code reasoning} = "no tools declared,
 * returning the empty call"); the {@code text} field carries the generated
 * text for non-call shapes, and {@code type} discriminates them.
 */
public class CactusCompletion {

    @JsonField("type")
    private String type;

    @JsonField("success")
    private Boolean success;

    @JsonField("error")
    private String error;

    @JsonField("error_code")
    private String errorCode;

    @JsonField("reason")
    private String reason;

    @JsonField("function_calls")
    private List<CactusToolCall> functionCalls;

    @JsonField("suppressed_calls")
    private List<CactusToolCall> suppressedCalls;

    @JsonField("reasoning")
    private String reasoning;

    @JsonField("confidence")
    private Double confidence;

    @JsonField("prefill_tps")
    private Double prefillTps;

    @JsonField("decode_tps")
    private Double decodeTps;

    @JsonField("peak_ram_mb")
    private Double peakRamMb;

    @JsonField("validation")
    private CactusValidation validation;

    @JsonField("text")
    private String text;

    /**
     * @return the envelope type ({@code "call"}, {@code "text"}, ...)
     */
    public @NonNull String getType() {
        return type;
    }

    /**
     * @return whether the completion succeeded
     */
    public @NonNull Boolean getSuccess() {
        return success;
    }

    /**
     * @return the error message, or {@code null}
     */
    public @Nullable String getError() {
        return error;
    }

    /**
     * @return the machine-readable error code, or {@code null}
     */
    public @Nullable String getErrorCode() {
        return errorCode;
    }

    /**
     * @return the rejection reason, or {@code null}
     */
    public @Nullable String getReason() {
        return reason;
    }

    /**
     * @return validated tool calls emitted by the model
     */
    public @NonNull List<CactusToolCall> getFunctionCalls() {
        return functionCalls;
    }

    /**
     * @return tool calls the validator suppressed
     */
    public @NonNull List<CactusToolCall> getSuppressedCalls() {
        return suppressedCalls;
    }

    /**
     * @return the model's reasoning trace, or {@code null}
     */
    public @Nullable String getReasoning() {
        return reasoning;
    }

    /**
     * @return the model's confidence score
     */
    public @Nullable Double getConfidence() {
        return confidence;
    }

    /**
     * @return prefill speed in tokens per second
     */
    public @Nullable Double getPrefillTps() {
        return prefillTps;
    }

    /**
     * @return decode speed in tokens per second
     */
    public @Nullable Double getDecodeTps() {
        return decodeTps;
    }

    /**
     * @return peak RAM used by the completion, in MB
     */
    public @Nullable Double getPeakRamMb() {
        return peakRamMb;
    }

    /**
     * @return the validator's report, or {@code null}
     */
    public @Nullable CactusValidation getValidation() {
        return validation;
    }

    /**
     * @return the generated text for plain-text completions, or {@code null}
     */
    public @Nullable String getText() {
        return text;
    }

}
