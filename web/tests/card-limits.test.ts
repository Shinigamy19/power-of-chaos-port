import { describe, it, expect } from 'vitest';
import { maxCopiesForGame, FORBIDDEN, JOEY_FORBIDDEN } from '../src/card-limits';

describe('máximas copias por juego (editor del original)', () => {
  it('applies the base table for yugi/kaiba', () => {
    expect(maxCopiesForGame('yugi', 1010)).toBe(1); // Pot of Greed
    expect(maxCopiesForGame('kaiba', 968)).toBe(1); // Graceful Charity
    expect(maxCopiesForGame('yugi', 1157)).toBe(2);
    expect(maxCopiesForGame('yugi', 999)).toBe(3); // cualquiera fuera de la tabla
  });

  it('forbids the old forbidden ids and honours the native flag override', () => {
    for (const id of FORBIDDEN) expect(maxCopiesForGame('yugi', id)).toBe(0);
    expect(maxCopiesForGame('yugi', 1010, { limitFlags: 1 })).toBe(3); // bit 0 levanta la tabla
    expect(maxCopiesForGame('yugi', 1010, { limitFlags: 2 })).toBe(1);
  });

  it('uses the joey rules, including the +0x10ee byte and its own 2-copy set', () => {
    expect(maxCopiesForGame('joey', 1106)).toBe(1); // bloque nativo no disponible
    expect(maxCopiesForGame('joey', 1106, { joeyBlockByte: 3 })).toBe(0);
    expect(maxCopiesForGame('joey', 968)).toBe(1); // limitada de joey
    expect(maxCopiesForGame('joey', 1163)).toBe(2);
    expect(maxCopiesForGame('joey', 1147)).toBe(3); // 1147 solo es 2 fuera de joey
    expect(maxCopiesForGame('joey', 999)).toBe(3);
    expect(JOEY_FORBIDDEN.has(1106)).toBe(true);
  });
});
