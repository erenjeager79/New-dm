export type VerificationStatus = 'IMPLEMENTED' | 'UNVERIFIED' | 'BLOCKED' | 'NOT STARTED';

export interface CheckpointEntry {
  id: string;
  title: string;
  scope: string;
  status: VerificationStatus;
  detail: string;
}

export interface EnvironmentCheck {
  tool: string;
  present: boolean;
  note: string;
}

export const ENVIRONMENT_CHECKS: EnvironmentCheck[] = [
  { tool: 'git', present: true, note: 'Available at /usr/bin/git' },
  { tool: 'JDK 17 (java / javac)', present: false, note: 'Not installed in this container — APK compilation runs in GitHub Actions' },
  { tool: 'Gradle 8.11.1', present: false, note: 'Not installed — gradle-wrapper.properties is pinned; CI uses setup-gradle@v4' },
  { tool: 'Android SDK (API 35)', present: false, note: 'ANDROID_HOME / ANDROID_SDK_ROOT unset — CI installs SDK automatically' },
  { tool: 'Android Device / Emulator', present: false, note: 'Physical device verification pending after CI APK build' },
];

export const CHECKPOINTS: CheckpointEntry[] = [
  {
    id: 'A',
    title: 'First Working APK',
    scope: 'Gradle KTS, version catalog, GitHub Actions CI, Compose UI, OkHttp single-stream download',
    status: 'IMPLEMENTED',
    detail: 'All source files written in native formats. Compile/APK assembly awaits JDK 17 + Android SDK in CI.',
  },
  {
    id: 'B',
    title: 'Correct HTTP Engine',
    scope: 'Redirects, RFC 5987 filenames, HTTP 206 Content-Range probing, HTML rejection, redaction',
    status: 'IMPLEMENTED',
    detail: 'Implemented in FluxResolve.kt and OkHttpTransport.kt with JUnit tests written.',
  },
  {
    id: 'C',
    title: 'Parallel Segmented Engine',
    scope: 'Half-open Long ranges, exclusive ownership, slow-tail splitting, positional FileChannel, HTTP 200 fallback',
    status: 'IMPLEMENTED',
    detail: 'Implemented in FluxScheduler.kt and FluxStorage.kt with MockWebServer integration tests.',
  },
  {
    id: 'D',
    title: 'Persistent Engine & Background',
    scope: 'Room entities/DAO, pause/resume, retries with jitter, MediaStore/SAF, foreground service',
    status: 'IMPLEMENTED',
    detail: 'Implemented in FluxDatabase.kt, FluxRecovery.kt, MediaStorePublisher.kt, and FluxDownloadService.kt.',
  },
  {
    id: 'E',
    title: 'Adaptive Engine',
    scope: 'AUTO/1/2/4/8/16 modes, EMA smoothing, hysteresis, cooldowns, throttling backoff',
    status: 'IMPLEMENTED',
    detail: 'Implemented in FluxAdaptive.kt with unit tests in FluxAdaptiveTest.kt.',
  },
  {
    id: 'F',
    title: 'Optimized Buffer & Storage',
    scope: 'Bounded reusable FluxBufferPool, fsync checkpoint ordering, SHA-256 verification',
    status: 'IMPLEMENTED',
    detail: 'Implemented in FluxBufferPool.kt and FluxStorage.kt; memory/throughput profiling awaits device.',
  },
  {
    id: 'G',
    title: 'Dual Transport (Cronet)',
    scope: 'Cronet transport implementation, HTTP/3 evaluation, parity test suite',
    status: 'NOT STARTED',
    detail: 'Deferred per Section 16 until OkHttp baseline is benchmarked. HttpTransport interface is ready.',
  },
  {
    id: 'H',
    title: 'Intelligent Local Learning',
    scope: 'Host/network/size profiles, confidence scoring, expiry, regression rollback, no signed URLs',
    status: 'IMPLEMENTED',
    detail: 'Implemented in FluxLearn.kt and RoomProfileStore.',
  },
  {
    id: 'I',
    title: 'Competitive Delivery & Benchmarks',
    scope: 'Full regression run, physical device test, competitor benchmarks, final signed APKs',
    status: 'BLOCKED',
    detail: 'Requires pushing repository to GitHub Actions and running tests on an Android device.',
  },
];
