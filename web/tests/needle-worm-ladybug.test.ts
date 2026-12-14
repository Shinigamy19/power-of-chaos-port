// D11 (L90): two FLIP monsters decoded from the live Yugi_Pc.exe.
// - 561 Needle Worm (handler 0x5578c0): side = byte[arg+2] & 1;
//   0x54f4c0(1 - side, 5, 1) sends the OPPONENT's top five deck cards to its
//   graveyard. No draw, no Exodia check, no deck-out loss.
// - 1338 4-Starred Ladybug of Doom (handler 0x561500): destroys every face-up
//   LEVEL-4 monster on the opponent's field only (type codes 0x15..0x18 skip).
// Web deck orientation: the TOP is the END of the array (drawCards uses pop).
import { describe, it, expect } from 'vitest';
import { newDuel, changeBattlePosition, type CardInstance } from '../src/duel';
import { effectTable, EffectTiming, OpKind, EffectTarget } from '../src/effects';
import { Game } from '../src/catalog';

const NEEDLE_WORM = 561;
const LADYBUG = 1338;
const LEVEL4 = 2; // Hitotsu-Me Giant (level 4)
const LEVEL3 = 3; // Baby Dragon (level 3)
const LEVEL5 = 11; // Swamp Battleguard (level 5)

function faceDown(id: number, owner: Game): CardInstance {
  return {
    id, owner, zone: 'field', position: 'defense', faceUp: false,
    summoningSick: false, attacked: false, setThisTurn: false, positionChanged: false,
  };
}

function monster(id: number, owner: Game, extra: Partial<CardInstance> = {}): CardInstance {
  return {
    id, owner, zone: 'field', position: 'attack', faceUp: true,
    summoningSick: false, attacked: false, ...extra,
  };
}

function armed(id: number) {
  const d = newDuel(Game.Yugi, Game.Kaiba);
  d.phase = 'Main1';
  d.turnPlayer = Game.Yugi;
  const me = d.players.get(Game.Yugi)!;
  const opp = d.players.get(Game.Kaiba)!;
  me.field.push(faceDown(id, Game.Yugi));
  return { d, me, opp };
}

describe('card 561 Needle Worm', () => {
  it('is an OnFlipSelf mill of five from the opponent deck', () => {
    const fx = effectTable.find(NEEDLE_WORM);
    expect(fx).not.toBeNull();
    expect(fx!.timing).toBe(EffectTiming.OnFlipSelf);
    expect(fx!.ops).toHaveLength(1);
    expect(fx!.ops[0].kind).toBe(OpKind.MillTopDeckCards);
    expect(fx!.ops[0].param).toBe(5);
    expect(fx!.ops[0].target).toBe(EffectTarget.Opponent);
  });

  it('mills the rival top five in order and nothing else', () => {
    const { d, opp } = armed(NEEDLE_WORM);
    opp.deck = [1, 2, 3, 4, 5, 6, 7]; // top = end (7)
    const graveBefore = opp.grave.length;
    expect(changeBattlePosition(d, Game.Yugi, NEEDLE_WORM)).toBe(true);
    expect(opp.deck).toEqual([1, 2]);
    expect(opp.grave.slice(graveBefore)).toEqual([7, 6, 5, 4, 3]);
    expect(opp.lp).toBe(8000); // the mill never ends the duel by itself
    expect(d.deckOut).toBeUndefined();
  });

  it('mills what is left of a short deck without losing the duel', () => {
    const { d, opp } = armed(NEEDLE_WORM);
    opp.deck = [9, 8];
    expect(changeBattlePosition(d, Game.Yugi, NEEDLE_WORM)).toBe(true);
    expect(opp.deck).toEqual([]);
    expect(opp.grave).toEqual([8, 9]);
    expect(d.deckOut).toBeUndefined();
  });

  it('never mills the controller deck', () => {
    const { d, me, opp } = armed(NEEDLE_WORM);
    me.deck = [50, 51, 52];
    opp.deck = [1, 2, 3, 4, 5];
    expect(changeBattlePosition(d, Game.Yugi, NEEDLE_WORM)).toBe(true);
    expect(me.deck).toEqual([50, 51, 52]);
    expect(me.grave).toEqual([]);
  });
});

describe('card 1338 4-Starred Ladybug of Doom', () => {
  it('is an OnFlipSelf destroy of the opponent level-4 face-up monsters', () => {
    const fx = effectTable.find(LADYBUG);
    expect(fx).not.toBeNull();
    expect(fx!.timing).toBe(EffectTiming.OnFlipSelf);
    expect(fx!.ops).toHaveLength(1);
    expect(fx!.ops[0].kind).toBe(OpKind.DestroyOpponentLevel4FaceUp);
    expect(fx!.ops[0].target).toBe(EffectTarget.Opponent);
  });

  it('destroys only face-up level-4 monsters on the rival field', () => {
    const { d, opp } = armed(LADYBUG);
    opp.field.push(monster(LEVEL4, Game.Kaiba));                       // dies
    opp.field.push(monster(LEVEL3, Game.Kaiba));                       // level 3
    opp.field.push(monster(LEVEL5, Game.Kaiba));                       // level 5
    opp.field.push(monster(LEVEL4, Game.Kaiba, { faceUp: false, position: 'defense' })); // set
    const graveBefore = opp.grave.length;
    expect(changeBattlePosition(d, Game.Yugi, LADYBUG)).toBe(true);
    expect(opp.grave.slice(graveBefore)).toEqual([LEVEL4]);
    const alive = opp.field.map((c) => `${c.id}:${c.faceUp}`);
    expect(alive).toEqual([`${LEVEL3}:true`, `${LEVEL5}:true`, `${LEVEL4}:false`]);
  });

  it('keeps the controller own level-4 monsters and is a no-op on an empty rival field', () => {
    const { d, me, opp } = armed(LADYBUG);
    me.field.push(monster(LEVEL4, Game.Yugi));
    expect(changeBattlePosition(d, Game.Yugi, LADYBUG)).toBe(true);
    expect(me.field.map((c) => c.id)).toEqual([LADYBUG, LEVEL4]);
    expect(opp.grave).toEqual([]);
  });
});
