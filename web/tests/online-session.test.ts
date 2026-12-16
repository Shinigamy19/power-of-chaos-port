import { describe, it, expect } from 'vitest';
import { Game } from '../src/catalog';
import { newDuel, endTurn, nextPhase, surrender, type DuelState } from '../src/duel';
import { getDeck } from '../src/content';
import { RoomRelay, relayRoomUrl, type RelaySocket } from '../src/room-relay';
import {
  OnlineSession,
  SESSION_VERSION,
  applyDuelAction,
  duelFromHandshake,
  duelStateDigest,
  inputOwner,
  parseDuelAction,
  parseSessionMessage,
  type DeckList,
  type DuelStartConfig,
  type OnlineSessionHandlers,
  type RelayLike,
  type SessionDesyncInfo,
  type SessionSeat,
} from '../src/online-session';

// In-memory relay socket: events are queued until pump(), like the browser's
// asynchronous WebSocket events (same fake as room-relay.test.ts, plus idle()).
class FakeSocket implements RelaySocket {
  sent: string[] = [];
  closes: { code?: number; reason?: string }[] = [];
  onopen?: () => void;
  onmessage?: (text: string) => void;
  onclose?: (code: number, reason: string) => void;
  onerror?: (message: string) => void;
  private queue: (() => void)[] = [];

  send(text: string): void { this.sent.push(text); }
  close(code?: number, reason?: string): void {
    this.closes.push({ code, reason });
    this.queue.push(() => this.onclose?.(code ?? 1000, reason ?? ''));
  }
  open(): void { this.queue.push(() => this.onopen?.()); }
  receive(text: string): void { this.queue.push(() => this.onmessage?.(text)); }
  drop(code = 1006, reason = ''): void { this.queue.push(() => this.onclose?.(code, reason)); }
  fail(message = 'boom'): void { this.queue.push(() => this.onerror?.(message)); }
  idle(): boolean { return this.queue.length === 0; }
  pump(): void {
    const queued = this.queue;
    this.queue = [];
    for (const event of queued) event();
  }
}

// Mirrors the relay in server/: one host and one guest per room, control
// messages for room/peer/bye, and every other text frame forwarded verbatim.
class FakeRelay {
  rooms = new Map<string, { game: string; name: string; host: FakeSocket; guest: FakeSocket | null }>();

  connect(code: string, role: 'host' | 'guest', game = 'yugi', name = ''): FakeSocket {
    const socket = new FakeSocket();
    socket.open();
    if (role === 'host') {
      this.rooms.set(code, { game, name, host: socket, guest: null });
      socket.receive(JSON.stringify({ t: 'room', code }));
    } else {
      const waiting = this.rooms.get(code);
      if (!waiting) {
        socket.drop(4404, 'rejected');
        return socket;
      }
      if (waiting.guest) {
        socket.drop(4409, 'rejected');
        return socket;
      }
      waiting.guest = socket;
      socket.receive(JSON.stringify({ t: 'room', code, peer: waiting.name }));
      waiting.host.receive(JSON.stringify({ t: 'peer', name }));
    }
    const send = socket.send.bind(socket);
    socket.send = (text: string) => {
      send(text);
      const room = this.rooms.get(code);
      const other = room?.host === socket ? room.guest : room?.guest === socket ? room.host : null;
      other?.receive(text);
    };
    const close = socket.close.bind(socket);
    socket.close = (c?: number, r?: string) => {
      close(c, r);
      const room = this.rooms.get(code);
      if (!room) return;
      this.rooms.delete(code);
      const survivor = room.host === socket ? room.guest : room.host;
      survivor?.receive(JSON.stringify({ t: 'bye', reason: 'peer-left' }));
      survivor?.drop(1000, 'peer-left');
    };
    return socket;
  }
}

// Minimal RelayLike for session tests that do not need the room relay.
class FakeRelayLink implements RelayLike {
  sent: string[] = [];
  peer: string | null = null;
  open = true;
  send(text: string): boolean {
    if (!this.open) return false;
    this.sent.push(text);
    return true;
  }
}

