import { Frame, Play, RotateCcw, Volume2, VolumeX } from 'lucide-react';
import { useEffect, useRef } from 'react';
import { drawSafeGuidesOverlay, getLogicalCanvasSize, renderIntroFrame } from '../render/introCanvas';
import type { MedallionBounds } from '../render/medallionDetector';
import {
  DELIVERY_SPECS,
  formatSec,
  getDeliverySpec,
  SPEC_FPS,
  type AspectRatio,
  type IntroConfig,
} from '../types/intro';

interface StagePreviewProps {
  config: IntroConfig;
  currentTime: number;
  isPlaying: boolean;
  showSafeGuides: boolean;
  logoImg: HTMLImageElement | null;
  bounds: MedallionBounds | null;
  canvasRef: React.RefObject<HTMLCanvasElement | null>;
  onPlay: () => void;
  onAspectChange: (aspect: AspectRatio) => void;
  onToggleMute: () => void;
  onToggleSafeGuides: () => void;
  onScrub: (timeSec: number) => void;
}

export function StagePreview({
  config,
  currentTime,
  isPlaying,
  showSafeGuides,
  logoImg,
  bounds,
  canvasRef,
  onPlay,
  onAspectChange,
  onToggleMute,
  onToggleSafeGuides,
  onScrub,
}: StagePreviewProps) {
  const size = getLogicalCanvasSize(config.aspectRatio);
  const spec = getDeliverySpec(config.aspectRatio);
  const lastDimsRef = useRef<{ w: number; h: number }>({ w: 0, h: 0 });

  useEffect(() => {
    const canvas = canvasRef.current;
    if (!canvas) return;
    if (lastDimsRef.current.w !== size.width || lastDimsRef.current.h !== size.height) {
      canvas.width = size.width;
      canvas.height = size.height;
      lastDimsRef.current = { w: size.width, h: size.height };
    }
    const ctx = canvas.getContext('2d');
    if (!ctx) return;
    renderIntroFrame(ctx, size.width, size.height, currentTime, config, logoImg, bounds);
    if (showSafeGuides) {
      drawSafeGuidesOverlay(ctx, size.width, size.height);
    }
  }, [canvasRef, size.width, size.height, currentTime, config, logoImg, bounds, showSafeGuides]);

  const frameNumber = Math.min(
    Math.round(config.durationSec * SPEC_FPS),
    Math.max(1, Math.round(currentTime * SPEC_FPS) + 1)
  );
  const totalFrames = Math.round(config.durationSec * SPEC_FPS);

  return (
    <div className="flex h-full flex-col rounded-xl border border-[#262420] bg-[#111114] p-5">
      {/* Stage Top Toolbar */}
      <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
        <div className="flex flex-wrap items-center gap-2.5 text-xs text-[#a39b8b]">
          <span className="font-medium text-[#f0ebe1]">{spec.fileName}</span>
          <span aria-hidden="true">·</span>
          <span className="font-mono tabular-nums">
            {size.width}×{size.height}
          </span>
          <span aria-hidden="true">·</span>
          <span className="font-mono tabular-nums">24 fps CFR</span>
        </div>

        {/* Safe-Margin Guide Toggle (preview only) */}
        <button
          type="button"
          onClick={onToggleSafeGuides}
          className={`inline-flex items-center gap-1.5 whitespace-nowrap shrink-0 rounded-md border px-2.5 py-1.5 text-xs font-medium transition-colors cursor-pointer ${
            showSafeGuides
              ? 'border-[#d4af6a] bg-[#d4af6a]/15 text-[#f2ce82]'
              : 'border-[#262420] bg-[#070709] text-[#a39b8b] hover:text-[#f0ebe1]'
          }`}
        >
          <Frame className="h-3.5 w-3.5" aria-hidden="true" />
          <span>90% Safe Square</span>
        </button>
      </div>

      {/* All 5 Exact Delivery Aspect Shapes */}
      <div
        className="mb-4 flex flex-wrap items-center gap-1 rounded-lg border border-[#262420] bg-[#070709] p-1"
        role="group"
        aria-label="Delivery aspect ratios"
      >
        {DELIVERY_SPECS.map((item) => {
          const active = config.aspectRatio === item.id;
          return (
            <button
              key={item.id}
              type="button"
              onClick={() => onAspectChange(item.id)}
              className={`flex-1 whitespace-nowrap shrink-0 rounded-md px-2.5 py-1.5 text-xs font-medium transition-colors cursor-pointer ${
                active
                  ? 'bg-[#d4af6a] text-[#070709]'
                  : 'text-[#a39b8b] hover:text-[#f0ebe1]'
              }`}
            >
              <span>{item.shortLabel}</span>
              <span
                className={`ml-1.5 hidden font-mono text-[10px] sm:inline ${
                  active ? 'text-[#070709]/80' : 'text-[#6f685c]'
                }`}
              >
                {item.width}×{item.height}
              </span>
            </button>
          );
        })}
      </div>

      {/* True Pitch-Black Video Viewport Frame */}
      <div className="relative flex min-h-[380px] flex-1 items-center justify-center rounded-lg bg-[#070709] p-4 sm:p-6">
        <div
          className="relative overflow-hidden bg-[#000000] ring-1 ring-[#262420] transition-all duration-200"
          style={{
            aspectRatio: spec.cssAspect,
            width: config.aspectRatio === '9:16' ? 'auto' : '100%',
            height: config.aspectRatio === '9:16' ? '100%' : 'auto',
            maxHeight: config.aspectRatio === '9:16' ? '540px' : '480px',
            maxWidth:
              config.aspectRatio === '1:1'
                ? '480px'
                : config.aspectRatio === '4:3'
                  ? '640px'
                  : '780px',
          }}
        >
          <canvas
            ref={canvasRef}
            width={size.width}
            height={size.height}
            onClick={onPlay}
            role="img"
            aria-label={`Phoenix Player ${config.aspectRatio} intro preview`}
            className="block h-full w-full cursor-pointer bg-[#000000]"
          />
        </div>
      </div>

      {/* Transport Strip */}
      <div className="mt-4 flex flex-wrap items-center justify-between gap-4 border-t border-[#262420] pt-4">
        <div className="flex items-center gap-2.5">
          <button
            type="button"
            onClick={onPlay}
            className="inline-flex items-center gap-2 whitespace-nowrap shrink-0 rounded-lg bg-[#d4af6a] px-4 py-2 text-xs font-semibold text-[#070709] transition-colors hover:bg-[#f2ce82] cursor-pointer focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#f2ce82]"
          >
            {isPlaying ? (
              <RotateCcw className="h-3.5 w-3.5" aria-hidden="true" />
            ) : (
              <Play className="h-3.5 w-3.5 fill-current" aria-hidden="true" />
            )}
            <span>{isPlaying ? 'Replay' : 'Play Intro'}</span>
          </button>

          <button
            type="button"
            onClick={onToggleMute}
            aria-label={config.muted ? 'Unmute intro audio' : 'Mute intro audio'}
            className="inline-flex items-center gap-1.5 whitespace-nowrap shrink-0 rounded-lg border border-[#262420] bg-[#070709] px-3 py-2 text-xs font-medium text-[#f0ebe1] transition-colors hover:border-[#3a352c] cursor-pointer"
          >
            {config.muted ? (
              <VolumeX className="h-3.5 w-3.5 text-[#a39b8b]" aria-hidden="true" />
            ) : (
              <Volume2 className="h-3.5 w-3.5 text-[#d4af6a]" aria-hidden="true" />
            )}
            <span>{config.muted ? 'Muted' : 'Audio On'}</span>
          </button>
        </div>

        <div className="flex flex-1 min-w-[200px] max-w-[360px] items-center gap-3">
          <span className="font-mono text-xs tabular-nums text-[#f0ebe1]">
            {formatSec(currentTime)}
          </span>
          <input
            type="range"
            min={0}
            max={config.durationSec}
            step={1 / SPEC_FPS}
            value={Math.min(currentTime, config.durationSec)}
            onChange={(e) => onScrub(parseFloat(e.target.value))}
            aria-label="Scrub intro playback time"
            className="studio-slider"
          />
          <span className="font-mono text-xs tabular-nums whitespace-nowrap text-[#a39b8b]">
            f{frameNumber}/{totalFrames}
          </span>
        </div>
      </div>
    </div>
  );
}
