"""Minimal x86-32 interpreter used to replay Yugi_Pc.exe draw routines against a recording renderer.

Only the instructions the coin effect needs are implemented (capstone decodes, this executes). Needs
`pip install capstone pefile` and the original executable (YUGI_EXE overrides the default install path).
"""
import sys, math, struct, json, pefile, capstone
from capstone.x86 import *
import os
EXE = os.environ.get("YUGI_EXE", r"C:\Program Files (x86)\Konami\Yu-Gi-Oh! Power of Chaos\Yugi The Destiny\Yugi_Pc.exe")
pe = pefile.PE(EXE); BASE = pe.OPTIONAL_HEADER.ImageBase
IMG = pe.get_memory_mapped_image()
md = capstone.Cs(capstone.CS_ARCH_X86, capstone.CS_MODE_32); md.detail = True
M32 = 0xffffffff
LO = {'al':'eax','bl':'ebx','cl':'ecx','dl':'edx'}
SET_TO_J = {"sete": "je", "setne": "jne", "setl": "jl", "setle": "jle",
            "setg": "jg", "setge": "jge", "sets": "js", "setns": "jns",
            "setb": "jb", "setae": "jae"}
def s32(v): v &= M32; return v - (1 << 32) if v & 0x80000000 else v
class Emu:
    def __init__(s):
        s.mem = {}            # sparse overrides: addr -> byte
        s.r = {n: 0 for n in "eax ebx ecx edx esi edi ebp esp".split()}
        s.zf = s.sf = s.of = s.cf = 0
        s.stubs = {}          # addr -> (name, nargs, handler)
        s.log = []
        s.cache = {}
    def rb(s, a):
        if a in s.mem: return s.mem[a]
        o = a - BASE
        if 0 <= o < len(IMG): return IMG[o]
        return 0
    def rd(s, a): return sum(s.rb(a + i) << (8 * i) for i in range(4))
    def wd(s, a, v):
        for i in range(4): s.mem[a + i] = (v >> (8 * i)) & 0xff
    def push(s, v): s.r["esp"] = (s.r["esp"] - 4) & M32; s.wd(s.r["esp"], v & M32)
    def pop(s): v = s.rd(s.r["esp"]); s.r["esp"] = (s.r["esp"] + 4) & M32; return v
    def ea(s, op):
        m = op.mem; a = m.disp
        if m.base: a += s.r[md.reg_name(m.base)]
        if m.index: a += s.r[md.reg_name(m.index)] * m.scale
        return a & M32
    def get(s, op):
        if op.type == X86_OP_REG:
            n = md.reg_name(op.reg)
            if n in LO: return s.r[LO[n]] & 0xff
            return s.r[n]
        if op.type == X86_OP_IMM: return op.imm & M32
        if op.type == X86_OP_MEM: return s.rd(s.ea(op))
        raise Exception("op")
    def put(s, op, v):
        v &= M32
        if op.type == X86_OP_REG:
            n = md.reg_name(op.reg)
            if n in LO: s.r[LO[n]] = (s.r[LO[n]] & ~0xff) | (v & 0xff)
            else: s.r[n] = v
        else: s.wd(s.ea(op), v)
    def fl(s, res, of=0, cf=0):
        res &= M32; s.zf = int(res == 0); s.sf = res >> 31; s.of = of; s.cf = cf
    def decode(s, a):
        if a not in s.cache:
            off = a - BASE
            s.cache[a] = next(md.disasm(IMG[off:off + 16], a))
        return s.cache[a]
    def cond(s, m):
        z, sf, of, cf = s.zf, s.sf, s.of, s.cf
        return {"jle": z or sf != of, "jl": sf != of, "jge": sf == of, "jg": (not z) and sf == of,
                "jne": not z, "je": z, "jns": not sf, "js": sf, "jmp": 1, "jb": cf, "jae": not cf}[m]
    def call(s, addr, args, ecx=None, ret=0xdead0000):
        for a in reversed(args): s.push(a)
        if ecx is not None: s.r["ecx"] = ecx
        s.push(ret); s.run(addr, ret)
    def run(s, eip, stop, maxn=200000):
        n = 0
        while eip != stop:
            n += 1; assert n < maxn
            if eip in s.stubs:
                name, nargs, fn = s.stubs[eip]
                ret = s.pop(); args = [s.pop() for _ in range(nargs)]
                fn(s, name, args); eip = ret; continue
            i = s.decode(eip); m = i.mnemonic; ops = i.operands; nxt = i.address + i.size
            R = s.r
            if m == "mov": s.put(ops[0], s.get(ops[1]))
            elif m == "lea": s.put(ops[0], s.ea(ops[1]))
            elif m == "push": s.push(s.get(ops[0]))
            elif m == "pop": s.put(ops[0], s.pop())
            elif m in ("adc", "sbb"):
                a, b = s.get(ops[0]), s.get(ops[1])
                cin = s.cf
                r = a + b + cin if m == "adc" else a - b - cin
                of = ((a ^ r) & (b ^ r)) >> 31 & 1
                cf = (r >> 32 & 1) if m == "adc" else int(a < b + cin)
                s.fl(r, of, cf)
                if m != "cmp": s.put(ops[0], r)
            elif m in ("add", "sub", "cmp"):
                a, b = s.get(ops[0]), s.get(ops[1])
                if m == "add": r = a + b; of = ((a ^ r) & (b ^ r)) >> 31 & 1; cf = r >> 32 & 1
                else: r = a - b; of = ((a ^ b) & (a ^ r)) >> 31 & 1; cf = int(a < b)
                s.fl(r, of, cf)
                if m != "cmp": s.put(ops[0], r)
            elif m in ("and", "or", "xor", "test"):
                a, b = s.get(ops[0]), s.get(ops[1])
                r = a & b if m in ("and", "test") else (a | b if m == "or" else a ^ b)
                s.fl(r)
                if m != "test": s.put(ops[0], r)
            elif m in ("inc", "dec"):
                a = s.get(ops[0]); r = a + (1 if m == "inc" else -1); cf = s.cf; s.fl(r, 0, cf); s.put(ops[0], r)
            elif m == "neg": a = s.get(ops[0]); r = -s32(a); s.fl(r); s.put(ops[0], r)
            elif m == "shl": c = s.get(ops[1]) & 31; r = s.get(ops[0]) << c; s.fl(r); s.put(ops[0], r)
            elif m == "sar": c = s.get(ops[1]) & 31; r = s32(s.get(ops[0])) >> c; s.fl(r); s.put(ops[0], r)
            elif m == "cdq": R["edx"] = M32 if R["eax"] & 0x80000000 else 0
            elif m == "idiv":
                d = s32(s.get(ops[0])); n_ = s32(R["eax"]) if True else 0
                q = abs(n_) // abs(d) * (1 if (n_ < 0) == (d < 0) else -1); rem = n_ - q * d
                R["eax"] = q & M32; R["edx"] = rem & M32
            elif m == "imul":
                if len(ops) == 3: r = s32(s.get(ops[1])) * s32(s.get(ops[2]))
                else: r = s32(s.get(ops[0])) * s32(s.get(ops[1]))
                s.put(ops[0], r); s.fl(r)
            elif m == "call":
                s.push(nxt)
                eip = s.get(ops[0]) if ops[0].type != X86_OP_IMM else ops[0].imm
                continue
            elif m == "ret":
                n_ = ops[0].imm if ops else 0
                eip = s.pop(); R["esp"] = (R["esp"] + n_) & M32; continue
            elif m.startswith("j"):
                if s.cond(m): eip = ops[0].imm; continue
            elif m == "nop": pass
            elif m in SET_TO_J: s.put(ops[0], int(s.cond(SET_TO_J[m])))
            elif m in ("movsx", "movzx"):
                src = s.get(ops[1]); width = ops[1].size
                if m == "movzx": val = src & ((1 << (width * 8)) - 1)
                else:
                    mask = (1 << (width * 8)) - 1
                    v = src & mask
                    val = v - (1 << (width * 8)) if v & (1 << (width * 8 - 1)) else v
                s.put(ops[0], val)
            else: raise Exception(f"unhandled {m} {i.op_str} @ {i.address:x}")
            eip = nxt
