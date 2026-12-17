package xyz.e3ndr.cactusjava.util;

import co.casterlabs.rakurai.json.Rson;
import co.casterlabs.rakurai.json.annotating.JsonSerializer;
import co.casterlabs.rakurai.json.element.JsonElement;
import co.casterlabs.rakurai.json.element.JsonNull;
import co.casterlabs.rakurai.json.element.JsonObject;

/**
 * Serialization for the user-provided tool types: delegates to
 * {@link JsonSerializer#DEFAULT} first (every field, correct wire semantics,
 * including {@code @JsonField} name overrides), then strips explicit null
 * fields recursively — the engine's schema validator rejects them (e.g.
 * {@code "properties": null}). Rson's explicit nulls are
 * {@link JsonNull#INSTANCE}, so the filter matches on that.
 */
public class NoNullSerializer implements JsonSerializer<Object> {

    @Override
    public JsonElement serialize(Object obj, Rson rson) {
        return withoutNulls(JsonSerializer.DEFAULT.serialize(obj, rson));
    }

    private static JsonElement withoutNulls(JsonElement element) {
        if (!(element instanceof JsonObject object)) {
            return element;
        }

        JsonObject out = new JsonObject();
        for (var entry : object.entrySet()) {
            JsonElement value = entry.getValue();
            if (value != JsonNull.INSTANCE) {
                out.put(entry.getKey(), withoutNulls(value));
            }
        }

        return out;
    }

}
