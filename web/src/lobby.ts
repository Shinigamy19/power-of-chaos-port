// Online lobby over the room relay: room listing, host/join, name and
// duelist pick, janken for the opening player, and the handoff to the duel
// session (online-session.ts). Pure coordination, no canvas: the UI draws the
// phase and forwards clicks and keys here.
//
// Lobby frames share the room with the session frames, so they are namespaced:
//   either -> either  {"t":"lobby","k":"janken","hand":"ROCK"}
//   either -> either  {"t":"lobby","k":"rematch"}            asks for another duel
//   either -> either  {"t":"lobby","k":"rematch","accept":true|false}
// Everything else is a session frame and is buffered until the session exists
// (the peer may finish the janken first and send its hello before ours).

import { Game } from './catalog.js';
import { getDeck } from './content.js';
import { browserStorage, type StorageLike } from './deck.js';
import { HAND_CYCLE, rpsWinner, type Hand } from './rps.js';
import { listRooms, relayRoomUrl, RoomRelay, type RoomInfo, type RoomRelayHandlers } from './room-relay.js';
import {
  OnlineSession,
  duelFromHandshake,
  otherSeat,
  type DeckList,
  type DuelStartConfig,
  type OnlineSessionOptions,
  type SessionSeat,
} from './online-session.js';
import type { DuelState } from './duel.js';

/** Relay game id of the web lobby: rooms are filtered by it, not by duelist. */
export const LOBBY_GAME = 'poc';
/** Name length accepted by the original LAN screen. */
export const MAX_NAME = 20;
/** Storage keys of the player name and relay address (kept between sessions). */
export const NAME_KEY = 'poc.lan.name';
export const RELAY_KEY = 'poc.lan.relay';
/** Session frames kept while the session does not exist yet (handshake only). */
const PENDING_LIMIT = 32;

/** What the lobby needs from a room connection; RoomRelay satisfies it. */
export interface LobbyRelay {
  send(text: string): boolean;
  close(): void;
  readonly peer: string | null;
  readonly code: string | null;
}

export type LobbyPhase = 'connect' | 'browsing' | 'waiting' | 'janken' | 'duel' | 'ended';

export interface JankenReveal {
  own: Hand;
  peer: Hand;
  result: 'tie' | 'win' | 'lose';
}

export interface LobbyDuelInfo {
  state: DuelState;
  /** The local duelist. */
  game: Game;
  config: DuelStartConfig;
}

export interface LobbyHandlers {
  /** The session started: the UI can switch to the duel board. */
  onDuel?: (info: LobbyDuelInfo) => void;
  /** The room or the session stopped (peer left, desync, engine error). */
  onStopped?: (message: string) => void;
}

export interface LobbyOptions {
  relayBase: string;
  name?: string;
  game?: Game;
  gameId?: string;
  random?: () => number;
  createRelay?: (url: string, handlers: RoomRelayHandlers) => LobbyRelay;
  listRooms?: (base: string, game: string) => Promise<RoomInfo[]>;
  createSession?: (options: OnlineSessionOptions) => OnlineSession;
  deckOf?: (game: Game) => DeckList;
  /** Where the player name and relay address are kept; defaults to localStorage. */
  storage?: StorageLike | null;
  handlers?: LobbyHandlers;
}

interface LobbyFrame {
  kind: 'janken' | 'rematch';
  /** janken: the sent hand, null when the payload is unknown. */
  hand: Hand | null;
  /** rematch: null for a request, true/false for the answer. */
  accept: boolean | null;
}

function parseLobbyFrame(text: string): LobbyFrame | null {
  let value: unknown;
  try {
    value = JSON.parse(text);
  } catch {
    return null;
  }
  if (!value || typeof value !== 'object' || Array.isArray(value)) return null;
  const record = value as Record<string, unknown>;
  if (record.t !== 'lobby') return null;
  if (record.k === 'janken') {
    const known = HAND_CYCLE.includes(record.hand as Hand) ? (record.hand as Hand) : null;
    return { kind: 'janken', hand: known, accept: null };
  }
  if (record.k === 'rematch') {
    const accept = record.accept;
    if (accept !== undefined && typeof accept !== 'boolean') return null;
    return { kind: 'rematch', hand: null, accept: accept ?? null };
  }
  return null;
}

