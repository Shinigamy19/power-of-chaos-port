// T16 (S4): paridad exacta con DeckValidator/DeckEditorPresenter/DeckModel/Store/Bytes.
import { describe, it, expect } from 'vitest';
import {
  DeckModel, DeckStore, DeckValidator, DeckEditorPresenter,
  DeckBytes, DeckCategory, DeckSection,
  type StorageLike,
} from '../src/deck.js';

function memoryStorage(initial: Record<string, string> = {}): StorageLike & { data: Map<string, string> } {
  const data = new Map(Object.entries(initial));
  return {
    data,
    getItem: (k: string) => data.get(k) ?? null,
    setItem: (k: string, v: string) => { data.set(k, v); },
  };
}

describe('validate main (40..60 + max3 + pool)', () => {
  const masks = new Map<number, number>();
  for (let i = 1; i <= 45; i++) masks.set(i, 0b111);
  const yugiBit = 0b001;
  it('rejects size outside 40..60 with exact message', () => {
    const cards = [...Array(39)].map((_, i) => (i % 13) + 1);
    expect(cards.length).toBe(39);
    const r = DeckValidator.validate(cards, masks, yugiBit);
    expect(r.ok).toBe(false);
    expect(r.errors[0]).toBe('El mazo tiene 39 cartas; se requieren entre 40 y 60.');
  });
  it('rejects >3 copies', () => {
    const cards = [1, 1, 1, 1, ...[...Array(36)].map((_, i) => i + 2)];
    expect(cards.length).toBe(40);
    const r = DeckValidator.validate(cards, masks, yugiBit);
    expect(r.ok).toBe(false);
    expect(r.errors.join(' ')).toContain('La carta #1 tiene 4 copias (máximo 3).');
  });
  it('enforces the original per-card limits from CardLimits (1/2/3)', () => {
    const m = new Map<number, number>(masks);
    for (let i = 1000; i < 1200; i++) m.set(i, 0b111);
    // Monster Reborn 1008 is limited to ONE copy in the exe table.
    const reborn = [1008, 1008, ...[...Array(38)].map((_, i) => (i % 13) + 1)];
    const r1 = DeckValidator.validate(reborn, m, yugiBit);
    expect(r1.ok).toBe(false);
    expect(r1.errors.join(' ')).toContain('La carta #1008 tiene 2 copias (máximo 1).');
    // Nobleman of Crossout 1157 is semi-limited to TWO copies.
    const noble = [1157, 1157, 1157, ...[...Array(37)].map((_, i) => (i % 13) + 1)];
    const r2 = DeckValidator.validate(noble, m, yugiBit);
    expect(r2.ok).toBe(false);
    expect(r2.errors.join(' ')).toContain('La carta #1157 tiene 3 copias (máximo 2).');
    // An ordinary card still allows 3 (fill with distinct ids 2..39).
    const ordinary = [1, 1, 1, ...[...Array(37)].map((_, i) => i + 2)];
    expect(DeckValidator.validate(ordinary, m, yugiBit).ok).toBe(true);
  });

  it('rejects ids outside pool forward-only sorted', () => {
    const m = new Map(masks);
    m.set(99, 0b110); // kaiba|joey only
    const cards = [...Array(39).keys()].map((i) => (i % 13) + 1).concat([99]);
    expect(cards.length).toBe(40);
    const r = DeckValidator.validate(cards, m, yugiBit);
    expect(r.ok).toBe(false);
    expect(r.errors.join(' ')).toContain('Fuera del pool de este juego (compatibilidad solo hacia adelante): #99.');
  });
  it('accepts 40 legal cards', () => {
    const cards = [...Array(13)].flatMap((_, i) => [i + 1, i + 1, i + 1]).concat([14]);
    expect(cards.length).toBe(40);
    const r = DeckValidator.validate(cards, masks, yugiBit);
    expect(r.ok).toBe(true);
  });
});

