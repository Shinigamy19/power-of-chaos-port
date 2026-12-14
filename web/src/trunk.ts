// Deck editor trunk (right column) scroll model, measured on the original
// Yugi_Pc.exe (REA + frame pixel diffs; same evidence as Android L150):
// - kaban.bmp (189x600) is blitted 1:1 and FIXED at (680,0) in every scroll
//   state, so rows only ever sit on its 56px grid (no free pixel scrolling).
// - 9 full rows in fy 88..592; the row above them (item first-1) is drawn in
//   the top zone (fy 32..88), or a face-down placeholder at first = 0.
// - Thumb (kaban_bar 18x68) top = 63 + 6.6 * first.
// - Arrow click = 15 items, wheel notch = 9 items (one page).

export const TRUNK = {
  kabanX: 680,
  rows: 9,
  pitch: 56,
  box: { x0: 687, y0: 88, x1: 800, y1: 592 },
  topZone: { x0: 687, y0: 32, x1: 800, y1: 88 },
  topMini: { x0: 687, y0: 39, x1: 722, y1: 89 },
  topAtk: { x0: 735, y0: 51, x1: 758, y1: 64 },
  topDef: { x0: 735, y0: 68, x1: 758, y1: 81 },
  thumbTop: 63,
  thumbStep: 6.6,
  arrowStep: 15,
  wheelStep: 9,
} as const;

/** Largest first visible item for a list of [count] rows. */
export function trunkMaxFirst(count: number): number {
  return Math.max(0, count - TRUNK.rows);
}

/** New first visible item after moving [deltaRows], clamped to the list. */
export function trunkScroll(first: number, count: number, deltaRows: number): number {
  return Math.max(0, Math.min(trunkMaxFirst(count), first + deltaRows));
}

/** Thumb top (frame y) for the first visible item. */
export function trunkThumbTop(first: number): number {
  return TRUNK.thumbTop + TRUNK.thumbStep * first;
}

/** Frame y of the [slot]-th visible row (0..8). */
export function trunkRowTop(slot: number): number {
  return TRUNK.box.y0 + slot * TRUNK.pitch;
}

/** Item index under frame y [fy], or -1 outside the rows or past the list. */
export function trunkRowAt(fy: number, first: number, count: number): number {
  if (fy < TRUNK.box.y0 || fy >= TRUNK.box.y1) return -1;
  const idx = first + Math.floor((fy - TRUNK.box.y0) / TRUNK.pitch);
  return idx < count ? idx : -1;
}

/** Item shown in the top zone, or -1 for the face-down placeholder. */
export function trunkTopZoneItem(first: number): number {
  return first - 1;
}
