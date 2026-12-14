import { describe, it, expect } from 'vitest';
import { BustUpState, END_MOUTH, START_MOUTH } from '../src/bust-up';

const positions = {
  pos: (i: number) => [{ x: 0, y: 0 }, { x: 100, y: 200 }, { x: 50, y: 60 }, { x: 70, y: 80 }][i] ?? { x: 0, y: 0 },
};

function until(b: BustUpState, counter: number, voiceOver = false): void {
  while (b.counter < counter && !b.done) b.step(voiceOver);
}

describe('bust-up state machine (entrada/salida)', () => {
  it('start: composes the background, then the bust with the voice at 0x80', () => {
    const b = new BustUpState(false, 1, positions);
    expect(b.step(false)).toBe(false);
    expect(b.screen2).toBe('bg');
    until(b, 0x80);
    expect(b.step(false)).toBe(true); // voz en 0x80
    expect(b.backHasYugi).toBe(true);
    expect(b.screen2).toBe('back');
  });

  it('start: yugi slides in from the right and stops at 0x60', () => {
    const b = new BustUpState(false, 0, positions);
    b.step(false);
    expect(b.frame().yugiX).toBe(50 + (0x60 - 4) * 0x10); // se dibuja con el contador ya sumado
    until(b, 0x60);
    expect(b.frame().yugiX).toBe(50);
    until(b, 0x100);
    expect(b.frame().yugiX).toBe(50);
  });

  it('start: eyes from 0x80 and the mouth cycles', () => {
    const b = new BustUpState(false, 0, positions);
    b.step(false);
    expect(b.frame().eyes).toBe(-1);
    until(b, 0x84);
    expect(b.frame().eyes).toBe(4);
    // boca por (c>>3)&3 sobre la tabla de entrada
    b.counter = 8;
    expect(b.frame().mouth).toBe(START_MOUTH[1]);
    b.counter = 32;
    expect(b.frame().mouth).toBe(0); // MOUTH[0] = ninguno
  });

  it('start: the voice end after 0x180 jumps the counter to 0x10000 and then blinks', () => {
    const b = new BustUpState(false, 0, positions);
    until(b, 0x184);
    b.step(true);
    expect(b.counter).toBe(0x10000);
    b.counter = 0x10010;
    b.step(false);
    expect(b.screen2).toBe('back'); // (c & 0x10) != 0
    b.counter = 0x10020;
    b.step(false);
    expect(b.screen2).toBe('flash');
    until(b, 0x10104);
    expect(b.done).toBe(true); // > 0x100ff
  });

  it('end: curtain sweep, background offset, bust and voice milestones', () => {
    const b = new BustUpState(true, 0, positions);
    until(b, 0x20);
    const f = b.frame();
    expect(f.curtainX).toBe(100 - 2 * (0x20 - 4) * 0x10);
    expect(f.backOffset).toBe((0x20 - 4) * 0x10 - 800);
    expect(b.step(false)).toBe(false);
    until(b, 0x60);
    expect(b.step(false)).toBe(true); // voz en 0x60
    expect(b.screen2).toBe('all');
    until(b, 0x100);
    expect(b.frame().eyes).toBe(5);
    b.counter = 0x40;
    expect(b.frame().yugiX).toBe(70 - 0x1f4); // deslizamiento mínimo desde 0x40
    b.counter = 8;
    expect(b.frame().mouth).toBe(END_MOUTH[1]);
    until(b, 0x10100);
    expect(b.done).toBe(true); // > 0x1007f
  });
});
