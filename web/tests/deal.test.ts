import { describe, it, expect } from 'vitest';
import {
  DEAL,
  dealTotalMs,
  dealLanded,
  dealFlight,
  dealOwnClock,
  dealState,
} from '../src/deal';

// Port literal de Android DealTimeline.kt (footage 2026-11-12_01-06-20.mp4).
// El reparto arranca después del lettering: rival primero, luego el jugador.

describe('deal timing', () => {
  it('lands one card every 400 ms and never exceeds the hand size', () => {
    expect(dealLanded(0, 5)).toBe(0);
    expect(dealLanded(400, 5)).toBe(1);
    expect(dealLanded(1250, 5)).toBe(3);
    expect(dealLanded(9000, 5)).toBe(5);
    expect(dealLanded(-5, 5)).toBe(0);
  });

  it('reports the in-air card progress and none once all landed', () => {
    expect(dealFlight(0, 5)).toBeCloseTo(0, 3);
    expect(dealFlight(200, 5)).toBeCloseTo(0.5, 3);
    expect(dealFlight(500, 5)).toBeCloseTo(0.25, 3);
    expect(dealFlight(2000, 5)).toBe(-1);
    expect(dealFlight(-5, 5)).toBe(-1);
  });

  it('starts the player hand when the rival hand ends', () => {
    expect(dealOwnClock(2000, 5)).toBe(0);
    expect(dealOwnClock(1600, 5)).toBe(-400);
    expect(dealTotalMs(5, 5)).toBe(10 * DEAL.CARD_MS);
    expect(DEAL.START_AFTER_BLINDS_MS).toBe(2650);
  });

  it('holds both hands hidden until the deal starts, rival first', () => {
    const blindsAt = 1000;
    const start = blindsAt + DEAL.START_AFTER_BLINDS_MS;
    expect(dealState(blindsAt, start - 1, 5, 5)).toMatchObject({
      oppLanded: 0, oppFlight: -1, ownLanded: 0, ownFlight: -1,
    });
    expect(dealState(blindsAt, start + 200, 5, 5)).toMatchObject({
      oppLanded: 0, oppFlight: 0.5, ownLanded: 0, ownFlight: -1,
    });
    expect(dealState(blindsAt, start + 400, 5, 5)).toMatchObject({
      oppLanded: 1, oppFlight: 0, ownLanded: 0, ownFlight: -1,
    });
    // Al terminar la mano rival arranca la propia.
    expect(dealState(blindsAt, start + 2000, 5, 5)).toMatchObject({
      oppLanded: 5, oppFlight: -1, ownLanded: 0, ownFlight: 0,
    });
    expect(dealState(blindsAt, start + 4000, 5, 5)).toBe(null);
  });
});
