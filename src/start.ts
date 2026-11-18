// T33 — escena de discurso previa al RPS: cronología y geometría puras.
// Port de StartTimeline.kt y StartFrame.kt (Android), que a su vez midieron el
// original. Sin canvas: la UI resuelve los assets y el escalado.
import { Game } from './catalog.js';

export const LINE_COUNT = 3;
export const SLIDE_MS = 400;
export const BUBBLE_AT_MS = 700;
export const RAYS_FROM_MS = 5200;
export const RAY_HALF_PERIOD_MS = 133;
export const TOTAL_MS = 7400;
export const TALK_PERIOD_MS = 260;
/** Distancia de entrada del busto, en píxeles del frame virtual. */
export const SLIDE_TRAVEL = 600;

export type StartKind = 'bg' | 'bg2' | 'bust' | 'eye' | 'mouth' | 'bubble' | 'ready';

export interface StartLayer {
  kind: StartKind;
  /** Ruta relativa dentro de assets/<game>/fx/. */
  asset: string;
  /** Rect en el frame virtual 800x600, ya con deslizamiento aplicado. */
  x: number;
  y: number;
  w: number;
  h: number;
}

export interface StartScene {
  game: Game;
  line: number;
  beganAt: number;
  talkStep: number;
}

export function pickLine(bound: number = LINE_COUNT, next: (n: number) => number = (n) => Math.floor(Math.random() * n)): number {
  return Math.max(0, Math.min(LINE_COUNT - 1, next(bound)));
}

export function nextLine(current: number): number | null {
  return current + 1 < LINE_COUNT ? current + 1 : null;
}

/** Rayos amarillos: 133ms encendido / 133ms apagado desde los 5.2s. */
export function raysOn(ms: number): boolean {
  if (ms < RAYS_FROM_MS) return false;
  return Math.floor((ms - RAYS_FROM_MS) / RAY_HALF_PERIOD_MS) % 2 === 0;
}

/** DecelerateInterpolator del original: 600 → 0 en 400ms. */
export function slideOffset(ms: number): number {
  const t = Math.max(0, Math.min(1, ms / SLIDE_MS));
  return SLIDE_TRAVEL * (1 - t) * (1 - t);
}

export function bubbleVisible(ms: number): boolean {
  return ms >= BUBBLE_AT_MS;
}

export function talkFrameIndex(step: number, frames: number): number {
  return frames <= 0 ? 0 : ((step % frames) + frames) % frames;
}

export function createStartScene(
  game: Game,
  now: number,
  next: (n: number) => number = (n) => Math.floor(Math.random() * n),
): StartScene {
  return { game, line: pickLine(LINE_COUNT, next), beganAt: now, talkStep: 0 };
}

export function elapsedMs(scene: StartScene, now: number): number {
  return Math.max(0, now - scene.beganAt);
}

export function shouldAdvance(scene: StartScene, now: number): boolean {
  return elapsedMs(scene, now) >= TOTAL_MS;
}

interface Frame { asset: string; x: number; y: number; w: number; h: number }

function frame(asset: string, x: number, y: number, w: number, h: number): Frame {
  return { asset, x, y, w, h };
}

/** Las coordenadas de ojos/boca del script son relativas al origen del busto. */
function bustRelative(bust: Frame, parts: Frame[]): Frame[] {
  return parts.map((p) => frame(p.asset, bust.x + p.x, bust.y + p.y, p.w, p.h));
}

function background(game: Game): Frame {
  return game === Game.Kaiba
    ? frame('bust_up/kaiba_bu/start_0_.png', 0, 0, 800, 600)
    : game === Game.Joey
      ? frame('bust_up/start/statobg_s.png', 0, 0, 800, 600)
      : frame('bust_up/yugi_bu/start_0_.png', 0, 0, 800, 600);
}

function secondBackground(game: Game): Frame | null {
  if (game === Game.Yugi) return frame('bust_up/yugi_bu/start_1.png', 0, 0, 800, 600);
  if (game === Game.Joey) return frame('bust_up/start/kage.png', 4, 7, 684, 553);
  return null; // Kaiba: el script mapea dummy#.
}

