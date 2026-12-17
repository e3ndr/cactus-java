package xyz.e3ndr.cactusjava.types.description;

import java.util.List;

import co.casterlabs.rakurai.json.element.JsonObject;

/**
 * One detected instance from the {@code objects} section: a name, a box, a
 * score, optionally a mask, and an open attribute map.
 *
 * @implNote Wire shape (4.2.2, verified live):
 *
 *           <pre>
 * {"id":2,"name":"stop sign","bbox":[378,237,644,437],"score":0.643,
 *  "mask":[376,293,...],"position":"center","description":{"color":"red","shape":"octagonal"}}
 *           </pre>
 *
 *           Instances of one entity share the {@code id} (two trees = two
 *           entries, both {@code id: 1}). The box uses the 0-1000 coordinate
 *           scale relative to the image. Which fields are present depends on
 *           the requested {@code fields} option; absent fields are
 *           {@code null}. The graph edges ({@link #relations()}) are wired by
 *           the builder, not the wire.
 */
public record CactusDetectedObject(
    int id,
    String name,
    /** box as {@code [x0, y0, x1, y1]} on the 0-1000 scale, or {@code null} */
    int[] bbox,
    /** the detection score, or {@code null} */
    Double score,
    /** the segmentation mask, or {@code null} */
    CactusMask mask,
    String position,
    /**
     * open attribute map (color, shape, material, state, text, ...), or
     * {@code null}
     */
    JsonObject description,
    /** the relations that reference this node (wired both directions) */
    List<CactusRelation> relations
) implements CactusSceneNode {
}
