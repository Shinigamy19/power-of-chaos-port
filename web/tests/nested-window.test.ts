import { describe, it, expect } from 'vitest';
import { newDuel, activateSetTrap, resolveTriggerWindow, type CardInstance } from '../src/duel';
import { Game } from '../src/catalog';

function field(id: number, game: Game): CardInstance {
  return { id, owner: game, zone: 'field', position: 'attack', faceUp: true, summoningSick: false, attacked: false };
}
function setST(id: number, game: Game): CardInstance {
  return { id, owner: game, zone: 'field', position: 'defense', faceUp: false, summoningSick: false, attacked: false, setThisTurn: false };
}

/**
 * Seven Tools of the Bandit 1030 (REA 0x553520, duel-effects-re.md:562-564):
 * responde a una TRAMPA activada con LP propio > 1000, paga 1000 LP y la niega.
 * Requiere una contra-ventana anidada dentro de la ventana de ataque/invocación.
 */
describe('nested window: Seven Tools 1030 counters an activated trap', () => {
  it('Seven Tools pays 1000 LP, negates the trap, and restores the parent attack window', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.openingTurn = false;
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.st = [setST(1056, Game.Yugi)]; // Mirror Force
    p2.st = [setST(1030, Game.Kaiba)]; // Seven Tools
    p2.lp = 5000;
    p1.field = [field(61, Game.Yugi)];
    p2.field = [field(63, Game.Kaiba)];
    d.window = { kind: 'attack', player: Game.Yugi, cardId: 63, owner: Game.Yugi, targetId: 61 };

    activateSetTrap(d, Game.Yugi, 1056, 0); // abre contra-ventana
    expect(d.window?.kind).toBe('trap');
    expect(activateSetTrap(d, Game.Kaiba, 1030, 0)).toBe(true); // Seven Tools niega

    expect(p2.lp).toBe(4000); // pagó 1000
    expect(p2.grave).toContain(1030);
    expect(p1.st.some((c) => c.id === 1056)).toBe(false); // Mirror Force salió (se activó)
    expect(p1.field.some((c) => c.id === 61)).toBe(true); // atacante NO destruido (Mirror Force negada)
    expect(d.window?.kind).toBe('attack'); // ventana padre reanudada
  });

  it('declining Seven Tools resolves the original trap and restores the parent window', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.openingTurn = false;
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.st = [setST(1056, Game.Yugi)]; // Mirror Force
    p2.st = [setST(1030, Game.Kaiba)];
    p2.lp = 5000;
    p1.field = [field(61, Game.Yugi)];
    p2.field = [field(63, Game.Kaiba)];
    d.window = { kind: 'attack', player: Game.Yugi, cardId: 63, owner: Game.Yugi, targetId: 61 };

    activateSetTrap(d, Game.Yugi, 1056, 0);
    resolveTriggerWindow(d); // rival declina Seven Tools

    expect(p2.field.some((c) => c.id === 63)).toBe(false); // Mirror Force resolvió: destruyó monstruo del rival
    expect(p2.st.some((c) => c.id === 1030)).toBe(true); // Seven Tools sigue seteada
    expect(p2.lp).toBe(5000); // no pagó
    expect(p1.st.some((c) => c.id === 1056)).toBe(false); // Mirror Force se activó
  });

  it('opening a trap response window stacks the parent attack window', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.openingTurn = false;
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.st = [setST(1056, Game.Yugi)]; // Mirror Force del humano
    p2.st = [setST(1030, Game.Kaiba)]; // Seven Tools del rival
    p1.field = [field(61, Game.Yugi)]; // atacante
    p2.field = [field(63, Game.Kaiba)]; // atacante rival
    d.window = { kind: 'attack', player: Game.Yugi, cardId: 63, owner: Game.Yugi, targetId: 61 };

    // El humano activa Mirror Force -> el rival tiene Seven Tools -> contra-ventana.
    expect(activateSetTrap(d, Game.Yugi, 1056, 0)).toBe(true);
    expect(d.window?.kind).toBe('trap'); // contra-ventana abierta
    expect(d.window?.owner).toBe(Game.Kaiba);
  });
});
