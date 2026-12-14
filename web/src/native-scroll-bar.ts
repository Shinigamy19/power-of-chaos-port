/**
 * Barra de scroll del original (reference `native_scroll_bar.gd`, de
 * Yugi4116f0/464720/464780/4648d0 y 44d2f0). Este módulo porta SOLO la
 * máquina de estados pura: offset del knob, zonas de hit, arrastre y la
 * repetición al mantener pulsado (primer cambio al pulsar, pausa de 16 ticks
 * y después uno por tick). El dibujo con texturas queda en la capa de UI.
 */

/** Zonas de hit de `_hit`: 0 fuera, -1 flecha arriba, 1 abajo, -2 página arriba, 2 página abajo, 3 knob. */
export type ScrollZone = 0 | -1 | -2 | 1 | 2 | 3;

export class NativeScrollBar {
  value = 0;
  maximum = 0;
  track = 80;
  step = 30;
  button = 14;
  knob = 40;
  hover: ScrollZone = 0;
  held: ScrollZone = 0;
  heldTicks = 0;
  dragOffset = 0;
  dragPixels = 0;
  private mouse = { x: -1, y: -1 };
  private readonly onScrolled?: (value: number) => void;

  constructor(onScrolled?: (value: number) => void) {
    this.onScrolled = onScrolled;
  }

  setRange(limit: number): void {
    this.maximum = Math.max(0, limit);
    this.setValue(this.value);
  }

  setValue(next: number): void {
    const clamped = Math.max(0, Math.min(this.maximum, next));
    if (this.value !== clamped) {
      this.value = clamped;
      this.onScrolled?.(clamped);
    }
  }

  knobOffset(): number {
    if (this.maximum === 0) return 0;
    if (this.held === 3) return this.dragPixels;
    return Math.trunc((Math.trunc(this.maximum / 2) + (this.track - this.knob) * this.value) / this.maximum);
  }

  /** Zona bajo (x, y) local al control, con el ancho de botón por defecto. */
  hit(x: number, y: number, thickness = this.button): ScrollZone {
    if (this.maximum === 0 || x < 0 || x >= thickness || y < 0 || y >= this.track + 2 * this.button) return 0;
    if (y < this.button) return -1;
    if (y >= this.button + this.track) return 1;
    if (y < this.button + this.knobOffset()) return -2;
    if (y >= this.button + this.knobOffset() + this.knob) return 2;
    return 3;
  }

  private moveHeld(): void {
    if (this.held === -1 || this.held === 1) this.setValue(this.value + this.held);
    else if (this.held === -2 || this.held === 2) this.setValue(this.value + (this.held > 0 ? this.step : -this.step));
  }

  /** Movimiento del puntero (y local). Devuelve true si la barra lo captura. */
  move(y: number, x = this.mouse.x): boolean {
    this.mouse = { x, y };
    this.hover = this.hit(x, y);
    if (this.held === 3) {
      const offset = Math.max(0, Math.min(this.track - this.knob, Math.trunc(y) - this.button - this.dragOffset));
      this.dragPixels = offset;
      this.setValue(Math.trunc((Math.trunc((this.track - this.knob) / 2) + this.maximum * offset) / (this.track - this.knob)));
    }
    return this.held !== 0;
  }

  /** Click izquierdo (pressed true/false) en (x, y) local. */
  press(x: number, y: number, pressed: boolean, thickness = this.button): boolean {
    this.mouse = { x, y };
    this.hover = this.hit(x, y, thickness);
    if (!pressed) {
      const wasHeld = this.held !== 0;
      this.held = 0;
      return wasHeld;
    }
    if (this.hover === 0) return false;
    this.dragPixels = this.knobOffset();
    this.held = this.hover;
    this.heldTicks = 0;
    this.dragOffset = Math.trunc(y) - this.button - this.dragPixels;
    this.moveHeld();
    return true;
  }

  /** Un tick nativo: refresca hover y repite el paso tras 16 ticks pulsado. */
  tick(): void {
    const hover = this.hit(this.mouse.x, this.mouse.y);
    if (this.hover !== hover) this.hover = hover;
    if (this.held !== 0 && this.held === this.hover) {
      this.heldTicks += 1;
      // 4648d0: primer cambio al pulsar, pausa de 16 ticks y repetición cada tick.
      if (this.heldTicks >= 16) this.moveHeld();
    }
  }
}
