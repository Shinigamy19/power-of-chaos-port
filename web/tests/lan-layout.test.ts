import { describe, it, expect } from 'vitest';
import {
  LAN_FRAME,
  LAN_HANDS,
  LAN_LAYOUT_GROUPS,
  LAN_PANEL,
  LAN_ROOM,
  LAN_ROOM_GAP,
  LAN_ROOM_ROWS,
  lanHandRect,
  lanRoomRow,
  type LanRect,
} from '../src/lan-layout';

// Geometry-only pass over the lobby screen: it cannot judge colors, fonts or
// contrast, but it proves the layout fits and nothing clickable is stacked on
// another clickable rect of the same state.

const inside = (rect: LanRect): boolean =>
  rect.x >= 0 && rect.y >= 0 && rect.x + rect.w <= LAN_FRAME.w && rect.y + rect.h <= LAN_FRAME.h;

const overlaps = (a: LanRect, b: LanRect): boolean =>
  a.x < b.x + b.w && b.x < a.x + a.w && a.y < b.y + b.h && b.y < a.y + a.h;

describe('LAN lobby layout', () => {
  it('keeps the panel and every clickable rect inside the 800x600 frame', () => {
    expect(inside(LAN_PANEL)).toBe(true);
    for (const [state, rects] of Object.entries(LAN_LAYOUT_GROUPS)) {
      for (const rect of rects) expect(inside(rect), `${state}: ${JSON.stringify(rect)}`).toBe(true);
    }
  });

  it('never overlaps two clickable rects of the same state', () => {
    for (const [state, rects] of Object.entries(LAN_LAYOUT_GROUPS)) {
      for (let i = 0; i < rects.length; i++) {
        for (let j = i + 1; j < rects.length; j++) {
          expect(overlaps(rects[i], rects[j]), `${state}: rect ${i} overlaps ${j}`).toBe(false);
        }
      }
    }
  });

  it('stacks the room rows with a gap and above the bottom controls', () => {
    for (let index = 0; index < LAN_ROOM_ROWS; index++) {
      const row = lanRoomRow(index);
      expect(row.x).toBe(LAN_ROOM.x);
      expect(row.w).toBe(LAN_ROOM.w);
      if (index > 0) expect(row.y).toBe(lanRoomRow(index - 1).y + LAN_ROOM.h + LAN_ROOM_GAP);
    }
    const last = lanRoomRow(LAN_ROOM_ROWS - 1);
    expect(last.y + last.h).toBeLessThan(LAN_LAYOUT_GROUPS.ended[1].y); // above the bottom buttons
  });

  it('spreads the janken hands evenly', () => {
    const hands = LAN_HANDS.map((option) => lanHandRect(option.x));
    expect(new Set(hands.map((hand) => hand.x)).size).toBe(hands.length);
    expect(hands[hands.length - 1].x + hands[hands.length - 1].w).toBeLessThanOrEqual(LAN_FRAME.w);
  });
});
