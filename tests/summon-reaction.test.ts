import { describe, it, expect } from 'vitest';
import { newDuel, normalSummon, type CardInstance } from '../src/duel';
import { Game } from '../src/catalog';
import { opponentVoice } from '../src/cut-in-voice';

function handCard(id: number, game: Game) {
  return { id, owner: game, zone: 'hand' as const, position: 'attack' as const, faceUp: true, summoningSick: true, attacked: false };
}
function field(id: number, game: Game): CardInstance {
  return { id, owner: game, zone: 'field', position: 'attack', faceUp: true, summoningSick: false, attacked: false };
}

// animations.md:186,188 (handlers 0x402090 / 0x4023d0) and Android
// CutInPresenter.kt:216-222: a normal summon with ATK >= 2000 raises an
// o-series reaction scene; the human's side uses o4, the rival's o3 unless the
// card is one of the signature summons (which get the summon scene instead).
describe('strong summon o-series reaction', () => {
  it('a strong human summon raises o4 with the o4 voice', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    p1.hand = [handCard(38, Game.Yugi)]; // Curse of Dragon, nivel 5, ATK 2000
    p1.field = [field(61, Game.Yugi)]; // 1 tributo
    expect(normalSummon(d, Game.Yugi, 38, 'attack', [0])).toBe(true);
    const cut = (d.fxEvents ?? []).find((e) => e.kind === 'CutIn' && e.sceneKey === 'reaction_o');
    expect(cut).toBeDefined();
    expect(cut!.side).toBe(0);
    expect(cut!.sceneIndex).toBe(3);
    expect(cut!.voice).toBe(opponentVoice(3, 0)); // yugi_48
  });

  it('a strong rival summon raises o3, unless it is a signature summon', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    d.turnPlayer = Game.Kaiba;
    const p2 = d.players.get(Game.Kaiba)!;
    p2.field = [field(61, Game.Kaiba), field(62, Game.Kaiba)]; // 2 tributes
    p2.hand = [handCard(0, Game.Kaiba)]; // Blue-Eyes, ATK 3000, non-signature
    expect(normalSummon(d, Game.Kaiba, 0, 'attack', [0, 1])).toBe(true);
    const cuts = (d.fxEvents ?? []).filter((e) => e.kind === 'CutIn' && e.sceneKey === 'reaction_o');
    expect(cuts).toHaveLength(1);
    expect(cuts[0].side).toBe(1);
    expect(cuts[0].sceneIndex).toBe(2);
    expect(cuts[0].voice).toBe(opponentVoice(2, 0)); // yugi_52
  });

  it('a weak summon raises no o-series reaction', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    p1.hand = [handCard(61, Game.Yugi)]; // Harpie Lady, ATK 1800
    expect(normalSummon(d, Game.Yugi, 61)).toBe(true);
    expect((d.fxEvents ?? []).some((e) => e.kind === 'CutIn' && e.sceneKey === 'reaction_o')).toBe(false);
  });
});
