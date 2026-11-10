'use strict';

// Rebuild the hook script cleanly. Frame capture + input helpers for parity.
const opts = { out: 'C:\\captures', minPixels: 20000, maxFrames: 60, latest: true };
let frameNo = 0;
let skipped = 0;

function resolveExport(moduleName, exportName) {
  let mod = null;
  try { mod = Process.getModuleByName(moduleName); }
  catch (e) { mod = Module.load(moduleName); }
  if (mod && typeof mod.getExportByName === 'function') return mod.getExportByName(exportName);
  return Module.getExportByName(moduleName, exportName);
}

function writeRaw(path, buffer) {
  const f = new File(path, 'wb');
  try { f.write(buffer); f.flush(); } finally { f.close(); }
}

function readChunked(base, size) {
  const out = new Uint8Array(size);
  const CHUNK = 1 << 16;
  for (let off = 0; off < size; off += CHUNK) {
    const n = Math.min(CHUNK, size - off);
    try {
      const part = base.add(off).readByteArray(n);
      if (part === null) continue;
      out.set(new Uint8Array(part), off);
    } catch (e) { }
  }
  return out;
}

function toBGRA(raw, w, h, bpp, bmi, biHeight) {
  const out = new Uint8Array(w * h * 4);
  const bottomUp = biHeight > 0;
  const stride = ((w * bpp + 31) >> 5) << 2;
  let palette = null;
  if (bpp <= 8) {
    const biSize = bmi.readU32();
    const used = bmi.add(32).readU32();
    const count = used > 0 ? used : (1 << bpp);
    palette = new Uint8Array(bmi.add(14 + biSize).readByteArray(count * 4) || new ArrayBuffer(count * 4));
  }
  for (let y = 0; y < h; y++) {
    const sy = bottomUp ? h - 1 - y : y;
    const srow = sy * stride;
    const drow = y * w * 4;
    for (let x = 0; x < w; x++) {
      const d = drow + x * 4;
      let b, g, r;
      if (bpp === 32) { const s = srow + x * 4; b = raw[s]; g = raw[s+1]; r = raw[s+2]; }
      else if (bpp === 24) { const s = srow + x * 3; b = raw[s]; g = raw[s+1]; r = raw[s+2]; }
      else if (bpp === 16) { const s = srow + x*2; const v = raw[s] | (raw[s+1]<<8); r = ((v>>11)&0x1f)*255/31|0; g = ((v>>5)&0x3f)*255/63|0; b = (v&0x1f)*255/31|0; }
      else if (bpp === 8) { const p = raw[srow+x]*4; b = palette[p]; g = palette[p+1]; r = palette[p+2]; }
      else { b = g = r = 0; }
      out[d] = b; out[d+1] = g; out[d+2] = r; out[d+3] = 255;
    }
  }
  return out;
}

function main() {
  const addr = resolveExport('gdi32.dll', 'SetDIBitsToDevice');
  Interceptor.attach(addr, {
    onEnter(args) {
      if (frameNo >= opts.maxFrames) return;
      const xDest = args[1].toInt32();
      const yDest = args[2].toInt32();
      const w = args[3].toUInt32();
      const h = args[4].toUInt32();
      const bits = args[9];
      const bmi = args[10];
      if (w === 0 || h === 0) return;
      if (bits.isNull() || bmi.isNull()) return;
      const biHeight = bmi.add(8).readS32();
      const bpp = bmi.add(14).readU16();
      const compression = bmi.add(16).readU32();
      if (w * h < opts.minPixels) { if (skipped < 40) { send({ type: 'skip', width: w, height: h, pixels: w*h, x: xDest, y: yDest }); skipped++; } return; }
      if (compression !== 0) { if (skipped < 40) { send({ type: 'skip', width: w, height: h, compression: compression }); skipped++; } return; }
      const stride = ((w * bpp + 31) >> 5) << 2;
      const name = 'f' + String(frameNo).padStart(5, '0') + '_' + w + 'x' + h;
      let bgra;
      try { const raw = readChunked(bits, stride * h); bgra = toBGRA(raw, w, h, bpp, bmi, biHeight); }
      catch (e) { send({ type: 'error', message: 'read failed: ' + e.message }); return; }
      try { writeRaw(opts.out + '\\' + name + '.bgra', bgra); if (opts.latest) writeRaw(opts.out + '\\latest.bgra', bgra); }
      catch (e) { send({ type: 'error', message: 'write failed: ' + e.message }); return; }
      send({ type: 'frame', index: frameNo, file: name + '.bgra', x: xDest, y: yDest, width: w, height: h, bpp: bpp, stride: stride, sourceBottomUp: biHeight > 0, pixels: w * h });
      frameNo++;
    }
  });
  send({ type: 'ready', out: opts.out, minPixels: opts.minPixels, maxFrames: opts.maxFrames });
}

