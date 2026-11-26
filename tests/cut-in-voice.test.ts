import { describe, it, expect } from 'vitest';
import { damageVoice, opponentVoice, yugiVoice } from '../src/cut-in-voice';

// CutInPresenter.kt:421-446 — índices de la tabla de sonido del EXE
// (0x5ad3d0); yugiVoice(index) = yugi_(index-29).wav.
describe('cut-in voices (original sound table)', () => {
  it('maps exe sound indices to the shipped yugi_NN files', () => {
    expect(yugiVoice(0x3e)).toBe('yugi_33');
    expect(yugiVoice(0x50)).toBe('yugi_51');
  });

  it('damage reaction alternates the two d1 voices by cycle', () => {
    expect(damageVoice(0, 800, 0)).toBe('yugi_33');
    expect(damageVoice(0, 800, 1)).toBe('yugi_35');
    expect(damageVoice(1, 1200, 0)).toBe('yugi_34');
    expect(damageVoice(2, 2500, 0)).toBe('yugi_36');
  });

  it('opponent reaction voice follows the o-series scene index', () => {
    expect(opponentVoice(0, 0)).toBe('yugi_51');
    expect(opponentVoice(1, 0)).toBe('yugi_46');
    expect(opponentVoice(1, 1)).toBe('yugi_47');
    expect(opponentVoice(2, 0)).toBe('yugi_52');
    expect(opponentVoice(3, 0)).toBe('yugi_48');
  });
});