describe('validateFusion / validateSide', () => {
  it('fusion empty ok, non-fusion rejected, >3 rejected, pool', () => {
    const masks = new Map<number, number>([[1, 0b111], [4, 0b111], [99, 0b110]]);
    const subs = new Map<number, string>([[1, 'Normal'], [4, 'Fusion']]);
    expect(DeckValidator.validateFusion([], subs, masks, 0b001).ok).toBe(true);
    const notFusion = DeckValidator.validateFusion([1], subs, masks, 0b001);
    expect(notFusion.errors.join(' ')).toContain('Solo Monstruos de Fusión van en el mazo de fusión: #1.');
    const tooMany = DeckValidator.validateFusion([4, 4, 4, 4], subs, masks, 0b001);
    expect(tooMany.errors.join(' ')).toContain('La carta de fusión #4 tiene 4 copias (máximo 3).');
    const illegal = DeckValidator.validateFusion([99], new Map([[99, 'Fusion']]), masks, 0b001);
    expect(illegal.errors.join(' ')).toContain('Fuera del pool de este juego (mazo de fusión): #99.');
  });
  it('side empty ok, >15 rejected, >3 rejected, pool', () => {
    const masks = new Map<number, number>([[1, 0b111], [99, 0b110]]);
    expect(DeckValidator.validateSide([], masks, 0b001).ok).toBe(true);
    const big = DeckValidator.validateSide([...Array(16).keys()].map((i) => i + 1), masks, 0b001);
    expect(big.errors.join(' ')).toContain('El mazo lateral tiene 16 cartas; máximo 15.');
    const copies = DeckValidator.validateSide([1, 1, 1, 1], masks, 0b001);
    expect(copies.errors.join(' ')).toContain('La carta #1 tiene 4 copias en el mazo lateral (máximo 3).');
  });
});

describe('add / remove exact messages', () => {
  it('adds one copy', () => {
    const r = DeckEditorPresenter.add(new Map(), new Map([[1, 2]]), 1);
    expect(r).toEqual({ kind: 'added', deckCounts: new Map([[1, 1]]) });
  });
  it('3-copy cap', () => {
    const r = DeckEditorPresenter.add(new Map([[1, 3]]), new Map([[1, 5]]), 1);
    expect(r.kind).toBe('rejected');
    if (r.kind === 'rejected') expect(r.message).toContain('3');
  });
  it('owned below cap', () => {
    const r = DeckEditorPresenter.add(new Map([[1, 2]]), new Map([[1, 2]]), 1);
    expect(r.kind).toBe('rejected');
    if (r.kind === 'rejected') { expect(r.message).toContain('2'); expect(r.message).toContain('posees'); }
  });
  it('unowned', () => {
    const r = DeckEditorPresenter.add(new Map(), new Map(), 1);
    expect(r.kind).toBe('rejected');
    if (r.kind === 'rejected') expect(r.message).toContain('No posees');
  });
  it('remove decrements then drops', () => {
    expect(DeckEditorPresenter.remove(new Map([[1, 2]]), 1)).toEqual(new Map([[1, 1]]));
    expect(DeckEditorPresenter.remove(new Map([[1, 1]]), 1)).toEqual(new Map());
    expect(DeckEditorPresenter.remove(new Map([[2, 1]]), 1)).toEqual(new Map([[2, 1]]));
  });
  it('exact add messages', () => {
    expect(DeckEditorPresenter.add(new Map(), new Map(), 1)).toEqual({ kind: 'rejected', message: 'No posees esta carta.' });
    expect(DeckEditorPresenter.add(new Map([[1, 3]]), new Map([[1, 5]]), 1)).toEqual({ kind: 'rejected', message: 'Máximo 3 copias de cada carta en el mazo.' });
    expect(DeckEditorPresenter.add(new Map([[1, 2]]), new Map([[1, 2]]), 1)).toEqual({ kind: 'rejected', message: 'Solo posees 2 copia(s) de esta carta.' });
  });
});

