import { describe, it, expect } from 'vitest';
import { newDuel, enterBattle, attack, type CardInstance } from '../src/duel';
import { Game } from '../src/catalog';
import { damageSceneIndex, damageVoice } from '../src/cut-in-voice';

function field(id: number, game: Game): CardInstance {
  return { id, owner: game, zone: 'field', position: 'attack', faceUp: true, summoningSick: false, attacked: false };
}

// CutInPresenter.kt:409-418 / animations.md:216-224 (footage 06-06-53): handler
// 0x4024c0 picks d1/d2/d3 from damage + remaining life, and with the original
// seat rule ONLY the RIVAL's damage raises a reaction cut-in.
describe('damage reaction rule (handler 0x4024c0)', () => {
  it('picks the d-series scene from damage and life', () => {
    expect(damageSceneIndex(800, 8000, 0)).toBe(0);       // d1
    expect(damageSceneIndex(1600, 8000, 0)).toBe(2);      // d3
    expect(damageSceneIndex(2500, 8000, 0)).toBe(2);      // d3 (ciclo 0)
    expect(damageSceneIndex(2500, 8000, 1)).toBe(1);      // d2 (ciclo 1)
    expect(damageSceneIndex(2500, 8000, 2)).toBe(1);      // d2 (ciclo 2)
    expect(damageSceneIndex(2000, 500, 0)).toBe(2);       // life <= 4000 -> lethal-ish
    expect(damageSceneIndex(2000, 0, 0)).toBe(2);         // lethal, ciclo par
    expect(damageSceneIndex(2000, 0, 1)).toBe(1);         // lethal, ciclo impar
    expect(damageSceneIndex(1000, null, 0)).toBeNull();   // vida desconocida
  });

  it('the rival losing life plays the d-series scene and voice by the rule', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    const p1 = d.players.get(Game.Yugi)!;
    p1.hand = [];
    p1.field = [field(38, Game.Yugi)]; // Curse of Dragon, ATK 2000
    d.openingTurn = false;
    expect(enterBattle(d)).toBe(true);
    expect(attack(d, 38)).toBe(true); // directo: el rival pierde 2000 (LP 6000)
    const cut = (d.fxEvents ?? []).find((e) => e.kind === 'CutIn');
    expect(cut).toBeDefined();
    expect(cut!.side).toBe(1);
    expect(cut!.sceneKey).toBe('reaction_d');
    expect(cut!.sceneIndex).toBe(damageSceneIndex(2000, 6000, 0)); // 2
    expect(cut!.voice).toBe(damageVoice(cut!.sceneIndex!, 2000, 0));
  });

  it('the human losing life raises no cut-in at all', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.openingTurn = false;
    d.turnPlayer = Game.Kaiba;
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.hand = [];
    p2.hand = [];
    p2.field = [field(77, Game.Kaiba)];
    expect(enterBattle(d)).toBe(true);
    expect(attack(d, 77)).toBe(true); // directo sobre el humano
    expect(p1.lp).toBeLessThan(8000);
    expect((d.fxEvents ?? []).some((e) => e.kind === 'CutIn')).toBe(false);
  });
});
