package xyz.e3ndr.cactusjava.types;

import java.util.List;
import java.util.Map;

import co.casterlabs.rakurai.json.annotating.JsonClass;
import co.casterlabs.rakurai.json.annotating.JsonField;
import lombok.AllArgsConstructor;
import xyz.e3ndr.cactusjava.util.NoNullSerializer;

/**
 * A single argument property within a {@link CactusToolParameters} schema
 * (the practical JSON-schema subset: type, description, nesting, arrays,
 * required, enum).
 *
 * <p>
 * User-constructed via the all-args constructor and serialized with Rson;
 * {@code unsafeInstantiation} also allows deserialization into the type.
 */
@JsonClass(exposeAll = true, unsafeInstantiation = true, serializer = NoNullSerializer.class)
@AllArgsConstructor
public final class CactusToolProperty {

    /** the value type ({@code "string"}, {@code "number"}, {@code "array"}, ...) */
    public final String type;

    /** human-readable description */
    public final String description;

    /** the element schema when {@code type = "array"} */
    public final CactusToolProperty items;

    /** the nested property schemas when {@code type = "object"} */
    public final Map<String, CactusToolProperty> properties;

    /** the required nested property names (object schemas) */
    public final List<String> required;

    /** the allowed values; serialized as the wire keyword {@code "enum"} (a Java keyword, hence the override) */
    @JsonField("enum")
    public final List<String> enumValues;

}
