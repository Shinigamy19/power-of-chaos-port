// Textos del prompt de flip (Android DialogText / showWindowPopup).
// Son los strings del propio juego, no redacción inventada.

export const DESIGNATE_TARGET = 'Designa la carta que deseas como objetivo.';
export const DESIGNATE_TO_DESTROY = 'Designa al monstruo que deseas destruir.';

/** Man-Eater Bug 500 pide destruir; el resto pide designar objetivo. */
export function flipPrompt(cardId: number): string {
  return cardId === 500 ? DESIGNATE_TO_DESTROY : DESIGNATE_TARGET;
}
