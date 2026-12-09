import { describe, it, expect } from 'vitest';
import { NativeBlend, mix, lerpAngle, type PairItem } from '../src/native-blend';

describe('native blend (interpolation between native ticks)', () => {
  it('reproduces the original GDScript sequence (run in Godot)', () => {
    // Misma secuencia que run.gd con NativeClock.interpolate = true.
    const B = new NativeBlend();
    const out: unknown[] = [];
    B.tick();
    B.fraction = 0.5;
    out.push(B.at('p', 0));
    out.push(B.at('p', 100));
    B.tick();
    B.fraction = 0.5;
    out.push(B.at('p', 200));
    B.tick();
    B.fraction = 1.0;
    out.push(B.at('p', 260));
    B.tick();
    B.fraction = 0.25;
    out.push(B.at('q', 10));
    B.cut('p');
    out.push(B.at('p', 999));
    B.tick();
    B.fraction = 0.5;
    B.rename(new Map<unknown, unknown>([['q', 'r']]));
    out.push(B.at('r', 40));
    B.tick();
    B.fraction = 0.5;
    out.push(B.angle('a', 6.0));
    out.push(B.angle('a', 0.5));
    B.fraction = 0.2;
    out.push(B.at('p', 1234));

    expect(out.slice(0, 7)).toEqual([0, 50, 150, 260, 10, 999, 25]);
    expect(out[7]).toBe(6);
    expect(out[8] as number).toBeCloseTo(6.39159265358979, 9);
    expect(out[9]).toBe(1234);
  });

  it('draws the raw value without interpolation', () => {
    const B = new NativeBlend();
    B.interpolate = false;
    B.tick();
    B.fraction = 0.5;
    expect(B.at('x', 0)).toBe(0);
    expect(B.at('x', 100)).toBe(100);
  });

  it('mixes numbers, points and the short angle path', () => {
    expect(mix(0, 100, 0.5)).toBe(50);
    expect(mix({ x: 0, y: 10 }, { x: 10, y: 20 }, 0.5)).toEqual({ x: 5, y: 15 });
    expect(lerpAngle(6.0, 0.5, 0.5)).toBeCloseTo(6.39159265358979, 9);
  });

  it('pairs pieces like the original (same spot first, then nearest)', () => {
    const prev: PairItem[] = [
      ['a', 'strip', { x: 0, y: 0 }],
      ['b', 'strip', { x: 10, y: 0 }],
      ['c', 'hand', { x: 5, y: 5 }],
      ['d', 'hand', { x: 6, y: 5 }],
    ];
    const cur: PairItem[] = [
      ['c', 'hand', { x: 7, y: 5 }],
      ['a', 'strip', { x: 0, y: 0 }],
      ['e', 'hand', { x: 6, y: 6 }],
      ['b', 'strip', { x: 20, y: 0 }],
    ];
    expect(NativeBlend.pairs(prev, cur)).toEqual([[0, 1], [3, 0], [2, 2], [1, 3]]);
  });
});
