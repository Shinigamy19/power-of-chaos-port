import { describe, it, expect } from 'vitest';
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { newDuel, targetChoices } from '../src/duel';
import { Game } from '../src/catalog';
import type { CardInstance } from '../src/duel';

function monster(id: number, owner: Game): CardInstance {
  return { id, owner, zone: 'field', position: 'attack', faceUp: true, summoningSick: false, attacked: false };
}
function st(id: number, owner: Game): CardInstance {
  return { id, owner, zone: 'field', position: 'attack', faceUp: true, summoningSick: false, attacked: false };
}

describe('targetChoices (player target selection for the UI)', () => {
  it('lists the opponent monster zones for Man-Eater Bug (500)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    const p2 = d.players.get(Game.Kaiba)!;
    p2.field.push(monster(61, Game.Kaiba), monster(63, Game.Kaiba));
    const choices = targetChoices(d, Game.Yugi, 500);
    expect(choices.length).toBe(2);
    // Con campo propio vacío, ambas zonas son rivales: 1 + 5 + z.
    expect(choices[0].choice).toBe(6); // rival zona 0
    expect(choices[1].choice).toBe(7); // rival zona 1
  });

  it('lists only face-up opponent monsters for Fissure (1001)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    const p2 = d.players.get(Game.Kaiba)!;
    p2.field.push(monster(61, Game.Kaiba), { ...monster(63, Game.Kaiba), faceUp: false });
    const choices = targetChoices(d, Game.Yugi, 1001);
    expect(choices.length).toBe(1);
    expect(choices[0].choice).toBe(1);
  });

  it('lists opponent spell/trap slots for De-Spell (1009) then own as fallback', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p2.st.push(st(1010, Game.Kaiba));
    p1.st.push(st(1010, Game.Yugi));
    const choices = targetChoices(d, Game.Yugi, 1009);
    // lados: opp=1 (choice 1 + 5 + zone), own=0 (choice 1 + zone)
    expect(choices.length).toBe(2);
    expect(choices.some((c) => c.choice === 5 + 1 + 0)).toBe(true); // rival zona 0
    expect(choices.some((c) => c.choice === 1 + 0)).toBe(true); // propia zona 0
  });

  it('lists rival monster zones for Relinquished (730) and Thousand-Eyes Restrict (1334)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    const p2 = d.players.get(Game.Kaiba)!;
    p2.field.push(monster(61, Game.Kaiba), monster(63, Game.Kaiba));
    expect(targetChoices(d, Game.Yugi, 730).map((c) => c.choice)).toEqual([1, 2]);
    expect(targetChoices(d, Game.Yugi, 1334).map((c) => c.choice)).toEqual([1, 2]);
  });

  it('the field popup offers one Activar row per equip target', () => {
    const ui = readFileSync(join(process.cwd(), 'src', 'ui.ts'), 'utf8');
    expect(ui).toMatch(/OpKind\.EquipRivalMonster/);
    expect(ui).toMatch(/targetChoices\(duel, human, card\.id\)/);
    expect(ui).toMatch(/type: 'effectAt', cardId: card\.id, choice: t\.choice/);
  });

  it('lists legal hosts for equip spells, own side first (Black Pendant 310)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.field.push(monster(61, Game.Yugi));
    p2.field.push(monster(63, Game.Kaiba));
    // 1 + rel*5 + zone: own zone 0 = 1, rival zone 0 = 6.
    expect(targetChoices(d, Game.Yugi, 310).map((c) => c.choice)).toEqual([1, 6]);
  });

  it('returns no choices for effects without a selectable target (Pot of Greed)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    expect(targetChoices(d, Game.Yugi, 1010)).toEqual([]);
  });
});
