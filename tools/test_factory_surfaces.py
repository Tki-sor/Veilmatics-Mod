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

    def test_boiler_clears_the_two_flywheels_and_grille(self):
        # BoilerWorks uses the same local axes as the shell for every yaw.
        # The rim sweeps +/-0.42 about each end. Only the central axle may
        # overlap this depth; the plinth must not cut the bottom of the rim.
        parts = [p for p in elements("steam_generator") if "rotation" not in p]
        self.assert_no_overlay(parts)
        for p in parts:
            a, b = p["from"], p["to"]
            for z in (2.86, 13.14):
                if b[2] <= z - .42 or a[2] >= z + .42:
                    continue
                if a[0] >= 3.25 and b[0] <= 4.75 and a[1] >= 6.25 and b[1] <= 7.75:
                    continue  # axle inside the hub
                dx, dy = max(a[0] - 4, 4 - b[0], 0), max(a[1] - 7, 7 - b[1], 0)
                self.assertGreaterEqual(dx * dx + dy * dy, 3.38 ** 2, f"rim clipped by {a}")
            # Sixteen-unit block coordinates. The exposed sector of the
            # r=3.2 shaft runs from -0.54 to +0.54 radians about vertical.
            lo, hi = (2.35, 9.74, 4.71), (5.65, 10.2, 7.65)
            gap = max(max(lo[i] - b[i], a[i] - hi[i]) for i in range(3))
            self.assertGreaterEqual(gap, 0, f"steam rotor clipped by {a}")

    def test_press_slideway_stays_open_in_both_head_assemblies(self):
        frame = elements("mechanical_press")
        # Swept volume includes the two return pins' entire travel, not just the end positions.
        # Both shoulder marks follow the bridge through all four rotations.
        for start, end in ((3.37, 5.40), (10.60, 12.63)):
            lo, hi = (start, 14.26, 6.42), (end, 14.98, 9.58)
            for piece in frame + elements("moon_crown"):
                gap = max(max(lo[i]-piece["to"][i], piece["from"][i]-hi[i]) for i in range(3))
                self.assertGreaterEqual(gap, -1e-6, f"pin blocked by {piece['from']}")
            self.assertTrue(any(abs(piece["to"][0]-start) < .001 or abs(piece["from"][0]-end) < .001
                                for piece in frame if piece["to"][1] >= hi[1]),
                            "at rest each pin must seat against a fixed bearing")

    def test_crystal_marks_leave_the_moving_pilot_visible(self):
        # Include the entire line of sight straight down to the bearing:
        # an upgrade plate can hide the stroke even if it never intersects it.
        fixed = elements("mechanical_press") + elements("moon_crown")
        for piece in fixed:
            gap = max(piece["from"][0]-9.91, 6.09-piece["to"][0],
                      piece["from"][2]-9.91, 6.09-piece["to"][2])
            self.assertTrue(piece["to"][1] <= 12.37 or gap > 0, piece["from"])
        for state in ("idle", "finished"):
            caps = [e for e in elements(f"press_head_{state}") if e["from"][1] >= 12.37]
            self.assertEqual(max(e["to"][1] for e in caps), 15.64)
            self.assertGreater(min(e["from"][1] for e in caps if e["from"][0] == 6.09) - 2.12, 12.37)
        for part in elements("moon_crown"):
            self.assertLessEqual(part["to"][1], 16)
            self.assertTrue(any(
                p["to"][1] == part["from"][1] and
                all(p["from"][k] <= part["from"][k] < part["to"][k] <= p["to"][k] for k in (0, 2))
                for p in fixed), "a shoulder mark is floating")

    def test_press_plunger_supports_parked_blanks_inside_the_moving_sleeve(self):
        parts = json.loads((MODELS.parents[1] / "blockstates/mechanical_press.json").read_text())["multipart"]
        plunger, = [p for p in parts if p["apply"]["model"] == "veilmatics:block/press_plunger"]
        self.assertEqual(plunger["when"], {"progress": "1|2|3|4|5|6|7|8"})
        core, = elements("press_plunger")
        self.assertEqual(core["from"][1], 12.37)
        self.assertLess(core["to"][1], 15.64 - 2.12)
        for k in (0, 2):
            self.assertGreater(core["from"][k], 6.54)
            self.assertLess(core["to"][k], 9.46)

    def test_press_clears_each_blank_and_both_upgrade_states(self):
        frame = elements("mechanical_press")
        for piece in frame:
            self.assertGreaterEqual(min(piece["from"]), 0)
            self.assertLessEqual(max(piece["to"]), 16)
        for state in ("idle", "loaded", "lower", "strike", "closed", "finished"):
            for upgraded in (False, True):
                with self.subTest(state=state, upgraded=upgraded):
                    cap = elements("moon_crown") if upgraded else []
                    core = [] if state in ("idle", "finished") else elements("press_plunger")
                    self.assert_no_overlay(frame + elements(f"press_head_{state}") + core + cap)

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
