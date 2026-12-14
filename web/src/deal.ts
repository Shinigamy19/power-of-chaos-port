// Port literal de Android ui/DealTimeline.kt. Sin canvas/DOM: sólo tiempo,
// para que el cadence del reparto inicial quede fijado por tests.
// Referencia: footage 2026-11-12_01-06-20.mp4 (5 cartas por mano en ~2s).

export const DEAL = {
  CARD_MS: 400,
  /** El reparto arranca este tiempo después de las blinds (tras el lettering). */
  START_AFTER_BLINDS_MS: 2650,
} as const;

export function dealTotalMs(rivalCards: number, ownCards: number): number {
  return (rivalCards + ownCards) * DEAL.CARD_MS;
}

/** Cartas de una mano ya asentadas en [ms] desde el inicio de esa mano. */
export function dealLanded(ms: number, count: number): number {
  return Math.min(Math.floor(Math.max(0, ms) / DEAL.CARD_MS), Math.max(0, count));
}

/** Progreso 0..1 de la carta en el aire, o -1 cuando no hay ninguna. */
export function dealFlight(ms: number, count: number): number {
  if (ms < 0) return -1;
  const landed = dealLanded(ms, count);
  if (landed >= count) return -1;
  return (ms % DEAL.CARD_MS) / DEAL.CARD_MS;
}

/** Milisegundos dentro de la mano propia, dado el tiempo desde el reparto. */
export function dealOwnClock(ms: number, rivalCards: number): number {
  return ms - rivalCards * DEAL.CARD_MS;
}

export type DealView = {
  oppLanded: number;
  oppFlight: number;
  ownLanded: number;
  ownFlight: number;
};

/** Estado del reparto dado el instante de las blinds; null cuando ya asentó. */
export function dealState(
  blindsAt: number, now: number, rivalCards: number, ownCards: number,
): DealView | null {
  if (blindsAt <= 0) return null;
  const ms = now - blindsAt - DEAL.START_AFTER_BLINDS_MS;
  if (ms >= dealTotalMs(rivalCards, ownCards)) return null;
  const ownMs = dealOwnClock(ms, rivalCards);
  return {
    oppLanded: dealLanded(ms, rivalCards),
    oppFlight: dealFlight(ms, rivalCards),
    ownLanded: ownMs < 0 ? 0 : dealLanded(ownMs, ownCards),
    ownFlight: dealFlight(ownMs, ownCards),
  };
}
