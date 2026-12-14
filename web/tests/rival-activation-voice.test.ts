import { describe, it, expect } from 'vitest';
import { newDuel, activateHandSpell, type CardInstance } from '../src/duel';
import { Game } from '../src/catalog';
import { rivalActivationVoice } from '../src/cut-in-voice';
import { FxSystem } from '../src/fx';

function handCard(id: number, game: Game) {
  return { id, owner: game, zone: 'hand' as const, position: 'attack' as const, faceUp: true, summoningSick: true, attacked: false };
}
function field(id: number, game: Game): CardInstance {
  return { id, owner: game, zone: 'field', position: 'attack', faceUp: true, summoningSick: false, attacked: false };
}

// Android CutInPresenter.kt:451-474 (exe handler 0x401e00): the rival's own
// activations play a per-card voice; any other trap uses 0x32, other spells
// are silent. Voice-only candidates have zero duration (no scene, no block).
describe('rival activation voice (handler 0x401e00)', () => {
  it('maps the exe per-card voice indices', () => {
    expect(rivalActivationVoice(336, false)).toBe('yugi_23'); // Raigeki 0x34
    expect(rivalActivationVoice(1027, false)).toBe('yugi_24'); // Change of Heart 0x35
    expect(rivalActivationVoice(1008, false)).toBe('yugi_25'); // Monster Reborn 0x36
    expect(rivalActivationVoice(1002, true)).toBe('yugi_26'); // Trap Hole 0x37
    expect(rivalActivationVoice(1056, true)).toBe('yugi_27'); // Mirror Force 0x38
    expect(rivalActivationVoice(1232, false)).toBe('yugi_66'); // Multiply 0x5f
    expect(rivalActivationVoice(9999, true)).toBe('yugi_21'); // other trap 0x32
    expect(rivalActivationVoice(9999, false)).toBeNull();     // other spell: silent
  });

  it('a rival spell activation emits a voice-only CutIn with that voice', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    d.turnPlayer = Game.Kaiba;
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.field = [field(61, Game.Yugi)]; // Raigeki requirement
    p2.hand = [handCard(336, Game.Kaiba)];
    expect(activateHandSpell(d, Game.Kaiba, 336)).toBe(true);
    const cut = (d.fxEvents ?? []).find((e) => e.kind === 'CutIn' && e.voiceOnly === true);
    expect(cut).toBeDefined();
    expect(cut!.voice).toBe('yugi_23');
    expect(cut!.sceneKey).toBeUndefined();
  });

  it('voice-only CutIns draw nothing and never block the cut-in slot', () => {
    const fx = new FxSystem();
    fx.enqueue({ kind: 'CutIn', side: 1, voiceOnly: true, voice: 'yugi_23' });
    expect(fx.advance(16)).toEqual([]);
    expect(fx.active).toBe(false);
  });
});
