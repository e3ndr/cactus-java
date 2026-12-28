package xyz.e3ndr.cactusjava.types.transcription;

import co.casterlabs.rakurai.json.annotating.JsonClass;
import lombok.NoArgsConstructor;
import lombok.ToString;

/**
 * A single word with its timestamp and confidence.
 */
@ToString
@JsonClass(exposeAll = true)
@NoArgsConstructor
public final class CactusWord {

    /** the recognized word or punctuation */
    public final String word = null;

    /** confidence, between 0 and 1 */
    public final Double probability = null;

    /** word start offset in seconds */
    public final Double start = null;

    /** word end offset in seconds */
    public final Double end = null;

}
