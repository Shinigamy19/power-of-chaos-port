import { describe, it, expect } from 'vitest';
import {
  decode, encode, header, seal, blockValid, powMod, readFields, writeRecord,
  BLOCK_SIZE, FILE_SIZE,
} from '../src/system-dat';

function sealedBlock(): Uint8Array {
  const block = new Uint8Array(BLOCK_SIZE);
  for (let i = 0; i < 8; i++) block[0x117a + i] = 'YUGIOH01'.charCodeAt(i);
  block[0xa] = 7; // total de cartas
  block[6] = 12 << 4; // volumen
  block[8] = 3; // display
  seal(block);
  return block;
}

describe('system.dat format', () => {
  it('powMod is an inverse pair 5/53 mod 299', () => {
    for (let b = 0; b < 299; b += 13) expect(powMod(powMod(b, 5, 299), 53, 299)).toBe(b);
  });

  it('encodes and decodes a sealed block round-trip', () => {
    const block = sealedBlock();
    const head = new Uint8Array([1, 2, 3, 4, 5, 6, 7, 8]);
    const raw = encode(block, head);
    expect(raw.length).toBe(FILE_SIZE);
    expect([...header(raw)]).toEqual([...head]);
    expect([...decode(raw)]).toEqual([...block]);
  });

  it('rejects a bad lane checksum or a broken block seal', () => {
    const raw = encode(sealedBlock(), new Uint8Array([1, 0, 0, 0, 0, 0, 0, 0]));
    const bad = raw.slice();
    bad[10] ^= 0xff;
    expect(decode(bad).length).toBe(0);

    const block = sealedBlock();
    block[0x1184] ^= 1;
    expect(blockValid(block)).toBe(false);
    expect(encode(block, new Uint8Array([1, 0, 0, 0, 0, 0, 0, 0])).length).toBe(0);

    expect(decode(new Uint8Array(10)).length).toBe(0); // tamaño inválido
  });

  it('reads the documented fields at their original offsets', () => {
    const block = sealedBlock();
    // índice 1: 2 copias, vista, 1 en main, 2 en side, 3 en fusion
    const entry = 2 | 0x4000 | (1 << 8) | (2 << 10) | (3 << 12);
    block[0xc + 2] = entry & 0xff;
    block[0xc + 3] = entry >> 8;
    writeRecord(block, 5, 6, 7);
    const f = readFields(block);
    expect(f.cards.get(1)).toEqual({ copies: 2, seen: true, main: 1, side: 2, fusion: 3 });
    expect(f.totalCards).toBe(7);
    expect(f.volume).toBe(12);
    expect(f.display).toBe(3);
    expect(f.record).toEqual({ wins: 5, losses: 6, draws: 7 });
  });
});
