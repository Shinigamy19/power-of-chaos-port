// Power of Chaos — cuantizacion de color por median-cut (TypeScript puro).
//
// El arte del juego (2003) usa paleta limitada y cel-shading, asi que una
// paleta de 256 colores se ve practicamente igual que el original y comprime
// mucho mejor que truecolor. Sin dithering: el ruido de dithering arruinaria
// la compresion Deflate del canal de indices.

interface ColorCount {
  r: number;
  g: number;
  b: number;
  count: number;
}

export interface Quantization {
  /** 3 bytes por color. */
  palette: Uint8Array;
  /** 1 byte por pixel. */
  indices: Uint8Array;
  /** Cantidad real de colores usados. */
  colorCount: number;
}

function nearestPaletteIndex(r: number, g: number, b: number, palette: ColorCount[]): number {
  let best = 0;
  let bestDistance = Infinity;
  for (let i = 0; i < palette.length; i++) {
    const dr = r - palette[i].r;
    const dg = g - palette[i].g;
    const db = b - palette[i].b;
    const distance = dr * dr + dg * dg + db * db;
    if (distance < bestDistance) {
      bestDistance = distance;
      best = i;
    }
  }
  return best;
}

/**
 * Cuantiza una imagen RGB (3 bytes por pixel) a una paleta de `maxColors`.
 */
export function quantizeRgb(rgb: Uint8Array, pixelCount: number, maxColors = 256): Quantization {
  const histogram = new Map<number, number>();
  for (let i = 0; i < pixelCount; i++) {
    const key = (rgb[i * 3] << 16) | (rgb[i * 3 + 1] << 8) | rgb[i * 3 + 2];
    histogram.set(key, (histogram.get(key) ?? 0) + 1);
  }

  const colors: ColorCount[] = [];
  for (const [key, count] of histogram) {
    colors.push({ r: (key >> 16) & 0xff, g: (key >> 8) & 0xff, b: key & 0xff, count });
  }

  let palette: ColorCount[];

  if (colors.length <= maxColors) {
    palette = colors.slice();
  } else {
    // Median-cut: divide el espacio de color en cajas y parte la caja con
    // mas pixeles por su canal mas largo.
    let boxes: ColorCount[][] = [colors];
    while (boxes.length < maxColors) {
      let target = -1;
      let targetScore = -1;
      for (let i = 0; i < boxes.length; i++) {
        if (boxes[i].length < 2) continue;
        let minR = 255, maxR = 0, minG = 255, maxG = 0, minB = 255, maxB = 0, population = 0;
        for (const color of boxes[i]) {
          if (color.r < minR) minR = color.r;
          if (color.r > maxR) maxR = color.r;
          if (color.g < minG) minG = color.g;
          if (color.g > maxG) maxG = color.g;
          if (color.b < minB) minB = color.b;
          if (color.b > maxB) maxB = color.b;
          population += color.count;
        }
        const range = Math.max(maxR - minR, maxG - minG, maxB - minB);
        const score = range * population;
        if (score > targetScore) {
          targetScore = score;
          target = i;
        }
      }
      if (target < 0) break;

      const box = boxes[target];
      let minR = 255, maxR = 0, minG = 255, maxG = 0, minB = 255, maxB = 0;
      for (const color of box) {
        if (color.r < minR) minR = color.r;
        if (color.r > maxR) maxR = color.r;
        if (color.g < minG) minG = color.g;
        if (color.g > maxG) maxG = color.g;
        if (color.b < minB) minB = color.b;
        if (color.b > maxB) maxB = color.b;
      }
      const rangeR = maxR - minR;
      const rangeG = maxG - minG;
      const rangeB = maxB - minB;
      const channel = rangeR >= rangeG && rangeR >= rangeB ? 'r' : rangeG >= rangeB ? 'g' : 'b';

      const sorted = box.slice().sort((a, b) => a[channel] - b[channel]);
      const half = sorted.reduce((sum, color) => sum + color.count, 0) / 2;
      let accumulated = 0;
      let split = 0;
      for (let i = 0; i < sorted.length; i++) {
        accumulated += sorted[i].count;
        if (accumulated >= half) {
          split = i + 1;
          break;
        }
      }
      if (split <= 0 || split >= sorted.length) split = Math.floor(sorted.length / 2);

      boxes.splice(target, 1, sorted.slice(0, split), sorted.slice(split));
    }

    palette = boxes.map((box) => {
      let r = 0, g = 0, b = 0, count = 0;
      for (const color of box) {
        r += color.r * color.count;
        g += color.g * color.count;
        b += color.b * color.count;
        count += color.count;
      }
      return {
        r: Math.round(r / count),
        g: Math.round(g / count),
        b: Math.round(b / count),
        count,
      };
    });
  }

  const paletteBytes = new Uint8Array(palette.length * 3);
  for (let i = 0; i < palette.length; i++) {
    paletteBytes[i * 3] = palette[i].r;
    paletteBytes[i * 3 + 1] = palette[i].g;
    paletteBytes[i * 3 + 2] = palette[i].b;
  }

  const cache = new Map<number, number>();
  const indices = new Uint8Array(pixelCount);
  for (let i = 0; i < pixelCount; i++) {
    const r = rgb[i * 3];
    const g = rgb[i * 3 + 1];
    const b = rgb[i * 3 + 2];
    const key = (r << 16) | (g << 8) | b;
    let index = cache.get(key);
    if (index === undefined) {
      index = nearestPaletteIndex(r, g, b, palette);
      cache.set(key, index);
    }
    indices[i] = index;
  }

  return { palette: paletteBytes, indices, colorCount: palette.length };
}
