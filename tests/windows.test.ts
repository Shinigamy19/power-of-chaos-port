import { describe, it, expect } from 'vitest';
import {
  newDuel, normalSummon, setMonster, setSpellTrap, changeBattlePosition,
  attack, endTurn, nextPhase, activateHandSpell, activateSetTrap,
  resolveTriggerWindow, activateSelfTrigger, pendingTriggers, triggerWindow,
} from '../src/duel';
import { Game } from '../src/catalog';
import { lookupCard } from '../src/content';

function handCard(id: number, game: Game) {
  return { id, owner: game, zone: 'hand' as const, position: 'attack' as const, faceUp: true, summoningSick: true, attacked: false };
}

function fieldCard(id: number, game: Game) {
  return { id, owner: game, zone: 'field' as const, position: 'attack' as const, faceUp: true, summoningSick: false, attacked: false };
}

function setCard(id: number, game: Game, setThisTurn = false) {
  return { id, owner: game, zone: 'field' as const, position: 'defense' as const, faceUp: false, summoningSick: true, attacked: false, setThisTurn };
}

/** Yugi setea Trap Hole, pasa el turno e invoca el rival con ATK >= 1000: abre la ventana. */
function openTrapHoleWindow() {
  const d = newDuel(Game.Yugi, Game.Kaiba);
  d.phase = 'Main1'; // gate de fase: solo Main1/Main2 aceptan jugar (duel.cpp:982/1073)
  const p1 = d.players.get(Game.Yugi)!;
  const p2 = d.players.get(Game.Kaiba)!;
  p1.hand.push(handCard(1002, Game.Yugi));
  expect(setSpellTrap(d, Game.Yugi, 1002)).toBe(true);
  endTurn(d);
  d.phase = 'Main1'; // el web aterriza en Draw; Android en Main1 (duel.cpp:869)
  p2.hand.push(handCard(61, Game.Kaiba)); // Harpie Lady, ATK 1300 >= 1000
  expect(normalSummon(d, Game.Kaiba, 61)).toBe(true);
  expect(d.window).toBeDefined();
  return { d, p1, p2 };
}

