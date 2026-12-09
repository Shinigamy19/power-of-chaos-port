// T31 bloque 2 — motor de efectos de duelo en TypeScript puro.
// Port de los 15 presenters de reloj de power-of-chaos-android/ui/*.kt.
// SIN canvas/DOM: enqueue(events) → advance(dtMs) emite FxDraw data-only;
// ui.ts decide cómo rasterizarlos y cómo hacer fallback si falta el arte.
import { cutInScene, cutInLayerAt } from './cut-in-scenes.js';
import { cutInDurationMs } from './cut-in-durations.js';
import {
  ExodiaTimeline as ExodiaT, popped, reveal, cardsAlpha, artAlpha,
  armsOpen, ballScale, whiteAlpha, whiteBand,
} from './exodia.js';
import { fusionFrame, FusionFxTimeline } from './fusion-fx.js';
import {
  setFxCounter, setFxEnvelope, setFxStars, setFxStarRadius,
  SET_FLASH_ART_W, SET_FLASH_ART_H, SET_ALIVE_MAX, SET_RADIUS_MIN,
  SET_STAR_W, SET_STAR_H,
} from './set-fx.js';
import { explosionLayers, EXPLOSION_TICKS } from './explosion-fx.js';
import { diceFrame, dieSheet, DICE_TICKS, DICE_TICK_MS } from './dice-fx.js';
import { vijaFrame, VIJA_TICKS, VIJA_TICK_MS } from './vija-fx.js';
// Sonido: sin audio system en web ⇒ visual-only (documentado).

export type FxKind =
  | 'Activate' | 'CutIn' | 'Battle' | 'Destroy' | 'Flip' | 'Set' | 'Shuffle' | 'Tribute' | 'Dice' | 'Vija'
  // Audio-only: el inicio de la fusión suena fusion1 (DuelActivity.startFusionFx).
  | 'Fusion'
  | 'FusionFx'
  // Audio-only: REA 0x43e690 sound row 14 — cualquier invocación especial por
  // efecto suena reborn.wav (Android StateDiffDetector -> SpecialSummoned).
  | 'Reborn'
  | 'SpecialSummon' | 'Summon' | 'Victory' | 'CardFlip' | 'PhaseBanner'
  | 'TurnBanner' | 'LpRoll' | 'Grave' | 'Exodia';

export const FX_KINDS: readonly FxKind[] = [
  'Activate', 'CutIn', 'Battle', 'Destroy', 'Flip', 'Set', 'Shuffle', 'Tribute', 'Dice', 'Vija', 'Fusion', 'FusionFx', 'Reborn',
  'SpecialSummon', 'Summon', 'Victory', 'CardFlip', 'PhaseBanner',
  'TurnBanner', 'LpRoll', 'Grave', 'Exodia',
] as const;

/**
 * Sprites que `emit()` puede pedir durante un duelo. Se precargan al arrancar
 * para que el primer efecto dibuje el arte original en vez del rectángulo de
 * fallback mientras la imagen se descarga. Flip ya no pide sprite (su arte
 * visual lo dibuja CardFlip vectorial); CutIn usa el PNG de shoukan ya
 * incluido en los bundles.
 */
export const DUEL_FX_ASSETS: readonly string[] = [
  'effect/kouka_ue_y.png', 'effect/kouka_ue_b.png',
  'effect/kouka_sita_y.png', 'effect/kouka_sita_b.png',
  'effect/eff_set_y.png', 'effect/eff_set_b.png',
  // Dados (dice.txt): láminas originales. Aproximación inferida — ver dice-fx.ts.
  ...['dice_random', 'dice_shadow', 'dice_shadow2', 'dice_ani_2453', 'dice_ani_5621', 'dice_dci_sha']
    .map((n) => `effect/${n}.png`),
  ...[1, 2, 3, 4, 5, 6].map((n) => `effect/dice_decide${n}.png`),
  // Vija (Destiny Board): láminas reales del script vija.txt.
  ...['vija_smoke', 'vija_skel', 'vija_moji_smo', 'vija_moji_mask', 'vija_moji_iro']
    .map((n) => `effect/${n}.png`),
  'effect/eff_star0_y.png', 'effect/eff_star0_b.png',
  'effect/eff_star1_y.png', 'effect/eff_star1_b.png',
  ...[1, 2, 3, 4, 5].map((n) => `effect/deck_shuf${n}.png`),
  'effect/deck_shuf_waku_i.png',
  ...[1, 2, 3, 4].flatMap((n) => [`effect/sp_sum_a${n}.png`, `effect/sp_sum_d${n}.png`]),
  'effect/eff_rainbow.png',
  'effect/atk_icon.png', 'effect/atk_eff.png',
  'effect/duel_start_s.png', // lettering "COMENZAR DUELO" (DuelStartOverlay)
  'effect/fusion_uzu.png', 'effect/fusion_cir.png', // vórtice/anillo de fusión
  ...[1, 2, 3].map((n) => `effect/fu_kira_a${n}.png`),
  // Escena de Exodia: brillo de carta, piezas y orbe (duel/exodia/*).
  ...['card_hikari', 'exo_face1', 'exo_face3', 'exo_arm1', 'exo_arm3',
    'exo_arml1', 'exo_arml3', 'exo_ball'].map((n) => `exodia/${n}.png`),

  // cursor_s.txt: cursor00/01 (OFF/ON) y los cursores de acción — el original
  // dibuja el cursor en el canvas; hotspot (7,14) base y (7,30) en los de acción.
  'cursor/cursor01.png',
  ...['atk', 'summon', 'set', 'act', 'flip', 'fusion', 'setatk', 'setdef']
    .map((n) => `cursor/cursor_s_${n}.png`),
  ...[1, 2, 3, 4, 5, 6, 7].map((n) => `effect/expl${n}.png`),
];

