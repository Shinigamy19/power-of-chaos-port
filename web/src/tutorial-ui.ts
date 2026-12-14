// Power of Chaos - pantalla del Modo Tutorial (menú + reproducción guiada).
// La UI vive aparte de ui.ts para no engordar el archivo central: ui.ts delega
// render/clic/tecla/tick cuando la pantalla activa es 'tutorial'.
// Superficie: power-of-chaos-web/src/tutorial-ui.ts - disjunta de power-of-chaos-android/.
//
// Evidencia del layout: manifiestos `tutorial/menu.txt` y `tutorial/bustup_l.txt`
// del Data.dat (posiciones x*1000+y en 800x600). Los guiones y textos son
// originales del juego: se leen en runtime del content pack del usuario.
import { Game } from './catalog.js';
import { gameKey } from './content.js';
import { newDuel, type DuelState } from './duel.js';
import { applyTutorialDuelRecord, undoOpeningDeal } from './tutorial-duel.js';
import {
  DlgTable, TutorialPlayer, parseTutorialHeader, parseTutorialYdr, tutorialMenuItems,
  tutorialMenuPos, TUTORIAL_MENU_POS, type TutorialPresenter,
} from './tutorial.js';

/** Superficie del canvas del port (ui.ts:66-67) y base 800x600 del original. */
const W = 1280;
const H = 720;
const SX = (v: number) => (v * W) / 800;
const SY = (v: number) => (v * H) / 600;

/**
 * Tabla de 9 filas del verbo 0xed (REA 2026-12-08, FUN_00404530 en
 * Yugi_Pc.exe: tabla local_6c indexada por uVar4*3): cada fila = (x, y, style).
 * FUN_00468470 dibuja el texto en (x, y - 0x40). style < 0 = ventana b\u00e1sica;
 * 4..7 = variantes de fuki (sin decodificar). El mapeo param->fila (1-based vs
 * 0-based) NO est\u00e1 verificado: se usa el valor tal cual, acotado a 0..8.
 */
export const TEXT_ROWS = [
  { x: 260, y: 500, style: -1 },
  { x: 260, y: 100, style: -1 },
  { x: 16, y: 500, style: -1 },
  { x: 16, y: 100, style: -1 },
  { x: 260, y: 500, style: 4 },
  { x: 260, y: 100, style: 5 },
  { x: 260, y: 100, style: 6 },
  { x: 16, y: 500, style: 7 },
  { x: 16, y: 100, style: 4 },
] as const;

/** Fila de presentación para el `param` del registro 0xed (acotada a 0..8). */
export function textRow(param: number): { x: number; y: number; style: number } {
  return TEXT_ROWS[Math.max(0, Math.min(8, param))] ?? TEXT_ROWS[0];
}

/** Cantidad de guiones por juego (extraídos: Yugi 4, Kaiba 6; Joey sin evidencia). */
export function tutorialCount(game: Game): number {
  return game === Game.Yugi ? 4 : game === Game.Kaiba ? 6 : 0;
}

interface TutorialPlay {
  player: TutorialPlayer;
  bust: 0 | 1 | null;
  text: { line: string; row: number } | null;
  cursor: { x: number; y: number; toX: number; toY: number; ticks: number } | null;
  lastAt: number;
  done: boolean;
}

/** Estado completo de la pantalla (un solo campo en UI). */
export interface TutorialUiState {
  game: Game;
  sel: number;
  count: number;
  play: TutorialPlay | null;
  loading: boolean;
  error: string | null;
  /**
   * Duelo de fondo del tutorial (como el original: el tutorial corre sobre el
   * tablero real). Se inicializa con los mazos de la cabecera del .ydr y NO lo
   * juega la IA: solo se presenta.
   */
  duel: DuelState | null;
  /** Contadores del re-drive (aplicados/salteados) para diagnóstico. */
  duelStats: { applied: number; skipped: number };
}

export function newTutorialState(game: Game): TutorialUiState {
  return { game, sel: 0, count: tutorialCount(game), play: null, loading: false, error: null, duel: null, duelStats: { applied: 0, skipped: 0 } };
}

// ------------------------------------------------ carga de guion y textos

function assetPath(game: Game, rel: string): string {
  return `assets/${gameKey(game)}/${rel}`;
}

async function fetchBytes(url: string): Promise<Uint8Array | null> {
  try {
    const res = await fetch(url);
    if (!res.ok) return null;
    return new Uint8Array(await res.arrayBuffer());
  } catch {
    return null;
  }
}

/** Cache de guiones y tabla de textos por juego dentro del estado. */
const scriptCache = new Map<string, ReturnType<typeof parseTutorialYdr>>();
const textCache = new Map<string, DlgTable>();

