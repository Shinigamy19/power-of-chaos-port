// Selector de tributos de invocación ritual (Android RitualPickPresenter,
// Duel::activate_hand_spell). Los tributos pueden venir del campo o de la
// mano; el choice del motor es 1 + máscara de bits (z = zona campo, 5+i = mano).
// Módulo puro, sin DOM.

export interface RitualCandidate {
  field: boolean;
  index: number;
  level: number;
  name: string;
}

export type RitualKey = [boolean, number];

export const ritualPickKey = (c: RitualCandidate): RitualKey => [c.field, c.index];

const bit = (c: RitualCandidate): number => 1 << (c.field ? c.index : 5 + c.index);

/** `choice` que espera el motor: 1 + OR de los bits de los elegidos. */
export function ritualPickChoice(picked: RitualCandidate[]): number {
  return 1 + picked.reduce((mask, c) => mask | bit(c), 0);
}

/** Suma de niveles de los tributos elegidos (para mostrar el progreso). */
export function ritualPickTotal(
  candidates: RitualCandidate[], picked: RitualKey[],
): number {
  return candidates
    .filter((c) => picked.some(([f, i]) => f === c.field && i === c.index))
    .reduce((sum, c) => sum + c.level, 0);
}
