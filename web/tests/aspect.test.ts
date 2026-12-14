import { describe, it, expect } from 'vitest';
import { canvasInlineStyle, loadOriginalAspect, saveOriginalAspect } from '../src/aspect';

function fakeStorage(init: Record<string, string> = {}) {
  const data = { ...init };
  return {
    getItem: (k: string) => data[k] ?? null,
    setItem: (k: string, v: string) => { data[k] = v; },
    data,
  };
}

describe('original aspect mode', () => {
  it('persists the preference', () => {
    const s = fakeStorage();
    expect(loadOriginalAspect(s)).toBe(false);
    saveOriginalAspect(true, s);
    expect(loadOriginalAspect(s)).toBe(true);
    saveOriginalAspect(false, s);
    expect(loadOriginalAspect(s)).toBe(false);
  });

  it('fails closed without storage or when storage throws', () => {
    expect(loadOriginalAspect(undefined)).toBe(false);
    expect(loadOriginalAspect({ getItem: () => { throw new Error('nope'); } })).toBe(false);
    expect(() => saveOriginalAspect(true, { setItem: () => { throw new Error('nope'); } })).not.toThrow();
  });

  it('sizes the canvas to the largest 4:3 that fits and clears the inline style otherwise', () => {
    expect(canvasInlineStyle(true, 1920, 1080)).toEqual({ width: '1440px', height: '1080px', maxHeight: '' });
    expect(canvasInlineStyle(true, 800, 1000)).toEqual({ width: '800px', height: '600px', maxHeight: '' });
    expect(canvasInlineStyle(false, 1920, 1080)).toEqual({ width: '', height: '', maxHeight: '' });
  });
});
