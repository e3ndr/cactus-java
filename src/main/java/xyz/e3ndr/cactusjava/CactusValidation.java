package xyz.e3ndr.cactusjava;

import java.util.List;

import org.jetbrains.annotations.Nullable;

import co.casterlabs.rakurai.json.annotating.JsonField;

/**
 * The {@code validation} sub-object of the {@code cactus_complete} envelope.
 */
public class CactusValidation {

    @JsonField("ungrounded")
    private List<String> ungrounded;

    @JsonField("negation")
    private Boolean negation;

    @JsonField("rules")
    private List<String> rules;

    /**
     * @return ungrounded claims flagged by the validator
     */
    public @Nullable List<String> getUngrounded() {
        return ungrounded;
    }

    /**
     * @return whether a negation rule fired
     */
    public @Nullable Boolean getNegation() {
        return negation;
    }

    /**
     * @return the validation rules that applied
     */
    public @Nullable List<String> getRules() {
        return rules;
    }

}