// getDeck's starter deck carries an extra runtime `side` array; the session
// moves only the main and fusion lists.
function deckOf(game: Game): DeckList {
  const deck = getDeck(game);
  return { main: deck.main, fusion: deck.fusion };
}

function recorder(log: string[], desyncs: SessionDesyncInfo[]): OnlineSessionHandlers {
  return {
    onStart: ({ config }) => log.push(`start:${config.seed}:${config.first}`),
    onAction: ({ seq, seat }) => log.push(`action:${seq}:${seat}`),
    onError: (message) => log.push(`error:${message}`),
    onDesync: (info) => { desyncs.push(info); log.push(`desync:${info.seq}`); },
    onEnd: (result) => log.push(`end:${result}`),
  };
}

interface PairOptions {
  hostGame?: Game;
  guestGame?: Game;
  hostDeck?: DeckList;
  guestDeck?: DeckList;
  first?: SessionSeat;
  seed?: number;
  createDuel?: (config: DuelStartConfig) => DuelState;
}

interface Pair {
  host: OnlineSession;
  guest: OnlineSession;
  hostSocket: FakeSocket;
  guestSocket: FakeSocket;
  hostEvents: string[];
  guestEvents: string[];
  hostDesyncs: SessionDesyncInfo[];
  guestDesyncs: SessionDesyncInfo[];
  settle(): void;
}

// Two sessions over two RoomRelays joined in the in-memory relay, settled
// until no queued frame is left.
function makePair(options: PairOptions = {}): Pair {
  const relay = new FakeRelay();
  const hostEvents: string[] = [];
  const guestEvents: string[] = [];
  const hostDesyncs: SessionDesyncInfo[] = [];
  const guestDesyncs: SessionDesyncInfo[] = [];
  let host: OnlineSession | null = null;
  let guest: OnlineSession | null = null;

  const hostSocket = relay.connect('ABCD', 'host', 'yugi', 'Eros');
  const hostRelay = new RoomRelay(
    relayRoomUrl('http://relay:47830', { role: 'host', game: 'yugi', name: 'Eros', code: 'ABCD' }),
    { onMessage: (text) => host?.receive(text) },
    () => hostSocket,
  );
  hostSocket.pump();
  const guestSocket = relay.connect('ABCD', 'guest', 'yugi', 'Ana');
  const guestRelay = new RoomRelay(
    relayRoomUrl('http://relay:47830', { role: 'guest', game: 'yugi', name: 'Ana', code: 'ABCD' }),
    { onMessage: (text) => guest?.receive(text) },
    () => guestSocket,
  );
  guestSocket.pump();
  hostSocket.pump();

  host = new OnlineSession({
    relay: hostRelay,
    seat: 'host',
    game: options.hostGame ?? Game.Yugi,
    deck: options.hostDeck ?? getDeck(Game.Yugi),
    first: options.first,
    seed: options.seed ?? 4242,
    createDuel: options.createDuel,
    handlers: recorder(hostEvents, hostDesyncs),
  });
  guest = new OnlineSession({
    relay: guestRelay,
    seat: 'guest',
    game: options.guestGame ?? Game.Kaiba,
    deck: options.guestDeck ?? getDeck(Game.Kaiba),
    createDuel: options.createDuel,
    handlers: recorder(guestEvents, guestDesyncs),
  });

  const settle = (): void => {
    let guard = 0;
    while (!hostSocket.idle() || !guestSocket.idle()) {
      hostSocket.pump();
      guestSocket.pump();
      if (++guard > 100) throw new Error('the relay did not settle');
    }
  };
  host.peerJoined();
  guest.peerJoined();
  settle();
  return { host, guest, hostSocket, guestSocket, hostEvents, guestEvents, hostDesyncs, guestDesyncs, settle };
}

