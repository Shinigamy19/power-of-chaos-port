// Power of Chaos — construcción de decks, paridad mecánica exacta con el port Android.
// Port TS puro de com.reaprojects.poc.deck.{DeckModel,DeckStore,DeckValidator,DeckBytes}
// + ui.DeckEditorPresenter. Sin DOM. Superficie disjunta de power-of-chaos-android/.

// ---------- DeckModel (DeckModel.kt) ----------

export const DECK_FORMAT = 2;
export const DECK_FORMAT_LEGACY = 1;

export class DeckModelError extends Error {}

export class DeckModel {
  constructor(
    readonly format: number,
    readonly game: string,
    readonly cards: number[],
    readonly fusion: number[] = [],
    readonly side: number[] = [],
  ) {}

  encode(): string {
    const ids = (v: number[]): string => v.join(',');
    let s = `{"format":${this.format},"game":"${this.game}","cards":[${ids(this.cards)}]`;
    if (this.format >= DECK_FORMAT) {
      s += `,"fusion":[${ids(this.fusion)}]`;
      s += `,"side":[${ids(this.side)}]`;
    }
    s += '}';
    return s;
  }

  static parse(text: string): DeckModel {
    let obj: unknown;
    try { obj = JSON.parse(text); } catch { throw new DeckModelError('deck: invalid JSON'); }
    if (obj === null || typeof obj !== 'object' || Array.isArray(obj)) {
      throw new DeckModelError('deck: root is not an object');
    }
    const o = obj as Record<string, unknown>;
    if ('format' in o) {
      const format = o['format'];
      if (typeof format !== 'number' || !Number.isFinite(format)) throw new DeckModelError("deck: missing numeric 'format'");
      const f = Math.trunc(format);
      if (f !== DECK_FORMAT && f !== DECK_FORMAT_LEGACY) throw new DeckModelError(`deck: unknown format ${f}`);
      const game = o['game'];
      if (typeof game !== 'string') throw new DeckModelError("deck: missing string 'game'");
      const cards = DeckModel.readIds(o, 'cards', true);
      const fusion = DeckModel.readIds(o, 'fusion', false);
      const side = DeckModel.readIds(o, 'side', false);
      return new DeckModel(f, game as string, cards, fusion, side);
    }
    // Legacy web shape { main: number[], fusion: number[] }.
    if ('main' in o) {
      const main = o['main'];
      if (!Array.isArray(main)) throw new DeckModelError("deck: missing 'cards' array");
      const cards = main.map((v) => {
        if (typeof v !== 'number' || !Number.isFinite(v)) throw new DeckModelError("deck: non-numeric card id in 'cards'");
        const id = Math.trunc(v);
        if (id < 0 || id > 0xffff) throw new DeckModelError(`deck: card id out of u16 range: ${id}`);
        return id;
      });
      const fusionRaw = o['fusion'];
      const fusion = Array.isArray(fusionRaw)
        ? fusionRaw.map((v) => {
            const id = typeof v === 'number' ? Math.trunc(v) : NaN;
            if (!Number.isFinite(id) || id < 0 || id > 0xffff) throw new DeckModelError(`deck: card id out of u16 range: ${String(v)}`);
            return id;
          })
        : [];
      return new DeckModel(DECK_FORMAT, 'yugi', cards, fusion, []);
    }
    throw new DeckModelError("deck: missing numeric 'format'");
  }

  private static readIds(o: Record<string, unknown>, key: string, required: boolean): number[] {
    const raw = o[key];
    if (raw !== undefined && raw !== null) {
      if (!Array.isArray(raw)) throw new DeckModelError(`deck: '${key}' is not an array`);
      return raw.map((value) => {
        if (typeof value !== 'number' || !Number.isFinite(value)) throw new DeckModelError(`deck: non-numeric card id in '${key}'`);
        const id = Math.trunc(value);
        if (id < 0 || id > 0xffff) throw new DeckModelError(`deck: card id out of u16 range: ${id}`);
        return id;
      });
    }
    if (required) throw new DeckModelError(`deck: missing '${key}' array`);
    return [];
  }
}

// ---------- DeckStore (DeckModel.kt) ----------

export interface StorageLike {
  getItem(k: string): string | null;
  setItem(k: string, v: string): void;
}

