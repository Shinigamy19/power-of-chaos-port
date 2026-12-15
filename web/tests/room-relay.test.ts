import { describe, it, expect } from 'vitest';
import {
  roomsUrl,
  relayRoomUrl,
  listRooms,
  parseRelayControl,
  describeRelayClose,
  socketFromWebSocket,
  RoomRelay,
  type RelaySocket,
  type WebSocketEvent,
  type WebSocketLike,
  type FetchLike,
} from '../src/room-relay';

// In-memory relay socket: events are queued until pump(), like the browser's
// asynchronous WebSocket events.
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

class FakeWebSocket implements WebSocketLike {
  sent: string[] = [];
  closes: { code?: number; reason?: string }[] = [];
  private listeners = new Map<string, ((event: WebSocketEvent) => void)[]>();

  send(data: string): void { this.sent.push(data); }
  close(code?: number, reason?: string): void { this.closes.push({ code, reason }); }
  addEventListener(type: string, listener: (event: WebSocketEvent) => void): void {
    this.listeners.set(type, [...(this.listeners.get(type) ?? []), listener]);
  }
  emit(type: string, event: WebSocketEvent = {}): void {
    for (const listener of this.listeners.get(type) ?? []) listener(event);
  }
}

function fetchReturning(body: unknown, status = 200): { fetchImpl: FetchLike; urls: string[] } {
  const urls: string[] = [];
  const fetchImpl: FetchLike = async (url) => {
    urls.push(url);
    return { ok: status >= 200 && status < 300, status, json: async () => body };
  };
  return { fetchImpl, urls };
}

describe('relay URLs', () => {
  it('keeps http(s) for the room list and ws(s) for the room', () => {
    expect(roomsUrl('http://localhost:47830')).toBe('http://localhost:47830/rooms');
    expect(roomsUrl('ws://localhost:47830', 'yugi')).toBe('http://localhost:47830/rooms?game=yugi');
    expect(roomsUrl('wss://relay.example.com')).toBe('https://relay.example.com/rooms');
    expect(relayRoomUrl('http://192.168.1.5:47830', { role: 'host', game: 'yugi', name: 'Eros' }))
      .toBe('ws://192.168.1.5:47830/room?role=host&game=yugi&name=Eros');
    expect(relayRoomUrl('https://relay.example.com', { role: 'guest', game: 'joey', code: 'ab12' }))
      .toBe('wss://relay.example.com/room?role=guest&game=joey&code=AB12');
  });

  it('trims trailing slashes, omits empty fields and encodes the name', () => {
    expect(relayRoomUrl('http://host:1///', { role: 'guest', game: 'kaiba', name: '', code: '' }))
      .toBe('ws://host:1/room?role=guest&game=kaiba');
    expect(relayRoomUrl('http://host:1', { role: 'host', game: 'yugi', name: 'Eros B. Ñoño' }))
      .toBe(`ws://host:1/room?role=host&game=yugi&name=${encodeURIComponent('Eros B. Ñoño')}`);
  });
});

describe('listRooms', () => {
  it('requests the filtered list and keeps only well-formed rows', async () => {
    const { fetchImpl, urls } = fetchReturning([
      { code: 'ABCD', game: 'yugi', name: 'Eros' },
      { code: 'ZZZZ' },
      { code: 5 },
      { game: 'yugi' },
      { code: '', name: 'x' },
      null,
    ]);
    expect(await listRooms('http://host:1', 'yugi', fetchImpl)).toEqual([
      { code: 'ABCD', game: 'yugi', name: 'Eros' },
      { code: 'ZZZZ', game: null, name: null },
    ]);
    expect(urls).toEqual(['http://host:1/rooms?game=yugi']);
  });

  it('rejects an HTTP error and a non-array body', async () => {
    const failing = fetchReturning([], 500);
    await expect(listRooms('http://host:1', undefined, failing.fetchImpl)).rejects.toThrow('rooms: HTTP 500');
    const wrong = fetchReturning({ rooms: [] });
    await expect(listRooms('http://host:1', undefined, wrong.fetchImpl)).rejects.toThrow('rooms: expected a JSON array');
  });
});

