// Online duel session over the room relay (room-relay.ts): the handshake that
// shares the seed and both decks, the ordered action exchange with one owner
// per input window, and the state-hash guard that stops the session at the
// first divergence. Both peers run the same duel engine (duel.ts) and only
// inputs travel, so the duel is deterministic on each side.
//
// Wire format (JSON text frames, version 1):
//   host -> guest  {"t":"hello","v":1,"game":0,"deck":{...},"seed":123,"first":"host"}
//   guest -> host  {"t":"hello","v":1,"game":1,"deck":{...}}
//   either         {"t":"action","n":1,"a":{...}}    one action per input window
//   either         {"t":"hash","n":0,"h":"16 hex"}   state digest after every action
//
// The host owns the seed and the opening player (janken decides it in the
// lobby), like the LAN mode of the Godot port where the host sends the seed.
// The relay is ordered and reliable, so the handshake needs no extra round
// trips: the guest starts when the host hello arrives, the host starts when the
// guest hello arrives, and actions that follow a hello are processed in order.
//
// The lobby UI is a separate layer: this module only coordinates the duel.

import { Game } from './catalog.js';
import {
  ActionError,
  activateContinuousTrap,
  activateHandSpell,
  activateMonsterEffect,
  activateResponse,
  activateSelfTrigger,
  activateSetTrap,
  attack,
  changeBattlePosition,
  chooseFlipTarget,
  duelResult,
  endTurn,
  enterBattle,
  enterMain2,
  fusionSummon,
  newDuelFromDecks,
  nextPhase,
  normalSummon,
  resolveTriggerWindow,
  resumePendingActivation,
  setMonster,
  setSpellTrap,
  surrender,
} from './duel.js';
import type {
  CardInstance,
  DuelRng,
  DuelState,
  DuelWindow,
  FusionMaterialRef,
  Player,
} from './duel.js';

/** Version of the session wire format; both peers must send the same one. */
export const SESSION_VERSION = 1;

/** Sanity cap for the deck arrays carried by the handshake. */
export const MAX_DECK_ENTRIES = 200;

/** Highest seed: the original draws `randi() & 0x7fffffff`. */
export const MAX_SEED = 0x7fffffff;

/** How many of our own digests are kept for a late peer hash (messages are ordered, so a few suffice). */
const HASH_HISTORY = 16;

/** Seats in the relay: the host opened the room, the guest joined it. */
export type SessionSeat = 'host' | 'guest';

export function otherSeat(seat: SessionSeat): SessionSeat {
  return seat === 'host' ? 'guest' : 'host';
}

/** A deck as the engine takes it: card ids of the main deck and of the fusion deck. */
export interface DeckList {
  main: number[];
  fusion: number[];
}

/**
 * Everything both peers need to build the same duel. `first` is a seat, not a
 * Game, because the opening player is decided before the characters matter.
 */
export interface DuelStartConfig {
  hostGame: Game;
  guestGame: Game;
  hostDeck: DeckList;
  guestDeck: DeckList;
  seed: number;
  first: SessionSeat;
}

// ---------------------------------------------------------------- input owner

/**
 * Who must act now. While a response window is open its owner answers it (the
 * engine blocks every other action with WindowOpen); otherwise the turn player
 * does. Null when the duel is over, so no more inputs are accepted.
 */
export function inputOwner(state: DuelState): Game | null {
  if (duelResult(state) !== 'ongoing') return null;
  const window = state.window;
  if (window) return window.owner;
  return state.turnPlayer;
}

// -------------------------------------------------------------------- actions

/**
 * One player input, as it travels over the relay. It mirrors the engine's
 * public action surface (the same calls the duel UI makes); fields the engine
 * does not need for a kind stay absent.
 */
