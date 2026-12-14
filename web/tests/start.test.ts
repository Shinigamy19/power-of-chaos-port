import { describe, it, expect } from 'vitest';
import { Game } from '../src/catalog';
import {
  LINE_COUNT, SLIDE_MS, SLIDE_TRAVEL, BUBBLE_AT_MS, RAYS_FROM_MS,
  RAY_HALF_PERIOD_MS, TOTAL_MS, TALK_PERIOD_MS,
  pickLine, nextLine, raysOn, slideOffset, bubbleVisible, talkFrameIndex,
  createStartScene, elapsedMs, shouldAdvance, sceneLayers,
} from '../src/start';

// T33 — escena de discurso previa al RPS. Port de StartTimeline.kt y
// StartFrame.kt (Android). Los tiempos y rects vienen de la referencia; las
// capas .yga faltantes se extraen aparte (extract-fx.ts).

describe('T33 start timeline — tiempos', () => {
  it('porta las constantes medidas del original', () => {
    expect(LINE_COUNT).toBe(3);
    expect(SLIDE_MS).toBe(400);
    expect(SLIDE_TRAVEL).toBe(600);
    expect(BUBBLE_AT_MS).toBe(700);
    expect(RAYS_FROM_MS).toBe(5200);
    expect(RAY_HALF_PERIOD_MS).toBe(133);
    expect(TOTAL_MS).toBe(7400);
    expect(TALK_PERIOD_MS).toBe(260);
  });

  it('pickLine elige una línea y la acota al rango', () => {
    expect(pickLine(3, () => 1)).toBe(1);
    expect(pickLine(3, () => -5)).toBe(0);
    expect(pickLine(3, () => 99)).toBe(2);
  });

  it('nextLine recorre las tres líneas y entrega null al final', () => {
    expect(nextLine(0)).toBe(1);
    expect(nextLine(1)).toBe(2);
    expect(nextLine(2)).toBeNull();
  });

  it('raysOn parpadea 133 encendido / 133 apagado desde 5.2s', () => {
    expect(raysOn(5199)).toBe(false);
    expect(raysOn(5200)).toBe(true);
    expect(raysOn(5332)).toBe(true);
    expect(raysOn(5333)).toBe(false);
    expect(raysOn(5466)).toBe(true);
  });

  it('slideOffset va de 600 a 0 con desaceleración y se acota', () => {
    expect(slideOffset(-50)).toBe(600);
    expect(slideOffset(0)).toBe(600);
    expect(slideOffset(200)).toBeCloseTo(150, 5); // 600*(1-0.5)^2
    expect(slideOffset(400)).toBe(0);
    expect(slideOffset(9000)).toBe(0);
  });

  it('bubbleVisible aparece a los 700ms', () => {
    expect(bubbleVisible(699)).toBe(false);
    expect(bubbleVisible(700)).toBe(true);
  });

  it('talkFrameIndex cicla ojos y boca', () => {
    expect(talkFrameIndex(0, 2)).toBe(0);
    expect(talkFrameIndex(1, 2)).toBe(1);
    expect(talkFrameIndex(2, 2)).toBe(0);
  });
});

