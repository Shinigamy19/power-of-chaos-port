import { describe, it, expect, vi, afterEach } from 'vitest';
import { handleHover, handleClick, handleKey, tickRps } from '../src/ui';
import { RpsCarousel } from '../src/rps';
import { Game } from '../src/catalog';

/**
 * RPS animation timing/state, ported from RpsActivity.kt:
 * - hover lights the tile with `_2` and slows the carousel to HELD=15 px/s
 *   (onTileHover / RpsCarousel.hold),
 * - a pick holds the lit `_3` hand + ONE lit eye for PICK_HOLD_MS=800 before
 *   showReveal (onPick / lightRandomEye),
 * - a tie clears the pick and resumes cruising (pickedTile = -1).
 */
function rpsUI(): any {
  return {
    screen: 'rps',
    menuGame: Game.Yugi,
    duel: null,
    rpsPhase: 'choose',
    rpsChoice: -1,
    rpsCpu: -1,
    rpsMsg: '',
    rpsAt: 0,
    rpsHumanWins: false,
    rpsFirstPlayer: undefined,
    rpsCarousel: new RpsCarousel(),
    rpsHeldSlot: -1,
    rpsLitEye: -1,
    rpsChoiceFirst: true,
    blindsAt: 0,
    audio: { playJanken: () => null, stopJankenLoop: () => {} },
  };
}

afterEach(() => vi.restoreAllMocks());

describe('RPS animations (RpsActivity.kt)', () => {
  it('hover lights a hand tile and slows the carousel, exit restores cruise', () => {
    const ui = rpsUI();
    handleHover(ui, 700, 550); // y=550 -> vy≈458, inside the hand row
    expect(ui.rpsHeldSlot).toBeGreaterThanOrEqual(0);
    for (let i = 0; i < 50; i++) ui.rpsCarousel.step(0.016);
    expect(ui.rpsCarousel.speed).toBeLessThanOrEqual(15.001); // HELD px/s

    handleHover(ui, 700, 100); // eyes row -> hand hover exits
    expect(ui.rpsHeldSlot).toBe(-1);
    for (let i = 0; i < 50; i++) ui.rpsCarousel.step(0.016);
    expect(ui.rpsCarousel.speed).toBeGreaterThan(59); // CRUISE px/s
  });

  it('a pick holds the lit hand and one lit eye for 800ms before reveal', () => {
    vi.spyOn(Math, 'random').mockReturnValue(0.1); // cpu = ROCK(0)
    const ui = rpsUI();
    ui.rpsAt = 1000;
    handleClick(ui, 700, 550); // slot 2 -> SCISSORS(2) beats ROCK(0)
    expect(ui.rpsPhase).toBe('pickHold');
    expect(ui.rpsChoice).toBe(2);
    expect(ui.rpsLitEye).toBeGreaterThanOrEqual(0);
    expect(ui.rpsLitEye).toBeLessThanOrEqual(3);
    expect(ui.rpsCarousel.speed).toBeLessThanOrEqual(60);

    // taps during the hold are ignored (no reveal skips)
    handleClick(ui, 700, 550);
    expect(ui.rpsPhase).toBe('pickHold');

    // rpsAt entero evita que (at+800)-at de 799.999... por punto flotante.
    ui.rpsAt = 1000;
    tickRps(ui, 1799);
    expect(ui.rpsPhase).toBe('pickHold');
    tickRps(ui, 1800);
    expect(ui.rpsPhase).toBe('reveal');
  });

  it('reveal starts after the single 800ms pickHold, not a second one', () => {
    vi.spyOn(Math, 'random').mockReturnValue(0.1); // cpu = ROCK(0), pick = SCISSORS(2)
    const ui = rpsUI();
    handleClick(ui, 700, 550);
    ui.rpsAt = 1000; // timestamps enteros: sin (a+800)-a = 799.999...
    expect(ui.rpsPhase).toBe('pickHold');

    tickRps(ui, 1800);
    expect(ui.rpsPhase).toBe('reveal');
    expect(ui.rpsAt).toBe(1800); // reveal arranca YA, sin pagar el hold dos veces

    // El panel y los tiros terminan a los 850ms, pero las placas de turno
    // entran a los CHOICE_DELAY_MS=2300 desde showReveal (RpsActivity.kt:454).
    tickRps(ui, 1800 + 850);
    expect(ui.rpsPhase).toBe('reveal');
    tickRps(ui, 1800 + 2300);
    expect(ui.rpsPhase).toBe('turn');
  });

  it('a human win waits for the tap; a loss auto-picks first after 1200ms', () => {
    vi.spyOn(Math, 'random').mockReturnValue(0.1); // cpu ROCK(0)
    const win = rpsUI();
    handleClick(win, 700, 550);
    win.rpsHumanWins = true; // forzamos el path de victoria del humano
    win.rpsAt = 1000;
    tickRps(win, 1800); // pickHold -> reveal
    expect(win.rpsPhase).toBe('reveal');
    tickRps(win, 1800 + 2300); // reveal -> turn
    expect(win.rpsPhase).toBe('turn');
    tickRps(win, 1800 + 2300 + 5000);
    expect(win.rpsPhase).toBe('turn'); // NUNCA auto-elige si ganó el humano
    handleClick(win, 640, 180); // placa PRIMERO (rect virtual 200,50..600,250)
    expect(win.rpsPhase).toBe('done');
    expect(win.rpsChoiceFirst).toBe(true);

    const lose = rpsUI();
    lose.rpsHumanWins = false;
    lose.rpsPhase = 'reveal';
    lose.rpsAt = 1000;
    tickRps(lose, 3300); // reveal -> turn (2300ms)
    expect(lose.rpsPhase).toBe('turn');
    tickRps(lose, 3300 + 1199);
    expect(lose.rpsPhase).toBe('turn');
    tickRps(lose, 3300 + 1200);
    expect(lose.rpsPhase).toBe('done');
    expect(lose.rpsChoiceFirst).toBe(true);
  });

  it('leaving the RPS stops the janken loop (no music in the menu)', () => {
    const ui = rpsUI();
    const stop = vi.spyOn(ui.audio, 'stopJankenLoop');
    handleKey(ui, 'Escape');
    expect(ui.screen).toBe('duelSub');
    expect(stop).toHaveBeenCalled();
  });

  it('a tie clears the pick and resumes the carousel without a lit eye', () => {
    vi.spyOn(Math, 'random').mockReturnValue(2 / 3 + 0.01); // cpu = SCISSORS(2)
    const ui = rpsUI();
    handleHover(ui, 700, 550);
    handleClick(ui, 700, 550); // SCISSORS -> tie
    expect(ui.rpsPhase).toBe('choose');
    expect(ui.rpsMsg).toBe('¡Empate! Elige de nuevo.');
    expect(ui.rpsHeldSlot).toBe(-1);
    expect(ui.rpsLitEye).toBe(-1);
  });
});