/** One LAN lobby: connection, janken and the duel session that follows. */
export class OnlineLobby {
  phase: LobbyPhase = 'connect';
  name: string;
  relayBase: string;
  /** The local duelist; its saved deck is the one sent in the handshake. */
  game: Game;
  rooms: RoomInfo[] = [];
  roomCode: string | null = null;
  peerName: string | null = null;
  error: string | null = null;
  jankenOwn: Hand | null = null;
  jankenPeer: Hand | null = null;
  jankenRound = 1;
  lastJanken: JankenReveal | null = null;
  session: OnlineSession | null = null;
  /** The finished duel's result, once the session reports it. */
  result: Game | 'draw' | null = null;
  /** We asked for a rematch and wait for the peer's answer. */
  rematchRequested = false;
  /** The peer asked for a rematch. */
  rematchWanted = false;
  /** The peer declined our last rematch request. */
  rematchDeclined = false;

  private readonly gameId: string;
  private readonly random: () => number;
  private readonly createRelay: (url: string, handlers: RoomRelayHandlers) => LobbyRelay;
  private readonly listRooms: (base: string, game: string) => Promise<RoomInfo[]>;
  private readonly createSession: (options: OnlineSessionOptions) => OnlineSession;
  private readonly deckOf: (game: Game) => DeckList;
  private readonly storage: StorageLike | null;
  private readonly handlers: LobbyHandlers;
  private relay: LobbyRelay | null = null;
  private seat: SessionSeat = 'host';
  private pending: string[] = [];
  private generation = 0;
  private roomsRequest = 0;
  private cachedDeck: DeckList | null = null;

  constructor(options: LobbyOptions) {
    this.storage = options.storage === undefined ? browserStorage() : options.storage;
    // The last used name and relay win over the caller's defaults.
    const savedName = this.storage?.getItem(NAME_KEY) ?? null;
    const savedRelay = this.storage?.getItem(RELAY_KEY) ?? null;
    this.relayBase = (savedRelay ?? options.relayBase).replace(/\/+$/, '');
    this.name = (savedName ?? options.name ?? '').slice(0, MAX_NAME);
    this.game = options.game ?? Game.Yugi;
    this.gameId = options.gameId ?? LOBBY_GAME;
    this.random = options.random ?? Math.random;
    this.createRelay = options.createRelay ?? ((url, handlers) => new RoomRelay(url, handlers));
    this.listRooms = options.listRooms ?? ((base, game) => listRooms(base, game));
    this.createSession = options.createSession ?? ((sessionOptions) => new OnlineSession(sessionOptions));
    this.deckOf = options.deckOf ?? ((game) => {
      const deck = getDeck(game);
      return { main: deck.main, fusion: deck.fusion };
    });
    this.handlers = options.handlers ?? {};
  }

  /** The local relay seat: the host opened the room, the guest joined it. */
  get localSeat(): SessionSeat { return this.seat; }

  /** The deck the handshake would send now (cached: the render reads it every frame). */
  selectedDeck(): DeckList {
    if (!this.cachedDeck) this.cachedDeck = this.deckOf(this.game);
    return this.cachedDeck;
  }

  setName(name: string): void {
    this.name = name.slice(0, MAX_NAME);
    this.storage?.setItem(NAME_KEY, this.name);
  }

  setRelayBase(base: string): void {
    this.relayBase = base.trim();
    this.storage?.setItem(RELAY_KEY, this.relayBase);
  }

  /** Picks the duelist (and so the saved deck) while not connected. */
  pickGame(game: Game): void {
    if (this.phase !== 'connect' && this.phase !== 'browsing') return;
    this.game = game;
    this.cachedDeck = null;
  }

  /** Lists the rooms waiting for a guest; the phase becomes browsing. */
  async browse(): Promise<void> {
    if (this.phase !== 'connect' && this.phase !== 'browsing') return;
    this.phase = 'browsing';
    this.error = null;
    const request = ++this.roomsRequest;
    try {
      const rooms = await this.listRooms(this.relayBase, this.gameId);
      if (request !== this.roomsRequest) return; // a newer refresh won
      this.rooms = rooms;
    } catch (error) {
      if (request !== this.roomsRequest) return;
      this.rooms = [];
      this.error = error instanceof Error ? error.message : String(error);
    }
  }

  host(): void { this.connect('host'); }

