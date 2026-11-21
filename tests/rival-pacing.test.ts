import { describe, it, expect } from 'vitest';
import {
  RIVAL_PACING, RIVAL_TURN_OPEN_MS, RIVAL_TURN_END_MS, holdAfterFx,
} from '../src/rival-pacing';

/** Literal transcription of RivalPacing.kt:18-37,46-105. */
describe('rival turn pacing (RivalPacing.kt)', () => {
  it('starts with the turn plate and the draw before the first action', () => {
    expect(RIVAL_TURN_OPEN_MS).toBe(150 + 2670 + 550); // 3370
  });

  it('ends with Main 2, the End banner and handling', () => {
    expect(RIVAL_TURN_END_MS).toBe(550 + 550 + 300); // 1400
  });

  it('holds a set, a summon and an activation by their measured lifetimes', () => {
    expect(holdAfterFx('Set')).toBe(1200 + 100); // SET_MS + COMMAND
    expect(holdAfterFx('Summon')).toBe(1670 + 100);
    expect(holdAfterFx('Activate')).toBe(570 + 100);
    expect(holdAfterFx('Activate', { lpChanged: true })).toBe(570 + 100 + 400);
  });

  it('holds an attack longer against a monster than a direct one', () => {
    expect(holdAfterFx('Battle', { rivalHadMonster: true })).toBe(830 + 2130 + 100);
    expect(holdAfterFx('Battle', { rivalHadMonster: false })).toBe(830 + 1070 + 100);
    expect(holdAfterFx('Battle', { rivalHadMonster: false, lpChanged: true }))
      .toBe(830 + 1070 + 400 + 100);
  });

  it('uses the battle banner and position-change lifetimes', () => {
    expect(holdAfterFx('PhaseBanner')).toBe(550 + 250);
    expect(holdAfterFx('CardFlip')).toBe(470 + 100);
  });

  it('falls back to the generic action lifetime', () => {
    expect(holdAfterFx('Destroy')).toBe(500 + 100);
    expect(holdAfterFx('Grave')).toBe(500 + 100);
    expect(RIVAL_PACING.BATTLE_BANNER_MS).toBe(800);
  });
});
