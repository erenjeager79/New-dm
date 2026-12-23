import { computeBeats, type IntroConfig } from '../types/intro';

export interface ScheduledAudioHandle {
  stop: () => void;
}

let sharedCtx: AudioContext | null = null;

function getOrCreateContext(): AudioContext {
  const AudioCtx =
    window.AudioContext ||
    (window as unknown as { webkitAudioContext: typeof AudioContext }).webkitAudioContext;
  if (!sharedCtx || sharedCtx.state === 'closed') {
    sharedCtx = new AudioCtx();
  }
  return sharedCtx;
}

export async function decodeAudioFile(file: File): Promise<AudioBuffer> {
  const ctx = getOrCreateContext();
  if (ctx.state === 'suspended') {
    await ctx.resume();
  }
  const arrayBuffer = await file.arrayBuffer();
  return await ctx.decodeAudioData(arrayBuffer);
}

/**
 * Generates a velvety, dark-filtered stereo concert hall impulse response
 * so the cello/brass swell and single warm bell tone breathe naturally without hiss.
 */
function createWarmHallImpulse(ctx: BaseAudioContext, seconds = 1.65): AudioBuffer {
  const sampleRate = ctx.sampleRate;
  const length = Math.max(1, Math.floor(sampleRate * seconds));
  const buffer = ctx.createBuffer(2, length, sampleRate);

  for (let ch = 0; ch < 2; ch++) {
    const data = buffer.getChannelData(ch);
    let prev = 0;
    let seed = ch === 0 ? 48271 : 91823;
    for (let i = 0; i < length; i++) {
      seed = (seed * 16807) % 2147483647;
      const white = (seed / 2147483647) * 2 - 1;
      // Heavy smoothing removes any hiss, keeping pure warm mahogany room tail
      prev = prev * 0.88 + white * 0.12;
      const env = Math.pow(1 - i / length, 2.8);
      // Soft pre-delay swell avoids initial slap
      const attack = Math.min(1, i / (sampleRate * 0.04));
      data[i] = prev * env * attack * 0.7;
    }
  }
  return buffer;
}

/**
 * Bespoke Phoenix Player signature audio engineered from scratch:
 * 1) Warm cello & soft French-horn brass swell (D2 / A2 / D3 / F#3 warm D-major chord)
 * 2) Subtle upward pitch swell settling cleanly on true pitch
 * 3) Slow, silky fade-in from complete silence & graceful fade-out to silence
 * 4) One soft warm bell tone (D5 celesta/bronze bell) blooming exactly at the rim glow peak
 * 5) Very soft, understated luxury overall volume (~-7.5 dB ceiling) with warm concert hall reverb
 */
