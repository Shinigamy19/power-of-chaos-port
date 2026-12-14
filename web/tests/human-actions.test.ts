import { describe, it, expect } from 'vitest';
import {
  cardActions, openCardPopup, cardClickDecision, windowPromptRows,
  type CardAction, type CardPopupContext, type CardPopupState,
} from '../src/ui';
import {
  newDuel, endTurn, setSpellTrap, normalSummon, activateHandSpell, fusionOptions, activateMonsterEffect, forceCoinResults, coinNotice, surrender, duelResult,
  type CardInstance, type Phase,
} from '../src/duel';
import { Game } from '../src/catalog';
import { getCardName } from '../src/content';

function handCard(id: number, game: Game): CardInstance {
  return { id, owner: game, zone: 'hand', position: 'attack', faceUp: true, summoningSick: true, attacked: false };
}

function fieldCard(id: number, game: Game, extra: Partial<CardInstance> = {}): CardInstance {
  return { id, owner: game, zone: 'field', position: 'attack', faceUp: true, summoningSick: false, attacked: false, ...extra };
}

function setStCard(id: number, game: Game, setThisTurn = false): CardInstance {
  return { id, owner: game, zone: 'field', position: 'defense', faceUp: false, summoningSick: true, attacked: false, setThisTurn };
}

/** Duelo en Main1 del humano (Yugi) con mano/campo/fila S/T controlados. */
function mainDuel(opts: { hand?: number[]; field?: CardInstance[]; st?: CardInstance[]; fusion?: number[]; phase?: Phase } = {}) {
  const d = newDuel(Game.Yugi, Game.Kaiba);
  d.phase = opts.phase ?? 'Main1';
  const p1 = d.players.get(Game.Yugi)!;
  const p2 = d.players.get(Game.Kaiba)!;
  p1.hand = (opts.hand ?? []).map((id) => handCard(id, Game.Yugi));
  p1.field = opts.field ?? [];
  p1.st = opts.st ?? [];
  if (opts.fusion) p1.fusionDeck = opts.fusion;
  return { d, p1, p2 };
}

function labels(rows: { label: string }[]): string[] {
  return rows.map((r) => r.label);
}

const HAND_POT: CardPopupContext = { kind: 'hand', cardId: 1010 }; // Pot of Greed (ignición)

