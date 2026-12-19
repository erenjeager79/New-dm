# Benchmark Report — Flux Engine V5.0

> **Status**: `NOT STARTED / BLOCKED` — No fabricated benchmark results are included.

## Planned Matrix (Section 13)
- **File Sizes**: 1 MB, 10 MB, 100 MB, 500 MB, 1 GB, 5 GB, 10 GB (large transfers only with sufficient storage & explicit approval)
- **Configurations**:
  - Single-stream OkHttp
  - Fixed 2, 4, 8, 16 workers
  - Adaptive (`AUTO`)
  - Learned profile
  - Cronet (after Checkpoint G)
- **Comparison Targets** (where device access permits): ADM, 1DM, 1DM+, Gopeed, aria2, Chrome, Android DownloadManager
- **Primary Metric**: `verifiedUsefulBytes / totalElapsedSeconds` (from initiation to completed usable file)
- **Conditions**: Randomized order, separate cold vs. warm connections, repeated trials, median & tail latency, CPU/memory, tied to `appVersion` and `gitCommit`.

| Date | Commit | Device | Network | Mode | Size | Median Time (s) | Avg Useful Speed | Peak Speed | Status |
|---|---|---|---|---|---|---|---|---|---|
| — | — | — | — | — | — | — | — | — | NOT STARTED |
