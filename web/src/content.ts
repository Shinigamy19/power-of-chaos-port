// Power of Chaos — paquete de contenido real extraído de los Data.dat instalados.
// Reemplaza el CARD_MASTER artesanal con el catálogo generado (1115 registros,
// nombres ES/EN, stats de card_prop.bin, arte por list_card.txt, mazos reales).
import { Game } from './catalog.js';
import {
  DeckStore, DeckModel, DeckValidator, DeckBytes, browserStorage,
  type LoadResult,
} from './deck.js';
import {
  CARDS,
  ART_BY_GAME,
  PLAYER_DECKS,
  CPU_DECKS,
  POOL_YUGI,
  POOL_KAIBA,
  POOL_JOEY,
  type GameKey,
  type GeneratedCard,
} from './generated/content.js';

export interface CardDef {
  id: number;
  name: string;
  atk: number;
  def: number;
  level: number;
  attribute: number;   // 0=Divine,1=Light,2=Dark,3=Water,4=Fire,5=Earth,6=Wind
  typeCode: number;    // 0x15=Trap, 0x16=Spell, else monster race
  subType: number;     // 0=Normal,1=Effect,2=Fusion,3=Ritual
  description: string;
  descriptionEn: string;
}

export function gameKey(game: Game): GameKey {
  switch (game) {
    case Game.Yugi: return 'yugi';
    case Game.Kaiba: return 'kaiba';
    case Game.Joey: return 'joey';
  }
}

const TYPE_CODES: Record<string, number> = {
  Dragon: 1, Zombie: 2, Fiend: 3, Pyro: 4, 'Sea-Serpent': 5, Rock: 6, Machine: 7,
  Fish: 8, Dinosaur: 9, Insect: 10, Beast: 11, 'Beast-Warrior': 12, Plant: 13,
  Aqua: 14, Warrior: 15, 'Winged-Beast': 16, Fairy: 17, Spellcaster: 18, Thunder: 19,
  Reptile: 20, Trap: 0x15, Spell: 0x16, 'Divine-Beast': 24,
};

const SUBTYPE_CODES: Record<string, number> = { Normal: 0, Effect: 1, Fusion: 2, Ritual: 3 };

const BY_ID = new Map<number, GeneratedCard>();
for (const card of CARDS) {
  if (!BY_ID.has(card.id)) BY_ID.set(card.id, card);
}

export function lookupCard(id: number): GeneratedCard | null {
  return BY_ID.get(id) ?? null;
}

// Obtiene la definición de una carta por su ID (compatibilidad con API anterior).
export function getCardDef(id: number): CardDef | null {
  const card = lookupCard(id);
  if (!card) return null;
  return {
    id: card.id,
    name: card.name.trim() || card.nameEn,
    atk: card.atk,
    def: card.def,
    level: card.level,
    attribute: card.attribute,
    typeCode: TYPE_CODES[card.type] ?? 0,
    subType: SUBTYPE_CODES[card.subtype] ?? 0,
    description: card.description,
    descriptionEn: card.descriptionEn,
  };
}

// Descripción legible (español, fallback inglés).
export function getCardDescription(id: number): string {
  const card = lookupCard(id);
  if (!card) return '';
  return card.description || card.descriptionEn;
}

// Catálogo completo para el constructor y la lista (1115 registros).
export function allCards(): GeneratedCard[] {
  return CARDS;
}

// Nombre legible (español, sin el padding final del binario).
export function getCardName(id: number): string {
  const card = lookupCard(id);
  if (!card) return `Carta ${id}`;
  return card.name.trim() || card.nameEn || `Carta ${id}`;
}

// Archivo de arte (sin extensión) por juego y carta.
export function getCardArt(game: Game, id: number): string | null {
  return ART_BY_GAME[gameKey(game)][id] ?? null;
}

