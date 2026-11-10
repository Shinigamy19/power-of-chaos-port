import { describe, it, expect } from 'vitest';
import { SURFACE_WIDTH, SURFACE_HEIGHT, gameNames } from '../src/main';

describe('scaffold', () => {
  it('exposes 1280x720 surface (16:9 full-bleed)', () => {
    expect(SURFACE_WIDTH).toBe(1280);
    expect(SURFACE_HEIGHT).toBe(720);
  });

  it('lists the 3 games', () => {
    expect(gameNames()).toEqual(['Yugi the Destiny', 'Kaiba the Revenge', 'Joey the Passion']);
  });
});
