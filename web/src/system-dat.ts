/**
 * system.dat del original (carpeta "Yu-Gi-Oh! Power of Chaos Common"), común a
 * Yugi, Kaiba y Joey. Port de `system_dat.gd` del reference (rutinas 0x4628e0 /
 * 0x4627c0 de Yugi):
 *
 *   4 bytes de suma por carriles (0x42d510) + 562 grupos de 9 bytes; cada grupo
 *   guarda 8 valores de 9 bits, cada uno b^5 mod 299 de un byte (se descifra con
 *   ^53 mod 299). Lo descifrado: 8 bytes de cabecera (byte 0 = 1) y el bloque de
 *   0x1188 bytes que el juego copia a 0xa10120 (validado por 0x53fc40: 0xfba5
 *   en +0x1182 y suma en +0x1184).
 */

export const FILE_SIZE = 5062;
export const PLAIN_SIZE = 0x1190;
export const BLOCK_SIZE = 0x1188;
export const CARD_SLOTS = 0x45b;
export const SUM_BASE = [0x7d, 0x13, 0x8a, 0xbb] as const;

const u16 = (b: Uint8Array, at: number): number => b[at] | (b[at + 1] << 8);
const u32 = (b: Uint8Array, at: number): number =>
  (b[at] | (b[at + 1] << 8) | (b[at + 2] << 16) | (b[at + 3] << 24)) >>> 0;
const setU16 = (b: Uint8Array, at: number, value: number): void => {
  b[at] = value & 0xff;
  b[at + 1] = (value >> 8) & 0xff;
};
const setU32 = (b: Uint8Array, at: number, value: number): void => {
  for (let i = 0; i < 4; i++) b[at + i] = (value >>> (i * 8)) & 0xff;
};

export function powMod(base: number, exponent: number, modulus: number): number {
  let result = 1;
  base %= modulus;
  while (exponent > 0) {
    if (exponent & 1) result = (result * base) % modulus;
    base = (base * base) % modulus;
    exponent >>= 1;
  }
  return result;
}

function decodePlain(raw: Uint8Array): Uint8Array | null {
  if (raw.length !== FILE_SIZE) return null;
  for (let j = 0; j < 4; j++) {
    let total: number = SUM_BASE[j];
    for (let i = 4 + j; i < PLAIN_SIZE; i += 4) total += raw[i];
    if (raw[j] !== ((-total) & 0xff)) return null;
  }
  const plain = new Uint8Array(PLAIN_SIZE);
  for (let i = 0; i < PLAIN_SIZE; i++) {
    const bit = 32 + i * 9;
    const at = bit >> 3;
    const v = (raw[at] | (raw[at + 1] << 8)) >> (bit & 7);
    plain[i] = powMod(v & 0x1ff, 53, 299);
  }
  if (plain[0] !== 1) return null;
  const block = plain.slice(8);
  return blockValid(block) ? plain : null;
}

/** system.dat -> bloque de 0x1188 bytes, o vacío si el archivo no es válido. */
export function decode(raw: Uint8Array): Uint8Array {
  const plain = decodePlain(raw);
  return plain ? plain.slice(8) : new Uint8Array();
}

export function header(raw: Uint8Array): Uint8Array {
  const plain = decodePlain(raw);
  return plain ? plain.slice(0, 8) : new Uint8Array();
}

/** 4627c0/442820/42d5e0: cabecera, potencia modular, grupos de nueve bits y suma exterior. */
export function encode(block: Uint8Array, head: Uint8Array): Uint8Array {
  if (!blockValid(block) || head.length !== 8 || head[0] !== 1) return new Uint8Array();
  const plain = new Uint8Array(PLAIN_SIZE);
  plain.set(head, 0);
  plain.set(block, 8);
  const raw = new Uint8Array(FILE_SIZE);
  for (let i = 0; i < PLAIN_SIZE; i++) {
    const value = powMod(plain[i], 5, 299);
    const bit = 32 + i * 9;
    const at = bit >> 3;
    const shifted = value << (bit & 7);
    raw[at] |= shifted & 0xff;
    raw[at + 1] |= (shifted >> 8) & 0xff;
  }
  for (let j = 0; j < 4; j++) {
    let total: number = SUM_BASE[j];
    for (let i = 4 + j; i < PLAIN_SIZE; i += 4) total += raw[i];
    raw[j] = (-total) & 0xff;
  }
  return raw;
}

export function seal(block: Uint8Array): void {
  setU16(block, 0x1182, 0xfba5);
  let total = 0;
  for (let i = 0; i < 0x8c2; i++) total += u16(block, i * 2);
  setU16(block, 0x1184, (-total) & 0xffff);
}

export function blockValid(block: Uint8Array): boolean {
  if (block.length !== BLOCK_SIZE || u16(block, 0x1182) !== 0xfba5) return false;
  let total = 0;
  for (let i = 0; i < 0x8c2; i++) total += u16(block, i * 2);
  return u16(block, 0x1184) === ((-total) & 0xffff);
}

/** Entrada de una carta en el bloque (índice nativo 1..0x45a). */
export interface CardEntry {
  copies: number;
  seen: boolean;
  main: number;
  side: number;
  fusion: number;
}

export interface SystemFields {
  /** Índice nativo de carta -> entrada (el caller mapea índice -> id del port). */
  cards: Map<number, CardEntry>;
  totalCards: number;
  volume: number;
  display: number;
  limitFlags: number;
  record: { wins: number; losses: number; draws: number };
  yugi: { streakLast: number; streak: number };
  joey: {
    streakLast: number; streak: number; started: boolean;
    level: number; shownLevel: number; cardSetFull: boolean; limited: boolean;
  };
}

/** Proyecta los campos conocidos del bloque con los mismos offsets que el original. */
export function readFields(block: Uint8Array): SystemFields {
  const cards = new Map<number, CardEntry>();
  for (let index = 1; index < CARD_SLOTS; index++) {
    const entry = u16(block, 0xc + index * 2);
    cards.set(index, {
      copies: entry & 0xff,
      seen: (entry & 0x4000) !== 0,
      main: (entry >> 8) & 3,
      side: (entry >> 10) & 3,
      fusion: (entry >> 12) & 3,
    });
  }
  const record = u32(block, 0x10f8);
  return {
    cards,
    totalCards: u16(block, 0xa),
    volume: Math.min(15, u16(block, 6) >> 4),
    display: u16(block, 8),
    limitFlags: u16(block, 0x1178),
    record: { wins: record & 0x7ff, losses: (record >> 11) & 0x7ff, draws: record >> 22 },
    yugi: { streakLast: block[0x10f5], streak: block[0x10f6] },
    joey: {
      streakLast: block[0x10ef], streak: block[0x10f0], started: block[0x10f1] !== 0,
      level: block[0x10f3], shownLevel: block[0x10f2],
      cardSetFull: block[0x10f4] !== 0, limited: block[0x10ee] !== 0,
    },
  };
}

/** Escribe un campo de estadísticas de duelo (la ranura común de 0x10f8). */
export function writeRecord(block: Uint8Array, wins: number, losses: number, draws: number): void {
  setU32(block, 0x10f8, (wins & 0x7ff) | ((losses & 0x7ff) << 11) | ((draws & 0x3ff) << 22));
}
