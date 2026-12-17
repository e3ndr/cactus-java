package xyz.e3ndr.cactusjava;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import xyz.e3ndr.cactusjava.test.ModelLoader;
import xyz.e3ndr.cactusjava.types.CactusCompletion;
import xyz.e3ndr.cactusjava.types.CactusRenderResult;
import xyz.e3ndr.cactusjava.types.CactusStreamChunk;
import xyz.e3ndr.cactusjava.types.CactusTool;
import xyz.e3ndr.cactusjava.types.CactusToolCall;
import xyz.e3ndr.cactusjava.types.CactusToolParameters;
import xyz.e3ndr.cactusjava.types.CactusToolProperty;
import xyz.e3ndr.cactusjava.types.CactusTranscription;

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
        assertEquals("The quick brown fox jumps over the lazy dog.", t.text);
        assertEquals("en", t.language);
        assertNotNull(t.ttft_ms);
        assertNotNull(t.decode_tps);
        assertNull(t.words);
    }

    @Test
    void transcribeWithWordTimestampsParsesWords() throws Exception {
        float[] pcm = WavFixture.readF32("phrase.f32.wav");
        CactusTranscription t = Cactus.transcribe(pcm, "en", null, true);
        assertNotNull(t.words);
        assertEquals(9, t.words.size());
        assertEquals("The", t.words.get(0).word);
        assertTrue(t.words.get(0).probability > 0.5);
    }

    @Test
    void streamingSessionProducesFinalChunk() throws Exception {
        float[] pcm = WavFixture.readF32("phrase.f32.wav");
        int half = pcm.length / 2;
        CactusStreamChunk first = Cactus.streamTranscribeProcess(Arrays.copyOf(pcm, half), "en", null);
        assertNotNull(first.pending);
        Cactus.streamTranscribeProcess(Arrays.copyOfRange(pcm, half, pcm.length), "en", null);
        CactusStreamChunk stop = Cactus.streamTranscribeStop();
        assertFalse(stop.text.isEmpty());
        assertFalse(stop.words.isEmpty());
    }

    @Test
    void initThenCompleteReturnsParsedEnvelope() throws Exception {
        Cactus.init(null, null, null);
        CactusCompletion c = Cactus.complete("Say hello in one short sentence.", null, 32);
        assertTrue(c.success);
        assertEquals("call", c.type);
        assertNull(c.error);
        // Needle 3 is an agentic model: with no tools declared, complete
        // returns the empty-call envelope (verified 4.2.2 behavior)
        assertNotNull(c.function_calls);
        assertNotNull(c.reasoning);
        assertNotNull(c.prefill_tps);
    }

    @Test
    void renderValidatesToolCalls() throws Exception {
        CactusToolProperty timezone =
            new CactusToolProperty("string", "The IANA timezone", null, null, null, null);
        CactusTool tool = new CactusTool(
            "get_time",
            "Get the current time",
            new CactusToolParameters("object", Map.of("timezone", timezone), List.of("timezone")));
        Cactus.init("You are a helpful assistant.", List.of(tool), null);
        CactusRenderResult r = Cactus.render(
            "You are a helpful assistant.",
            List.of(tool),
            List.of(new CactusToolCall("get_time", Map.of("timezone", "America/Chicago"))));
        assertTrue(r.valid);
        assertEquals("You are a helpful assistant.", r.system);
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