export type DuelAction =
  | { kind: 'summon'; cardId: number; position?: 'attack' | 'defense'; tributeZones?: number[] }
  | { kind: 'setMonster'; cardId: number; tributeZones?: number[] }
  | { kind: 'setST'; cardId: number }
  | { kind: 'activate'; cardId: number; choice?: number; option?: number }
  | { kind: 'effect'; cardId: number; choice?: number }
  | { kind: 'changePos'; cardId: number; choice?: number }
  | { kind: 'flipTarget'; choice: number }
  | { kind: 'attack'; cardId: number; targetId?: number }
  | { kind: 'fusion'; resultId: number; materials: FusionMaterialRef[] }
  | { kind: 'activateSet'; cardId: number; choice?: number }
  | { kind: 'activateContinuous'; cardId: number }
  | { kind: 'selfTrigger'; choice?: number }
  | { kind: 'response'; counterZone: number; discardIndex?: number }
  | { kind: 'resumeActivation' }
  | { kind: 'resolveWindow' }
  | { kind: 'nextPhase' }
  | { kind: 'enterBattle' }
  | { kind: 'enterMain2' }
  | { kind: 'endTurn' }
  | { kind: 'surrender' };

/** Applies one action to [state] on behalf of [actor]; false when the engine rejects it. */
export function applyDuelAction(state: DuelState, actor: Game, action: DuelAction): boolean {
  switch (action.kind) {
    case 'summon':
      return normalSummon(state, actor, action.cardId, action.position ?? 'attack', action.tributeZones ?? []);
    case 'setMonster':
      return setMonster(state, actor, action.cardId, action.tributeZones ?? []);
    case 'setST':
      return setSpellTrap(state, actor, action.cardId);
    case 'activate':
      return activateHandSpell(state, actor, action.cardId, action.choice ?? 0, action.option ?? 0);
    case 'effect':
      return activateMonsterEffect(state, actor, action.cardId, action.choice ?? 0);
    case 'changePos':
      return changeBattlePosition(state, actor, action.cardId, action.choice ?? 0);
    case 'flipTarget':
      // The flip window already belongs to the owner of the flipped card.
      return chooseFlipTarget(state, action.choice);
    case 'attack':
      return attack(state, action.cardId, action.targetId);
    case 'fusion':
      return fusionSummon(state, actor, action.resultId, action.materials);
    case 'activateSet':
      return activateSetTrap(state, actor, action.cardId, action.choice ?? 0);
    case 'activateContinuous':
      return activateContinuousTrap(state, actor, action.cardId);
    case 'selfTrigger':
      return activateSelfTrigger(state, actor, action.choice ?? 0);
    case 'response':
      return activateResponse(state, actor, action.counterZone, action.discardIndex ?? -1) === ActionError.None;
    case 'resumeActivation':
      // The engine resumes the activation saved by the response window; it
      // expects the response prompt to be closed first.
      return resumePendingActivation(state) === ActionError.None;
    case 'resolveWindow':
      return resolveTriggerWindow(state);
    case 'nextPhase':
      return nextPhase(state);
    case 'enterBattle':
      return enterBattle(state);
    case 'enterMain2':
      return enterMain2(state);
    case 'endTurn':
      return endTurn(state);
    case 'surrender':
      if (duelResult(state) !== 'ongoing') return false;
      surrender(state, actor);
      return true;
  }
}

// ------------------------------------------------------------------- digest

/**
 * Deterministic digest of the authoritative duel state, exchanged after every
 * action. It covers what a checkpoint would restore (players, board, windows,
 * pending choices and the RNG position) and leaves out presentation journals
 * (log, fx events, notices), so two peers that took the same path agree and a
 * real divergence changes the digest.
 */
export function duelStateDigest(state: DuelState): string {
  return fnv1a64(canonicalDuelState(state));
}

