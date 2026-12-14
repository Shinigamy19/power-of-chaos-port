/**
 * Bust-up de entrada/salida del original (reference `bust_up_scene.gd`, escena 6
 * de la fábrica 0x464220): contador +4 por frame, deslizamiento de Yugi,
 * parpadeo, boca y cortinilla. Este módulo porta SOLO la máquina de estados y
 * los valores de dibujo; las texturas las pone la capa de UI.
 *
 * La entrada termina al pasar 0x100ff o cuando termina la VOZ real; la salida
 * al pasar 0x1007f (`40dc90/40e440` consultan `583ed0`).
 */

export const START_MOUTH = [0, 5, 6, 5] as const;
export const END_MOUTH = [0, 6, 7, 6] as const;

export type Screen2 = 'none' | 'bg' | 'back' | 'flash' | 'all';

export interface BustUpFrame {
  screen2: Screen2;
  backHasYugi: boolean;
  /** Offset x del deslizamiento de Yugi (posición base + esto). */
  yugiX: number;
  /** Índice de ojos a dibujar, -1 = ninguno. */
  eyes: number;
  /** Índice de boca a dibujar, 0 = ninguna. */
  mouth: number;
  /** X de la cortinilla en la salida, null fuera de su ventana. */
  curtainX: number | null;
  /** Offset x del fondo en la salida, null fuera de su ventana. */
  backOffset: number | null;
}

export interface BustUpPositions {
  /** Posiciones del layout por índice de línea (x*1000+y). */
  pos: (index: number) => { x: number; y: number };
}

export class BustUpState {
  counter = 0;
  screen2: Screen2 = 'none';
  backHasYugi = false;
  readonly ending: boolean;
  readonly random: number;
  private doneFlag = false;
  private readonly pos: (index: number) => { x: number; y: number };

  constructor(ending: boolean, random: number, positions: BustUpPositions) {
    this.ending = ending;
    this.random = random;
    this.pos = positions.pos;
  }

  get done(): boolean {
    return this.doneFlag;
  }

  /**
   * Un tick del original. `voiceOver` = la voz terminó de sonar. Devuelve true
   * si este tick debe disparar la voz.
   */
  step(voiceOver: boolean): boolean {
    if (this.doneFlag) return false;
    let playVoice = false;
    const c = this.counter;
    if (this.ending) {
      if (c === 4) this.screen2 = 'back';
      if (c === 0x40) {
        this.backHasYugi = true;
        this.screen2 = 'back';
      }
      if (c === 0x60) {
        this.screen2 = 'all';
        playVoice = true;
      }
      if (c > 0x1e0 && c < 0x10000 && voiceOver) this.counter = 0x10000;
    } else {
      if (c === 0) this.screen2 = 'bg';
      if (c === 0x80) {
        this.backHasYugi = true;
        this.screen2 = 'back';
        playVoice = true;
      }
      if (c < 0x10000) {
        if (c > 0x180 && voiceOver) {
          this.counter = 0x10000;
          return false;
        }
      } else if ((c & 0xf) === 0) {
        this.screen2 = (c & 0x10) !== 0 ? 'back' : 'flash';
      }
    }
    this.counter += 4;
    this.doneFlag = this.counter > (this.ending ? 0x1007f : 0x100ff);
    return playVoice;
  }

  /** Valores de dibujo con el contador actual (primero se actualiza y después se dibuja). */
  frame(): BustUpFrame {
    const c = this.counter;
    if (!this.ending) {
      const yugi = this.pos(2);
      const mouth: number = START_MOUTH[(c >> 3) & 3];
      return {
        screen2: this.screen2,
        backHasYugi: this.backHasYugi,
        yugiX: yugi.x + Math.max(0, (0x60 - c) * 0x10),
        eyes: c >= 0x80 ? (c === 0x80 ? 3 : 4) : -1,
        mouth: mouth !== 0 && c < 0x10000 ? mouth : 0,
        curtainX: null,
        backOffset: null,
      };
    }
    const shift = (c - 4) * 0x10;
    const mask = this.pos(1);
    const yugi = this.pos(3);
    const mouth: number = END_MOUTH[(c >> 3) & 3];
    return {
      screen2: this.screen2,
      backHasYugi: this.backHasYugi,
      yugiX: c >= 0x40 ? yugi.x + Math.min(0, (c - 0x40) * 0x10 - 0x1f4) : yugi.x,
      eyes: c >= 0x60 ? (c === 0x60 ? 4 : 5) : -1,
      mouth: mouth !== 0 && c < 0x10000 ? mouth : 0,
      curtainX: c <= 0x20 ? mask.x - 2 * shift : null,
      backOffset: c <= 0x40 ? Math.min(0, shift - 800) : null,
    };
  }
}
