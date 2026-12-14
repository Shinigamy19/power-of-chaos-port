/** Tabla de coseno del original (5325a0): int(cos(i*pi/256) * 65536), truncada por 585f5c. */
export const COS_FX: readonly number[] = Array.from({ length: 512 }, (_, i) =>
  Math.trunc(Math.cos((i * Math.PI) / 256) * 65536));

export const cosFx = (angle: number): number => COS_FX[angle & 511];