function canonicalDuelState(state: DuelState): string {
  const parts: string[] = [];
  // Players are sorted by Game so the digest does not depend on the insertion
  // order of the Map (both peers build it the same way, but a checkpoint may not).
  const games = [...state.players.keys()].sort((a, b) => a - b);
  // Card references (equips, locks, circles) are object graphs; resolve each
  // card to its board position first so the projection stays acyclic.
  const where = new Map<CardInstance, string>();
  for (const game of games) {
    const player = state.players.get(game)!;
    player.hand.forEach((card, index) => where.set(card, `${game}:hand:${index}`));
    player.field.forEach((card, index) => where.set(card, `${game}:field:${index}`));
    player.st.forEach((card, index) => where.set(card, `${game}:st:${index}`));
    if (player.fieldZone) where.set(player.fieldZone, `${game}:fieldZone`);
  }
  parts.push(
    `turn:${state.turnPlayer}`, `phase:${state.phase}`, `step:${state.step}`,
    `opening:${flag(state.openingTurn)}`, `fieldPlayer:${state.activeFieldPlayer ?? '-'}`,
    `deckOut:${state.deckOut ?? '-'}`, `winner:${state.winner ?? '-'}`,
    `surrendered:${state.surrendered ?? '-'}`,
  );
  for (const game of games) parts.push(canonicalPlayer(game, state.players.get(game)!, where));
  parts.push(canonicalWindow('window', state.window));
  const stack = state.windowStack ?? [];
  parts.push(`stack:${stack.length}`);
  stack.forEach((window, index) => parts.push(canonicalWindow(`stack${index}`, window)));
  parts.push(
    `locks:${numberRecord(state.attackLocks)}`,
    `lockPending:${flagRecord(state.attackLockPending)}`,
    `shield:${flagRecord(state.battleShield)}`,
    `attacks:${numberRecord(state.attacksThisTurn)}`,
    `battleDead:${games.map((game) => `${game}=${(state.battleDead[game] ?? []).join('.')}`).join(';')}`,
    `skip:${flagRecord(state.skipNextTurn)}`,
    `forced:${(state.forcedCoins ?? []).join('.')}`,
  );
  parts.push(`self:${state.selfTriggers.map((trigger) => `${trigger.player}:${trigger.cardId}`).join('.')}`);
  parts.push(
    `held:${state.held
      .map((held) => `${ref(held.source, where)}:${held.owner}:${held.card.id}:${held.relinquishedStyle === false ? 0 : 1}`)
      .join('.')}`,
  );
  parts.push(
    `pendingSpell:${state.pendingSpell ? `${state.pendingSpell.player}:${state.pendingSpell.cardId}:${state.pendingSpell.choice}` : '-'}`,
    `pendingTrap:${state.pendingTrap ? `${state.pendingTrap.player}:${state.pendingTrap.cardId}:${state.pendingTrap.choice}` : '-'}`,
    `attackCancelled:${flag(state.pendingAttackCancelled)}`,
    `pendingFlip:${state.pendingFlip
      ? `${state.pendingFlip.attackerPlayer}:${state.pendingFlip.attackerId}:${state.pendingFlip.targetId}:${state.pendingFlip.attackerAtk}`
      : '-'}`,
  );
  const response = state.responsePending;
  parts.push(
    `responsePending:${response
      ? [
          flag(response.active), response.source, response.activator, response.handIndex, response.choice,
          response.zone, response.pendingId, flag(response.pendingIsSpell), flag(response.hasSavedWindow),
          response.savedWindow ? canonicalWindow('saved', response.savedWindow) : '-',
        ].join(':')
      : '-'}`,
    `responseSkip:${flag(state.responseSkipOpen)}`,
  );
  // The RNG position is part of the state: same actions must leave it at the
  // same point, and a checkpoint resumes from it.
  const rng = state.rng as DuelRng | undefined;
  parts.push(`rng:${rng && typeof rng.state === 'number' ? rng.state : '-'}`);
  return parts.join('\n');
}

function canonicalPlayer(game: Game, player: Player, where: Map<CardInstance, string>): string {
  return [
    `P${game}`,
    `lp:${player.lp}`,
    `deck:${player.deck.join('.')}`,
    `grave:${player.grave.join('.')}`,
    `fusion:${player.fusionDeck.join('.')}`,
    `hand:${player.hand.map((card) => canonicalCard(card, where)).join(';')}`,
    `field:${player.field.map((card) => canonicalCard(card, where)).join(';')}`,
    `st:${player.st.map((card) => canonicalCard(card, where)).join(';')}`,
    `fieldZone:${player.fieldZone ? canonicalCard(player.fieldZone, where) : '-'}`,
    `summoned:${flag(player.normalSummonedThisTurn)}`,
  ].join('|');
}

function canonicalCard(card: CardInstance, where: Map<CardInstance, string>): string {
  return [
    card.id, card.owner, card.zone, card.position, flag(card.faceUp), flag(card.summoningSick),
    flag(card.attacked), card.tempAtk, card.atkPenalty, card.tempDef, flag(card.setThisTurn),
    flag(card.positionChanged), flag(card.effectUsed), card.originalOwner, flag(card.specialSummoned),
    flag(card.summonedThisTurn), flag(card.flipSummonedThisTurn), card.equipAtk, card.equipDef,
    flag(card.attackLocked), flag(card.shadowLocked), flag(card.circleLocked), card.terrainAtk,
    card.terrainDef, card.slayerDebuff, card.standbyCount, card.raceOverride, card.attrOverride,
    card.attrChoice, card.statChoice, card.equipParam,
    ref(card.lockTarget, where), ref(card.circleBound, where), ref(card.shadowBound, where), ref(card.boundHost, where),
  ]
    .map((value) => (value === undefined ? '-' : String(value)))
    .join(',');
}

