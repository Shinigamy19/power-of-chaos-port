import { describe, it, expect } from 'vitest';
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { toggleFusionPick, fusionPickReady, fusionPickHint } from '../src/fusion-pick';

const hand = (index: number) => ({ fromField: false, index });
const field = (index: number) => ({ fromField: true, index });

describe('manual fusion material pick (FusionSelectionPresenter)', () => {
  it('is pre-filled, toggles off, and never exceeds need', () => {
    const first = toggleFusionPick([], hand(0), 2);
    expect(first).toEqual([hand(0)]);
    expect(toggleFusionPick(first, hand(0), 2)).toEqual([]);
    const full = toggleFusionPick(toggleFusionPick(first, field(1), 2), field(2), 2);
    expect(full).toEqual([hand(0), field(1)]);
  });

  it('distinguishes a hand copy from a field zone with the same index', () => {
    const chosen = toggleFusionPick([], hand(1), 2);
    expect(toggleFusionPick(chosen, field(1), 2)).toEqual([hand(1), field(1)]);
  });

  it('is ready only at exactly the needed count', () => {
    expect(fusionPickReady([hand(0)], 2)).toBe(false);
    expect(fusionPickReady([hand(0), field(1)], 2)).toBe(true);
    expect(fusionPickReady([], 0)).toBe(false);
    expect(fusionPickHint(2, 1)).toContain('(1/2)');
  });

  it('uses the game strings for the material prompt and confirm', () => {
    const src = readFileSync(join(process.cwd(), 'src', 'dialog-text.ts'), 'utf8');
    expect(src).toMatch(/fusionMaterials:/);
    const ui = readFileSync(join(process.cwd(), 'src', 'ui.ts'), 'utf8');
    expect(ui).toMatch(/DIALOG\.fusionMaterials/);
    expect(ui).toMatch(/case 'fusion': \{[\s\S]*?ui\.fusionPick/);
  });
});
