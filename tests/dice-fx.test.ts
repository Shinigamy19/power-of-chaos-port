import { describe, it, expect } from 'vitest';
import { FxSystem } from '../src/fx';
import {
  DICE_TICKS, DICE_TICK_MS, DICE_FRAMES, diceCounter, diceFrame, dieSheet,
} from '../src/dice-fx';

// Estructura decodificada de dice.txt + timeline de animations.md:367.
// Posiciones y reparto de frames están marcados como INFERIDOS en dice-fx.ts.
describe('dice FX (decoded structure, inferred layout)', () => {
  it('runs 128 ticks at 30 Hz from counter -256 to 0x300', () => {
    expect(DICE_TICKS).toBe(128);
    expect(DICE_TICK_MS).toBeCloseTo(1000 / 30, 5);
    expect(diceCounter(0)).toBe(-256);
    expect(diceCounter(1)).toBe(-248);
    expect(diceCounter(127)).toBe(760);
    expect(diceCounter(128)).toBeNull();
  });

  it('spins during the first phase and shows the decided face at the end', () => {
    expect(diceFrame(10, [1], 4).some((o) => o.sprite === 'spinA')).toBe(true);
    expect(diceFrame(10, [1], 4).some((o) => o.sprite === 'decide')).toBe(false);
    const end = diceFrame(DICE_TICKS - 4, [1], 4);
    expect(end.some((o) => o.sprite === 'decide' && o.frame === 4)).toBe(true);
    expect(end.some((o) => o.sprite === 'spinA')).toBe(false);
  });

  it('cycles all 16 frames of the spin strip', () => {
    const frames = new Set<number>();
    for (let t = 0; t < DICE_FRAMES.spin; t++) {
      frames.add(diceFrame(t, [1], 1).find((o) => o.sprite === 'spinA')!.frame);
    }
    expect(frames.size).toBe(16);
  });

  it('maps ops to the real dice.txt sheets and frame widths', () => {
    const spin = diceFrame(0, [1], 3).find((o) => o.sprite === 'spinA')!;
    expect(dieSheet(spin)).toEqual({ asset: 'effect/dice_ani_2453.png', frame: 0, sheetW: 32 });
    const face = diceFrame(DICE_TICKS - 1, [1], 3).find((o) => o.sprite === 'decide')!;
    expect(dieSheet(face)).toEqual({ asset: 'effect/dice_decide3.png', frame: 0, sheetW: 32 });
  });

  it('returns nothing outside the timeline', () => {
    expect(diceFrame(-1, [1], 1)).toEqual([]);
    expect(diceFrame(DICE_TICKS, [1], 1)).toEqual([]);
    expect(diceFrame(0, [], 1)).toEqual([]);
  });

  it('the FX engine now draws the die and settles on the rolled face', () => {
    const fx = new FxSystem();
    fx.enqueue({ kind: 'Dice', side: 0, amount: 4 });
    const first = fx.advance(16);
    expect(first.some((o) => o.op === 'sprite' && o.asset?.startsWith('effect/dice_'))).toBe(true);
    const late = fx.advance(4100);
    expect(late.some((o) => o.op === 'sprite' && o.asset === 'effect/dice_decide4.png')).toBe(true);
  });
});
