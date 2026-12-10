import { describe, it, expect } from 'vitest';
import { newDuel, makeRng, shuffleDeck } from '../src/duel';
import { Game } from '../src/catalog';

// D15: el duelo acepta un seed y lo usa para todo Math.random del motor
// (paridad con core `rng_`, duel.hpp:878). Mismo seed -> misma secuencia,
// asi un replay guardado con su seed reproduce el duelo.
describe('D15 seeded RNG', () => {
  it('makeRng returns the same sequence for the same seed', () => {
    const a = makeRng(12345);
    const b = makeRng(12345);
    const seqA = [a(), a(), a(), a()];
    const seqB = [b(), b(), b(), b()];
    expect(seqA).toEqual(seqB);
  });

  it('matches the original MSVC rand() LCG exactly', () => {
    // Referencia independiente con BigInt: holdrand = holdrand*0x343fd +
    // 0x269ec3 (32 bits); el valor es (holdrand >> 16) & 0x7fff.
    const reference = (seed: number, n: number): number[] => {
      let x = BigInt(seed >>> 0);
      const out: number[] = [];
      for (let i = 0; i < n; i++) {
        x = (x * 0x343fdn + 0x269ec3n) & 0xffffffffn;
        out.push(Number((x >> 16n) & 0x7fffn) / 0x8000);
      }
      return out;
    };
    for (const seed of [0, 1, 12345, 0xdeadbeef]) {
      const rng = makeRng(seed);
      const got = [rng(), rng(), rng(), rng()];
      expect(got).toEqual(reference(seed, 4));
    }
  });

  it('makeRng returns a different sequence for a different seed', () => {
    const a = makeRng(1);
    const b = makeRng(2);
    expect(a()).not.toBe(b());
  });

  it('shuffleDeck is deterministic with an injected rng', () => {
    const base = [1, 2, 3, 4, 5, 6, 7, 8, 9, 10];
    const s1 = shuffleDeck([...base], makeRng(99));
    const s2 = shuffleDeck([...base], makeRng(99));
    expect(s1).toEqual(s2);
    expect([...s1].sort((x, y) => x - y)).toEqual(base); // permutation intact
  });

  it('newDuel with the same seed produces identical opening hands and decks', () => {
    const d1 = newDuel(Game.Yugi, Game.Kaiba, Game.Yugi, null, 4242);
    const d2 = newDuel(Game.Yugi, Game.Kaiba, Game.Yugi, null, 4242);
    const p1a = d1.players.get(Game.Yugi)!;
    const p1b = d2.players.get(Game.Yugi)!;
    expect(p1a.hand.map((c) => c.id)).toEqual(p1b.hand.map((c) => c.id));
    expect(p1a.deck).toEqual(p1b.deck);
    const p2a = d1.players.get(Game.Kaiba)!;
    const p2b = d2.players.get(Game.Kaiba)!;
    expect(p2a.hand.map((c) => c.id)).toEqual(p2b.hand.map((c) => c.id));
    expect(p2a.deck).toEqual(p2b.deck);
  });

  it('newDuel without a seed keeps the state rng undefined (Math.random)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    expect(d.rng).toBeUndefined();
  });

  it('newDuel with a seed stores the rng on the state', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba, Game.Yugi, null, 7);
    expect(typeof d.rng).toBe('function');
  });

  it('exposes its 32-bit state so a checkpoint can resume the exact sequence', () => {
    const a = makeRng(777);
    a();
    a();
    const saved = a.state;
    const resumed = makeRng(saved);
    expect([a(), a(), a()]).toEqual([resumed(), resumed(), resumed()]);
  });
});
