# Changelog — Flux Engine V5.0

## [0.1.0] - 2026-12-19 (Initial Specification Scaffold)
### Added
- Root Gradle Kotlin DSL build configuration and pinned `gradle/libs.versions.toml` (`AGP 8.9.2`, `Kotlin 2.1.21`, `KSP 2.1.21-2.0.1`, `Compose BOM 2025.05.00`, `Room 2.7.1`, `DataStore 1.1.7`, `OkHttp 4.12.0`, `Coroutines 1.10.2`).
- GitHub Actions workflow `.github/workflows/android-ci.yml` for `:engine:test`, `:app:lintDebug`, `:app:assembleDebug`, `:app:assembleBenchmark`, and SHA-256 artifact checksums.
- Complete `:engine` module implementing `FluxController`, `FluxResolve`, `HttpTransport`, `OkHttpTransport`, `FluxScheduler`, `FluxAdaptive`, `FluxBufferPool`, `FluxStorage`, `FluxRecovery`, `FluxLearn`, and `FluxBench`.
- Deterministic JUnit + `MockWebServer` test suite under `engine/src/test/kotlin/`.
- Complete `:app` module with Room database, DataStore settings, `MediaStorePublisher`, `FluxDownloadService`, Material 3 theme (`#090B10` / `#151922` / `#4388FF` / `#42D6A4` / `#F1F5F9`), `DownloadsScreen`, `SettingsScreen`, and `DiagnosticsScreen`.
- Persistent project memory (`AGENTS.md`, `README.md`, and `docs/*.md`).

### Verification Status
- Source code: `IMPLEMENTED`
- Compilation / Lint / Tests / APKs: `UNVERIFIED` / `BLOCKED` locally due to absent JDK 17 and Android SDK.
