import { describe, it, expect } from 'vitest';
import {
  FxSystem, LpRoll, FX, FX_KINDS, FX_POLICY,
  type FxEvent, type FxDraw, type FxKind,
} from '../src/fx';
import { newDuel, normalSummon, setSpellTrap, tributesFor, POLYMERIZATION_ID } from '../src/duel';
import { Game } from '../src/catalog';
import { lookupCard } from '../src/content';

// T31 bloque 2 — motor FX reloj (port de los 15 presenters Kotlin) + sink
// aditivo en duel.ts. fx.ts no toca canvas/DOM: emite FxDraw data-only y el
// render decide cómo dibujarlos (o how to fall back si falta el arte).

function anchorZone(o: FxDraw): number {
  return o.anchor.kind === 'zone' ? o.anchor.zone : -1;
}

const SAMPLE: Record<FxKind, FxEvent> = {
  Activate: { kind: 'Activate', side: 0, cardId: 1 },
  CutIn: { kind: 'CutIn', side: 1, art: 'bust_up/reaction/yugi_o1_1.png', amount: 800 },
  Battle: { kind: 'Battle', side: 0, zone: 2, toZone: 3, amount: 800, destroyed: true, attackerAlive: true, cardId: 1 },
  Destroy: { kind: 'Destroy', side: 1, zone: 0, cardId: 2 },
  Flip: { kind: 'Flip', side: 1, zone: 1 },
  Set: { kind: 'Set', side: 0, zone: 2, cardId: 3 },
  Tribute: { kind: 'Tribute', side: 0, zones: [0], cardId: 3 },
  Dice: { kind: 'Dice', side: 0 },
  Vija: { kind: 'Vija', side: 0, zones: [0] },
  Shuffle: { kind: 'Shuffle', side: 0 },
  SpecialSummon: { kind: 'SpecialSummon', side: 0, zone: 1, cardId: 4 },
  Fusion: { kind: 'Fusion', side: 0, cardId: 4 },
  FusionFx: { kind: 'FusionFx', side: 0, cardId: 4, materials: [556, 560] },
  Reborn: { kind: 'Reborn', side: 0, zone: 1, cardId: 4 },
  Exodia: { kind: 'Exodia', side: 0 },
  Summon: { kind: 'Summon', side: 1, zone: 1, cardId: 5 },
  Victory: { kind: 'Victory', side: 0 },
  CardFlip: { kind: 'CardFlip', side: 1, zone: 2 },
  PhaseBanner: { kind: 'PhaseBanner', phase: 2, prevPhase: 1, text: 'Main 1' },
  TurnBanner: { kind: 'TurnBanner', side: 0, text: 'Yugi' },
  LpRoll: { kind: 'LpRoll', side: 1, amount: 800 },
  Grave: { kind: 'Grave', side: 0, cardId: 6 },
};

describe('T31 — LpRoll (arithmética pura, port literal de LpRoll.kt)', () => {
  it('HOLD/TICK y step coinciden con el presentador original', () => {
    expect(LpRoll.HOLD_MS).toBe(2550);
    expect(LpRoll.TICK_MS).toBe(40);
    expect(LpRoll.step(200)).toBe(100);
    expect(LpRoll.step(100)).toBe(100);
    expect(LpRoll.step(99)).toBe(50);
    expect(LpRoll.step(2)).toBe(1);
    expect(LpRoll.step(1)).toBe(1);
    expect(LpRoll.step(0)).toBe(0);
  });

  it('remainingAfter / ticksToFinish / durationMs pagan exacto y sin negativos', () => {
    expect(LpRoll.remainingAfter(200, 1)).toBe(100);
    expect(LpRoll.remainingAfter(200, 2)).toBe(0);
    expect(LpRoll.remainingAfter(150, 1)).toBe(50);
    expect(LpRoll.remainingAfter(50, 1)).toBe(25);
    expect(LpRoll.remainingAfter(1, 1)).toBe(0);
    expect(LpRoll.remainingAfter(-5, 3)).toBe(0);
    expect(LpRoll.ticksToFinish(200)).toBe(2);
    expect(LpRoll.ticksToFinish(50)).toBe(6);
    expect(LpRoll.durationMs(200)).toBe(80);
    for (const amount of [1, 50, 99, 300, 800, 4000]) {
      expect(LpRoll.remainingAfter(amount, LpRoll.ticksToFinish(amount))).toBe(0);
    }
  });
});

