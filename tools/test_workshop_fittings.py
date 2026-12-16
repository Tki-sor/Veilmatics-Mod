"""Properties of the full-cube industrial fittings, independent of in-game lighting."""
import itertools
import json
from pathlib import Path
import unittest

MODELS = Path(__file__).resolve().parents[1] / "src/main/resources/assets/veilmatics/models/block"


def faces(name):
    data = json.loads((MODELS / (name + ".json")).read_text(encoding="utf-8"))
    return data["elements"]


def front_tiles(elements):
    # Partition at geometry edges, not at texel centres: the steel rods over
    # the lamp are narrower than one texel. A pixel-centre probe can miss one.
    front = [box for box in elements if "north" in box["faces"]]
    intervals = []
    for axis in (0, 1):
        edges = sorted({0, 16} | {box[key][axis] for box in front for key in ("from", "to")})
        intervals.append(itertools.pairwise(edges))
    for (x0, x1), (y0, y1) in itertools.product(*intervals):
        x, y = (x0 + x1) / 2, (y0 + y1) / 2
        hits = [box for box in front if box["from"][0] < x < box["to"][0]
                and box["from"][1] < y < box["to"][1]]
        yield (x, y), (x1 - x0) * (y1 - y0), sorted(hits, key=lambda box: box["from"][2])


class FittingModels(unittest.TestCase):
    def test_housings_are_flush_and_have_no_open_or_coincident_front_faces(self):
        for block in ("inset_lamp", "inset_lamp_closed", "works_crate", "works_crate_open"):
            model = faces(block)
            for element in model:
                for lo, hi in zip(element["from"], element["to"]):
                    self.assertTrue(0 <= lo < hi <= 16, (block, element))
            for point, _, hits in front_tiles(model):
                self.assertTrue(hits, (block, point))
                self.assertEqual(len(hits), len({hit["from"][2] for hit in hits}), (block, point))
                self.assertEqual(hits[0]["faces"]["north"]["cullface"], "north", (block, point))

    def test_light_is_behind_the_ribs_and_the_shutter_is_dark(self):
        area = 0
        for point, size, hits in front_tiles(faces("inset_lamp")):
            nearest = hits[0]
            if nearest.get("light_emission", 0):
                self.assertEqual(nearest["light_emission"], 11, point)
                self.assertGreater(nearest["from"][2], 0, point)
                area += size
        self.assertGreater(area, 64)   # avoid covering the whole diffuser
        self.assertLess(area, 100)     # keep the guard ribs
        for element in faces("inset_lamp_closed"):
            self.assertEqual(element.get("light_emission", 0), 0)

    def test_open_lid_is_recessed_further_than_the_latch_and_the_cover(self):
        def depth(name):
            for (x, y), _, hits in front_tiles(faces(name)):
                if 2 < x < 14 and 2 < y < 14:
                    yield hits[0]["from"][2]

        cover = set(depth("works_crate"))
        self.assertGreaterEqual(len(cover), 2)
        self.assertGreater(min(depth("works_crate_open")), max(cover))


if __name__ == "__main__":
    unittest.main()
