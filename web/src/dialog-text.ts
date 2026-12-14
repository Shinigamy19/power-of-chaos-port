// Textos de los prompts enmarcados del original (Android DialogText.kt,
// verbatim de los videos 06-02-49 / 06-05-40 / 12-44-46). Puro, sin DOM.

export const DIALOG = {
  reviveTarget: 'Selecciona en la lista la carta que deseas designar como objetivo.',
  position: 'Selecciona la posición de visualización de la carta.',
  firstOwn: 'Designa al primero de tus monstruos.',
  secondOwn: 'Designa al segundo de tus monstruos.',
  // Verbatim EXE dlg_textspa ids 0x3/0x4/0x5 (tributary choosers).
  firstTribute: 'Selecciona el primer monstruo como Tributo.',
  secondTribute: 'Selecciona el segundo monstruo como Tributo.',
  oneTribute: 'Selecciona un monstruo como Tributo.',
  // Verbatim EXE dlg_textspa id 0xe8: upkeep-LP payment prompt for a
  // continuous effect (e.g. Messenger of Peace / Fairy Box maintenance).
  upkeepLp: 'Para mantener a @2%s@0en el Campo se requieren @3%d LP@0. ¿Deseas pagar esta cantidad?',
  handPick: 'Selecciona una carta desde la mano de tu adversario.', // id 0xf4
  // Verbatim EXE dlg_textspa ids 0x9 / 0x1d: optional LP-payment prompts.
  payLpLookAtHand: '¿Deseas pagar @3500LP@ para ver la mano de tu adversario?',
  payLpGeneric: '¿Deseas pagar @32000LP@0?',
  // Verbatim EXE dlg_textspa id 0x18: revive-from-graveyard cost prompt.
  reviveFromGraveLp: '@2%s@0 ha sido enviado al Cementerio. ¿Deseas pagar @2500LP@0 para regresarlo a tu Baraja?',
  // Verbatim search/list prompts from the EXE dlg_textspa table, ids in comments.
  deckSearchMonster: 'Selecciona en la lista un monstruo para agregarlo a tu mano desde tu Baraja.', // 0x16
  specialFromDeckOrHand: 'Selecciona en la lista el monstruo al que quieres hacer Llamada Especial desde tu Baraja o tu mano.', // 0x19
  specialFromFusionDeck: 'Selecciona en la lista el monstruo al que quieres hacer Llamada Especial desde tu Baraja de Fusión.', // 0x1a
  toGraveFromFusionDeck: 'Selecciona en la lista al monstruo que deseas enviar al Cementerio desde tu Baraja de Fusión.', // 0x1b
  specialFromDeckToField: 'Selecciona en la lista el monstruo al cual deseas hacer la Llamada Especial desde tu Baraja y colocarlo en el Campo.', // 0x30
  deckSearchCard: 'Selecciona en la lista la carta que deseas agregar de tu Baraja a tu mano.', // 0x33
  deckSearchSpell: 'Selecciona en la lista la carta Mágica que deseas agregar a tu mano desde la Baraja.', // 0x3c
  equipHostPrompt: 'Selecciona al monstruo que deseas equipar con %s.', // 0x43
  graveRemovePrompt: 'Selecciona en la lista la carta que deseas retirar del Cementerio.', // 0x56
  fusionMaterialPrompt: 'Selecciona en la lista el monstruo que deseas agregar a tu mano como monstruo material de Fusión.', // 0x58
  removedToGravePrompt: 'Selecciona en la lista la carta fuera de juego que deseas devolver al Cementerio.', // 0x5a
  // Verbatim phase-button / chain labels from the exe table.
  standbyComplete: '¿Completar la @2Standby Phase@0?', // 0xe7
  enterBattle: 'Entrar en @3Battle Phase@0', // 0x136
  continueBattle: 'Continuar Battle Phase', // 0x138
  continueMain: 'Continuar Main Phase', // 0x139
  advanceMain2: 'Avanzar a la Main Phase 2', // 0x13a
  chainResolving: 'Cadena: Resolviendo', // 0x3f3
  // Verbatim special-summon / control-transfer prompts from the exe table.
  specialSummonPrompt: '¿Deseas una Llamada Especial @2%s@0 para el Campo?', // 0xd
  specialNextStandbyLp: '¿Deseas pagar @31000LP@0 para la Llamada Especial @2%s@0en tu próxima Standby Phase?', // 0x48
  transferControlLp: '¿Deseas pagar @3500LP@0 y transferir a tu adversario el control de %s?', // 0xe4
  // Verbatim dlg_textspa row 0xf7, the only chooser dialog id proven so far
  // (type-6 setter FUN_00540d60 at 0x57b1dd / 0x57bdee). Card attribution is
  // NOT proven; shown here as a table entry only.
  displayPositionPrompt: 'Selecciona la posición de visualización de la carta.', // 0xf7
  rivalToDestroy: 'Designa al monstruo del adversario que deseas destruir.',
  designateTarget: 'Designa la carta que deseas como objetivo.',
  // String verbatim de la tabla dlg_textspa del exe (fila 0x8a). ATENCION (L58):
  // el 0x8a que encola FUN_0054e850 es un ID DE EVENTO de replay, NO un id de
  // dlg_textspa; la atribucion de este texto a la carta 1074 NO esta probada.
  // Se usa porque es texto del juego y sustituye un placeholder inventado,
  // pero no se presenta como confirmado por el binario.
  equipMoveTarget: "Designa a un monstruo para cambiar lugares como objetivo para '%s'.",
  designateToDestroy: 'Designa al monstruo que deseas destruir.',
  // Verbatim de 12-44-46, incluye el typo "realizado" del original.
  summonTrapPrompt: '¡Tu adversario realizado una Llamada a un monstruo con éxito! ¿Deseas activar una carta de Juego Rápido, Mágica o de Trampa?',
  fusionTarget: 'Selecciona en la lista el Monstruo de Fusión al que deseas hacer la Llamada Especial.',
  fusionMaterials: 'Selecciona los 2 monstruos que deseas usar como material de Fusión.',
} as const;

/** DialogText.tribute(count): el singular es verbatim del video; el plural es concordancia natural. */
export function tributePrompt(count: number): string {
  return count === 1
    ? 'Para Llamar a este monstruo se requiere 1 Tributo. ¿Deseas Llamar?'
    : `Para Llamar a este monstruo se requieren ${count} Tributos. ¿Deseas Llamar?`;
}

/** Texto del paso de Ataque dos puntas (1005). */
export function twoProngedPrompt(step: number): string {
  return step === 0 ? DIALOG.firstOwn : step === 1 ? DIALOG.secondOwn : DIALOG.rivalToDestroy;
}