// Arte con fallback entre packs: el Deck.ydc real de Kaiba incluye cartas
// del pool de Joey (722, 531) cuyo arte solo viene en el pack Joey.
export function getCardArtAsset(game: Game, id: number): { game: Game; art: string } | null {
  const order: Game[] = [game, Game.Yugi, Game.Kaiba, Game.Joey];
  for (const g of order) {
    const art = ART_BY_GAME[gameKey(g)][id];
    if (art) return { game: g, art };
  }
  return null;
}

// URL base de assets del juego (relativa a index.html).
export function assetBase(game: Game): string {
  return `assets/${gameKey(game)}`;
}

// Obtiene el mazo inicial real de un juego (Deck.ydc del instalador).
// Respeta el mazo guardado en el constructor (localStorage).
export function getDeck(game: Game): { main: number[]; fusion: number[] } {
  // Plan exacto S4: guardado válido → ids+fusionIds; si no, starter con notice visible.
  const starter = starterDeck(game);
  const result = new DeckStore(browserStorage()).load(gameKey(game));
  const plan = DeckValidator.plan(result, gameKey(game), poolMaskById(), gameBit(game));
  lastDeckNotice = plan.notice;
  if (plan.kind === 'useIds') return { main: [...plan.ids], fusion: [...plan.fusionIds] };
  return starter;
}

// --- Integración exacta S4 (DeckStore/Validator/Presenter) -------------------

export function gameBit(game: Game): number {
  switch (game) {
    case Game.Yugi: return 0b001;
    case Game.Kaiba: return 0b010;
    case Game.Joey: return 0b100;
  }
}

export function poolMaskById(): Map<number, number> {
  const masks = new Map<number, number>();
  for (const id of POOL_YUGI) masks.set(id, (masks.get(id) ?? 0) | 0b001);
  for (const id of POOL_KAIBA) masks.set(id, (masks.get(id) ?? 0) | 0b010);
  for (const id of POOL_JOEY) masks.set(id, (masks.get(id) ?? 0) | 0b100);
  return masks;
}

export function poolIdsForGame(game: Game): number[] {
  switch (game) {
    case Game.Yugi: return POOL_YUGI;
    case Game.Kaiba: return POOL_KAIBA;
    case Game.Joey: return POOL_JOEY;
  }
}

export interface EditorMaps {
  poolIds: number[];
  names: Map<number, string>;
  typeById: Map<number, string>;
  subTypeById: Map<number, string>;
  atkById: Map<number, number>;
  defById: Map<number, number>;
  levelById: Map<number, number>;
  attrById: Map<number, string>;
  descById: Map<number, string>;
}

export function editorMaps(game: Game): EditorMaps {
  void game;
  const names = new Map<number, string>();
  const typeById = new Map<number, string>();
  const subTypeById = new Map<number, string>();
  const atkById = new Map<number, number>();
  const defById = new Map<number, number>();
  const levelById = new Map<number, number>();
  const attrById = new Map<number, string>();
  const descById = new Map<number, string>();
  for (const c of CARDS) {
    names.set(c.id, getCardName(c.id));
    typeById.set(c.id, c.type);
    subTypeById.set(c.id, c.subtype);
    atkById.set(c.id, c.atk);
    defById.set(c.id, c.def);
    levelById.set(c.id, c.level);
    attrById.set(c.id, c.attribute < 0 ? '' : c.attributeName);
    descById.set(c.id, getCardDescription(c.id));
  }
  return { poolIds: CARDS.map((c) => c.id), names, typeById, subTypeById, atkById, defById, levelById, attrById, descById };
}

export function starterDeck(game: Game): { main: number[]; fusion: number[]; side: number[] } {
  const base = PLAYER_DECKS[gameKey(game)];
  return { main: [...base.main], fusion: [...base.fusion], side: [] };
}

export interface WorkingDeck {
  result: LoadResult;
  loadedDeck: DeckModel | null;
  deckCounts: Map<number, number>;
  fusionCounts: Map<number, number>;
  sideCounts: Map<number, number>;
}

function countIds(ids: number[]): Map<number, number> {
  const m = new Map<number, number>();
  for (const id of ids) m.set(id, (m.get(id) ?? 0) + 1);
  return m;
}