describe('relay control messages', () => {
  it('recognizes room, peer and bye, with their optional fields', () => {
    expect(parseRelayControl('{"t":"room","code":"ABCD"}')).toEqual({ t: 'room', code: 'ABCD', peer: null });
    expect(parseRelayControl('{"t":"room","code":"ABCD","peer":"Eros"}')).toEqual({ t: 'room', code: 'ABCD', peer: 'Eros' });
    expect(parseRelayControl('{"t":"peer","name":"Ana"}')).toEqual({ t: 'peer', name: 'Ana' });
    expect(parseRelayControl('{"t":"bye"}')).toEqual({ t: 'bye', reason: '' });
    expect(parseRelayControl('{"t":"bye","reason":"peer-left"}')).toEqual({ t: 'bye', reason: 'peer-left' });
  });

  it('leaves payloads alone: game messages, malformed JSON and non-objects', () => {
    expect(parseRelayControl('{"t":"state","lp":8000}')).toBeNull();
    expect(parseRelayControl('{"t":"room"}')).toBeNull();
    expect(parseRelayControl('hello')).toBeNull();
    expect(parseRelayControl('[1,2]')).toBeNull();
    expect(parseRelayControl('null')).toBeNull();
    expect(parseRelayControl('42')).toBeNull();
  });

  it('describes close codes for the player', () => {
    expect(describeRelayClose(1000, 'peer-left')).toBe('the other player left the room');
    expect(describeRelayClose(1000, 'expired')).toBe('the room expired');
    expect(describeRelayClose(1000)).toBe('the room closed');
    expect(describeRelayClose(4404, 'rejected')).toBe('no room with that code (rejected)');
    expect(describeRelayClose(4409)).toBe('the room is full or the code is taken');
    expect(describeRelayClose(4400)).toBe('the room belongs to another game');
    expect(describeRelayClose(1006)).toBe('the relay could not be reached');
    expect(describeRelayClose(4999, 'odd')).toBe('the relay closed the room (4999: odd)');
  });
});

describe('socketFromWebSocket', () => {
  it('maps the browser WebSocket events onto RelaySocket', () => {
    const ws = new FakeWebSocket();
    const socket = socketFromWebSocket(ws);
    const events: string[] = [];
    socket.onopen = () => events.push('open');
    socket.onmessage = (text) => events.push(`msg:${text}`);
    socket.onclose = (code, reason) => events.push(`close:${code}:${reason}`);
    socket.onerror = (message) => events.push(`error:${message}`);

    ws.emit('open');
    ws.emit('message', { data: 'hello' });
    ws.emit('message', { data: new Uint8Array([1, 2]) });
    ws.emit('close', { code: 4404, reason: 'rejected' });
    ws.emit('error');
    socket.send('out');
    socket.close(1000, 'left');

    expect(events).toEqual(['open', 'msg:hello', 'close:4404:rejected', 'error:the relay connection failed']);
    expect(ws.sent).toEqual(['out']);
    expect(ws.closes).toEqual([{ code: 1000, reason: 'left' }]);
  });
});

