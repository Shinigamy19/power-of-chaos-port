// Synthetic stand-in for the gitignored src/generated/content.ts.
//
// The real catalog is extracted from the installed game data (npm run extract)
// and never committed. On a clean checkout that module does not exist, so
// vitest.config.ts resolves its import here and `npm test` still runs. The data
// is deliberately fake: it only covers the ids the suite mentions, with the few
// properties the tests assert on. It is test scaffolding, never game content.

export interface GeneratedCard {
  id: number;
  name: string;
  nameEn: string;
  attribute: number;
  attributeName: string;
  level: number;
  type: string;
  subtype: string;
  atk: number;
  def: number;
  isSpell: boolean;
  isTrap: boolean;
  description: string;
  descriptionEn: string;
}

export type GameKey = 'yugi' | 'kaiba' | 'joey';

export interface DeckData {
  main: number[];
  fusion: number[];
}

const ATTRIBUTE_NAMES = ['Divine', 'Light', 'Dark', 'Water', 'Fire', 'Earth', 'Wind'];

function card(id: number, over: Partial<GeneratedCard> = {}): GeneratedCard {
  return {
    id,
    name: `Fixture card ${id}`,
    nameEn: `Fixture card ${id}`,
    attribute: 5,
    attributeName: 'Earth',
    level: 4,
    type: 'Warrior',
    subtype: 'Normal',
    atk: 1000,
    def: 1000,
    isSpell: false,
    isTrap: false,
    description: '',
    descriptionEn: '',
    ...over,
  };
}

function spell(id: number, over: Partial<GeneratedCard> = {}): GeneratedCard {
  return card(id, { isSpell: true, type: 'Spell', subtype: 'Normal', atk: 0, def: 0, ...over });
}

function trap(id: number, over: Partial<GeneratedCard> = {}): GeneratedCard {
  return card(id, { isTrap: true, type: 'Trap', subtype: 'Normal', atk: 0, def: 0, ...over });
}

// Ids the suite uses as hand-activated spells or field/equip spells.
const SPELL_IDS = [
  300, 301, 302, 303, 304, 305, 306, 307, 308, 309, 310, 311, 313, 314, 315, 316, 318, 321,
  322, 323, 324, 325, 326, 327, 329, 330, 331, 332, 333, 334, 335, 336, 338, 342, 343, 347, 652,
  653, 655, 659, 661, 662, 663, 667, 671, 672, 675, 958, 962, 968, 1001, 1003, 1008, 1009, 1010,
  1012, 1013, 1023, 1027, 1036, 1037, 1040, 1042, 1046, 1047, 1059, 1061, 1063, 1065, 1066, 1069,
  1070, 1071, 1074, 1078, 1125, 1126, 1127, 1128, 1129, 1130, 1131, 1157, 1160, 1203, 1221, 1242,
  1352, 1419, 1429, 1448, 1528, 1538, 1541, 1542, 1543, 1544, 1540, 1548, 1550, 1552, 1902,
];

// Ids the suite sets face down and activates as traps.
const TRAP_IDS = [
  348, 657, 1002, 1005, 1015, 1038, 1045, 1055, 1056, 1060, 1151, 1178, 1204, 1244, 1305, 1323,
  1418, 1424, 1425,
];

// Ids the suite treats as monsters. The ranges at the end are the synthetic
// starter-deck cards (9001+) so duels start with a full deck and no effect
// entries accidentally firing.
const MONSTER_IDS = [
  0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 25, 32, 34, 38, 40,
  42, 44, 45, 47, 50, 51, 52, 60, 61, 62, 63, 64, 65, 68, 77, 80, 94, 99, 100, 101, 102, 103, 104,
  105, 119, 123, 128, 144, 150, 170, 171, 195, 228, 240, 256, 260, 264, 266, 277, 355, 379, 397,
  399, 400, 408, 411, 424, 428, 450, 461, 463, 476, 492, 500, 511, 525, 528, 539, 556, 560, 561,
  573, 589, 601, 612, 614, 700, 729, 730, 742, 751, 792, 795, 798, 799, 800, 837, 999, 1000, 1033,
  1049, 1051, 1106, 1109, 1112, 1122, 1154, 1210, 1249, 1254, 1256, 1303, 1334, 1338, 1339, 1430,
  1433, 1444, 1504, 1517, 1523, 1860, 2000, 2014, 2068, 2360, 2500, 2860, 3360, 4000, 9100, 9200,
  9201, 9202, 9901, 9902, 9903,
];

