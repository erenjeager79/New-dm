# Requirements Matrix — Flux Engine V5.0

| ID | Requirement | Module | Status |
|---|---|---|---|
| REQ-01 | File integrity first: SHA-256 verification, range coverage validation, no HTTP 200 append to partial file | `:engine` | IMPLEMENTED (UNVERIFIED compile) |
| REQ-02 | Two-module architecture (`:app` and `:engine`), engine independent of UI/WebView | Root / Gradle | IMPLEMENTED (UNVERIFIED compile) |
| REQ-03 | Authoritative 15-state `FluxController` with generation IDs | `:engine` | IMPLEMENTED (UNVERIFIED compile) |
| REQ-04 | `FluxResolve` URL validation, redirects, RFC 5987 filename, real HTTP 206 probe, HTML rejection, redaction | `:engine` | IMPLEMENTED (UNVERIFIED compile) |
| REQ-05 | `HttpTransport` interface + `OkHttpTransport` (HTTP/1.1 & HTTP/2, pooling, `identity` encoding for ranges) | `:engine` | IMPLEMENTED (UNVERIFIED compile) |
| REQ-06 | `FluxScheduler` `[startInclusive, endExclusive)` exclusive ownership, `Long` offsets, single-stream fallback, slow-tail split | `:engine` | IMPLEMENTED (UNVERIFIED compile) |
| REQ-07 | `FluxAdaptive` modes `AUTO`, `1`, `2`, `4`, `8`, `16` with smoothing, hysteresis, cooldowns, backoff | `:engine` | IMPLEMENTED (UNVERIFIED compile) |
| REQ-08 | `FluxBufferPool` & `FluxStorage` positional `FileChannel` writes, partial-write handling, fsync checkpoint | `:engine` | IMPLEMENTED (UNVERIFIED compile) |
| REQ-09 | `FluxRecovery` Room persistence, bounded exponential backoff + jitter, `Retry-After`, expired URL validation | `:engine` / `:app` | IMPLEMENTED (UNVERIFIED compile) |
| REQ-10 | `FluxLearn` local host/network/size profiles, confidence, expiry, rollback, no signed URLs | `:engine` | IMPLEMENTED (UNVERIFIED compile) |
| REQ-11 | `FluxBench` monotonic clock metrics & redacted diagnostic report export | `:engine` | IMPLEMENTED (UNVERIFIED compile) |
| REQ-12 | Foreground service with notifications & pause/resume/cancel actions | `:app` | IMPLEMENTED (UNVERIFIED compile) |
| REQ-13 | Minimal Material 3 dark UI (`#090B10`, `#151922`, `#4388FF`, `#42D6A4`, `#F1F5F9`) — 3 screens | `:app` | IMPLEMENTED (UNVERIFIED compile) |
| REQ-14 | Deterministic unit & `MockWebServer` test suite | `:engine` | IMPLEMENTED (UNVERIFIED run) |
| REQ-15 | Reproducible Gradle version catalog & GitHub Actions CI | Root / `.github` | IMPLEMENTED (UNVERIFIED CI) |
| REQ-16 | Cronet secondary transport & HTTP/3 evaluation | `:engine` | NOT STARTED |
| REQ-17 | Competitor benchmarks & physical device verification | QA | BLOCKED (no device/SDK) |
