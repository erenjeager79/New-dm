# Known Issues & Limitations — Flux Engine V5.0

1. **`gradle-wrapper.jar` / `gradlew` not generated** (`KNOWN LIMITATION`): The generation container has no JDK or Gradle binary. Run `gradle wrapper --gradle-version 8.11.1` locally and commit the generated files. GitHub Actions CI already handles this cleanly using `gradle/actions/setup-gradle@v4`.
2. **Uncompiled / unexecuted tests** (`BLOCKED` in generation container): `:engine:test`, `:app:lintDebug`, `:app:assembleDebug`, and `:app:assembleBenchmark` have not yet been executed against a JDK 17 / Android SDK toolchain.
3. **Cronet / HTTP/3 not yet implemented** (`NOT STARTED`): Deferred to Checkpoint G pending verified OkHttp baseline benchmarks per Section 16.
4. **Release signing key not configured** (`KNOWN LIMITATION`): `benchmark` build type is signed with the debug keystore strictly for local testing. Never commit release `.jks` keystores or passwords; configure GitHub Secrets for personal release signing.
5. **Physical device & background restrictions untested** (`BLOCKED`): Doze mode, OEM battery killers, screen-off transfers, and SAF permission revocation require real Android device verification.
