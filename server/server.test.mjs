import test from 'node:test';
import assert from 'node:assert/strict';
import { createServer } from './server.mjs';
import { acceptKey, decodeFrames, encodeFrame } from './ws.mjs';
import { Rooms } from './rooms.mjs';

test('accept key matches the RFC 6455 example', () => {
  assert.equal(acceptKey('dGhlIHNhbXBsZSBub25jZQ=='), 's3pPLMBiTxaQ9kYGzzhZRbK+xOo=');
});

test('a masked client frame decodes and a partial one waits', () => {
  const payload = Buffer.from('hola');
  const mask = Buffer.from([1, 2, 3, 4]);
  const masked = Buffer.from(payload.map((b, i) => b ^ mask[i & 3]));
  const frame = Buffer.concat([Buffer.from([0x81, 0x84]), mask, masked]);
  assert.equal(decodeFrames(frame).frames[0].data.toString(), 'hola');
  assert.equal(decodeFrames(frame.subarray(0, 5)).frames.length, 0);
  assert.throws(() => decodeFrames(Buffer.from([0x81, 0x01, 0x41])), /unmasked/);
  assert.equal(encodeFrame(1, 'hi').length, 4);
});

test('rooms: one guest, game must match, the room closes when a peer leaves', () => {
  const rooms = new Rooms(() => 0);
  const sent = [];
  const peer = (name) => ({ send: (t) => sent.push([name, t]), close: () => sent.push([name, 'closed']) });
  const host = peer('h');
  const { room } = rooms.open(host, { game: 'yugi', name: 'A' });
  assert.equal(room.code, 'AAAA');
  assert.equal(rooms.join(peer('x'), { code: 'aaaa', game: 'kaiba' }).error, 4400);
  assert.equal(rooms.join(peer('x'), { code: 'ZZZZ' }).error, 4404);
  const guest = peer('g');
  assert.ok(rooms.join(guest, { code: 'aaaa', game: 'yugi' }).room);
  assert.equal(rooms.join(peer('y'), { code: 'AAAA' }).error, 4409);
  assert.equal(rooms.open_list().length, 0);
  rooms.leave(room, host);
  assert.deepEqual(sent.filter(([n]) => n === 'g').map(([, t]) => t).includes('closed'), true);
  assert.equal(rooms.rooms.size, 0);
});

test('host and guest exchange messages through a real socket', async () => {
  const relay = createServer({ port: 0, discoveryPort: 0 });
  const port = await relay.listen();
  const open = (query) =>
    new Promise((resolve) => {
      const ws = new WebSocket(`ws://127.0.0.1:${port}/room?${query}`);
      const inbox = [];
      ws.onmessage = (e) => inbox.push(JSON.parse(e.data));
      ws.onopen = () => resolve({ ws, inbox });
    });
  const wait = (fn) => new Promise((r) => { const t = setInterval(() => fn() && (clearInterval(t), r()), 10); });

  const host = await open('role=host&game=yugi&name=Host');
  await wait(() => host.inbox.length > 0);
  const code = host.inbox[0].code;
  const list = await (await fetch(`http://127.0.0.1:${port}/rooms?game=yugi`)).json();
  assert.deepEqual(list, [{ code, game: 'yugi', name: 'Host' }]);

  const guest = await open(`role=guest&game=yugi&name=Guest&code=${code}`);
  await wait(() => host.inbox.some((m) => m.t === 'peer'));
  guest.ws.send(JSON.stringify({ t: 'act', n: 1 }));
  await wait(() => host.inbox.some((m) => m.t === 'act'));
  host.ws.send(JSON.stringify({ t: 'state', n: 2 }));
  await wait(() => guest.inbox.some((m) => m.t === 'state'));

  host.ws.close();
  await wait(() => guest.inbox.some((m) => m.t === 'bye'));
  guest.ws.close();
  await relay.close();
});

test('expire drops unjoined and idle rooms', () => {
  const rooms = new Rooms();
  const peer = () => ({ closed: null, send() {}, close(code) { this.closed = code; } });
  const lonely = rooms.open(peer(), { game: 'joey', name: 'a' }).room;
  const busy = rooms.open(peer(), { game: 'joey', name: 'b' }).room;
  rooms.join(peer(), { code: busy.code, game: 'joey', name: 'c' });
  busy.touched = Date.now() - 1000;
  lonely.created = Date.now() - 5000;
  assert.equal(rooms.expire(Date.now(), { waitMs: 2000, idleMs: 500 }), 2);
  assert.equal(rooms.rooms.size, 0);
});
