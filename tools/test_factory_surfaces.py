"""Geometry checks for adjacent workshop models. Run via unittest discover -s tools."""
import itertools
import json
from pathlib import Path
import unittest


MODELS = Path(__file__).resolve().parents[1] / "src/main/resources/assets/veilmatics/models/block"
AXES = {"west": 0, "east": 0, "down": 1, "up": 1, "north": 2, "south": 2}


def elements(name):
    return json.loads((MODELS / f"{name}.json").read_text(encoding="utf8"))["elements"]


class WorkshopSurfaces(unittest.TestCase):
    def assert_no_overlay(self, pieces):
        # Adjacent cuboids may share an edge or oppose each other at a joint.
        # Co-directed rectangles in exactly the same plane compete for depth,
        # notably where finished sheet metal passes between the two bed guides.
        for (i, a), (j, b) in itertools.combinations(enumerate(pieces), 2):
            for side in a["faces"].keys() & b["faces"].keys():
                axis = AXES[side]
                edge = "to" if side in ("east", "up", "south") else "from"
                if abs(a[edge][axis] - b[edge][axis]) > 1e-6:
                    continue
                common = min(min(a["to"][k], b["to"][k]) - max(a["from"][k], b["from"][k])
                             for k in range(3) if k != axis)
                self.assertLessEqual(common, 1e-6, f"overlapping {side} faces on {i} and {j}")

    def test_press_slideway_stays_open_in_both_head_assemblies(self):
        frame = elements("mechanical_press")
        # Swept volume includes the two return pins' entire travel, not just the end positions.
        # The crown is square: its bottom must clear both quarter-turns of the bridge.
        for start, end in ((3.37, 7.59), (8.41, 12.63)):
            lo, hi = (start, 15.34, 6.95), (end, 15.68, 9.05)
            for piece in frame + elements("moon_crown"):
                gap = max(max(lo[i]-piece["to"][i], piece["from"][i]-hi[i]) for i in range(3))
                self.assertGreaterEqual(gap, -1e-6, f"pin blocked by {piece['from']}")
            self.assertTrue(any(abs(piece["to"][0]-start) < .001 or abs(piece["from"][0]-end) < .001
                                for piece in frame if piece["to"][1] >= hi[1]),
                            "at rest each pin must seat against a fixed bearing")

    def test_press_clears_each_blank_and_both_upgrade_states(self):
        frame = elements("mechanical_press")
        for piece in frame:
            self.assertGreaterEqual(min(piece["from"]), 0)
            self.assertLessEqual(max(piece["to"]), 16)
        for state in ("idle", "loaded", "lower", "strike", "closed", "finished"):
            for upgraded in (False, True):
                with self.subTest(state=state, upgraded=upgraded):
                    cap = elements("moon_crown") if upgraded else []
                    self.assert_no_overlay(frame + elements(f"press_head_{state}") + cap)

    def test_optional_seat_ends_at_pipe_surface(self):
        # Local -Z is rotated toward the pipe by each of the six blockstates.
        bracket = elements("pipe_stand")
        self.assertEqual(min(e["from"][2] for e in bracket), 0)
        self.assertEqual(max(e["to"][2] for e in bracket), 16)
        for type_, depth in (("span", 5.75), ("band", 5), ("cap", 5.58), ("fitting", 5.205)):
            with self.subTest(seat=type_):
                lip = elements(f"pipe_stand_{type_}")
                self.assertAlmostEqual(min(e["from"][2] for e in lip), -depth)
                self.assertEqual(max(e["to"][2] for e in lip), 0)
                self.assert_no_overlay(bracket + lip)


    def test_walkway_is_open_and_parallel_seams_match(self):
        pieces = elements("service_deck")
        self.assert_no_overlay(pieces)
        profiles = {"east": [], "west": [], "north": [], "south": []}
        covered = 0
        for element in pieces:
            a, b = element["from"], element["to"]
            self.assertGreaterEqual(a[1], 13)
            self.assertLessEqual(b[1], 16)
            for name, face in element["faces"].items():
                if name == "up" and b[1] == 16:
                    covered += (b[0] - a[0]) * (b[2] - a[2])
                if name not in profiles:
                    continue
                axis = AXES[name]
                outer = b[axis] == 16 if name in ("east", "south") else a[axis] == 0
                self.assertEqual(face.get("cullface"), name if outer else None)
                if outer:
                    profiles[name].append(tuple((a[i], b[i]) for i in range(3) if i != axis))
        self.assertLessEqual(covered, 16 * 16 * .65, "keep pipework visible below the grate")
        self.assertGreaterEqual(covered, 16 * 16 * .5, "preserve a substantial walking surface")
        for side, opposite in (("east", "west"), ("north", "south")):
            self.assertTrue(profiles[side])
            self.assertEqual(sorted(profiles[side]), sorted(profiles[opposite]))


if __name__ == "__main__":
    unittest.main()