export type FxPolicy = 'single' | 'perZone' | 'cutIn' | 'victory' | 'noop';

/** Política de cola por clase, portada de la semántica de los presenters. */
export const FX_POLICY: Readonly<Record<FxKind, FxPolicy>> = {
  Activate: 'single', Set: 'single', Shuffle: 'single', Tribute: 'single', Dice: 'single', Vija: 'single', SpecialSummon: 'single',
  Fusion: 'single', FusionFx: 'single', Reborn: 'single',
  Summon: 'single', Battle: 'single', Flip: 'single',
  PhaseBanner: 'single', TurnBanner: 'single', LpRoll: 'single',
  Destroy: 'perZone', CardFlip: 'perZone',
  CutIn: 'cutIn', Victory: 'victory', Grave: 'noop', Exodia: 'single',
};

/** Constantes medidas de los presenters (ticks de 33 ms salvo batalla/LpRoll). */
export const FX = {
  TICK_MS: 33,
  ACTIVATE_TICKS: 24,
  SET_TICKS: 21,
  SHUFFLE_TICKS: 40,
  SPECIAL_SUMMON_FRAMES: 24,
  SUMMON_FRAMES: 33,
  BATTLE_SWORD_MS: 528, // turn plus flight: counter 256 at +16 per tick
  BATTLE_TUMBLE_MS: 400,
  // animations.md:463 — REA 0x40ccf0: 64 ticks vs monstruo, 32 directo (33ms).
  BATTLE_RESULT_TICKS_MONSTER: 64,
  BATTLE_RESULT_TICKS_DIRECT: 32,
  // animations.md:108/224 — el número aparece +1.4s tras la espada contra
  // monstruo y ~+0.8s en ataque directo.
  BATTLE_NUMBER_DELAY_MONSTER_MS: 1400,
  BATTLE_NUMBER_DELAY_DIRECT_MS: 800,
  BATTLE_IMPACT_MS: 300,
  BATTLE_EXPL_FRAME_MS: 33,
  BATTLE_EXPL_FRAMES: EXPLOSION_TICKS,
  CARD_FLIP_FPS: 30,
  CARD_FLIP_FRAMES: 8,
  CARD_FLIP_DURATION_MS: 267,
  FLIP_FRAMES: 9,
  FLIP_FRAME_MS: 40,
  CUTIN_SUMMON_MS: 1400,
  CUTIN_REACTION_MS: 1500,
  CUTIN_WIN_MS: 1600,
  CUTIN_MIN_BUST_INTERVAL_MS: 1200,
  PHASE_BANNER_MS: 1500,
  TURN_BANNER_MS: 1500,
  TURN_PALETTE_MS: 90,
  TURN_FLASH_MS: 380,
  VICTORY_LETTERING_MS: 4670,
  VICTORY_BURST_MS: 1370,
  VICTORY_PRIZE_MS: 5600,
  VICTORY_WIPE_MS: 470,
  VICTORY_VICTORY_MS: 6900,
  VICTORY_VANISH_MS: 500,
  /** Altura visible por frame del card flip (medida, no ajustada). */
  CARD_FLIP_HEIGHT: [1, 0.968, 0.887, 0.758, 0, 0.758, 0.887, 0.968, 1] as const,
} as const;

/** Aritmética pura del payout de daño (port literal de LpRoll.kt). */
export const LpRoll = {
  HOLD_MS: 2550,
  TICK_MS: 40,
  step(remaining: number): number {
    return remaining >= 100 ? 100 : Math.floor((remaining + 1) / 2);
  },
  remainingAfter(amount: number, ticks: number): number {
    let left = Math.max(0, amount);
    let n = ticks;
    while (n > 0 && left > 0) { left -= this.step(left); n--; }
    return Math.max(0, left);
  },
  ticksToFinish(amount: number): number {
    let left = Math.max(0, amount);
    let n = 0;
    while (left > 0) { left -= this.step(left); n++; }
    return n;
  },
  durationMs(amount: number): number {
    return this.ticksToFinish(amount) * this.TICK_MS;
  },
} as const;

/** Evento mínimo que el motor de duelo empuja al sink aditivo. */
export interface FxEvent {
  kind: FxKind;
  /** Asiento 0 (jugador humano / playerGame) o 1 (rival). */
  side?: number;
  /** Zona 0..4 para FX por zona. */
  zone?: number;
  /** Zonas sacrificadas en un Tribute (duel/effect/sacrifice.txt). */
  zones?: number[];
  /** El efecto visual se dibuja pero otro evento aporta el audio (ej. dados). */
  silent?: boolean;
  /** Zona destino de un ataque. */
  toZone?: number;
  /** Materiales de una fusión (ids de carta). */
  materials?: number[];
  cardId?: number;
  /** Daño / LP del evento (Battle, LpRoll). */
  amount?: number;
  /** Ataque directo: el original superpone `attack.wav` al cue de daño. */
  direct?: boolean;
  /** Texto libre: nombre de fase, turno, etc. */
  text?: string;
  phase?: number;
  /** Fase previa: si falta o es distinta hay cambio real de fase. */
  prevPhase?: number | null;
  destroyed?: boolean;
  attackerAlive?: boolean;
  /** Ruta de arte del cut-in relativa a fx/ (null ⇒ sin bust, fallback). */
  art?: string;
  /** Escena por capas del original (sustituye al busto único cuando existe). */
  sceneKey?: string;
  sceneIndex?: number;
  /** Voz del recorte (CutInPresenter.damageVoice/opponentVoice); sustituye a ikenie. */
  voice?: string;
  /** Sólo voz (CutInPresenter.kt:200-209): sin arte, duración 0, no bloquea. */
  voiceOnly?: boolean;
  /** Radio del anillo de estrellas del Set, elegido una vez al armarlo. */
  starRadius?: number;
  /** Geometría nativa del cut-in en el marco 800x600 (si falta: 320x240 centro). */
  cutX?: number;
  cutY?: number;
  cutW?: number;
  cutH?: number;
  /** Para CardFlip: si se revela (true) o se cubre (false). Default true. */
  faceUp?: boolean;
}

