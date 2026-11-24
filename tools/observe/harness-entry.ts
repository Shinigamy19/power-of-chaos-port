// T2/T4 — Deterministic harness for observing the web port without rAF.
// Imports the REAL src/ modules, drives duel state on demand and renders
// synchronously. Exposes window.__H so a browser tool can step/compare.
import {
  createUI, render, handleClick, handleHover, handleKey, startDuel, tickRps,
  type UI,
} from '../../src/ui.js';
import {
  newDuel, duelResult, nextPhase, endTurn, enterBattle, enterMain2,
  applyAIAction, setAiHumanSeat, normalSummon, setMonster, setSpellTrap, attack,
  cardAtk, cardDef,
} from '../../src/duel.js';
import { Game } from '../../src/catalog.js';
import { RpsCarousel } from '../../src/rps.js';
import { TurnBannerPresenter } from '../../src/turn-banner.js';

const canvas = document.getElementById('port') as HTMLCanvasElement;
const originalCanvas = document.getElementById('original') as HTMLCanvasElement;
const compareCanvas = document.getElementById('comparison') as HTMLCanvasElement;
const stateEl = document.getElementById('state');
const ui: UI = createUI(canvas);

let manifest: Array<{ id: string; file: string; note: string }> = [];
let currentOriginal: HTMLImageElement | null = null;
let consumedFx = 0;
let turnClock = 0;

// --- helpers ---------------------------------------------------------------

function pushNewFx(): void {
  const events = ui.duel?.fxEvents ?? [];
  while (consumedFx < events.length) ui.fx.enqueue(events[consumedFx++]);
  ui.fxDraws = ui.fx.advance(16);
}

/**
 * Lleva el motor FX a estado estacionario sin rAF: un salto de tiempo grande
 * expira todas las timelines. Se repite por si se promueve un CutIn pendiente
 * (la promoción crea una timeline nueva con startMs = tiempo actual).
 */
function settleFxNow(): void {
  const events = ui.duel?.fxEvents ?? [];
  while (consumedFx < events.length) ui.fx.enqueue(events[consumedFx++]);
  for (let i = 0; i < 8 && ui.fx.active; i++) ui.fx.advance(10000);
  ui.fxDraws = [];
}

function draw(): void {
  pushNewFx();
  render(ui);
  paintState();
}

function paintState(): void {
  if (!stateEl) return;
  stateEl.textContent = JSON.stringify(snapshot(), null, 2);
}

function snapPlayer(game: Game): unknown {
  const p = ui.duel?.players.get(game);
  return p ? {
    lp: p.lp,
    hand: p.hand.map((c) => c.id),
    field: p.field.filter(Boolean).map((c: any) => ({ id: c.id, faceUp: c.faceUp, position: c.position, atk: cardAtk(ui.duel!, c), def: cardDef(ui.duel!, c) })),
    st: p.st.filter(Boolean).map((c: any) => ({ id: c.id, faceUp: c.faceUp })),
    grave: p.grave.slice(-8),
    deck: p.deck.length,
    normalSummoned: p.normalSummonedThisTurn,
  } : null;
}

function snapshot(): Record<string, unknown> {
  const d = ui.duel;
  const fx = d?.fxEvents ?? [];
  const games = d ? [...d.players.keys()] : [];
  const players: Record<string, unknown> = {};
  for (const g of games) players[String(g)] = snapPlayer(g);
  return {
    screen: ui.screen,
    phase: d?.phase ?? null,
    turnPlayer: d?.turnPlayer ?? null,
    duelGame: ui.duelGame,
    result: d ? duelResult(d) : null,
    openingTurn: d?.openingTurn ?? null,
    window: d?.window ?? null,
    selfTriggers: d?.selfTriggers ?? [],
    fxCount: fx.length,
    lastFx: fx.slice(-6).map((e) => ({ kind: e.kind, text: e.text, side: e.side })),
    players,
    log: (d?.log ?? []).slice(-8),
  };
}

/**
 * `HTMLImageElement.decode()` se cuelga en esta pestaña aunque la imagen ya
 * esté completa (complete=true, naturalWidth>0). Cargamos por eventos con un
 * guard de timeout para que el scenario nunca quede colgado.
 */
function loadImageSafe(src: string): Promise<HTMLImageElement> {
  const img = new Image();
  return new Promise((resolve) => {
    const done = () => resolve(img);
    img.onload = done;
    img.onerror = done;
    img.src = src;
    if (img.complete && img.naturalWidth > 0) done();
    setTimeout(done, 8000);
  });
}

