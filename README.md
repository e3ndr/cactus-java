# cactus-java

Java 21 bindings for the [Cactus runtime](https://cactuscompute.com) — **Needle 3** (text), **Whistle** (speech), **Mirage** (vision). A JNA binding of `cactus_runtime` 4.2.2's flat 14-function C API, plus an idiomatic session-based wrapper on top. 🌵

## Getting started (JitPack)

Maven:

```xml
<repositories>
    <repository>
        <id>jitpack.io</id>
        <url>https://jitpack.io</url>
    </repository>
</repositories>

<dependencies>
    <dependency>
        <groupId>io.github.e3ndr</groupId>
        <artifactId>cactus-java</artifactId>
        <version>1.0.0</version> <!-- a git tag; a commit SHA works too -->
    </dependency>
</dependencies>
```

Gradle (Groovy): `implementation 'io.github.e3ndr:cactus-java:1.0.0'` with the `maven { url 'https://jitpack.io' }` repository.

Cut a tag to pin a release (`git tag 1.0.0 && git push --tags`) — until one exists, use a commit SHA as the version.

## Quick start

```java
Cactus.loadModel(whistleBytes);                  // the .cact bundle
float[] pcm = /* 16 kHz mono float32, -1..1 */;
CactusTranscription t = Cactus.transcribe(pcm, "en", null, true);
System.out.println(t.text);
```

## Live transcription — the trick

```java
try (CactusTrickTranscriber session = Cactus.startTrickTranscription(null, null, false)) {
    String partial = session.process(chunk, chunk.length); // the rolling preview, or null
    // ...print it, render captions, whatever...
    CactusTranscription fin = session.stop(); // one whole-buffer pass — the source of truth
}
```

The name is honest: the engine never had a streaming mode, it had a re-decode loop. The native streaming session (`startStreamingTranscription`) is **deprecated** — every chunk re-encodes the whole uncommitted tail, so per-chunk cost is O(n) (capped at ~30 s of tail) and climbs steeply past ~5-6 s of unbroken audio. The trick transcriber runs a rolling 3 s preview window over the stateless clip transcriber instead: O(1) per chunk, one O(n) pass on `stop()`. The full cost model — verified on 4.0.0 and 4.2.2, wasm and native — is in [AGENTS.md](AGENTS.md).

## Examples

Runnable `main()`s in `src/test/java/xyz/e3ndr/cactusjava/debug/`:

- `TrickTranscriptionExample` — a fixture file through the trick session: live partials, then the final pass
- `MicrophoneExample` — a live microphone: capture thread → queue → trick session
- `StreamingTranscriptionExample` — the deprecated native path, for reference

## The contract

[AGENTS.md](AGENTS.md) is the verified behavior contract: the 14-function quirks, session lifecycle, the streaming cost model, and the Rson wire patterns. Read it before binding anything new.
