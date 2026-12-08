// D11: cuenta qué ids usan los mazos del original y cuáles no tienen entrada
// en las tablas del port (effects.ts table.define + equips).
//   node --experimental-strip-types tools/decode/d11_gap.ts
//
// Aproximación documentada: el set "portado" cubre `table.define` y las filas
// de EQUIP_RULES; las cartas con lógica dinámica especial (656/1449/1450, 650,
// continuas, standby...) pueden aparecer como hueco aunque estén manejadas en
// código. El script es triage, no veredicto: cada id se confirma contra el EXE.
import { readFileSync, readdirSync } from 'node:fs';
import { join } from 'node:path';
import { parseYdc } from '../extract/ydc.ts';

const ROOT = join(process.cwd(), '..');
// El pack conserva la ruta original: decks/<y|k|j>/file/*.ydc
const DECKS = [
  join(ROOT, 'power-of-chaos-android', 'assets-built', 'yugi', 'decks', 'y', 'file'),
  join(ROOT, 'power-of-chaos-android', 'assets-built', 'kaiba', 'decks', 'k', 'file'),
  join(ROOT, 'power-of-chaos-android', 'assets-built', 'joey', 'decks', 'j', 'file'),
];

// ids portados: table.define(...) del effect registry + equipos
const effectsSrc = readFileSync(join(process.cwd(), 'src', 'effects.ts'), 'utf8');
const ported = new Set<number>();
for (const m of effectsSrc.matchAll(/table\.define\((\d+)/g)) ported.add(Number(m[1]));
const duelSrc = readFileSync(join(process.cwd(), 'src', 'duel.ts'), 'utf8');
const equipBlock = duelSrc.slice(duelSrc.indexOf('EQUIP_RULES'), duelSrc.indexOf('];', duelSrc.indexOf('EQUIP_RULES')));
for (const m of equipBlock.matchAll(/\{ id: (\d+)/g)) ported.add(Number(m[1]));

const use = new Map<number, number>();
let decks = 0;
for (const dir of DECKS) {
  let files: string[] = [];
  try { files = readdirSync(dir).filter((f) => f.toLowerCase().endsWith('.ydc')); } catch { continue; }
  for (const f of files) {
    const deck = parseYdc(new Uint8Array(readFileSync(join(dir, f))));
    decks++;
    for (const id of [...deck.main, ...deck.fusion]) use.set(id, (use.get(id) ?? 0) + 1);
  }
}

const gap = [...use.entries()]
  .filter(([id]) => !ported.has(id))
  .sort((a, b) => b[1] - a[1]);

console.log(`decks: ${decks}, ids portados: ${ported.size}, ids distintos usados: ${use.size}`);
console.log(`sin entrada en el port: ${gap.length}`);
for (const [id, n] of gap.slice(0, 40)) console.log(`${id}\t${n} usos`);
