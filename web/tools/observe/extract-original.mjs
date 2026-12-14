// T1 — Extrae frames de las capturas del original (MKV 800x600) a PNG.
// Sin dependencias nuevas: usa ffmpeg del PATH. Regenerable.
// Uso: node tools/observe/extract-original.mjs
import { spawnSync } from 'node:child_process';
import { mkdirSync, writeFileSync, existsSync, statSync } from 'node:fs';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const here = dirname(fileURLToPath(import.meta.url));
const repo = resolve(here, '..', '..', '..');
const build = resolve(repo, 'power-of-chaos-android', 'app', 'build');
const outDir = resolve(here, 'originals');
mkdirSync(outDir, { recursive: true });

// (video, segundo, id, nota) — momentos con experiencia de juego medible.
// Timestamps medidos del demo (verified con hoja de contacto): 0-30s es el
// intro/título; el campo real arranca ~35s. Ajustado a los momentos útiles.
const FRAMES = [
  ['og_demo_rec.mkv', 40.0, 'field-summon', 'invocación, monstruo en campo'],
  ['og_demo_rec.mkv', 60.0, 'field-attack', 'declaración de ataque'],
  ['og_demo_rec.mkv', 80.0, 'field-mid', 'campo con varios monstruos'],
  ['og_demo_rec.mkv', 100.0, 'field-turn', 'cambio de turno'],
  ['janken_capture.mkv', 31.0, 'rps-pick', 'carrusel de manos / ojos'],
  ['janken_capture.mkv', 34.0, 'rps-reveal', 'revelación, manos apiladas'],
  ['janken_capture.mkv', 36.6, 'rps-result', 'GANAS / PERDISTE'],
  ['attract.mkv', 4.0, 'title', 'pantalla de título'],
];

const ffmpeg = process.env.FFMPEG ?? 'ffmpeg';
const manifest = [];
for (const [video, second, id, note] of FRAMES) {
  const src = resolve(build, video);
  if (!existsSync(src)) { console.warn(`skip ${id}: falta ${video}`); continue; }
  const dst = resolve(outDir, `${id}.png`);
  const r = spawnSync(ffmpeg, [
    '-y', '-v', 'error', '-ss', String(second), '-i', src,
    '-frames:v', '1', '-vf', 'scale=1280:720:flags=neighbor', dst,
  ], { encoding: 'utf8' });
  if (r.status !== 0) { console.warn(`skip ${id}: ffmpeg ${r.status} ${r.stderr?.slice(0,120)}`); continue; }
  manifest.push({ id, video, second, note, file: `originals/${id}.png`, bytes: statSync(dst).size });
  console.log(`ok  ${id}  ${video}@${second}s`);
}
writeFileSync(resolve(outDir, 'manifest.json'), JSON.stringify(manifest, null, 2));
console.log(`manifest: ${manifest.length} frames -> ${resolve(outDir, 'manifest.json')}`);