describe('T38 card action popup (pure action model)', () => {
  it('hand ignition spell: Activar + Set in Main1 on the human turn; nothing in Battle, off-turn or under a window', () => {
    const { d } = mainDuel({ hand: [1010] });
    expect(labels(cardActions(d, Game.Yugi, HAND_POT))).toEqual(['Activar', 'Set']);

    // El filtro no miente: el motor acepta lo que se ofreció (mismo setup gemelo).
    const twin = mainDuel({ hand: [1010] });
    expect(activateHandSpell(twin.d, Game.Yugi, 1010)).toBe(true);

    // Battle: sin Activar (el popup no aparece en fases que no son Main1/Main2).
    d.phase = 'Battle';
    expect(cardActions(d, Game.Yugi, HAND_POT)).toEqual([]);
    // Turno del oponente: nada que el humano pueda hacer ya.
    d.phase = 'Main1';
    d.turnPlayer = Game.Kaiba;
    expect(cardActions(d, Game.Yugi, HAND_POT)).toEqual([]);
    // Ventana de respuesta abierta: manda el flujo T30, no hay popup.
    d.turnPlayer = Game.Yugi;
    d.window = { kind: 'summon', player: Game.Kaiba, cardId: 61, owner: Game.Yugi };
    expect(cardActions(d, Game.Yugi, HAND_POT)).toEqual([]);
    d.window = undefined;
  });

  it('hand monster: Invocar + Set in Main1; gone once the once-per-turn summon is spent (T36)', () => {
    const { d, p1 } = mainDuel({ hand: [50] }); // Armored Lizard, nivel 4
    expect(labels(cardActions(d, Game.Yugi, { kind: 'hand', cardId: 50 }))).toEqual(['Invocar', 'Set']);
    p1.normalSummonedThisTurn = true;
    expect(cardActions(d, Game.Yugi, { kind: 'hand', cardId: 50 })).toEqual([]);

    // Tributo: nivel 5 sin cuerpo → nada; con cuerpo → Invocar + Set.
    const noBody = mainDuel({ hand: [123] });
    expect(cardActions(noBody.d, Game.Yugi, { kind: 'hand', cardId: 123 })).toEqual([]);
    const withBody = mainDuel({ hand: [123], field: [fieldCard(50, Game.Yugi)] });
    expect(labels(cardActions(withBody.d, Game.Yugi, { kind: 'hand', cardId: 123 }))).toEqual(['Invocar', 'Set']);
    // Dispatch con auto-tributo (zonas primeras): el motor acepta sin elegir zonas.
    expect(normalSummon(withBody.d, Game.Yugi, 123)).toBe(true);

    // Monstruo ritual: solo su magia lo invoca (PopupPresenter.kt:50-53).
    const ritual = mainDuel({ hand: [700] });
    expect(cardActions(ritual.d, Game.Yugi, { kind: 'hand', cardId: 700 })).toEqual([]);
  });

  it('own field monster: Activar only with a field ignition (Cannon Soldier), Cambiar only while legal', () => {
    const withFx = mainDuel({ field: [fieldCard(511, Game.Yugi)] }); // Cannon Soldier
    expect(labels(cardActions(withFx.d, Game.Yugi, { kind: 'field', zone: 0 }))).toEqual(['Cambiar', 'Activar']);
    // Una vez por turno solo para las ops que el motor marca (Coin/DoubleOwnAtk/
    // Equip, duel.ts:1172/1201/1215): effectUsed apaga la fila Efecto.
    const oncePerTurn = mainDuel({ field: [fieldCard(428, Game.Yugi)] }); // Goddess of Whim (moneda)
    oncePerTurn.p1.field[0].effectUsed = true;
    expect(labels(cardActions(oncePerTurn.d, Game.Yugi, { kind: 'field', zone: 0 }))).toEqual(['Cambiar']);
    // Cannon Soldier es OfferOwnMonsters: SIN efecto único por turno (como la
    // carta real), el motor lo acepta repetido → la fila sigue presente.
    expect(labels(cardActions(withFx.d, Game.Yugi, { kind: 'field', zone: 0 }))).toContain('Activar');

    const plain = mainDuel({ field: [fieldCard(50, Game.Yugi)] });
    expect(labels(cardActions(plain.d, Game.Yugi, { kind: 'field', zone: 0 }))).toEqual(['Cambiar']);

    // Cambiar solo cuando el motor lo aceptaría.
    plain.d.phase = 'Main2';
    expect(labels(cardActions(plain.d, Game.Yugi, { kind: 'field', zone: 0 }))).toContain('Cambiar');
    plain.d.phase = 'Battle'; // en Batalla el popup del monstruo sigue vivo (Atacar/Cambiar)
    expect(labels(cardActions(plain.d, Game.Yugi, { kind: 'field', zone: 0 }))).toEqual(['Cambiar']);
    plain.d.phase = 'Main1';
    plain.p1.field[0].positionChanged = true; // máx 1 por turno
    expect(cardActions(plain.d, Game.Yugi, { kind: 'field', zone: 0 })).toEqual([]);
    const sick = mainDuel({ field: [fieldCard(50, Game.Yugi, { summoningSick: true })] });
    expect(cardActions(sick.d, Game.Yugi, { kind: 'field', zone: 0 })).toEqual([]);
  });

  it('Polymerization: one row per fusion result with the engine-picked materials + Set; never Activar', () => {
    const { d, p1 } = mainDuel({ hand: [1003, 556, 560], fusion: [408] });
    const rows = cardActions(d, Game.Yugi, { kind: 'hand', cardId: 1003 });
    expect(labels(rows)).toEqual([getCardName(408), 'Set']);
    expect(rows[0].action.type).toBe('fusion');
    // El dispatch reutiliza exactamente los materiales que el motor eligió.
    const opts = fusionOptions(d, Game.Yugi);
    expect(opts.length).toBe(1);
    expect((rows[0].action as Extract<CardAction, { type: 'fusion' }>).materials).toEqual(opts[0].materials);

    // Sin materiales: sin Activar de fusión (solo Set) — pinea el dispatch aplanado.
    const bare = mainDuel({ hand: [1003], fusion: [408] });
    expect(labels(cardActions(bare.d, Game.Yugi, { kind: 'hand', cardId: 1003 }))).toEqual(['Set']);
    // Carta que no está en la mano: ninguna acción.
    expect(cardActions(bare.d, Game.Yugi, HAND_POT)).toEqual([]);
  });

  it('own set continuous trap offers Activar; just-set and ordinary traps do not', () => {
    const gravity = mainDuel({ st: [setStCard(1323, Game.Yugi)] }); // Gravity Bind seteada
    expect(labels(cardActions(gravity.d, Game.Yugi, { kind: 'setST', zone: 0 }))).toEqual(['Activar']);

    const justSet = mainDuel({ st: [setStCard(1323, Game.Yugi, true)] });
    expect(cardActions(justSet.d, Game.Yugi, { kind: 'setST', zone: 0 })).toEqual([]);

    // Trampa ordinaria seteada: su flujo es la ventana T30, no el popup.
    const trap = mainDuel({ st: [setStCard(1002, Game.Yugi)] });
    expect(cardActions(trap.d, Game.Yugi, { kind: 'setST', zone: 0 })).toEqual([]);

    // Gamble (1303): lista solo con el rival en 6+ y nosotros en <=2.
    const gamble = mainDuel({ st: [setStCard(1303, Game.Yugi)] });
    expect(cardActions(gamble.d, Game.Yugi, { kind: 'setST', zone: 0 })).toEqual([]);
    gamble.p2.hand = [1, 2, 3, 4, 5, 6].map((n) => handCard(n, Game.Kaiba));
    gamble.p1.hand = [handCard(1010, Game.Yugi)];
    expect(labels(cardActions(gamble.d, Game.Yugi, { kind: 'setST', zone: 0 }))).toEqual(['Activar']);
  });

  it('popup decision mapping: row hits return their action, Cancelar closes, outside clicks miss', () => {
    const { d } = mainDuel({ hand: [1010] });
    const anchor = { x: 100, y: 600, w: 93, h: 135 };
    const popup = openCardPopup(d, Game.Yugi, HAND_POT, anchor);
    expect(popup).not.toBeNull();
    expect(labels(popup!.rows)).toEqual(['Activar', 'Set', 'Cancelar']);

    const first = popup!.rows[0].rect;
    expect(cardClickDecision(popup, first.x + 2, first.y + 2)).toEqual({ type: 'activate', cardId: 1010 });
    const cancel = popup!.rows[2].rect;
    expect(cardClickDecision(popup, cancel.x + 2, cancel.y + 2)).toEqual({ type: 'cancel' });
    // Clic fuera del popup → null: el llamador lo cierra y la entrada sigue.
    expect(cardClickDecision(popup, 5, 5)).toBeNull();
    expect(cardClickDecision(null, 5, 5)).toBeNull();

    // Sin acciones no hay popup: fase Battle y carta que no está en la mano.
    d.phase = 'Battle';
    expect(openCardPopup(d, Game.Yugi, HAND_POT, anchor)).toBeNull();
    d.phase = 'Main1';
    expect(openCardPopup(d, Game.Yugi, { kind: 'hand', cardId: 50 }, anchor)).toBeNull();
  });

  it('a human-owned window keeps routing through the T30 prompt, never the card popup', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1'; // gate de fase (duel.cpp:1073)
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.hand.push(handCard(1002, Game.Yugi)); // Trap Hole
    expect(setSpellTrap(d, Game.Yugi, 1002)).toBe(true);
    p1.hand.push(handCard(1010, Game.Yugi)); // Pot of Greed para el contexto de mano
    expect(endTurn(d)).toBe(true);
    d.phase = 'Main1'; // el web aterriza en Draw; Android en Main1 (duel.cpp:869)
    p2.hand.push(handCard(61, Game.Kaiba)); // Harpie Lady, ATK 1300
    expect(normalSummon(d, Game.Kaiba, 61)).toBe(true);
    expect(d.window?.owner).toBe(Game.Yugi);

    // Ningún contexto ofrece acciones con la ventana abierta…
    expect(cardActions(d, Game.Yugi, { kind: 'setST', zone: 0 })).toEqual([]);
    expect(cardActions(d, Game.Yugi, { kind: 'hand', cardId: 1010 })).toEqual([]);
    expect(cardActions(d, Game.Yugi, { kind: 'field', zone: 0 })).toEqual([]);
    expect(openCardPopup(d, Game.Yugi, { kind: 'hand', cardId: 1010 }, { x: 0, y: 0, w: 10, h: 10 })).toBeNull();
    // …y el prompt T30 sigue vivo con sus filas.
    const rows = windowPromptRows(d, Game.Yugi);
    expect(rows.length).toBeGreaterThan(0);
    expect(rows[rows.length - 1].label).toBe('Omitir');
  });

  it('face-down flip monster with targets (Man-Eater Bug 500) offers one Cambiar fila per target', () => {
    const { d } = mainDuel({ field: [fieldCard(500, Game.Yugi, { faceUp: false, position: 'defense' })] });
    const p2 = d.players.get(Game.Kaiba)!;
    p2.field.push(fieldCard(61, Game.Kaiba), fieldCard(63, Game.Kaiba));
    const rows = cardActions(d, Game.Yugi, { kind: 'field', zone: 0 });
    const targetRows = rows.filter((r) => r.action.type === 'changePosAt');
    // filter 0x5505b0: cualquier monstruo en campo; code < 5 propio, >= 5 rival.
    expect(targetRows.length).toBe(3);
    expect(targetRows.map((r) => (r.action as { choice: number }).choice)).toEqual([1, 6, 7]);
  });

  it('spell with player targets (Fissure 1001) offers one Activar fila per target with its choice', () => {
    const { d } = mainDuel({ hand: [1001] });
    const p2 = d.players.get(Game.Kaiba)!;
    p2.field.push(fieldCard(61, Game.Kaiba), fieldCard(63, Game.Kaiba));
    const rows = cardActions(d, Game.Yugi, { kind: 'hand', cardId: 1001 });
    const targetRows = rows.filter((r) => r.action.type === 'activateAt');
    expect(targetRows.length).toBe(2);
    expect(targetRows.map((r) => (r.action as { choice: number }).choice)).toEqual([1, 2]);
    expect(rows.some((r) => r.action.type === 'activate')).toBe(false); // sin fila única
  });
});