export class MemoryStorage implements StorageLike {
  private data = new Map<string, string>();
  getItem(k: string): string | null { return this.data.get(k) ?? null; }
  setItem(k: string, v: string): void { this.data.set(k, v); }
}

export function browserStorage(): StorageLike | null {
  if (typeof localStorage === 'undefined') return null;
  return {
    getItem: (k: string) => { try { return localStorage.getItem(k); } catch { return null; } },
    setItem: (k: string, v: string) => { try { localStorage.setItem(k, v); } catch { /* ignore */ } },
  };
}

export class DeckStore {
  constructor(private readonly storage: StorageLike | null) {}

  fileFor(game: string): string { return `poc_deck_${game}`; }

  load(game: string): LoadResult {
    const raw = this.storage?.getItem(this.fileFor(game)) ?? null;
    if (raw === null) return { kind: 'missing' };
    try { return { kind: 'loaded', deck: DeckModel.parse(raw) }; }
    catch { return { kind: 'corrupt' }; }
  }

  save(deck: DeckModel): void { this.storage?.setItem(this.fileFor(deck.game), deck.encode()); }

  saveGame(game: string, cards: number[], fusion: number[] = [], side: number[] = []): void {
    this.save(new DeckModel(DECK_FORMAT, game, cards, fusion, side));
  }
}

export type LoadResult =
  | { kind: 'missing' }
  | { kind: 'corrupt' }
  | { kind: 'loaded'; deck: DeckModel };

// ---------- DeckValidator (DeckValidator.kt) ----------

export interface ValidationResult {
  ok: boolean;
  errors: string[];
  message: string;
}

const VALID: ValidationResult = { ok: true, errors: [], message: '' };

function countById(cards: number[]): Map<number, number> {
  const m = new Map<number, number>();
  for (const id of cards) m.set(id, (m.get(id) ?? 0) + 1);
  return m;
}

function sortedKeys(m: Map<number, number>): number[] {
  return [...m.keys()].sort((a, b) => a - b);
}

function illegalSorted(ids: number[], masks: Map<number, number>, gameBit: number): number[] {
  return [...new Set(ids)].filter((id) => {
    const mask = masks.get(id);
    return mask === undefined || (mask & gameBit) === 0;
  }).sort((a, b) => a - b);
}

import { maxCopies } from './card-limits.js';

export const MIN_CARDS = 40;
export const MAX_CARDS = 60;
export const MAX_COPIES = 3; // general cap; per-card limits come from the EXE table (card-limits.ts)
export const MAX_SIDE_CARDS = 15;
export const FUSION_SUB_TYPE = 'Fusion';

export type PlayerDeckPlan =
  | { kind: 'useIds'; ids: number[]; fusionIds: number[]; notice: null }
  | { kind: 'useRandom'; notice: string | null };

export class DeckValidator {
  static validate(cards: number[], poolMaskById: Map<number, number>, gameBit: number): ValidationResult {
    const errors: string[] = [];
    if (cards.length < MIN_CARDS || cards.length > MAX_CARDS) {
      errors.push(`El mazo tiene ${cards.length} cartas; se requieren entre ${MIN_CARDS} y ${MAX_CARDS}.`);
    }
    const counts = countById(cards);
    for (const id of sortedKeys(counts)) {
      const copies = counts.get(id)!;
      const limit = maxCopies(id, MAX_COPIES);
      if (copies > limit) errors.push(`La carta #${id} tiene ${copies} copias (máximo ${limit}).`);
    }
    const illegal = illegalSorted(cards, poolMaskById, gameBit);
    if (illegal.length > 0) {
      errors.push(`Fuera del pool de este juego (compatibilidad solo hacia adelante): #${illegal.join(', #')}.`);
    }
    return errors.length === 0 ? { ...VALID } : { ok: false, errors, message: errors.join(' ') };
  }

