package xyz.e3ndr.cactusjava.types;

import java.util.List;

import co.casterlabs.rakurai.json.annotating.JsonClass;
import lombok.NoArgsConstructor;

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
 * <p>
 * Needle 3 is an agentic model: with no tools declared, a completion
 * returns the empty-call envelope ({@code reasoning} = "no tools declared,
 * returning the empty call"); the {@code text} field carries the generated
 * text for non-call shapes, and {@code type} discriminates them.
 */
@JsonClass(exposeAll = true)
@NoArgsConstructor
public final class CactusCompletion {

    /** the envelope type ({@code "call"}, {@code "text"}, ...) */
    public final String type = null;

    /** whether the completion succeeded */
    public final Boolean success = null;

    /** the error message, or {@code null} */
    public final String error = null;

    /** the machine-readable error code, or {@code null} */
    public final String error_code = null;

    /** the rejection reason, or {@code null} */
    public final String reason = null;

    /** validated tool calls emitted by the model */
    public final List<CactusToolCall> function_calls = null;

    /** tool calls the validator suppressed */
    public final List<CactusToolCall> suppressed_calls = null;

    /** the model's reasoning trace, or {@code null} */
    public final String reasoning = null;

    /** the model's confidence score */
    public final Double confidence = null;

    /** prefill speed in tokens per second */
    public final Double prefill_tps = null;

    /** decode speed in tokens per second */
    public final Double decode_tps = null;

    /** peak RAM used by the completion, in MB */
    public final Double peak_ram_mb = null;

    /** the validator's report, or {@code null} */
    public final CactusValidation validation = null;

    /** the generated text for plain-text completions, or {@code null} */
    public final String text = null;

}
