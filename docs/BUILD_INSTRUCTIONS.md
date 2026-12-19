# Build Instructions — Flux Engine V5.0

## Prerequisites
- **JDK**: Eclipse Temurin 17
- **Android SDK**: API 35 (`compileSdk = 35`, `minSdk = 26`, `targetSdk = 35`)
- **Gradle**: 8.11.1 (or generate the wrapper once with `gradle wrapper --gradle-version 8.11.1`)

## Local Build Commands
```bash
# 1. Generate Gradle Wrapper binary (one-time if absent)
gradle wrapper --gradle-version 8.11.1

# 2. Run pure Kotlin & MockWebServer tests
./gradlew :engine:test

# 3. Run Android Lint
./gradlew :app:lintDebug

# 4. Assemble Debug APK
./gradlew :app:assembleDebug

# 5. Assemble Optimized Non-Debuggable Benchmark APK
./gradlew :app:assembleBenchmark

# 6. Compute APK SHA-256 checksums
sha256sum app/build/outputs/apk/debug/app-debug.apk app/build/outputs/apk/benchmark/app-benchmark.apk
```

## GitHub Actions Automated Build
1. Push this repository to GitHub on `main` (or trigger manually via **Actions -> Flux Engine Android CI -> Run workflow**).
2. Download the build artifacts:
   - `flux-engine-debug-apk` (`flux-engine-debug.apk` + `SHA256SUMS.txt`)
   - `flux-engine-benchmark-apk` (`flux-engine-benchmark.apk` + `SHA256SUMS.txt`)
   - `engine-test-reports`

## Pushing Only the Android Repository from an Exported ZIP
```bash
unzip flux-engine-v5.0-android-repo.zip -d flux-engine
cd flux-engine
git init -b main
git add .
git commit -m "feat: initial Flux Engine V5.0 Android repository"
git remote add origin https://github.com/<your-username>/<your-repo>.git
git push -u origin main
```

## Signing Identity for Personal Updates
Never commit `.jks` or `.keystore` files or passwords. Store `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, and `KEY_PASSWORD` in GitHub Repository Secrets when configuring personal release signing.
