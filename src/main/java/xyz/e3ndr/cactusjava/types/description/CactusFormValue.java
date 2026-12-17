package xyz.e3ndr.cactusjava.types.description;

import java.util.Map;

/**
 * One filled field of a form (the {@code form} option mode). The wire shape
 * depends on the field kind, so the value is a sealed hierarchy:
 * 
 * <ul>
 * <li>choice fields ({@code {"enum": [...]}}) - {@link CactusChoiceValue}
 * <li>count fields ({@code {"type": "integer", "minimum": n, "maximum": m}}) -
 * {@link CactusCountValue}
 * <li>text fields ({@code {"type": "string"}}) - {@link CactusTextValue}
 * </ul>
 *
 * @implNote Verified live 4.2.2. The engine's error vocabulary names a fourth
 *           kind ("a box linked to a preceding choice") whose wire schema was
 *           not established; such a field cannot be represented here.
 *
 * @see      CactusSceneDescription
 */
public sealed interface CactusFormValue {

    /**
     * A choice field: the selected label + the probability of every label. The
     * probability map can carry an abstention label ({@code "-"}) beyond the
     * supplied enum (verified live).
     */
    record CactusChoiceValue(String value, Map<String, Double> probabilities) implements CactusFormValue {
    }

    /**
     * A count field: the selected integer + the probability of every integer in the
     * bounded range (the probability keys are the stringified integers, verified
     * live).
     */
    record CactusCountValue(int value, Map<String, Double> probabilities) implements CactusFormValue {
    }

    /** a text field: the read string + its single probability (no map) */
    record CactusTextValue(String value, double probability) implements CactusFormValue {
    }

}
