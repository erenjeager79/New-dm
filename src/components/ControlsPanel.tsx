import { RotateCcw, Upload, X } from 'lucide-react';
import { useRef } from 'react';
import {
  formatSec,
  SPEC_FPS,
  type AudioStyle,
  type IntroConfig,
  type TextGlideStyle,
} from '../types/intro';

interface ControlsPanelProps {
  config: IntroConfig;
  customAudioName: string | null;
  audioError: string | null;
  onChange: (patch: Partial<IntroConfig>) => void;
  onReset: () => void;
  onLoadAudioFile: (file: File) => void;
  onClearAudioFile: () => void;
}

interface SliderRowProps {
  id: string;
  label: string;
  valueLabel: string;
  min: number;
  max: number;
  step: number;
  value: number;
  onChange: (value: number) => void;
}

function SliderRow({ id, label, valueLabel, min, max, step, value, onChange }: SliderRowProps) {
  return (
    <div className="space-y-2">
      <div className="flex items-center justify-between gap-2">
        <label htmlFor={id} className="text-xs font-medium text-[#f0ebe1]">
          {label}
        </label>
        <span className="font-mono text-xs tabular-nums text-[#d4af6a]">{valueLabel}</span>
      </div>
      <input
        id={id}
        type="range"
        min={min}
        max={max}
        step={step}
        value={value}
        onChange={(e) => onChange(parseFloat(e.target.value))}
        className="studio-slider"
      />
    </div>
  );
}

