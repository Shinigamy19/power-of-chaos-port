// Selección manual de materiales de fusión (Android FusionSelectionPresenter,
// S21.6). El motor aceita refs físicos (mano o campo); esta selección viene
// pre-rellenada con la sugerencia del motor y se puede alternar por carta.
// Módulo puro, sin DOM.

import type { FusionMaterialRef } from './duel.js';

/** Añade el material o lo quita si ya estaba; nunca supera `need`. */
export function toggleFusionPick(
  chosen: FusionMaterialRef[], material: FusionMaterialRef, need: number,
): FusionMaterialRef[] {
  if (material.index < 0 || need <= 0) return chosen;
  const same = (c: FusionMaterialRef) => c.fromField === material.fromField && c.index === material.index;
  const exists = chosen.some(same);
  if (exists) return chosen.filter((c) => !same(c));
  if (chosen.length >= need) return chosen;
  return [...chosen, material];
}

export function fusionPickReady(chosen: FusionMaterialRef[], need: number): boolean {
  return need > 0 && chosen.length === need;
}

export function fusionPickHint(need: number, count: number): string {
  return `Elegí ${need} material(es): toca tus cartas en la mano o tus monstruos (${count}/${need}).`;
}