describe('response windows T23', () => {
  it('Trap Hole window opens on an opponent summon and destroys the summoned monster', () => {
    const { d, p1, p2 } = openTrapHoleWindow();
    // La ventana pertenece al OONENTE del que invoca (duel.cpp:1124-1152).
    expect(d.window!.kind).toBe('summon');
    expect(d.window!.owner).toBe(Game.Yugi);
    expect(d.window!.player).toBe(Game.Kaiba);
    expect(d.window!.cardId).toBe(61);
    expect(pendingTriggers(d)).toContain(1002);
    expect(d.log.some((l) => l.includes('Response window opens'))).toBe(true);
    // Activar resuelve DestroySummonedMonster con el contexto de la ventana
    // y la trampa sale de la fila hacia el cementerio.
    expect(activateSetTrap(d, Game.Yugi, 1002)).toBe(true);
    expect(d.window).toBeUndefined();
    expect(p2.field.length).toBe(0);
    expect(p2.grave).toContain(61);
    expect(p1.grave).toContain(1002);
    expect(p1.st.length).toBe(0);
    expect(d.log.some((l) => l.includes('activates'))).toBe(true);
  });

  it('declining the summon window keeps the summoned monster on the field', () => {
    const { d, p1, p2 } = openTrapHoleWindow();
    expect(resolveTriggerWindow(d)).toBe(true);
    expect(d.window).toBeUndefined();
    expect(p2.field.length).toBe(1); // el monstruo sobrevive
    expect(p2.grave.length).toBe(0);
    expect(p1.st.length).toBe(1); // la trampa no se gastó
    expect(p1.grave.length).toBe(0);
    expect(d.log.some((l) => l.includes('declines to activate'))).toBe(true);
    // Con la ventana cerrada el turno del jugador vuelve a avanzar.
    expect(nextPhase(d)).toBe(true);
  });

  it('Trap Hole does not answer a summoned monster with less than 1000 ATK', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1'; // gate de fase (duel.cpp:982/1073)
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.hand.push(handCard(1002, Game.Yugi));
    setSpellTrap(d, Game.Yugi, 1002);
    endTurn(d);
    d.phase = 'Main1'; // el web aterriza en Draw; Android en Main1 (duel.cpp:869)
    p2.hand.push(handCard(500, Game.Kaiba)); // Man-Eater Bug, ATK 450 < 1000
    expect(normalSummon(d, Game.Kaiba, 500)).toBe(true);
    expect(d.window).toBeUndefined();
    expect(p2.field.length).toBe(1);
  });

  it('every player action is refused while a window is open (WindowOpen)', () => {
    const { d, p2 } = openTrapHoleWindow();
    // Kaiba (jugador del turno) tiene TODO listo para actuar: si la ventana
    // no bloqueara, cada una de estas acciones tendría éxito.
    p2.field.push(fieldCard(63, Game.Kaiba)); // Tiger Axe, listo para atacar
    p2.hand.push(handCard(500, Game.Kaiba), handCard(1061, Game.Kaiba), handCard(1010, Game.Kaiba));
    p2.st.push(setCard(1002, Game.Kaiba)); // trampa propia: igual no puede activar
    d.phase = 'Battle';
    expect(attack(d, 63)).toBe(false); // directo: el campo de Yugi está vacío
    expect(normalSummon(d, Game.Kaiba, 500)).toBe(false);
    expect(setMonster(d, Game.Kaiba, 500)).toBe(false);
    expect(setSpellTrap(d, Game.Kaiba, 1061)).toBe(false);
    // La ventana es estructuralmente del DUEÑO (Yugi): el rival no activa.
    expect(activateSetTrap(d, Game.Kaiba, 1002)).toBe(false);
    d.phase = 'Main1';
    expect(changeBattlePosition(d, Game.Kaiba, 63)).toBe(false);
    expect(activateHandSpell(d, Game.Kaiba, 1010)).toBe(false);
    expect(nextPhase(d)).toBe(false);
    expect(d.phase).toBe('Main1');
    expect(endTurn(d)).toBe(false);
    expect(d.turnPlayer).toBe(Game.Kaiba);
    // Cerrar la ventana levanta el bloqueo.
    expect(resolveTriggerWindow(d)).toBe(true);
    // T36 (duel.cpp:981): Kaiba ya invocó en su turno (la ventana anterior) —
    // se pasa el turno y se vuelve para que la invocación de abajo sea legal.
    expect(endTurn(d)).toBe(true);
    expect(endTurn(d)).toBe(true);
    d.phase = 'Main1'; // gate de fase tras el segundo pase (web aterriza en Draw)
    expect(normalSummon(d, Game.Kaiba, 500)).toBe(true);
    expect(d.window).toBeUndefined(); // ATK 450 < 1000: no reabre Trap Hole
  });

  it('Magic Cylinder cancels the pending attack: no battle damage, attacker still spent its attack', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Battle';
    d.openingTurn = false; // fixture Battle forzado: el opener no entra a Battle (duel.cpp:960/3387)
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.field.push(fieldCard(61, Game.Yugi)); // Harpie Lady, ATK 1300
    p2.st.push(setCard(1214, Game.Kaiba)); // Magic Cylinder (seteada el turno anterior)
    expect(attack(d, 61)).toBe(true); // ataque directo declarado → ventana
    expect(triggerWindow(d)?.kind).toBe('attack');
    expect(d.window!.owner).toBe(Game.Kaiba); // el defensor responde
    expect(d.window!.player).toBe(Game.Yugi); // el ATACANTE es el contexto
    expect(d.window!.cardId).toBe(61);
    expect(pendingTriggers(d)).toContain(1214);
    const attacker = p1.field[0];
    expect(attacker.attacked).toBe(false); // pendiente: sin marcar aún
    expect(p1.lp).toBe(8000);
    expect(p2.lp).toBe(8000);
    expect(d.pendingAttackCancelled).toBeFalsy(); // reset al abrir (duel.cpp:3315)
    expect(activateSetTrap(d, Game.Kaiba, 1214)).toBe(true);
    expect(d.window).toBeUndefined();
    expect(attacker.attacked).toBe(true); // PIN: el ataque se declaró y gastó su ataque
    expect(p2.lp).toBe(8000); // sin daño de batalla
    expect(p1.lp).toBe(8000 - 1300); // Magic Cylinder quema al atacante (ATK 1300)
    expect(p2.grave).toContain(1214);
    expect(p2.st.length).toBe(0);
    expect(d.pendingAttackCancelled).toBeFalsy(); // flag consumido al cerrar
  });

  it('declining the attack window resolves the normal direct damage', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Battle';
    d.openingTurn = false; // fixture Battle forzado: el opener no entra a Battle (duel.cpp:960/3387)
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.field.push(fieldCard(61, Game.Yugi));
    p2.st.push(setCard(1214, Game.Kaiba));
    expect(attack(d, 61)).toBe(true);
    const attacker = p1.field[0];
    expect(resolveTriggerWindow(d)).toBe(true);
    expect(d.window).toBeUndefined();
    expect(attacker.attacked).toBe(true);
    expect(p2.lp).toBe(8000 - 1300); // el ataque directo resuelve normal
    expect(p1.lp).toBe(8000); // sin quema: la trampa no se activó
    expect(p2.st.length).toBe(1); // la trampa no se gastó al declinar
    expect(p2.grave.length).toBe(0);
  });

  it('Mirror Force destroys the attacker monsters and deals no damage', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Battle';
    d.openingTurn = false; // fixture Battle forzado: el opener no entra a Battle (duel.cpp:960/3387)
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.field.push(fieldCard(61, Game.Yugi)); // atacante ATK 1300
    p2.field.push(fieldCard(62, Game.Kaiba)); // defensor (no llega a ser dañado)
    p2.st.push(setCard(1056, Game.Kaiba)); // Mirror Force
    expect(pendingTriggers(d)).toEqual([]); // sin ventana no hay candidatos
    expect(attack(d, 61, 62)).toBe(true);
    expect(d.window?.kind).toBe('attack');
    expect(pendingTriggers(d)).toContain(1056);
    expect(activateSetTrap(d, Game.Kaiba, 1056)).toBe(true);
    expect(d.window).toBeUndefined();
    expect(p1.field.length).toBe(0); // los monstruos en posición de ataque del atacante mueren
    expect(p1.grave).toContain(61);
    expect(p2.field.length).toBe(1); // el defensor sobrevive
    expect(p1.lp).toBe(8000); // sin daño de batalla
    expect(p2.lp).toBe(8000);
  });

  it('Sangan destroyed by battle queues a self-trigger; activating searches a monster with 1500 ATK or less', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Battle';
    d.openingTurn = false; // fixture Battle forzado: el opener no entra a Battle (duel.cpp:960/3387)
    d.turnPlayer = Game.Kaiba; // Kaiba ataca
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.field.push(fieldCard(47, Game.Yugi)); // Sangan, ATK 1000
    p2.field.push(fieldCard(62, Game.Kaiba)); // atacante ATK 1950
    p1.deck.push(500); // monstruo con ATK <= 1500 garantizado en el mazo
    const handBefore = p1.hand.length;
    expect(attack(d, 62, 47)).toBe(true);
    expect(p1.grave).toContain(47); // la carta ya está en el cementerio
    expect(d.window?.kind).toBe('self');
    expect(d.window?.owner).toBe(Game.Yugi); // su CONTROLADOR responde
    expect(triggerWindow(d)?.cardId).toBe(47);
    expect(d.selfTriggers.length).toBe(1);
    expect(d.log.some((l) => l.includes('Response window opens'))).toBe(true);
    // El daño normal de la batalla YA se aplicó antes de abrir la ventana.
    expect(p1.lp).toBe(8000 - 950);
    expect(p2.field[0].attacked).toBe(true);
    expect(activateSelfTrigger(d, Game.Yugi)).toBe(true);
    expect(d.window).toBeUndefined();
    expect(d.selfTriggers.length).toBe(0);
    expect(p1.hand.length).toBe(handBefore + 1);
    const added = p1.hand[p1.hand.length - 1];
    const def = lookupCard(added.id)!;
    expect(def.isSpell).toBe(false);
    expect(def.isTrap).toBe(false);
    expect(def.atk).toBeLessThanOrEqual(1500);
    expect(p1.grave).toContain(47); // el trigger no saca la carta del cementerio
  });

  it('declining the Sangan window queues nothing and adds no card to the hand', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Battle';
    d.openingTurn = false; // fixture Battle forzado: el opener no entra a Battle (duel.cpp:960/3387)
    d.turnPlayer = Game.Kaiba;
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.field.push(fieldCard(47, Game.Yugi));
    p2.field.push(fieldCard(62, Game.Kaiba));
    const handBefore = p1.hand.length;
    expect(attack(d, 62, 47)).toBe(true);
    expect(d.window?.kind).toBe('self');
    expect(resolveTriggerWindow(d)).toBe(true);
    expect(d.window).toBeUndefined();
    expect(d.selfTriggers.length).toBe(0); // declinar descarta ESE trigger
    expect(p1.hand.length).toBe(handBefore);
    expect(p1.grave).toContain(47);
    expect(d.log.some((l) => l.includes('declines to activate'))).toBe(true);
  });

  it('a trap cannot be activated the turn it was set (setThisTurn)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1'; // gate de fase (duel.cpp:982)
    d.turnPlayer = Game.Kaiba; // gate de turno: solo el jugador del turno invoca (duel.cpp:985)
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    // Trampa seteada EN ESTE TURNO (sin pasar por endTurn).
    p1.st.push(setCard(1002, Game.Yugi, true));
    p2.hand.push(handCard(61, Game.Kaiba));
    expect(normalSummon(d, Game.Kaiba, 61)).toBe(true);
    expect(d.window).toBeDefined();
    // Los candidatos NO filtran setThisTurn (duel.cpp:2729-2743)...
    expect(pendingTriggers(d)).toContain(1002);
    // ...pero activate_set_trap la rechaza y la ventana queda abierta.
    expect(activateSetTrap(d, Game.Yugi, 1002)).toBe(false);
    expect(d.window).toBeDefined();
    expect(p2.field.length).toBe(1);
    expect(p1.st.length).toBe(1);
    expect(p1.grave.length).toBe(0);
    // Tampoco el dueño equivocado puede activar.
    expect(activateSetTrap(d, Game.Kaiba, 1002)).toBe(false);
    expect(resolveTriggerWindow(d)).toBe(true);
    expect(d.window).toBeUndefined();
  });

  it('endTurn clears setThisTurn on the spell/trap rows so traps answer the rival turn', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1'; // gate de fase (duel.cpp:1073)
    const p1 = d.players.get(Game.Yugi)!;
    p1.hand.push(handCard(1002, Game.Yugi));
    expect(setSpellTrap(d, Game.Yugi, 1002)).toBe(true);
    expect(p1.st[0].setThisTurn).toBe(true);
    expect(endTurn(d)).toBe(true);
    expect(p1.st[0].setThisTurn).toBe(false);
  });
});
