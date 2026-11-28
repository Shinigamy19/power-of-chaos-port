/**
 * D12 — Rigras Leever 1256 flip chooser.
 *
 * Pure, state-free presenter for the face-down row list of the OTHER player's
 * hand. The chooser sees only card backs (no ids, no names); the picked index
 * is encoded exactly like the existing Jammer hand-discard choice:
 * `choice = 1 + victimHandIndex`, with `choice == 0` left to the engine
 * default. No DOM, no canvas and no duel state is touched here, so both the
 * browser UI and the observation harness can use it unchanged.
 */

export interface HandPickRow {
  /** Zero-based index in the OTHER hand (the card's engine slot). */
  index: number;
  /** Anonymous back label — identities are deliberately not exposed. */
  label: string;
  /** Row rect in the caller's coordinate space. */
  rect: { x: number; y: number; w: number; h: number };
}

/** One anonymous row per card of the other hand. */
export function handPickRows(
  count: number,
  box: { x: number; y: number; w: number; h: number },
): HandPickRow[] {
  if (count <= 0) return [];
  const pad = 6;
  const rowH = Math.max(12, (box.h - pad * 2) / count);
  const rows: HandPickRow[] = [];
  for (let index = 0; index < count; index++) {
    rows.push({
      index,
      label: 'Carta boca abajo',
      rect: {
        x: box.x + pad,
        y: box.y + pad + index * rowH,
        w: Math.max(0, box.w - pad * 2),
        h: rowH,
      },
    });
  }
  return rows;
}

/** Row index under (x, y), or -1 when the point misses every row. */
export function handPickIndexAt(rows: HandPickRow[], x: number, y: number): number {
  for (const row of rows) {
    const r = row.rect;
    if (x >= r.x && x <= r.x + r.w && y >= r.y && y <= r.y + r.h) return row.index;
  }
  return -1;
}

/** The engine choice for a picked hand index (Jammer hand-discard shape). */
export function handPickChoice(index: number): number {
  return index + 1;
}