// A full 40-card deck of plain monsters, shared by the starter decks below.
const STARTER_IDS = Array.from({ length: 40 }, (_, i) => 9001 + i);

const byId = new Map<number, GeneratedCard>();
for (const id of MONSTER_IDS) byId.set(id, card(id));
for (const id of SPELL_IDS) byId.set(id, spell(id));
for (const id of TRAP_IDS) byId.set(id, trap(id));
for (const id of STARTER_IDS) byId.set(id, card(id, { name: `Fixture starter ${id}`, nameEn: `Fixture starter ${id}` }));

// Exact values the tests assert on (stats, races, attributes, levels).
byId.set(0, card(0, { level: 8, atk: 3000 })); // Blue-Eyes White Dragon in the fusion/ritual tests
byId.set(2, card(2, { level: 4 })); // Hitotsu-Me Giant
byId.set(3, card(3, { level: 3 })); // Baby Dragon
byId.set(9, card(9, { atk: 1500, def: 800 })); // Blackland Fire Dragon
byId.set(11, card(11, { type: 'Warrior', level: 5 })); // Swamp Battleguard
byId.set(15, card(15, { atk: 500 })); // Time Wizard
byId.set(38, card(38, { atk: 2000, level: 5 })); // Curse of Dragon
byId.set(40, card(40, { atk: 1400 })); // Celtic Guardian
byId.set(45, card(45, { atk: 1200, def: 1500 }));
byId.set(47, card(47, { type: 'Fiend', atk: 1000, def: 600 })); // Sangan (Dark)
byId.set(50, card(50, { atk: 1500, def: 1200 })); // Armored Lizard
byId.set(61, card(61, { type: 'Winged-Beast', atk: 1300, def: 1400 })); // Harpie Lady
byId.set(62, card(62, { atk: 1950, def: 2100 })); // Harpie Lady Sisters
byId.set(63, card(63, { atk: 1300, def: 1100 })); // Tiger Axe
byId.set(71, card(71, { atk: 0, def: 2000 })); // Cocoon of Evolution (its equip rule lives in duel.ts)
byId.set(77, card(77, { atk: 1700 })); // Axe Raider
byId.set(123, card(123, { atk: 1700, level: 5 })); // Ansatsu
byId.set(171, card(171, { type: 'Warrior', atk: 700, def: 1300, level: 3 })); // Armaill
byId.set(195, card(195, { atk: 1000 })); // Arma Knight
byId.set(228, card(228, { type: 'Fairy', atk: 700, def: 600 })); // Hourglass of Life
byId.set(263, card(263, { attribute: 1, attributeName: ATTRIBUTE_NAMES[1] })); // LIGHT equip host
byId.set(266, card(266, { attribute: 2, attributeName: ATTRIBUTE_NAMES[2], atk: 1000, def: 500 })); // Unknown Warrior of Fiend
byId.set(277, card(277, { type: 'Insect', atk: 300, def: 200 })); // Petit Moth
byId.set(355, card(355, { level: 7, subtype: 'Ritual' })); // Super War-Lion
byId.set(379, card(379, { level: 12, atk: 4500, def: 3800 })); // Blue-Eyes Ultimate Dragon
byId.set(408, card(408, { atk: 1850 })); // Metal Dragon
byId.set(411, card(411, { type: 'Machine' })); // Giga-Tech Wolf
byId.set(428, card(428, { atk: 950 })); // Goddess of Whim
byId.set(446, card(446, { atk: 1800 }));
byId.set(463, card(463, { atk: 1800, level: 5 }));
byId.set(476, card(476, { type: 'Insect', level: 3, atk: 950 })); // Alinsection
byId.set(492, card(492, { atk: 1550, def: 1400 })); // Maha Vailo
byId.set(500, card(500, { atk: 450, def: 600, type: 'Insect', subtype: 'Effect' })); // Man-Eater Bug
byId.set(539, card(539, { atk: 900 }));
byId.set(556, card(556, { level: 5, atk: 1400 })); // Steel Ogre Grotto #1
byId.set(560, card(560, { level: 4, atk: 1200 })); // Lesser Dragon
byId.set(601, card(601, { atk: 750, def: 500 })); // Penguin Soldier
byId.set(612, card(612, { atk: 2800 })); // Twin-Headed Thunder Dragon
byId.set(614, card(614, { type: 'Aqua', atk: 850, def: 1400, attribute: 3, attributeName: ATTRIBUTE_NAMES[3] })); // Armored Starfish
byId.set(675, spell(675, { name: 'Baile de graduación' })); // Commencement Dance
byId.set(1049, card(1049, { atk: 1000, def: 1850 })); // Wall of Illusion
byId.set(700, card(700, { level: 6, subtype: 'Ritual', name: 'Baile de graduación' })); // Performance of Sword
byId.set(730, card(730, { level: 1, atk: 0, def: 0, subtype: 'Ritual', type: 'Spellcaster' })); // Relinquished
byId.set(751, card(751, { type: 'Machine' })); // Jinzo
byId.set(1339, card(1339, { type: 'Machine' })); // Gradius
byId.set(795, card(795, { atk: 2400, def: 2000 })); // Garnecia Elefantis
byId.set(837, card(837, { atk: 1900 })); // Vorse Raider
byId.set(1051, card(1051, { atk: 1550 })); // Baron of the Fiend Sword
byId.set(1210, card(1210, { atk: 2500 })); // Dark Magician
byId.set(1504, card(1504, { type: 'Fiend', atk: 500, def: 2000 }));
byId.set(1517, card(1517, { attribute: 3, attributeName: ATTRIBUTE_NAMES[3], type: 'Aqua' }));
byId.set(1523, card(1523, { atk: 2100, def: 500 })); // Zombyra the Dark

