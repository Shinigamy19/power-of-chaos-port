// Power of Chaos - motor del Modo Tutorial (presentación guiada).
// Port independiente del player de tutoriales del original: lee los guiones
// .ydr (magic 'YGR\0') y ejecuta sus verbos de presentación un paso a la vez.
// Superficie: power-of-chaos-web/src/tutorial.ts - disjunta de power-of-chaos-android/.
//
// Formato .ydr (REA 2026-11-29, Yugi_Pc.exe; ver tools/decode/replay_trace.py):
//   0x00 magic 'YGR\0'; 0x04 version byte 1; 0x06 u16 class marker;
//   0x08 u32 marker; 0x0c count; 0x10 per-file field;
//   0x18 deck1 (u16 count + ids); 0x70 deck2; records de 8 bytes desde
//   0xca (si u32@0xc6 == 0x105) o 0xcc: (u16 code, u16 ref, u16 param, u16 extra).
//   Bit 0x8000 de code = lado (p0/p1).
//
// Verbos del dispatcher FUN_0053aca0 (L42, L62):
//   0xeb BustWait  - muestra el bustup izquierdo (ref=0) o derecho (ref=1) y espera.
//   0xed TutorialText - muestra la línea de texto `ref` en la fila `param`.
//   0xec ClearFlags - limpia flags de UI.
//   0xef MoveTo    - mueve el cursor a (x=ref, y=param) en `extra` ticks.
//   0xf0 StopMove  - detiene el movimiento.
//   0xf1 WaitTicks - espera `ref` ticks.
//   0xf2 PanelState - estado de panel/sprite.
//   0xf3 WaitCondition - espera una condición/estado del usuario.
//   0x0004 EndScript - carga la presentación scripted final.

/** Un registro del guion .ydr. */
export interface TutorialRecord {
  code: number;   // sin el bit de lado
  side: number;   // 0 | 1 (bit 0x8000)
  ref: number;
  param: number;
  extra: number;
}

/** Magic 'YGR\0' del formato del original. */
export const YDR_MAGIC = [0x59, 0x47, 0x52, 0x00] as const;

/**
 * Lee los registros de un guion .ydr. Lanza si el magic no coincide o el
 * archivo está truncado; un .ydr sin registros devuelve [].
 */
export function parseTutorialYdr(bytes: Uint8Array): TutorialRecord[] {
  if (bytes.length < 0xcc) throw new Error('ydr too short');
  for (let i = 0; i < 4; i++) {
    if (bytes[i] !== YDR_MAGIC[i]) throw new Error('bad ydr magic');
  }
  const u16 = (at: number) => bytes[at] | (bytes[at + 1] << 8);
  const u32 = (at: number) => (bytes[at] | (bytes[at + 1] << 8) | (bytes[at + 2] << 16) | (bytes[at + 3] << 24)) >>> 0;
  // Inicio de registros: 0xca cuando u32@0xc6 == 0x105 (Conjuro de Campo),
  // 0xcc en el resto (replay_trace.py:62-64).
  const start = u32(0xc6) === 0x105 ? 0xca : 0xcc;
  const count = Math.floor((bytes.length - start) / 8);
  const out: TutorialRecord[] = [];
  for (let i = 0; i < count; i++) {
    const at = start + i * 8;
    const raw = u16(at);
    out.push({
      code: raw & 0x7fff,
      side: (raw & 0x8000) !== 0 ? 1 : 0,
      ref: u16(at + 2),
      param: u16(at + 4),
      extra: u16(at + 6),
    });
  }
  return out;
}

/**
 * Cabecera del .ydr con los dos mazos del guion (REA 2026-11-29,
 * replay_trace.py:58-61): u16 count + ids en 0x18 (deck1) y 0x70 (deck2).
 * El tutorial juega sobre un duelo real, así que estos mazos inicializan el
 * tablero de fondo.
 */
export function parseTutorialHeader(bytes: Uint8Array): { deck1: number[]; deck2: number[] } {
  const u16 = (at: number) => bytes[at] | (bytes[at + 1] << 8);
  const readDeck = (at: number): number[] => {
    if (at + 2 > bytes.length) return [];
    const n = Math.min(u16(at), 60);
    const out: number[] = [];
    for (let i = 0; i < n && at + 2 + i * 2 + 1 < bytes.length; i++) {
      out.push(u16(at + 2 + i * 2));
    }
    return out;
  };
  return { deck1: readDeck(0x18), deck2: readDeck(0x70) };
}

/** Verbos de presentación del dispatcher de replay (L42/L62). */
export const TutorialVerb = {
  BustWait: 0xeb,
  ClearFlags: 0xec,
  TutorialText: 0xed,
  MoveTo: 0xef,
  StopMove: 0xf0,
  WaitTicks: 0xf1,
  PanelState: 0xf2,
  WaitCondition: 0xf3,
  EndScript: 0x0004,
} as const;
export type TutorialVerb = (typeof TutorialVerb)[keyof typeof TutorialVerb];

