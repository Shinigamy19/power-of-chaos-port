// Power of Chaos — lector de archivos KCEJYUGI (Data.dat / Voice.dat).
// Formato mapeado desde la comunidad (ZenHAX/aluigi, derplayer/YuGiOh-PoC-ModTools,
// bitemydusto/YGO-PoC-Toolset) y verificado contra los 3 juegos instalados.
//
//   header: magic "KCEJYUGI" (8 bytes) + uint32 LE con la cantidad de entradas
//   índice: N entradas de 268 bytes = nombre de 256 bytes (nibbles intercambiados
//           por byte, ASCII/Shift_JIS) + uint32 LE offset + tamaño sin comprimir
//           + tamaño comprimido
//   datos: bytes planos, o un flujo LZSS cuando uncompressed != compressed;
//          los payloads que empiezan con "YPK1" reciben el swap de nibbles +
//          XOR 0xCC despues de descomprimir.
//
// Implementacion TypeScript pura (sin WASM, sin dependencias).
import { readFileSync } from 'node:fs';

export const MAGIC = 'KCEJYUGI';
export const ENTRY_SIZE = 268;
export const NAME_SIZE = 256;
export const YPK1_MAGIC = 'YPK1';
export const YPK1_XOR = 0xcc;

export interface ArchiveEntry {
  name: string;
  offset: number;
  uncompressedSize: number;
  compressedSize: number;
}

export function nibbleSwap(bytes: Uint8Array): Uint8Array {
  const out = new Uint8Array(bytes.length);
  for (let i = 0; i < bytes.length; i++) {
    out[i] = ((bytes[i] << 4) | (bytes[i] >> 4)) & 0xff;
  }
  return out;
}

/** Okumura-style LZSS: ventana de 4096 bytes, flags LSB-first. */
export function lzssDecompress(data: Uint8Array, outSize: number): Uint8Array {
  const WINDOW = 4096;
  const START_CURSOR = 0xfee;
  const MIN_MATCH = 3;
  const window = new Uint8Array(WINDOW);
  const out = new Uint8Array(outSize);
  let cursor = START_CURSOR;
  let written = 0;
  let pos = 0;

  while (written < outSize) {
    if (pos >= data.length) throw new Error(`lzss truncado: faltan ${outSize - written} bytes`);
    const flags = data[pos++];
    for (let bit = 0; bit < 8 && written < outSize; bit++) {
      if ((flags >> bit) & 1) {
        if (pos >= data.length) throw new Error('lzss truncado en literal');
        const byte = data[pos++];
        out[written++] = byte;
        window[cursor] = byte;
        cursor = (cursor + 1) & (WINDOW - 1);
      } else {
        if (pos + 2 > data.length) throw new Error('lzss truncado en back-reference');
        const b1 = data[pos++];
        const b2 = data[pos++];
        const offset = b1 | ((b2 & 0xf0) << 4);
        const length = (b2 & 0x0f) + MIN_MATCH;
        for (let i = 0; i < length; i++) {
          const value = window[(offset + i) & (WINDOW - 1)];
          out[written++] = value;
          window[cursor] = value;
          cursor = (cursor + 1) & (WINDOW - 1);
        }
      }
    }
  }
  return out;
}

export function parseIndex(raw: Uint8Array): ArchiveEntry[] {
  const magic = String.fromCharCode(...raw.subarray(0, 8));
  if (magic !== MAGIC) throw new Error(`no es un archivo KCEJYUGI: magic=${JSON.stringify(magic)}`);
  const count = readU32(raw, 8);
  const entries: ArchiveEntry[] = [];
  for (let i = 0; i < count; i++) {
    const start = 12 + i * ENTRY_SIZE;
    const nameBytes = nibbleSwap(raw.subarray(start, start + NAME_SIZE));
    const zero = nameBytes.indexOf(0);
    const name = decodeName(nameBytes.subarray(0, zero < 0 ? NAME_SIZE : zero));
    entries.push({
      name,
      offset: readU32(raw, start + NAME_SIZE),
      uncompressedSize: readU32(raw, start + NAME_SIZE + 4),
      compressedSize: readU32(raw, start + NAME_SIZE + 8),
    });
  }
  return entries;
}

/** Los nombres de archivo del juego son ASCII en las 3 instalaciones. */
function decodeName(bytes: Uint8Array): string {
  let out = '';
  for (const b of bytes) out += String.fromCharCode(b);
  return out;
}

function readU32(bytes: Uint8Array, offset: number): number {
  return (
    bytes[offset] |
    (bytes[offset + 1] << 8) |
    (bytes[offset + 2] << 16) |
    (bytes[offset + 3] << 24)
  ) >>> 0;
}

export function decodeEntry(raw: Uint8Array, entry: ArchiveEntry): Uint8Array {
  const span = Math.max(entry.uncompressedSize, entry.compressedSize);
  let blob = raw.subarray(entry.offset, entry.offset + span);
  if (entry.uncompressedSize !== entry.compressedSize) {
    blob = lzssDecompress(blob, entry.uncompressedSize);
  } else {
    blob = blob.subarray(0, entry.uncompressedSize);
  }
  if (blob.length >= 4 && String.fromCharCode(...blob.subarray(0, 4)) === YPK1_MAGIC) {
    const body = nibbleSwap(blob.subarray(4));
    for (let i = 0; i < body.length; i++) body[i] ^= YPK1_XOR;
    return body;
  }
  return blob;
}

export class Archive {
  readonly entries: ArchiveEntry[];
  private readonly index: Map<string, ArchiveEntry>;

  private readonly raw: Uint8Array;

  constructor(raw: Uint8Array) {
    this.raw = raw;
    this.entries = parseIndex(raw);
    this.index = new Map();
    for (const entry of this.entries) {
      this.index.set(entry.name.toLowerCase(), entry);
    }
  }

  static fromFile(path: string): Archive {
    return new Archive(new Uint8Array(readFileSync(path)));
  }

  has(name: string): boolean {
    return this.index.has(name.toLowerCase());
  }

  read(name: string): Uint8Array {
    const entry = this.index.get(name.toLowerCase());
    if (!entry) throw new Error(`entrada no encontrada: ${name}`);
    return decodeEntry(this.raw, entry);
  }

  names(): string[] {
    return this.entries.map((e) => e.name);
  }

  /** Nombres que empiezan por el prefijo dado (sin distinguir mayusculas). */
  find(prefix: string): string[] {
    const p = prefix.toLowerCase();
    return this.entries.filter((e) => e.name.toLowerCase().startsWith(p)).map((e) => e.name);
  }
}
