import { describe, it, expect } from 'vitest';
import { newDuel, attack, cardAtk, endTurn, enterBattle, type CardInstance } from '../src/duel';
import { Game } from '../src/catalog';

const ZOMBYRA = 1523; // 2100 ATK / 500 DEF

function monster(id: number, owner: Game, atk: number): CardInstance {
  return {
    id, owner, zone: 'field', position: 'attack', faceUp: true,
    summoningSick: false, attacked: false, tempAtk: atk,
  } as CardInstance;
}

describe('Zombyra the Dark (card 1523)', () => {
  it('loses 200 ATK for each monster destroyed by battle, permanently', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba, Game.Yugi);
    const me = d.players.get(Game.Yugi)!;
    const opp = d.players.get(Game.Kaiba)!;
    const z = monster(ZOMBYRA, Game.Yugi, 0);
    me.field.push(z);
    expect(cardAtk(d, z)).toBe(2100);

    endTurn(d); endTurn(d); // salimos del turno de apertura
    // primer monstruo rival débil
    opp.field.push(monster(61, Game.Kaiba, -1500));
    enterBattle(d);
    expect(d.turnPlayer).toBe(Game.Yugi);
    expect(d.phase).toBe('Battle');
    expect(d.window).toBeUndefined();
    expect(attack(d, ZOMBYRA, 61)).toBe(true);
    expect(cardAtk(d, z)).toBe(1900);

    // segundoturno: otro monstruo, debe acumular
    d.phase = 'Battle';
    z.attacked = false;
    opp.field.push(monster(61, Game.Kaiba, -1500));
    expect(attack(d, ZOMBYRA, 61)).toBe(true);
    expect(cardAtk(d, z)).toBe(1700);
  });
});
