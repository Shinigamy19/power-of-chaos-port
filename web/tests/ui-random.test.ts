import { describe, it, expect } from 'vitest';
import { UiRandom, UNSEEDED, drawMod, seedShared, draw, sharedSeed } from '../src/ui-random';

/** Carga el estado con init_genrand (el init ESTÁNDAR de MT19937) para cotejar el vector canónico. */
function seedStandard(r: UiRandom, seed: number): void {
  const s = r as unknown as { mt: number[]; index: number };
  s.mt[0] = seed >>> 0;
  for (let i = 1; i < 624; i++) {
    s.mt[i] = (Math.imul(1812433253, s.mt[i - 1] ^ (s.mt[i - 1] >>> 30)) + i) >>> 0;
  }
  s.index = 624;
}

describe('ui random (MT19937 del original)', () => {
  it('matches the canonical MT19937 vector (seed 5489)', () => {
    const r = new UiRandom();
    seedStandard(r, 5489);
    expect(r.next()).toBe(3499211612);
    expect(r.next()).toBe(581869302);
    expect(r.next()).toBe(3890346734);
  });

  it('is deterministic for the Knuth LCG init and stays in 32-bit range', () => {
    const a = new UiRandom(12345);
    const b = new UiRandom(12345);
    for (let i = 0; i < 8; i++) {
      const v = a.next();
      expect(v).toBe(b.next());
      expect(v).toBeGreaterThanOrEqual(0);
      expect(v).toBeLessThanOrEqual(0xffffffff);
    }
    expect(new UiRandom(12345).next()).not.toBe(new UiRandom(54321).next());
  });

  it('matches the reference GDScript sequence for seed 12345 (run in Godot)', () => {
    // ui_random.gd original ejecutado en Godot 4.3 headless: misma secuencia.
    const r = new UiRandom(12345);
    const out = Array.from({ length: 8 }, () => r.next());
    expect(out).toEqual([
      3490534064, 556046109, 1094189687, 3331274444,
      114426109, 2553628056, 2859739153, 3374799294,
    ]);
  });

  it('auto-seeds with 0x1105 when unseeded (531140)', () => {
    const unseeded = new UiRandom();
    expect((unseeded as unknown as { index: number }).index).toBe(UNSEEDED);
    const auto = unseeded.next();
    expect(auto).toBe(new UiRandom(0x1105).next());
  });

  it('draw_mod(0) is 0 without consuming the generator', () => {
    seedShared(7);
    expect(sharedSeed).toBe(7);
    expect(drawMod(0)).toBe(0);
    const first = draw();
    seedShared(7);
    expect(drawMod(10)).toBe(first % 10);
  });
});
