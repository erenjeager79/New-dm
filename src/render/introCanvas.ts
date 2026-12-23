import { clamp, computeBeats, getDeliverySpec, type IntroConfig } from '../types/intro';
import type { MedallionBounds } from './medallionDetector';

export interface CanvasSize {
  width: number;
  height: number;
}

export function getLogicalCanvasSize(aspectRatio: IntroConfig['aspectRatio']): CanvasSize {
  const spec = getDeliverySpec(aspectRatio);
  return { width: spec.width, height: spec.height };
}

function easeOutCubic(x: number): number {
  const t = clamp(x, 0, 1);
  return 1 - Math.pow(1 - t, 3);
}

function easeOutQuint(x: number): number {
  const t = clamp(x, 0, 1);
  return 1 - Math.pow(1 - t, 5);
}

function easeInOutCubic(x: number): number {
  const t = clamp(x, 0, 1);
  return t < 0.5 ? 4 * t * t * t : 1 - Math.pow(-2 * t + 2, 3) / 2;
}

function segmentProgress(t: number, start: number, end: number): number {
  if (end <= start) return t >= end ? 1 : 0;
  return clamp((t - start) / (end - start), 0, 1);
}

function drawPinpointFlare(
  ctx: CanvasRenderingContext2D,
  x: number,
  y: number,
  radiusX: number,
  radiusY: number,
  alpha: number
) {
  if (alpha <= 0.005) return;
  ctx.save();
  ctx.globalCompositeOperation = 'screen';

  ctx.save();
  ctx.translate(x, y);
  ctx.scale(radiusX, radiusY);
  const hGrad = ctx.createRadialGradient(0, 0, 0, 0, 0, 1);
  hGrad.addColorStop(0, `rgba(255, 244, 212, ${alpha})`);
  hGrad.addColorStop(0.28, `rgba(242, 206, 130, ${alpha * 0.65})`);
  hGrad.addColorStop(0.65, `rgba(212, 175, 106, ${alpha * 0.16})`);
  hGrad.addColorStop(1, 'rgba(0, 0, 0, 0)');
  ctx.fillStyle = hGrad;
  ctx.beginPath();
  ctx.arc(0, 0, 1, 0, Math.PI * 2);
  ctx.fill();
  ctx.restore();

  const coreR = Math.max(2, radiusY * 0.85);
  const cGrad = ctx.createRadialGradient(x, y, 0, x, y, coreR);
  cGrad.addColorStop(0, `rgba(255, 252, 240, ${alpha * 0.95})`);
  cGrad.addColorStop(0.5, `rgba(242, 206, 130, ${alpha * 0.4})`);
  cGrad.addColorStop(1, 'rgba(0, 0, 0, 0)');
  ctx.fillStyle = cGrad;
  ctx.beginPath();
  ctx.arc(x, y, coreR, 0, Math.PI * 2);
  ctx.fill();

  ctx.restore();
}

function drawFallbackMedallion(
  ctx: CanvasRenderingContext2D,
  cx: number,
  cy: number,
  r: number
) {
  const discGrad = ctx.createRadialGradient(cx, cy - r * 0.15, r * 0.08, cx, cy, r);
  discGrad.addColorStop(0, '#443f39');
  discGrad.addColorStop(0.7, '#272420');
  discGrad.addColorStop(1, '#1a1815');
  ctx.fillStyle = discGrad;
  ctx.beginPath();
  ctx.arc(cx, cy, r, 0, Math.PI * 2);
  ctx.fill();

  const ringGrad = ctx.createLinearGradient(cx - r, cy - r, cx + r, cy + r);
  ringGrad.addColorStop(0, '#f2ce82');
  ringGrad.addColorStop(0.5, '#b89251');
  ringGrad.addColorStop(1, '#e8c479');
  ctx.strokeStyle = ringGrad;
  ctx.lineWidth = r * 0.09;
  ctx.beginPath();
  ctx.arc(cx, cy, r * 0.955, 0, Math.PI * 2);
  ctx.stroke();

  ctx.fillStyle = '#d4af6a';
  ctx.font = `600 ${Math.round(r * 0.62)}px "Cinzel", Georgia, serif`;
  ctx.textAlign = 'center';
  ctx.textBaseline = 'middle';
  ctx.fillText('P', cx, cy + r * 0.03);
}

/**
 * Draws preview-only safe-area guides (90% frame box and central square).
 * NEVER call this during video/PNG export.
 */
