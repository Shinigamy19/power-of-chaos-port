// Efecto de fusión del original (Android FusionFxPresenter, footage
// E:\Port\2026-10-29_04-17-25.mp4 a 60fps). Módulo puro: sin canvas.

export interface FlyingCard {
  id: number;
  cx: number;
  cy: number;
  w: number;
  h: number;
  alpha: number;
}

export interface FusionFrame {
  cards: FlyingCard[];
  uzuScale: number;
  uzuAlpha: number;
  circleScale: number;
  circleAlpha: number;
  sparkle: number;
}

export const FusionFxTimeline = {
  FLIGHT_MS: 1700, VORTEX_MS: 3000, CIRCLE_MS: 600,
  TOTAL_MS: 5300,
  CARD_SIDE_OFFSET: 85, CARD_W: 50, CARD_H: 68,
  UZU_SCALE: 0.5, CIRCLE_SCALE: 0.6,
  SPARKLE_FRAMES: 6, SPARKLE_MS: 120,
} as const;

const T = FusionFxTimeline;
const clamp01 = (v: number) => Math.max(0, Math.min(1, v));

export interface CardStart { id: number; x: number; y: number; w: number; h: number }

export function fusionFrame(
  elapsed: number, centerX: number, centerY: number, materials: CardStart[],
): FusionFrame | null {
  if (elapsed < 0 || elapsed >= T.TOTAL_MS) return null;
  const flight = clamp01(elapsed / T.FLIGHT_MS);
  const fadeStart = T.FLIGHT_MS + T.VORTEX_MS * 0.66;
  const cards = materials.map((m, i) => {
    const targetX = centerX + (i % 2 === 0 ? -T.CARD_SIDE_OFFSET : T.CARD_SIDE_OFFSET);
    const fromCx = m.x, fromCy = m.y; // centros en los rects del llamador
    const alpha = elapsed <= fadeStart ? 1
      : clamp01(1 - (elapsed - fadeStart) / (T.VORTEX_MS * 0.34));
    return {
      id: m.id,
      cx: fromCx + (targetX - fromCx) * flight,
      cy: fromCy + (centerY - fromCy) * flight,
      w: m.w + (T.CARD_W - m.w) * flight,
      h: m.h + (T.CARD_H - m.h) * flight,
      alpha,
    };
  });

  let uzuScale = 0, uzuAlpha = 0;
  if (elapsed >= T.FLIGHT_MS && elapsed < T.FLIGHT_MS + T.VORTEX_MS) {
    const v = elapsed - T.FLIGHT_MS;
    const grow = clamp01(v / 800);
    const fadeIn = clamp01(v / 300);
    const fadeOut = 1 - clamp01((v - (T.VORTEX_MS - 500)) / 500);
    uzuScale = T.UZU_SCALE * grow;
    uzuAlpha = clamp01(fadeIn * fadeOut);
  }

  let circleScale = 0, circleAlpha = 0;
  const circleStart = T.FLIGHT_MS + T.VORTEX_MS - 200;
  if (elapsed >= circleStart && elapsed < circleStart + T.CIRCLE_MS) {
    const c = (elapsed - circleStart) / T.CIRCLE_MS;
    circleScale = T.CIRCLE_SCALE * (0.85 + 0.30 * c);
    circleAlpha = clamp01(1 - c);
  }

  const sparkle = uzuAlpha > 0
    ? Math.floor((elapsed - T.FLIGHT_MS) / T.SPARKLE_MS) % T.SPARKLE_FRAMES : -1;
  return { cards, uzuScale, uzuAlpha, circleScale, circleAlpha, sparkle };
}
