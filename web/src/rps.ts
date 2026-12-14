// Geometría y carrusel del RPS — port literal del reference Android
// (RpsFrame.kt / RpsCarousel.kt / RpsPresenter.kt), medido del original.
// Coordenadas en el frame virtual 800x600; la UI aplica SX/SY.

export interface FrameRect { left: number; top: number; right: number; bottom: number }
const rect = (l: number, t: number, r: number, b: number): FrameRect => ({ left: l, top: t, right: r, bottom: b });

export type Hand = 'PAPER' | 'ROCK' | 'SCISSORS';
export const HAND_CYCLE: readonly Hand[] = ['PAPER', 'ROCK', 'SCISSORS'];
export const HAND_BASE: Record<Hand, string> = { PAPER: 'jya_pa_', ROCK: 'jya_gu_', SCISSORS: 'jya_cyo_' };

/** Slots de la fila de ojos (y 50..250) y de manos (y 360..560), 200px pitch. */
export const EYE_SLOTS: FrameRect[] = [0, 1, 2, 3].map((i) => rect(i * 200, 50, i * 200 + 190, 250));
export const HAND_SLOTS: FrameRect[] = [0, 1, 2, 3].map((i) => rect(10 + i * 200, 360, 200 + i * 200, 560));
export const LABEL_SLOT = rect(200, 265, 600, 365);

/** Reveal (medido del capture t=36.6s): cut-outs apilados y centrados. */
export const AI_REVEAL = rect(340, 45, 450, 285);
export const PLAYER_REVEAL = rect(345, 300, 455, 550);
export const REVEAL_PANEL = rect(180, 40, 620, 560);
export const WIN_BANNER = rect(282.5, 232, 517.5, 317);
/** Placas de turno apiladas en la columna central. */
export const FIRST_CHOICE = rect(200, 50, 600, 250);
export const SECOND_CHOICE = rect(200, 350, 600, 550);

/** `front` se dibuja sobre las filas; `belt` anima belt1..6 (1 avanza, -1 retrocede). */
export interface BgTile { path: string; r: FrameRect; front?: boolean; belt?: 1 | -1 }

/** Joey según su janken.txt y el dibujo 0x45e9f0: cintas bajo los huecos verdes, columnas delante. */
function joeyTiles(): BgTile[] {
  const tile = (name: string, x: number, y: number, w: number, h: number, extra: Partial<BgTile> = {}): BgTile =>
    ({ path: `janken/${name}`, r: rect(x, y, x + w, y + h), ...extra });
  return [
    ...[0, 200, 400, 600].flatMap((x) => [0, 550].map((y) => tile('belt1', x, y, 200, 50, { belt: 1 }))),
    ...[0, 600].flatMap((x) => [250, 300].map((y) => tile('belt6', x, y, 200, 50, { belt: -1 }))),
    tile('bg_top', 106, 0, 473, 50),
    tile('bg_mid_l', 106, 269, 74, 62),
    tile('bg_mid_r', 620, 269, 90, 62),
    tile('bg_bot', 219, 550, 491, 50),
    tile('bg_mid_m1', 200, 250, 400, 100),
    tile('bg_l1', 0, 0, 107, 600, { front: true }),
    tile('bg_l2', 107, 444, 113, 156, { front: true }),
    tile('bg_r1', 710, 0, 90, 600, { front: true }),
    tile('bg_r2', 579, 0, 131, 184, { front: true }),
  ];
}

/** Frame de cinta: scroll 24.8 / 768 = un frame cada 3 px. */
export function beltFrame(position: number, way: 1 | -1): number {
  const step = Math.floor(position / 3) % 6;
  return 1 + (way > 0 ? step : 5 - step);
}

export const labelSlot = (game: string): FrameRect => (game === 'joey' ? rect(200, 250, 600, 350) : LABEL_SLOT);
export const handsTop = (game: string): number => (game === 'joey' ? 350 : HAND_SLOTS[0].top);

/** Las placas de turno de Joey miden 300x200, entre cintas verticales. */
export function choiceRect(game: string, first: boolean): FrameRect {
  const base = first ? FIRST_CHOICE : SECOND_CHOICE;
  return game === 'joey' ? rect(250, base.top, 550, base.bottom) : base;
}

/** Paredes que tapan las fichas laterales en la elección de turno (Joey). */
export function choiceWalls(game: string): BgTile[] {
  if (game !== 'joey') return [];
  return [50, 350].flatMap((y) => [
    { path: 'janken/bg_kabe_l', r: rect(-1, y, 208, y + 200) },
    { path: 'janken/bg_kabe_r', r: rect(591, y, 800, y + 200) },
  ]);
}
/** Fondo: 6 paredes por banda ×3 + 4 centro = 22 tiles (yugi/kaiba). */
export function backgroundTiles(game: string): BgTile[] {
  if (game === 'joey') return joeyTiles();
  const out: BgTile[] = [];
  for (let i = 0; i < 3; i++) {
    const y = i * 200;
    out.push({ path: 'janken/bg_top_l', r: rect(0, y, 200, y + 50) });
    out.push({ path: 'janken/bg_mid_l', r: rect(0, y + 50, 200, y + 150) });
    out.push({ path: 'janken/bg_bot_l', r: rect(0, y + 150, 200, y + 200) });
    out.push({ path: 'janken/bg_top_r', r: rect(600, y, 800, y + 50) });
    out.push({ path: 'janken/bg_mid_r', r: rect(600, y + 50, 800, y + 150) });
    out.push({ path: 'janken/bg_bot_r', r: rect(600, y + 150, 800, y + 200) });
  }
  out.push({ path: 'janken/bg_top_m', r: rect(200, 0, 600, 200) });
  out.push({ path: 'janken/bg_mid_m1', r: rect(200, 200, 600, 300) });
  out.push({ path: 'janken/bg_mid_m1', r: rect(200, 300, 600, 400) });
  out.push({ path: 'janken/bg_bot_m', r: rect(200, 400, 600, 600) });
  return out;
}

/** Carrusel puro (RpsCarousel.kt): speed/position con aceleración. */
export class RpsCarousel {
  position = 0;
  speed = 0;
  private target = 60; // CRUISE px/s
  hold(held: boolean): void { if (this.target !== 0) this.target = held ? 15 : 60; }
  stop(): void { this.target = 0; }
  resume(): void { this.target = 60; }
  step(dtSeconds: number): void {
    const dt = Math.max(0, Math.min(0.1, dtSeconds));
    const delta = 64 * dt;
    this.speed = this.speed < this.target ? Math.min(this.target, this.speed + delta) : Math.max(this.target, this.speed - delta);
    this.position += this.speed * dt;
  }
  get shift(): number { return this.position % 200; }
  get base(): number { return Math.floor(this.position / 200); }
  handAt(slot: number): Hand {
    const i = ((this.base + slot) % 3 + 3) % 3;
    return HAND_CYCLE[i];
  }
}

/** Regla del ganador (RpsPresenter.kt). Empate = null. */
export function rpsWinner(player: Hand, ai: Hand): 'player' | 'ai' | 'tie' {
  if (player === ai) return 'tie';
  const beats: [Hand, Hand][] = [['ROCK', 'SCISSORS'], ['SCISSORS', 'PAPER'], ['PAPER', 'ROCK']];
  return beats.some(([a, b]) => a === player && b === ai) ? 'player' : 'ai';
}