async function loadOriginal(id: string): Promise<void> {
  const entry = manifest.find((m) => m.id === id);
  if (!entry || !originalCanvas) return;
  const img = await loadImageSafe('/tools/observe/' + entry.file);
  if (!img.naturalWidth) return;
  currentOriginal = img;
  const c = originalCanvas.getContext('2d')!;
  c.clearRect(0, 0, originalCanvas.width, originalCanvas.height);
  c.imageSmoothingEnabled = false;
  c.drawImage(img, 0, 0, originalCanvas.width, originalCanvas.height);
}

// --- command dispatch ------------------------------------------------------

type CmdResult = Record<string, unknown>;

function step(cmd: string, args: unknown[] = []): CmdResult {
  const d = ui.duel;
  const human = ui.duelGame ?? 0;
  const n = (i: number) => Number(args[i]);
  let ok: unknown = null;
  switch (cmd) {
    case 'render': break;
    // Observación del reparto: sitúa las blinds `ms` atrás en el tiempo.
    case 'blinds': ui.blindsAt = performance.now() - n(0); break;
    // Observación de FX: avanza el reloj del motor sin rAF.
    case 'fx': ui.fxDraws = ui.fx.advance(n(0)); break;
    // Banner de turno con reloj controlado (en el juego lo dispara main.ts).
    case 'turnclock': turnClock = n(0); ui.turnBanner = new TurnBannerPresenter(() => turnClock); break;
    case 'turnadvance': turnClock += n(0); break;
    case 'turn': ui.turnBanner.onTurnChanged(); ui.turnBanner.flash(); break;
    // Dispara un cut-in de invocación para comprobar que carga su arte.
    case 'cutin': if (d) (d.fxEvents ??= []).push({ kind: 'CutIn', side: 0, cardId: n(0) || 171, art: 'bust_up/shoukan/shoukan_1s.png' }); break;
    // Volteo de carta (el squash medido); Flip es audio-only.
    case 'flip': if (d) (d.fxEvents ??= []).push({ kind: 'CardFlip', side: 0, zone: n(0) || 0, cardId: n(1) || 171, faceUp: true }); break;
    case 'rivalsummon': if (d) (d.fxEvents ??= []).push({ kind: 'Summon', side: 1, zone: n(0) || 0, cardId: 171 }); break;
    case 'inspect': ui.inspectedId = n(0); ui.inspectedOwner = human as Game; ui.inspectedZone = 'hand'; break;
    case 'zombyraDemo': {
      if (!d) break;
      const me = d.players.get(human)!;
      const opp = [...d.players.values()].find((p) => p.game !== human)!;
      me.field.push({ id: 1523, owner: human, zone: 'field', position: 'attack', faceUp: true, summoningSick: false, attacked: false });
      opp.field.push({ id: 61, owner: opp.game, zone: 'field', position: 'attack', faceUp: true, summoningSick: false, attacked: false });
      d.openingTurn = false;
      d.phase = 'Battle';
      break;
    }
    case 'phase': ok = d ? nextPhase(d) : null; break;
    case 'endTurn': ok = d ? endTurn(d) : null; break;
    case 'battle': ok = d ? enterBattle(d) : null; break;
    case 'main2': ok = d ? enterMain2(d) : null; break;
    case 'hand': {
      const p = d?.players.get(human);
      if (p) p.hand.push({ id: n(0), owner: human, zone: 'hand', position: 'attack', faceUp: true, summoningSick: true, attacked: false });
      break;
    }
    case 'clearHand': {
      const p = d?.players.get(human);
      if (p) p.hand.length = 0;
      break;
    }
    case 'summon': ok = d ? normalSummon(d, human, n(0), (args[1] as 'attack' | 'defense') ?? 'attack') : null; break;
    case 'set': ok = d ? setMonster(d, human, n(0)) : null; break;
    case 'setST': ok = d ? setSpellTrap(d, human, n(0)) : null; break;
    case 'attack': ok = d ? attack(d, n(0), args.length > 1 ? n(1) : undefined) : null; break;
    case 'ai':
      if (d) { setAiHumanSeat(human); applyAIAction(d, d.turnPlayer); }
      break;
    case 'aiN':
      if (d) { setAiHumanSeat(human); for (let i = 0; i < n(0); i++) applyAIAction(d, d.turnPlayer); }
      break;
    case 'click': handleClick(ui, n(0), n(1)); break;
    case 'hover': handleHover(ui, n(0), n(1)); break;
    case 'key': handleKey(ui, String(args[0])); break;
    // RPS se dibuja directo: queremos comparar el LOOK de cada fase, no el azar.
    case 'rpsview': {
      ui.screen = 'rps';
      ui.menuGame = human as Game;
      ui.rpsPhase = String(args[0]) as typeof ui.rpsPhase;
      ui.rpsChoice = args.length > 1 ? n(1) : 0;
      ui.rpsCpu = args.length > 2 ? n(2) : 1;
      ui.rpsHumanWins = ui.rpsChoice === 2 || (ui.rpsChoice === 0 && ui.rpsCpu === 1) || (ui.rpsChoice === 1 && ui.rpsCpu === 0);
      ui.rpsAt = performance.now();
      ui.rpsAutoAt = 0;
      ui.rpsLitEye = 2;
      ui.rpsCarousel = new RpsCarousel();
      break;
    }
    case 'rpsTick': tickRps(ui, performance.now(), n(0) || 16); break;
    // RPS con reloj controlado: instante exacto para observar cada fase.
    case 'rpsTickAt': tickRps(ui, n(0), n(1) || 16); break;
    case 'rpsclock': ui.rpsAt = n(0); break;
    default: return { error: `unknown cmd ${cmd}` };
  }
  draw();
  return { cmd, ok, ...snapshot() };
}

