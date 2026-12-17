package xyz.e3ndr.cactusjava.types;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

import co.casterlabs.rakurai.json.Rson;
import co.casterlabs.rakurai.json.annotating.JsonField;
import co.casterlabs.rakurai.json.annotating.JsonSerializer;
import co.casterlabs.rakurai.json.element.JsonElement;
import co.casterlabs.rakurai.json.element.JsonObject;

/**
 * Serialization for the user-provided tool types: exposes every non-null
 * field (honoring a field's {@link JsonField} wire-name override) and
 * omits null fields entirely — the engine's schema validator rejects
 * explicit nulls (e.g. {@code "properties": null}). Non-null values are
 * delegated to the Rson instance, so nested types use their own
 * annotations.
 */
public class NoNullSerializer implements JsonSerializer<Object> {

    @Override
    public JsonElement serialize(Object obj, Rson rson) {
        JsonObject out = new JsonObject();
        for (Field field : obj.getClass().getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers())) {
                continue;
            }
            try {
                Object value = field.get(obj);
                if (value != null) {
                    JsonField override = field.getAnnotation(JsonField.class);
                    String name = override == null ? field.getName() : override.value();
                    out.put(name, rson.toJson(value));
                }
            } catch (IllegalAccessException e) {
                throw new IllegalStateException("NoNullSerializer cannot read field " + field.getName(), e);
            }
        }
        return out;
    }

}
