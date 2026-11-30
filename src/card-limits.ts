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

/** Copies of `id` a deck may hold (1 / 2 / the general 3). */
export function maxCopies(id: number, general = 3): number {
  if (ONE_COPY.has(id)) return 1;
  if (TWO_COPIES.has(id)) return 2;
  return general;
}
