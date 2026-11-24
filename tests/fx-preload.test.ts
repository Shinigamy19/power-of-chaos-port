import { describe, it, expect } from 'vitest';
import { existsSync } from 'node:fs';
import { resolve } from 'node:path';
import { DUEL_FX_ASSETS } from '../src/fx';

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
      // cursor_s.txt: cursor_?_atk = 攻撃. El original muestra el globo
      // "¡Ataque!" como cursor al elegir objetivo (capture 06-04-17 t=71.0).
      'cursor/cursor_s_atk.png',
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

  it('every listed sprite exists in all three game bundles', () => {
    for (const game of ['yugi', 'kaiba', 'joey']) {
      for (const rel of DUEL_FX_ASSETS) {
        const path = resolve(process.cwd(), 'assets', game, 'fx', rel);
        expect(existsSync(path), `${game}/${rel}`).toBe(true);
      }
    }
  });
});
