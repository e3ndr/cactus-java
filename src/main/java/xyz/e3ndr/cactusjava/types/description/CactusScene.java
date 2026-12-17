package xyz.e3ndr.cactusjava.types.description;

/**
 * The {@code scene} section of a description: what kind of place this is, the
 * lighting, surface and background.
 *
 * @implNote The key set is a model-generated, language-dependent subset of the
 *           observed vocabulary ({@code setting}, {@code background},
 *           {@code surface}, {@code lighting}, {@code weather},
 *           {@code time_of_day}, {@code sky}, {@code location},
 *           {@code atmosphere}; verified en + de, 4.2.2) — absent keys are
 *           {@code null}, and a section can be an empty object (e.g.
 *           {@code max_tokens} starves the semantic fields).
 */
public record CactusScene(
    String setting,
    String background,
    String surface,
    String lighting,
    String weather,
    String timeOfDay,
    String sky,
    String location,
    String atmosphere
) {
}
