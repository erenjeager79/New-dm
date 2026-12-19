# Flux Engine V5.0 — Android Download Manager

A lightweight, personal Android download manager built with **Kotlin**, **Jetpack Compose (Material 3)**, **OkHttp**, **Coroutines**, **Room**, and **DataStore**.

> **Honest Status Notice**: Source files, unit/MockWebServer tests, Gradle version catalog, and GitHub Actions CI are **IMPLEMENTED**. Compilation, Android Lint, APK assembly, and device benchmarks are **UNVERIFIED / BLOCKED** in the generation environment because JDK 17 and the Android SDK are not installed there. Push this repository to GitHub to execute `.github/workflows/android-ci.yml` and produce real Debug and Benchmark APKs.

## Architecture
- **`:engine`** — Pure Kotlin/JVM module containing all 10 logical subsystems with zero dependency on `Activity`, `Compose`, `WebView`, or browser code:
  1. `FluxController` — Authoritative 15-state lifecycle & generation-fenced worker management
  2. `FluxResolve` — Safe URL resolution, redirect limits, `Content-Disposition` decoding, real HTTP 206 probing, HTML rejection, ETag/Last-Modified identity checks, filename sanitization
  3. `FluxTransport` / `OkHttpTransport` — Transport abstraction designed for future Cronet drop-in
  4. `FluxScheduler` — Exclusive half-open `[start, end)` range ownership, dynamic segmented workers, single-stream fallback, slow-tail splitting, `429`/`503`/`Retry-After` handling
  5. `FluxAdaptive` — EMA throughput smoothing, hysteresis, cooldowns, bottleneck detection (`AUTO`, `1`, `2`, `4`, `8`, `16`)
  6. `FluxBufferPool` & `FluxStorage` — Bounded reusable byte buffers, positional `FileChannel` writes, partial-write loop, fsync checkpoints, SHA-256 verification
  7. `FluxRecovery` — Checkpoint coordination, bounded exponential backoff + jitter, expired URL identity validation
  8. `FluxLearn` — Lightweight local profile learning with confidence scoring, expiry, and regression rollback (no signed URLs stored)
  9. `FluxBench` — Monotonic `System.nanoTime()` telemetry & redacted diagnostic report export
- **`:app`** — Minimal dark Material 3 UI (`#090B10` / `#151922` / `#4388FF` / `#42D6A4` / `#F1F5F9`):
  - **Downloads**: URL input, explicit Paste & Download, Batch URL dialog, progress/speed/ETA/workers, pause/resume/cancel/retry, open/share, delete with confirmation
  - **Settings**: Auto performance mode, manual workers, simultaneous files (default 1), SAF destination folder, Wi-Fi-only, speed limits, auto-retry, notifications, learning toggle & reset
  - **Diagnostics**: Transport/protocol, speed, workers, TTFB, retries/errors, stage durations, benchmark history, redacted report export
  - **Background**: `FluxDownloadService` (`dataSync` foreground service with pause/resume/cancel notification actions)

## Quick Build (GitHub Actions or Local JDK 17 + Android SDK)
See [docs/BUILD_INSTRUCTIONS.md](docs/BUILD_INSTRUCTIONS.md).

```bash
# If gradle-wrapper.jar has not been generated locally yet:
gradle wrapper --gradle-version 8.11.1

./gradlew :engine:test :app:lintDebug :app:assembleDebug :app:assembleBenchmark
```

## Documentation Index
- [AGENTS.md](AGENTS.md)
- [docs/REQUIREMENTS.md](docs/REQUIREMENTS.md)
- [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)
- [docs/TASKS.md](docs/TASKS.md)
- [docs/PROGRESS.md](docs/PROGRESS.md)
- [docs/DECISIONS.md](docs/DECISIONS.md)
- [docs/KNOWN_ISSUES.md](docs/KNOWN_ISSUES.md)
- [docs/TEST_RESULTS.md](docs/TEST_RESULTS.md)
- [docs/BENCHMARKS.md](docs/BENCHMARKS.md)
- [docs/BUILD_INSTRUCTIONS.md](docs/BUILD_INSTRUCTIONS.md)
- [docs/CHANGELOG.md](docs/CHANGELOG.md)
