"""Capability audit for the parity pipeline.

Answers one question before adopting any tool: what does this machine have,
and what does the shipped binary actually need?

The renderer verdict is derived from the executable's own import table, read
as raw PE bytes (no execution, no Ghidra, no third-party module). Verified for
Yugi the Destiny (sha256 1e5d81b1...664c): the static imports are kernel32,
user32, gdi32, advapi32, ole32, oleaut32, winmm and msacm32, and the only
pixel path is ``CreateDIBSection`` + ``SetDIBitsToDevice``. There is no
``ddraw``/``d3d8``/``d3d9``/``opengl32`` import, so an OpenGL-or-D3D frame
tracer (apitrace) captures nothing here, while a GDI hook sees every frame.

Usage::

    python -m parity.probe                 # human table
    python -m parity.probe --json           # machine readable

Reads only: the target is never executed.
"""

from __future__ import annotations

import json
import os
import shutil
import struct
import sys
from pathlib import Path

DEFAULT_EXE = (
    r"C:\Program Files (x86)\Konami\Yu-Gi-Oh! Power of Chaos"
    r"\Yugi The Destiny\Yugi_Pc.exe"
)

# Functions whose presence proves the frame path, per renderer family.
GL_FUNCS = {"wglCreateContext", "wglMakeCurrent", "glBegin", "glDrawArrays", "glTexImage2D"}
D3D_DLLS = ("ddraw.dll", "d3d8.dll", "d3d9.dll", "d3d10.dll", "d3d11.dll", "d3d12.dll")
GL_DLLS = ("opengl32.dll", "glu32.dll")
GDI_FUNCS = {"SetDIBitsToDevice", "StretchDIBits", "BitBlt", "StretchBlt"}

# Tooling the pipeline can actually use, with the objective each one serves.
TOOLS = {
    "python": "script tables, corpus tooling, capture/compare harness",
    "ffmpeg": "raw BGRA frame -> PNG; audio format conversion",
    "ffprobe": "inspect extracted wave/voice assets",
    "adb": "port screenshots from the device (golden corpus)",
    "git": "capture provenance (branch + sha)",
    "rea": "static analysis: imports, xrefs, decompile",
    "frida": "runtime hooking (GDI frame dump, deck array, system.dat I/O)",
    "apitrace": "OpenGL/D3D9+ frame trace (useless for this GDI renderer)",
}


def _rva_to_offset(rva: int, sections: list[tuple[int, int, int, int]]) -> int:
    """Map an RVA to a file offset using the section table."""
    for virt_addr, virt_size, raw_ptr, raw_size in sections:
        span = max(virt_size, raw_size)
        if virt_addr <= rva < virt_addr + span:
            return raw_ptr + (rva - virt_addr)
    raise ValueError(f"RVA 0x{rva:x} is not inside any section")


def read_imports(path: str | os.PathLike[str]) -> dict[str, list[str]]:
    """Return ``{dll_name: [function_name, ...]}`` for a PE32/PE32+ image."""
    data = Path(path).read_bytes()
    if data[:2] != b"MZ":
        raise ValueError(f"{path}: not an MZ image")
    pe = struct.unpack_from("<I", data, 0x3C)[0]
    if data[pe : pe + 4] != b"PE\0\0":
        raise ValueError(f"{path}: missing PE signature")
    coff = pe + 4
    num_sections = struct.unpack_from("<H", data, coff + 2)[0]
    opt_size = struct.unpack_from("<H", data, coff + 16)[0]
    opt = coff + 20
    magic = struct.unpack_from("<H", data, opt)[0]
    if magic == 0x10B:
        dir_off = opt + 96
    elif magic == 0x20B:
        dir_off = opt + 112
    else:
        raise ValueError(f"{path}: unknown optional-header magic 0x{magic:x}")

    sections: list[tuple[int, int, int, int]] = []
    sec = opt + opt_size
    for i in range(num_sections):
        base = sec + i * 40
        virt_size, virt_addr, raw_size, raw_ptr = struct.unpack_from("<IIII", data, base + 8)
        sections.append((virt_addr, virt_size, raw_ptr, raw_size))

    imp_rva, imp_size = struct.unpack_from("<II", data, dir_off + 8)
    if imp_rva == 0:
        return {}

    out: dict[str, list[str]] = {}
    desc = _rva_to_offset(imp_rva, sections)
    while True:
        oft, _ts, _fwd, name_rva, ft = struct.unpack_from("<IIIII", data, desc)
        if oft == 0 and name_rva == 0 and ft == 0:
            break
        name_off = _rva_to_offset(name_rva, sections)
        dll = data[name_off : data.index(b"\0", name_off)].decode("ascii", "replace")
        thunk_rva = oft or ft
        thunk_off = _rva_to_offset(thunk_rva, sections)
        funcs: list[str] = []
        while True:
            entry = struct.unpack_from("<I", data, thunk_off)[0]
            if entry == 0:
                break
            if entry & 0x80000000:
                funcs.append(f"ordinal_{entry & 0xFFFF}")
            else:
                hint_off = _rva_to_offset(entry, sections)
                fname_off = hint_off + 2
                funcs.append(
                    data[fname_off : data.index(b"\0", fname_off)].decode("ascii", "replace")
                )
            thunk_off += 4
        out[dll] = funcs
        desc += 20
    return out


