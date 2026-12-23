export interface MedallionBounds {
  cx: number; // source px
  cy: number; // source px
  radius: number; // source px
}

/**
 * Auto-detects the exact circular medallion rim bounds inside the uploaded logo photo
 * so zero grey/black seam or cropped gold bezel appears on the pure #000000 canvas.
 */
export function detectMedallionBounds(img: HTMLImageElement): MedallionBounds {
  const fallback: MedallionBounds = {
    cx: img.naturalWidth * 0.5,
    cy: img.naturalHeight * 0.355,
    radius: img.naturalWidth * 0.422,
  };

  try {
    const sampleW = 240;
    const scale = sampleW / img.naturalWidth;
    const sampleH = Math.round(img.naturalHeight * scale);
    const canvas = document.createElement('canvas');
    canvas.width = sampleW;
    canvas.height = sampleH;
    const ctx = canvas.getContext('2d', { willReadFrequently: true });
    if (!ctx) return fallback;

    ctx.drawImage(img, 0, 0, sampleW, sampleH);
    const maxY = Math.floor(sampleH * 0.72); // Coin sits strictly above the wordmark
    const data = ctx.getImageData(0, 0, sampleW, maxY).data;

    let minX = sampleW;
    let maxX = 0;
    let minY = maxY;
    let maxYFound = 0;
    let found = 0;

    for (let y = 2; y < maxY; y++) {
      for (let x = 2; x < sampleW - 2; x++) {
        const idx = (y * sampleW + x) * 4;
        const r = data[idx];
        const g = data[idx + 1];
        const b = data[idx + 2];
        const lum = r * 0.299 + g * 0.587 + b * 0.114;
        // Gold bezel edge is well above pitch-black background (> 52 luminance)
        if (lum > 52) {
          if (x < minX) minX = x;
          if (x > maxX) maxX = x;
          if (y < minY) minY = y;
          if (y > maxYFound) maxYFound = y;
          found++;
        }
      }
    }

    if (found < 500 || maxX <= minX || maxYFound <= minY) return fallback;

    // Exclude the tiny bottom center glow flare extending slightly below the metallic ring
    const diameterX = maxX - minX;
    const rawCx = (minX + maxX) * 0.5;
    const radiusPx = diameterX * 0.5;
    const cx = rawCx / scale;
    const cy = (minY + radiusPx) / scale;
    const radius = (radiusPx - 0.5) / scale;

    if (radius < img.naturalWidth * 0.3 || radius > img.naturalWidth * 0.5) {
      return fallback;
    }

    return { cx, cy, radius };
  } catch {
    return fallback;
  }
}
