"""Tests for parity.webcap (pure parts: coordinate mapping and step parsing)."""

import unittest

from parity import webcap


class FrameToPageTest(unittest.TestCase):
    def test_frame_origin_maps_to_the_canvas_corner(self):
        box = {"x": 100.0, "y": 50.0, "width": 1280.0, "height": 720.0}
        self.assertEqual(webcap.frame_to_page(0, 0, box), (100.0, 50.0))

    def test_frame_coordinates_use_the_web_ports_full_bleed_scale(self):
        # The web port draws the 800x600 frame into a 1280x720 canvas with
        # sx = 1.6 and sy = 1.2; a CSS-scaled canvas scales that again.
        box = {"x": 0.0, "y": 0.0, "width": 1280.0, "height": 720.0}
        self.assertEqual(webcap.frame_to_page(400, 300, box), (640.0, 360.0))
        half = {"x": 10.0, "y": 20.0, "width": 640.0, "height": 360.0}
        self.assertEqual(webcap.frame_to_page(400, 300, half), (330.0, 200.0))
        self.assertEqual(webcap.frame_to_page(800, 600, half), (650.0, 380.0))


class StepsTest(unittest.TestCase):
    def test_steps_are_parsed_in_order_with_their_arguments(self):
        steps = webcap.parse_steps("click:400:312, wait:800 ,shot:title_menu")
        self.assertEqual(steps, [("click", ["400", "312"]), ("wait", ["800"]), ("shot", ["title_menu"])])

    def test_an_unknown_verb_is_rejected_before_anything_runs(self):
        with self.assertRaises(ValueError):
            webcap.parse_steps("click:1:2,teleport:3")

    def test_a_click_needs_two_coordinates(self):
        with self.assertRaises(ValueError):
            webcap.parse_steps("click:400")


if __name__ == "__main__":
    unittest.main()
