import { describe, it, expect } from 'vitest';
import { FxSystem } from '../src/fx';
import { vijaFrame, VIJA_TICKS, VIJA_TICK_MS, VIJA_LAYERS } from '../src/vija-fx';

// Capas y anchos decodificados de vija.txt y los PNG reales; posición por zona
// decodificada del ctor 0x43e040; avance de frames marcado como INFERIDO.
describe('vija FX (decoded layers, inferred timing)', () => {
  it('uses the five real vija.txt strips and their frame widths', () => {
    expect(VIJA_LAYERS.map((l) => [l.frames, l.frameW])).toEqual([
      [5, 32], [8, 32], [5, 32], [5, 80], [5, 42],
    ]);
  });

  it('places each Spirit Message 72 px apart, as in the ctor', () => {
    const a = vijaFrame(0, [0])[0].x;
    const b = vijaFrame(0, [1])[0].x;
    expect(b - a).toBe(-0x48);
  });

  it('emits every layer for every zone inside the timeline', () => {
    const ops = vijaFrame(10, [0, 2]);
    expect(ops).toHaveLength(VIJA_LAYERS.length * 2);
    expect(ops.every((o) => o.asset.startsWith('effect/vija_'))).toBe(true);
  });

  it('returns nothing outside the timeline or without zones', () => {
    expect(vijaFrame(-1, [0])).toEqual([]);
    expect(vijaFrame(VIJA_TICKS, [0])).toEqual([]);
    expect(vijaFrame(0, [])).toEqual([]);
  });

  it('the engine draws all five strips for a Destiny Board win', () => {
    const fx = new FxSystem();
    fx.enqueue({ kind: 'Vija', side: 0, zones: [0, 1, 2, 3, 4] });
    const ops = fx.advance(VIJA_TICK_MS);
    expect(ops.filter((o) => o.op === 'sprite' && o.asset?.startsWith('effect/vija_'))).toHaveLength(25);
  });
});
