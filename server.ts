import { execFile } from 'node:child_process';
import { randomUUID } from 'node:crypto';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { promisify } from 'node:util';
import express, { type Request, type Response } from 'express';
import JSZip from 'jszip';

const execFileAsync = promisify(execFile);

const ALLOWED_SPECS: Record<string, { width: number; height: number }> = {
  'intro_16x9.mp4': { width: 1920, height: 1080 },
  'intro_16x10.mp4': { width: 1920, height: 1200 },
  'intro_4x3.mp4': { width: 1440, height: 1080 },
  'intro_1x1.mp4': { width: 1080, height: 1080 },
  'intro_9x16.mp4': { width: 1080, height: 1920 },
};

const UUID_RE = /^[a-f0-9-]{36}$/;

interface RenderJob {
  id: string;
  dir: string;
  fileName: string;
  width: number;
  height: number;
  durationSec: number;
  fps: number;
  totalFrames: number;
  audioPath: string;
  outputPath: string;
  createdAt: number;
  finished: boolean;
  qc?: Record<string, unknown>;
}

const jobs = new Map<string, RenderJob>();

function cleanupJob(jobId: string): void {
  const job = jobs.get(jobId);
  if (!job) return;
  jobs.delete(jobId);
  try {
    fs.rmSync(job.dir, { recursive: true, force: true });
  } catch {
    // Ignore cleanup errors
  }
}

// Garbage-collect stale render temp directories older than 20 minutes
setInterval(() => {
  const cutoff = Date.now() - 20 * 60 * 1000;
  for (const [id, job] of jobs.entries()) {
    if (job.createdAt < cutoff) {
      cleanupJob(id);
    }
  }
}, 5 * 60 * 1000).unref();

async function measureMaxVolumeDb(filePath: string): Promise<number> {
  try {
    const { stderr } = await execFileAsync('ffmpeg', [
      '-hide_banner',
      '-i',
      filePath,
      '-af',
      'volumedetect',
      '-f',
      'null',
      '-',
    ]);
    const match = stderr.match(/max_volume:\s*(-?\d+(?:\.\d+)?)\s*dB/);
    return match ? parseFloat(match[1]) : -Infinity;
  } catch {
    return -Infinity;
  }
}

async function normalizeWavToTargetDb(
  inputWav: string,
  outputWav: string,
  durationSec: number,
  targetPeakDb: number
): Promise<void> {
  const currentPeak = await measureMaxVolumeDb(inputWav);
  const gainDb = Number.isFinite(currentPeak) ? targetPeakDb - currentPeak : 0;
  const durStr = durationSec.toFixed(4);
  const filters = [
    `volume=${gainDb.toFixed(3)}dB`,
    `apad=whole_dur=${durStr}`,
    `atrim=0:${durStr}`,
    'asetpts=PTS-STARTPTS',
  ].join(',');

  await execFileAsync('ffmpeg', [
    '-hide_banner',
    '-loglevel',
    'error',
    '-i',
    inputWav,
    '-af',
    filters,
    '-ar',
    '48000',
    '-ac',
    '2',
    '-c:a',
    'pcm_s16le',
    '-y',
    outputWav,
  ]);
}

