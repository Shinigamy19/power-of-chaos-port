// Iconos de efecto (affect.txt: ico_equip/conti/field) sobre cartas S/T boca
// arriba. Portado de AffectIconPresenter.kt (Yugi_Pc.exe 0x408360): el alpha
// late con la tabla coseno compartida, +8 por frame a 30fps, ciclo 64 frames.

export const AFFECT_ICONS: Record<string, string> = {
  Equip: 'effect/ico_equip.png',
  Continuous: 'effect/ico_conti.png',
  Field: 'effect/ico_field.png',
};

export function affectIcon(subtype: string): string | null {
  return AFFECT_ICONS[subtype] ?? null;
}

const FRAME_MS = 1000 / 30;
const STEP = 8;

/** Alpha 0..7/8, pulsando con la tabla coseno (índice (counter-0x80)&0x1ff). */
export function affectAlpha(nowMs: number): number {
  const frames = Math.floor(nowMs / FRAME_MS);
  const counter = (frames * STEP) & 0xff;
  const index = (counter - 0x80) & 0x1ff;
  const cosine = Math.max(0, Math.cos(index * 2 * Math.PI / 512));
  return cosine * 7 / 8;
}
