// Punto de entrada del port web — conecta UI con el motor de duelo.
// Solo se ejecuta en contexto de navegador (document definido).
// Superficie disjunta de power-of-chaos-android/ y feat/fusion-deck.
import { createUI, render, handleClick, handleHover, handleKey, maybeAwardReward, deckGestureDown, deckGestureMove, deckGestureUp, deckWheel, handleDeckLongPress } from './ui.js';
import { duelResult, applyAIAction, setAiLevelProvider } from './duel.js';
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

  function frame() {
    maybeAwardReward(ui);
    render(ui);
    requestAnimationFrame(frame);
  }
  frame();

  function toCanvasCoords(ev: MouseEvent): { x: number; y: number } {
    const rect = canvas.getBoundingClientRect();
    return {
      x: ((ev.clientX - rect.left) * canvas.width) / rect.width,
      y: ((ev.clientY - rect.top) * canvas.height) / rect.height,
    };
  }

  canvas.addEventListener('mousedown', (ev) => {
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
      if (!duel || human === null) return;
      const result = duelResult(duel);
      // La IA solo juega el turno del oponente, nunca el del humano.
      if (result === 'ongoing' && duel.turnPlayer !== human) {
        applyAIAction(duel, duel.turnPlayer);
      }
    }
    requestAnimationFrame(aiLoop);
  }
  requestAnimationFrame(aiLoop);
}
