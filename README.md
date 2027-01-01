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
        <version>TAG_OR_SHA</version>
    </dependency>
</dependencies>
```

Gradle (Groovy): `implementation 'io.github.e3ndr:cactus-java:TAG_OR_SHA'` with the `maven { url 'https://jitpack.io' }` repository.

## Quick start

```java
Cactus.loadModel(whistleBytes);                  // the .cact bundle
float[] pcm = /* 16 kHz mono float32, -1..1 */;
CactusTranscription t = Cactus.transcribe(pcm, "en", null, true);
System.out.println(t.text);
```

## Live transcription — the trick

```java
try (CactusTrickTranscriber session = Cactus.startTrickTranscription(null, null)) {
    String partial = session.process(chunk, chunk.length); // the rolling preview, or null
    // ...print it, render captions, whatever...
    String done = session.commit(); // at a VAD segment boundary: the finalized partial
} // close() final-flushes the pending tail and releases the session
```

The session squelches the engine's #179 completions ("thank you" and friends minted over quiet spans, re-minted at drifting offsets) by default; `startTrickTranscription(null, null, false)` turns the guard off for feeds pre-filtered by silero.

Why the trick: the native streaming session (`startStreamingTranscription`) re-encodes the whole uncommitted tail on every chunk — O(n) per chunk, capped at ~30 s of tail, steep past ~5-6 s of unbroken audio — so it is **deprecated**. The trick transcriber runs a 1 s fast pass + a 5 s local recompute (3 s step) over the stateless clip transcriber instead: bounded cost per pass, the session auto-commits in 5 s blocks so a long unbroken utterance keeps going, and it never buffers the stream — the full audio is the caller's responsibility.

## Examples

Runnable `main()`s in `src/test/java/xyz/e3ndr/cactusjava/debug/`:

- `TrickTranscriptionExample` — a fixture file through the trick session: live partials, then the commit flush
- `MicrophoneExample` — a live microphone: capture thread → queue → trick session
- `StreamingTranscriptionExample` — the deprecated native path, for reference

## The contract

[AGENTS.md](AGENTS.md) is the verified behavior contract: the 14-function quirks, session lifecycle, the streaming cost model, and the Rson wire patterns. Read it before building anything new or contributing.
