// Voz del rival en los cut-ins (CutInPresenter.kt:421-446), derivada de la
// tabla de sonidos del EXE en 0x5ad3d0. Sólo Yugi trae estos clips (72 WAVs).
// Módulo puro: sin DOM ni audio.

/**
 * Escena d-series (0=d1, 1=d2, 2=d3) del handler 0x4024c0
 * (Android CutInPresenter.kt:409-418) para un daño con la vida restante, o
 * null si la vida es desconocida. El original elige al azar entre varias
 * escenas; el port cicla determinísticamente con `cycle`.
 */
export function damageSceneIndex(damage: number, life: number | null, cycle: number): number | null {
  if (life === null) return null;
  if (damage < 2000 && life > 4000) return damage < 1500 ? 0 : 2;
  const lethal = life <= 0;
  return lethal ? (cycle % 2 === 0 ? 2 : 1) : (cycle % 3 === 0 ? 2 : 1);
}

/** Enterada de la tabla: `yugi_NN.wav` con NN = index - 29. */
export function yugiVoice(index: number): string {
  return `yugi_${String(index - 29).padStart(2, '0')}`;
}

/**
 * Voz de una reacción al daño (handler 0x4024c0): d1 alterna 0x3e/0x40;
 * d3 con daño < 2000 → 0x3f; d3 con daño alto → 0x41; d2 → 0x42/0x43.
 */
export function damageVoice(sceneIndex: number, damage: number, cycle: number): string {
  return yugiVoice(
    sceneIndex === 0
      ? (cycle % 2 === 0 ? 0x3e : 0x40)
      : (damage < 2000 ? 0x3f : (sceneIndex === 2 ? 0x41 : 0x42 + cycle % 2)),
  );
}

/**
 * Voz de la activación PROPIA del rival (handler 0x401e00,
 * Android CutInPresenter.kt:458-474): raigeki 0x34, cambio de corazón 0x35,
 * reborn 0x36, trap hole 0x37, mirror force 0x38, multiply 0x5f, magical hats
 * 0x61, magic cylinder 0x62, spellbinding circle 0x63, chain destruction 0x64,
 * card destruction 0x65; cualquier otra trampa 0x32; otras magias, silencio.
 */
export function rivalActivationVoice(cardId: number, trap: boolean): string | null {
  const table: Record<number, number> = {
    336: 0x34, 1027: 0x35, 1008: 0x36, 1002: 0x37, 1056: 0x38,
    1232: 0x5f, 945: 0x61, 1214: 0x62, 348: 0x63, 969: 0x64, 1221: 0x65,
  };
  const index = table[cardId] ?? (trap ? 0x32 : null);
  return index === null ? null : yugiVoice(index);
}

/** Voz de la serie o (o1→0x50, o2→0x4b/0x4c, o3→0x51, o4→0x4d). */
export function opponentVoice(poolIndex: number, cycle: number): string {
  return yugiVoice(
    poolIndex === 0 ? 0x50
      : poolIndex === 1 ? 0x4b + cycle % 2
        : poolIndex === 2 ? 0x51 : 0x4d,
  );
}
