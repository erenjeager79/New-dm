import {
  Check,
  CheckCircle2,
  Copy,
  Download,
  Film,
  Image as ImageIcon,
  Loader2,
  Package,
  Volume2,
} from 'lucide-react';
import { useState } from 'react';
import type { EncodeProgressUpdate } from '../render/mp4Exporter';
import {
  DELIVERY_SPECS,
  formatSec,
  SPEC_FPS,
  type DeliverySpecItem,
  type IntroConfig,
  type VideoQcReport,
} from '../types/intro';

export interface FileRenderState {
  phase: 'idle' | 'audio' | 'frames' | 'encoding' | 'done' | 'error';
  framesDone: number;
  totalFrames: number;
  jobId?: string;
  qc?: VideoQcReport;
  error?: string;
}

interface ExportSectionProps {
  config: IntroConfig;
  beatSheetJson: string;
  isExportingPack: boolean;
  isExportingAudio: boolean;
  fileStates: Record<string, FileRenderState>;
  exportMessage: string | null;
  onRenderAllPack: () => void;
  onRenderSingleMp4: (spec: DeliverySpecItem) => void;
  onDownloadSingleJob: (jobId: string, fileName: string) => void;
  onExportWav: () => void;
  onExportPng: () => void;
}

export function ExportSection({
  config,
  beatSheetJson,
  isExportingPack,
  isExportingAudio,
  fileStates,
  exportMessage,
  onRenderAllPack,
  onRenderSingleMp4,
  onDownloadSingleJob,
  onExportWav,
  onExportPng,
}: ExportSectionProps) {
  const [copiedJson, setCopiedJson] = useState(false);

  const isExactSpecDuration =
    Math.abs(config.durationSec - 2.0) < 0.005 || Math.abs(config.durationSec - 4.0) < 0.005;
  const totalFrames = Math.round(config.durationSec * SPEC_FPS);

  const handleDownloadJson = () => {
    const blob = new Blob([beatSheetJson], { type: 'application/json' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `phoenix-player-intro-${config.aspectRatio.replace(':', 'x')}-${config.durationSec.toFixed(2)}s.json`;
    document.body.appendChild(a);
    a.click();
    a.remove();
    URL.revokeObjectURL(url);
  };

  const handleCopyJson = async () => {
    try {
      await navigator.clipboard.writeText(beatSheetJson);
    } catch {
      const textarea = document.createElement('textarea');
      textarea.value = beatSheetJson;
      textarea.style.position = 'fixed';
      textarea.style.opacity = '0';
      document.body.appendChild(textarea);
      textarea.select();
      document.execCommand('copy');
      textarea.remove();
    }
    setCopiedJson(true);
    window.setTimeout(() => setCopiedJson(false), 1800);
  };

  const formatBytes = (bytes: number) => `${(bytes / (1024 * 1024)).toFixed(2)} MB`;

  const renderPhaseLabel = (st: FileRenderState | undefined): string => {
    if (!st || st.phase === 'idle') return 'Ready';
    if (st.phase === 'audio') return 'Mastering -1.0 dBFS audio...';
    if (st.phase === 'frames') return `Rendering frame ${st.framesDone}/${st.totalFrames}`;
    if (st.phase === 'encoding') return 'Encoding H.264 / AAC MP4...';
    if (st.phase === 'error') return st.error || 'Failed';
    if (st.qc) {
      return `${st.qc.videoProfile} · ${st.qc.nbFrames}f · ${st.qc.videoBitrateMbps} Mbps · ${st.qc.audioMaxVolumeDb} dBFS`;
    }
    return 'Verified';
  };

  return (
    <section
      id="export"
      className="scroll-mt-24 rounded-xl border border-[#262420] bg-[#111114] p-5 sm:p-6"
    >
      {/* Delivery Spec Header */}
      <div className="mb-5 flex flex-wrap items-start justify-between gap-4 border-b border-[#262420] pb-5">
        <div>
          <h2 className="text-lg font-semibold text-[#f0ebe1]">
            Final Delivery Pack — 5 Spec MP4s
          </h2>
          <p className="mt-1 max-w-2xl text-sm text-[#a39b8b]">
            Renders all five exact shapes natively at 24 fps CFR, H.264 High, yuv420p, Rec.709 limited range, ~10 Mbps, pure #000000 background, with identical AAC-LC 48 kHz stereo audio peaked at −1.0 dBFS.
          </p>
        </div>
        <button
          type="button"
          disabled={isExportingPack}
          onClick={onRenderAllPack}
          className="inline-flex items-center gap-2 whitespace-nowrap shrink-0 rounded-lg bg-[#d4af6a] px-5 py-2.5 text-xs font-semibold text-[#070709] transition-colors hover:bg-[#f2ce82] disabled:opacity-60 cursor-pointer"
        >
          {isExportingPack ? (
            <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />
          ) : (
            <Package className="h-4 w-4" aria-hidden="true" />
          )}
          <span>
            {isExportingPack
              ? 'Rendering 5 MP4s...'
              : 'Render All 5 MP4s (.zip)'}
          </span>
        </button>
      </div>

      {!isExactSpecDuration && (
        <p className="mb-4 rounded-lg border border-[#3a352c] bg-[#070709] px-4 py-2.5 text-xs text-[#f2ce82]">
          Delivery spec calls for exactly 2.00s (48 frames) or 4.00s (96 frames). Select a preset in the controls panel so every file matches strictly.
        </p>
      )}

      {/* Five Exact Spec File Rows */}
      <div className="mb-6 divide-y divide-[#262420] overflow-hidden rounded-lg border border-[#262420] bg-[#070709]">
        {DELIVERY_SPECS.map((spec) => {
          const st = fileStates[spec.fileName];
          const busy =
            st?.phase === 'audio' || st?.phase === 'frames' || st?.phase === 'encoding';
          const pct =
            st && st.totalFrames > 0
              ? st.phase === 'done'
                ? 100
                : st.phase === 'encoding'
                  ? 96
                  : Math.round((st.framesDone / st.totalFrames) * 90)
              : 0;

          return (
            <div
              key={spec.fileName}
              className="flex flex-col gap-3 px-4 py-3.5 sm:flex-row sm:items-center sm:justify-between"
            >
              <div className="min-w-0 flex-1 space-y-1">
                <div className="flex flex-wrap items-center gap-x-3 gap-y-1">
                  <span className="font-mono text-sm font-medium text-[#f0ebe1]">
                    {spec.fileName}
                  </span>
                  <span className="font-mono text-xs tabular-nums text-[#d4af6a]">
                    {spec.width}×{spec.height}
                  </span>
                  <span className="text-xs text-[#a39b8b]">
                    {spec.usedBy}
                  </span>
                </div>
                <div className="flex flex-wrap items-center gap-x-2.5 gap-y-1 text-xs text-[#a39b8b]">
                  {st?.phase === 'done' && st.qc ? (
                    <>
                      <CheckCircle2
                        className={`h-3.5 w-3.5 ${
                          st.qc.passed ? 'text-[#f2ce82]' : 'text-[#a39b8b]'
                        }`}
                        aria-hidden="true"
                      />
                      <span className="font-mono text-[11px] tabular-nums text-[#f0ebe1]">
                        {renderPhaseLabel(st)}
                      </span>
                      <span aria-hidden="true">·</span>
                      <span className="font-mono text-[11px] tabular-nums">
                        {formatBytes(st.qc.fileSizeBytes)}
                      </span>
                    </>
                  ) : (
                    <span className="font-mono text-[11px] tabular-nums">
                      {busy || st?.phase === 'error'
                        ? renderPhaseLabel(st)
                        : `${formatSec(config.durationSec)} (${totalFrames}f) · H.264 High · 10 Mbps · −1.0 dBFS`}
                    </span>
                  )}
                </div>
                {busy && (
                  <div className="mt-1.5 h-1 w-full max-w-md overflow-hidden rounded-full bg-[#1a1815]">
                    <div
                      className="h-full rounded-full bg-[#d4af6a] transition-all duration-150"
                      style={{ width: `${pct}%` }}
                    />
                  </div>
                )}
              </div>

              <div className="flex shrink-0 items-center gap-2">
                {st?.phase === 'done' && st.jobId && (
                  <button
                    type="button"
                    onClick={() => onDownloadSingleJob(st.jobId!, spec.fileName)}
                    className="inline-flex items-center gap-1.5 whitespace-nowrap rounded-md border border-[#d4af6a] bg-[#d4af6a]/15 px-3 py-1.5 text-xs font-medium text-[#f2ce82] transition-colors hover:bg-[#d4af6a]/25 cursor-pointer"
                  >
                    <Download className="h-3.5 w-3.5" aria-hidden="true" />
                    <span>Save MP4</span>
                  </button>
                )}
                <button
                  type="button"
                  disabled={isExportingPack || busy}
                  onClick={() => onRenderSingleMp4(spec)}
                  className="inline-flex items-center gap-1.5 whitespace-nowrap rounded-md border border-[#3a352c] bg-[#111114] px-3 py-1.5 text-xs font-medium text-[#f0ebe1] transition-colors hover:border-[#d4af6a] disabled:opacity-50 cursor-pointer"
                >
                  {busy ? (
                    <Loader2 className="h-3.5 w-3.5 animate-spin text-[#d4af6a]" aria-hidden="true" />
                  ) : (
                    <Film className="h-3.5 w-3.5 text-[#d4af6a]" aria-hidden="true" />
                  )}
                  <span>{st?.phase === 'done' ? 'Re-render' : 'Render MP4'}</span>
                </button>
              </div>
            </div>
          );
        })}
      </div>

      {/* Supporting Assets */}
      <div className="grid gap-4 md:grid-cols-3">
        {/* Standalone Royalty-Free WAV */}
        <div className="flex flex-col justify-between rounded-lg border border-[#262420] bg-[#070709] p-5">
          <div>
            <div className="mb-2 flex items-center gap-2 text-sm font-semibold text-[#f0ebe1]">
              <Volume2 className="h-4 w-4 text-[#d4af6a]" aria-hidden="true" />
              <span>Master Audio (.wav)</span>
            </div>
            <p className="text-xs leading-relaxed text-[#a39b8b]">
              48 kHz stereo PCM normalized exactly to −1.0 dBFS peak with zero leading silence and exact {formatSec(config.durationSec)} length.
            </p>
          </div>
          <button
            type="button"
            disabled={isExportingAudio}
            onClick={onExportWav}
            className="mt-5 inline-flex w-full items-center justify-center gap-2 whitespace-nowrap rounded-lg border border-[#3a352c] bg-[#111114] px-4 py-2 text-xs font-medium text-[#f0ebe1] transition-colors hover:border-[#d4af6a] disabled:opacity-60 cursor-pointer"
          >
            <Download className="h-3.5 w-3.5 text-[#d4af6a]" aria-hidden="true" />
            <span>{isExportingAudio ? 'Mastering WAV...' : 'Save −1.0 dBFS WAV'}</span>
          </button>
        </div>

        {/* PNG Final Frame */}
        <div className="flex flex-col justify-between rounded-lg border border-[#262420] bg-[#070709] p-5">
          <div>
            <div className="mb-2 flex items-center gap-2 text-sm font-semibold text-[#f0ebe1]">
              <ImageIcon className="h-4 w-4 text-[#d4af6a]" aria-hidden="true" />
              <span>End Frame (.png)</span>
            </div>
            <p className="text-xs leading-relaxed text-[#a39b8b]">
              Saves the active {config.aspectRatio} final hold frame on pure #000000 black with full pixel resolution and no UI guides.
            </p>
          </div>
          <button
            type="button"
            onClick={onExportPng}
            className="mt-5 inline-flex w-full items-center justify-center gap-2 whitespace-nowrap rounded-lg border border-[#3a352c] bg-[#111114] px-4 py-2 text-xs font-medium text-[#f0ebe1] transition-colors hover:border-[#d4af6a] cursor-pointer"
          >
            <Download className="h-3.5 w-3.5 text-[#d4af6a]" aria-hidden="true" />
            <span>Save {config.aspectRatio} PNG</span>
          </button>
        </div>

        {/* JSON Beat Sheet */}
        <div className="flex flex-col justify-between rounded-lg border border-[#262420] bg-[#070709] p-5">
          <div>
            <div className="mb-2 flex items-center gap-2 text-sm font-semibold text-[#f0ebe1]">
              <Copy className="h-4 w-4 text-[#d4af6a]" aria-hidden="true" />
              <span>Motion Beat Sheet</span>
            </div>
            <p className="text-xs leading-relaxed text-[#a39b8b]">
              Exact timestamps, all five aspect targets, 24 fps CFR specs, and −1.0 dBFS audio parameters in JSON.
            </p>
          </div>
          <div className="mt-5 flex items-center gap-2">
            <button
              type="button"
              onClick={handleDownloadJson}
              className="inline-flex flex-1 items-center justify-center gap-1.5 whitespace-nowrap rounded-lg border border-[#3a352c] bg-[#111114] px-3 py-2 text-xs font-medium text-[#f0ebe1] transition-colors hover:border-[#d4af6a] cursor-pointer"
            >
              <Download className="h-3.5 w-3.5 text-[#d4af6a]" aria-hidden="true" />
              <span>Download</span>
            </button>
            <button
              type="button"
              onClick={() => void handleCopyJson()}
              className="inline-flex items-center justify-center gap-1.5 whitespace-nowrap rounded-lg border border-[#3a352c] bg-[#111114] px-3 py-2 text-xs font-medium text-[#f0ebe1] transition-colors hover:border-[#d4af6a] cursor-pointer"
            >
              {copiedJson ? (
                <>
                  <Check className="h-3.5 w-3.5 text-[#f2ce82]" aria-hidden="true" />
                  <span>Copied</span>
                </>
              ) : (
                <>
                  <Copy className="h-3.5 w-3.5 text-[#a39b8b]" aria-hidden="true" />
                  <span>Copy</span>
                </>
              )}
            </button>
          </div>
        </div>
      </div>

      {exportMessage && (
        <p className="mt-4 text-xs text-[#f2ce82]" role="status">
          {exportMessage}
        </p>
      )}
    </section>
  );
}

export type { EncodeProgressUpdate };