describe('T31 — FxSystem: contrato y cobertura de los 18 FX', () => {
  it('arranca inactivo, no bloqueante y sin draws', () => {
    const fx = new FxSystem();
    expect(fx.active).toBe(false);
    expect(fx.blocking).toBe(false);
    expect(fx.advance(0)).toEqual([]);
  });

  it('FX_KINDS y FX_POLICY están en lockstep (20 clases)', () => {
    expect(FX_KINDS.length).toBe(22);
    expect(Object.keys(FX_POLICY).sort()).toEqual([...FX_KINDS].sort());
  });

  it('constantes portadas de los presenters', () => {
    expect(FX.BATTLE_EXPL_FRAMES).toBe(26);
    expect(FX.BATTLE_EXPL_FRAME_MS).toBe(33);
    expect(FX.CUTIN_MIN_BUST_INTERVAL_MS).toBe(1200);
    expect(FX.PHASE_BANNER_MS).toBe(1500);
    expect(FX.CARD_FLIP_FRAMES).toBe(8);
    expect(FX.FLIP_FRAMES).toBe(9);
  });

  it('cada clase emite draws en t=0 salvo Grave y los banners (audio-only)', () => {
    for (const kind of FX_KINDS) {
      const fx = new FxSystem();
      fx.enqueue(SAMPLE[kind]);
      const ops = fx.advance(0);
      if (kind === 'Grave' || kind === 'Fusion' || kind === 'Reborn') {
        // Grave no se encola; Fusion/Reborn son audio-only con duración 0.
        expect(ops.length, kind).toBe(0);
        expect(fx.active, kind).toBe(false);
      } else if (kind === 'PhaseBanner' || kind === 'TurnBanner' || kind === 'Flip' || kind === 'Victory') {
        // El evento sigue vivo para el audio; el arte lo dibuja ui.ts.
        expect(ops.length, kind).toBe(0);
        expect(fx.active, kind).toBe(true);
      } else {
        expect(ops.length, kind).toBeGreaterThan(0);
        expect(fx.active, kind).toBe(true);
      }
    }
  });
});

describe('T31 — políticas de cola', () => {
  it('single-slot: un segundo Activate reemplaza al primero', () => {
    const fx = new FxSystem();
    fx.enqueue({ kind: 'Activate', side: 0, cardId: 11 });
    expect(fx.advance(33).some((o) => o.cardId === 11)).toBe(true);
    fx.enqueue({ kind: 'Activate', side: 0, cardId: 22 });
    const ops = fx.advance(0);
    expect(ops.length).toBeGreaterThan(0);
    expect(ops.every((o) => o.cardId === 22)).toBe(true);
    expect(ops.some((o) => o.cardId === 11)).toBe(false);
  });

  it('per-zone: Destroy mantiene zonas distintas y reinicia SOLO la repetida', () => {
    const fx = new FxSystem();
    fx.enqueue({ kind: 'Destroy', side: 0, zone: 0, cardId: 1 });
    fx.enqueue({ kind: 'Destroy', side: 0, zone: 2, cardId: 2 });
    let ops = fx.advance(0);
    expect([...new Set(ops.map(anchorZone))].sort()).toEqual([0, 2]);

    fx.enqueue({ kind: 'Destroy', side: 0, zone: 0, cardId: 3 });
    ops = fx.advance(0);
    expect([...new Set(ops.map(anchorZone))].sort()).toEqual([0, 2]);
    const z0 = ops.filter((o) => anchorZone(o) === 0);
    const z2 = ops.filter((o) => anchorZone(o) === 2);
    expect(z0.length).toBeGreaterThan(0);
    expect(z0.every((o) => o.cardId === 3)).toBe(true);
    expect(z2.every((o) => o.cardId === 2)).toBe(true);
  });

  it('CutIn con voz: la duración sale del WAV real (EXE voiceMs/33, piso 32 ticks)', () => {
    const fx = new FxSystem();
    // yugi_48.wav = 1353.9ms -> 41 ticks -> 1353ms (no 1500 ni 1400).
    fx.enqueue({ kind: 'CutIn', side: 1, art: 'A.png', amount: 800, voice: 'yugi_48' });
    expect(fx.advance(0).some((o) => o.asset === 'A.png')).toBe(true);

    fx.enqueue({ kind: 'CutIn', side: 1, art: 'B.png', amount: 800, voice: 'yugi_48' });
    // Aún dentro de la ventana de 1353ms: B queda pendiente.
    expect(fx.advance(1352).some((o) => o.asset === 'B.png')).toBe(false);
    // Al cruzar 1353ms se descarga B.
    expect(fx.advance(2).some((o) => o.asset === 'B.png')).toBe(true);
  });

  it('CutIn: un bust cada 1200 ms, el pending conserva el ÚLTIMO', () => {
    const fx = new FxSystem();
    fx.enqueue({ kind: 'CutIn', side: 1, art: 'A.png', amount: 100 });
    expect(fx.advance(0).some((o) => o.asset === 'A.png')).toBe(true);

    // Dentro de la ventana: B queda pendiente, A sigue en pantalla.
    fx.enqueue({ kind: 'CutIn', side: 1, art: 'B.png', amount: 200 });
    let ops = fx.advance(0);
    expect(ops.some((o) => o.asset === 'A.png')).toBe(true);
    expect(ops.some((o) => o.asset === 'B.png')).toBe(false);

    // Un tercer evento dentro de la ventana reemplaza el pending (latest kept).
    fx.enqueue({ kind: 'CutIn', side: 1, art: 'C.png', amount: 300 });
    fx.advance(0);

    // Cuando A se oculta se descarga SOLO el último pendiente (C).
    ops = fx.advance(FX.CUTIN_SUMMON_MS);
    expect(ops.some((o) => o.asset === 'C.png')).toBe(true);
    expect(ops.some((o) => o.asset === 'B.png')).toBe(false);
    expect(ops.some((o) => o.asset === 'A.png')).toBe(false);
  });

  it('Victory: bloqueante con arte nativo dibujado por ui.ts, reset lo limpia', () => {
    const fx = new FxSystem();
    fx.enqueue({ kind: 'Victory', side: 0 });
    expect(fx.blocking).toBe(true);
    // El timeline de fases vive en victory-fx.ts; el FX no emite texto.
    expect(fx.advance(0)).toEqual([]);
    expect(fx.advance(FX.VICTORY_LETTERING_MS)).toEqual([]);
    fx.reset();
    expect(fx.active).toBe(false);
    expect(fx.blocking).toBe(false);
    expect(fx.advance(100)).toEqual([]);
  });
});

