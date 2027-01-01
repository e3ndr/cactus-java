package xyz.e3ndr.cactusjava;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import org.jetbrains.annotations.Nullable;

import co.casterlabs.rakurai.json.Rson;
import co.casterlabs.rakurai.json.element.JsonArray;
import co.casterlabs.rakurai.json.element.JsonObject;
import co.casterlabs.rakurai.json.serialization.JsonParseException;
import lombok.NoArgsConstructor;
import lombok.NonNull;
import xyz.e3ndr.cactusjava.types.chat.CactusTool;
import xyz.e3ndr.cactusjava.types.chat.CactusToolCall;
import xyz.e3ndr.cactusjava.types.chat.CactusTurn;
import xyz.e3ndr.cactusjava.types.description.CactusDescribeOptions;
import xyz.e3ndr.cactusjava.types.description.CactusSceneDescription;
import xyz.e3ndr.cactusjava.types.transcription.CactusStreamChunk;
import xyz.e3ndr.cactusjava.types.transcription.CactusTranscription;

/**
 * Idiomatic Java 21 wrapper for the Cactus Runtime (cactus_runtime 4.2.2).
 *
 * <p>
 * The native runtime is a process-wide singleton: one engine, one set of loaded
 * models, one active session at a time. Load one or more {@code .cact} bundles
 * with {@link #loadModel(byte[])} (modalities add up — see
 * {@link #loadedModalities()}), then:
 *
 * <ul>
 * <li>text/agent conversations run on a {@link CactusChatSession}
 * ({@link #startSession}),
 * <li>streaming transcription runs on a {@link CactusTranscriber}
 * ({@link #startStreamingTranscription}),
 * <li>one-shot transcription ({@link #transcribe}), vision description
 * ({@link #describe}) and embedding ({@link #embed}) are stateless.
 * </ul>
 *
 * @apiNote  JSON payloads are mapped to typed models
 *           ({@link CactusTranscription}, {@link CactusStreamChunk},
 *           {@link CactusTurn}, {@link CactusToolCall}, ...) via Rson; raw JSON
 *           strings are not exposed. {@link #describe} returns a
 *           hand-constructed scene graph ({@link CactusSceneDescription}) — its
 *           types are deserialization-only by design.
 *
 * @implNote Behavior is 1:1 with {@code cactus.h} (v4.2.2) — see
 *           {@link CactusNativeEngine} for the low-level surface, including the
 *           verified return-value contract of each native call.
 */
@SuppressWarnings("deprecation")
@NoArgsConstructor(access = lombok.AccessLevel.PRIVATE)
public final class Cactus {

    // ------------------------------------------------------------------
    // Internals
    // ------------------------------------------------------------------

    static final AtomicBoolean SESSION_RUNNING = new AtomicBoolean(false);

    static <T> T parse(@NonNull String json, @NonNull Class<T> type) throws CactusException {
        try {
            return Rson.DEFAULT.fromJson(json, type);
        } catch (JsonParseException e) {
            throw new CactusException("Failed to parse native " + type.getSimpleName() + " JSON: " + e.getMessage(), e);
        }
    }

    // ------------------------------------------------------------------
    // Lifecycle
    // ------------------------------------------------------------------

