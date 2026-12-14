/**
 * Limpieza al importar un mazo, antes de reemplazar el editor (reference
 * `native_deck_import.gd`, Y540450/Ka542b20/Jo5bea80). Quita por intercambio
 * con la última carta, recorriendo main, fusion y side EN ESE ORDEN: el orden
 * resultante depende de ese recorrido y se reproduce igual.
 */

import { maxCopiesForGame, type NativeLimitFlags } from './card-limits.js';

/**
 * Joey 44a550 -> 5bea80 (reference `native_deck_startup.gd`): poda el mazo
 * existente con las reglas de importación y los límites de Joey, sin regalar
 * cartas.
 */
export function resolveJoeyDeck(
  deck: DeckZones,
  collection: Record<string, number>,
  native: NativeLimitFlags,
  variants: readonly (readonly number[])[],
  cardById: (id: number) => CardInfo | null,
): FilterResult {
  return filterDeck(deck, 'joey', collection, (id) => maxCopiesForGame('joey', id, native), variants, cardById);
}

export interface DeckZones {
  main: number[];
  side: number[];
  fusion: number[];
}

export interface FilterResult {
  deck: DeckZones;
  removed: Record<number, number>;
}

export interface CardInfo {
  /** Máscara de packs donde aparece la carta (bit 0 yugi, bits 0-1 kaiba, 0-2 joey). */
  pack: number;
}

const PACK_MASK: Record<string, number> = { yugi: 1, kaiba: 3, joey: 7 };
const FUSION_ALIAS_IDS = [14, 2014, 68, 2068];

export function filterDeck(
  deck: DeckZones,
  game: string,
  collection: Record<string, number>,
  limit: (id: number) => number,
  variants: readonly (readonly number[])[],
  cardById: (id: number) => CardInfo | null,
): FilterResult {
  const pending: DeckZones = { main: [...deck.main], side: [...deck.side], fusion: [...deck.fusion] };
  const accepted: DeckZones = { main: [], side: [], fusion: [] };
  const removed: Record<number, number> = {};
  const mask = PACK_MASK[game] ?? 1;
  const count = (zone: keyof DeckZones, id: number): number => {
    let n = 0;
    for (const v of accepted[zone]) if (v === id) n++;
    return n;
  };
  for (const zone of ['main', 'fusion', 'side'] as const) {
    let i = 0;
    while (i < pending[zone].length) {
      const id = Math.trunc(pending[zone][i]);
      const card = cardById(id);
      let used = count('main', id) + count('side', id) + count('fusion', id);
      for (const group of variants) {
        if (!group.includes(id)) continue;
        for (const alias of group) {
          if (alias === id) continue;
          used += FUSION_ALIAS_IDS.includes(id)
            ? count('fusion', alias)
            : count('main', alias) + count('side', alias);
        }
        break;
      }
      const owned = (collection[String(id)] ?? 0) & 255;
      const usable = card !== null && (card.pack & mask) !== 0;
      if (!usable || used >= limit(id) || count(zone, id) >= owned) {
        removed[id] = (removed[id] ?? 0) + 1;
        pending[zone][i] = pending[zone][pending[zone].length - 1];
        pending[zone].pop();
      } else {
        accepted[zone].push(id);
        i += 1;
      }
    }
  }
  return { deck: accepted, removed };
}
