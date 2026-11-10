// Power of Chaos — encoder PNG minimo (TypeScript puro, sin dependencias).
//
// Soporta tres variantes:
//   - truecolor RGB   (color type 2)  — fondos grandes, arte con degradados
//   - indexed + paleta (color type 3)  — arte de cartas (2003, cel-shading)
//   - truecolor + alfa(color type 6)  — sprites con fondo negro transparencia
//
// Usa node:zlib para Deflate y aplica filtro adaptativo por fila (heuristica
// estandar de PNG: se elige el filtro que minimiza la suma de valores
// absolutos). Implementacion TypeScript pura: sin WASM, sin binarios externos.
import { deflateSync } from 'node:zlib';

const SIGNATURE = new Uint8Array([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]);

const CRC_TABLE = (() => {
  const table = new Uint32Array(256);
  for (let n = 0; n < 256; n++) {
    let c = n;
    for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1;
    table[n] = c >>> 0;
  }
  return table;
})();

function crc32(bytes: Uint8Array): number {
  let c = 0xffffffff;
  for (let i = 0; i < bytes.length; i++) c = CRC_TABLE[(c ^ bytes[i]) & 0xff] ^ (c >>> 8);
  return (c ^ 0xffffffff) >>> 0;
}

export function concatBytes(parts: Uint8Array[]): Uint8Array {
  let total = 0;
  for (const part of parts) total += part.length;
  const out = new Uint8Array(total);
  let offset = 0;
  for (const part of parts) {
    out.set(part, offset);
    offset += part.length;
  }
  return out;
}

function chunk(type: string, data: Uint8Array): Uint8Array {
  const body = new Uint8Array(4 + data.length);
  for (let i = 0; i < 4; i++) body[i] = type.charCodeAt(i);
  body.set(data, 4);
  const out = new Uint8Array(12 + data.length);
  const view = new DataView(out.buffer);
  view.setUint32(0, data.length, false);
  out.set(body, 4);
  view.setUint32(8 + data.length, crc32(body), false);
  return out;
}

function ihdr(width: number, height: number, colorType: number): Uint8Array {
  const out = new Uint8Array(13);
  const view = new DataView(out.buffer);
  view.setUint32(0, width, false);
  view.setUint32(4, height, false);
  out[8] = 8; // profundidad de bits
  out[9] = colorType;
  out[10] = 0; // compresion Deflate
  out[11] = 0; // filtro adaptativo
  out[12] = 0; // sin entrelazado
  return out;
}

function paeth(a: number, b: number, c: number): number {
  const p = a + b - c;
  const pa = Math.abs(p - a);
  const pb = Math.abs(p - b);
  const pc = Math.abs(p - c);
  if (pa <= pb && pa <= pc) return a;
  if (pb <= pc) return b;
  return c;
}

/** Aplica el filtro adaptativo por fila y devuelve el flujo scanline de PNG. */
function filterScanlines(data: Uint8Array, width: number, height: number, bytesPerPixel: number): Uint8Array {
  const stride = width * bytesPerPixel;
  const out = new Uint8Array((stride + 1) * height);
  const candidates = [
    new Uint8Array(stride),
    new Uint8Array(stride),
    new Uint8Array(stride),
    new Uint8Array(stride),
    new Uint8Array(stride),
  ];

  for (let y = 0; y < height; y++) {
    const rowStart = y * stride;
    const prevStart = rowStart - stride;
    let best = 0;
    let bestScore = Infinity;

    for (let filter = 0; filter < 5; filter++) {
      const buf = candidates[filter];
      let score = 0;
      for (let i = 0; i < stride; i++) {
        const x = data[rowStart + i];
        const a = i >= bytesPerPixel ? data[rowStart + i - bytesPerPixel] : 0;
        const b = y > 0 ? data[prevStart + i] : 0;
        const c = y > 0 && i >= bytesPerPixel ? data[prevStart + i - bytesPerPixel] : 0;
        let value: number;
        switch (filter) {
          case 0: value = x; break;
          case 1: value = x - a; break;
          case 2: value = x - b; break;
          case 3: value = x - ((a + b) >> 1); break;
          default: value = x - paeth(a, b, c); break;
        }
        value &= 0xff;
        buf[i] = value;
        score += value < 128 ? value : 256 - value;
      }
      if (score < bestScore) {
        bestScore = score;
        best = filter;
      }
    }

    out[y * (stride + 1)] = best;
    out.set(candidates[best], y * (stride + 1) + 1);
  }

  return out;
}

/** PNG truecolor RGB (8 bits por canal). */
export function encodePngRgb(width: number, height: number, rgb: Uint8Array): Uint8Array {
  const raw = filterScanlines(rgb, width, height, 3);
  return concatBytes([
    SIGNATURE,
    chunk('IHDR', ihdr(width, height, 2)),
    chunk('IDAT', deflateSync(raw, { level: 9 })),
    chunk('IEND', new Uint8Array(0)),
  ]);
}

/**
 * PNG indexado (color type 3). `palette` son 3 bytes por color y `indices`
 * un byte por pixel. `paletteAlpha` (opcional) añade el chunk tRNS: un byte
 * de alfa por color (255 = opaco, 0 = transparente).
 */
export function encodePngIndexed(
  width: number,
  height: number,
  palette: Uint8Array,
  indices: Uint8Array,
  paletteAlpha?: Uint8Array,
): Uint8Array {
  const parts: Uint8Array[] = [
    SIGNATURE,
    chunk('IHDR', ihdr(width, height, 3)),
    chunk('PLTE', palette),
  ];
  if (paletteAlpha) parts.push(chunk('tRNS', paletteAlpha));
  const raw = filterScanlines(indices, width, height, 1);
  parts.push(chunk('IDAT', deflateSync(raw, { level: 9 })));
  parts.push(chunk('IEND', new Uint8Array(0)));
  return concatBytes(parts);
}

/** PNG truecolor con canal alfa (color type 6). */
export function encodePngRgba(width: number, height: number, rgba: Uint8Array): Uint8Array {
  const raw = filterScanlines(rgba, width, height, 4);
  return concatBytes([
    SIGNATURE,
    chunk('IHDR', ihdr(width, height, 6)),
    chunk('IDAT', deflateSync(raw, { level: 9 })),
    chunk('IEND', new Uint8Array(0)),
  ]);
}