export const CARDS: GeneratedCard[] = [...byId.values()].sort((a, b) => a.id - b.id);

const ALL_IDS = CARDS.map((c) => c.id);

// Every fixture id belongs to every pool so deck validation never rejects a
// card just because this catalog is synthetic.
export const POOL_YUGI: number[] = ALL_IDS;
export const POOL_KAIBA: number[] = ALL_IDS;
export const POOL_JOEY: number[] = ALL_IDS;

// No artwork ships with the fixture.
export const ART_BY_GAME: Record<GameKey, Record<number, string>> = {
  yugi: {},
  kaiba: {},
  joey: {},
};

export const PLAYER_DECKS: Record<GameKey, DeckData> = {
  yugi: { main: [...STARTER_IDS], fusion: [408, 612] },
  kaiba: { main: [...STARTER_IDS], fusion: [408, 612] },
  joey: { main: [...STARTER_IDS], fusion: [408, 612] },
};

export const CPU_DECKS: Record<GameKey, { name: string; main: number[]; fusion: number[] }[]> = {
  yugi: [{ name: 'Fixture Yugi', main: [...STARTER_IDS], fusion: [] }],
  kaiba: [{ name: 'Fixture Kaiba', main: [...STARTER_IDS], fusion: [] }],
  joey: [{ name: 'Fixture Joey', main: [...STARTER_IDS], fusion: [] }],
};