describe('coin cards ask for a call', () => {
  it('Time Wizard offers Cara / Cruz rows that carry the engine choice 1 / 2', () => {
    const { d } = mainDuel({ field: [fieldCard(15, Game.Yugi)] });
    const rows = cardActions(d, Game.Yugi, { kind: 'field', zone: 0 }).filter((r) => r.label !== 'Cambiar');
    expect(rows.map((r) => r.label)).toEqual(['Activar: Cara', 'Activar: Cruz']);
    expect(rows.map((r) => r.action)).toEqual([
      { type: 'effectAt', cardId: 15, choice: 1 },
      { type: 'effectAt', cardId: 15, choice: 2 },
    ]);
  });

  it('Barrel Dragon keeps a single Activar row (no call)', () => {
    const { d } = mainDuel({ field: [fieldCard(742, Game.Yugi)] });
    const rows = cardActions(d, Game.Yugi, { kind: 'field', zone: 0 }).filter((r) => r.label !== 'Cambiar');
    expect(rows.map((r) => r.label)).toEqual(['Activar']);
  });

  it('the Cara call reaches the engine: a Heads toss logs the call as right', () => {
    const { d } = mainDuel({ field: [fieldCard(15, Game.Yugi)] });
    forceCoinResults(d, [0]);
    expect(activateMonsterEffect(d, Game.Yugi, 15, 1)).toBe(true);
    expect(d.log.some((l) => l.includes('Heads') && l.includes('call was right'))).toBe(true);
  });
});

