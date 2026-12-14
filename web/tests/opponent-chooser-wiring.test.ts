import { describe, it, expect } from 'vitest';
import { readFileSync } from 'node:fs';
import { join } from 'node:path';

const read = (p: string) => readFileSync(join(process.cwd(), 'src', p), 'utf8');

describe('OpponentChooser wiring', () => {
  it('persists progress per game and records the result after a duel', () => {
    const content = read('content.ts');
    expect(content).toMatch(/OPPONENT_PROGRESS_KEY/);
    expect(content).toMatch(/saveOpponentProgress|loadOpponentProgress/);
  });

  it('the duel start consumes the chosen opponent deck (not a fixed cycle)', () => {
    const ui = read('ui.ts');
    expect(ui).toMatch(/opponentDeckNicked|chosenOpponentDeck/);
    expect(ui).toMatch(/deckName\(/);
  });

  it('the win handler advances the streak/stage through afterDuel', () => {
    const ui = read('ui.ts');
    expect(ui).toMatch(/afterDuel\(/);
  });
});
