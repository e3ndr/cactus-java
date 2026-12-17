package xyz.e3ndr.cactusjava.types.description;

import java.util.List;

import co.casterlabs.rakurai.json.annotating.JsonClass;
import co.casterlabs.rakurai.json.annotating.JsonField;
import co.casterlabs.rakurai.json.element.JsonObject;
import xyz.e3ndr.cactusjava.util.NoNullSerializer;

/**
 * The options of {@code Cactus.describe}, serialized to the native
 * {@code options_json}. Absent ({@code null}) fields are omitted from the wire
 * (the engine's defaults apply); the engine validates the supplied values and
 * rejects unknown vocabulary.
 *
 * @implNote Wire vocabulary (4.2.2, verified live — the engine's own error
 *           messages):
 *
 *           <ul>
 *           <li>{@code sections} - which of {@code scene, objects, regions,
 *           text, relations, events} to return (lowercase only; absent = all,
 *           plus the reasoning trace). Unknown name - "sections has an unknown
 *           name X".
 *           <li>{@code fields} - which of {@code bbox, score, mask,
 *           position, description} to include per item (absent = all).
 *           <li>{@code mask_format} - {@code largest | merged | polygons |
 *           bitmap} (lowercase only; the engine: "mask_format must be largest,
 *           merged, polygons or bitmap").
 *           <li>{@code conf} / {@code text_conf} - minimum detection scores, "a
 *           number from 0.0 to 1.0" (the engine validates the range).
 *           <li>{@code max_objects} / {@code max_text_lines} - output bounds.
 *           <li>{@code max_tokens} - bounds the semantic decoder (the geometry
 *           heads are unaffected: OCR text and boxes survive a tiny budget; the
 *           scene fields starve first).
 *           <li>{@code form} - the form request mode: an ordered
 *           {@code field name -> spec} map (field order matters — fields are
 *           scored sequentially, later ones conditional on earlier ones).
 *           Specs: choice {@code {"enum": ["stop", "yield"]}}, count
 *           {@code {"type": "integer", "minimum": 0, "maximum": 4}}, text
 *           {@code {"type": "string"}} (all verified live). A fourth kind ("a
 *           box linked to a preceding choice") is named by the engine's error
 *           vocabulary but its wire schema was not established, so it must be
 *           supplied in a hand-built {@link JsonObject} form.
 *           </ul>
 *
 *           Unknown top-level keys are ignored by the engine (verified) — which
 *           is exactly why the {@code @JsonField} wire-name overrides are
 *           load-bearing: a camelCase key is not a typo the engine corrects, it
 *           is an option the engine silently drops.
 */
@JsonClass(exposeAll = true, unsafeInstantiation = true, serializer = NoNullSerializer.class)
public record CactusDescribeOptions(
    /** which sections to return (see the class note), or {@code null} for all */
    List<String> sections,
    /**
     * which fields to include per item (see the class note), or {@code null} for
     * all
     */
    List<String> fields,
    /**
     * {@code largest | merged | polygons | bitmap}, or {@code null} for the default
     */
    @JsonField("mask_format") String maskFormat,
    /** minimum object detection score (0.0-1.0), or {@code null} */
    Double conf,
    /** minimum text detection score (0.0-1.0), or {@code null} */
    @JsonField("text_conf") Double textConf,
    /** maximum number of objects, or {@code null} */
    @JsonField("max_objects") Integer maxObjects,
    /** maximum number of text lines, or {@code null} */
    @JsonField("max_text_lines") Integer maxTextLines,
    /** maximum semantic-decoder tokens, or {@code null} */
    @JsonField("max_tokens") Integer maxTokens,
    /** the ordered form spec (the form request mode), or {@code null} */
    JsonObject form
) {
}
