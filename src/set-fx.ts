// Flash de "Colocar" (Set), decodificado de Yugi_Pc.exe (update 0x438c20 /
// draw 0x4390d0) y portado en Android SetFxPresenter.kt:8-25 / 64-83.
// Módulo puro: sin DOM ni reloj.

export const SET_TICK_MS = 33;
/** counter += 0x0c mientras counter <= 0x100 -> 21 ticks (12..252). */
export const SET_STEP = 0x0c;
export const SET_ALIVE_MAX = 0x100;
/** cosTable * 0xb0 >> 16 = hasta 176 px sobre el arte de 79x78. */
export const SET_FLASH_SIZE = 176;
export const SET_FLASH_ART_W = 79;
export const SET_FLASH_ART_H = 78;
export const SET_STARS = 8;
/** Un radio aleatorio por Set: (rand & 0x1f) + 0x10 = 16..47. */
export const SET_RADIUS_MIN = 16;
export const SET_RADIUS_RANGE = 32;
/** Tamaño nativo del arte eff_star0/1. */
export const SET_STAR_W = 9;
export const SET_STAR_H = 11;

/** Contador del tick, o null cuando el efecto ya terminó. */
export function setFxCounter(tick: number): number | null {
  const counter = SET_STEP * (tick + 1);
  return counter > SET_ALIVE_MAX ? null : counter;
}

/** Envolvente cos((counter - 0x80) & 0x1ff): tamaño y alfa del flash. */
export function setFxEnvelope(counter: number): { size: number; alpha: number } {
  const index = (counter - 0x80) & 0x1ff;
  const e = Math.cos(index * 2 * Math.PI / 512);
  return { size: Math.max(0, e * SET_FLASH_SIZE), alpha: Math.max(0, Math.min(1, e)) };
}

/** Las 8 estrellas equiespaciadas en un anillo de radio fijo. */
export function setFxStars(radius: number): Array<{ x: number; y: number }> {
  return Array.from({ length: SET_STARS }, (_, k) => {
    const angle = k * (2 * Math.PI / SET_STARS);
    return { x: Math.cos(angle) * radius, y: Math.sin(angle) * radius };
  });
}

/** Radio elegido UNA vez al armar el Set, desde un aleatorio 0..1. */
export function setFxStarRadius(r: number): number {
  return SET_RADIUS_MIN + Math.floor(Math.max(0, Math.min(0.999999, r)) * SET_RADIUS_RANGE);
}
