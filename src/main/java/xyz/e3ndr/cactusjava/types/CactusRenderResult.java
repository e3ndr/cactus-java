package xyz.e3ndr.cactusjava.types;

import co.casterlabs.rakurai.json.annotating.JsonClass;
import lombok.NoArgsConstructor;

/**
 * Result of a {@code cactus_render} call: the normalized system/tools/calls
 * payload and whether the calls are valid for the active session.
 *
 * <p>
 * Wire shape (cactus_runtime 4.2.2, verified live):
 *
 * <pre>
 * {"system":"...","tools":"[...normalized...]","calls":"[...]","valid":true}
 * </pre>
 *
 * <p>
 * Note that {@code tools} and {@code calls} are JSON <em>strings</em> inside
 * the envelope (the engine's normalized echo, e.g. it adds
 * {@code "required":[]} to tool schemas).
 */
@JsonClass(exposeAll = true)
@NoArgsConstructor
public final class CactusRenderResult {

    /** the echoed system prompt */
    public final String system = null;

    /** the normalized tools as a JSON array string */
    public final String tools = null;

    /** the echoed calls as a JSON array string */
    public final String calls = null;

    /** whether the calls are valid for the session */
    public final Boolean valid = null;

}