/** Ancla semántica: ui.ts la resuelve a píxeles virtuales 800×600. */
export type FxAnchor =
  | { kind: 'zone'; side: number; zone: number; row?: 'monster' | 'st' }
  | { kind: 'center' }
  | { kind: 'lp'; side: number }
  | { kind: 'point'; x: number; y: number };

/** Operación de dibujo data-only. Sin píxeles, sin canvas. */
export interface FxDraw {
  op: 'sprite' | 'text' | 'rect';
  /** Ruta relativa a assets/<game>/fx/ (sprite); ausente ⇒ fallback en UI. */
  asset?: string;
  text?: string;
  color?: string;
  cardId?: number;
  anchor: FxAnchor;
  dx: number;
  dy: number;
  w: number;
  h: number;
  /** 0..1 */
  alpha: number;
  z: number;
  rotation?: number;
  faceUp?: boolean;
  /** Exodia: fracción revelada de arriba abajo (0..1) para el wipe de la carta. */
  revealH?: number;
  /** Región de origen: y inicial (px de la imagen) para el scroll del arcoíris. */
  srcY?: number;
  /** Alto de la región de origen en px de la imagen (por defecto `h`). */
  srcH?: number;
  /** Lámina horizontal: frame y ancho de frame en píxeles de la imagen original. */
  frame?: number;
  sheetW?: number;
}

interface Timeline {
  kind: FxKind;
  ev: FxEvent;
  startMs: number;
}

const CENTRE: FxAnchor = { kind: 'center' };

// Centros de zona en el marco virtual 800x600 (ui.ts ZONE_*/MY_MON_TOP).
// BattleFxPresenter/DuelView.kt necesitan el destino del golpe en coordenadas
// del marco para lanzar la espada; el ancla de ui.ts resuelve los píxeles.
const ZONE_X0_V = 330;
const ZONE_W_V = 77.4;
const ZONE_H_V = 96;
const MY_MON_TOP_V = 307;
const OPP_MON_TOP_V = 189;
const DIRECT_TARGET_X = 512;
const DIRECT_TARGET_Y = 62;

function zoneCentre(side: number, zone: number): { x: number; y: number } {
  return {
    x: ZONE_X0_V + Math.max(0, Math.min(4, zone)) * ZONE_W_V + ZONE_W_V / 2,
    y: (side === 0 ? MY_MON_TOP_V : OPP_MON_TOP_V) + ZONE_H_V / 2,
  };
}

function zoneAnchor(ev: FxEvent, row: 'monster' | 'st' = 'monster'): FxAnchor {
  return { kind: 'zone', side: ev.side ?? 0, zone: ev.zone ?? 0, row };
}
function lpAnchor(ev: FxEvent): FxAnchor {
  return { kind: 'lp', side: ev.side ?? 0 };
}

function mk(op: FxDraw['op'], ev: FxEvent, anchor: FxAnchor, over: Partial<FxDraw> = {}): FxDraw {
  return { op, anchor, dx: 0, dy: 0, w: 0, h: 0, alpha: 1, z: 0, cardId: ev.cardId, ...over };
}

/** Tabla de coseno del original (5325a0): int(cos(i*pi/256) * 65536), truncada por 585f5c. */
const COS_FX: readonly number[] = Array.from({ length: 512 }, (_, i) => Math.trunc(Math.cos((i * Math.PI) / 256) * 65536));
const cosFx = (angle: number): number => COS_FX[angle & 511];

/** Native sizes of expl1..7, the same in the three games. */
const EXPL_SIZES = [164, 90, 114, 140, 160, 162, 196];

function explosionOps(ev: FxEvent, anchor: FxAnchor, ms: number, z: number): FxDraw[] {
  return explosionLayers(Math.floor(ms / FX.BATTLE_EXPL_FRAME_MS)).map((l) => mk('sprite', ev, anchor, {
    asset: `effect/expl${l.frame + 1}.png`, w: EXPL_SIZES[l.frame] * l.scale, h: EXPL_SIZES[l.frame] * l.scale,
    rotation: l.angle, alpha: l.alpha, z,
  }));
}

function heightAt(frames: number): number {
  const t = Math.max(0, Math.min(FX.CARD_FLIP_FRAMES, frames));
  const lo = Math.min(FX.CARD_FLIP_FRAMES - 1, Math.floor(t));
  const frac = t - lo;
  const h = FX.CARD_FLIP_HEIGHT;
  return h[lo] + (h[lo + 1] - h[lo]) * frac;
}

