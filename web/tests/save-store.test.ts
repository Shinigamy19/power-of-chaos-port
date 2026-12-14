import { describe, it, expect } from 'vitest';
import { loadSave, writeSave, preserve, valid, supportedVersion, type SaveIO, type SaveStatus } from '../src/save-store';

class MemIO implements SaveIO {
  files = new Map<string, string>();
  exists(path: string) { return this.files.has(path); }
  read(path: string) { return this.files.get(path) ?? null; }
  write(path: string, content: string): SaveStatus { this.files.set(path, content); return 'ok'; }
  copy(from: string, to: string): SaveStatus {
    const v = this.files.get(from);
    if (v === undefined) return 'cant-open';
    this.files.set(to, v);
    return 'ok';
  }
  rename(from: string, to: string): SaveStatus {
    const v = this.files.get(from);
    if (v === undefined) return 'cant-open';
    this.files.delete(from);
    this.files.set(to, v);
    return 'ok';
  }
  digest(path: string) {
    const v = this.files.get(path);
    if (v === undefined) return '';
    let h = 0x811c9dc5;
    for (let i = 0; i < v.length; i++) {
      h ^= v.charCodeAt(i);
      h = Math.imul(h, 0x01000193) >>> 0;
    }
    return h.toString(16);
  }
  makeDir() { return 'ok' as SaveStatus; }
}

const good = (over: Record<string, unknown> = {}) => ({
  version: 2,
  collection: { '1051': 1 },
  decks: { yugi: { main: [1], fusion: [], side: [] } },
  stats: { yugi: { wins: 1 } },
  ...over,
});

describe('save store (portable save)', () => {
  it('validates the schema and supported versions', () => {
    expect(valid(good())).toBe(true);
    expect(valid(good({ deck_drafts: { yugi: { main: [], fusion: [], side: [] } } }))).toBe(true);
    expect(valid(good({ seen: {} }))).toBe(true);
    expect(valid(good({ version: 3 }))).toBe(false);
    expect(valid(good({ version: 1.5 }))).toBe(false);
    expect(valid(good({ version: '1' }))).toBe(false);
    expect(valid(good({ collection: [] }))).toBe(false);
    expect(valid(good({ decks: { yugi: { main: [] } } }))).toBe(false);
    expect(valid(good({ stats: { yugi: [] } }))).toBe(false);
    expect(valid(good({ seen: [] }))).toBe(false);
    expect(supportedVersion(1) && supportedVersion(2) && !supportedVersion(0)).toBe(true);
  });

  it('loads a missing file as empty and a valid one as data', () => {
    const io = new MemIO();
    expect(loadSave(io, 'save.json')).toEqual({ data: null, error: '', recovered: false });
    io.files.set('save.json', JSON.stringify(good()));
    expect(loadSave(io, 'save.json').data).toMatchObject({ version: 2 });
  });

  it('recovers from the backup and preserves the damaged copy', () => {
    const io = new MemIO();
    io.files.set('save.json', '{ broken');
    io.files.set('save.json.bak', JSON.stringify(good()));
    const res = loadSave(io, 'save.json');
    expect(res.recovered).toBe(true);
    expect(res.data).toMatchObject({ version: 2 });
    expect([...io.files.keys()].some((k) => k.startsWith('save.json.damaged'))).toBe(true);
    expect(io.files.get('save.json')).toBe('{ broken'); // no se toca el original
  });

  it('refuses a save from a newer version instead of preserving it', () => {
    const io = new MemIO();
    io.files.set('save.json', JSON.stringify(good({ version: 3 })));
    const res = loadSave(io, 'save.json');
    expect(res.data).toBeNull();
    expect(res.error).toContain('Version de partida no compatible');
    expect([...io.files.keys()].some((k) => k.includes('.damaged'))).toBe(false);
  });

  it('writes atomically and rotates the previous save into .bak', () => {
    const io = new MemIO();
    expect(writeSave(io, 'dir/save.json', good())).toBe('ok');
    const first = io.files.get('dir/save.json')!;
    expect(writeSave(io, 'dir/save.json', good({ collection: { '1051': 2 } }))).toBe('ok');
    expect(io.files.get('dir/save.json.bak')).toBe(first);
    expect(JSON.parse(io.files.get('dir/save.json')!).collection).toEqual({ '1051': 2 });
    expect(io.files.has('dir/save.json.tmp')).toBe(false);
    expect(writeSave(io, 'dir/save.json', good({ version: 9 }))).toBe('invalid');
  });

  it('preserve never overwrites a damaged copy with the same content', () => {
    const io = new MemIO();
    io.files.set('save.json', 'AAAA');
    io.files.set('save.json.damaged', 'AAAA');
    expect(preserve(io, 'save.json')).toBe('ok');
    expect(io.files.get('save.json.damaged')).toBe('AAAA');
    io.files.set('save.json', 'BBBB');
    expect(preserve(io, 'save.json')).toBe('ok');
    expect(io.files.get('save.json.damaged.1')).toBe('BBBB');
  });
});
