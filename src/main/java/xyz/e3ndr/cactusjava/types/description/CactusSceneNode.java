package xyz.e3ndr.cactusjava.types.description;

import java.util.List;

/**
 * A node of the described scene graph: a detected {@link CactusDetectedObject}
 * or a {@link CactusRegion}. Nodes are addressed by the entity {@link #id()}
 * that the wire references use (a relation's {@code subject}/{@code object}
 * fields name nodes from the combined object+region namespace).
 *
 * @apiNote The graph is circular (nodes carry the relations that reference
 *          them) and is constructed by hand from the wire record — these types
 *          are deserialization-only and not meant for serialization or
 *          {@code toString()} logging.
 */
public interface CactusSceneNode {

    /** the entity id this node belongs to (instances of one entity share it) */
    int id();

    /** the model-generated name (open vocabulary, e.g. "stop sign") */
    String name();

    /** the relations that reference this node (wired both directions) */
    List<CactusRelation> relations();

}
