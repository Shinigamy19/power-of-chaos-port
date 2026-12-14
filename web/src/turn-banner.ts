// Port literal de Android ui/TurnBannerPresenter.kt (T34/S13.3). Sin DOM.
// Medido de las capturas k093..k101 (ciclo de color del rótulo) y s084
// (banda azul de transición). El reloj se inyecta para poder fijarlo en tests.

export const TURN = {
  /** Permanencia del rótulo. */
  // turn_change.wav mide 1.947 s / 58 frames (duel-parity.md L17): 1.5 s
  // cortaba la palabra antes de que terminara el sonido.
  BANNER_MS: 1900,
  /** Un paso de color (aprox. un frame a 30fps). */
  CYCLE_STEP_MS: 90,
  /** Fracción del paso que el color puro se mantiene antes de rodar. */
  HOLD_FRACTION: 0.45,
  /** Barrido de la banda azul. */
  FLASH_MS: 1200,
  /** Azul sólido medido de s084. */
  FLASH_BLUE: 0x3e3eff,
  /** Rótulo del original (no hay bitmap: se renderiza con glifos). */
  WORDMARK: 'TURNO DEL SIGUIENTE JUGADOR',
  /** Paleta medida del cuerpo del glifo: cian -> rojo -> amarillo. */
  PALETTE: [0x04a5fd, 0xfc6642, 0xefdd71] as const,
} as const;

export interface TurnFrame {
  colorIndex: number;
  color: number;
  progress: number;
  alpha: number;
}

export interface FlashFrame {
  progress: number;
  color: number;
  alpha: number;
}

function lerpColor(a: number, b: number, t: number): number {
  const k = Math.max(0, Math.min(1, t));
  const ar = (a >> 16) & 0xff, ag = (a >> 8) & 0xff, ab = a & 0xff;
  const br = (b >> 16) & 0xff, bg = (b >> 8) & 0xff, bb = b & 0xff;
  return ((ar + (br - ar) * k) << 16) | ((ag + (bg - ag) * k) << 8) | (ab + (bb - ab) * k);
}

export class TurnBannerPresenter {
  private bannerStartAt = -Infinity;
  private flashStartAt = -Infinity;
  private bannerActive = false;
  private flashActive = false;

  constructor(private readonly clock: () => number = () => performance.now()) {}

  onTurnChanged(): void {
    this.bannerStartAt = this.clock();
    this.bannerActive = true;
  }

  flash(): void {
    this.flashStartAt = this.clock();
    this.flashActive = true;
  }

  cancel(): void {
    this.bannerActive = false;
    this.flashActive = false;
  }

  bannerTick(): TurnFrame | null {
    if (!this.bannerActive) return null;
    const elapsed = this.clock() - this.bannerStartAt;
    if (elapsed >= TURN.BANNER_MS) {
      this.bannerActive = false;
      return null;
    }
    const step = Math.floor(elapsed / TURN.CYCLE_STEP_MS);
    const colorIndex = step % TURN.PALETTE.length;
    const intoStep = (elapsed % TURN.CYCLE_STEP_MS) / TURN.CYCLE_STEP_MS;
    const roll = Math.max(0, Math.min(1,
      (intoStep - TURN.HOLD_FRACTION) / (1 - TURN.HOLD_FRACTION),
    ));
    const color = lerpColor(
      TURN.PALETTE[colorIndex],
      TURN.PALETTE[(colorIndex + 1) % TURN.PALETTE.length],
      roll,
    );
    const progress = elapsed / TURN.BANNER_MS;
    return { colorIndex, color, progress, alpha: progress > 0.8 ? (1 - progress) / 0.2 : 1 };
  }

  flashTick(): FlashFrame | null {
    if (!this.flashActive) return null;
    const elapsed = this.clock() - this.flashStartAt;
    if (elapsed >= TURN.FLASH_MS) {
      this.flashActive = false;
      return null;
    }
    const progress = elapsed / TURN.FLASH_MS;
    return {
      progress,
      color: TURN.FLASH_BLUE,
      alpha: progress < 0.5 ? progress * 2 : (1 - progress) * 2,
    };
  }

  dueInMs(): number | null {
    const bounds: number[] = [];
    if (this.bannerActive) {
      const into = this.clock() - this.bannerStartAt;
      bounds.push(Math.min((Math.floor(into / TURN.CYCLE_STEP_MS) + 1) * TURN.CYCLE_STEP_MS, TURN.BANNER_MS) - into);
    }
    if (this.flashActive) bounds.push(TURN.FLASH_MS - (this.clock() - this.flashStartAt));
    const next = bounds.filter((v) => v > 0);
    return next.length ? Math.min(...next) : null;
  }
}
