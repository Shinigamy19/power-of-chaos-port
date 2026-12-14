import { describe, it, expect } from 'vitest';
import { FxSystem } from '../src/fx';
import {
  DICE_TICKS, DICE_TICK_MS, diceCounter, diceFrame, dieSheet, type DieOp,
} from '../src/dice-fx';
import trace from './fixtures/dice-trace.json';

// The fixture is the blit list the original draw routine (Yugi_Pc.exe 0x43aab0)
// produces, tick by tick, replayed by tools/decode/dice_trace.py. The model
// must reproduce it exactly for all six faces.
const WIDTH: Record<string, number> = {
  random: 45, shadow: 48, shadow2: 38, shadow2b: 38, spin2453: 32, spin5621: 32,
  dci_sha: 41, decide1: 32, decide2: 32, decide3: 32, decide4: 32, decide5: 32, decide6: 32,
};
const HEIGHT: Record<string, number> = {
  random: 46, shadow: 48, shadow2: 43, shadow2b: 43, spin2453: 39, spin5621: 39,
  dci_sha: 44, decide1: 35, decide2: 35, decide3: 35, decide4: 35, decide5: 35, decide6: 35,
};
const NAME: Record<string, DieOp['sprite']> = {
  random: 'random', shadow: 'shadow', shadow2: 'shadow2', shadow2b: 'shadow2b',
  spin2453: 'spin2453', spin5621: 'spin5621', dci_sha: 'sha',
  decide1: 'decide', decide2: 'decide', decide3: 'decide', decide4: 'decide',
  decide5: 'decide', decide6: 'decide',
};
const FACE: Record<string, number> = {
  decide1: 1, decide2: 2, decide3: 3, decide4: 4, decide5: 5, decide6: 6,
};

type RawDieOp = { sprite?: string; op: string; args?: number[]; frame_block?: number[] };
function expected(raw: RawDieOp[]): DieOp[] {
  return raw.filter((o) => o.sprite && o.args && o.frame_block).map((o) => ({
    sprite: NAME[o.sprite!],
    x: o.args![1],
    y: o.args![2],
    w: WIDTH[o.sprite!],
    h: HEIGHT[o.sprite!],
    frame: FACE[o.sprite!] ?? o.frame_block![0] / WIDTH[o.sprite!],
    alpha: (o.op === 'b48' ? o.args![3] : 256) / 256,
  }));
}

describe('dice FX vs the original draw routine', () => {
  for (const c of trace.cases) {
    it('replays every tick for face ' + c.result, () => {
      expect(c.ticks).toHaveLength(DICE_TICKS);
      for (let t = 0; t < c.ticks.length; t++) {
        expect({ tick: t, ops: diceFrame(t, [1], c.result) })
          .toEqual({ tick: t, ops: expected(c.ticks[t]) });
      }
    });
  }

  it('runs 128 ticks at 30 Hz from counter -256 to 0x300', () => {
    expect(DICE_TICKS).toBe(128);
    expect(DICE_TICK_MS).toBeCloseTo(1000 / 30, 5);
    expect(diceCounter(0)).toBe(-256);
    expect(diceCounter(127)).toBe(760);
    expect(diceCounter(128)).toBeNull();
  });

  it('maps ops to the real dice.txt sheets and frame widths', () => {
    const spin = diceFrame(72, [1], 4).find((o) => o.sprite === 'spin2453');
    expect(spin).toBeDefined();
    expect(dieSheet(spin!)).toEqual({ asset: 'effect/dice_ani_2453.png', frame: spin!.frame, sheetW: 32 });
    const face = diceFrame(DICE_TICKS - 1, [1], 3).find((o) => o.sprite === 'decide')!;
    expect(dieSheet(face)).toEqual({ asset: 'effect/dice_decide3.png', frame: 0, sheetW: 32 });
  });

  it('returns nothing outside the timeline', () => {
    expect(diceFrame(-1, [1], 1)).toEqual([]);
    expect(diceFrame(DICE_TICKS, [1], 1)).toEqual([]);
    expect(diceFrame(0, [], 1)).toEqual([]);
  });

  it('the FX engine draws the decoded trace', () => {
    const fx = new FxSystem();
    fx.enqueue({ kind: 'Dice', side: 0, amount: 4 });
    expect(fx.advance(16).some((o) => o.op === 'sprite' && o.asset?.startsWith('effect/dice_'))).toBe(true);
    const late = fx.advance(4100);
    expect(late.some((o) => o.op === 'sprite' && o.asset === 'effect/dice_decide4.png')).toBe(true);
  });
});
