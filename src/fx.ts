// T31 bloque 2 — motor de efectos de duelo en TypeScript puro.
// Port de los 15 presenters de reloj de power-of-chaos-android/ui/*.kt.
// SIN canvas/DOM: enqueue(events) → advance(dtMs) emite FxDraw data-only;
// ui.ts decide cómo rasterizarlos y cómo hacer fallback si falta el arte.
// Sonido: sin audio system en web ⇒ visual-only (documentado).

export type FxKind =
  | 'Activate' | 'CutIn' | 'Battle' | 'Destroy' | 'Flip' | 'Set' | 'Shuffle'
  | 'SpecialSummon' | 'Summon' | 'Victory' | 'CardFlip' | 'PhaseBanner'
  | 'TurnBanner' | 'LpRoll' | 'Grave';

export const FX_KINDS: readonly FxKind[] = [
  'Activate', 'CutIn', 'Battle', 'Destroy', 'Flip', 'Set', 'Shuffle',
  'SpecialSummon', 'Summon', 'Victory', 'CardFlip', 'PhaseBanner',
  'TurnBanner', 'LpRoll', 'Grave',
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
  'effect/eff_star0_y.png', 'effect/eff_star0_b.png',
  'effect/eff_star1_y.png', 'effect/eff_star1_b.png',
  ...[1, 2, 3, 4, 5].map((n) => `effect/deck_shuf${n}.png`),
  'effect/deck_shuf_waku_i.png',
  ...[1, 2, 3, 4].flatMap((n) => [`effect/sp_sum_a${n}.png`, `effect/sp_sum_d${n}.png`]),
  'effect/eff_rainbow.png',
  'effect/atk_icon.png', 'effect/atk_eff.png',
  // Data.dat: duel/card/yaji_{ue,sita}{1,2}.bmp — 矢印↑/↓ del original.
  'card/yaji_ue1.png', 'card/yaji_ue2.png',
  'card/yaji_sita1.png', 'card/yaji_sita2.png',
  ...[1, 2, 3, 4, 5, 6, 7].map((n) => `effect/expl${n}.png`),
];

export type FxPolicy = 'single' | 'perZone' | 'cutIn' | 'victory' | 'noop';

/** Política de cola por clase, portada de la semántica de los presenters. */
export const FX_POLICY: Readonly<Record<FxKind, FxPolicy>> = {
  Activate: 'single', Set: 'single', Shuffle: 'single', SpecialSummon: 'single',
  Summon: 'single', Battle: 'single', Flip: 'single',
  PhaseBanner: 'single', TurnBanner: 'single', LpRoll: 'single',
  Destroy: 'perZone', CardFlip: 'perZone',
  CutIn: 'cutIn', Victory: 'victory', Grave: 'noop',
};