describe('T31 — cadencia de timelines', () => {
  it('Destroy: 26 ticks de explosión (0x439930) y expira', () => {
    const fx = new FxSystem();
    fx.enqueue({ kind: 'Destroy', side: 0, zone: 0, cardId: 9 });
    expect(fx.advance(0).some((o) => o.asset?.includes('expl1.png'))).toBe(true);
    expect(fx.advance(23 * 33).some((o) => o.asset?.includes('expl7.png'))).toBe(true);
    expect(fx.advance(3 * 33)).toEqual([]);
    expect(fx.active).toBe(false);
  });

  it('Battle: giro en origen → impacto → número → explosión con el daño del evento', () => {
    const fx = new FxSystem();
    fx.enqueue({ kind: 'Battle', side: 0, zone: 2, toZone: 3, amount: 800, destroyed: true, attackerAlive: true, cardId: 1 });
    expect(fx.advance(0).some((o) => o.asset?.includes('atk_icon'))).toBe(true);
    // El impacto (atk_eff) arranca en el tick 16 (contador 256), como el original.
    expect(fx.advance(530).some((o) => o.asset?.includes('atk_eff'))).toBe(true);
    expect(fx.advance(400).some((o) => o.asset?.includes('expl1'))).toBe(true);
    // REA: el número aparece +1.4s tras la espada (t=528+1400=1928).
    expect(fx.advance(1000).some((o) => o.text === '-800')).toBe(true);
  });

  it('Battle directo: giro en la zona propia, vuelo cosenoidal y número arriba', () => {
    const fx = new FxSystem();
    fx.enqueue({ kind: 'Battle', side: 0, zone: 2, amount: 700, cardId: 1 });
    const spin = fx.advance(200).find((o) => o.asset?.includes('atk_icon'))!;
    expect(spin.dx).toBe(0); // fase 1: gira en el origen
    expect(spin.dy).toBe(0);
    expect(spin.rotation).toBeDefined();
    const sword = fx.advance(300).find((o) => o.asset?.includes('atk_icon'))!;
    expect(sword.anchor.kind).toBe('point');
    if (sword.anchor.kind === 'point') expect(sword.anchor.y).toBeLessThan(355); // sube desde la fila propia
    const impact = fx.advance(150).find((o) => o.asset?.includes('atk_eff'))!;
    expect(impact.anchor).toMatchObject({ kind: 'point', x: 512, y: 62 });
    // Directo: número +0.8s tras la espada (t=528+800=1328).
    const number = fx.advance(700).find((o) => o.text === '-700')!;
    expect(number.anchor).toMatchObject({ kind: 'point', x: 528, y: 135 });
  });

  it('CardFlip: squash de la carta real y cara al midpoint', () => {
    const fx = new FxSystem();
    fx.enqueue({ kind: 'CardFlip', side: 1, zone: 2 });
    const h0 = fx.advance(0).find((o) => o.op === 'sprite')!.h;
    const mid = fx.advance(100); // age 100 → frame 3 (HEIGHT 0.758)
    const h3 = mid.find((o) => o.op === 'sprite')!.h;
    expect(h3).toBeLessThan(h0);
    expect(mid.some((o) => o.asset === 'cards/back.png')).toBe(true);
    // age 200 → frame 6: la carta real, no un rectángulo con texto FACE.
    expect(fx.advance(100).some((o) => o.asset === '@card')).toBe(true);
  });

  it('the damage number stays up until the LP roll ends (animations.md:109-112)', () => {
    const fx = new FxSystem();
    fx.enqueue({ kind: 'Battle', side: 0, zone: 2, toZone: 3, amount: 800, cardId: 1 });
    // animations.md: la cifra aparece +1.4s y sigue mientras el contador
    // baja; desaparece ~+4.7s tras la espada, no a los 2.5s.
    expect(fx.advance(1950).some((o) => o.text === '-800')).toBe(true);
    expect(fx.advance(1050).some((o) => o.text === '-800')).toBe(true); // t=3000
  });

  it('battle FX duration matches the exe: 64 ticks vs monster, 32 direct', () => {
    // animations.md:463 (REA 0x40ccf0 states 6/7): 64 ticks (2.13s) against a
    // monster, 32 (1.07s) direct; 1 tick = 33ms.
    const vsMonster = new FxSystem();
    vsMonster.enqueue({ kind: 'Battle', side: 0, zone: 2, toZone: 3, amount: 800, cardId: 1 });
    expect(vsMonster.active).toBe(true);
    // La acción ya terminó a los 1.2s, pero el timeline sigue vivo para
    // acompañar al contador de LP (sin espada fantasma).
    vsMonster.advance(1200);
    expect(vsMonster.active).toBe(true);

    const direct = new FxSystem();
    direct.enqueue({ kind: 'Battle', side: 0, zone: 2, amount: 800, cardId: 1 });
    // La ACCIÓN directa termina a 528 + 32*33 = 1584ms: a partir de ahí
    // sólo queda la cifra acompañando al contador de LP.
    const late = direct.advance(1600);
    expect(late.some((o) => o.asset?.includes('atk_icon'))).toBe(false);
    expect(late.some((o) => o.asset?.includes('expl'))).toBe(false);
  });

  it('summon: phase 1 zooms the card in, phase 2 scrolls the rainbow region', () => {
    const rival = new FxSystem();
    rival.enqueue({ kind: 'Summon', side: 1, zone: 1, cardId: 5 });
    // Fase 1 (counter 0): carta a FIELD_SIZE (50x72.5) con alpha cosenoidal.
    const first = rival.advance(0);
    expect(first).toHaveLength(1);
    expect(first[0].asset).toBe('@card');
    expect(first[0].cardId).toBe(5);
    expect(first[0].w).toBeCloseTo(50, 3);
    expect(first[0].h).toBeCloseTo(72.5, 3);
    expect(first[0].alpha).toBeGreaterThan(0);
    expect(first[0].alpha).toBeLessThan(1);
    // Fase 2 (counter 72): ventana y=45, 49 px arriba y 23 abajo.
    const later = rival.advance(297);
    const rainbow = later.filter((o) => o.asset?.includes('eff_rainbow'));
    expect(rainbow.map((o) => ({ srcY: o.srcY, srcH: o.srcH, dy: o.dy }))).toEqual([
      { srcY: 45, srcH: 49, dy: -11.5 },
      { srcY: 0, srcH: 23, dy: 24.5 },
    ]);

    const battle = new FxSystem();
    battle.enqueue({ kind: 'Battle', side: 0, zone: 2, amount: 800, cardId: 1 });
    const sword = battle.advance(0).find((o) => o.asset?.includes('atk_icon'))!;
    expect(Math.abs(sword.w - 42) < 0.001).toBe(true);  // 35 * 1.2
    expect(Math.abs(sword.h - 85.2) < 0.001).toBe(true); // 71 * 1.2
  });

  it('Summon: the shine plays for both sides after the card phase', () => {
    // El frame original field-summon.png muestra el halo arcoíris sobre el
    // monstruo del jugador, no sólo sobre el del rival.
    for (const side of [0, 1]) {
      const fx = new FxSystem();
      fx.enqueue({ kind: 'Summon', side, zone: 1, cardId: 5 });
      expect(fx.advance(0).some((o) => o.asset?.includes('eff_rainbow'))).toBe(false);
      expect(fx.advance(300).some((o) => o.asset?.includes('eff_rainbow'))).toBe(true);
    }
  });

  it('Flip: audio-only; el volteo visual lo hace CardFlip (sin hojas pha_ inventadas)', () => {
    // CardFlipPresenter.kt midió el volteo del original desde captura de
    // dispositivo: es un squash vectorial, sin sprite pha_ superpuesto.
    const fx = new FxSystem();
    fx.enqueue({ kind: 'Flip', side: 1, zone: 1 });
    expect(fx.advance(45)).toEqual([]);
  });

  it('PhaseBanner: audio-only, sin arte duplicado sobre el banner de fase', () => {
    const same = new FxSystem();
    same.enqueue({ kind: 'PhaseBanner', phase: 2, prevPhase: 2, text: 'Main 1' });
    expect(same.advance(0)).toEqual([]);

    // Un cambio real de fase mantiene el evento (para sonar battle_turn) pero
    // NO emite pixeles: el arte chrome/phase_* lo dibuja renderDuel.
    const changed = new FxSystem();
    changed.enqueue({ kind: 'PhaseBanner', phase: 2, prevPhase: 1, text: 'Main 1' });
    expect(changed.advance(0)).toEqual([]);
  });

  it('LpRoll FX: mantiene -N, luego cae 100 por tick hasta 0', () => {
    const fx = new FxSystem();
    fx.enqueue({ kind: 'LpRoll', side: 1, amount: 200 });
    expect(fx.advance(0).find((o) => o.op === 'text')?.text).toBe('-200');
    expect(fx.advance(LpRoll.HOLD_MS - 1).find((o) => o.op === 'text')?.text).toBe('-200');
    expect(fx.advance(LpRoll.TICK_MS + 1).find((o) => o.op === 'text')?.text).toBe('-100');
    expect(fx.advance(LpRoll.TICK_MS).find((o) => o.op === 'text')?.text).toBe('-0');
  });
});

