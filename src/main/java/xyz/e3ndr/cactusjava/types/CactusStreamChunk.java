package xyz.e3ndr.cactusjava.types;

import java.util.List;

import co.casterlabs.rakurai.json.annotating.JsonClass;
import lombok.NoArgsConstructor;

/**
 * Partial state of a streaming transcription session, as returned by
 * {@code cactus_stream_transcribe_process} and
 * {@code cactus_stream_transcribe_stop}.
 *
 * <p>
 * Wire shape (cactus_runtime 4.2.2, verified live):
 *
 * <pre>
 * {"text":"...","words":[...],"pending":"...","language":"en","received":2.89,"pass_ms":133.7}
 * </pre>
 */
@JsonClass(exposeAll = true)
@NoArgsConstructor
public final class CactusStreamChunk {

    /** the text finalized so far (may be empty on the first chunk) */
    public final String text = null;

    /** word timestamps for the finalized text */
    public final List<CactusWord> words = null;

    /** the in-flight tail that has not been finalized yet */
    public final String pending = null;

    /** the language used for (or detected by) the transcription */
    public final String language = null;

    /** seconds of audio consumed so far */
    public final Double received = null;

    /** duration of this pass in milliseconds */
    public final Double pass_ms = null;

}
