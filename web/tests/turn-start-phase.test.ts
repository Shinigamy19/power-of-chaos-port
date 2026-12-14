import { describe, it, expect } from 'vitest';
import { newDuel, endTurn, nextPhase, enterBattle, enterMain2 } from '../src/duel';
import { Game } from '../src/catalog';

/**
 * duel.cpp:873-882 (begin_turn): Draw -> draw -> Standby -> Main1 is processed
 * inside the engine before the player regains control. Both ports must land in
 * Main1 so summon/set options are available as soon as the duel starts.
 */
describe('turn start lands in Main1 (duel.cpp:873-882)', () => {
  it('a new duel starts in Main1 so the human can summon/set immediately', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba, Game.Yugi);
    expect(d.phase).toBe('Main1');
  });

  it('endTurn lands the next player in Main1 after the automatic draw/standby', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba, Game.Yugi);
    expect(endTurn(d)).toBe(true);
    expect(d.turnPlayer).toBe(Game.Kaiba);
    expect(d.phase).toBe('Main1');
  });

  it('the opening turn cannot reach Battle or Main2 through any phase path', () => {
    // duel.cpp:955-961: el opener no tiene Battle Phase en el turno 1.
    const viaPills = newDuel(Game.Yugi, Game.Kaiba, Game.Yugi);
    expect(enterBattle(viaPills)).toBe(false);
    expect(nextPhase(viaPills)).toBe(false); // Main1 -> Battle bloqueado
    expect(viaPills.phase).toBe('Main1');
    expect(enterMain2(viaPills)).toBe(false);
    expect(viaPills.phase).toBe('Main1');

    const afterFirstEnd = newDuel(Game.Yugi, Game.Kaiba, Game.Yugi);
    expect(endTurn(afterFirstEnd)).toBe(true);
    expect(afterFirstEnd.openingTurn).toBe(false);
    expect(nextPhase(afterFirstEnd)).toBe(true);
    expect(afterFirstEnd.phase).toBe('Battle');
  });

  it('End phase hands the turn over, not a backwards phase jump', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba, Game.Yugi);
    endTurn(d); // turno del rival
    while (d.phase !== 'End') expect(nextPhase(d)).toBe(true);
    expect(endTurn(d)).toBe(true);
    expect(d.turnPlayer).toBe(Game.Yugi);
    expect(d.phase).toBe('Main1');
  });
});
