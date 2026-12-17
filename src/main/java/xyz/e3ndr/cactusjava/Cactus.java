package xyz.e3ndr.cactusjava;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import org.jetbrains.annotations.Nullable;

import co.casterlabs.rakurai.json.Rson;
import co.casterlabs.rakurai.json.serialization.JsonParseException;
import xyz.e3ndr.cactusjava.types.CactusCompletion;
import xyz.e3ndr.cactusjava.types.CactusRenderResult;
import xyz.e3ndr.cactusjava.types.CactusStreamChunk;
import xyz.e3ndr.cactusjava.types.CactusTool;
import xyz.e3ndr.cactusjava.types.CactusToolCall;
import xyz.e3ndr.cactusjava.types.CactusTranscription;
import lombok.NonNull;

/**
 * Idiomatic Java 21 wrapper for the Cactus Runtime (cactus_runtime 4.2.2).
 *
 * <p>
 * The native runtime is a process-wide singleton: one engine, one set of
 * loaded models, one active conversation. Load one or more {@code .cact}
 * bundles with {@link #loadModel(byte[])} (modalities add up — see
 * {@link #loadedModalities()}), then use the transcription, completion,
 * rendering, description, and embedding operations. {@link #reset()} clears
 * conversation (KV-cache) state between unrelated requests;
 * {@link #setThreads(int)} tunes the decode worker pool.
 *
 * <p>
 * JSON payloads are mapped to typed models ({@link CactusTranscription},
 * {@link CactusStreamChunk}, {@link CactusCompletion}, {@link CactusTool},
 * {@link CactusToolCall}, ...) via Rson; raw JSON strings are not exposed.
 *
 * <p>
 * Behavior is 1:1 with {@code cactus.h} (v4.2.2) — see
 * {@link CactusNativeEngine} for the low-level surface, including the
 * verified return-value contract of each native call.
 */
public final class Cactus {

    private Cactus() {
    }

    // ------------------------------------------------------------------
    // Lifecycle
    // ------------------------------------------------------------------

    /**
     * Loads a {@code .cact} model bundle into the native runtime.
     *
     * <p>
     * May be called more than once; the loaded modalities add up (a speech
     * model plus a text model yields both bits in
     * {@link #loadedModalities()}).
     *
     * @param  cact            raw {@code .cact} bundle bytes
     * 
     * @throws CactusException if the native load fails
     */
    public static void loadModel(@NonNull byte[] cact) throws CactusException {
        CactusNativeEngine.cactusLoad(cact);
    }

    /**
     * Loads a {@code .cact} model bundle from a file.
     *
     * @param  path            path to a {@code .cact} bundle
     * 
     * @throws CactusException if the native load fails
     * @throws IOException     if the file cannot be read
     */
    public static void loadModel(@NonNull Path path) throws CactusException, IOException {
        loadModel(Files.readAllBytes(path));
    }

    /**
     * @return the modalities currently loaded in the native runtime
     */
    public static @NonNull Set<CactusModality> loadedModalities() {
        int mask = CactusNativeEngine.cactusModels();
        Set<CactusModality> loaded = EnumSet.noneOf(CactusModality.class);
        for (CactusModality modality : CactusModality.values()) {
            if ((mask & modality.id) != 0) {
                loaded.add(modality);
            }
        }
        return loaded;
    }

    /**
     * @param  modality        the modality to check
     * 
     * @return                 whether a model with the given modality is loaded
     */
    public static boolean isLoaded(@NonNull CactusModality modality) {
        return loadedModalities().contains(modality);
    }

    /**
     * Initializes the active text/agent session (required before
     * {@link #complete} and {@link #render}).
     *
     * @param  systemPrompt    optional system prompt, or {@code null}
     * @param  tools           optional tool definitions (serialized to the
     *                         native {@code tools_json} array), or {@code null}
     * @param  toolIndexPath   optional path to a native-side tool index, or
     *                         {@code null}
     * 
     * @throws CactusException if initialization fails
     */
    public static void init(
        @Nullable String systemPrompt,
        @Nullable List<CactusTool> tools,
        @Nullable String toolIndexPath
    ) throws CactusException {
        String toolsJson = tools == null ? null : Rson.DEFAULT.toJson(tools).toString();
        CactusNativeEngine.cactusInit(systemPrompt, toolsJson, toolIndexPath);
    }

    /**
     * Resets the runtime's KV cache / conversation state.
     */
    public static void reset() {
        CactusNativeEngine.cactusReset();
    }

    /**
     * Sets the number of worker threads used by the runtime.
     *
     * @param threads thread count ({@code 0} for automatic)
     */
    public static void setThreads(int threads) {
        CactusNativeEngine.cactusSetThreads(threads);
    }

    // ------------------------------------------------------------------
    // Speech (Whisper-class models, e.g. whistle.cact)
    // ------------------------------------------------------------------

    /**
     * Transcribes float32 PCM audio in one shot.
     *
     * @param  pcm             float32 PCM audio samples (16 kHz mono,
     *                         normalized to -1..1)
     * @param  language        BCP-47 language code, or {@code null} to
     *                         auto-detect
     * @param  keywords        optional keyword biasing string, or {@code null}
     * @param  wordTimestamps  {@code true} to request per-word timestamps
     * 
     * @return                 the parsed transcription
     * 
     * @throws CactusException if the native call fails
     */
    public static @NonNull CactusTranscription transcribe(
        @NonNull float[] pcm,
        @Nullable String language,
        @Nullable String keywords,
        boolean wordTimestamps
    ) throws CactusException {
        String json = CactusNativeEngine.cactusTranscribe(pcm, language, keywords, wordTimestamps);
        return parse(json, CactusTranscription.class);
    }