function canonicalWindow(tag: string, window: DuelWindow | undefined): string {
  if (!window) return `${tag}:-`;
  return [
    `${tag}:${window.kind}`, window.player, window.cardId, window.owner, window.targetId ?? '-',
    flag(window.tactical), flag(window.open),
  ].join(':');
}

/** Board position of a referenced card; '-' absent, 'none' an explicit null, 'off' not on the board. */
function ref(card: CardInstance | null | undefined, where: Map<CardInstance, string>): string {
  if (card === undefined) return '-';
  if (card === null) return 'none';
  return where.get(card) ?? 'off';
}

function flag(value: boolean | undefined): string {
  return value === undefined ? '-' : value ? '1' : '0';
}

function numberRecord(record: Record<number, number>): string {
  return Object.keys(record)
    .map(Number)
    .sort((a, b) => a - b)
    .map((key) => `${key}=${record[key]}`)
    .join('.');
}

function flagRecord(record: Record<number, boolean>): string {
  return Object.keys(record)
    .map(Number)
    .sort((a, b) => a - b)
    .map((key) => `${key}=${flag(record[key])}`)
    .join('.');
}

const FNV_OFFSET = 0xcbf29ce484222325n;
const FNV_PRIME = 0x100000001b3n;
const MASK_64 = 0xffffffffffffffffn;

/** FNV-1a, 64 bits, over the UTF-16 code units: short, stable and dependency-free. */
function fnv1a64(text: string): string {
  let hash = FNV_OFFSET;
  for (let index = 0; index < text.length; index++) {
    hash ^= BigInt(text.charCodeAt(index));
    hash = (hash * FNV_PRIME) & MASK_64;
  }
  return hash.toString(16).padStart(16, '0');
}

// ------------------------------------------------------------ duel binding

/**
 * Builds the shared duel from the handshake: both seats, both decks, the
 * opening player and the seed are explicit, so the host and the guest get the
 * same state without reading any local saved deck.
 */
export function duelFromHandshake(config: DuelStartConfig): DuelState {
  const firstGame = config.first === 'host' ? config.hostGame : config.guestGame;
  return newDuelFromDecks(
    [
      { game: config.hostGame, deck: config.hostDeck },
      { game: config.guestGame, deck: config.guestDeck },
    ],
    firstGame,
    config.seed,
  );
}

// ------------------------------------------------------------------ messages

type HelloMessage = { t: 'hello'; v: number; game: Game; deck: DeckList; seed?: number; first?: SessionSeat };
type ActionMessage = { t: 'action'; n: number; a: DuelAction };
type HashMessage = { t: 'hash'; n: number; h: string };

export type SessionMessage = HelloMessage | ActionMessage | HashMessage;

/** Validates one relay text frame into a session message, or null. */
export function parseSessionMessage(text: string): SessionMessage | null {
  let value: unknown;
  try {
    value = JSON.parse(text);
  } catch {
    return null;
  }
  if (!value || typeof value !== 'object' || Array.isArray(value)) return null;
  const record = value as Record<string, unknown>;
  if (record.t === 'hello') {
    const v = asInt(record.v, 0, 0xffff);
    const game = asGame(record.game);
    const deck = parseDeck(record.deck);
    const seed = record.seed === undefined ? undefined : asInt(record.seed, 0, MAX_SEED);
    const first = record.first === undefined ? undefined : asSeat(record.first);
    if (v === null || game === null || deck === null || seed === null || first === null) return null;
    return { t: 'hello', v, game, deck, ...(seed !== undefined ? { seed } : {}), ...(first !== undefined ? { first } : {}) };
  }
  if (record.t === 'action') {
    const n = asInt(record.n, 1, Number.MAX_SAFE_INTEGER);
    const a = parseDuelAction(record.a);
    if (n === null || a === null) return null;
    return { t: 'action', n, a };
  }
  if (record.t === 'hash') {
    const n = asInt(record.n, 0, Number.MAX_SAFE_INTEGER);
    const h = typeof record.h === 'string' && /^[0-9a-f]{16}$/.test(record.h) ? record.h : null;
    if (n === null || h === null) return null;
    return { t: 'hash', n, h };
  }
  return null;
}