export function scheduleIntroAudio(
  config: IntroConfig,
  customBuffer?: AudioBuffer | null,
  externalDestination?: AudioNode,
  providedCtx?: BaseAudioContext
): ScheduledAudioHandle {
  if (config.muted && !externalDestination) {
    return { stop: () => {} };
  }

  const ctx = providedCtx ?? getOrCreateContext();
  if (ctx instanceof AudioContext && ctx.state === 'suspended') {
    void ctx.resume();
  }

  const beats = computeBeats(config.durationSec);
  const isOffline =
    typeof OfflineAudioContext !== 'undefined' && ctx instanceof OfflineAudioContext;
  const now = isOffline ? ctx.currentTime : ctx.currentTime + 0.015;
  const activeNodes: Array<{ stop?: (when?: number) => void; disconnect?: () => void }> = [];

  // Understated luxury master ceiling — very soft, velvety, never harsh or booming
  const masterGain = ctx.createGain();
  masterGain.gain.setValueAtTime(0.0001, now);
  masterGain.gain.linearRampToValueAtTime(0.46, now + beats.duration * 0.2);
  masterGain.gain.setValueAtTime(0.46, now + Math.max(beats.duration * 0.25, beats.duration - 0.3));
  masterGain.gain.exponentialRampToValueAtTime(0.0001, now + beats.duration + 0.04);

  const gentleLimiter = ctx.createDynamicsCompressor();
  gentleLimiter.threshold.setValueAtTime(-14, now);
  gentleLimiter.knee.setValueAtTime(18, now);
  gentleLimiter.ratio.setValueAtTime(2.2, now);
  gentleLimiter.attack.setValueAtTime(0.02, now);
  gentleLimiter.release.setValueAtTime(0.28, now);

  masterGain.connect(gentleLimiter);
  gentleLimiter.connect(externalDestination ?? ctx.destination);

  // --- Option A: Custom User-Loaded Audio Clip ---
  if (customBuffer) {
    const src = ctx.createBufferSource();
    src.buffer = customBuffer;
    const playDur = Math.min(beats.duration, customBuffer.duration);

    const g = ctx.createGain();
    g.gain.setValueAtTime(0.0001, now);
    g.gain.linearRampToValueAtTime(0.88, now + Math.min(0.45, playDur * 0.26));
    g.gain.setValueAtTime(0.88, now + Math.max(0.2, playDur - 0.5));
    g.gain.exponentialRampToValueAtTime(0.0001, now + beats.duration + 0.01);

    src.connect(g);
    g.connect(masterGain);
    src.start(now, 0, playDur);
    activeNodes.push(src);

    return {
      stop: () => {
        try {
          masterGain.gain.cancelScheduledValues(ctx.currentTime);
          masterGain.gain.setValueAtTime(0.0001, ctx.currentTime);
        } catch {
          // ignore
        }
        for (const node of activeNodes) {
          try {
            node.stop?.();
          } catch {
            // ignore
          }
          try {
            node.disconnect?.();
          } catch {
            // ignore
          }
        }
      },
    };
  }

  // Subtle warm concert hall reverb bus
  const dryBus = ctx.createGain();
  dryBus.gain.setValueAtTime(0.86, now);
  dryBus.connect(masterGain);

  const reverb = ctx.createConvolver();
  reverb.buffer = createWarmHallImpulse(ctx, Math.min(1.8, beats.duration * 0.72));
  const wetBus = ctx.createGain();
  wetBus.gain.setValueAtTime(0.28, now);
  const reverbCut = ctx.createBiquadFilter();
  reverbCut.type = 'lowpass';
  reverbCut.frequency.setValueAtTime(1400, now);
  reverb.connect(reverbCut);
  reverbCut.connect(wetBus);
  wetBus.connect(masterGain);

  const sendToHall = (node: AudioNode) => {
    node.connect(dryBus);
    node.connect(reverb);
  };

  const bodyAmt = (config.subBassDepth / 100) * 0.78;
  const bellAmt = (config.metallicShimmer / 100) * 0.52;
  // Subtle upward swell: starts slightly below pitch (up to ~65 cents flat) & settles cleanly on target
  const startPitchMult = Math.pow(2, -(0.2 + (config.downshiftAmount / 100) * 0.55) / 12);

  const startAt = now + beats.rimSweepStart;
  const peakAt = now + beats.rimPulsePeak;
  const settleEndAt = now + beats.rimSweepEnd;
  const endAt = now + beats.duration;

  // --- Shared Subtle Expressive Vibrato LFO (blooms gently only near peak) ---
  const vibratoLfo = ctx.createOscillator();
  vibratoLfo.type = 'sine';
  vibratoLfo.frequency.setValueAtTime(4.9, startAt);
  const vibratoDepth = ctx.createGain();
  vibratoDepth.gain.setValueAtTime(0.0001, startAt);
  vibratoDepth.gain.linearRampToValueAtTime(4.5, peakAt); // whisper-soft 4.5 cent cello vibrato
  vibratoDepth.gain.exponentialRampToValueAtTime(0.0001, endAt);
  vibratoLfo.connect(vibratoDepth);
  vibratoLfo.start(startAt);
  vibratoLfo.stop(endAt + 0.05);
  activeNodes.push(vibratoLfo);

  if (config.audioStyle === 'cello_brass') {
    // --- Layer 1: Warm Cello Section + Soft French-Horn Brass Swell (D major, rich & subtle) ---
    if (bodyAmt > 0.005) {
      // Soft wooden body warmth filter
      const celloBody = ctx.createBiquadFilter();
      celloBody.type = 'lowpass';
      celloBody.Q.setValueAtTime(0.65, startAt);
      celloBody.frequency.setValueAtTime(190, startAt);
      celloBody.frequency.exponentialRampToValueAtTime(520, peakAt);
      celloBody.frequency.exponentialRampToValueAtTime(210, endAt);

      const woodWarmth = ctx.createBiquadFilter();
      woodWarmth.type = 'peaking';
      woodWarmth.frequency.setValueAtTime(210, startAt);
      woodWarmth.Q.setValueAtTime(0.9, startAt);
      woodWarmth.gain.setValueAtTime(2.6, startAt);

      const chordGain = ctx.createGain();
      // Slow silky fade-in from complete silence -> warm crest at glow peak -> smooth fade to silence
      chordGain.gain.setValueAtTime(0.0001, startAt);
      chordGain.gain.exponentialRampToValueAtTime(bodyAmt * 0.24, startAt + beats.duration * 0.22);
      chordGain.gain.linearRampToValueAtTime(bodyAmt * 0.68, peakAt);
      chordGain.gain.linearRampToValueAtTime(bodyAmt * 0.42, settleEndAt * 0.85);
      chordGain.gain.exponentialRampToValueAtTime(0.0001, endAt);

      celloBody.connect(woodWarmth);
      woodWarmth.connect(chordGain);
      sendToHall(chordGain);

      // Voices: D2 cello root, A2 warm fifth, D3 upper cello, F#3 whisper-soft brass major third
      const voices = [
        { target: 73.42, type: 'sine' as OscillatorType, gain: 0.52, detune: 0, vibrato: false }, // Soft low end D2
        { target: 73.42, type: 'triangle' as OscillatorType, gain: 0.2, detune: -3.5, vibrato: true }, // Bowed cello D2
        { target: 110.0, type: 'triangle' as OscillatorType, gain: 0.18, detune: 3.0, vibrato: true }, // Warm fifth A2
        { target: 146.83, type: 'sine' as OscillatorType, gain: 0.16, detune: -2.0, vibrato: true }, // Cello/horn D3
        { target: 185.0, type: 'triangle' as OscillatorType, gain: 0.085, detune: 2.0, vibrato: true }, // Soft brass F#3
      ];

      for (const v of voices) {
        const osc = ctx.createOscillator();
        osc.type = v.type;
        osc.frequency.setValueAtTime(v.target * startPitchMult, startAt);
        // Subtle upward swell settling cleanly on true pitch around the glow peak
        osc.frequency.exponentialRampToValueAtTime(v.target, peakAt);
        osc.frequency.setValueAtTime(v.target, endAt);
        osc.detune.setValueAtTime(v.detune, startAt);
        if (v.vibrato) {
          vibratoDepth.connect(osc.detune);
        }

        const vg = ctx.createGain();
        vg.gain.setValueAtTime(v.gain, startAt);
        osc.connect(vg);
        vg.connect(celloBody);

        osc.start(startAt);
        osc.stop(endAt + 0.05);
        activeNodes.push(osc);
      }

      // Dedicated pure soft low-end anchor bypassing upper coloration (keeps warmth on phone & headphones)
      const subOsc = ctx.createOscillator();
      subOsc.type = 'sine';
      subOsc.frequency.setValueAtTime(73.42 * startPitchMult, startAt);
      subOsc.frequency.exponentialRampToValueAtTime(73.42, peakAt);
      const subG = ctx.createGain();
      subG.gain.setValueAtTime(0.0001, startAt);
      subG.gain.exponentialRampToValueAtTime(bodyAmt * 0.48, peakAt);
      subG.gain.exponentialRampToValueAtTime(0.0001, endAt);
      subOsc.connect(subG);
      subG.connect(dryBus);
      subOsc.start(startAt);
      subOsc.stop(endAt + 0.05);
      activeNodes.push(subOsc);
    }
  } else {
    // --- Alternate Minimal Pure Warm Bass Swell ---
    if (bodyAmt > 0.005) {
      const root = ctx.createOscillator();
      root.type = 'sine';
      root.frequency.setValueAtTime(73.42 * startPitchMult, startAt);
      root.frequency.exponentialRampToValueAtTime(73.42, peakAt);

      const oct = ctx.createOscillator();
      oct.type = 'sine';
      oct.frequency.setValueAtTime(146.83 * startPitchMult, startAt);
      oct.frequency.exponentialRampToValueAtTime(146.83, peakAt);

      const rg = ctx.createGain();
      rg.gain.setValueAtTime(0.0001, startAt);
      rg.gain.exponentialRampToValueAtTime(bodyAmt * 0.62, peakAt);
      rg.gain.exponentialRampToValueAtTime(0.0001, endAt);

      const og = ctx.createGain();
      og.gain.setValueAtTime(0.0001, startAt);
      og.gain.exponentialRampToValueAtTime(bodyAmt * 0.24, peakAt);
      og.gain.exponentialRampToValueAtTime(0.0001, endAt);

      root.connect(rg);
      oct.connect(og);
      sendToHall(rg);
      sendToHall(og);
      root.start(startAt);
      root.stop(endAt + 0.05);
      oct.start(startAt);
      oct.stop(endAt + 0.05);
      activeNodes.push(root, oct);
    }
  }

  // --- Layer 2: ONE Soft Warm Bell Tone Blooming Right at the Glow Peak ---
  if (bellAmt > 0.005) {
    // Strikes softly exactly when the glowing 360° rim arc crests at rimPulsePeak
    const bellAt = now + beats.rimPulsePeak - 0.02;
    const bellTailEnd = Math.min(endAt + 0.02, bellAt + Math.max(0.85, beats.duration * 0.56));

    const bellFilter = ctx.createBiquadFilter();
    bellFilter.type = 'lowpass';
    bellFilter.frequency.setValueAtTime(2100, bellAt);
    bellFilter.frequency.exponentialRampToValueAtTime(920, bellTailEnd);
    sendToHall(bellFilter);

    // Pure warm bronze-gold D5 celesta bell partials (rounded attack, zero metallic harshness)
    const bellPartials = [
      { freq: 587.33, amp: 0.42, decayMult: 1.0 }, // D5 warm fundamental
      { freq: 1174.66, amp: 0.14, decayMult: 0.78 }, // D6 pure octave
      { freq: 1760.0, amp: 0.055, decayMult: 0.55 }, // A6 delicate gold kiss
    ];

    for (const p of bellPartials) {
      const osc = ctx.createOscillator();
      osc.type = 'sine';
      osc.frequency.setValueAtTime(p.freq, bellAt);

      const g = ctx.createGain();
      const partialEnd = bellAt + (bellTailEnd - bellAt) * p.decayMult;
      g.gain.setValueAtTime(0.0001, bellAt);
      // Soft felt-mallet attack (38 ms) — zero click, pure luxury warmth
      g.gain.linearRampToValueAtTime(bellAmt * p.amp, bellAt + 0.038);
      g.gain.exponentialRampToValueAtTime(0.0001, Math.max(bellAt + 0.12, partialEnd));

      osc.connect(g);
      g.connect(bellFilter);
      osc.start(bellAt);
      osc.stop(Math.max(bellAt + 0.15, partialEnd + 0.03));
      activeNodes.push(osc);
    }
  }

  return {
    stop: () => {
      try {
        masterGain.gain.cancelScheduledValues(ctx.currentTime);
        masterGain.gain.setValueAtTime(0.0001, ctx.currentTime);
      } catch {
        // Already ended
      }
      for (const node of activeNodes) {
        try {
          node.stop?.();
        } catch {
          // Already stopped
        }
        try {
          node.disconnect?.();
        } catch {
          // Ignore
        }
      }
    },
  };
}

