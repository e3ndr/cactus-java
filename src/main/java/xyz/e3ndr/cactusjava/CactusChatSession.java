package xyz.e3ndr.cactusjava;

import java.io.Closeable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.jetbrains.annotations.Nullable;

import co.casterlabs.rakurai.json.element.JsonArray;
import co.casterlabs.rakurai.json.element.JsonElement;
import co.casterlabs.rakurai.json.element.JsonObject;
import lombok.AccessLevel;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import xyz.e3ndr.cactusjava.types.chat.CactusTool;
import xyz.e3ndr.cactusjava.types.chat.CactusTool.ToolCall;
import xyz.e3ndr.cactusjava.types.chat.CactusTurn;

/**
 * An active text/agent chat session (the Needle-class models).
 *
 * <p>
 * The native runtime is a singleton, so at most one session of any kind is
 * active at a time ({@link Cactus#startSession} and
 * {@link Cactus#startStreamingTranscription} guard against each other). The
 * session initializes the native conversation on creation, and {@link #close()}
 * ends it. A session is single-purpose: an unrelated request closes the current
 * session and starts a fresh one.
 *
 * <p>
 * A tool-call round-trip runs inside one {@code complete} call: the session
 * executes the calls with their wired executors and feeds the results back as a
 * JSON array in call order, looping until the model answers with a
 * {@code respond} envelope or the call list comes back empty (terminal, the
 * reference client ends its tool loop there), or the loop exceeds its 8-step
 * cap and throws (the conversation is left pending; reset or close the
 * session).
 */
@SuppressWarnings("deprecation")
@RequiredArgsConstructor(access = AccessLevel.PROTECTED)
public class CactusChatSession implements Closeable {

    /**
     * the tool-call loop cap, mirrored from the reference client's max_steps = 8
     */
    private static final int MAX_TOOL_STEPS = 8;

    private volatile boolean running = true;

    private final Map<String, CactusTool> toolMap;

    private final ArrayList<CactusTurn> turnAccumulator = new ArrayList<>();

    /**
     * Resets the conversation's KV cache, effectively clearing the conversation
     * history.
     */
    public void reset() {
        if (!this.running) {
            throw new IllegalStateException("Session is closed!");
        }

        CactusNativeEngine.cactusReset();
    }

    /**
     * Runs one text turn of the conversation.
     *
     * @param  input           the text input
     * @param  maxNewTokens    maximum number of tokens to generate
     * 
     * @return                 the parsed completion envelope
     * 
     * @throws CactusException if the turn fails
     */
    public synchronized @NonNull Response complete(@NonNull String input, int maxNewTokens) throws CactusException {
        if (!this.running) {
            throw new IllegalStateException("Session is closed!");
        }

        String json = CactusNativeEngine.cactusComplete(input, null, maxNewTokens);
        return handle(json, maxNewTokens, 1);
    }

    /**
     * Runs one audio turn of the conversation: the audio is transcribed first, then
     * completed, and the envelope carries the recognized text in its
     * {@code audio_*} fields.
     *
     * @param  pcm             float32 PCM audio (16 kHz mono, normalized to -1..1)
     * @param  maxNewTokens    maximum number of tokens to generate
     * 
     * @return                 the parsed completion envelope
     * 
     * @throws CactusException if the turn fails, or when no speech-capable model is
     *                         loaded
     */
    public synchronized @NonNull Response complete(@NonNull float[] pcm, int maxNewTokens) throws CactusException {
        if (!this.running) {
            throw new IllegalStateException("Session is closed!");
        }
        if (!Cactus.isLoaded(CactusModality.SPEECH)) {
            throw new CactusException("Audio input requires a speech-capable model to be loaded (pass a Whistle .cact to Cactus.loadModel)");
        }

        String json = CactusNativeEngine.cactusComplete(null, pcm, maxNewTokens);
        return handle(json, maxNewTokens, 1);
    }

    private Response handle(String turnJson, int maxNewTokens, int step) throws CactusException {
        JsonObject turn = Cactus.parse(turnJson, JsonObject.class);

        if (!turn.getBoolean("success")) {
            throw new CactusException("Completion failed: " + turn.getString("error") + " (" + turn.getString("error_code") + ")");
        }

        JsonArray calls = turn.getArray("function_calls");

        if (turn.getString("type").equals("respond") || calls == null || calls.isEmpty()) {
            this.turnAccumulator.add(Cactus.parse(turnJson, CactusTurn.class));
            List<CactusTurn> turns = List.copyOf(this.turnAccumulator);
            this.turnAccumulator.clear();
            return new Response(turn.getString("reasoning"), turn.getString("text"), turns);
        }

        if (step >= MAX_TOOL_STEPS) {
            throw new CactusException("Tool-call loop exceeded " + MAX_TOOL_STEPS + " steps");
        }

        // Per the spec, we have to return tool responses as a json array in call order.
        JsonArray results = new JsonArray();

        for (JsonElement e : calls) {
            JsonObject call = e.getAsObject();

            String toolName = call.getString("name");
            JsonObject toolArguments = call.getObject("arguments");

            CactusTool tool = this.toolMap.get(toolName);

            // Mirror python behavior.
            if (tool == null) {
                JsonObject result = JsonObject.singleton("error", "unknown tool: " + toolName);
                call.put("result", result);
                results.add(result);
                continue;
            }

            JsonObject result = tool.executor.apply(
                new ToolCall(
                    turn.getNumber("confidence").doubleValue(),
                    toolArguments
                )
            );

            if (result == null) {
                throw new CactusException("Tool '" + toolName + "' returned null result (must return a JSON object)");
            }
            if (result.isEmpty()) {
                throw new CactusException("Tool '" + toolName + "' returned empty result (must return a JSON object with at least one key)");
            }

            call.put("result", result); // Place result in the call object so the final Response has it.
            results.add(result);
        }

        this.turnAccumulator.add(Cactus.parse(turn.toString(), CactusTurn.class));
        String next = CactusNativeEngine.cactusComplete(results.toString(), null, maxNewTokens);
        return handle(next, maxNewTokens, step + 1);
    }

    @Override
    public synchronized void close() {
        if (!this.running) {
            return;
        }

        CactusNativeEngine.cactusReset();

        this.closeInternal();
    }

    private void closeInternal() {
        this.running = false;
        Cactus.SESSION_RUNNING.set(false);
    }

    public static record Response(String reasoning, @Nullable String response, List<CactusTurn> turns) {
    }

}
