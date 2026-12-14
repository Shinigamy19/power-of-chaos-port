// Destiny Board / Spirit Message effect (script `duel/effect/vija.txt`).
//
// APPROXIMATION — NOT A DECODE OF THE ORIGINAL DRAW ROUTINE.
// Decoded evidence:
//   - trigger (animations.md:418): FUN_004068c0 matches ids 1528 (Destiny Board)
//     and 1541..1544 (I/N/A/L) in the 5 field slots and calls FUN_0043e040(zone,...);
//   - ctor FUN_0043e040 (disassembly/yugi/functions/0x43e040.c): for the active
//     variant the horizontal offset is `(zone % 5) * -0x48 - 4` (72 px per zone);
//   - the five shipped PNGs and their widths encode N*1000+Y (N horizontal frames):
//     smoke 400x80 = 5x80, skel 210x41 = 5x42, moji_smo 256x37 = 8x32,
//     moji_mask 160x37 = 5x32, moji_iro 160x37 = 5x32.
// INFERRED (never presented as exe evidence): the vertical anchor, the order and
// speed at which the five strips advance, and the total length. The step/draw
// functions of vija's vtable were not decoded; see animations.md:417-418.

export const VIJA_TICK_MS = 1000 / 30;
/** INFERRED length of the overlay. */
export const VIJA_TICKS = 90;
/** INFERRED base position; the -72 px per zone step IS decoded from the ctor. */
export const VIJA_BASE_X = 690;
export const VIJA_BASE_Y = 300;

export interface VijaLayer {
  file: string;
  frames: number;
  frameW: number;
  h: number;
  y: number;
}

/** Frame counts and widths come from the real PNGs in assets/<game>/fx/effect. */
export const VIJA_LAYERS: readonly VijaLayer[] = [
  { file: 'vija_moji_iro.png', frames: 5, frameW: 32, h: 37, y: 0 },
  { file: 'vija_moji_smo.png', frames: 8, frameW: 32, h: 37, y: 0 },
  { file: 'vija_moji_mask.png', frames: 5, frameW: 32, h: 37, y: 0 },
  { file: 'vija_smoke.png', frames: 5, frameW: 80, h: 80, y: -22 },
  { file: 'vija_skel.png', frames: 5, frameW: 42, h: 41, y: -2 },
];

export interface VijaOp {
  asset: string;
  x: number;
  y: number;
  w: number;
  h: number;
  frame: number;
  sheetW: number;
  alpha: number;
}

/** One tick of the vija overlay for the given field zones (0..4). */
export function vijaFrame(tick: number, zones: number[]): VijaOp[] {
  if (tick < 0 || tick >= VIJA_TICKS || zones.length === 0) return [];
  const ops: VijaOp[] = [];
  for (const zone of zones) {
    const z = Math.max(0, Math.min(4, zone));
    const x = VIJA_BASE_X + (z % 5) * -0x48 - 4;
    for (const layer of VIJA_LAYERS) {
      // INFERRED: each strip cycles at its own pace over the whole overlay.
      const frame = Math.floor(tick * layer.frames / VIJA_TICKS) % layer.frames;
      ops.push({
        asset: `effect/${layer.file}`, x, y: VIJA_BASE_Y + layer.y,
        w: layer.frameW, h: layer.h, frame, sheetW: layer.frameW,
        alpha: 1,
      });
    }
  }
  return ops;
}
