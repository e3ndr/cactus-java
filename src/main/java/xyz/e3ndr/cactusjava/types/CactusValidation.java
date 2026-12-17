package xyz.e3ndr.cactusjava.types;

import java.util.List;

import co.casterlabs.rakurai.json.annotating.JsonClass;
import lombok.NoArgsConstructor;

/**
 * The {@code validation} sub-object of the {@code cactus_complete} envelope.
 */
@JsonClass(exposeAll = true)
@NoArgsConstructor
public final class CactusValidation {

    /** ungrounded claims flagged by the validator */
    public final List<String> ungrounded = null;

    /** whether a negation rule fired */
    public final Boolean negation = null;

    /** the validation rules that applied */
    public final List<String> rules = null;

}