describe('coin notices (CoinPresenter wording)', () => {
  it('a called toss gets a verdict, Barrel Dragon lists the faces', () => {
    expect(coinNotice([0], 0)).toBe('Salió Cara. ¡Acertaste!');
    expect(coinNotice([1], 0)).toBe('Salió Cruz. Fallaste.');
    expect(coinNotice([0, 1, 0], -1)).toBe('Resultado: Cara, Cruz, Cara');
  });

  it('the engine queues the notice for the activation', () => {
    const { d } = mainDuel({ field: [fieldCard(15, Game.Yugi)] });
    forceCoinResults(d, [1]);
    activateMonsterEffect(d, Game.Yugi, 15, 1);
    expect(d.notices).toEqual(['Salió Cruz. Fallaste.']);
  });

  it('the engine queues the coin effect with the zone, the landed faces and the call', () => {
    const { d } = mainDuel({ field: [fieldCard(15, Game.Yugi)] });
    forceCoinResults(d, [1]);
    activateMonsterEffect(d, Game.Yugi, 15, 1); // called Heads, landed Tails
    expect(d.coinFx).toEqual([{ game: Game.Yugi, zone: 0, faces: [false], calledHeads: true }]);
  });

  it('battle: an own monster offers Atacar and the Directo popup, hand stays silent', () => {
    const { d } = mainDuel({ hand: [1051], field: [fieldCard(1504, Game.Yugi)], phase: 'Battle' });
    d.openingTurn = false; // en un duelo real ya pasó el primer turno
    const rows = cardActions(d, Game.Yugi, { kind: 'field', zone: 0 });
    expect(rows.some((r) => r.label === 'Atacar')).toBe(true);
    expect(cardActions(d, Game.Yugi, { kind: 'directAttack', cardId: 1504 })).toEqual([
      { label: 'Directo', action: { type: 'attackDirect', cardId: 1504 } },
    ]);
    // En Batalla la mano no ofrece acciones (solo el popup del monstruo).
    expect(cardActions(d, Game.Yugi, { kind: 'hand', cardId: 1051 })).toEqual([]);
  });

  it('surrender: the popup offers Rendirse/Cancelar and the engine ends without stats', () => {
    const { d } = mainDuel({});
    expect(labels(cardActions(d, Game.Yugi, { kind: 'surrender' }))).toEqual(['Rendirse']);
    surrender(d, Game.Yugi);
    expect(d.surrendered).toBe(Game.Yugi);
    expect(d.winner).toBe(Game.Kaiba);
    expect(duelResult(d)).toBe(Game.Kaiba);
    surrender(d, Game.Yugi); // idempotente
    expect(d.surrendered).toBe(Game.Yugi);
  });
});
