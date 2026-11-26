// Pie de la vista ampliada de carta de la colección (Android CollectionActivity
// showBigCard / CardMagnifier). Puro, sin DOM.

export const GAME_LABELS = ['Yugi', 'Kaiba', 'Joey'] as const;

/** "Poseídas: N · Disponible en: Yugi, Kaiba" (o los textos del port Android). */
/** Pie de la vista ampliada en el editor de mazo (DeckEditorActivity.showBigCard). */
export function deckMagnifierFooter(owned: number, inDeck: number): string {
  return `Poseídas: ${owned} · En el mazo: ${inDeck}`;
}

export function collectionFooter(copies: number, mask: number, currentGame: number): string {
  const games = GAME_LABELS.filter((_, bit) => (mask & (1 << bit)) !== 0);
  const available = games.length ? games.join(', ') : 'Ningún juego conocido';
  const unavailable = (mask & (1 << currentGame)) === 0 ? ` · No disponible en ${GAME_LABELS[currentGame]}` : '';
  return `Poseídas: ${copies}${unavailable} · Disponible en: ${available}`;
}
