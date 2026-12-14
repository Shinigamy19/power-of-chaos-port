// Selector de resurrección de Monster Reborn (Android RevivePresenter,
// Duel::activate_hand_spell). El original pregunta primero qué monstruo de
// cualquiera de los dos cementerios revivir y luego su posición. El choice del
// motor es: 1 + (índice << 2) + (lado << 1) + defensa, con lado 0 = propio,
// 1 = rival; defensa 1 = posición de defensa.
// Módulo puro, sin DOM.

export interface ReviveTarget {
  index: number;
  side: number; // 0 = cementerio propio, 1 = cementerio rival
  id: number;
  name: string;
}

/** Code del motor para un objetivo + posición (RevivePresenter.code). */
export function reviveCode(index: number, side: number, defense: boolean): number {
  return 1 + (index << 2) + (side << 1) + (defense ? 1 : 0);
}

/** Decodifica un choice del motor a {index, side, defense}, o null si choice=0. */
export function decodeReviveChoice(choice: number): { index: number; side: number; defense: boolean } | null {
  if (choice === 0) return null;
  const code = choice - 1;
  return { index: code >> 2, side: (code & 2) >> 1, defense: (code & 1) !== 0 };
}

// T11/S13 (REA, Yugi_Pc.exe): Monster Reborn's chooser is NOT a bespoke
// viewer. It uses the SAME generic list-viewer constructor FUN_0042e820,
// vtable 0x59b0f8 and draw FUN_0042e2c0 as the graveyard. The script
// `duel/list/selectlist1.txt` (side 0) / `selectlist2.txt` (side 1) loads
// `list_select0.yga` / `list_select1.yga` (web PNGs 421x170) plus
// `list_scroll.txt` (scroll_bar / scroll_box). Its numeric params 89, 81 and
// 141 and the frame's exact pixel origin are UNDECODED: the origin below is an
// INFERENCE from the decoded center (525,300) and the 421x170 frame size
// (525 - 421/2 = 314.5 -> 315; 300 - 170/2 = 215).
//
// INFERENCE (not proven): side 0 = own graveyard -> list_select0, side 1 =
// rival -> list_select1, matching the engine's `side` bit in reviveCode.
// Display modes 2/3 (Monster Reborn is effect-driven) additionally draw card
// NAMES via FUN_00460730; the port draws them under each thumbnail.
export const REVIVE_LIST = {
  frame: { x: 315, y: 215, w: 421, h: 170 },
  thumb: { x0: 397, y: 300, pitch: 64, w: 40, h: 58 },
  perPage: 5,
} as const;

/** Last legal first-visible row: the decoded scroll clamp is count-5. */
export function reviveMaxScroll(count: number): number {
  return Math.max(0, count - REVIVE_LIST.perPage);
}

/** Clamps a requested scroll into the legal [0, count-5] range. */
export function revivePageStart(scroll: number, count: number): number {
  return Math.max(0, Math.min(scroll, reviveMaxScroll(count)));
}

/** Decoded 64px thumbnail grid: x = 397 + 64*i, y = 300. */
export function reviveThumbX(i: number): number {
  return REVIVE_LIST.thumb.x0 + REVIVE_LIST.thumb.pitch * i;
}
