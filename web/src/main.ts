// Punto de entrada del port web — conecta UI con el motor de duelo.
// Solo se ejecuta en contexto de navegador (document definido).
// Superficie disjunta de power-of-chaos-android/ y feat/fusion-deck.
import { createUI, render, handleClick, handleHover, handleKey, maybeAwardReward, maybeAutoSaveReplay, recordDuelOutcome, tickNotices, tickStart, tickRps, dealLandedTotal, dealRunning, graveWheel, deckGestureDown, deckGestureMove, deckGestureUp, deckWheel, handleDeckLongPress, applyAspectMode } from './ui.js';
import { duelResult, applyAIAction, setAiLevelProvider, setAiHumanSeat } from './duel.js';
import { loadOptions, gameKey } from './content.js';
import { holdAfterFx, RIVAL_TURN_OPEN_MS, RIVAL_TURN_END_MS } from './rival-pacing.js';
import { windowOpened, shuffleCueOffsets } from './audio-clips.js';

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
  // Hook de diagnóstico local: `?debug` expone el estado para inspección.
  if (location.search.includes('debug')) (window as unknown as { __poc: unknown }).__poc = ui;
  // Modo de ventana original 4:3 (opción de Opciones) + fondo decorativo.
  applyAspectMode(ui);
  window.addEventListener('resize', () => applyAspectMode(ui));

  // Opciones (dificultad 1..9 por juego) alimentan a la IA.
  setAiLevelProvider((game) => loadOptions()[gameKey(game)].level);

  let lastFrameAt = 0;
  // SoundBank.kt:142: WindowOpen -> chain.wav, sólo al abrir (no cada frame).
  let windowDuel: object | null = null;
  let windowWasOpen = false;

  function frame(now: number) {
    const dtMs = lastFrameAt === 0 ? 0 : Math.max(0, now - lastFrameAt);
    lastFrameAt = now;
    recordDuelOutcome(ui);
    maybeAwardReward(ui);
    maybeAutoSaveReplay(ui);
    tickNotices(ui, now);
    tickStart(ui, now);
    tickRps(ui, now, dtMs);
    {
      const r = ui.duel ? duelResult(ui.duel) : 'ongoing';
      ui.audio.syncDuel(ui.screen === 'duel' && !!ui.duel && ui.duelGame !== null,
        ui.duelGame !== null ? gameKey(ui.duelGame) : 'yugi',
        r === 'ongoing' || r === 'draw' ? r : r === ui.duelGame ? 'win' : 'lose');
    }
    const duel = ui.duel;
    if (duel) {
      if (windowDuel !== duel) { windowDuel = duel; windowWasOpen = false; }
      const isOpen = duel.window != null;
      if (windowOpened(windowWasOpen, isOpen) && ui.duelGame !== null) {
        ui.audio.playClip('chain', gameKey(ui.duelGame));
      }
      windowWasOpen = isOpen;
      // T31: drenaje incremental del sink aditivo; fxConsumed es estable
      // porque fxPush nunca hace shift (tope = dejar de append).
      const events = duel.fxEvents ?? [];
      while (ui.fxConsumed < events.length) {
        const ev = events[ui.fxConsumed++];
        ui.fx.enqueue(ev);
        if (ev.kind === 'TurnBanner') {
          // Android: rótulo con ciclo de color + banda azul de transición.
          ui.turnBanner.onTurnChanged();
          ui.turnBanner.flash();
        }
        // T3: reproduce el clip del original para este efecto (audio-clips.ts).
        if (ui.duelGame !== null) {
          const key = gameKey(ui.duelGame);
          if (ev.kind === 'Exodia') {
            // Los cinco cues suenan en sus umbrales REA (0/3160/5080/5720/8360ms).
            for (const at of [0, 3160, 5080, 5720, 8360]) {
              const name = `exodia_${'abcde'[[0, 3160, 5080, 5720, 8360].indexOf(at)]}`;
              setTimeout(() => ui.audio.playClip(name, key), at);
            }
          } else if (ev.kind === 'Shuffle') {
            // ShuffleFxPresenter (Android) suena card_move 4 veces (REA
            // 0x43a5c0, animations.md:339-345); el web antes sonarba una.
            for (const at of shuffleCueOffsets()) {
              setTimeout(() => ui.audio.playClip('card_move', key), at);
            }
          } else if (ev.kind === 'CutIn' && ev.voice) ui.audio.playClip(ev.voice, key);
          else if (ev.silent !== true) ui.audio.play(ev.kind, key);
          // SoundBank.DIRECT_ATTACK_CUE: attack.wav se superpone al daño
          // cuando el ataque fue directo (AudioDirector.kt:59).
          if (ev.kind === 'LpRoll' && ev.direct) ui.audio.playClip('attack', key);
        }
      }
      ui.fxDraws = ui.fx.advance(dtMs);
      // Reparto inicial: un card_move por carta asentada (DuelActivity.dealTick).
      const landed = dealLandedTotal(ui, duel, now);
      if (landed > ui.dealSounded) {
        ui.audio.playClip('card_move', ui.duelGame !== null ? gameKey(ui.duelGame) : 'yugi');
        ui.dealSounded = landed;
      }
      // DuelActivity.kt:2562 — subida de LP (0 = primer frame, no suena).
      const lpSum = [...duel.players.values()].reduce((sum, p) => sum + p.lp, 0);
      if (lpSum > ui.lpSumSeen && ui.lpSumSeen > 0) {
        ui.audio.playClip('life_up', ui.duelGame !== null ? gameKey(ui.duelGame) : 'yugi');
      }
      ui.lpSumSeen = lpSum;
    } else {
      windowDuel = null;
      windowWasOpen = false;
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

  canvas.addEventListener('mouseleave', () => {
    ui.pointerX = null;
    ui.pointerY = null;
    canvas.style.cursor = '';
  });

  canvas.addEventListener('contextmenu', (ev) => {
    if (ui.screen !== 'deck') return;
    ev.preventDefault();
    const { x, y } = toCanvasCoords(ev);
    handleDeckLongPress(ui, x, y);
  });

  canvas.addEventListener('wheel', (ev) => {
    const { x, y } = toCanvasCoords(ev);
    if (graveWheel(ui, x, y, ev.deltaY)) { ev.preventDefault(); return; }
    if (ui.screen !== 'deck') return;
    ev.preventDefault();
    deckWheel(ui, x, y, ev.deltaY);
  }, { passive: false });

  window.addEventListener('keydown', (ev) => {
    ui.audio.unlock(); // T3: el teclado también desbloquea el audio
    if (ev.key === ' ') ev.preventDefault();
    handleKey(ui, ev.key);
  });

  // Bucle de IA automática para el oponente. El intervalo NO es fijo: cada
  // acción espera el tiempo que su efecto mantiene ocupada la cola en el
  // original (RivalPacing.kt). El engine web aplica una acción por tick y
  // publica un fxEvent por acción, así que el hold se deriva de ese evento.
  let lastAiTime = 0;
  let aiDelay = RIVAL_TURN_OPEN_MS;
  let lastTurnPlayer: number | null = null;
  let lastFxCount = 0;

  function aiLoop(now: number) {
    // Online duels have two humans: the peer plays from its own machine, so
    // the local AI must never move for it.
    if (ui.lan?.session) {
      requestAnimationFrame(aiLoop);
      return;
    }
    const duel = ui.duel;
    const human = ui.duelGame;

    if (duel && human !== null && duel.turnPlayer !== human) {
      // RivalPacing.kt:50-55 — placa de turno (2670) + robo (550) antes del
      // primer movimiento; solo al abrir el turno, no al reanudar por ventana.
      if (lastTurnPlayer !== duel.turnPlayer) {
        lastTurnPlayer = duel.turnPlayer;
        lastFxCount = duel.fxEvents?.length ?? 0;
        aiDelay = RIVAL_TURN_OPEN_MS;
        lastAiTime = now;
      }
    } else if (human !== null) {
      lastTurnPlayer = null;
      lastFxCount = duel?.fxEvents?.length ?? 0;
    }

    // S1: el original espera a que caigan TODAS las cartas del reparto antes
    // de publicar el primer robo del rival.
    if (duel && now - lastAiTime > aiDelay && !dealRunning(ui, duel, now)) {
      lastAiTime = now;
      // BUGFIX T30: el bucle siempre se reprograma; solo se omite la acción
      // cuando no hay duelo o el humano debe responder su ventana primero.
      if (duel && human !== null) {
        setAiHumanSeat(human); // applyAIAction jamás responde ventanas del humano
        const result = duelResult(duel);
        if (result === 'ongoing') {
          const before = Math.max(lastFxCount, duel.fxEvents?.length ?? 0);
          const humanHadMonster = (duel.players.get(human)?.field.length ?? 0) > 0;
          const humanLpBefore = duel.players.get(human)?.lp ?? null;
          let acted = false;
          // T28: una ventana DUEÑA de la IA la responde con su nivel, en ambos
          // turnos. Solo se espera cuando la ventana es del humano (prompt).
          if (duel.window !== undefined && duel.window.owner !== human) {
            applyAIAction(duel, duel.window.owner);
            acted = true;
          } else if (duel.window === undefined && duel.turnPlayer !== human) {
            applyAIAction(duel, duel.turnPlayer);
            acted = true;
          }
          if (acted) {
            const events = duel.fxEvents ?? [];
            if (events.length > before) {
              // holdAfter de la acción recién publicada (RivalPacing.kt:72-105).
              const ev = events[events.length - 1];
              aiDelay = holdAfterFx(ev.kind, {
                rivalHadMonster: humanHadMonster,
                lpChanged: humanLpBefore !== null
                  && (duel.players.get(human)?.lp ?? humanLpBefore) !== humanLpBefore,
              });
              lastFxCount = events.length;
            } else {
              // Cambio de fase sin evento nuevo (p. ej. fin de turno).
              aiDelay = RIVAL_TURN_END_MS;
            }
          }
        }
      }
    }
    requestAnimationFrame(aiLoop);
  }
  requestAnimationFrame(aiLoop);
}