describe('session messages', () => {
  it('parses hello, action and hash frames', () => {
    expect(parseSessionMessage(JSON.stringify({
      t: 'hello', v: 1, game: 0, deck: { main: [1, 2], fusion: [3] }, seed: 4242, first: 'host',
    }))).toEqual({ t: 'hello', v: 1, game: 0, deck: { main: [1, 2], fusion: [3] }, seed: 4242, first: 'host' });
    expect(parseSessionMessage(JSON.stringify({ t: 'hello', v: 1, game: 1, deck: { main: [], fusion: [] } })))
      .toEqual({ t: 'hello', v: 1, game: 1, deck: { main: [], fusion: [] } });
    expect(parseSessionMessage(JSON.stringify({ t: 'action', n: 2, a: { kind: 'nextPhase' } })))
      .toEqual({ t: 'action', n: 2, a: { kind: 'nextPhase' } });
    expect(parseSessionMessage(JSON.stringify({ t: 'hash', n: 0, h: '0123456789abcdef' })))
      .toEqual({ t: 'hash', n: 0, h: '0123456789abcdef' });
  });

  it('rejects malformed frames', () => {
    const longDeck = JSON.stringify({ t: 'hello', v: 1, game: 0, deck: { main: Array.from({ length: 201 }, () => 1), fusion: [] } });
    for (const text of [
      'nope', 'null', '[]', '42', '{"t":"other"}',
      '{"t":"hello","v":1,"game":0}',
      '{"t":"hello","v":1,"game":9,"deck":{"main":[],"fusion":[]}}',
      '{"t":"hello","v":1,"game":0,"deck":{"main":[1.5],"fusion":[]}}',
      '{"t":"hello","v":1,"game":0,"deck":{"main":[],"fusion":[-1]}}',
      '{"t":"hello","v":1,"game":0,"deck":{"main":[]}}',
      '{"t":"hello","v":1,"game":0,"deck":{"main":[],"fusion":[]},"seed":-1}',
      '{"t":"hello","v":1,"game":0,"deck":{"main":[],"fusion":[]},"first":"me"}',
      '{"t":"action","n":0,"a":{"kind":"nextPhase"}}',
      '{"t":"action","n":1,"a":{"kind":"warp"}}',
      '{"t":"action","n":1}',
      '{"t":"hash","n":0,"h":"xyz"}',
      '{"t":"hash","n":-1,"h":"0123456789abcdef"}',
      longDeck,
    ]) {
      expect(parseSessionMessage(text)).toBeNull();
    }
  });
});

