package xyz.e3ndr.cactusjava;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jetbrains.annotations.Nullable;

import com.sun.jna.Library;
import com.sun.jna.Native;

import co.casterlabs.commons.platform.OSDistribution;
import co.casterlabs.commons.platform.Platform;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import lombok.NonNull;

/**
 * 1:1 Java port of the {@code cactus_runtime} C API ({@code cactus.h}, v4.2.2),
 * backed by JNA.
 * 
 * <p>
 * Delegates to {@link FFI} and extracts/loads the bundled {@code libcactus}
 * shared library for the current platform.
 *
 * <p>
 * <strong>Return-value contract (verified against the 4.2.2 binary):</strong>
 * <ul>
 * <li>{@code cactus_load} returns {@code 0} on success.</li>
 * <li>The output functions ({@code cactus_transcribe}, {@code cactus_complete},
 * {@code cactus_render}, {@code cactus_describe}, and the streaming transcribe
 * calls) return the number of bytes written at return time. In 4.2.2 that is
 * the <em>first flush</em>, not necessarily the final length (e.g. a full
 * 105-byte result can report 15). The out buffer holds the complete
 * null-terminated result when the call returns, so the wrappers null-scan the
 * buffer instead of using the return value as a length. Negative return values
 * are errors — see {@link #cactusLastError()}.</li>
 * <li>{@code cactus_embed} returns the embedding dimension (the number of
 * floats written to the out buffer); a {@code null} out buffer queries the
 * dimension without writing (verified 4.2.2 behavior — the Vulkan-style
 * two-phase pattern).</li>
 * <li>{@code cactus_models} returns the loaded-modality bitmask
 * ({@link CactusModality}).</li>
 * <li>{@code cactus_init} returns the prefix token count (positive on
 * success).</li>
 * <li>Out buffers for the output functions start at 64 KiB (the upstream Python
 * reference client's default) and grow to the exact required size when the
 * runtime reports the buffer too small.</li>
 * </ul>
 *
 * <p>
 * <strong>Thread safety:</strong> every public method is synchronized on this
 * class. The 4.2.2 runtime is a process-wide singleton (one conversation, one
 * pending tool-call state, one streaming session) and the official reference
 * client serializes all access the same way — concurrent callers are
 * serialized, never executed in parallel.
 *
 * @deprecated This exposes the native interface for Cactus. Use {@link Cactus}
 *             instead, which provides a simpler API.
 */
