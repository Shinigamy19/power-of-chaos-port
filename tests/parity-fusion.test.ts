import { describe, it, expect } from 'vitest';
import {
  newDuel, normalSummon, setMonster, fusionSummon,
  type CardInstance, type DuelState,
} from '../src/duel';
import { Game } from '../src/catalog';

/**
 * Port de power-of-chaos-android/core/tests/fusion_test.cpp (T34/S5).
 * Cada caso conserva su origen (archivo + nombre/TEST). Diferencias de modelo
 * documentadas: START_LP 4000 (C++ 8000) y el web inicia en fase 'Draw'
 * (Android begin_turn aterriza en Main1). Los ids son los reales del mazo
 * medido: Polymerization 1003, Steel Ogre Grotto #1 556, Lesser Dragon 560,
 * Metal Dragon 408 (fusion.cpp / generated content).
 */

const POLY = 1003;
const METAL_DRAGON = 408;
const STEEL_OGRE = 556;
const LESSER_DRAGON = 560;

function handCard(id: number, game: Game): CardInstance {
  return { id, owner: game, zone: 'hand', position: 'attack', faceUp: true, summoningSick: true, attacked: false };
}

function toMain1(d: DuelState): void {
  d.phase = 'Main1';
}

/** La mano estándar del C++: Poly + los dos ingredientes + dos rellenos. */
function standardHand(): number[] {
  return [POLY, STEEL_OGRE, LESSER_DRAGON, 539, 601]; // rellenos reales lv2 (C++: 9 y 8 sintéticos)
}

describe('parity fusion (fusion_test.cpp)', () => {
  it('fusion summon is a special summon and keeps the normal summon [fusion_test.cpp:208]', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    toMain1(d);
    const p1 = d.players.get(Game.Yugi)!;
    p1.hand = standardHand().map((id) => handCard(id, Game.Yugi));
    p1.fusionDeck = [METAL_DRAGON];
    const ok = fusionSummon(d, Game.Yugi, METAL_DRAGON, [
      { fromField: false, index: 1 }, // Steel Ogre
      { fromField: false, index: 2 }, // Lesser Dragon
    ]);
    expect(ok).toBe(true);
    const fused = p1.field[0];
    expect(fused.id).toBe(METAL_DRAGON);
    expect(fused.specialSummoned).toBe(true); // flag que la animación de invocación mira
    // La fusión NO gasta la invocación normal del turno…
    expect(p1.normalSummonedThisTurn).toBeFalsy();
    // …así que el relleno de mano sigue pudiendo ser invocado normalmente.
    expect(normalSummon(d, Game.Yugi, 539)).toBe(true);
    expect(p1.field.length).toBe(2);
    expect(p1.field[1].id).toBe(539);
  });

  it('fusion summon takes both materials from the field [fusion_test.cpp:305]', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    toMain1(d);
    const p1 = d.players.get(Game.Yugi)!;
    // Poly + relleno; los dos ingredientes entran por fixture al CAMPO: el
    // catálogo real da a Steel Ogre lv5 (el C++ usa un vanilla lv4 y lo
    // invoca normalmente) — el SUJETO del test es que la fusión tome los
    // materiales del campo, no cómo llegaron ahí.
    p1.hand = [POLY, 539, 601].map((id) => handCard(id, Game.Yugi));
    p1.fusionDeck = [METAL_DRAGON];
    p1.field = [
      { id: STEEL_OGRE, owner: Game.Yugi, zone: 'field', position: 'attack', faceUp: true, summoningSick: false, attacked: false },
      { id: LESSER_DRAGON, owner: Game.Yugi, zone: 'field', position: 'attack', faceUp: true, summoningSick: false, attacked: false },
    ];
    const ok = fusionSummon(d, Game.Yugi, METAL_DRAGON, [
      { fromField: true, index: 0 }, // Steel Ogre (campo)
      { fromField: true, index: 1 }, // Lesser Dragon (campo)
    ]);
    expect(ok).toBe(true);
    expect(p1.field.length).toBe(1); // los dos materiales vaciaron sus zonas
    expect(p1.field[0].id).toBe(METAL_DRAGON); // el resultado en la primera zona libre
    // Poly + los dos materiales: exactamente tres al cementerio.
    expect(p1.grave.length).toBe(3);
    expect(p1.grave).toContain(POLY);
    expect(p1.grave).toContain(STEEL_OGRE);
    expect(p1.grave).toContain(LESSER_DRAGON);
  });

  it('fusion summon accepts a face-down field monster [fusion_test.cpp:366]', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    toMain1(d);
    const p1 = d.players.get(Game.Yugi)!;
    // Lesser Dragon (lv4) seteado boca abajo en lugar de Steel Ogre (lv5 en
    // el catálogo real: no se puede setear sin tributo): material legal
    // (regla de era, el C++ lo documenta como supuesto verificado).
    p1.hand = [POLY, LESSER_DRAGON, STEEL_OGRE, 539, 601].map((id) => handCard(id, Game.Yugi));
    p1.fusionDeck = [METAL_DRAGON];
    expect(setMonster(d, Game.Yugi, LESSER_DRAGON)).toBe(true);
    expect(p1.field[0].faceUp).toBe(false);
    // El segundo material está en la mano: su índice se calcula en el
    // momento (el set sacó a Lesser Dragon de la mano).
    const steelIdx = p1.hand.findIndex((c) => c.id === STEEL_OGRE);
    expect(steelIdx).toBeGreaterThanOrEqual(0);
    const ok = fusionSummon(d, Game.Yugi, METAL_DRAGON, [
      { fromField: true, index: 0 }, // el seteado en el campo
      { fromField: false, index: steelIdx }, // Steel Ogre en la mano
    ]);
    expect(ok).toBe(true);
    expect(p1.field.length).toBe(1);
    expect(p1.field[0].id).toBe(METAL_DRAGON);
    expect(p1.field[0].faceUp).toBe(true); // el resultado sale boca arriba
  });
});
