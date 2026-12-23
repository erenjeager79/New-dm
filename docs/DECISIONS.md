# Engineering Decisions — Flux Engine V5.0

## ADR-001: Pure JVM `:engine` Module
- **Decision**: Keep `:engine` as a pure `org.jetbrains.kotlin.jvm` library (Java 17 bytecode) with zero Android framework imports.
- **Rationale**: Allows fast deterministic JUnit + `MockWebServer` tests on any JVM host and enables future reuse outside the Compose UI.

## ADR-002: Toolchain Version Pinning (Gradle 8.11.1 / AGP 8.9.2 / Kotlin 2.1.21)
- **Decision**: Use Kotlin `2.1.21`, KSP `2.1.21-2.0.1`, AGP `8.9.2`, Gradle `8.11.1`, Compose BOM `2025.05.00`, Room `2.7.1`, DataStore `1.1.7`, OkHttp `4.12.0`, Coroutines `1.10.2`.
- **Rationale**: Avoids AGP 9.x breaking DSL shifts and ensures exact Kotlin-to-KSP2 compiler pairing.

## ADR-003: Omit Fabricated `gradle-wrapper.jar`
- **Decision**: Provide `gradle/wrapper/gradle-wrapper.properties` pinned to Gradle `8.11.1` and configure GitHub Actions to run `gradle/actions/setup-gradle@v4` when `./gradle/wrapper/gradle-wrapper.jar` is absent.
- **Rationale**: Never fabricate binary wrapper JARs in an environment without JDK/Gradle.

## ADR-004: OkHttp First, Cronet Deferred (Checkpoint G)
- **Decision**: Define a transport-agnostic `HttpTransport` interface and implement `OkHttpTransport` first. Keep Cronet out of `:app` until OkHttp baseline benchmarks are recorded.
- **Rationale**: Satisfies Section 16 without inflating APK size or adding unverified native dependencies.

## ADR-005: Half-Open `Long` Ranges & Exclusive Ownership
- **Decision**: All internal ranges use `[startInclusive, endExclusive)` with `Long` bounds, converted to HTTP inclusive `Range: bytes=start-(end-1)` strictly at request time.
- **Rationale**: Eliminates off-by-one bugs, 32-bit overflow above 2 GiB, and overlapping writes.

## ADR-006: Manual Dependency Injection
- **Decision**: Wire dependencies in `FluxApplication` without Hilt/Dagger.
- **Rationale**: Keeps build fast, APK small, and avoids extra annotation-processing overhead.

## ADR-007: Standalone 5-Tab Browser Prototype (`:browser-prototype`)
- **Decision**: Build the minimalist 5-tab HTTPS-only WebView browser in a separate `:browser-prototype` application module (`dev.flux.browser`) wired directly to `:engine`'s `FluxController` via `BrowserDownloadBridge`, leaving `:app` untouched until validated. Pass `Cookie`, `User-Agent`, and `Referer` through an ephemeral in-memory map inside `FluxController` (never persisted to Room or diagnostic exports).
- **Rationale**: Preserves `:app`'s no-bloat boundary during prototyping, tests real OkHttp parallel range downloads with session headers, and keeps future merge into `:app` behind a single adapter interface.