/** Constantes medidas de los presenters (ticks de 33 ms salvo batalla/LpRoll). */
export const FX = {
  TICK_MS: 33,
  ACTIVATE_TICKS: 24,
  SET_TICKS: 21,
  SHUFFLE_TICKS: 40,
  SPECIAL_SUMMON_FRAMES: 24,
  SUMMON_FRAMES: 33,
  SUMMON_DRAW_FRAMES: 9,
  // animations.md:106 — la declaración de ataque (0x33/0x34, 24 ticks en REA)
  // muestra las flechas 0.8s antes de que salga la espada.
  BATTLE_DECLARE_MS: 800,
  BATTLE_ARROW_FRAME_MS: 400,
  BATTLE_SWORD_MS: 450,
  BATTLE_TUMBLE_MS: 400,
  // animations.md:463 — REA 0x40ccf0: 64 ticks vs monstruo, 32 directo (33ms).
  BATTLE_RESULT_TICKS_MONSTER: 64,
  BATTLE_RESULT_TICKS_DIRECT: 32,
  // animations.md:108/224 — el número aparece +1.4s tras la espada contra
  // monstruo y ~+0.8s en ataque directo.
  BATTLE_NUMBER_DELAY_MONSTER_MS: 1400,
  BATTLE_NUMBER_DELAY_DIRECT_MS: 800,
  BATTLE_IMPACT_MS: 300,
  BATTLE_EXPL_FRAME_MS: 60,
  BATTLE_EXPL_FRAMES: 7,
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
  /** Zona destino de un ataque. */
  toZone?: number;
  cardId?: number;
  /** Daño / LP del evento (Battle, LpRoll). */
  amount?: number;
  /** Texto libre: nombre de fase, turno, etc. */
  text?: string;
  phase?: number;
  /** Fase previa: si falta o es distinta hay cambio real de fase. */
  prevPhase?: number | null;
  destroyed?: boolean;
  attackerAlive?: boolean;
  /** Ruta de arte del cut-in relativa a fx/ (null ⇒ sin bust, fallback). */
  art?: string;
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

function heightAt(frames: number): number {
  const t = Math.max(0, Math.min(FX.CARD_FLIP_FRAMES, frames));
  const lo = Math.min(FX.CARD_FLIP_FRAMES - 1, Math.floor(t));
  const frac = t - lo;
  const h = FX.CARD_FLIP_HEIGHT;
  return h[lo] + (h[lo + 1] - h[lo]) * frac;
}

function durationOf(kind: FxKind, ev: FxEvent): number {
  switch (kind) {
    case 'Activate': return FX.ACTIVATE_TICKS * FX.TICK_MS;
    case 'Set': return FX.SET_TICKS * FX.TICK_MS;
    case 'Shuffle': return FX.SHUFFLE_TICKS * FX.TICK_MS;
    case 'SpecialSummon': return FX.SPECIAL_SUMMON_FRAMES * FX.TICK_MS;
    case 'Summon': return FX.SUMMON_FRAMES * FX.TICK_MS;
    case 'Battle': return FX.BATTLE_DECLARE_MS + FX.BATTLE_SWORD_MS + (ev.toZone !== undefined
      ? FX.BATTLE_RESULT_TICKS_MONSTER : FX.BATTLE_RESULT_TICKS_DIRECT) * FX.TICK_MS;
    case 'Destroy': return FX.BATTLE_EXPL_FRAMES * FX.BATTLE_EXPL_FRAME_MS;
    case 'CardFlip': return FX.CARD_FLIP_DURATION_MS;
    case 'Flip': return FX.FLIP_FRAMES * FX.FLIP_FRAME_MS;
    case 'PhaseBanner': return FX.PHASE_BANNER_MS;
    case 'TurnBanner': return FX.TURN_BANNER_MS;
    // +1 tick: el frame final (-0) debe emitirse antes de retirar el timeline.
    case 'LpRoll': return LpRoll.HOLD_MS + LpRoll.durationMs(ev.amount ?? 0) + LpRoll.TICK_MS;
    case 'Victory': return FX.VICTORY_LETTERING_MS + FX.VICTORY_BURST_MS + FX.VICTORY_PRIZE_MS
      + FX.VICTORY_WIPE_MS + FX.VICTORY_VICTORY_MS + FX.VICTORY_VANISH_MS;
    case 'CutIn': return FX.CUTIN_SUMMON_MS;
    case 'Grave': return 0;
  }
}

function emit(tl: Timeline, age: number): FxDraw[] {
  const { kind, ev } = tl;
  const a = zoneAnchor(ev);
  const p = Math.max(0, age);
  switch (kind) {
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
      const tick = Math.min(FX.SET_TICKS - 1, Math.floor(p / FX.TICK_MS));
      const counter = Math.min(0x100, 0x0c * tick);
      const rise = 176 * Math.min(1, counter / 0x100);
      const suffix = ev.side === 1 ? 'b' : 'y';
      const ops: FxDraw[] = [
        mk('sprite', ev, a, { asset: `effect/eff_set_${suffix}.png`, dy: -rise, w: 79, h: 78, alpha: 1, z: 10 }),
      ];
      for (let i = 0; i < 8; i++) {
        const ang = (i / 8) * Math.PI * 2 + counter / 0x100;
        const r = 16 + (47 - 16) * Math.min(1, counter / 0x100);
        ops.push(mk('sprite', ev, a, {
          asset: `effect/eff_star${i % 2}_${suffix}.png`,
          dx: Math.cos(ang) * r, dy: -rise / 2 + Math.sin(ang) * r,
          w: 16, h: 16, alpha: Math.min(1, counter / 0x40), z: 11,
        }));
      }
      return ops;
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
      // El frame original field-summon.png muestra el halo también sobre el
      // monstruo del jugador, así que el brillo se dibuja para ambos lados.
      const frame = Math.min(FX.SUMMON_DRAW_FRAMES - 1, Math.floor(p / FX.TICK_MS));
      const size = 64 + frame * 8;
      return [
        mk('sprite', ev, a, { asset: 'effect/eff_rainbow.png', w: size, h: size, alpha: 1 - frame / FX.SUMMON_DRAW_FRAMES, z: 10 }),
        // summon.txt trae TRES capas; las estrellas son 9x11 nativas y se
        // dibujan a tamaño original (DuelView.kt:658-660), no escaladas al arcoíris.
        mk('sprite', ev, a, { asset: 'effect/eff_star0_y.png', w: 10.8, h: 13.2, alpha: 0.9, z: 11 }),
        mk('sprite', ev, a, { asset: 'effect/eff_star1_y.png', w: 10.8, h: 13.2, alpha: 0.9, z: 12 }),
      ];
    }
    case 'Battle': {
      const ops: FxDraw[] = [];
      // Declaración: las flechas nativas 矢印↑ (atacante) / 矢印↓ (objetivo)
      // se dibujan en el hueco entre ambos monstruos durante 0.8s, antes de
      // la espada. card.txt las lista como arte de carta, no como efecto.
      if (age < FX.BATTLE_DECLARE_MS) {
        const frame = 1 + Math.floor(age / FX.BATTLE_ARROW_FRAME_MS) % 2;
        const attackerCentre = zoneCentre(ev.side ?? 0, ev.zone ?? 0);
        const victimCentre = zoneCentre(1 - (ev.side ?? 0), ev.toZone ?? 0);
        ops.push(mk('sprite', ev, { kind: 'point', x: attackerCentre.x, y: attackerCentre.y - ZONE_H_V / 2 - 12 }, {
          asset: `card/yaji_ue${frame}.png`, w: 12, h: 11, alpha: 1, z: 10,
        }));
        ops.push(mk('sprite', ev, { kind: 'point', x: victimCentre.x, y: victimCentre.y + ZONE_H_V / 2 + 12 }, {
          asset: `card/yaji_sita${frame}.png`, w: 12, h: 11, alpha: 1, z: 10,
        }));
        return ops;
      }
      const p = age - FX.BATTLE_DECLARE_MS;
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
      if (p < impactStart) {
        // BattleFxPresenter.kt:138-142 — easeOut, la espada vuela y rota.
        const t = p / FX.BATTLE_SWORD_MS;
        const ease = 1 - (1 - t) * (1 - t);
        const from = zoneCentre(attackerSide, ev.zone ?? 0);
        const dx = (targetPoint.x - from.x) * ease;
        const dy = (targetPoint.y - from.y) * ease;
        ops.push(mk('sprite', ev, a, {
          asset: 'effect/atk_icon.png', dx, dy,
          rotation: Math.atan2(dy, dx) + Math.PI / 2,
          w: 42, h: 85.2, alpha: 1, z: 12, // atk_icon nativo 35x71 * 1.2
        }));
      } else if (p < explStart) {
        ops.push(mk('sprite', ev, targetAnchor, {
          asset: 'effect/atk_eff.png', w: 80, h: 80, alpha: 1, z: 12,
        }));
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
        const f = Math.floor((p - explStart) / FX.BATTLE_EXPL_FRAME_MS);
        if (f >= 0 && f < FX.BATTLE_EXPL_FRAMES) {
          ops.push(mk('sprite', ev, targetAnchor, {
            asset: `effect/expl${f + 1}.png`, w: 164, h: 164, alpha: 1, z: 13,
          }));
        }
      }
      if (ops.length === 0) {
        ops.push(mk('sprite', ev, a, { asset: 'effect/atk_icon.png', w: 42, h: 85.2, alpha: 0.6, z: 12 }));
      }
      return ops;
    }
    case 'Destroy': {
      const f = Math.min(FX.BATTLE_EXPL_FRAMES - 1, Math.floor(p / FX.BATTLE_EXPL_FRAME_MS));
      return [mk('sprite', ev, a, { asset: `effect/expl${f + 1}.png`, w: 164, h: 164, alpha: 1, z: 12 })];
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
      return [
        mk('rect', ev, a, { color: front ? '#c8a24a' : '#2b2b4a', w: 50, h: 96 * height, alpha: 1, z: 12, faceUp: front }),
        mk('text', ev, a, { text: front ? 'FACE' : 'BACK', color: '#fff', alpha: 1, z: 13 }),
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
    case 'Victory': {
      const x = FX.VICTORY_LETTERING_MS;
      const b = x + FX.VICTORY_BURST_MS;
      const pr = b + FX.VICTORY_PRIZE_MS;
      const w = pr + FX.VICTORY_WIPE_MS;
      const v = w + FX.VICTORY_VICTORY_MS;
      const label = p < x ? 'LETTERING' : p < b ? 'BURST' : p < pr ? 'PRIZE'
        : p < w ? 'WIPE' : p < v ? 'VICTORY' : 'VANISH';
      return [
        mk('rect', ev, CENTRE, { color: 'rgba(0,0,0,0.5)', w: 520, h: 320, alpha: 0.9, z: 30 }),
        mk('text', ev, CENTRE, { text: label, color: '#ffd700', alpha: 1, z: 31 }),
      ];
    }
    case 'CutIn': {
      const ops: FxDraw[] = [];
      if (ev.art) {
        ops.push(mk('sprite', ev, CENTRE, { asset: ev.art, w: 320, h: 240, alpha: 1, z: 15 }));
      } else {
        ops.push(mk('rect', ev, CENTRE, { color: '#3E3EFF', w: 320, h: 240, alpha: 0.5, z: 15 }));
      }
      if (ev.amount !== undefined && ev.amount > 0) {
        ops.push(mk('text', ev, CENTRE, { text: `-${ev.amount}`, color: '#ff3b30', alpha: 1, z: 16 }));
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
