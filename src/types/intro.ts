export type AspectRatio = '16:9' | '16:10' | '4:3' | '1:1' | '9:16';
export type TextGlideStyle = 'smooth' | 'crisp';
export type AudioStyle = 'cello_brass' | 'warm_bass';
export type ModelFormat = 'universal' | 'veo' | 'kling' | 'runway' | 'sora';
export type PromptTab = '9:16' | '16:9' | 'audio' | 'negative';

export const SPEC_FPS = 24;
export const SPEC_TARGET_PEAK_DB = -1.0;

export interface DeliverySpecItem {
  id: AspectRatio;
  fileName: string;
  label: string;
  shortLabel: string;
  width: number;
  height: number;
  usedBy: string;
  cssAspect: string;
}

export const DELIVERY_SPECS: DeliverySpecItem[] = [
  {
    id: '16:9',
    fileName: 'intro_16x9.mp4',
    label: '16:9 Landscape',
    shortLabel: '16:9',
    width: 1920,
    height: 1080,
    usedBy: 'Landscape phones, most tablets',
    cssAspect: '16 / 9',
  },
  {
    id: '16:10',
    fileName: 'intro_16x10.mp4',
    label: '16:10 Tablet',
    shortLabel: '16:10',
    width: 1920,
    height: 1200,
    usedBy: '10-inch tablets',
    cssAspect: '16 / 10',
  },
  {
    id: '4:3',
    fileName: 'intro_4x3.mp4',
    label: '4:3 Classic',
    shortLabel: '4:3',
    width: 1440,
    height: 1080,
    usedBy: 'Older tablets',
    cssAspect: '4 / 3',
  },
  {
    id: '1:1',
    fileName: 'intro_1x1.mp4',
    label: '1:1 Square',
    shortLabel: '1:1',
    width: 1080,
    height: 1080,
    usedBy: 'Square windows, split screen',
    cssAspect: '1 / 1',
  },
  {
    id: '9:16',
    fileName: 'intro_9x16.mp4',
    label: '9:16 Vertical',
    shortLabel: '9:16',
    width: 1080,
    height: 1920,
    usedBy: 'Portrait phones (primary)',
    cssAspect: '9 / 16',
  },
];

export function getDeliverySpec(aspectRatio: AspectRatio): DeliverySpecItem {
  return DELIVERY_SPECS.find((s) => s.id === aspectRatio) ?? DELIVERY_SPECS[4];
}

export interface IntroConfig {
  aspectRatio: AspectRatio;
  durationSec: number; // 1.50 to 4.00 (spec targets: 2.00s = 48f, 4.00s = 96f @ 24fps)
  glintIntensity: number; // 0 to 100 (Rim sweep light)
  rimGlowIntensity: number; // 0 to 100
  subBassDepth: number; // 0 to 100 (Warm cello/brass & low-end body)
  metallicShimmer: number; // 0 to 100 (Single soft warm bell tone at glow peak)
  audioStyle: AudioStyle;
  downshiftAmount: number; // 0 to 100 (Subtle upward pitch swell depth)
  textGlideStyle: TextGlideStyle;
  muted: boolean;
  modelFormat: ModelFormat;
}

export interface BeatTimings {
  duration: number;
  fadeInStart: number;
  fadeInEnd: number;
  subBassStart: number;
  subBassPeak: number;
  rimSweepStart: number;
  rimSweepEnd: number;
  rimPulsePeak: number;
  dividerStart: number;
  dividerEnd: number;
  titleStart: number;
  titleEnd: number;
  taglineStart: number;
  taglineEnd: number;
  holdStart: number;
}

export interface VideoQcReport {
  fileName: string;
  width: number;
  height: number;
  videoCodec: string;
  videoProfile: string;
  pixFmt: string;
  colorRange: string;
  colorSpace: string;
  rFrameRate: string;
  avgFrameRate: string;
  nbFrames: number;
  durationSec: number;
  videoBitrateMbps: number;
  audioCodec: string;
  audioProfile: string;
  audioSampleRate: number;
  audioChannels: number;
  audioBitrateKbps: number;
  audioDurationSec: number;
  audioMaxVolumeDb: number;
  fileSizeBytes: number;
  passed: boolean;
}

export const LOGO_ASSET_PATH = '/assets/aistudio/IMG_20261223_185644_17f52e9c.jpg';

