// Power of Chaos — card effect registry (era 2003), TypeScript puro.
// Port independiente de poc::duel::EffectTable (effects.hpp/effects.cpp del
// port Android). Sin WASM, sin reutilizar C++: misma semántica, código nuevo.
// Superficie: power-of-chaos-web/src/effects.ts — disjunta de power-of-chaos-android/.

/** Cuándo puede dispararse un efecto (mismos valores y reglas que el original). */
export const EffectTiming = {
  /** Magia normal activada desde la mano, solo Main Phase. */
  Ignition: 'Ignition',
  /** Trampa seteada que se activa tras una invocación del oponente (Trap Hole). */
  OnSummon: 'OnSummon',
  /** Trampa seteada que se activa cuando el oponente declara un ataque (Mirror Force). */
  OnAttackDeclared: 'OnAttackDeclared',
  /** Efecto de monstruo que se ofrece tras ser destruido (Sangan). */
  OnDestroyedSelf: 'OnDestroyedSelf',
  /** Efecto FLIP que resuelve al flip-summon o al ser volteado por ataque. */
  OnFlipSelf: 'OnFlipSelf',
  /** El monstruo fue atacado; resuelve después del daño (Wall of Illusion). */
  OnAttackedSelf: 'OnAttackedSelf',
  /** "cuando esta carta es enviada al Cementerio por batalla". */
  OnBattleDestroyedSelf: 'OnBattleDestroyedSelf',
  /** "cuando esta carta es invocada (excluye Invocación Especial)". */
  OnSummonedSelf: 'OnSummonedSelf',
  /** Cambio de posición propietario-elijo (Crass/Dream Clown). */
  OnToAttackSelf: 'OnToAttackSelf',
  OnToDefenseSelf: 'OnToDefenseSelf',
  /** Efecto de monstruo activado desde el campo en Main Phase (Cannon Soldier). */
  OnFieldIgnition: 'OnFieldIgnition',
  /** "durante cada Standby Phase de tu oponente" (Aqua Spirit, Garuda). */
  OnOpponentStandby: 'OnOpponentStandby',
  /** Contra-magia: trampa seteada que responde a un hechizo activado (Magic Jammer).
   *  REA: handler 0x55aa80, pre 0x553490, pending type 0x16 (duel-effects-re.md:545,554). */
  OnSpellActivation: 'OnSpellActivation',
  /** Contra-trampa anidada: Seven Tools 1030 responde a una trampa activada (REA 0x553520). */
  OnTrapActivation: 'OnTrapActivation',
  /** Trampa normal seteada activada manualmente en la Main Phase del dueño (Call of the Haunted, Jar of Greed). */
  OnMainPhaseTrap: 'OnMainPhaseTrap',
  /** Ventana de respuesta S23: el no-activador responde con Magic Jammer/Seven Tools antes de que la activación resuelva. REA S23 (duel.cpp:3865). */
  ResponseWindow: 'ResponseWindow',
} as const;
export type EffectTiming = (typeof EffectTiming)[keyof typeof EffectTiming];

