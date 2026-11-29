// Ritmo del turno rival — port literal de RivalPacing.kt (medido del exe a
// 30 Hz en odd/analysis/animations.md). El original no tiene "delay de IA":
// cada acción mantiene la cola ocupada hasta que su efecto termina. El engine
// web aplica una acción por tick, así que el delay se elige según la acción
// recién ejecutada (los fxEvents que ya emite el motor).

import type { FxKind } from './fx.js';

/** RivalPacing.kt:18-37 — constantes medidas, sin inventar. */
export const RIVAL_PACING = {
  TURN_INIT_MS: 150,
  TURN_PLATE_MS: 2670,
  DRAW_CARD_MS: 550,
  PHASE_MS: 550,
  STANDBY_EXTRA_MS: 100,
  AI_OVERHEAD_MS: 250,
  COMMAND_OVERHEAD_MS: 100,
  SET_MS: 1200,
  SUMMON_MS: 1670,
  ACTIVATE_MS: 570,
  POSITION_MS: 470,
  ATTACK_DECLARE_MS: 830,
  BATTLE_VS_MONSTER_MS: 2130,
  BATTLE_DIRECT_MS: 1070,
  LP_CHANGE_MS: 400,
  BATTLE_BANNER_MS: 800,
  OTHER_ACTION_MS: 500,
  MAIN2_MS: 550,
  END_BANNER_MS: 550,
  END_HANDLING_MS: 300,
} as const;

/** RivalPacing.kt:52 — placa de turno + robo antes del primer movimiento. */
export const RIVAL_TURN_OPEN_MS =
  RIVAL_PACING.TURN_INIT_MS + RIVAL_PACING.TURN_PLATE_MS + RIVAL_PACING.DRAW_CARD_MS;

/** RivalPacing.kt:65 — cierre del turno (Main2 + banner End + handling). */
export const RIVAL_TURN_END_MS =
  RIVAL_PACING.MAIN2_MS + RIVAL_PACING.END_BANNER_MS + RIVAL_PACING.END_HANDLING_MS;

export interface PacingOpts {
  /** El oponente del rival tenía monstruo: ataque a monstruo, no directo. */
  rivalHadMonster?: boolean;
  /** La acción cambió LP (RivalPacing.kt:75). */
  lpChanged?: boolean;
}

/** RivalPacing.kt:72-105 — cuánto mantiene ocupada la acción publicada. */
export function holdAfterFx(kind: FxKind, opts: PacingOpts = {}): number {
  const p = RIVAL_PACING;
  switch (kind) {
    case 'PhaseBanner':
      return p.PHASE_MS + p.AI_OVERHEAD_MS;
    case 'Battle':
      return p.ATTACK_DECLARE_MS
        + (opts.rivalHadMonster ? p.BATTLE_VS_MONSTER_MS : p.BATTLE_DIRECT_MS)
        + (opts.lpChanged ? p.LP_CHANGE_MS : 0)
        + p.COMMAND_OVERHEAD_MS;
    case 'Set':
    case 'Shuffle':
    case 'Tribute':
      return p.SET_MS + p.COMMAND_OVERHEAD_MS;
    case 'Summon':
    case 'SpecialSummon':
      return p.SUMMON_MS + p.COMMAND_OVERHEAD_MS;
    case 'Activate':
    case 'Fusion':
    case 'FusionFx':
    case 'Reborn':
    case 'CutIn':
      return p.ACTIVATE_MS + p.COMMAND_OVERHEAD_MS + (opts.lpChanged ? p.LP_CHANGE_MS : 0);
    case 'Flip':
    case 'CardFlip':
      return p.POSITION_MS + p.COMMAND_OVERHEAD_MS;
    case 'LpRoll':
      return p.LP_CHANGE_MS + p.COMMAND_OVERHEAD_MS;
    case 'Dice':
    case 'Vija':
    case 'Destroy':
    case 'Exodia':
    case 'Grave':
    case 'Victory':
    case 'TurnBanner':
      return p.OTHER_ACTION_MS + p.COMMAND_OVERHEAD_MS;
  }
}
