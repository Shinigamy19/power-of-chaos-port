// Decodificador BMP minimo para los assets del Power of Chaos.
// Los BMP del juego son 24 bpp, uncompressed, filas bottom-up alineadas a 4 bytes.
export interface Bitmap {
  width: number;
  height: number;
  /** RGB de 3 bytes por pixel, fila de arriba hacia abajo. */
  rgb: Uint8Array;
}

export function decodeBmp(bytes: Uint8Array): Bitmap {
  if (bytes[0] !== 0x42 || bytes[1] !== 0x4d) throw new Error('no es un BMP');
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
  const dataOffset = view.getUint32(10, true);
  const width = view.getInt32(18, true);
  const rawHeight = view.getInt32(22, true);
  const bpp = view.getUint16(28, true);
  const compression = view.getUint32(30, true);
  if (bpp !== 24 && bpp !== 8 && bpp !== 4) throw new Error(`BMP ${bpp} bpp no soportado (solo 24/8/4)`);
  if (compression !== 0) throw new Error(`BMP comprimido (${compression}) no soportado`);
  const height = Math.abs(rawHeight);
  const rgb = new Uint8Array(width * height * 3);
  if (bpp === 24) {
    const stride = Math.ceil((width * 3) / 4) * 4;
    for (let y = 0; y < height; y++) {
      const srcRow = rawHeight > 0 ? height - 1 - y : y;
      let src = dataOffset + srcRow * stride;
      let dst = y * width * 3;
      for (let x = 0; x < width; x++) {
        const b = bytes[src];
        const g = bytes[src + 1];
        const r = bytes[src + 2];
        rgb[dst] = r;
        rgb[dst + 1] = g;
        rgb[dst + 2] = b;
        src += 3;
        dst += 3;
      }
    }
    return { width, height, rgb };
  }
  // Indexado 8/4 bpp: paleta BGRA de 4 bytes tras la cabecera (14 + headerSize).
  const headerSize = view.getUint32(14, true);
  const colorsUsed = view.getUint32(46, true);
  const paletteCount = colorsUsed !== 0 ? colorsUsed : Math.pow(2, bpp);
  const paletteOffset = 14 + headerSize;
  const bytesPerPixel = bpp / 8;
  const stride = Math.ceil((width * bytesPerPixel) / 4) * 4;
  for (let y = 0; y < height; y++) {
    const srcRow = rawHeight > 0 ? height - 1 - y : y;
    const rowStart = dataOffset + srcRow * stride;
    let dst = y * width * 3;
    for (let x = 0; x < width; x++) {
      let index: number;
      if (bpp === 8) {
        index = bytes[rowStart + x];
      } else {
        const byte = bytes[rowStart + Math.floor(x / 2)];
        index = x % 2 === 0 ? (byte >> 4) & 0xf : byte & 0xf;
      }
      if (index >= paletteCount) index = 0;
      const p = paletteOffset + index * 4;
      rgb[dst] = bytes[p + 2];
      rgb[dst + 1] = bytes[p + 1];
      rgb[dst + 2] = bytes[p];
      dst += 3;
    }
  }
  return { width, height, rgb };
}

/** Escala por caja (nearest neighbour) a un tamano destino exacto. */
export function scaleBitmap(src: Bitmap, targetWidth: number, targetHeight: number): Bitmap {
  if (src.width === targetWidth && src.height === targetHeight) return src;
  const rgb = new Uint8Array(targetWidth * targetHeight * 3);
  for (let y = 0; y < targetHeight; y++) {
    const sy = Math.min(src.height - 1, Math.floor((y * src.height) / targetHeight));
    for (let x = 0; x < targetWidth; x++) {
      const sx = Math.min(src.width - 1, Math.floor((x * src.width) / targetWidth));
      const s = (sy * src.width + sx) * 3;
      const d = (y * targetWidth + x) * 3;
      rgb[d] = src.rgb[s];
      rgb[d + 1] = src.rgb[s + 1];
      rgb[d + 2] = src.rgb[s + 2];
    }
  }
  return { width: targetWidth, height: targetHeight, rgb };
}

/** Recorta una region rectangular del bitmap. */
export function cropBitmap(src: Bitmap, x: number, y: number, width: number, height: number): Bitmap {
  const rgb = new Uint8Array(width * height * 3);
  for (let row = 0; row < height; row++) {
    for (let col = 0; col < width; col++) {
      const s = ((y + row) * src.width + (x + col)) * 3;
      const d = (row * width + col) * 3;
      rgb[d] = src.rgb[s];
      rgb[d + 1] = src.rgb[s + 1];
      rgb[d + 2] = src.rgb[s + 2];
    }
  }
  return { width, height, rgb };
}