/** Vocabulario fijo de operaciones que el motor entiende. */
export const OpKind = {
  Draw: 'Draw',
  DestroyAllMonsters: 'DestroyAllMonsters',
  DestroyOpponentMonsters: 'DestroyOpponentMonsters',
  DestroySummonedMonster: 'DestroySummonedMonster',
  SpecialSummonFromGraveyard: 'SpecialSummonFromGraveyard',
  /** Ficha de ovejas de Scapegoat (id 1922): se invoca en Defensa en la primeira zona libre. */
  SpecialSummonToken: 'SpecialSummonToken',
  SearchDeckById: 'SearchDeckById',
  DiscardRandom: 'DiscardRandom',
  DiscardHandDraw: 'DiscardHandDraw',
  AttackLock: 'AttackLock',
  RemoveFaceDownOpponent: 'RemoveFaceDownOpponent',
  SearchDeckByMaxAtk: 'SearchDeckByMaxAtk',
  DestroyStrongestOpponentMonster: 'DestroyStrongestOpponentMonster',
  ReturnStrongestOpponentToHand: 'ReturnStrongestOpponentToHand',
  ReturnFirstSpellFromGyToHand: 'ReturnFirstSpellFromGyToHand',
  DestroyAllSpellTraps: 'DestroyAllSpellTraps',
  DestroyOwnStrongestAndBurnBoth: 'DestroyOwnStrongestAndBurnBoth',
  DestroyRandomSetSpellTrap: 'DestroyRandomSetSpellTrap',
  CancelPendingAttack: 'CancelPendingAttack',
  BurnAttackerOwner: 'BurnAttackerOwner',
  DestroyOpponentSpellTraps: 'DestroyOpponentSpellTraps',
  ReturnFirstTrapFromGyToHand: 'ReturnFirstTrapFromGyToHand',
  DestroyOwnWeakestMonsters: 'DestroyOwnWeakestMonsters',
  DestroyFirstOpponentSpell: 'DestroyFirstOpponentSpell',
  ReturnAllSpellTrapsToHand: 'ReturnAllSpellTrapsToHand',
  ReturnGraveyardMonstersToHand: 'ReturnGraveyardMonstersToHand',
  TakeControlOfStrongestOpponentMonster: 'TakeControlOfStrongestOpponentMonster',
  DestroyLowestAtkOpponentFaceUp: 'DestroyLowestAtkOpponentFaceUp',
  GainLife: 'GainLife',
  /** Dado de 6 caras: `param` puntos por pip, + sobre el bando propio o - sobre el rival. */
  RollDiceBoost: 'RollDiceBoost',
  /** Coste de activación (Premature Burial): se paga ANTES del resto del efecto. */
  PayLife: 'PayLife',
  ShieldBattleDamageThisTurn: 'ShieldBattleDamageThisTurn',
  BoostOwnMonsterAtk: 'BoostOwnMonsterAtk',
  BoostOwnMonsterDef: 'BoostOwnMonsterDef',
  ReturnAttackerToHand: 'ReturnAttackerToHand',
  LockAttackerWhileFaceUp: 'LockAttackerWhileFaceUp',
  DestroyFaceUpTrap: 'DestroyFaceUpTrap',
  RevealAllFaceDown: 'RevealAllFaceDown',
  /** Ceasefire 1150: flip todos los boca abajo SIN disparar Flip + 500 LP por monstruo de efecto. */
  Ceasefire: 'Ceasefire',
  DealDamage: 'DealDamage',
  SpecialSummonFromDeckByAttribute: 'SpecialSummonFromDeckByAttribute',
  SpecialSummonSameNameFromDeck: 'SpecialSummonSameNameFromDeck',
  SearchDeckByKind: 'SearchDeckByKind',
  OfferOwnMonsters: 'OfferOwnMonsters',
  /** Card 1059 "Comparta el dolor" (Share the Pain): one monster per side is
   *  tributed. The human's pick reuses the OfferOwnMonsters-style own-zone mask;
   *  the opponent's monster is auto-picked by the engine. */
  OfferBothSidesOneMonster: 'OfferBothSidesOneMonster',
  DealDamageHalfOfferedAtk: 'DealDamageHalfOfferedAtk',
  LockOpponentMonster: 'LockOpponentMonster',
  RescueBattleDead: 'RescueBattleDead',
  ChangeRivalPosition: 'ChangeRivalPosition',
  EquipRivalMonster: 'EquipRivalMonster',
  BoostSelfOnFlip: 'BoostSelfOnFlip',
  CoinEffect: 'CoinEffect',
  FlipAllFaceDownMonsters: 'FlipAllFaceDownMonsters',
  RevealRivalFaceDown: 'RevealRivalFaceDown',
  DoubleOwnAtk: 'DoubleOwnAtk',
  ReviveBothGraveyards: 'ReviveBothGraveyards',
  DiscardEachOtherHand: 'DiscardEachOtherHand',
  /** D11: Magic-Arm Shield 990 — control temporal del rival NO atacante, sin bind/equip. */
  TakeControlOtherOpponentMonster: 'TakeControlOtherOpponentMonster',
  /** D11 (L81): Beast of Gilfer 1242 — APROXIMACIÓN DOCUMENTADA. La fila
   *  0x5ac6a0 -> máquina de estados 0x560150 mueve LA CARTA MISMA desde el
   *  Cementerio de su controlador a una zona S/T libre como equip de un
   *  monstruo boca arriba de CUALQUIER lado (filtro 0x54fc80, bind 0x54e730).
   *  Copia de stats, reflejo de daño y redirección de destrucción están SIN
   *  decodificar; el elegidor (0x57a060/0x579890) sólo está parcial. El texto
   *  de la carta NO es evidencia. Los ports no pueden activar desde el Cementerio:
   *  se activa desde la MANO por activateHandSpell. La carta se guarda en
   *  `held` (almacenamiento estilo Relinquished) sin NINGUNA de esas tres
   *  mecánicas; una zona S/T libre es sólo precondición, no se ocupa. */
  EquipSelfAsHeldMonster: 'EquipSelfAsHeldMonster',
  /** Carta 1074 "Sastre del inconstante" (tutorial 4 de Kaiba). Fila 0x5abed8 ->
   *  handler FUN_0055c080 (0x55c080-0x55c17e), filtro FUN_00550b10: un equip
   *  propio con huésped actual boca arriba y un huésped DIFERENTE válido en
   *  cualquier campo; las acciones 0x8a/0x84 reatan ESE equip y los stats se
   *  recalculan por el pipeline normal. La ventana de respuesta exacta del
   *  EXE (flags +4 & 4 == 0, +0xa & 7 == 2) está SIN decodificar: el port la
   *  aproxima como Ignition desde la mano con el elegidor compartido
   *  1 + lado*5 + zona, y auto-elige el PRIMER equip propio con huésped
   *  diferente válido (el EXE enumera equips con su propio elegidor).
   *  EffectTarget::Both sólo nombra el pool de lados; el op lee el huésped
   *  elegido del `choice` de activateHandSpell. */
  MoveEquipToMonster: 'MoveEquipToMonster',
  /** Carta 170 "Ojo grande" (tutorial 2 de Kaiba, log L52). Handler 0x555d30:
   *  muestra las <=5 cartas superiores del mazo y coloca la elegida ARRIBA.
   *  `choice` = 1 + índice entre esas 5 (en el mazo web la cima es el FINAL,
   *  ver drawCards); 0 = no-op (la primera ya está arriba). Fuera de rango =
   *  no-op. El disparo del flip no se localizó (incertidumbre documentada).
   */
  PutDeckCardOnTop: 'PutDeckCardOnTop',
  /** D11 (L90) Needle Worm 561. Handler 0x5578c0: `side = byte[arg+2] & 1` y
   *  0x54f4c0(1 - side, 5, 1) manda las cinco cartas superiores del mazo del
   *  RIVAL a su cementerio (0x54f4c0 recorre los mazos de 0xa120f8, stride
   *  0x355*4, conteo en 0xa11947 + side*0xd54). `param` = cuántas, `target` =
   *  qué mazo. Sin robo, sin Exodia y sin deck-out: moler un mazo corto mueve
   *  lo que haya y la derrota por falta de robo llega con el próximo robo. Los
   *  ids especiales de 0x54f4c0 (0x412, 0xc6, …) NO se modelan (aproximación
   *  documentada). */
  MillTopDeckCards: 'MillTopDeckCards',
  /** D11 (L90) 4-Starred Ladybug of Doom 1338. Handler 0x561500: recorre el
   *  lado RIVAL (1 - (word[arg+2] & 1)) en sus cinco zonas (stride 0x94) y
   *  exige celda ocupada (word[+0xa1195c] & 0xfff != 0), boca arriba
   *  (byte[+0xa11962] & 2), type code ((raw >> 20) & 0x1f) fuera de 0x15..0x18
   *  y NIVEL 4 exacto ((raw >> 25) & 0xf == 4). Cada acierto pasa por
   *  0x555570(side, zone) -> 0x54e250 (destroy, con los casos 0x4d9/0x2f/0x23d/
   *  0x4e9) más 0x56e3b0, que sólo anima. El port reutiliza destroyMonster para
   *  que los disparos OnDestroyedSelf se encolen normalmente. */
  DestroyOpponentLevel4FaceUp: 'DestroyOpponentLevel4FaceUp',
  /** D11 (L91) — la familia de barridos de tablero (main 0x557f60, filtro
   *  0x550660). El handler recorre lado 0..1 x zona 0..4 y destruye toda celda
   *  que el filtro acepte (0x555570 + animación 0x56e3b0). El filtro exige
   *  celda ocupada, BOCA ARRIBA (byte[+0xa11962] & 2), objetivo legal por
   *  0x54f910 (un Dragón boca arriba se salta si hay un Lord of D. 740 boca
   *  arriba en juego) y no inmune a hechizos por 0x54f9f0 (The Legendary
   *  Fisherman 1326 / Deepsea Warrior 1329 con Umi 333 activa), y que la raza
   *  (0x545c40) sea la constante que codifica su jump table. `param` = raza.
   *  Ambos lados se barren y la fila no trae precondición. */
  DestroyAllFaceUpOfRace: 'DestroyAllFaceUpOfRace',
  /** D11 (L91) Eternal Rest 655: mismo barrido, pero la rama 0x550760 acepta
   *  cuando 0x545510(side, zone, 0, 0) > 0, es decir tiene al menos un Equip
   *  Card adosado. Ignora la raza. */
  DestroyAllEquippedMonsters: 'DestroyAllEquippedMonsters',
  /** D11: Equip from trap (1060 Stim-Pack, 657 Metalmorph). Handler 0x555f40:
   *  precondition 0x54fc80 (valid face-up target, equip accepts host, free S/T zone).
   *  Resolve 0x565580: flips trap face-up, binds to host, sets standby counter (1060)
   *  or 0 (657), stays on field (no graveyard), recompute_equips.
   *  Target encoding: 1 + side*5 + zone (own side first, then opponent).
   *  For 1060, standby counter decrements each Standby Phase of OWNER (not host's controller).
   *  For 657, no counter (permanent equip until host leaves/flips down).
   *  For 1550/1313/1540/71: same handler but different op kinds (race/attr/stat rewrite).
   */
  EquipFromTrap: 'EquipFromTrap',
  /** D11: Scroll of Bewitchment 1448. Handler 0x5620d0:
   *  XORs target's attribute with 0x1f (all bits). Precondition: valid face-up target.
   *  No equip, no graveyard, instant effect. Target: 1 + side*5 + zone.
   */
  FlipAttributeXor: 'FlipAttributeXor',
  /** D11: Scapegoat 1902. Handler 0x5603e0 / resolve 0x554600:
   *  Special summons up to 4 Sheep tokens (id 1922) in DEF position
   *  on activator's side. Cannot activate if opponent has Monster Gate / etc.
   *  (precondition 0x554600 checks field space). Each token gets Sheep id 1922.
   */
  SpecialSummonSheepTokens: 'SpecialSummonSheepTokens',
} as const;
export type OpKind = (typeof OpKind)[keyof typeof OpKind];

