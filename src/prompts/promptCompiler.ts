import {
  computeBeats,
  formatSec,
  type AspectRatio,
  type IntroConfig,
  type ModelFormat,
} from '../types/intro';

function intensityDescriptor(value: number, low: string, mid: string, high: string): string {
  if (value < 35) return low;
  if (value < 72) return mid;
  return high;
}

export interface CompiledPrompts {
  vertical: string;
  landscape: string;
  audio: string;
  negative: string;
  beatSheetJson: string;
}

function buildVisualPrompt(config: IntroConfig, aspect: AspectRatio): string {
  const b = computeBeats(config.durationSec);
  const d = formatSec(b.duration);
  const isVertical = aspect === '9:16';

  const sweepDesc = intensityDescriptor(
    config.glintIntensity,
    'a soft, slow golden arc gliding gently',
    'a slow, luminous champagne-gold light arc sweeping smoothly',
    'a slow, glowing champagne-gold comet arc sweeping gracefully'
  );
  const rimDesc = intensityDescriptor(
    config.rimGlowIntensity,
    'a delicate warm gold rim halo hugging the circular bezel',
    'a richer warm burnished-gold rim glow pulsing along the circular bezel',
    'a luminous burnished-gold rim glow pulsing brightly around the circular bezel'
  );
  const glideDesc =
    config.textGlideStyle === 'smooth'
      ? 'slowly fading in and gliding upward with silky luxury easing'
      : 'slowly fading in with crisp, controlled deceleration';
  const isCelloBrass = config.audioStyle === 'cello_brass';
  const audioLine = isCelloBrass
    ? 'a very soft, understated warm cello and French-horn brass swell with soft low end, gently rising slightly in pitch and settling cleanly on D major, with one soft warm bell tone (D5) blooming right at the rim glow peak'
    : 'a very soft, subtle warm bass swell gently rising slightly in pitch and settling cleanly, with one soft warm bell tone (D5) blooming right at the rim glow peak';

  const composition = isVertical
    ? 'Vertical 9:16 mobile app splash frame (1080×1920). Keep generous pure #000000 negative space above and below for phone notches and gesture bars; center the circular medallion slightly above midpoint with the title lockup neatly stacked underneath.'
    : 'Widescreen 16:9 landscape frame (1920×1080). Wide pure #000000 negative space framing the centered circular phoenix medallion with the title lockup cleanly balanced underneath, suitable for TV, desktop, and tablet playback.';

  const coreNarrative = [
    `Duration: exactly ${d}. Luxury dark metallic logo intro animation for the app "PHOENIX PLAYER", using the exact uploaded circular bronze-and-champagne-gold phoenix medallion logo.`,
    composition,
    `Background: absolute flat, pure pitch black (#000000) everywhere outside the medallion rim glow. Zero gray gradients, zero vignette, zero smoke, zero haze, zero floating dust, zero beam crossing over the phoenix face.`,
    `Timeline choreography:`,
    `- ${formatSec(b.fadeInStart)}–${formatSec(b.fadeInEnd)}: From pure #000000 black, the circular phoenix medallion fades in slowly and silkily with a gentle scale-settle from 96% to 100%.`,
    `- ${formatSec(b.rimSweepStart)}–${d}: Audio is ${audioLine}, fading in slowly and silkily from complete silence at ${formatSec(b.rimSweepStart)} and fading seamlessly back to silence at ${d}.`,
    `- ${formatSec(b.rimSweepStart)}–${formatSec(b.rimSweepEnd)}: Instead of any light beam crossing the face of the coin, ${sweepDesc} slowly 360° clockwise strictly along the circular circumference of the beveled gold rim.`,
    `- ${formatSec(b.rimPulsePeak)}: ${rimDesc} peaks tightly around the circular bezel as the single soft warm bell tone rings out gently. The outer #000000 background stays completely flat and dark.`,
    `- ${formatSec(b.titleStart)}–${formatSec(b.titleEnd)}: Engraved serif champagne-gold lettering reading exactly "PHOENIX PLAYER" begins appearing early and unhurriedly, ${glideDesc}.`,
    `- ${formatSec(b.dividerStart)}–${formatSec(b.dividerEnd)}: Beneath the wordmark, an ultra-fine horizontal champagne-gold hairline divider streaks symmetrically outward from a soft central pinpoint flare.`,
    `- ${formatSec(b.taglineStart)}–${formatSec(b.taglineEnd)}: Tracked warm-ivory sans-serif tagline reading exactly "PLAY ANYTHING" fades in slowly beneath the divider.`,
    `- ${formatSec(b.holdStart)}–${d}: Hold cleanly on the locked logo composition against pure #000000 black as the warm concert-hall tail fades silently to zero.`,
    `Style & camera: Locked-off static front-facing orthographic camera, zero camera shake, zero tilt, zero rotation. Studio macro metallic lighting, photorealistic brushed steel and champagne gold bezel, sleek and unhurried luxury pacing, 60 fps crisp motion.`,
  ].join('\n');

  switch (config.modelFormat) {
    case 'veo':
      return [
        `[${aspect} · ${d} · Image-to-Video · Audio Enabled]`,
        `Use the attached image as the exact final logo frame and identity reference.`,
        coreNarrative,
        `Audio track: ${audioLine}. Subtle understated volume (~-7.5 dB ceiling), pure warm hall reverb, zero noise or distortion.`,
      ].join('\n\n');

    case 'kling':
      return [
        `Ratio: ${aspect} | Length: ${d} | Motion: Slow-Controlled (Static Camera)`,
        `Reference the uploaded PHOENIX PLAYER medallion image verbatim. Keep outer background flat pitch black #000000 with zero smoke or gray haze.`,
        `${formatSec(b.fadeInStart)}–${formatSec(b.fadeInEnd)}: Medallion fades in slowly and smoothly from pure black (96%→100% settle).`,
        `${formatSec(b.rimSweepStart)}–${formatSec(b.rimSweepEnd)}: ${sweepDesc} strictly around the circular gold rim circumference (no light beam crossing the bird face) with ${rimDesc}.`,
        `${formatSec(b.titleStart)}–${formatSec(b.taglineEnd)}: "PHOENIX PLAYER" begins fading in early and slowly, divider line streaks out from center, "PLAY ANYTHING" glides softly in underneath.`,
        `${formatSec(b.holdStart)}–${d}: Crisp static hold on pure #000000.`,
        `SFX Cue: ${audioLine}.`,
      ].join('\n');

    case 'runway':
      return [
        `[Runway Gen-4 / Image-to-Video · ${aspect} · ${d} · Locked Camera]`,
        `Animate the attached PHOENIX PLAYER medallion logo on a strictly flat, pure #000000 pitch-black canvas. Keep the sculpted phoenix artwork intact and never sweep light across its face.`,
        `Movement: static camera, zero zoom or pan. The coin fades in slowly (${formatSec(b.fadeInStart)}–${formatSec(b.fadeInEnd)}) as ${sweepDesc} travels slowly 360° around the outer circular gold rim (${formatSec(b.rimSweepStart)}–${formatSec(b.rimSweepEnd)}) with ${rimDesc}. "PHOENIX PLAYER" starts appearing early at ${formatSec(b.titleStart)} with a slow, silky fade-in; the horizontal gold divider streaks out (${formatSec(b.dividerStart)}–${formatSec(b.dividerEnd)}) and "PLAY ANYTHING" fades in gently beneath. Hold razor-sharp through ${d}.`,
        `Zero fire, zero smoke, zero floating particles outside the glowing rim.`,
      ].join('\n\n');

    case 'sora':
      return [
        `A sleek, unhurried ${d} luxury dark metallic app splash intro in ${aspect} aspect ratio featuring the exact PHOENIX PLAYER circular bronze-and-gold medallion logo on a completely flat, pitch-black (#000000) studio void.`,
        `Locked orthographic camera, zero drift. Beginning in complete silence, ${audioLine} fades in slowly and silkily from ${formatSec(b.rimSweepStart)}, peaks gently at ${formatSec(b.rimPulsePeak)}, and settles into silence at ${d}. The medallion emerges slowly from pure black (${formatSec(b.fadeInStart)}–${formatSec(b.fadeInEnd)}) while ${sweepDesc} glides gracefully 360° clockwise strictly around the circular rim circumference (${formatSec(b.rimSweepStart)}–${formatSec(b.rimSweepEnd)}), casting ${rimDesc} without tinting the flat outer black edges. Beginning early at ${formatSec(b.titleStart)}, the engraved champagne-gold serif title "PHOENIX PLAYER" fades in slowly and smoothly alongside a delicate horizontal gold divider streaking outward from center and the crisp warm-ivory tagline "PLAY ANYTHING".`,
      ].join('\n\n');

    case 'universal':
    default:
      return coreNarrative;
  }
}