function durationOf(kind: FxKind, ev: FxEvent): number {
  switch (kind) {
    case 'Fusion': return 0; // audio-only; el motor lo drena igual que los demás
    case 'Reborn': return 0; // audio-only; mismo drenaje que Fusion
    case 'FusionFx': return FusionFxTimeline.TOTAL_MS;
    case 'Activate': return FX.ACTIVATE_TICKS * FX.TICK_MS;
    case 'Set': return FX.SET_TICKS * FX.TICK_MS;
    case 'Tribute': return FX.SET_TICKS * FX.TICK_MS;
    case 'Dice': return DICE_TICKS * DICE_TICK_MS; // ~4.3 s (128 ticks @30 Hz, animations.md:367)
    case 'Vija': return VIJA_TICKS * VIJA_TICK_MS; // duración inferida (ver vija-fx.ts)
    case 'Shuffle': return FX.SHUFFLE_TICKS * FX.TICK_MS;
    case 'SpecialSummon': return FX.SPECIAL_SUMMON_FRAMES * FX.TICK_MS;
    case 'Summon': return FX.SUMMON_FRAMES * FX.TICK_MS;
    case 'Battle': {
      // La acción (espada + impacto) dura los ticks medidos por REA, pero la
      // cifra sigue en pantalla mientras el contador de LP baja (como en
      // BattleFxPresenter.endMs de Android / animations.md:109-112).
      const action = FX.BATTLE_SWORD_MS + (ev.toZone !== undefined
        ? FX.BATTLE_RESULT_TICKS_MONSTER : FX.BATTLE_RESULT_TICKS_DIRECT) * FX.TICK_MS;
      const numberDelay = FX.BATTLE_SWORD_MS + (ev.toZone !== undefined
        ? FX.BATTLE_NUMBER_DELAY_MONSTER_MS : FX.BATTLE_NUMBER_DELAY_DIRECT_MS);
      return Math.max(action, numberDelay + LpRoll.HOLD_MS + LpRoll.durationMs(ev.amount ?? 0));
    }
    case 'Destroy': return FX.BATTLE_EXPL_FRAMES * FX.BATTLE_EXPL_FRAME_MS;
    case 'CardFlip': return FX.CARD_FLIP_DURATION_MS;
    case 'Flip': return FX.FLIP_FRAMES * FX.FLIP_FRAME_MS;
    case 'PhaseBanner': return FX.PHASE_BANNER_MS;
    case 'TurnBanner': return FX.TURN_BANNER_MS;
    // +1 tick: el frame final (-0) debe emitirse antes de retirar el timeline.
    case 'LpRoll': return LpRoll.HOLD_MS + LpRoll.durationMs(ev.amount ?? 0) + LpRoll.TICK_MS;
    case 'Victory': return FX.VICTORY_LETTERING_MS + FX.VICTORY_BURST_MS + FX.VICTORY_PRIZE_MS
      + FX.VICTORY_WIPE_MS + FX.VICTORY_VICTORY_MS + FX.VICTORY_VANISH_MS;
    case 'Exodia': return ExodiaT.TOTAL_MS;
    // D4: el exe dimensiona el cut-in según la duración de su voz
    // (FUN_0040d680: voiceMs/33 ticks, +8/tick a 30Hz, piso 32 ticks).
    // Los eventos de reacción traen `voice`; los de invocación no y usan
    // el valor medido del port.
    case 'CutIn': return ev.voiceOnly === true ? 0
      : (cutInDurationMs(ev.voice ?? undefined) ?? FX.CUTIN_SUMMON_MS);
    case 'Grave': return 0;
  }
}