/** Qué lado/sujeto consume una operación. */
export const EffectTarget = {
  Self: 'Self',
  Opponent: 'Opponent',
  Both: 'Both',
  SummonedMonster: 'SummonedMonster',
  GraveyardMonster: 'GraveyardMonster',
} as const;
export type EffectTarget = (typeof EffectTarget)[keyof typeof EffectTarget];

export interface Operation {
  kind: OpKind;
  param: number;
  target: EffectTarget;
}

/**
 * Precondición de una magia activable desde la mano. Cada campo es un mínimo
 * (0 = sin condición); el default {} conserva el "siempre resuelve" histórico.
 */
export interface EffectRequirement {
  ownMonsters?: number;
  oppMonsters?: number;
  oppSpells?: number;
  ownGyMonsters?: number;
  ownFreeMonsterZones?: number;
  /** LP mínimos para poder pagar el coste (Premature Burial: 801 para pagar 800). */
  ownLpMin?: number;
  anyMonsters?: number;
  /** Ceasefire 1150 (FUN_00554010): monstruos boca abajo en CUALQUIER campo. */
  anyFaceDownMonsters?: number;
  anyGyMonsters?: number;
  forbidFieldCard?: number;
  oppFaceUpMonsters?: number;
  anySpells?: number;
  faceUpTraps?: number;
  battleDeadOwn?: number;
  /** D11 (L81): monstruos BOCARRIBA en cualquier campo (filtro 0x54fc80 de 1242). */
  anyFaceUpMonsters?: number;
  /** D11 (L81): zonas Mágica/Trampa libres propias (1242; sólo se comprueba). */
  ownFreeSpellTrapZones?: number;
  /** Carta 1074 (FUN_0055c080): al menos un equip propio atado a un huésped
   *  boca arriba con otro huésped válido en cualquier campo. Lo enumera
   *  equipTargets(state, owner, 1074), el mismo código que ve el elegidor. */
  ownEquipWithAltHost?: number;
}

export interface CardEffect {
  timing: EffectTiming;
  ops: Operation[];
  requirement?: EffectRequirement;
  /** Contra-magia: niega el hechizo pendiente y va al cementerio. */
  counterSpell?: boolean;
  /** Si se define, solo niega este id de hechizo (White Hole 1019->Dark Hole 335,
   *  Anti Raigeki 1022->Raigeki 336). undefined = cualquier hechizo (Jammer 1029). */
  countersSpellId?: number;
  /** Respuesta táctica NO-negante a un hechizo (Ceasefire 1150 -> Swords 347):
   *  la trampa hace su efecto pero el hechizo NO se niega. REA FUN_0057fb00. */
  tacticalSpellId?: number;
  /** Contra-trampa: paga LP propios al activarse (Seven Tools 1030 = 1000 LP). */
  counterPayLp?: number;
}

function op(kind: OpKind, param = 0, target: EffectTarget = EffectTarget.Self): Operation {
  return { kind, param, target };
}

/** Registry id de carta -> efecto. Copia fiel de EffectTable::builtin(). */
export class EffectTable {
  private effects = new Map<number, CardEffect>();

  find(cardId: number): CardEffect | null {
    return this.effects.get(cardId) ?? null;
  }

  define(cardId: number, effect: CardEffect): void {
    this.effects.set(cardId, effect);
  }

