import { describe, it, expect } from 'vitest';
import { existsSync } from 'node:fs';
import { resolve } from 'node:path';
import { DUEL_FX_ASSETS } from '../src/fx';
import { hasRealContent } from './fixtures/real-content';

// Los sprites de efecto se cargaban lazy en el primer FX, así que el primer
// summon/ataque mostraba el rectángulo de fallback mientras se descargaban.
// Esta lista se precarga al boot; estos tests la fijan y validan las rutas.

describe('DUEL_FX_ASSETS', () => {
  it('contains the sprites emitted by the duel FX presenters', () => {
    for (const rel of [
      'effect/eff_rainbow.png',
      'effect/eff_star0_y.png',
      'effect/eff_star1_b.png',
      'effect/atk_icon.png',
      'effect/atk_eff.png',
      // cursor_s.txt: el original dibuja el cursor en el canvas. Base (7,14)
      // y los estados de acción (7,30), entre ellos el globo "¡Ataque!".
      'cursor/cursor01.png',
      'cursor/cursor_s_atk.png',
      'cursor/cursor_s_summon.png',
      'cursor/cursor_s_set.png',
      'cursor/cursor_s_act.png',
      'cursor/cursor_s_flip.png',
      'cursor/cursor_s_fusion.png',
      'cursor/cursor_s_setatk.png',
      'cursor/cursor_s_setdef.png',
      'effect/expl1.png',
      'effect/eff_set_y.png',
      'effect/kouka_ue_y.png',
      'effect/kouka_sita_b.png',
      'effect/deck_shuf1.png',
      'effect/deck_shuf_waku_i.png',
      'effect/sp_sum_a1.png',
      'effect/sp_sum_d4.png',
    ]) {
      expect(DUEL_FX_ASSETS).toContain(rel);
    }
  });

  // The sprites live in the extracted asset bundles: needs npm run extract.
  it.skipIf(!hasRealContent)('every listed sprite exists in all three game bundles [needs extracted assets]', () => {
    for (const game of ['yugi', 'kaiba', 'joey']) {
      for (const rel of DUEL_FX_ASSETS) {
        const path = resolve(process.cwd(), 'assets', game, 'fx', rel);
        expect(existsSync(path), `${game}/${rel}`).toBe(true);
      }
    }
  });
});
