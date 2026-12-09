/**
 * Wipe genérico de escena del original (REA: 0x5aa590[13] -> 0x525bf0;
 * ASM 525ce3/525de4/525f2d). Dos snapshots: el viejo se dibuja y el nuevo se
 * revela durante 16 ticks del reloj nativo (30 Hz), con la pantalla de destino
 * congelada hasta el tick 15.
 */

/** Ticks nativos que dura el wipe completo. */
export const SCENE_WIPE_TICKS = 16;
/** Avance de `progress` por tick (0..256). */
export const SCENE_WIPE_STEP = 16;
/** `progress` final. */
export const SCENE_WIPE_END = 256;
/** Tick en que el original librea la pantalla de destino (40a260 dibuja 240). */
export const SCENE_WIPE_RELEASE = 240;

/**
 * Modo genérico (efecto 0x13, y fallback de cualquier otro id):
 * revelado por filas de 4 pixeles alternando izquierda/derecha.
 * Filas 0 y 2 usan `progress`; 1 y 3 van 128 atrás.
 */
export function wipeRevealed(x: number, y: number, progress: number, width = 800): boolean {
  if (progress >= SCENE_WIPE_END) return true;
  const row = y & 3;
  const phase = row === 0 || row === 2 ? progress : progress - 128;
  if (phase <= 0) return false;
  const extent = (width * phase) >> 7;
  return row === 0 || row === 1
    ? x < Math.min(width, extent)
    : x >= Math.max(0, width - extent - 1);
}

/** Tramo de la fila `y` que todavía muestra la pantalla vieja: [x, ancho]. */
export function wipeKeptSpan(y: number, progress: number, width = 800): [number, number] {
  const row = y & 3;
  const phase = progress >= SCENE_WIPE_END ? SCENE_WIPE_END : row === 0 || row === 2 ? progress : progress - 128;
  const extent = Math.min(width, (width * Math.max(0, phase)) >> 7);
  if (extent <= 0) return [0, width];
  return row < 2 ? [extent, width - extent] : [0, Math.max(0, width - extent - 1)];
}

/**
 * Visibilidad del pixel (x, y) para `effect` en `progress` (0..256).
 * Modos del original: 0x1e elipse desde el borde, 0x20 doble radio centrado,
 * 0x2a filas mod 16 inclusivas, 0x4b bandas de 16 con largo decreciente.
 */
export function wipeRevealedMode(
  x: number,
  y: number,
  progress: number,
  effect: number,
  width = 800,
  height = 600,
): boolean {
  if (progress >= SCENE_WIPE_END) return true;
  if (progress <= 0) return false;
  if (effect === 0x1e || effect === 0x20) {
    // 529ec0 / 52a430: radios centrados en y, con origen en el borde o el centro.
    let fullDiameter = width + height;
    if (effect === 0x1e) fullDiameter = Math.trunc(2.0 * Math.sqrt(width * width + ((height * height) >> 2)));
    const diameter = (fullDiameter * progress) >> 8;
    const halfHeight = diameter >> 1;
    const dy = y - (height >> 1);
    if (dy < -halfHeight || dy >= halfHeight) return false;
    const radius = Math.sqrt(((diameter * diameter) >> 2) - dy * dy);
    const span = effect === 0x1e ? Math.trunc(radius) : Math.trunc(radius * 2.0);
    const start = effect === 0x1e ? 0 : Math.max(0, (width >> 1) - (span >> 1));
    return x >= start && x < start + span;
  }
  if (effect === 0x2a) return (y & 15) <= (progress >> 4);
  if (effect === 0x4b) {
    // 52d470: bandas de 16, longitud decreciente; el extremo que excede 600 se recorta a 599.
    const bands = Math.trunc((height + 17) / 16);
    const length = Math.min(16, (((bands + 16) * progress) >> 8) - Math.trunc(y / 16));
    let bottom = Math.trunc(y / 16) * 16 + length;
    if (bottom > height) bottom = height - 1;
    return y < bottom;
  }
  return wipeRevealed(x, y, progress, width);
}

/**
 * Driver del wipe: avanza con delta en segundos sobre el reloj nativo y
 * expone el estado que la integración de pantalla necesita.
 */
export class SceneWipe {
  readonly effect: number;
  progress = 0;
  private clock = 0;

  constructor(effect = 0x13) {
    this.effect = effect;
  }

  /** Avanza `deltaSeconds` (reloj nativo de 30 Hz). Devuelve `done`. */
  advance(deltaSeconds: number): boolean {
    if (this.done) return true;
    this.clock += deltaSeconds * 30;
    while (this.clock >= 1 && !this.done) {
      this.clock -= 1;
      this.tick();
    }
    return this.done;
  }

  tick(): void {
    this.progress = Math.min(SCENE_WIPE_END, this.progress + SCENE_WIPE_STEP);
  }

  /** El destino ya se puede descongelar (tick 15). */
  get released(): boolean {
    return this.progress >= SCENE_WIPE_RELEASE;
  }

  get done(): boolean {
    return this.progress >= SCENE_WIPE_END;
  }

  revealedAt(x: number, y: number, width = 800, height = 600): boolean {
    return wipeRevealedMode(x, y, this.progress, this.effect, width, height);
  }
}
