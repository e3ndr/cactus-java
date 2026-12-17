package xyz.e3ndr.cactusjava.types;

import java.util.List;
import java.util.Map;

import co.casterlabs.rakurai.json.annotating.JsonClass;
import lombok.AllArgsConstructor;
import xyz.e3ndr.cactusjava.util.NoNullSerializer;

/**
 * The JSON-schema object for a tool's arguments (the {@code parameters}
 * field of a {@link CactusTool}).
 *
 * <p>
 * User-constructed via the all-args constructor and serialized with Rson;
 * {@code unsafeInstantiation} also allows deserialization into the type.
 */
@JsonClass(exposeAll = true, unsafeInstantiation = true, serializer = NoNullSerializer.class)
@AllArgsConstructor
public final class CactusToolParameters {

    /** the schema type (typically {@code "object"}) */
    public final String type;

    /** the argument properties, keyed by argument name */
    public final Map<String, CactusToolProperty> properties;

    /** the argument names that are required */
    public final List<String> required;

}
