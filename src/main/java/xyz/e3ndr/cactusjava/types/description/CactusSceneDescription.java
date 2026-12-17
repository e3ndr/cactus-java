package xyz.e3ndr.cactusjava.types.description;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import co.casterlabs.rakurai.json.element.JsonArray;
import co.casterlabs.rakurai.json.element.JsonElement;
import co.casterlabs.rakurai.json.element.JsonObject;
import lombok.ToString;

/**
 * The parsed output of {@code Cactus.describe}: a scene graph the caller can
 * navigate directly.
 *
 * <p>
 * The wire record cannot represent circular references (JSON), so relations
 * carry the node <em>ids</em>; the graph is instead constructed by hand by
 * walking the wire tree (two passes: materialize the nodes, then resolve the
 * references into the actual node instances and wire the back-edges). These
 * types are therefore deserialization-only — there is no serialization path, by
 * design.
 *
 * @implNote Wire record (cactus_runtime 4.2.2, verified live on the released
 *           Mirage weights):
 *
 *           <pre>
 *   
 * {"scene":{"setting":"suburban street",...},
 *  "objects":[{"id":2,"name":"stop sign","bbox":[378,237,644,437],"score":0.643,
 *              "mask":[...],"position":"center","description":{"color":"red","shape":"octagonal"}},...],
 *  "regions":[{"id":6,"name":"building","position":"background right","description":{"color":"white"}}],
 *  "text":[{"string":"ARRÉT","bbox":[364,296,660,379],"score":0.857}],
 *  "relations":[{"subject":2,"predicate":"attached_to","object":4}],
 *  "events":[],
 *  "reasoning":"lang: en | ... | ..."}
 *           </pre>
 *
 *           Sections can be trimmed with the {@code sections} option; the form
 *           request mode returns {@code form} alone. Objects and regions share
 *           one id namespace, and a relation may reference either. The
 *           {@code reasoning} trace is generated text — it deserves the same
 *           scrutiny as the rest of the record.
 */
@ToString
public final class CactusSceneDescription {

    /** the scene section, or {@code null} when not requested/absent */
    public final CactusScene scene;

    /** the detected instances (entities can span several) */
    public final List<CactusDetectedObject> objects;

    /** the named areas of the scene (no instance geometry) */
    public final List<CactusRegion> regions;

    /** the read text regions (the built-in reader; Latin script only) */
    public final List<CactusTextRegion> text;

    /** the wired relations (subject/object = the referenced nodes) */
    public final List<CactusRelation> relations;

    /** the depicted actions; the wire shape was not established (observed empty) */
    public final List<JsonObject> events;

    /** the pipe-joined reasoning trace, or {@code null} */
    public final String reasoning;

    /** the filled form in form order (form request mode only), or {@code null} */
    public final Map<String, CactusFormValue> form;

    CactusSceneDescription(
        CactusScene scene,
        List<CactusDetectedObject> objects,
        List<CactusRegion> regions,
        List<CactusTextRegion> text,
        List<CactusRelation> relations,
        List<JsonObject> events,
        String reasoning,
        Map<String, CactusFormValue> form
    ) {
        this.scene = scene;
        this.objects = objects;
        this.regions = regions;
        this.text = text;
        this.relations = relations;
        this.events = events;
        this.reasoning = reasoning;
        this.form = form;
    }

