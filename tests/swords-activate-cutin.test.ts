import { describe, it, expect } from 'vitest';
import { newDuel, activateHandSpell } from '../src/duel';
import { Game } from '../src/catalog';

function handCard(id: number, game: Game) {
  return { id, owner: game, zone: 'hand' as const, position: 'attack' as const, faceUp: true, summoningSick: true, attacked: false };
}

// Android CutInPresenter.kt:175-194 (exe handler 0x401ca0): Swords of Revealing
// Light 347 raises the `activate` scene for EITHER seat's own activation — a
// card-based rule, not a seat reaction. Other spells keep their own behavior.
describe('Swords of Revealing Light 347 activate scene', () => {
  it('raises the activate cut-in when the human casts it', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    p1.hand = [handCard(347, Game.Yugi)];
    expect(activateHandSpell(d, Game.Yugi, 347)).toBe(true);
    const cut = (d.fxEvents ?? []).find((e) => e.kind === 'CutIn' && e.cardId === 347);
    expect(cut).toBeDefined();
    expect(cut!.sceneKey).toBe('activate');
    expect(cut!.side).toBe(0);
  });

  it('also raises it when the rival casts it', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    d.turnPlayer = Game.Kaiba;
    const p2 = d.players.get(Game.Kaiba)!;
    p2.hand = [handCard(347, Game.Kaiba)];
    expect(activateHandSpell(d, Game.Kaiba, 347)).toBe(true);
    const cut = (d.fxEvents ?? []).find((e) => e.kind === 'CutIn' && e.cardId === 347);
    expect(cut).toBeDefined();
    expect(cut!.sceneKey).toBe('activate');
    expect(cut!.side).toBe(1);
  });

  it('other ignition spells raise the o1 reaction, not the activate scene', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    p1.hand = [handCard(1010, Game.Yugi)];
    expect(activateHandSpell(d, Game.Yugi, 1010)).toBe(true);
    const cuts = (d.fxEvents ?? []).filter((e) => e.kind === 'CutIn');
    expect(cuts.some((e) => e.sceneKey === 'activate')).toBe(false);
    expect(cuts.some((e) => e.sceneKey === 'reaction_o' && e.sceneIndex === 0)).toBe(true);
  });
});