export function createRecordingAudioGraph(
  config: IntroConfig,
  customBuffer?: AudioBuffer | null
): {
  stream: MediaStream;
  start: () => ScheduledAudioHandle;
  close: () => void;
} {
  const ctx = getOrCreateContext();
  if (ctx.state === 'suspended') {
    void ctx.resume();
  }
  const dest = ctx.createMediaStreamDestination();
  return {
    stream: dest.stream,
    start: () => {
      const liveHandle = config.muted
        ? { stop: () => {} }
        : scheduleIntroAudio(config, customBuffer, ctx.destination, ctx);
      const recordHandle = scheduleIntroAudio(
        { ...config, muted: false },
        customBuffer,
        dest,
        ctx
      );
      return {
        stop: () => {
          liveHandle.stop();
          recordHandle.stop();
        },
      };
    },
    close: () => {
      try {
        dest.disconnect();
      } catch {
        // Ignore
      }
    },
  };
}

function encodeAudioBufferToWav(buffer: AudioBuffer): Blob {
  const numChannels = buffer.numberOfChannels;
  const sampleRate = buffer.sampleRate;
  const numFrames = buffer.length;
  const bytesPerSample = 2;
  const blockAlign = numChannels * bytesPerSample;
  const dataSize = numFrames * blockAlign;
  const arrayBuffer = new ArrayBuffer(44 + dataSize);
  const view = new DataView(arrayBuffer);

  const writeStr = (offset: number, str: string) => {
    for (let i = 0; i < str.length; i++) {
      view.setUint8(offset + i, str.charCodeAt(i));
    }
  };

  writeStr(0, 'RIFF');
  view.setUint32(4, 36 + dataSize, true);
  writeStr(8, 'WAVE');
  writeStr(12, 'fmt ');
  view.setUint32(16, 16, true);
  view.setUint16(20, 1, true);
  view.setUint16(22, numChannels, true);
  view.setUint32(24, sampleRate, true);
  view.setUint32(28, sampleRate * blockAlign, true);
  view.setUint16(32, blockAlign, true);
  view.setUint16(34, 16, true);
  writeStr(36, 'data');
  view.setUint32(40, dataSize, true);

  const channels: Float32Array[] = [];
  for (let ch = 0; ch < numChannels; ch++) {
    channels.push(buffer.getChannelData(ch));
  }

  let offset = 44;
  for (let i = 0; i < numFrames; i++) {
    for (let ch = 0; ch < numChannels; ch++) {
      const sample = Math.max(-1, Math.min(1, channels[ch][i]));
      view.setInt16(offset, sample < 0 ? sample * 0x8000 : sample * 0x7fff, true);
      offset += 2;
    }
  }

  return new Blob([arrayBuffer], { type: 'audio/wav' });
}

