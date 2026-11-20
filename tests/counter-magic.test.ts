import { describe, it, expect } from 'vitest';
import {
  newDuel, activateHandSpell, activateSetTrap, resolveTriggerWindow,
  applyAIAction, setAiLevelProvider, setAiHumanSeat,
  type CardInstance,
} from '../src/duel';
import { Game } from '../src/catalog';
import { windowPromptRows } from '../src/ui';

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
    expect(rows.some((r) => r.label.includes('Magic Jammer'))).toBe(true);
    expect(rows[rows.length - 1].label).toBe('Omitir');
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
});