/** Validates one action payload (the field set of each kind). */
export function parseDuelAction(value: unknown): DuelAction | null {
  if (!value || typeof value !== 'object' || Array.isArray(value)) return null;
  const record = value as Record<string, unknown>;
  switch (record.kind) {
    case 'summon': {
      const cardId = asInt(record.cardId, 0, MAX_CARD_ID);
      const tributeZones = optZones(record.tributeZones);
      const position = record.position;
      if (cardId === null || tributeZones === null) return null;
      if (position !== undefined && position !== 'attack' && position !== 'defense') return null;
      return { kind: 'summon', cardId, ...(position !== undefined ? { position } : {}), ...(tributeZones !== undefined ? { tributeZones } : {}) };
    }
    case 'setMonster': {
      const cardId = asInt(record.cardId, 0, MAX_CARD_ID);
      const tributeZones = optZones(record.tributeZones);
      if (cardId === null || tributeZones === null) return null;
      return { kind: 'setMonster', cardId, ...(tributeZones !== undefined ? { tributeZones } : {}) };
    }
    case 'setST':
    case 'selfTrigger':
    case 'nextPhase':
    case 'enterBattle':
    case 'enterMain2':
    case 'endTurn':
    case 'surrender':
    case 'resumeActivation':
    case 'resolveWindow': {
      const choice = optInt(record.choice, 0, MAX_CHOICE);
      if (choice === null) return null;
      if (record.kind === 'setST') {
        const cardId = asInt(record.cardId, 0, MAX_CARD_ID);
        if (cardId === null) return null;
        return { kind: 'setST', cardId };
      }
      if (record.kind === 'selfTrigger') return { kind: 'selfTrigger', ...(choice !== undefined ? { choice } : {}) };
      return { kind: record.kind };
    }
    case 'activate':
    case 'effect':
    case 'changePos':
    case 'activateSet':
    case 'activateContinuous': {
      const cardId = asInt(record.cardId, 0, MAX_CARD_ID);
      const choice = optInt(record.choice, 0, MAX_CHOICE);
      // Only the 1448/962 activation reads an option (rewritten attribute / ATK-DEF).
      const option = record.kind === 'activate' ? optInt(record.option, 0, MAX_CHOICE) : undefined;
      if (cardId === null || choice === null || option === null) return null;
      const base = { cardId, ...(choice !== undefined ? { choice } : {}) };
      if (record.kind === 'activate') return { kind: 'activate', ...base, ...(option !== undefined ? { option } : {}) };
      if (record.kind === 'effect') return { kind: 'effect', ...base };
      if (record.kind === 'changePos') return { kind: 'changePos', ...base };
      if (record.kind === 'activateContinuous') return { kind: 'activateContinuous', cardId };
      return { kind: 'activateSet', ...base };
    }
    case 'flipTarget': {
      const choice = asInt(record.choice, 0, MAX_CHOICE);
      return choice === null ? null : { kind: 'flipTarget', choice };
    }
    case 'response': {
      const counterZone = asInt(record.counterZone, 0, MAX_ZONE);
      const discardIndex = optInt(record.discardIndex, -1, MAX_ZONE);
      if (counterZone === null || discardIndex === null) return null;
      return { kind: 'response', counterZone, ...(discardIndex !== undefined ? { discardIndex } : {}) };
    }
    case 'attack': {
      const cardId = asInt(record.cardId, 0, MAX_CARD_ID);
      const targetId = record.targetId === undefined ? undefined : asInt(record.targetId, 0, MAX_CARD_ID);
      if (cardId === null || targetId === null) return null;
      return { kind: 'attack', cardId, ...(targetId !== undefined ? { targetId } : {}) };
    }
    case 'fusion': {
      const resultId = asInt(record.resultId, 0, MAX_CARD_ID);
      const materials = parseMaterials(record.materials);
      if (resultId === null || materials === null) return null;
      return { kind: 'fusion', resultId, materials };
    }
    default:
      return null;
  }
}

