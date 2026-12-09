// Power of Chaos — extractor de assets del janken (piedra/papel/tijera).
// Convierte los BMP del janken del port Android (read-only) a PNG en
// assets/<game>/fx/janken/. Regenerable; no modifica el directorio Android.
//
//   node --experimental-strip-types tools/extract/extract-janken.ts
import { copyFileSync, existsSync, mkdirSync, readdirSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { decodeBmp, type Bitmap } from './bmp.ts';
import { encodePngRgba } from './png.ts';

function keyColorOfBitmap(b: Bitmap): [number, number, number] | null {
  const [r, g, bl] = b.rgb;
  if (r === 0 && g === 255 && bl === 0) return [0, 255, 0];
  if (r === 255 && g === 0 && bl === 0) return [255, 0, 0];
  if (r === 141 && g === 179 && bl === 40) return [141, 179, 40];
  return null;
}

const projectRoot = join(dirname(new URL(import.meta.url).pathname.replace(/^\//, '')), '..', '..');
const repoRoot = join(projectRoot, '..');
const audioSrcRoot = join(repoRoot, 'power-of-chaos-android', 'assets-built');
const assetsRoot = join(projectRoot, 'assets');

const GAMES = [
  { key: 'yugi', prefix: 'y' },
  { key: 'kaiba', prefix: 'k' },
  { key: 'joey', prefix: 'j' },
] as const;

/** Cut-outs `_4/_5` (REVEAL): fondo NEGRO en degradado (ChromeArt.floodKey,
 *  threshold 40). Flood-fill desde el borde sobre pixeles oscuros -> alpha 0;
 *  el contorno de la mano sobrevive. */
function floodKey(bmp: ReturnType<typeof decodeBmp>, threshold = 40): Uint8Array {
  const { width: w, height: h, rgb } = bmp;
  const dark = new Uint8Array(w * h);
  for (let i = 0; i < w * h; i++) {
    const lum = (rgb[i * 3] + rgb[i * 3 + 1] + rgb[i * 3 + 2]) / 3;
    dark[i] = lum <= threshold ? 1 : 0;
  }
  const visited = new Uint8Array(w * h);
  const stack: number[] = [];
  const push = (x: number, y: number) => {
    if (x < 0 || y < 0 || x >= w || y >= h) return;
    const i = y * w + x;
    if (visited[i] || !dark[i]) return;
    visited[i] = 1; stack.push(i);
  };
  for (let x = 0; x < w; x++) { push(x, 0); push(x, h - 1); }
  for (let y = 0; y < h; y++) { push(0, y); push(w - 1, y); }
  while (stack.length) {
    const i = stack.pop()!;
    const x = i % w, y = Math.floor(i / w);
    push(x + 1, y); push(x - 1, y); push(x, y + 1); push(x, y - 1);
  }
  const rgba = new Uint8Array(w * h * 4);
  for (let i = 0; i < w * h; i++) {
    rgba[i * 4] = rgb[i * 3]; rgba[i * 4 + 1] = rgb[i * 3 + 1]; rgba[i * 4 + 2] = rgb[i * 3 + 2];
    rgba[i * 4 + 3] = visited[i] ? 0 : 255;
  }
  return encodePngRgba(w, h, rgba);
}

function bmpToPng(bmp: ReturnType<typeof decodeBmp>, name: string): Uint8Array {
  // REVEAL cut-outs jya_*_4/_5 van sobre matte negro -> flood-key.
  if (/_[45]\.bmp$/i.test(name)) return floodKey(bmp);
  const n = bmp.width * bmp.height;
  const rgba = new Uint8Array(n * 4);
  // Los fondos de Joey tienen huecos verdes aunque la esquina no lo sea.
  const key = keyColorOfBitmap(bmp) ?? (/^bg_/i.test(name) ? [0, 255, 0] : null);
  for (let i = 0; i < n; i++) {
    const r = bmp.rgb[i * 3], g = bmp.rgb[i * 3 + 1], b = bmp.rgb[i * 3 + 2];
    rgba[i * 4] = r; rgba[i * 4 + 1] = g; rgba[i * 4 + 2] = b;
    rgba[i * 4 + 3] = key && r === key[0] && g === key[1] && b === key[2] ? 0 : 255;
  }
  return encodePngRgba(bmp.width, bmp.height, rgba);
}

let count = 0;
for (const g of GAMES) {
  const src = join(audioSrcRoot, g.key, 'chrome', g.prefix, 'janken');
  if (!existsSync(src)) { console.warn(`[janken] falta ${src}`); continue; }
  const dst = join(assetsRoot, g.key, 'fx', 'janken');
  mkdirSync(dst, { recursive: true });
  for (const f of readdirSync(src)) {
    // Las piezas .yga ya vienen convertidas a PNG con alfa: se copian tal cual.
    if (f.toLowerCase().endsWith('.png')) { copyFileSync(join(src, f), join(dst, f)); count++; continue; }
    if (!f.toLowerCase().endsWith('.bmp')) continue;
    const bmp = decodeBmp(new Uint8Array(readFileSync(join(src, f))));
    writeFileSync(join(dst, f.replace(/\.bmp$/i, '.png')), bmpToPng(bmp, f));
    count++;
  }
  console.log(`[janken] ${g.key}: ${readdirSync(dst).length} PNG`);
}
console.log(`[janken] total ${count}`);
