import { describe, it, expect } from 'vitest';
import { newDuel, normalSummon, type CardInstance } from '../src/duel';
import { Game } from '../src/catalog';
import { FxSystem } from '../src/fx';

function handCard(id: number, game: Game) {
  return { id, owner: game, zone: 'hand' as const, position: 'attack' as const, faceUp: true, summoningSick: true, attacked: false };
}
function field(id: number, game: Game): CardInstance {
  return { id, owner: game, zone: 'field', position: 'attack', faceUp: true, summoningSick: false, attacked: false };
}

// duel/effect/sacrifice.txt (decoded from Data.dat): card_pika_h + eff_set_y +
// eff_star0_y/eff_star1_y. FUN_004650d0 uses the same cos-table envelope and
// random radius 16..47 as SetFxPresenter, so the flash/stars reuse that model.
describe('tribute sacrifice FX', () => {
  it('normalSummon with tributes emits a Tribute fx carrying the offered zones', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    p1.hand = [handCard(38, Game.Yugi)]; // level 5 → 1 tribute
    p1.field = [field(61, Game.Yugi)];
    expect(normalSummon(d, Game.Yugi, 38, 'attack', [0])).toBe(true);
    const tribute = (d.fxEvents ?? []).find((e) => e.kind === 'Tribute');
    expect(tribute).toBeDefined();
    expect(tribute!.zones).toEqual([0]);
    expect(tribute!.side).toBe(0);
  });

  it('a normal summon without tributes emits no Tribute fx', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    p1.hand = [handCard(61, Game.Yugi)];
    expect(normalSummon(d, Game.Yugi, 61)).toBe(true);
    expect((d.fxEvents ?? []).some((e) => e.kind === 'Tribute')).toBe(false);
  });

  it('the fx renders the card highlight, flash and stars', () => {
    const fx = new FxSystem();
    fx.enqueue({ kind: 'Tribute', side: 0, zones: [0], starRadius: 30 });
    const ops = fx.advance(330); // tick 10, counter 132 → near the envelope peak
    const assets = ops.filter((o) => o.op === 'sprite').map((o) => o.asset);
    expect(assets).toContain('effect/card_pika_h.png');
    expect(assets).toContain('effect/eff_set_y.png');
    expect(assets.some((a) => a?.startsWith('effect/eff_star'))).toBe(true);
  });
});
