// Power of Chaos — motor de duelo TypeScript puro (era 2003).
// Reimplementación independiente del port Android (poc_core C++). Sin WASM, sin reutilizar C++.
// Superficie: power-of-chaos-web/src/duel.ts — disjunta de power-of-chaos-android/.
import { Game } from './catalog.js';
import { getDeck, lookupCard, getCardName } from './content.js';

export const PHASES = ['Draw', 'Standby', 'Main1', 'Battle', 'Main2', 'End'] as const;
export type Phase = (typeof PHASES)[number];

export const MAX_HAND = 6;
export const MAX_FIELD = 5;
export const MAX_ST = 5;
export const START_LP = 4000;

export interface CardInstance {
  id: number;
  owner: Game;
  zone: 'hand' | 'deck' | 'grave' | 'field' | 'removed';
  position: 'attack' | 'defense';
  faceUp: boolean;
  summoningSick: boolean; // no puede atacar ni cambiar de posición este turno
  attacked: boolean;      // ya atacó este turno
}

export interface Player {
  game: Game;
  lp: number;
  deck: number[];        // ids, tope del mazo al final
  hand: CardInstance[];
  field: CardInstance[]; // máx MAX_FIELD (fila de monstruos)
  st: CardInstance[];    // fila de magia/trampa (máx MAX_ST)
  grave: number[];
}

export interface DuelState {
  turnPlayer: Game;
  phase: Phase;
  step: number;
  players: Map<Game, Player>;
  fieldCard?: number;    // id de carta de campo activa (opcional, S11)
  deckOut?: Game;        // jugador que no pudo robar (pierde)
  log: string[];         // historial de acciones para verificación
}

/** Tributos requeridos para invocar un monstruo por nivel. */
export function tributesFor(level: number): number {
  if (level >= 7) return 2;
  if (level >= 5) return 1;
  return 0;
}

export function gameName(game: Game): string {
  return game === Game.Yugi ? 'Yugi' : game === Game.Kaiba ? 'Kaiba' : 'Joey';
}

export function newPlayer(game: Game, deckIds: number[]): Player {
  // El original baraja el mazo antes del duelo (Fisher-Yates).
  const deck = [...deckIds];
  for (let i = deck.length - 1; i > 0; i--) {
    const j = Math.floor(Math.random() * (i + 1));
    [deck[i], deck[j]] = [deck[j], deck[i]];
  }
  return {
    game,
    lp: START_LP,
    deck,
    hand: [],
    field: [],
    st: [],
    grave: [],
  };
}

export function newDuel(game1: Game, game2: Game, first?: Game): DuelState {
  const d1 = getDeck(game1);
  const d2 = getDeck(game2);
  const p1 = newPlayer(game1, d1.main);
  const p2 = newPlayer(game2, d2.main);
  const players = new Map<Game, Player>([
    [game1, p1],
    [game2, p2],
  ]);
  const firstPlayer = first ?? game1;
  const state: DuelState = {
    turnPlayer: firstPlayer,
    phase: 'Draw',
    step: 0,
    players,
    log: [],
  };
  drawCards(state, game1, 5);
  drawCards(state, game2, 5);
  state.log.push(`Duel started. ${gameName(firstPlayer)} goes first.`);
  return state;
}

function playerOf(state: DuelState, game: Game): Player | undefined {
  return state.players.get(game);
}

function opponentOf(state: DuelState, game: Game): Player | undefined {
  for (const [key, player] of state.players) {
    if (key !== game) return player;
  }
  return undefined;
}

export function drawCards(state: DuelState, game: Game, count: number): void {
  const p = playerOf(state, game);
  if (!p) return;
  for (let i = 0; i < count; i++) {
    if (p.deck.length === 0) {
      // No puede robar: deck-out, pierde (regla original).
      state.deckOut = game;
      state.log.push(`${gameName(game)} has no cards left to draw and loses.`);
      return;
    }
    const id = p.deck.pop()!;
    if (p.hand.length < MAX_HAND) {
      p.hand.push({ id, owner: game, zone: 'hand', position: 'attack', faceUp: true, summoningSick: true, attacked: false });
      state.log.push(`${gameName(game)} draws card ${getCardName(id)}. Hand: ${p.hand.length}/${MAX_HAND}.`);
    } else {
      p.grave.push(id);
      state.log.push(`${gameName(game)} draws card ${getCardName(id)} but hand is full; sent to Grave.`);
    }
  }
}

