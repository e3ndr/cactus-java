# AGENTS.md

## Overview
`cactus-java` (`xyz.e3ndr:cactus-java`) is a Java 21 binding and idiomatic wrapper for the **Cactus Runtime** (models: Needle 3 text, Whistle speech, Mirage vision; currently targeting `cactus_runtime` **4.2.2** — the current engine release, see "Native version status" below).

It binds directly to the C FFI (`cactus.h`) via **JNA** (`net.java.dev.jna:jna`), bundles the prebuilt `libcactus` shared libraries from `cactus_runtime` `4.2.2` wheels under `src/main/resources/natives/`, and exposes a 1:1 low-level API (`CactusNativeEngine`) plus an idiomatic Java API (`Cactus`) on top.

## Native version status (verified 2026-12-17)
- **4.2.2 is the current engine.** The official `cactus-compute` 4.3.1 PyPI client pins `ENGINE_VERSION = "4.2.2"` (`cactus/agent/fetch.py`). HuggingFace prebuilt releases stop at 4.2.2 (4.0.0, 4.1.0–4.1.4, 4.2.2 — no 4.2.0/4.2.1, no 4.3.x prebuilts; 4.3.x is client-only).
- **The docs page is a different generation.** `docs.cactuscompute.com/v2.2.2/` (also served as `/latest/`; no `/v4.x/` path exists) describes the engine-source **handle API** (`cactus_model_t`, `cactus_destroy`/`stop`/`reset`, streaming transcribe start, vector index, RAG, per-conversation instances) — not the prebuilt runtime's flat 14-function C API. Do not bind from the docs. The 4.2.2 binary's export table (`nm -D`) matches `scripts/cactus.h` 1:1; that header is the ground truth for this binding.
- **`github.com/cactus-compute/engine` main = the handle API.** Its `transcribe.cpp` checks `json.size() >= buffer_size` → "Response buffer too small" and returns the full JSON size on success, while the 4.2.2 prebuilt returns the first-flush count — the prebuilt is a different (older-behavior) build of newer source. Bind what we ship (4.2.2), verified live.
- Models live in separate HuggingFace repos (`Cactus-Compute/needle3`, `Cactus-Compute/whistle`, `Cactus-Compute/mirage`) with pinned hashes; `scripts/update_natives.py` fetches wheels, header, and models.

