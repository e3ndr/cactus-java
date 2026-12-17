package xyz.e3ndr.cactusjava;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import co.casterlabs.rakurai.json.Rson;
import xyz.e3ndr.cactusjava.types.CactusCompletion;
import xyz.e3ndr.cactusjava.types.CactusTool;
import xyz.e3ndr.cactusjava.types.CactusToolParameters;
import xyz.e3ndr.cactusjava.types.CactusToolProperty;

/**
 * Pure Rson tests for the {@code .types} data models (no native library
 * required): user-type serialization with the fully typed parameters, the
 * {@code enum} wire-name override, and reflective deserialization into
 * final fields (both shapes).
 */
class CactusTypesTest {

    @Test
    void toolSerializesWithFullyTypedParameters() {
        CactusToolProperty timezone =
            new CactusToolProperty("string", "The IANA timezone", null, null, null, null);
        CactusTool tool = new CactusTool(
            "get_time",
            "Get the current time",
            new CactusToolParameters("object", Map.of("timezone", timezone), List.of("timezone")));
        String json = Rson.DEFAULT.toJson(List.of(tool)).toString();
        assertTrue(json.contains("\"name\":\"get_time\""));
        assertTrue(json.contains("\"description\":\"Get the current time\""));
        assertTrue(json.contains("\"type\":\"object\""));
        assertTrue(json.contains("\"properties\""));
        assertTrue(json.contains("\"required\":[\"timezone\"]"));
        assertTrue(json.contains("\"description\":\"The IANA timezone\""));
        assertFalse(json.contains(":null"), "null fields must be omitted from the wire json: " + json);
    }

    @Test
    void enumFieldUsesTheWireKeyword() {
        CactusToolProperty kind =
            new CactusToolProperty("string", "The kind", null, null, null, List.of("a", "b"));
        String json = Rson.DEFAULT.toJson(kind).toString();
        assertTrue(json.contains("\"enum\":[\"a\",\"b\"]"));
        assertFalse(json.contains("enumValues"));
    }

    @Test
    void completionEnvelopeDeserializesIntoFinalFields() throws Exception {
        String json = """
            {"type":"call","success":true,"error":null,"error_code":null,"reason":null,
             "function_calls":[],"suppressed_calls":[],"reasoning":"no tools declared, returning the empty call",
             "confidence":1.0,"prefill_tps":360.5,"decode_tps":220.9,"peak_ram_mb":193.2,
             "validation":{"ungrounded":[],"negation":false,"rules":["unstated optional"]}}""";
        CactusCompletion c = Rson.DEFAULT.fromJson(json, CactusCompletion.class);
        assertEquals("call", c.type);
        assertTrue(c.success);
        assertNotNull(c.function_calls);
        assertTrue(c.function_calls.isEmpty());
        assertEquals(220.9, c.decode_tps, 0.001);
        assertEquals(193.2, c.peak_ram_mb, 0.001);
        assertNotNull(c.validation);
        assertEquals(List.of("unstated optional"), c.validation.rules);
        assertFalse(c.validation.negation);
    }

    @Test
    void userTypesDeserializeViaUnsafeInstantiation() throws Exception {
        String json = """
            {"name":"get_time","description":"Get the current time",
             "parameters":{"type":"object",
                           "properties":{"timezone":{"type":"string","description":"The IANA timezone"}},
                           "required":["timezone"]}}""";
        CactusTool tool = Rson.DEFAULT.fromJson(json, CactusTool.class);
        assertEquals("get_time", tool.name);
        assertNotNull(tool.parameters);
        assertEquals("object", tool.parameters.type);
        assertNotNull(tool.parameters.properties.get("timezone"));
        assertEquals("string", tool.parameters.properties.get("timezone").type);
        assertEquals(List.of("timezone"), tool.parameters.required);
    }

}