    /**
     * Walks the wire tree into the object graph: pass 1 materializes the nodes
     * (objects + regions, one registry over the shared id namespace), pass 2
     * resolves the relation references into node instances and wires the back-edges
     * (an entity with several instances resolves to the first listed one; a
     * dangling id resolves to {@code null}).
     */
    public static CactusSceneDescription fromJson(JsonObject root) {
        Map<Integer, List<CactusSceneNode>> nodesById = new LinkedHashMap<>();
        List<CactusDetectedObject> objects = new ArrayList<>();
        if (root.containsKey("objects")) {
            for (JsonElement element : root.getArray("objects")) {
                JsonObject o = element.getAsObject();
                CactusDetectedObject node = new CactusDetectedObject(
                    o.getNumber("id").intValue(),
                    o.getString("name"),
                    bboxOf(o),
                    o.containsKey("score") ? o.getNumber("score").doubleValue() : null,
                    maskOf(o),
                    o.containsKey("position") ? o.getString("position") : null,
                    o.containsKey("description") ? o.getObject("description") : null,
                    new ArrayList<>()
                );
                objects.add(node);
                nodesById.computeIfAbsent(node.id(), key -> new ArrayList<>()).add(node);
            }
        }
        List<CactusRegion> regions = new ArrayList<>();
        if (root.containsKey("regions")) {
            for (JsonElement element : root.getArray("regions")) {
                JsonObject r = element.getAsObject();
                CactusRegion node = new CactusRegion(
                    r.getNumber("id").intValue(),
                    r.getString("name"),
                    r.containsKey("position") ? r.getString("position") : null,
                    r.containsKey("description") ? r.getObject("description") : null,
                    new ArrayList<>()
                );
                regions.add(node);
                nodesById.computeIfAbsent(node.id(), key -> new ArrayList<>()).add(node);
            }
        }
        List<CactusTextRegion> texts = new ArrayList<>();
        if (root.containsKey("text")) {
            for (JsonElement element : root.getArray("text")) {
                JsonObject t = element.getAsObject();
                texts.add(
                    new CactusTextRegion(
                        t.getString("string"),
                        bboxOf(t),
                        t.containsKey("score") ? t.getNumber("score").doubleValue() : null
                    )
                );
            }
        }
        List<CactusRelation> relations = new ArrayList<>();
        if (root.containsKey("relations")) {
            for (JsonElement element : root.getArray("relations")) {
                JsonObject r = element.getAsObject();
                CactusSceneNode subject = firstOf(nodesById.get(r.getNumber("subject").intValue()));
                CactusSceneNode object = firstOf(nodesById.get(r.getNumber("object").intValue()));
                CactusRelation relation = new CactusRelation(subject, r.getString("predicate"), object);
                relations.add(relation);
                if (subject != null) {
                    subject.relations().add(relation);
                }
                if (object != null) {
                    object.relations().add(relation);
                }
            }
        }
        List<JsonObject> events = new ArrayList<>();
        if (root.containsKey("events")) {
            for (JsonElement element : root.getArray("events")) {
                events.add(element.getAsObject());
            }
        }
        return new CactusSceneDescription(
            root.containsKey("scene") ? sceneOf(root.getObject("scene")) : null,
            List.copyOf(objects),
            List.copyOf(regions),
            List.copyOf(texts),
            List.copyOf(relations),
            List.copyOf(events),
            root.containsKey("reasoning") ? root.getString("reasoning") : null,
            root.containsKey("form") ? formOf(root.getObject("form")) : null
        );
    }

    private static CactusScene sceneOf(JsonObject s) {
        return new CactusScene(
            strOf(s, "setting"),
            strOf(s, "background"),
            strOf(s, "surface"),
            strOf(s, "lighting"),
            strOf(s, "weather"),
            strOf(s, "time_of_day"),
            strOf(s, "sky"),
            strOf(s, "location"),
            strOf(s, "atmosphere")
        );
    }

    private static int[] bboxOf(JsonObject o) {
        return o.containsKey("bbox") ? intsOf(o.getArray("bbox")) : null;
    }

    private static CactusMask maskOf(JsonObject o) {
        if (!o.containsKey("mask")) {
            return null;
        }
        JsonElement mask = o.get("mask");
        if (mask.isJsonObject()) {
            JsonObject bitmap = mask.getAsObject();
            return new CactusMask(null, null, intsOf(bitmap.getArray("size")), intsOf(bitmap.getArray("counts")));
        }
        JsonArray array = mask.getAsArray();
        if (!array.isEmpty() && array.get(0).isJsonArray()) {
            int[][] polygons = new int[array.size()][];
            for (int i = 0; i < array.size(); i++) {
                polygons[i] = intsOf(array.getArray(i));
            }
            return new CactusMask(null, polygons, null, null);
        }
        return new CactusMask(intsOf(array), null, null, null);
    }

    private static Map<String, CactusFormValue> formOf(JsonObject form) {
        Map<String, CactusFormValue> values = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> entry : form.entrySet()) {
            JsonObject field = entry.getValue().getAsObject();
            if (field.containsKey("probabilities")) {
                Map<String, Double> probabilities = new LinkedHashMap<>();
                for (Map.Entry<String, JsonElement> p : field.getObject("probabilities").entrySet()) {
                    probabilities.put(p.getKey(), p.getValue().getAsNumber().doubleValue());
                }
                JsonElement value = field.get("value");
                if (value.isJsonString()) {
                    values.put(entry.getKey(), new CactusFormValue.CactusChoiceValue(value.getAsString(), probabilities));
                } else {
                    values.put(entry.getKey(), new CactusFormValue.CactusCountValue(value.getAsNumber().intValue(), probabilities));
                }
            } else if (field.containsKey("probability")) {
                values.put(
                    entry.getKey(), new CactusFormValue.CactusTextValue(
                        field.getString("value"),
                        field.getNumber("probability").doubleValue()
                    )
                );
            }
            // a field with neither (the unestablished box kind) cannot be represented and
            // is skipped
        }
        return values;
    }

    private static CactusSceneNode firstOf(List<CactusSceneNode> nodes) {
        return nodes == null || nodes.isEmpty() ? null : nodes.get(0);
    }

    private static int[] intsOf(JsonArray array) {
        int[] out = new int[array.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = array.getNumber(i).intValue();
        }
        return out;
    }

    private static String strOf(JsonObject o, String key) {
        return o.containsKey(key) ? o.getString(key) : null;
    }

}