function emit(tl: Timeline, age: number): FxDraw[] {
  const { kind, ev } = tl;
  const a = zoneAnchor(ev);
  const p = Math.max(0, age);
  switch (kind) {
    case 'Fusion': return []; // audio-only, sin dibujo
    case 'Reborn': return []; // audio-only, sin sprite (el arte lo dibuja SpecialSummon)
    case 'FusionFx': {
      const ops: FxDraw[] = [];
      const f = fusionFrame(age, 400, 300, (ev.materials ?? []).map((id) => ({
        id, x: 400, y: 300, w: 50, h: 72, // origen: el motor no publica rects
      })));
      if (!f) return ops;
      f.cards.forEach((c, i) => ops.push(mk('sprite', ev, { kind: 'point', x: c.cx, y: c.cy }, {
        cardId: c.id, w: c.w, h: c.h, alpha: c.alpha, z: 15 + i,
      })));
      if (f.uzuAlpha > 0) ops.push(mk('sprite', ev, { kind: 'point', x: 400, y: 300 }, {
        asset: 'effect/fusion_uzu.png', w: 274 * f.uzuScale, h: 274 * f.uzuScale, alpha: f.uzuAlpha, z: 21,
      }));
      if (f.sparkle >= 0) ops.push(mk('sprite', ev, { kind: 'point', x: 400, y: 300 }, {
        asset: `effect/fu_kira_a${(f.sparkle % 3) + 1}.png`, w: 60, h: 60, alpha: 0.9, z: 22,
      }));
      if (f.circleAlpha > 0) ops.push(mk('sprite', ev, { kind: 'point', x: 400, y: 300 }, {
        asset: 'effect/fusion_cir.png', w: 194 * f.circleScale, h: 194 * f.circleScale, alpha: f.circleAlpha, z: 23,
      }));
      return ops;
    }
    case 'Activate': {
      const tick = Math.min(FX.ACTIVATE_TICKS - 1, Math.floor(p / FX.TICK_MS));
      const counter = -0x80 + 0x10 * tick; // -128 .. +256
      const index = ((counter - 0x80) & 0x1ff) / (2 * Math.PI);
      const scale = Math.max(0, Math.cos(index * 2 * Math.PI / 512));
      const alpha = Math.min(1, scale);
      const suffix = ev.side === 1 ? 'b' : 'y';
      const off = 26 * (1 - Math.min(1, tick / 16));
      return [
        mk('sprite', ev, CENTRE, { asset: `effect/kouka_ue_${suffix}.png`, dx: 0, dy: -70 + off, w: 164, h: 164, alpha, z: 10 }),
        mk('sprite', ev, CENTRE, { asset: `effect/kouka_sita_${suffix}.png`, dx: 0, dy: 70 - off, w: 164, h: 164, alpha, z: 10 }),
      ];
    }
    case 'Set': {
      // SetFxPresenter.kt:64-83 (exe 0x4390d0): el flash se ESCALA sobre el
      // centro de la zona con la envolvente coseno; las 8 estrellas quedan en
      // un anillo fijo de radio elegido una vez al armar el Set.
      const tick = Math.min(FX.SET_TICKS - 1, Math.floor(p / FX.TICK_MS));
      const counter = setFxCounter(tick) ?? SET_ALIVE_MAX;
      const { size, alpha } = setFxEnvelope(counter);
      const suffix = ev.side === 1 ? 'b' : 'y';
      const ops: FxDraw[] = [];
      if (size > 0) {
        const scale = size / SET_FLASH_ART_W;
        ops.push(mk('sprite', ev, a, {
          asset: `effect/eff_set_${suffix}.png`,
          w: SET_FLASH_ART_W * scale, h: SET_FLASH_ART_H * scale, alpha, z: 10,
        }));
      }
      const radius = ev.starRadius ?? setFxStarRadius(SET_RADIUS_MIN / 32);
      for (const [i, star] of setFxStars(radius).entries()) {
        ops.push(mk('sprite', ev, a, {
          asset: `effect/eff_star${i % 2}_${suffix}.png`,
          dx: star.x, dy: star.y, w: SET_STAR_W, h: SET_STAR_H, alpha, z: 11,
        }));
      }
      return ops;
    }
    case 'Tribute': {
      // sacrifice.txt (exe): card_pika_h + eff_set_y + eff_star0/1_y. The
      // constructor FUN_004650d0 uses the same cos envelope and radius
      // (rand&0x1f)+0x10 as the Set flash, so the same model applies.
      const tick = Math.min(FX.SET_TICKS - 1, Math.floor(p / FX.TICK_MS));
      const counter = setFxCounter(tick) ?? SET_ALIVE_MAX;
      const { size, alpha } = setFxEnvelope(counter);
      const radius = ev.starRadius ?? setFxStarRadius(SET_RADIUS_MIN / 32);
      const ops: FxDraw[] = [];
      for (const z of ev.zones ?? [0]) {
        const za: FxAnchor = { kind: 'zone', side: ev.side ?? 0, zone: z };
        ops.push(mk('sprite', ev, za, { asset: 'effect/card_pika_h.png', w: 60, h: 84, alpha, z: 9 }));
        if (size > 0) {
          const scale = size / SET_FLASH_ART_W;
          ops.push(mk('sprite', ev, za, {
            asset: `effect/eff_set_${ev.side === 1 ? 'b' : 'y'}.png`,
            w: SET_FLASH_ART_W * scale, h: SET_FLASH_ART_H * scale, alpha, z: 10,
          }));
        }
        for (const [i, star] of setFxStars(radius).entries()) {
          ops.push(mk('sprite', ev, za, {
            asset: `effect/eff_star${i % 2}_${ev.side === 1 ? 'b' : 'y'}.png`,
            dx: star.x, dy: star.y, w: SET_STAR_W, h: SET_STAR_H, alpha, z: 11,
          }));
        }
      }
      return ops;
    }
    case 'Dice': {
      // Aproximación estructural: ver dice-fx.ts. Timing y frames del manifest
      // del exe; posiciones y reparto inferidos (documentado allí).
      const tick = Math.min(DICE_TICKS - 1, Math.floor(p / DICE_TICK_MS));
      const result = Math.max(1, Math.min(6, ev.amount ?? 1));
      return diceFrame(tick, [1], result).map((op) => {
        const sheet = dieSheet(op);
        return mk('sprite', ev, { kind: 'point', x: op.x + op.w / 2, y: op.y + op.h / 2 }, {
          asset: sheet.asset, frame: sheet.frame, sheetW: sheet.sheetW,
          w: op.w, h: op.h, alpha: op.alpha, z: 12,
        });
      });
    }
    case 'Vija': {
      // Aproximación: capas y anchos del script vija.txt, posición por zona
      // decodificada del ctor; avance de frames inferido (ver vija-fx.ts).
      const tick = Math.min(VIJA_TICKS - 1, Math.floor(p / VIJA_TICK_MS));
      return vijaFrame(tick, ev.zones ?? []).map((op) =>
        mk('sprite', ev, { kind: 'point', x: op.x + op.w / 2, y: op.y + op.h / 2 }, {
          asset: op.asset, frame: op.frame, sheetW: op.sheetW,
          w: op.w, h: op.h, alpha: op.alpha, z: 13,
        }));
    }
    case 'Shuffle': {
      const tick = Math.min(FX.SHUFFLE_TICKS - 1, Math.floor(p / FX.TICK_MS));
      const counter = Math.min(0x144, FX.TICK_MS * 0 + 8 * tick);
      const frame = ((counter >> 3) % 5) + 1;
      const alpha = counter < 0x40 || counter > 0x100 ? 0.65 : 1;
      return [
        mk('sprite', ev, CENTRE, { asset: `effect/deck_shuf${frame}.png`, w: 120, h: 160, alpha, z: 10 }),
        mk('sprite', ev, CENTRE, { asset: 'effect/deck_shuf_waku_i.png', w: 140, h: 180, alpha: 0.9, z: 9 }),
      ];
    }
    case 'SpecialSummon': {
      const counter = Math.floor(p / FX.TICK_MS) * 8;
      const frame = (counter >> 4) & 3;
      const alpha = Math.max(0, Math.cos((frame / 4) * Math.PI / 2));
      return [
        mk('sprite', ev, a, { asset: `effect/sp_sum_a${frame + 1}.png`, w: 96, h: 128, alpha, z: 10 }),
        mk('sprite', ev, a, { asset: `effect/sp_sum_d${frame + 1}.png`, w: 96, h: 128, alpha: alpha * 0.8, z: 11 }),
      ];
    }
    case 'Summon': {
      // Réplica del dibujo original (reference `duel_basic_effects.gd _summon`,
      // contador +8 por tick): fase 1 la CARTA hace zoom-desvanecido desde
      // FIELD_SIZE; fase 2 el arcoíris scrollea por región vertical.
      const counter = Math.min(256, Math.floor(p / FX.TICK_MS) * 8);
      const a = { kind: 'zone', side: ev.side ?? 0, zone: ev.zone ?? 0, row: 'monster' } as FxAnchor;
      if (counter <= 64) {
        const scale = (counter + 64) * 256;
        const alpha = Math.max(0, Math.min(256, cosFx(counter + 56) >> 8)) / 256;
        return [mk('sprite', ev, a, {
          asset: '@card', w: (200 * scale) / 65536, h: (290 * scale) / 65536, alpha, z: 10,
        })];
      }
      const alpha = Math.max(0, Math.min(255, (cosFx(counter - 160) * 3) >> 10)) / 256;
      // eff_rainbow.png es 100x94: ventana de 50x72 scrolleando y=(counter*5/8)%94,
      // partida en dos dibujos cuando la ventana da la vuelta.
      const imageH = 94;
      const srcY = Math.floor((counter * 5) / 8) % imageH;
      const firstH = Math.min(72, imageH - srcY);
      const ops: FxDraw[] = [
        mk('sprite', ev, a, { asset: 'effect/eff_rainbow.png', w: 50, h: firstH, srcY, srcH: firstH, dy: -36 + firstH / 2, alpha, z: 10 }),
      ];
      if (firstH < 72) {
        const remaining = 72 - firstH;
        ops.push(mk('sprite', ev, a, { asset: 'effect/eff_rainbow.png', w: 50, h: remaining, srcY: 0, srcH: remaining, dy: -36 + firstH + remaining / 2, alpha, z: 10 }));
      }
      return ops;
    }
    case 'Battle': {
      const ops: FxDraw[] = [];
      const impactStart = FX.BATTLE_SWORD_MS;
      const explStart = impactStart + FX.BATTLE_IMPACT_MS;
      const attackerSide = ev.side ?? 0;
      const victimSide = 1 - attackerSide;
      const direct = ev.toZone === undefined || ev.toZone < 0;
      // DuelView.kt:588-598: ataque directo golpea el borde superior rival.
      const targetPoint = direct
        ? { x: DIRECT_TARGET_X, y: victimSide === 1 ? DIRECT_TARGET_Y : 600 - DIRECT_TARGET_Y }
        : zoneCentre(victimSide, ev.toZone ?? 0);
      const targetAnchor: FxAnchor = direct
        ? { kind: 'point', x: targetPoint.x, y: targetPoint.y }
        : { kind: 'zone', side: victimSide, zone: Math.max(0, Math.min(4, ev.toZone ?? 0)), row: 'monster' };
      // Réplica del ataque original (reference `_attack`, contador +16/tick):
      // fase 1 giro en el origen, fase 2 vuelo cosenoidal, fase 3 impacto.
      const counter = Math.floor(p / FX.TICK_MS) * 16;
      const toRad = (v: number) => (v * Math.PI * 2) / 512;
      const from = zoneCentre(attackerSide, ev.zone ?? 0);
      const direction = { x: targetPoint.x - from.x, y: targetPoint.y - from.y };
      const angle = Math.trunc((Math.atan2(direction.x, -direction.y) * 256) / Math.PI);
      if (counter <= 128) {
          let initial = 0;
          let difference = angle;
          if (victimSide === 0) {
            initial = 256;
            difference = Math.trunc((-Math.atan2(direction.x, direction.y) * 256) / Math.PI);
          }
          ops.push(mk('sprite', ev, a, {
            asset: 'effect/atk_icon.png', w: 42, h: 85.2, alpha: 1, z: 12,
            rotation: toRad(initial + Math.trunc((difference * counter) / 128)),
          }));
        } else if (counter < 256) {
          const weight = 256 - (cosFx(counter - 128) >> 8);
          const px = from.x + Math.trunc(((targetPoint.x - from.x) * weight) / 256);
          const py = from.y + Math.trunc(((targetPoint.y - from.y) * weight) / 256);
          ops.push(mk('sprite', ev, { kind: 'point', x: px, y: py }, {
            asset: 'effect/atk_icon.png', w: 42, h: 85.2, alpha: 1, z: 12, rotation: toRad(angle),
          }));
        } else if (counter < 512) {
          // Fase 3 (contador 256..512): atk_eff crece y el ícono final aparece.
          const alpha = Math.max(0, (512 - counter) * 2) / 256;
          const grow = (counter - 256) / 128; // escala 0..2 del tamaño nativo 80x80
          ops.push(mk('sprite', ev, targetAnchor, { asset: 'effect/atk_eff.png', w: 80 * grow, h: 80 * grow, alpha, z: 12 }));
          ops.push(mk('sprite', ev, targetAnchor, { asset: 'effect/atk_icon2.png', w: 42, h: 85.2, alpha, rotation: toRad(angle), z: 12 }));
        }
      const dmg = ev.amount ?? 0;
      const numberDelay = FX.BATTLE_SWORD_MS + (direct
        ? FX.BATTLE_NUMBER_DELAY_DIRECT_MS : FX.BATTLE_NUMBER_DELAY_MONSTER_MS);
      if (p >= numberDelay && dmg > 0) {
        const numberIn = Math.min(1, (p - numberDelay) / FX.BATTLE_TUMBLE_MS);
        // DuelView.kt:625-632 — el número del ataque directo va arriba, no
        // sobre el monstruo propio (antes se dibujaba en la zona del atacante).
        const numberAnchor: FxAnchor = direct
          ? { kind: 'point', x: 528, y: victimSide === 1 ? 135 : 600 - 135 }
          : targetAnchor;
        ops.push(mk('text', ev, numberAnchor, {
          text: `-${dmg}`, color: '#ff3b30', alpha: numberIn, z: 14,
        }));
      }
      if (ev.destroyed && p >= explStart) {
        ops.push(...explosionOps(ev, targetAnchor, p - explStart, 13));
      }
      if (ops.length === 0 && p < impactStart) {
        ops.push(mk('sprite', ev, a, { asset: 'effect/atk_icon.png', w: 42, h: 85.2, alpha: 0.6, z: 12 }));
      }
      return ops;
    }
    case 'Destroy': {
      return explosionOps(ev, a, p, 12);
    }
    case 'Flip': {
      // Audio-only: el volteo visual ya lo dibuja `CardFlip`, que replica el
      // squash medido por CardFlipPresenter.kt desde captura de dispositivo.
      // Las hojas `effect/pha_*` no existen en los bundles y antes dejaban un
      // rectángulo de fallback superpuesto a la carta.
      return [];
    }
    case 'CardFlip': {
      const frames = p / (1000 / FX.CARD_FLIP_FPS);
      const height = heightAt(frames);
      const front = ev.faceUp === false ? frames < FX.CARD_FLIP_FRAMES / 2 : frames >= FX.CARD_FLIP_FRAMES / 2;
      // The Android port squashes the REAL card bitmap (DuelView.kt:557-562).
      // The old rect + 'FACE'/'BACK' text placeholder is gone: draw the card
      // art, or its back while it is still face-down.
      return [
        mk('sprite', ev, a, {
          asset: front ? '@card' : 'cards/back.png', cardId: ev.cardId,
          w: 50, h: 96 * height, alpha: 1, z: 12, faceUp: front,
        }),
      ];
    }
    case 'PhaseBanner': {
      // El original muestra SOLO el arte de fase (chrome/phase_*, dibujado por
      // renderDuel a 1500ms). Este evento existe para sonar `battle_turn`;
      // emitir un rect/texto acá duplicaba el banner ("BattleBattle Phase").
      return [];
    }
    case 'TurnBanner': {
      // Audio-only: el original dibuja el rótulo "TURNO DEL SIGUIENTE JUGADOR"
      // y la banda azul con TurnBannerPresenter (ui.ts), no un rect con el
      // nombre del jugador. El evento se conserva para sonar `turn_change`.
      return [];
    }
    case 'LpRoll': {
      const ticks = p > LpRoll.HOLD_MS ? Math.floor((p - LpRoll.HOLD_MS) / LpRoll.TICK_MS) : 0;
      const remaining = LpRoll.remainingAfter(ev.amount ?? 0, ticks);
      return [mk('text', ev, lpAnchor(ev), { text: `-${remaining}`, color: '#ff3b30', alpha: 1, z: 22 })];
    }
    case 'Victory':
      // La secuencia nativa la dibuja ui.ts (drawVictorySequence) con el
      // arte win/lose/draw del original; aquí no hay texto de fallback.
      return [];
    case 'CutIn': {
      // Voz sin escena (CutInPresenter.kt:200-209): no dibuja nada.
      if (ev.voiceOnly === true) return [];
      const ops: FxDraw[] = [];
      const scene = ev.sceneKey
        ? cutInScene('yugi', ev.sceneKey as 'summon' | 'reaction_o' | 'reaction_d' | 'activate', ev.sceneIndex ?? 0)
        : null;
      if (scene) {
        scene.layers.forEach((layer, i) => {
          const asset = cutInLayerAt(layer, age);
          // CutInOverlay.renderScene: las capas entran deslizando desde la
          // derecha (800 - x) salvo la de ancho completo, que hace fade.
          const fullWidth = layer.x === 0;
          const enter = Math.min(1, age / 350);
          const slide = fullWidth ? 0 : (800 - layer.x) * (1 - enter);
          ops.push(mk('sprite', ev, { kind: 'point', x: layer.x, y: layer.y }, {
            asset: `bust_up/${asset}.png`, dx: slide, w: 0, h: 0,
            alpha: fullWidth ? enter : 1, z: 15 + i,
          }));
        });
        return ops;
      }
      if (ev.art) {
        const anchor: FxAnchor = ev.cutX !== undefined && ev.cutY !== undefined
          ? { kind: 'point', x: ev.cutX, y: ev.cutY }
          : CENTRE;
        ops.push(mk('sprite', ev, anchor, {
          asset: ev.art, w: ev.cutW ?? 320, h: ev.cutH ?? 240, alpha: 1, z: 15,
        }));
      } else {
        ops.push(mk('rect', ev, CENTRE, { color: '#3E3EFF', w: 320, h: 240, alpha: 0.5, z: 15 }));
      }
      if (ev.amount !== undefined && ev.amount > 0) {
        ops.push(mk('text', ev, CENTRE, { text: `-${ev.amount}`, color: '#ff3b30', alpha: 1, z: 16 }));
      }
      return ops;
    }
    case 'Exodia': {
      const ops: FxDraw[] = [];
      const t = age;
      const darken = ExodiaT.MAX_DIM * Math.min(1, t / ExodiaT.DIM_IN_TO);
      ops.push(mk('rect', ev, { kind: 'center' }, {
        color: `rgba(0,0,0,${darken.toFixed(3)})`, w: 800, h: 600, alpha: 1, z: 30,
      }));
      // Cinco piezas: la cabeza primero y una cada 0.5s. Primero el brillo
      // blanco (card_hikari), luego la carta real con wipe arriba-abajo.
      const ca = cardsAlpha(t);
      const rv = reveal(t);
      if (ca > 0) {
        ExodiaT.PIECE_IDS.forEach((id, i) => {
          if (!popped(t, i)) return;
          const [x, y] = ExodiaT.CARD_CENTRES[i];
          if (rv > 0) {
            ops.push(mk('sprite', ev, { kind: 'point', x, y }, {
              asset: '@card', cardId: id, w: 100, h: 146,
              alpha: ca, revealH: rv, z: 31 + i,
            }));
          }
          if (rv < 1) {
            ops.push(mk('sprite', ev, { kind: 'point', x, y }, {
              asset: 'exodia/card_hikari.png', w: 100, h: 146, alpha: ca, z: 32 + i,
            }));
          }
        });
      }
      // Exodia dorado: dos estados (brazos cerrados/abiertos) + orbe.
      if (artAlpha(t) > 0) {
        const open = armsOpen(t);
        const parts = open
          ? [['exodia/exo_face3', 400, 178], ['exodia/exo_arm3', 400 - 233, 315], ['exodia/exo_arml3', 400 + 233, 315]]
          : [['exodia/exo_face1', 400, 178], ['exodia/exo_arm1', 400 - 167, 289], ['exodia/exo_arml1', 400 + 167, 289]];
        for (const [asset, x, y] of parts) {
          ops.push(mk('sprite', ev, { kind: 'point', x: x as number, y: y as number }, {
            asset: `${asset}.png`, w: 0, h: 0, alpha: artAlpha(t), z: 37,
          }));
        }
        const s = ballScale(t);
        ops.push(mk('sprite', ev, { kind: 'point', x: 400, y: 409 }, {
          asset: 'exodia/exo_ball.png', w: 60 * s, h: 60 * s, alpha: artAlpha(t), z: 38,
        }));
      }
      if (whiteAlpha(t) > 0) {
        const band = whiteBand(t);
        ops.push(mk('rect', ev, { kind: 'center' }, {
          color: '#ffffff', w: 800, h: 600 * band, alpha: 1, z: 39,
        }));
      }
      return ops;
    }
    case 'Grave':
      return [];
  }
}

