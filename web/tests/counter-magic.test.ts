import { describe, it, expect } from 'vitest';
import {
  newDuel, activateHandSpell, activateSetTrap, resolveTriggerWindow,
  applyAIAction, setAiLevelProvider, setAiHumanSeat,
  type CardInstance,
} from '../src/duel';
import { Game } from '../src/catalog';
import { windowPromptRows } from '../src/ui';
import { effectTable as effectTableRef } from '../src/effects';

function hand(id: number, game: Game): CardInstance {
  return { id, owner: game, zone: 'hand', position: 'attack', faceUp: true, summoningSick: true, attacked: false };
}
function field(id: number, game: Game): CardInstance {
  return { id, owner: game, zone: 'field', position: 'attack', faceUp: true, summoningSick: false, attacked: false };
}
function setST(id: number, game: Game): CardInstance {
  return { id, owner: game, zone: 'field', position: 'defense', faceUp: false, summoningSick: true, attacked: false, setThisTurn: false };
}

/**
 * Ground truth REA: Magic Jammer 1029 responde a la activación de un HECHIZO
 * (pending type 0x16) descartando 1 carta no-hechizo (duel-effects-re.md:554-558).
 * Hoy el web resuelve el hechizo inline sin ventana de contra-magia.
 */
describe('counter-magic response windows (REA ground truth)', () => {
  it('opens a spell response window when the rival holds a set Magic Jammer (1029)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    d.openingTurn = false;
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.hand = [hand(336, Game.Yugi)]; // Raigeki
    p2.field = [field(61, Game.Kaiba)]; // monstruo a destruir
    p2.st = [setST(1029, Game.Kaiba)]; // Magic Jammer seteado turno anterior
    p2.hand = [hand(50, Game.Kaiba)]; // monstruo descartable (coste del Jammer)

    activateHandSpell(d, Game.Yugi, 336);

    expect(d.window?.kind).toBe('spell');
    expect(d.window?.owner).toBe(Game.Kaiba);
    expect(p2.field.length).toBe(1); // Raigeki aún NO resolvió
  });

  it('Magic Jammer negates the pending spell and resolves it to the graveyard', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    d.openingTurn = false;
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.hand = [hand(336, Game.Yugi)];
    p2.field = [field(61, Game.Kaiba)];
    p2.st = [setST(1029, Game.Kaiba)];
    p2.hand = [hand(50, Game.Kaiba)];

    activateHandSpell(d, Game.Yugi, 336);
    expect(activateSetTrap(d, Game.Kaiba, 1029, 1)).toBe(true); // descarta su zona 0

    expect(d.window).toBeUndefined();
    expect(p2.field.length).toBe(1); // monstruo NO destruido (hechizo negado)
    expect(p2.grave).toContain(1029); // el Jammer fue al cementerio
    expect(p2.hand.length).toBe(0); // pagó el coste (descartó 1)
    expect(p1.grave).toContain(336); // Raigeki negado -> cementerio
  });

  it('the human response prompt offers the set Magic Jammer as an activation row', () => {
    // Kaiba activa (turnPlayer) y Yugi es el humano que debe responder.
    const d = newDuel(Game.Kaiba, Game.Yugi);
    d.phase = 'Main1';
    d.openingTurn = false;
    const p1 = d.players.get(Game.Kaiba)!; // activador
    const p2 = d.players.get(Game.Yugi)!; // humano que contraataca
    p1.hand = [hand(336, Game.Kaiba)];
    p2.field = [field(61, Game.Yugi)]; // monstruo RIVAL (requerimiento de Raigeki)
    p2.st = [setST(1029, Game.Yugi)];
    p2.hand = [hand(50, Game.Yugi)];
    activateHandSpell(d, Game.Kaiba, 336);
    expect(d.window?.owner).toBe(Game.Yugi);
    const rows = windowPromptRows(d, Game.Yugi);
    // El Jammer pide elegir qué carta descartar (picker humano del original).
    expect(rows.some((r) => String(r.decision).startsWith('discard:'))).toBe(true);
    expect(rows[rows.length - 1].label).toBe('Omitir');
  });

  it('Dark Hole 335 is countered by White Hole 1019 with no discard cost (REA dispatcher 0x3fb)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    d.openingTurn = false;
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.hand = [hand(335, Game.Yugi)]; // Dark Hole
    p1.field = [field(61, Game.Yugi)];
    p2.field = [field(63, Game.Kaiba)];
    p2.st = [setST(1019, Game.Kaiba), setST(1029, Game.Kaiba)]; // White Hole + Jammer
    p2.hand = []; // sin cartas: la contra debe ser gratis (1019), no el Jammer

    activateHandSpell(d, Game.Yugi, 335);
    expect(d.window?.kind).toBe('spell');
    const fx = effectTableRef.find(1019)!;
    expect(fx.counterSpell).toBe(true);
    expect(activateSetTrap(d, Game.Kaiba, 1019, 0)).toBe(true);
    expect(p1.field.length).toBe(1); // monstruo propio NO destruido (Dark Hole negado)
    expect(p2.field.length).toBe(1);
    expect(d.window).toBeUndefined();
  });

  it('Raigeki 336 is countered by Anti Raigeki 1022 (REA dispatcher 0x3fe)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    d.openingTurn = false;
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.hand = [hand(336, Game.Yugi)];
    p2.field = [field(61, Game.Kaiba)];
    p2.st = [setST(1022, Game.Kaiba)];
    p2.hand = []; // sin descarte: 1022 es gratis

    activateHandSpell(d, Game.Yugi, 336);
    expect(d.window?.kind).toBe('spell');
    expect(activateSetTrap(d, Game.Kaiba, 1022, 0)).toBe(true);
    expect(p2.field.length).toBe(1); // monstruo NO destruido
  });

  it("Harpie's Feather Duster 671 is countered by Gryphon Wing 1062 (REA dispatcher 0x426)", () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    d.openingTurn = false;
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.hand = [hand(671, Game.Yugi)]; // Harpie's Feather Duster (0x29f)
    p2.st = [setST(1062, Game.Kaiba)]; // Gryphon Wing seteada
    p2.hand = []; // sin descarte: 1062 es gratis

    activateHandSpell(d, Game.Yugi, 671);
    expect(d.window?.kind).toBe('spell');
    expect(activateSetTrap(d, Game.Kaiba, 1062, 0)).toBe(true);
    expect(d.window).toBeUndefined();
    expect(p2.grave).toContain(1062);
  });

  it('the human discard picker offers one row per non-Spell card when countering with Jammer', () => {
    // Kaiba activa, Yugi (humano) contraataca con Magic Jammer y elige qué descartar.
    const d = newDuel(Game.Kaiba, Game.Yugi);
    d.phase = 'Main1';
    d.openingTurn = false;
    const p1 = d.players.get(Game.Kaiba)!;
    const p2 = d.players.get(Game.Yugi)!;
    p1.hand = [hand(336, Game.Kaiba)];
    p2.field = [field(61, Game.Kaiba)];
    p2.st = [setST(1029, Game.Yugi)];
    p2.hand = [hand(50, Game.Yugi), hand(51, Game.Yugi)]; // 2 monstruos descartables
    activateHandSpell(d, Game.Kaiba, 336);
    const rows = windowPromptRows(d, Game.Yugi);
    const discardRows = rows.filter((r) => String(r.decision).startsWith('discard:'));
    expect(discardRows.length).toBe(2);
  });

  it('declining the window lets the pending spell resolve normally', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    d.openingTurn = false;
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.hand = [hand(336, Game.Yugi)];
    p2.field = [field(61, Game.Kaiba)];
    p2.st = [setST(1029, Game.Kaiba)];
    p2.hand = [hand(50, Game.Kaiba)];

    activateHandSpell(d, Game.Yugi, 336);
    resolveTriggerWindow(d); // rival declina

    expect(d.window).toBeUndefined();
    expect(p2.field.length).toBe(0); // Raigeki resolvió: destruyó el monstruo
    expect(p2.st.length).toBe(1); // Jammer sigue seteado
  });

  it('AI responds to a spell with Magic Jammer when window opens (D13 dispatcher)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    d.openingTurn = false;
    setAiLevelProvider(() => 5);
    setAiHumanSeat(Game.Yugi);
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!; // AI responder
    p1.hand = [hand(336, Game.Yugi)]; // Raigeki
    p2.field = [field(61, Game.Kaiba)];
    p2.st = [setST(1029, Game.Kaiba)]; // Magic Jammer
    p2.hand = [hand(50, Game.Kaiba)]; // discard fodder
    activateHandSpell(d, Game.Yugi, 336);
    expect(d.window?.kind).toBe('spell');
    expect(d.window?.owner).toBe(Game.Kaiba);
    applyAIAction(d, Game.Kaiba);
    expect(d.window).toBeUndefined();
    expect(p2.field.length).toBe(1); // negated
    expect(p2.grave).toContain(1029);
  });
});
