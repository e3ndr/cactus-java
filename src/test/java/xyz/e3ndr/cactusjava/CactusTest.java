package xyz.e3ndr.cactusjava;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import co.casterlabs.rakurai.json.Rson;
import co.casterlabs.rakurai.json.element.JsonObject;
import xyz.e3ndr.cactusjava.types.chat.CactusTool;
import xyz.e3ndr.cactusjava.types.chat.CactusTurn;
import xyz.e3ndr.cactusjava.types.description.CactusDescribeOptions;
import xyz.e3ndr.cactusjava.types.description.CactusRelation;
import xyz.e3ndr.cactusjava.types.description.CactusSceneDescription;
import xyz.e3ndr.cactusjava.types.transcription.CactusStreamChunk;
import xyz.e3ndr.cactusjava.types.transcription.CactusTranscription;
import xyz.e3ndr.cactusjava.types.transcription.CactusWord;
import xyz.e3ndr.cactusjava.util.ModelLoader;
import xyz.e3ndr.cactusjava.util.WavFixture;

/**
 * Integration tests for the idiomatic {@link Cactus} wrapper against the
 * bundled 4.2.2 native library and the bundled Whistle (speech), Needle 3
 * (text) and Mirage (vision) models.
 */
class CactusTest {

    @BeforeAll
    static void loadModels() throws Exception {
        Cactus.loadModel(ModelLoader.readBytes("whistle.cact"));
        Cactus.loadModel(ModelLoader.readBytes("needle3.cact"));
        Cactus.loadModel(ModelLoader.readBytes("mirage.cact"));
        Cactus.setThreads(4);
    }

    @Test
    void loadedModalitiesAreSpeechTextAndVision() {
        Set<CactusModality> loaded = Cactus.loadedModalities();
        assertTrue(loaded.contains(CactusModality.SPEECH));
        assertTrue(loaded.contains(CactusModality.TEXT));
        assertTrue(loaded.contains(CactusModality.VISION));
        assertTrue(Cactus.isLoaded(CactusModality.SPEECH));
    }