const STORAGE_KEY = 'phoenix-player-intro-config-v7';

export const DEFAULT_CONFIG: IntroConfig = {
  aspectRatio: '9:16',
  durationSec: 4.0,
  glintIntensity: 90,
  rimGlowIntensity: 82,
  subBassDepth: 72,
  metallicShimmer: 58,
  audioStyle: 'cello_brass',
  downshiftAmount: 45,
  textGlideStyle: 'smooth',
  muted: false,
  modelFormat: 'universal',
};

export function clamp(val: number, min: number, max: number): number {
  return Math.max(min, Math.min(max, val));
}

export function computeBeats(durationSec: number): BeatTimings {
  const d = clamp(durationSec, 1.5, 4.0);
  return {
    duration: d,
    fadeInStart: 0.0,
    fadeInEnd: d * 0.44,
    subBassStart: 0.0,
    subBassPeak: d * 0.48,
    rimSweepStart: 0.0,
    rimSweepEnd: d * 0.92,
    rimPulsePeak: d * 0.48,
    dividerStart: d * 0.24,
    dividerEnd: d * 0.74,
    titleStart: d * 0.16,
    titleEnd: d * 0.72,
    taglineStart: d * 0.3,
    taglineEnd: d * 0.82,
    holdStart: d * 0.88,
  };
}

export function formatSec(sec: number): string {
  return `${sec.toFixed(2)}s`;
}

function isValidAspectRatio(value: unknown): value is AspectRatio {
  return (
    value === '16:9' ||
    value === '16:10' ||
    value === '4:3' ||
    value === '1:1' ||
    value === '9:16'
  );
}

export function loadSavedConfig(): IntroConfig {
  try {
    const raw = window.localStorage.getItem(STORAGE_KEY);
    if (!raw) return { ...DEFAULT_CONFIG };
    const parsed = JSON.parse(raw) as Partial<IntroConfig>;
    return {
      aspectRatio: isValidAspectRatio(parsed.aspectRatio)
        ? parsed.aspectRatio
        : DEFAULT_CONFIG.aspectRatio,
      durationSec:
        typeof parsed.durationSec === 'number'
          ? clamp(Math.round(parsed.durationSec * 20) / 20, 1.5, 4.0)
          : DEFAULT_CONFIG.durationSec,
      glintIntensity:
        typeof parsed.glintIntensity === 'number'
          ? clamp(Math.round(parsed.glintIntensity), 0, 100)
          : DEFAULT_CONFIG.glintIntensity,
      rimGlowIntensity:
        typeof parsed.rimGlowIntensity === 'number'
          ? clamp(Math.round(parsed.rimGlowIntensity), 0, 100)
          : DEFAULT_CONFIG.rimGlowIntensity,
      subBassDepth:
        typeof parsed.subBassDepth === 'number'
          ? clamp(Math.round(parsed.subBassDepth), 0, 100)
          : DEFAULT_CONFIG.subBassDepth,
      metallicShimmer:
        typeof parsed.metallicShimmer === 'number'
          ? clamp(Math.round(parsed.metallicShimmer), 0, 100)
          : DEFAULT_CONFIG.metallicShimmer,
      audioStyle: parsed.audioStyle === 'warm_bass' ? 'warm_bass' : 'cello_brass',
      downshiftAmount:
        typeof parsed.downshiftAmount === 'number'
          ? clamp(Math.round(parsed.downshiftAmount), 0, 100)
          : DEFAULT_CONFIG.downshiftAmount,
      textGlideStyle: parsed.textGlideStyle === 'crisp' ? 'crisp' : 'smooth',
      muted: typeof parsed.muted === 'boolean' ? parsed.muted : false,
      modelFormat:
        parsed.modelFormat === 'veo' ||
        parsed.modelFormat === 'kling' ||
        parsed.modelFormat === 'runway' ||
        parsed.modelFormat === 'sora'
          ? parsed.modelFormat
          : 'universal',
    };
  } catch {
    return { ...DEFAULT_CONFIG };
  }
}

export function saveConfig(config: IntroConfig): void {
  try {
    window.localStorage.setItem(STORAGE_KEY, JSON.stringify(config));
  } catch {
    // Ignore storage quota or private-mode restrictions
  }
}
