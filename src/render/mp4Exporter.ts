import { renderIntroAudioWav } from '../audio/synthEngine';
import {
  SPEC_FPS,
  SPEC_TARGET_PEAK_DB,
  type DeliverySpecItem,
  type IntroConfig,
  type VideoQcReport,
} from '../types/intro';
import { renderIntroFrame } from './introCanvas';
import type { MedallionBounds } from './medallionDetector';

export interface EncodeProgressUpdate {
  fileName: string;
  phase: 'audio' | 'frames' | 'encoding' | 'done' | 'error';
  framesDone: number;
  totalFrames: number;
  qc?: VideoQcReport;
  jobId?: string;
  error?: string;
}

function canvasToPngBlob(canvas: HTMLCanvasElement): Promise<Blob> {
  return new Promise((resolve, reject) => {
    canvas.toBlob(
      (blob) => {
        if (!blob) reject(new Error('Failed to encode canvas frame to PNG.'));
        else resolve(blob);
      },
      'image/png'
    );
  });
}

async function encodeSingleSpecMp4(
  spec: DeliverySpecItem,
  config: IntroConfig,
  wavBlob: Blob,
  logoImg: HTMLImageElement | null,
  bounds: MedallionBounds | null,
  onProgress: (update: EncodeProgressUpdate) => void
): Promise<{ jobId: string; qc: VideoQcReport }> {
  const totalFrames = Math.round(config.durationSec * SPEC_FPS);

  const startRes = await fetch('/api/encode/start', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({
      fileName: spec.fileName,
      durationSec: config.durationSec,
      fps: SPEC_FPS,
    }),
  });
  if (!startRes.ok) {
    const err = (await startRes.json().catch(() => ({}))) as { error?: string };
    throw new Error(err.error || `Failed to start encoding for ${spec.fileName}`);
  }
  const startData = (await startRes.json()) as { jobId: string; totalFrames: number };
  const jobId = startData.jobId;
  const serverFrames = startData.totalFrames || totalFrames;

  onProgress({
    fileName: spec.fileName,
    phase: 'audio',
    framesDone: 0,
    totalFrames: serverFrames,
  });

  const audioRes = await fetch(`/api/encode/${jobId}/audio`, {
    method: 'POST',
    headers: { 'Content-Type': 'audio/wav' },
    body: wavBlob,
  });
  if (!audioRes.ok) {
    throw new Error(`Failed to upload audio track for ${spec.fileName}`);
  }

  // Render exact deterministic frames at exact target pixel dimensions (pure #000000, NO UI guides)
  const offscreen = document.createElement('canvas');
  offscreen.width = spec.width;
  offscreen.height = spec.height;
  const ctx = offscreen.getContext('2d', { alpha: false });
  if (!ctx) {
    throw new Error('Could not initialize 2D canvas context for MP4 rendering.');
  }

  const shapeConfig: IntroConfig = { ...config, aspectRatio: spec.id };
  const inFlight: Promise<void>[] = [];
  let completed = 0;

  const uploadFrame = async (idx: number, pngBlob: Blob) => {
    const res = await fetch(`/api/encode/${jobId}/frame/${idx}`, {
      method: 'POST',
      headers: { 'Content-Type': 'image/png' },
      body: pngBlob,
    });
    if (!res.ok) {
      throw new Error(`Failed uploading frame ${idx} for ${spec.fileName}`);
    }
    completed += 1;
    onProgress({
      fileName: spec.fileName,
      phase: 'frames',
      framesDone: completed,
      totalFrames: serverFrames,
    });
  };

  for (let i = 0; i < serverFrames; i++) {
    const tSec = i / SPEC_FPS;
    renderIntroFrame(ctx, spec.width, spec.height, tSec, shapeConfig, logoImg, bounds);
    const pngBlob = await canvasToPngBlob(offscreen);
    const task = uploadFrame(i, pngBlob);
    inFlight.push(task);

    // Keep up to 4 uploads in flight for snappy delivery without saturating memory
    if (inFlight.length >= 4) {
      await inFlight.shift();
    }
  }
  await Promise.all(inFlight);

  onProgress({
    fileName: spec.fileName,
    phase: 'encoding',
    framesDone: serverFrames,
    totalFrames: serverFrames,
  });

  const finishRes = await fetch(`/api/encode/${jobId}/finish`, {
    method: 'POST',
  });
  if (!finishRes.ok) {
    const err = (await finishRes.json().catch(() => ({}))) as { error?: string };
    throw new Error(err.error || `FFmpeg encoding failed for ${spec.fileName}`);
  }

  const finishData = (await finishRes.json()) as { jobId: string; qc: VideoQcReport };
  onProgress({
    fileName: spec.fileName,
    phase: 'done',
    framesDone: serverFrames,
    totalFrames: serverFrames,
    qc: finishData.qc,
    jobId: finishData.jobId,
  });

  return finishData;
}

export async function renderDeliveryPackMp4(
  specs: DeliverySpecItem[],
  config: IntroConfig,
  customAudioBuffer: AudioBuffer | null,
  logoImg: HTMLImageElement | null,
  bounds: MedallionBounds | null,
  onProgress: (update: EncodeProgressUpdate) => void
): Promise<Array<{ jobId: string; qc: VideoQcReport }>> {
  // Ensure web fonts (Cinzel / Plus Jakarta Sans) are loaded before capturing frame 0
  if (document.fonts?.ready) {
    await document.fonts.ready;
  }

  // Render ONE single identical 48 kHz stereo PCM WAV normalized to -1.0 dBFS peak for all shapes
  const wavBlob = await renderIntroAudioWav(config, customAudioBuffer, {
    targetPeakDb: SPEC_TARGET_PEAK_DB,
    exactDuration: true,
  });

  const results: Array<{ jobId: string; qc: VideoQcReport }> = [];
  for (const spec of specs) {
    try {
      const result = await encodeSingleSpecMp4(
        spec,
        config,
        wavBlob,
        logoImg,
        bounds,
        onProgress
      );
      results.push(result);
    } catch (err) {
      const message = err instanceof Error ? err.message : 'Unexpected encoding error.';
      onProgress({
        fileName: spec.fileName,
        phase: 'error',
        framesDone: 0,
        totalFrames: Math.round(config.durationSec * SPEC_FPS),
        error: message,
      });
      throw err;
    }
  }

  return results;
}

export function triggerDownloadUrl(url: string, fileName: string): void {
  const a = document.createElement('a');
  a.href = url;
  a.download = fileName;
  document.body.appendChild(a);
  a.click();
  a.remove();
}

export async function downloadBundleZip(jobIds: string[]): Promise<void> {
  const res = await fetch('/api/encode/bundle', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ jobIds }),
  });
  if (!res.ok) {
    throw new Error('Could not build uncompressed MP4 delivery ZIP.');
  }
  const blob = await res.blob();
  const url = URL.createObjectURL(blob);
  triggerDownloadUrl(url, 'phoenix-player-intro-mp4-pack.zip');
  window.setTimeout(() => URL.revokeObjectURL(url), 4000);
}
