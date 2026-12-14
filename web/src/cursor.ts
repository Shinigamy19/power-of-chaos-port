// Selección pura del cursor del duelo. Sin canvas/DOM.
//
// Data.dat cursor_s.txt:
//   cursor00/01 = OFF/ON, hotspot 007014 → (7,14)
//   cursor_?_atk/act/set/summon/flip/fusion/setatk/setdef (攻撃/発動/セット/…)
//   hotspot 007030 → (7,30)
// La acción se toma de las filas que cardActions() ya calcula para el popup,
// de modo que el cursor aparece exactamente cuando esa acción es legal.

export interface DuelCursor {
  asset: string;
  w: number;
  h: number;
  /** Hotspot en píxeles virtuales del sprite (coordenadas del marco 800x600). */
  hx: number;
  hy: number;
}

const action = (name: string): DuelCursor => ({
  asset: `cursor/cursor_s_${name}.png`, w: 80, h: 80, hx: 7, hy: 30,
});

export const DUEL_CURSORS = {
  base: { asset: 'cursor/cursor01.png', w: 64, h: 64, hx: 7, hy: 14 },
  attack: action('atk'),
  summon: action('summon'),
  set: action('set'),
  activate: action('act'),
  flip: action('flip'),
  fusion: action('fusion'),
  setAtk: action('setatk'),
  setDef: action('setdef'),
} as const;

export interface CursorOptions {
  attacking?: boolean;
  /** Tipos de acción devueltos por cardActions() para la carta bajo el puntero. */
  actions?: readonly { type: string }[];
  faceUp?: boolean;
  position?: 'attack' | 'defense';
}

export function duelCursorFor(opts: CursorOptions): DuelCursor {
  if (opts.attacking) return DUEL_CURSORS.attack;
  const types = new Set((opts.actions ?? []).map((a) => a.type));
  if (types.has('summon')) return DUEL_CURSORS.summon;
  if (types.has('fusion')) return DUEL_CURSORS.fusion;
  if (types.has('activate') || types.has('activateAt') || types.has('activateSet')
      || types.has('effect') || types.has('effectAt')) return DUEL_CURSORS.activate;
  if (types.has('setMonster') || types.has('setST')) return DUEL_CURSORS.set;
  if (types.has('changePos') || types.has('changePosAt')) {
    if (opts.faceUp === false) return DUEL_CURSORS.flip;
    return opts.position === 'attack' ? DUEL_CURSORS.setDef : DUEL_CURSORS.setAtk;
  }
  return DUEL_CURSORS.base;
}