describe('duel actions', () => {
  it('validates the payload of each kind', () => {
    expect(parseDuelAction({ kind: 'summon', cardId: 5, position: 'defense', tributeZones: [1, 3] }))
      .toEqual({ kind: 'summon', cardId: 5, position: 'defense', tributeZones: [1, 3] });
    expect(parseDuelAction({ kind: 'summon', cardId: 5, position: 'up' })).toBeNull();
    expect(parseDuelAction({ kind: 'summon', tributeZones: [1] })).toBeNull();
    expect(parseDuelAction({ kind: 'summon', cardId: 5, tributeZones: ['1'] })).toBeNull();
    expect(parseDuelAction({ kind: 'setST', cardId: 9 })).toEqual({ kind: 'setST', cardId: 9 });
    expect(parseDuelAction({ kind: 'activate', cardId: 9, choice: 2 })).toEqual({ kind: 'activate', cardId: 9, choice: 2 });
    expect(parseDuelAction({ kind: 'activate', cardId: 9, choice: 2, option: 6 })).toEqual({ kind: 'activate', cardId: 9, choice: 2, option: 6 });
    expect(parseDuelAction({ kind: 'activate', cardId: 9, option: -1 })).toBeNull();
    expect(parseDuelAction({ kind: 'effect', cardId: 9 })).toEqual({ kind: 'effect', cardId: 9 });
    expect(parseDuelAction({ kind: 'activateSet', cardId: 9 })).toEqual({ kind: 'activateSet', cardId: 9 });
    expect(parseDuelAction({ kind: 'attack', cardId: 7 })).toEqual({ kind: 'attack', cardId: 7 });
    expect(parseDuelAction({ kind: 'attack', cardId: 7, targetId: 8 })).toEqual({ kind: 'attack', cardId: 7, targetId: 8 });
    expect(parseDuelAction({ kind: 'fusion', resultId: 9, materials: [{ fromField: true, index: 2 }] }))
      .toEqual({ kind: 'fusion', resultId: 9, materials: [{ fromField: true, index: 2 }] });
    expect(parseDuelAction({ kind: 'fusion', resultId: 9, materials: [{ index: 2 }] })).toBeNull();
    expect(parseDuelAction({ kind: 'flipTarget', choice: 3 })).toEqual({ kind: 'flipTarget', choice: 3 });
    expect(parseDuelAction({ kind: 'flipTarget' })).toBeNull();
    expect(parseDuelAction({ kind: 'selfTrigger' })).toEqual({ kind: 'selfTrigger' });
    expect(parseDuelAction({ kind: 'response', counterZone: 1, discardIndex: 2 })).toEqual({ kind: 'response', counterZone: 1, discardIndex: 2 });
    expect(parseDuelAction({ kind: 'response' })).toBeNull();
    expect(parseDuelAction({ kind: 'resumeActivation' })).toEqual({ kind: 'resumeActivation' });
    expect(parseDuelAction({ kind: 'activateContinuous', cardId: 9 })).toEqual({ kind: 'activateContinuous', cardId: 9 });
    expect(parseDuelAction({ kind: 'resolveWindow' })).toEqual({ kind: 'resolveWindow' });
    expect(parseDuelAction({ kind: 'enterBattle' })).toEqual({ kind: 'enterBattle' });
    expect(parseDuelAction({ kind: 'enterMain2' })).toEqual({ kind: 'enterMain2' });
    expect(parseDuelAction({ kind: 'endTurn' })).toEqual({ kind: 'endTurn' });
    expect(parseDuelAction({ kind: 'nope' })).toBeNull();
    expect(parseDuelAction('nextPhase')).toBeNull();
  });

  it('dispatches the phase actions to the engine for the acting seat', () => {
    const duel = newDuel(Game.Yugi, Game.Kaiba, Game.Yugi, null, 1);
    expect(endTurn(duel)).toBe(true); // Kaiba's turn: the opening turn is over
    expect(applyDuelAction(duel, Game.Kaiba, { kind: 'enterBattle' })).toBe(true);
    expect(duel.phase).toBe('Battle');
    expect(applyDuelAction(duel, Game.Kaiba, { kind: 'enterMain2' })).toBe(true);
    expect(duel.phase).toBe('Main2');
    expect(applyDuelAction(duel, Game.Kaiba, { kind: 'endTurn' })).toBe(true);
    expect(duel.turnPlayer).toBe(Game.Yugi);
  });
});

describe('inputOwner', () => {
  it('is the turn player outside a window and the window owner inside one', () => {
    const duel = newDuel(Game.Yugi, Game.Kaiba, Game.Yugi, null, 1);
    expect(inputOwner(duel)).toBe(Game.Yugi);
    duel.window = { kind: 'summon', player: Game.Yugi, cardId: 1, owner: Game.Kaiba, open: true };
    expect(inputOwner(duel)).toBe(Game.Kaiba);
  });

  it('is null once the duel is over', () => {
    const duel = newDuel(Game.Yugi, Game.Kaiba, Game.Yugi, null, 1);
    surrender(duel, Game.Yugi);
    expect(inputOwner(duel)).toBeNull();
  });
});

