// Room bookkeeping: one host and one guest per room, messages relayed verbatim.
const ALPHABET = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';

export class Rooms {
  constructor(random = Math.random) {
    this.random = random;
    this.rooms = new Map();
  }

  code() {
    for (;;) {
      let code = '';
      for (let i = 0; i < 4; i++) code += ALPHABET[Math.floor(this.random() * ALPHABET.length)];
      if (!this.rooms.has(code)) return code;
    }
  }

  /** Opens a room for [host]; the host object needs `send(text)` and `close(code, reason)`. */
  open(host, { game, name, code }) {
    const wanted = code ? String(code).toUpperCase() : this.code();
    if (this.rooms.has(wanted)) return { error: 4409 };
    const room = { code: wanted, game, name, host, guest: null, created: Date.now(), touched: Date.now() };
    this.rooms.set(wanted, room);
    return { room };
  }

  join(guest, { code, game, name }) {
    const room = this.rooms.get(String(code || '').toUpperCase());
    if (!room) return { error: 4404 };
    if (room.guest) return { error: 4409 };
    if (game && game !== room.game) return { error: 4400 };
    room.guest = guest;
    room.guestName = name;
    return { room };
  }

  /** The other end of [peer] in [room], or null. */
  other(room, peer) {
    return room.host === peer ? room.guest : room.guest === peer ? room.host : null;
  }

  /** A peer left: the room closes and the survivor is told. */
  leave(room, peer) {
    if (this.rooms.get(room.code) !== room) return;
    this.rooms.delete(room.code);
    const survivor = this.other(room, peer);
    survivor?.send(JSON.stringify({ t: 'bye', reason: 'peer-left' }));
    survivor?.close(1000, 'peer-left');
  }

  /** Closes rooms that waited too long for a guest or sat idle; returns how many. */
  expire(now, { waitMs, idleMs }) {
    let closed = 0;
    for (const room of [...this.rooms.values()]) {
      const stale = room.guest ? now - room.touched > idleMs : now - room.created > waitMs;
      if (!stale) continue;
      this.rooms.delete(room.code);
      room.host.close(1000, 'expired');
      room.guest?.close(1000, 'expired');
      closed++;
    }
    return closed;
  }

  /** Rooms waiting for a guest, for the lobby list. */
  open_list(game) {
    return [...this.rooms.values()]
      .filter((room) => !room.guest && (!game || room.game === game))
      .map(({ code, game: g, name }) => ({ code, game: g, name }));
  }
}
