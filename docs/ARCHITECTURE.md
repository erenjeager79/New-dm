# Architecture — Flux Engine V5.0

```text
Paste URL / Share Intent / Batch Input
                 │
         ┌───────▼────────┐
         │ FluxController │  (15 explicit states, generation fencing)
         └───────┬────────┘
                 │
         ┌───────▼────────┐
         │   FluxResolve  │  (redirects, RFC 5987, 206 probe, ETag, HTML reject)
         └───────┬────────┘
                 │
     ┌───────────┴───────────┐
     ▼                       ▼
┌──────────┐          ┌──────────────┐
│FluxLearn │          │ FluxAdaptive │ (AUTO / 1 / 2 / 4 / 8 / 16)
└────┬─────┘          └──────┬───────┘
     └───────────┬───────────┘
         ┌───────▼────────┐
         │ FluxScheduler  │  ([startInclusive, endExclusive), work-stealing)
         └───────┬────────┘
                 │
         ┌───────▼────────┐
         │ HttpTransport  │  (OkHttpTransport now; CronetTransport planned)
         └───────┬────────┘
                 │
     Parallel Transfer Workers
                 │
         ┌───────▼────────┐
         │ FluxBufferPool │  (bounded reusable byte arrays / Direct ByteBuffers)
         └───────┬────────┘
                 │
         ┌───────▼────────┐
         │  FluxStorage   │  (positional FileChannel + fsync checkpoints)
         └───────┬────────┘
                 │
       Integrity Verification (range coverage + size + optional SHA-256)
                 │
       MediaStore / SAF Publication (temp preserved until publish succeeds)
                 │
          Completed File
```

## Module Boundaries
- **`:engine`** (`dev.flux.engine.*`): Pure Kotlin/JVM library. Compiles and runs JUnit + MockWebServer tests on JVM without an Android emulator.
- **`:app`** (`dev.flux.app.*`): Android application integrating Room, DataStore, MediaStore/SAF publisher, `FluxDownloadService`, and Jetpack Compose Material 3 screens.

## Concurrency & Correctness Guarantees
1. **Single authoritative state transitions**: Per-task `Mutex` inside `FluxController` prevents duplicate starts, contradictory states, and simultaneous resumes.
2. **Generation fencing**: Every `restart`, `cancel`, or URL replacement increments `generation: Long`. Workers carrying stale generations are rejected before mutating state or committing checkpoints.
3. **Byte-range invariant**: Committed intervals are tracked as sorted, non-overlapping half-open `[startInclusive, endExclusive)` `Long` ranges. HTTP headers are formatted as `bytes=${start}-${endExclusive - 1}`.
4. **Durability ordering**: `receivedBytes` -> `FileChannel.write` (`writtenBytes`) -> `FileChannel.force(false)` (`checkpointedBytes`) -> Room checkpoint commit -> range coverage + SHA-256 check (`verifiedBytes`) -> MediaStore/SAF publish (`publishedBytes`).
5. **Security & privacy**: Sensitive query parameters and credentials are redacted from logs, diagnostic exports, and `FluxLearn` profiles. Cross-origin redirects strip `Authorization` and `Cookie` headers. TLS validation is never disabled.
