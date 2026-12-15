import { describe, it, expect } from 'vitest';
import { Game } from '../src/catalog';
import { OnlineLobby, LOBBY_GAME, MAX_NAME, type LobbyDuelInfo, type LobbyOptions, type LobbyRelay } from '../src/lobby';
import { duelStateDigest, type DeckList, type OnlineSession } from '../src/online-session';
import type { RoomInfo, RoomRelayHandlers } from '../src/room-relay';

// In-memory room connection: two links are paired, send() delivers to the
// other side synchronously, and the relay's control messages (room/peer/bye)
// are simulated by the joined()/peerJoined()/close() helpers.
class FakeLink implements LobbyRelay {
  sent: string[] = [];
  peer: string | null = null;
  code: string | null = null;
  url = '';
  handlers: RoomRelayHandlers = {};
  closed = false;
  other: FakeLink | null = null;

  send(text: string): boolean {
    if (this.closed) return false;
    this.sent.push(text);
    this.other?.receive(text);
    return true;
  }

  close(): void {
    if (this.closed) return;
    this.closed = true;
    this.other?.handlers.onBye?.('peer-left');
    this.other?.handlers.onClose?.({ code: 1000, reason: 'peer-left', message: 'the other player left the room' });
  }

  receive(text: string): void {
    this.handlers.onMessage?.(text);
  }

  joined(code: string, peer: string | null): void {
    this.code = code;
    this.peer = peer;
    this.handlers.onRoom?.({ code, peer });
  }

  peerJoined(name: string): void {
    this.peer = name;
    this.handlers.onPeer?.(name);
  }

  frames(): { t: string; [key: string]: unknown }[] {
    return this.sent.map((text) => JSON.parse(text));
  }
}

const hostDeck: DeckList = { main: Array.from({ length: 20 }, (_, i) => 9001 + i), fusion: [408] };
const guestDeck: DeckList = { main: Array.from({ length: 20 }, (_, i) => 9101 + i), fusion: [612] };

function deckOf(game: Game): DeckList {
  return game === Game.Yugi ? hostDeck : guestDeck;
}

interface LobbyPair {
  host: OnlineLobby;
  guest: OnlineLobby;
  hostLink: FakeLink;
  guestLink: FakeLink;
  hostDuels: LobbyDuelInfo[];
  guestDuels: LobbyDuelInfo[];
  hostStops: string[];
  guestStops: string[];
  /** The relay's server side: both sockets are in the room. */
  connect(): void;
}

function makePair(overrides: Partial<LobbyOptions> = {}): LobbyPair {
  const hostLink = new FakeLink();
  const guestLink = new FakeLink();
  hostLink.other = guestLink;
  guestLink.other = hostLink;
  const createRelay = (url: string, handlers: RoomRelayHandlers): LobbyRelay => {
    const link = url.includes('role=host') ? hostLink : guestLink;
    link.handlers = handlers;
    link.url = url;
    return link;
  };
  const hostDuels: LobbyDuelInfo[] = [];
  const guestDuels: LobbyDuelInfo[] = [];
  const hostStops: string[] = [];
  const guestStops: string[] = [];
  const host = new OnlineLobby({
    relayBase: 'http://relay:47830',
    game: Game.Yugi,
    deckOf,
    createRelay,
    ...overrides,
    handlers: { onDuel: (info) => hostDuels.push(info), onStopped: (message) => hostStops.push(message) },
  });
  const guest = new OnlineLobby({
    relayBase: 'http://relay:47830',
    game: Game.Kaiba,
    deckOf,
    createRelay,
    ...overrides,
    handlers: { onDuel: (info) => guestDuels.push(info), onStopped: (message) => guestStops.push(message) },
  });
  return {
    host,
    guest,
    hostLink,
    guestLink,
    hostDuels,
    guestDuels,
    hostStops,
    guestStops,
    connect(): void {
      host.host();
      guest.join('ABCD');
      hostLink.joined('ABCD', null);
      guestLink.joined('ABCD', 'Eros');
      hostLink.peerJoined('Ana');
    },
  };
}

