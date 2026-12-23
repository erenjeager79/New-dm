import { useRef } from 'react';
import { clamp, computeBeats, formatSec, type AudioStyle } from '../types/intro';

interface BeatTimelineProps {
  durationSec: number;
  currentTime: number;
  audioStyle: AudioStyle;
  customAudioName: string | null;
  onScrub: (timeSec: number) => void;
}

interface TrackItem {
  id: string;
  label: string;
  start: number;
  end: number;
  accent: string;
  textColor: string;
}

export function BeatTimeline({
  durationSec,
  currentTime,
  audioStyle,
  customAudioName,
  onScrub,
}: BeatTimelineProps) {
  const trackRef = useRef<HTMLDivElement>(null);
  const b = computeBeats(durationSec);

  const visualTracks: TrackItem[] = [
    {
      id: 'fade',
      label: 'Slow coin fade-in',
      start: b.fadeInStart,
      end: b.fadeInEnd,
      accent: 'bg-[#262420] border border-[#3a352c]',
      textColor: 'text-[#f0ebe1]',
    },
    {
      id: 'rim-sweep',
      label: '360° rim light sweep',
      start: b.rimSweepStart,
      end: b.rimSweepEnd,
      accent: 'bg-[#d4af6a]/25 border border-[#d4af6a]/65',
      textColor: 'text-[#f2ce82]',
    },
    {
      id: 'title',
      label: 'PHOENIX PLAYER fade',
      start: b.titleStart,
      end: b.titleEnd,
      accent: 'bg-[#b89251]/20 border border-[#b89251]/50',
      textColor: 'text-[#e8c479]',
    },
    {
      id: 'divider',
      label: 'Divider & tagline',
      start: b.dividerStart,
      end: b.duration,
      accent: 'bg-[#1c1a16] border border-[#3a352c]',
      textColor: 'text-[#f0ebe1]',
    },
  ];

  const audioTracks: TrackItem[] = customAudioName
    ? [
        {
          id: 'custom',
          label: `Custom audio: ${customAudioName} (auto fade in → out)`,
          start: 0,
          end: b.duration,
          accent: 'bg-[#9f7c3c]/30 border border-[#d4af6a]/60',
          textColor: 'text-[#f2ce82]',
        },
      ]
    : [
        {
          id: 'swell',
          label:
            audioStyle === 'cello_brass'
              ? 'Warm cello & brass swell (upward pitch settle · fade in → out)'
              : 'Pure warm bass swell (upward pitch settle · fade in → out)',
          start: b.rimSweepStart,
          end: b.duration,
          accent: 'bg-[#9f7c3c]/30 border border-[#d4af6a]/55',
          textColor: 'text-[#f0ebe1]',
        },
        {
          id: 'bell',
          label: 'Soft warm bell tone (D5)',
          start: Math.max(0, b.rimPulsePeak - 0.04),
          end: b.duration,
          accent: 'bg-[#f2ce82]/18 border border-[#d4af6a]/50',
          textColor: 'text-[#f2ce82]',
        },
      ];

  const pct = (sec: number) => `${(clamp(sec, 0, b.duration) / b.duration) * 100}%`;
  const widthPct = (start: number, end: number) =>
    `${Math.max(4, ((clamp(end, 0, b.duration) - clamp(start, 0, b.duration)) / b.duration) * 100)}%`;

  const seekFromClientX = (clientX: number) => {
    const el = trackRef.current;
    if (!el) return;
    const rect = el.getBoundingClientRect();
    const ratio = clamp((clientX - rect.left) / rect.width, 0, 1);
    onScrub(ratio * b.duration);
  };

  const handlePointerDown = (e: React.PointerEvent<HTMLDivElement>) => {
    e.currentTarget.setPointerCapture(e.pointerId);
    seekFromClientX(e.clientX);
  };

  const handlePointerMove = (e: React.PointerEvent<HTMLDivElement>) => {
    if (e.buttons !== 1) return;
    seekFromClientX(e.clientX);
  };

  const tickMarks = [0, 0.25, 0.5, 0.75, 1].map((r) => r * b.duration);

  return (
    <section
      id="timeline"
      className="scroll-mt-24 rounded-xl border border-[#262420] bg-[#111114] p-5 sm:p-6"
    >
      <div className="mb-5 flex flex-wrap items-baseline justify-between gap-2">
        <div>
          <h2 className="text-lg font-semibold text-[#f0ebe1]">Synchronized Beat Timeline</h2>
          <p className="mt-1 text-sm text-[#a39b8b]">
            Click or drag across the timeline to inspect any millisecond of the visual and audio swell.
          </p>
        </div>
        <div className="flex items-center gap-2 font-mono text-xs tabular-nums text-[#a39b8b]">
          <span className="text-[#f2ce82]">{formatSec(currentTime)}</span>
          <span aria-hidden="true">/</span>
          <span>{formatSec(b.duration)}</span>
          <span aria-hidden="true">·</span>
          <span>24 fps CFR ({Math.round(b.duration * 24)}f)</span>
        </div>
      </div>

      {/* Interactive Scrub Surface */}
      <div
        ref={trackRef}
        onPointerDown={handlePointerDown}
        onPointerMove={handlePointerMove}
        role="slider"
        aria-label="Timeline playhead"
        aria-valuemin={0}
        aria-valuemax={b.duration}
        aria-valuenow={Number(currentTime.toFixed(2))}
        tabIndex={0}
        onKeyDown={(e) => {
          if (e.key === 'ArrowRight') onScrub(Math.min(b.duration, currentTime + 0.05));
          if (e.key === 'ArrowLeft') onScrub(Math.max(0, currentTime - 0.05));
        }}
        className="relative cursor-ew-resize select-none rounded-lg border border-[#262420] bg-[#070709] px-4 py-4 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#d4af6a]"
      >
        {/* Timecode Ruler */}
        <div className="relative mb-3 flex items-center justify-between font-mono text-[11px] tabular-nums text-[#6f685c]">
          {tickMarks.map((tick) => (
            <span key={tick.toFixed(3)}>{formatSec(tick)}</span>
          ))}
        </div>

        {/* Playhead vertical marker */}
        <div
          className="pointer-events-none absolute top-3 bottom-3 z-10 w-[2px] bg-[#f2ce82]"
          style={{ left: `calc(1rem + (100% - 2rem) * ${clamp(currentTime / b.duration, 0, 1)})` }}
        >
          <div className="absolute -top-1 -left-[4px] h-2.5 w-2.5 rounded-full bg-[#f2ce82]" />
        </div>

        {/* Visual Lane */}
        <div className="space-y-2">
          <div className="text-[11px] font-medium text-[#a39b8b]">Visual Layers</div>
          <div className="grid gap-1.5">
            {visualTracks.map((item) => (
              <div key={item.id} className="relative h-7 rounded bg-[#0d0d10]">
                <div
                  className={`absolute top-0 bottom-0 flex items-center overflow-hidden rounded px-2.5 ${item.accent}`}
                  style={{ left: pct(item.start), width: widthPct(item.start, item.end) }}
                >
                  <span className={`truncate whitespace-nowrap text-[11px] font-medium ${item.textColor}`}>
                    {item.label}
                  </span>
                </div>
              </div>
            ))}
          </div>
        </div>

        {/* Audio Lane */}
        <div className="mt-4 space-y-2">
          <div className="text-[11px] font-medium text-[#a39b8b]">Audio Layers</div>
          <div className="grid gap-1.5">
            {audioTracks.map((item) => (
              <div key={item.id} className="relative h-7 rounded bg-[#0d0d10]">
                <div
                  className={`absolute top-0 bottom-0 flex items-center overflow-hidden rounded px-2.5 ${item.accent}`}
                  style={{ left: pct(item.start), width: widthPct(item.start, item.end) }}
                >
                  <span className={`truncate whitespace-nowrap text-[11px] font-medium ${item.textColor}`}>
                    {item.label}
                  </span>
                </div>
              </div>
            ))}
          </div>
        </div>
      </div>

      {/* Key Cue Note */}
      <div className="mt-3 flex flex-wrap items-center gap-x-3 gap-y-1 text-xs text-[#a39b8b]">
        <span>Sub-bass crests at {formatSec(b.subBassPeak)}</span>
        <span aria-hidden="true">·</span>
        <span>Wordmark starts at {formatSec(b.titleStart)}</span>
        <span aria-hidden="true">·</span>
        <span>Rim glow peaks at {formatSec(b.rimPulsePeak)}</span>
        <span aria-hidden="true">·</span>
        <span>Full fade-out at {formatSec(b.duration)}</span>
      </div>
    </section>
  );
}
