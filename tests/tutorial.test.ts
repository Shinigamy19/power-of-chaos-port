import { describe, it, expect } from 'vitest';
import {
  parseTutorialYdr, parseTutorialHeader, verbName, DlgTable, TutorialPlayer, TutorialPresenter,
  tutorialMenuItems, tutorialMenuPos, TUTORIAL_MENU_POS,
  type TutorialRecord,
} from '../src/tutorial';
import { stripDialogCodes, textRow, TEXT_ROWS } from '../src/tutorial-ui';

/** Guion .ydr sintético (NO es un asset del original): header + records. */
function ydr(records: [number, number, number, number][]): Uint8Array {
  const out = new Uint8Array(0xcc + records.length * 8);
  out.set([0x59, 0x47, 0x52, 0x00], 0); // 'YGR\0'
  out[4] = 1; // version
  for (let i = 0; i < records.length; i++) {
    const at = 0xcc + i * 8;
    for (let f = 0; f < 4; f++) {
      const v = records[i][f];
      out[at + f * 2] = v & 0xff;
      out[at + f * 2 + 1] = (v >> 8) & 0xff;
    }
  }
  return out;
}

/** Tabla DLG sintética: text con NULs, indx con offsets u32. */
function dlg(lines: string[]): DlgTable {
  const text: number[] = [];
  const index = new Uint8Array(lines.length * 4);
  lines.forEach((s, i) => {
    new DataView(index.buffer).setUint32(i * 4, text.length, true);
    for (const ch of s) text.push(ch.charCodeAt(0) & 0xff); // latin1
    text.push(0);
  });
  return DlgTable.parse(new Uint8Array(text), index);
}

class SpyPresenter implements TutorialPresenter {
  events: string[] = [];
  showBust(side: 0 | 1) { this.events.push(`bust:${side}`); }
  hideBust() { this.events.push('hide'); }
  showText(id: number, row: number, line: string) { this.events.push(`text:${id}:${row}:${line}`); }
  moveCursor(x: number, y: number, ticks: number, side: 0 | 1) { this.events.push(`move:${x},${y}:${ticks}:${side}`); }
  stopCursor() { this.events.push('stop'); }
  clear() { this.events.push('clear'); }
  panel(ref: number, param: number) { this.events.push(`panel:${ref}:${param}`); }
  finish() { this.events.push('finish'); }
}

describe('tutorial .ydr parser', () => {
  it('reads records at 0xcc and strips the side bit', () => {
    const recs = parseTutorialYdr(ydr([[0x80ef, 0x0cf1, 0x0494, 0x0199], [0x00ed, 0x1068, 0x0001, 0x0000]]));
    expect(recs).toEqual([
      { code: 0x00ef, side: 1, ref: 0x0cf1, param: 0x0494, extra: 0x0199 },
      { code: 0x00ed, side: 0, ref: 0x1068, param: 0x0001, extra: 0 },
    ]);
  });

  it('reads records at 0xca when the 0x105 marker sits at 0xc6', () => {
    const bytes = ydr([[0x00f1, 0x000a, 0, 0]]);
    // marker u32@0xc6 = 0x105 -> records start 0xca (2 bytes earlier)
    bytes[0xc6] = 0x05; bytes[0xc7] = 0x01;
    const shifted = new Uint8Array(bytes.length - 2);
    shifted.set(bytes.subarray(0, 0xca), 0);
    shifted.set(bytes.subarray(0xcc), 0xca);
    const recs = parseTutorialYdr(shifted);
    expect(recs[0]).toEqual({ code: 0x00f1, side: 0, ref: 0x000a, param: 0, extra: 0 });
  });

  it('reads the two decks from the header', () => {
    const bytes = ydr([]);
    const put = (at: number, ids: number[]) => {
      bytes[at] = ids.length;
      ids.forEach((id, i) => {
        bytes[at + 2 + i * 2] = id & 0xff;
        bytes[at + 3 + i * 2] = (id >> 8) & 0xff;
      });
    };
    put(0x18, [61, 62, 63]);
    put(0x70, [64, 65]);
    expect(parseTutorialHeader(bytes)).toEqual({ deck1: [61, 62, 63], deck2: [64, 65] });
  });

  it('rejects a bad magic', () => {
    const bytes = ydr([]);
    bytes[0] = 0;
    expect(() => parseTutorialYdr(bytes)).toThrow(/magic/);
  });

  it('names the decoded verbs', () => {
    expect(verbName(0xeb)).toBe('BustWait');
    expect(verbName(0xed)).toBe('TutorialText');
    expect(verbName(0xef)).toBe('MoveTo');
    expect(verbName(0xf0)).toBe('StopMove');
    expect(verbName(0xf1)).toBe('WaitTicks');
    expect(verbName(0x0004)).toBe('EndScript');
    expect(verbName(0x1234)).toBe('?1234');
  });
});

