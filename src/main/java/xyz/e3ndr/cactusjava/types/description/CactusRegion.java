package xyz.e3ndr.cactusjava.types.description;

import java.util.List;

import co.casterlabs.rakurai.json.element.JsonObject;

/**
 * One area from the {@code regions} section: a named part of the scene (a wall,
 * the pavement, a background) without instance geometry — no box, no score, no
 * mask.
 *
 * @implNote Wire shape (4.2.2, verified live):
 *
 *           <pre>
 * {"id":8,"name":"chair","position":"right","description":{"color":"white","material":"fabric"}}
 *           </pre>
 *
 *           Region ids continue the object numbering (one global entity
 *           namespace — relations may reference either).
 */
public record CactusRegion(
    int id,
    String name,
    String position,
    /** open attribute map, or {@code null} */
    JsonObject description,
    /** the relations that reference this node (wired both directions) */
    List<CactusRelation> relations
) implements CactusSceneNode {
}