export function normalSummon(state: DuelState, game: Game, cardId: number): boolean {
  const p = playerOf(state, game);
  if (!p) return false;
  // La invocación normal es solo para monstruos (KIND_SUMMON del engine).
  const def = lookupCard(cardId);
  if (def && (def.isSpell || def.isTrap)) return false;
  const idx = p.hand.findIndex(c => c.id === cardId && c.zone === 'hand');
  if (idx === -1) return false;
  const tributes = tributesFor(def ? def.level : 4);
  if (p.field.length + 1 - tributes > MAX_FIELD) return false;
  if (p.field.length < tributes) return false;
  const card = p.hand.splice(idx, 1)[0];
  // Tributos: monstruos propios al cementerio.
  for (let t = 0; t < tributes; t++) {
    const tribute = p.field.shift()!;
    tribute.zone = 'grave';
    p.grave.push(tribute.id);
    state.log.push(`${gameName(game)} tributes ${getCardName(tribute.id)}.`);
  }
  card.zone = 'field';
  card.position = 'attack';
  card.faceUp = true;
  card.summoningSick = true;
  card.attacked = false;
  p.field.push(card);
  state.log.push(`${gameName(game)} Normal Summons card ${getCardName(cardId)} in Attack Position.`);
  return true;
}

/** Coloca una magia/trampa boca abajo en su fila (KIND_SET_ST del engine). */
export function setSpellTrap(state: DuelState, game: Game, cardId: number): boolean {
  const p = playerOf(state, game);
  if (!p) return false;
  const def = lookupCard(cardId);
  if (!def || (!def.isSpell && !def.isTrap)) return false;
  const idx = p.hand.findIndex(c => c.id === cardId && c.zone === 'hand');
  if (idx === -1) return false;
  if (p.st.length >= MAX_ST) return false;
  const card = p.hand.splice(idx, 1)[0];
  card.zone = 'field';
  card.position = 'defense';
  card.faceUp = false;
  card.summoningSick = true;
  card.attacked = false;
  p.st.push(card);
  state.log.push(`${gameName(game)} sets ${getCardName(cardId)} in the Spell/Trap row.`);
  return true;
}

export function setMonster(state: DuelState, game: Game, cardId: number): boolean {
  const p = playerOf(state, game);
  if (!p) return false;
  const idx = p.hand.findIndex(c => c.id === cardId && c.zone === 'hand');
  if (idx === -1) return false;
  if (p.field.length >= MAX_FIELD) return false;
  const card = p.hand.splice(idx, 1)[0];
  card.zone = 'field';
  card.position = 'defense';
  card.faceUp = false;
  card.summoningSick = true;
  card.attacked = false;
  p.field.push(card);
  state.log.push(`${gameName(game)} Sets a monster in Defense Position (face-down).`);
  return true;
}

function getCardProps(id: number): { atk: number; def: number; level: number } {
  // Stats reales del catálogo generado (bin#/card_*.bin vía src/content.ts).
  const card = lookupCard(id);
  if (card) return { atk: card.atk, def: card.def, level: card.level };
  return { atk: 1000, def: 1000, level: 4 };
}

function atkOf(card: CardInstance): number {
  return getCardProps(card.id).atk;
}

function defOf(card: CardInstance): number {
  return getCardProps(card.id).def;
}

