import { describe, it, expect, vi, afterEach } from 'vitest';
import { newDuel, activateHandSpell, activateContinuousTrap, type CardInstance } from '../src/duel';
import { Game } from '../src/catalog';
import { FxSystem } from '../src/fx';
import { selectClip, clipDurationMs } from '../src/audio-clips';

function handCard(id: number, game: Game) {
  return { id, owner: game, zone: 'hand' as const, position: 'attack' as const, faceUp: true, summoningSick: true, attacked: false };
}
function field(id: number, game: Game): CardInstance {
  return { id, owner: game, zone: 'field', position: 'attack', faceUp: true, summoningSick: false, attacked: false };
}

// duel-effects-re.md:230 — dice.wav is 0.102 s (3 frames at 22050 Hz), played
// once by the exe when the die leaves the card. Audio-only FxKind, no draws.
describe('dice roll audio', () => {
  it('maps the Dice fx to the measured dice.wav clip', () => {
    expect(selectClip('Dice')).toBe('dice');
    expect(clipDurationMs('dice')).toBe(102);
  });

  it('a Dice fx keeps its cue while drawing the approximated die', () => {
    const fx = new FxSystem();
    fx.enqueue({ kind: 'Dice', side: 0, amount: 4 });
    expect(selectClip('Dice')).toBe('dice'); // dice.wav sigue sonando en main.ts
    expect(fx.advance(0).length).toBeGreaterThan(0);
    expect(fx.active).toBe(true);
  });

  it('Skull Dice also suppresses the generic activation cue', () => {
    vi.spyOn(Math, 'random').mockReturnValue(0);
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    d.turnPlayer = Game.Yugi;
    const p1 = d.players.get(Game.Yugi)!;
    p1.st = [{ id: 1204, owner: Game.Yugi, zone: 'field', position: 'defense', faceUp: false, summoningSick: false, attacked: false, setThisTurn: false }];
    expect(activateContinuousTrap(d, Game.Yugi, 1204)).toBe(true);
    const act = (d.fxEvents ?? []).find((e) => e.kind === 'Activate');
    expect(act?.silent).toBe(true);
  });

  it('Graceful Dice replaces the generic activation cue with the die cue', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    p1.hand = [handCard(1203, Game.Yugi)];
    expect(activateHandSpell(d, Game.Yugi, 1203)).toBe(true);
    const act = (d.fxEvents ?? []).find((e) => e.kind === 'Activate');
    expect(act?.silent).toBe(true); // no magic_active on top of dice.wav
  });

  it('rolling a die emits a Dice fx', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    p1.hand = [handCard(1203, Game.Yugi)];
    p1.field = [field(61, Game.Yugi)];
    expect(activateHandSpell(d, Game.Yugi, 1203)).toBe(true);
    expect((d.fxEvents ?? []).some((e) => e.kind === 'Dice')).toBe(true);
  });
});
