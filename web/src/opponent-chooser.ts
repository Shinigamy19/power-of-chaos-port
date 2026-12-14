// Port of Android OpponentChooser.kt: the original never changes AI logic —
// it raises difficulty by choosing a stronger opponent DECK from streaks and
// collection percentage (Yugi/Kaiba) or Joey's stage (1..7). Tables are the
// original's, read via REA from the three EXEs (see OpponentChooser.kt:4-8).
// Pure module: no DOM, no engine state, dice injected.

export interface Progress {
  /** 1 = last duel won, 2 = not won, 0 = none yet. */
  last: number;
  /** Consecutive duels with the same result (capped at 255). */
  streak: number;
  /** Joey's stage, 1..7. */
  stage: number;
}

export const NEW_PROGRESS: Progress = { last: 0, streak: 0, stage: 1 };
export type Dice = (bound: number) => number;

/** Result tracking after a duel; only Joey's stage moves. */
export function afterDuel(game: string, before: Progress, won: boolean, fullDeck: boolean): Progress {
  const last = won ? 1 : 2;
  const streak = before.last === last ? Math.min(255, before.streak + 1) : 1;
  const updated: Progress = { ...before, last, streak };
  return game === 'joey' ? joeyStage(updated, fullDeck) : updated;
}

const JOEY_WIN_STREAK = [0, 3, 4, 5, 5, 5, 6, 6, 7, 0];
const JOEY_LOSS_STREAK = [0, 0, 3, 4, 4, 4, 4, 3, 2, 2];

function joeyStage(p: Progress, fullDeck: boolean): Progress {
  const flag = fullDeck ? 1 : 0;
  const x = Math.max(1, p.stage + 2 * flag);
  if (p.last === 1) {
    if (x >= 9 - (fullDeck ? 0 : 2)) return p;
    if (p.streak < JOEY_WIN_STREAK[x]) return p;
    return { ...p, stage: x - 2 * flag + 1, streak: 0 };
  }
  if (x <= 2 * flag + 1) return p;
  if (p.streak < JOEY_LOSS_STREAK[x]) return p;
  return { ...p, stage: x - 2 * flag - 1, streak: 0 };
}

/** Deck name (without extension) the original would pick next. */
export function deckName(
  game: string,
  percent: number,
  progress: Progress,
  fullDeck: boolean,
  importedOwned: boolean,
  dice: Dice,
): string {
  if (game === 'joey') return joey(progress, fullDeck, dice);
  if (game === 'kaiba') return kaiba(percent, progress, importedOwned, dice);
  return yugi(percent, progress, dice);
}

function yugi(pct: number, p: Progress, dice: Dice): string {
  const base = () => `cpu0${1 + dice(4)}`;
  const kOrKk = () => (dice(2) === 0 ? 'cpuk' : 'cpukk');
  const { last, streak: s } = p;
  if (pct < 45) {
    if (last === 2) {
      if (s < 2) return base();
      return dice(2) === 0 ? 'cpujj' : base();
    }
    if (last === 1 && s >= 3) return dice(s < 5 ? 4 : 3) === 0 ? 'cpuk' : base();
    return base();
  }
  if (pct < 60) {
    if (last === 2) {
      if (s < 2) return base();
      if (dice(3) === 0) return dice(2) === 0 ? 'cpuj' : 'cpujj';
      return base();
    }
    if (last === 1 && s >= 3 && dice(s < 5 ? 3 : 2) === 0) return kOrKk();
    return base();
  }
  if (pct < 90) {
    if (last === 2) {
      if (s < 3) return base();
      return dice(3) === 0 ? 'cpuj' : base();
    }
    if (last === 1 && s >= 2 && dice(s < 4 ? 3 : 2) === 0) return kOrKk();
    return base();
  }
  return dice(3) === 0 ? kOrKk() : base();
}

const KAIBA_SET = [
  'kaiba_j', 'kaiba_jj', 'kaiba_gensaku', 'kaiba_equip', 'kaiba_hand', 'kaiba_fusion',
  'kaiba_deck', 'kaiba_blueeyes', 'kaiba_inifu', 'kaiba_dragon', 'kaiba_k', 'kaiba_kk', 'kaiba_kkk',
];
const YK_SET = [
  'kaiba_deck', 'kaiba_inifu', 'yk_bokori', 'yk_kongo', 'yk_counter', 'kaiba_fusion',
  'kaiba_blueeyes', 'kaiba_equip', 'kaiba_kkk', 'kaiba_kk', 'yk_k', 'yk_kk', 'yk_kkk',
];

function kaiba(pct: number, p: Progress, imported: boolean, dice: Dice): string {
  const table = imported ? YK_SET : KAIBA_SET;
  const at = (k: number) => table[k];
  const fallback = () => at(2 + dice(8));
  const { last, streak: s } = p;
  if (pct < 40) {
    if (last === 2) {
      if (s < 2) return fallback();
      return dice(2) === 0 ? at(1) : fallback();
    }
    if (last === 1) {
      if (s >= 6 && dice(3) === 0) return at(10);
      if (s >= 4 && dice(4) === 0) return at(10);
    }
    return fallback();
  }
  if (pct < 65) {
    if (last === 2) {
      if (s < 3) return fallback();
      return dice(3) === 0 ? at(dice(2)) : fallback();
    }
    if (last === 1) {
      if (s >= 6 && dice(2) === 0) return at(11 + dice(2));
      if (s >= 4 && dice(3) === 0) return at(10 + dice(2));
    }
    return fallback();
  }
  if (pct < 85) {
    if (last === 2) {
      if (s < 3) return fallback();
      return dice(3) === 0 ? at(1) : fallback();
    }
    if (last === 1) {
      if (s >= 5 && dice(2) === 0) return at(11 + dice(2));
      if (s >= 3 && dice(3) === 0) return at(11 + dice(2));
    }
    return fallback();
  }
  return at(2 + dice(imported ? 11 : 10));
}

const JOEY_CPU: Record<number, number[]> = {
  1: [0, 1, 2, 3, 4], 2: [3, 4, 10, 11, 12], 3: [10, 11, 12, 13, 14],
  4: [13, 14, 15, 20, 21], 5: [20, 21, 22, 23, 24], 6: [23, 24, 25, 26, 27],
  7: [25, 26, 27, 28, 29],
};
const JOEY_FULL: Record<number, string[]> = {
  3: ['0ge1', '0umi', '0val'],
  4: ['1dec', '1red', '1too', '1ins', '1uij', '1umi', '1val'],
  5: ['1fus', '1gam', '1ge1', '1ge2', '1hik', '1mix'],
  6: ['2dec', '2val', '2too', '2ge1', '2hik', '2ins', '2uij'],
  7: ['2fus', '2gam', '2ge2', '2mix', '2red', '2umi'],
  8: ['3all', '3dec', '3yam', '3fus', '3too', '3hnd'],
  9: ['3all', '3dec', '3exo', '3fus', '3grv', '3hnd'],
};

function joey(p: Progress, fullDeck: boolean, dice: Dice): string {
  if (fullDeck) {
    const x = Math.min(9, Math.max(3, p.stage + 2));
    const set = JOEY_FULL[x];
    return `ful_${set[dice(set.length)]}`;
  }
  const row = JOEY_CPU[Math.min(7, Math.max(1, p.stage))];
  return `cpu_${String(row[dice(5)]).padStart(3, '0')}`;
}
