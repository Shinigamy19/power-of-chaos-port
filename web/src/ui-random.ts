/**
 * MT de interfaz del original (objeto global 0x5aed28 en Yugi_Pc.exe; Kaiba
 * 533640/5334e0, Joey 55c140/55c0e0 son la misma rutina). NO es el rand() del
 * CRT que usa el núcleo del duelo: lo comparten janken, bustos, reacciones,
 * mazo del rival, premios, efectos y tutorial (21 llamadores en Yugi).
 *
 * Port de `ui_random.gd` del reference: init de Knuth con el LCG 69069,
 * genrand clásico (tabla {0, 0x9908b0df}) e instancia compartida sembrada una
 * sola vez al arrancar con el reloj (0x40c140 siembra con GetTickCount).
 */

/** 531140: índice 0x271 = sin sembrar (al pedir un número se siembra con 0x1105). */
export const UNSEEDED = 0x271;

export class UiRandom {
  private mt: number[] = new Array(624).fill(0);
  private index = UNSEEDED;

  constructor(seed?: number) {
    if (seed !== undefined && seed >= 0) this.reseed(seed);
  }

  /** 530fe0: inicialización antigua de Knuth con el LCG 69069 (0x10dcd), mitad alta de dos pasos. */
  reseed(seed: number): void {
    let value = seed >>> 0;
    for (let i = 0; i < 624; i++) {
      const upper = value & 0xffff0000;
      value = (Math.imul(value, 69069) + 1) >>> 0;
      this.mt[i] = (upper | (value >>> 16)) >>> 0;
      value = (Math.imul(value, 69069) + 1) >>> 0;
    }
    this.index = 624;
  }

  /** 531140: genrand clásico (tabla {0, 0x9908b0df}). */
  next(): number {
    if (this.index >= 624) {
      if (this.index === UNSEEDED) this.reseed(0x1105);
      for (let i = 0; i < 624; i++) {
        const y = ((this.mt[i] & 0x80000000) | (this.mt[(i + 1) % 624] & 0x7fffffff)) >>> 0;
        this.mt[i] = (this.mt[(i + 397) % 624] ^ (y >>> 1) ^ (y & 1 ? 0x9908b0df : 0)) >>> 0;
      }
      this.index = 0;
    }
    let value = this.mt[this.index];
    this.index += 1;
    value = (value ^ (value >>> 11)) >>> 0;
    value = (value ^ ((value & 0xff3a58ad) << 7)) >>> 0;
    value = (value ^ ((value & 0xffffdf8c) << 15)) >>> 0;
    return (value ^ (value >>> 18)) >>> 0;
  }
}

// Instancia compartida (equivalente a `draw` en el port Godot).
let shared: UiRandom | null = null;
/** Semilla de la instancia compartida y números sacados desde entonces (diagnóstico). */
export let sharedSeed = -1;
export let sharedDraws = 0;

/** GetTickCount de 40c140: hora del sistema en ms, no el uptime del motor. */
export function clockSeed(): number {
  return Date.now() >>> 0;
}

export function seedShared(seed: number): void {
  if (!shared) shared = new UiRandom();
  shared.reseed(seed);
  sharedSeed = seed >>> 0;
  sharedDraws = 0;
}

/** FUN_00531140 sobre el objeto global 0x5aed28. */
export function draw(): number {
  if (!shared) seedShared(clockSeed());
  sharedDraws += 1;
  return shared!.next();
}

/** FUN_00401ba0: 0 sin llamar al MT si n == 0; si no, MT % n. */
export function drawMod(n: number): number {
  return n === 0 ? 0 : draw() % n;
}