describe('categories', () => {
  it('categoryOf covers kbtn set', () => {
    expect(DeckEditorPresenter.categoryOf('Dragon', 'Normal')).toBe('NORMAL');
    expect(DeckEditorPresenter.categoryOf('Dragon', 'Effect')).toBe('EFECTO');
    expect(DeckEditorPresenter.categoryOf('Dragon', 'Fusion')).toBe('FUSION');
    expect(DeckEditorPresenter.categoryOf('Dragon', 'Ritual')).toBe('RITUAL');
    expect(DeckEditorPresenter.categoryOf('Spell')).toBe('MAGIA');
    expect(DeckEditorPresenter.categoryOf('Trap')).toBe('TRAMPA');
    expect(DeckEditorPresenter.categoryOf(null, null)).toBe('NORMAL');
  });
  it('sectionOf fusion wins', () => {
    expect(DeckEditorPresenter.sectionOf('Dragon', 'Fusion')).toBe('FUSION');
    expect(DeckEditorPresenter.sectionOf('Spell')).toBe('SPELL');
    expect(DeckEditorPresenter.sectionOf('Trap')).toBe('TRAP');
    expect(DeckEditorPresenter.sectionOf('Dragon')).toBe('MONSTER');
  });
  it('categoryCounts splits and TODAS totals', () => {
    const types = new Map([[1, 'Dragon'], [2, 'Dragon'], [3, 'Trap'], [4, 'Dragon'], [6, 'Spell'], [7, 'Dragon']]);
    const subs = new Map([[2, 'Effect'], [4, 'Fusion'], [7, 'Ritual']]);
    const counts = DeckEditorPresenter.categoryCounts(new Map([[1, 3], [2, 2], [3, 1], [4, 1], [6, 1], [7, 1]]), types, subs);
    expect(counts.get('NORMAL')).toBe(3);
    expect(counts.get('EFECTO')).toBe(2);
    expect(counts.get('FUSION')).toBe(1);
    expect(counts.get('MAGIA')).toBe(1);
    expect(counts.get('TRAMPA')).toBe(1);
    expect(counts.get('RITUAL')).toBe(1);
    expect(counts.get('TODAS')).toBe(9);
  });
  it('categoryRows filters', () => {
    const types = new Map([[1, 'Dragon'], [2, 'Spell'], [3, 'Trap'], [5, 'Warrior'], [6, 'Dragon']]);
    const subs = new Map([[5, 'Effect'], [6, 'Ritual']]);
    const owned = new Map([[1, 2], [2, 1], [3, 1], [5, 1], [6, 1]]);
    const names = new Map([[1, 'Alpha'], [2, 'Beta'], [3, 'Gamma'], [5, 'E5'], [6, 'E6']]);
    expect(DeckEditorPresenter.categoryRows('NORMAL', [1, 2, 3, 5, 6], types, names, owned, new Map(), '', false, subs).map((r) => r.id)).toEqual([1]);
    expect(DeckEditorPresenter.categoryRows('EFECTO', [1, 2, 3, 5, 6], types, names, owned, new Map(), '', false, subs).map((r) => r.id)).toEqual([5]);
  });
  it('sortRows stable', () => {
    const base = [
      { id: 1, name: 'Beta', owned: 1, inDeck: 0, enabled: true },
      { id: 2, name: 'Alpha', owned: 1, inDeck: 0, enabled: true },
      { id: 3, name: 'Gamma', owned: 1, inDeck: 0, enabled: true },
      { id: 4, name: 'Delta', owned: 1, inDeck: 0, enabled: true },
    ];
    const atk = new Map([[1, 1000], [2, 2500], [3, 2500], [4, 500]]);
    expect(DeckEditorPresenter.sortRows(base, 'ATK', atk, new Map(), new Map(), new Map(), new Map(), new Map(base.map((r) => [r.id, r.name]))).map((r) => r.id)).toEqual([2, 3, 1, 4]);
  });
  it('paging clamps', () => {
    expect(DeckEditorPresenter.pageCount(0, 32)).toBe(1);
    expect(DeckEditorPresenter.pageCount(33, 32)).toBe(2);
    expect(DeckEditorPresenter.pageSlice([1, 2, 3], 99, 2)).toEqual([3]);
    expect(DeckEditorPresenter.pageSlice([1, 2, 3], -5, 2)).toEqual([1, 2]);
  });
  it('header/status detail', () => {
    const masks = new Map<number, number>();
    for (let i = 1; i <= 45; i++) masks.set(i, 0b111);
    const cards = [...Array(13)].flatMap((_, i) => [i + 1, i + 1, i + 1]).concat([14]);
    expect(DeckEditorPresenter.headerText(cards, masks, 0b001)).toBe('40/40-60 · válido');
    expect(DeckEditorPresenter.headerText([1, 1, 1], masks, 0b001)).toBe('3/40-60 · inválido');
    expect(DeckEditorPresenter.statusDetail([1, 1, 1], masks, 0b001)).toContain('3 cartas');
  });
  it('detailInfo Spanish type label', () => {
    const info = DeckEditorPresenter.detailInfo(1,
      new Map([[1, 'Alpha'], [2, 'Gamma'], [3, 'Delta']]),
      new Map([[1, 'Beast'], [2, 'Trap'], [3, 'Dragon']]),
      new Map([[1, 'Effect'], [2, 'Trap'], [3, 'Normal']]),
      new Map([[1, 450]]), new Map([[1, 500]]), new Map([[1, 4]]),
      new Map([[1, 'Volteo: algo.'], [2, 'Trampa!'], [3, 'Dragon desc.']]));
    expect(info.typeLabel).toBe('[Bestia/Efecto]');
    expect(DeckEditorPresenter.detailInfo(2,
      new Map([[1, 'Alpha'], [2, 'Gamma'], [3, 'Delta']]),
      new Map([[1, 'Beast'], [2, 'Trap'], [3, 'Dragon']]),
      new Map([[1, 'Effect'], [2, 'Trap'], [3, 'Normal']]),
      new Map(), new Map(), new Map(), new Map()).typeLabel).toBe('[Trampa]');
    expect(DeckEditorPresenter.detailInfo(3,
      new Map([[1, 'Alpha'], [2, 'Gamma'], [3, 'Delta']]),
      new Map([[1, 'Beast'], [2, 'Trap'], [3, 'Dragon']]),
      new Map([[1, 'Effect'], [2, 'Trap'], [3, 'Normal']]),
      new Map(), new Map(), new Map(), new Map()).typeLabel).toBe('[Dragón]');
  });
  it('detailIconX strip offsets', () => {
    expect(DeckEditorPresenter.detailIconX('Light', '')).toBe(0);
    expect(DeckEditorPresenter.detailIconX('Dark', '')).toBe(16);
    expect(DeckEditorPresenter.detailIconX('Water', '')).toBe(32);
    expect(DeckEditorPresenter.detailIconX('Earth', '')).toBe(48);
    expect(DeckEditorPresenter.detailIconX('Fire', '')).toBe(64);
    expect(DeckEditorPresenter.detailIconX('Wind', '')).toBe(80);
    expect(DeckEditorPresenter.detailIconX('', 'Spell')).toBe(112);
    expect(DeckEditorPresenter.detailIconX('', 'Trap')).toBe(128);
    expect(DeckEditorPresenter.detailIconX('Divine', '')).toBe(144);
  });
  it('detailRows main deck only, one row per unique card', () => {
    const rows = DeckEditorPresenter.detailRows(
      new Map([[1, 'Alpha'], [2, 'Beta'], [3, 'Gamma'], [4, 'Metal Dragon']]),
      new Map([[3, 2], [1, 3], [4, 1]]),
      new Map([[1, 'Dragon'], [2, 'Dragon'], [3, 'Trap'], [4, 'Dragon']]),
      new Map([[4, 'Fusion']]),
      new Map([[1, 2500], [3, 0]]), new Map([[1, 2000], [3, 0]]), new Map());
    expect(rows.map((r) => r.id)).toEqual([1, 3]);
  });
  it('sectioned rows order MONSTER/SPELL/TRAP/FUSION', () => {
    const grouped = DeckEditorPresenter.sectionedDeckRows(
      new Map([[1, 'Alpha'], [2, 'Beta'], [3, 'Gamma']]),
      new Map([[3, 2], [2, 1], [1, 3]]),
      new Map([[1, 'Dragon'], [2, 'Spell'], [3, 'Trap']]), new Map());
    expect(grouped.map((g) => g[0])).toEqual(['MONSTER', 'SPELL', 'TRAP']);
  });
});

