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
| Ground-truth frames of the original | GDI hook (`gdi_hook.js`) + frida | works (frida 17.26) | `python drive.py ...` |
| "Is it the same, and where is it not?" | `parity.sidebyside` (frame space + heat map) | works | `python -m parity.sidebyside ...` |
| Frames of the WEB port | `parity.webcap` (Playwright, canvas backing buffer) | works | `python -m parity.webcap ...` |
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

## Hooking the original (verified 2026-11-11)

frida 17.26 is installed (`pip install frida frida-tools`) and the hook works
against the retail `Yugi_Pc.exe`. ALWAYS run it on a throwaway copy of the game
folder: the game writes its own files (collection, settings).

```bash
# one-off: copy the install next to its Common folder, outside the repo
cp -r "C:/Program Files (x86)/Konami/Yu-Gi-Oh! Power of Chaos/Yugi The Destiny" <tmp>/sb/
cp -r "C:/Program Files (x86)/Konami/Yu-Gi-Oh! Power of Chaos/Yu-Gi-Oh! Power of Chaos Common" <tmp>/sb/

cd tools/parity
python drive.py --sandbox "<tmp>/sb/Yugi The Destiny" --out <tmp>/cap --seconds 24 \
    --action 10:click:400:300 --action 15:shot:title_menu
```

Two ways to read the original, and they are NOT the same thing:

| Verb | What you get | Use it for |
| --- | --- | --- |
| `shot:<name>` | the PRESENTED client area, always 800x600 | comparing a whole screen |
| `snap` | the last `SetDIBitsToDevice` blit (`latest.bgra`) | inspecting one layer |

`SetDIBitsToDevice` dumps also catch ASSET DECODES (icons, card art), not only
what reaches the screen, so counting blits cannot prove an animation does not
exist. Animations need a real recording of the window:

```bash
ffmpeg -f gdigrab -framerate 60 -i "title=Yu-Gi-Oh! Power of Chaos" -t 10 rec.mp4
```

Hover effects need the REAL cursor (`SetCursorPos`): the game reads the cursor
position, so `postmove` (posted `WM_MOUSEMOVE`) does not trigger them, and
`click` triggers click handlers instead. `--min-pixels` lowers the hook's
smallest dumped blit (default 20000).

The game composes into an off-screen buffer and blits pieces, so `snap` is
usually a small dirty rect (a 338x185 patch), not the screen. Use `shot` for
parity. Window clicks are in 800x600 frame coordinates.

## Comparing the original with the port

```bash
# port screenshot (adb, native 2400x1080) vs the original's presented frame
python -m parity.sidebyside --ref <tmp>/cap/title_menu.bgra --got port.png \
    --allow-stretch --out sheet.png --grid 4x3 --max-pct 100
```

The sheet is `original | port | heat`. `grid_pct_over` says WHICH region of the
800x600 frame differs, so a defect is located before it is hunted.

Two capture modes, with different costs:

- `--allow-stretch` (default recommendation): takes the native 16:9 screenshot
  and stretches it back to 4:3. No device change. Stretched layers (backgrounds)
  line up; aspect-locked sprites and text will show as differences that are
  not defects.
- 4:3 device (`adb shell wm size 1200x1600`): sprites line up too, but it
  CHANGES THE DEVICE'S DISPLAY. Always finish with `adb shell wm size reset`
  and do not do it on a device someone is using without asking.

Sanity rule learned the hard way: a high percentage usually means the two sides
are in different STATES (menu closed vs open, splash vs title), not that the
port is wrong. Compare the same named state, and read the heat map before the
number.

### What this found (first real measurement, Yugi title)

- Different state: 69% differing; same state: 14.5% (4:3 device).
- Logo strip: original vs `title2g.bmp` = 0.00 (exact); vs `title2e.bmp` = 18.75.
  The port drew `title2e` (the Shonen Jump promo edition, with a "SHONEN JUMP'S"
  caption). Fixed in `TitleActivity.TITLE_BACKGROUND`.
- Still different, not yet classified: the menu panel interior (text/texture
  filtering) and the original's own hand cursor, which the port does not draw.

## Web port eyes (Playwright)

Playwright drives browsers, so it sees `power-of-chaos-web` only - not the
original (Win32/GDI, read through the frida hook) nor the Android app (read
through adb). `webcap` reads the canvas BACKING BUFFER with `toDataURL`, so the
capture is the exact 1280x720 image the game drew, whatever the window or CSS
size. Clicks are given in the original's 800x600 frame coordinates.

```bash
python -m parity.webcap --out <tmp>/web \
    --steps "click:400:312,wait:800,click:400:482,wait:1800,shot:title_menu"
python -m parity.sidebyside --ref <tmp>/cap/title_menu.bgra \
    --got <tmp>/web/title_menu.png --allow-stretch --out sheet.png --max-pct 100
```

First run found the same title defect the Android port had (the web extractor
also used `title2e`); after switching it to `title2g` the logo strip went from
22.0 to 10.0 mean delta (the remainder is the 1280x720 resample). Still listed,
not changed: a small "Elige un modo" / "Volvé con Escape" helper label at the top
left that the original does not draw, and the menu panel's texture.

## Layout

```
tools/parity/probe.py       capability audit + PE import reader + renderer verdict
tools/parity/capture.py     device screenshots + provenance sidecars
tools/parity/compare.py     exact per-pixel diff with a measured verdict
tools/parity/scripts.py     Konami *.txt layout tables -> JSON
tools/parity/gdi_hook.js    frida hook that dumps composed frames as BGRA
tools/parity/drive.py       spawns the original under the hook and scripts clicks/shots
tools/parity/sidebyside.py  original vs port in the 800x600 frame space (+ heat map)
tools/parity/webcap.py      Playwright eyes on the web port (canvas buffer + scripted clicks)
tools/tests/test_parity.py  unit tests for the parser, the diff and the verdict rule
tools/tests/test_sidebyside.py  unit tests for the frame-space comparison
tools/tests/test_webcap.py  unit tests for the web click mapping and step parser
```