/** Cola de FX reloj. Una instancia por duelo, alimentada por duel.fxEvents. */
export class FxSystem {
  /** true mientras dure una secuencia de victoria (el UI puede gatear input). */
  blocking = false;

  private slots = new Map<string, Timeline>();
  private cutIn: Timeline | null = null;
  private cutInPending: FxEvent | null = null;
  private lastBustAt = -Infinity;
  private timeMs = 0;

  get active(): boolean {
    return this.slots.size > 0 || this.cutIn !== null || this.cutInPending !== null;
  }

  /** The attacker of the battle on screen (the reference skips its idle sword while it attacks). */
  get battlingZone(): { side: number; zone: number } | null {
    const ev = this.slots.get('Battle')?.ev;
    return ev ? { side: ev.side ?? 0, zone: ev.zone ?? 0 } : null;
  }

  enqueue(ev: FxEvent): void {
    if (ev.kind === 'Grave') return; // grave tracking ya vive en el motor
    if (ev.kind === 'PhaseBanner' && ev.prevPhase != null && ev.prevPhase === ev.phase) return;
    const policy = FX_POLICY[ev.kind];
    const tl: Timeline = { kind: ev.kind, ev, startMs: this.timeMs };
    if (policy === 'cutIn') {
      const since = this.timeMs - this.lastBustAt;
      if (this.cutIn === null && since >= FX.CUTIN_MIN_BUST_INTERVAL_MS) {
        this.cutIn = tl;
        this.lastBustAt = this.timeMs;
        this.cutInPending = null;
      } else {
        // Rate-limited: se descartan intermedios, se conserva el ÚLTIMO.
        this.cutInPending = ev;
      }
      return;
    }
    if (policy === 'victory') {
      this.slots.set('victory', tl);
      this.blocking = true;
      return;
    }
    if (policy === 'perZone') {
      this.slots.set(`${ev.kind}:${ev.side ?? 0}:${ev.zone ?? 0}`, tl);
      return;
    }
    this.slots.set(ev.kind, tl);
  }