    /**
     * Loads a {@code .cact} model bundle into the native runtime.
     *
     * <p>
     * May be called more than once; the loaded modalities add up (a speech model
     * plus a text model yields both bits in {@link #loadedModalities()}).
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
     * @param  modality the modality to check
     * 
     * @return          whether a model with the given modality is loaded
     */
    public static boolean isLoaded(@NonNull CactusModality modality) {
        int mask = CactusNativeEngine.cactusModels();
        return (mask & modality.id) != 0;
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
     * @param  pcm             float32 PCM audio samples (16 kHz mono, normalized to
     *                         -1..1)
     * @param  language        BCP-47 language code, or {@code null} to auto-detect
     * @param  keywords        optional keyword biasing string, or {@code null}
     * @param  wordTimestamps  {@code true} to request per-word timestamps
     * 
     * @return                 the parsed transcription
     * 
     * @throws CactusException if the native call fails or if another session is
     *                         active
     */
    public static synchronized @NonNull CactusTranscription transcribe(
        @NonNull float[] pcm,
        @Nullable String language,
        @Nullable String keywords,
        boolean wordTimestamps
    ) throws CactusException {
        if (SESSION_RUNNING.get()) {
            throw new CactusException("Cannot call transcribe() while a session is active");
        }

        String json = CactusNativeEngine.cactusTranscribe(pcm, language, keywords, wordTimestamps);
        return parse(json, CactusTranscription.class);
    }

    /**
     * Begins a streaming transcription session with the #179 completion guard ON
     * (see {@link #startTrickTranscription(String, String, boolean)}).
     *
     * <p>
     * This version avoids the native streaming API and instead feeds the normal
     * transcription engine in a rolling preview fashion over a bounded local
     * window: a 1 s fast pass puts words on screen within about a second of
     * speech, and a 5 s local recompute refines them. The session retains only
     * the local window (the caller keeps the full audio; whole-utterance
     * finalization is not done here).
     *
     * @param  language        BCP-47 language code, or {@code null} to auto-detect
     * @param  keywords        optional keyword biasing string, or {@code null}
     * 
     * @return                 a {@link CactusTrickTranscriber} instance for
     *                         streaming audio
     * 
     * @throws CactusException if the native call fails or if another session is
     *                         active
     */
    public static synchronized CactusTrickTranscriber startTrickTranscription(
        @Nullable String language,
        @Nullable String keywords
    ) throws CactusException {
        return startTrickTranscription(language, keywords, true);
    }

    /**
     * Begins a streaming transcription session. This version avoids the native
     * streaming API and instead feeds the normal transcription engine in a rolling
     * preview fashion over a bounded local window: a 1 s fast pass puts words on
     * screen within about a second of speech, and a 5 s local recompute refines
     * them. The session retains only the local window (the caller keeps the full
     * audio; whole-utterance finalization is not done here).
     *
     * @param  language         BCP-47 language code, or {@code null} to auto-detect
     * @param  keywords         optional keyword biasing string, or {@code null}
     * @param  degenerateGuard  the #179 completion guard - ON, the engine's polite
     *                          completions over quiet spans ("thank you" and friends,
     *                          cactus-compute/cactus#179) are squelched by a span
     *                          energy test against the running speech-level pivot,
     *                          and the test arms for every further word until the
     *                          segment commits; OFF for feeds pre-filtered by
     *                          silero, where the engine never sees the silence it
     *                          completes over and the test is wasted compute
     * 
     * @return                 a {@link CactusTrickTranscriber} instance for
     *                         streaming audio
     * 
     * @throws CactusException if the native call fails or if another session is
     *                         active
     */
    public static synchronized CactusTrickTranscriber startTrickTranscription(
        @Nullable String language,
        @Nullable String keywords,
        boolean degenerateGuard
    ) throws CactusException {
        if (SESSION_RUNNING.getAndSet(true)) {
            throw new CactusException("Cannot start a transcription session while another session is active");
        }

        return new CactusTrickTranscriber(language, keywords, degenerateGuard);
    }

    /**
     * Starts a streaming transcription session. Feed audio with
     * {@link CactusTranscriber#process(float[], int)}, then finalize with
     * {@link CactusTranscriber#stop()} (or let try-with-resources close it).
     *
     * <p>
     * At most one session of any kind is active at a time (the native runtime is a
     * singleton): this call fails while a text session is open, and
     * {@link #startSession} fails while a streaming session is running.
     *
     * @param      language        language code, or {@code null} to auto-detect
     * @param      keywords        optional keyword biasing string, or {@code null}
     * 
     * @return                     a {@link CactusTranscriber} instance for
     *                             streaming audio
     * 
     * @deprecated                 It is not recommended to use this method, as it
     *                             uses the native streaming API. Each chunk call
     *                             re-encodes the entire uncommitted tail, so
     *                             per-chunk cost is O(n), where n is the audio fed
     *                             since the last commit; the engine commits on word
     *                             agreement at clause stops, not silence, and each
     *                             commit resets the tail. n is effectively capped
     *                             at ~30s: past that, the engine windows the tail
     *                             internally (same regime as the clip transcriber),
     *                             so the worst case is a linear crawl at a few
     *                             times real time, not unbounded growth. Per-chunk
     *                             cost is cheap and roughly linear under ~5-6s of
     *                             tail, then a steeper climb; cumulative cost per
     *                             uncommitted segment is O(n^2) (every pass
     *                             re-decodes the whole tail). Prefer
     *                             {@link #startTrickTranscription(String, String)}
     *                             instead, which uses a hybrid rolling preview:
     *                             O(1) per chunk (a 1s fast pass + a 5s local
     *                             recompute over the stateless clip transcriber)
     *                             and no whole-buffer pass - the session retains
     *                             only its local window, and whole-utterance
     *                             finalization is the caller's responsibility.
     * 
     * @throws     CactusException if starting fails (e.g. another session is
     *                             active)
     */
    @Deprecated
    public static synchronized CactusTranscriber startStreamingTranscription(@Nullable String language, @Nullable String keywords) throws CactusException {
        if (SESSION_RUNNING.getAndSet(true)) {
            throw new CactusException("Cannot start a transcription session while another session is active");
        }

        return new CactusTranscriber(language, keywords);
    }

    // ------------------------------------------------------------------
    // Text / agent (LLM models, e.g. needle3.cact)
    // ------------------------------------------------------------------

    /**
     * Starts a text/agent conversation session: initializes the native conversation
     * with the given system prompt and tools, and hands back a
     * {@link CactusChatSession} whose methods run the turns.
     *
     * <p>
     * At most one session of any kind is active at a time (the native runtime is a
     * singleton): this call fails while a streaming transcription session is
     * running, and {@link #startStreamingTranscription} fails while a session is
     * open.
     *
     * @param  systemPrompt    optional system prompt, or {@code null}
     * @param  tools           optional tool definitions (serialized to the native
     *                         {@code tools_json} array), or an empty list for none
     * 
     * @return                 the session (call {@code complete} for turns,
     *                         {@code close} when done)
     * 
     * @throws CactusException if initialization fails or another session is active
     */
    public static synchronized CactusChatSession startSession(
        @Nullable String systemPrompt,
        @NonNull CactusTool... tools
    ) throws CactusException {
        return startSession(systemPrompt, List.of(tools));
    }

    /**
     * Starts a text/agent conversation session: initializes the native conversation
     * with the given system prompt and tools, and hands back a
     * {@link CactusChatSession} whose methods run the turns.
     *
     * <p>
     * At most one session of any kind is active at a time (the native runtime is a
     * singleton): this call fails while a streaming transcription session is
     * running, and {@link #startStreamingTranscription} fails while a session is
     * open.
     *
     * @param  systemPrompt    optional system prompt, or {@code null}
     * @param  tools           optional tool definitions (serialized to the native
     *                         {@code tools_json} array), or an empty list for none
     * 
     * @return                 the session (call {@code complete} for turns,
     *                         {@code close} when done)
     * 
     * @throws CactusException if initialization fails or another session is active
     */
    public static synchronized CactusChatSession startSession(
        @Nullable String systemPrompt,
        @NonNull List<CactusTool> tools
    ) throws CactusException {
        if (SESSION_RUNNING.getAndSet(true)) {
            throw new CactusException("Cannot start a text session while another session is active");
        }

        String toolsJson = null;
        Map<String, CactusTool> toolMap = new HashMap<>();
        if (!tools.isEmpty()) {
            JsonArray toolsArray = new JsonArray();
            for (CactusTool tool : tools) {
                if (tool == null) {
                    throw new IllegalArgumentException("tools array contains null");
                }
                toolMap.put(tool.name, tool);
                toolsArray.add(tool.jsonSchema());
            }
            toolsJson = toolsArray.toString();
        }

        try {
            CactusNativeEngine.cactusInit(systemPrompt, toolsJson, null);
            return new CactusChatSession(toolMap);
        } catch (CactusException e) {
            SESSION_RUNNING.set(false);
            throw e;
        }
    }

    // ------------------------------------------------------------------
    // Vision (Mirage-class models, e.g. mirage.cact)
    // ------------------------------------------------------------------

    /**
     * Runs vision-language description on a packed RGB24 image buffer.
     *
     * <p>
     * Requires a vision-capable model (Mirage) to be loaded. The returned scene
     * graph is constructed by hand from the wire record: the relation references
     * (node ids on the wire) are resolved into the actual {@code CactusSceneNode}
     * instances, and the nodes carry back-references to their relations.
     *
     * @param  rgb             packed RGB24 image bytes ({@code width * height * 3})
     * @param  width           image width in pixels (positive)
     * @param  height          image height in pixels (positive)
     * @param  options         optional description options, or {@code null} (the
     *                         engine defaults; see {@link CactusDescribeOptions}
     *                         for the wire vocabulary)
     * @param  language        optional language for the generated fields, or
     *                         {@code null}
     * @param  keywords        optional keyword biasing string, or {@code null}
     * 
     * @return                 the parsed scene graph
     * 
     * @throws CactusException if the native call fails, or if the buffer does not
     *                         match the dimensions
     */
    public static @NonNull CactusSceneDescription describe(
        @NonNull byte[] rgb,
        int width,
        int height,
        @Nullable CactusDescribeOptions options,
        @Nullable String language,
        @Nullable String keywords
    ) throws CactusException {
        if (width <= 0 || height <= 0) {
            throw new CactusException("image dimensions must be positive");
        }
        if (rgb.length != width * height * 3) {
            throw new CactusException("RGB data length must be width * height * 3");
        }
        return describeTree(rgb, width, height, options, language, keywords);
    }

    /**
     * Runs vision-language description on an image (converted to RGB24 internally).
     *
     * @param  image           the image to describe
     * @param  options         optional description options, or {@code null}
     * @param  language        optional language for the generated fields, or
     *                         {@code null}
     * @param  keywords        optional keyword biasing string, or {@code null}
     * 
     * @return                 the parsed scene graph
     * 
     * @throws CactusException if the native call fails
     */
    public static @NonNull CactusSceneDescription describe(
        @NonNull BufferedImage image,
        @Nullable CactusDescribeOptions options,
        @Nullable String language,
        @Nullable String keywords
    ) throws CactusException {
        int width = image.getWidth();
        int height = image.getHeight();
        byte[] rgb = new byte[width * height * 3];

        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int pixel = image.getRGB(x, y);
                int index = (y * width + x) * 3;
                rgb[index + 0] = (byte) ((pixel >> 16) & 0xFF); // R
                rgb[index + 1] = (byte) ((pixel >> 8) & 0xFF);  // G
                rgb[index + 2] = (byte) (pixel & 0xFF);         // B
            }
        }

