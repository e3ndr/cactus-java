package xyz.e3ndr.cactusjava.types.description;

/**
 * A relation from the {@code relations} section: a directed edge between two
 * scene nodes, e.g. the stop sign {@code attached_to} the pole.
 *
 * @implNote The wire carries the node ids ({@code "subject": 2, "predicate":
 *           "attached_to", "object": 4}); JSON cannot represent the circular
 *           references, so the builder resolves them into the actual
 *           {@link CactusSceneNode} instances (objects and regions share one id
 *           namespace). A dangling id (no node with that id) resolves to
 *           {@code null}. An entity with several instances resolves to the
 *           first listed one.
 */
public record CactusRelation(
    /** the node the predicate is about (an object or a region), or {@code null} */
    CactusSceneNode subject,
    /** the open-vocabulary predicate (e.g. "attached_to", "on", "in_front_of") */
    String predicate,
    /** the node the subject relates to, or {@code null} */
    CactusSceneNode object
) {
}