const MAX_CARD_ID = 0xffffff;
const MAX_CHOICE = 0x7fffffff;
const MAX_ZONE = 99;

function asInt(value: unknown, min = 0, max = MAX_CHOICE): number | null {
  return typeof value === 'number' && Number.isInteger(value) && value >= min && value <= max ? value : null;
}

/** undefined when absent, null when present but invalid. */
function optInt(value: unknown, min = 0, max = MAX_CHOICE): number | undefined | null {
  return value === undefined ? undefined : asInt(value, min, max);
}

function optZones(value: unknown): number[] | undefined | null {
  if (value === undefined) return undefined;
  if (!Array.isArray(value) || value.length > 5) return null;
  const zones: number[] = [];
  for (const entry of value) {
    const zone = asInt(entry, 0, MAX_ZONE);
    if (zone === null) return null;
    zones.push(zone);
  }
  return zones;
}

function parseMaterials(value: unknown): FusionMaterialRef[] | null {
  if (!Array.isArray(value) || value.length > 20) return null;
  const materials: FusionMaterialRef[] = [];
  for (const entry of value) {
    if (!entry || typeof entry !== 'object' || Array.isArray(entry)) return null;
    const record = entry as Record<string, unknown>;
    const index = asInt(record.index, 0, MAX_ZONE);
    if (typeof record.fromField !== 'boolean' || index === null) return null;
    materials.push({ fromField: record.fromField, index });
  }
  return materials;
}

function parseDeck(value: unknown): DeckList | null {
  if (!value || typeof value !== 'object' || Array.isArray(value)) return null;
  const record = value as Record<string, unknown>;
  const main = idList(record.main);
  const fusion = idList(record.fusion);
  return main && fusion ? { main, fusion } : null;
}

function idList(value: unknown): number[] | null {
  if (!Array.isArray(value) || value.length > MAX_DECK_ENTRIES) return null;
  const ids: number[] = [];
  for (const entry of value) {
    const id = asInt(entry, 0, MAX_CARD_ID);
    if (id === null) return null;
    ids.push(id);
  }
  return ids;
}

function asGame(value: unknown): Game | null {
  return value === Game.Yugi || value === Game.Kaiba || value === Game.Joey ? value : null;
}

function asSeat(value: unknown): SessionSeat | null {
  return value === 'host' || value === 'guest' ? value : null;
}

// ------------------------------------------------------------------- session

/** The part of the room relay the session uses; RoomRelay satisfies it. */
export interface RelayLike {
  send(text: string): boolean;
  readonly peer: string | null;
}

export interface SessionStartInfo {
  config: DuelStartConfig;
  state: DuelState;
}

export interface SessionActionInfo {
  seq: number;
  seat: SessionSeat;
  action: DuelAction;
  state: DuelState;
}

export interface SessionDesyncInfo {
  seq: number;
  local: string;
  remote: string;
}

export interface OnlineSessionHandlers {
  onStart?: (info: SessionStartInfo) => void;
  onAction?: (info: SessionActionInfo) => void;
  onDesync?: (info: SessionDesyncInfo) => void;
  onError?: (message: string) => void;
  onEnd?: (result: Game | 'draw') => void;
}

export interface OnlineSessionOptions {
  relay: RelayLike;
  seat: SessionSeat;
  game: Game;
  deck: DeckList;
  /** Host only: opening player (janken decides it in the lobby). Defaults to the host. */
  first?: SessionSeat;
  /** Host only: shared duel seed. Defaults to a random 31-bit value. */
  seed?: number;
  /** Host only: source for the default seed; tests pass a fixed value. */
  random?: () => number;
  /** Builds the shared duel from the handshake. Defaults to duelFromHandshake. */
  createDuel?: (config: DuelStartConfig) => DuelState;
  handlers?: OnlineSessionHandlers;
}

/**
 * One online duel over one room connection. The app wires the relay events:
 * `session.receive` from RoomRelay.onMessage, `session.peerJoined` from
 * onRoom/onPeer, and `session.close` when the relay closes.
 */