@Deprecated
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class CactusNativeEngine {
    private static final FFI FFI;

    static {
        FFI = loadNativeLibrary();
    }

    private static FFI loadNativeLibrary() {
        String os = switch (Platform.osDistribution) {
            case MACOS -> "macos";
            case LINUX -> "linux";
            case WINDOWS_NT -> "windows";
            default -> throw new UnsupportedOperationException("Unsupported OS: " + Platform.osDistribution);
        };

        String libName = switch (Platform.osDistribution) {
            case MACOS -> "libcactus.dylib";
            case LINUX -> "libcactus.so";
            case WINDOWS_NT -> "libcactus.dll";
            default -> throw new UnsupportedOperationException("Unsupported OS: " + Platform.osDistribution);
        };

        String arch = Platform.archTarget;
        String resourcePath = "/natives/" + os + "-" + arch + "/" + libName;

        try {
            Path primary = extractResource(resourcePath, libName);
            return Native.load(primary.toAbsolutePath().toString(), FFI.class);
        } catch (UnsatisfiedLinkError first) {
            // On Linux, retry with the musl build if the glibc build failed to load
            // (one-way: glibc is primary, musl is the fallback for musl-based distros
            // such as Alpine). The reverse direction is never attempted.
            if (Platform.osDistribution == OSDistribution.LINUX) {
                String muslResource = "/natives/linux-musl-" + arch + "/" + libName;
                try {
                    Path musl = extractResource(muslResource, libName);
                    return Native.load(musl.toAbsolutePath().toString(), FFI.class);
                } catch (Throwable ignored) {
                    throw first;
                }
            }
            throw first;
        }
    }

    private static Path extractResource(String resourcePath, String libName) {
        try (InputStream in = CactusNativeEngine.class.getResourceAsStream(resourcePath)) {
            if (in == null) {
                throw new UnsatisfiedLinkError("Bundled native library not found at classpath resource: " + resourcePath);
            }

            Path tempDir = Files.createTempDirectory("cactus-java-");
            tempDir.toFile().deleteOnExit();

            Path target = tempDir.resolve(libName);
            Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            target.toFile().deleteOnExit();
            return target;
        } catch (IOException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private static int check(int rc) throws CactusException {
        if (rc < 0) {
            String err = FFI.cactus_last_error();
            Integer needed = parseNeededBytes(err);
            if (needed != null) {
                throw new BufferSizeException(needed);
            }
            throw new CactusException((err == null || err.isEmpty()) ? "Unknown error" : err);
        }
        return rc;
    }

    private static @NonNull String decodeNullTerminated(byte[] buffer) {
        int len = 0;
        while (len < buffer.length && buffer[len] != 0) {
            len++;
        }
        return new String(buffer, 0, len, StandardCharsets.UTF_8);
    }

    /**
     * Default out buffer size for the output functions: 64 KiB — the same default
     * the upstream Python reference client uses ({@code 1 << 16} in
     * {@code cactus/runtime.py}).
     */
    private static final int OUTPUT_BUFFER_BYTES = 64 * 1024;

    /**
     * The verified 4.2.2 too-small buffer error carries the exact required byte
     * count (including the NUL): {@code "output buffer is too small:
     * 106 bytes needed"}. The embedding variant
     * ({@code "embedding output buffer is too small"}) has no count and does not
     * match; {@link #cactusEmbed} sizes exactly instead.
     */
    private static final Pattern TOO_SMALL_PATTERN = Pattern.compile("output buffer is too small: (\\d+) bytes needed");

    /**
     * Runs a native output function with the default out buffer. When the runtime
     * rejects the buffer as too small, {@link #check(int)} surfaces the exact
     * required byte count as the internal {@link BufferSizeException}; it is caught
     * here to resize exactly and retry. {@link BufferSizeException} never leaves
     * this class — a failure persisting after the exact-size retry is converted to
     * a {@link CactusException}.
     */
    private static @NonNull String callOutput(@NonNull OutputCall call) throws CactusException {
        byte[] buffer = new byte[OUTPUT_BUFFER_BYTES];
        try {
            try {
                check(call.invoke(buffer));
            } catch (BufferSizeException resize) {
                buffer = new byte[resize.needed()];
                check(call.invoke(buffer));
            }
        } catch (BufferSizeException persisting) {
            String err = FFI.cactus_last_error();
            throw new CactusException((err == null || err.isEmpty()) ? "Unknown error" : err);
        }
        return decodeNullTerminated(buffer);
    }

    /**
     * Extracts the required byte count from the runtime's too-small buffer error,
     * or {@code null} when the error carries no count.
     */
    @Deprecated
    static @Nullable Integer parseNeededBytes(@Nullable String error) {
        if (error == null) {
            return null;
        }
        Matcher matcher = TOO_SMALL_PATTERN.matcher(error);
        return matcher.find() ? Integer.valueOf(matcher.group(1)) : null;
    }

    /**
     * Internal resize signal — never escapes this class. Carries the exact buffer
     * byte count extracted from the runtime's too-small error; catch sites resize
     * and retry, and any unhandled instance is converted to a
     * {@link CactusException} before it can leave the engine.
     */
    private static final class BufferSizeException extends RuntimeException {
        private static final long serialVersionUID = -527546347274184596L;

        private final int needed;

        private BufferSizeException(int needed) {
            super(null, null, false, false);
            this.needed = needed;
        }

        private int needed() {
            return needed;
        }
    }

    /**
     * One native output-function invocation over a caller-provided buffer.
     */
    private interface OutputCall {
        int invoke(@NonNull byte[] out);
    }

    /**
     * Loads a {@code .cact} model bundle from an in-memory byte array.
     *
     * @param  cact            raw {@code .cact} bundle bytes
     * 
     * @return                 native status code ({@code >= 0} on success)
     * 
     * @throws CactusException if loading fails
     */
    @Deprecated
    public static synchronized int cactusLoad(@NonNull byte[] cact) throws CactusException {
        return check(FFI.cactus_load(cact, cact.length));
    }

    /**
     * Returns a bitmask of loaded model modalities ({@link CactusModality#TEXT},
     * {@link CactusModality#SPEECH}, {@link CactusModality#VISION}).
     *
     * @return modality bitmask
     */
    @Deprecated
    public static synchronized int cactusModels() {
        return FFI.cactus_models();
    }

    /**
     * Returns the last native error message, or an empty string if none is set.
     *
     * @return last error message
     */
    @Deprecated
    public static synchronized @NonNull String cactusLastError() {
        String err = FFI.cactus_last_error();
        return err == null ? "" : err;
    }

    /**
     * Initializes the active text/agent session with an optional system prompt,
     * tool definitions, and tool index path.
     *
     * @param  systemPrompt    optional system prompt, or {@code null}
     * @param  toolsJson       optional JSON array of tool definitions, or
     *                         {@code null}
     * @param  toolIndexPath   optional path to a tool index, or {@code null}
     * 
     * @return                 native status code ({@code >= 0} on success)
     * 
     * @throws CactusException if initialization fails
     */
    @Deprecated
    public static synchronized int cactusInit(
        @Nullable String systemPrompt,
        /* JsonArray */ @Nullable String toolsJson,
        @Nullable String toolIndexPath
    ) throws CactusException {
        return check(FFI.cactus_init(systemPrompt, toolsJson, toolIndexPath));
    }

    /**
     * Renders a prompt/conversation payload with tools and tool calls into a JSON
     * string.
     *
     * @param  systemPrompt    system prompt
     * @param  toolsJson       JSON array of tool definitions
     * @param  callsJson       JSON array of tool calls
     * 
     * @return                 rendered JSON string
     * 
     * @throws CactusException if rendering fails
     */
    @Deprecated
    public static synchronized @NonNull String cactusRender(
        @NonNull String systemPrompt,
        /* JsonArray */ @NonNull String toolsJson,
        /* JsonArray */ @NonNull String callsJson
    ) throws CactusException {
        return callOutput(out -> FFI.cactus_render(systemPrompt, toolsJson, callsJson, out, out.length));
    }

    /**
     * Runs text or multimodal audio+text completion.
     *
     * @param  input           input prompt/text, or {@code null}
     * @param  pcm             optional normalized float32 PCM audio samples, or
     *                         {@code null}
     * @param  maxNewTokens    maximum number of tokens to generate
     * 
     * @return                 completion output string
     * 
     * @throws CactusException if completion fails
     */
    @Deprecated
    public static synchronized @NonNull String cactusComplete(
        @Nullable String input,
        @Nullable float[] pcm,
        int maxNewTokens
    ) throws CactusException {
        return callOutput(out -> FFI.cactus_complete(input, pcm, pcm == null ? 0 : pcm.length, maxNewTokens, out, out.length));
    }

    /**
     * Configures audio transcription options for subsequent calls.
     *
     * @param language       BCP-47 / Whisper language code, or {@code null}
     * @param keywords       optional keyword biasing string, or {@code null}
     * @param wordTimestamps {@code true} to enable word-level timestamps
     */
    @Deprecated
    public static synchronized void cactusSetAudio(
        @Nullable String language,
        @Nullable String keywords,
        boolean wordTimestamps
    ) {
        FFI.cactus_set_audio(language, keywords, wordTimestamps ? 1 : 0);
    }

    /**
     * Sets the number of worker threads used by the runtime ({@code 0} for auto).
     *
     * @param threads thread count ({@code 0} for automatic)
     */
    @Deprecated
    public static synchronized void cactusSetThreads(int threads) {
        FFI.cactus_set_threads(threads);
    }

    /**
     * Resets the runtime's KV cache / conversation state.
     */
    @Deprecated
    public static synchronized void cactusReset() {
        FFI.cactus_reset();
    }

    /**
     * Transcribes normalized float32 PCM audio samples.
     *
     * @param  pcm             float32 PCM audio samples
     * @param  language        language code, or {@code null}
     * @param  keywords        optional keyword biasing string, or {@code null}
     * @param  wordTimestamps  {@code true} to enable word-level timestamps
     * 
     * @return                 transcription output string
     * 
     * @throws CactusException if transcription fails
     */
    @Deprecated
    public static synchronized @NonNull String cactusTranscribe(
        @NonNull float[] pcm,
        @Nullable String language,
        @Nullable String keywords,
        boolean wordTimestamps
    ) throws CactusException {
        return callOutput(out -> FFI.cactus_transcribe(pcm, pcm.length, language, keywords, wordTimestamps ? 1 : 0, out, out.length));
    }

    /**
     * Transcribes a prefix of normalized float32 PCM audio samples.
     *
     * @param  pcm             float32 PCM audio samples
     * @param  length          number of samples to consume from {@code pcm}
     * @param  language        language code, or {@code null}
     * @param  keywords        optional keyword biasing string, or {@code null}
     * @param  wordTimestamps  {@code true} to enable word-level timestamps
     * 
     * @return                 transcription output string
     * 
     * @throws CactusException if transcription fails
     */
    @Deprecated
    public static synchronized @NonNull String cactusTranscribe(
        @NonNull float[] pcm,
        int length,
        @Nullable String language,
        @Nullable String keywords,
        boolean wordTimestamps
    ) throws CactusException {
        return callOutput(out -> FFI.cactus_transcribe(pcm, length, language, keywords, wordTimestamps ? 1 : 0, out, out.length));
    }

    /**
     * Feeds a chunk of float32 PCM audio into the streaming transcription session.
     *
     * @param  pcm             float32 PCM audio chunk
     * @param  language        language code, or {@code null}
     * @param  keywords        optional keyword biasing string, or {@code null}
     * 
     * @return                 JSON/text streaming transcription output
     * 
     * @throws CactusException if processing fails
     */
    @Deprecated
    public static synchronized @NonNull String cactusStreamTranscribeProcess(
        @NonNull float[] pcm,
        int length,
        @Nullable String language,
        @Nullable String keywords
    ) throws CactusException {
        return callOutput(out -> FFI.cactus_stream_transcribe_process(pcm, length, language, keywords, out, out.length));
    }

    /**
     * Stops the active streaming transcription session and flushes remaining text.
     *
     * @return                 final flushed transcription output
     * 
     * @throws CactusException if stopping fails
     */
    @Deprecated
    public static synchronized @NonNull String cactusStreamTranscribeStop() throws CactusException {
        return callOutput(out -> FFI.cactus_stream_transcribe_stop(out, out.length));
    }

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
     * @return                 description output string
     * 
     * @throws CactusException if description fails
     */
    @Deprecated
    public static synchronized @NonNull String cactusDescribe(
        @NonNull byte[] rgb,
        int width,
        int height,
        /* JsonObject */ @Nullable String optionsJson,
        @Nullable String language,
        @Nullable String keywords
    ) throws CactusException {
        return callOutput(out -> FFI.cactus_describe(rgb, width, height, optionsJson, language, keywords, out, out.length));
    }

    /**
     * Computes an embedding vector from text and/or float32 PCM audio.
     *
     * @param  input           input text, or {@code null}
     * @param  pcm             optional float32 PCM audio samples, or {@code null}
     * 
     * @return                 embedding vector
     * 
     * @throws CactusException if embedding fails
     */
    @Deprecated
    public static synchronized @NonNull float[] cactusEmbed(
        @Nullable String input,
        @Nullable float[] pcm
    ) throws CactusException {
        // Two-phase (verified 4.2.2 contract): a NULL out buffer queries the
        // embedding dimension without writing; a too-small buffer fails with
        // "embedding output buffer is too small". Query first, then allocate
        // exactly — no fixed capacity ceiling.
        int dim = check(FFI.cactus_embed(input, pcm, pcm == null ? 0 : pcm.length, null, 0));
        float[] buffer = new float[dim];
        check(FFI.cactus_embed(input, pcm, pcm == null ? 0 : pcm.length, buffer, buffer.length));
        return buffer;
    }

    @Deprecated
    interface FFI extends Library {

        @Deprecated
        int cactus_load(
            @NonNull byte[] cact,
            long n
        );

        @Deprecated
        int cactus_models();

        @Deprecated
        @Nullable
        String cactus_last_error();

        @Deprecated
        int cactus_init(
            @Nullable String system_prompt,
            @Nullable String tools_json,
            @Nullable String tool_index_path
        );

        @Deprecated
        int cactus_render(
            @NonNull String system_prompt,
            @NonNull String tools_json,
            @NonNull String calls_json,
            @NonNull byte[] out,
            int out_capacity
        );

        @Deprecated
        int cactus_complete(
            @Nullable String input,
            @Nullable float[] pcm,
            int samples,
            int max_new_tokens,
            @NonNull byte[] out,
            int out_capacity
        );

        @Deprecated
        void cactus_set_audio(
            @Nullable String language,
            @Nullable String keywords,
            int word_timestamps
        );

        @Deprecated
        void cactus_set_threads(int threads);

        @Deprecated
        void cactus_reset();

        @Deprecated
        int cactus_transcribe(
            @NonNull float[] pcm,
            int samples,
            @Nullable String language,
            @Nullable String keywords,
            int word_timestamps,
            @NonNull byte[] out,
            int out_capacity
        );

        @Deprecated
        int cactus_stream_transcribe_process(
            @NonNull float[] pcm,
            int samples,
            @Nullable String language,
            @Nullable String keywords,
            @NonNull byte[] out,
            int out_capacity
        );

        @Deprecated
        int cactus_stream_transcribe_stop(
            @NonNull byte[] out,
            int out_capacity
        );

        @Deprecated
        int cactus_describe(
            @NonNull byte[] rgb,
            int width,
            int height,
            @Nullable String options,
            @Nullable String language,
            @Nullable String keywords,
            @NonNull byte[] out,
            int out_capacity
        );

        @Deprecated
        int cactus_embed(
            @Nullable String input,
            @Nullable float[] pcm,
            int samples,
            @NonNull float[] out,
            int out_capacity
        );

    }

}
