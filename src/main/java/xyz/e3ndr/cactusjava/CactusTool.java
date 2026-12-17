package xyz.e3ndr.cactusjava;

import org.jetbrains.annotations.Nullable;

import co.casterlabs.rakurai.json.Rson;
import co.casterlabs.rakurai.json.annotating.JsonField;
import co.casterlabs.rakurai.json.element.JsonObject;
import lombok.NonNull;

/**
 * A tool definition for {@code cactus_init} / {@code cactus_render} (an
 * element of the native {@code tools_json} array). Serialized with Rson.
 *
 * <p>
 * Example:
 *
 * <pre>
 * JsonObject props = new JsonObject();
 * props.put("timezone", "string");
 * JsonObject parameters = new JsonObject();
 * parameters.put("type", "object");
 * parameters.put("properties", props);
 * CactusTool tool = new CactusTool("get_time", "Get the current time", parameters);
 * </pre>
 */
public class CactusTool {

    @JsonField("name")
    private String name;

    @JsonField("description")
    private String description;

    @JsonField("parameters")
    private JsonObject parameters;

    /**
     * Required by Rson deserialization.
     */
    public CactusTool() {
    }

    /**
     * @param name         tool name
     * @param description  human-readable description
     * @param parameters   JSON-schema object for the tool's arguments, or
     *                     {@code null} for a parameterless tool
     */
    public CactusTool(
        @NonNull String name,
        @Nullable String description,
        @Nullable JsonObject parameters
    ) {
        this.name = name;
        this.description = description;
        this.parameters = parameters;
    }

    /**
     * @return the tool name
     */
    public @NonNull String getName() {
        return name;
    }

    /**
     * @return the tool description
     */
    public @Nullable String getDescription() {
        return description;
    }

    /**
     * @return the argument JSON-schema object, or {@code null}
     */
    public @Nullable JsonObject getParameters() {
        return parameters;
    }

    /**
     * @return this tool rendered as a single-element JSON array string (the
     *         {@code tools_json} wire shape)
     */
    public @NonNull String toJsonArray() {
        return Rson.DEFAULT.toJson(java.util.List.of(this)).toString();
    }

}
