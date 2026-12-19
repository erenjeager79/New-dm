# Test Results — Flux Engine V5.0

> **Status**: `UNVERIFIED` — JVM/Android tests have been written in `engine/src/test/kotlin/` but **have not been executed** because JDK 17 and Gradle are not installed in the generation environment.

## Authored Test Suites
| File | Coverage | Execution Status |
|---|---|---|
| `ByteRangeTest.kt` | Half-open `[start, end)` math, inclusive HTTP header formatting, >4 GB `Long` offsets, non-overlapping merge, coverage check, missing gaps | UNVERIFIED |
| `FluxResolveTest.kt` | URL validation, RFC 5987 & quoted `Content-Disposition`, HTML error page detection, filename sanitization, query/secret redaction, `Content-Range` parsing | UNVERIFIED |
| `FluxControllerTest.kt` | Valid/invalid 15-state transitions, duplicate resume prevention, generation fencing against stale workers | UNVERIFIED |
| `FluxAdaptiveTest.kt` | Fixed modes (`1/2/4/8/16`), small-file skip, scale-up hysteresis, cooldown, throttling backoff | UNVERIFIED |
| `FluxEngineIntegrationTest.kt` | `MockWebServer`: valid single-stream, zero-byte, parallel HTTP 206, ignored Range returning HTTP 200, changed ETag, truncated response, HTML error page, redirect chain, HTTP 429 `Retry-After`, SHA-256 verification | UNVERIFIED |

## How to Verify
```bash
./gradlew :engine:test --info
```
Replace each `UNVERIFIED` status above with real JUnit output only after running the command on JDK 17.
