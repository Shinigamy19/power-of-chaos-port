import { describe, it, expect } from 'vitest';
import { editorWindowFrame } from '../src/editor-window-motion';

// Valores de referencia del editor_window_motion.gd original corrido en Godot 4.3
// (tamaño 800x600, fases 1/2/3, contadores 0/64/128).
describe('editor window motion (apertura/cierre nativo)', () => {
  const size = { x: 800, y: 600 };

  it('phase 1 opens from 120% faded out to 100% opaque', () => {
    expect(editorWindowFrame(size, 1, 0)).toEqual({ size: { x: 960, y: 720 }, offset: { x: -80, y: -60 }, alpha: 0 });
    expect(editorWindowFrame(size, 1, 64)).toEqual({ size: { x: 846, y: 635 }, offset: { x: -23, y: -17 }, alpha: 181 });
    expect(editorWindowFrame(size, 1, 128)).toEqual({ size: { x: 800, y: 600 }, offset: { x: 0, y: 0 }, alpha: 255 });
  });

  it('phase 2 runs the same curve with the counter reversed', () => {
    expect(editorWindowFrame(size, 2, 0)).toEqual({ size: { x: 800, y: 600 }, offset: { x: 0, y: 0 }, alpha: 255 });
    expect(editorWindowFrame(size, 2, 64)).toEqual({ size: { x: 846, y: 635 }, offset: { x: -23, y: -17 }, alpha: 181 });
    expect(editorWindowFrame(size, 2, 128)).toEqual({ size: { x: 960, y: 720 }, offset: { x: -80, y: -60 }, alpha: 0 });
  });

  it('phase 3 shrinks the window away', () => {
    expect(editorWindowFrame(size, 3, 0)).toEqual({ size: { x: 800, y: 600 }, offset: { x: 0, y: 0 }, alpha: 1 });
    expect(editorWindowFrame(size, 3, 64)).toEqual({ size: { x: 754, y: 565 }, offset: { x: 23, y: 17 }, alpha: 182 });
    expect(editorWindowFrame(size, 3, 128)).toEqual({ size: { x: 640, y: 480 }, offset: { x: 80, y: 60 }, alpha: 1 });
  });
});