export function drawSafeGuidesOverlay(
  ctx: CanvasRenderingContext2D,
  width: number,
  height: number
): void {
  const safeW = width * 0.9;
  const safeH = height * 0.9;
  const safeX = (width - safeW) * 0.5;
  const safeY = (height - safeH) * 0.5;

  const squareSide = Math.min(width, height) * 0.9;
  const sqX = (width - squareSide) * 0.5;
  const sqY = (height - squareSide) * 0.5;

  ctx.save();
  ctx.setLineDash([10, 8]);
  ctx.lineWidth = Math.max(1.5, Math.min(width, height) * 0.0018);

  // Outer 90% frame margin
  ctx.strokeStyle = 'rgba(212, 175, 106, 0.42)';
  ctx.strokeRect(safeX, safeY, safeW, safeH);

  // Inner central square (consistent across all 5 shapes)
  ctx.strokeStyle = 'rgba(242, 206, 130, 0.65)';
  ctx.setLineDash([6, 6]);
  ctx.strokeRect(sqX, sqY, squareSide, squareSide);

  ctx.restore();
}

/**
 * Renders one exact frame of the Phoenix Player intro at elapsed time tSec.
 * Strictly fills the target frame with pure #000000 and keeps the medallion,
 * rim glow, wordmark, divider, and "PLAY ANYTHING" strictly inside the central
 * square and within 90% of the frame on every side across all five delivery shapes.
 */