export function loadWorkingDeck(game: Game): WorkingDeck {
  const key = gameKey(game);
  const store = new DeckStore(browserStorage());
  const result = store.load(key);
  if (result.kind === 'loaded') {
    return {
      result,
      loadedDeck: result.deck,
      deckCounts: countIds(result.deck.cards),
      fusionCounts: countIds(result.deck.fusion),
      sideCounts: countIds(result.deck.side),
    };
  }
  if (result.kind === 'corrupt') {
    return { result, loadedDeck: null, deckCounts: new Map(), fusionCounts: new Map(), sideCounts: new Map() };
  }
  const starter = starterDeck(game);
  const deckCounts = countIds(starter.main);
  const fusionCounts = countIds(starter.fusion);
  const sideCounts = new Map<number, number>();
  topUpCollection(deckCounts, fusionCounts, sideCounts);
  return { result, loadedDeck: null, deckCounts, fusionCounts, sideCounts };
}

export function loadCollectionMap(): Map<number, number> {
  const raw = loadCollection();
  const map = new Map<number, number>();
  for (const [k, v] of Object.entries(raw)) {
    const id = Number(k);
    if (Number.isFinite(id) && typeof v === 'number' && v > 0) map.set(id, v);
  }
  return map;
}

export function saveCollectionMap(map: Map<number, number>): void {
  const obj: Record<number, number> = {};
  for (const [id, n] of [...map.entries()].sort((a, b) => a[0] - b[0])) {
    if (n > 0) obj[id] = n;
  }
  storageSet(COLLECTION_KEY, JSON.stringify(obj));
}

export function topUpCollection(deckCounts: Map<number, number>, fusionCounts: Map<number, number>, sideCounts: Map<number, number>): boolean {
  const owned = loadCollectionMap();
  const wanted = new Map<number, number>();
  for (const m of [deckCounts, fusionCounts, sideCounts]) {
    for (const [id, n] of m) wanted.set(id, Math.max(wanted.get(id) ?? 0, n));
  }
  if (wanted.size === 0) return false;
  let changed = false;
  for (const [id, want] of wanted) {
    const have = owned.get(id) ?? 0;
    if (have < want) { owned.set(id, want); changed = true; }
  }
  if (changed) saveCollectionMap(owned);
  return changed;
}

export function saveWorkingDeck(game: Game, cards: number[], fusion: number[], side: number[]): { saved: boolean; errors: string[] } {
  const key = gameKey(game);
  const masks = poolMaskById();
  const { subTypeById } = editorMaps(game);
  const main = DeckValidator.validate(cards, masks, gameBit(game));
  const fus = DeckValidator.validateFusion(fusion, subTypeById, masks, gameBit(game));
  const sid = DeckValidator.validateSide(side, masks, gameBit(game));
  if (main.ok && fus.ok && sid.ok) {
    new DeckStore(browserStorage()).saveGame(key, cards, fusion, side);
    return { saved: true, errors: [] };
  }
  const errors = [main, fus, sid].filter((r) => !r.ok).flatMap((r) => r.errors);
  return { saved: false, errors };
}

export function decodeImportedDeck(bytes: Uint8Array): { main: number[]; fusion: number[] } | null {
  const decoded = DeckBytes.decode(bytes);
  if (!decoded) return null;
  return decoded;
}

export function encodeExportDeck(main: number[], fusion: number[]): Uint8Array {
  return DeckBytes.encode(main, fusion);
}

let lastDeckNotice: string | null = null;
export function getLastDeckNotice(): string | null { return lastDeckNotice; }

export function deckPlanNotice(game: Game): string | null {
  const key = gameKey(game);
  const store = new DeckStore(browserStorage());
  const result = store.load(key);
  const plan = DeckValidator.plan(result, key, poolMaskById(), gameBit(game));
  lastDeckNotice = plan.notice;
  return plan.notice;
}

// --- Persistencia local (solo navegador) ---------------------------------

export interface GameOptions {
  level: number;   // 1..9
  fullDeck: boolean;
}

