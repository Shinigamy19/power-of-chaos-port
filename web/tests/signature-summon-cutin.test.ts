import { describe, it, expect } from 'vitest';
import { newDuel, normalSummon, type CardInstance } from '../src/duel';
import { Game } from '../src/catalog';

function handCard(id: number, game: Game) {
  return { id, owner: game, zone: 'hand' as const, position: 'attack' as const, faceUp: true, summoningSick: true, attacked: false };
}
function field(id: number, game: Game): CardInstance {
  return { id, owner: game, zone: 'field', position: 'attack', faceUp: true, summoningSick: false, attacked: false };
}

// Android CutInPresenter.kt:216-227 (T44): human-seat summons never animate;
// the rival's do, and only for the nine signature monsters (the 0x402090
// scene). animations.md:194-195 confirms the strip belongs to those cards.
describe('signature summon cut-in', () => {
  it('a rival signature summon raises the layered summon scene', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    d.turnPlayer = Game.Kaiba;
    const p2 = d.players.get(Game.Kaiba)!;
    p2.field = [field(61, Game.Kaiba)]; // 1 tribute (card 38 is level 5)
    p2.hand = [handCard(38, Game.Kaiba)]; // Curse of Dragon, signature
    expect(normalSummon(d, Game.Kaiba, 38, 'attack', [0])).toBe(true);
    const cut = (d.fxEvents ?? []).find((e) => e.kind === 'CutIn' && e.sceneKey === 'summon');
    expect(cut).toBeDefined();
    expect(cut!.side).toBe(1);
    expect(cut!.cardId).toBe(38);
  });

  it('a human summon never raises the summon scene', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    p1.field = [field(61, Game.Yugi)];
    p1.hand = [handCard(38, Game.Yugi)];
    expect(normalSummon(d, Game.Yugi, 38, 'attack', [0])).toBe(true);
    expect((d.fxEvents ?? []).some((e) => e.kind === 'CutIn' && e.sceneKey === 'summon')).toBe(false);
  });

  it('a rival non-signature summon raises no summon scene', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    d.turnPlayer = Game.Kaiba;
    const p2 = d.players.get(Game.Kaiba)!;
    p2.hand = [handCard(61, Game.Kaiba)]; // Harpie Lady, not signature
    expect(normalSummon(d, Game.Kaiba, 61)).toBe(true);
    expect((d.fxEvents ?? []).some((e) => e.kind === 'CutIn' && e.sceneKey === 'summon')).toBe(false);
  });
});
