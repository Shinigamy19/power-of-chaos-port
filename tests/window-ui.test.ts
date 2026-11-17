import { describe, it, expect } from 'vitest';
import {
  windowClickDecision, windowKeyAction, windowPromptRows,
} from '../src/ui';
import {
  newDuel, setSpellTrap, endTurn, normalSummon, attack,
  activateSetTrap, resolveTriggerWindow, pendingTriggers, applyAIAction,
} from '../src/duel';
import { Game } from '../src/catalog';
import { getCardName } from '../src/content';

function handCard(id: number, game: Game) {
  return { id, owner: game, zone: 'hand' as const, position: 'attack' as const, faceUp: true, summoningSick: true, attacked: false };
}

function fieldCard(id: number, game: Game) {
  return { id, owner: game, zone: 'field' as const, position: 'attack' as const, faceUp: true, summoningSick: false, attacked: false };
}

function setCard(id: number, game: Game, setThisTurn = false) {
  return { id, owner: game, zone: 'field' as const, position: 'defense' as const, faceUp: false, summoningSick: true, attacked: false, setThisTurn };
}

/** Centro del slot S/T propio zona `zone` (mismo cálculo de zoneRect en ui.ts: 330+zone*77.4, 406, 77.4×96 con sx=1.6/sy=1.2). */
function myStSlotCenter(zone: number): { x: number; y: number } {
  const x = (330 + zone * 77.4) * 1.6;
  const y = 406 * 1.2;
  const w = 77.4 * 1.6;
  const h = 96 * 1.2;
  return { x: x + w / 2, y: y + h / 2 };
}

/** Ventana de invocación DUEÑA del humano: Yugi setea Trap Hole, Kaiba invoca con ATK >= 1000. */
function humanSummonWindow() {
  const d = newDuel(Game.Yugi, Game.Kaiba);
  d.phase = 'Main1'; // gate de fase: jugar solo en Main1/Main2 (duel.cpp:1073)
  const p1 = d.players.get(Game.Yugi)!;
  const p2 = d.players.get(Game.Kaiba)!;
  p1.hand.push(handCard(1002, Game.Yugi));
  expect(setSpellTrap(d, Game.Yugi, 1002)).toBe(true);
  expect(endTurn(d)).toBe(true);
  d.phase = 'Main1'; // el web aterriza en Draw; Android en Main1 (duel.cpp:869)
  p2.hand.push(handCard(61, Game.Kaiba)); // Harpie Lady, ATK 1300
  expect(normalSummon(d, Game.Kaiba, 61)).toBe(true);
  expect(d.window?.kind).toBe('summon');
  expect(d.window?.owner).toBe(Game.Yugi);
  return { d, p1, p2 };
}

/** Ventana de invocación dueña de la IA: Kaiba setea Trap Hole, el humano (Yugi) invoca. */
function aiOwnedWindow() {
  const d = newDuel(Game.Yugi, Game.Kaiba);
  d.phase = 'Main1'; // gate de fase (duel.cpp:1073)
  d.turnPlayer = Game.Kaiba; // gate de turno: Kaiba setea en SU turno (duel.cpp:985)
  const p1 = d.players.get(Game.Yugi)!;
  const p2 = d.players.get(Game.Kaiba)!;
  p2.hand.push(handCard(1002, Game.Kaiba));
  expect(setSpellTrap(d, Game.Kaiba, 1002)).toBe(true);
  // Dos cambios de turno: la trampa deja de estar setThisTurn (no puede
  // activarse el turno en que se seteó) y vuelta al turno del humano.
  expect(endTurn(d)).toBe(true);
  expect(endTurn(d)).toBe(true);
  d.phase = 'Main1'; // el web aterriza en Draw; Android en Main1 (duel.cpp:869)
  d.turnPlayer = Game.Yugi; // los dos pases dejaron el turno en Kaiba: lo vuelve el humano
  p1.hand.push(handCard(61, Game.Yugi)); // Harpie Lady, ATK 1300
  expect(normalSummon(d, Game.Yugi, 61)).toBe(true);
  expect(d.window?.kind).toBe('summon');
  expect(d.window?.owner).toBe(Game.Kaiba);
  return { d, p1, p2 };
}

