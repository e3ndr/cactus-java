package xyz.e3ndr.cactusjava.types.transcription;

import java.util.List;

import co.casterlabs.rakurai.json.annotating.JsonClass;
import co.casterlabs.rakurai.json.annotating.JsonField;
import lombok.NoArgsConstructor;
import lombok.ToString;

/**
 * Partial state of a streaming transcription session, as returned by
 * {@code cactus_stream_transcribe_process} and
 * {@code cactus_stream_transcribe_stop}.
 *
 * @implNote Wire shape (cactus_runtime 4.2.2, verified live):
 *
 *           <pre>
 * {"text":"...","words":[...],"pending":"...","language":"en","received":2.89,"pass_ms":133.7}
 *           </pre>
 */
@ToString
@JsonClass(exposeAll = true)
@NoArgsConstructor
public final class CactusStreamChunk {

    /** the text finalized so far (may be empty on the first chunk) */
    public final String text = null;

    /** word timestamps for the finalized text */
    @ToString.Exclude
    public final List<CactusWord> words = null;

    /** the in-flight tail that has not been finalized yet */
    public final String pending = null;

    /** the language used for (or detected by) the transcription */
    public final String language = null;

    /** seconds of audio consumed so far */
    public final Double received = null;

    /** duration of this pass in milliseconds */
    @JsonField("pass_ms")
    public final Double passMs = null;

}