export interface RenderWavOptions {
  targetPeakDb?: number; // e.g. -1.0 dBFS per delivery spec
  exactDuration?: boolean; // when true, sample length equals Math.round(durationSec * 48000)
}

function normalizeAudioBufferPeak(buffer: AudioBuffer, targetPeakDb: number): number {
  let maxAbs = 0;
  for (let ch = 0; ch < buffer.numberOfChannels; ch++) {
    const data = buffer.getChannelData(ch);
    for (let i = 0; i < data.length; i++) {
      const abs = Math.abs(data[i]);
      if (abs > maxAbs) maxAbs = abs;
    }
  }
  if (maxAbs <= 1e-7) return -Infinity;

  const targetLinear = Math.pow(10, targetPeakDb / 20);
  const gain = targetLinear / maxAbs;
  for (let ch = 0; ch < buffer.numberOfChannels; ch++) {
    const data = buffer.getChannelData(ch);
    for (let i = 0; i < data.length; i++) {
      data[i] = Math.max(-0.9999, Math.min(0.9999, data[i] * gain));
    }
  }
  return targetPeakDb;
}

export async function renderIntroAudioWav(
  config: IntroConfig,
  customBuffer?: AudioBuffer | null,
  options: RenderWavOptions = {}
): Promise<Blob> {
  const sampleRate = 48000;
  const exactDuration = options.exactDuration ?? true;
  const targetPeakDb = options.targetPeakDb ?? -1.0;
  const totalFrames = exactDuration
    ? Math.round(config.durationSec * sampleRate)
    : Math.ceil((config.durationSec + 0.06) * sampleRate);

  const offline = new OfflineAudioContext(2, totalFrames, sampleRate);
  scheduleIntroAudio(
    { ...config, muted: false },
    customBuffer,
    offline.destination,
    offline
  );
  const rendered = await offline.startRendering();
  normalizeAudioBufferPeak(rendered, targetPeakDb);
  return encodeAudioBufferToWav(rendered);
}