  static validateFusion(fusion: number[], subTypeById: Map<number, string>, poolMaskById: Map<number, number>, gameBit: number): ValidationResult {
    if (fusion.length === 0) return { ...VALID };
    const errors: string[] = [];
    const counts = countById(fusion);
    for (const id of sortedKeys(counts)) {
      const copies = counts.get(id)!;
      const limit = maxCopies(id, MAX_COPIES);
      if (copies > limit) errors.push(`La carta de fusión #${id} tiene ${copies} copias (máximo ${limit}).`);
    }
    const notFusion = [...new Set(fusion)].filter((id) => subTypeById.get(id) !== FUSION_SUB_TYPE).sort((a, b) => a - b);
    if (notFusion.length > 0) {
      errors.push(`Solo Monstruos de Fusión van en el mazo de fusión: #${notFusion.join(', #')}.`);
    }
    const illegal = illegalSorted(fusion, poolMaskById, gameBit);
    if (illegal.length > 0) {
      errors.push(`Fuera del pool de este juego (mazo de fusión): #${illegal.join(', #')}.`);
    }
    return errors.length === 0 ? { ...VALID } : { ok: false, errors, message: errors.join(' ') };
  }

  static validateSide(side: number[], poolMaskById: Map<number, number>, gameBit: number): ValidationResult {
    if (side.length === 0) return { ...VALID };
    const errors: string[] = [];
    if (side.length > MAX_SIDE_CARDS) errors.push(`El mazo lateral tiene ${side.length} cartas; máximo ${MAX_SIDE_CARDS}.`);
    const counts = countById(side);
    for (const id of sortedKeys(counts)) {
      const copies = counts.get(id)!;
      const limit = maxCopies(id, MAX_COPIES);
      if (copies > limit) errors.push(`La carta #${id} tiene ${copies} copias en el mazo lateral (máximo ${limit}).`);
    }
    const illegal = illegalSorted(side, poolMaskById, gameBit);
    if (illegal.length > 0) {
      errors.push(`Fuera del pool de este juego (mazo lateral): #${illegal.join(', #')}.`);
    }
    return errors.length === 0 ? { ...VALID } : { ok: false, errors, message: errors.join(' ') };
  }

  static deckStatusText(result: LoadResult, loadingGame: string, poolMaskById: Map<number, number>, gameBit: number): string {
    if (result.kind === 'missing') return 'Sin mazo (se usará el predeterminado del juego)';
    if (result.kind === 'corrupt') return 'Mazo inválido: archivo dañado o formato desconocido';
    const { deck } = result;
    const validation = this.validate(deck.cards, poolMaskById, gameBit);
    const fusionSuffix = deck.fusion.length === 0 ? '' : ` · fusion: ${deck.fusion.length}`;
    if (validation.ok) return `Mazo: ${deck.cards.length} cartas ✓${fusionSuffix}`;
    if (deck.game !== loadingGame) return `Mazo inválido (guardado para ${deck.game}): ${validation.message}`;
    return `Mazo inválido: ${validation.message}`;
  }

  static plan(result: LoadResult, loadingGame: string, poolMaskById: Map<number, number>, gameBit: number): PlayerDeckPlan {
    if (result.kind === 'missing') return { kind: 'useRandom', notice: null };
    if (result.kind === 'corrupt') return { kind: 'useRandom', notice: this.deckStatusText(result, loadingGame, poolMaskById, gameBit) };
    const validation = this.validate(result.deck.cards, poolMaskById, gameBit);
    if (validation.ok) return { kind: 'useIds', ids: [...result.deck.cards], fusionIds: [...result.deck.fusion], notice: null };
    return { kind: 'useRandom', notice: this.deckStatusText(result, loadingGame, poolMaskById, gameBit) };
  }
}

// ---------- DeckBytes (DeckBytes.kt) ----------

export class DeckBytes {
  static encode(mainIds: number[], fusionIds: number[]): Uint8Array {
    const out: number[] = [1, 0, 0, 0, 0, 0, 0, 0];
    const pushBlock = (ids: number[]) => {
      out.push(ids.length & 0xff, (ids.length >> 8) & 0xff);
      for (const id of ids) out.push(id & 0xff, (id >> 8) & 0xff);
    };
    pushBlock(mainIds);
    pushBlock(fusionIds);
    pushBlock([]);
    return new Uint8Array(out);
  }

