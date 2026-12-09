// The original's own deck-limit list, read from Yugi_Pc.exe (file offset
// 0x1AA77C: 41 pairs of u16 card id, u16 copies). Mirrors Android
// deck/CardLimits.kt byte-for-byte so both ports enforce the same limits.
// Cards absent from the list keep the general cap (MAX_COPIES = 3).
// Yugi tutorial 4 (dlg_textspa ids 0x10a4-0x10aa) teaches exactly these
// three categories: limited (1), semi-limited (2), unlimited (3).

export const ONE_COPY: ReadonlySet<number> = new Set([
  20, 17, 19, 16, 18, 1010, 968, 1027, 335, 336, 1008, 1056, 1071, 1070, 1081, 1077,
  1068, 1106, 1065, 347, 1221, 573, 1154, 751, 1150, 1160, 1095, 1314, 47, 1061, 671,
  1214, 939, 1450, 1449, 474,
]);

export const TWO_COPIES: ReadonlySet<number> = new Set([1157, 1147, 1163, 590]);

// --- Reglas completas del editor original (reference native_card_limits.gd, de
// Y53fd30 / Ka542400 / Jo5be190): además de la tabla, hay cartas PROHIBIDAS,
// un override por flags nativos y reglas propias de Joey.

/** Prohibidas en el mazo (0 copias). */
export const FORBIDDEN: ReadonlySet<number> = new Set([1902, 1903, 1910, 1911, 1912, 1920, 1921, 1922, 1923]);

/** Prohibidas para Joey: con el byte nativo +0x10ee distinto de 0 quedan en 0; si no, 1. */
export const JOEY_FORBIDDEN: ReadonlySet<number> = new Set([1106, 1071, 1081, 1027, 336, 671, 1154]);

/** Limitadas a 1 en el mazo de Joey. */
export const JOEY_LIMITED: ReadonlySet<number> = new Set([
  474, 47, 573, 751, 20, 17, 19, 16, 18, 1070, 1061, 1077, 1068, 1010, 1008, 1449,
  1221, 968, 1065, 1160, 347, 335, 1450, 1056, 1150, 939, 1214, 1095,
]);

/** Datos nativos que el original lee del system.dat del usuario. */
export interface NativeLimitFlags {
  /** Bit 0 fuerza el tope general (3) sobre la tabla. */
  limitFlags?: number;
  /** Byte +0x10ee del bloque de Joey (ausente = bloque no disponible). */
  joeyBlockByte?: number;
}

/**
 * Copias máximas por juego, igual que el editor del original. `game` es la
 * clave del pack ('yugi' | 'kaiba' | 'joey').
 */
export function maxCopiesForGame(game: string, id: number, native: NativeLimitFlags = {}): number {
  if (game === 'joey') {
    if (JOEY_FORBIDDEN.has(id)) return (native.joeyBlockByte ?? 0) !== 0 ? 0 : 1;
    if (JOEY_LIMITED.has(id)) return 1;
    return id === 1163 || id === 590 || id === 1157 ? 2 : 3;
  }
  if (FORBIDDEN.has(id)) return 0;
  if ((native.limitFlags ?? 0) & 1) return 3;
  if (ONE_COPY.has(id)) return 1;
  return TWO_COPIES.has(id) ? 2 : 3;
}

/** Copies of `id` a deck may hold (1 / 2 / the general 3). */
export function maxCopies(id: number, general = 3): number {
  if (ONE_COPY.has(id)) return 1;
  if (TWO_COPIES.has(id)) return 2;
  return general;
}
