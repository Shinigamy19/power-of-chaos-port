import { describe, it, expect } from 'vitest';
import {
  newDuel, activateHandSpell, activateSetTrap, resolveTriggerWindow,
  type CardInstance,
} from '../src/duel';
import { Game } from '../src/catalog';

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
 * Sistema de cadenas: Raigeki (336) -> Magic Jammer (1029) -> Seven Tools (1030).
 * El último eslabón resuelve primero (LIFO): negar el Jammer deja resolver a Raigeki.
 * Evidencia: S23 (duel.cpp:3865-4227) + chain.txt/disable.txt del pack original.
 */
describe('chain system (spell -> Jammer -> Seven Tools)', () => {
  function setup() {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    d.openingTurn = false;
    const p1 = d.players.get(Game.Yugi)!; // activa Raigeki, tiene Seven Tools
    const p2 = d.players.get(Game.Kaiba)!; // responde con Jammer
    p1.hand = [hand(336, Game.Yugi)];
    p1.st = [setST(1030, Game.Yugi)]; // Seven Tools del activador
    p1.lp = 8000;
    p2.field = [field(61, Game.Kaiba)];
    p2.st = [setST(1029, Game.Kaiba)]; // Magic Jammer
    p2.hand = [hand(50, Game.Kaiba)]; // descarte para el Jammer
    return { d, p1, p2 };
  }

  it('Seven Tools negates the Jammer and the original spell resolves', () => {
    const { d, p1, p2 } = setup();
    activateHandSpell(d, Game.Yugi, 336);
    expect(d.window?.kind).toBe('spell');
    // Jammer: paga el descarte y queda como eslabón pendiente (sin negar aún).
    expect(activateSetTrap(d, Game.Kaiba, 1029, 1)).toBe(true);
    expect(d.window?.kind).toBe('trap');
    expect(d.window?.owner).toBe(Game.Yugi);
    // Seven Tools del activador: niega al Jammer; Raigeki resuelve.
    expect(activateSetTrap(d, Game.Yugi, 1030, 0)).toBe(true);

    expect(p1.lp).toBe(7000); // coste de Seven Tools
    expect(p2.grave).toContain(1029); // Jammer negado -> cementerio
    expect(p1.grave).toContain(1030);
    expect(p2.field.length).toBe(0); // Raigeki resolvió y destruyó el monstruo
    expect(d.window).toBeUndefined();
  });

  it('declining Seven Tools lets the Jammer negate the spell', () => {
    const { d, p1, p2 } = setup();
    activateHandSpell(d, Game.Yugi, 336);
    expect(activateSetTrap(d, Game.Kaiba, 1029, 1)).toBe(true);
    expect(d.window?.kind).toBe('trap');
    resolveTriggerWindow(d); // Yugi declina Seven Tools

    expect(p2.field.length).toBe(1); // Raigeki negado: el monstruo sobrevive
    expect(p2.grave).toContain(1029); // Jammer resolvió: se gastó
    expect(p1.lp).toBe(8000); // nobody paid
    expect(d.window).toBeUndefined();
  });

  it('without any counter to the Jammer the negation applies immediately', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    d.openingTurn = false;
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.hand = [hand(336, Game.Yugi)]; // sin Seven Tools seteado
    p2.field = [field(61, Game.Kaiba)];
    p2.st = [setST(1029, Game.Kaiba)];
    p2.hand = [hand(50, Game.Kaiba)];

    activateHandSpell(d, Game.Yugi, 336);
    expect(activateSetTrap(d, Game.Kaiba, 1029, 1)).toBe(true);
    expect(p2.field.length).toBe(1); // negado
    expect(d.window).toBeUndefined();
  });
});
