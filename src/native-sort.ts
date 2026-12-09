/**
 * Ordenamiento de listas del original (reference `native_card_sort.gd`):
 * 4471b0 -> CRT 5860f0/586080, quicksort INESTABLE sin desempate. El orden de
 * elementos con la misma clave depende del algoritmo exacto, así que se porta
 * literal (mediana de tres) más la variante de Joey (pivote central al inicio).
 */

type Key<T> = (item: T) => number;

function swap<T>(items: T[], a: number, b: number): void {
  if (a === b) return;
  const temporary = items[a];
  items[a] = items[b];
  items[b] = temporary;
}

/** 4471b0 -> CRT 5860f0/586080: comparación sin desempate añadido. */
export function sortRecords<T>(items: T[], key: Key<T>, first = 0, last = -1): void {
  if (last < 0) last = items.length - 1;
  if (last <= first) return;
  let lo = first;
  let hi = last;
  const stack: [number, number][] = [];
  for (;;) {
    if (hi - lo + 1 <= 8) {
      while (hi > lo) {
        let largest = lo;
        for (let i = lo + 1; i <= hi; i++) {
          if (key(items[i]) > key(items[largest])) largest = i;
        }
        swap(items, largest, hi);
        hi -= 1;
      }
    } else {
      let mid = lo + ((hi - lo + 1) >> 1);
      if (key(items[lo]) > key(items[mid])) swap(items, lo, mid);
      if (key(items[lo]) > key(items[hi])) swap(items, lo, hi);
      if (key(items[mid]) > key(items[hi])) swap(items, mid, hi);
      let left = lo;
      let right = hi;
      for (;;) {
        if (left < mid) {
          left += 1;
          while (left < mid && key(items[left]) <= key(items[mid])) left += 1;
          if (left >= mid) {
            left += 1;
            while (left <= hi && key(items[left]) <= key(items[mid])) left += 1;
          }
        } else {
          left += 1;
          while (left <= hi && key(items[left]) <= key(items[mid])) left += 1;
        }
        right -= 1;
        while (right > mid && key(items[right]) > key(items[mid])) right -= 1;
        if (left > right) break;
        swap(items, left, right);
        if (mid === right) mid = left;
      }
      right += 1;
      if (mid < right) {
        right -= 1;
        while (right > mid && key(items[right]) === key(items[mid])) right -= 1;
        if (right <= mid) {
          right -= 1;
          while (right > lo && key(items[right]) === key(items[mid])) right -= 1;
        }
      } else {
        right -= 1;
        while (right > lo && key(items[right]) === key(items[mid])) right -= 1;
      }
      if (right - lo >= hi - left) {
        if (lo < right) stack.push([lo, right]);
        lo = left;
      } else {
        if (left < hi) stack.push([left, hi]);
        hi = right;
      }
      if (lo < hi) continue;
    }
    if (stack.length === 0) return;
    const pending = stack.pop()!;
    lo = pending[0];
    hi = pending[1];
  }
}

/** Joey CRT5c3ee9: pivote central intercambiado con primero, sin mediana de tres. */
export function sortJoey<T>(items: T[], key: Key<T>, first = 0, last = -1): void {
  if (last < 0) last = items.length - 1;
  if (last <= first) return;
  const stack: [number, number][] = [[first, last]];
  while (stack.length > 0) {
    const bounds = stack.pop()!;
    let lo = bounds[0];
    let hi = bounds[1];
    if (hi - lo + 1 <= 8) {
      while (hi > lo) {
        let largest = lo;
        for (let i = lo + 1; i <= hi; i++) {
          if (key(items[i]) > key(items[largest])) largest = i;
        }
        swap(items, largest, hi);
        hi -= 1;
      }
      continue;
    }
    swap(items, lo + ((hi - lo + 1) >> 1), lo);
    let left = lo;
    let right = hi + 1;
    for (;;) {
      left += 1;
      while (left <= hi && key(items[left]) <= key(items[lo])) left += 1;
      right -= 1;
      while (right > lo && key(items[right]) >= key(items[lo])) right -= 1;
      if (left > right) break;
      swap(items, left, right);
    }
    swap(items, lo, right);
    if (lo + 1 < right) stack.push([lo, right - 1]);
    if (left < hi) stack.push([left, hi]);
  }
}
