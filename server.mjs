#!/usr/bin/env node
// Room relay for Power of Chaos crossplay: Android, browser and Godot clients meet here (LAN or online).
import http from 'node:http';
import dgram from 'node:dgram';
import { acceptKey, decodeFrames, encodeFrame, OPCODE } from './ws.mjs';
import { Rooms } from './rooms.mjs';

export const DEFAULT_PORT = 47830;
export const DISCOVERY_PORT = 47831;
export const PROBE = 'POC_RELAY_PROBE 1';

const MAX_PER_IP = 8; // simultaneous sockets from one address
const MAX_FRAMES_PER_SECOND = 120; // a duel sends a handful; anything above is abuse
const ROOM_WAIT_MS = 10 * 60 * 1000; // an unjoined room is dropped after this
const ROOM_IDLE_MS = 5 * 60 * 1000; // a joined room with no traffic is dropped after this

export function createServer({
  port = DEFAULT_PORT,
  discoveryPort = DISCOVERY_PORT,
  waitMs = ROOM_WAIT_MS,
  idleMs = ROOM_IDLE_MS,
} = {}) {
  const perIp = new Map();
  const rooms = new Rooms();
  const server = http.createServer((req, res) => {
    const url = new URL(req.url, 'http://x');
    res.setHeader('Access-Control-Allow-Origin', '*');
    if (url.pathname === '/rooms') {
      res.setHeader('Content-Type', 'application/json');
      res.end(JSON.stringify(rooms.open_list(url.searchParams.get('game') || undefined)));
    } else if (url.pathname === '/health') {
      res.end('ok');
    } else {
      res.statusCode = 404;
      res.end();
    }
  });

  server.on('upgrade', (req, socket) => {
    const url = new URL(req.url, 'http://x');
    const key = req.headers['sec-websocket-key'];
    if (url.pathname !== '/room' || !key) return socket.destroy();
    const ip = socket.remoteAddress;
    if ((perIp.get(ip) || 0) >= MAX_PER_IP) {
      socket.end('HTTP/1.1 429 Too Many Requests\r\nConnection: close\r\n\r\n');
      return;
    }
    perIp.set(ip, (perIp.get(ip) || 0) + 1);
    socket.once('close', () => {
      const left = (perIp.get(ip) || 1) - 1;
      if (left > 0) perIp.set(ip, left);
      else perIp.delete(ip);
    });
    socket.write(
      'HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n' +
        `Sec-WebSocket-Accept: ${acceptKey(key)}\r\n\r\n`,
    );
    const peer = {
      send: (text) => socket.writable && socket.write(encodeFrame(OPCODE.text, text)),
      close: (code = 1000, reason = '') => {
        if (socket.writable) {
          const body = Buffer.alloc(2 + Buffer.byteLength(reason));
          body.writeUInt16BE(code);
          body.write(reason, 2);
          socket.end(encodeFrame(OPCODE.close, body));
        }
      },
    };
    const query = Object.fromEntries(url.searchParams);
    const role = query.role === 'host' ? 'host' : 'guest';
    const opened = role === 'host' ? rooms.open(peer, query) : rooms.join(peer, query);
    if (opened.error) return peer.close(opened.error, 'rejected');
    const room = opened.room;
    if (role === 'host') peer.send(JSON.stringify({ t: 'room', code: room.code }));
    else {
      peer.send(JSON.stringify({ t: 'room', code: room.code, peer: room.name }));
      room.host.send(JSON.stringify({ t: 'peer', name: query.name || '' }));
    }

    let pending = Buffer.alloc(0);
    let windowStart = Date.now();
    let frames = 0;
    socket.on('data', (chunk) => {
      room.touched = Date.now();
      pending = Buffer.concat([pending, chunk]);
      let decoded;
      try {
        decoded = decodeFrames(pending);
      } catch {
        return peer.close(1009, 'bad frame');
      }
      pending = decoded.rest;
      for (const frame of decoded.frames) {
        if (room.touched - windowStart >= 1000) {
          windowStart = room.touched;
          frames = 0;
        }
        if (++frames > MAX_FRAMES_PER_SECOND) return peer.close(1008, 'rate limit');
        if (frame.opcode === OPCODE.text) rooms.other(room, peer)?.send(frame.data.toString('utf8'));
        else if (frame.opcode === OPCODE.ping) socket.write(encodeFrame(OPCODE.pong, frame.data));
        else if (frame.opcode === OPCODE.close) peer.close();
      }
    });
    const gone = () => rooms.leave(room, peer);
    socket.on('close', gone);
    socket.on('error', gone);
  });

  // LAN discovery: reply to a probe with where the relay listens, like the Android host responder.
  const udp = dgram.createSocket({ type: 'udp4', reuseAddr: true });
  udp.on('message', (message, remote) => {
    if (message.toString().trim() !== PROBE) return;
    const reply = JSON.stringify({ t: 'poc-relay', v: 1, port: server.address().port });
    udp.send(reply, remote.port, remote.address);
  });
  udp.on('error', () => {});
  const sweeper = setInterval(() => rooms.expire(Date.now(), { waitMs, idleMs }), 30_000);
  sweeper.unref();

  return {
    rooms,
    server,
    listen: () =>
      new Promise((resolve) => {
        server.listen(port, () => {
          udp.bind(discoveryPort);
          resolve(server.address().port);
        });
      }),
    close: () =>
      new Promise((resolve) => {
        try { udp.close(); } catch {}
        server.closeAllConnections();
        server.close(resolve);
      }),
  };
}

if (import.meta.url === `file://${process.argv[1].replace(/\\/g, '/')}` || process.argv[1]?.endsWith('server.mjs')) {
  const port = Number(process.env.PORT || DEFAULT_PORT);
  createServer({ port }).listen().then((p) => console.log(`Power of Chaos room relay on :${p}`));
}
