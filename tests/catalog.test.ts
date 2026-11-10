import { describe, it, expect } from 'vitest';
import { decodeCardProps, CardPool, Collection, drawRewards, Game } from '../src/catalog';

describe('catalog T2 RED', () => {
  it('decodes Earthbound Spirit props as in Android', () => {
    const p = decodeCardProps(0xA83064C8);
    expect(p.level).toBe(4);
    expect(p.typeCode).toBe(0x03);
    expect(p.atk).toBe(500);
    expect(p.def).toBe(2000);
    expect(p.attributeRaw).toBe(5);
    expect(p.isMonster).toBe(true);
  });

  it('pool enforces forward-only membership', () => {
    const pool = new CardPool([
      { id: 1, games: 0b111 },
      { id: 2, games: 0b110 },
      { id: 3, games: 0b100 },
    ]);
    expect(pool.contains(Game.Yugi, 1)).toBe(true);
    expect(pool.contains(Game.Kaiba, 1)).toBe(true);
    expect(pool.contains(Game.Yugi, 2)).toBe(false);
    expect(pool.contains(Game.Kaiba, 2)).toBe(true);
    expect(pool.contains(Game.Kaiba, 3)).toBe(false);
    expect(pool.contains(Game.Joey, 3)).toBe(true);
  });

  it('collection saturates and roundtrips', () => {
    const c = new Collection();
    c.add(379);
    expect(c.copies(379)).toBe(1);
    const r = Collection.fromBytes(c.toBytes());
    expect(r.copies(379)).toBe(1);
  });

  it('rewards are distinct without duplicates within one set', () => {
    const pool = new CardPool([
      { id: 1, games: 0b111 },
      { id: 2, games: 0b111 },
      { id: 3, games: 0b111 },
      { id: 4, games: 0b100 },
    ]);
    const out = drawRewards(Game.Yugi, pool, 3, () => 0.0);
    expect(new Set(out).size).toBe(3);
    expect(out).not.toContain(4);
  });
});
