// The original's mixer. 0x5841d0/0x584c20: a sound plays at its table volume (0..127),
// converted to DirectSound hundredths of dB as v * 10000 / 127 - 10000.
import { NATIVE_VOLUMES } from './audio-volumes.js';

/** Simultaneous sound effect buffers; a sound that finds all of them busy is dropped. */
export const SFX_CHANNELS = 6;

/** Linear gain of `name` (without extension) in `game`. */
export function nativeGain(game: string, name: string): number {
  const volume = NATIVE_VOLUMES[game]?.[`${name}.wav`] ?? 127;
  return 10 ** ((Math.floor((volume * 10000) / 127) - 10000) / 2000);
}

/** Kaiba's lines (`ka01`..) share one speaker: they queue instead of overlapping. */
export function isQueuedSpeech(game: string, name: string): boolean {
  return game === 'kaiba' && /^ka\d\d$/.test(name);
}