  /** Starter set con los ids reales del catálogo Power of Chaos (1115 cartas). */
  static builtin(): EffectTable {
    const table = new EffectTable();
    // --- Magias (Ignition, activadas desde la mano) ---
    table.define(1010, { timing: EffectTiming.Ignition, ops: [op(OpKind.Draw, 2)] }); // Pot of Greed
    // Prec desde el handler table del original (+c): Dark Hole necesita un
    // monstruo en cualquier campo (0x552390), Raigeki uno rival (0x5523d0),
    // Monster Reborn zona libre + monstruo en algún cementerio + sin 1026.
    table.define(335, {
      timing: EffectTiming.Ignition,
      ops: [op(OpKind.DestroyAllMonsters, 0, EffectTarget.Both)],
      requirement: { anyMonsters: 1 },
    }); // Dark Hole
    table.define(336, {
      timing: EffectTiming.Ignition,
      ops: [op(OpKind.DestroyOpponentMonsters, 0, EffectTarget.Opponent)],
      requirement: { oppMonsters: 1 },
    }); // Raigeki
    // Fissure: handler 0x559cf0, filter 0x5509f0 (monstruo rival boca arriba);
    // toma el de menor ATK sin elección del jugador.
    table.define(1001, {
      timing: EffectTiming.Ignition,
      ops: [op(OpKind.DestroyLowestAtkOpponentFaceUp, 0, EffectTarget.Opponent)],
      requirement: { oppFaceUpMonsters: 1 },
    }); // Fissure
    // Curas (handler 0x556a30 compartido; montos del texto de la carta).
    table.define(338, { timing: EffectTiming.Ignition, ops: [op(OpKind.GainLife, 500)] }); // Red Medicine
    table.define(339, { timing: EffectTiming.Ignition, ops: [op(OpKind.GainLife, 600)] }); // Goblin's Secret Remedy
    table.define(341, { timing: EffectTiming.Ignition, ops: [op(OpKind.GainLife, 1000)] }); // Dian Keto
    // Upstart Goblin (handler 0x55bcb0, core effects.cpp:244-246): roba 1 para
    // quien activa y luego el RIVAL gana 1000 LP (no se cura quien activa).
    table.define(1065, {
      timing: EffectTiming.Ignition,
      ops: [op(OpKind.Draw, 1, EffectTarget.Self), op(OpKind.GainLife, 1000, EffectTarget.Opponent)],
    }); // Upstart Goblin
    // Premature Burial (core effects.cpp:212-221): paga 800 LP y revive el
    // primer monstruo propio del cementerio. Requiere monstruo, zona libre y
    // 801+ LP para poder pagar.
    table.define(1160, {
      timing: EffectTiming.Ignition,
      ops: [op(OpKind.PayLife, 800, EffectTarget.Self), op(OpKind.SpecialSummonFromGraveyard, 0, EffectTarget.GraveyardMonster)],
      requirement: { ownGyMonsters: 1, ownFreeMonsterZones: 1, ownLpMin: 801 },
    }); // Premature Burial
    // Scapegoat (core effects.cpp:419-430): 4 Sheep Tokens (1922) in Defense
    // + 1-turn attack lock; requires 4 free monster zones.
    table.define(1902, {
      timing: EffectTiming.Ignition,
      ops: [
        op(OpKind.SpecialSummonToken, 0, EffectTarget.Self),
        op(OpKind.SpecialSummonToken, 0, EffectTarget.Self),
        op(OpKind.SpecialSummonToken, 0, EffectTarget.Self),
        op(OpKind.SpecialSummonToken, 0, EffectTarget.Self),
        op(OpKind.AttackLock, 1, EffectTarget.Self),
      ],
      requirement: { ownFreeMonsterZones: 4 },
    }); // Scapegoat
    // Monstruos que traen otro al morir en batalla (handler 0x55cfe0,
    // ATK <= 1500, uno por atributo: Tierra 5, Fuego 4, Luz 1, Agua 3,
    // Viento 6, Oscuro 2).
    table.define(1108, { timing: EffectTiming.OnBattleDestroyedSelf, ops: [op(OpKind.SpecialSummonFromDeckByAttribute, 5 * 1000 + 150)] }); // Giant Rat
    table.define(1110, { timing: EffectTiming.OnBattleDestroyedSelf, ops: [op(OpKind.SpecialSummonFromDeckByAttribute, 4 * 1000 + 150)] }); // UFO Turtle
    table.define(1117, { timing: EffectTiming.OnBattleDestroyedSelf, ops: [op(OpKind.SpecialSummonFromDeckByAttribute, 1 * 1000 + 150)] }); // Shining Angel
    table.define(1119, { timing: EffectTiming.OnBattleDestroyedSelf, ops: [op(OpKind.SpecialSummonFromDeckByAttribute, 3 * 1000 + 150)] }); // Mother Grizzly
    table.define(1120, { timing: EffectTiming.OnBattleDestroyedSelf, ops: [op(OpKind.SpecialSummonFromDeckByAttribute, 6 * 1000 + 150)] }); // Flying Kamakiri #1
    table.define(1123, { timing: EffectTiming.OnBattleDestroyedSelf, ops: [op(OpKind.SpecialSummonFromDeckByAttribute, 2 * 1000 + 150)] }); // Mystic Tomato
    // Handler 0x55d3e0: un pago y luego cada copia del mismo nombre del mazo.
    table.define(1114, {
      timing: EffectTiming.OnBattleDestroyedSelf,
      ops: [op(OpKind.DealDamage, 500, EffectTarget.Opponent), op(OpKind.SpecialSummonSameNameFromDeck, 0)],
    }); // Giant Germ
    table.define(1115, {
      timing: EffectTiming.OnBattleDestroyedSelf,
      ops: [op(OpKind.GainLife, 1000), op(OpKind.SpecialSummonSameNameFromDeck, 1)],
    }); // Nimble Momonga
    // Payasos de cambio de posición (el dueño elige el objetivo).
    table.define(94, { timing: EffectTiming.OnToAttackSelf, ops: [op(OpKind.ReturnStrongestOpponentToHand, 0, EffectTarget.Opponent)] }); // Crass Clown
    table.define(119, { timing: EffectTiming.OnToDefenseSelf, ops: [op(OpKind.DestroyStrongestOpponentMonster, 0, EffectTarget.Opponent)] }); // Dream Clown
    // Reaper of the Cards: el gemelo de Armed Ninja para cartas Trampa.
    table.define(83, { timing: EffectTiming.OnFlipSelf, ops: [op(OpKind.DestroyFirstOpponentSpell, 1, EffectTarget.Opponent)] }); // Reaper of the Cards
    // Invocaciones que buscan una carta ritual en el mazo.
    table.define(1109, { timing: EffectTiming.OnSummonedSelf, ops: [op(OpKind.SearchDeckByKind, 2)] }); // Senju of the Thousand Hands
    table.define(1122, { timing: EffectTiming.OnSummonedSelf, ops: [op(OpKind.SearchDeckByKind, 1)] }); // Sonic Bird
    // Monstruos con efecto activable desde el campo ofreciendo sus monstruos.
    table.define(88, {
      timing: EffectTiming.OnFieldIgnition,
      ops: [op(OpKind.OfferOwnMonsters, 1), op(OpKind.DealDamageHalfOfferedAtk, 0, EffectTarget.Opponent)],
      requirement: { ownMonsters: 1 },
    }); // Catapult Turtle
    table.define(511, {
      timing: EffectTiming.OnFieldIgnition,
      ops: [op(OpKind.OfferOwnMonsters, 1), op(OpKind.DealDamage, 500, EffectTarget.Opponent)],
      requirement: { ownMonsters: 1 },
    }); // Cannon Soldier
    table.define(1432, {
      timing: EffectTiming.OnFieldIgnition,
      ops: [op(OpKind.OfferOwnMonsters, 2), op(OpKind.DealDamage, 1200, EffectTarget.Opponent)],
      requirement: { ownMonsters: 2 },
    }); // Amazon Archer
    table.define(1442, {
      timing: EffectTiming.OnFieldIgnition,
      ops: [op(OpKind.OfferOwnMonsters, 2), op(OpKind.GainLife, 1000)],
      requirement: { ownMonsters: 2 },
    }); // Hysteric Fairy
    // Card 1059 "Comparta el dolor" (Kaiba tutorial 6): handler 0x55bac0,
    // precondition 0x5538e0 needs a monster on BOTH fields. Normal Spell from
    // the hand; the human picks one own zone (1 + own-zone mask), the opponent's
    // tribute is auto-picked. No new requirement field was needed.
    table.define(1059, {
      timing: EffectTiming.Ignition,
      ops: [op(OpKind.OfferBothSidesOneMonster, 1)],
      requirement: { ownMonsters: 1, oppMonsters: 1 },
    }); // Share the Pain
    // Monstruos que impiden atacar a un monstruo designado mientras estén
    // boca arriba (el flip elige; la invocación toma el más fuerte).
    table.define(729, { timing: EffectTiming.OnFlipSelf, ops: [op(OpKind.LockOpponentMonster, 0, EffectTarget.Opponent)] }); // Dark-Eyes Illusionist
    table.define(1332, { timing: EffectTiming.OnSummonedSelf, ops: [op(OpKind.LockOpponentMonster, 0, EffectTarget.Opponent)] }); // Invitation to a Dark Sleep
    // Flip de las familias chicas (handlers 0x55d3b0 y 0x55d3e0).
    table.define(1254, { timing: EffectTiming.OnFlipSelf, ops: [op(OpKind.BoostSelfOnFlip)] }); // Slate Warrior
    table.define(1307, { timing: EffectTiming.OnFlipSelf, ops: [op(OpKind.SpecialSummonSameNameFromDeck, 3)] }); // Bubonic Vermin
    // Magias flip: Dark-Piercing Light voltea los monstruos rivales y
    // dispara sus efectos Flip; Seal of the Ancients cuesta 1000 LP.
    table.define(349, { timing: EffectTiming.Ignition, ops: [op(OpKind.FlipAllFaceDownMonsters, 1, EffectTarget.Opponent)] }); // Dark-Piercing Light
    table.define(1183, {
      timing: EffectTiming.Ignition,
      ops: [op(OpKind.DealDamage, 1000, EffectTarget.Self), op(OpKind.RevealRivalFaceDown, 0, EffectTarget.Opponent)],
    }); // Seal of the Ancients
    // Cartas de moneda (field ignition, una vez por turno): la llamada es el
    // `choice` de la activación.
    table.define(15, { timing: EffectTiming.OnFieldIgnition, ops: [op(OpKind.CoinEffect, 1)] }); // Time Wizard
    table.define(428, { timing: EffectTiming.OnFieldIgnition, ops: [op(OpKind.CoinEffect, 2)] }); // Goddess of Whim
    table.define(742, { timing: EffectTiming.OnFieldIgnition, ops: [op(OpKind.CoinEffect, 3)] }); // Barrel Dragon
    table.define(1255, { timing: EffectTiming.OnFlipSelf, ops: [op(OpKind.TakeControlOfStrongestOpponentMonster, 7, EffectTarget.Opponent)] }); // Electromagnetic Bagworm
    table.define(1256, { timing: EffectTiming.OnFlipSelf, ops: [op(OpKind.DiscardEachOtherHand, 0, EffectTarget.Both)] }); // Rigras Leever
    table.define(1116, { timing: EffectTiming.OnDestroyedSelf, ops: [op(OpKind.ReviveBothGraveyards, 0, EffectTarget.Both)] }); // Spear Cretin
    table.define(1112, { timing: EffectTiming.OnFieldIgnition, ops: [op(OpKind.DoubleOwnAtk)] }); // Karate Man
    // Relinquished / Thousand-Eyes Restrict: toman un monstruo rival como
    // equip (handler 0x5587f0, filter 0x54fc20).
    table.define(730, {
      timing: EffectTiming.OnFieldIgnition,
      ops: [op(OpKind.EquipRivalMonster, 0, EffectTarget.Opponent)],
      requirement: { oppMonsters: 1 },
    }); // Relinquished
    table.define(1334, {
      timing: EffectTiming.OnFieldIgnition,
      ops: [op(OpKind.EquipRivalMonster, 0, EffectTarget.Opponent)],
      requirement: { oppMonsters: 1 },
    }); // Thousand-Eyes Restrict
    // D11 (L81): Beast of Gilfer 1242 — APROXIMACIÓN DOCUMENTADA. El original
    // activa la carta desde el Cementerio; los ports no tienen esa primitiva,
    // así que se activa desde la MANO (Ignition) por activateHandSpell. Sin
    // copia de stats, reflejo ni redirección (todo sin decodificar); ver el op.
    table.define(1242, {
      timing: EffectTiming.Ignition,
      ops: [op(OpKind.EquipSelfAsHeldMonster, 0, EffectTarget.Both)],
      requirement: { anyFaceUpMonsters: 1, ownFreeSpellTrapZones: 1 },
    }); // Beast of Gilfer
    // Standby Phase de los dos espíritus (su invocación está en spirits).
    table.define(1517, { timing: EffectTiming.OnOpponentStandby, ops: [op(OpKind.ChangeRivalPosition, 0, EffectTarget.Opponent)] }); // Aqua Spirit
    table.define(1519, { timing: EffectTiming.OnOpponentStandby, ops: [op(OpKind.ChangeRivalPosition, 0, EffectTarget.Opponent)] }); // Garuda the Wind Spirit
    // Rescue: ofrecidos desde el campo, devuelven el último monstruo propio
    // destruido en batalla este turno (mano / tope / fondo del mazo).
    table.define(1444, {
      timing: EffectTiming.OnFieldIgnition,
      ops: [op(OpKind.RescueBattleDead, 0)],
      requirement: { battleDeadOwn: 1 },
    }); // The Forgiving Maiden
    table.define(1430, {
      timing: EffectTiming.OnFieldIgnition,
      ops: [op(OpKind.RescueBattleDead, 1)],
      requirement: { battleDeadOwn: 1 },
    }); // Lady Panther
    table.define(1433, {
      timing: EffectTiming.OnFieldIgnition,
      ops: [op(OpKind.RescueBattleDead, 2)],
      requirement: { battleDeadOwn: 1 },
    }); // Crimson Sentry
    // Nightmare's Steelcage: nadie ataca durante 2 turnos del oponente.
    table.define(1230, { timing: EffectTiming.Ignition, ops: [op(OpKind.AttackLock, 2, EffectTarget.Opponent)] }); // Nightmare's Steelcage
    // Más curas (handlers 0x556990 / 0x556a30; montos del texto).
    table.define(1006, { timing: EffectTiming.Ignition, ops: [op(OpKind.GainLife, 400)] }); // Blue Medicine
    table.define(340, { timing: EffectTiming.Ignition, ops: [op(OpKind.GainLife, 800)] }); // Soul of the Pure
    table.define(1315, { timing: EffectTiming.Ignition, ops: [op(OpKind.GainLife, 1000, EffectTarget.Both)] }); // Rain of Mercy
    // Daño directo (handler 0x556ad0 compartido por las magias de burn).
    table.define(342, { timing: EffectTiming.Ignition, ops: [op(OpKind.DealDamage, 200, EffectTarget.Opponent)] }); // Sparks
    table.define(343, { timing: EffectTiming.Ignition, ops: [op(OpKind.DealDamage, 500, EffectTarget.Opponent)] }); // Hinotama
    table.define(344, { timing: EffectTiming.Ignition, ops: [op(OpKind.DealDamage, 600, EffectTarget.Opponent)] }); // Final Flame
    table.define(1007, { timing: EffectTiming.Ignition, ops: [op(OpKind.DealDamage, 300, EffectTarget.Opponent)] }); // Raimei
    table.define(346, {
      timing: EffectTiming.Ignition,
      ops: [op(OpKind.DealDamage, 1000, EffectTarget.Opponent), op(OpKind.DealDamage, 500, EffectTarget.Self)],
    }); // Tremendous Fire
    // Skelengel: flip, roba 1 (el texto dice "puedes"; el port siempre roba).
    table.define(539, { timing: EffectTiming.OnFlipSelf, ops: [op(OpKind.Draw, 1)] }); // Skelengel
    // Waboku: trampa de ventana de ataque; el daño a su dueño es 0 este turno.
    table.define(1055, { timing: EffectTiming.OnAttackDeclared, ops: [op(OpKind.ShieldBattleDamageThisTurn, 0)] }); // Waboku
    table.define(1008, {
      timing: EffectTiming.Ignition,
      ops: [op(OpKind.SpecialSummonFromGraveyard, 0, EffectTarget.GraveyardMonster)],
      requirement: { ownFreeMonsterZones: 1, anyGyMonsters: 1, forbidFieldCard: 1026 },
    }); // Monster Reborn
    table.define(1040, { timing: EffectTiming.Ignition, ops: [op(OpKind.SearchDeckById, 1003)] }); // Fusion Sage
    // --- Trampas (seteadas; ventanas de trigger) ---
    table.define(1002, { timing: EffectTiming.OnSummon, ops: [op(OpKind.DestroySummonedMonster, 0, EffectTarget.SummonedMonster)] }); // Trap Hole
    table.define(1056, { timing: EffectTiming.OnAttackDeclared, ops: [op(OpKind.DestroyOpponentMonsters, 1, EffectTarget.Opponent)] }); // Mirror Force
    // Negate Attack (handler 0x5595f0, core effects.cpp:252-253): only cancels
    // the pending attack, no other state change.
    table.define(960, { timing: EffectTiming.OnAttackDeclared, ops: [op(OpKind.CancelPendingAttack, 0, EffectTarget.Self)] }); // Negate Attack
    // Magic-Arm Shield 990 (REA 0x559c20 / filtro 0x550970 / pre 0x553710):
    // misma ventana de ataque que Negate Attack. Roba un monstruo BOCARRIBA
    // del rival DISTINTO del atacante a la primera zona propia libre (0x543360),
    // sin bind kind 5 ni copia de stats (nunca llama a 0x54c860); la devolución
    // la hace returnBorrowedMonsters al terminar el turno. El original deja
    // elegir; el port toma el más fuerte. NO se agrega a la whitelist de IA.
    table.define(990, {
      timing: EffectTiming.OnAttackDeclared,
      ops: [op(OpKind.TakeControlOtherOpponentMonster, 0, EffectTarget.Opponent)],
      requirement: { ownMonsters: 1 },
    });
    // Main-phase normal traps (core duel.cpp:731-740, 810-829): activated
    // manually in the owner's Main Phase, resolve once and leave the field.
    table.define(1095, {
      timing: EffectTiming.OnMainPhaseTrap,
      ops: [op(OpKind.SpecialSummonFromGraveyard, 0, EffectTarget.GraveyardMonster)],
      requirement: { ownGyMonsters: 1, ownFreeMonsterZones: 1 },
    }); // Call of the Haunted
    table.define(1447, { timing: EffectTiming.OnMainPhaseTrap, ops: [op(OpKind.Draw, 1, EffectTarget.Self)] }); // Jar of Greed
    // Dados (texto de carta): tira 1d6, multiplica por 100 y suma/resta ATK y
    // DEF de todos los monstruos del bando hasta el fin del turno.
    table.define(1203, { timing: EffectTiming.Ignition, ops: [op(OpKind.RollDiceBoost, 100, EffectTarget.Self)] }); // Graceful Dice
    table.define(1204, { timing: EffectTiming.OnMainPhaseTrap, ops: [op(OpKind.RollDiceBoost, 100, EffectTarget.Opponent)] }); // Skull Dice
    // Magic Jammer 1029 (REA 0x55aa80/0x553490): responde a un HECHIZO,
    // descarta 1 carta no-hechizo y lo niega (duel-effects-re.md:545,554-558).
    table.define(1029, { timing: EffectTiming.OnSpellActivation, ops: [], counterSpell: true });
    // Contramagias dedicadas del original (REA FUN_0057fb00): 0x3fb=1019 responde
    // a Dark Hole 335, 0x3fe=1022 a Raigeki 336. Sin coste de descarte
    // (FUN_005515a0 default = return 1 sin coste); comparten handler 0x55aa80.
    table.define(1019, { timing: EffectTiming.OnSpellActivation, ops: [], counterSpell: true, countersSpellId: 335 });
    table.define(1022, { timing: EffectTiming.OnSpellActivation, ops: [], counterSpell: true, countersSpellId: 336 });
    // Gryphon Wing 1062 (0x426) contra Harpie's Feather Duster 671 (0x29f), sin coste.
    table.define(1062, { timing: EffectTiming.OnSpellActivation, ops: [], counterSpell: true, countersSpellId: 671 });
    // Ceasefire 1150: trampa táctica NO-negante (fuera de la familia 0x55aa80).
    // Voltea boca abajo sin Flip + 500 LP por Effect monster (REA 0x55deb0/0x554010,
    // port de duel.cpp:760-779 del reference Android).
    table.define(1150, { timing: EffectTiming.OnAttackDeclared, ops: [op(OpKind.Ceasefire)], requirement: { anyFaceDownMonsters: 1 }, tacticalSpellId: 347 });
    // Seven Tools 1030: contra-trampa anidada. Niega la trampa activada, paga
    // 1000 LP y requiere LP > 1000 (REA 0x553520, duel-effects-re.md:562-564).
    table.define(1030, { timing: EffectTiming.OnTrapActivation, ops: [], counterSpell: true, counterPayLp: 1000 });
    // Staples era T4b-2: efectos de monstruo que se responden tras morir.
    table.define(47, { timing: EffectTiming.OnDestroyedSelf, ops: [op(OpKind.SearchDeckByMaxAtk, 150)] }); // Sangan
    table.define(573, { timing: EffectTiming.OnDestroyedSelf, ops: [op(OpKind.SearchDeckByMaxAtk, 150)] }); // Witch of the Black Forest
    table.define(347, { timing: EffectTiming.Ignition, ops: [op(OpKind.AttackLock, 3, EffectTarget.Opponent)] }); // Swords of Revealing Light
    table.define(1157, { timing: EffectTiming.Ignition, ops: [op(OpKind.RemoveFaceDownOpponent, 0, EffectTarget.Opponent)] }); // Nobleman of Crossout
    table.define(1071, {
      timing: EffectTiming.Ignition,
      ops: [op(OpKind.DiscardRandom, 1, EffectTarget.Opponent), op(OpKind.DiscardRandom, 1, EffectTarget.Self)],
    }); // Delinquent Duo (orden del original: oponente primero)
    table.define(1221, { timing: EffectTiming.Ignition, ops: [op(OpKind.DiscardHandDraw, 0, EffectTarget.Both)] }); // Card Destruction
    table.define(1070, { timing: EffectTiming.Ignition, ops: [op(OpKind.DiscardRandom, 1, EffectTarget.Opponent)] }); // Confiscation
    // Flip T4b-3 (ids reales del master 1115, sin sustitución).
    table.define(500, { timing: EffectTiming.OnFlipSelf, ops: [op(OpKind.DestroyStrongestOpponentMonster, 0, EffectTarget.Opponent)] }); // Man-Eater Bug
    table.define(540, { timing: EffectTiming.OnFlipSelf, ops: [op(OpKind.ReturnStrongestOpponentToHand, 0, EffectTarget.Opponent)] }); // Hane-Hane
    table.define(427, { timing: EffectTiming.OnFlipSelf, ops: [op(OpKind.ReturnFirstSpellFromGyToHand, 0, EffectTarget.Self)] }); // Magician of Faith
    // Lote 2 (T4b-4).
    table.define(1061, { timing: EffectTiming.Ignition, ops: [op(OpKind.DestroyAllSpellTraps, 0, EffectTarget.Both)] }); // Heavy Storm
    table.define(939, { timing: EffectTiming.OnAttackDeclared, ops: [op(OpKind.DestroyOwnStrongestAndBurnBoth, 0, EffectTarget.Self)] }); // Ring of Destruction
    table.define(223, { timing: EffectTiming.OnFlipSelf, ops: [op(OpKind.DestroyRandomSetSpellTrap, 0, EffectTarget.Opponent)] }); // Trap Master
    table.define(1079, { timing: EffectTiming.Ignition, ops: [op(OpKind.DestroyRandomSetSpellTrap, 0, EffectTarget.Opponent)] }); // Mystical Space Typhoon
    table.define(968, {
      timing: EffectTiming.Ignition,
      ops: [op(OpKind.Draw, 3), op(OpKind.DiscardRandom, 2, EffectTarget.Self)],
    }); // Graceful Charity
    table.define(1077, { timing: EffectTiming.Ignition, ops: [op(OpKind.DiscardRandom, 1, EffectTarget.Opponent)] }); // The Forceful Sentry
    // Lote 3 (T4b-5).
    table.define(1214, {
      timing: EffectTiming.OnAttackDeclared,
      ops: [op(OpKind.CancelPendingAttack, 0), op(OpKind.BurnAttackerOwner, 0, EffectTarget.Opponent)],
    }); // Magic Cylinder
    table.define(101, { timing: EffectTiming.OnFlipSelf, ops: [op(OpKind.ReturnFirstTrapFromGyToHand, 0, EffectTarget.Self)] }); // Mask of Darkness
    table.define(671, { timing: EffectTiming.Ignition, ops: [op(OpKind.DestroyOpponentSpellTraps, 0, EffectTarget.Opponent)] }); // Harpie's Feather Duster
    // Lote 4 (mazo default Kaiba/Joey).
    table.define(1023, {
      timing: EffectTiming.Ignition,
      ops: [op(OpKind.DiscardRandom, 1, EffectTarget.Self), op(OpKind.DestroyStrongestOpponentMonster, 0, EffectTarget.Opponent)],
    }); // Tribute to the Doomed
    table.define(601, {
      timing: EffectTiming.OnFlipSelf,
      ops: [op(OpKind.ReturnStrongestOpponentToHand, 0, EffectTarget.Opponent), op(OpKind.ReturnStrongestOpponentToHand, 0, EffectTarget.Opponent)],
    }); // Penguin Soldier ("hasta 2" -> los dos más fuertes rivales)
    table.define(1425, { timing: EffectTiming.OnSummon, ops: [op(OpKind.DestroyAllMonsters, 0, EffectTarget.Both)] }); // Torrential Tribute
    // Lote 5.
    table.define(1005, {
      timing: EffectTiming.OnAttackDeclared,
      ops: [op(OpKind.DestroyOwnWeakestMonsters, 2), op(OpKind.DestroyStrongestOpponentMonster, 0, EffectTarget.Opponent)],
      requirement: { ownMonsters: 2, oppMonsters: 1 },
    }); // Two-Pronged Attack
    table.define(1009, {
      timing: EffectTiming.Ignition,
      ops: [op(OpKind.DestroyFirstOpponentSpell, 0, EffectTarget.Opponent)],
      requirement: { anySpells: 1 },
    }); // De-Spell
    table.define(468, { timing: EffectTiming.OnFlipSelf, ops: [op(OpKind.DestroyFirstOpponentSpell, 0, EffectTarget.Opponent)] }); // Armed Ninja
    table.define(1015, {
      timing: EffectTiming.OnAttackDeclared,
      ops: [op(OpKind.BoostOwnMonsterAtk, 500)],
      requirement: { ownMonsters: 1 },
    }); // Reinforcements
    table.define(1016, {
      timing: EffectTiming.OnAttackDeclared,
      ops: [op(OpKind.BoostOwnMonsterDef, 500)],
      requirement: { ownMonsters: 1 },
    }); // Castle Walls
    table.define(348, { timing: EffectTiming.OnAttackDeclared, ops: [op(OpKind.LockAttackerWhileFaceUp, 0, EffectTarget.Opponent)] }); // Spellbinding Circle
    table.define(1004, {
      timing: EffectTiming.Ignition,
      ops: [op(OpKind.DestroyFaceUpTrap, 0, EffectTarget.Both)],
      requirement: { faceUpTraps: 1 },
    }); // Remove Trap
    table.define(1048, { timing: EffectTiming.OnFlipSelf, ops: [op(OpKind.RevealAllFaceDown, 0, EffectTarget.Both)] }); // The Stern Mystic
    table.define(1049, { timing: EffectTiming.OnAttackedSelf, ops: [op(OpKind.ReturnAttackerToHand, 0, EffectTarget.Opponent)] }); // Wall of Illusion
    table.define(1080, { timing: EffectTiming.Ignition, ops: [op(OpKind.ReturnAllSpellTrapsToHand, 0, EffectTarget.Both)] }); // Giant Trunade
    table.define(1147, {
      timing: EffectTiming.Ignition,
      ops: [op(OpKind.ReturnGraveyardMonstersToHand, 3)],
      requirement: { ownGyMonsters: 5 },
    }); // Backup Soldier
    table.define(1027, {
      timing: EffectTiming.Ignition,
      ops: [op(OpKind.TakeControlOfStrongestOpponentMonster, 0, EffectTarget.Opponent)],
      requirement: { oppMonsters: 1, ownFreeMonsterZones: 1 },
    }); // Change of Heart
    // Carta 1074 "Sastre del inconstante" (tutorial 4 de Kaiba, L44). Fila
    // 0x5abed8 -> FUN_0055c080 (0x55c080-0x55c17e), filtro 0x550b10. La
    // ventana de respuesta del EXE está sin decodificar: se activa desde la
    // MANO (Ignition) y reutiliza el elegidor `handTargets`/`targetChoices`.
    table.define(1074, {
      timing: EffectTiming.Ignition,
      ops: [op(OpKind.MoveEquipToMonster, 0, EffectTarget.Both)],
      requirement: { ownEquipWithAltHost: 1 },
    }); // Sastre del inconstante
    // D11: Metalmorph 657 (trap-activated equip, permanent until host leaves/flips down).
    // Handler 0x555f40, pre 0x54fc80, resolve 0x565580. No standby counter.
    table.define(657, {
      timing: EffectTiming.OnTrapActivation,
      ops: [op(OpKind.EquipFromTrap, 0, EffectTarget.Both)],
      requirement: { anyFaceUpMonsters: 1, ownFreeSpellTrapZones: 1 },
    });
    // D11: Stim-Pack 1060 (trap-activated equip with standby counter).
    // Same handler/pre/resolve as 657. Counter at card instance offset 0xc
    // decrements each owner's Standby Phase; when 0, equip destroys itself.
    table.define(1060, {
      timing: EffectTiming.OnTrapActivation,
      ops: [op(OpKind.EquipFromTrap, 1, EffectTarget.Both)], // param=1 = has standby counter
      requirement: { anyFaceUpMonsters: 1, ownFreeSpellTrapZones: 1 },
    }); // Stim-Pack
    // D11: Scroll of Bewitchment 1448 (FlipAttributeXor). Handler 0x5620d0.
    // XORs target's attribute with 0x1f (all bits). No equip, instant effect.
    table.define(1448, {
      timing: EffectTiming.OnTrapActivation,
      ops: [op(OpKind.FlipAttributeXor, 0, EffectTarget.Both)],
      requirement: { anyFaceUpMonsters: 1 },
    });
    // D11: Dragonic Attack 1550 (EquipFromTrap with race rewrite).
    // Same handler as 1060/657. Rewrites host race to Dragon (0x17) + 500/500.
    table.define(1550, {
      timing: EffectTiming.OnTrapActivation,
      ops: [op(OpKind.EquipFromTrap, 2, EffectTarget.Both)], // param=2 = race rewrite
      requirement: { anyFaceUpMonsters: 1, ownFreeSpellTrapZones: 1 },
    });
    // D11: Fairy Meteor Crush 1313 (EquipFromTrap - no stat change).
    // Handler 0x555f40 falls through to default (no stat change).
    table.define(1313, {
      timing: EffectTiming.OnTrapActivation,
      ops: [op(OpKind.EquipFromTrap, 3, EffectTarget.Both)], // param=3 = no stat change
      requirement: { anyFaceUpMonsters: 1, ownFreeSpellTrapZones: 1 },
    });
    // D11: Cyclon Laser 1540 (EquipFromTrap - host must be Gradius 1339).
    // Same handler. Only equips to Gradius (id 1339).
    table.define(1540, {
      timing: EffectTiming.OnTrapActivation,
      ops: [op(OpKind.EquipFromTrap, 4, EffectTarget.Both)], // param=4 = Gradius only
      requirement: { anyFaceUpMonsters: 1, ownFreeSpellTrapZones: 1 },
    });
    // D11: Cocoon of Evolution 71 (EquipFromTrap - forces 0/2000).
    // Handler 0x555f40 calls FUN_00546eb4 which forces 0 ATK / 2000 DEF on host.
    table.define(71, {
      timing: EffectTiming.OnTrapActivation,
      ops: [op(OpKind.EquipFromTrap, 5, EffectTarget.Both)], // param=5 = force 0/2000
      requirement: { anyFaceUpMonsters: 1, ownFreeSpellTrapZones: 1 },
    });
    // D11: Scapegoat 1902 (SpecialSummonSheepTokens). Handler 0x5603e0 / resolve 0x554600.
    // Special summons 4 Sheep tokens (id 1922) in Defense. Pre: 4 free monster zones.
    // Overwrites previous placeholder definition.
    table.define(1902, {
      timing: EffectTiming.Ignition,
      ops: [
        op(OpKind.SpecialSummonSheepTokens, 4, EffectTarget.Self),
        op(OpKind.AttackLock, 1, EffectTarget.Self),
      ],
      requirement: { ownFreeMonsterZones: 4 },
    });

    // Carta 170 "Ojo grande" (tutorial 2 de Kaiba, log L52). Fila 0x5aab88 ->
    // handler 0x555d30: máquina de estados de FLIP que muestra las <=5 cartas
    // superiores del mazo y pone la elegida arriba. Sin precondición: un mazo
    // corto sólo ofrece menos opciones y el op valida el índice.
    table.define(170, {
      timing: EffectTiming.OnFlipSelf,
      ops: [op(OpKind.PutDeckCardOnTop, 0, EffectTarget.Self)],
    }); // Ojo grande
    // D11 (L90): dos monstruos de VOLTEO decodificados del exe. Ninguno pide
    // elección, así que resuelven inline en el flip.
    // - 561 Needle Worm (handler 0x5578c0): el rival muele sus cinco de arriba.
    // - 1338 4-Starred Ladybug of Doom (handler 0x561500): destruye todo
    //   monstruo boca arriba de Nivel 4 en el campo rival.
    table.define(561, {
      timing: EffectTiming.OnFlipSelf,
      ops: [op(OpKind.MillTopDeckCards, 5, EffectTarget.Opponent)],
    }); // Needle Worm
    table.define(1338, {
      timing: EffectTiming.OnFlipSelf,
      ops: [op(OpKind.DestroyOpponentLevel4FaceUp, 0, EffectTarget.Opponent)],
    }); // 4-Starred Ladybug of Doom
    // D11 (L91): familia de barridos compartida (main 0x557f60, filtro
    // 0x550660). Todos son Hechizo Normal sin precondición: se pueden jugar sin
    // nada que destruir. El jump table 0x550808 más la sub-cadena 0x55081c fija
    // la raza de cada carta.
    table.define(652, {
      timing: EffectTiming.Ignition,
      ops: [op(OpKind.DestroyAllFaceUpOfRace, 15, EffectTarget.Both)],
    }); // Warrior Elimination
    table.define(659, {
      timing: EffectTiming.Ignition,
      ops: [op(OpKind.DestroyAllFaceUpOfRace, 7, EffectTarget.Both)],
    }); // Stain Storm (Máquina)
    table.define(661, {
      timing: EffectTiming.Ignition,
      ops: [op(OpKind.DestroyAllFaceUpOfRace, 10, EffectTarget.Both)],
    }); // Eradicating Aerosol (Insecto)
    table.define(662, {
      timing: EffectTiming.Ignition,
      ops: [op(OpKind.DestroyAllFaceUpOfRace, 6, EffectTarget.Both)],
    }); // Breath of Light (Roca)
    table.define(663, {
      timing: EffectTiming.Ignition,
      ops: [op(OpKind.DestroyAllFaceUpOfRace, 8, EffectTarget.Both)],
    }); // Eternal Draught (Pez)
    table.define(1036, {
      timing: EffectTiming.Ignition,
      ops: [op(OpKind.DestroyAllFaceUpOfRace, 18, EffectTarget.Both)],
    }); // Last Day of Witch (Lanzador de Conjuros)
    table.define(1037, {
      timing: EffectTiming.Ignition,
      ops: [op(OpKind.DestroyAllFaceUpOfRace, 3, EffectTarget.Both)],
    }); // Exile of the Wicked (Demonio)
    table.define(655, {
      timing: EffectTiming.Ignition,
      ops: [op(OpKind.DestroyAllEquippedMonsters, 0, EffectTarget.Both)],
    }); // Eternal Rest
    return table;
  }
}

/** Instancia singleton con todas las entradas builtin. */
export const effectTable = EffectTable.builtin();