/**
 * Arranca el tutorial `id` (1..count): carga el .ydr y las tablas DLG del pack
 * del usuario y crea el player. Si faltan assets deja `error` con mensaje honesto.
 */
export async function startTutorial(state: TutorialUiState, id: number): Promise<void> {
  state.loading = true;
  state.error = null;
  const key = gameKey(state.game);
  try {
    let raw: Uint8Array | null = null;
    let records = scriptCache.get(`${key}/${id}`);
    if (!records) {
      raw = await fetchBytes(assetPath(state.game, `tutorial/tutorial${id}.ydr`));
      if (!raw) {
        state.error = 'Falta el guion del tutorial en el content pack.';
        return;
      }
      records = parseTutorialYdr(raw);
      scriptCache.set(`${key}/${id}`, records);
    }
    let table = textCache.get(key);
    if (!table) {
      const [text, index] = await Promise.all([
        fetchBytes(assetPath(state.game, 'tutorial/dlg_text.bin')),
        fetchBytes(assetPath(state.game, 'tutorial/dlg_indx.bin')),
      ]);
      if (!text || !index) {
        state.error = 'Faltan las tablas de texto del tutorial en el content pack.';
        return;
      }
      table = DlgTable.parse(text, index);
      textCache.set(key, table);
    }
    // Tablero de fondo: el tutorial del original corre sobre un duelo real.
    // Los mazos salen de la cabecera del .ydr; el seed queda en 1 hasta
    // decodificar la semilla del guion (aproximación documentada).
    if (!raw) raw = await fetchBytes(assetPath(state.game, `tutorial/tutorial${id}.ydr`));
    if (raw) {
      const header = parseTutorialHeader(raw);
      const rival = state.game === Game.Yugi ? Game.Kaiba : state.game === Game.Kaiba ? Game.Joey : Game.Yugi;
      state.duel = newDuel(
        state.game, rival, state.game,
        header.deck2.length > 0 ? { main: header.deck2, fusion: [] } : null,
        1,
      );
      // El guion trae su propio reparto (0x61): se deshace el del duelo para
      // que la mano salga del guion, como el original.
      if (records.some((r) => r.code === 0x61)) undoOpeningDeal(state.duel);
      // Y sus mazos son los de la cabecera, en su orden: el duelo los baraja y
      // al jugador le pone su mazo guardado. Se restauran tal cual.
      const mine = state.duel.players.get(state.game);
      if (mine && header.deck1.length > 0) mine.deck = [...header.deck1];
      const other = [...state.duel.players.values()].find((q) => q !== mine);
      if (other && header.deck2.length > 0) other.deck = [...header.deck2];
    }
    const presenter = makePresenter(state);
    const player = new TutorialPlayer(records, table, presenter);
    state.play = { player, bust: null, text: null, cursor: null, lastAt: 0, done: false };
    player.next();
  } finally {
    state.loading = false;
  }
}

/** Presenter que escribe en el estado; la UI dibuja después. */
function makePresenter(state: TutorialUiState): TutorialPresenter {
  const play = () => state.play;
  return {
    showBust(side) { const p = play(); if (p) p.bust = side; },
    hideBust() { const p = play(); if (p) p.bust = null; },
    showText(id, row, line) { const p = play(); if (p) p.text = { line, row }; },
    moveCursor(x, y, ticks, _side) {
      const p = play();
      if (!p) return;
      // Espacio de coordenadas del cursor NO decodificado: los valores del
      // exe exceden 800x600 (ej. 0xCF1,0x494). Fuera de la pantalla base se
      // omite el paso en vez de inventar una transformación.
      if (x > 800 || y > 600) return;
      const from = p.cursor ?? { x, y, toX: x, toY: y, ticks: 0 };
      p.cursor = { x: from.x, y: from.y, toX: x, toY: y, ticks };
    },
    stopCursor() { const p = play(); if (p?.cursor) p.cursor = { ...p.cursor, toX: p.cursor.x, toY: p.cursor.y, ticks: 0 }; },
    clear() { const p = play(); if (p) { p.text = null; p.bust = null; } },
    panel() { /* estado de panel sin arte decodificado: sin efecto visual */ },
    finish() { const p = play(); if (p) p.done = true; },
    duel(record) {
      // Re-drive de los verbos de motor probados sobre el tablero de fondo.
      if (state.duel) applyTutorialDuelRecord(state.duel, record, state.game, state.duelStats);
    },
  };
}

