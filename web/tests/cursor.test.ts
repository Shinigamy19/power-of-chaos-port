import { describe, it, expect } from 'vitest';
import { duelCursorFor, DUEL_CURSORS } from '../src/cursor';

// cursor_s.txt (Data.dat): cursor_?_atk = 攻撃 hotspot 007030;
// cursor00/01 = OFF/ON hotspot 007014. Los estados de acción se eligen con
// las MISMAS filas que cardActions() usa para el popup, no con heurísticas.
const act = (type: string) => ({ type });

describe('duel cursors (original cursor_s.txt)', () => {
  it('uses the native action sprites with their documented hotspots', () => {
    expect(DUEL_CURSORS.base).toMatchObject({ asset: 'cursor/cursor01.png', w: 64, h: 64, hx: 7, hy: 14 });
    for (const key of ['attack', 'summon', 'set', 'activate', 'flip', 'fusion', 'setAtk', 'setDef'] as const) {
      expect(DUEL_CURSORS[key]).toMatchObject({ w: 80, h: 80, hx: 7, hy: 30 });
      expect(DUEL_CURSORS[key].asset).toMatch(/^cursor\/cursor_s_/);
    }
  });

  it('chooses the attack cursor while a target is being selected', () => {
    expect(duelCursorFor({ attacking: true, actions: [] })).toBe(DUEL_CURSORS.attack);
  });

  it('maps popup actions to the matching original cursor', () => {
    expect(duelCursorFor({ actions: [act('summon'), act('setMonster')] })).toBe(DUEL_CURSORS.summon);
    expect(duelCursorFor({ actions: [act('setST')] })).toBe(DUEL_CURSORS.set);
    expect(duelCursorFor({ actions: [act('activate'), act('setST')] })).toBe(DUEL_CURSORS.activate);
    expect(duelCursorFor({ actions: [act('activateAt'), act('setST')] })).toBe(DUEL_CURSORS.activate);
    expect(duelCursorFor({ actions: [act('fusion'), act('setST')] })).toBe(DUEL_CURSORS.fusion);
  });

  it('uses flip for a face-down position change and setatk/setdef for a face-up one', () => {
    expect(duelCursorFor({ actions: [act('changePos')], faceUp: false })).toBe(DUEL_CURSORS.flip);
    expect(duelCursorFor({ actions: [act('changePosAt')], faceUp: false })).toBe(DUEL_CURSORS.flip);
    expect(duelCursorFor({ actions: [act('changePos')], faceUp: true, position: 'attack' })).toBe(DUEL_CURSORS.setDef);
    expect(duelCursorFor({ actions: [act('changePos')], faceUp: true, position: 'defense' })).toBe(DUEL_CURSORS.setAtk);
  });

  it('falls back to the plain cursor when no action is available', () => {
    expect(duelCursorFor({ actions: [] })).toBe(DUEL_CURSORS.base);
    expect(duelCursorFor({ actions: [act('inspect')] })).toBe(DUEL_CURSORS.base);
  });
});
