// Power of Chaos — lector de mazos .ydc (formato verificado en los 3 juegos).
//
//   byte  0      version: 0x01
//   bytes 1..7   header (semantica desconocida, expuesto crudo)
//   bytes 8..    3 bloques con prefijo u16 LE: count, count * u16 LE card id
export interface ParsedDeck {
  version: number;
  header: number[];
  /** Bloque 0: mazo principal (40 cartas). */
  main: number[];
  /** Bloque 1: mazo de fusiones (1 carta). */
  fusion: number[];
  /** Bloque 2: extra (vacio en los 3 juegos). */
  extra: number[];
}

export function parseYdc(data: Uint8Array): ParsedDeck {
  if (data.length < 10) throw new Error(`header .ydc truncado: ${data.length} bytes`);
  const view = new DataView(data.buffer, data.byteOffset, data.byteLength);
  const version = data[0];
  if (version !== 1) throw new Error(`version .ydc no soportada ${version}`);
  const header = Array.from(data.subarray(1, 8));
  const blocks: number[][] = [];
  let pos = 8;
  while (pos < data.length) {
    if (pos + 2 > data.length) throw new Error('bloque .ydc truncado');
    const count = view.getUint16(pos, true);
    pos += 2;
    if (pos + count * 2 > data.length) throw new Error('bloque .ydc truncado');
    const ids: number[] = [];
    for (let i = 0; i < count; i++) {
      ids.push(view.getUint16(pos, true));
      pos += 2;
    }
    blocks.push(ids);
  }
  return {
    version,
    header,
    main: blocks[0] ?? [],
    fusion: blocks[1] ?? [],
    extra: blocks[2] ?? [],
  };
}
