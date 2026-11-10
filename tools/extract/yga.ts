// Decodificador .yga (Yu-Gi-Oh Graphic Acronym) — TypeScript puro.
// Mapeado desde derplayer/YuGiOh-PoC-ModTools y el extractor Python del
// port Android (pocextract/yga.py).
//
//   cabecera 24 bytes: magic "yga\0", int32 LE width@4, height@8,
//   mode@0xC (0 = raw), uncompressedSize@0x10, compressedSize@0x14.
//   payload desde 0x18: pixels BGRA 32bpp row-major sin padding.
import { lzssDecompress } from './archive.ts';

export interface YgaImage {
  width: number;
  height: number;
  /** Píxeles BGRA de 4 bytes por pixel. */
  bgra: Uint8Array;
}

export function decodeYga(data: Uint8Array): YgaImage {
  if (data.length < 24) throw new Error(`cabecera YGA truncada: ${data.length} bytes`);
  if (data[0] !== 0x79 || data[1] !== 0x67 || data[2] !== 0x61 || data[3] !== 0) {
    throw new Error('no es una imagen YGA');
  }
  const view = new DataView(data.buffer, data.byteOffset, data.byteLength);
  const width = view.getInt32(4, true);
  const height = view.getInt32(8, true);
  const mode = view.getInt32(12, true);
  const uncompressed = view.getInt32(16, true);
  if (width <= 0 || height <= 0) throw new Error(`dimensiones YGA inválidas ${width}x${height}`);
  const expected = width * height * 4;
  if (uncompressed !== expected) {
    throw new Error(`uncompressedSize ${uncompressed} != width*height*4 (${expected})`);
  }
  const payload = data.subarray(24);
  let bgra: Uint8Array;
  if (mode === 0) {
    if (payload.length < expected) throw new Error(`payload YGA corto: ${payload.length} < ${expected}`);
    bgra = payload.subarray(0, expected);
  } else if (mode === 1) {
    bgra = lzssDecompress(payload, uncompressed);
  } else {
    throw new Error(`modo YGA desconocido ${mode}`);
  }
  return { width, height, bgra };
}

/** Convierte BGRA a RGBA (para encodePngRgba). */
export function bgraToRgba(bgra: Uint8Array): Uint8Array {
  const rgba = new Uint8Array(bgra.length);
  for (let i = 0; i < bgra.length; i += 4) {
    rgba[i] = bgra[i + 2];
    rgba[i + 1] = bgra[i + 1];
    rgba[i + 2] = bgra[i];
    rgba[i + 3] = bgra[i + 3];
  }
  return rgba;
}
