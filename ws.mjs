// Minimal RFC 6455 server side (text frames, ping/pong, close), no dependencies.
import { createHash } from 'node:crypto';

const GUID = '258EAFA5-E914-47DA-95CA-C5AB0DC85B11';
export const MAX_PAYLOAD = 64 * 1024;

export function acceptKey(key) {
  return createHash('sha1').update(key + GUID).digest('base64');
}

/** One unmasked server frame. */
export function encodeFrame(opcode, payload = Buffer.alloc(0)) {
  const body = Buffer.isBuffer(payload) ? payload : Buffer.from(payload);
  let head;
  if (body.length < 126) head = Buffer.from([0x80 | opcode, body.length]);
  else if (body.length < 65536) head = Buffer.from([0x80 | opcode, 126, body.length >> 8, body.length & 255]);
  else {
    head = Buffer.alloc(10);
    head[0] = 0x80 | opcode;
    head[1] = 127;
    head.writeBigUInt64BE(BigInt(body.length), 2);
  }
  return Buffer.concat([head, body]);
}

/**
 * Pulls complete frames out of [buffer]. Returns the frames and the unread rest.
 * Client frames must be masked; an oversize or unmasked frame throws.
 */
export function decodeFrames(buffer) {
  const frames = [];
  let at = 0;
  while (buffer.length - at >= 2) {
    const first = buffer[at];
    const second = buffer[at + 1];
    const masked = (second & 0x80) !== 0;
    let length = second & 0x7f;
    let offset = at + 2;
    if (length === 126) {
      if (buffer.length - offset < 2) break;
      length = buffer.readUInt16BE(offset);
      offset += 2;
    } else if (length === 127) {
      if (buffer.length - offset < 8) break;
      length = Number(buffer.readBigUInt64BE(offset));
      offset += 8;
    }
    if (!masked) throw new Error('unmasked client frame');
    if (length > MAX_PAYLOAD) throw new Error('frame too large');
    if (buffer.length - offset < 4 + length) break;
    const mask = buffer.subarray(offset, offset + 4);
    const data = Buffer.from(buffer.subarray(offset + 4, offset + 4 + length));
    for (let i = 0; i < data.length; i++) data[i] ^= mask[i & 3];
    frames.push({ fin: (first & 0x80) !== 0, opcode: first & 0x0f, data });
    at = offset + 4 + length;
  }
  return { frames, rest: buffer.subarray(at) };
}

export const OPCODE = { text: 1, close: 8, ping: 9, pong: 10 };