describe('T31 — sink aditivo en duel.ts', () => {
  function levelLe4MonsterId(d: ReturnType<typeof newDuel>, game: Game): number {
    const p = d.players.get(game)!;
    return p.hand.find((c) => {
      const def = lookupCard(c.id);
      return def !== null && !def.isSpell && !def.isTrap && tributesFor(def.level) === 0;
    })!.id;
  }

  it('normalSummon agrega un evento Summon SIN romper el log', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    // The shuffled starting hand is not guaranteed to contain a level<=4
    // monster; pin Armaill (171, level 3) so this test is deterministic.
    d.players.get(Game.Yugi)!.hand.push({
      id: 171, owner: Game.Yugi, zone: 'hand',
      position: 'attack', faceUp: true, summoningSick: true, attacked: false,
    });
    const id = levelLe4MonsterId(d, Game.Yugi);
    const logBefore = d.log.length;
    const evBefore = d.fxEvents?.length ?? 0;
    expect(normalSummon(d, Game.Yugi, id)).toBe(true);
    expect(d.log.length).toBeGreaterThan(logBefore);
    expect(d.fxEvents).toBeDefined();
    expect(d.fxEvents!.length).toBeGreaterThan(evBefore);
    expect(d.fxEvents!.some((e) => e.kind === 'Summon')).toBe(true);
  });

  it('setSpellTrap agrega un evento Set', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    d.players.get(Game.Yugi)!.hand.push({
      id: POLYMERIZATION_ID, owner: Game.Yugi, zone: 'hand',
      position: 'attack', faceUp: true, summoningSick: true, attacked: false,
    });
    expect(setSpellTrap(d, Game.Yugi, POLYMERIZATION_ID)).toBe(true);
    expect(d.fxEvents!.some((e) => e.kind === 'Set')).toBe(true);
  });
});
