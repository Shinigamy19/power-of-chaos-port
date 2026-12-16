// Geometry of the online lobby screen, in the virtual 800x600 frame the UI
// scales (SX/SY). Drawing and hit-testing both read these rects, and the
// layout test checks them without a browser: everything fits the frame and
// nothing clickable overlaps something else clickable at the same time.
// What a test cannot check is how it looks: colors, fonts and contrast still
// need an eye on the real screen.

import type { Hand } from './rps.js';

export interface LanRect { x: number; y: number; w: number; h: number }

/** Virtual frame of the whole UI. */
export const LAN_FRAME = { w: 800, h: 600 };

/** Bordered panel that holds the lobby. */
export const LAN_PANEL: LanRect = { x: 24, y: 24, w: 752, h: 552 };

export const LAN_BACK: LanRect = { x: 636, y: 34, w: 130, h: 34 };
export const LAN_NAME: LanRect = { x: 150, y: 96, w: 300, h: 28 };
export const LAN_RELAY: LanRect = { x: 150, y: 132, w: 440, h: 28 };
export const LAN_GAME_LEFT: LanRect = { x: 150, y: 168, w: 34, h: 28 };
export const LAN_GAME_RIGHT: LanRect = { x: 416, y: 168, w: 34, h: 28 };
export const LAN_HOST: LanRect = { x: 60, y: 220, w: 170, h: 36 };
export const LAN_BROWSE: LanRect = { x: 246, y: 220, w: 170, h: 36 };
export const LAN_REFRESH: LanRect = { x: 432, y: 220, w: 170, h: 36 };
export const LAN_ROOM: LanRect = { x: 60, y: 316, w: 640, h: 26 };
export const LAN_ROOM_ROWS = 7;
/** Vertical gap between room rows. */
export const LAN_ROOM_GAP = 4;
export const LAN_CANCEL: LanRect = { x: 60, y: 540, w: 160, h: 32 };
/** Ended state: try the connection again, or leave the lobby. */
export const LAN_RECONNECT: LanRect = { x: 60, y: 540, w: 160, h: 32 };
export const LAN_LEAVE: LanRect = { x: 246, y: 540, w: 160, h: 32 };
/** Finished duel: ask for a rematch, or accept/decline the peer's request. */
export const LAN_REMATCH: LanRect = { x: 60, y: 360, w: 200, h: 40 };
export const LAN_REMATCH_ACCEPT: LanRect = { x: 60, y: 360, w: 200, h: 40 };
export const LAN_REMATCH_DECLINE: LanRect = { x: 290, y: 360, w: 200, h: 40 };
export const LAN_RESULT_BACK: LanRect = { x: 60, y: 540, w: 160, h: 32 };
export const LAN_HAND_Y = 330;
export const LAN_HAND_W = 130;
export const LAN_HAND_H = 100;

/** Janken choices, left to right. */
export const LAN_HANDS: readonly { hand: Hand; x: number; label: string }[] = [
  { hand: 'ROCK', x: 190, label: 'Piedra' },
  { hand: 'PAPER', x: 340, label: 'Papel' },
  { hand: 'SCISSORS', x: 490, label: 'Tijera' },
];

/** Row [index] of the room list. */
export function lanRoomRow(index: number): LanRect {
  return { x: LAN_ROOM.x, y: LAN_ROOM.y + index * (LAN_ROOM.h + LAN_ROOM_GAP), w: LAN_ROOM.w, h: LAN_ROOM.h };
}

/** Button of a janken hand. */
export function lanHandRect(x: number): LanRect {
  return { x, y: LAN_HAND_Y, w: LAN_HAND_W, h: LAN_HAND_H };
}

/**
 * Clickable rects that can be on screen together, per state, for layout
 * checks. Room rows share the screen with the connect controls.
 */
export const LAN_LAYOUT_GROUPS: Readonly<Record<string, readonly LanRect[]>> = {
  connect: [LAN_BACK, LAN_NAME, LAN_RELAY, LAN_GAME_LEFT, LAN_GAME_RIGHT, LAN_HOST, LAN_BROWSE],
  browsing: [
    LAN_BACK, LAN_NAME, LAN_RELAY, LAN_GAME_LEFT, LAN_GAME_RIGHT, LAN_HOST, LAN_BROWSE, LAN_REFRESH,
    ...Array.from({ length: LAN_ROOM_ROWS }, (_, index) => lanRoomRow(index)),
  ],
  waiting: [LAN_BACK, LAN_CANCEL],
  janken: [LAN_BACK, ...LAN_HANDS.map((option) => lanHandRect(option.x))],
  ended: [LAN_BACK, LAN_RECONNECT, LAN_LEAVE],
  result: [LAN_BACK, LAN_REMATCH, LAN_RESULT_BACK],
  rematchWanted: [LAN_BACK, LAN_REMATCH_ACCEPT, LAN_REMATCH_DECLINE, LAN_RESULT_BACK],
};
