package xyz.e3ndr.cactusjava.types.description;

/**
 * One read text region from the {@code text} section (the built-in reader;
 * Latin script only).
 *
 * @implNote Wire shape (4.2.2, verified live):
 *
 *           <pre>
 * {"string":"ARRÉT","bbox":[364,296,660,379],"score":0.857}
 *           </pre>
 */
public record CactusTextRegion(
    String string,
    /** box as {@code [x0, y0, x1, y1]} on the 0-1000 scale, or {@code null} */
    int[] bbox,
    /** the detection score, or {@code null} */
    Double score
) {
}
