import { describe, expect, it } from 'vitest';
import { isQueuedSpeech, nativeGain } from '../src/audio-mix';

describe('audio-mix (original mixer)', () => {
  it('plays an unlisted sound at full level', () => {
    expect(nativeGain('yugi', 'damage')).toBe(1);
  });

  it('applies the table volume in DirectSound dB, per game', () => {
    // joey decide.wav = 116 -> floor(116*10000/127) - 10000 = -867 hundredths of dB
    expect(nativeGain('joey', 'decide')).toBeCloseTo(10 ** (-8.67 / 20), 6);
    expect(nativeGain('yugi', 'decide')).toBeGreaterThan(nativeGain('joey', 'decide'));
  });

  it('queues only Kaiba speech', () => {
    expect(isQueuedSpeech('kaiba', 'ka07')).toBe(true);
    expect(isQueuedSpeech('yugi', 'yugi_07')).toBe(false);
    expect(isQueuedSpeech('kaiba', 'damage')).toBe(false);
  });
});