describe('duelStateDigest', () => {
  it('agrees for the same seed and deck and changes with the seed', () => {
    const a = newDuel(Game.Yugi, Game.Kaiba, Game.Yugi, null, 4242);
    const b = newDuel(Game.Yugi, Game.Kaiba, Game.Yugi, null, 4242);
    const c = newDuel(Game.Yugi, Game.Kaiba, Game.Yugi, null, 4243);
    expect(duelStateDigest(a)).toBe(duelStateDigest(b));
    expect(duelStateDigest(a)).not.toBe(duelStateDigest(c));
  });

  it('changes after an action and with a card flag', () => {
    const duel = newDuel(Game.Yugi, Game.Kaiba, Game.Yugi, null, 7);
    const before = duelStateDigest(duel);
    // nextPhase cannot reach Battle on the opening turn; ending it always works.
    expect(endTurn(duel)).toBe(true);
    expect(duelStateDigest(duel)).not.toBe(before);
    const other = newDuel(Game.Yugi, Game.Kaiba, Game.Yugi, null, 7);
    const start = duelStateDigest(other);
    other.players.get(Game.Yugi)!.hand[0].summoningSick = false;
    expect(duelStateDigest(other)).not.toBe(start);
  });

  it('tracks the rng position', () => {
    const duel = newDuel(Game.Yugi, Game.Kaiba, Game.Yugi, null, 7);
    const before = duelStateDigest(duel);
    duel.rng!();
    expect(duelStateDigest(duel)).not.toBe(before);
  });

  it('does not depend on the players map insertion order', () => {
    const duel = newDuel(Game.Yugi, Game.Kaiba, Game.Yugi, null, 7);
    const reordered: DuelState = { ...duel, players: new Map([...duel.players].reverse()) };
    expect(duelStateDigest(reordered)).toBe(duelStateDigest(duel));
  });
});

describe('duelFromHandshake', () => {
  it('builds the same duel on both peers and honours the opening seat', () => {
    const config: DuelStartConfig = {
      hostGame: Game.Yugi,
      guestGame: Game.Kaiba,
      hostDeck: getDeck(Game.Yugi),
      guestDeck: getDeck(Game.Kaiba),
      seed: 4242,
      first: 'guest',
    };
    const a = duelFromHandshake(config);
    const b = duelFromHandshake(config);
    expect(duelStateDigest(a)).toBe(duelStateDigest(b));
    expect(inputOwner(a)).toBe(Game.Kaiba);
  });

  it('starts from both explicit decks, not from the local saved deck', () => {
    const hostDeck = { main: [9001, 9002, 9003, 9004, 9005, 9006, 9007, 9008, 9009, 9010], fusion: [408] };
    const guestDeck = { main: [9011, 9012, 9013, 9014, 9015, 9016, 9017, 9018, 9019, 9020], fusion: [612] };
    const config: DuelStartConfig = {
      hostGame: Game.Yugi,
      guestGame: Game.Kaiba,
      hostDeck,
      guestDeck,
      seed: 1,
      first: 'host',
    };
    const a = duelFromHandshake(config);
    const b = duelFromHandshake(config);
    expect(duelStateDigest(a)).toBe(duelStateDigest(b));
    const hostCards = [...a.players.get(Game.Yugi)!.hand.map((card) => card.id), ...a.players.get(Game.Yugi)!.deck].sort();
    expect(hostCards).toEqual([...hostDeck.main].sort());
    expect(a.players.get(Game.Yugi)!.fusionDeck).toEqual(hostDeck.fusion);
    const guestCards = [...a.players.get(Game.Kaiba)!.hand.map((card) => card.id), ...a.players.get(Game.Kaiba)!.deck].sort();
    expect(guestCards).toEqual([...guestDeck.main].sort());
  });
});

