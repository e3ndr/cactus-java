package xyz.e3ndr.cactusjava;

import org.jetbrains.annotations.Nullable;

import co.casterlabs.rakurai.json.annotating.JsonField;
import co.casterlabs.rakurai.json.element.JsonObject;
import lombok.NonNull;

/**
 * A tool call within a rendered/validated payload (an element of the native
 * {@code calls_json} array). Serialized with Rson.
 */
public class CactusToolCall {

    @JsonField("name")
    private String name;

    @JsonField("arguments")
    private JsonObject arguments;

    /**
     * Required by Rson deserialization.
     */
    public CactusToolCall() {
    }

    /**
     * @param name      the tool being called
     * @param arguments the call arguments as a JSON object, or {@code null}
     */
    public CactusToolCall(
        @NonNull String name,
        @Nullable JsonObject arguments
    ) {
        this.name = name;
        this.arguments = arguments;
    }

    /**
     * @return the tool name
     */
    public @NonNull String getName() {
        return name;
    }

    /**
     * @return the call arguments, or {@code null}
     */
    public @Nullable JsonObject getArguments() {
        return arguments;
    }

}