    @Test
    void transcribeParsesNativeJson() throws Exception {
        float[] pcm = WavFixture.readF32("phrase.f32.wav");
        CactusTranscription t = Cactus.transcribe(pcm, "en", null, false);
        assertEquals("The quick brown fox jumps over the lazy dog.", t.text);
        assertEquals("en", t.language);
        assertNotNull(t.timeToFirstTokenMs);
        assertNotNull(t.decodeTps);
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

    @SuppressWarnings("deprecation")
    @Test
    void streamingSessionProducesFinalChunk() throws Exception {
        float[] pcm = WavFixture.readF32("phrase.f32.wav");
        int half = pcm.length / 2;
        try (CactusTranscriber transcriber = Cactus.startStreamingTranscription("en", null)) {
            CactusStreamChunk first = transcriber.process(Arrays.copyOf(pcm, half), half);
            assertNotNull(first);
            assertFalse(first.pending.isEmpty());
            transcriber.process(Arrays.copyOfRange(pcm, half, pcm.length), half);
            CactusStreamChunk stop = transcriber.stop();
            assertNotNull(stop);
            assertFalse(stop.text.isEmpty());
            assertFalse(stop.words.isEmpty());
        }
    }

    @Test
    void trickStreamingFastPassThenRefine() throws Exception {
        int rate = 16000;
        float[] phrase = WavFixture.readF32("phrase.f32.wav");
        float[] pcm = Arrays.copyOf(phrase, Math.max(phrase.length, 6 * rate + 123));

        CactusTrickTranscriber transcriber = Cactus.startTrickTranscription("en", null, true);
        try (transcriber) {
            assertThrows(IndexOutOfBoundsException.class, () -> transcriber.process(pcm, -1));
            assertThrows(IndexOutOfBoundsException.class, () -> transcriber.process(pcm, pcm.length + 1));

            float[] chunk = new float[rate];
            String preview = null;
            for (int offset = 0; offset < pcm.length; offset += rate) {
                int length = Math.min(rate, pcm.length - offset);
                System.arraycopy(pcm, offset, chunk, 0, length);
                String update = transcriber.process(chunk, length);
                if (update != null) {
                    preview = update;
                }
                Arrays.fill(chunk, 0f); // callers may reuse their input buffer
            }
            assertNotNull(preview);
            assertFalse(preview.isEmpty());
            assertNull(transcriber.process(chunk, 0));

            // the final commit flushes the retained tail into the accumulated partial
            String finalFlush = transcriber.commit();
            assertNotNull(finalFlush);
            assertFalse(finalFlush.isEmpty());
        }
        assertThrows(IllegalStateException.class, () -> transcriber.process(pcm, 0));
    }

    @Test
    void trickWholeBatchFeedPreviewsOnlyTheRetainedTail() throws Exception {
        int rate = 16000;
        float[] phrase = WavFixture.readF32("phrase.f32.wav");
        float[] pcm = Arrays.copyOf(phrase, Math.max(phrase.length, 6 * rate + 123));

        String wholePreview;
        try (CactusTrickTranscriber transcriber = Cactus.startTrickTranscription("en", null, true)) {
            wholePreview = transcriber.process(pcm, pcm.length);
            assertNotNull(wholePreview);
            assertFalse(wholePreview.isEmpty());
            assertNotNull(transcriber.commit());
        }

        // the ring retains only the last 5s: a 6s batch feed evicts the head audio
        // before its passes can run, so its preview differs from the 1s-chunk feed's
        // (which previews the head as it scrolls through the ring)
        String chunkPreview = null;
        try (CactusTrickTranscriber transcriber = Cactus.startTrickTranscription("en", null, true)) {
            float[] chunk = new float[rate];
            for (int offset = 0; offset < pcm.length; offset += rate) {
                int length = Math.min(rate, pcm.length - offset);
                System.arraycopy(pcm, offset, chunk, 0, length);
                String update = transcriber.process(chunk, length);
                if (update != null) {
                    chunkPreview = update;
                }
            }
            transcriber.commit();
        }
        assertNotNull(chunkPreview);
        assertNotEquals(wholePreview, chunkPreview);
    }

    @Test
    void trickCommitFinalizesVadSegments() throws Exception {
        int rate = 16000;
        float[] phrase = WavFixture.readF32("phrase.f32.wav");

        CactusTrickTranscriber transcriber = Cactus.startTrickTranscription("en", null, true);
        try (transcriber) {
            assertNull(transcriber.commit()); // a fresh session has nothing to commit

            float[] chunk = new float[rate];
            // segment 1: the first 2s
            for (int i = 0; i < 2; i++) {
                int length = Math.min(rate, phrase.length - i * rate);
                System.arraycopy(phrase, i * rate, chunk, 0, length);
                transcriber.process(chunk, length);
                Arrays.fill(chunk, 0f);
            }
            String first = transcriber.commit();
            assertNotNull(first);
            assertFalse(first.isEmpty());
            assertEquals(first, transcriber.commit()); // nothing new pending: idempotent

            // segment 2: the rest
            for (int offset = 2 * rate; offset < phrase.length; offset += rate) {
                int length = Math.min(rate, phrase.length - offset);
                System.arraycopy(phrase, offset, chunk, 0, length);
                transcriber.process(chunk, length);
                Arrays.fill(chunk, 0f);
            }
            String second = transcriber.commit();
            assertNotNull(second);
            assertNotEquals(first, second); // segment 2's words joined the accumulated partial

            // a third commit with nothing pending re-renders the same partial
            assertEquals(second, transcriber.commit());
        }
        assertThrows(IllegalStateException.class, () -> transcriber.commit());
    }

    @Test
    void trickAutoCommitsWhenTheWindowFills() throws Exception {
        int rate = 16000;
        float[] phrase = WavFixture.readF32("phrase.f32.wav");
        float[] pcm = Arrays.copyOf(phrase, Math.max(phrase.length, 6 * rate + 123));

        try (CactusTrickTranscriber transcriber = Cactus.startTrickTranscription("en", null, true)) {
            float[] chunk = new float[rate];
            String preview = null;
            for (int offset = 0; offset < pcm.length; offset += rate) {
                int length = Math.min(rate, pcm.length - offset);
                System.arraycopy(pcm, offset, chunk, 0, length);
                String update = transcriber.process(chunk, length);
                if (update != null) {
                    preview = update;
                }
                Arrays.fill(chunk, 0f);
            }
            assertNotNull(preview);
            // the 5th chunk filled the window, so the 6th chunk committed the first
            // 5 s block before appending: the ring holds only the final 1 s + 123 tail
            assertEquals(pcm.length - 5 * rate, ringSize(transcriber));
            // committed words persist - the tail is silence, so the final commit
            // re-renders the same preview
            String finalFlush = transcriber.commit();
            assertEquals(preview, finalFlush);
            assertTrue(finalFlush.startsWith("the quick"));
        }
    }

    private static int ringSize(CactusTrickTranscriber transcriber) throws Exception {
        Field field = CactusTrickTranscriber.class.getDeclaredField("ringSize");
        field.setAccessible(true);
        return field.getInt(transcriber);
    }

    @Test
    void trickDegenerateGuardSquelchesRunoutCompletions() throws Exception {
        // the recording = the phrase + the runout floor after the speech: the engine
        // completes
        // the quiet tail ("thank you" and friends, cactus-compute/cactus#179) and
        // re-reads of
        // the same quiet span re-mint them at drifting offsets (the "you you you"
        // degeneration)
        int rate = 16000;
        float[] phrase = WavFixture.readF32("recording.f32.wav");
        float[] pcm = Arrays.copyOf(phrase, phrase.length + 4 * rate);
        System.arraycopy(phrase, phrase.length - 2 * rate, pcm, phrase.length, 2 * rate);
        System.arraycopy(phrase, phrase.length - 2 * rate, pcm, phrase.length + 2 * rate, 2 * rate);

        // guard on by default: the completions are squelched, the speech is intact
        String squelched;
        try (CactusTrickTranscriber transcriber = Cactus.startTrickTranscription("en", null, true)) {
            squelched = feed(transcriber, pcm);
        }
        assertNotNull(squelched);
        assertTrue(squelched.startsWith("the quick brown fox"), squelched);
        assertFalse(squelched.contains("thank"), squelched);
        assertFalse(squelched.contains("you"), squelched);
        assertFalse(squelched.contains("okay"), squelched);
        assertFalse(squelched.contains("look"), squelched);

        // the toggle: guard off, the completions survive (the silero-fronted feed's
        // mode)
        String unguarded;
        try (CactusTrickTranscriber transcriber = Cactus.startTrickTranscription("en", null, false)) {
            unguarded = feed(transcriber, pcm);
        }
        assertNotNull(unguarded);
        assertTrue(unguarded.contains("thank you"), unguarded);
        int yous = 0;
        for (String word : unguarded.split(" ")) {
            if (word.equals("you")) {
                yous++;
            }
        }
        assertTrue(yous >= 2, unguarded);
    }

    private static String feed(CactusTrickTranscriber transcriber, float[] pcm) throws CactusException {
        int rate = 16000;
        float[] chunk = new float[rate];
        String preview = null;
        for (int offset = 0; offset < pcm.length; offset += rate) {
            int length = Math.min(rate, pcm.length - offset);
            System.arraycopy(pcm, offset, chunk, 0, length);
            String update = transcriber.process(chunk, length);
            if (update != null) {
                preview = update;
            }
        }
        return transcriber.commit();
    }

    @Test
    void trickPreviewLeftEdgeGuard() throws Exception {
        // the previous window clipped "brown" at its right edge
        List<CactusTrickTranscriber.OwnedWord> owned = new ArrayList<>();
        owned.add(new CactusTrickTranscriber.OwnedWord(3.0, 3.3, "brow"));

        // the next window starts mid-word: the engine emits the clipped tail at local
        // ~0 — it must not replace the full copy
        CactusTrickTranscriber.mergeWords(owned, List.of(trickWord("own", 0.02)), 3.0);
        assertEquals(1, owned.size());
        assertEquals("brow", owned.get(0).word);

        // a later window that sees the word whole (not clipped) does replace
        CactusTrickTranscriber.mergeWords(owned, List.of(trickWord("brown", 0.1)), 3.0);
        assertEquals("brown", owned.get(0).word);

        // a clipped tail trailing the owned word by <= BACK_S is the same word —
        // absorbed, not inserted
        CactusTrickTranscriber.mergeWords(owned, List.of(trickWord("own", 0.01)), 3.5);
        assertEquals(1, owned.size());

        // a clipped tail with nothing recent behind it is a legitimate new word
        CactusTrickTranscriber.mergeWords(owned, List.of(trickWord("fox", 0.02)), 4.0);
        assertEquals(2, owned.size());
        assertEquals("fox", owned.get(1).word);
    }

    @Test
    void trickPreviewRenderCollapsesFalseStartDups() {
        // a false start re-utters the word: same letters within BACK_S -> collapsed,
        // first copy's text wins
        List<CactusTrickTranscriber.OwnedWord> owned = new ArrayList<>();
        owned.add(new CactusTrickTranscriber.OwnedWord(0.0, 0.3, "repeated"));
        owned.add(new CactusTrickTranscriber.OwnedWord(0.28, 0.58, "Repeated"));
        owned.add(new CactusTrickTranscriber.OwnedWord(0.6, 0.9, "same"));
        assertEquals("repeated same", CactusTrickTranscriber.renderWords(owned));

        // a legitimate repeat across a real gap (sentence boundary) stays
        owned = new ArrayList<>();
        owned.add(new CactusTrickTranscriber.OwnedWord(0.0, 0.3, "the"));
        owned.add(new CactusTrickTranscriber.OwnedWord(2.0, 2.3, "The"));
        assertEquals("the the", CactusTrickTranscriber.renderWords(owned));

        // punctuation-blind: "neither." then "Neither." at the false-start gap
        owned = new ArrayList<>();
        owned.add(new CactusTrickTranscriber.OwnedWord(0.0, 0.3, "neither."));
        owned.add(new CactusTrickTranscriber.OwnedWord(0.32, 0.62, "Neither."));
        assertEquals("neither", CactusTrickTranscriber.renderWords(owned));

        // non-consecutive same word is never collapsed
        owned = new ArrayList<>();
        owned.add(new CactusTrickTranscriber.OwnedWord(0.0, 0.3, "the"));
        owned.add(new CactusTrickTranscriber.OwnedWord(0.3, 0.6, "quick"));
        owned.add(new CactusTrickTranscriber.OwnedWord(0.6, 0.9, "the"));
        assertEquals("the quick the", CactusTrickTranscriber.renderWords(owned));
    }

    @Test
    void trickPreviewRenderIsLowercaseWordStream() {
        // the preview is a word stream: case and sentence punctuation are stripped at
        // render time
        List<CactusTrickTranscriber.OwnedWord> owned = new ArrayList<>();
        owned.add(new CactusTrickTranscriber.OwnedWord(0.0, 0.3, "Hello,"));
        owned.add(new CactusTrickTranscriber.OwnedWord(0.4, 0.7, "world!"));
        owned.add(new CactusTrickTranscriber.OwnedWord(0.9, 1.2, "Don't"));
        assertEquals("hello world don't", CactusTrickTranscriber.renderWords(owned));

        // the owned list keeps the engine's text — only the render transforms it
        assertEquals("Hello,", owned.get(0).word);
    }

    private static CactusWord trickWord(String text, double start) throws Exception {
        CactusWord word = new CactusWord();
        Field f = CactusWord.class.getDeclaredField("word");
        f.setAccessible(true);
        f.set(word, text);
        Field s = CactusWord.class.getDeclaredField("start");
        s.setAccessible(true);
        s.set(word, start);
        return word;
    }

    @Test
    void session() throws Exception {
        AtomicBoolean toolCalled = new AtomicBoolean(false);

        try (CactusChatSession session = Cactus.startSession(
            "You are a helpful assistant. Respond to the user when appropriate.",
            new CactusTool(
                "play_song", "Plays the requested song.",
                (call) -> {
                    toolCalled.set(true);
                    return JsonObject.singleton("success", true);
                },
                CactusTool.Property.ofString("song_name", "The name of the song to play", true),
                CactusTool.Property.ofString("artist_name", "The name of the artist, if known", false)
            )
        )) {
            session.complete("play misery business by paramore", 128);
            assertTrue(toolCalled.get(), "the tool must be called by the model");
        }
    }

    @Test
    void sessionWithoutToolsCompletes() throws Exception {
        // No tools declared: the engine's first turn is the empty-call envelope
        // (verified 4.2.2), and the session terminates there -- the reference
        // client ends its tool loop on empty calls (feeding an empty results
        // array back would loop forever).
        try (CactusChatSession session = Cactus.startSession(
            "You are a helpful assistant. Respond to the user when appropriate."
        )) {
            CactusChatSession.Response response = session.complete("Say hello in one short sentence.", 32);
            assertEquals(1, response.turns().size());
            CactusTurn last = response.turns().get(0);
            assertEquals(CactusTurn.Type.CALL, last.type);
            assertTrue(last.functionCalls.isEmpty());
            assertNull(last.response);
            assertNotNull(last.reasoning);
            assertNotNull(last.decodeTps);
        }
    }

    @Test
    void agenticFlowExecutesTheToolAndFeedsTheResult() throws Exception {
        try (CactusChatSession session = Cactus.startSession(
            "You are a helpful assistant. Respond to the user when appropriate.",
            new CactusTool(
                "get_time",
                "Get the current time in a timezone.",
                (call) -> JsonObject.singleton("time", "17:39 EDT"),
                CactusTool.Property.ofString("timezone", "The IANA timezone", true)
            )
        )) {
            CactusChatSession.Response response = session.complete("What time is it in New York?", 96);
            assertEquals(2, response.turns().size());
            // the call turn: the model issued the lookup, and the session wired
            // the executor's result onto the parsed call
            CactusTurn callTurn = response.turns().get(0);
            assertEquals(CactusTurn.Type.CALL, callTurn.type);
            assertEquals(1, callTurn.functionCalls.size());
            assertEquals("get_time", callTurn.functionCalls.get(0).name);
            assertNotNull(callTurn.functionCalls.get(0).result);
            // the respond turn: the fed result is visible downstream
            CactusTurn last = response.turns().get(1);
            assertEquals(CactusTurn.Type.RESPOND, last.type);
            assertTrue(
                (last.reasoning != null && last.reasoning.contains("17:39"))
                    || (last.response != null && last.response.contains("17:39")),
                "the fed result must be visible in the final turn: " + last.reasoning + " / " + last.response
            );
        }
    }

    @Test
    void audioCompletionCarriesTheTranscriptionFields() throws Exception {
        try (CactusChatSession session = Cactus.startSession(
            "You are a helpful assistant. Respond to the user when appropriate."
        )) {
            float[] pcm = WavFixture.readF32("phrase.f32.wav");
            CactusChatSession.Response response = session.complete(pcm, 96);
            // the audio pass runs on the first turn; its result rides the envelope
            CactusTurn first = response.turns().get(0);
            assertEquals("The quick brown fox jumps over the lazy dog.", first.audioTranscription);
            assertEquals("en", first.audioLanguage);
            assertNotNull(first.audioTtftMs);
            assertNotNull(first.audioDecodeTps);
        }
    }

    @Test
    void describeOptionsSerializeWithTheWireNamesAndOmitNulls() {
        CactusDescribeOptions options = new CactusDescribeOptions(
            List.of("scene", "objects"), null, "polygons", 0.5, null, null, null, 8, null
        );
        String json = Rson.DEFAULT.toJson(options).toString();
        // the engine's option vocabulary is case-sensitive snake_case: a
        // camelCase key would be an unknown key the engine silently ignores
        assertTrue(json.contains("\"sections\":[\"scene\",\"objects\"]"), json);
        assertTrue(json.contains("\"mask_format\":\"polygons\""), json);
        assertTrue(json.contains("\"conf\":0.5"), json);
        assertTrue(json.contains("\"max_tokens\":8"), json);
        // absent (null) options are omitted (the engine defaults apply)
        assertFalse(json.contains("text_conf"), json);
        assertFalse(json.contains("\"fields\""), json);
        assertFalse(json.contains("\"form\""), json);
    }

    @Test
    void describeExamplePhotoProducesSceneGraph() throws Exception {
        BufferedImage img = ImageIO.read(CactusTest.class.getResourceAsStream("/example-photo.jpg"));
        CactusSceneDescription d = Cactus.describe(img, null, null, null);
        // the scene is populated (the default returns all sections + reasoning)
        assertNotNull(d.scene);
        assertNotNull(d.scene.setting());
        assertFalse(d.objects.isEmpty());
        // OCR reads the sign (head-based, stable on this fixture)
        assertTrue(
            d.text.stream().anyMatch(t -> t.string().contains("ARR")),
            "OCR text: " + d.text
        );
        // the relation graph is wired in both directions (the sign attached
        // to the pole)
        CactusRelation attached = d.relations.stream()
            .filter(r -> "attached_to".equals(r.predicate()))
            .findFirst()
            .orElseThrow();
        assertNotNull(attached.subject());
        assertNotNull(attached.object());
        assertTrue(attached.subject().relations().contains(attached));
        assertNotNull(d.reasoning);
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
