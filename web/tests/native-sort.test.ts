import { describe, it, expect } from 'vitest';
import { sortRecords, sortJoey } from '../src/native-sort';

const KEYS = [5, 3, 8, 3, 9, 1, 3, 7, 2, 8, 0, 4, 6, 3, 8, 2, 1, 9, 5, 0];
const mk = () => KEYS.map((k, t) => ({ k, t }));

// Valores de referencia del native_card_sort.gd original corrido en Godot 4.3.
describe('native card sort (quicksort inestable del original)', () => {
  it('sort_records reproduces the original permutation', () => {
    const items = mk();
    sortRecords(items, (v) => v.k);
    expect(items.map((v) => v.t)).toEqual([10, 19, 5, 16, 8, 15, 13, 6, 1, 3, 11, 0, 18, 12, 7, 9, 2, 14, 4, 17]);
    for (let i = 1; i < items.length; i++) expect(items[i].k).toBeGreaterThanOrEqual(items[i - 1].k);
  });

  it('sort_joey reproduces the original permutation (different from the default)', () => {
    const items = mk();
    sortJoey(items, (v) => v.k);
    expect(items.map((v) => v.t)).toEqual([10, 19, 16, 5, 8, 15, 3, 6, 13, 1, 11, 0, 18, 12, 7, 2, 14, 9, 17, 4]);
    for (let i = 1; i < items.length; i++) expect(items[i].k).toBeGreaterThanOrEqual(items[i - 1].k);
  });

  it('copes with ranges and already sorted or tiny inputs', () => {
    const single = [{ k: 1 }];
    sortRecords(single, (v) => v.k);
    expect(single).toHaveLength(1);
    const items = mk();
    sortRecords(items, (v) => v.k, 4, 12); // rango parcial
    expect(items.slice(4, 13).map((v) => v.k)).toEqual([...items.slice(4, 13).map((v) => v.k)].sort((a, b) => a - b));
    const sorted = [0, 1, 2, 3, 4, 5, 6, 7, 8, 9].map((k) => ({ k }));
    sortRecords(sorted, (v) => v.k);
    expect(sorted.map((v) => v.k)).toEqual([0, 1, 2, 3, 4, 5, 6, 7, 8, 9]);
  });
});
