package xyz.e3ndr.cactusjava.types;

import java.util.Map;

import co.casterlabs.rakurai.json.annotating.JsonClass;
import lombok.AllArgsConstructor;
import xyz.e3ndr.cactusjava.util.NoNullSerializer;

/**
 * A tool call within a rendered/validated payload (an element of the native
 * {@code calls_json} array).
 *
 * <p>
 * User-constructed via the all-args constructor and serialized with Rson;
 * {@code unsafeInstantiation} also allows deserialization into the type.
 */
@JsonClass(exposeAll = true, unsafeInstantiation = true, serializer = NoNullSerializer.class)
@AllArgsConstructor
public final class CactusToolCall {

    /** the tool being called */
    public final String name;

    /** the call argument values (model-filled, so the value shape stays dynamic) */
    public final Map<String, Object> arguments;

}
