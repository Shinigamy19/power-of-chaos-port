import { describe, expect, it } from 'vitest';
import { EXPLOSION_TICKS, explosionLayers } from '../src/explosion-fx';

describe('explosion (0x439930)', () => {
  it('starts with the turning expl1 alone, then adds expl2', () => {
    expect(explosionLayers(0)).toEqual([{ frame: 0, scale: 0.5, angle: 0, alpha: 181 / 255 }]);
    expect(explosionLayers(4).map((l) => l.frame)).toEqual([1, 0]);
  });

  it('ends with expl3..7 and lasts 26 ticks', () => {
    expect(explosionLayers(16).map((l) => l.frame)).toEqual([1, 2]);
    expect(explosionLayers(23).map((l) => l.frame)).toEqual([6]);
    expect(explosionLayers(25)).toEqual([]);
    expect(explosionLayers(EXPLOSION_TICKS)).toEqual([]);
  });
});