async function probeMp4(filePath: string, fileName: string, expectedFrames: number) {
  const { stdout: rawJson } = await execFileAsync('ffprobe', [
    '-v',
    'error',
    '-show_streams',
    '-show_format',
    '-of',
    'json',
    filePath,
  ]);
  const info = JSON.parse(rawJson) as {
    streams?: Array<Record<string, unknown>>;
    format?: Record<string, unknown>;
  };
  const streams = info.streams ?? [];
  const v = streams.find((s) => s.codec_type === 'video') ?? {};
  const a = streams.find((s) => s.codec_type === 'audio') ?? {};
  const maxVolumeDb = await measureMaxVolumeDb(filePath);
  const stat = fs.statSync(filePath);

  const videoBitrateBps = Number(v.bit_rate ?? 0);
  const audioBitrateBps = Number(a.bit_rate ?? 0);
  const nbFrames = Number(v.nb_frames ?? 0);
  const durationSec = Number(v.duration ?? info.format?.duration ?? 0);
  const audioDurationSec = Number(a.duration ?? 0);
  const width = Number(v.width ?? 0);
  const height = Number(v.height ?? 0);
  const sampleRate = Number(a.sample_rate ?? 0);
  const channels = Number(a.channels ?? 0);

  const passed =
    v.codec_name === 'h264' &&
    String(v.profile ?? '') === 'High' &&
    v.pix_fmt === 'yuv420p' &&
    v.color_range === 'tv' &&
    v.color_space === 'bt709' &&
    v.r_frame_rate === '24/1' &&
    v.avg_frame_rate === '24/1' &&
    nbFrames === expectedFrames &&
    a.codec_name === 'aac' &&
    String(a.profile ?? '') === 'LC' &&
    sampleRate === 48000 &&
    channels === 2 &&
    maxVolumeDb <= -0.3 &&
    maxVolumeDb >= -2.5;

  return {
    fileName,
    width,
    height,
    videoCodec: String(v.codec_name ?? ''),
    videoProfile: String(v.profile ?? ''),
    pixFmt: String(v.pix_fmt ?? ''),
    colorRange: String(v.color_range ?? ''),
    colorSpace: String(v.color_space ?? ''),
    rFrameRate: String(v.r_frame_rate ?? ''),
    avgFrameRate: String(v.avg_frame_rate ?? ''),
    nbFrames,
    durationSec: Number(durationSec.toFixed(3)),
    videoBitrateMbps: Number((videoBitrateBps / 1_000_000).toFixed(2)),
    audioCodec: String(a.codec_name ?? ''),
    audioProfile: String(a.profile ?? ''),
    audioSampleRate: sampleRate,
    audioChannels: channels,
    audioBitrateKbps: Number((audioBitrateBps / 1000).toFixed(0)),
    audioDurationSec: Number(audioDurationSec.toFixed(3)),
    audioMaxVolumeDb: Number.isFinite(maxVolumeDb) ? Number(maxVolumeDb.toFixed(1)) : -99,
    fileSizeBytes: stat.size,
    passed,
  };
}

