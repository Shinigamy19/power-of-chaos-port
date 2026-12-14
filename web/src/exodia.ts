// Escena de Exodia del original, portada de Android ExodiaScene.kt. Los
// thresholds vienen del callback de Exodia en Yugi_Pc.exe 0x43bff0 (10ms por
// unidad de frame counter). Módulo puro: sin canvas ni audio.

const ramp = (ms: number, from: number, to: number): number =>
  Math.max(0, Math.min(1, (ms - from) / (to - from)));

export const ExodiaTimeline = {
  CUES: [
    [0, 'a'], [3160, 'b'], [5080, 'c'], [5720, 'd'], [8360, 'e'],
  ] as const,
  POP_AT: [400, 1860, 2360, 2860, 3360] as const,
  REVEAL_FROM: 4440, REVEAL_TO: 4960,
  CARDS_OUT_FROM: 5400, CARDS_OUT_TO: 5900,
  ART_IN_FROM: 5800, ART_IN_TO: 6600,
  OPEN_AT: 8360, BALL_GROW_TO: 8860,
  WHITE_HOLD_TO: 9400, SLIT_TO: 10280,
  TOTAL_MS: 10280,
  MAX_DIM: 0.45, DIM_IN_TO: 600, MAX_BALL_SCALE: 14,
  /** Ids de catálogo de las cinco piezas, en orden de POP_AT. */
  PIECE_IDS: [20, 18, 16, 17, 19] as const,
  /** Centros de las ranuras en el marco 800x600, mismo orden. */
  CARD_CENTRES: [
    [400, 92], [212, 237], [278, 462], [512, 462], [588, 237],
  ] as const,
} as const;

/** Letras de cue cuyo inicio cae en (previousMs, ms]. */
export function cuesBetween(previousMs: number, ms: number): string[] {
  return ExodiaTimeline.CUES
    .filter(([at]) => at > previousMs && at <= ms)
    .map(([, letter]) => letter);
}

export const dim = (ms: number): number =>
  ExodiaTimeline.MAX_DIM * ramp(ms, 0, ExodiaTimeline.DIM_IN_TO);

export const popped = (ms: number, piece: number): boolean =>
  ms >= ExodiaTimeline.POP_AT[piece];

/** 0 = carta blanca brillante, 1 = boca arriba del todo (wipe arriba-abajo). */
export const reveal = (ms: number): number =>
  ramp(ms, ExodiaTimeline.REVEAL_FROM, ExodiaTimeline.REVEAL_TO);

export const cardsAlpha = (ms: number): number =>
  1 - ramp(ms, ExodiaTimeline.CARDS_OUT_FROM, ExodiaTimeline.CARDS_OUT_TO);

export const artAlpha = (ms: number): number =>
  ramp(ms, ExodiaTimeline.ART_IN_FROM, ExodiaTimeline.ART_IN_TO);

export const armsOpen = (ms: number): boolean => ms >= ExodiaTimeline.OPEN_AT;

export const ballScale = (ms: number): number => {
  const t = ramp(ms, ExodiaTimeline.OPEN_AT, ExodiaTimeline.BALL_GROW_TO);
  return 1 + (ExodiaTimeline.MAX_BALL_SCALE - 1) * t * t;
};

export const whiteAlpha = (ms: number): number =>
  ms >= ExodiaTimeline.BALL_GROW_TO ? 1 : 0;

export const whiteBand = (ms: number): number =>
  1 - ramp(ms, ExodiaTimeline.WHITE_HOLD_TO, ExodiaTimeline.SLIT_TO);