describe('OnlineLobby rooms', () => {
  it('lists the waiting rooms of the lobby game', async () => {
    const rooms: RoomInfo[] = [{ code: 'ABCD', game: LOBBY_GAME, name: 'Eros' }];
    const asked: string[] = [];
    const lobby = new OnlineLobby({
      relayBase: 'http://relay:47830/',
      listRooms: async (base, game) => {
        asked.push(`${base}|${game}`);
        return rooms;
      },
    });
    await lobby.browse();
    expect(lobby.phase).toBe('browsing');
    expect(lobby.rooms).toEqual(rooms);
    expect(asked).toEqual([`http://relay:47830|${LOBBY_GAME}`]);
  });

  it('keeps the error of a failed listing', async () => {
    const lobby = new OnlineLobby({
      relayBase: 'http://relay:47830',
      listRooms: async () => { throw new Error('rooms: HTTP 500'); },
    });
    await lobby.browse();
    expect(lobby.phase).toBe('browsing');
    expect(lobby.rooms).toEqual([]);
    expect(lobby.error).toBe('rooms: HTTP 500');
  });

  it('does not let a stale listing overwrite a newer one', async () => {
    const answers: ((rooms: RoomInfo[]) => void)[] = [];
    const lobby = new OnlineLobby({
      relayBase: 'http://relay:47830',
      listRooms: () => new Promise<RoomInfo[]>((resolve) => answers.push(resolve)),
    });
    const first = lobby.browse();
    const second = lobby.browse();
    answers[1]([{ code: 'NEW1', game: LOBBY_GAME, name: 'Ana' }]);
    await second;
    answers[0]([{ code: 'OLD1', game: LOBBY_GAME, name: 'Eros' }]);
    await first;
    expect(lobby.rooms.map((room) => room.code)).toEqual(['NEW1']);
  });
});

describe('OnlineLobby connection', () => {
  it('opens a host room with the lobby game and the player name', () => {
    const pair = makePair();
    pair.host.setName('Eros');
    pair.host.host();
    expect(pair.host.phase).toBe('waiting');
    expect(pair.hostLink.url).toBe('ws://relay:47830/room?role=host&game=poc&name=Eros');
    pair.hostLink.joined('ABCD', null);
    expect(pair.host.roomCode).toBe('ABCD');
    expect(pair.host.phase).toBe('waiting'); // nobody joined yet
    pair.hostLink.peerJoined('Ana');
    expect(pair.host.peerName).toBe('Ana');
    expect(pair.host.phase).toBe('janken');
  });

  it('joins a room by code', () => {
    const pair = makePair();
    pair.guest.setName('Ana');
    pair.guest.join(' abcd ');
    expect(pair.guestLink.url).toBe('ws://relay:47830/room?role=guest&game=poc&name=Ana&code=ABCD');
    pair.guestLink.joined('ABCD', 'Eros');
    expect(pair.guest.peerName).toBe('Eros');
    expect(pair.guest.phase).toBe('janken');
  });

  it('requires a code to join', () => {
    const pair = makePair();
    pair.guest.join('   ');
    expect(pair.guest.error).toBe('Writing a room code is required to join.');
    expect(pair.guest.phase).toBe('connect');
    expect(pair.guestLink.url).toBe('');
  });

  it('cancel closes the connection and returns to connect', () => {
    const pair = makePair();
    pair.host.host();
    pair.host.cancel();
    expect(pair.host.phase).toBe('connect');
    expect(pair.hostLink.closed).toBe(true);
  });

  it('shows a relay close as an ended lobby', () => {
    const pair = makePair();
    pair.host.host();
    pair.hostLink.joined('ABCD', null);
    pair.guest.join('ABCD');
    pair.guestLink.joined('ABCD', 'Eros');
    pair.hostLink.peerJoined('Ana');
    pair.guestLink.close();
    expect(pair.host.phase).toBe('ended');
    expect(pair.host.error).toBe('The rival left the room.');
    expect(pair.hostStops).toEqual(['The rival left the room.']);
  });

  it('caps the name like the original LAN screen', () => {
    const pair = makePair();
    pair.host.setName('x'.repeat(40));
    expect(pair.host.name).toHaveLength(MAX_NAME);
  });
});