function probeModuleOffset(va) {
  const mod = Process.getModuleByName('Yugi_Pc.exe');
  return mod.base.add(va - 0x400000);
}

// ---- state probes ----
const inprobe = { attached: false, counts: {} };
const listprobe = { attached: false, hits: [] };
const clickprobe = { attached: false, hits: [] };
let lastEcx = null;

function U() {
  const m = Module.load('user32.dll');
  return {
    FindWindowW: new NativeFunction(m.getExportByName('FindWindowW'), 'pointer', ['pointer', 'pointer']),
    SetForegroundWindow: new NativeFunction(m.getExportByName('SetForegroundWindow'), 'bool', ['pointer']),
    ClientToScreen: new NativeFunction(m.getExportByName('ClientToScreen'), 'bool', ['pointer', 'pointer']),
    SetCursorPos: new NativeFunction(m.getExportByName('SetCursorPos'), 'bool', ['int', 'int']),
    mouse_event: new NativeFunction(m.getExportByName('mouse_event'), 'void', ['uint32', 'uint32', 'uint32', 'uint32', 'pointer']),
    keybd_event: new NativeFunction(m.getExportByName('keybd_event'), 'void', ['uint8', 'uint8', 'uint32', 'pointer']),
    GetClientRect: new NativeFunction(m.getExportByName('GetClientRect'), 'bool', ['pointer', 'pointer']),
    GetDC: new NativeFunction(m.getExportByName('GetDC'), 'pointer', ['pointer']),
    ReleaseDC: new NativeFunction(m.getExportByName('ReleaseDC'), 'int', ['pointer', 'pointer']),
  };
}
let _u = null;
function user32() { if (!_u) _u = U(); return _u; }

function G() {
  const m = Module.load('gdi32.dll');
  return {
    CreateCompatibleDC: new NativeFunction(m.getExportByName('CreateCompatibleDC'), 'pointer', ['pointer']),
    CreateDIBSection: new NativeFunction(m.getExportByName('CreateDIBSection'), 'pointer', ['pointer', 'pointer', 'uint32', 'pointer', 'pointer', 'uint32']),
    SelectObject: new NativeFunction(m.getExportByName('SelectObject'), 'pointer', ['pointer', 'pointer']),
    BitBlt: new NativeFunction(m.getExportByName('BitBlt'), 'bool', ['pointer', 'int', 'int', 'int', 'int', 'pointer', 'int', 'int', 'uint32']),
    DeleteObject: new NativeFunction(m.getExportByName('DeleteObject'), 'bool', ['pointer']),
    DeleteDC: new NativeFunction(m.getExportByName('DeleteDC'), 'bool', ['pointer']),
  };
}
let _g = null;
function gdi32() { if (!_g) _g = G(); return _g; }

function findHwnd() {
  const u = user32();
  const title = Memory.allocUtf16String('Yu-Gi-Oh! Power of Chaos');
  let h = u.FindWindowW(ptr(0), title);
  return h;
}

function forceForeground(h) {
  const u = user32();
  try { u.SetForegroundWindow(h); } catch (e) {}
  return true;
}

function sleepMs(ms) { const t0 = Date.now(); while (Date.now() - t0 < ms) { } }

