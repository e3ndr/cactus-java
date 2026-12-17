package xyz.e3ndr.cactusjava.types;

import co.casterlabs.rakurai.json.annotating.JsonClass;
import lombok.NoArgsConstructor;

/**
 * A single word with its timestamp and confidence, as produced by the native
 * transcription JSON ({@code words} array entries).
 */
@JsonClass(exposeAll = true)
@NoArgsConstructor
public final class CactusWord {

    /** the recognized word (punctuation kept as emitted by the engine) */
    public final String word = null;

    /** word start offset in seconds */
    public final Double start = null;

    /** word end offset in seconds */
    public final Double end = null;

    /** confidence in {@code [0, 1]} */
    public final Double probability = null;

}