export function ControlsPanel({
  config,
  customAudioName,
  audioError,
  onChange,
  onReset,
  onLoadAudioFile,
  onClearAudioFile,
}: ControlsPanelProps) {
  const fileInputRef = useRef<HTMLInputElement | null>(null);
  const frameCount = Math.round(config.durationSec * SPEC_FPS);

  return (
    <aside className="flex h-full flex-col justify-between rounded-xl border border-[#262420] bg-[#111114] p-5">
      <div className="space-y-5">
        {/* Header */}
        <div className="flex items-center justify-between border-b border-[#262420] pb-4">
          <h2 className="text-sm font-semibold text-[#f0ebe1]">Fine-Tune Direction</h2>
          <button
            type="button"
            onClick={onReset}
            className="inline-flex items-center gap-1.5 whitespace-nowrap shrink-0 text-xs font-medium text-[#a39b8b] transition-colors hover:text-[#f0ebe1] cursor-pointer"
          >
            <RotateCcw className="h-3.5 w-3.5" aria-hidden="true" />
            <span>Reset</span>
          </button>
        </div>

        {/* Exact Delivery Duration Presets */}
        <div className="space-y-2">
          <span className="block text-xs font-medium text-[#f0ebe1]">Spec Duration (24 fps CFR)</span>
          <div className="grid grid-cols-2 gap-1 rounded-lg border border-[#262420] bg-[#070709] p-1">
            {[
              { sec: 2.0, label: '2.00s · 48f' },
              { sec: 4.0, label: '4.00s · 96f' },
            ].map((opt) => (
              <button
                key={opt.sec}
                type="button"
                onClick={() => onChange({ durationSec: opt.sec })}
                className={`whitespace-nowrap shrink-0 rounded-md px-2.5 py-1.5 font-mono text-xs font-medium transition-colors cursor-pointer ${
                  Math.abs(config.durationSec - opt.sec) < 0.01
                    ? 'bg-[#d4af6a] text-[#070709]'
                    : 'text-[#a39b8b] hover:text-[#f0ebe1]'
                }`}
              >
                {opt.label}
              </button>
            ))}
          </div>
        </div>

        {/* Audio Engine Profile */}
        <div className="space-y-2">
          <span className="block text-xs font-medium text-[#f0ebe1]">Audio Character</span>
          <div className="grid grid-cols-2 gap-1 rounded-lg border border-[#262420] bg-[#070709] p-1">
            {(
              [
                { id: 'cello_brass', label: 'Cello & Brass' },
                { id: 'warm_bass', label: 'Pure Warm Bass' },
              ] as Array<{ id: AudioStyle; label: string }>
            ).map((opt) => (
              <button
                key={opt.id}
                type="button"
                onClick={() => onChange({ audioStyle: opt.id })}
                className={`whitespace-nowrap shrink-0 rounded-md px-2.5 py-1.5 text-xs font-medium transition-colors cursor-pointer ${
                  config.audioStyle === opt.id
                    ? 'bg-[#262420] text-[#f2ce82]'
                    : 'text-[#a39b8b] hover:text-[#f0ebe1]'
                }`}
              >
                {opt.label}
              </button>
            ))}
          </div>
        </div>

        {/* Sliders */}
        <div className="space-y-4">
          <SliderRow
            id="slider-duration"
            label="Custom Duration"
            valueLabel={`${formatSec(config.durationSec)} (${frameCount}f)`}
            min={1.5}
            max={4.0}
            step={0.05}
            value={config.durationSec}
            onChange={(durationSec) => onChange({ durationSec })}
          />
          <SliderRow
            id="slider-glint"
            label="Rim Sweep Light"
            valueLabel={`${config.glintIntensity}%`}
            min={0}
            max={100}
            step={1}
            value={config.glintIntensity}
            onChange={(glintIntensity) => onChange({ glintIntensity })}
          />
          <SliderRow
            id="slider-rim"
            label="Rim Glow Intensity"
            valueLabel={`${config.rimGlowIntensity}%`}
            min={0}
            max={100}
            step={1}
            value={config.rimGlowIntensity}
            onChange={(rimGlowIntensity) => onChange({ rimGlowIntensity })}
          />
          <SliderRow
            id="slider-bass"
            label={config.audioStyle === 'cello_brass' ? 'Cello & Brass Swell' : 'Warm Bass Body'}
            valueLabel={`${config.subBassDepth}%`}
            min={0}
            max={100}
            step={1}
            value={config.subBassDepth}
            onChange={(subBassDepth) => onChange({ subBassDepth })}
          />
          <SliderRow
            id="slider-downshift"
            label="Upward Pitch Swell"
            valueLabel={`${config.downshiftAmount}%`}
            min={0}
            max={100}
            step={1}
            value={config.downshiftAmount}
            onChange={(downshiftAmount) => onChange({ downshiftAmount })}
          />
          <SliderRow
            id="slider-shimmer"
            label="Peak Bell Tone"
            valueLabel={`${config.metallicShimmer}%`}
            min={0}
            max={100}
            step={1}
            value={config.metallicShimmer}
            onChange={(metallicShimmer) => onChange({ metallicShimmer })}
          />
        </div>

        {/* Text Glide Feel */}
        <div className="space-y-2">
          <span className="block text-xs font-medium text-[#f0ebe1]">Text Glide Easing</span>
          <div className="grid grid-cols-2 gap-1 rounded-lg border border-[#262420] bg-[#070709] p-1">
            {(['smooth', 'crisp'] as TextGlideStyle[]).map((style) => (
              <button
                key={style}
                type="button"
                onClick={() => onChange({ textGlideStyle: style })}
                className={`whitespace-nowrap shrink-0 rounded-md px-3 py-1.5 text-xs font-medium transition-colors cursor-pointer ${
                  config.textGlideStyle === style
                    ? 'bg-[#262420] text-[#f2ce82]'
                    : 'text-[#a39b8b] hover:text-[#f0ebe1]'
                }`}
              >
                {style === 'smooth' ? 'Smooth Glide' : 'Crisp Settle'}
              </button>
            ))}
          </div>
        </div>

        {/* Optional Local Audio File Loader (MP3/WAV) */}
        <div className="space-y-2 border-t border-[#262420] pt-4">
          <div className="flex items-center justify-between">
            <span className="text-xs font-medium text-[#f0ebe1]">Custom Audio File (Optional)</span>
            {customAudioName && (
              <button
                type="button"
                onClick={onClearAudioFile}
                className="inline-flex items-center gap-1 text-[11px] text-[#a39b8b] hover:text-[#f0ebe1] cursor-pointer"
                aria-label="Remove custom audio file"
              >
                <X className="h-3 w-3" aria-hidden="true" />
                <span>Remove</span>
              </button>
            )}
          </div>
          <input
            ref={fileInputRef}
            type="file"
            accept="audio/*"
            className="hidden"
            onChange={(e) => {
              const file = e.target.files?.[0];
              if (file) onLoadAudioFile(file);
              e.target.value = '';
            }}
          />
          <button
            type="button"
            onClick={() => fileInputRef.current?.click()}
            className="inline-flex w-full items-center justify-center gap-2 whitespace-nowrap rounded-lg border border-[#3a352c] bg-[#070709] px-3 py-2 text-xs font-medium text-[#f0ebe1] transition-colors hover:border-[#d4af6a] cursor-pointer"
          >
            <Upload className="h-3.5 w-3.5 text-[#d4af6a]" aria-hidden="true" />
            <span className="truncate">
              {customAudioName ? customAudioName : 'Load MP3 / WAV to Sync'}
            </span>
          </button>
          {audioError && <p className="text-[11px] text-[#f2ce82]">{audioError}</p>}
        </div>
      </div>

      {/* Confirmed Delivery Spec Summary */}
      <div className="mt-5 border-t border-[#262420] pt-4">
        <dl className="space-y-1.5 text-xs">
          <div className="flex justify-between gap-3">
            <dt className="text-[#a39b8b]">Background</dt>
            <dd className="text-right text-[#f0ebe1]">Pure Black (#000000)</dd>
          </div>
          <div className="flex justify-between gap-3">
            <dt className="text-[#a39b8b]">Video Export</dt>
            <dd className="text-right text-[#f0ebe1]">H.264 High · 24fps CFR</dd>
          </div>
          <div className="flex justify-between gap-3">
            <dt className="text-[#a39b8b]">Color Space</dt>
            <dd className="text-right text-[#f0ebe1]">yuv420p · Rec.709 TV</dd>
          </div>
          <div className="flex justify-between gap-3">
            <dt className="text-[#a39b8b]">Audio Master</dt>
            <dd className="text-right text-[#f0ebe1]">AAC-LC 48kHz · −1.0 dBFS</dd>
          </div>
        </dl>
      </div>
    </aside>
  );
}
