// Room relay client: the browser side of the room protocol served by the
// WebSocket relay in server/ (see server/README.md). It builds the relay URLs,
// parses the control messages the relay sends (room/peer/bye) and owns the
// lifecycle of one room connection. The duel session that exchanges game
// messages over it is a separate layer.

/** A room waiting for a guest, as listed by the relay's /rooms endpoint. */
export interface RoomInfo {
  code: string;
  game: string | null;
  name: string | null;
}

export type RoomRole = 'host' | 'guest';

export interface RoomQuery {
  role: RoomRole;
  game: string;
  name?: string;
  code?: string;
}

interface RelayBase {
  /** Scheme for the /rooms endpoint. */
  http: string;
  /** Scheme for the /room WebSocket. */
  ws: string;
  /** host[:port], without a trailing slash. */
  rest: string;
}

function splitBase(base: string): RelayBase {
  const text = base.trim().replace(/\/+$/, '');
  const match = /^(https?|wss?):\/\/(.*)$/i.exec(text);
  if (!match) return { http: 'http', ws: 'ws', rest: text };
  const scheme = match[1].toLowerCase();
  return {
    http: scheme === 'ws' ? 'http' : scheme === 'wss' ? 'https' : scheme,
    ws: scheme === 'http' ? 'ws' : scheme === 'https' ? 'wss' : scheme,
    rest: match[2],
  };
}

/** Relay origin in any of its forms: http(s):// or ws(s)://, with or without a port. */
export function roomsUrl(base: string, game?: string): string {
  const { http, rest } = splitBase(base);
  return `${http}://${rest}/rooms${game ? `?game=${encodeURIComponent(game)}` : ''}`;
}

export function relayRoomUrl(base: string, query: RoomQuery): string {
  const { ws, rest } = splitBase(base);
  const params = [`role=${encodeURIComponent(query.role)}`, `game=${encodeURIComponent(query.game)}`];
  if (query.name) params.push(`name=${encodeURIComponent(query.name)}`);
  if (query.code) params.push(`code=${encodeURIComponent(query.code.toUpperCase())}`);
  return `${ws}://${rest}/room?${params.join('&')}`;
}

export interface FetchResponseLike {
  ok: boolean;
  status: number;
  json(): Promise<unknown>;
}

export type FetchLike = (url: string) => Promise<FetchResponseLike>;

function defaultFetch(): FetchLike {
  const fetchImpl = (globalThis as { fetch?: FetchLike }).fetch;
  if (!fetchImpl) throw new Error('fetch is not available in this environment');
  return fetchImpl;
}

/** Lists the rooms waiting for a guest; malformed rows are dropped, not trusted. */
export async function listRooms(base: string, game?: string, fetchImpl: FetchLike = defaultFetch()): Promise<RoomInfo[]> {
  const response = await fetchImpl(roomsUrl(base, game));
  if (!response.ok) throw new Error(`rooms: HTTP ${response.status}`);
  const data = await response.json();
  if (!Array.isArray(data)) throw new Error('rooms: expected a JSON array');
  const rooms: RoomInfo[] = [];
  for (const row of data) {
    if (!row || typeof row !== 'object') continue;
    const record = row as Record<string, unknown>;
    if (typeof record.code !== 'string' || record.code === '') continue;
    rooms.push({
      code: record.code,
      game: typeof record.game === 'string' ? record.game : null,
      name: typeof record.name === 'string' ? record.name : null,
    });
  }
  return rooms;
}

/** Control messages the relay itself sends; anything else is a peer payload. */
export type RelayControl =
  | { t: 'room'; code: string; peer: string | null }
  | { t: 'peer'; name: string }
  | { t: 'bye'; reason: string };

export function parseRelayControl(text: string): RelayControl | null {
  let value: unknown;
  try {
    value = JSON.parse(text);
  } catch {
    return null;
  }
  if (!value || typeof value !== 'object' || Array.isArray(value)) return null;
  const record = value as Record<string, unknown>;
  if (record.t === 'room' && typeof record.code === 'string') {
    return { t: 'room', code: record.code, peer: typeof record.peer === 'string' ? record.peer : null };
  }
  if (record.t === 'peer') return { t: 'peer', name: typeof record.name === 'string' ? record.name : '' };
  if (record.t === 'bye') return { t: 'bye', reason: typeof record.reason === 'string' ? record.reason : '' };
  return null;
}

export function describeRelayClose(code: number, reason = ''): string {
  if (code === 1000) {
    if (reason === 'peer-left') return 'the other player left the room';
    if (reason === 'expired') return 'the room expired';
    return reason ? `the room closed (${reason})` : 'the room closed';
  }
  const known: Record<number, string> = {
    1001: 'the relay went away',
    1006: 'the relay could not be reached',
    1008: 'the relay closed the connection: rate limit',
    1009: 'the relay closed the connection: bad frame',
    4400: 'the room belongs to another game',
    4404: 'no room with that code',
    4409: 'the room is full or the code is taken',
  };
  const message = known[code];
  if (message) return reason ? `${message} (${reason})` : message;
  return reason ? `the relay closed the room (${code}: ${reason})` : `the relay closed the room (${code})`;
}

