import { Play } from 'lucide-react';
import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  decodeAudioFile,
  renderIntroAudioWav,
  scheduleIntroAudio,
  type ScheduledAudioHandle,
} from './audio/synthEngine';
import { BeatTimeline } from './components/BeatTimeline';
import { ControlsPanel } from './components/ControlsPanel';
import { ExportSection, type FileRenderState } from './components/ExportSection';
import { PromptsSection } from './components/PromptsSection';
import { StagePreview } from './components/StagePreview';
import { compilePrompts } from './prompts/promptCompiler';
import { getLogicalCanvasSize, renderIntroFrame } from './render/introCanvas';
import { detectMedallionBounds, type MedallionBounds } from './render/medallionDetector';
import {
  downloadBundleZip,
  renderDeliveryPackMp4,
  triggerDownloadUrl,
  type EncodeProgressUpdate,
} from './render/mp4Exporter';
import {
  DEFAULT_CONFIG,
  DELIVERY_SPECS,
  LOGO_ASSET_PATH,
  SPEC_TARGET_PEAK_DB,
  loadSavedConfig,
  saveConfig,
  type AspectRatio,
  type DeliverySpecItem,
  type IntroConfig,
  type ModelFormat,
  type PromptTab,
} from './types/intro';

export default function App() {
  const [config, setConfig] = useState<IntroConfig>(() => loadSavedConfig());
  const [activePromptTab, setActivePromptTab] = useState<PromptTab>(() => {
    const saved = loadSavedConfig().aspectRatio;
    return saved === '9:16' ? '9:16' : '16:9';
  });
  const [currentTime, setCurrentTime] = useState<number>(() => loadSavedConfig().durationSec);
  const [isPlaying, setIsPlaying] = useState(false);
  const [showSafeGuides, setShowSafeGuides] = useState(false);
  const [isExportingPack, setIsExportingPack] = useState(false);
  const [isExportingAudio, setIsExportingAudio] = useState(false);
  const [fileStates, setFileStates] = useState<Record<string, FileRenderState>>({});
  const [exportMessage, setExportMessage] = useState<string | null>(null);
  const [customAudioBuffer, setCustomAudioBuffer] = useState<AudioBuffer | null>(null);
  const [customAudioName, setCustomAudioName] = useState<string | null>(null);
  const [audioError, setAudioError] = useState<string | null>(null);

  const [logoImg, setLogoImg] = useState<HTMLImageElement | null>(null);
  const [bounds, setBounds] = useState<MedallionBounds | null>(null);

  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const rafRef = useRef<number | null>(null);
  const audioHandleRef = useRef<ScheduledAudioHandle | null>(null);

  useEffect(() => {
    let active = true;
    const img = new Image();
    img.crossOrigin = 'anonymous';
    img.onload = () => {
      if (!active) return;
      setBounds(detectMedallionBounds(img));
      setLogoImg(img);
    };
    img.onerror = () => {
      if (!active) return;
      setLogoImg(null);
      setBounds(null);
    };
    img.src = LOGO_ASSET_PATH;
    return () => {
      active = false;
    };
  }, []);

  useEffect(() => {
    if (document.fonts && document.fonts.ready) {
      void document.fonts.ready.then(() => {
        const canvas = canvasRef.current;
        if (!canvas) return;
        const ctx = canvas.getContext('2d');
        if (!ctx) return;
        renderIntroFrame(ctx, canvas.width, canvas.height, currentTime, config, logoImg, bounds);
      });
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [logoImg]);

  useEffect(() => {
    saveConfig(config);
  }, [config]);

  const prompts = useMemo(() => compilePrompts(config), [config]);

  const stopPlayback = useCallback(() => {
    if (rafRef.current !== null) {
      cancelAnimationFrame(rafRef.current);
      rafRef.current = null;
    }
    audioHandleRef.current?.stop();
    audioHandleRef.current = null;
    setIsPlaying(false);
  }, []);

  useEffect(() => {
    return () => stopPlayback();
  }, [stopPlayback]);

  const handlePlay = useCallback(() => {
    stopPlayback();
    setExportMessage(null);
    setIsPlaying(true);
    setCurrentTime(0);

    try {
      audioHandleRef.current = scheduleIntroAudio(config, customAudioBuffer);
    } catch {
      audioHandleRef.current = null;
    }

    const startMs = performance.now();
    const durationSec = config.durationSec;

    const tick = (nowMs: number) => {
      const elapsedSec = (nowMs - startMs) / 1000;
      if (elapsedSec >= durationSec) {
        setCurrentTime(durationSec);
        setIsPlaying(false);
        rafRef.current = null;
        return;
      }
      setCurrentTime(elapsedSec);
      rafRef.current = requestAnimationFrame(tick);
    };

    rafRef.current = requestAnimationFrame(tick);
  }, [config, customAudioBuffer, stopPlayback]);

  const handleLoadAudioFile = useCallback(
    async (file: File) => {
      setAudioError(null);
      try {
        const decoded = await decodeAudioFile(file);
        setCustomAudioBuffer(decoded);
        setCustomAudioName(file.name);
        setExportMessage(
          `Loaded "${file.name}" (${decoded.duration.toFixed(2)}s). It will auto-fade and normalize to −1.0 dBFS across ${config.durationSec.toFixed(2)}s.`
        );
      } catch {
        setAudioError('Could not decode this audio file. Try an MP3, WAV, or OGG clip.');
      }
    },
    [config.durationSec]
  );

  const handleClearAudioFile = useCallback(() => {
    setCustomAudioBuffer(null);
    setCustomAudioName(null);
    setAudioError(null);
  }, []);

  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.code !== 'Space') return;
      const target = e.target as HTMLElement | null;
      const tag = target?.tagName?.toLowerCase();
      if (tag === 'input' || tag === 'textarea' || tag === 'button' || tag === 'select') return;
      e.preventDefault();
      handlePlay();
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [handlePlay]);

  const handleScrub = useCallback(
    (timeSec: number) => {
      stopPlayback();
      setCurrentTime(Math.max(0, Math.min(config.durationSec, timeSec)));
    },
    [config.durationSec, stopPlayback]
  );

  const handleConfigChange = useCallback(
    (patch: Partial<IntroConfig>) => {
      setConfig((prev) => {
        const next = { ...prev, ...patch };
        if (patch.durationSec !== undefined && !isPlaying) {
          setCurrentTime(next.durationSec);
        }
        return next;
      });
    },
    [isPlaying]
  );

  const handleAspectChange = useCallback((aspectRatio: AspectRatio) => {
    setConfig((prev) => ({ ...prev, aspectRatio }));
    if (aspectRatio === '9:16' || aspectRatio === '16:9') {
      setActivePromptTab(aspectRatio);
    } else {
      setActivePromptTab('16:9');
    }
  }, []);

  const handleModelChange = useCallback((modelFormat: ModelFormat) => {
    setConfig((prev) => ({ ...prev, modelFormat }));
  }, []);

  const handleReset = useCallback(() => {
    stopPlayback();
    setConfig({ ...DEFAULT_CONFIG });
    setActivePromptTab('9:16');
    setCurrentTime(DEFAULT_CONFIG.durationSec);
  }, [stopPlayback]);

  const handleExportPng = useCallback(() => {
    const size = getLogicalCanvasSize(config.aspectRatio);
    const offscreen = document.createElement('canvas');
    offscreen.width = size.width;
    offscreen.height = size.height;
    const ctx = offscreen.getContext('2d', { alpha: false });
    if (!ctx) {
      setExportMessage('Could not create canvas context for PNG export.');
      return;
    }
    renderIntroFrame(ctx, size.width, size.height, config.durationSec, config, logoImg, bounds);
    offscreen.toBlob((blob) => {
      if (!blob) {
        setExportMessage('Failed to generate PNG image.');
        return;
      }
      const url = URL.createObjectURL(blob);
      triggerDownloadUrl(url, `phoenix-player-endframe-${config.aspectRatio.replace(':', 'x')}.png`);
      window.setTimeout(() => URL.revokeObjectURL(url), 2000);
      setExportMessage(
        `Saved ${config.aspectRatio} PNG end frame (${size.width}×${size.height}) on pure #000000.`
      );
    }, 'image/png');
  }, [bounds, config, logoImg]);

  const handleExportWav = useCallback(async () => {
    if (isExportingAudio) return;
    setIsExportingAudio(true);
    setExportMessage('Rendering 48 kHz stereo WAV normalized to −1.0 dBFS...');
    try {
      const wavBlob = await renderIntroAudioWav(config, customAudioBuffer, {
        targetPeakDb: SPEC_TARGET_PEAK_DB,
        exactDuration: true,
      });
      const url = URL.createObjectURL(wavBlob);
      triggerDownloadUrl(
        url,
        `phoenix-player-${config.audioStyle}-${config.durationSec.toFixed(2)}s-48k-minus1dB.wav`
      );
      window.setTimeout(() => URL.revokeObjectURL(url), 2000);
      setExportMessage(
        `Saved 48 kHz stereo WAV (${config.durationSec.toFixed(2)}s exact, peak normalized to −1.0 dBFS).`
      );
    } catch {
      setExportMessage('Could not render WAV audio in this browser.');
    } finally {
      setIsExportingAudio(false);
    }
  }, [config, customAudioBuffer, isExportingAudio]);

  const applyProgress = useCallback((update: EncodeProgressUpdate) => {
    setFileStates((prev) => ({
      ...prev,
      [update.fileName]: {
        phase: update.phase,
        framesDone: update.framesDone,
        totalFrames: update.totalFrames,
        jobId: update.jobId ?? prev[update.fileName]?.jobId,
        qc: update.qc ?? prev[update.fileName]?.qc,
        error: update.error,
      },
    }));
  }, []);

  const handleRenderSingleMp4 = useCallback(
    async (spec: DeliverySpecItem) => {
      if (isExportingPack) return;
      stopPlayback();
      setExportMessage(`Rendering ${spec.fileName} (${spec.width}×${spec.height} @ 24 fps CFR)...`);
      try {
        const results = await renderDeliveryPackMp4(
          [spec],
          config,
          customAudioBuffer,
          logoImg,
          bounds,
          applyProgress
        );
        const first = results[0];
        if (first) {
          triggerDownloadUrl(`/api/encode/${first.jobId}/file`, spec.fileName);
          setExportMessage(
            `Verified ${spec.fileName}: ${first.qc.width}×${first.qc.height}, ${first.qc.nbFrames} frames, ${first.qc.videoBitrateMbps} Mbps H.264 High, ${first.qc.audioMaxVolumeDb} dBFS peak.`
          );
        }
      } catch (err) {
        const msg = err instanceof Error ? err.message : 'MP4 encoding failed.';
        setExportMessage(msg);
      }
    },
    [applyProgress, bounds, config, customAudioBuffer, isExportingPack, logoImg, stopPlayback]
  );

  const handleRenderAllPack = useCallback(async () => {
    if (isExportingPack) return;
    stopPlayback();
    setIsExportingPack(true);
    setExportMessage(
      `Rendering all 5 spec MP4 files (${config.durationSec.toFixed(2)}s @ 24 fps CFR, −1.0 dBFS)...`
    );
    try {
      const results = await renderDeliveryPackMp4(
        DELIVERY_SPECS,
        config,
        customAudioBuffer,
        logoImg,
        bounds,
        applyProgress
      );
      const jobIds = results.map((r) => r.jobId);
      setExportMessage('Bundling all 5 verified MP4s into an uncompressed ZIP...');
      await downloadBundleZip(jobIds);
      const allPassed = results.every((r) => r.qc.passed);
      setExportMessage(
        allPassed
          ? 'Downloaded phoenix-player-intro-mp4-pack.zip — all 5 exact MP4s passed QC verification (H.264 High, yuv420p, Rec.709, 24 fps CFR, AAC-LC 48 kHz stereo, −1.0 dBFS).'
          : 'Downloaded phoenix-player-intro-mp4-pack.zip with delivery_qc_report.json. Review individual QC readouts above.'
      );
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Batch MP4 pack export failed.';
      setExportMessage(msg);
    } finally {
      setIsExportingPack(false);
    }
  }, [applyProgress, bounds, config, customAudioBuffer, isExportingPack, logoImg, stopPlayback]);

  const handleDownloadSingleJob = useCallback((jobId: string, fileName: string) => {
    triggerDownloadUrl(`/api/encode/${jobId}/file`, fileName);
  }, []);

  return (
    <div className="min-h-screen bg-[#070709] text-[#f0ebe1]">
      {/* Top Navigation Bar — strict 3-zone contract */}
      <header className="sticky top-0 z-30 border-b border-[#262420] bg-[#070709]/95 backdrop-blur-md">
        <div className="mx-auto flex h-16 max-w-[1360px] items-center justify-between gap-8 px-5 sm:px-8">
          <a
            href="#stage"
            className="font-display whitespace-nowrap shrink-0 text-lg font-semibold tracking-[0.06em] text-[#f0ebe1] transition-colors hover:text-[#f2ce82]"
          >
            Phoenix Player
          </a>

          <nav
            className="hidden items-center gap-7 text-sm font-medium text-[#a39b8b] md:flex"
            aria-label="Studio sections"
          >
            <a href="#stage" className="whitespace-nowrap shrink-0 transition-colors hover:text-[#f0ebe1]">
              Stage
            </a>
            <a href="#timeline" className="whitespace-nowrap shrink-0 transition-colors hover:text-[#f0ebe1]">
              Timeline
            </a>
            <a href="#prompts" className="whitespace-nowrap shrink-0 transition-colors hover:text-[#f0ebe1]">
              Prompts
            </a>
            <a href="#export" className="whitespace-nowrap shrink-0 transition-colors hover:text-[#f0ebe1]">
              Delivery Pack
            </a>
          </nav>

          <button
            type="button"
            onClick={handlePlay}
            className="inline-flex items-center gap-2 whitespace-nowrap shrink-0 rounded-lg bg-[#d4af6a] px-4 py-2 text-xs font-semibold text-[#070709] transition-colors hover:bg-[#f2ce82] cursor-pointer focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#f2ce82]"
          >
            <Play className="h-3.5 w-3.5 fill-current" aria-hidden="true" />
            <span>Play Intro</span>
          </button>
        </div>
      </header>

      {/* Main Studio Workspace */}
      <main className="mx-auto max-w-[1360px] space-y-8 px-5 py-8 sm:px-8 sm:py-10">
        <section id="stage" className="scroll-mt-24">
          <div className="mb-6 flex flex-wrap items-end justify-between gap-4">
            <div>
              <p className="text-xs text-[#a39b8b]">
                Delivery Spec Studio
                <span className="mx-2" aria-hidden="true">·</span>
                5 Native Shapes (16:9, 16:10, 4:3, 1:1, 9:16)
                <span className="mx-2" aria-hidden="true">·</span>
                24 fps CFR · −1.0 dBFS
              </p>
              <h1 className="font-display mt-2 text-balance text-[clamp(1.85rem,3.4vw,2.75rem)] font-semibold leading-tight tracking-[0.03em] text-[#f0ebe1]">
                Phoenix Player Intro Studio
              </h1>
            </div>
            <p className="max-w-md text-sm leading-relaxed text-[#a39b8b]">
              Pure #000000 canvas re-composed per aspect ratio inside the 90% central square, paired with the warm cello/brass swell and peak bell normalized strictly to −1.0 dBFS.
            </p>
          </div>

          <div className="grid items-stretch gap-6 lg:grid-cols-[minmax(0,1fr)_340px]">
            <StagePreview
              config={config}
              currentTime={currentTime}
              isPlaying={isPlaying}
              showSafeGuides={showSafeGuides}
              logoImg={logoImg}
              bounds={bounds}
              canvasRef={canvasRef}
              onPlay={handlePlay}
              onAspectChange={handleAspectChange}
              onToggleMute={() => handleConfigChange({ muted: !config.muted })}
              onToggleSafeGuides={() => setShowSafeGuides((v) => !v)}
              onScrub={handleScrub}
            />
            <ControlsPanel
              config={config}
              customAudioName={customAudioName}
              audioError={audioError}
              onChange={handleConfigChange}
              onReset={handleReset}
              onLoadAudioFile={(file) => void handleLoadAudioFile(file)}
              onClearAudioFile={handleClearAudioFile}
            />
          </div>
        </section>

        <BeatTimeline
          durationSec={config.durationSec}
          currentTime={currentTime}
          audioStyle={config.audioStyle}
          customAudioName={customAudioName}
          onScrub={handleScrub}
        />

        <PromptsSection
          prompts={prompts}
          activeTab={activePromptTab}
          modelFormat={config.modelFormat}
          onTabChange={setActivePromptTab}
          onModelChange={handleModelChange}
        />

        <ExportSection
          config={config}
          beatSheetJson={prompts.beatSheetJson}
          isExportingPack={isExportingPack}
          isExportingAudio={isExportingAudio}
          fileStates={fileStates}
          exportMessage={exportMessage}
          onRenderAllPack={() => void handleRenderAllPack()}
          onRenderSingleMp4={(spec) => void handleRenderSingleMp4(spec)}
          onDownloadSingleJob={handleDownloadSingleJob}
          onExportWav={() => void handleExportWav()}
          onExportPng={handleExportPng}
        />
      </main>

      <footer className="border-t border-[#262420] py-6">
        <div className="mx-auto flex max-w-[1360px] flex-wrap items-center justify-between gap-3 px-5 text-xs text-[#a39b8b] sm:px-8">
          <span className="font-display tracking-[0.06em] text-[#f0ebe1]">Phoenix Player</span>
          <span>H.264 High · yuv420p · Rec.709 · 24 fps CFR · AAC-LC 48 kHz −1.0 dBFS</span>
        </div>
      </footer>
    </div>
  );
}