/** Nombre del verbo (log/debug), '?' hex si no está mapeado. */
export function verbName(code: number): string {
  switch (code) {
    case 0xeb: return 'BustWait';
    case 0xec: return 'ClearFlags';
    case 0xed: return 'TutorialText';
    case 0xef: return 'MoveTo';
    case 0xf0: return 'StopMove';
    case 0xf1: return 'WaitTicks';
    case 0xf2: return 'PanelState';
    case 0xf3: return 'WaitCondition';
    case 0x0004: return 'EndScript';
    default: return `?${code.toString(16).padStart(4, '0')}`;
  }
}

// ------------------------------------------------ tabla de textos DLG

/**
 * Tabla de diálogos del original: `dlg_indxspa.bin` son offsets u32 a
 * `dlg_textspa.bin` (strings cp1252 terminadas en NUL; L43).
 */
export class DlgTable {
  private readonly text: Uint8Array;
  private readonly index: Uint32Array;

  private constructor(text: Uint8Array, index: Uint32Array) {
    this.text = text;
    this.index = index;
  }

  static parse(text: Uint8Array, index: Uint8Array): DlgTable {
    const n = Math.floor(index.length / 4);
    const offsets = new Uint32Array(n);
    for (let i = 0; i < n; i++) {
      offsets[i] = (index[i * 4] | (index[i * 4 + 1] << 8) | (index[i * 4 + 2] << 16) | (index[i * 4 + 3] << 24)) >>> 0;
    }
    return new DlgTable(text, offsets);
  }

  get count(): number {
    return this.index.length;
  }

  /** Línea `id` (cp1252), '' si el id no existe. */
  line(id: number): string {
    if (id < 0 || id >= this.index.length) return '';
    const start = this.index[id];
    if (start >= this.text.length) return '';
    let end = start;
    while (end < this.text.length && this.text[end] !== 0) end++;
    let out = '';
    for (let i = start; i < end; i++) out += cp1252Char(this.text[i]);
    return out;
  }
}

/** cp1252: ASCII + Latin-1 + los pocos caracteres especiales 0x80-0x9f del original. */
const CP1252_HIGH: Record<number, string> = {
  0x80: '\u20ac', 0x82: '\u201a', 0x83: '\u0192', 0x84: '\u201e', 0x85: '\u2026',
  0x86: '\u2020', 0x87: '\u2021', 0x88: '\u02c6', 0x89: '\u2030', 0x8a: '\u0160',
  0x8b: '\u2039', 0x8c: '\u0152', 0x8e: '\u017d', 0x91: '\u2018', 0x92: '\u2019',
  0x93: '\u201c', 0x94: '\u201d', 0x95: '\u2022', 0x96: '\u2013', 0x97: '\u2014',
  0x98: '\u02dc', 0x99: '\u2122', 0x9a: '\u0161', 0x9b: '\u203a', 0x9c: '\u0153',
  0x9e: '\u017e', 0x9f: '\u0178',
};

function cp1252Char(b: number): string {
  if (b < 0x80) return String.fromCharCode(b);
  const special = CP1252_HIGH[b];
  if (special !== undefined) return special;
  return String.fromCharCode(b);
}

// ------------------------------------------------ player del guion

/** Paso ya interpretado, listo para presentar. */
export type TutorialStep =
  | { kind: 'bust'; side: 0 | 1 }
  | { kind: 'text'; id: number; row: number }
  | { kind: 'move'; x: number; y: number; ticks: number; side: 0 | 1 }
  | { kind: 'stop' }
  | { kind: 'wait'; ticks: number }
  | { kind: 'clear' }
  | { kind: 'panel'; ref: number; param: number }
  | { kind: 'condition'; ref: number; param: number }
  | { kind: 'end'; ref: number }
  | { kind: 'unknown'; code: number; ref: number; param: number };

/** Interfaz que la UI consume para presentar cada paso. */
export interface TutorialPresenter {
  showBust(side: 0 | 1): void;
  hideBust(): void;
  showText(id: number, row: number, line: string): void;
  moveCursor(x: number, y: number, ticks: number, side: 0 | 1): void;
  stopCursor(): void;
  clear(): void;
  panel(ref: number, param: number): void;
  finish(): void;
  /** Verbos de motor del guion (re-drive del duelo); opcional. */
  duel?(record: TutorialRecord): void;
}

/**
 * Player: ejecuta el guion paso a paso. Los wait/esperas consumen ticks en
 * `tick()`; el texto y el bustup esperan `advance()` (clic del jugador), como
 * el "espera" del original (L42: 0xeb y 0xf3 esperan estado/usuario).
 */
export class TutorialPlayer {
  private index = 0;
  private timer = 0; // ticks restantes del paso actual
  private busy = false;
  private readonly records: TutorialRecord[];
  private readonly table: DlgTable;
  private readonly presenter: TutorialPresenter;

