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
