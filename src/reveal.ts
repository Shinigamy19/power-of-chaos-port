// Mensaje de cartas boca abajo del rival (Android RevealPresenter.message,
// DuelActivity: Seal of the Ancients). Módulo puro, sin DOM ni estado.

/** Nombres de las cartas boca abajo: monstruos primero, luego magias/trampas. */
export function revealMessage(monsters: string[], spellTraps: string[]): string | null {
  const all = [...monsters, ...spellTraps];
  if (all.length === 0) return null;
  return `Cartas boca abajo del rival: ${all.join(', ')}.`;
}
