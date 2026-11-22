import { describe, it, expect } from 'vitest';
import { TurnBannerPresenter, TURN } from '../src/turn-banner';

// Port de TurnBannerPresenterTest.kt: reloj inyectado, sin DOM.

describe('turn banner (turno del siguiente jugador)', () => {
  it('rolls the measured palette in order and wraps', () => {
    let now = 1000;
    const tb = new TurnBannerPresenter(() => now);
    tb.onTurnChanged();
    now += 1;
    expect(tb.bannerTick()!.colorIndex).toBe(0);
    expect(tb.bannerTick()!.color).toBe(TURN.PALETTE[0]);
    now += TURN.CYCLE_STEP_MS;
    expect(tb.bannerTick()!.colorIndex).toBe(1);
    now += TURN.CYCLE_STEP_MS;
    expect(tb.bannerTick()!.colorIndex).toBe(2);
    now += TURN.CYCLE_STEP_MS;
    expect(tb.bannerTick()!.colorIndex).toBe(0);
  });

  it('interpolates between palette steps', () => {
    let now = 0;
    const tb = new TurnBannerPresenter(() => now);
    tb.onTurnChanged();
    now += Math.round(TURN.CYCLE_STEP_MS * (TURN.HOLD_FRACTION + (1 - TURN.HOLD_FRACTION) / 2));
    const mid = tb.bannerTick()!;
    const r = (mid.color >> 16) & 0xff;
    const b = mid.color & 0xff;
    expect(r).toBeGreaterThan(4);
    expect(r).toBeLessThan(252);
    expect(b).toBeLessThan(253);
    expect(b).toBeGreaterThan(66);
  });

  it('expires after the dwell and fades the last fifth', () => {
    let now = 0;
    const tb = new TurnBannerPresenter(() => now);
    tb.onTurnChanged();
    now += TURN.BANNER_MS * 0.9;
    expect(tb.bannerTick()!.alpha).toBeCloseTo(0.5, 2);
    now += TURN.BANNER_MS;
    expect(tb.bannerTick()).toBe(null);
    expect(tb.dueInMs()).toBe(null);
  });

  it('flashes the measured blue band and ends independently of the wordmark', () => {
    let now = 0;
    const tb = new TurnBannerPresenter(() => now);
    tb.flash();
    tb.onTurnChanged();
    now += 1;
    const f = tb.flashTick()!;
    expect(f.color).toBe(TURN.FLASH_BLUE);
    expect(f.alpha).toBeGreaterThan(0);
    now += TURN.FLASH_MS + 1;
    expect(tb.flashTick()).toBe(null);
    expect(tb.bannerTick()).not.toBe(null);
  });

  it('keeps the fixed original wordmark', () => {
    expect(TURN.WORDMARK).toBe('TURNO DEL SIGUIENTE JUGADOR');
  });
});
