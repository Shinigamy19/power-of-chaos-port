// Secuencia de fin de duelo del original (Android VictoryFxPresenter,
// footage 04-22-09). Módulo puro: sin canvas ni entrada.

export enum VictoryPhase {
  LETTERING, REPLAY, BURST, PRIZE, WIPE, VICTORY, VANISH, DONE,
}

export const VictoryFxTimeline = {
  LETTERING_MS: 4670, BURST_MS: 1370, PRIZE_MS: 5600,
  WIPE_MS: 470, VICTORY_MS: 6900, VANISH_MS: 500,
  TALK_DELAY_MS: 600, TALK_MS: 4940, MOUTH_STEP_MS: 67,
  SLAT_PITCH: 16, SLAT_STAGGER: 0.5,
  mouthState(elapsedMs: number): number {
    const t = elapsedMs - this.TALK_DELAY_MS;
    if (t < 0 || t >= this.TALK_MS) return 0;
    return [0, 1, 2, 1][Math.floor(t / this.MOUTH_STEP_MS) % 4];
  },
  slatCount(): number { return 600 / this.SLAT_PITCH + 1; },
} as const;

/** Línea de diálogo del CPU según el ganador (VictoryArt.bubble). */
export function victoryBubble(winner: number, pick: number): string {
  const owner = winner === 0 ? 'lose' : winner === 1 ? 'win' : 'draw';
  const count = winner === 0 || winner === 1 ? 3 : 1;
  const line = Math.max(0, Math.min(pick, count - 1));
  return `bust_up/win/${owner}_f0${line}_s.png`;
}

export interface VictoryFrame { phase: VictoryPhase; progress: number }

export function victoryFrame(elapsedMs: number, replayAnswered: boolean): VictoryFrame {
  if (!replayAnswered) {
    if (elapsedMs < VictoryFxTimeline.LETTERING_MS) {
      return { phase: VictoryPhase.LETTERING, progress: elapsedMs / VictoryFxTimeline.LETTERING_MS };
    }
    return { phase: VictoryPhase.REPLAY, progress: 0 };
  }
  const burst = VictoryFxTimeline.BURST_MS;
  const prize = burst + VictoryFxTimeline.PRIZE_MS;
  const wipe = prize + VictoryFxTimeline.WIPE_MS;
  const victory = wipe + VictoryFxTimeline.VICTORY_MS;
  const vanish = victory + VictoryFxTimeline.VANISH_MS;
  if (elapsedMs < burst) return { phase: VictoryPhase.BURST, progress: elapsedMs / burst };
  if (elapsedMs < prize) return { phase: VictoryPhase.PRIZE, progress: (elapsedMs - burst) / VictoryFxTimeline.PRIZE_MS };
  if (elapsedMs < wipe) return { phase: VictoryPhase.WIPE, progress: (elapsedMs - prize) / VictoryFxTimeline.WIPE_MS };
  if (elapsedMs < victory) return { phase: VictoryPhase.VICTORY, progress: (elapsedMs - wipe) / VictoryFxTimeline.VICTORY_MS };
  if (elapsedMs < vanish) return { phase: VictoryPhase.VANISH, progress: (elapsedMs - victory) / VictoryFxTimeline.VANISH_MS };
  return { phase: VictoryPhase.DONE, progress: 1 };
}
