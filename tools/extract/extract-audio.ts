// Power of Chaos — extractor de audio (TypeScript puro).
// Copia los clips WAV extraídos de Voice.dat (fuente: el port Android, que los
// tiene verbatim en assets-built/) a assets/<game>/audio/. NO modifica el
// directorio de Android: es solo lectura. Los assets del web son regenerables.
//
//   node --experimental-strip-types tools/extract/extract-audio.ts
//
// POC_AUDIO_SRC  raiz de assets-built del Android (por defecto la ruta habitual).
import { copyFileSync, existsSync, mkdirSync, readdirSync } from 'node:fs';
import { dirname, join } from 'node:path';

const projectRoot = join(dirname(new URL(import.meta.url).pathname.replace(/^\//, '')), '..', '..');
const repoRoot = join(projectRoot, '..');
const DEFAULT_AUDIO_SRC = join(repoRoot, 'power-of-chaos-android', 'assets-built');
const audioSrcRoot = process.env.POC_AUDIO_SRC ?? DEFAULT_AUDIO_SRC;
const assetsRoot = join(projectRoot, 'assets');

const GAMES = ['yugi', 'kaiba', 'joey'] as const;

let copied = 0;
for (const game of GAMES) {
  // El Android guarda los wavs en audio/<game>/spanish/internal/.
  const src = join(audioSrcRoot, game, 'audio', game, 'spanish', 'internal');
  if (!existsSync(src)) {
    console.warn(`[audio] falta directorio fuente: ${src} (saltando ${game})`);
    continue;
  }
  const dst = join(assetsRoot, game, 'audio', game, 'spanish', 'internal');
  mkdirSync(dst, { recursive: true });
  const wavs = readdirSync(src).filter((f) => f.toLowerCase().endsWith('.wav'));
  for (const wav of wavs) {
    copyFileSync(join(src, wav), join(dst, wav));
    copied++;
  }
  console.log(`[audio] ${game}: ${wavs.length} clips -> assets/${game}/audio/${game}/spanish/internal/`);
}
console.log(`[audio] total copiados: ${copied}`);
