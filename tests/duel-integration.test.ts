import { describe, it, expect } from 'vitest';
import { newDuel, duelResult, applyAIAction, nextPhase, PHASES } from '../src/duel';
import { Game as G } from '../src/catalog';

describe('duel integration T5', () => {
  it('AI-vs-IA full duel reaches a result within bounded turns', () => {
    const d = newDuel(G.Yugi, G.Kaiba);
    let result = duelResult(d);
    let turns = 0;
    const maxTurns = 100;

    while (result === 'ongoing' && turns < maxTurns) {
      const current = d.turnPlayer;
      let phaseChanges = 0;
      const maxPhases = 60;

      while (d.turnPlayer === current && phaseChanges < maxPhases) {
        applyAIAction(d, current);
        phaseChanges++;
      }

      result = duelResult(d);
      turns++;
    }

    expect(result).not.toBe('ongoing');
    expect([G.Yugi, G.Kaiba, 'draw']).toContain(result);
  });

  it('every phase transition advances the phase index', () => {
    const d = newDuel(G.Yugi, G.Kaiba);
    const startIdx = PHASES.indexOf(d.phase);
    nextPhase(d);
    expect(PHASES.indexOf(d.phase)).toBe((startIdx + 1) % PHASES.length);
  });
});
