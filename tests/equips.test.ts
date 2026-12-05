import { describe, it, expect } from 'vitest';
import {
  newDuel, attack, endTurn, activateHandSpell, activateMonsterEffect,
  destroyMonster, changeBattlePosition,
  EQUIP_RULES, findEquip, equipTargets, atkOf, defOf, heldMonster, attributeOf,
  beginTurn,
} from '../src/duel';
import { Game } from '../src/catalog';

function handCard(id: number, game: Game) {
  return { id, owner: game, zone: 'hand' as const, position: 'attack' as const, faceUp: true, summoningSick: true, attacked: false };
}

function fieldCard(id: number, game: Game) {
  return { id, owner: game, zone: 'field' as const, position: 'attack' as const, faceUp: true, summoningSick: false, attacked: false };
}

describe('equip cards T24', () => {
  it('kEquips ported exactly: 24 rules with race/attribute/amounts/leave from equips.cpp', () => {
    // Valores literales de equips.cpp:14-39 (los ids y montos SON la spec).
    const expected = [
      { id: 300, race: 15, attribute: -1, atk: 300, def: 300, leave: 'None' },    // Legendary Sword
      { id: 301, race: 0, attribute: 2, atk: 400, def: -200, leave: 'None' },     // Sword of Dark Destruction
      { id: 302, race: 3, attribute: -1, atk: 300, def: 300, leave: 'None' },     // Dark Energy
      { id: 303, race: 0, attribute: -1, atk: 1000, def: 0, leave: 'None' },      // Axe of Despair
      { id: 304, race: 10, attribute: -1, atk: 300, def: 300, leave: 'None' },    // Laser Cannon Armor
      { id: 305, race: 10, attribute: -1, atk: 700, def: 0, leave: 'None' },      // Insect Armor with Laser Cannon
      { id: 306, race: 0, attribute: 1, atk: 400, def: -200, leave: 'None' },     // Elf's Light
      { id: 307, race: 11, attribute: -1, atk: 300, def: 300, leave: 'None' },    // Beast Fangs
      { id: 308, race: 0, attribute: 3, atk: 400, def: -200, leave: 'None' },     // Steel Shell
      { id: 309, race: 13, attribute: -1, atk: 300, def: 300, leave: 'None' },    // Vile Germs
      { id: 311, race: 17, attribute: -1, atk: 300, def: 300, leave: 'None' },    // Silver Bow and Arrow
      { id: 314, race: 1, attribute: -1, atk: 300, def: 300, leave: 'None' },     // Dragon Treasure
      { id: 315, race: 19, attribute: -1, atk: 300, def: 300, leave: 'None' },    // Electro-Whip
      { id: 316, race: 0, attribute: -1, atk: 500, def: 0, leave: 'None', targetIds: [61, 62, 1249] }, // Cyber Shield
      { id: 318, race: 12, attribute: -1, atk: 300, def: 300, leave: 'None' },    // Mystical Moon
      { id: 321, race: 2, attribute: -1, atk: 300, def: 300, leave: 'None' },     // Violet Crystal
      { id: 322, race: 18, attribute: -1, atk: 300, def: 300, leave: 'None' },    // Book of Secret Arts
      { id: 323, race: 0, attribute: 5, atk: 400, def: -200, leave: 'None' },      // Invigoration (EARTH)
      { id: 324, race: 7, attribute: -1, atk: 300, def: 300, leave: 'None' },     // Machine Conversion Factory
      { id: 325, race: 9, attribute: -1, atk: 300, def: 300, leave: 'None' },     // Raise Body Heat
      { id: 326, race: 16, attribute: -1, atk: 300, def: 300, leave: 'None' },    // Follow Wind
      { id: 327, race: 14, attribute: -1, atk: 300, def: 300, leave: 'None' },    // Power of Kaishin
      { id: 653, race: 0, attribute: 4, atk: 700, def: 0, leave: 'None' },        // Salamandra
      { id: 667, race: 0, attribute: 1, atk: 700, def: 0, leave: 'None' },        // Bright Castle (LIGHT)
      { id: 1012, race: 0, attribute: 4, atk: 400, def: -200, leave: 'None' },    // Burning Spear
      { id: 1013, race: 0, attribute: 6, atk: 400, def: -200, leave: 'None' },    // Gust Fan
      { id: 310, race: 0, attribute: -1, atk: 500, def: 0, leave: 'Burn500' },    // Black Pendant
      { id: 313, race: 0, attribute: -1, atk: 700, def: 700, leave: 'DeckTop' },  // Horn of the Unicorn
      { id: 1042, race: 0, attribute: -1, atk: 500, def: 500, leave: 'DeckTop' }, // Sword of Deep-Seated
      { id: 657, race: 0, attribute: -1, atk: 0, def: 0, leave: 'None' },          // Metalmorph (trap equip)
      { id: 1060, race: 0, attribute: -1, atk: 0, def: 0, leave: 'None' },         // Stim-Pack (trap equip)
      { id: 1540, race: 0, attribute: -1, atk: 300, def: 0, leave: 'None', targetIds: [1339] }, // Cyclon Laser
      { id: 71, race: 0, attribute: -1, atk: 0, def: 0, leave: 'None' },          // Cocoon of Evolution (ForcedStats)
      { id: 1550, race: 15, attribute: -1, atk: 500, def: 500, leave: 'None' },  // Dragonic Attack
      { id: 1047, race: 0, attribute: -1, atk: 0, def: 0, leave: 'None', excludeRace: 7 }, // Paralyzing Potion
      { id: 1046, race: 0, attribute: -1, atk: 0, def: 0, leave: 'None' },      // Germ Infection (+100/Standby)
      { id: 1419, race: 0, attribute: -1, atk: 0, def: 0, leave: 'None' },      // Mask of the Accursed
      { id: 1548, race: 0, attribute: -1, atk: 0, def: 0, leave: 'ToOwnerHand' }, // Ekibyo Drakmord
      { id: 1448, race: 0, attribute: -1, atk: 0, def: 0, leave: 'None' },      // Scroll of Bewitchment (AttributeRewrite)
      { id: 962, race: 0, attribute: -1, atk: 0, def: 0, leave: 'None' },       // 7 Completed (ChosenStat)
    ];
    expect(EQUIP_RULES.length).toBe(40);
    expect([...EQUIP_RULES]).toEqual(expected);
    // D11 (L44): Axe of Despair 303 ported (+1000 ATK, FUN_00546111),
    // needed by 1074's tutorial combo. Unknown ids still excluded.
    expect(findEquip(303)).not.toBeNull();
    expect(findEquip(99999)).toBeNull();
  });

  it('D11 (L106): Scroll of Bewitchment 1448 rewrites the host attribute (0x546db6)', () => {
    // El caso de stats 0x546db6 reescribe los bits de atributo del huésped
    // con el atributo elegido (((zone_state >> 11) & 7) << 5) en cada pase —
    // IDEMPOTENTE y sin cambio de ATK/DEF. La elección vive en attrChoice del
    // equip hasta portar el elegidor de activación.
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    p1.field.push(fieldCard(500, Game.Yugi));
    p1.hand.push(handCard(1448, Game.Yugi));
    p1.hand.push(handCard(303, Game.Yugi)); // Axe of Despair (cualquier host): dispara un re-barrido
    const atk0 = atkOf(p1.field[0]);
    expect(equipTargets(d, Game.Yugi, 1448)).toEqual([1]); // cualquier monstruo propio
    expect(activateHandSpell(d, Game.Yugi, 1448)).toBe(true);
    const equip = p1.st.find((c) => c.id === 1448)!;
    // Sin elección: la reescritura queda inactiva (atributo impreso).
    expect(p1.field[0].attrOverride).toBeUndefined();
    expect(attributeOf(p1.field[0])).not.toBeUndefined();
    // Elegir LIGHT (1): el huésped se TRATA COMO Light.
    equip.attrChoice = 1;
    activateHandSpell(d, Game.Yugi, 303); // re-barrido: reset + re-derivación
    expect(p1.field[0].attrOverride).toBe(1);
    expect(attributeOf(p1.field[0])).toBe(1);
    // Idempotente: un segundo pase (fin de turno) NO mueve el atributo.
    endTurn(d);
    expect(p1.field[0].attrOverride).toBe(1);
    // La reescritura nunca cambia ATK/DEF: solo el +1000 del segundo equip.
    expect(atkOf(p1.field[0])).toBe(atk0 + 1000);
  });

  it('1419 (Mask of the Accursed): the HOST controller pays count*500 per Standby, no gate (0x577236)', () => {
    // Walk 0x577236 decodificado: por cada monstruo boca arriba del jugador de
    // Standby con 1419 equipados se cobra count×500 al CONTROLADOR DEL
    // HUÉSPED; sin gate de LP y con multiplicación por copias.
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    p1.field.push(fieldCard(1339, Game.Yugi));
    p1.hand.push(handCard(1419, Game.Yugi), handCard(1419, Game.Yugi));
    expect(activateHandSpell(d, Game.Yugi, 1419)).toBe(true);
    expect(activateHandSpell(d, Game.Yugi, 1419)).toBe(true);
    endTurn(d); // T2 Kaiba: su Standby no cobra (sus monstruos no tienen 1419)
    expect(p1.lp).toBe(8000);
    beginTurn(d, Game.Yugi, true); // T3 Yugi: Standby con dos copias
    expect(p1.lp).toBe(8000 - 1000);
  });

  it('1419 equipped by the rival charges the HOST controller, not the owner (0x577236)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.field.push(fieldCard(1339, Game.Yugi));
    endTurn(d); // T2 Kaiba
    d.phase = 'Main1';
    p2.hand.push(handCard(1419, Game.Kaiba));
    expect(activateHandSpell(d, Game.Kaiba, 1419, 6)).toBe(true); // rival zona 0
    beginTurn(d, Game.Yugi, true); // T3 Yugi: el HUÉSPED paga
    expect(p1.lp).toBe(8000 - 500);
    expect(p2.lp).toBe(8000);
  });

  it('1548 (Ekibyo Drakmord): destroys the host on the 2nd own Standby and returns to hand (0x576810)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    p1.field.push(fieldCard(1339, Game.Yugi));
    p1.hand.push(handCard(1548, Game.Yugi));
    expect(activateHandSpell(d, Game.Yugi, 1548)).toBe(true);
    endTurn(d); // T2 Kaiba
    beginTurn(d, Game.Yugi, true); // T3: Standby #1 — sobrevive
    expect(p1.field.some((c) => c.id === 1339)).toBe(true);
    expect(p1.st.some((c) => c.id === 1548)).toBe(true);
    endTurn(d); // T4 Kaiba
    beginTurn(d, Game.Yugi, true); // T5: Standby #2 — destruye y vuelve
    expect(p1.field.some((c) => c.id === 1339)).toBe(false);
    expect(p1.hand.some((c) => c.id === 1548)).toBe(true);
  });

  it('the activation option carries the 1448 attribute and the 962 stat choice', () => {
    // El parámetro `option` de activateHandSpell transporta la elección del
    // prompt: 1448 con option 3 (Agua) reescribe sin hook posterior; 962 con
    // option 2 = +700 DEF; una opción fuera de rago deja el equip inactivo.
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    p1.field.push(fieldCard(1339, Game.Yugi)); // Gradius: Machine
    p1.hand.push(handCard(1448, Game.Yugi));
    expect(activateHandSpell(d, Game.Yugi, 1448, 0, 3)).toBe(true);
    expect(p1.st.find((c) => c.id === 1448)!.attrChoice).toBe(3);
    expect(attributeOf(p1.field[0])).toBe(3);
    // 962 con option 2 = DEF.
    p1.hand.push(handCard(962, Game.Yugi));
    const def0 = defOf(p1.field[0]);
    expect(activateHandSpell(d, Game.Yugi, 962, 0, 2)).toBe(true);
    expect(defOf(p1.field[0])).toBe(def0 + 700);
    // Opción fuera de rango: el equip se ata inactivo.
    p1.hand.push(handCard(962, Game.Yugi));
    expect(activateHandSpell(d, Game.Yugi, 962, 0, 9)).toBe(true);
    const copies = p1.st.filter((c) => c.id === 962);
    expect(copies).toHaveLength(2);
    expect(copies[0].statChoice).toBe(2);
    expect(copies[1].statChoice).toBeUndefined();
  });

  it('962 (7 Completed): +700 ATK or DEF by choice, Machine host only (0x546c7e)', () => {
    // El caso de stats 0x546c7e da +700 (0x2bc) ATK o DEF sólo a un huésped
    // Machine (raza 7); la elección (1 = ATK, 2 = DEF) vive en statChoice del
    // equip hasta portar el elegidor de activación. Idempotente.
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    p1.field.push(fieldCard(1339, Game.Yugi)); // Gradius: Machine
    p1.hand.push(handCard(962, Game.Yugi));
    p1.hand.push(handCard(303, Game.Yugi)); // Axe of Despair: dispara re-barridos (+1000 ATK)
    const atk0 = atkOf(p1.field[0]);
    const def0 = defOf(p1.field[0]);
    expect(equipTargets(d, Game.Yugi, 962)).toEqual([1]);
    expect(activateHandSpell(d, Game.Yugi, 962)).toBe(true);
    const equip = p1.st.find((c) => c.id === 962)!;
    // Sin elección: sin puntos.
    expect(atkOf(p1.field[0])).toBe(atk0);
    // Elegir ATK (1): +700 ATK; el re-barrido del Axe dispara la derivación.
    equip.statChoice = 1;
    activateHandSpell(d, Game.Yugi, 303);
    expect(atkOf(p1.field[0])).toBe(atk0 + 700 + 1000);
    expect(defOf(p1.field[0])).toBe(def0);
    // Cambiar la elección a DEF (2): el ATK vuelve y la DEF sube (idempotente).
    equip.statChoice = 2;
    endTurn(d);
    expect(atkOf(p1.field[0])).toBe(atk0 + 1000);
    expect(defOf(p1.field[0])).toBe(def0 + 700);
  });

  it('962 (7 Completed): a non-Machine host gains nothing even with a choice', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    p1.field.push(fieldCard(500, Game.Yugi)); // Man-Eater Bug: Insect, no Machine
    p1.hand.push(handCard(962, Game.Yugi));
    const atk0 = atkOf(p1.field[0]);
    expect(activateHandSpell(d, Game.Yugi, 962)).toBe(true);
    p1.st.find((c) => c.id === 962)!.statChoice = 1;
    endTurn(d); // re-barrido del fin de turno
    expect(atkOf(p1.field[0])).toBe(atk0);
  });

  it('D11 (L92): the Insect/EARTH/LIGHT equips apply their decoded bonus', () => {
    const cases = [
      { equip: 305, host: 500, dAtk: 700, dDef: 0 },   // Insect Armor: Insect +700 ATK
      { equip: 323, host: 11, dAtk: 400, dDef: -200 }, // Invigoration: EARTH +400/-200
      { equip: 667, host: 263, dAtk: 700, dDef: 0 },   // Bright Castle: LIGHT +700 ATK
    ];
    for (const c of cases) {
      const d = newDuel(Game.Yugi, Game.Kaiba);
      d.phase = 'Main1';
      const p1 = d.players.get(Game.Yugi)!;
      p1.field.push(fieldCard(c.host, Game.Yugi));
      p1.hand.push(handCard(c.equip, Game.Yugi));
      const atk0 = atkOf(p1.field[0]);
      const def0 = defOf(p1.field[0]);
      expect(equipTargets(d, Game.Yugi, c.equip)).toEqual([1]); // own zone 0
      expect(activateHandSpell(d, Game.Yugi, c.equip)).toBe(true);
      expect(atkOf(p1.field[0])).toBe(atk0 + c.dAtk);
      expect(defOf(p1.field[0])).toBe(Math.max(0, def0 + c.dDef));
    }
  });

  it('D11 (L93): specific-monster equips only fit their named host', () => {
    // Cyber Shield on Harpie Lady (61): +500 ATK.
    {
      const d = newDuel(Game.Yugi, Game.Kaiba);
      d.phase = 'Main1';
      const p1 = d.players.get(Game.Yugi)!;
      p1.field.push(fieldCard(61, Game.Yugi));
      p1.hand.push(handCard(316, Game.Yugi));
      const atk0 = atkOf(p1.field[0]);
      expect(equipTargets(d, Game.Yugi, 316)).toEqual([1]);
      expect(activateHandSpell(d, Game.Yugi, 316)).toBe(true);
      expect(atkOf(p1.field[0])).toBe(atk0 + 500);
    }
    // Cyber Shield on a non-Harpie monster: refused.
    {
      const d = newDuel(Game.Yugi, Game.Kaiba);
      d.phase = 'Main1';
      const p1 = d.players.get(Game.Yugi)!;
      p1.field.push(fieldCard(11, Game.Yugi)); // Swamp Battleguard, not a Harpie
      p1.hand.push(handCard(316, Game.Yugi));
      expect(equipTargets(d, Game.Yugi, 316)).toEqual([]);
      expect(activateHandSpell(d, Game.Yugi, 316)).toBe(false);
    }
    // Cyclon Laser on Gradius (1339): +300 ATK; on another monster: refused.
    {
      const d = newDuel(Game.Yugi, Game.Kaiba);
      d.phase = 'Main1';
      const p1 = d.players.get(Game.Yugi)!;
      p1.field.push(fieldCard(1339, Game.Yugi));
      p1.hand.push(handCard(1540, Game.Yugi));
      const atk0 = atkOf(p1.field[0]);
      expect(equipTargets(d, Game.Yugi, 1540)).toEqual([1]);
      expect(activateHandSpell(d, Game.Yugi, 1540)).toBe(true);
      expect(atkOf(p1.field[0])).toBe(atk0 + 300);
    }
    {
      const d = newDuel(Game.Yugi, Game.Kaiba);
      d.phase = 'Main1';
      const p1 = d.players.get(Game.Yugi)!;
      p1.field.push(fieldCard(11, Game.Yugi)); // not Gradius
      p1.hand.push(handCard(1540, Game.Yugi));
      expect(equipTargets(d, Game.Yugi, 1540)).toEqual([]);
      expect(activateHandSpell(d, Game.Yugi, 1540)).toBe(false);
    }
  });

  it('D11 (L92): an attribute-gated equip refuses a host of the wrong attribute', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    p1.field.push(fieldCard(500, Game.Yugi)); // Man-Eater Bug: EARTH, not LIGHT
    p1.hand.push(handCard(667, Game.Yugi));   // Bright Castle: LIGHT only
    expect(equipTargets(d, Game.Yugi, 667)).toEqual([]);
    expect(activateHandSpell(d, Game.Yugi, 667)).toBe(false);
  });

  it('Maha Vailo 492 gains +500 ATK per equip (tutorial: 1550 + Axe 1000 + 500 = 3050)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    p1.field.push(fieldCard(492, Game.Yugi)); // Maha Vailo, printed ATK 1550
    p1.hand.push(handCard(303, Game.Yugi));   // Axe of Despair: +1000, any host
    expect(atkOf(p1.field[0])).toBe(1550);
    expect(activateHandSpell(d, Game.Yugi, 303)).toBe(true);
    // Axe +1000 plus Maha's OWN +500 per equip (FUN_00546470 case 0x1ec).
    expect(atkOf(p1.field[0])).toBe(3050);
    expect(defOf(p1.field[0])).toBe(1400); // DEF unaffected by Maha's own bonus
  });

  it('equip spell activates from hand on a matching own monster and the holder gains the stats', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    p1.field.push(fieldCard(171, Game.Yugi)); // Armaill, Warrior 700/1300
    p1.hand.push(handCard(300, Game.Yugi)); // Legendary Sword: Warrior +300/+300
    expect(atkOf(p1.field[0])).toBe(700);
    expect(defOf(p1.field[0])).toBe(1300);
    expect(equipTargets(d, Game.Yugi, 300)).toEqual([1]); // 1 + lado*5 + zona
    expect(activateHandSpell(d, Game.Yugi, 300)).toBe(true);
    expect(p1.hand.some((c) => c.id === 300)).toBe(false);
    expect(p1.st.length).toBe(1);
    expect(p1.st[0].faceUp).toBe(true); // va BOCARRIA en la fila S/T (duel.cpp:2316-2321)
    expect(p1.grave).not.toContain(300); // NO va al cementerio al activarse
    expect(atkOf(p1.field[0])).toBe(1000); // 700 + 300
    expect(defOf(p1.field[0])).toBe(1600); // 1300 + 300
  });

  it('the equip bonus is observable in battle damage (direct attack)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.field.push(fieldCard(171, Game.Yugi)); // base 700
    p1.hand.push(handCard(300, Game.Yugi));
    expect(activateHandSpell(d, Game.Yugi, 300)).toBe(true); // 700 + 300
    d.phase = 'Battle';
    d.openingTurn = false; // fixture Battle forzado: el opener no ataca (duel.cpp:3387)
    expect(attack(d, 171)).toBe(true); // campo rival vacío: directo
    expect(p2.lp).toBe(8000 - 1000); // daño = ATK real con el equip
  });

  it('targets: face-up matching monsters of either field, own first; bad choice and no target refuse', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.field.push(fieldCard(171, Game.Yugi)); // Armaill, Tierra: no califica para Oscuro
    p1.field.push({ ...fieldCard(47, Game.Yugi), faceUp: false, position: 'defense' }); // Sangan Oscuro pero BOCABAJO
    p2.field.push(fieldCard(266, Game.Kaiba)); // Unknown Warrior of Fiend, Oscuro, boca arriba
    // 301 pide atributo Oscuro: solo el rival boca arriba califica (duel.cpp:2679-2693).
    expect(equipTargets(d, Game.Yugi, 301)).toEqual([6]); // 1 + 1*5 + 0
    expect(equipTargets(d, Game.Yugi, 1010)).toEqual([]); // no-equip: sin objetivos (duel.cpp:2681-2682)
    p1.hand.push(handCard(301, Game.Yugi));
    expect(activateHandSpell(d, Game.Yugi, 301, 7)).toBe(false); // zona rival 1 vacía: InvalidTarget
    expect(p1.hand.some((c) => c.id === 301)).toBe(true); // la mano no cambió
    expect(p1.st.length).toBe(0);
    expect(atkOf(p2.field[0])).toBe(1000); // aún sin equip
    expect(activateHandSpell(d, Game.Yugi, 301, 6)).toBe(true); // objetivo rival válido
    expect(p1.st.length).toBe(1); // la carta equip queda en la fila de Yugi
    expect(atkOf(p2.field[0])).toBe(1400); // 1000 + 400
    expect(defOf(p2.field[0])).toBe(300); // 500 - 200
    // Sin ningún objetivo que califique: 304 (Insecto) no encuentra Insecto.
    p1.hand.push(handCard(304, Game.Yugi));
    expect(activateHandSpell(d, Game.Yugi, 304)).toBe(false);
    expect(p1.hand.some((c) => c.id === 304)).toBe(true);
    expect(p1.st.length).toBe(1);
  });

  it('a full spell/trap row refuses the equip activation (ZoneFull) and the card stays in hand', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    p1.field.push(fieldCard(171, Game.Yugi));
    for (let i = 0; i < 5; i++) {
      p1.st.push({ id: 1002, owner: Game.Yugi, zone: 'field', position: 'defense', faceUp: false, summoningSick: true, attacked: false });
    }
    p1.hand.push(handCard(300, Game.Yugi));
    expect(activateHandSpell(d, Game.Yugi, 300)).toBe(false);
    expect(p1.hand.some((c) => c.id === 300)).toBe(true);
    expect(atkOf(p1.field[0])).toBe(700); // nada cambió
  });

  it('gate: the equip refuses in the wrong phase and when it is not your turn', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    const p1 = d.players.get(Game.Yugi)!;
    p1.field.push(fieldCard(171, Game.Yugi));
    p1.hand.push(handCard(300, Game.Yugi));
    d.phase = 'Battle';
    expect(activateHandSpell(d, Game.Yugi, 300)).toBe(false);
    d.phase = 'Main1';
    d.turnPlayer = Game.Kaiba;
    expect(activateHandSpell(d, Game.Yugi, 300)).toBe(false);
    expect(p1.hand.some((c) => c.id === 300)).toBe(true);
    expect(p1.st.length).toBe(0);
    expect(atkOf(p1.field[0])).toBe(700);
  });

  it('destroying the holder sends the equip to the graveyard with it (sweep, duel.cpp:167-185)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    p1.field.push(fieldCard(171, Game.Yugi));
    p1.hand.push(handCard(300, Game.Yugi));
    expect(activateHandSpell(d, Game.Yugi, 300)).toBe(true);
    expect(destroyMonster(d, Game.Yugi, 0)).toBe(true);
    expect(p1.field.length).toBe(0);
    expect(p1.st.length).toBe(0); // el equip sale CON su monstruo
    expect(p1.grave).toContain(300); // leave None → cementerio
    expect(p1.grave).toContain(171);
  });

  it('Black Pendant (Burn500): leaving the field burns the rival of the equip controller 500', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.field.push(fieldCard(47, Game.Yugi)); // Sangan 1000/600
    p1.hand.push(handCard(310, Game.Yugi)); // Black Pendant: +500 ATK
    expect(activateHandSpell(d, Game.Yugi, 310)).toBe(true);
    expect(atkOf(p1.field[0])).toBe(1500);
    expect(destroyMonster(d, Game.Yugi, 0)).toBe(true);
    expect(p1.grave).toContain(310);
    expect(p2.lp).toBe(8000 - 500); // duel.cpp:180-183: quema al RIVAL del controller del equip
    expect(p1.lp).toBe(8000);
  });

  it('Horn of the Unicorn (DeckTop): returns to the top of the controller deck and is drawn again', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    p1.field.push(fieldCard(47, Game.Yugi));
    p1.hand.push(handCard(313, Game.Yugi)); // +700/+700, DeckTop
    expect(activateHandSpell(d, Game.Yugi, 313)).toBe(true);
    expect(atkOf(p1.field[0])).toBe(1700);
    expect(defOf(p1.field[0])).toBe(1300);
    expect(destroyMonster(d, Game.Yugi, 0)).toBe(true);
    // Sangan (47) encola su búsqueda al morir; ese efecto es ajeno a DeckTop y
    // abriría una ventana que bloquea el endTurn. Se descarta para este test.
    d.selfTriggers.length = 0;
    expect(p1.grave).not.toContain(313); // NO va al cementerio
    expect(p1.deck[p1.deck.length - 1]).toBe(313); // tope del mazo web = final (draw usa pop)
    // El próximo robo de Yugi lo devuelve a la mano.
    endTurn(d); // → Kaiba
    endTurn(d); // → Yugi roba
    expect(p1.hand.some((c) => c.id === 313)).toBe(true);
  });

  it('control change (Change of Heart) rebinds the equip to the moved monster without stat corruption', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.field.push(fieldCard(171, Game.Yugi)); // Armaill 700 + equip = 1000
    p1.field.push(fieldCard(47, Game.Yugi)); // Sangan 1000 sin equip
    p1.hand.push(handCard(300, Game.Yugi));
    expect(activateHandSpell(d, Game.Yugi, 300)).toBe(true);
    expect(atkOf(p1.field[0])).toBe(1000);
    // Turno de Kaiba: Change of Heart toma el más fuerte por ATK impreso.
    // (Parity: core usa printed ATK, no efectivo. Armaill 700 < Sangan 1000,
    // así que elegimos explícitamente la zona 0 para probar el rebind del equip.)
    d.turnPlayer = Game.Kaiba;
    p2.hand.push(handCard(1027, Game.Kaiba));
    expect(activateHandSpell(d, Game.Kaiba, 1027, 1)).toBe(true);
    const moved = p2.field.find((c) => c.id === 171);
    expect(moved).toBeDefined();
    expect(atkOf(moved!)).toBe(1000); // el equip siguió al monstruo: ni doble ni perdido
    expect(defOf(moved!)).toBe(1600);
    expect(p1.field.length).toBe(1);
    expect(atkOf(p1.field[0])).toBe(1000); // Sangan quedó intacto (sin el bonus ajeno)
    expect(p1.st.length).toBe(1); // la carta equip sigue en la fila de Yugi (duel.cpp:412-422)
    expect(p1.st[0].id).toBe(300);
    // El sweep/recompute posterior tampoco corrompe los stats. Fin del turno
    // del controller: el monstruo robado VUELVE a su dueño
    // (return_borrowed_monsters, duel.cpp:861/867-890) sin corromper stats.
    expect(endTurn(d)).toBe(true);
    expect(p2.field.find((c) => c.id === 171)).toBeUndefined();
    const back = p1.field.find((c) => c.id === 171);
    expect(back).toBeDefined();
    expect(atkOf(back!)).toBe(1000); // el equip siguió al monstruo de vuelta
    expect(defOf(back!)).toBe(1600);
    expect(p1.st[0].id).toBe(300); // la equip sigue en la fila de Yugi
  });

  it('Relinquished takes a rival monster as held equip: its stats become the held monster stats', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.field.push(fieldCard(730, Game.Yugi)); // Relinquished 0/0
    p2.field.push(fieldCard(61, Game.Kaiba)); // Harpie Lady 1300/1400
    p2.field.push(fieldCard(62, Game.Kaiba)); // Harpie Lady Sisters 1950/2100
    expect(atkOf(p1.field[0])).toBe(0);
    expect(activateMonsterEffect(d, Game.Yugi, 730)).toBe(true);
    expect(d.held.length).toBe(1);
    expect(heldMonster(d, p1.field[0])?.id).toBe(61);
    expect(p2.field.length).toBe(1); // la primera zona rival quedó vacía
    expect(atkOf(p1.field[0])).toBe(1300);
    expect(defOf(p1.field[0])).toBe(1400);
    // Una vez por turno y solo mientras sostiene algo (duel.cpp:567-571).
    expect(activateMonsterEffect(d, Game.Yugi, 730)).toBe(false);
    // La fuente sale del campo → el sostenido va al cementerio de SU dueño
    // (duel.cpp:208-217), no vuelve al campo.
    expect(destroyMonster(d, Game.Yugi, 0)).toBe(true);
    expect(d.held.length).toBe(0);
    expect(p2.grave).toContain(61);
    expect(p1.field.length).toBe(0);
  });

  it('a held face-down monster gives 0/0 to the source', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.field.push(fieldCard(730, Game.Yugi));
    p2.field.push({ ...fieldCard(61, Game.Kaiba), faceUp: false, position: 'defense' });
    expect(activateMonsterEffect(d, Game.Yugi, 730)).toBe(true);
    expect(heldMonster(d, p1.field[0])?.faceUp).toBe(false);
    expect(atkOf(p1.field[0])).toBe(0);
    expect(defOf(p1.field[0])).toBe(0);
  });

  it('relinquished_guard: the held monster dies instead and both controllers pay the difference', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.field.push(fieldCard(730, Game.Yugi));
    p2.field.push(fieldCard(61, Game.Kaiba), fieldCard(62, Game.Kaiba));
    expect(activateMonsterEffect(d, Game.Yugi, 730)).toBe(true); // sostiene a 61 (1300)
    d.phase = 'Battle';
    d.openingTurn = false; // fixture Battle forzado: el opener no ataca (duel.cpp:3387)
    d.turnPlayer = Game.Kaiba;
    expect(attack(d, 62, 730)).toBe(true); // 1950 vs 1300
    expect(p1.field.length).toBe(1); // Relinquished NO muere (duel.cpp:3183/3202)
    expect(p1.field[0].id).toBe(730);
    expect(atkOf(p1.field[0])).toBe(0); // vuelve a 0/0 (duel.cpp:275)
    expect(d.held.length).toBe(0);
    expect(p2.grave).toContain(61); // el sostenido muere en el cementerio de SU dueño
    expect(p1.lp).toBe(8000 - 650); // el controller de Relinquished paga la diferencia
    expect(p2.lp).toBe(8000 - 650); // reflejo: el controller del atacante también (duel.cpp:3199-3210)
    expect(p2.field.length).toBe(1); // el atacante sigue vivo
    expect(p2.field[0].id).toBe(62);
    expect(p2.field[0].attacked).toBe(true); // gastó su ataque
  });

  it('Thousand-Eyes Restrict blocks rival attacks and position changes but not itself', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Battle';
    d.openingTurn = false; // sin este gate el rechazo vendría del turno 1, no de TER (duel.cpp:3387)
    d.turnPlayer = Game.Kaiba;
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.field.push(fieldCard(1334, Game.Yugi)); // TER boca arriba
    p2.field.push(fieldCard(62, Game.Kaiba));
    expect(attack(d, 62, 1334)).toBe(false); // AttackLocked (duel.cpp:3244)
    expect(p2.field[0].attacked).toBe(false); // no gastó el ataque
    expect(p1.lp).toBe(8000);
    expect(p2.lp).toBe(8000);
    d.phase = 'Main1';
    expect(changeBattlePosition(d, Game.Kaiba, 62)).toBe(false); // CannotChangeYet (duel.cpp:1005)
    expect(p2.field[0].position).toBe('attack'); // sin cambios
    // La propia TER no se bloquea a sí misma (duel.cpp:288: se descuenta).
    d.turnPlayer = Game.Yugi;
    expect(changeBattlePosition(d, Game.Yugi, 1334)).toBe(true);
    expect(p1.field[0].position).toBe('defense');
  });
});
