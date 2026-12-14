import { describe, it, expect } from 'vitest';
import {
  graveFrame, selectFrame, graveScroll, selectScroll, frameOrigin, allListAssets,
} from '../src/list-assets';

describe('per-game list art (duel/list scripts)', () => {
  it('maps each game to its own frame names and sizes', () => {
    expect(graveFrame('yugi', 0)).toEqual({ file: 'fx/list/list_grave0.png', w: 421, h: 186 });
    expect(graveFrame('kaiba', 1).file).toBe('fx/list/waku_boti_aite.png');
    expect(selectFrame('kaiba', 0).file).toBe('fx/list/waku_sentaku_b.png');
    expect(selectFrame('joey', 1)).toEqual({ file: 'fx/list/list_select1.png', w: 451, h: 191 });
  });

  it('centers every frame on the decoded (525,300) point', () => {
    expect(frameOrigin(graveFrame('yugi', 0))).toEqual({ x: 315, y: 207 });
    expect(frameOrigin(selectFrame('yugi', 0))).toEqual({ x: 315, y: 215 });
    expect(frameOrigin(graveFrame('kaiba', 0))).toEqual({ x: 316, y: 215 });
    expect(frameOrigin(graveFrame('joey', 0))).toEqual({ x: 319, y: 198 });
  });

  it('uses the scroll assets named by each game script', () => {
    expect(graveScroll('yugi', 0).box).toBe('fx/list/scroll_box.png');
    expect(graveScroll('kaiba', 0)).toMatchObject({ bar: 'fx/list/line_bar.png', box: null });
    expect(graveScroll('joey', 1).box).toBe('fx/list/grave_box_aite.png');
    expect(selectScroll('joey', 0)).toMatchObject({ bar: null, box: 'fx/list/sele_box.png' });
    expect(allListAssets()).toContain('fx/list/waku_boti_jibu.png');
  });
});
