# AGENTS.md — Flux Engine V5.0 Persistent Project Memory

## Project Identity
- **Name**: Flux Engine (personal Android download manager APK)
- **Modules**: `:engine` (pure Kotlin/JVM, zero Android UI dependencies) and `:app` (Jetpack Compose Material 3)
- **Application ID**: `dev.flux.app`
- **Source of Truth**: `FLUX_ENGINE_V5.0_FULL_SPECIFICATION-2.txt`

## Before Every New Development Session
1. Read `AGENTS.md`, `docs/PROGRESS.md`, `docs/DECISIONS.md`, and `docs/KNOWN_ISSUES.md`.
2. Inspect actual repository state (`git status`, `git log -n 5`, Gradle build files).
3. Identify the last verified checkpoint and continue from the next incomplete micro-task.
4. Never regenerate working modules or overwrite unrelated user changes.

## Non-Negotiable Engineering Rules
- **File integrity first**: Never append HTTP 200 full responses to partial files. Never combine bytes from different ETag/Last-Modified versions. Never delete valid temporary files until publication succeeds.
- **64-bit offsets**: Always use `Long` for file sizes, offsets, and progress.
- **Exclusive range ownership**: Internal intervals are `[startInclusive, endExclusive)`. Translate to inclusive HTTP `Range: bytes=start-endInclusive`.
- **Honest verification**: Never fabricate APKs, CI runs, compiler output, or benchmark numbers. Use explicit status labels from Section 25.
- **Small verified micro-tasks**: Predict failure modes, write deterministic tests, inspect diffs, compile, and verify before advancing.
- **No bloat**: Do not add browsers, media sniffers, HLS/DASH, torrents, ads, telemetry, subscriptions, or unnecessary permissions.

## Current Checkpoint Status
- **Environment**: Generated in a container without JDK or Android SDK (`java: not found`, `ANDROID_HOME` unset).
- **Code status**: `IMPLEMENTED` for Checkpoints A–F and H core architecture (`:engine` + `:app` + tests + CI).
- **Build/APK status**: `BLOCKED` locally due to missing JDK 17 / Android SDK; push to GitHub to run `.github/workflows/android-ci.yml`.
- **Cronet (Checkpoint G)**: `NOT STARTED` (requires stable benchmarked OkHttp baseline first per Section 16).
