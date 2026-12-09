// The destruction explosion, decoded from Yugi_Pc.exe draw 0x439930: a counter at +8 per
// tick that ends at 208, drawing three layers of explosion.txt (expl1..7).

export const EXPLOSION_TICKS = 26;

/** One layer: `frame` indexes expl1..7 from 0, `angle` is in radians. */
export interface ExplosionLayer { frame: number; scale: number; angle: number; alpha: number }

const cos16 = (angle: number): number => Math.round(Math.cos(((angle & 511) * Math.PI) / 256) * 65536);

export function explosionLayers(tick: number): ExplosionLayer[] {
  const c = tick * 8;
  if (c < 0 || c >= 208) return [];
  const layers: ExplosionLayer[] = [];
  if (c >= 32 && c < 144) layers.push({ frame: 1, scale: (c + 96) / 256, angle: 0, alpha: Math.min(255, c + 96) / 255 });
  if (c >= 128) {
    const frame = Math.floor((c * 5 - 640) / 64) + 2;
    if (frame < 7) layers.push({ frame, scale: 1, angle: 0, alpha: 1 });
  } else {
    layers.push({
      frame: 0, scale: (c + 128) / 256, angle: (c * Math.PI) / 256,
      alpha: Math.max(0, Math.min(255, cos16(c - 64) >> 8)) / 255,
    });
  }
  return layers;
}
