/**
 * Spotlight del tutorial del original (REA: 468100/4681a0/468210 -> 464490,
 * círculos 416260 y rectángulos 4163d0). Port del reference
 * (`tutorial_spotlight.gd`): foco que se abre/cierra por ticks nativos y
 * oscurece al 50% todo lo que queda fuera.
 *
 * El original lo dispara con eventos del MOTOR (`tutorial_spotlight`), no
 * directo del .ydr; este módulo deja la matemática lista para cuando el port
 * web alimente el guion al motor.
 */

export interface SpotlightEvent {
  rectangle: boolean;
  /** Rectángulo: a = x*10 + y/100; círculo: centro x. */
  a: number;
  /** Rectángulo: fracción de y y de x; círculo: centro y. */
  b: number;
  /** Rectángulo: borde derecho/inferior empaquetados; círculo: radio. */
  c: number;
}

export interface SpotlightState {
  counter: number;
  rectangle: boolean;
  centerX: number;
  centerY: number;
  halfW: number;
  halfH: number;
  diameter: number;
}

export class TutorialSpotlight {
  enabled = false;
  counter = 0;
  rectangle = false;
  center = { x: 400, y: 300 };
  halfSize = { x: 400, y: 300 };

  /** Aplica un evento del motor (apertura o reubicación con el foco abierto). */
  event(e: SpotlightEvent): void {
    this.enabled = true;
    this.rectangle = e.rectangle;
    if (e.rectangle) {
      const left = Math.trunc(e.a / 10);
      const top = (e.a % 10) * 100 + Math.trunc(e.b / 100);
      this.halfSize = {
        x: Math.trunc((Math.trunc(e.c / 1000) + (e.b % 100) * 10 - left) / 2),
        y: Math.trunc((e.c % 1000 - top) / 2),
      };
      this.center = { x: left + this.halfSize.x, y: top + this.halfSize.y };
    } else {
      this.center = { x: e.a, y: e.b };
      this.halfSize = { x: e.c, y: e.c };
    }
  }

  /** `tutorial_spotlight_close`: conserva la sombra ya dibujada y se cierra. */
  close(): void {
    this.enabled = false;
  }

  get busy(): boolean {
    return this.counter !== (this.enabled ? 256 : 0);
  }

  /** Un tick nativo: abre 16 el primer tick y 32 después; cierra igual. */
  advance(): void {
    if (!this.busy) return;
    if (this.enabled) this.counter = Math.min(256, this.counter + (this.counter === 0 ? 16 : 32));
    else this.counter = Math.max(0, this.counter - (this.counter === 256 ? 16 : 32));
  }

  /** Estado interpolado del frame (marco 800x600). */
  state(): SpotlightState {
    const c = this.counter;
    const centerX = Math.trunc(((this.center.x - 400) * c + 102400) / 256);
    const centerY = Math.trunc(((this.center.y - 300) * c + 76800) / 256);
    const full = this.rectangle ? { x: 400, y: 300 } : { x: 500, y: 500 };
    const halfW = Math.trunc(Math.trunc(((this.halfSize.x - full.x) * c * 2 + full.x * 512) / 256) / 2);
    const halfH = Math.trunc(Math.trunc(((this.halfSize.y - full.y) * c * 2 + full.y * 512) / 256) / 2);
    const diameter = Math.trunc(((this.halfSize.x - 500) * c * 2 + 256000) / 256);
    return { counter: c, rectangle: this.rectangle, centerX, centerY, halfW, halfH, diameter };
  }

  /** ¿El píxel (x, y) del marco 800x600 queda enfocado? */
  inside(x: number, y: number, s: SpotlightState = this.state()): boolean {
    const px = x - s.centerX;
    const py = y - s.centerY;
    if (s.rectangle) {
      return px >= -s.halfW && px < s.halfW && py >= -s.halfH && py < s.halfH;
    }
    // 416260: ancho entero de cada fila, límite derecho exclusivo.
    const width = Math.floor(2 * Math.sqrt(Math.max(0, Math.floor((s.diameter * s.diameter) / 4) - py * py)));
    const left = -Math.floor(width / 2);
    return Math.abs(py) <= Math.floor(s.diameter / 2) && px >= left && px < left + width;
  }
}
