import { describe, expect, it } from 'vitest';
import { coinFrame, coinTicks } from '../src/coin-fx';
import trace from './fixtures/coin-trace.json';

// The fixture is the blit list the original draw routine (Yugi_Pc.exe 0x43afb0) produces, tick by tick,
// recorded by tools/decode/coin_trace.py. The model must reproduce it exactly.
describe('coin effect model vs the original draw routine', () => {
  for (const c of trace.cases) {
    const name = `from ${c.from.join(',')} faces=${c.faces.map(Number).join('')} called=${c.calledHeads ? 'heads' : 'tails'}`;
    it(name, () => {
      expect(c.ticks).toHaveLength(coinTicks(c.faces.length));
      for (let t = 0; t < c.ticks.length; t++) {
        const got = coinFrame(t, { x: c.from[0], y: c.from[1] }, { x: c.to[0], y: c.to[1] }, c.faces, c.calledHeads);
        expect({ tick: t, ops: got }).toEqual({ tick: t, ops: c.ticks[t] });
      }
    });
  }

  it('draws nothing outside the effect', () => {
    expect(coinFrame(-1, { x: 0, y: 0 }, { x: 1, y: 1 }, [true], true)).toEqual([]);
    expect(coinFrame(coinTicks(1), { x: 0, y: 0 }, { x: 1, y: 1 }, [true], true)).toEqual([]);
    expect(coinTicks(1)).toBe(96);
    expect(coinTicks(3)).toBe(128);
  });
});