export function compilePrompts(config: IntroConfig): CompiledPrompts {
  const b = computeBeats(config.durationSec);
  const d = formatSec(b.duration);
  const isCelloBrass = config.audioStyle === 'cello_brass';

  const audio = [
    `Duration: ${d} · Sample Rate: 48 kHz stereo · Peak: -1.0 dBFS (no clipping) · AAC-LC 256 kbps · Key: D Major`,
    `Mood: Understated old-money luxury logo sting — warm, serene, organic concert hall feel, zero harshness or hype.`,
    ``,
    `Beat-by-Beat Sound Design:`,
    `- ${formatSec(b.rimSweepStart)}–${d} (Core Swell): ${isCelloBrass ? 'Warm cello section (D2 / A2 / D3) blended softly with velvety French-horn brass (F#3 color) and a clean soft low-end sine anchor' : 'Pure warm sine bass swell (D2 / D3) with soft wooden warmth'}. Starts on frame 0 with a slow, silky fade-in from silence, subtly swells upward in pitch into true D-major tuning around ${formatSec(b.rimPulsePeak)}, and settles calmly into silence at ${d}.`,
    `- ${formatSec(b.rimPulsePeak)} (Peak Highlight): Exactly ONE soft, warm golden bell tone (D5 celesta/bronze bell with soft felt-mallet attack — zero sharp click) blooming delicately right as the 360° rim glow hits maximum brightness.`,
    `- Space: Subtle dark-filtered warm concert hall reverb (~28% wet, zero hiss) tying the swell and bell into one seamless luxury breath.`,
    ``,
    `Avoid: sawtooth buzz, distortion, white-noise whooshes, harsh high sparkle, multiple chimes, abrupt bass slams, drums, or voiceovers.`,
  ].join('\n');

  const negative = [
    'diagonal light beam across logo face, sweeping glare across phoenix feathers, harsh strobe flash, sudden pop-in fade,',
    'noisy audio, static hiss, distortion, buzzing synths, harsh booms, multiple chimes, gray background, charcoal gradient,',
    'baked letterbox bars, smoke, fire burst, flames, roaring embers, floating sparks across black edges, glitter confetti,',
    'warped or misspelled text, extra letters, gibberish typography, altered phoenix anatomy, extra wings, duplicated logos,',
    '3D spinning coin, wobbling camera, handheld shake, zoom blur, lens distortion, flickering exposure, watermarks.',
  ].join(' ');

  const beatSheet = {
    project: 'PHOENIX PLAYER',
    tagline: 'PLAY ANYTHING',
    backgroundHex: '#000000',
    mood: 'Luxury dark metallic, serene and understated',
    audioProfile: isCelloBrass ? 'warm_cello_brass_and_peak_bell' : 'pure_warm_bass_and_peak_bell',
    audioDelivery: 'AAC-LC, 48 kHz, stereo, 256 kbps, peak -1.0 dBFS, zero leading silence',
    videoDelivery: 'MP4, H.264 High, yuv420p, progressive, Rec.709 tv range, 24 fps CFR, ~10 Mbps',
    safeMargins: 'All content inside 90% frame and central square',
    key: 'D Major',
    durationSec: Number(b.duration.toFixed(2)),
    totalFramesAt24fps: Math.round(b.duration * 24),
    deliveryFiles: [
      'intro_16x9.mp4 (1920x1080)',
      'intro_16x10.mp4 (1920x1200)',
      'intro_4x3.mp4 (1440x1080)',
      'intro_1x1.mp4 (1080x1080)',
      'intro_9x16.mp4 (1080x1920)',
    ],
    fps: 24,
    parameters: {
      rimSweepGlow: config.glintIntensity,
      rimGlowIntensity: config.rimGlowIntensity,
      celloBrassSwell: config.subBassDepth,
      upwardPitchSwell: config.downshiftAmount,
      peakBellTone: config.metallicShimmer,
      textGlideStyle: config.textGlideStyle,
    },
    beats: [
      { id: 'cello_brass_swell', startSec: Number(b.rimSweepStart.toFixed(2)), peakSec: Number(b.rimPulsePeak.toFixed(2)), endSec: Number(b.duration.toFixed(2)), layer: 'audio', note: 'Slow silky fade-in warm cello/brass swell with subtle upward pitch settle' },
      { id: 'medallion_fade_in', startSec: Number(b.fadeInStart.toFixed(2)), endSec: Number(b.fadeInEnd.toFixed(2)), layer: 'visual', note: 'Slow, silky medallion fade-in (96% to 100%)' },
      { id: 'rim_circumference_sweep', startSec: Number(b.rimSweepStart.toFixed(2)), endSec: Number(b.rimSweepEnd.toFixed(2)), layer: 'both', note: 'Slow glowing 360° clockwise light arc around rim' },
      { id: 'peak_warm_bell', atSec: Number(b.rimPulsePeak.toFixed(2)), layer: 'both', note: 'One soft warm bell tone (D5) blooming right at rim glow peak' },
      { id: 'title_fade_glide', startSec: Number(b.titleStart.toFixed(2)), endSec: Number(b.titleEnd.toFixed(2)), layer: 'visual', note: 'PHOENIX PLAYER starts early and fades in slowly' },
      { id: 'divider_streak', startSec: Number(b.dividerStart.toFixed(2)), endSec: Number(b.dividerEnd.toFixed(2)), layer: 'visual', note: 'Gold hairline streaks outward from central flare' },
      { id: 'tagline_fade_glide', startSec: Number(b.taglineStart.toFixed(2)), endSec: Number(b.taglineEnd.toFixed(2)), layer: 'visual', note: 'PLAY ANYTHING fades in slowly beneath divider' },
      { id: 'final_hold', startSec: Number(b.holdStart.toFixed(2)), endSec: Number(b.duration.toFixed(2)), layer: 'both', note: 'Locked crisp hold as concert hall tail fades silently to zero' },
    ],
  };

  return {
    vertical: buildVisualPrompt(config, '9:16'),
    landscape: buildVisualPrompt(config, '16:9'),
    audio,
    negative,
    beatSheetJson: JSON.stringify(beatSheet, null, 2),
  };
}
