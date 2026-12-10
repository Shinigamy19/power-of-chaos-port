import { describe, it, expect } from 'vitest';
import { filterDeck, resolveJoeyDeck, type CardInfo, type DeckZones } from '../src/deck-import-filter';

const zones = (main: number[], fusion: number[] = [], side: number[] = []): DeckZones => ({ main, side, fusion });
const cards = (map: Record<number, CardInfo>) => (id: number) => map[id] ?? null;
const anyPack = () => ({ pack: 7 });
const noVariants: readonly (readonly number[])[] = [];

describe('deck import filter (native_deck_import.gd)', () => {
  it('removes unknown cards and cards not in the game pack', () => {
    const byId = cards({ 1: { pack: 1 }, 2: { pack: 2 }, 3: { pack: 7 } });
    const res = filterDeck(zones([1, 2, 3, 99]), 'yugi', { '1': 3, '2': 3, '3': 3 }, () => 3, noVariants, byId);
    // yugi mask = 1: pack 2 no entra; 99 no existe
    expect(res.deck.main).toEqual([1, 3]);
    expect(res.removed).toEqual({ 2: 1, 99: 1 });
    // kaiba mask = 3 sí acepta el pack 2
    const kaiba = filterDeck(zones([2]), 'kaiba', { '2': 3 }, () => 3, noVariants, byId);
    expect(kaiba.deck.main).toEqual([2]);
  });

  it('respects the limit, the collection count and counts across zones', () => {
    const byId = cards({ 1: { pack: 7 }, 2: { pack: 7 } });
    const res = filterDeck(zones([1, 1], [], [1]), 'yugi', { '1': 3 }, (id) => (id === 1 ? 1 : 3), noVariants, byId);
    expect(res.deck.main).toEqual([1]);
    expect(res.deck.side).toEqual([]);
    expect(res.removed).toEqual({ 1: 2 });

    const owned = filterDeck(zones([2, 2, 2]), 'yugi', { '2': 1 }, () => 3, noVariants, byId);
    expect(owned.deck.main).toEqual([2]);
    expect(owned.removed).toEqual({ 2: 2 });
  });

  it('counts alias variants: fusion copies only for the fusion alias ids', () => {
    const byId = cards({ 14: { pack: 7 }, 2014: { pack: 7 }, 68: { pack: 7 }, 2068: { pack: 7 } });
    const variants = [[14, 2014], [68, 2068]] as const;
    // 14 en fusion ya aceptada: el alias 2014 también cuenta para el límite.
    const res = filterDeck(zones([], [2014, 14]), 'yugi', { '14': 3, '2014': 3 }, () => 1, variants, byId);
    expect(res.deck.fusion).toEqual([2014]);
    expect(res.removed).toEqual({ 14: 1 });
  });

  it('removes by swapping with the last card (exact resulting order)', () => {
    const byId = cards({ 2: { pack: 7 }, 3: { pack: 7 } });
    // índice 0 desconocido: se reemplaza por la ÚLTIMA carta y se popea
    const res = filterDeck(zones([99, 2, 3]), 'yugi', { '2': 3, '3': 3 }, () => 3, noVariants, byId);
    expect(res.deck.main).toEqual([3, 2]);
  });

  it('prunes a joey deck with his own limits (native_deck_startup)', () => {
    const byId = cards({ 1106: { pack: 7 }, 968: { pack: 7 }, 999: { pack: 7 } });
    const res = resolveJoeyDeck(zones([1106, 1106, 968, 968, 999]), { '1106': 3, '968': 3, '999': 3 }, { joeyBlockByte: 1 }, noVariants, byId);
    // 1106 prohibida (byte nativo set), 968 limitada a 1, 999 libre
    expect(res.deck.main).toEqual([999, 968]);
    expect(res.removed).toEqual({ 1106: 2, 968: 1 });
  });

  it('walks main, then fusion, then side', () => {
    const byId = cards({ 1: { pack: 7 } });
    const res = filterDeck(zones([1], [1], [1]), 'yugi', { '1': 2 }, () => 2, noVariants, byId);
    // límite 2: main y fusion aceptan, side queda fuera por las copias ya usadas
    expect(res.deck.main).toEqual([1]);
    expect(res.deck.fusion).toEqual([1]);
    expect(res.deck.side).toEqual([]);
    expect(res.removed).toEqual({ 1: 1 });
  });
});
