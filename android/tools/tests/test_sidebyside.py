"""Tests for parity.sidebyside: the frame-space comparison of the original
(raw BGRA from the GDI hook) against a port screenshot."""

import tempfile
import unittest
from pathlib import Path

import numpy as np
from PIL import Image

from parity import sidebyside


def _solid(size, rgb):
    return Image.new("RGB", size, rgb)


class LoadTest(unittest.TestCase):
    def test_bgra_dump_is_read_as_rgb_with_the_size_from_its_name(self):
        with tempfile.TemporaryDirectory() as d:
            # One pixel row of B,G,R,A = blue-ish, then green, then red, then white.
            raw = np.array([[[255, 0, 0, 255], [0, 255, 0, 255], [0, 0, 255, 255], [255, 255, 255, 255]]], dtype=np.uint8)
            path = Path(d) / "f00001_4x1.bgra"
            raw.tofile(path)
            img = sidebyside.load_image(path)
            self.assertEqual(img.size, (4, 1))
            self.assertEqual(img.getpixel((0, 0)), (0, 0, 255))      # BGRA blue -> RGB blue
            self.assertEqual(img.getpixel((1, 0)), (0, 255, 0))
            self.assertEqual(img.getpixel((2, 0)), (255, 0, 0))      # BGRA red -> RGB red
            self.assertEqual(img.getpixel((3, 0)), (255, 255, 255))

    def test_bgra_without_a_size_in_the_name_needs_an_explicit_size(self):
        with tempfile.TemporaryDirectory() as d:
            path = Path(d) / "latest.bgra"
            np.zeros((2, 2, 4), dtype=np.uint8).tofile(path)
            with self.assertRaises(ValueError):
                sidebyside.load_image(path)
            self.assertEqual(sidebyside.load_image(path, size=(2, 2)).size, (2, 2))

    def test_bgra_with_the_wrong_byte_count_is_rejected_not_reshaped(self):
        with tempfile.TemporaryDirectory() as d:
            path = Path(d) / "f_4x4.bgra"
            np.zeros(10, dtype=np.uint8).tofile(path)
            with self.assertRaises(ValueError):
                sidebyside.load_image(path)


class FrameSpaceTest(unittest.TestCase):
    def test_a_2x_capture_is_box_averaged_down_to_the_frame(self):
        big = Image.new("RGB", (4, 4))
        # Left half black, right half white: a 2x2 box average keeps it exact.
        for x in range(4):
            for y in range(4):
                big.putpixel((x, y), (0, 0, 0) if x < 2 else (255, 255, 255))
        small = sidebyside.to_frame(big, (2, 2))
        self.assertEqual(small.size, (2, 2))
        self.assertEqual(small.getpixel((0, 0)), (0, 0, 0))
        self.assertEqual(small.getpixel((1, 1)), (255, 255, 255))

    def test_an_image_already_at_frame_size_is_returned_unchanged(self):
        img = _solid((8, 6), (10, 20, 30))
        self.assertIs(sidebyside.to_frame(img, (8, 6)), img)

    def test_a_wrong_aspect_capture_can_be_stretched_only_on_request(self):
        # The full-bleed port stretches backgrounds by (sx, sy); undoing that
        # needs an explicit opt-in because aspect-locked sprites will differ.
        wide = _solid((1600, 900), (10, 20, 30))
        frame = sidebyside.to_frame(wide, (800, 600), allow_stretch=True)
        self.assertEqual(frame.size, (800, 600))
        self.assertEqual(frame.getpixel((400, 300)), (10, 20, 30))

    def test_a_capture_with_the_wrong_aspect_is_refused(self):
        # 16:9 against a 4:3 frame would measure the stretch, not the port.
        with self.assertRaises(ValueError):
            sidebyside.to_frame(_solid((1600, 900), (0, 0, 0)), (800, 600))


class StatsTest(unittest.TestCase):
    def test_identical_images_report_zero_everywhere(self):
        a = _solid((10, 10), (5, 6, 7))
        s = sidebyside.diff_stats(a, a, thr=8)
        self.assertEqual(s["mean_abs"], 0.0)
        self.assertEqual(s["pct_over"], 0.0)
        self.assertEqual(s["max"], 0)

    def test_a_changed_block_is_counted_by_the_worst_channel(self):
        a = _solid((10, 10), (0, 0, 0))
        b = _solid((10, 10), (0, 0, 0))
        for x in range(5):          # half the image differs by 50 in one channel
            for y in range(10):
                b.putpixel((x, y), (0, 50, 0))
        s = sidebyside.diff_stats(a, b, thr=24)
        self.assertEqual(s["max"], 50)
        self.assertAlmostEqual(s["pct_over"], 50.0)
        self.assertAlmostEqual(s["mean_abs"], 25.0)

    def test_differences_under_the_threshold_do_not_count_as_over(self):
        a = _solid((4, 4), (100, 100, 100))
        b = _solid((4, 4), (110, 100, 100))
        s = sidebyside.diff_stats(a, b, thr=24)
        self.assertEqual(s["pct_over"], 0.0)
        self.assertEqual(s["max"], 10)

    def test_regions_report_where_the_difference_lives(self):
        a = _solid((8, 8), (0, 0, 0))
        b = _solid((8, 8), (0, 0, 0))
        for x in range(4, 8):       # only the right column of cells differs
            for y in range(8):
                b.putpixel((x, y), (255, 255, 255))
        grid = sidebyside.region_grid(a, b, cols=2, rows=2, thr=24)
        self.assertEqual(grid[0][0], 0.0)
        self.assertEqual(grid[1][0], 0.0)
        self.assertEqual(grid[0][1], 100.0)
        self.assertEqual(grid[1][1], 100.0)

    def test_size_mismatch_after_normalising_is_an_error(self):
        with self.assertRaises(ValueError):
            sidebyside.diff_stats(_solid((4, 4), (0, 0, 0)), _solid((4, 5), (0, 0, 0)), thr=8)


class SheetTest(unittest.TestCase):
    def test_the_sheet_places_ref_got_and_heat_side_by_side(self):
        a = _solid((8, 6), (0, 0, 0))
        b = _solid((8, 6), (255, 0, 0))
        sheet = sidebyside.sheet(a, b, thr=24)
        self.assertEqual(sheet.size, (8 * 3, 6))
        self.assertEqual(sheet.getpixel((0, 0)), (0, 0, 0))        # ref panel
        self.assertEqual(sheet.getpixel((8, 0)), (255, 0, 0))      # got panel
        heat = sheet.getpixel((16, 0))                              # heat panel is not black
        self.assertGreater(sum(heat), 0)


if __name__ == "__main__":
    unittest.main()
