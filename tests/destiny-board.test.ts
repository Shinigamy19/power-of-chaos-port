import { describe, it, expect } from 'vitest';
import { newDuel, endTurn, resolveEffect, type CardInstance } from '../src/duel';
import { Game } from '../src/catalog';
import { EffectTiming, OpKind, EffectTarget } from '../src/effects';
import {
  DESTINY_BOARD_ID, SPIRIT_MESSAGES,
  hasDestinyWin, nextSpiritMessage, otherDestinyZones,
} from '../src/destiny-board';

// REA 2026-11-26: FUN_0053d6c0 (win) / FUN_0054e250 (cleanup), plus the card
// text: at the end of your opponent's turn place one Spirit Message (I,N,A,L)
// face-up from hand or Deck; if one leaves the field, all are sent to the GY.
describe('Destiny Board rule (ids 1528 / 1541-1544)', () => {
  it('needs the Board and all four Spirit Messages in order', () => {
    expect(hasDestinyWin([1528, 1541, 1542, 1543, 1544])).toBe(true);
    expect(hasDestinyWin([1528, 1541, 1542, 1543])).toBe(false);
    expect(hasDestinyWin([1541, 1542, 1543, 1544])).toBe(false);
    expect(hasDestinyWin([1528, 1544, 1543, 1542, 1541])).toBe(true); // zone order irrelevant
  });

  it('offers the next message in I-N-A-L order', () => {
    expect(nextSpiritMessage([1528])).toBe(1541);
    expect(nextSpiritMessage([1528, 1541])).toBe(1542);
    expect(nextSpiritMessage([1528, 1541, 1542, 1543])).toBe(1544);
    expect(nextSpiritMessage([1528, ...SPIRIT_MESSAGES])).toBeNull();
    expect(nextSpiritMessage([])).toBeNull(); // no Board -> no placement
  });

  it('lists the other Destiny cards when one leaves the field', () => {
    expect(otherDestinyZones([1528, 1541, 1542, 61], 0)).toEqual([1, 2]);
    expect(otherDestinyZones([1528, 1541, 1542, 61], 3)).toEqual([0, 1, 2]);
    expect(otherDestinyZones([61, 62], 0)).toEqual([]);
    expect(DESTINY_BOARD_ID).toBe(1528);
  });

  it('places the next Spirit Message at the rival turn end and wins with I-N-A-L', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.turnPlayer = Game.Kaiba; // Yugi's opponent's turn ends → Yugi places
    const yugi = d.players.get(Game.Yugi)!;
    const st = (id: number): CardInstance => ({
      id, owner: Game.Yugi, zone: 'field', position: 'defense', faceUp: true,
      summoningSick: false, attacked: false,
    });
    yugi.st = [st(1528), st(1541), st(1542), st(1543)];
    yugi.hand = [];
    yugi.deck = [1544];
    expect(hasDestinyWin(yugi.st.map((c) => c.id))).toBe(false);
    expect(endTurn(d)).toBe(true);
    expect(yugi.st.map((c) => c.id)).toEqual([1528, 1541, 1542, 1543, 1544]);
    expect(hasDestinyWin(yugi.st.map((c) => c.id))).toBe(true);
    expect(d.winner).toBe(Game.Yugi);
    // El duelo terminó: no se inicia el turno del rival ni se roba por él.
    expect(d.turnPlayer).toBe(Game.Kaiba);
    expect(d.players.get(Game.Kaiba)!.hand.length).toBe(5);
    expect(d.replayActions?.some((a) => a.startsWith('end_turn'))).toBe(true);
  });

  it('sends the remaining Destiny cards to the graveyard when one leaves', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    const yugi = d.players.get(Game.Yugi)!;
    const st = (id: number): CardInstance => ({
      id, owner: Game.Yugi, zone: 'field', position: 'defense', faceUp: true,
      summoningSick: false, attacked: false,
    });
    yugi.st = [st(1528), st(1541), st(1542), st(61)];
    // Destroys one own spell/trap: the first Destiny card leaves the field.
    resolveEffect(d, Game.Yugi, {
      timing: EffectTiming.Ignition,
      ops: [{ kind: OpKind.DestroyFirstOpponentSpell, param: 0, target: EffectTarget.Self }],
    });
    expect(yugi.st.some((c) => [1528, 1541, 1542].includes(c.id))).toBe(false);
    expect(yugi.grave).toContain(1528);
    expect(yugi.grave).toContain(1541);
    expect(yugi.grave).toContain(1542);
    expect(yugi.st.some((c) => c.id === 61)).toBe(true); // non-Destiny card survives
  });
});
