import { describe, it, expect } from 'vitest';
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { newDuel, activateSelfTrigger } from '../src/duel';
import { Game } from '../src/catalog';
import { reviveCode } from '../src/revive-pick';

// D12: the original asks the answering player for one monster from their OWN
// Graveyard and its position (actions 0xe / 0xdf). The PC port simplifies the
// other side (the original's CPU) to strongest/Attack. Code reuses Monster
// Reborn's encoding with the side bit always 0.
function spearWindow() {
  const d = newDuel(Game.Yugi, Game.Kaiba);
  const p1 = d.players.get(Game.Yugi)!;
  const p2 = d.players.get(Game.Kaiba)!;
  p1.grave = [1210, 61]; // Dark Magician 2500, Harpie Lady 1300
  p2.grave = [61, 1210]; // auto-pick must take the 2500 monster
  d.turnPlayer = Game.Yugi;
  d.window = { kind: 'self', player: Game.Yugi, cardId: 1116, owner: Game.Yugi };
  d.selfTriggers = [{ player: Game.Yugi, cardId: 1116 }];
  return d;
}

describe('Spear Cretin 1116 chooser engine', () => {
  it("revives the answering player's picked monster and position, the other side strongest/Attack", () => {
    const d = spearWindow();
    expect(activateSelfTrigger(d, Game.Yugi, reviveCode(1, 0, true))).toBe(true);
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    expect(p1.field.map((c) => c.id)).toEqual([61]);
    expect(p1.field[0].position).toBe('defense');
    expect(p2.field.map((c) => c.id)).toEqual([1210]);
    expect(p2.field[0].position).toBe('attack');
    expect(p1.grave).toEqual([1210]);
    expect(p2.grave).toEqual([61]);
    expect(d.window).toBeUndefined();
    expect(d.selfTriggers).toEqual([]);
  });

  it('keeps the strongest/Attack default for both sides when choice is 0', () => {
    const d = spearWindow();
    expect(activateSelfTrigger(d, Game.Yugi, 0)).toBe(true);
    expect(d.players.get(Game.Yugi)!.field.map((c) => c.id)).toEqual([1210]);
    expect(d.players.get(Game.Yugi)!.field[0].position).toBe('attack');
    expect(d.players.get(Game.Kaiba)!.field.map((c) => c.id)).toEqual([1210]);
    expect(d.players.get(Game.Kaiba)!.field[0].position).toBe('attack');
  });

  it('refuses an invalid pick without consuming the self window', () => {
    const d = spearWindow();
    for (const code of [reviveCode(0, 1, false), reviveCode(9, 0, false)]) {
      expect(activateSelfTrigger(d, Game.Yugi, code)).toBe(false);
      expect(d.window).toEqual({ kind: 'self', player: Game.Yugi, cardId: 1116, owner: Game.Yugi });
      expect(d.selfTriggers).toEqual([{ player: Game.Yugi, cardId: 1116 }]);
    }
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    expect(p1.grave).toEqual([1210, 61]);
    expect(p2.grave).toEqual([61, 1210]);
    expect(p1.field).toEqual([]);
    expect(p2.field).toEqual([]);
    expect(activateSelfTrigger(d, Game.Yugi, 0)).toBe(true); // window still answerable
  });
});

describe('Spear Cretin chooser wiring (web UI)', () => {
  const ui = () => readFileSync(join(process.cwd(), 'src', 'ui.ts'), 'utf8');

  it('the self window on Spear Cretin opens the own-graveyard revive picker', () => {
    const src = ui();
    expect(src).toMatch(/const kSpearCretinId = 1116/);
    expect(src).toMatch(/trigger\?\.cardId === kSpearCretinId/);
    expect(src).toMatch(/openRevivePick\(ui, duel, human, trigger\.cardId, 'selfTrigger'\)/);
    expect(src).toMatch(/if \(mode === 'selfTrigger' && side !== 0\) continue;/);
  });

  it('the position step dispatches activateSelfTrigger in selfTrigger mode', () => {
    const src = ui();
    expect(src).toMatch(/rp\.mode === 'selfTrigger'/);
    expect(src).toMatch(/activateSelfTrigger\(duel, human, choice\)/);
    // Monster Reborn's default flow stays untouched.
    expect(src).toMatch(/activateHandSpell\(duel, human, cardId, choice\)/);
    expect(src).toMatch(/if \(action\.cardId === kMonsterRebornId\) \{[\s\S]{0,200}?openRevivePick\(/);
  });

  it('the picker is drawn and clicked while the self window stays open', () => {
    const src = ui();
    expect(src).toMatch(/ui\.revivePick\?\.mode === 'selfTrigger' && handleRevivePickClick\(ui, x, y\)/);
    expect(src).toMatch(/ui\.revivePick\.mode === 'selfTrigger' \|\| !duel\.window/);
  });
});