export class OnlineSession {
  private readonly relay: RelayLike;
  private readonly seat: SessionSeat;
  private readonly localGame: Game;
  private readonly localDeck: DeckList;
  private readonly first: SessionSeat;
  private readonly seed: number;
  private readonly createDuel: (config: DuelStartConfig) => DuelState;
  private readonly handlers: OnlineSessionHandlers;

  private remoteHello: HelloMessage | null = null;
  private helloAccepted = false;
  private duel: DuelState | null = null;
  private config: DuelStartConfig | null = null;
  private seq = 0;
  private readonly ownHashes = new Map<number, string>();
  private stopped = false;
  private ended = false;
  private closed = false;

  constructor(options: OnlineSessionOptions) {
    if (options.seat === 'host' && options.seed !== undefined && (options.seed < 0 || options.seed > MAX_SEED)) {
      throw new RangeError(`the duel seed must be between 0 and ${MAX_SEED}`);
    }
    this.relay = options.relay;
    this.seat = options.seat;
    this.localGame = options.game;
    // Copy the deck so a later mutation by the caller cannot change the handshake.
    this.localDeck = { main: [...options.deck.main], fusion: [...options.deck.fusion] };
    this.first = options.first ?? 'host';
    this.seed = this.seat === 'host' ? options.seed ?? Math.floor((options.random ?? Math.random)() * MAX_SEED) : -1;
    this.createDuel = options.createDuel ?? duelFromHandshake;
    this.handlers = options.handlers ?? {};
    // The guest usually knows its peer already (the room message carries the
    // host name); the host waits for onPeer and calls peerJoined again.
    this.peerJoined();
  }

  get localSeat(): SessionSeat { return this.seat; }
  get localDuelist(): Game { return this.localGame; }
  get state(): DuelState | null { return this.duel; }
  get startConfig(): DuelStartConfig | null { return this.config; }
  get started(): boolean { return this.duel !== null; }
  get finished(): boolean { return this.ended; }
  get failed(): boolean { return this.stopped; }
  get sequence(): number { return this.seq; }

  /** Who must act now, or null when the duel is over or not started. */
  owner(): Game | null {
    return this.duel ? inputOwner(this.duel) : null;
  }

  ownsWindow(): boolean {
    return this.duel !== null && inputOwner(this.duel) === this.localGame;
  }

  /** The peer's duelist once its hello arrived. */
  remoteDuelist(): Game | null {
    if (this.config) return this.seat === 'host' ? this.config.guestGame : this.config.hostGame;
    return this.remoteHello?.game ?? null;
  }

  /** Called by the app when the relay reports the peer (onRoom for the guest, onPeer for the host). */
  peerJoined(): void {
    if (this.closed || this.stopped) return;
    if (this.relay.peer === null) return;
    this.sendHello();
  }

  /** Feeds one peer payload (RoomRelay.onMessage). */
  receive(text: string): void {
    if (this.closed || this.stopped) return;
    const message = parseSessionMessage(text);
    if (!message) {
      this.fail('the peer sent a malformed session message');
      return;
    }
    if (message.t === 'hello') {
      this.receiveHello(message);
      return;
    }
    if (!this.duel) {
      this.fail(`the peer sent a ${message.t} before the duel started`);
      return;
    }
    if (message.t === 'action') this.receiveAction(message);
    else this.receiveHash(message);
  }

  /**
   * Plays one local input. It is accepted only when the local duelist owns the
   * current input window, and only after the engine accepts it; the action is
   * then broadcast so the peer applies exactly the same call.
   */
  submit(action: DuelAction): boolean {
    const duel = this.duel;
    if (!duel || this.closed || this.stopped || this.ended) return false;
    if (inputOwner(duel) !== this.localGame) return false;
    if (!applyDuelAction(duel, this.localGame, action)) return false;
    this.seq += 1;
    const sent = this.relay.send(JSON.stringify({ t: 'action', n: this.seq, a: action } satisfies ActionMessage));
    this.sendHash();
    this.handlers.onAction?.({ seq: this.seq, seat: this.seat, action, state: duel });
    this.checkEnded();
    if (!sent) {
      this.fail('the relay is not open');
      return false;
    }
    return true;
  }

  /** Stops the session locally; the app also closes the room relay. */
  close(): void {
    this.closed = true;
  }

