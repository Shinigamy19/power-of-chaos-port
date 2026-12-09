import { describe, it, expect } from 'vitest';
import { TutorialSpotlight } from '../src/tutorial-spotlight';

describe('tutorial spotlight', () => {
  it('decodes the rectangle packing (a, b, c)', () => {
    const s = new TutorialSpotlight();
    s.event({ rectangle: true, a: 1234, b: 567, c: 8901 });
    // left 123, top 405, half (277, 248), centro = (400, 653)
    expect(s.center).toEqual({ x: 400, y: 653 });
    expect(s.halfSize).toEqual({ x: 277, y: 248 });
  });

  it('decodes the circle as centre + radius', () => {
    const s = new TutorialSpotlight();
    s.event({ rectangle: false, a: 200, b: 150, c: 300 });
    expect(s.center).toEqual({ x: 200, y: 150 });
    expect(s.halfSize).toEqual({ x: 300, y: 300 });
  });

  it('interpolates from the full screen to the target over 256', () => {
    const s = new TutorialSpotlight();
    s.event({ rectangle: false, a: 200, b: 150, c: 300 });
    expect(s.state()).toMatchObject({ centerX: 400, centerY: 300, halfW: 500, halfH: 500, diameter: 1000 });
    while (s.busy) s.advance();
    expect(s.state()).toMatchObject({ centerX: 200, centerY: 150, halfW: 300, halfH: 300, diameter: 600 });
  });

  it('opens 16 then 32 per tick, and closes the same way', () => {
    const s = new TutorialSpotlight();
    s.event({ rectangle: false, a: 400, b: 300, c: 500 });
    s.advance();
    expect(s.counter).toBe(16);
    s.advance();
    expect(s.counter).toBe(48);
    while (s.busy) s.advance();
    expect(s.counter).toBe(256);
    s.close();
    s.advance();
    expect(s.counter).toBe(240);
    while (s.busy) s.advance();
    expect(s.counter).toBe(0);
  });

  it('tests the rectangle focus with exclusive right/bottom edges', () => {
    const s = new TutorialSpotlight();
    s.event({ rectangle: true, a: 0, b: 0, c: 0 }); // borde derecho 0x0 en (0,0)
    while (s.busy) s.advance();
    const st = s.state();
    expect(st.halfW).toBe(0);
    expect(s.inside(st.centerX, st.centerY, st)).toBe(false); // ancho 0: nada enfocado
  });

  it('tests the circular focus row by row', () => {
    const s = new TutorialSpotlight();
    s.event({ rectangle: false, a: 400, b: 300, c: 250 });
    while (s.busy) s.advance();
    const st = s.state();
    expect(st.diameter).toBe(500);
    expect(s.inside(400, 300, st)).toBe(true);
    expect(s.inside(400 + 249, 300, st)).toBe(true);
    expect(s.inside(400 + 250, 300, st)).toBe(false);
    expect(s.inside(400, 300 + 250, st)).toBe(false); // |dy| > floor(diameter/2)
  });
});
