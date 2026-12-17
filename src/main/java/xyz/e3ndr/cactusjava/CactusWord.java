package xyz.e3ndr.cactusjava;

import org.jetbrains.annotations.Nullable;

import co.casterlabs.rakurai.json.annotating.JsonField;
import lombok.NonNull;

/**
 * A single word with its timestamp and confidence, as produced by the native
 * transcription JSON ({@code words} array entries).
 */
public class CactusWord {

    @JsonField("word")
    private String word;

    @JsonField("start")
    private double start;

    @JsonField("end")
    private double end;

    @JsonField("probability")
    private double probability;

    /**
     * The recognized word (punctuation kept as emitted by the engine).
     *
     * @return the word
     */
    public @NonNull String getWord() {
        return word;
    }

    /**
     * @return word start offset in seconds
     */
    public double getStart() {
        return start;
    }

    /**
     * @return word end offset in seconds
     */
    public double getEnd() {
        return end;
    }

    /**
     * @return confidence in {@code [0, 1]}
     */
    public double getProbability() {
        return probability;
    }

}
