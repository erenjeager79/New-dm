# Micro-Task Log — Flux Engine V5.0

- [x] **T01** Inspect environment (`java`, `ANDROID_HOME`, `git`, filesystem) — Confirmed JDK & Android SDK unavailable.
- [x] **T02** Verify stable Gradle / AGP / Kotlin / KSP / Compose / OkHttp / Room / DataStore coordinates via documentation lookup.
- [x] **T03** Create root Gradle config (`settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `gradle/libs.versions.toml`, `gradle/wrapper/gradle-wrapper.properties`).
- [x] **T04** Create GitHub Actions workflow (`.github/workflows/android-ci.yml`).
- [x] **T05** Establish persistent project memory (`AGENTS.md`, `README.md`, `docs/*.md`).
- [x] **T06** Implement `:engine` models, state machine, and range math (`DownloadModels.kt`).
- [x] **T07** Implement `FluxController`, `FluxResolve`, `HttpTransport`, and `OkHttpTransport`.
- [x] **T08** Implement `FluxScheduler`, `FluxAdaptive`, `FluxBufferPool`, `FluxStorage`, `FluxRecovery`, `FluxLearn`, `FluxBench`.
- [x] **T09** Implement `:engine` unit & `MockWebServer` test suite.
- [x] **T10** Implement `:app` Room database, DataStore settings, `MediaStorePublisher`, `FluxDownloadService`, and `FluxApplication`.
- [x] **T11** Implement `:app` Material 3 theme, `MainActivity`, `FluxViewModel`, `DownloadsScreen`, `SettingsScreen`, and `DiagnosticsScreen`.
- [ ] **T12** Run `gradle wrapper --gradle-version 8.11.1` on JDK 17 host to commit authentic `gradle-wrapper.jar`, `gradlew`, `gradlew.bat`.
- [ ] **T13** Execute `:engine:test`, `:app:lintDebug`, `:app:assembleDebug`, `:app:assembleBenchmark` via GitHub Actions CI.
- [ ] **T14** Verify physical device installation, background execution, and screen-off recovery.
- [ ] **T15** Implement & evaluate Cronet secondary transport (Checkpoint G) after OkHttp baseline benchmarks.