describe('RoomRelay', () => {
  it('tracks the room lifecycle of a host', () => {
    const socket = new FakeSocket();
    const events: string[] = [];
    const relay = new RoomRelay('ws://relay/room?role=host&game=yugi', {
      onOpen: () => events.push('open'),
      onRoom: (room) => events.push(`room:${room.code}:${room.peer}`),
      onPeer: (name) => events.push(`peer:${name}`),
      onMessage: (text) => events.push(`msg:${text}`),
      onBye: (reason) => events.push(`bye:${reason}`),
      onClose: (close) => events.push(`close:${close.code}:${close.message}`),
    }, () => socket);

    expect(relay.send('early')).toBe(false);
    expect(relay.code).toBeNull();
    socket.open();
    socket.pump();
    expect(relay.open).toBe(true);

    socket.receive(JSON.stringify({ t: 'room', code: 'ABCD' }));
    socket.pump();
    expect(relay.code).toBe('ABCD');
    expect(relay.peer).toBeNull();

    socket.receive(JSON.stringify({ t: 'peer', name: 'Ana' }));
    socket.pump();
    expect(relay.peer).toBe('Ana');

    socket.receive('hello from the guest');
    socket.pump();
    expect(relay.send('answer')).toBe(true);
    expect(relay.sendJson({ t: 'state', lp: 8000 })).toBe(true);
    expect(relay.sendJson(undefined)).toBe(false);
    expect(socket.sent).toEqual(['answer', '{"t":"state","lp":8000}']);

    socket.receive(JSON.stringify({ t: 'bye', reason: 'peer-left' }));
    socket.pump();
    socket.drop(1000, 'peer-left');
    socket.pump();
    expect(relay.open).toBe(false);
    expect(events).toEqual([
      'open',
      'room:ABCD:null',
      'peer:Ana',
      'msg:hello from the guest',
      'bye:peer-left',
      'close:1000:the other player left the room',
    ]);
  });

  it('reports the host name to a guest in the room message', () => {
    const socket = new FakeSocket();
    const relay = new RoomRelay('ws://relay/room?role=guest&game=yugi', {}, () => socket);
    socket.receive(JSON.stringify({ t: 'room', code: 'WXYZ', peer: 'Eros' }));
    socket.pump();
    expect(relay.code).toBe('WXYZ');
    expect(relay.peer).toBe('Eros');
  });

  it('closes once, ignores late events and reports socket errors', () => {
    const socket = new FakeSocket();
    const events: string[] = [];
    const relay = new RoomRelay('ws://relay/room', {
      onOpen: () => events.push('open'),
      onClose: (close) => events.push(`close:${close.code}`),
      onError: (message) => events.push(`error:${message}`),
    }, () => socket);

    socket.fail('network down');
    socket.pump();
    expect(events).toEqual(['error:network down']);

    relay.close();
    relay.close();
    expect(socket.closes).toEqual([{ code: 1000, reason: 'left' }]);
    expect(relay.send('nope')).toBe(false);
    // The queued open arrives after close(): it is ignored, and the close
    // event queued by close() is reported exactly once.
    socket.open();
    socket.pump();
    expect(events).toEqual(['error:network down', 'close:1000']);
    socket.pump();
    expect(events).toEqual(['error:network down', 'close:1000']);
  });

  it('plays a host and a guest through the relay end to end', () => {
    const relay = new FakeRelay();
    const seen: string[] = [];

    const hostSocket = relay.connect('ABCD', 'host', 'yugi', 'Eros');
    const host = new RoomRelay(relayRoomUrl('http://relay:47830', { role: 'host', game: 'yugi', name: 'Eros', code: 'ABCD' }), {
      onRoom: (room) => seen.push(`host room ${room.code}`),
      onPeer: (name) => seen.push(`host peer ${name}`),
      onMessage: (text) => seen.push(`host got ${text}`),
      onBye: (reason) => seen.push(`host bye ${reason}`),
    }, () => hostSocket);
    hostSocket.pump();
    expect(host.code).toBe('ABCD');

    const guestSocket = relay.connect('ABCD', 'guest', 'yugi', 'Ana');
    const guest = new RoomRelay(relayRoomUrl('http://relay:47830', { role: 'guest', game: 'yugi', name: 'Ana', code: 'ABCD' }), {
      onMessage: (text) => seen.push(`guest got ${text}`),
    }, () => guestSocket);
    guestSocket.pump();
    hostSocket.pump();

    expect(guest.peer).toBe('Eros');
    expect(host.peer).toBe('Ana');

    guest.send('hello');
    hostSocket.pump();
    host.send('welcome');
    guestSocket.pump();
    expect(seen).toContain('host got hello');
    expect(seen).toContain('guest got welcome');

    guest.close();
    guestSocket.pump();
    hostSocket.pump();
    expect(seen).toContain('host bye peer-left');
    expect(host.open).toBe(false);
    expect(guest.send('too late')).toBe(false);
  });

  it('surfaces a rejected join through onClose', () => {
    const socket = new FakeRelay().connect('NOPE', 'guest');
    const closes: { code: number; message: string }[] = [];
    new RoomRelay('ws://relay/room?role=guest&game=yugi&code=NOPE', {
      onClose: (close) => closes.push({ code: close.code, message: close.message }),
    }, () => socket);
    socket.pump();
    expect(closes).toEqual([{ code: 4404, message: 'no room with that code (rejected)' }]);
  });
});
