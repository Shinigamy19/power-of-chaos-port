// El beat "COMENZAR DUELO" que el original muestra tras el blinds, portado
// de Android DuelStartOverlay/DuelStartTimeline (footage 01-06-20, medido en
// ms desde el INICIO del blinds). Módulo puro, sin DOM.

export const DuelStartTimeline = {
  DIM_IN_FROM: 750, DIM_IN_TO: 950,
  TEXT_IN_AT: 950, TEXT_ZOOM_MS: 200,
  TEXT_OUT_FROM: 2150, TEXT_OUT_TO: 2350,
  DIM_OUT_TO: 2650, TOTAL_MS: 2650,
  MAX_DIM: 0.4, START_SCALE: 1.4,
} as const;

const ramp = (ms: number, from: number, to: number): number =>
  Math.max(0, Math.min(1, (ms - from) / (to - from)));

const T = DuelStartTimeline;

export function duelStartDim(ms: number): number {
  const up = ramp(ms, T.DIM_IN_FROM, T.DIM_IN_TO);
  const down = ramp(ms, T.TEXT_OUT_FROM, T.DIM_OUT_TO);
  return T.MAX_DIM * up * (1 - down);
}

export function duelStartAlpha(ms: number): number {
  const up = ramp(ms, T.TEXT_IN_AT, T.TEXT_IN_AT + T.TEXT_ZOOM_MS);
  const down = ramp(ms, T.TEXT_OUT_FROM, T.TEXT_OUT_TO);
  return up * (1 - down);
}

export function duelStartScale(ms: number): number {
  return T.START_SCALE + (1 - T.START_SCALE) * ramp(ms, T.TEXT_IN_AT, T.TEXT_IN_AT + T.TEXT_ZOOM_MS);
}
