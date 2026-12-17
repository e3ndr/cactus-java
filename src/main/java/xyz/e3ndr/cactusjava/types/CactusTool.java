package xyz.e3ndr.cactusjava.types;

import java.util.List;

import co.casterlabs.rakurai.json.Rson;
import co.casterlabs.rakurai.json.annotating.JsonClass;
import lombok.AllArgsConstructor;
import xyz.e3ndr.cactusjava.util.NoNullSerializer;

/**
 * A tool definition for {@code cactus_init} / {@code cactus_render} (an
 * element of the native {@code tools_json} array).
 *
 * <p>
 * User-constructed via the all-args constructor and serialized with Rson;
 * {@code unsafeInstantiation} also allows deserialization into the type.
 *
 * <p>
 * Example:
 *
 * <pre>
 * CactusToolProperty timezone =
 *     new CactusToolProperty("string", "The IANA timezone", null, null, null, null);
 * CactusTool tool = new CactusTool(
 *     "get_time",
 *     "Get the current time",
 *     new CactusToolParameters("object", Map.of("timezone", timezone), List.of("timezone")));
 * </pre>
 */
@JsonClass(exposeAll = true, unsafeInstantiation = true, serializer = NoNullSerializer.class)
@AllArgsConstructor
public final class CactusTool {

    /** the tool name */
    public final String name;

    /** human-readable description */
    public final String description;

    /** the fully typed argument schema, or {@code null} for a parameterless tool */
    public final CactusToolParameters parameters;

    /**
     * @return this tool rendered as a single-element JSON array string (the
     *         {@code tools_json} wire shape)
     */
    public String toJsonArray() {
        return Rson.DEFAULT.toJson(List.of(this)).toString();
    }

}