  join(code: string): void {
    const clean = code.trim().toUpperCase();
    if (clean === '') {
      this.error = 'Writing a room code is required to join.';
      return;
    }
    this.connect('guest', clean);
  }

  /** Leaves the current step: browsing and connected states return to connect. */
  cancel(): void {
    if (this.phase === 'connect') return;
    if (this.phase === 'browsing' || this.phase === 'waiting' || this.phase === 'janken') {
      this.generation += 1;
      this.relay?.close();
      this.relay = null;
      this.phase = 'connect';
      this.roomCode = null;
      this.peerName = null;
      this.pending = [];
      this.jankenOwn = null;
      this.jankenPeer = null;
      this.lastJanken = null;
      this.jankenRound = 1;
      this.error = null;
    }
  }

  /** Drops the room and the session; the lobby can be discarded after this. */
  close(): void {
    this.generation += 1;
    this.relay?.close();
    this.relay = null;
    this.session?.close();
    this.session = null;
    this.phase = 'connect';
    this.rooms = [];
    this.roomCode = null;
    this.peerName = null;
    this.error = null;
    this.pending = [];
    this.jankenOwn = null;
    this.jankenPeer = null;
    this.lastJanken = null;
    this.jankenRound = 1;
    this.result = null;
    this.rematchRequested = false;
    this.rematchWanted = false;
    this.rematchDeclined = false;
  }

  /** Picks a hand for the current janken round and sends it. */
  pickHand(hand: Hand): void {
    if (this.phase !== 'janken' || this.jankenOwn !== null) return;
    this.jankenOwn = hand;
    this.relay?.send(JSON.stringify({ t: 'lobby', k: 'janken', hand }));
    if (this.jankenPeer !== null) this.resolveJanken();
  }

  /** Asks for another duel over the same room once the duel ended. */
  rematch(): boolean {
    if (this.phase !== 'duel' || this.result === null || this.rematchRequested) return false;
    if (!this.relay?.send(JSON.stringify({ t: 'lobby', k: 'rematch' }))) return false;
    this.rematchRequested = true;
    this.rematchDeclined = false;
    return true;
  }

  /** Accepts the peer's rematch: both peers go back to the janken. */
  acceptRematch(): boolean {
    if (!this.rematchWanted) return false;
    if (!this.relay?.send(JSON.stringify({ t: 'lobby', k: 'rematch', accept: true }))) return false;
    this.restartJanken();
    return true;
  }

  /** Declines the peer's rematch request. */
  declineRematch(): void {
    if (!this.rematchWanted) return;
    this.relay?.send(JSON.stringify({ t: 'lobby', k: 'rematch', accept: false }));
    this.rematchWanted = false;
  }

  /**
   * Returns to the connect step keeping the name and the relay address. A room
   * that dropped cannot be resumed (the relay deletes it), so reconnecting
   * means hosting or joining again.
   */
  reconnect(): void {
    if (this.phase !== 'ended') return;
    this.generation += 1;
    this.relay?.close();
    this.relay = null;
    this.session?.close();
    this.session = null;
    this.roomCode = null;
    this.peerName = null;
    this.error = null;
    this.pending = [];
    this.jankenOwn = null;
    this.jankenPeer = null;
    this.lastJanken = null;
    this.jankenRound = 1;
    this.rematchRequested = false;
    this.rematchWanted = false;
    this.rematchDeclined = false;
    this.result = null;
    this.phase = 'connect';
  }

  private connect(seat: SessionSeat, code?: string): void {
    if (this.phase !== 'connect' && this.phase !== 'browsing') return;
    this.seat = seat;
    this.error = null;
    this.roomCode = null;
    this.peerName = null;
    this.pending = [];
    this.phase = 'waiting';
    const generation = ++this.generation;
    const url = relayRoomUrl(this.relayBase, {
      role: seat,
      game: this.gameId,
      name: this.name,
      ...(code ? { code } : {}),
    });
    let relay: LobbyRelay;
    try {
      relay = this.createRelay(url, {
        onRoom: (room) => {
          if (generation !== this.generation) return;
          this.roomCode = room.code;
          if (room.peer !== null) this.peerName = room.peer;
          this.maybeJanken();
        },
        onPeer: (name) => {
          if (generation !== this.generation) return;
          this.peerName = name;
          this.maybeJanken();
        },
        onMessage: (text) => {
          if (generation !== this.generation) return;
          this.receive(text);
        },
        onBye: (reason) => {
          if (generation !== this.generation) return;
          this.stop(reason === 'peer-left' ? 'The rival left the room.' : `The room closed (${reason || 'no reason'}).`);
        },
        onClose: (close) => {
          if (generation !== this.generation) return;
          this.stop(close.message);
        },
        onError: (message) => {
          if (generation !== this.generation) return;
          this.stop(message);
        },
      });
    } catch (error) {
      this.stop(error instanceof Error ? error.message : String(error));
      return;
    }
    this.relay = relay;
  }