describe('T33 start scene — estado y capas', () => {
  it('crea la escena con la línea elegida y el reloj de inicio', () => {
    const scene = createStartScene(Game.Yugi, 1000, () => 2);
    expect(scene.game).toBe(Game.Yugi);
    expect(scene.line).toBe(2);
    expect(scene.beganAt).toBe(1000);
    expect(scene.talkStep).toBe(0);
    expect(elapsedMs(scene, 1000)).toBe(0);
    expect(elapsedMs(scene, 1800)).toBe(800);
    expect(shouldAdvance(scene, 8399)).toBe(false);
    expect(shouldAdvance(scene, 8400)).toBe(true);
  });

  it('Yugi compone bg, rayos, busto, ojos, boca y burbuja en orden', () => {
    const layers = sceneLayers(Game.Yugi, 0, 5200, 0);
    expect(layers.map((l) => l.kind)).toEqual(['bg', 'bg2', 'bust', 'eye', 'mouth', 'bubble']);
    expect(layers[0].asset).toBe('bust_up/yugi_bu/start_0_.png');
    expect(layers[1].asset).toBe('bust_up/yugi_bu/start_1.png');
    expect(layers[2].asset).toBe('bust_up/yugi_bu/start_2_.png');
    expect(layers[3].asset).toBe('bust_up/yugi_bu/kaisi_00_1.png');
    expect(layers[4].asset).toBe('bust_up/yugi_bu/kaisi_00_4.png');
    expect(layers[5].asset).toBe('bust_up/yugi_bu/start_3a_s.png');
  });

  it('los ojos y la boca son relativos al busto de Yugi', () => {
    const layers = sceneLayers(Game.Yugi, 0, 5200, 0);
    expect(layers[2]).toMatchObject({ x: 209, y: 40, w: 591, h: 560 });
    expect(layers[3]).toMatchObject({ x: 209 + 277, y: 40 + 254, w: 136, h: 32 });
    expect(layers[4]).toMatchObject({ x: 209 + 325, y: 40 + 302, w: 40, h: 32 });
  });

  it('los rayos de Yugi parpadean y la burbuja espera 700ms', () => {
    expect(sceneLayers(Game.Yugi, 0, 5000, 0).some((l) => l.kind === 'bg2')).toBe(false);
    expect(sceneLayers(Game.Yugi, 0, 5200, 0).some((l) => l.kind === 'bg2')).toBe(true);
    expect(sceneLayers(Game.Yugi, 0, 5333, 0).some((l) => l.kind === 'bg2')).toBe(false);
    expect(sceneLayers(Game.Yugi, 0, 699, 0).some((l) => l.kind === 'bubble')).toBe(false);
    expect(sceneLayers(Game.Yugi, 0, 700, 0).some((l) => l.kind === 'bubble')).toBe(true);
  });

  it('el busto entra deslizándose y arrastra ojos y boca', () => {
    const early = sceneLayers(Game.Yugi, 0, 0, 0);
    // A 0 ms aún no hay rayos (bg2 arranca a los 5.2 s): busto = índice 1.
    expect(early[1].x).toBe(209 + 600);
    expect(early[2].x).toBe(209 + 277 + 600);
    expect(early[3].x).toBe(209 + 325 + 600);
    const late = sceneLayers(Game.Yugi, 0, 400, 0);
    expect(late[1].x).toBe(209);
  });

  it('el paso de habla cambia ojos y boca por separado', () => {
    const a = sceneLayers(Game.Yugi, 0, 5200, 0);
    const b = sceneLayers(Game.Yugi, 0, 5200, 1);
    expect(b[3].asset).toBe('bust_up/yugi_bu/kaisi_00_2.png');
    expect(b[4].asset).toBe('bust_up/yugi_bu/kaisi_00_5.png');
    expect(a[3].asset).not.toBe(b[3].asset);
  });

  it('Kaiba no tiene rayos pero sí cartel de listo', () => {
    const layers = sceneLayers(Game.Kaiba, 1, 6000, 0);
    expect(layers.map((l) => l.kind)).toEqual(['bg', 'bust', 'eye', 'mouth', 'bubble', 'ready']);
    expect(layers[0].asset).toBe('bust_up/kaiba_bu/start_0_.png');
    expect(layers[1]).toMatchObject({ x: 61, y: 41, w: 739, h: 559 });
    expect(layers[2]).toMatchObject({ x: 61 + 455, y: 41 + 170 });
    expect(layers[5]).toMatchObject({ asset: 'bust_up/kaiba_bu/start_font.png', x: 0, y: 474, w: 360, h: 126 });
    expect(layers[4].asset).toBe('bust_up/kaiba_bu/start_3b_s.png');
  });

  it('Joey tiene sombra a la izquierda, boca sin ojos y burbuja a la derecha', () => {
    const layers = sceneLayers(Game.Joey, 2, 1000, 0);
    expect(layers.map((l) => l.kind)).toEqual(['bg', 'bg2', 'bust', 'mouth', 'bubble']);
    expect(layers[0].asset).toBe('bust_up/start/statobg_s.png');
    expect(layers[1]).toMatchObject({ asset: 'bust_up/start/kage.png', x: 4, y: 7, w: 684, h: 553 });
    expect(layers[2]).toMatchObject({ asset: 'bust_up/start/reaction16.png', x: 0, y: 0, w: 672, h: 600 });
    expect(layers[3].asset).toBe('bust_up/start/reaction16_kuti1.png');
    expect(layers[4]).toMatchObject({ asset: 'bust_up/start/stato_s_03.png', x: 320, y: 22, w: 480, h: 283 });
  });

  it('la línea se acota si viene corrupta', () => {
    const layers = sceneLayers(Game.Yugi, 99, 1000, 0);
    expect(layers.at(-1)!.asset).toBe('bust_up/yugi_bu/start_3c_s.png');
  });
});