/** The subset of a WebSocket the relay client needs; tests use an in-memory fake. */
export interface RelaySocket {
  send(text: string): void;
  close(code?: number, reason?: string): void;
  onopen?: () => void;
  onmessage?: (text: string) => void;
  onclose?: (code: number, reason: string) => void;
  onerror?: (message: string) => void;
}

export type RelaySocketFactory = (url: string) => RelaySocket;

/** Structural shape of the browser WebSocket used by the adapter below. */
export interface WebSocketEvent {
  data?: unknown;
  code?: number;
  reason?: string;
}

export interface WebSocketLike {
  send(data: string): void;
  close(code?: number, reason?: string): void;
  addEventListener(type: string, listener: (event: WebSocketEvent) => void): void;
}

/** Adapts a browser WebSocket to RelaySocket (tested with a fake WebSocket). */
export function socketFromWebSocket(ws: WebSocketLike): RelaySocket {
  const socket: RelaySocket = {
    send: (text) => ws.send(text),
    close: (code, reason) => ws.close(code, reason),
  };
  ws.addEventListener('open', () => socket.onopen?.());
  ws.addEventListener('message', (event) => {
    if (typeof event.data === 'string') socket.onmessage?.(event.data);
  });
  ws.addEventListener('close', (event) => socket.onclose?.(event.code ?? 1006, event.reason ?? ''));
  ws.addEventListener('error', () => socket.onerror?.('the relay connection failed'));
  return socket;
}

type WebSocketConstructor = new (url: string) => WebSocketLike;

export function browserSocket(url: string): RelaySocket {
  const ctor = (globalThis as { WebSocket?: WebSocketConstructor }).WebSocket;
  if (!ctor) throw new Error('WebSocket is not available in this environment');
  return socketFromWebSocket(new ctor(url));
}

export interface RoomRelayHandlers {
  onOpen?: () => void;
  onRoom?: (room: { code: string; peer: string | null }) => void;
  onPeer?: (name: string) => void;
  /** A peer payload (game message), forwarded verbatim by the relay. */
  onMessage?: (text: string) => void;
  onBye?: (reason: string) => void;
  onClose?: (close: { code: number; reason: string; message: string }) => void;
  onError?: (message: string) => void;
}

/** One room connection: host or guest, with the relay's control protocol. */
export class RoomRelay {
  private readonly socket: RelaySocket;
  private readonly handlers: RoomRelayHandlers;
  private roomCode: string | null = null;
  private peerName: string | null = null;
  private opened = false;
  private closing = false;
  private closed = false;

  constructor(url: string, handlers: RoomRelayHandlers = {}, factory: RelaySocketFactory = browserSocket) {
    this.handlers = handlers;
    this.socket = factory(url);
    this.socket.onopen = () => {
      if (this.closing || this.closed) return;
      this.opened = true;
      this.handlers.onOpen?.();
    };
    this.socket.onmessage = (text) => this.receive(text);
    this.socket.onclose = (code, reason) => this.finish(code, reason);
    this.socket.onerror = (message) => this.handlers.onError?.(message);
  }

  get code(): string | null { return this.roomCode; }
  get peer(): string | null { return this.peerName; }
  get open(): boolean { return this.opened && !this.closing && !this.closed; }

  send(text: string): boolean {
    if (!this.open) return false;
    this.socket.send(text);
    return true;
  }

  sendJson(message: unknown): boolean {
    const text = JSON.stringify(message);
    return text === undefined ? false : this.send(text);
  }

  close(): void {
    if (this.closing || this.closed) return;
    this.closing = true;
    this.socket.close(1000, 'left');
  }

  private receive(text: string): void {
    if (this.closed) return;
    const control = parseRelayControl(text);
    if (!control) {
      this.handlers.onMessage?.(text);
      return;
    }
    if (control.t === 'room') {
      this.roomCode = control.code;
      if (control.peer !== null) this.peerName = control.peer;
      this.handlers.onRoom?.({ code: control.code, peer: this.peerName });
    } else if (control.t === 'peer') {
      this.peerName = control.name;
      this.handlers.onPeer?.(control.name);
    } else {
      this.handlers.onBye?.(control.reason);
    }
  }

  private finish(code: number, reason: string): void {
    if (this.closed) return;
    this.closed = true;
    this.opened = false;
    this.handlers.onClose?.({ code, reason, message: describeRelayClose(code, reason) });
  }
}