  static decode(raw: Uint8Array): { main: number[]; fusion: number[] } | null {
    // El .ydc real (version 1 + header 7B) es exactamente el formato encode.
    if (raw.length < 10) return null;
    const view = new DataView(raw.buffer, raw.byteOffset, raw.byteLength);
    if (view.getUint8(0) !== 1) return null;
    const readBlock = (at: number): { ids: number[]; next: number } | null => {
      if (at + 2 > raw.length) return null;
      const count = view.getUint16(at, true);
      if (raw.length < at + 2 + 2 * count) return null;
      const ids: number[] = [];
      for (let i = 0; i < count; i++) ids.push(view.getUint16(at + 2 + 2 * i, true));
      return { ids, next: at + 2 + 2 * count };
    };
    let at = 8;
    const main = readBlock(at); if (!main) return null;
    at = main.next;
    const fusion = readBlock(at); if (!fusion) return null;
    // El tercer bloque (side/extra) se ignora como en Android (side vacío al importar).
    return { main: main.ids, fusion: fusion.ids };
  }
}

// ---------- DeckEditorPresenter (DeckEditorPresenter.kt) ----------

export type DeckSection = 'MONSTER' | 'SPELL' | 'TRAP' | 'FUSION' | 'SIDE';
export type DeckCategory = 'TODAS' | 'NORMAL' | 'EFECTO' | 'FUSION' | 'MAGIA' | 'TRAMPA' | 'RITUAL';
export type PoolSort = 'NONE' | 'ATK' | 'DEF' | 'LEVEL' | 'NAME' | 'ATTRIBUTE' | 'TYPE';

export interface DeckEditorRow { id: number; name: string; owned: number; inDeck: number; enabled: boolean; }
export interface DeckCountRow { id: number; name: string; count: number; }
export interface DetailInfo { id: number; name: string; typeLabel: string; description: string; atk: number; def: number; level: number; }
export interface DetailRow { id: number; name: string; atk: number; def: number; count: number; iconX: number; }

export type AddResult =
  | { kind: 'added'; deckCounts: Map<number, number> }
  | { kind: 'rejected'; message: string };

const SPANISH_TYPE: Record<string, string> = {
  Warrior: 'Guerrero', Spellcaster: 'Lanzador de Conjuros', Dragon: 'Dragón', Machine: 'Máquina',
  Fiend: 'Demonio', Insect: 'Insecto', Beast: 'Bestia', 'Beast-Warrior': 'Bestia-Guerrero',
  'Winged-Beast': 'Bestia Alada', Zombie: 'Zombi', Fish: 'Pez', Fairy: 'Hada', Plant: 'Planta',
  Dinosaur: 'Dinosaurio', Rock: 'Roca', Aqua: 'Acuático', Pyro: 'Piro',
  'Sea-Serpent': 'Serpiente Marina', Thunder: 'Trueno', Reptile: 'Reptil',
  Spell: 'Magia', Trap: 'Trampa',
};
const SPANISH_SUBTYPE: Record<string, string> = { Effect: 'Efecto', Fusion: 'Fusión', Normal: 'Normal' };

export class DeckEditorPresenter {
  static rows(poolIds: number[], names: Map<number, string>, owned: Map<number, number>, deckCounts: Map<number, number>, query = '', ownedOnly = false): DeckEditorRow[] {
    const needle = query.trim();
    const out: DeckEditorRow[] = [];
    for (const id of poolIds) {
      const ownedCopies = owned.get(id) ?? 0;
      if (ownedOnly && ownedCopies === 0) continue;
      const name = names.get(id) ?? `Carta #${id}`;
      if (needle && !name.toLowerCase().includes(needle.toLowerCase())) continue;
      out.push({ id, name: names.get(id) ?? `Carta #${id}`, owned: ownedCopies, inDeck: deckCounts.get(id) ?? 0, enabled: ownedCopies > 0 });
    }
    return out;
  }

  static add(deckCounts: Map<number, number>, owned: Map<number, number>, id: number): AddResult {
    const current = deckCounts.get(id) ?? 0;
    const ownedCopies = owned.get(id) ?? 0;
    if (ownedCopies === 0) return { kind: 'rejected', message: 'No posees esta carta.' };
    const limit = maxCopies(id, MAX_COPIES);
    if (current >= limit) return { kind: 'rejected', message: `Máximo ${limit} copias de cada carta en el mazo.` };
    if (current >= ownedCopies) return { kind: 'rejected', message: `Solo posees ${ownedCopies} copia(s) de esta carta.` };
    const next = new Map(deckCounts);
    next.set(id, current + 1);
    return { kind: 'added', deckCounts: next };
  }

