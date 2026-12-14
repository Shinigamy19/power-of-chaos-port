import { describe, it, expect, vi, afterEach } from 'vitest';
import { newDuel, activateHandSpell, activateContinuousTrap, cardAtk, cardDef, type CardInstance } from '../src/duel';
import { effectTable, EffectTiming, OpKind, EffectTarget } from '../src/effects';
import { Game } from '../src/catalog';

function handCard(id: number, game: Game) {
  return { id, owner: game, zone: 'hand' as const, position: 'attack' as const, faceUp: true, summoningSick: true, attacked: false };
}
function field(id: number, game: Game): CardInstance {
  return { id, owner: game, zone: 'field', position: 'attack', faceUp: true, summoningSick: false, attacked: false };
}

// Card text: Graceful Dice 1203 / Skull Dice 1204 — roll 1d6, multiply by 100,
// add to (own) / subtract from (opponent) all monsters' ATK and DEF until end
// of turn. The roll is injected by fixing Math.random deterministically.
describe('dice effects (1203 / 1204)', () => {
  afterEach(() => vi.restoreAllMocks());

  it('both have a 100-per-pip dice boost', () => {
    for (const id of [1203, 1204]) {
      const fx = effectTable.find(id);
      expect(fx).not.toBeNull();
      expect(fx!.ops[0].kind).toBe(OpKind.RollDiceBoost);
      expect(fx!.ops[0].param).toBe(100);
    }
    expect(effectTable.find(1203)!.timing).toBe(EffectTiming.Ignition);
    expect(effectTable.find(1204)!.timing).toBe(EffectTiming.OnMainPhaseTrap);
    expect(effectTable.find(1203)!.ops[0].target).toBe(EffectTarget.Self);
    expect(effectTable.find(1204)!.ops[0].target).toBe(EffectTarget.Opponent);
  });

  it('Graceful Dice adds roll*100 ATK/DEF to own monsters only', () => {
    vi.spyOn(Math, 'random').mockReturnValue(0.5); // roll = 4
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.hand = [handCard(1203, Game.Yugi)];
    p1.field = [field(61, Game.Yugi)];
    p2.field = [field(62, Game.Kaiba)];
    const myAtk = cardAtk(d, p1.field[0]);
    const myDef = cardDef(d, p1.field[0]);
    const oppAtk = cardAtk(d, p2.field[0]);
    expect(activateHandSpell(d, Game.Yugi, 1203)).toBe(true);
    expect(cardAtk(d, p1.field[0])).toBe(myAtk + 400);
    expect(cardDef(d, p1.field[0])).toBe(myDef + 400);
    expect(cardAtk(d, p2.field[0])).toBe(oppAtk); // rival intacto
    expect(d.log.some((l) => l.includes('4'))).toBe(true);
  });

  it('Skull Dice subtracts roll*100 ATK/DEF from rival monsters only', () => {
    vi.spyOn(Math, 'random').mockReturnValue(0); // roll = 1
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.openingTurn = false;
    d.phase = 'Main1';
    d.turnPlayer = Game.Yugi;
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.hand = [];
    p1.field = [field(61, Game.Yugi)];
    p1.st = [{ id: 1204, owner: Game.Yugi, zone: 'field', position: 'defense', faceUp: false, summoningSick: false, attacked: false, setThisTurn: false }];
    p2.hand = [];
    p2.field = [field(62, Game.Kaiba)];
    const myAtk = cardAtk(d, p1.field[0]);
    const oppAtk = cardAtk(d, p2.field[0]);
    const oppDef = cardDef(d, p2.field[0]);
    expect(activateContinuousTrap(d, Game.Yugi, 1204)).toBe(true);
    expect(cardAtk(d, p2.field[0])).toBe(oppAtk - 100);
    expect(cardDef(d, p2.field[0])).toBe(oppDef - 100);
    expect(cardAtk(d, p1.field[0])).toBe(myAtk);
  });
});
