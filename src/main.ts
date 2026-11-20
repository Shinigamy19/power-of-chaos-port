// Punto de entrada del port web — conecta UI con el motor de duelo.
// Solo se ejecuta en contexto de navegador (document definido).
// Superficie disjunta de power-of-chaos-android/ y feat/fusion-deck.
import { createUI, render, handleClick, handleHover, handleKey, maybeAwardReward, maybeAutoSaveReplay, tickStart, tickRps, deckGestureDown, deckGestureMove, deckGestureUp, deckWheel, handleDeckLongPress } from './ui.js';
import { duelResult, applyAIAction, setAiLevelProvider, setAiHumanSeat } from './duel.js';
import { loadOptions, gameKey } from './content.js';

export const SURFACE_WIDTH = 1280;
export const SURFACE_HEIGHT = 720;

export function gameNames(): string[] {
  return ['Yugi the Destiny', 'Kaiba the Revenge', 'Joey the Passion'];
}

if (typeof document !== 'undefined') {
  const canvas = document.createElement('canvas');
  canvas.id = 'poc-canvas';
  canvas.width = 1280;
  canvas.height = 720;
  canvas.style.border = '2px solid #000';
  canvas.style.background = '#8b4513';
  document.body.appendChild(canvas);

  const ui = createUI(canvas);

  // Opciones (dificultad 1..9 por juego) alimentan a la IA.
  setAiLevelProvider((game) => loadOptions()[gameKey(game)].level);

  let lastFrameAt = 0;

  function frame(now: number) {
    const dtMs = lastFrameAt === 0 ? 0 : Math.max(0, now - lastFrameAt);
    lastFrameAt = now;
    maybeAwardReward(ui);
    maybeAutoSaveReplay(ui);
    tickStart(ui, now);
    tickRps(ui, now, dtMs);
    const duel = ui.duel;
    if (duel) {
      // T31: drenaje incremental del sink aditivo; fxConsumed es estable
      // porque fxPush nunca hace shift (tope = dejar de append).
      const events = duel.fxEvents ?? [];
      while (ui.fxConsumed < events.length) {
        const ev = events[ui.fxConsumed++];
        ui.fx.enqueue(ev);
        // T3: reproduce el clip del original para este efecto (audio-clips.ts).
        if (ui.duelGame !== null) ui.audio.play(ev.kind, gameKey(ui.duelGame));
      }
      ui.fxDraws = ui.fx.advance(dtMs);
    } else {
      ui.fxDraws = [];
    }
    render(ui);
    requestAnimationFrame(frame);
  }
  requestAnimationFrame(frame);

  function toCanvasCoords(ev: MouseEvent): { x: number; y: number } {
    const rect = canvas.getBoundingClientRect();
    return {
      x: ((ev.clientX - rect.left) * canvas.width) / rect.width,
      y: ((ev.clientY - rect.top) * canvas.height) / rect.height,
    };
  }

  canvas.addEventListener('mousedown', (ev) => {
    ui.audio.unlock(); // T3: primer gesto desbloquea el AudioContext
    const { x, y } = toCanvasCoords(ev);
    if (ui.screen === 'deck') deckGestureDown(ui, x, y);
    else handleClick(ui, x, y);
  });

  canvas.addEventListener('mouseup', (ev) => {
    if (ui.screen !== 'deck') return;
    const { x, y } = toCanvasCoords(ev);
    if (!deckGestureUp(ui, x, y)) handleClick(ui, x, y);
  });

  canvas.addEventListener('mousemove', (ev) => {
    const { x, y } = toCanvasCoords(ev);
    if (ui.screen === 'deck') deckGestureMove(ui, x, y);
    handleHover(ui, x, y);
  });

  canvas.addEventListener('contextmenu', (ev) => {
    if (ui.screen !== 'deck') return;
    ev.preventDefault();
    const { x, y } = toCanvasCoords(ev);
    handleDeckLongPress(ui, x, y);
  });

  canvas.addEventListener('wheel', (ev) => {
    if (ui.screen !== 'deck') return;
    ev.preventDefault();
    const { x, y } = toCanvasCoords(ev);
    deckWheel(ui, x, y, ev.deltaY);
  }, { passive: false });

  window.addEventListener('keydown', (ev) => {
    ui.audio.unlock(); // T3: el teclado también desbloquea el audio
    if (ev.key === ' ') ev.preventDefault();
    handleKey(ui, ev.key);
  });

  // Bucle de IA automática para el oponente en sus fases.
  let lastAiTime = 0;
  const AI_INTERVAL_MS = 1200;

  function aiLoop(now: number) {
    if (now - lastAiTime > AI_INTERVAL_MS) {
      lastAiTime = now;
      const duel = ui.duel;
      const human = ui.duelGame;
      // BUGFIX T30: los `return` tempranos saltaban el requestAnimationFrame
      // de abajo y mataban el bucle para siempre (a los 1,2 s sin duelo, o en
      // la primera ventana del humano). El bucle siempre se reprograma; solo
      // se omite la acción de la IA cuando no hay duelo o el humano debe
      // responder a su ventana primero.
      if (duel && human !== null) {
        setAiHumanSeat(human); // guard doble: applyAIAction jamás responde ventanas del humano
        const result = duelResult(duel);
        if (result === 'ongoing') {
          // T28: una ventana DUEÑA de la IA (su trampa ante TU acción, o su
          // self-trigger) la responde respond_window con su nivel — en ambos
          // turnos. Solo se espera cuando la ventana es del humano (prompt).
          if (duel.window !== undefined && duel.window.owner !== human) {
            applyAIAction(duel, duel.window.owner);
          } else if (duel.window === undefined && duel.turnPlayer !== human) {
            // La IA solo juega el turno del oponente, nunca el del humano.
            applyAIAction(duel, duel.turnPlayer);
          }
        }
      }
    }
    requestAnimationFrame(aiLoop);
  }
  requestAnimationFrame(aiLoop);
}
