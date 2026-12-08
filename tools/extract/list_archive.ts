// Lista/extrae entradas de un Data.dat por patrón de nombre.
//   node --experimental-strip-types tools/extract/list_archive.ts --game yugi --match tutorial,dlg_text --out <dir>
import { mkdirSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { Archive } from './archive.ts';

const INSTALL = 'C:/Program Files (x86)/Konami/Yu-Gi-Oh! Power of Chaos';
const args = process.argv.slice(2);
const opt = (name: string, fallback: string): string => {
  const i = args.indexOf(name);
  return i >= 0 ? args[i + 1] : fallback;
};
const game = opt('--game', 'yugi');
const match = opt('--match', '').toLowerCase().split(',').filter(Boolean);
const outDir = opt('--out', join(process.env.TEMP ?? '.', `poc-archive-${game}`));
const cfg: Record<string, { dir: string }> = {
  yugi: { dir: 'Yugi The Destiny' },
  kaiba: { dir: 'Kaiba The Revenge' },
  joey: { dir: 'Joey The Passion' },
};
const archive = Archive.fromFile(join(INSTALL, cfg[game].dir, 'Data.dat'));
mkdirSync(outDir, { recursive: true });

let count = 0;
for (const entry of archive.entries) {
  const name = entry.name.toLowerCase();
  if (match.length > 0 && !match.some((p) => name.includes(p))) continue;
  const data = archive.read(entry.name);
  const safe = entry.name.replace(/[\\/:*?"<>|#]/g, '_');
  writeFileSync(join(outDir, safe), data);
  console.log(`${entry.name} -> ${safe} (${data.length} bytes)`);
  count++;
}
console.log(`done: ${count} files to ${outDir}`);
