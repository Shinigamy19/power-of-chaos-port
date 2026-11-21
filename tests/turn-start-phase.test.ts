import { describe, it, expect } from 'vitest';
import { newDuel, endTurn } from '../src/duel';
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
});