/** Avanza esperas y animación del cursor; se llama por frame. */
export function tickTutorial(state: TutorialUiState, now: number): void {
  const p = state.play;
  if (!p || p.done) return;
  const dt = p.lastAt === 0 ? 0 : Math.min(250, now - p.lastAt);
  p.lastAt = now;
  if (dt > 0) {
    p.player.tick(dt);
    if (p.cursor && p.cursor.ticks > 0) {
      const speed = dt / (TutorialPlayer.TICK_MS * p.cursor.ticks);
      const dx = p.cursor.toX - p.cursor.x;
      const dy = p.cursor.toY - p.cursor.y;
      p.cursor.x = Math.abs(dx) <= 1 ? p.cursor.toX : p.cursor.x + dx * speed;
      p.cursor.y = Math.abs(dy) <= 1 ? p.cursor.toY : p.cursor.y + dy * speed;
      if (p.cursor.x === p.cursor.toX && p.cursor.y === p.cursor.toY) p.cursor.ticks = 0;
    }
  }
  if (p.player.finished) p.done = true;
}

/** Clic/Enter: avanza el paso que esperaba. */
export function advanceTutorial(state: TutorialUiState): void {
  state.play?.player.advance();
}

/** Vuelve al menú de tutorial (o sale del modo). */
export function leaveTutorialPlay(state: TutorialUiState): void {
  state.play = null;
}

// ------------------------------------------------ dibujo

type Images = Map<string, HTMLImageElement>;

/** Retrato del tutorial por juego y lado (manifiesto bustup_l/r.txt). Solo
 *  Yugi los trae en su Data.dat; Kaiba/Joey no (se omite el dibujo). */
export function bustupAsset(game: Game, side: 0 | 1): string {
  if (game === Game.Yugi) return side === 0 ? 'tutorial/bustup_yugi_t_l01.png' : 'tutorial/bustup_yugi_t_r01.png';
  return 'tutorial/bustup_null.png';
}

function image(images: Images, game: Game, rel: string): HTMLImageElement | null {
  const img = images.get(assetPath(game, rel));
  return img && img.complete && img.naturalWidth > 0 ? img : null;
}

/** Texto de diálogo sin los códigos de formato `@N` del original; `<HR>`
 *  es el salto de párrafo de los textos DLG. */
export function stripDialogCodes(line: string): string {
  return line.replace(/@./g, '').replace(/<HR>/g, '\n');
}

/**
 * Dibuja la pantalla completa (menú o reproducción). `drawBoard` (opcional)
 * pinta el tablero del duelo de fondo antes del overlay, como el original.
 */
export function renderTutorial(state: TutorialUiState, ctx: CanvasRenderingContext2D, images: Images, drawBoard?: () => void): void {
  if (state.play) {
    renderPlay(state, ctx, images, drawBoard);
    return;
  }
  const bg = image(images, state.game, 'tutorial/menu_menu00.png');
  if (bg) ctx.drawImage(bg, 0, 0, W, H);
  else {
    ctx.fillStyle = '#140f08';
    ctx.fillRect(0, 0, W, H);
  }
  const items = tutorialMenuItems(state.count);
  items.forEach((item, i) => {
    const pos = tutorialMenuPos(i, items.length);
    const selected = i === state.sel;
    const name = item.id === 0
      ? 'tutorial/menu_menu_end.png'
      : `tutorial/menu_menu0${item.id}_${selected ? 'b' : 'a'}.png`;
    const art = image(images, state.game, name);
    if (art) ctx.drawImage(art, SX(pos.x), SY(pos.y), art.width * (W / 800), art.height * (H / 600));
    else {
      ctx.fillStyle = selected ? '#ffd700' : '#b89b50';
      ctx.font = `bold ${Math.round(SY(16))}px monospace`;
      ctx.fillText(item.label, SX(pos.x), SY(pos.y + 12));
    }
  });
  if (state.count === 0) {
    center(ctx, 'El modo Tutorial no est\u00e1 disponible para este juego.', SY(320), '#fff', SY(16));
    center(ctx, 'Falta el guion de tutorial del original.', SY(350), '#aaa', SY(12));
  }
  if (state.error) center(ctx, state.error, SY(560), '#f88', SY(12));
}