  /** Duración de un tick en ms. El bucle principal del original corre a 30 fps
   *  (REA: límite en 0x5aa180 = 0x1e, loop 0x40c140; 60 solo con -speedy),
   *  así que un tick es 1000/30 ms. */
  static readonly TICK_MS = 1000 / 30;

  constructor(records: TutorialRecord[], table: DlgTable, presenter: TutorialPresenter) {
    this.records = records;
    this.table = table;
    this.presenter = presenter;
  }

  get stepIndex(): number {
    return this.index;
  }

  get finished(): boolean {
    return this.index >= this.records.length;
  }

  /** Espera a que el jugador avance (texto/bustup visible). */
  get waitingForInput(): boolean {
    return this.busy;
  }

  /** Ejecuta el siguiente registro (auto-avanza los que no esperan). */
  next(): void {
    while (!this.finished && !this.busy && this.timer <= 0) this.runOne();
  }

  private runOne(): void {
    const r = this.records[this.index];
    this.index++;
    switch (r.code) {
      case 0xeb:
        this.presenter.showBust(r.ref === 1 ? 1 : 0);
        this.busy = true; // espera clic
        break;
      case 0xed: {
        const line = this.table.line(r.ref);
        this.presenter.showText(r.ref, r.param, line);
        this.busy = true; // espera clic
        break;
      }
      case 0xef:
        // Movimiento del cursor no bloqueante: el ritmo lo da el WaitTicks
        // que sigue en el guion y 0xf0 lo detiene.
        this.presenter.moveCursor(r.ref, r.param, r.extra, r.side as 0 | 1);
        break;
      case 0xf0:
        this.presenter.stopCursor();
        break;
      case 0xf1:
        this.timer = r.ref;
        break;
      case 0xec:
        this.presenter.clear();
        break;
      case 0xf2:
        this.presenter.panel(r.ref, r.param);
        break;
      case 0xf3:
        this.busy = true; // espera clic/condición
        break;
      case 0x0004:
        this.presenter.finish();
        this.index = this.records.length; // sale
        break;
      default:
        // Verbos de motor del guion: se re-drivean al tablero de fondo.
        this.presenter.duel?.(r);
        break; // sin efecto visual en el port
    }
  }

  /** Consume ms; los waits terminan y el guion sigue. */
  tick(ms: number): void {
    if (this.busy || this.finished) return;
    if (this.timer > 0) {
      this.timer -= ms / TutorialPlayer.TICK_MS;
      if (this.timer > 0) return;
      this.timer = 0;
    }
    this.next();
  }

  /** Clic del jugador: libera el paso que esperaba. El bustup queda visible
   *  hasta que un `0xec` (clear) o un nuevo bust lo cambie, como el original. */
  advance(): void {
    if (!this.busy) return;
    this.busy = false;
    this.next();
  }

  toStep(r: TutorialRecord): TutorialStep {
    switch (r.code) {
      case 0xeb: return { kind: 'bust', side: r.ref === 1 ? 1 : 0 };
      case 0xed: return { kind: 'text', id: r.ref, row: r.param };
      case 0xef: return { kind: 'move', x: r.ref, y: r.param, ticks: r.extra, side: r.side as 0 | 1 };
      case 0xf0: return { kind: 'stop' };
      case 0xf1: return { kind: 'wait', ticks: r.ref };
      case 0xec: return { kind: 'clear' };
      case 0xf2: return { kind: 'panel', ref: r.ref, param: r.param };
      case 0xf3: return { kind: 'condition', ref: r.ref, param: r.param };
      case 0x0004: return { kind: 'end', ref: r.ref };
      default: return { kind: 'unknown', code: r.code, ref: r.ref, param: r.param };
    }
  }
}

// ------------------------------------------------ menú del tutorial

/** Un item del menú de tutorial (los 4 primeros por juego + END). */
export interface TutorialMenuItem {
  /** 1..4 (guion tutorialN) o 0 = END. */
  id: number;
  label: string;
}

/** Items del menú para `count` tutoriales (Yugi 4, Kaiba 6, END siempre). */
export function tutorialMenuItems(count: number): TutorialMenuItem[] {
  const items: TutorialMenuItem[] = [];
  for (let i = 1; i <= count; i++) items.push({ id: i, label: `Tutorial ${i}` });
  items.push({ id: 0, label: 'Fin' });
  return items;
}

/** Posiciones del manifiesto `tutorial/menu.txt` (x*1000+y en 800x600). */
export const TUTORIAL_MENU_POS = {
  item0: { x: 300, y: 187 },
  itemPitchY: 50, // 300187 -> 300237 -> 300287 -> 300337
  end: { x: 457, y: 476 },
} as const;

/** Posición del item `index` (0-based) en el menú, o END si es el último. */
export function tutorialMenuPos(index: number, total: number): { x: number; y: number } {
  if (index >= total - 1) return TUTORIAL_MENU_POS.end;
  return { x: TUTORIAL_MENU_POS.item0.x, y: TUTORIAL_MENU_POS.item0.y + index * TUTORIAL_MENU_POS.itemPitchY };
}
