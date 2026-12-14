// Per-game art used by the ORIGINAL's generic list viewer (FUN_0042e820).
// Evidence: the `duel/list/gravelist*.txt`, `selectlist*.txt` and
// `list_scroll.txt` scripts shipped in each game's bundle. Yugi names the
// frames list_grave0/1 and list_select0/1 with scroll_bar/scroll_box; Kaiba
// names them waku_boti_jibu/aite and waku_sentaku_b/r with line_bar and no
// box; Joey keeps the list_* names but uses grave_bar_*/grave_box_* and
// sele_box for the chooser. The decoded grid center (525,300) is shared; the
// frame origin below is derived from each PNG's native size, so it is an
// INFERENCE, not an exe literal.

export type ListGameKey = 'yugi' | 'kaiba' | 'joey';

export interface FrameArt {
  file: string;
  w: number;
  h: number;
}

export interface ScrollArt {
  bar: string | null;
  box: string | null;
  w: number;
  h: number;
  boxW: number;
  boxH: number;
}

const GRAVE: Record<ListGameKey, [FrameArt, FrameArt]> = {
  yugi: [
    { file: 'fx/list/list_grave0.png', w: 421, h: 186 },
    { file: 'fx/list/list_grave1.png', w: 421, h: 186 },
  ],
  kaiba: [
    { file: 'fx/list/waku_boti_jibu.png', w: 418, h: 170 },
    { file: 'fx/list/waku_boti_aite.png', w: 418, h: 170 },
  ],
  joey: [
    { file: 'fx/list/list_grave0.png', w: 412, h: 204 },
    { file: 'fx/list/list_grave1.png', w: 412, h: 204 },
  ],
};

const SELECT: Record<ListGameKey, [FrameArt, FrameArt]> = {
  yugi: [
    { file: 'fx/list/list_select0.png', w: 421, h: 170 },
    { file: 'fx/list/list_select1.png', w: 421, h: 170 },
  ],
  kaiba: [
    { file: 'fx/list/waku_sentaku_b.png', w: 412, h: 178 },
    { file: 'fx/list/waku_sentaku_r.png', w: 412, h: 178 },
  ],
  joey: [
    { file: 'fx/list/list_select0.png', w: 451, h: 191 },
    { file: 'fx/list/list_select1.png', w: 451, h: 191 },
  ],
};

const SCROLL: Record<ListGameKey, [ScrollArt, ScrollArt]> = {
  yugi: [
    { bar: 'fx/list/scroll_bar.png', box: 'fx/list/scroll_box.png', w: 328, h: 16, boxW: 16, boxH: 16 },
    { bar: 'fx/list/scroll_bar.png', box: 'fx/list/scroll_box.png', w: 328, h: 16, boxW: 16, boxH: 16 },
  ],
  kaiba: [
    { bar: 'fx/list/line_bar.png', box: null, w: 300, h: 14, boxW: 16, boxH: 14 },
    { bar: 'fx/list/line_bar.png', box: null, w: 300, h: 14, boxW: 16, boxH: 14 },
  ],
  joey: [
    { bar: 'fx/list/grave_bar_jibu.png', box: 'fx/list/grave_box_jibu.png', w: 308, h: 31, boxW: 17, boxH: 17 },
    { bar: 'fx/list/grave_bar_aite.png', box: 'fx/list/grave_box_aite.png', w: 308, h: 31, boxW: 17, boxH: 17 },
  ],
};

export function graveFrame(key: ListGameKey, side: number): FrameArt {
  return GRAVE[key][side === 1 ? 1 : 0];
}

export function selectFrame(key: ListGameKey, side: number): FrameArt {
  return SELECT[key][side === 1 ? 1 : 0];
}

/** Scroll assets of the chooser; Joey's select_scroll.txt uses sele_box. */
export function selectScroll(key: ListGameKey, side: number): ScrollArt {
  const base = SCROLL[key][side === 1 ? 1 : 0];
  if (key === 'joey') return { ...base, bar: null, box: 'fx/list/sele_box.png' };
  return base;
}

export function graveScroll(key: ListGameKey, side: number): ScrollArt {
  return SCROLL[key][side === 1 ? 1 : 0];
}

/** The exe decodes the center (525,300); the origin follows from frame size. */
export function frameOrigin(frame: FrameArt): { x: number; y: number } {
  return { x: Math.round(525 - frame.w / 2), y: Math.round(300 - frame.h / 2) };
}

/** Every asset file this module can request, for preloading. */
export function allListAssets(): string[] {
  const files = new Set<string>();
  for (const key of ['yugi', 'kaiba', 'joey'] as ListGameKey[]) {
    for (const side of [0, 1]) {
      for (const f of [graveFrame(key, side), selectFrame(key, side)]) files.add(f.file);
      for (const s of [graveScroll(key, side), selectScroll(key, side)]) {
        if (s.bar) files.add(s.bar);
        if (s.box) files.add(s.box);
      }
    }
  }
  return [...files];
}
