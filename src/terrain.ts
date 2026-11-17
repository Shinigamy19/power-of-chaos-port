// Power of Chaos — tablas de terreno, port literal de
// power-of-chaos-android/core/src/terrain.cpp:14-86.
// Los ids y los deltas SON la spec (tabla leída del exe en 0x59e268 /
// 0x59e388; ver terrain.hpp). Exportado también desde src/duel.ts.

/** TerrainEffect (terrain.cpp:5-8): delta que el terreno aplica al monstruo. */
export interface TerrainEffect {
  atk: number;
  def: number;
}

interface Terrain {
  id: number;
  plus: number[];  // razas subidas 200 (0 terminador en la referencia)
  minus: number[]; // razas bajadas 200
}

// kTerrains[] (terrain.cpp:14-21): Forest, Wasteland, Mountain, Sogen, Umi,
// Yami. Códigos de raza (equips.cpp:10-11): 1 Dragon, 2 Zombie, 3 Fiend,
// 4 Pyro, 5 Sea-Serpent, 6 Rock, 7 Machine, 8 Fish, 9 Dinosaur, 10 Insect,
// 11 Beast, 12 Beast-Warrior, 13 Plant, 14 Aqua, 15 Warrior, 16 Winged-Beast,
// 17 Fairy, 18 Spellcaster, 19 Thunder.
const TERRAINS: Terrain[] = [
  { id: 329, plus: [10, 11, 12, 13], minus: [] },         // Forest
  { id: 330, plus: [2, 6, 9], minus: [] },                // Wasteland
  { id: 331, plus: [1, 16, 19], minus: [] },              // Mountain
  { id: 332, plus: [12, 15], minus: [] },                 // Sogen
  { id: 333, plus: [5, 8, 14, 19], minus: [4, 7] },       // Umi
  { id: 334, plus: [3, 18], minus: [17] },                // Yami
];

const kStep = 200;

// kAttributeTerrains[] (terrain.cpp:30-37): id -> el atributo que sube.
// Atributos crudos (CardProps::attribute_raw): 1 Light, 2 Dark, 3 Water,
// 4 Fire, 5 Earth, 6 Wind.
const ATTRIBUTE_TERRAINS: Array<{ id: number; attribute: number }> = [
  { id: 1125, attribute: 5 }, // Gaia Power: Earth
  { id: 1126, attribute: 3 }, // Umiiruka: Water
  { id: 1127, attribute: 4 }, // Molten Destruction: Fire
  { id: 1128, attribute: 6 }, // Rising Air Current: Wind
  { id: 1129, attribute: 1 }, // Luminous Spark: Light
  { id: 1130, attribute: 2 }, // Mystic Plasma Zone: Dark
];

const kChorusOfSanctuary = 1069;

/** is_field_spell (terrain.cpp:42-50): toda carta de campo y nada más. */
export function isFieldSpell(cardId: number): boolean {
  for (const terrain of TERRAINS) {
    if (terrain.id === cardId) return true;
  }
  for (const terrain of ATTRIBUTE_TERRAINS) {
    if (terrain.id === cardId) return true;
  }
  return cardId === kChorusOfSanctuary;
}

/**
 * terrain_effect (terrain.cpp:52-70): Chorus of Sanctuary solo DEF en
 * Defensa; los terrains de atributo +500/-400 al atributo que nombran; el
 * resto delega en terrain_delta (ATK = DEF = delta).
 */
export function terrainEffect(
  fieldCardId: number,
  race: number,
  attribute: number,
  defensePosition: boolean,
): TerrainEffect {
  const out: TerrainEffect = { atk: 0, def: 0 };
  if (fieldCardId === kChorusOfSanctuary) {
    if (defensePosition) out.def = 500;
    return out;
  }
  for (const terrain of ATTRIBUTE_TERRAINS) {
    if (terrain.id !== fieldCardId) continue;
    if (terrain.attribute === attribute) {
      out.atk = 500;
      out.def = -400;
    }
    return out;
  }
  out.atk = out.def = terrainDelta(fieldCardId, race);
  return out;
}

/** terrain_delta (terrain.cpp:72-86): +200 / -200 / 0 según la tabla. */
export function terrainDelta(fieldCardId: number, race: number): number {
  for (const terrain of TERRAINS) {
    if (terrain.id !== fieldCardId) continue;
    for (const r of terrain.plus) {
      if (r === race) return kStep;
    }
    for (const r of terrain.minus) {
      if (r === race) return -kStep;
    }
    return 0;
  }
  return 0;
}
