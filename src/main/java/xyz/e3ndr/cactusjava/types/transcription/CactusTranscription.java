package xyz.e3ndr.cactusjava.types.transcription;

import java.util.List;

import co.casterlabs.rakurai.json.annotating.JsonClass;
import co.casterlabs.rakurai.json.annotating.JsonField;
import lombok.NoArgsConstructor;

/**
 * Result of a transcription call.
 *
 * @implNote Wire shape (cactus_runtime 4.2.2, verified live):
 * 
 *           <pre>
 * {"text":"...","language":"en","words":[...]?,"ttft_ms":46.9,"decode_tps":214.4}
 *           </pre>
 */
@JsonClass(exposeAll = true)
@NoArgsConstructor
public final class CactusTranscription {

    /** the transcribed text in full */
    public final String text = null;

    /** the language used for (or detected by) the transcription */
    public final String language = null;

    /** per-word timestamps */
    public final List<CactusWord> words = null;

    /** time to first token in milliseconds */
    @JsonField("ttft_ms")
    public final Double timeToFirstTokenMs = null;

    /** decode speed in tokens per second */
    @JsonField("decode_tps")
    public final Double decodeTps = null;

}