  static remove(deckCounts: Map<number, number>, id: number): Map<number, number> {
    const current = deckCounts.get(id);
    if (current === undefined) return deckCounts;
    const next = new Map(deckCounts);
    if (current <= 1) next.delete(id);
    else next.set(id, current - 1);
    return next;
  }

  static deckRows(names: Map<number, string>, deckCounts: Map<number, number>): DeckCountRow[] {
    return [...deckCounts.entries()].map(([id, count]) => ({ id, name: names.get(id) ?? `Carta #${id}`, count }));
  }

  static sectionOf(typeCode: string | null | undefined, subType: string | null | undefined = null): DeckSection {
    if ((subType ?? '').toLowerCase() === FUSION_SUB_TYPE.toLowerCase()) return 'FUSION';
    if ((typeCode ?? '').toLowerCase() === 'spell') return 'SPELL';
    if ((typeCode ?? '').toLowerCase() === 'trap') return 'TRAP';
    return 'MONSTER';
  }

  static categoryOf(typeCode: string | null | undefined, subType: string | null | undefined = null): DeckCategory {
    const sub = (subType ?? '').toLowerCase();
    const type = (typeCode ?? '').toLowerCase();
    if (sub === FUSION_SUB_TYPE.toLowerCase()) return 'FUSION';
    if (sub === 'ritual') return 'RITUAL';
    if (type === 'spell') return 'MAGIA';
    if (type === 'trap') return 'TRAMPA';
    if (sub === 'effect') return 'EFECTO';
    return 'NORMAL';
  }

  static categoryRows(category: DeckCategory, poolIds: number[], typeById: Map<number, string>, names: Map<number, string>, owned: Map<number, number>, deckCounts: Map<number, number>, query = '', ownedOnly = false, subTypeById: Map<number, string> = new Map()): DeckEditorRow[] {
    const base = this.rows(poolIds, names, owned, deckCounts, query, ownedOnly);
    if (category === 'TODAS') return base;
    return base.filter((r) => this.categoryOf(typeById.get(r.id), subTypeById.get(r.id)) === category);
  }

  static categoryCounts(deckCounts: Map<number, number>, typeById: Map<number, string>, subTypeById: Map<number, string> = new Map()): Map<DeckCategory, number> {
    const counts = new Map<DeckCategory, number>();
    const keys: DeckCategory[] = ['TODAS', 'NORMAL', 'EFECTO', 'FUSION', 'MAGIA', 'TRAMPA', 'RITUAL'];
    for (const k of keys) counts.set(k, 0);
    for (const [id, count] of deckCounts) {
      const category = this.categoryOf(typeById.get(id), subTypeById.get(id));
      counts.set(category, (counts.get(category) ?? 0) + count);
      counts.set('TODAS', (counts.get('TODAS') ?? 0) + count);
    }
    return counts;
  }

  static sectionedDeckRows(names: Map<number, string>, deckCounts: Map<number, number>, typeById: Map<number, string>, subTypeById: Map<number, string> = new Map()): Array<[DeckSection, DeckCountRow[]]> {
    const rows = this.deckRows(names, deckCounts);
    const order: DeckSection[] = ['MONSTER', 'SPELL', 'TRAP', 'FUSION', 'SIDE'];
    const out: Array<[DeckSection, DeckCountRow[]]> = [];
    for (const section of order) {
      const filtered = rows.filter((r) => this.sectionOf(typeById.get(r.id), subTypeById.get(r.id)) === section);
      if (filtered.length > 0) out.push([section, filtered]);
    }
    return out;
  }