async function createServer() {
  const app = express();
  const isProd = process.env.NODE_ENV === 'production';
  const port = Number(process.env.PORT ?? 3000);

  app.get('/api/health', async (_req: Request, res: Response) => {
    try {
      await execFileAsync('ffmpeg', ['-version']);
      res.json({ ok: true, ffmpeg: true });
    } catch {
      res.status(503).json({ ok: false, ffmpeg: false });
    }
  });

  app.post('/api/encode/start', express.json({ limit: '1mb' }), (req: Request, res: Response) => {
    const body = req.body as {
      fileName?: unknown;
      durationSec?: unknown;
      fps?: unknown;
    };
    const fileName = typeof body.fileName === 'string' ? body.fileName : '';
    const spec = ALLOWED_SPECS[fileName];
    if (!spec) {
      res.status(400).json({ error: 'Invalid delivery filename.' });
      return;
    }

    const fps = body.fps === 24 ? 24 : 24;
    const rawDuration = typeof body.durationSec === 'number' ? body.durationSec : 4.0;
    const durationSec = Math.max(1.5, Math.min(4.0, Math.round(rawDuration * 24) / 24));
    const totalFrames = Math.round(durationSec * fps);

    const id = randomUUID();
    const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'phoenix-mp4-'));
    const job: RenderJob = {
      id,
      dir,
      fileName,
      width: spec.width,
      height: spec.height,
      durationSec: totalFrames / fps,
      fps,
      totalFrames,
      audioPath: path.join(dir, 'audio_in.wav'),
      outputPath: path.join(dir, fileName),
      createdAt: Date.now(),
      finished: false,
    };
    jobs.set(id, job);

    res.json({
      jobId: id,
      fileName,
      width: job.width,
      height: job.height,
      fps: job.fps,
      durationSec: job.durationSec,
      totalFrames: job.totalFrames,
    });
  });

  app.post(
    '/api/encode/:jobId/frame/:index',
    express.raw({ type: ['image/png', 'application/octet-stream'], limit: '25mb' }),
    (req: Request, res: Response) => {
      const { jobId, index } = req.params;
      if (!UUID_RE.test(jobId)) {
        res.status(400).json({ error: 'Invalid job ID.' });
        return;
      }
      const job = jobs.get(jobId);
      if (!job) {
        res.status(404).json({ error: 'Render job not found.' });
        return;
      }
      const frameIdx = Number(index);
      if (!Number.isInteger(frameIdx) || frameIdx < 0 || frameIdx >= job.totalFrames) {
        res.status(400).json({ error: 'Invalid frame index.' });
        return;
      }
      if (!Buffer.isBuffer(req.body) || req.body.length < 32) {
        res.status(400).json({ error: 'Empty frame payload.' });
        return;
      }

      const padded = String(frameIdx).padStart(4, '0');
      const framePath = path.join(job.dir, `frame_${padded}.png`);
      fs.writeFileSync(framePath, req.body);
      res.json({ ok: true, index: frameIdx });
    }
  );

  app.post(
    '/api/encode/:jobId/audio',
    express.raw({ type: ['audio/wav', 'audio/x-wav', 'application/octet-stream'], limit: '40mb' }),
    (req: Request, res: Response) => {
      const { jobId } = req.params;
      if (!UUID_RE.test(jobId)) {
        res.status(400).json({ error: 'Invalid job ID.' });
        return;
      }
      const job = jobs.get(jobId);
      if (!job) {
        res.status(404).json({ error: 'Render job not found.' });
        return;
      }
      if (!Buffer.isBuffer(req.body) || req.body.length < 44) {
        res.status(400).json({ error: 'Invalid WAV payload.' });
        return;
      }
      fs.writeFileSync(job.audioPath, req.body);
      res.json({ ok: true });
    }
  );

  app.post('/api/encode/:jobId/finish', async (req: Request, res: Response) => {
    const { jobId } = req.params;
    if (!UUID_RE.test(jobId)) {
      res.status(400).json({ error: 'Invalid job ID.' });
      return;
    }
    const job = jobs.get(jobId);
    if (!job) {
      res.status(404).json({ error: 'Render job not found.' });
      return;
    }

    try {
      if (!fs.existsSync(job.audioPath)) {
        res.status(400).json({ error: 'Missing audio WAV before encoding.' });
        return;
      }

      const normWav = path.join(job.dir, 'audio_norm.wav');
      const durStr = job.durationSec.toFixed(4);
      // Pre-normalize slightly under -1.0 dBFS so AAC-LC intersample peaks stay strictly <= -1.0 dBFS
      await normalizeWavToTargetDb(job.audioPath, normWav, job.durationSec, -1.15);

      const encodeWithAudioPeak = async (wavPath: string) => {
        await execFileAsync('ffmpeg', [
          '-hide_banner',
          '-loglevel',
          'error',
          '-framerate',
          String(job.fps),
          '-start_number',
          '0',
          '-i',
          path.join(job.dir, 'frame_%04d.png'),
          '-i',
          wavPath,
          '-map',
          '0:v:0',
          '-map',
          '1:a:0',
          '-c:v',
          'libx264',
          '-profile:v',
          'high',
          '-level:v',
          '4.1',
          '-preset',
          'medium',
          '-pix_fmt',
          'yuv420p',
          '-vf',
          `scale=${job.width}:${job.height}:out_color_matrix=bt709:out_range=tv,format=yuv420p`,
          '-colorspace',
          'bt709',
          '-color_primaries',
          'bt709',
          '-color_trc',
          'bt709',
          '-color_range',
          'tv',
          '-r',
          String(job.fps),
          '-vsync',
          'cfr',
          '-b:v',
          '10M',
          '-maxrate',
          '10M',
          '-bufsize',
          '10M',
          '-x264-params',
          'nal-hrd=cbr:force-cfr=1',
          '-c:a',
          'aac',
          '-profile:a',
          'aac_low',
          '-ar',
          '48000',
          '-ac',
          '2',
          '-b:a',
          '256k',
          '-af',
          `apad=whole_dur=${durStr},atrim=0:${durStr},asetpts=PTS-STARTPTS`,
          '-t',
          durStr,
          '-movflags',
          '+faststart',
          '-y',
          job.outputPath,
        ]);
      };

      await encodeWithAudioPeak(normWav);

      // Verify post-AAC peak and fine-trim once if off from -1.0 dBFS by > 0.35 dB or clipping
      let qc = await probeMp4(job.outputPath, job.fileName, job.totalFrames);
      if (qc.audioMaxVolumeDb > -0.8 || (qc.audioMaxVolumeDb > -20 && qc.audioMaxVolumeDb < -1.35)) {
        const deltaDb = -1.0 - qc.audioMaxVolumeDb;
        const adjustedTarget = -1.15 + deltaDb;
        const safeTarget = Math.min(-0.95, Math.max(-3.0, adjustedTarget));
        const trimmedWav = path.join(job.dir, 'audio_norm2.wav');
        await normalizeWavToTargetDb(job.audioPath, trimmedWav, job.durationSec, safeTarget);
        // Copy video stream cleanly and remux exact AAC-LC track
        const remuxed = path.join(job.dir, `remux_${job.fileName}`);
        await execFileAsync('ffmpeg', [
          '-hide_banner',
          '-loglevel',
          'error',
          '-i',
          job.outputPath,
          '-i',
          trimmedWav,
          '-map',
          '0:v:0',
          '-map',
          '1:a:0',
          '-c:v',
          'copy',
          '-c:a',
          'aac',
          '-profile:a',
          'aac_low',
          '-ar',
          '48000',
          '-ac',
          '2',
          '-b:a',
          '256k',
          '-af',
          `apad=whole_dur=${durStr},atrim=0:${durStr},asetpts=PTS-STARTPTS`,
          '-t',
          durStr,
          '-movflags',
          '+faststart',
          '-y',
          remuxed,
        ]);
        fs.renameSync(remuxed, job.outputPath);
        qc = await probeMp4(job.outputPath, job.fileName, job.totalFrames);
      }

      job.finished = true;
      job.qc = qc;
      res.json({ jobId: job.id, qc });
    } catch (err) {
      const message = err instanceof Error ? err.message : 'FFmpeg encoding failed.';
      res.status(500).json({ error: message });
    }
  });

  app.get('/api/encode/:jobId/file', (req: Request, res: Response) => {
    const { jobId } = req.params;
    if (!UUID_RE.test(jobId)) {
      res.status(400).json({ error: 'Invalid job ID.' });
      return;
    }
    const job = jobs.get(jobId);
    if (!job || !job.finished || !fs.existsSync(job.outputPath)) {
      res.status(404).json({ error: 'Encoded MP4 not found.' });
      return;
    }
    res.setHeader('Content-Type', 'video/mp4');
    res.setHeader('Content-Disposition', `attachment; filename="${job.fileName}"`);
    const stream = fs.createReadStream(job.outputPath);
    stream.pipe(res);
  });

  app.post('/api/encode/bundle', express.json({ limit: '1mb' }), async (req: Request, res: Response) => {
    const body = req.body as { jobIds?: unknown };
    if (!Array.isArray(body.jobIds) || body.jobIds.length === 0) {
      res.status(400).json({ error: 'Provide at least one finished jobId.' });
      return;
    }

    const zip = new JSZip();
    const manifest: Array<Record<string, unknown>> = [];
    const idsToCleanup: string[] = [];

    for (const rawId of body.jobIds) {
      if (typeof rawId !== 'string' || !UUID_RE.test(rawId)) continue;
      const job = jobs.get(rawId);
      if (!job || !job.finished || !fs.existsSync(job.outputPath)) continue;
      const data = fs.readFileSync(job.outputPath);
      // STORE (zero re-compression) keeps exact bytes verbatim and builds the ZIP instantaneously
      zip.file(job.fileName, data, { compression: 'STORE' });
      if (job.qc) manifest.push(job.qc);
      idsToCleanup.push(rawId);
    }

    if (manifest.length === 0) {
      res.status(404).json({ error: 'No finished MP4 files available for bundling.' });
      return;
    }

    zip.file('delivery_qc_report.json', JSON.stringify({ verifiedAt: new Date().toISOString(), files: manifest }, null, 2));

    const zipBuffer = await zip.generateAsync({ type: 'nodebuffer', compression: 'STORE' });
    res.setHeader('Content-Type', 'application/zip');
    res.setHeader('Content-Disposition', 'attachment; filename="phoenix-player-intro-mp4-pack.zip"');
    res.send(zipBuffer);

    // Keep files briefly in case user clicks an individual download button right after
    setTimeout(() => {
      for (const id of idsToCleanup) cleanupJob(id);
    }, 60_000).unref();
  });

  if (!isProd) {
    const { createServer: createViteServer } = await import('vite');
    const vite = await createViteServer({
      server: { middlewareMode: true },
      appType: 'spa',
    });
    app.use(vite.middlewares);
  } else {
    const distDir = path.resolve(process.cwd(), 'dist');
    app.use(express.static(distDir));
    app.use((_req: Request, res: Response) => {
      res.sendFile(path.join(distDir, 'index.html'));
    });
  }

  app.listen(port, '0.0.0.0', () => {
    console.log(`Phoenix Player Intro Studio server listening on http://localhost:${port}`);
  });
}

void createServer();