def classify_renderer(imports: dict[str, list[str]]) -> dict[str, object]:
    """Decide which frame tracer can observe this binary.

    Pure function so the rule is testable without the shipped executable.
    """
    dlls = {d.lower() for d in imports}
    funcs = {f for fs in imports.values() for f in fs}
    evidence: list[str] = []

    d3d = sorted(d for d in dlls if d in D3D_DLLS)
    if d3d:
        evidence.extend(d3d)
        api = "d3d"
    elif any(f in funcs for f in GL_FUNCS) or any(d in dlls for d in GL_DLLS):
        evidence.extend(sorted(funcs & GL_FUNCS) or [d for d in dlls if d in GL_DLLS])
        api = "opengl"
    elif any(f in funcs for f in GDI_FUNCS):
        evidence = sorted(funcs & GDI_FUNCS)
        api = "gdi"
    else:
        api = "unknown"

    tracer = {
        "gdi": "gdi-hook (frida on user32/gdi32)",
        "d3d": "apitrace or a d3d proxy",
        "opengl": "apitrace",
        "unknown": "no tracer can be chosen from imports alone",
    }[api]
    return {"api": api, "evidence": evidence, "tracer": tracer}


def find_adb() -> str | None:
    """Resolve adb from PATH or the standard SDK location."""
    for key in ("ANDROID_HOME", "ANDROID_SDK_ROOT"):
        root = os.environ.get(key)
        if root:
            cand = Path(root) / "platform-tools" / ("adb.exe" if os.name == "nt" else "adb")
            if cand.exists():
                return str(cand)
    local = os.environ.get("LOCALAPPDATA")
    if local:
        cand = Path(local) / "Android" / "Sdk" / "platform-tools" / "adb.exe"
        if cand.exists():
            return str(cand)
    return shutil.which("adb")


def audit(exe: str = DEFAULT_EXE) -> dict[str, object]:
    """Collect the full capability picture for one executable."""
    result: dict[str, object] = {"exe": exe, "exe_exists": Path(exe).exists()}
    if result["exe_exists"]:
        imports = read_imports(exe)
        result["imports"] = {d: len(f) for d, f in sorted(imports.items())}
        result["renderer"] = classify_renderer(imports)
    tools = {}
    for name, purpose in TOOLS.items():
        found = find_adb() if name == "adb" else shutil.which(name)
        tools[name] = {"path": found, "present": bool(found), "purpose": purpose}
    result["tools"] = tools
    return result


def main(argv: list[str] | None = None) -> int:
    argv = list(sys.argv[1:] if argv is None else argv)
    as_json = "--json" in argv
    exe = DEFAULT_EXE
    for i, a in enumerate(argv):
        if a == "--exe" and i + 1 < len(argv):
            exe = argv[i + 1]

    report = audit(exe)
    if as_json:
        print(json.dumps(report, indent=2))
        return 0

    print(f"target : {report['exe']}")
    if not report["exe_exists"]:
        print("         MISSING - pass --exe <path>")
    renderer = report.get("renderer")
    if renderer:
        print(f"imports: {', '.join(report['imports'])}")
        print(f"render : {renderer['api']}  evidence={renderer['evidence']}")
        print(f"tracer : {renderer['tracer']}")
    print()
    print(f"{'tool':10} {'state':7} path / purpose")
    for name, info in report["tools"].items():
        state = "OK" if info["present"] else "--"
        where = info["path"] or info["purpose"]
        print(f"{name:10} {state:7} {where}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
