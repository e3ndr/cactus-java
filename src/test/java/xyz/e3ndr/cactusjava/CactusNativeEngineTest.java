package xyz.e3ndr.cactusjava;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import xyz.e3ndr.cactusjava.util.ModelLoader;
import xyz.e3ndr.cactusjava.util.WavFixture;

/**
 * Integration tests for the low-level {@link CactusNativeEngine} against the
 * bundled 4.2.2 native library and the bundled Whistle (speech) model.
 */
@SuppressWarnings("deprecation")
class CactusNativeEngineTest {

    @BeforeAll
    static void loadSpeechModel() throws Exception {
        CactusNativeEngine.cactusLoad(ModelLoader.readBytes("whistle.cact"));
        CactusNativeEngine.cactusSetThreads(4);
    }

    @Test
    void loadedModelsExposeSpeechModality() {
        int mask = CactusNativeEngine.cactusModels();
        assertTrue((mask & CactusModality.SPEECH.id) != 0);
        assertEquals(0, mask & CactusModality.TEXT.id);
        assertEquals(0, mask & CactusModality.VISION.id);
    }

    @Test
    void transcribeReturnsNativeJson() throws Exception {
        float[] pcm = WavFixture.readF32("phrase.f32.wav");
        String json = CactusNativeEngine.cactusTranscribe(pcm, pcm.length, "en", null, false);
        assertTrue(json.contains("\"text\":\"The quick brown fox jumps over the lazy dog.\""));
        assertTrue(json.contains("\"language\":\"en\""));
    }

    @Test
    void transcribeWithWordTimestamps() throws Exception {
        float[] pcm = WavFixture.readF32("phrase.f32.wav");
        String json = CactusNativeEngine.cactusTranscribe(pcm, pcm.length, "en", null, true);
        assertTrue(json.contains("\"words\""));
        assertTrue(json.contains("\"probability\""));
    }

    @Test
    void streamingSessionFlushes() throws Exception {
        float[] pcm = WavFixture.readF32("phrase.f32.wav");
        int half = pcm.length / 2;
        String first = CactusNativeEngine.cactusStreamTranscribeProcess(Arrays.copyOf(pcm, half), half, "en", null);
        assertTrue(first.contains("\"pending\""));
        CactusNativeEngine.cactusStreamTranscribeProcess(Arrays.copyOfRange(pcm, half, pcm.length), half, "en", null);
        String finalChunk = CactusNativeEngine.cactusStreamTranscribeStop();
        assertTrue(finalChunk.contains("quick brown fox"));
    }

    @Test
    void completeWithoutInitFailsWithLastError() {
        CactusException e = assertThrows(CactusException.class, () -> CactusNativeEngine.cactusComplete("hi", null, 8));
        assertTrue(e.getMessage().contains("cactus_init not called"));
    }

    @Test
    void embedWithoutEmbeddingModelFails() {
        assertThrows(CactusException.class, () -> CactusNativeEngine.cactusEmbed("hello", null));
    }

    @Test
    void resetDoesNotThrow() {
        assertDoesNotThrow(CactusNativeEngine::cactusReset);
    }

    @Test
    void tooSmallBufferErrorParsesExactCount() {
        assertEquals(
            Integer.valueOf(106),
            CactusNativeEngine.parseNeededBytes("output buffer is too small: 106 bytes needed")
        );
        assertNull(CactusNativeEngine.parseNeededBytes("embedding output buffer is too small"));
        assertNull(CactusNativeEngine.parseNeededBytes(null));
    }

}
