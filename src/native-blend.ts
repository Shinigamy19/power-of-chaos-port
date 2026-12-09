/**
 * Dibujo entre ticks nativos (reference `native_blend.gd`): cada valor calculado
 * en un tick se dibuja mezclado desde el del tick anterior, con un tick de
 * retraso. Lo discreto (fotogramas, texturas, textos) no se mezcla. El estado
 * de nodos de Godot no se porta: acá quedan la mezcla de valores, el reloj de
 * fracción y el emparejado de piezas.
 */

export const PRUNE_TICKS = 64;
export const PAIR_SEARCH_LIMIT = 32;

export interface Point { x: number; y: number }
export type BlendValue = number | Point;

/** [algo, pieza, posición]: lo que `pairs` empareja entre dos ticks. */
export type PairItem = readonly [unknown, unknown, Point];

function isPoint(v: BlendValue): v is Point {
  return typeof v === 'object';
}

export function mix(a: BlendValue, b: BlendValue, t: number): BlendValue {
  if (!isPoint(b)) return typeof a === 'number' ? a + (b - a) * t : b;
  if (!isPoint(a)) return b;
  return { x: a.x + (b.x - a.x) * t, y: a.y + (b.y - a.y) * t };
}

/** Camino corto entre ángulos, como lerp_angle de Godot. */
export function lerpAngle(from: number, to: number, weight: number): number {
  let delta = to - from;
  while (delta > Math.PI) delta -= Math.PI * 2;
  while (delta < -Math.PI) delta += Math.PI * 2;
  return from + delta * weight;
}

interface Entry { tick: number; previous: BlendValue; current: BlendValue }

export class NativeBlend {
  /** Interpolar al dibujar (en el reference: NativeClock.interpolate). */
  interpolate = true;

  private _fraction = 1;
  private tickCount = 0;
  private ticked = false;
  private stalled = false;
  private values = new Map<unknown, Entry>();

  /** Avance hacia el tick siguiente, 0..1. Si baja sin un tick() previo, se dibuja el último tick. */
  get fraction(): number {
    return this._fraction;
  }

  set fraction(value: number) {
    value = Math.max(0, Math.min(1, value));
    if (value < this._fraction && !this.ticked) this.stalled = true;
    this.ticked = false;
    this._fraction = value;
  }

  tick(): void {
    this.tickCount += 1;
    this.fraction = 1; // pasa por el setter, como el original
    this.ticked = true;
    this.stalled = false;
    if (this.tickCount % PRUNE_TICKS === 0) {
      for (const [key, entry] of this.values) {
        if (entry.tick < this.tickCount - 2) this.values.delete(key);
      }
    }
  }

  /** Valor que se dibuja: el del tick anterior mezclado hacia `value`. */
  at(key: unknown, value: BlendValue): BlendValue {
    let entry = this.values.get(key);
    if (!entry) {
      entry = { tick: this.tickCount, previous: value, current: value };
      this.values.set(key, entry);
      return value;
    }
    if (entry.tick !== this.tickCount) {
      entry.previous = entry.tick === this.tickCount - 1 && isPoint(entry.current) === isPoint(value)
        ? entry.current
        : value;
      entry.tick = this.tickCount;
    }
    entry.current = value;
    if (!this.interpolate || this.stalled || this.fraction >= 1 || same(entry.previous, value)) return value;
    return mix(entry.previous, value, this.fraction);
  }

  /** Ángulo en radianes: mezcla por el camino corto. */
  angle(key: unknown, value: number): number {
    this.at(key, value);
    if (!this.interpolate || this.stalled || this.fraction >= 1) return value;
    const entry = this.values.get(key)!;
    return lerpAngle(entry.previous as number, value, this.fraction);
  }

  /** El valor `key` salta: en este tick se dibuja sin mezclar. */
  cut(key: unknown): void {
    this.values.delete(key);
  }

  /** Otra clave pasa a nombrar lo mismo (p. ej. una carta que cambia de hueco). */
  rename(mapping: Map<unknown, unknown>): void {
    const moved = new Map<unknown, Entry>();
    for (const [oldKey, newKey] of mapping) {
      const entry = this.values.get(oldKey);
      if (entry) {
        moved.set(newKey, entry);
        this.values.delete(oldKey);
      }
    }
    for (const [newKey, entry] of moved) this.values.set(newKey, entry);
  }

  /**
   * Parejas [índice anterior, índice actual] de la misma pieza entre dos
   * ticks: primero las que siguen en el mismo sitio y después las más
   * cercanas. Cada elemento se usa una vez.
   */
  static pairs(prev: readonly PairItem[], cur: readonly PairItem[]): [number, number][] {
    const out: [number, number][] = [];
    const still = new Map<string, { piece: unknown; indices: number[] }>();
    prev.forEach((item, i) => {
      const key = `${String(item[1])}\u0000${item[2].x},${item[2].y}`;
      const found = still.get(key);
      if (found) found.indices.push(i);
      else still.set(key, { piece: item[1], indices: [i] });
    });
    const leftPrev = new Map<unknown, number[]>();
    const leftCur = new Map<unknown, number[]>();
    cur.forEach((item, j) => {
      const found = still.get(`${String(item[1])}\u0000${item[2].x},${item[2].y}`);
      if (found && found.indices.length > 0) {
        out.push([found.indices.shift()!, j]);
      } else {
        const list = leftCur.get(item[1]) ?? [];
        list.push(j);
        leftCur.set(item[1], list);
      }
    });
    for (const { piece, indices } of still.values()) {
      for (const i of indices) {
        const list = leftPrev.get(piece) ?? [];
        list.push(i);
        leftPrev.set(piece, list);
      }
    }
    for (const [piece, news] of leftCur) {
      const olds = (leftPrev.get(piece) ?? []).slice().sort((a, b) => a - b);
      if (olds.length === 0) continue;
      if (olds.length > PAIR_SEARCH_LIMIT || news.length > PAIR_SEARCH_LIMIT) {
        for (let k = 0; k < Math.min(olds.length, news.length); k++) out.push([olds[k], news[k]]);
        continue;
      }
      const candidates: [number, number, number][] = [];
      for (const j of news) {
        for (const i of olds) {
          const dx = prev[i][2].x - cur[j][2].x;
          const dy = prev[i][2].y - cur[j][2].y;
          candidates.push([dx * dx + dy * dy, i, j]);
        }
      }
      candidates.sort((p, q) => {
        if (p[0] !== q[0]) return p[0] - q[0];
        if (p[2] !== q[2]) return p[2] - q[2];
        return p[1] - q[1];
      });
      const used = new Set<string>();
      for (const [, i, j] of candidates) {
        if (used.has(`p${i}`) || used.has(`c${j}`)) continue;
        used.add(`p${i}`);
        used.add(`c${j}`);
        out.push([i, j]);
      }
    }
    return out;
  }
}

function same(a: BlendValue, b: BlendValue): boolean {
  if (isPoint(a) && isPoint(b)) return a.x === b.x && a.y === b.y;
  return a === b;
}
