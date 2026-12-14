// Layout de las burbujas de acción del popup (Android PopupBubblePresenter.kt,
// ground truth del original hv201/m4 L75; adaptación 1.35x T40/L77). Puro:
// coordenadas en el marco 800x600, sin DOM.

export interface BubbleRect { x: number; y: number; w: number; h: number }
export interface BubbleItem { label: string; enabled: boolean }
export interface Bubble {
  label: string;
  enabled: boolean;
  rect: BubbleRect;
  chain: BubbleRect[];
}

export const BUBBLE_GEO = {
  /** Altura de la elipse (19 px medidos × 1.35). */
  H: 26,
  /** Ancho por glifo del texto condensado del original × 1.35. */
  GLYPH_W: 7.3,
  /** ¡Convocar! = 58 px para 10 glifos → 4 px de padding × 1.35 ≈ 8. */
  PADDING_X: 8,
  MIN_W: 46,
  MAX_W: 280,
  /** La burbuja primaria solapa el borde superior de la carta (m4: +9 → 12). */
  BUBBLE_OVERLAP: 12,
  /** Paso vertical entre burbujas apiladas. */
  PITCH: 47,
  CHAIN_OVALS: 3,
  CHAIN_W: [16, 11, 7],
  CHAIN_H: [7, 5, 4],
  CHAIN_GAP: 3,
  CHAIN_STEP_H: 8,
  CHAIN_DX: 18,
  CHAIN_DRIFT: 4,
} as const;

/** Una burbuja por acción, centradas sobre el ancla; cada una con su cadena. */
export function bubbleLayout(
  items: BubbleItem[],
  anchor: BubbleRect,
  textWidthOf: (label: string) => number = (label) => label.length * BUBBLE_GEO.GLYPH_W,
): Bubble[] {
  const cx = anchor.x + anchor.w / 2;
  return items.map((item, i) => {
    const w = Math.min(BUBBLE_GEO.MAX_W,
      Math.max(BUBBLE_GEO.MIN_W, textWidthOf(item.label) + BUBBLE_GEO.PADDING_X));
    const top = anchor.y + BUBBLE_GEO.BUBBLE_OVERLAP - i * BUBBLE_GEO.PITCH;
    const chain = Array.from({ length: BUBBLE_GEO.CHAIN_OVALS }, (_, step) => {
      const cw = BUBBLE_GEO.CHAIN_W[step];
      const ch = BUBBLE_GEO.CHAIN_H[step];
      const ccx = cx - BUBBLE_GEO.CHAIN_DX - step * BUBBLE_GEO.CHAIN_DRIFT;
      const cy = top + BUBBLE_GEO.H + BUBBLE_GEO.CHAIN_GAP
        + step * (BUBBLE_GEO.CHAIN_STEP_H + 1);
      return { x: ccx - cw / 2, y: cy, w: cw, h: ch };
    });
    return {
      label: item.label,
      enabled: item.enabled,
      rect: { x: cx - w / 2, y: top, w, h: BUBBLE_GEO.H },
      chain,
    };
  });
}
