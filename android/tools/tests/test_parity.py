"""Tests for the parity pipeline (unit level, no device or game required)."""

import unittest

from parity import compare, probe, scripts


class RendererClassificationTest(unittest.TestCase):
    """The tracer choice must follow the binary's imports, not a preference."""

    def test_gdi_renderer_is_detected_from_the_blit_functions(self):
        imports = {
            "KERNEL32.dll": ["ReadFile"],
            "GDI32.dll": ["CreateDIBSection", "SetDIBitsToDevice", "SelectObject"],
        }
        verdict = probe.classify_renderer(imports)
        self.assertEqual(verdict["api"], "gdi")
        self.assertIn("SetDIBitsToDevice", verdict["evidence"])
        self.assertIn("gdi-hook", verdict["tracer"])

    def test_direct3d_import_wins_over_a_stray_gdi_function(self):
        imports = {
            "GDI32.dll": ["BitBlt"],
            "D3D9.dll": ["Direct3DCreate9"],
        }
        self.assertEqual(probe.classify_renderer(imports)["api"], "d3d")

    def test_opengl_renderer_is_detected_from_wgl(self):
        imports = {"OPENGL32.dll": ["wglCreateContext", "wglMakeCurrent"]}
        verdict = probe.classify_renderer(imports)
        self.assertEqual(verdict["api"], "opengl")
        self.assertEqual(verdict["tracer"], "apitrace")

    def test_unknown_when_no_graphics_api_is_imported(self):
        verdict = probe.classify_renderer({"KERNEL32.dll": ["ReadFile"]})
        self.assertEqual(verdict["api"], "unknown")


class ScriptTableTest(unittest.TestCase):
    """The layout tables are the coordinate source of truth."""

    TABLE = (
        "// header comment\n"
        "\n"
        "op_?_base.bmp\t149281\t// OPTION window\n"
        "op_s_full.bmp\t415483\n"
        "op_sound.bmp\t222417\t// volume slider\n"
        "broken.bmp\tnot-a-number\n"
    )

    def test_three_digits_per_axis(self):
        entries = scripts.parse_table(self.TABLE)
        by_asset = {e["asset"]: e for e in entries if e["asset"].endswith(".bmp")}
        self.assertEqual((by_asset["op_?_base.bmp"]["x"], by_asset["op_?_base.bmp"]["y"]), (149, 281))
        self.assertEqual((by_asset["op_s_full.bmp"]["x"], by_asset["op_s_full.bmp"]["y"]), (415, 483))
        self.assertEqual((by_asset["op_sound.bmp"]["x"], by_asset["op_sound.bmp"]["y"]), (222, 417))

    def test_comments_are_kept_out_of_the_coordinate(self):
        entries = scripts.parse_table(self.TABLE)
        base = next(e for e in entries if e["asset"] == "op_?_base.bmp")
        self.assertEqual(base["comment"], "OPTION window")

    def test_language_placeholder_is_substituted(self):
        entries = scripts.parse_table(self.TABLE, lang="s")
        self.assertIn("op_s_base.bmp", [e["asset"] for e in entries])

    def test_unparsable_coordinate_is_reported_not_invented(self):
        entries = scripts.parse_table(self.TABLE)
        broken = next(e for e in entries if e["asset"] == "broken.bmp")
        self.assertIsNone(broken["x"])
        self.assertIsNone(broken["y"])
        self.assertIn("not-a-number", broken["extra"])

    def test_blank_lines_and_bare_comments_are_skipped(self):
        entries = scripts.parse_table(self.TABLE)
        self.assertEqual(len(entries), 4)

    def test_leading_zero_coordinate_is_still_six_digits(self):
        entries = scripts.parse_table("cursor_s_surrender.yga\t060030\n")
        self.assertEqual((entries[0]["x"], entries[0]["y"]), (60, 30))


class PixelCompareTest(unittest.TestCase):
    """A parity claim is a measurement, so the measurement is tested."""

    def _img(self, color, size=(8, 6)):
        from PIL import Image

        return Image.new("RGB", size, color)

    def _save(self, image, name):
        import tempfile
        from pathlib import Path

        path = Path(tempfile.mkdtemp()) / name
        image.save(path)
        return path

    def test_identical_images_report_no_difference(self):
        a = self._save(self._img((10, 20, 30)), "a.png")
        b = self._save(self._img((10, 20, 30)), "b.png")
        result = compare.diff(a, b)
        self.assertTrue(result["ok"])
        self.assertEqual(result["diff_pixels"], 0)
        self.assertEqual(result["max_delta"], 0)

    def test_one_changed_pixel_is_counted_and_located(self):
        a = self._img((0, 0, 0))
        b = self._img((0, 0, 0))
        b.putpixel((3, 4), (255, 0, 0))
        result = compare.diff(self._save(a, "a.png"), self._save(b, "b.png"))
        self.assertFalse(result["ok"])
        self.assertEqual(result["diff_pixels"], 1)
        self.assertEqual(result["bbox"], [3, 4, 4, 5])
        self.assertEqual(result["max_delta"], 255)

    def test_tolerance_absorbs_small_channel_noise(self):
        a = self._img((100, 100, 100))
        b = self._img((102, 100, 100))
        self.assertFalse(compare.diff(self._save(a, "a.png"), self._save(b, "b.png"))["ok"])
        self.assertTrue(compare.diff(self._save(a, "a.png"), self._save(b, "b.png"), tol=2)["ok"])

    def test_size_mismatch_fails_without_pixel_math(self):
        a = self._save(self._img((0, 0, 0), (8, 6)), "a.png")
        b = self._save(self._img((0, 0, 0), (9, 6)), "b.png")
        result = compare.diff(a, b)
        self.assertFalse(result["ok"])
        self.assertEqual(result["reason"], "size-mismatch")
        self.assertIsNone(result["diff_pixels"])


if __name__ == "__main__":
    unittest.main()
