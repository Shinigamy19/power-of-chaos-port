// Lista/extrae los archivos del tutorial (y textos DLG) de un Data.dat.
//   node --experimental-strip-types tools/extract/list_tutorial.ts [--game yugi|kaiba|joey] [--out <dir>]
import { mkdirSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { Archive } from './archive.ts';

const INSTALL = 'C:/Program Files (x86)/Konami/Yu-Gi-Oh! Power of Chaos';
const args = process.argv.slice(2);
const gameIdx = args.indexOf('--game');
const game = gameIdx >= 0 ? args[gameIdx + 1] : 'yugi';
const outIdx = args.indexOf('--out');
const outDir = outIdx >= 0 ? args[outIdx + 1] : join(process.env.TEMP ?? '.', `poc-tutorial-${game}`);
const cfg: Record<string, { dir: string }> = {
  yugi: { dir: 'Yugi The Destiny' },
  kaiba: { dir: 'Kaiba The Revenge' },
  joey: { dir: 'Joey The Passion' },
};
const c = cfg[game];
const dataPath = join(INSTALL, c.dir, 'Data.dat');
const archive = Archive.fromFile(dataPath);
mkdirSync(outDir, { recursive: true });

let count = 0;
for (const entry of archive.entries) {
  const name = entry.name.toLowerCase();
  if (name.includes('tutorial') || name.includes('dlg_text') || name.includes('dlg_indx')) {
    const data = archive.read(entry.name);
    const safe = entry.name.replace(/[\\/:*?"<>|#]/g, '_');
    writeFileSync(join(outDir, safe), data);
    console.log(`${entry.name} -> ${safe} (${data.length} bytes)`);
    count++;
  }
}
console.log(`done: ${count} files to ${outDir}`);