export function attack(state: DuelState, attackerId: number, targetId?: number): boolean {
  const p = playerOf(state, state.turnPlayer);
  const opp = opponentOf(state, state.turnPlayer);
  if (!p || !opp || state.phase !== 'Battle') return false;

  const attacker = p.field.find((c: CardInstance) => c.id === attackerId && c.zone === 'field' && c.faceUp);
  if (!attacker || attacker.summoningSick || attacker.attacked || attacker.position !== 'attack') return false;

  if (targetId !== undefined) {
    const target = opp.field.find(c => c.id === targetId && c.zone === 'field');
    if (!target) return false;
    if (target.position === 'defense' && target.faceUp) {
      // Ataque a monstruo en defensa boca arriba
      const aAtk = atkOf(attacker);
      const dDef = defOf(target);
      if (aAtk > dDef) {
        opp.field = opp.field.filter(c => c.id !== targetId);
        opp.grave.push(targetId);
        const damage = aAtk - dDef;
        opp.lp = Math.max(0, opp.lp - damage);
        state.log.push(`${gameName(state.turnPlayer)}'s ${attackerId} destroys ${targetId} (Defense) and inflicts ${damage} damage.`);
      } else if (aAtk === dDef) {
        // Ambos destruidos
        p.field = p.field.filter(c => c.id !== attackerId);
        opp.field = opp.field.filter(c => c.id !== targetId);
        p.grave.push(attackerId);
        opp.grave.push(targetId);
        state.log.push(`${gameName(state.turnPlayer)}'s ${attackerId} and ${targetId} are both destroyed (equal ATK/DEF).`);
      } else {
        const damage = dDef - aAtk;
        p.lp = Math.max(0, p.lp - damage);
        state.log.push(`${gameName(state.turnPlayer)}'s ${attackerId} attacks ${targetId} (Defense) but is not destroyed; inflicts ${damage} damage to ${gameName(state.turnPlayer)}.`);
      }
    } else {
      // Ataque a monstruo en ataque o boca abajo
      const aAtk = atkOf(attacker);
      const dAtk = atkOf(target);
      const targetWasFaceDown = !target.faceUp;
      if (!target.faceUp) target.faceUp = true; // voltear
      if (aAtk > dAtk) {
        opp.field = opp.field.filter(c => c.id !== targetId);
        opp.grave.push(targetId);
        const damage = aAtk - dAtk;
        opp.lp = Math.max(0, opp.lp - damage);
        state.log.push(`${gameName(state.turnPlayer)}'s ${attackerId} destroys ${targetId} and inflicts ${damage} damage.${targetWasFaceDown ? ' (flipped)' : ''}`);
      } else if (aAtk === dAtk) {
        p.field = p.field.filter(c => c.id !== attackerId);
        opp.field = opp.field.filter(c => c.id !== targetId);
        p.grave.push(attackerId);
        opp.grave.push(targetId);
        state.log.push(`${gameName(state.turnPlayer)}'s ${attackerId} and ${targetId} are both destroyed.`);
      } else {
        const damage = dAtk - aAtk;
        p.lp = Math.max(0, p.lp - damage);
        p.field = p.field.filter(c => c.id !== attackerId);
        p.grave.push(attackerId);
        state.log.push(`${gameName(state.turnPlayer)}'s ${attackerId} is destroyed by ${targetId}; ${gameName(state.turnPlayer)} takes ${damage} damage.`);
      }
    }
  } else {
    // Ataque directo (sin monstruos en campo del oponente)
    if (opp.field.length > 0) return false;
    const damage = atkOf(attacker);
    opp.lp = Math.max(0, opp.lp - damage);
    state.log.push(`${gameName(state.turnPlayer)}'s ${attackerId} attacks directly for ${damage} damage.`);
  }

  attacker.attacked = true;
  return true;
}

export function changeBattlePosition(state: DuelState, game: Game, cardId: number): boolean {
  const p = playerOf(state, game);
  if (!p) return false;
  const card = p.field.find(c => c.id === cardId && c.zone === 'field');
  if (!card || card.summoningSick || card.attacked) return false;
  if (card.position === 'attack') {
    card.position = 'defense';
  } else {
    card.position = 'attack';
  }
  card.faceUp = true; // cambiar de posición voltea boca arriba
  state.log.push(`${gameName(game)} changes battle position of ${cardId} to ${card.position}.`);
  return true;
}

export function endTurn(state: DuelState): void {
  const nextPlayer = opponentOf(state, state.turnPlayer);
  if (!nextPlayer) return;
  const next = nextPlayer.game;
  const p = playerOf(state, state.turnPlayer)!;
  const np = playerOf(state, next)!;
  // Resetea estado de turno para ambos jugadores: el actual termina el suyo,
  // el entrante recupera capacidad de ataque.
  for (const c of p.field) { c.summoningSick = false; c.attacked = false; }
  for (const c of np.field) { c.summoningSick = false; c.attacked = false; }
  state.turnPlayer = next;
  state.phase = 'Draw';
  state.step = 0;
  drawCards(state, next, 1);
  state.log.push(`Turn passes to ${gameName(next)}. Draw phase.`);
}

export function nextPhase(state: DuelState): void {
  const idx = PHASES.indexOf(state.phase);
  if (idx === PHASES.length - 1) {
    endTurn(state);
    return;
  }
  state.phase = PHASES[idx + 1];
  state.step = 0;
  state.log.push(`Phase: ${state.phase}.`);
}