describe('OnlineLobby janken and session', () => {
  it('decides the opening player with janken and starts the duel on both sides', () => {
    const pair = makePair();
    pair.connect();
    expect(pair.host.phase).toBe('janken');
    expect(pair.guest.phase).toBe('janken');

    pair.host.pickHand('ROCK');
    pair.guest.pickHand('SCISSORS'); // the host wins: host opens

    expect(pair.host.lastJanken).toEqual({ own: 'ROCK', peer: 'SCISSORS', result: 'win' });
    expect(pair.guest.lastJanken).toEqual({ own: 'SCISSORS', peer: 'ROCK', result: 'lose' });
    expect(pair.host.session).not.toBeNull();
    expect(pair.guest.session).not.toBeNull();
    expect(pair.host.session!.started).toBe(true);
    expect(pair.guest.session!.started).toBe(true);
    expect(pair.hostDuels).toHaveLength(1);
    expect(pair.guestDuels).toHaveLength(1);
    expect(pair.hostDuels[0].config).toEqual(pair.guestDuels[0].config);
    expect(pair.hostDuels[0].config.hostDeck).toEqual(hostDeck);
    expect(pair.hostDuels[0].config.guestDeck).toEqual(guestDeck);
    expect(pair.hostDuels[0].config.first).toBe('host');
    expect(pair.hostDuels[0].state.turnPlayer).toBe(Game.Yugi);
    expect(duelStateDigest(pair.hostDuels[0].state)).toBe(duelStateDigest(pair.guestDuels[0].state));
    // The duel keeps playing over the same room connection.
    expect(pair.host.session!.submit({ kind: 'endTurn' })).toBe(true);
    expect(pair.host.session!.state!.turnPlayer).toBe(Game.Kaiba);
    expect(pair.guest.session!.state!.turnPlayer).toBe(Game.Kaiba);
  });

  it('repeats the janken on a tie', () => {
    const pair = makePair();
    pair.connect();
    pair.host.pickHand('ROCK');
    pair.guest.pickHand('ROCK');
    expect(pair.host.lastJanken).toEqual({ own: 'ROCK', peer: 'ROCK', result: 'tie' });
    expect(pair.guest.lastJanken).toEqual({ own: 'ROCK', peer: 'ROCK', result: 'tie' });
    expect(pair.host.jankenRound).toBe(2);
    expect(pair.host.jankenOwn).toBeNull();
    expect(pair.host.session).toBeNull();

    pair.host.pickHand('PAPER');
    pair.guest.pickHand('ROCK'); // the guest loses: the host opens again
    expect(pair.hostDuels[0].config.first).toBe('host');
  });

  it('lets the guest open when the guest wins', () => {
    const pair = makePair();
    pair.connect();
    pair.guest.pickHand('ROCK');
    pair.host.pickHand('SCISSORS');
    expect(pair.hostDuels[0].config.first).toBe('guest');
    expect(pair.hostDuels[0].state.turnPlayer).toBe(Game.Kaiba);
    expect(pair.guestDuels[0].config.first).toBe('guest');
  });

  it('ignores a hand picked out of the janken phase or twice', () => {
    const pair = makePair();
    pair.host.pickHand('ROCK'); // not connected yet
    expect(pair.host.jankenOwn).toBeNull();
    pair.connect();
    pair.host.pickHand('ROCK');
    pair.host.pickHand('PAPER'); // already sent
    expect(pair.host.jankenOwn).toBe('ROCK');
  });

  it('stops when both players picked the same duelist', () => {
    const pair = makePair();
    pair.guest.pickGame(Game.Yugi); // same as the host
    pair.connect();
    pair.host.pickHand('ROCK');
    pair.guest.pickHand('PAPER');
    expect(pair.host.phase).toBe('ended');
    expect(pair.guest.phase).toBe('ended');
    expect(pair.host.error).toContain('both players picked the same duelist');
  });

  it('routes a desync of the session to the lobby error', () => {
    const link = new FakeLink();
    let sessionOptions: Parameters<NonNullable<LobbyOptions['createSession']>>[0] | null = null;
    const lobby = new OnlineLobby({
      relayBase: 'http://relay:47830',
      game: Game.Yugi,
      deckOf,
      createRelay: (_url, handlers) => { link.handlers = handlers; return link; },
      createSession: (options) => {
        sessionOptions = options;
        return { receive: () => {}, close: () => {}, submit: () => true } as unknown as OnlineSession;
      },
    });
    lobby.host();
    link.joined('ABCD', null);
    link.peerJoined('Ana');
    lobby.pickHand('ROCK');
    link.receive(JSON.stringify({ t: 'lobby', k: 'janken', hand: 'SCISSORS' }));
    expect(sessionOptions).not.toBeNull();
    sessionOptions!.handlers!.onDesync!({ seq: 3, local: 'aaa', remote: 'bbb' });
    expect(lobby.phase).toBe('ended');
    expect(lobby.error).toBe('Desync after action 3: aaa != bbb.');
  });
});