function compare(mode: 'side' | 'blend' = 'side'): string {
  if (!compareCanvas) return '';
  const c = compareCanvas.getContext('2d')!;
  const W = compareCanvas.width, H = compareCanvas.height;
  c.clearRect(0, 0, W, H);
  if (mode === 'side') {
    c.imageSmoothingEnabled = false;
    c.drawImage(canvas, 0, 0, W / 2, H);
    if (currentOriginal) c.drawImage(currentOriginal, W / 2, 0, W / 2, H);
    c.strokeStyle = '#ffd700';
    c.lineWidth = 3;
    c.beginPath(); c.moveTo(W / 2, 0); c.lineTo(W / 2, H); c.stroke();
  } else {
    c.imageSmoothingEnabled = false;
    c.drawImage(canvas, 0, 0, W, H);
    if (currentOriginal) {
      c.globalAlpha = 0.5;
      c.drawImage(currentOriginal, 0, 0, W, H);
      c.globalAlpha = 1;
    }
  }
  return compareCanvas.toDataURL('image/jpeg', 0.7);
}

// --- guion de escenarios ---------------------------------------------------
// Cada paso ejecuta comandos sobre el duelo real y empareja un frame original
// capturado del demo (ver odd/tasks/observation-harness.md L3).
type ScenarioStep = { label: string; cmds: Array<[string, ...unknown[]]>; original?: string };

const SCENARIOS: Record<string, ScenarioStep[]> = {
  // t=40s del demo: Neo the Magic Swordsman (id 171) recién invocado.
  summon: [
    { label: 'neo-invocado', cmds: [['clearHand'], ['hand', 171], ['summon', 171]], original: 'field-summon' },
  ],
  // t=60s: Neo + Dragon Zombie (id 280) en campo (turnos distintos).
  field: [
    { label: 'neo-invocado', cmds: [['clearHand'], ['hand', 171], ['summon', 171]], original: 'field-summon' },
    { label: 'dragon-zombie', cmds: [['endTurn'], ['endTurn'], ['clearHand'], ['hand', 280], ['summon', 280]], original: 'field-attack' },
  ],
  // Secuencia de ataque directo a partir del campo anterior.
  attack: [
    { label: 'neo-invocado', cmds: [['clearHand'], ['hand', 171], ['summon', 171]], original: 'field-summon' },
    { label: 'dragon-zombie', cmds: [['endTurn'], ['endTurn'], ['clearHand'], ['hand', 280], ['summon', 280]], original: 'field-attack' },
    { label: 'fase-batalla', cmds: [['battle']] },
    { label: 'ataque-directo', cmds: [['attack', 171]] },
  ],
  turn: [
    { label: 'cambio-de-turno', cmds: [['endTurn']], original: 'field-turn' },
  ],
};

let scenarioCaps: string[] = [];

// --- public API ------------------------------------------------------------

