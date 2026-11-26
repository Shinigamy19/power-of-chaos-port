import { describe, it, expect } from 'vitest';
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { revealMessage } from '../src/reveal';

describe('reveal message (Android RevealPresenter)', () => {
  it('lists face-down monsters before spells/traps', () => {
    expect(revealMessage(['Hane-Hane', 'Man-Eater Bug'], ['Trap Hole']))
      .toBe('Cartas boca abajo del rival: Hane-Hane, Man-Eater Bug, Trap Hole.');
  });

  it('returns null when there are no face-down cards', () => {
    expect(revealMessage([], [])).toBeNull();
    expect(revealMessage([], ['Mirror Force'])).toBe('Cartas boca abajo del rival: Mirror Force.');
  });
});

describe('reveal wiring (Seal of the Ancients)', () => {
  const duel = () => readFileSync(join(process.cwd(), 'src', 'duel.ts'), 'utf8');

  it('the engine imports the reveal message builder', () => {
    expect(duel()).toMatch(/import \{[^}]*revealMessage[^}]*\} from '\.\/reveal\.js'/);
  });

  it('the reveal op gathers the rival face-down field and S/T names', () => {
    const src = duel();
    expect(src).toMatch(/case OpKind\.RevealRivalFaceDown:/);
    expect(src).toMatch(/revealMessage\(/);
    expect(src).toMatch(/state\.notices/);
    expect(src).toMatch(/!c\.faceUp/);
  });
});
