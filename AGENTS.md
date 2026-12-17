# AGENTS.md

## Overview
`cactus-java` (`xyz.e3ndr:cactus-java`) is a Java 21 binding and idiomatic wrapper for the **Cactus Runtime** (models: Needle 3 text, Whistle speech, Mirage vision; currently targeting `cactus_runtime` **4.2.2**).

It binds directly to the C FFI (`cactus.h`) via **JNA** (`net.java.dev.jna:jna`), bundles the prebuilt `libcactus` shared libraries from `cactus_runtime` `4.2.2` wheels under `src/main/resources/natives/`, and exposes a 1:1 low-level API (`CactusNativeEngine`) plus an idiomatic Java API (`Cactus`) on top.

## Architecture
Keep the low-level FFI surface cleanly separated from the public Java API:

1. **Raw JNA Layer (`CactusNativeEngine.FFI`)**
   - Package-private `CactusNativeEngine.FFI` extends JNA's `Library` and declares the 14 C FFI functions from `cactus.h` (`4.2.2`).
   - Loaded dynamically by `CactusNativeEngine` via `Native.load(...)` from the extracted `libcactus` library.
   - Return-value contract (verified against the 4.2.2 binary, see the class Javadoc): `cactus_load` returns 0 on success; the output functions return the first-flush byte count, not the final length — the out buffer holds the full null-terminated result at return; `cactus_embed` returns the embedding dimension; `cactus_models` returns the modality bitmask.

2. **Native Library Bundling & Loading (`CactusNativeEngine`)**
   - `xyz.e3ndr.cactusjava.CactusNativeEngine` is a 1:1 static wrapper over `cactus.h` backed by `FFI`, not intended for direct public consumption once the idiomatic wrapper (`Cactus`) is in place.
   - Uses `co.casterlabs.commons.platform.Platform` (`osDistribution`, `archTarget`) to resolve `/natives/<os>-<arch>/libcactus.{dll,so,dylib}`, extracts it to a temporary directory, and loads it into JNA (with automatic fallback to `linux-musl-<arch>` on Linux if glibc fails to load).
   - Native binaries are populated by `scripts/update_natives.py` from `cactus_runtime==4.2.2` (HuggingFace `Cactus-Compute/cactus`) into `src/main/resources/natives/<platform>/` for `macos-aarch64`, `macos-x86_64`, `linux-aarch64`, `linux-x86_64`, `linux-musl-aarch64`, `linux-musl-x86_64`, `windows-x86_64`, and `windows-aarch64` *(upstream wheels are 64-bit only; no 32-bit `arm` or `x86` wheels are published)*.
   - `natives/**` is excluded from Maven resource filtering in `pom.xml` so binaries are never corrupted.
   - Allocates output buffers, validates return codes via `check(int)` (throwing checked `CactusException` on `< 0`, using `FFI.cactus_last_error()`), and decodes null-terminated UTF-8 strings.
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

## Project Layout & Conventions
- **Base package:** `xyz.e3ndr.cactusjava`
  - `Cactus.java` — public idiomatic Java wrapper
  - `CactusNativeEngine.java` — 1:1 wrapper over `cactus.h` + nested JNA `FFI` interface + native loader
  - `CactusException.java` — checked `Exception` (`@StandardException`)
  - `CactusModality.java` — modality bitmask enum (`CACTUS_TEXT`/`CACTUS_SPEECH`/`CACTUS_VISION`)
  - Typed JSON models (Rson, `@JsonField`-mapped; Rson requires a no-arg constructor per class, so these are classes, not records): `CactusTranscription`/`CactusWord`/`CactusStreamChunk` (speech) · `CactusTool`/`CactusToolCall`/`CactusCompletion`/`CactusValidation`/`CactusRenderResult` (text/agent)
- `src/main/resources/natives/<os>-<arch>/` — Bundled native shared libraries (unfiltered)
- `src/test/java/` — Integration tests (native load + transcription + tool-calling paths against the bundled models in `src/test/resources/models/`, incl. the `phrase.f32.wav` TTS fixture)
- `scripts/update_natives.py` — Downloads and extracts all platform wheels from HuggingFace (`cactus_runtime`) into `src/main/resources/natives/` and updates `scripts/cactus.h`
- `scripts/cactus.h` — Reference C header (`cactus_runtime`) fetched alongside the native libraries
- **Code style:**
  - **Nullability annotations:** Use prefix `@NonNull` (`lombok.NonNull`) and `@Nullable` (`org.jetbrains.annotations.Nullable`) on types, including arrays (e.g., `@NonNull int[]`, `@Nullable byte[]`, `@Nullable String[]`), rather than type-use array syntax (`int @NotNull []`, `byte @Nullable []`).
  - Prefer Java 21 features (records, switch expressions, `try`-with-resources) where they improve clarity.
  - Document public wrapper classes, methods, and configuration fields with concise Javadoc, especially where behavior mirrors or diverges from `scripts/cactus.h` / the upstream Python `cactus_runtime` API.

## Build & Verification
- Compile: `mvn compile`
- Run tests: `mvn test`
- Package (builds `-original` jar, shaded jar, and `-sources` jar): `mvn package`