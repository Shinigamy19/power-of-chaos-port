import { describe, it, expect } from 'vitest';
import { NativeScrollBar } from '../src/native-scroll-bar';

function bar(maximum = 100, value = 0) {
  const seen: number[] = [];
  const b = new NativeScrollBar((v) => seen.push(v));
  b.setRange(maximum);
  b.setValue(value);
  return { b, seen };
}

describe('native scroll bar (pure state machine)', () => {
  it('maps value to the knob offset within track - knob', () => {
    const { b } = bar(100, 0);
    expect(b.knobOffset()).toBe(0);
    b.setValue(50);
    expect(b.knobOffset()).toBe(20);
    b.setValue(100);
    expect(b.knobOffset()).toBe(40); // track 80 - knob 40
    b.setValue(500); // clamp
    expect(b.value).toBe(100);
  });

  it('resolves hit zones in the original order', () => {
    const { b } = bar(100, 50);
    expect(b.hit(20, 100)).toBe(0); // fuera de x
    expect(b.hit(5, 5)).toBe(-1); // flecha arriba
    expect(b.hit(5, 14 + 80)).toBe(1); // flecha abajo
    expect(b.hit(5, 20)).toBe(-2); // página arriba (knob en 34)
    expect(b.hit(5, 50)).toBe(3); // knob
    expect(b.hit(5, 80)).toBe(2); // página abajo (knob termina en 74)
    expect(bar(0, 0).b.hit(5, 50)).toBe(0); // sin rango no hay zonas
  });

  it('steps by one on the arrows, by the page on the track and drags the knob', () => {
    const { b } = bar(100, 50);
    expect(b.press(5, 100, true)).toBe(true); // flecha abajo
    expect(b.value).toBe(51);
    b.press(5, 100, false);
    expect(b.press(5, 20, true)).toBe(true); // página arriba
    expect(b.value).toBe(21); // 51 - step 30
    b.press(5, 20, false);

    // Arrastre del knob: press en y=50 (knobOffset 20) y mover a y=54.
    bar(100, 50); // noop de referencia
    expect(b.press(5, 14 + b.knobOffset() + 2, true)).toBe(true);
    expect(b.move(14 + b.knobOffset() + 6)).toBe(true);
    expect(b.dragPixels).toBeGreaterThanOrEqual(0);
  });

  it('repeats after a 16-tick pause while held', () => {
    const { b } = bar(100, 0);
    b.press(5, 100, true); // flecha abajo: value 1
    expect(b.value).toBe(1);
    for (let i = 0; i < 15; i++) b.tick();
    expect(b.value).toBe(1); // pausa
    b.tick();
    expect(b.value).toBe(2); // tick 16
    b.tick();
    expect(b.value).toBe(3); // repetición cada tick
    b.press(5, 100, false);
    b.tick();
    expect(b.value).toBe(3); // soltado: no repite
  });
});