export function duelResult(state: DuelState): 'ongoing' | Game | 'draw' {
  const players = [...state.players.values()];
  if (players.length !== 2) return 'ongoing';
  const p1 = players[0];
  const p2 = players[1];
  if (p1.lp <= 0 && p2.lp <= 0) return 'draw';
  if (p1.lp <= 0) return p2.game;
  if (p2.lp <= 0) return p1.game;
  // Deck-out: el que no pudo robar pierde.
  if (state.deckOut !== undefined) {
    const other = players.find(p => p.game !== state.deckOut);
    if (other) return other.game;
  }
  return 'ongoing';
}

/** Nivel 1..9: ajusta qué tan codiciosa juega la IA (5 = la de siempre). */
let aiLevelFor: ((game: Game) => number) | null = null;
export function setAiLevelProvider(provider: (game: Game) => number): void {
  aiLevelFor = provider;
}

export function aiChooseAction(state: DuelState, game: Game): { kind: string; cardId?: number; targetId?: number } {
  const p = playerOf(state, game);
  if (!p) return { kind: 'pass' };
  const level = Math.max(1, Math.min(9, Math.round(aiLevelFor ? aiLevelFor(game) : 5)));
  // Nivel bajo: rinde el turno a veces en vez de invocar la mejor carta.
  if (state.phase === 'Main1' && level <= 3 && Math.random() < 0.3) {
    return { kind: 'nextPhase' };
  }

  const opp = opponentOf(state, game)!;

  // En Battle: atacar si hay monstruo listo
  if (state.phase === 'Battle') {
    const attacker = p.field.find(c => c.zone === 'field' && c.faceUp && c.position === 'attack' && !c.summoningSick && !c.attacked);
    if (attacker) {
      // Preferir atacar monstruo rival débil primero, o directo si no hay campo
      const oppMonsters = opp.field.filter(c => c.zone === 'field');
      if (oppMonsters.length > 0) {
        // Atacar al más débil que pueda destruir, o al más fuerte si no se puede destruir ninguno
        const atk = atkOf(attacker);
        const destroyable = oppMonsters.filter(t => atk > atkOf(t));
        const target = destroyable.length > 0
          ? destroyable.reduce((a, b) => atkOf(a) < atkOf(b) ? a : b)
          : oppMonsters.reduce((a, b) => atkOf(a) < atkOf(b) ? a : b);
        return { kind: 'attack', cardId: attacker.id, targetId: target.id };
      }
      // Ataque directo
      return { kind: 'attack', cardId: attacker.id };
    }
    return { kind: 'nextPhase' };
  }

  // En Main1: invocar el monstruo con mayor ATK (con tributos si hace
  // falta); si no hay monstruo, colocar una magia/trampa boca abajo.
  if (state.phase === 'Main1') {
    if (p.field.length < MAX_FIELD) {
      const monsters = p.hand.filter(c => {
        if (c.zone !== 'hand') return false;
        const def = lookupCard(c.id);
        if (def === null || def.isSpell || def.isTrap) return false;
        return p.field.length >= tributesFor(def.level);
      });
      if (monsters.length > 0) {
        // Nivel <=3 elige al azar (errores); nivel >=4 la mejor carta.
        const best = level <= 3
          ? monsters[Math.floor(Math.random() * monsters.length)]
          : monsters.reduce((a, b) => atkOf(a) > atkOf(b) ? a : b);
        return { kind: 'normalSummon', cardId: best.id };
      }
    }
    if (p.st.length < MAX_ST) {
      const stCard = p.hand.find(c => {
        if (c.zone !== 'hand') return false;
        const def = lookupCard(c.id);
        return def !== null && (def.isSpell || def.isTrap);
      });
      if (stCard) return { kind: 'setSpellTrap', cardId: stCard.id };
    }
  }

  return { kind: 'nextPhase' };
}

export function applyAIAction(state: DuelState, game: Game): void {
  const action = aiChooseAction(state, game);
  switch (action.kind) {
    case 'normalSummon':
      if (action.cardId !== undefined) normalSummon(state, game, action.cardId);
      break;
    case 'setSpellTrap':
      if (action.cardId !== undefined) setSpellTrap(state, game, action.cardId);
      break;
    case 'attack':
      if (action.cardId !== undefined) attack(state, action.cardId, action.targetId);
      break;
    default:
      nextPhase(state);
      break;
  }
}
