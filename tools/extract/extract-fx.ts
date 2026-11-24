// Power of Chaos — extractor de arte FX (TypeScript puro).
// Extrae los frames de efectos que extract.ts no cubre (duel/effect/*,
// duel/font/damage00, bust_up/*) a assets/<game>/fx/. NO toca content.ts.
//
//   node --experimental-strip-types tools/extract/extract-fx.ts
//
// POC_INSTALL_DIR  raiz de la instalacion (por defecto la ruta habitual).
import { mkdirSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { Archive } from './archive.ts';
import { decodeBmp, type Bitmap } from './bmp.ts';
import { encodePngRgba } from './png.ts';
import { decodeYga, bgraToRgba } from './yga.ts';

const DEFAULT_INSTALL = 'C:/Program Files (x86)/Konami/Yu-Gi-Oh! Power of Chaos';
const installRoot = process.env.POC_INSTALL_DIR ?? DEFAULT_INSTALL;
const projectRoot = join(dirname(new URL(import.meta.url).pathname.replace(/^\//, '')), '..', '..');
const assetsRoot = join(projectRoot, 'assets');

const GAMES = [
  { key: 'yugi', dir: 'Yugi The Destiny', prefix: 'y' },
  { key: 'kaiba', dir: 'Kaiba The Revenge', prefix: 'k' },
  { key: 'joey', dir: 'Joey The Passion', prefix: 'j' },
] as const;

function writeAsset(relativePath: string, bytes: Uint8Array): void {
  const target = join(assetsRoot, relativePath);
  mkdirSync(dirname(target), { recursive: true });
  writeFileSync(target, bytes);
}

/** Chroma-key del juego (esquina sup-izq): verde puro, rojo puro, o verde matte de fuentes. */
function keyColorOf(bitmap: Bitmap): [number, number, number] | null {
  const r = bitmap.rgb[0], g = bitmap.rgb[1], b = bitmap.rgb[2];
  if (r === 0 && g === 255 && b === 0) return [0, 255, 0];
  if (r === 255 && g === 0 && b === 0) return [255, 0, 0];
  if (r === 141 && g === 179 && b === 40) return [141, 179, 40];
  return null;
}

function bmpToRgbaPng(bitmap: Bitmap): Uint8Array {
  const count = bitmap.width * bitmap.height;
  const rgba = new Uint8Array(count * 4);
  const key = keyColorOf(bitmap);
  for (let i = 0; i < count; i++) {
    const r = bitmap.rgb[i * 3], g = bitmap.rgb[i * 3 + 1], b = bitmap.rgb[i * 3 + 2];
    rgba[i * 4] = r; rgba[i * 4 + 1] = g; rgba[i * 4 + 2] = b;
    rgba[i * 4 + 3] = key !== null && r === key[0] && g === key[1] && b === key[2] ? 0 : 255;
  }
  return encodePngRgba(bitmap.width, bitmap.height, rgba);
}

function slug(name: string): string {
  return name.split('\\').pop()!.replace(/\.(bmp|yga|txt)$/i, '').replace(/#/g, '_');
}

let grandTotal = 0;
for (const game of GAMES) {
  const dataPath = join(installRoot, game.dir, 'Data.dat');
  const archive = Archive.fromFile(dataPath);
  const p = game.prefix;
  let files = 0, skipped = 0;

  // Frames de efectos: duel/effect/*.yga y *.bmp (los .txt son manifests, no arte).
  const effectNames = archive.find(`${p}\\duel\\effect\\`).filter((n) => /\.(yga|bmp)$/i.test(n));
  for (const name of effectNames) {
    const raw = archive.read(name);
    let png: Uint8Array;
    try {
      if (/\.yga$/i.test(name)) {
        const yga = decodeYga(raw);
        png = encodePngRgba(yga.width, yga.height, bgraToRgba(yga.bgra));
      } else {
        png = bmpToRgbaPng(decodeBmp(raw));
      }
    } catch (err) {
      skipped++;
      console.log(`  aviso: ${name} omitido (${err instanceof Error ? err.message : err})`);
      continue;
    }
    writeAsset(`${game.key}/fx/effect/${slug(name)}.png`, png);
    files++;
  }

  // Cursores del duelo (cursor/cursor_s.txt). El original dibuja el globo
  // "¡Ataque!" como cursor al elegir objetivo; en web se pinta en el canvas.
  // Se extraen todos los estados en español (sufijo _s) y el cursor base.
  const cursorNames = archive.find('cursor\\').filter((n) => /^cursor(?:0[01]|_s_[a-z]+)\.yga$/i.test(n.split('\\').pop()!));
  for (const name of cursorNames) {
    try {
      const yga = decodeYga(archive.read(name));
      writeAsset(`${game.key}/fx/cursor/${slug(name)}.png`, encodePngRgba(yga.width, yga.height, bgraToRgba(yga.bgra)));
      files++;
    } catch (err) {
      skipped++;
      console.log(`  aviso: ${name} omitido (${err instanceof Error ? err.message : err})`);
    }
  }

  // Fuente de daño (4bpp) — el extractor principal la salta.
  const dmg = `${p}\\duel\\font\\damage00.bmp`;
  if (archive.has(dmg)) {
    try {
      writeAsset(`${game.key}/fx/font/damage00.png`, bmpToRgbaPng(decodeBmp(archive.read(dmg))));
      files++;
    } catch (err) {
      skipped++;
      console.log(`  aviso: damage00 omitido (${err instanceof Error ? err.message : err})`);
    }
  }

  // Cut-ins, arte de victoria y escena de discurso: bust_up/**/*.{bmp,yga}
  // (shoukan, reaction, win, start_1, start_font, kage, ...).
  const bustNames = archive.find(`${p}\\bust_up\\`).filter((n) => /\.(bmp|yga)$/i.test(n));
  for (const name of bustNames) {
    const parts = name.split('\\');
    const group = parts.length > 3 ? parts[2].toLowerCase() : 'root';
    try {
      const raw = archive.read(name);
      const png = /\.yga$/i.test(name)
        ? (() => { const yga = decodeYga(raw); return encodePngRgba(yga.width, yga.height, bgraToRgba(yga.bgra)); })()
        : bmpToRgbaPng(decodeBmp(raw));
      writeAsset(`${game.key}/fx/bust_up/${group}/${slug(name)}.png`, png);
      files++;
    } catch (err) {
      skipped++;
      console.log(`  aviso: ${name} omitido (${err instanceof Error ? err.message : err})`);
    }
  }

  grandTotal += files;
  console.log(`${game.key}: ${files} frames FX extraidos, ${skipped} omitidos`);
}
console.log(`TOTAL: ${grandTotal} frames FX`);