  advance(dtMs: number): FxDraw[] {
    this.timeMs += Math.max(0, dtMs);
    const ops: FxDraw[] = [];

    for (const [key, tl] of this.slots) {
      const age = this.timeMs - tl.startMs;
      if (age >= durationOf(tl.kind, tl.ev)) {
        this.slots.delete(key);
        if (tl.kind === 'Victory') this.blocking = false;
        continue;
      }
      ops.push(...emit(tl, age));
    }

    if (this.cutIn) {
      const age = this.timeMs - this.cutIn.startMs;
      if (age >= durationOf('CutIn', this.cutIn.ev)) this.cutIn = null;
      else ops.push(...emit(this.cutIn, age));
    }
    // Descarga del pending cuando el slot se libera y la ventana expiró.
    if (this.cutIn === null && this.cutInPending !== null
        && this.timeMs - this.lastBustAt >= FX.CUTIN_MIN_BUST_INTERVAL_MS) {
      this.cutIn = { kind: 'CutIn', ev: this.cutInPending, startMs: this.timeMs };
      this.lastBustAt = this.timeMs;
      this.cutInPending = null;
      ops.push(...emit(this.cutIn, 0));
    }

    ops.sort((a, b) => a.z - b.z);
    return ops;
  }

  reset(): void {
    this.slots.clear();
    this.cutIn = null;
    this.cutInPending = null;
    this.lastBustAt = -Infinity;
    this.timeMs = 0;
    this.blocking = false;
  }
}
