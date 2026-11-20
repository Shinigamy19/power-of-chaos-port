import { describe, it, expect } from 'vitest';
import { newDuel, resolveEffect, changeBattlePosition, endTurn } from '../src/duel';
import { effectTable } from '../src/effects';
import { Game } from '../src/catalog';
import { lookupCard } from '../src/content';
import type { CardInstance } from '../src/duel';

function monster(id: number, owner: Game): CardInstance {
  return { id, owner, zone: 'field', position: 'attack', faceUp: true, summoningSick: false, attacked: false };
}

//CODIFICACIÓN: resolveEffect choice = 1 + zona del monstruo rival (choiceCode = choice - 1).
//El original (duel-effect-facets.md) deja al jugador elegir el target con los filtros +8;
//los ports auto-pickeaban. Estos tests fijan que choice respete la zona elegida.

describe('player target choice for monster effects', () => {
  it('Man-Eater Bug (500) destroys the chosen zone, not always the strongest', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    const p2 = d.players.get(Game.Kaiba)!;
    // Dos monstruos: el de la zona 0 es el más débil.
    p2.field.push(monster(61, Game.Kaiba), monster(63, Game.Kaiba));
    const strongestZone = (lookupCard(61)!.atk >= lookupCard(63)!.atk) ? 0 : 1;
    const weakZone = strongestZone === 0 ? 1 : 0;
    const weakId = p2.field[weakZone].id;

    resolveEffect(d, Game.Yugi, effectTable.find(500)!, weakZone + 1, { sourceId: 500 });

    expect(p2.grave).toContain(weakId);
    expect(p2.field.some((c) => c.id === weakId)).toBe(false);
  });

  it('Hane-Hane (540) returns the chosen zone to hand, not always the strongest', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    const p2 = d.players.get(Game.Kaiba)!;
    p2.field.push(monster(61, Game.Kaiba), monster(63, Game.Kaiba));
    const strongestZone = (lookupCard(61)!.atk >= lookupCard(63)!.atk) ? 0 : 1;
    const weakZone = strongestZone === 0 ? 1 : 0;
    const weakId = p2.field[weakZone].id;

    resolveEffect(d, Game.Yugi, effectTable.find(540)!, weakZone + 1, { sourceId: 540 });

    expect(p2.field.some((c) => c.id === weakId)).toBe(false);
    // Hane-Hane devuelve al dueño original (Kaiba), no al controlador del efecto.
    expect(p2.hand.some((c) => c.id === weakId)).toBe(true);
  });

  it('Fissure (1001) destroys the chosen face-up zone, not always the lowest ATK', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    const p2 = d.players.get(Game.Kaiba)!;
    p2.field.push(monster(61, Game.Kaiba), monster(63, Game.Kaiba));
    const lowestZone = (lookupCard(61)!.atk <= lookupCard(63)!.atk) ? 0 : 1;
    const highZone = lowestZone === 0 ? 1 : 0;
    const highId = p2.field[highZone].id;

    resolveEffect(d, Game.Yugi, effectTable.find(1001)!, highZone + 1, { sourceId: 1001 });

    expect(p2.grave).toContain(highId);
    expect(p2.field.some((c) => c.id === highId)).toBe(false);
  });

  it('flip-summon of Man-Eater Bug honors the player choice for the destroyed zone', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.hand.push({ id: 500, owner: Game.Yugi, zone: 'hand', position: 'attack', faceUp: true, summoningSick: true, attacked: false });
    // Usamos setMonster via changeBattlePosition directo: monstruo seteado en campo.
    p1.field.push({ id: 500, owner: Game.Yugi, zone: 'field', position: 'defense', faceUp: false, summoningSick: true, attacked: false });
    p2.field.push(monster(61, Game.Kaiba), monster(63, Game.Kaiba));
    const strongestZone = (lookupCard(61)!.atk >= lookupCard(63)!.atk) ? 0 : 1;
    const weakZone = strongestZone === 0 ? 1 : 0;
    const weakId = p2.field[weakZone].id;
    endTurn(d); // paso de turno: se limpia summoningSick
    endTurn(d);
    d.phase = 'Main1';
    // choice = 1 + zona elegida (débil)
    expect(changeBattlePosition(d, Game.Yugi, 500, weakZone + 1)).toBe(true);
    expect(p2.grave).toContain(weakId);
    expect(p2.field.some((c) => c.id === weakId)).toBe(false);
  });
});
