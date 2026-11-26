import { describe, it, expect } from 'vitest';
import {
  afterDuel, deckName, NEW_PROGRESS, type Progress, type Dice,
} from '../src/opponent-chooser';

// Port of Android OpponentChooserTest: original tables from the EXEs.
const zero: Dice = () => 0;

describe('OpponentChooser (original deck escalation)', () => {
  it('Joey stage climbs only after enough consecutive wins', () => {
    let p: Progress = NEW_PROGRESS;
    for (let i = 0; i < 2; i++) p = afterDuel('joey', p, true, false);
    expect(p.stage).toBe(1); // 2 wins < JOEY_WIN_STREAK[1]=3
    p = afterDuel('joey', p, true, false);
    expect(p.stage).toBe(2);
    expect(p.streak).toBe(0);
  });

  it('Joey stage drops after enough consecutive non-wins', () => {
    let p: Progress = { last: 1, streak: 0, stage: 4 };
    for (let i = 0; i < 3; i++) p = afterDuel('joey', p, false, false);
    expect(p.stage).toBe(4); // JOEY_LOSS_STREAK[4]=4, 3 derrotas no bajan
    p = afterDuel('joey', p, false, false);
    expect(p.stage).toBe(3);
  });

  it('a changed result resets the streak to 1', () => {
    const p = afterDuel('yugi', { last: 1, streak: 7, stage: 1 }, false, false);
    expect(p).toEqual({ last: 2, streak: 1, stage: 1 });
  });

  it('Joey picks a deck from the stage pool and Full Deck uses the FUL set', () => {
    expect(deckName('joey', 0, { last: 1, streak: 1, stage: 1 }, false, false, zero)).toBe('cpu_000');
    expect(deckName('joey', 0, { last: 1, streak: 1, stage: 7 }, false, false, zero)).toBe('cpu_025');
    expect(deckName('joey', 0, { last: 1, streak: 1, stage: 1 }, true, false, zero)).toBe('ful_0ge1');
  });

  it('Yugi/Kaiba escalate by collection percent, never by AI level', () => {
    // Low collection + loss streak 1 stays on the base four decks.
    expect(deckName('yugi', 10, { last: 2, streak: 1, stage: 1 }, false, false, zero)).toBe('cpu01');
    // High collection + a loss streak brings in the stronger set.
    expect(deckName('yugi', 95, { last: 2, streak: 1, stage: 1 }, false, false, zero)).toBe('cpuk');
    // Kaiba's imported-card path selects the yk set (index 2 = yk_bokori).
    expect(deckName('kaiba', 90, { last: 1, streak: 0, stage: 1 }, false, true, zero)).toBe('yk_bokori');
  });

  it('matches the original win/loss streak tables at every effective stage', () => {
    for (let stage = 1; stage <= 7; stage++) {
      const win = [0, 3, 4, 5, 5, 5, 6, 6];
      let p: Progress = { last: 1, streak: 0, stage };
      for (let i = 1; i < win[stage]; i++) p = afterDuel('joey', p, true, false);
      expect(p.stage, `win stage ${stage}`).toBe(stage);
      p = afterDuel('joey', p, true, false);
      expect(p.stage, `win+1 stage ${stage}`).toBe(Math.min(7, stage + 1));
    }
  });
});
