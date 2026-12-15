import { describe, it, expect } from 'vitest';
import { existsSync, readdirSync, readFileSync } from 'node:fs';
import { join } from 'node:path';
import { selectClip, clipDurationMs, AUDIO_CLIPS, windowOpened, rewardClip, shuffleCueOffsets} from '../src/audio-clips';
import type { FxKind } from '../src/fx';
import { FX_KINDS } from '../src/fx';
import { hasRealContent } from './fixtures/real-content';

describe('audio clip selection (pure, no playback)', () => {
  it('every FxKind has a defined clip mapping (clip or intentional null)', () => {
    for (const kind of FX_KINDS) {
      expect(kind in AUDIO_CLIPS, `missing mapping for ${kind}`).toBe(true);
    }
  });

  it('maps the REA-confirmed effect clips to their names', () => {
    expect(selectClip('Activate')).toBe('magic_active');
    expect(selectClip('Set')).toBe('card_move');
    expect(selectClip('Flip')).toBe('card_open');
    // Flip (audio) y CardFlip (visual) se emiten juntos: card_open suena una vez.
    expect(selectClip('CardFlip')).toBeNull();
    // El shuffle suena 4 veces por ticks propios (ver test de offsets abajo),
    // no por el play() genérico de un solo cue.
    expect(selectClip('Shuffle')).toBeNull();
    expect(selectClip('Battle')).toBe('attack');
    expect(selectClip('LpRoll')).toBe('damage');
  });

  it('schedules the four REA shuffle card_move cues (animations.md:339-345)', () => {
    // Rest counter 64..256, +8/tick at 30Hz -> ticks 8/16/24/32 ->
    // 264/528/792/1056ms; the shuffle lasts 40*33 = 1320ms.
    expect(shuffleCueOffsets()).toEqual([264, 528, 792, 1056]);
  });

  it('uses chain clip for chained activations and the two fusion cues in order', () => {
    expect(selectClip('Activate', { chained: true })).toBe('chain');
    // DuelActivity.startFusionFx plays fusion1; AudioDirector plays fusion2
    // on SpecialSummoned while fusionInFlight (Yugi_Pc.exe 0x43e817 area).
    expect(selectClip('Fusion')).toBe('fusion1');
    expect(selectClip('SpecialSummon')).toBe('fusion2');
    // REA 0x43e690 sound row 14: any special summon by effect sounds reborn.wav.
    expect(selectClip('Reborn')).toBe('reborn');
  });

  it('returns null only for truly silent kinds', () => {
    expect(selectClip('Grave')).toBeNull();
  });

  it('maps banners to the original cues (SoundBank.kt:25-26)', () => {
    expect(selectClip('PhaseBanner')).toBe('battle_turn');
    expect(selectClip('TurnBanner')).toBe('turn_change');
  });

  it('exposes exact REA clip durations from the RIFF headers', () => {
    expect(clipDurationMs('attack')).toBe(1512);
    expect(clipDurationMs('damage')).toBe(1687);
    expect(clipDurationMs('card_move')).toBe(324);
    expect(clipDurationMs('chain')).toBe(889);
  });

  const GAMES = ['yugi', 'kaiba', 'joey'];

  function wavNames(game: string): Set<string> {
    const root = join(process.cwd(), 'assets', game, 'audio');
    const out = new Set<string>();
    const walk = (dir: string): void => {
      for (const entry of readdirSync(dir, { withFileTypes: true })) {
        const p = join(dir, entry.name);
        if (entry.isDirectory()) walk(p);
        else if (entry.name.toLowerCase().endsWith('.wav')) out.add(entry.name.toLowerCase());
      }
    };
    if (existsSync(root)) walk(root);
    return out;
  }

  // The three below walk the extracted WAV bundles: they need npm run extract.
  it.skipIf(!hasRealContent)('every mapped cue exists in all three game bundles [needs extracted assets]', () => {
    for (const game of GAMES) {
      const names = wavNames(game);
      for (const [kind, name] of Object.entries(AUDIO_CLIPS)) {
        if (name === null) continue;
        expect(names.has(`${name}.wav`), `${game}: ${kind} -> ${name}`).toBe(true);
      }
    }
  });

  it.skipIf(!hasRealContent)('the reward jingle uses the per-game clip and exists in every bundle [needs extracted assets]', () => {
    expect(rewardClip('yugi')).toBe('j_get');
    expect(rewardClip('kaiba')).toBe('m_get');
    expect(rewardClip('joey')).toBe('m_get');
    for (const game of GAMES) {
      expect(wavNames(game).has(`${rewardClip(game)}.wav`), game).toBe(true);
    }
  });

  it.skipIf(!hasRealContent)('the cues played directly by name exist in all three bundles [needs extracted assets]', () => {
    for (const game of GAMES) {
      const names = wavNames(game);
      for (const cue of ['chain', 'attack', 'life_up', 'coin', 'unable']) {
        expect(names.has(`${cue}.wav`), `${game}: ${cue}`).toBe(true);
      }
    }
  });

  it('normal summon plays the original materialization brake (SoundBank: MonsterSummoned)', () => {
    // SoundBank.kt:139 maps MonsterSummoned -> card_normal_brake.wav. The
    // old 'summon' name had no WAV in any bundle, so the cue was silent.
    expect(selectClip('Summon')).toBe('card_normal_brake');
  });

  it('layers the original attack cue on direct-attack damage (SoundBank.DIRECT_ATTACK_CUE)', () => {
    const main = readFileSync(join(process.cwd(), 'src', 'main.ts'), 'utf8');
    expect(main).toMatch(/ev\.kind === 'LpRoll' && ev\.direct/);
    expect(main).toMatch(/playClip\('attack'/);
  });

  it('fires the chain cue only on the transition into a response window', () => {
    // SoundBank.kt:142 — WindowOpen -> internal/chain.wav.
    expect(windowOpened(false, true)).toBe(true);
    expect(windowOpened(true, true)).toBe(false);
    expect(windowOpened(true, false)).toBe(false);
    expect(windowOpened(false, false)).toBe(false);
  });
});