/** Ventana self del humano: Sangan de Yugi destruido en batalla por Kaiba. */
function humanSelfWindow() {
  const d = newDuel(Game.Yugi, Game.Kaiba);
  d.phase = 'Battle';
  d.openingTurn = false; // fixture Battle forzado: el opener no ataca (duel.cpp:3387)
  d.turnPlayer = Game.Kaiba;
  const p1 = d.players.get(Game.Yugi)!;
  const p2 = d.players.get(Game.Kaiba)!;
  p1.field.push(fieldCard(47, Game.Yugi)); // Sangan
  p2.field.push(fieldCard(62, Game.Kaiba));
  p1.deck.push(500);
  expect(attack(d, 62, 47)).toBe(true);
  expect(d.window?.kind).toBe('self');
  expect(d.window?.owner).toBe(Game.Yugi);
  return { d, p1, p2 };
}

describe('window UI driver T30', () => {
  it('AI-owned window is answered by the AI, never declined by the UI', () => {
    // Sin ventana: la entrada normal procede.
    const fresh = newDuel(Game.Yugi, Game.Kaiba);
    expect(windowClickDecision(fresh, Game.Yugi, 640, 360)).toBeNull();

    // Ventana dueña de la IA (Kaiba): la UI no la cierra ni la declina; la
    // entrada se traga y el tick de IA la responde (respond_window, T28).
    const ai = aiOwnedWindow();
    expect(pendingTriggers(ai.d)).toContain(1002);
    expect(windowClickDecision(ai.d, Game.Yugi, 640, 360)).toBe('ignore');
    expect(windowKeyAction(ai.d, Game.Yugi, 'Escape')).toBe('block');
    expect(ai.d.window).toBeDefined();

    // El tick de IA (applyAIAction con el dueño) la responde: Kaiba sin
    // cuerpo propio activa Trap Hole (gate ai.cpp:766-772) y destruye al
    // invocador — las trampas de la IA SÍ disparan contra el humano.
    applyAIAction(ai.d, Game.Kaiba);
    expect(ai.d.window).toBeUndefined();
    expect(ai.p1.field.length).toBe(0);
    expect(ai.p1.grave).toContain(61);
  });

  it('human summon window: click on the eligible set card activates it, anywhere else declines', () => {
    const { d } = humanSummonWindow();
    expect(pendingTriggers(d)).toContain(1002);

    // Clic sobre la carta seteada elegible de la fila S/T propia → activar esa carta.
    const slot = myStSlotCenter(0);
    expect(windowClickDecision(d, Game.Yugi, slot.x, slot.y)).toBe('activate:1002');

    // Clic en el prompt: fila "Activar: <nombre>" → activar; fila "Omitir" → declinar.
    const rows = windowPromptRows(d, Game.Yugi);
    expect(rows.length).toBe(2);
    expect(rows[0].label).toBe(`Activar: ${getCardName(1002)}`);
    expect(rows[0].decision).toBe('activate:1002');
    expect(rows[1].label).toBe('Omitir');
    expect(rows[1].decision).toBe('decline');
    expect(windowClickDecision(d, Game.Yugi, rows[0].rect.x + 5, rows[0].rect.y + 5)).toBe('activate:1002');
    expect(windowClickDecision(d, Game.Yugi, rows[1].rect.x + 5, rows[1].rect.y + 5)).toBe('decline');

    // Cualquier otro lugar (panel de detalle, campo, mano) → declinar.
    expect(windowClickDecision(d, Game.Yugi, 60, 600)).toBe('decline');
    expect(windowClickDecision(d, Game.Yugi, 700, 150)).toBe('decline');
    expect(windowClickDecision(d, Game.Yugi, 640, 690)).toBe('decline');
  });

  it('without an open window the decision is null so normal input proceeds', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    const slot = myStSlotCenter(0);
    expect(windowClickDecision(d, Game.Yugi, slot.x, slot.y)).toBeNull();
    expect(windowClickDecision(d, Game.Yugi, 640, 360)).toBeNull();
    expect(windowClickDecision(null, Game.Yugi, 640, 360)).toBeNull();
    expect(windowKeyAction(d, Game.Yugi, 'Escape')).toBeNull();
  });

  it('self window: the affirmative prompt area activates, any other click declines', () => {
    const { d } = humanSelfWindow();
    const rows = windowPromptRows(d, Game.Yugi);
    expect(rows.length).toBe(2);
    expect(rows[0].label).toBe(`Activar: ${getCardName(47)}`);
    expect(rows[0].decision).toBe('activateSelf');
    expect(rows[1].label).toBe('Omitir');

    const yes = rows[0].rect;
    expect(windowClickDecision(d, Game.Yugi, yes.x + yes.w / 2, yes.y + yes.h / 2)).toBe('activateSelf');
    // Fuera del área afirmativa → declinar (incluida la fila Omitir y el resto de la pantalla).
    expect(windowClickDecision(d, Game.Yugi, rows[1].rect.x + 5, rows[1].rect.y + 5)).toBe('decline');
    expect(windowClickDecision(d, Game.Yugi, 60, 600)).toBe('decline');
    expect(windowClickDecision(d, Game.Yugi, 640, 690)).toBe('decline');
  });

  it('a window owned by the AI swallows every click and key (the AI answers it)', () => {
    const { d } = aiOwnedWindow();
    // Sin filas de prompt: no hay nada que el humano activar.
    expect(windowPromptRows(d, Game.Yugi)).toEqual([]);
    // Todo clic se traga sin cerrar la ventana: el humano nunca declina la
    // ventana de la IA (la responde respond_window en el tick de IA).
    const slot = myStSlotCenter(0);
    expect(windowClickDecision(d, Game.Yugi, slot.x, slot.y)).toBe('ignore');
    expect(windowClickDecision(d, Game.Yugi, 640, 360)).toBe('ignore');
    expect(windowClickDecision(d, Game.Yugi, 60, 600)).toBe('ignore');
    expect(windowKeyAction(d, Game.Yugi, 'Escape')).toBe('block');
    expect(d.window).toBeDefined(); // nada la cerró
  });

  it('an eligible card the engine refuses (setThisTurn) keeps the window open: the click is ignored', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1'; // gate de fase (duel.cpp:982)
    d.turnPlayer = Game.Kaiba; // gate de turno: la invocación abre la ventana (duel.cpp:985)
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.st.push(setCard(1002, Game.Yugi, true)); // seteada EN este turno
    p2.hand.push(handCard(61, Game.Kaiba));
    expect(normalSummon(d, Game.Kaiba, 61)).toBe(true);
    expect(d.window?.owner).toBe(Game.Yugi);
    // pendingTriggers la lista como candidata y el clic decide activar...
    expect(pendingTriggers(d)).toContain(1002);
    const slot = myStSlotCenter(0);
    expect(windowClickDecision(d, Game.Yugi, slot.x, slot.y)).toBe('activate:1002');
    // ...pero el motor la rechaza (TrapJustSet): la ventana sigue abierta.
    expect(activateSetTrap(d, Game.Yugi, 1002)).toBe(false);
    expect(d.window).toBeDefined();
    expect(p1.st.length).toBe(1);
    // Y el humano puede declinar para desbloquear.
    expect(resolveTriggerWindow(d)).toBe(true);
    expect(d.window).toBeUndefined();
  });

  it('window key handling: Escape declines, other keys are blocked, no window proceeds', () => {
    const { d } = humanSummonWindow();
    expect(windowKeyAction(d, Game.Yugi, 'Escape')).toBe('decline');
    expect(windowKeyAction(d, Game.Yugi, ' ')).toBe('block');
    expect(windowKeyAction(d, Game.Yugi, 's')).toBe('block');
    // Sin ventana: la tecla maneja el duelo normal.
    const fresh = newDuel(Game.Yugi, Game.Kaiba);
    expect(windowKeyAction(fresh, Game.Yugi, 'Escape')).toBeNull();
    expect(windowKeyAction(fresh, Game.Yugi, ' ')).toBeNull();
  });
});
