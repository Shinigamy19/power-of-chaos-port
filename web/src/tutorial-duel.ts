/**
 * Re-drive del duelo del tutorial: el guion .ydr comparte el stream de
 * comandos de un replay (mismo dispatcher del original, FUN_0053aca0), así que
 * los verbos de motor se aplican al tablero real mientras se reproduce.
 *
 * Solo se aplica el subconjunto con semántica PROBADA por los records:
 *  - fases 0x50..0x55 (nombres probados en el dispatcher);
 *  - 0x6f Summon / 0xc4 SetMonster con `ref` = id de carta (el mismo id se
 *    repite en su record de set/summon y en la mano del guion).
 * El resto (LPChange, AttackDeclare, BattleResult, PositionChange, StatusSet,
 * SetZoneBit, HandRefresh, ...) queda como no-op CONTADO hasta decodificar sus
 * campos: la dirección del daño y el significado de `param` no están probados.
 */
import type { DuelState } from './duel.js';
import { drawCards } from './duel.js';
import type { TutorialRecord } from './tutorial.js';
import { Game } from './catalog.js';
import type { CardInstance } from './duel.js';

export interface TutorialDuelStats {
  applied: number;
  skipped: number;
}

const PHASE_BY_CODE: Readonly<Record<number, DuelState['phase']>> = {
  0x50: 'Draw',
  0x51: 'Standby',
  0x52: 'Main1',
  0x53: 'Battle',
  0x54: 'Main2',
  0x55: 'End',
};

function seatGame(state: DuelState, human: Game, side: number): Game {
  if (side === 0) return human;
  // Asiento 1 = el rival del duelo actual (no se asume un Game fijo).
  return [...state.players.keys()].find((g) => g !== human) ?? human;
}

/**
 * Coloca la carta `cardId` de la mano al campo del asiento.
 * `faceUp` false = seteada boca abajo en defensa.
 */
function placeFromHand(state: DuelState, game: Game, cardId: number, faceUp: boolean): boolean {
  const p = state.players.get(game);
  if (!p) return false;
  const handIndex = p.hand.findIndex((c) => c.id === cardId);
  if (handIndex < 0) return false;
  // El field arranca como array vacío (no 5 huecos): se busca la primera zona libre.
  let zone = -1;
  for (let z = 0; z < 5; z++) {
    if (p.field[z] === undefined) { zone = z; break; }
  }
  if (zone < 0) return false;
  const [card] = p.hand.splice(handIndex, 1);
  const placed: CardInstance = {
    ...card,
    zone: 'field',
    position: faceUp ? 'attack' : 'defense',
    faceUp,
    summoningSick: true,
    attacked: false,
    ...(faceUp ? {} : { setThisTurn: true }),
  };
  p.field[zone] = placed;
  return true;
}

/**
 * Deshace el reparto inicial del duelo (devuelve las cartas al tope del mazo
 * en orden inverso, restaurando el orden exacto) para que el reparto y los
 * robos vengan del guion (records 0x61), como en el original.
 */
export function undoOpeningDeal(state: DuelState): void {
  for (const p of state.players.values()) {
    while (p.hand.length > 0) p.deck.push(p.hand.pop()!.id);
  }
}

/**
 * Aplica un record al duelo. Devuelve true si cambió algo; los verbos no
 * mapeados devuelven false y suman a `stats.skipped`.
 */
export function applyTutorialDuelRecord(
  state: DuelState,
  record: TutorialRecord,
  human: Game,
  stats?: TutorialDuelStats,
): boolean {
  const game = seatGame(state, human, record.side);
  let applied = false;
  const phase = PHASE_BY_CODE[record.code];
  if (phase) {
    state.phase = phase;
    applied = true;
  } else if (record.code === 0x6f) {
    applied = placeFromHand(state, game, record.ref, true);
  } else if (record.code === 0xc4) {
    applied = placeFromHand(state, game, record.ref, false);
  } else if (record.code === 0x61 && record.param > 0) {
    // HandRefresh: mueve `param` cartas del tope del mazo a la mano (reparto
    // y robos del guion). `ref` no está decodificado: se ignora.
    drawCards(state, game, record.param, false);
    applied = true;
  }
  if (stats) {
    if (applied) stats.applied++;
    else stats.skipped++;
  }
  return applied;
}