        return describeTree(rgb, width, height, options, language, keywords);
    }

    private static CactusSceneDescription describeTree(
        byte[] rgb,
        int width,
        int height,
        CactusDescribeOptions options,
        String language,
        String keywords
    ) throws CactusException {
        String optionsJson = options == null ? null : Rson.DEFAULT.toJson(options).toString();
        String json = CactusNativeEngine.cactusDescribe(rgb, width, height, optionsJson, language, keywords);
        try {
            return CactusSceneDescription.fromJson(Rson.DEFAULT.fromJson(json, JsonObject.class));
        } catch (JsonParseException e) {
            throw new CactusException("Failed to parse native CactusSceneDescription JSON: " + e.getMessage(), e);
        }
    }

    // ------------------------------------------------------------------
    // Miscellaneous
    // ------------------------------------------------------------------

    /**
     * Computes an embedding vector from text or audio.
     *
     * @implNote                 Text input requires a text-capable model (Needle
     *                           3); audio input requires a speech-capable model
     *                           (Whistle) — the engine enforces both (verified
     *                           4.2.2). The dimension is model-defined: 3072 for
     *                           Needle 3 text, 18432 for Whistle audio (4.2.2).
     *
     * @param    text            input text, or {@code null}
     * @param    pcm             optional float32 PCM audio, or {@code null}
     * 
     * @return                   the embedding vector
     * 
     * @throws   CactusException if embedding fails
     */
    public static @NonNull float[] embed(
        @Nullable String text,
        @Nullable float[] pcm
    ) throws CactusException {
        if (text != null && !isLoaded(CactusModality.TEXT)) {
            throw new CactusException("Cannot embed text: no text-capable model is loaded");
        }
        if (pcm != null && !isLoaded(CactusModality.SPEECH)) {
            throw new CactusException("Cannot embed audio: no speech-capable model is loaded");
        }

        return CactusNativeEngine.cactusEmbed(text, pcm);
    }

}
