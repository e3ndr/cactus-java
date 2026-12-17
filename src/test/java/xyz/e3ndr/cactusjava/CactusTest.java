package xyz.e3ndr.cactusjava;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import co.casterlabs.rakurai.json.element.JsonObject;
import xyz.e3ndr.cactusjava.test.ModelLoader;

/**
 * Integration tests for the idiomatic {@link Cactus} wrapper against the
 * bundled 4.2.2 native library and the bundled Whistle (speech) + Needle 3
 * (text) models.
 */
class CactusTest {

    @BeforeAll
    static void loadModels() throws Exception {
        Cactus.loadModel(ModelLoader.readBytes("whistle.cact"));
        Cactus.loadModel(ModelLoader.readBytes("needle3.cact"));
        Cactus.setThreads(4);
    }

    @Test
    void loadedModalitiesAreSpeechAndText() {
        Set<CactusModality> loaded = Cactus.loadedModalities();
        assertTrue(loaded.contains(CactusModality.SPEECH));
        assertTrue(loaded.contains(CactusModality.TEXT));
        assertFalse(loaded.contains(CactusModality.VISION));
        assertTrue(Cactus.isLoaded(CactusModality.SPEECH));
    }

    @Test
    void transcribeParsesNativeJson() throws Exception {
        float[] pcm = WavFixture.readF32("phrase.f32.wav");
        CactusTranscription t = Cactus.transcribe(pcm, "en", null, false);
        assertEquals("The quick brown fox jumps over the lazy dog.", t.getText());
        assertEquals("en", t.getLanguage());
        assertNotNull(t.getTtftMs());
        assertNotNull(t.getDecodeTps());
        assertNull(t.getWords());
    }

    @Test
    void transcribeWithWordTimestampsParsesWords() throws Exception {
        float[] pcm = WavFixture.readF32("phrase.f32.wav");
        CactusTranscription t = Cactus.transcribe(pcm, "en", null, true);
        assertNotNull(t.getWords());
        assertEquals(9, t.getWords().size());
        assertEquals("The", t.getWords().get(0).getWord());
        assertTrue(t.getWords().get(0).getProbability() > 0.5);
    }

    @Test
    void streamingSessionProducesFinalChunk() throws Exception {
        float[] pcm = WavFixture.readF32("phrase.f32.wav");
        int half = pcm.length / 2;
        CactusStreamChunk first = Cactus.streamTranscribeProcess(Arrays.copyOf(pcm, half), "en", null);
        assertNotNull(first.getPending());
        Cactus.streamTranscribeProcess(Arrays.copyOfRange(pcm, half, pcm.length), "en", null);
        CactusStreamChunk stop = Cactus.streamTranscribeStop();
        assertFalse(stop.getText().isEmpty());
        assertFalse(stop.getWords().isEmpty());
    }

    @Test
    void initThenCompleteReturnsParsedEnvelope() throws Exception {
        Cactus.init(null, null, null);
        CactusCompletion c = Cactus.complete("Say hello in one short sentence.", null, 32);
        assertTrue(c.getSuccess());
        assertEquals("call", c.getType());
        assertNull(c.getError());
        // Needle 3 is an agentic model: with no tools declared, complete
        // returns the empty-call envelope (verified 4.2.2 behavior)
        assertNotNull(c.getFunctionCalls());
        assertNotNull(c.getReasoning());
        assertNotNull(c.getPrefillTps());
    }

    @Test
    void renderValidatesToolCalls() throws Exception {
        JsonObject props = new JsonObject();
        props.put("timezone", "string");
        JsonObject parameters = new JsonObject();
        parameters.put("type", "object");
        parameters.put("properties", props);
        CactusTool tool = new CactusTool("get_time", "Get the current time", parameters);
        Cactus.init("You are a helpful assistant.", List.of(tool), null);
        CactusRenderResult r = Cactus.render(
            "You are a helpful assistant.",
            List.of(tool),
            List.of(new CactusToolCall("get_time", new JsonObject()))
        );
        assertTrue(r.getValid());
        assertEquals("You are a helpful assistant.", r.getSystem());
    }

    @Test
    void embedReturnsNativeDimension() throws Exception {
        float[] embedding = Cactus.embed("hello world", null);
        assertEquals(3072, embedding.length);
        boolean anyNonZero = false;
        for (float v : embedding) {
            anyNonZero |= v != 0f;
        }
        assertTrue(anyNonZero);
    }

}
