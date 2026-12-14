import { describe, it, expect } from 'vitest';
import { bubbleLayout, BUBBLE_GEO } from '../src/popup-bubble';

// Android PopupBubblePresenter.kt:32-117 (original interactive capture hv201/m4,
// L75; 1.35x port adaptation T40/L77): one white ellipse bubble per action,
// primary overlapping the card top, later ones stacked upward with a
// descending thought-chain of 3 shrinking ovals.
describe('action popup bubbles', () => {
  const items = [
    { label: 'Activar', enabled: true },
    { label: 'Set', enabled: true },
    { label: 'Cancelar', enabled: true },
  ];

  it('lays out one bubble per item centred on the anchor', () => {
    const bubbles = bubbleLayout(items, { x: 300, y: 100, w: 60, h: 80 });
    expect(bubbles).toHaveLength(3);
    expect(bubbles[0].rect.y).toBe(100 + BUBBLE_GEO.BUBBLE_OVERLAP);
    expect(bubbles[1].rect.y).toBe(100 + BUBBLE_GEO.BUBBLE_OVERLAP - BUBBLE_GEO.PITCH);
    expect(bubbles[0].rect.x + bubbles[0].rect.w / 2).toBe(330);
  });

  it('each bubble has a 3-oval thought-chain trailing down-left', () => {
    const bubbles = bubbleLayout(items, { x: 300, y: 100, w: 60, h: 80 });
    const chain = bubbles[0].chain;
    expect(chain).toHaveLength(3);
    expect(chain.map((o) => o.w)).toEqual([16, 11, 7]);
    expect(chain[1].x).toBeLessThan(chain[0].x);
    expect(chain[1].y).toBeGreaterThan(chain[0].y);
  });

  it('widths respect the min/max bounds', () => {
    const tiny = bubbleLayout([{ label: 'A', enabled: true }], { x: 0, y: 0, w: 10, h: 10 });
    const huge = bubbleLayout([{ label: 'X'.repeat(200), enabled: true }], { x: 0, y: 0, w: 10, h: 10 });
    expect(tiny[0].rect.w).toBe(BUBBLE_GEO.MIN_W);
    expect(huge[0].rect.w).toBe(BUBBLE_GEO.MAX_W);
  });
});
