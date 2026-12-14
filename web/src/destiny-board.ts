// Regla de Junta de Destiny / Mensajes de Espíritu, decodificada de
// Yugi_Pc.exe por REA (FUN_0053d6c0 = victoria, FUN_0054e250 = limpieza) y
// confirmada por el texto de las cartas. Módulo puro: sin motor ni DOM.

export const DESTINY_BOARD_ID = 1528;
/** Orden I, N, A, L del mensaje que se coloca cada fin de turno rival. */
export const SPIRIT_MESSAGES = [1541, 1542, 1543, 1544] as const;

const DESTINY_IDS = new Set<number>([DESTINY_BOARD_ID, ...SPIRIT_MESSAGES]);

/** ¿Es una carta del conjunto Junta + Mensajes? */
export function isDestinyId(id: number): boolean {
  return DESTINY_IDS.has(id);
}

/** FUN_0053d6c0: Junta en campo + los cuatro mensajes ⇒ victoria. */
export function hasDestinyWin(cardIds: number[]): boolean {
  if (!cardIds.includes(DESTINY_BOARD_ID)) return false;
  return SPIRIT_MESSAGES.every((id) => cardIds.includes(id));
}

/**
 * Siguiente mensaje a colocar (I→N→A→L), o null si no hay Junta o ya están
 * los cuatro. El orden de zonas no importa: se elige el primer id ausente.
 */
export function nextSpiritMessage(cardIds: number[]): number | null {
  if (!cardIds.includes(DESTINY_BOARD_ID)) return null;
  for (const id of SPIRIT_MESSAGES) {
    if (!cardIds.includes(id)) return id;
  }
  return null;
}

/** FUN_0054e250: zonas de las demás cartas de Destiny al salir una del campo. */
export function otherDestinyZones(cardIds: number[], leftZone: number): number[] {
  return cardIds.flatMap((id, zone) => (zone !== leftZone && DESTINY_IDS.has(id) ? [zone] : []));
}
