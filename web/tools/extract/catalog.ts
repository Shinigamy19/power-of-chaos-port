// Power of Chaos — catalogo de cartas extraido de los bin# de cada juego.
//
// Fuentes dentro de Data.dat (todos little-endian):
//   card_id.bin      u16 por registro -> id de carta (define el numero de registros)
//   card_nameeng.bin 64 bytes por registro -> nombre en ingles (UTF-8, zero-padded)
//   card_namespa.bin 64 bytes por registro -> nombre en espanol (CP1252)
//   card_prop.bin    u32 por registro -> attribute@29..31, level@25..28, type@20..24,
//                    subtype@18..19, ATK@9..17, DEF@0..8 (ATK/DEF en unidades de 10)
//   card_pack.bin    u16 por registro -> tags de pertenencia (bit0 yugi, bit1 kaiba,
//                    bit2 joey)
//   card/list_card.txt -> mapeo POSICIONAL registro -> archivo de arte
//
// El formato de props sigue la documentacion de la comunidad (docs/props.txt
// de bitemydusto/YGO-PoC-Toolset y src/PoCTools/Card.cs).
import { Archive } from './archive.ts';

export const TAG_YUGI = 1;
export const TAG_KAIBA = 2;
export const TAG_JOEY = 4;

export const ATTRIBUTE_NAMES: Record<number, string> = {
  0: 'Divine',
  1: 'Light',
  2: 'Dark',
  3: 'Water',
  4: 'Fire',
  5: 'Earth',
  6: 'Wind',
};

export const TYPE_NAMES: Record<number, string> = {
  1: 'Dragon',
  2: 'Zombie',
  3: 'Fiend',
  4: 'Pyro',
  5: 'Sea-Serpent',
  6: 'Rock',
  7: 'Machine',
  8: 'Fish',
  9: 'Dinosaur',
  10: 'Insect',
  11: 'Beast',
  12: 'Beast-Warrior',
  13: 'Plant',
  14: 'Aqua',
  15: 'Warrior',
  16: 'Winged-Beast',
  17: 'Fairy',
  18: 'Spellcaster',
  19: 'Thunder',
  20: 'Reptile',
  21: 'Trap',
  22: 'Spell',
  24: 'Divine-Beast',
};

export const MONSTER_SUBTYPE_NAMES = ['Normal', 'Effect', 'Fusion', 'Ritual'];
export const SPELL_TRAP_TYPE_NAMES = [
  'Normal',
  'Counter',
  'Field',
  'Equip',
  'Continuous',
  'Quickplay',
  'Ritual',
];

export const UNKNOWN = 'Unknown';

export interface CardRecord {
  /** Indice del registro dentro de los bin#. */
  index: number;
  /** Id de carta (u16). */
  id: number;
  /** Nombre en ingles. */
  name: string;
  /** Nombre en espanol (idioma de las instalaciones). */
  nameEs: string;
  attribute: number;
  attributeName: string;
  level: number;
  typeCode: number;
  typeName: string;
  subtype: string;
  atk: number;
  def: number;
  isSpell: boolean;
  isTrap: boolean;
  /** Tags de pertenencia (bitfield de card_pack.bin). */
  pack: number;
  /** En que juegos se puede usar la carta (bit0 yugi, bit1 kaiba, bit2 joey). */
  gamesMask: number;
  /** Nombre del archivo de arte (card/<file>.bmp y mini/<file>.bmp). */
  art: string;
  /** Descripción en inglés (card_desceng.bin vía card_indxeng.bin). */
  description: string;
  /** Descripción en español (card_descspa.bin si el par existe). */
  descriptionEs: string;
}

const CP1252_HIGH = [
  0x20ac, 0x0081, 0x201a, 0x0192, 0x201e, 0x2026, 0x2020, 0x2021,
  0x02c6, 0x2030, 0x0160, 0x2039, 0x0152, 0x008d, 0x017d, 0x008f,
  0x0090, 0x2018, 0x2019, 0x201c, 0x201d, 0x2022, 0x2013, 0x2014,
  0x02dc, 0x2122, 0x0161, 0x203a, 0x0153, 0x009d, 0x017e, 0x0178,
];

/** Decodifica texto CP1252 (los .bin en espanol no son UTF-8). */
export function decodeCp1252(bytes: Uint8Array): string {
  let out = '';
  for (const byte of bytes) {
    if (byte >= 0x80 && byte <= 0x9f) {
      out += String.fromCharCode(CP1252_HIGH[byte - 0x80]);
    } else {
      out += String.fromCharCode(byte);
    }
  }
  return out;
}

function loadDescriptions(indexBlob: Uint8Array, descBlob: Uint8Array, count: number, source: string, cp1252 = false): string[] {
  if (indexBlob.length < count * 4) {
    throw new Error(`${source}: ${indexBlob.length} bytes too small for ${count} records`);
  }
  const descriptions: string[] = [];
  for (let i = 0; i < count; i++) {
    const offset = readU32(indexBlob, i * 4);
    if (offset >= descBlob.length) {
      throw new Error(`${source}: offset ${offset} beyond description blob (${descBlob.length} bytes) at card ${i}`);
    }
    let end = offset;
    while (end < descBlob.length && descBlob[end] !== 0) end++;
    const slice = descBlob.subarray(offset, end);
    descriptions.push(cp1252 ? decodeCp1252(slice) : new TextDecoder('utf-8').decode(slice));
  }
  return descriptions;
}

function readU16(bytes: Uint8Array, offset: number): number {
  return bytes[offset] | (bytes[offset + 1] << 8);
}

