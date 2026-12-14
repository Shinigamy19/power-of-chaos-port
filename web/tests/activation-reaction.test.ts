import { describe, it, expect } from 'vitest';
import { newDuel, activateHandSpell, activateContinuousTrap, type CardInstance } from '../src/duel';
import { Game } from '../src/catalog';
import { opponentVoice } from '../src/cut-in-voice';

function handCard(id: number, game: Game) {
  return { id, owner: game, zone: 'hand' as const, position: 'attack' as const, faceUp: true, summoningSick: true, attacked: false };
}
function setST(id: number, game: Game): CardInstance {
  return { id, owner: game, zone: 'field', position: 'defense', faceUp: false, summoningSick: false, attacked: false, setThisTurn: false };
}

// Android CutInPresenter.kt:213-215 / 175-199 (exe handlers 0x401ca0 / 0x401e00):
// the rival reacts to the human's spell activation with o1 and to a trap with
// o2 (+voice); Swords of Revealing Light 347 raises only the `activate` scene.
describe('activation o-series reactions', () => {
  it('a human spell raises o1 with the o1 voice', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    p1.hand = [handCard(1010, Game.Yugi)]; // Pot of Greed
    expect(activateHandSpell(d, Game.Yugi, 1010)).toBe(true);
    const cut = (d.fxEvents ?? []).find((e) => e.kind === 'CutIn' && e.sceneKey === 'reaction_o');
    expect(cut).toBeDefined();
    expect(cut!.side).toBe(0);
    expect(cut!.sceneIndex).toBe(0);
    expect(cut!.voice).toBe(opponentVoice(0, 0)); // yugi_51
  });

  it('Swords 347 raises the activate scene but NOT o1', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    p1.hand = [handCard(347, Game.Yugi)];
    expect(activateHandSpell(d, Game.Yugi, 347)).toBe(true);
    const cuts = (d.fxEvents ?? []).filter((e) => e.kind === 'CutIn');
    expect(cuts.some((e) => e.sceneKey === 'activate')).toBe(true);
    expect(cuts.some((e) => e.sceneKey === 'reaction_o')).toBe(false);
  });

  it('a human main-phase trap raises o2 with the o2 voice', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    d.turnPlayer = Game.Yugi;
    const p1 = d.players.get(Game.Yugi)!;
    p1.hand = [];
    p1.st = [setST(1447, Game.Yugi)]; // Jar of Greed
    expect(activateContinuousTrap(d, Game.Yugi, 1447)).toBe(true);
    const cut = (d.fxEvents ?? []).find((e) => e.kind === 'CutIn' && e.sceneKey === 'reaction_o');
    expect(cut).toBeDefined();
    expect(cut!.side).toBe(0);
    expect(cut!.sceneIndex).toBe(1);
    expect(cut!.voice).toBe(opponentVoice(1, 0)); // yugi_46
  });

  it('a rival spell does not raise an o-series scene (only its per-card voice)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    d.turnPlayer = Game.Kaiba;
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.field = [setST(61, Game.Yugi)];
    p2.hand = [handCard(336, Game.Kaiba)];
    expect(activateHandSpell(d, Game.Kaiba, 336)).toBe(true);
    expect((d.fxEvents ?? []).some((e) => e.kind === 'CutIn' && e.sceneKey === 'reaction_o')).toBe(false);
  });
});