function bust(game: Game): Frame {
  return game === Game.Kaiba
    ? frame('bust_up/kaiba_bu/start_2_.png', 61, 41, 739, 559)
    : game === Game.Joey
      ? frame('bust_up/start/reaction16.png', 0, 0, 672, 600)
      : frame('bust_up/yugi_bu/start_2_.png', 209, 40, 591, 560);
}

function eyes(game: Game): Frame[] {
  const b = bust(game);
  if (game === Game.Yugi) {
    return bustRelative(b, [
      frame('bust_up/yugi_bu/kaisi_00_1.png', 277, 254, 136, 32),
      frame('bust_up/yugi_bu/kaisi_00_2.png', 277, 238, 144, 48),
    ]);
  }
  if (game === Game.Kaiba) {
    return bustRelative(b, [
      frame('bust_up/kaiba_bu/start_me01.png', 455, 170, 114, 32),
      frame('bust_up/kaiba_bu/start_me02.png', 455, 170, 114, 32),
    ]);
  }
  return []; // Joey: el script mapea null.bmp.
}

function mouth(game: Game): Frame[] {
  const b = bust(game);
  if (game === Game.Yugi) {
    return bustRelative(b, [
      frame('bust_up/yugi_bu/kaisi_00_4.png', 325, 302, 40, 32),
      frame('bust_up/yugi_bu/kaisi_00_5.png', 325, 302, 40, 40),
    ]);
  }
  if (game === Game.Kaiba) {
    return bustRelative(b, [
      frame('bust_up/kaiba_bu/start_kuchi01.png', 492, 222, 42, 27),
      frame('bust_up/kaiba_bu/start_kuchi02.png', 492, 222, 42, 27),
    ]);
  }
  return [
    frame('bust_up/start/reaction16_kuti1.png', 206, 208, 94, 92),
    frame('bust_up/start/reaction16_kuti2.png', 206, 208, 94, 92),
  ];
}

function bubble(game: Game, line: number): Frame {
  const i = Math.max(0, Math.min(LINE_COUNT - 1, line));
  const slot = String.fromCharCode('a'.charCodeAt(0) + i);
  return game === Game.Joey
    ? frame(`bust_up/start/stato_s_0${i + 1}.png`, 320, 22, 480, 283)
    : frame(`bust_up/${game === Game.Kaiba ? 'kaiba_bu' : 'yugi_bu'}/start_3${slot}_s.png`, 0, 0, 521, 264);
}

function ready(game: Game): Frame | null {
  return game === Game.Kaiba ? frame('bust_up/kaiba_bu/start_font.png', 0, 474, 360, 126) : null;
}

/** Capas visibles en un instante, en orden de dibujo del script del original. */
export function sceneLayers(game: Game, line: number, ms: number, talkStep: number): StartLayer[] {
  const out: StartLayer[] = [];
  const push = (kind: StartKind, f: Frame, dx = 0): void => {
    out.push({ kind, asset: f.asset, x: f.x + dx, y: f.y, w: f.w, h: f.h });
  };

  push('bg', background(game));

  const bg2 = secondBackground(game);
  // Solo Yugi parpadea: su bg2 son los rayos; la sombra de Joey es estática.
  if (bg2 && (game !== Game.Yugi || raysOn(ms))) push('bg2', bg2);

  const dx = slideOffset(ms);
  const body = bust(game);
  push('bust', body, dx);

  const eyeFrames = eyes(game);
  if (eyeFrames.length > 0) push('eye', eyeFrames[talkFrameIndex(talkStep, eyeFrames.length)], dx);
  const mouthFrames = mouth(game);
  if (mouthFrames.length > 0) push('mouth', mouthFrames[talkFrameIndex(talkStep, mouthFrames.length)], dx);

  if (bubbleVisible(ms)) push('bubble', bubble(game, line));
  const readyLayer = ready(game);
  if (readyLayer) push('ready', readyLayer);

  return out;
}