  private sendHello(): void {
    if (this.helloAccepted || this.closed || this.stopped) return;
    const hello: HelloMessage = this.seat === 'host'
      ? { t: 'hello', v: SESSION_VERSION, game: this.localGame, deck: this.localDeck, seed: this.seed, first: this.first }
      : { t: 'hello', v: SESSION_VERSION, game: this.localGame, deck: this.localDeck };
    if (!this.relay.send(JSON.stringify(hello))) return;
    this.helloAccepted = true;
    this.maybeStart();
  }

  private receiveHello(message: HelloMessage): void {
    if (this.remoteHello) {
      this.fail('the peer sent a second hello');
      return;
    }
    if (message.v !== SESSION_VERSION) {
      this.fail(`the peer speaks session version ${message.v}; this build speaks ${SESSION_VERSION}`);
      return;
    }
    this.remoteHello = message;
    this.maybeStart();
  }

  private maybeStart(): void {
    if (this.duel || !this.helloAccepted || !this.remoteHello || this.closed || this.stopped) return;
    const remote = this.remoteHello;
    let config: DuelStartConfig;
    if (this.seat === 'host') {
      config = {
        hostGame: this.localGame,
        guestGame: remote.game,
        hostDeck: this.localDeck,
        guestDeck: remote.deck,
        seed: this.seed,
        first: this.first,
      };
    } else {
      if (remote.seed === undefined || remote.first === undefined) {
        this.fail('the host hello is missing the seed or the opening player');
        return;
      }
      config = {
        hostGame: remote.game,
        guestGame: this.localGame,
        hostDeck: remote.deck,
        guestDeck: this.localDeck,
        seed: remote.seed,
        first: remote.first,
      };
    }
    if (config.hostGame === config.guestGame) {
      // The engine keys players by Game: two identical duelists would collapse
      // into one seat. The lobby must force different characters (or the
      // engine must be re-keyed by seat).
      this.fail('both players picked the same duelist; the engine needs two different ones');
      return;
    }
    let duel: DuelState;
    try {
      duel = this.createDuel(config);
    } catch (error) {
      this.fail(error instanceof Error ? error.message : `could not start the duel: ${String(error)}`);
      return;
    }
    this.duel = duel;
    this.config = config;
    this.sendHash();
    this.handlers.onStart?.({ config, state: duel });
  }

  private receiveAction(message: ActionMessage): void {
    const duel = this.duel!;
    if (this.ended) {
      this.fail('the peer sent an action after the duel ended');
      return;
    }
    if (message.n !== this.seq + 1) {
      this.fail(`the peer sent action ${message.n}; expected ${this.seq + 1}`);
      return;
    }
    const remote = this.remoteDuelist();
    if (remote === null || inputOwner(duel) !== remote) {
      this.fail(`the peer acted outside its input window (action ${message.n})`);
      return;
    }
    if (!applyDuelAction(duel, remote, message.a)) {
      this.fail(`the peer action ${message.n} was rejected by the local engine`);
      return;
    }
    this.seq = message.n;
    this.sendHash();
    this.handlers.onAction?.({ seq: this.seq, seat: otherSeat(this.seat), action: message.a, state: duel });
    this.checkEnded();
  }

  private receiveHash(message: HashMessage): void {
    const own = this.ownHashes.get(message.n);
    if (own === undefined) return; // already compared, pruned, or stale
    this.ownHashes.delete(message.n);
    if (own !== message.h) {
      this.stopped = true;
      this.handlers.onDesync?.({ seq: message.n, local: own, remote: message.h });
    }
  }

  private sendHash(): void {
    const duel = this.duel;
    if (!duel) return;
    const digest = duelStateDigest(duel);
    this.ownHashes.set(this.seq, digest);
    while (this.ownHashes.size > HASH_HISTORY) {
      this.ownHashes.delete(Math.min(...this.ownHashes.keys()));
    }
    this.relay.send(JSON.stringify({ t: 'hash', n: this.seq, h: digest } satisfies HashMessage));
  }

  private checkEnded(): void {
    const duel = this.duel;
    if (!duel || this.ended) return;
    const result = duelResult(duel);
    if (result === 'ongoing') return;
    this.ended = true;
    this.handlers.onEnd?.(result);
  }

  private fail(message: string): void {
    if (this.stopped || this.closed) return;
    this.stopped = true;
    this.handlers.onError?.(message);
  }
}
