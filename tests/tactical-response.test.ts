import { describe, it, expect } from 'vitest';
import {
  newDuel, activateSetTrap, activateHandSpell, resolveTriggerWindow,
  type CardInstance,
} from '../src/duel';
import { Game } from '../src/catalog';

function hand(id: number, game: Game): CardInstance {
  return { id, owner: game, zone: 'hand', position: 'attack', faceUp: true, summoningSick: true, attacked: false };
}
function field(id: number, game: Game, faceUp = true): CardInstance {
  return { id, owner: game, zone: 'field', position: 'attack', faceUp, summoningSick: false, attacked: false };
}
function setST(id: number, game: Game): CardInstance {
  return { id, owner: game, zone: 'field', position: 'defense', faceUp: false, summoningSick: true, attacked: false, setThisTurn: false };
}

/**
 * Ceasefire 1150 (REA FUN_00554010 / 0x55deb0, port del reference Android
 * duel.cpp:760-779): voltea TODOS los monstruos boca abajo sin activar efectos
 * Flip, luego 500 LP al rival por monstruo de efecto en campo.
 */
describe('Ceasefire 1150 (non-negating effect for tactical response)', () => {
  it('Ceasefire answers Swords 347 WITHOUT negating it (REA dispatcher 0x15b, non-negating)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    d.openingTurn = false;
    const p1 = d.players.get(Game.Yugi)!; // activa Swords
    const p2 = d.players.get(Game.Kaiba)!; // rival con Ceasefire
    p1.hand = [hand(347, Game.Yugi)]; // Swords of Revealing Light
    p2.field = [field(500, Game.Kaiba), field(61, Game.Kaiba, false)]; // Swords necesita monstruo; el boca abajo habilita Ceasefire
    p2.st = [setST(1150, Game.Kaiba)]; // Ceasefire seteada
    p2.lp = 400; // condición REA: LP propio < count*500 (1 efecto * 500)

    activateHandSpell(d, Game.Yugi, 347);
    expect(d.window?.kind).toBe('spell');
    expect(activateSetTrap(d, Game.Kaiba, 1150, 0)).toBe(true);
    // Ceasefire NO niega Swords: la ventana cierra y Swords resuelve (AttackLock).
    expect(d.window).toBeUndefined();
    expect(d.attackLocks[Game.Kaiba]).toBeGreaterThan(0); // Swords bloquea al RIVAL de quien la activó
  });

  it('needs at least one FACE-DOWN monster on either side (FUN_00554010)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.field = [field(500, Game.Yugi)]; // Effect, pero boca arriba
    p2.field = [field(63, Game.Kaiba)]; // Normal, boca arriba
    p1.st = [setST(1150, Game.Yugi)];
    d.window = { kind: 'attack', player: Game.Yugi, cardId: 500, owner: Game.Yugi };

    // Un campo sólo de monstruos boca arriba NO puede activar Ceasefire.
    expect(activateSetTrap(d, Game.Yugi, 1150, 0)).toBe(false);
    expect(d.window).toBeDefined();

    // Con un boca abajo en CUALQUIER lado ya es legal.
    p2.field.push(field(61, Game.Kaiba, false));
    expect(activateSetTrap(d, Game.Yugi, 1150, 0)).toBe(true);
  });

  it('flips all face-down monsters without triggering Flip effects and burns 500 per Effect monster', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.field = [field(61, Game.Yugi, false), field(500, Game.Yugi, false)]; // Harpie(Normal)+Man-Eater Bug(Effect, boca abajo)
    p2.field = [field(63, Game.Kaiba, false), field(730, Game.Kaiba, false)]; // Tiger Axe(Normal)+Relinquished(Ritual, whitelist)
    p1.st = [setST(1150, Game.Yugi)];
    d.window = { kind: 'attack', player: Game.Yugi, cardId: 61, owner: Game.Yugi };

    const lpBefore = p2.lp;
    expect(activateSetTrap(d, Game.Yugi, 1150, 0)).toBe(true);

    expect(p1.field.every((c) => c.faceUp)).toBe(true);
    expect(p2.field.every((c) => c.faceUp)).toBe(true);
    // Man-Eater Bug (500, Effect) NO dispara su flip: sigue en campo (no destruyó nada).
    expect(p1.field.some((c) => c.id === 500)).toBe(true);
    // 2 monstruos de efecto: 500 (Effect) + 730 (Relinquished, whitelist) -> 500*2 = 1000
    expect(p2.lp).toBe(lpBefore - 1000);
  });
});