function renderPlay(state: TutorialUiState, ctx: CanvasRenderingContext2D, images: Images, drawBoard?: () => void): void {
  const p = state.play!;
  if (drawBoard && state.duel) {
    drawBoard(); // tablero real del duelo de fondo
  } else {
    ctx.fillStyle = '#0d0a06';
    ctx.fillRect(0, 0, W, H);
  }
  // Bustup: izquierdo en (0,75), derecho espejado (manifiesto bustup_l/r.txt).
  // Solo Yugi trae retratos en su Data.dat; sin arte el paso se salta.
  if (p.bust !== null) {
    const art = image(images, state.game, bustupAsset(state.game, p.bust));
    if (art) {
      const w = art.width * (W / 800);
      const h = art.height * (H / 600);
      const x = p.bust === 0 ? 0 : W - w;
      ctx.drawImage(art, x, SY(75), w, h);
    }
  }
  // Ventana de diálogo: fuki del original, ubicada por la fila de
  // presentación decodificada (TEXT_ROWS: y=500 abajo, y=100 arriba;
  // FUN_00468470 dibuja el texto en (x, y - 0x40)).
  const row = p.text ? textRow(p.text.row) : null;
  const winY = row && row.y < 300 ? SY(60) : SY(400);
  const textX = row ? SX(Math.max(16, row.x)) : SX(60);
  const fuki = image(images, state.game, 'tutorial/fuki_tutorial_win0.png');
  if (fuki) ctx.drawImage(fuki, SX(60), winY, SX(680), SY(120));
  else {
    ctx.fillStyle = 'rgba(20,14,6,0.92)';
    ctx.fillRect(SX(40), winY, SX(720), SY(120));
    ctx.strokeStyle = '#d4af37';
    ctx.lineWidth = 2;
    ctx.strokeRect(SX(40), winY, SX(720), SY(120));
  }
  if (p.text) {
    ctx.fillStyle = '#fff';
    ctx.font = `${Math.round(SY(13))}px monospace`;
    wrap(ctx, stripDialogCodes(p.text.line), textX, winY + SY(30), SX(640), SY(18));
  }
  // Cursor/flecha (el arte no está decodificado: triángulo simple, aproximación).
  if (p.cursor) {
    const { x, y } = p.cursor;
    ctx.fillStyle = '#ffd700';
    ctx.beginPath();
    ctx.moveTo(SX(x), SY(y));
    ctx.lineTo(SX(x) + SX(12), SY(y) + SY(8));
    ctx.lineTo(SX(x), SY(y) + SY(16));
    ctx.closePath();
    ctx.fill();
  }
  if (p.done) center(ctx, 'Fin del tutorial - clic para volver', SY(560), '#aaa', SY(12));
  else if (p.text || p.bust !== null) center(ctx, 'clic para continuar', SY(560), '#888', SY(11));
}

function center(ctx: CanvasRenderingContext2D, text: string, y: number, color: string, size: number): void {
  ctx.fillStyle = color;
  ctx.font = `${Math.round(size)}px monospace`;
  ctx.fillText(text, SX(400) - ctx.measureText(text).width / 2, y);
}

function wrap(ctx: CanvasRenderingContext2D, text: string, x: number, y: number, maxW: number, lineH: number): void {
  let yy = y;
  for (const paragraph of text.split('\n')) {
    let line = '';
    for (const word of paragraph.split(' ')) {
      const test = line ? `${line} ${word}` : word;
      if (ctx.measureText(test).width > maxW && line) {
        ctx.fillText(line, x, yy);
        yy += lineH;
        line = word;
      } else {
        line = test;
      }
    }
    if (line) ctx.fillText(line, x, yy);
    yy += lineH;
  }
}

// ------------------------------------------------ interacción

/** Rect del item `i` del menú (para clics). */
export function tutorialItemRect(index: number, total: number): { x: number; y: number; w: number; h: number } {
  const pos = tutorialMenuPos(index, total);
  return { x: SX(pos.x), y: SY(pos.y), w: SX(200), h: SY(36) };
}

/** Clic en la pantalla. Devuelve true si lo consumió. */
export function handleTutorialClick(state: TutorialUiState, x: number, y: number): boolean {
  if (state.play) {
    advanceTutorial(state);
    return true;
  }
  const items = tutorialMenuItems(state.count);
  for (let i = 0; i < items.length; i++) {
    const r = tutorialItemRect(i, items.length);
    if (x >= r.x && x < r.x + r.w && y >= r.y && y < r.y + r.h) {
      state.sel = i;
      return true;
    }
  }
  return false;
}

/**
 * Enter/clic sobre el item seleccionado: arranca el guion o sale con END.
 * Devuelve true si lo consumió (y false si hay que salir del modo tutorial).
 */
export function confirmTutorialSelection(state: TutorialUiState): boolean {
  const items = tutorialMenuItems(state.count);
  const item = items[state.sel];
  if (!item) return true;
  if (item.id === 0) return false; // END: la UI sale al submenú
  void startTutorial(state, item.id);
  return true;
}

/** Tecla en el menú (flechas + Enter); true si la consumió. */
export function handleTutorialKey(state: TutorialUiState, key: string): boolean {
  if (state.play) {
    if (key === 'Escape') { leaveTutorialPlay(state); return true; }
    if (key === ' ' || key === 'Enter') { advanceTutorial(state); return true; }
    return true;
  }
  const last = tutorialMenuItems(state.count).length - 1;
  if (key === 'ArrowUp') { state.sel = Math.max(0, state.sel - 1); return true; }
  if (key === 'ArrowDown') { state.sel = Math.min(last, state.sel + 1); return true; }
  if (key === 'Escape') return false;
  return false;
}

export { TUTORIAL_MENU_POS };
