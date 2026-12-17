package xyz.e3ndr.cactusjava.types.description;

/**
 * A segmentation mask, in whatever shape the requested {@code mask_format}
 * option produced. Exactly one of the four components is non-{@code null}.
 *
 * @implNote Wire shapes (4.2.2, verified live; the engine's own vocabulary is
 *           {@code largest, merged, polygons or bitmap}):
 *
 *           <ul>
 *           <li>{@code largest} / {@code merged} / the default: one flat
 *           {@code [x, y, x, y, ...]} outline, 0-1000 scale -
 *           {@link #outline()}
 *           <li>{@code polygons}: all separate pieces, each a flat outline -
 *           {@link #polygons()}
 *           <li>{@code bitmap}: a run-length encoded bitmap -
 *           {@link #bitmapSize()} ({@code [width, height]} in image pixels) +
 *           {@link #bitmapRuns()} (row-run {@code x, length} pairs, last run
 *           ends the bitmap)
 *           </ul>
 */
public record CactusMask(
    /**
     * the flat outline ({@code [x, y, x, y, ...]}, 0-1000 scale), or {@code null}
     */
    int[] outline,
    /** the separate piece outlines, or {@code null} */
    int[][] polygons,
    /** the bitmap {@code [width, height]} in image pixels, or {@code null} */
    int[] bitmapSize,
    /** the bitmap run-length pairs ({@code x, length}), or {@code null} */
    int[] bitmapRuns
) {
}