describe('OnlineSession', () => {
  it('starts the same duel on both peers after the handshake', () => {
    const pair = makePair();
    expect(pair.host.started).toBe(true);
    expect(pair.guest.started).toBe(true);
    expect(pair.host.startConfig).toEqual(pair.guest.startConfig);
    expect(pair.host.startConfig).toEqual({
      hostGame: Game.Yugi,
      guestGame: Game.Kaiba,
      hostDeck: deckOf(Game.Yugi),
      guestDeck: deckOf(Game.Kaiba),
      seed: 4242,
      first: 'host',
    });
    expect(pair.host.owner()).toBe(Game.Yugi);
    expect(pair.guest.owner()).toBe(Game.Yugi);
    expect(pair.host.ownsWindow()).toBe(true);
    expect(pair.guest.ownsWindow()).toBe(false);
    expect(pair.host.remoteDuelist()).toBe(Game.Kaiba);
    expect(pair.guest.remoteDuelist()).toBe(Game.Yugi);
    expect(pair.hostEvents).toEqual(['start:4242:host']);
    expect(pair.guestEvents).toEqual(['start:4242:host']);
    expect(pair.hostDesyncs).toEqual([]);
    expect(pair.guestDesyncs).toEqual([]);
  });

  it('lets the host say who opens', () => {
    const pair = makePair({ first: 'guest' });
    expect(pair.host.owner()).toBe(Game.Kaiba);
    expect(pair.guest.ownsWindow()).toBe(true);
    expect(pair.host.ownsWindow()).toBe(false);
  });

  it('relays actions in order and keeps both peers in sync', () => {
    const pair = makePair();
    expect(pair.guest.submit({ kind: 'nextPhase' })).toBe(false); // the host owns the window
    expect(pair.host.submit({ kind: 'endTurn' })).toBe(true);
    pair.settle();
    expect(pair.host.state!.turnPlayer).toBe(Game.Kaiba);
    expect(pair.guest.owner()).toBe(Game.Kaiba);
    expect(pair.guest.submit({ kind: 'nextPhase' })).toBe(true);
    pair.settle();
    expect(pair.host.state!.phase).toBe('Battle');
    expect(pair.guest.state!.phase).toBe('Battle');
    expect(pair.host.submit({ kind: 'nextPhase' })).toBe(false); // now the guest owns it
    expect(pair.guest.submit({ kind: 'endTurn' })).toBe(true);
    pair.settle();
    expect(pair.host.sequence).toBe(3);
    expect(pair.guest.sequence).toBe(3);
    expect(pair.host.state!.turnPlayer).toBe(Game.Yugi);
    expect(duelStateDigest(pair.host.state!)).toBe(duelStateDigest(pair.guest.state!));
    const actions = ['action:1:host', 'action:2:guest', 'action:3:guest'];
    expect(pair.hostEvents.filter((event) => event.startsWith('action'))).toEqual(actions);
    expect(pair.guestEvents.filter((event) => event.startsWith('action'))).toEqual(actions);
    expect(pair.hostDesyncs).toEqual([]);
    expect(pair.guestDesyncs).toEqual([]);
  });

  it('relays a tribute summon chosen in the picker', () => {
    // Both peers arm the same state: a level-5 monster in hand and one body
    // on the field, so the summon needs a tribute zone picked by the UI.
    const armed = (config: DuelStartConfig): DuelState => {
      const duel = duelFromHandshake(config);
      const host = duel.players.get(config.hostGame)!;
      host.hand.push({ id: 123, owner: config.hostGame, zone: 'hand', position: 'attack', faceUp: true, summoningSick: true, attacked: false });
      host.field.push({ id: 9001, owner: config.hostGame, zone: 'field', position: 'attack', faceUp: true, summoningSick: true, attacked: false });
      return duel;
    };
    const pair = makePair({ createDuel: armed });
    expect(pair.host.submit({ kind: 'summon', cardId: 123, tributeZones: [0] })).toBe(true);
    pair.settle();
    const local = pair.host.state!.players.get(Game.Yugi)!;
    expect(local.field.map((card) => card.id)).toContain(123);
    expect(local.grave).toContain(9001);
    expect(duelStateDigest(pair.host.state!)).toBe(duelStateDigest(pair.guest.state!));
    expect(pair.hostDesyncs).toEqual([]);
    expect(pair.guestDesyncs).toEqual([]);
  });

  it('dispatches the resume of a pending activation', () => {
    const duel = newDuel(Game.Yugi, Game.Kaiba, Game.Yugi, null, 3);
    const yugi = duel.players.get(Game.Yugi)!;
    yugi.hand.unshift({ id: 1010, owner: Game.Yugi, zone: 'hand', position: 'attack', faceUp: true, summoningSick: false, attacked: false });
    // A response window saved this activation and the prompt is already
    // closed (the engine resumes only then).
    duel.responsePending = {
      active: true, source: 'handSpell', activator: Game.Yugi, handIndex: 0, choice: 0,
      zone: -1, pendingId: 1010, pendingIsSpell: true, hasSavedWindow: false,
    };
    expect(applyDuelAction(duel, Game.Kaiba, { kind: 'resumeActivation' })).toBe(true);
    expect(yugi.hand.some((card) => card.id === 1010)).toBe(false);
  });

  it('maps the response window answer the engine still leaves dormant', () => {
    // activateResponse is reachable only through openResponseWindow, and no
    // effect carries the ResponseWindow timing yet, so the engine always
    // refuses it. The action maps its ActionError faithfully (here: no window).
    const duel = newDuel(Game.Yugi, Game.Kaiba, Game.Yugi, null, 3);
    expect(applyDuelAction(duel, Game.Kaiba, { kind: 'response', counterZone: 0 })).toBe(false);
  });

  it('reports a peer action outside its input window', () => {
    const pair = makePair(); // the host owns the window
    pair.guestSocket.send(JSON.stringify({ t: 'action', n: 1, a: { kind: 'endTurn' } }));
    pair.settle();
    expect(pair.hostEvents).toContain('error:the peer acted outside its input window (action 1)');
    expect(pair.host.failed).toBe(true);
  });

  it('reports a peer action the local engine rejects', () => {
    const pair = makePair();
    pair.hostSocket.send(JSON.stringify({ t: 'action', n: 1, a: { kind: 'summon', cardId: 0 } }));
    pair.settle();
    expect(pair.guestEvents).toContain('error:the peer action 1 was rejected by the local engine');
  });

  it('reports a gap in the action sequence', () => {
    const pair = makePair();
    pair.hostSocket.send(JSON.stringify({ t: 'action', n: 2, a: { kind: 'endTurn' } }));
    pair.settle();
    expect(pair.guestEvents).toContain('error:the peer sent action 2; expected 1');
  });

  it('stops on a state-hash mismatch', () => {
    const pair = makePair();
    const send = pair.guestSocket.send.bind(pair.guestSocket);
    pair.guestSocket.send = (text: string) => {
      const message = JSON.parse(text) as { t: string; n?: number; h?: string };
      if (message.t === 'hash' && message.n === 1) {
        message.h = message.h === '0000000000000000' ? 'ffffffffffffffff' : '0000000000000000';
      }
      send(JSON.stringify(message));
    };
    expect(pair.host.submit({ kind: 'endTurn' })).toBe(true);
    pair.settle();
    expect(pair.hostDesyncs).toHaveLength(1);
    expect(pair.hostDesyncs[0].seq).toBe(1);
    expect(pair.hostDesyncs[0].local).not.toBe(pair.hostDesyncs[0].remote);
    expect(pair.host.failed).toBe(true);
    expect(pair.hostEvents).toContain('desync:1');
  });

  it('ends the duel for both peers on surrender', () => {
    const pair = makePair();
    expect(pair.host.submit({ kind: 'surrender' })).toBe(true);
    pair.settle();
    expect(pair.hostEvents).toContain('end:1'); // Game.Kaiba wins
    expect(pair.guestEvents).toContain('end:1');
    expect(pair.host.owner()).toBeNull();
    expect(pair.host.finished).toBe(true);
    expect(pair.host.submit({ kind: 'nextPhase' })).toBe(false);
    expect(pair.guest.submit({ kind: 'nextPhase' })).toBe(false);
  });

  it('ignores traffic after close', () => {
    const pair = makePair();
    pair.host.close();
    pair.host.receive(JSON.stringify({ t: 'hash', n: 0, h: '0000000000000000' }));
    expect(pair.hostDesyncs).toEqual([]);
    expect(pair.host.failed).toBe(false);
  });

  it('starts only when both hello messages are in', () => {
    const link = new FakeRelayLink();
    link.peer = 'Eros';
    const starts: DuelStartConfig[] = [];
    const session = new OnlineSession({
      relay: link,
      seat: 'guest',
      game: Game.Kaiba,
      deck: getDeck(Game.Kaiba),
      createDuel: (config) => {
        starts.push(config);
        const firstGame = config.first === 'host' ? config.hostGame : config.guestGame;
        return newDuel(config.hostGame, config.guestGame, firstGame, config.guestDeck, config.seed);
      },
    });
    expect(session.started).toBe(false);
    expect(JSON.parse(link.sent[0]).t).toBe('hello');
    session.receive(JSON.stringify({ t: 'hello', v: 1, game: 0, deck: getDeck(Game.Yugi), seed: 77, first: 'guest' }));
    expect(session.started).toBe(true);
    expect(starts).toEqual([{
      hostGame: Game.Yugi,
      guestGame: Game.Kaiba,
      hostDeck: deckOf(Game.Yugi),
      guestDeck: deckOf(Game.Kaiba),
      seed: 77,
      first: 'guest',
    }]);
    expect(session.owner()).toBe(Game.Kaiba);
  });

  it('waits for the peer and retries the hello when the relay is not open', () => {
    const link = new FakeRelayLink();
    link.open = false;
    link.peer = 'Ana';
    const session = new OnlineSession({ relay: link, seat: 'host', game: Game.Yugi, deck: getDeck(Game.Yugi), seed: 5 });
    expect(link.sent).toEqual([]);
    link.open = true;
    session.peerJoined();
    expect(link.sent).toHaveLength(1);
    expect(JSON.parse(link.sent[0]).t).toBe('hello');
  });

  it('reports a version mismatch', () => {
    const link = new FakeRelayLink();
    const errors: string[] = [];
    const session = new OnlineSession({
      relay: link,
      seat: 'guest',
      game: Game.Kaiba,
      deck: getDeck(Game.Kaiba),
      handlers: { onError: (message) => errors.push(message) },
    });
    link.peer = 'Eros';
    session.peerJoined();
    session.receive(JSON.stringify({ t: 'hello', v: 99, game: 0, deck: { main: [], fusion: [] } }));
    expect(errors).toEqual([`the peer speaks session version 99; this build speaks ${SESSION_VERSION}`]);
    expect(session.failed).toBe(true);
  });

  it('reports a host hello without a seed', () => {
    const link = new FakeRelayLink();
    link.peer = 'Eros';
    const errors: string[] = [];
    const session = new OnlineSession({
      relay: link,
      seat: 'guest',
      game: Game.Kaiba,
      deck: getDeck(Game.Kaiba),
      handlers: { onError: (message) => errors.push(message) },
    });
    session.receive(JSON.stringify({ t: 'hello', v: 1, game: 0, deck: { main: [], fusion: [] } }));
    expect(errors).toEqual(['the host hello is missing the seed or the opening player']);
  });

  it('reports a second hello', () => {
    const pair = makePair();
    pair.guestSocket.send(JSON.stringify({ t: 'hello', v: 1, game: 0, deck: { main: [], fusion: [] } }));
    pair.settle();
    expect(pair.hostEvents).toContain('error:the peer sent a second hello');
  });

  it('reports a malformed frame from the peer', () => {
    const pair = makePair();
    pair.guestSocket.send('not json');
    pair.settle();
    expect(pair.hostEvents).toContain('error:the peer sent a malformed session message');
  });
});
