import { describe, it, expect } from 'vitest';
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { setFxCounter, setFxEnvelope, setFxStars, setFxStarRadius } from '../src/set-fx';

// Yugi_Pc.exe update 0x438c20 / draw 0x4390d0, decoded in Android
// SetFxPresenter.kt:8-25 / 64-83: 21 ticks (counter 12..252), cosine flash
// envelope peaking at 0x80, 8 stars on ONE fixed random radius 16..47.
describe('Set flash (decoded original)', () => {
  it('runs 21 ticks with counter 12..252', () => {
    expect(setFxCounter(0)).toBe(12);
    expect(setFxCounter(20)).toBe(252);
    expect(setFxCounter(21)).toBeNull();
  });

  it('uses the cosine envelope: peak at 0x80, faded at both ends', () => {
    const peak = setFxEnvelope(0x80);
    expect(peak.size).toBeGreaterThan(175);
    expect(peak.alpha).toBeCloseTo(1, 2);
    const start = setFxEnvelope(12);
    expect(start.size).toBeLessThan(peak.size);
    expect(start.alpha).toBeLessThan(1);
    const end = setFxEnvelope(252);
    expect(end.size).toBeLessThan(peak.size);
    expect(end.alpha).toBeLessThan(1);
    expect(setFxEnvelope(0x100).size).toBeLessThan(0.001);
  });

  it('places 8 stars on a fixed ring', () => {
    const stars = setFxStars(30);
    expect(stars).toHaveLength(8);
    for (const s of stars) expect(Math.hypot(s.x, s.y)).toBeCloseTo(30, 4);
  });

  it('picks one radius per set in 16..47', () => {
    expect(setFxStarRadius(0)).toBe(16);
    expect(setFxStarRadius(0.999)).toBe(47);
  });

  it('the web render uses the decoded envelope, not a linear rise', () => {
    const fx = readFileSync(join(process.cwd(), 'src', 'fx.ts'), 'utf8');
    expect(fx).toMatch(/setFxEnvelope\(/);
    expect(fx).toMatch(/setFxStars\(/);
    expect(fx).not.toMatch(/const rise = 176/);
  });
});
