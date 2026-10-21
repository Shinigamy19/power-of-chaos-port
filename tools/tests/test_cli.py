"""Tests for the pocextract CLI subcommands added by T2 (yga, catalog)."""

import contextlib
import io
import json
import struct
import tempfile
import unittest
import zlib
from pathlib import Path

from pocextract import __main__ as cli
from pocextract import lzss
from tests.fixtures import build_bin_dir


def build_yga(width: int, height: int, pixels: bytes, mode: int = 1) -> bytes:
    payload = lzss.compress(pixels) if mode == 1 else pixels
    header = b"yga\x00" + struct.pack(
        "<iiiii", width, height, mode, len(pixels), len(payload) if mode else 0
    )
    return header + payload


def check_png(blob: bytes) -> tuple[int, int]:
    """Validate signature/IHDR/CRC framing; return (width, height)."""
    assert blob[:8] == b"\x89PNG\r\n\x1a\n", "bad signature"
    length = struct.unpack_from(">I", blob, 8)[0]
    assert blob[12:16] == b"IHDR" and length == 13, "IHDR missing"
    crc = struct.unpack_from(">I", blob, 8 + 4 + 4 + 13)[0]
    assert crc == zlib.crc32(blob[12:29]) & 0xFFFFFFFF, "IHDR CRC mismatch"
    width, height = struct.unpack_from(">II", blob, 16)
    assert blob.endswith(
        b"IEND" + struct.pack(">I", zlib.crc32(b"IEND") & 0xFFFFFFFF)
    ), "IEND missing"
    return width, height


class CliTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.root = Path(self.tmp.name)

    def tearDown(self):
        self.tmp.cleanup()

    def test_yga_subcommand_writes_png(self):
        src = self.root / "cursor00.yga"
        src.write_bytes(build_yga(2, 2, bytes(range(16))))
        out = self.root / "out.png"
        stdout = io.StringIO()
        with contextlib.redirect_stdout(stdout):
            code = cli.main(["yga", str(src), "-o", str(out)])
        self.assertEqual(code, 0)
        self.assertEqual(check_png(out.read_bytes()), (2, 2))
        payload = json.loads(stdout.getvalue())
        self.assertEqual(payload["width"], 2)
        self.assertEqual(payload["height"], 2)

    def test_catalog_subcommand_prints_json_summary(self):
        bin_dir = build_bin_dir(self.root)
        data_dir = bin_dir.parent
        stdout = io.StringIO()
        with contextlib.redirect_stdout(stdout):
            code = cli.main(["catalog", str(data_dir)])
        self.assertEqual(code, 0)
        payload = json.loads(stdout.getvalue())
        self.assertEqual(payload["count"], 3)
        self.assertEqual(payload["in_yugi"], 1)
        self.assertEqual(payload["in_kaiba"], 1)
        self.assertEqual(payload["in_joey"], 1)
        self.assertEqual(payload["sample"]["name"], "Test Dragon")
        self.assertEqual(payload["sample"]["def"], 1000)

    def test_catalog_accepts_bin_dir_directly(self):
        bin_dir = build_bin_dir(self.root)
        stdout = io.StringIO()
        with contextlib.redirect_stdout(stdout):
            code = cli.main(["catalog", str(bin_dir)])
        self.assertEqual(code, 0)
        self.assertEqual(json.loads(stdout.getvalue())["count"], 3)

    def test_catalog_reports_missing_bin_dir(self):
        stdout = io.StringIO()
        stderr = io.StringIO()
        with contextlib.redirect_stdout(stdout), contextlib.redirect_stderr(stderr):
            code = cli.main(["catalog", str(self.root / "nope")])
        self.assertEqual(code, 2)
        self.assertIn("bin#", stderr.getvalue())

    def test_help_lists_every_subcommand(self):
        stdout = io.StringIO()
        with self.assertRaises(SystemExit) as ctx, contextlib.redirect_stdout(stdout):
            cli.main(["--help"])
        self.assertEqual(ctx.exception.code, 0)
        help_text = stdout.getvalue()
        for name in ("list", "extract", "yga", "catalog"):
            self.assertIn(name, help_text)


if __name__ == "__main__":
    unittest.main()
