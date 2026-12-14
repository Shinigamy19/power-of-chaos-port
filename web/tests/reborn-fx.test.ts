import { describe, it, expect } from 'vitest';
import { newDuel, activateHandSpell, fusionSummon, type CardInstance } from '../src/duel';
import { Game } from '../src/catalog';

// REA 0x43e690 sound row 14: ANY special summon by effect sounds reborn.wav.
// Android StateDiffDetector maps a face-up `special` arrival to SpecialSummoned.
// The web must emit one audio-only `Reborn` cue per effect summon, and must NOT
// emit it for a fusion result (that path already emits SpecialSummon -> fusion2).

type Cue = { kind: string; side?: number; zone?: number; cardId?: number };

function cues(d: { fxEvents?: readonly Cue[] }): Cue[] {
  return (d.fxEvents ?? []) as Cue[];
}

function handCard(id: number, game: Game): CardInstance {
  return { id, owner: game, zone: 'hand', position: 'attack', faceUp: true, summoningSick: true, attacked: false };
}

function fieldCard(id: number, game: Game): CardInstance {
  return { id, owner: game, zone: 'field', position: 'attack', faceUp: true, summoningSick: false, attacked: false };
}

function mainDuel() {
  const d = newDuel(Game.Yugi, Game.Kaiba);
  d.phase = 'Main1';
  return { d, p1: d.players.get(Game.Yugi)! };
}

describe('Reborn FX — special summons by effect', () => {
  it('Monster Reborn (1008) pushes exactly one Reborn cue for the revived monster', () => {
    const { d, p1 } = mainDuel();
    p1.hand = [handCard(1008, Game.Yugi)];
    p1.grave.push(61);
    expect(activateHandSpell(d, Game.Yugi, 1008)).toBe(true);
    const reborn = cues(d).filter((e) => e.kind === 'Reborn');
    expect(reborn).toHaveLength(1);
    expect(reborn[0].side).toBe(0);
    expect(reborn[0].zone).toBe(0);
    expect(reborn[0].cardId).toBe(61);
  });

  it('emits no Reborn cue when the revive effect has no monster to summon', () => {
    const { d, p1 } = mainDuel();
    p1.hand = [handCard(1008, Game.Yugi)];
    expect(activateHandSpell(d, Game.Yugi, 1008)).toBe(false);
    expect(cues(d).some((e) => e.kind === 'Reborn')).toBe(false);
  });

  it('fusion result keeps SpecialSummon and does NOT push Reborn', () => {
    const { d, p1 } = mainDuel();
    p1.hand = [handCard(1003, Game.Yugi), handCard(556, Game.Yugi), handCard(560, Game.Yugi)]; // Poly, Steel Ogre, Lesser Dragon
    p1.fusionDeck = [408]; // Metal Dragon
    expect(fusionSummon(d, Game.Yugi, 408, [
      { fromField: false, index: 1 },
      { fromField: false, index: 2 },
    ])).toBe(true);
    const kinds = cues(d).map((e) => e.kind);
    expect(kinds).toContain('SpecialSummon');
    expect(kinds).not.toContain('Reborn');
  });

  it('Scapegoat (1902) pushes one Reborn cue for the token summons', () => {
    const { d, p1 } = mainDuel();
    p1.hand = [handCard(1902, Game.Yugi)];
    expect(activateHandSpell(d, Game.Yugi, 1902)).toBe(true);
    expect(p1.field).toHaveLength(4);
    const reborn = cues(d).filter((e) => e.kind === 'Reborn');
    expect(reborn).toHaveLength(1);
    expect(reborn[0].cardId).toBe(1922);
  });

  it('ritual summon (675 -> 700) pushes one Reborn cue', () => {
    const { d, p1 } = mainDuel();
    p1.hand = [handCard(675, Game.Yugi), handCard(700, Game.Yugi), handCard(0, Game.Yugi)]; // Dance, Sword, Blue-Eyes
    expect(activateHandSpell(d, Game.Yugi, 675)).toBe(true);
    expect(p1.field[0].id).toBe(700);
    const reborn = cues(d).filter((e) => e.kind === 'Reborn');
    expect(reborn).toHaveLength(1);
    expect(reborn[0].cardId).toBe(700);
    expect(reborn[0].zone).toBe(0);
  });

  it('spirit summon by removing from play (1517) pushes one Reborn cue', () => {
    const { d, p1 } = mainDuel();
    p1.hand = [handCard(1517, Game.Yugi)]; // Aqua Spirit
    p1.grave.push(1517); // WATER material removed from play
    p1.st.push({ ...fieldCard(1078, Game.Yugi), zone: 'field', faceUp: true }); // Chain Energy
    expect(activateHandSpell(d, Game.Yugi, 1517)).toBe(true);
    expect(p1.field.some((c) => c.id === 1517)).toBe(true);
    const reborn = cues(d).filter((e) => e.kind === 'Reborn');
    expect(reborn).toHaveLength(1);
    expect(reborn[0].cardId).toBe(1517);
  });
});
