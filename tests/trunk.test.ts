import { describe, it, expect } from 'vitest';
import { TRUNK, trunkMaxFirst, trunkScroll, trunkThumbTop, trunkRowAt, trunkRowTop, trunkTopZoneItem } from '../src/trunk';

// Measurements from the original Yugi_Pc.exe (REA + pixel diff, Android L150):
// kaban.bmp fixed at (680,0); 9 full rows of 56px in fy 88..592; the row above
// the viewport sits in the top zone (fy 32..88); thumb top = 63 + 6.6 * first.

describe('trunk scroll model', () => {
  it('shows 9 full rows of 56px between fy 88 and 592', () => {
    expect(TRUNK.rows).toBe(9);
    expect(TRUNK.pitch).toBe(56);
    expect(TRUNK.box.y0 + TRUNK.rows * TRUNK.pitch).toBe(TRUNK.box.y1);
    expect(TRUNK.kabanX).toBe(680);
  });

  it('caps the first visible item at count - 9 and never below 0', () => {
    expect(trunkMaxFirst(54)).toBe(45);
    expect(trunkMaxFirst(9)).toBe(0);
    expect(trunkMaxFirst(3)).toBe(0);
  });

  it('scrolls in whole rows: arrow 15, wheel 9, clamped to the list', () => {
    expect(trunkScroll(0, 54, TRUNK.arrowStep)).toBe(15);
    expect(trunkScroll(15, 54, TRUNK.wheelStep)).toBe(24);
    expect(trunkScroll(40, 54, TRUNK.arrowStep)).toBe(45);
    expect(trunkScroll(5, 54, -TRUNK.arrowStep)).toBe(0);
    expect(trunkScroll(0, 4, TRUNK.wheelStep)).toBe(0);
  });

  it('places the thumb linearly in the first item (measured S0..S6)', () => {
    expect(trunkThumbTop(0)).toBeCloseTo(63);
    expect(trunkThumbTop(9)).toBeCloseTo(122.4);
    expect(trunkThumbTop(18)).toBeCloseTo(181.8);
    expect(trunkThumbTop(45)).toBeCloseTo(360);
  });

  it('keeps every row on the 56px grid of the fixed background', () => {
    expect(trunkRowTop(0)).toBe(88);
    expect(trunkRowTop(8)).toBe(88 + 8 * 56);
  });

  it('maps a frame y to the item under it, or -1 outside the rows', () => {
    expect(trunkRowAt(88, 0, 54)).toBe(0);
    expect(trunkRowAt(143, 0, 54)).toBe(0);
    expect(trunkRowAt(144, 0, 54)).toBe(1);
    expect(trunkRowAt(591, 10, 54)).toBe(18);
    expect(trunkRowAt(87, 0, 54)).toBe(-1);
    expect(trunkRowAt(592, 0, 54)).toBe(-1);
    expect(trunkRowAt(200, 0, 2)).toBe(-1);
  });

  it('shows item first-1 in the top zone, or the placeholder at first 0', () => {
    expect(trunkTopZoneItem(0)).toBe(-1);
    expect(trunkTopZoneItem(1)).toBe(0);
    expect(trunkTopZoneItem(15)).toBe(14);
  });
});
