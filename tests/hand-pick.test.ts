import { describe, it, expect } from 'vitest';
import { handPickRows, handPickIndexAt, handPickChoice } from '../src/hand-pick';
import { windowClickDecision, windowPromptRows } from '../src/ui';
import { newDuel, attack, type CardInstance } from '../src/duel';
import { Game } from '../src/catalog';

const handCard = (id: number, owner: Game): CardInstance => ({
  id, owner, zone: 'hand', position: 'attack', faceUp: true, summoningSick: true, attacked: false,
});
const fieldCard = (id: number, owner: Game, extra: Partial<CardInstance> = {}): CardInstance => ({
  id, owner, zone: 'field', position: 'attack', faceUp: true, summoningSick: false, attacked: false, ...extra,
});

/** The rival attacks Yugi's set Rigras Leever: the flip window owner is the human. */
function rigrasWindow() {
  const d = newDuel(Game.Yugi, Game.Kaiba);
  d.openingTurn = false;
  d.phase = 'Battle';
  d.turnPlayer = Game.Kaiba;
  const yugi = d.players.get(Game.Yugi)!;
  const kaiba = d.players.get(Game.Kaiba)!;
  kaiba.field.push(fieldCard(61, Game.Kaiba));
  yugi.field.push(fieldCard(1256, Game.Yugi, { faceUp: false, position: 'defense' }));
  yugi.hand.length = 0;
  kaiba.hand.length = 0;
  yugi.hand.push(handCard(9100, Game.Yugi));
  kaiba.hand.push(handCard(9200, Game.Kaiba), handCard(9201, Game.Kaiba), handCard(9202, Game.Kaiba));
  expect(attack(d, 61, 1256)).toBe(true);
  return { d, yugi, kaiba };
}

describe('hand-pick presenter (Rigras Leever, face-down other hand)', () => {
  it('renders one anonymous row per card without exposing identities', () => {
    const rows = handPickRows(3, { x: 10, y: 20, w: 200, h: 90 });
    expect(rows).toHaveLength(3);
    expect(rows.map((r) => r.index)).toEqual([0, 1, 2]);
    for (const row of rows) expect(row.label).toBe('Carta boca abajo');
    expect(JSON.stringify(rows)).not.toContain('9200');
  });

  it('hit-tests rows and encodes the choice as 1 + index', () => {
    const rows = handPickRows(2, { x: 0, y: 0, w: 100, h: 40 });
    expect(handPickIndexAt(rows, 10, 10)).toBe(0);
    expect(handPickIndexAt(rows, 10, 25)).toBe(1);
    expect(handPickIndexAt(rows, 10, 100)).toBe(-1);
    expect(handPickIndexAt([], 10, 10)).toBe(-1);
    expect(handPickChoice(0)).toBe(1);
    expect(handPickChoice(4)).toBe(5);
  });

  it('offers a hand-pick row on the Rigras flip prompt and routes the click to it', () => {
    const { d } = rigrasWindow();
    expect(d.window?.kind).toBe('flip');
    expect(d.window?.cardId).toBe(1256);
    const rows = windowPromptRows(d, Game.Yugi);
    const row = rows.find((r) => r.decision === 'chooseHandTarget:1256');
    expect(row).toBeDefined();
    if (!row) return;
    const x = row.rect.x + row.rect.w / 2;
    const y = row.rect.y + row.rect.h / 2;
    expect(windowClickDecision(d, Game.Yugi, x, y)).toBe('chooseHandTarget:1256');
  });
});