describe('DeckModel / DeckStore / DeckBytes / plan', () => {
  it('model roundtrip format2', () => {
    const m = new DeckModel(2, 'yugi', [1, 2], [4], []);
    const parsed = DeckModel.parse(m.encode());
    expect(parsed.cards).toEqual([1, 2]);
    expect(parsed.fusion).toEqual([4]);
    expect(parsed.side).toEqual([]);
    expect(parsed.format).toBe(2);
  });
  it('legacy format1 gains empty fusion', () => {
    const parsed = DeckModel.parse('{"format":1,"game":"yugi","cards":[1,2]}');
    expect(parsed.fusion).toEqual([]);
    expect(parsed.side).toEqual([]);
  });
  it('legacy web {main,fusion} accepted', () => {
    const parsed = DeckModel.parse('{"main":[7,8],"fusion":[9]}');
    expect(parsed.cards).toEqual([7, 8]);
    expect(parsed.fusion).toEqual([9]);
  });
  it('malformed and unknown format throw', () => {
    expect(() => DeckModel.parse('not json')).toThrow();
    expect(() => DeckModel.parse('{"format":9,"game":"yugi","cards":[]}')).toThrow(/unknown format/);
    expect(() => DeckModel.parse('{"format":2,"game":"yugi"}')).toThrow(/missing 'cards'/);
    expect(() => DeckModel.parse('{"format":2,"game":"yugi","cards":[70000]}')).toThrow(/out of u16 range/);
  });
  it('store Missing/Corrupt/Loaded', () => {
    const s = memoryStorage();
    const store = new DeckStore(s);
    expect(store.load('yugi').kind).toBe('missing');
    s.setItem('poc_deck_yugi', 'junk');
    expect(store.load('yugi').kind).toBe('corrupt');
    store.saveGame('yugi', [1, 2, 3], [4], []);
    const loaded = store.load('yugi');
    expect(loaded.kind).toBe('loaded');
    if (loaded.kind === 'loaded') expect(loaded.deck.cards).toEqual([1, 2, 3]);
  });
  it('bytes encode/decode roundtrip', () => {
    const bytes = DeckBytes.encode([1, 2, 2], [4]);
    const dec = DeckBytes.decode(bytes) as unknown as { main: number[]; fusion: number[] };
    expect(dec.main).toEqual([1, 2, 2]);
    expect(dec.fusion).toEqual([4]);
  });
  it('bytes decode invalid returns null', () => {
    expect(DeckBytes.decode(new Uint8Array([9, 0, 0]))).toBeNull();
  });
  it('plan UseIds when valid, UseRandom otherwise with notice', () => {
    const masks = new Map<number, number>();
    for (let i = 1; i <= 45; i++) masks.set(i, 0b111);
    const cards = [...Array(13)].flatMap((_, i) => [i + 1, i + 1, i + 1]).concat([14]);
    const ok = DeckValidator.plan(
      { kind: 'loaded', deck: new DeckModel(2, 'yugi', cards, [], []) }, 'yugi', masks, 0b001);
    expect(ok.kind).toBe('useIds');
    const bad = DeckValidator.plan(
      { kind: 'loaded', deck: new DeckModel(2, 'yugi', [1], [], []) }, 'yugi', masks, 0b001);
    expect(bad.kind).toBe('useRandom');
    expect((bad as { notice: string }).notice).toContain('1 cartas');
    const missing = DeckValidator.plan({ kind: 'missing' }, 'yugi', masks, 0b001);
    expect(missing.kind).toBe('useRandom');
    expect((missing as { notice: string | null }).notice).toBeNull();
  });
  it('deckStatusText exact lines', () => {
    const masks = new Map<number, number>();
    for (let i = 1; i <= 45; i++) masks.set(i, 0b111);
    expect(DeckValidator.deckStatusText({ kind: 'missing' }, 'yugi', masks, 0b001)).toBe('Sin mazo (se usará el predeterminado del juego)');
    expect(DeckValidator.deckStatusText({ kind: 'corrupt' }, 'yugi', masks, 0b001)).toBe('Mazo inválido: archivo dañado o formato desconocido');
    const cards = [...Array(13)].flatMap((_, i) => [i + 1, i + 1, i + 1]).concat([14]);
    expect(DeckValidator.deckStatusText({ kind: 'loaded', deck: new DeckModel(2, 'yugi', cards, [], []) }, 'yugi', masks, 0b001)).toBe('Mazo: 40 cartas ✓');
    expect(DeckValidator.deckStatusText({ kind: 'loaded', deck: new DeckModel(2, 'yugi', cards, [4], []) }, 'yugi', masks, 0b001)).toBe('Mazo: 40 cartas ✓ · fusion: 1');
  });
});
