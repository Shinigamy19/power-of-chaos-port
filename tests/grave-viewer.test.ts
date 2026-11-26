import { describe, it, expect } from 'vitest';
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { graveTitle, gravePanel, GRAVE_TITLES } from '../src/grave-viewer';

describe('grave viewer (Android GravePresenter, dlg_textspa.bin #327/#328)', () => {
  it('uses the game-owned labels', () => {
    expect(GRAVE_TITLES.own).toBe('Mi Cementerio:');
    expect(GRAVE_TITLES.opponent).toBe('Cementerio del adversario:');
    expect(graveTitle(true)).toBe('Mi Cementerio:');
    expect(graveTitle(false)).toBe('Cementerio del adversario:');
  });

  it('lists one row per card in engine order, including unknown ids', () => {
    const p = gravePanel([61, 99999, 63], (id) => (id === 61 ? 'Harpie' : id === 63 ? 'Tiger' : null), true);
    expect(p.title).toBe('Mi Cementerio:');
    expect(p.rows).toEqual(['Harpie', '#99999', 'Tiger']);
    expect(p.cards).toEqual([61, 99999, 63]); // orden del engine, sin reordenar
  });

  it('opens an empty panel with the label and no rows', () => {
    const p = gravePanel([], () => null, false);
    expect(p.title).toBe('Cementerio del adversario:');
    expect(p.rows).toEqual([]);
  });
});

describe('grave viewer wiring', () => {
  const ui = () => readFileSync(join(process.cwd(), 'src', 'ui.ts'), 'utf8');
  it('clicking either grave pile opens the viewer and any key closes it', () => {
    expect(ui()).toMatch(/PILE_MY_GY/);
    expect(ui()).toMatch(/graveViewer/);
    expect(ui()).toMatch(/ui\.graveViewer = null; return;/);
  });
});