function readU32(bytes: Uint8Array, offset: number): number {
  return (
    bytes[offset] |
    (bytes[offset + 1] << 8) |
    (bytes[offset + 2] << 16) |
    (bytes[offset + 3] << 24)
  ) >>> 0;
}

function decodeFixedString(bytes: Uint8Array, offset: number, size: number, cp1252: boolean): string {
  const slice = bytes.subarray(offset, offset + size);
  let end = slice.length;
  for (let i = 0; i < slice.length; i++) {
    if (slice[i] === 0) {
      end = i;
      break;
    }
  }
  return cp1252 ? decodeCp1252(slice.subarray(0, end)) : new TextDecoder('utf-8').decode(slice.subarray(0, end));
}

/**
 * Parsea card/list_card.txt: el archivo de arte sigue a la linea de
 * comentario con el indice de registro (`//  0001:[1504]`).
 */
export function parseListCard(text: string): string[] {
  const art: string[] = [];
  let pending = false;
  for (const rawLine of text.split(/\r?\n/)) {
    const line = rawLine.trim();
    if (line === '') continue;
    if (line.startsWith('//')) {
      if (/^\/\/\s*\d+:\[/.test(line)) pending = true;
      continue;
    }
    if (pending) {
      art.push(line);
      pending = false;
    }
  }
  return art;
}

/** Mascara de juegos a partir de los tags de card_pack.bin (regla forward-only). */
export function gamesMaskFromTags(pack: number): number {
  if (pack & TAG_YUGI) return 0b111;
  if (pack & TAG_KAIBA) return 0b110;
  if (pack & TAG_JOEY) return 0b100;
  return 0;
}

function decodeProps(raw: number): {
  attribute: number;
  attributeName: string;
  level: number;
  typeCode: number;
  typeName: string;
  subtype: string;
  atk: number;
  def: number;
  isSpell: boolean;
  isTrap: boolean;
} {
  const typeCode = (raw >>> 20) & 0x1f;
  const typeName = TYPE_NAMES[typeCode] ?? UNKNOWN;
  const isSpell = typeCode === 22;
  const isTrap = typeCode === 21;

  if (isSpell || isTrap) {
    // En Spell/Trap los bits 17..19 guardan el sub-tipo (3 bits).
    const stCode = (raw >>> 17) & 0x07;
    return {
      attribute: -1,
      attributeName: isSpell ? 'Spell' : 'Trap',
      level: 0,
      typeCode,
      typeName,
      subtype: SPELL_TRAP_TYPE_NAMES[stCode] ?? UNKNOWN,
      atk: 0,
      def: 0,
      isSpell,
      isTrap,
    };
  }

  const attribute = (raw >>> 29) & 0x07;
  const subtypeCode = (raw >>> 18) & 0x03;
  return {
    attribute,
    attributeName: ATTRIBUTE_NAMES[attribute] ?? UNKNOWN,
    level: (raw >>> 25) & 0x0f,
    typeCode,
    typeName,
    subtype: MONSTER_SUBTYPE_NAMES[subtypeCode] ?? UNKNOWN,
    atk: ((raw >>> 9) & 0x1ff) * 10,
    def: (raw & 0x1ff) * 10,
    isSpell,
    isTrap,
  };
}

/** Carga el catalogo completo de un juego desde su Data.dat. */
export function loadCatalog(archive: Archive): CardRecord[] {
  const idBlob = archive.read('bin#\\card_id.bin');
  const count = idBlob.length / 2;
  const nameBlob = archive.read('bin#\\card_nameeng.bin');
  const nameSpaBlob = archive.has('bin#\\card_namespa.bin')
    ? archive.read('bin#\\card_namespa.bin')
    : nameBlob;
  const propBlob = archive.read('bin#\\card_prop.bin');
  const packBlob = archive.read('bin#\\card_pack.bin');
  const listText = new TextDecoder('latin1').decode(archive.read('card\\list_card.txt'));
  const artFiles = parseListCard(listText);

  if (artFiles.length !== count) {
    throw new Error(`list_card.txt mapea ${artFiles.length} registros pero card_id.bin tiene ${count}`);
  }

  const indexBlob = archive.read('bin#\\card_indxeng.bin');
  const descBlob = archive.read('bin#\\card_desceng.bin');
  const descriptions = loadDescriptions(indexBlob, descBlob, count, 'card_indxeng.bin');
  const descriptionsEs = archive.has('bin#\\card_indxspa.bin') && archive.has('bin#\\card_descspa.bin')
    ? loadDescriptions(archive.read('bin#\\card_indxspa.bin'), archive.read('bin#\\card_descspa.bin'), count, 'card_indxspa.bin', true)
    : descriptions.map(() => '');

  const cards: CardRecord[] = [];
  for (let i = 0; i < count; i++) {
    const props = decodeProps(readU32(propBlob, i * 4));
    const pack = readU16(packBlob, i * 2);
    cards.push({
      index: i,
      id: readU16(idBlob, i * 2),
      name: decodeFixedString(nameBlob, i * 64, 64, false),
      nameEs: decodeFixedString(nameSpaBlob, i * 64, 64, true),
      attribute: props.attribute,
      attributeName: props.attributeName,
      level: props.level,
      typeCode: props.typeCode,
      typeName: props.typeName,
      subtype: props.subtype,
      atk: props.atk,
      def: props.def,
      isSpell: props.isSpell,
      isTrap: props.isTrap,
      pack,
      gamesMask: gamesMaskFromTags(pack),
      art: artFiles[i],
      description: descriptions[i] ?? '',
      descriptionEs: descriptionsEs[i] ?? '',
    });
  }
  return cards;
}