  /** Both peers are in the room: the janken decides who opens. */
  private maybeJanken(): void {
    if (this.phase !== 'waiting') return;
    if (this.relay?.peer === null) return;
    this.phase = 'janken';
    this.jankenOwn = null;
    this.jankenPeer = null;
    this.jankenRound = 1;
    this.lastJanken = null;
  }

  private receive(text: string): void {
    const frame = parseLobbyFrame(text);
    if (frame) {
      if (frame.kind === 'janken') {
        if (frame.hand !== null) this.receiveJanken(frame.hand);
      } else {
        this.receiveRematch(frame.accept);
      }
      return;
    }
    if (this.session) {
      this.session.receive(text);
      return;
    }
    if (this.pending.length < PENDING_LIMIT) this.pending.push(text);
  }

  private receiveJanken(hand: Hand): void {
    if (this.phase !== 'janken' || this.jankenPeer !== null) return;
    this.jankenPeer = hand;
    if (this.jankenOwn !== null) this.resolveJanken();
  }

  private receiveRematch(accept: boolean | null): void {
    if (accept === null) {
      // A request is only meaningful once the duel is over.
      if (this.phase === 'duel' && this.result !== null) this.rematchWanted = true;
      return;
    }
    if (accept) {
      if (this.rematchRequested) this.restartJanken();
      return;
    }
    if (this.rematchRequested) {
      this.rematchRequested = false;
      this.rematchDeclined = true;
    }
    this.rematchWanted = false;
  }

  /** A rematch was agreed: drop the finished session and run a new janken. */
  private restartJanken(): void {
    this.session?.close();
    this.session = null;
    // Old-session frames cannot follow the rematch control messages (the
    // relay keeps each direction ordered), so anything buffered is stale.
    this.pending = [];
    this.rematchRequested = false;
    this.rematchWanted = false;
    this.rematchDeclined = false;
    this.result = null;
    this.phase = 'janken';
    this.jankenOwn = null;
    this.jankenPeer = null;
    this.jankenRound = 1;
    this.lastJanken = null;
  }

  private resolveJanken(): void {
    const own = this.jankenOwn!;
    const peer = this.jankenPeer!;
    const verdict = rpsWinner(own, peer);
    const result = verdict === 'tie' ? 'tie' : verdict === 'player' ? 'win' : 'lose';
    this.lastJanken = { own, peer, result };
    if (result === 'tie') {
      // Both peers resolve on the same pair of hands, so both reset together.
      this.jankenOwn = null;
      this.jankenPeer = null;
      this.jankenRound += 1;
      return;
    }
    this.startSession(result === 'win' ? this.seat : otherSeat(this.seat));
  }

  private startSession(first: SessionSeat): void {
    const relay = this.relay;
    if (!relay) return;
    this.phase = 'duel';
    this.jankenOwn = null;
    this.jankenPeer = null;
    const session = this.createSession({
      relay,
      seat: this.seat,
      game: this.game,
      deck: this.selectedDeck(),
      first,
      random: this.random,
      createDuel: duelFromHandshake,
      handlers: {
        onStart: ({ config, state }) => this.handlers.onDuel?.({ state, game: this.game, config }),
        onDesync: (info) => this.stop(`Desync after action ${info.seq}: ${info.local} != ${info.remote}.`),
        onError: (message) => this.stop(message),
        onEnd: (outcome) => { this.result = outcome; },
      },
    });
    this.session = session;
    // Frames the peer sent while this side was still setting up.
    const pending = this.pending;
    this.pending = [];
    for (const text of pending) session.receive(text);
  }

  private stop(message: string): void {
    if (this.phase === 'ended') return;
    this.error = message;
    this.phase = 'ended';
    this.session?.close();
    this.handlers.onStopped?.(message);
  }
}
