// Card property layout decoded from the Power of Chaos card_prop.bin files
// (32-bit word: attribute 3 | level 4 | type 5 | sub-type 2 | atk 9 | def 9,
// atk/def stored multiplied by 10). Mirrors poc::duel::CardProps.
export const Game = {
  Yugi: 0,
  Kaiba: 1,
  Joey: 2,
} as const;
export type Game = (typeof Game)[keyof typeof Game];

export interface CardProps {
  attributeRaw: number;
  level: number;
  typeCode: number;
  atkStored: number;
  defStored: number;
}

const TRAP_TYPE = 0x15;
const SPELL_TYPE = 0x16;

export function decodeCardProps(raw: number): CardProps & {
  atk: number;
  def: number;
  isMonster: boolean;
  isSpell: boolean;
  isTrap: boolean;
} {
  const attributeRaw = (raw >>> 29) & 0x7;
  const level = (raw >>> 25) & 0xf;
  const typeCode = (raw >>> 20) & 0x1f;
  const atkStored = (raw >>> 9) & 0x1ff;
  const defStored = raw & 0x1ff;
  return {
    attributeRaw,
    level,
    typeCode,
    atkStored,
    defStored,
    atk: atkStored * 10,
    def: defStored * 10,
    isMonster: typeCode !== TRAP_TYPE && typeCode !== SPELL_TYPE,
    isSpell: typeCode === SPELL_TYPE,
    isTrap: typeCode === TRAP_TYPE,
  };
}

// Forward-only membership over a shared master catalog, mirroring
// poc::duel::CardPool: bit0=Yugi, bit1=Kaiba, bit2=Joey.
export class CardPool {
  private entries: Map<number, number> = new Map();

  constructor(items: Array<{ id: number; games: number }>) {
    for (const { id, games } of items) {
      const prev = this.entries.get(id) ?? 0;
      this.entries.set(id, prev | games);
    }
  }

  contains(game: Game, id: number): boolean {
    const mask = this.entries.get(id);
    if (mask === undefined) return false;
    return (mask & (1 << game)) !== 0;
  }

  idsForGame(game: Game): number[] {
    const out: number[] = [];
    for (const [id, mask] of this.entries) {
      if ((mask & (1 << game)) !== 0) out.push(id);
    }
    return out.sort((a, b) => a - b);
  }

  allIds(): number[] {
    return [...this.entries.keys()].sort((a, b) => a - b);
  }
}

// The single shared collection, mirroring poc::duel::Collection.
export class Collection {
  static readonly FORMAT_VERSION = 1;
  private counts = new Map<number, number>();

  add(id: number): void {
    const cur = this.counts.get(id) ?? 0;
    if (cur < 255) this.counts.set(id, cur + 1);
  }

  copies(id: number): number {
    return this.counts.get(id) ?? 0;
  }

  toBytes(): Uint8Array {
    const ids = [...this.counts.keys()].sort((a, b) => a - b);
    const buf = new Uint8Array(3 + ids.length * 3);
    const view = new DataView(buf.buffer);
    view.setUint8(0, Collection.FORMAT_VERSION);
    view.setUint16(1, ids.length, true);
    ids.forEach((id, i) => {
      view.setUint16(3 + i * 3, id, true);
      view.setUint8(3 + i * 3 + 2, this.counts.get(id) ?? 0);
    });
    return buf;
  }

  static fromBytes(bytes: Uint8Array): Collection {
    const c = new Collection();
    if (bytes.length < 3) return c;
    const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
    if (view.getUint8(0) !== Collection.FORMAT_VERSION) return c;
    const n = view.getUint16(1, true);
    if (bytes.length < 3 + n * 3) return c;
    for (let i = 0; i < n; i++) {
      const id = view.getUint16(3 + i * 3, true);
      const count = view.getUint8(3 + i * 3 + 2);
      c.counts.set(id, count);
    }
    return c;
  }
}

export function drawRewards(
  game: Game,
  pool: CardPool,
  count: number,
  rand: () => number,
  fullDeck = false,
): number[] {
  const candidates = fullDeck ? pool.allIds() : pool.idsForGame(game);
  if (candidates.length === 0 || count <= 0) return [];
  const capped = Math.min(count, candidates.length);
  const remaining = [...candidates];
  const picked: number[] = [];
  while (picked.length < capped && remaining.length > 0) {
    const idx = Math.floor(rand() * remaining.length);
    picked.push(remaining.splice(idx, 1)[0]);
  }
  return picked;
}