  static detailInfo(id: number, names: Map<number, string>, typeById: Map<number, string>, subTypeById: Map<number, string>, atkById: Map<number, number>, defById: Map<number, number>, levelById: Map<number, number>, descById: Map<number, string>): DetailInfo {
    const typeCode = typeById.get(id) ?? '';
    const subType = subTypeById.get(id) ?? '';
    const isSpellTrap = (typeCode ?? '').toLowerCase() === 'spell' || (typeCode ?? '').toLowerCase() === 'trap';
    const typeEs = SPANISH_TYPE[typeCode] ?? typeCode;
    const subEs = SPANISH_SUBTYPE[subType] ?? subType;
    const redundantSub = !subType || subType.toLowerCase() === 'normal' || subType.toLowerCase() === (typeCode ?? '').toLowerCase();
    const typeLabel = !isSpellTrap && !redundantSub ? `[${typeEs}/${subEs}]` : `[${typeEs}]`;
    return {
      id,
      name: names.get(id) ?? `Carta #${id}`,
      typeLabel,
      description: descById.get(id) ?? '',
      atk: atkById.get(id) ?? 0,
      def: defById.get(id) ?? 0,
      level: levelById.get(id) ?? 0,
    };
  }

  static detailIconX(attr: string, type: string): number {
    switch (attr) {
      case 'Light': return 0;
      case 'Dark': return 16;
      case 'Water': return 32;
      case 'Earth': return 48;
      case 'Fire': return 64;
      case 'Wind': return 80;
      case 'Divine': return 144;
      default:
        if (type === 'Spell') return 112;
        if (type === 'Trap') return 128;
        return -1;
    }
  }

  static detailRows(names: Map<number, string>, deckCounts: Map<number, number>, typeById: Map<number, string>, subTypeById: Map<number, string>, atkById: Map<number, number>, defById: Map<number, number>, attrById: Map<number, string> = new Map()): DetailRow[] {
    const out: DetailRow[] = [];
    for (const [section, rows] of this.sectionedDeckRows(names, deckCounts, typeById, subTypeById)) {
      if (section !== 'MONSTER' && section !== 'SPELL' && section !== 'TRAP') continue;
      for (const r of rows) {
        out.push({
          id: r.id, name: r.name, atk: atkById.get(r.id) ?? 0, def: defById.get(r.id) ?? 0,
          count: r.count, iconX: this.detailIconX(attrById.get(r.id) ?? '', typeById.get(r.id) ?? ''),
        });
      }
    }
    return out;
  }

  static sortRows(rows: DeckEditorRow[], sort: PoolSort, atkById: Map<number, number>, defById: Map<number, number>, levelById: Map<number, number>, attrById: Map<number, string>, typeById: Map<number, string>, names: Map<number, string>): DeckEditorRow[] {
    const copy = [...rows];
    switch (sort) {
      case 'NONE': return copy;
      case 'ATK': return copy.sort((a, b) => (atkById.get(b.id) ?? 0) - (atkById.get(a.id) ?? 0));
      case 'DEF': return copy.sort((a, b) => (defById.get(b.id) ?? 0) - (defById.get(a.id) ?? 0));
      case 'LEVEL': return copy.sort((a, b) => (levelById.get(b.id) ?? 0) - (levelById.get(a.id) ?? 0));
      case 'NAME': return copy.sort((a, b) => (names.get(a.id) ?? '').localeCompare(names.get(b.id) ?? ''));
      case 'ATTRIBUTE': return copy.sort((a, b) => (attrById.get(a.id) ?? '').localeCompare(attrById.get(b.id) ?? ''));
      case 'TYPE': return copy.sort((a, b) => (typeById.get(a.id) ?? '').localeCompare(typeById.get(b.id) ?? ''));
      default: return copy;
    }
  }

  static pageCount(total: number, pageSize: number): number {
    if (total <= 0 || pageSize <= 0) return 1;
    return Math.ceil(total / pageSize);
  }

  static pageSlice<T>(items: T[], page: number, pageSize: number): T[] {
    const size = pageSize <= 0 ? 1 : pageSize;
    const pages = this.pageCount(items.length, size);
    const clamped = Math.max(0, Math.min(page, pages - 1));
    const start = clamped * size;
    return items.slice(start, start + size);
  }

  static headerText(cards: number[], poolMaskById: Map<number, number>, gameBit: number): string {
    const validation = DeckValidator.validate(cards, poolMaskById, gameBit);
    const state = validation.ok ? 'válido' : 'inválido';
    return `${cards.length}/${MIN_CARDS}-${MAX_CARDS} · ${state}`;
  }

  static statusDetail(cards: number[], poolMaskById: Map<number, number>, gameBit: number): string | null {
    const validation = DeckValidator.validate(cards, poolMaskById, gameBit);
    return validation.ok ? null : validation.message;
  }
}