export function renderIntroFrame(
  ctx: CanvasRenderingContext2D,
  width: number,
  height: number,
  tSec: number,
  config: IntroConfig,
  logoImg: HTMLImageElement | null,
  bounds: MedallionBounds | null
): void {
  const beats = computeBeats(config.durationSec);
  const t = clamp(tSec, 0, beats.duration);

  // 1. Absolute pure pitch black background (#000000) — zero gradient, zero haze, zero alpha
  ctx.globalCompositeOperation = 'source-over';
  ctx.globalAlpha = 1;
  ctx.fillStyle = '#000000';
  ctx.fillRect(0, 0, width, height);

  // Unified delivery-spec composition square: 90% of the shorter frame dimension
  const S = Math.min(width, height) * 0.9;
  const cx = width * 0.5;
  const cy = height * 0.5;

  // Medallion + wordmark stack centered harmoniously inside the central square
  const coinBaseRadius = S * 0.305;
  const coinCenterY = cy - S * 0.125;

  // Animation envelopes — slower, silkier logo fade-in and scale settle
  const fadeRaw = segmentProgress(t, beats.fadeInStart, beats.fadeInEnd);
  const fadeIn = easeInOutCubic(fadeRaw);
  const settleProgress = easeOutCubic(
    segmentProgress(t, beats.fadeInStart, beats.rimSweepEnd * 0.85)
  );
  const scale = 0.96 + settleProgress * 0.04;
  const coinRadius = coinBaseRadius * scale;

  // Rim glow pulse strictly contained within central square (1.19 * 0.305S = 0.363S; top = cy - 0.488S)
  const pulseHalfWidth = beats.duration * 0.44;
  const pulseDist = Math.abs(t - beats.rimPulsePeak);
  const rawPulse =
    pulseDist < pulseHalfWidth ? Math.cos((pulseDist / pulseHalfWidth) * Math.PI * 0.5) : 0;
  const rimAmt = config.rimGlowIntensity / 100;
  const rimPulseStrength = rimAmt * (0.34 * fadeIn + 0.82 * Math.pow(rawPulse, 1.35));

  if (rimPulseStrength > 0.005) {
    ctx.save();
    const outerGlowR = coinRadius * 1.19;
    const rimGrad = ctx.createRadialGradient(
      cx,
      coinCenterY,
      coinRadius * 0.94,
      cx,
      coinCenterY,
      outerGlowR
    );
    rimGrad.addColorStop(0, `rgba(255, 232, 172, ${0.56 * rimPulseStrength})`);
    rimGrad.addColorStop(0.28, `rgba(242, 206, 130, ${0.32 * rimPulseStrength})`);
    rimGrad.addColorStop(0.62, `rgba(212, 175, 106, ${0.1 * rimPulseStrength})`);
    rimGrad.addColorStop(1, 'rgba(0, 0, 0, 0)');
    ctx.fillStyle = rimGrad;
    ctx.beginPath();
    ctx.arc(cx, coinCenterY, outerGlowR, 0, Math.PI * 2);
    ctx.fill();
    ctx.restore();
  }

  // 2. Medallion render clipped tightly to the circular bevel (no across-face beam)
  if (fadeIn > 0.004) {
    ctx.save();
    ctx.globalAlpha = fadeIn;
    ctx.beginPath();
    ctx.arc(cx, coinCenterY, coinRadius, 0, Math.PI * 2);
    ctx.closePath();
    ctx.clip();

    if (logoImg && logoImg.complete && logoImg.naturalWidth > 0 && bounds) {
      const srcDiameter = bounds.radius * 2;
      const sx = bounds.cx - bounds.radius;
      const sy = bounds.cy - bounds.radius;
      ctx.drawImage(
        logoImg,
        sx,
        sy,
        srcDiameter,
        srcDiameter,
        cx - coinRadius,
        coinCenterY - coinRadius,
        coinRadius * 2,
        coinRadius * 2
      );
    } else {
      drawFallbackMedallion(ctx, cx, coinCenterY, coinRadius);
    }

    ctx.restore();
  }

  // Slow luminous golden light sweeping smoothly around the full 360° circumference of the rim
  const sweepRaw = segmentProgress(t, beats.rimSweepStart, beats.rimSweepEnd);
  const sweepAmt = config.glintIntensity / 100;
  if (sweepAmt > 0.01 && sweepRaw > 0 && sweepRaw < 1) {
    const sweepEase = sweepRaw * 0.35 + easeInOutCubic(sweepRaw) * 0.65;
    const sweepEnv = Math.sin(sweepRaw * Math.PI);
    const headAngle = -Math.PI * 0.5 + sweepEase * Math.PI * 2;
    const trailSpan = Math.PI * 0.98;
    const steps = 36;
    const rimTrackR = coinRadius * 0.978;

    ctx.save();
    ctx.globalCompositeOperation = 'screen';
    ctx.lineCap = 'round';

    for (let i = 0; i < steps; i++) {
      const frac0 = i / steps;
      const frac1 = (i + 1) / steps;
      const a0 = headAngle - trailSpan * (1 - frac0);
      const a1 = headAngle - trailSpan * (1 - frac1);
      const falloff = Math.pow(frac1, 2.15) * sweepEnv * sweepAmt;

      if (falloff < 0.008) continue;

      ctx.strokeStyle = `rgba(242, 206, 130, ${0.52 * falloff})`;
      ctx.lineWidth = Math.max(9, coinRadius * 0.095);
      ctx.beginPath();
      ctx.arc(cx, coinCenterY, rimTrackR, a0, a1);
      ctx.stroke();

      ctx.strokeStyle = `rgba(255, 242, 202, ${0.84 * falloff})`;
      ctx.lineWidth = Math.max(3, coinRadius * 0.03);
      ctx.beginPath();
      ctx.arc(cx, coinCenterY, rimTrackR, a0, a1);
      ctx.stroke();
    }

    const hx = cx + Math.cos(headAngle) * rimTrackR;
    const hy = coinCenterY + Math.sin(headAngle) * rimTrackR;
    const headRadius = coinRadius * 0.24;
    const headGrad = ctx.createRadialGradient(hx, hy, 0, hx, hy, headRadius);
    headGrad.addColorStop(0, `rgba(255, 252, 238, ${0.98 * sweepEnv * sweepAmt})`);
    headGrad.addColorStop(0.26, `rgba(242, 206, 130, ${0.72 * sweepEnv * sweepAmt})`);
    headGrad.addColorStop(0.62, `rgba(212, 175, 106, ${0.24 * sweepEnv * sweepAmt})`);
    headGrad.addColorStop(1, 'rgba(0, 0, 0, 0)');
    ctx.fillStyle = headGrad;
    ctx.beginPath();
    ctx.arc(hx, hy, headRadius, 0, Math.PI * 2);
    ctx.fill();

    ctx.restore();
  }

  // Bottom rim warm gold pinpoint flare
  const bottomFlareAlpha =
    fadeIn * (0.55 + 0.45 * Math.pow(rawPulse, 1.3)) * (0.62 + rimAmt * 0.42);
  drawPinpointFlare(
    ctx,
    cx,
    coinCenterY + coinRadius * 1.005,
    coinRadius * 0.5,
    coinRadius * 0.11,
    bottomFlareAlpha
  );

  // 3. Wordmark: PHOENIX PLAYER (auto-clamped to stay inside central square width)
  const titleRaw = segmentProgress(t, beats.titleStart, beats.titleEnd);
  const titleAlpha = easeInOutCubic(titleRaw);
  const titleEase =
    config.textGlideStyle === 'smooth' ? easeOutCubic(titleRaw) : easeOutQuint(titleRaw);
  const titleTravel = (config.textGlideStyle === 'smooth' ? 0.018 : 0.008) * S;
  let titleFontSize = Math.round(S * 0.088);
  const titleBaseY = coinCenterY + coinBaseRadius + S * 0.095;

  const measureWordmark = (size: number) => {
    const word = 'PHOENIX PLAYER';
    const extraTrack = size * 0.036;
    const glyphs = Array.from(word).map((ch, i) => {
      const isHeroLetter = ch === 'P' && (i === 0 || i === 8);
      const font = isHeroLetter
        ? `600 ${Math.round(size * 1.14)}px "Cinzel", Georgia, serif`
        : `600 ${size}px "Cinzel", Georgia, serif`;
      ctx.font = font;
      return {
        ch,
        font,
        width: ctx.measureText(ch).width,
        offsetY: isHeroLetter ? -size * 0.03 : 0,
      };
    });
    const totalW =
      glyphs.reduce((sum, g) => sum + g.width, 0) + extraTrack * (glyphs.length - 1);
    return { glyphs, totalW, extraTrack };
  };

  if (titleAlpha > 0.004) {
    ctx.save();
    ctx.globalAlpha = titleAlpha;
    ctx.textAlign = 'center';
    ctx.textBaseline = 'middle';

    let layout = measureWordmark(titleFontSize);
    const maxTitleW = S * 0.9;
    if (layout.totalW > maxTitleW) {
      titleFontSize = Math.floor(titleFontSize * (maxTitleW / layout.totalW));
      layout = measureWordmark(titleFontSize);
    }

    const drawY = titleBaseY + (1 - titleEase) * titleTravel;
    const textGrad = ctx.createLinearGradient(
      0,
      drawY - titleFontSize * 0.55,
      0,
      drawY + titleFontSize * 0.55
    );
    textGrad.addColorStop(0, '#fff4d8');
    textGrad.addColorStop(0.45, '#ead095');
    textGrad.addColorStop(0.85, '#c89f54');
    textGrad.addColorStop(1, '#f0d69c');

    ctx.fillStyle = textGrad;
    let cursorX = cx - layout.totalW * 0.5;
    for (const g of layout.glyphs) {
      ctx.font = g.font;
      ctx.fillText(g.ch, cursorX + g.width * 0.5, drawY + g.offsetY);
      cursorX += g.width + layout.extraTrack;
    }

    ctx.restore();
  }

  // 4. Divider line streaking smoothly outward from center
  const dividerRaw = segmentProgress(t, beats.dividerStart, beats.dividerEnd);
  const dividerEase = easeOutCubic(dividerRaw);
  const dividerY = titleBaseY + titleFontSize * 0.72;
  const maxDividerWidth = S * 0.76;
  const currentHalfW = maxDividerWidth * 0.5 * dividerEase;

  if (dividerEase > 0.005) {
    ctx.save();
    const lineGrad = ctx.createLinearGradient(
      cx - currentHalfW,
      dividerY,
      cx + currentHalfW,
      dividerY
    );
    lineGrad.addColorStop(0, 'rgba(212, 175, 106, 0)');
    lineGrad.addColorStop(0.22, `rgba(212, 175, 106, ${0.75 * dividerEase})`);
    lineGrad.addColorStop(0.5, `rgba(255, 244, 214, ${0.95 * dividerEase})`);
    lineGrad.addColorStop(0.78, `rgba(212, 175, 106, ${0.75 * dividerEase})`);
    lineGrad.addColorStop(1, 'rgba(212, 175, 106, 0)');

    ctx.fillStyle = lineGrad;
    const lineH = Math.max(2, S * 0.0022);
    ctx.fillRect(cx - currentHalfW, dividerY - lineH * 0.5, currentHalfW * 2, lineH);

    const dividerFlareAlpha =
      dividerEase * (0.65 + 0.35 * (1 - Math.abs(dividerRaw - 0.55) * 1.4));
    drawPinpointFlare(
      ctx,
      cx,
      dividerY,
      maxDividerWidth * 0.14,
      Math.max(10, S * 0.015),
      clamp(dividerFlareAlpha, 0, 1)
    );
    ctx.restore();
  }

  // 5. Tagline: PLAY ANYTHING strictly inside central square
  const tagRaw = segmentProgress(t, beats.taglineStart, beats.taglineEnd);
  const tagAlpha = easeInOutCubic(tagRaw);
  const tagEase =
    config.textGlideStyle === 'smooth' ? easeOutCubic(tagRaw) : easeOutQuint(tagRaw);
  const tagTravel = (config.textGlideStyle === 'smooth' ? 0.012 : 0.006) * S;
  const tagFontSize = Math.round(S * 0.036);
  const tagBaseY = dividerY + S * 0.056;

  if (tagAlpha > 0.004) {
    ctx.save();
    ctx.globalAlpha = tagAlpha;
    const drawY = tagBaseY + (1 - tagEase) * tagTravel;
    ctx.font = `500 ${tagFontSize}px "Plus Jakarta Sans", ui-sans-serif, sans-serif`;
    ctx.textAlign = 'center';
    ctx.textBaseline = 'middle';
    ctx.fillStyle = '#ede7db';

    const tagText = 'PLAY ANYTHING';
    const track = tagFontSize * 0.24;
    const rawW = ctx.measureText(tagText).width;
    const totalTagW = rawW + track * (tagText.length - 1);
    let tx = cx - totalTagW * 0.5;
    for (let i = 0; i < tagText.length; i++) {
      const ch = tagText[i];
      const cw = ctx.measureText(ch).width;
      ctx.fillText(ch, tx + cw * 0.5, drawY);
      tx += cw + track;
    }

    ctx.restore();
  }
}
