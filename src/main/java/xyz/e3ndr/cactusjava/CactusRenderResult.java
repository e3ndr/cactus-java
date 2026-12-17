package xyz.e3ndr.cactusjava;

import org.jetbrains.annotations.Nullable;

import co.casterlabs.rakurai.json.annotating.JsonField;
import lombok.NonNull;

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
 * Note that {@code tools} and {@code calls} are JSON <em>strings</em> inside
 * the envelope (the engine's normalized echo, e.g. it adds
 * {@code "required":[]} to tool schemas).
 */
public class CactusRenderResult {

    @JsonField("system")
    private String system;

    @JsonField("tools")
    private String tools;

    @JsonField("calls")
    private String calls;

    @JsonField("valid")
    private Boolean valid;

    /**
     * @return the echoed system prompt
     */
    public @NonNull String getSystem() {
        return system;
    }

    /**
     * @return the normalized tools as a JSON array string
     */
    public @NonNull String getTools() {
        return tools;
    }

    /**
     * @return the echoed calls as a JSON array string
     */
    public @NonNull String getCalls() {
        return calls;
    }

    /**
     * @return whether the calls are valid for the session
     */
    public @NonNull Boolean getValid() {
        return valid;
    }

}