const H = {
  async boot(game = 0): Promise<CmdResult> {
    ui.duel = null;
    startDuel(ui, game as Game, game as Game);
    const duel = ui.duel as { phase?: string } | null;
    consumedFx = 0;
    // Sin transición NI reparto: queremos el field ya asentado (blinds 520ms +
    // deal 2650ms + 10 cartas * 400ms = 6650ms).
    ui.blindsAt = performance.now() - 10000;
    // Estado estacionario: el banner ya se desvaneció (PHASE_BANNER_MS=1500).
    ui.lastDuelPhase = duel?.phase ?? '';
    ui.phaseBannerAt = performance.now() - 2000;
    // El juego real vuelve a dibujar por rAF mientras las imágenes cargan;
    // acá no hay rAF, así que esperamos a que terminen antes del primer render.
    await H.settle();
    draw();
    return snapshot();
  },
  async settle(): Promise<number> {
    for (let i = 0; i < 40; i++) {
      const all = [...ui.images.values()];
      const pending = all.filter((img) => !img.complete || img.naturalWidth === 0);
      if (pending.length === 0) return i;
      await new Promise((r) => setTimeout(r, 50));
    }
    return -1; // timeout: devolvemos igual, el fallback blanco queda visible
  },
  step,
  snapshot,
  settleFx(): CmdResult {
    settleFxNow();
    render(ui);
    paintState();
    return snapshot();
  },
  async originals(): Promise<unknown> {
    const res = await fetch('/tools/observe/originals/manifest.json');
    manifest = await res.json();
    return manifest;
  },
  async original(id: string): Promise<CmdResult> {
    await loadOriginal(id);
    return { id, loaded: !!currentOriginal };
  },
  compare,
  /**
   * Devuelve el canvas del port en chunks para poder reconstruirlo en disco
   * sin superar el límite de caracteres de una sola evaluate.
   */
  captureChunks(kind: 'port' | 'comparison' = 'port', size = 80000): Record<string, unknown> {
    const src = kind === 'comparison' ? compareCanvas : canvas;
    const b = src.toDataURL('image/jpeg', 0.55).split(',')[1];
    const parts: string[] = [];
    for (let i = 0; i < b.length; i += size) parts.push(b.slice(i, i + size));
    return { kind, len: b.length, parts };
  },

  /** Ejecuta un escenario guionado y guarda un side-by-side por paso. */
  async runScenario(name: string): Promise<Record<string, unknown>> {
    const steps = SCENARIOS[name];
    if (!steps) return { error: `unknown scenario ${name}`, available: Object.keys(SCENARIOS) };
    await H.boot(0);
    scenarioCaps = [];
    const results: Array<Record<string, unknown>> = [];
    for (const s of steps) {
      let last: Record<string, unknown> = {};
      for (const [cmd, ...args] of s.cmds) last = step(cmd, args);
      // El frame original está asentado: dejamos expirar los FX del paso para
      // comparar estado estable en vez de los rectángulos de fallback.
      settleFxNow();
      render(ui);
      // drawMiniCard carga el arte de cada monstruo bajo demanda; esperamos a
      // que esas imágenes terminen antes de capturar (el juego real lo hace
      // por rAF, acá no hay rAF).
      await H.settle();
      render(ui);
      if (s.original) await loadOriginal(s.original);
      compare('side');
      scenarioCaps.push(compareCanvas.toDataURL('image/jpeg', 0.55));
      results.push({ label: s.label, original: s.original ?? null, phase: last.phase, ok: last.ok });
    }
    return { scenario: name, steps: results, captures: scenarioCaps.length };
  },

  /** Devuelve un capture de escenario en chunks (índice 0..n-1). */
  async scenarioCapture(index: number, size = 75000): Promise<Record<string, unknown>> {
    const data = scenarioCaps[index];
    if (!data) return { error: `no capture ${index}`, count: scenarioCaps.length };
    // Reescalamos el capture GUARDADO del paso a 1280x360 para que el base64
    // quepa en un evaluate (el compareCanvas ya avanzó al último paso).
    const img = await loadImageSafe(data);
    const tmp = document.createElement('canvas');
    tmp.width = 1280; tmp.height = 360;
    const c = tmp.getContext('2d')!;
    c.imageSmoothingEnabled = false;
    c.drawImage(img, 0, 0, 1280, 360);
    const b = tmp.toDataURL('image/jpeg', 0.6).split(',')[1];
    const parts: string[] = [];
    for (let i = 0; i < b.length; i += size) parts.push(b.slice(i, i + size));
    return { index, len: b.length, parts };
  },
};

(window as any).__H = H;

// Precarga del manifiesto al abrir la página.
(async () => { try { await H.originals(); } catch { /* servidor sin manifest */ } })();

export {};
