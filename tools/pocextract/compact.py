"""Shrink a built pack: lossless WebP for the BMP art and Vorbis for long audio.

The same two rules the Godot reference uses (`pocx/compact.py`): an image becomes lossless WebP only when
that is smaller and decodes to the identical pixels; a clip becomes Ogg Vorbis only when it is a music
stream or lasts 2 s or more, keeps its sample rate, channels and length, and is smaller. Short effects
stay PCM WAV. PNG, text and data files are copied untouched. `manifest.json` is rewritten to match.
"""

from __future__ import annotations

import hashlib
import io
import json
import shutil
import subprocess
import wave
from concurrent.futures import ProcessPoolExecutor
from pathlib import Path

from PIL import Image

MIN_VORBIS_SECONDS = 2.0
VORBIS_MUSIC_QUALITY = 4.0   # libvorbis -q:a, about 128 kbit/s
VORBIS_VOICE_QUALITY = 3.0   # about 112 kbit/s; speech and effects


def _sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def _bmp_to_webp(source: Path, target: Path) -> bool:
    """Lossless WebP of a BMP. False (nothing written) when it is not smaller or not identical."""
    with Image.open(source) as image:
        has_alpha = image.mode in ("RGBA", "LA") or "transparency" in image.info
        pixels = image.convert("RGBA" if has_alpha else "RGB")
    buffer = io.BytesIO()
    pixels.save(buffer, "WEBP", lossless=True, exact=True, method=6)
    raw = buffer.getvalue()
    with Image.open(io.BytesIO(raw)) as decoded:
        if decoded.convert(pixels.mode).tobytes() != pixels.tobytes():
            raise ValueError(f"WebP changes pixels: {source}")
    if len(raw) >= source.stat().st_size:
        return False
    target.write_bytes(raw)
    return True


def _wav_info(path: Path) -> tuple[int, int, int] | None:
    """(frames, rate, channels) of a PCM WAV, or None when the stdlib cannot read it."""
    try:
        with wave.open(str(path), "rb") as clip:
            return clip.getnframes(), clip.getframerate(), clip.getnchannels()
    except (wave.Error, EOFError):
        return None


def _ogg_info(path: Path) -> tuple[float, int, int]:
    out = subprocess.run(
        ["ffprobe", "-v", "error", "-select_streams", "a:0", "-show_entries",
         "stream=sample_rate,channels:format=duration", "-of", "json", str(path)],
        check=True, capture_output=True, text=True).stdout
    data = json.loads(out)
    stream = data["streams"][0]
    return float(data["format"]["duration"]), int(stream["sample_rate"]), int(stream["channels"])


def _wav_to_ogg(source: Path, target: Path, music: bool) -> bool:
    info = _wav_info(source)
    if info is None:
        return False
    frames, rate, channels = info
    seconds = frames / rate
    if not music and seconds < MIN_VORBIS_SECONDS:
        return False
    quality = VORBIS_MUSIC_QUALITY if music else VORBIS_VOICE_QUALITY
    subprocess.run(
        ["ffmpeg", "-v", "error", "-y", "-i", str(source), "-c:a", "libvorbis", "-q:a", str(quality), str(target)],
        check=True)
    duration, out_rate, out_channels = _ogg_info(target)
    # Vorbis pads a few ms at the end of the last block; more than 50 ms means the clip was cut.
    if (out_rate, out_channels) != (rate, channels) or abs(duration - seconds) > 0.05:
        target.unlink()
        raise ValueError(f"Ogg changes length or channels: {source}")
    if target.stat().st_size >= source.stat().st_size:
        target.unlink()
        return False
    return True


def compact_tree(src: Path, dst: Path, workers: int = 4) -> dict:
    """Copy [src] to [dst] with the smaller image and audio files; returns the byte totals."""
    src, dst = src.resolve(), dst.resolve()
    files = sorted(p for p in src.rglob("*") if p.is_file())
    jobs = [(str(src), str(dst), p.relative_to(src).as_posix()) for p in files]
    renamed: dict[str, str] = {}
    with ProcessPoolExecutor(max_workers=workers) as pool:
        for index, (relative, result) in enumerate(pool.map(_process, jobs, chunksize=16), 1):
            if result != relative:
                renamed[relative] = result
            if index % 500 == 0:
                print(f"compacting {index}/{len(jobs)}", flush=True)
    _rewrite_manifests(dst, renamed)
    before = sum(p.stat().st_size for p in files)
    after = sum(p.stat().st_size for p in dst.rglob("*") if p.is_file())
    return {"files": len(files), "converted": len(renamed), "before": before, "after": after}


def _process(job: tuple[str, str, str]) -> tuple[str, str]:
    src_text, dst_text, relative = job
    source = Path(src_text) / relative
    target = Path(dst_text) / relative
    target.parent.mkdir(parents=True, exist_ok=True)
    suffix = source.suffix.lower()
    if suffix == ".bmp":
        alternate = target.with_suffix(".webp")
        if _bmp_to_webp(source, alternate):
            return relative, alternate.relative_to(Path(dst_text)).as_posix()
    elif suffix == ".wav":
        alternate = target.with_suffix(".ogg")
        music = "stream" in Path(relative).parts
        if _wav_to_ogg(source, alternate, music):
            return relative, alternate.relative_to(Path(dst_text)).as_posix()
    shutil.copyfile(source, target)
    return relative, relative


def _rewrite_manifests(dst: Path, renamed: dict[str, str]) -> None:
    for manifest in dst.rglob("manifest.json"):
        data = json.loads(manifest.read_text(encoding="utf-8"))
        files = data.get("files")
        if not isinstance(files, list):
            continue
        base = manifest.parent
        for entry in files:
            path = entry.get("path", "")
            moved = renamed.get((base.relative_to(dst) / path).as_posix(), None)
            if moved is not None:
                path = Path(moved).relative_to(base.relative_to(dst)).as_posix()
                entry["path"] = path
            actual = base / path
            if actual.is_file():
                entry["size"] = actual.stat().st_size
                entry["sha256"] = _sha256(actual)
        data["total_bytes"] = sum(int(e.get("size", 0)) for e in files)
        manifest.write_text(json.dumps(data, indent=1), encoding="utf-8")
