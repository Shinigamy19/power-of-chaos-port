// Selector de monstruos propios a ofrecer (Android DuelActivity.pickOfferedMonsters,
// Duel::activate_monster_effect). El original deja designar zonas propias y el
// choice del motor es 1 + máscara de bits (bit z = zona propia z).
// Módulo puro, sin DOM.

/** `choice` que espera el motor: 1 + OR de los bits de las zonas elegidas. */
export function offerChoice(zones: number[]): number {
  return 1 + zones.reduce((mask, z) => mask | (1 << z), 0);
}

/** Zonas propias codificadas en un choice (o [] si choice = 0 = auto). */
export function decodeOfferChoice(choice: number, fieldSize: number): number[] {
  if (choice === 0) return [];
  const mask = choice - 1;
  const zones: number[] = [];
  for (let z = 0; z < fieldSize; z++) {
    if ((mask & (1 << z)) !== 0) zones.push(z);
  }
  return zones;
}