function storageGet(key: string): string | null {
  if (typeof localStorage === 'undefined') return null;
  try { return localStorage.getItem(key); } catch { return null; }
}

function storageSet(key: string, value: string): void {
  if (typeof localStorage === 'undefined') return;
  try { localStorage.setItem(key, value); } catch { /* sin persistencia */ }
}

const OPTIONS_KEY = 'poc_options';
const DECK_KEY = 'poc_deck_';
const COLLECTION_KEY = 'poc_collection';
// OpponentChooser: progreso por juego (último resultado, racha, stage de Joey).
const OPPONENT_PROGRESS_KEY = 'poc_opponent_progress';

export interface OpponentProgress { last: number; streak: number; stage: number }

export function loadOpponentProgress(): Record<string, OpponentProgress> {
  const raw = storageGet(OPPONENT_PROGRESS_KEY);
  if (!raw) return {};
  try { return JSON.parse(raw) as Record<string, OpponentProgress>; } catch { return {}; }
}

export function saveOpponentProgress(progress: Record<string, OpponentProgress>): void {
  storageSet(OPPONENT_PROGRESS_KEY, JSON.stringify(progress));
}

export function loadOptions(): Record<GameKey, GameOptions> {
  const fallback: Record<GameKey, GameOptions> = {
    yugi: { level: 5, fullDeck: false },
    kaiba: { level: 5, fullDeck: false },
    joey: { level: 5, fullDeck: false },
  };
  const raw = storageGet(OPTIONS_KEY);
  if (!raw) return fallback;
  try {
    const parsed = JSON.parse(raw) as Partial<Record<GameKey, Partial<GameOptions>>>;
    for (const key of ['yugi', 'kaiba', 'joey'] as GameKey[]) {
      const entry = parsed[key];
      if (entry) {
        fallback[key] = {
          level: Math.max(1, Math.min(9, Math.round(entry.level ?? 5))),
          fullDeck: entry.fullDeck === true,
        };
      }
    }
  } catch { /* fallback */ }
  return fallback;
}

export function saveOptions(options: Record<GameKey, GameOptions>): void {
  storageSet(OPTIONS_KEY, JSON.stringify(options));
}

export function loadSavedDeck(game: Game): { main: number[]; fusion: number[] } {
  // Compatibilidad: devuelve el mazo guardado (formato2) o el starter.
  // El constructor exacto usa loadWorkingDeck + saveWorkingDeck.
  const working = loadWorkingDeck(game);
  if (working.result.kind === 'loaded' && working.loadedDeck) {
    return { main: [...working.loadedDeck.cards], fusion: [...working.loadedDeck.fusion] };
  }
  return starterDeck(game);
}

export function saveDeck(game: Game, deck: { main: number[]; fusion: number[] }): void {
  const { saved } = saveWorkingDeck(game, deck.main, deck.fusion, []);
  if (!saved) {
    //Compatibilidad sin diálogo: unidad mínima de duelo.
    // El constructor exacto (ATRÁS silencioso) nunca fuerza la escritura.
    return;
  }
}

export function loadCollection(): Record<number, number> {
  const raw = storageGet(COLLECTION_KEY);
  if (!raw) return {};
  try { return JSON.parse(raw) as Record<number, number>; } catch { return {}; }
}

export function addToCollection(id: number): Record<number, number> {
  const collection = loadCollection();
  collection[id] = (collection[id] ?? 0) + 1;
  storageSet(COLLECTION_KEY, JSON.stringify(collection));
  return collection;
}

// Mazos CPU reales del juego (y/file, k/file, j/file).
export function getCpuDecks(game: Game): { name: string; main: number[]; fusion: number[] }[] {
  return CPU_DECKS[gameKey(game)];
}

// Obtiene el pool de recompensas de un juego.
export function getRewardPool(game: Game): number[] {
  switch (game) {
    case Game.Yugi: return POOL_YUGI;
    case Game.Kaiba: return POOL_KAIBA;
    case Game.Joey: return POOL_JOEY;
  }
}