rpc.exports = {
  configure(options) { Object.assign(opts, options || {}); return opts; },
  start() { main(); return true; },
  status() { return { frames: frameNo, out: opts.out }; },
  focus() {
    const h = findHwnd();
    if (h.isNull()) return { hwnd: '0', foreground: false };
    return { hwnd: h.toString(), foreground: forceForeground(h) };
  },
  click(x, y) {
    const h = findHwnd();
    if (h.isNull()) return false;
    const u = user32();
    forceForeground(h);
    const pt = Memory.alloc(8);
    pt.writeS32(x); pt.add(4).writeS32(y);
    u.ClientToScreen(h, pt);
    u.SetCursorPos(pt.readS32(), pt.add(4).readS32());
    sleepMs(200);
    u.mouse_event(0x0002, 0, 0, 0, ptr(0));
    sleepMs(80);
    u.mouse_event(0x0004, 0, 0, 0, ptr(0));
    return { x: x, y: y };
  },
  press(x, y, ms) {
    const h = findHwnd();
    if (h.isNull()) return false;
    const u = user32();
    forceForeground(h);
    const pt = Memory.alloc(8);
    pt.writeS32(x); pt.add(4).writeS32(y);
    u.ClientToScreen(h, pt);
    u.SetCursorPos(pt.readS32(), pt.add(4).readS32());
    sleepMs(300);
    u.mouse_event(0x0002, 0, 0, 0, ptr(0));
    sleepMs(ms || 900);
    u.mouse_event(0x0004, 0, 0, 0, ptr(0));
    return { x: x, y: y, ms: ms };
  },
  rclick(x, y) {
    const h = findHwnd();
    if (h.isNull()) return false;
    const u = user32();
    forceForeground(h);
    const pt = Memory.alloc(8);
    pt.writeS32(x); pt.add(4).writeS32(y);
    u.ClientToScreen(h, pt);
    u.SetCursorPos(pt.readS32(), pt.add(4).readS32());
    sleepMs(200);
    u.mouse_event(0x0008, 0, 0, 0, ptr(0));
    sleepMs(80);
    u.mouse_event(0x0010, 0, 0, 0, ptr(0));
    return { x: x, y: y };
  },
  dclick(x, y) {
    const h = findHwnd();
    if (h.isNull()) return false;
    const u = user32();
    forceForeground(h);
    const pt = Memory.alloc(8);
    pt.writeS32(x); pt.add(4).writeS32(y);
    u.ClientToScreen(h, pt);
    u.SetCursorPos(pt.readS32(), pt.add(4).readS32());
    for (let i = 0; i < 2; i++) {
      sleepMs(120);
      u.mouse_event(0x0002, 0, 0, 0, ptr(0));
      sleepMs(60);
      u.mouse_event(0x0004, 0, 0, 0, ptr(0));
    }
    return { x: x, y: y };
  },
  drag(x1, y1, x2, y2, holdMs) {
    const h = findHwnd();
    if (h.isNull()) return false;
    const u = user32();
    forceForeground(h);
    const pt = Memory.alloc(8);
    pt.writeS32(x1); pt.add(4).writeS32(y1);
    u.ClientToScreen(h, pt);
    u.SetCursorPos(pt.readS32(), pt.add(4).readS32());
    sleepMs(250);
    u.mouse_event(0x0002, 0, 0, 0, ptr(0));
    const steps = 12;
    for (let i = 1; i <= steps; i++) {
      const xi = Math.round(x1 + (x2 - x1) * i / steps);
      const yi = Math.round(y1 + (y2 - y1) * i / steps);
      const p2 = Memory.alloc(8);
      p2.writeS32(xi); p2.add(4).writeS32(yi);
      u.ClientToScreen(h, p2);
      u.SetCursorPos(p2.readS32(), p2.add(4).readS32());
      sleepMs(30);
    }
    sleepMs(holdMs || 400);
    u.mouse_event(0x0004, 0, 0, 0, ptr(0));
    return { from: [x1, y1], to: [x2, y2], hold: holdMs };
  },
  move(x, y) {
    const h = findHwnd();
    if (h.isNull()) return false;
    const u = user32();
    const pt = Memory.alloc(8);
    pt.writeS32(x); pt.add(4).writeS32(y);
    u.ClientToScreen(h, pt);
    u.SetCursorPos(pt.readS32(), pt.add(4).readS32());
    return { x: x, y: y };
  },
  key(vk) {
    const h = findHwnd();
    if (h.isNull()) return false;
    const u = user32();
    forceForeground(h);
    u.keybd_event(vk & 0xff, 0, 0, ptr(0));
    sleepMs(120);
    u.keybd_event(vk & 0xff, 0, 2, ptr(0));
    return { vk: vk, foreground: true };
  },
  modclick(x, y, vk) {
    const h = findHwnd();
    if (h.isNull()) return false;
    const u = user32();
    forceForeground(h);
    const pt = Memory.alloc(8);
    pt.writeS32(x); pt.add(4).writeS32(y);
    u.ClientToScreen(h, pt);
    u.SetCursorPos(pt.readS32(), pt.add(4).readS32());
    sleepMs(200);
    u.keybd_event(vk & 0xff, 0, 0, ptr(0));
    sleepMs(120);
    u.mouse_event(0x0002, 0, 0, 0, ptr(0));
    sleepMs(80);
    u.mouse_event(0x0004, 0, 0, 0, ptr(0));
    sleepMs(120);
    u.keybd_event(vk & 0xff, 0, 2, ptr(0));
    return { x: x, y: y, vk: vk };
  },
  postmove(x, y) {
    const h = findHwnd();
    if (h.isNull()) return false;
    const u = user32();
    // ensure PostMessageW exists
    if (!u.PostMessageW) {
      const m = Module.load('user32.dll');
      u.PostMessageW = new NativeFunction(m.getExportByName('PostMessageW'), 'bool', ['pointer', 'uint32', 'pointer', 'pointer']);
    }
    const lParam = ((y & 0xffff) << 16) | (x & 0xffff);
    const ok = u.PostMessageW(h, 0x0200, ptr(0), ptr(lParam));
    return { posted: ok, x: x, y: y };
  },
  wheel(x, y, delta) {
    const h = findHwnd();
    if (h.isNull()) return false;
    const u = user32();
    forceForeground(h);
    const pt = Memory.alloc(8);
    pt.writeS32(x); pt.add(4).writeS32(y);
    u.ClientToScreen(h, pt);
    u.SetCursorPos(pt.readS32(), pt.add(4).readS32());
    sleepMs(200);
    // MOUSEEVENTF_WHEEL; dwData is the signed rotation amount (multiples
    // of 120); the NativeFunction ABI takes it as uint32.
    u.mouse_event(0x0800, 0, 0, (delta | 0) >>> 0, ptr(0));
    return { x: x, y: y, delta: delta };
  },
  shot(path) {
    // Capture the game window's client area with GDI (BitBlt into a
    // top-down 32bpp DIB). Unlike the SetDIBitsToDevice dump, this works
    // even when the screen is static and no new blit is coming, so a
    // named snapshot can be taken at any point of a scripted session.
    const h = findHwnd();
    if (h.isNull()) return { ok: false, why: 'no hwnd' };
    const u = user32();
    const g = gdi32();
    forceForeground(h);
    const rect = Memory.alloc(16);
    u.GetClientRect(h, rect);
    // RECT layout: left, top, right, bottom (not width/height).
    const w = rect.add(8).readS32() - rect.readS32();
    const hh = rect.add(12).readS32() - rect.add(4).readS32();
    if (w <= 0 || hh <= 0) return { ok: false, why: 'empty client rect' };
    const hdcWin = u.GetDC(h);
    const hdcMem = g.CreateCompatibleDC(hdcWin);
    const bmi = Memory.alloc(44);
    bmi.writeU32(40);           // biSize
    bmi.add(4).writeS32(w);     // biWidth
    bmi.add(8).writeS32(-hh);   // biHeight < 0 = top-down rows
    bmi.add(12).writeU16(1);    // biPlanes
    bmi.add(14).writeU16(32);   // biBitCount
    bmi.add(16).writeU32(0);    // BI_RGB
    const ppv = Memory.alloc(8);
    const hbm = g.CreateDIBSection(hdcMem, bmi, 0, ppv, ptr(0), 0);
    if (hbm.isNull()) {
      g.DeleteDC(hdcMem);
      u.ReleaseDC(h, hdcWin);
      return { ok: false, why: 'CreateDIBSection failed' };
    }
    g.SelectObject(hdcMem, hbm);
    g.BitBlt(hdcMem, 0, 0, w, hh, hdcWin, 0, 0, 0x00cc0020); // SRCCOPY
    const px = readChunked(ppv.readPointer(), w * hh * 4);
    writeRaw(path, px);
    g.DeleteObject(hbm);
    g.DeleteDC(hdcMem);
    u.ReleaseDC(h, hdcWin);
    return { ok: true, width: w, height: hh, file: path };
  },

  // ---- probes ----
  probeInput() {
    if (inprobe.attached) return { counts: inprobe.counts };
    const fn = probeModuleOffset(0x538710);
    Interceptor.attach(fn, {
      onEnter(args) { this.idx = args[0].toInt32(); },
      onLeave(ret) {
        if ((ret.toInt32() & 0xff) !== 0) {
          inprobe.counts[this.idx] = (inprobe.counts[this.idx] || 0) + 1;
        }
      },
    });
    inprobe.attached = true;
    return { fn: fn.toString() };
  },
  inputHits() { return { counts: inprobe.counts }; },
  inputClear() { inprobe.counts = {}; return true; },

  hookList() {
    if (listprobe.attached) return { hits: listprobe.hits };
    const mod = Process.getModuleByName('Yugi_Pc.exe');
    const base = mod.base;
    const end = base.add(mod.size);
    const out = {};
    for (const g of [0x5af818, 0x5af81c]) {
      const steps = {};
      try {
        const obj = probeModuleOffset(g).readPointer();
        steps.obj = obj.toString();
        if (obj.isNull()) { out[g.toString(16)] = steps; continue; }
        const mgr = obj.add(0xac).readPointer();
        steps.mgr = mgr.toString();
        if (mgr.isNull()) { out[g.toString(16)] = steps; continue; }
        const fn = mgr.add(0x24).readPointer();
        steps.fn = fn.toString();
        const inModule = fn.compare(base) >= 0 && fn.compare(end) < 0;
        steps.inModule = inModule;
        if (inModule) {
          Interceptor.attach(fn, {
            onEnter(args) {
              if (listprobe.hits.length < 400) {
                listprobe.hits.push({
                  list: g.toString(16),
                  ecx: this.context.ecx.toString(),
                  a0: args[0].toInt32(),
                  a1: args[1].toInt32(),
                  bt: Thread.backtrace(this.context, Backtracer.ACCURATE).map(DebugSymbol.fromAddress).map(x => x.toString()).slice(0, 8),
                });
              }
            },
          });
          steps.attached = true;
        }
      } catch (e) { steps.err = e.message; }
      out[g.toString(16)] = steps;
    }
    listprobe.attached = true;
    return out;
  },
  listHits() { return { hits: listprobe.hits }; },
  listClear() { listprobe.hits = []; return true; },

  hookClick() {
    if (clickprobe.attached) return { hits: clickprobe.hits };
    const fn = probeModuleOffset(0x45a7d0);
    Interceptor.attach(fn, {
      onEnter(args) {
        const ec = this.context.ecx;
        const read = (off) => { try { return ec.add(off).readS32(); } catch (e) { return 'err'; } };
        clickprobe.hits.push({
          ecx: ec.toString(),
          f96c: read(0x96c), fcac: read(0xcac), f224: read(0x224),
          f018: read(0x18), f1cc: read(0x1cc), fcc4: read(0xcc4), fcc0: read(0xcc0),
        });
        if (clickprobe.hits.length > 50) clickprobe.hits.shift();
      },
    });
    clickprobe.attached = true;
    return { fn: fn.toString() };
  },
  clickHits() { return { hits: clickprobe.hits }; },
  clickClear() { clickprobe.hits = []; return true; },

  peek(va, len) {
    try {
      const b = new Uint8Array(probeModuleOffset(va).readByteArray(len));
      const dwords = [];
      for (let i = 0; i + 4 <= len; i += 4) {
        dwords.push(((b[i] | (b[i+1] << 8) | (b[i+2] << 16) | (b[i+3] << 24)) >>> 0).toString(16));
      }
      return { va: va, dwords: dwords };
    } catch (e) { return { va: va, err: e.message }; }
  },
  peekPtr(va, len) {
    try {
      const p = probeModuleOffset(va).readPointer();
      const b = new Uint8Array(p.readByteArray(len));
      const dwords = [];
      for (let i = 0; i + 4 <= len; i += 4) {
        dwords.push(((b[i] | (b[i+1] << 8) | (b[i+2] << 16) | (b[i+3] << 24)) >>> 0).toString(16));
      }
      return { ptr: p.toString(), dwords: dwords };
    } catch (e) { return { err: e.message }; }
  },
};
