// Selector de Three targets de Ataque dos puntas (1005, PickPresenter).
// Trampa de ventana: designa dos monstruos propios (a, b) y uno rival (c).
// El choice del motor es 1 + a + 5*b + 25*c (duel.ts activateSetTrap).
// Módulo puro, sin DOM.

export interface TwoProngedPick {
  a: number;
  b: number;
  c: number;
}

export function twoProngedChoice(a: number, b: number, c: number): number {
  return 1 + a + 5 * b + 25 * c;
}

/** Decodifica un choice del motor a (a,b,c), o null si choice = 0. */
export function decodeTwoPronged(choice: number): TwoProngedPick | null {
  if (choice === 0) return null;
  const code = choice - 1;
  return { a: code % 5, b: Math.floor(code / 5) % 5, c: Math.floor(code / 25) };
}
