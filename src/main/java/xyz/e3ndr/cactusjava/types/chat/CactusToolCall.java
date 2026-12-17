package xyz.e3ndr.cactusjava.types.chat;

import org.jetbrains.annotations.Nullable;

import co.casterlabs.rakurai.json.annotating.JsonClass;
import co.casterlabs.rakurai.json.element.JsonObject;
import lombok.ToString;

@ToString
@JsonClass(exposeAll = true)
public final class CactusToolCall {
    public final String name = null;

    public final JsonObject arguments = null;

    /**
     * The tool's result.
     */
    public final @Nullable JsonObject result = null;

}
