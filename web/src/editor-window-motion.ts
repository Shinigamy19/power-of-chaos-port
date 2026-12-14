import { cosFx } from './cos-fx.js';

/**
 * Escalado y alfa de la ventana del editor (reference `editor_window_motion.gd`,
 * Y44a810 / Ka44bd70 / Jo461c40). Fase 1 abre, 2 estable, 3 cierra; el
 * contador avanza hasta 128.
 */
export function editorWindowFrame(
  size: { x: number; y: number },
  phase: number,
  counter: number,
): { size: { x: number; y: number }; offset: { x: number; y: number }; alpha: number } {
  const c = Math.min(counter, 128);
  const cosine = cosFx(phase === 1 ? c - 128 : phase === 3 ? c : -c);
  const fade = 65536 - cosine;
  const sx = Math.trunc((fade * size.x * 2) / 10);
  const sy = Math.trunc((fade * size.y * 2) / 10);
  // Los enteros del original no tienen -0; JS sí (0 * -1). Se normaliza.
  const nz = (v: number): number => (v === 0 ? 0 : v);
  if (phase === 3) {
    return {
      size: { x: size.x - (sx >> 16), y: size.y - (sy >> 16) },
      offset: { x: nz(sx >> 17), y: nz(sy >> 17) },
      alpha: ((256 - fade) >> 8) & 255,
    };
  }
  return {
    size: { x: size.x + (sx >> 16), y: size.y + (sy >> 16) },
    offset: { x: nz(-(sx >> 17)), y: nz(-(sy >> 17)) },
    alpha: Math.min(255, cosine >> 8),
  };
}