## Verified 4.2.2 behavior contract (quirks)
Verified live against the bundled binary (probes + the integration tests):
- `cactus_load` returns 0 on success.
- Output functions (`cactus_transcribe`, `cactus_complete`, `cactus_render`, `cactus_describe`, the streaming transcribe calls) return the **first-flush byte count**, not the final length (a 105-byte result reported 15). The out buffer holds the complete null-terminated result at return — null-scan it, never use the return value as a length. Negative = error, see `cactus_last_error`.
- NULL out buffer → error `no output buffer`.
- Too-small out buffer → error with the **exact required byte count**: `output buffer is too small: 106 bytes needed` (count includes the NUL). The wrapper grows the buffer to exactly that size and retries once.
- `cactus_embed`: a NULL out buffer is the **dimension query** (returns the dimension — 3072 for Needle 3 — without writing); the wrapper does two-phase sizing (query → exact alloc → call). Its too-small error carries no count. Embedding on a speech-only model fails with a no-model-loaded error.
- `cactus_models` returns the modality bitmask (`CACTUS_TEXT`=1, `CACTUS_SPEECH`=2, `CACTUS_VISION`=4). Model loads are **additive**: whistle + needle3 = SPEECH|TEXT.
- `cactus_init` returns the **prefix token count** (positive on success). `cactus_complete` before init fails with `cactus_init not called`.
- `cactus_complete` with init and no tools returns the empty-call envelope `{"type":"call","success":true,"function_calls":[],"suppressed_calls":[],"reasoning":"no tools declared, returning the empty call","confidence":1.0,"decode_tps":0.0}`; with tools, `suppressed_calls` is populated.
- `cactus_render` returns `{"system":..., "tools":<normalized echo as a JSON string — the engine adds "required":[]>, "calls":..., "valid":true}`.
- **Out buffer sizing:** output functions start at **64 KiB** (the upstream Python client's `1 << 16` default) and grow to the exact required size on the too-small error — no 1MB-class allocation on the common path.

## Conversation lifecycle (verified 2026-12-17)
- `cactus_init` establishes the system+tools prefix (return = prefix token count). `cactus_reset()` starts a new conversation WITHOUT reinit — verified live: `cactus_complete` works immediately after reset and the init state (prefix) survives. Reinit is idempotent (same prefix count) and legal mid-session.
- Every turn stays in the conversation (KV) until `cactus_reset()` — matching the official client's own guidance to reset between independent queries (its stateless mode resets every turn).
- **Pending tool-call contract** (verified error text): when `cactus_complete` returns unresolved `function_calls`, the next `cactus_complete` must feed the results as a JSON array in call order (passed as the next turn's text), or it fails with `the calls of the last turn are waiting for their results, a JSON array of N entry in call order, or cactus_reset`. `cactus_reset()` also serves as "abort the in-flight tool round".
- The reference client models this as one conversation per agent instance: on system-text change (its auto-date fact), or when another instance took the singleton slot, it reinits and replays its stored history to restore its conversation.

## Thread safety (2026-12-17)
- The 4.2.2 runtime is a process-wide singleton: one conversation, one pending tool-call state, one streaming session. The binary exports no lock, and the official python client serializes ALL engine access (`@synchronized` on every public op; the fine-tuned path runs the engine in a subprocess behind a lock).
- **All public `CactusNativeEngine` methods are `synchronized`** (the engine class monitor): concurrent Java callers are serialized, never executed in parallel. This is the conservative contract — no cross-modality concurrency test was run (skipped by owner decision 2026-12-17), so per-modality parallelism (e.g. STT while completing) remains an engine-side question, not a wrapper-side assumption.

## Python reference client notes (cactus-compute wheel)
The official client's worker (`cactus/_worker.py`) uses the same flat 14-function API this binding targets:
- `cactus_load(bytes)` → `cactus_init(system, tools, index)` (return = prefix token count, reported as `prefix_tokens`) → `cactus_complete(text, pcm, count, max, out, cap)`.
- `code < 0` = error; otherwise read `output.value` until NUL — the same pattern as this wrapper.
- Embed is two-phase: `dim = cactus_embed(text, None, 0, None, 0)`, then the real call; `code != dim` = error.
- Default out buffer = `1 << 16` (64 KiB, `cactus/runtime.py`).

## Rson patterns (canonical shapes, verified 2026-12-17)
- Fields are named to match the wire (snake_case where the wire is); `@JsonClass(exposeAll = true)` binds them without per-field annotations. `@JsonField("wire_name")` exists only for name overrides — the one live case is the `enum` JSON keyword, which maps to an `enumValues` field.
- **Response types** (deserialized from engine output): `public final <Boxed> field = null;` + `@JsonClass(exposeAll = true)` + lombok `@NoArgsConstructor` — Rson reflectively overrides the final fields after no-arg instantiation (boxed types are required for this to work). No getters.
- **User types** (constructed by callers, serialized for the engine): bare `public final` fields + lombok `@AllArgsConstructor` + `@JsonClass(exposeAll = true, unsafeInstantiation = true, serializer = NoNullSerializer.class)` — no no-arg constructor; `unsafeInstantiation` also allows deserialization into the type if wanted.
- **Null omission is mandatory on the user-type wire shape:** the engine's schema validator rejects explicit nulls (verified error: `parameter <name> of <tool> has properties that are not an object`, triggered by `"properties": null`). `NoNullSerializer` (in `util/`) exposes every non-null field — honoring a field's `@JsonField` wire-name override — and omits nulls; Rson has no built-in null-skip config (verified against the jar: the Builder only carries tab character + type resolvers).
- `Rson.DEFAULT`; `toJson(T).toString()` = compact JSON; `fromJson(String, Class)` throws `JsonParseException` (validation exceptions extend it — single catch site in `Cactus.parse`).

## Architecture
Keep the low-level FFI surface cleanly separated from the public Java API:

1. **Raw JNA Layer (`CactusNativeEngine.FFI`)**
   - Package-private `CactusNativeEngine.FFI` extends JNA's `Library` and declares the 14 C FFI functions from `cactus.h` (`4.2.2`).
   - Loaded dynamically by `CactusNativeEngine` via `Native.load(...)` from the extracted `libcactus` library.
   - Return-value contract (verified against the 4.2.2 binary, see the class Javadoc and the behavior-contract section above): `cactus_load` returns 0 on success; the output functions return the first-flush byte count, not the final length — the out buffer holds the full null-terminated result at return; `cactus_embed` returns the embedding dimension; `cactus_models` returns the modality bitmask; `cactus_init` returns the prefix token count.

2. **Native Library Bundling & Loading (`CactusNativeEngine`)**
   - `xyz.e3ndr.cactusjava.CactusNativeEngine` is a 1:1 static wrapper over `cactus.h` backed by `FFI`, not intended for direct public consumption once the idiomatic wrapper (`Cactus`) is in place.
   - Uses `co.casterlabs.commons.platform.Platform` (`osDistribution`, `archTarget`) to resolve `/natives/<os>-<arch>/libcactus.{dll,so,dylib}`, extracts it to a temporary directory, and loads it into JNA (with automatic fallback to `linux-musl-<arch>` on Linux if glibc fails to load — one-way: glibc is primary, musl the fallback; the reverse is never attempted).
   - Native binaries are populated by `scripts/update_natives.py` from `cactus_runtime==4.2.2` (HuggingFace `Cactus-Compute/cactus`) into `src/main/resources/natives/<platform>/` for `macos-aarch64`, `macos-x86_64`, `linux-aarch64`, `linux-x86_64`, `linux-musl-aarch64`, `linux-musl-x86_64`, `windows-x86_64`, and `windows-aarch64` *(upstream wheels are 64-bit only; no 32-bit `arm` or `x86` wheels are published)*.
   - `natives/**` is excluded from Maven resource filtering in `pom.xml` so binaries are never corrupted.
   - Allocates 64 KiB output buffers (growing to the exact required size on the too-small error), validates return codes via `check(int)` (throwing checked `CactusException` on `< 0`, using `FFI.cactus_last_error()`), and decodes null-terminated UTF-8 strings.
   - **No JSON touching:** `CactusNativeEngine` never parses or constructs JSON. Raw JSON string parameters/returns are passed as-is and documented inline with `/* JsonObject */` or `/* JsonArray */`.

3. **Idiomatic Java Wrapper (Public API)**
   - Provide a clean, Java-21-idiomatic API (`Cactus`) over `CactusNativeEngine` and `CactusException`.
   - Manage runtime lifecycle cleanly (`cactusLoad`, `cactusInit`, `cactusReset`, `cactusSetThreads`) and map JSON request/response payloads and configuration objects to strongly typed Java models using `Rson`, rather than exposing raw JSON strings to callers.

## Tech Stack & Dependencies
Defined in `pom.xml`:
- **Language / Build:** Java 21, Maven (`maven-compiler-plugin` with `lombok` in `annotationProcessorPaths`, `maven-shade-plugin`, `maven-jar-plugin`, `maven-source-plugin`).
- **FFI:** `net.java.dev.jna:jna` (`compile`) — binds `cactus.h` (`scripts/cactus.h`) C symbols dynamically.
- **JSON:** `co.casterlabs:Rson` (`compile`) — use Rson in the high-level wrapper for all JSON serialization/deserialization instead of adding Jackson/Gson.
- **Platform Utilities:** `co.casterlabs.commons:platform` (`compile`) — use for OS/CPU architecture detection and platform-specific library naming.
- **Annotations / Boilerplate:**
  - `org.projectlombok:lombok` (`provided` + annotation processor) — use `lombok.NonNull` for non-null parameters/return types and `@StandardException`, `@NoArgsConstructor`, `@Getter`, `@Builder`, etc.
  - `org.jetbrains:annotations` (`provided`) — use `@Nullable` for nullable parameters/return types.
- **Tests:** `org.junit.jupiter:junit-jupiter` (`test`, 5.11.4) + `maven-surefire-plugin` 3.2.5 pinned in the pom.

## Project Layout & Conventions
- **Base package:** `xyz.e3ndr.cactusjava`
  - `Cactus.java` — public idiomatic Java wrapper
  - `CactusNativeEngine.java` — 1:1 wrapper over `cactus.h` + nested JNA `FFI` interface + native loader
  - `CactusException.java` — checked `Exception` (`@StandardException`)
  - `CactusModality.java` — modality bitmask enum (`CACTUS_TEXT`/`CACTUS_SPEECH`/`CACTUS_VISION`)
  - `types/` subpackage — the pure-data Rson models (no logic of their own; shapes in the Rson patterns section): response types `CactusTranscription`/`CactusWord`/`CactusStreamChunk`/`CactusCompletion`/`CactusValidation`/`CactusRenderResult` · user types `CactusTool`/`CactusToolCall`/`CactusToolParameters`/`CactusToolProperty` (fully typed tool schemas — no bare `JsonObject` holes)
  - `util/` subpackage — `NoNullSerializer`, the Rson serializer the user types ride for null-omitting wire output (the engine's schema validator rejects explicit nulls)
- `src/main/resources/natives/<os>-<arch>/` — Bundled native shared libraries (unfiltered)
- `src/test/java/` — Integration tests (native load + transcription + tool-calling paths against the bundled models in `src/test/resources/models/`, incl. the `phrase.f32.wav` TTS fixture)
- `scripts/update_natives.py` — Downloads and extracts all platform wheels from HuggingFace (`cactus_runtime`) into `src/main/resources/natives/`, fetches the 3 pinned model repos, and updates `scripts/cactus.h`; **exits non-zero on partial fetches** (fail loudly, never an incomplete tree)
- `scripts/cactus.h` — Reference C header (`cactus_runtime`) fetched alongside the native libraries
- **Code style:**
  - **Nullability annotations:** Use prefix `@NonNull` (`lombok.NonNull`) and `@Nullable` (`org.jetbrains.annotations.Nullable`) on types, including arrays (e.g., `@NonNull int[]`, `@Nullable byte[]`, `@Nullable String[]`), rather than type-use array syntax (`int @NotNull []`, `byte @Nullable []`).
  - Prefer Java 21 features (switch expressions, `try`-with-resources) where they improve clarity. Records are NOT usable for Rson-mapped models (see the Rson gotchas above).
  - Document public wrapper classes, methods, and configuration fields with concise Javadoc, especially where behavior mirrors or diverges from `scripts/cactus.h` / the upstream Python `cactus_runtime` API.

## Build & Verification
- Compile: `mvn compile`
- **Test gate (this box):** `JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 mvn -B -ntp test` — the box's default JDK 25 breaks the Java 21 target; dependencies resolve from `repo.casterlabs.co/maven`. 15 integration tests against the bundled 4.2.2 natives + models: native load + modality mask, one-shot and streaming transcription with the TTS fixture (word timestamps), tool render + complete, 3072-dim embedding, error-path pins (init-not-called, embed-on-speech-only, too-small error parsing) · plus 4 pure-Rson type tests (`CactusTypesTest`, no native): user-type serialization with the fully typed parameters, the `enum` wire-keyword override, envelope deserialization into final fields, and unsafe-instantiation deserialization of user types — 19 tests total.
- Package (builds `-original` jar, shaded jar, and `-sources` jar): `mvn package`
