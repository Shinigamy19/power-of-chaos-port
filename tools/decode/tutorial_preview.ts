// Corre un tutorial real del content pack a través del player del port y
// lista lo que la UI mostraría paso a paso (guion + textos DLG del usuario).
//   node --experimental-strip-types tools/decode/tutorial_preview.ts <game> <n>
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import {
  parseTutorialYdr, DlgTable, TutorialPlayer,
  type TutorialPresenter,
} from '../../src/tutorial.ts';

const game = process.argv[2] ?? 'yugi';
const n = process.argv[3] ?? '1';
const dir = join(process.cwd(), 'assets', game, 'tutorial');

const records = parseTutorialYdr(new Uint8Array(readFileSync(join(dir, `tutorial${n}.ydr`))));
const table = DlgTable.parse(
  new Uint8Array(readFileSync(join(dir, 'dlg_text.bin'))),
  new Uint8Array(readFileSync(join(dir, 'dlg_indx.bin'))),
);

const presenter: TutorialPresenter = {
  showBust: (side) => console.log(`[bustup ${side === 0 ? 'izquierdo' : 'derecho'}]`),
  hideBust: () => {},
  showText: (id, row, line) => console.log(`[texto 0x${id.toString(16)} fila ${row}] ${line}`),
  moveCursor: (x, y, ticks, side) => console.log(`[cursor -> (${x},${y}) en ${ticks} ticks, lado ${side}]`),
  stopCursor: () => console.log('[cursor stop]'),
  clear: () => console.log('[clear]'),
  panel: (ref, param) => console.log(`[panel ${ref} ${param}]`),
  finish: () => console.log('[fin del guion]'),
};

const player = new TutorialPlayer(records, table, presenter);
console.log(`=== ${game} tutorial${n}: ${records.length} registros ===`);
for (let i = 0; i < 5000 && !player.finished; i++) {
  player.next();
  if (player.waitingForInput) player.advance();
  else player.tick(TutorialPlayer.TICK_MS * 100);
}
