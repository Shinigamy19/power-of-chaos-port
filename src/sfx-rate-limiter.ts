// Limitador de SFX cortos, portado de Android SfxRateLimiter.kt.
// Ventana deslizante: como máximo MAX_PER_WINDOW reproducciones en WINDOW_MS.
// Puro y con reloj inyectado para poder verificarlo sin AudioContext.

export const SFX_MAX_PER_WINDOW = 4;
export const SFX_WINDOW_MS = 1000;

export class SfxRateLimiter {
  private readonly stamps: number[] = [];

  constructor(
    private readonly maxPerWindow: number = SFX_MAX_PER_WINDOW,
    private readonly windowMs: number = SFX_WINDOW_MS,
    private readonly clock: () => number = () => performance.now(),
  ) {}

  /** True cuando el SFX puede sonar; false cuando se agotó el presupuesto. */
  tryAcquire(now: number = this.clock()): boolean {
    while (this.stamps.length > 0 && now - this.stamps[0] >= this.windowMs) {
      this.stamps.shift();
    }
    if (this.stamps.length >= this.maxPerWindow) return false;
    this.stamps.push(now);
    return true;
  }
}
