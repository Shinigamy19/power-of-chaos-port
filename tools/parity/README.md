# Parity pipeline

Tooling that turns "looks the same" into a measurement, and picks the right
instrument per question instead of adopting a tool because it is famous.

Everything here is read-only against the shipped game. Nothing is committed
that contains Konami art (`parity/` is git-ignored).

## Why this exists

REA (Ghidra-backed static analysis) answers *what the code does*. It cannot
answer *what the process holds at runtime*, *in what order it paints*, or
*which frame the player actually saw*. Every parity bug found so far came from
that gap - the inverted deck layout, the add/remove semantics, the "×7 count"
that proved the right list was the trunk and not the deck.

The answer is not a bigger tool. It is a corpus: capture the original, capture
the port, diff the pixels, and keep the provenance.

## Instruments, verified on this machine

| Objective | Instrument | Status | Command |
| --- | --- | --- | --- |
| What the binary imports / which renderer | `parity.probe` (raw PE parse) | works | `python -m parity.probe` |
| What the code does, xrefs, decompile | `rea` 6.8.0 | installed | `rea --help` |
| Ground-truth frames of the original | GDI hook (`gdi_hook.js`) + frida | **frida missing** | `pip install frida frida-tools` |
| Port screenshots, byte-exact | `parity.capture` (adb as bytes) | works | `python -m parity.capture --game yugi --name deck` |
| "Is it identical?" | `parity.compare` (per-pixel) | works | `python -m parity.compare --ref a.png --got b.png` |
| Screen layout coordinates | `parity.scripts` (Konami `*.txt`) | works | `python -m parity.scripts --file chrome/y/title/option.txt --lang s` |
| Assets inside `Data.dat`/`Voice.dat` | `tools/pocextract` | works | see `pocextract/__main__.py` |
| Audio/format conversion | `ffmpeg` 8.1.2 | installed | `ffmpeg -f rawvideo -pixel_format bgra ...` |

## Instrument decisions (evidence, not preference)

**The renderer is GDI.** `parity.probe` reads the exe's own import table: the
only DLLs are `kernel32, user32, gdi32, advapi32, ole32, oleaut32, winmm,
msacm32`, and the only pixel path is `CreateDIBSection` + `SetDIBitsToDevice`.
There is no `ddraw`, `d3d8`, `d3d9` or `opengl32` import.

Consequence: **apitrace cannot see this game.** apitrace records OpenGL and
D3D9/10/11 call streams. Pointing it at a GDI blitter yields an empty trace,
not a partial one. The working instrument is a hook on `SetDIBitsToDevice`,
which is also strictly better than screen-recording: it yields the exact
composed surface plus the destination rect of every blit, with no encoder
loss.

**Noesis is the wrong shape for this game.** The "animations" are 2D BMP
sequences plus a `*.txt` timing table (`menu_e_ani0..6`, `*_ani*.bmp`), all of
which `pocextract` already produces. Noesis is a model/container viewer; there
is no evidence of a 3D model container in `Data.dat`. Adopt it only if a
format actually appears that we cannot read.

**FFmpeg is not an extractor here.** Audio lives inside `Data.dat`/`Voice.dat`
(the `.wav` names in the exe are archive entries, and the exe imports no
`PlaySound`/`waveOut`/`mciSend*` at all). Extraction is our own archive reader;
ffmpeg is only the transcode step, and the raw-BGRA-to-PNG step for the hook.

**The YGO-PoC Toolset is already consumed.** `pocextract/cards.py` documents
that the `bin#` layout came from `bitemydusto/YGO-PoC-Toolset` (MIT) and is
covered by unit tests. Running its binary adds no coverage we can verify for
parity, and adds a format risk we would have to re-audit.

**x64dbg stays for one narrow job.** It is the right tool for a one-off,
interactive breakpoint (watch the deck array while clicking). It is the wrong
tool for repeatable evidence: frida gives the same visibility as a script that
can be re-run and diffed. Use x64dbg to *discover* an offset, frida to *keep*
it.

## Workflow

```bash
# 1. what can this machine actually do, and which tracer does the binary allow?
python -m parity.probe

# 2. capture the port at a named step (byte-exact, with provenance sidecar)
python -m parity.capture --game yugi --name deck_center --note "40 cards, gems"

# 3. compare against a reference
python -m parity.compare --ref parity/yugi/deck_center_gold.png \
                         --got parity/yugi/deck_center.png --tol 2

# 4. list the corpus
python -m parity.capture --list --game yugi
```

`compare` exits 0 only when the images are identical, so it can gate a step.

### Capture caveat

`adb exec-out screencap -p` returns the surface in device orientation
(2400x1080 on the 1080x2400 test device). Compare raw capture against raw
capture; a reference plate cropped from a `*.bmp` will be a different size and
`compare` reports `size-mismatch` instead of pretending to diff.

## Hooking the original (once frida is installed)

```bash
mkdir C:\captures
cd "<game dir>"          # Yugi The Destiny
frida -l gdi_hook.js -f Yugi_Pc.exe --runtime=v8 -- --out C:\captures --min-pixels 20000
ffmpeg -f rawvideo -pixel_format bgra -video_size 800x600 -i C:\captures\f00000_800x600.bgra frame.png
```

The hook is shipped but **not yet exercised on this machine** (frida is not
installed). Its signature follows the documented Win32 prototype for
`SetDIBitsToDevice`; verify the first dump's dimensions and colours before
trusting a corpus built from it.

## Layout

```
tools/parity/probe.py       capability audit + PE import reader + renderer verdict
tools/parity/capture.py     device screenshots + provenance sidecars
tools/parity/compare.py     exact per-pixel diff with a measured verdict
tools/parity/scripts.py     Konami *.txt layout tables -> JSON
tools/parity/gdi_hook.js    frida hook that dumps composed frames as BGRA
tools/tests/test_parity.py  unit tests for the parser, the diff and the verdict rule
```
