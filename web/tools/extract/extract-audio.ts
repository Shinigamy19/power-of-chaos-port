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

  // Janken (stream/): solo Yugi los incluye; kaiba/joey usan los de Yugi como
  // fallback ( IGUAL que el reference con otros assets faltantes).
  const jankenSrc = join(audioSrcRoot, game, 'audio', game, 'spanish', 'stream');
  const jankenDst = join(assetsRoot, game, 'audio', game, 'spanish', 'stream');
  mkdirSync(jankenDst, { recursive: true });
  const jankenWavs = (dir: string) => existsSync(dir)
    ? readdirSync(dir).filter((f) => f.startsWith('j_') && f.endsWith('.wav')) : [];
  const own = jankenWavs(jankenSrc);
  const from = own.length > 0 ? jankenSrc : join(audioSrcRoot, 'yugi', 'audio', 'yugi', 'spanish', 'stream');
  for (const wav of jankenWavs(from)) {
    copyFileSync(join(from, wav), join(jankenDst, wav));
    copied++;
  }
  // Duel music and the "m_" win/lose jingles live only in each game's own stream/.
  if (existsSync(jankenSrc)) {
    // m_get es el jingle de recompensa de Kaiba/Joey (SoundBank.rewardJingle).
    for (const wav of readdirSync(jankenSrc).filter((f) => /^(stage\d|m_duel\d|m_win|m_lose|m_get)\.wav$/.test(f))) {
      copyFileSync(join(jankenSrc, wav), join(jankenDst, wav));
      copied++;
    }
  }
}
console.log(`[audio] total copiados: ${copied}`);
