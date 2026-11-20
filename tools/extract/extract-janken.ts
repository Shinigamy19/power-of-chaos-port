// Power of Chaos — extractor de assets del janken (piedra/papel/tijera).
// Convierte los BMP del janken del port Android (read-only) a PNG en
// assets/<game>/fx/janken/. Regenerable; no modifica el directorio Android.
//
//   node --experimental-strip-types tools/extract/extract-janken.ts
import { existsSync, mkdirSync, readdirSync, readFileSync, writeFileSync } from 'node:fs';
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

function bmpToPng(bmp: ReturnType<typeof decodeBmp>): Uint8Array {
  const n = bmp.width * bmp.height;
  const rgba = new Uint8Array(n * 4);
  const key = keyColorOfBitmap(bmp);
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
    if (!f.toLowerCase().endsWith('.bmp')) continue;
    const bmp = decodeBmp(new Uint8Array(readFileSync(join(src, f))));
    writeFileSync(join(dst, f.replace(/\.bmp$/i, '.png')), bmpToPng(bmp));
    count++;
  }
  console.log(`[janken] ${g.key}: ${readdirSync(dst).length} PNG`);
}
console.log(`[janken] total ${count}`);