    /**
     * Feeds a chunk of float32 PCM audio into the streaming transcription
     * session.
     *
     * @param  pcm             float32 PCM audio chunk
     * @param  language        language code, or {@code null} to auto-detect
     * @param  keywords        optional keyword biasing string, or {@code null}
     * 
     * @return                 the current streaming state (finalized text,
     *                         pending tail, word timestamps)
     * 
     * @throws CactusException if processing fails
     */
    public static @NonNull CactusStreamChunk streamTranscribeProcess(
        @NonNull float[] pcm,
        @Nullable String language,
        @Nullable String keywords
    ) throws CactusException {
        String json = CactusNativeEngine.cactusStreamTranscribeProcess(pcm, language, keywords);
        return parse(json, CactusStreamChunk.class);
    }

    /**
     * Stops the active streaming transcription session and flushes remaining
     * audio.
     *
     * @return                 the final streaming chunk
     * 
     * @throws CactusException if stopping fails
     */
    public static @NonNull CactusStreamChunk streamTranscribeStop() throws CactusException {
        String json = CactusNativeEngine.cactusStreamTranscribeStop();
        return parse(json, CactusStreamChunk.class);
    }

    // ------------------------------------------------------------------
    // Text / agent (LLM models, e.g. needle3.cact)
    // ------------------------------------------------------------------

    /**
     * Renders (validates and normalizes) a tool-calling payload against the
     * active session (call {@link #init} first).
     *
     * @param  systemPrompt    system prompt
     * @param  tools           tool definitions
     * @param  calls           tool calls to validate
     * 
     * @return                 the rendered result (normalized echo + validity)
     * 
     * @throws CactusException if rendering fails
     */
    public static @NonNull CactusRenderResult render(
        @NonNull String systemPrompt,
        @NonNull List<CactusTool> tools,
        @NonNull List<CactusToolCall> calls
    ) throws CactusException {
        String json = CactusNativeEngine.cactusRender(
            systemPrompt,
            Rson.DEFAULT.toJson(tools).toString(),
            Rson.DEFAULT.toJson(calls).toString()
        );
        return parse(json, CactusRenderResult.class);
    }

    /**
     * Runs a text or multimodal audio+text completion against the active
     * session (call {@link #init} first).
     *
     * @param  input           input prompt/text, or {@code null}
     * @param  pcm             optional float32 PCM audio, or {@code null}
     * @param  maxNewTokens    maximum number of tokens to generate
     * 
     * @return                 the parsed completion envelope
     * 
     * @throws CactusException if the native call fails
     */
    public static @NonNull CactusCompletion complete(
        @Nullable String input,
        @Nullable float[] pcm,
        int maxNewTokens
    ) throws CactusException {
        String json = CactusNativeEngine.cactusComplete(input, pcm, maxNewTokens);
        return parse(json, CactusCompletion.class);
    }

    // ------------------------------------------------------------------
    // Vision + embeddings (e.g. mirage.cact)
    // ------------------------------------------------------------------

    /**
     * Runs vision-language description on a raw RGB image buffer.
     *
     * @param  rgb             packed RGB24 image bytes ({@code width * height * 3})
     * @param  width           image width in pixels
     * @param  height          image height in pixels
     * @param  optionsJson     optional JSON options string, or {@code null}
     * @param  language        optional language code, or {@code null}
     * @param  keywords        optional keyword biasing string, or {@code null}
     * 
     * @return                 the description output
     * 
     * @throws CactusException if the native call fails
     */
    public static @NonNull String describe(
        @NonNull byte[] rgb,
        int width,
        int height,
        @Nullable String optionsJson,
        @Nullable String language,
        @Nullable String keywords
    ) throws CactusException {
        return CactusNativeEngine.cactusDescribe(rgb, width, height, optionsJson, language, keywords);
    }

    /**
     * Computes an embedding vector from text and/or audio. Requires an
     * embedding-capable model to be loaded (the speech-only models reject
     * this call).
     *
     * @param  input           input text, or {@code null}
     * @param  pcm             optional float32 PCM audio, or {@code null}
     * 
     * @return                 the embedding vector (length = the native
     *                         embedding dimension, e.g. 3072 for Needle 3)
     * 
     * @throws CactusException if embedding fails
     */
    public static @NonNull float[] embed(
        @Nullable String input,
        @Nullable float[] pcm
    ) throws CactusException {
        return CactusNativeEngine.cactusEmbed(input, pcm);
    }

    // ------------------------------------------------------------------
    // Internals
    // ------------------------------------------------------------------

    private static <T> T parse(@NonNull String json, @NonNull Class<T> type) throws CactusException {
        try {
            return Rson.DEFAULT.fromJson(json, type);
        } catch (JsonParseException e) {
            throw new CactusException("Failed to parse native " + type.getSimpleName() + " JSON: " + e.getMessage(), e);
        }
    }

}
