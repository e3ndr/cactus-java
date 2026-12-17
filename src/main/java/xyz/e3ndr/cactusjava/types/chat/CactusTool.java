package xyz.e3ndr.cactusjava.types.chat;

import java.util.List;
import java.util.function.Function;

import co.casterlabs.rakurai.json.Rson;
import co.casterlabs.rakurai.json.element.JsonArray;
import co.casterlabs.rakurai.json.element.JsonObject;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.NonNull;

public class CactusTool {
    public final String name;
    private final String description;
    private final List<Property> properties;
    public final Function<@NonNull ToolCall, @NonNull JsonObject> executor;

    /**
     * @param name        the tool name
     * @param description human-readable description
     * @param executor    the executor function that takes a JSON object and returns
     *                    a JSON element as a response
     * @param parameters  the fully typed argument schema, or {@code null} for a
     *                    parameterless tool
     */
    public CactusTool(@NonNull String name, @NonNull String description, @NonNull Function<@NonNull ToolCall, @NonNull JsonObject> executor, @NonNull Property... properties) {
        this(name, description, executor, List.of(properties));
    }

    /**
     * @param name        the tool name
     * @param description human-readable description
     * @param executor    the executor function that takes a JSON object and returns
     *                    a JSON element as a response
     * @param parameters  the fully typed argument schema, or {@code null} for a
     *                    parameterless tool
     */
    public CactusTool(@NonNull String name, @NonNull String description, @NonNull Function<@NonNull ToolCall, @NonNull JsonObject> executor, @NonNull List<Property> properties) {
        this.name = name;
        this.description = description;
        this.properties = List.copyOf(properties);
        this.executor = executor;
    }

    public JsonObject jsonSchema() {
        JsonObject schema = new JsonObject()
            .put("name", this.name)
            .put("description", this.description);

        if (!this.properties.isEmpty()) {
            JsonArray required = new JsonArray();
            JsonObject properties = new JsonObject();

            for (Property property : this.properties) {
                properties.put(property.name, property.definition);

                if (property.required) {
                    required.add(property.name);
                }
            }

            schema.put(
                "parameters",
                new JsonObject()
                    .put("type", "object")
                    .put("properties", properties)
                    .put("required", required)
            );
        }

        return schema;
    }

    @AllArgsConstructor(access = AccessLevel.PRIVATE)
    public static class Property {
        private final String name;
        private final boolean required;
        private final JsonObject definition;

        public static Property ofString(@NonNull String name, @NonNull String description, boolean required) {
            return new Property(
                name,
                required,
                new JsonObject()
                    .put("type", "string")
                    .put("description", description)
            );
        }

        public static Property ofNumber(@NonNull String name, @NonNull String description, boolean required) {
            return new Property(
                name,
                required,
                new JsonObject()
                    .put("type", "number")
                    .put("description", description)
            );
        }

        public static Property ofInteger(@NonNull String name, @NonNull String description, boolean required) {
            return new Property(
                name,
                required,
                new JsonObject()
                    .put("type", "integer")
                    .put("description", description)
            );
        }

        public static Property ofBoolean(@NonNull String name, @NonNull String description, boolean required) {
            return new Property(
                name,
                required,
                new JsonObject()
                    .put("type", "boolean")
                    .put("description", description)
            );
        }

        public static Property ofEnum(@NonNull String name, @NonNull String description, boolean required, @NonNull String... enumValues) {
            return new Property(
                name,
                required,
                new JsonObject()
                    .put("type", "string")
                    .put("description", description)
                    .put("enum", Rson.DEFAULT.toJson(enumValues))
            );
        }

        public static Property ofArray(@NonNull String name, @NonNull String description, boolean required, @NonNull Property itemDefinition) {
            return new Property(
                name,
                required,
                new JsonObject()
                    .put("type", "array")
                    .put("description", description)
                    .put("items", itemDefinition.definition)
            );
        }

        public static Property ofObject(@NonNull String name, @NonNull String description, boolean required, @NonNull Property... fieldDefinitions) {
            return ofObject(name, description, required, List.of(fieldDefinitions));
        }

        public static Property ofObject(@NonNull String name, @NonNull String description, boolean required, @NonNull List<Property> fieldDefinitions) {
            JsonArray nestedRequired = new JsonArray();
            JsonObject nestedProperties = new JsonObject();

            for (Property fieldDefinition : fieldDefinitions) {
                nestedProperties.put(fieldDefinition.name, fieldDefinition.definition);

                if (fieldDefinition.required) {
                    nestedRequired.add(fieldDefinition.name);
                }
            }

            return new Property(
                name,
                required,
                new JsonObject()
                    .put("type", "object")
                    .put("description", description)
                    .put("properties", nestedProperties)
                    .put("required", nestedRequired)
            );
        }

    }

    public static record ToolCall(double confidence, @NonNull JsonObject arguments) {
    }

}
