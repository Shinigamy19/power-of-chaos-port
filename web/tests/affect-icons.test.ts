import { describe, it, expect } from 'vitest';
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { affectIcon, affectAlpha } from '../src/affect-icons';

// AffectIconPresenter.kt / Yugi_Pc.exe 0x408360 (duel/effect/affect.txt).
describe('affect icons (equip/continuous/field)', () => {
  it('maps the spell/trap subtype to the native icon', () => {
    expect(affectIcon('Equip')).toBe('effect/ico_equip.png');
    expect(affectIcon('Continuous')).toBe('effect/ico_conti.png');
    expect(affectIcon('Field')).toBe('effect/ico_field.png');
    expect(affectIcon('Normal')).toBeNull();
    expect(affectIcon('Ritual')).toBeNull();
  });

  it('is drawn over face-up S/T zones by the duel renderer', () => {
    const ui = readFileSync(join(process.cwd(), 'src', 'ui.ts'), 'utf8');
    expect(ui).toMatch(/affectIcon\(def\.subtype\)/);
    expect(ui).toMatch(/affectAlpha\(performance\.now\(\)\)/);
    expect(ui).toMatch(/!row\.monsterRow && card\.faceUp/);
  });

  it('pulses alpha 0..7/8 on the shared cosine table, looping every 64 frames', () => {
    expect(affectAlpha(0)).toBeCloseTo(0, 2);
    expect(affectAlpha(16 * (1000 / 30))).toBeGreaterThan(0);
    // counter (frames*8)&0xff se repite cada 32 frames; la tabla coseno
    // completa (índice &0x1ff) lo hace cada 64. Usamos múltiplos exactos.
    const F = 1000 / 30;
    expect(affectAlpha(30 * F)).toBeCloseTo(affectAlpha(94 * F), 2);
    expect(affectAlpha(0)).toBeLessThanOrEqual(7 / 8);
  });
});
