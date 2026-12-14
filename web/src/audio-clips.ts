// Mapeo puro de efectos visuales (FxKind) a clips de audio del original.
// SIN DOM ni reproducción: solo selección de nombres y duraciones medidas.
// Fuente de duraciones: odd/analysis/duel-effects-re.md "Audio is the clock"
// (frames RIFF exactos de Voice.dat, 22050 Hz 16-bit).
import type { FxKind } from './fx.js';

export interface SelectOpts {
  /** Activación encadenada (cadena/respuesta) → clip `chain` en vez de `magic_active`. */
  chained?: boolean;
}

/** Clip por FxKind. null = el original no suena en ese evento (banner/Grave). */
export const AUDIO_CLIPS: Readonly<Record<FxKind, string | null>> = {
  Activate: 'magic_active',
  Set: 'card_move',
  // El sonido del tributo ya suena al abrir la confirmación (ikenie, L46).
  Tribute: null,
  // duel-effects-re.md:230 — dice.wav (102 ms) al tirar el dado.
  Dice: 'dice',
  // vija.txt no lista audio; la victoria suena por el evento Victory.
  Vija: null,
  // El shuffle NO se dispara aquí: el original suena card_move 4 veces en
  // ticks propios (shuffleCueOffsets), programadas desde main.ts como Exodia.
  Shuffle: null,
  // DuelActivity.startFusionFx (audio-only FX 'Fusion') suena fusion1 al
  // iniciar la fusión; AudioDirector suena fusion2 cuando aparece el resultado.
  Fusion: 'fusion1',
  FusionFx: null, // la animación visual suena fusion1/fusion2 vía Fusion/SpecialSummon
  // SoundBank.kt:158-161 / REA 0x43e690 sound row 14: invocación especial por
  // efecto (Monster Reborn, Scapegoat, ritual, retirar del juego) -> reborn.wav.
  Reborn: 'reborn',
  SpecialSummon: 'fusion2',
  // SoundBank.kt:139 — MonsterSummoned -> card_normal_brake.wav (REA
  // duel-effects-re.md:234). El nombre 'summon' no tiene WAV en ningún bundle.
  Summon: 'card_normal_brake',
  Battle: 'attack',
  Destroy: 'card_attacked_brake',
  Flip: 'card_open',
  // `Flip` (audio-only) y `CardFlip` (squash visual) se emiten JUNTOS para el
  // mismo volteo: si ambos sonaran, card_open se oiría dos veces. Android
  // (DuelActivity.resolveCardFlips) lo suena una sola. El arte lo hace CardFlip.
  CardFlip: null,
  CutIn: 'ikenie',
  // La escena de Exodia dispara五个 cues `exodia_a..e` en sus umbrales REA.
  Exodia: 'exodia_a',
  Victory: 'gofuken',
  LpRoll: 'damage',
  Grave: null,
  // SoundBank.kt:25-26,124-125 mapea PhaseChanged->battle_turn y
  // TurnChanged->turn_change; ambos clips existen en los tres bundles web.
  PhaseBanner: 'battle_turn',
  TurnBanner: 'turn_change',
};

/** SoundBank.kt:142 — la ventana de respuesta suena `chain` al ABRIRSE. */
export function windowOpened(wasOpen: boolean, isOpen: boolean): boolean {
  return isOpen && !wasOpen;
}

/**
 * Shuffle: `card_move` suena 4 veces, no una. REA `0x43a5c0`
 * (animations.md:339-345): counter 0x40..0x100, +8/tick a 30Hz, dispara
 * cuando `c % 64 == 0` -> ticks 8/16/24/32 -> 264/528/792/1056 ms. El
 * shuffle dura 40 ticks * 33ms = 1320ms, así que los 4 cues caen dentro.
 * Android ya lo hace en ShuffleFxPresenter.soundDue(); el web lo programa
 * desde main.ts igual que los 5 cues de Exodia.
 */
export function shuffleCueOffsets(): number[] {
  return [264, 528, 792, 1056];
}

/** Selecciona el clip a reproducir para un evento, o null si es silencioso. */
export function selectClip(kind: FxKind, opts: SelectOpts = {}): string | null {
  if (kind === 'Activate' && opts.chained) return 'chain';
  return AUDIO_CLIPS[kind];
}

/** Duraciones exactas medidas de los clips de efecto (ms). */
export const CLIP_DURATIONS_MS: Readonly<Record<string, number>> = {
  attack: 1512,
  damage: 1687,
  card_move: 324,
  card_open: 755,
  card_attacked_brake: 1739,
  card_normal_brake: 3776,
  chain: 889,
  battle_turn: 2029,
  turn_change: 1947,
  coin: 554,
  dice: 102,
  equip: 1183,
  magic_active: 2161,
  reborn: 2487,
  return: 2100,
  gofuken: 3729,
  ikenie: 1834,
  fusion1: 3100,
  fusion2: 1503,
  scene_change: 4319,
  start: 1662,
  decide: 1694,
  unable: 1811,
  life_up: 923,
  cursor: 1830,
};

/** Duración medida de un clip (ms), o undefined si no está documentada. */
export function clipDurationMs(name: string): number | undefined {
  return CLIP_DURATIONS_MS[name];
}

/** Duel music per game (SoundBank.kt:151-153); one is picked at random per duel. */
export const DUEL_MUSIC: Readonly<Record<string, readonly string[]>> = {
  yugi: ['stage1', 'stage2'],
  kaiba: ['m_duel1', 'm_duel2'],
  joey: ['m_duel1', 'm_duel2', 'm_duel3'],
};

/** Win/lose jingle in stream/ (SoundBank.kt:158-161): Yugi's own, Kaiba/Joey's "m_" ones. */
export function jingleClip(gameKey: string, won: boolean): string {
  return `${gameKey === 'yugi' ? 'j' : 'm'}_${won ? 'win' : 'lose'}`;
}

/** Reward dialog jingle (SoundBank.rewardJingle: j_get for Yugi, m_get otherwise). */
export function rewardClip(gameKey: string): string {
  return gameKey === 'yugi' ? 'j_get' : 'm_get';
}