describe('DlgTable', () => {
  it('decodes cp1252 lines by id', () => {
    const t = dlg(['Hola', 'Sali\u00f3 Cara']);
    expect(t.count).toBe(2);
    expect(t.line(0)).toBe('Hola');
    expect(t.line(1)).toBe('Sali\u00f3 Cara');
    expect(t.line(99)).toBe('');
  });

  it('maps the cp1252 special range', () => {
    // 0x80 = euro en cp1252
    const text = new Uint8Array([0x80, 0x92, 0x00]);
    const index = new Uint8Array([0, 0, 0, 0]);
    const t = DlgTable.parse(text, index);
    expect(t.line(0)).toBe('\u20ac\u2019');
  });
});

describe('TutorialPlayer', () => {
  const recs = (): TutorialRecord[] => [
    { code: 0xeb, side: 0, ref: 0, param: 0, extra: 0 },   // bust izquierdo
    { code: 0xed, side: 0, ref: 0, param: 1, extra: 0 },   // texto 0
    { code: 0xf1, side: 0, ref: 10, param: 0, extra: 0 },  // espera 10 ticks
    { code: 0xef, side: 0, ref: 0x02fe, param: 0x01cc, extra: 60, }, // move
    { code: 0xf0, side: 0, ref: 0, param: 0, extra: 0 },   // stop
    { code: 0x0004, side: 0, ref: 9, param: 0, extra: 0 }, // end
  ];

  it('presents the bust, waits for a click, then the text', () => {
    const spy = new SpyPresenter();
    const player = new TutorialPlayer(recs(), dlg(['linea']), spy);
    player.next();
    expect(spy.events).toEqual(['bust:0']);
    expect(player.waitingForInput).toBe(true);
    player.advance();
    expect(spy.events).toEqual(['bust:0', 'text:0:1:linea']);
    expect(player.waitingForInput).toBe(true);
  });

  it('consumes wait ticks before running the next step', () => {
    const spy = new SpyPresenter();
    const player = new TutorialPlayer(recs().slice(2), dlg([]), spy);
    player.next(); // wait 10 ticks
    player.tick(TutorialPlayer.TICK_MS * 5);
    expect(spy.events).toEqual([]);
    player.tick(TutorialPlayer.TICK_MS * 5);
    expect(spy.events).toEqual(['move:766,460:60:0', 'stop', 'finish']);
    expect(player.finished).toBe(true);
  });

  it('advance() without a pending step is a no-op', () => {
    const spy = new SpyPresenter();
    const player = new TutorialPlayer(recs().slice(2), dlg([]), spy);
    player.advance();
    expect(spy.events).toEqual([]);
  });

  it('reaches the end and reports finished', () => {
    const spy = new SpyPresenter();
    const player = new TutorialPlayer(recs(), dlg(['l']), spy);
    player.next();
    player.advance();
    player.advance();
    player.tick(TutorialPlayer.TICK_MS * 100);
    expect(player.finished).toBe(true);
  });
});

describe('dialog text', () => {
  it('strips @N format codes and turns <HR> into a paragraph break', () => {
    expect(stripDialogCodes('@2Hola@0 mundo')).toBe('Hola mundo');
    expect(stripDialogCodes('Uno<HR>Dos')).toBe('Uno\nDos');
  });

  it('has the nine decoded presentation rows and clamps the index', () => {
    // REA FUN_00404530: filas (x, y, style); y=500 abajo, y=100 arriba.
    expect(TEXT_ROWS).toHaveLength(9);
    expect(textRow(0)).toEqual({ x: 260, y: 500, style: -1 });
    expect(textRow(1)).toEqual({ x: 260, y: 100, style: -1 });
    expect(textRow(3)).toEqual({ x: 16, y: 100, style: -1 });
    expect(textRow(99)).toEqual(TEXT_ROWS[8]); // acotado
    expect(textRow(-5)).toEqual(TEXT_ROWS[0]);
  });
});

describe('tutorial menu', () => {
  it('lists one item per tutorial plus Fin', () => {
    expect(tutorialMenuItems(4).map((i) => i.label)).toEqual(['Tutorial 1', 'Tutorial 2', 'Tutorial 3', 'Tutorial 4', 'Fin']);
    expect(tutorialMenuItems(6)).toHaveLength(7);
  });

  it('stacks the items 50 px apart and puts Fin at its own corner', () => {
    expect(tutorialMenuPos(0, 5)).toEqual({ x: TUTORIAL_MENU_POS.item0.x, y: TUTORIAL_MENU_POS.item0.y });
    expect(tutorialMenuPos(1, 5)).toEqual({ x: TUTORIAL_MENU_POS.item0.x, y: TUTORIAL_MENU_POS.item0.y + 50 });
    expect(tutorialMenuPos(4, 5)).toEqual(TUTORIAL_MENU_POS.end);
  });
});
