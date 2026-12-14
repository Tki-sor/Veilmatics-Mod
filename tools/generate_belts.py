"""Generate 16 px connected belts. Run with --check to compare to packaged assets."""
from pathlib import Path
import json
import math
import sys

from PIL import Image

ROOT = Path(__file__).resolve().parents[1] / "src/main/resources/assets/veilmatics"
CHECK = "--check" in sys.argv
PALETTE = "131924 202A38 293649 303D50 38485B 41546A 62788B 8193A1 784538 B56644 D78D57".split()
STRAIGHT = """5612222222222165
5601111111111065
6703444444443076
8903333333333098
5812222222222185
5601111111111065
5603444554443065
5603335335333065
5612252222522165
5601111111111065
5603444444443065
5603333333333065
5612222222222165
5601111111111065
5603444444443065
5603333333333065""".split()


def bend(x, z):
    # Quarter circle centred on the NW corner, entering from the west.
    r = int(math.hypot(x + .5, z + .5))
    if z == 0:
        return STRAIGHT[0][x]
    if x == 0:
        return STRAIGHT[-1][z]
    if r >= 16:
        return "2" if x + z < 26 else "3"
    if r in (0, 1, 14, 15):
        return STRAIGHT[min(x, z)][r]
    if r in (2, 13):
        return "0"
    if (x, z) in ((9, 3), (9, 4), (8, 4), (7, 4), (6, 5), (9, 5), (9, 6)):
        return "5"
    row = round(math.atan2(z+.5, x+.5) * 22 / math.pi)
    return "2143"[row % 4]


def junction(x, z, mask):
    # Inputs are west, east, south. North is always the exit.
    if mask == 1:
        return bend(x, z)
    if mask == 2:
        return bend(15-x, z)
    if mask in (0, 4):
        return STRAIGHT[z][x]
    if z == 0:
        return STRAIGHT[0][x]
    if z == 15 and mask & 4:
        return STRAIGHT[-1][x]
    if mask & 1 and x < 5:
        return STRAIGHT[15-x][z]
    if mask & 2 and x > 10:
        return STRAIGHT[x][z]
    if not mask & 4 and z >= 13:
        return "065"[z-13]
    return STRAIGHT[z][x]


def texture(mask):
    rows = [''.join(junction(x, z, mask) for x in range(16)) for z in range(16)]
    assert rows[0] == STRAIGHT[0]
    if mask & 1:
        assert ''.join(row[0] for row in rows) == STRAIGHT[-1]
    if mask & 2:
        assert ''.join(row[-1] for row in rows) == STRAIGHT[-1]
    if mask & 4:
        assert rows[-1] == STRAIGHT[-1]
    path = ROOT / "textures/block" / ("belt_top.png" if not mask else f"belt_in_{mask}.png")
    image = Image.new('RGB', (16, 16))
    image.putdata([tuple(bytes.fromhex(PALETTE[int(i)])) for row in rows for i in row])
    if CHECK:
        assert Image.open(path).tobytes() == image.tobytes(), path
    else:
        image.save(path)


def model(name, textures, elements):
    path = ROOT / "models/block" / f"{name}.json"
    obj = dict(parent="minecraft:block/block", textures=textures, elements=elements)
    if CHECK:
        assert json.loads(path.read_text()) == obj, path
    else:
        path.write_text(json.dumps(obj, indent=2) + "\n")


def box(x0, x1, slope, lamp=False):
    top = 7 + (8 if slope else 0)
    y0, y1, z0, z1 = (top, top+.125, 1, 3) if lamp else (top-7, top, 0, 16)
    part = {"from": [x0, y0, z0], "to": [x1, y1, z1], "faces": {}}
    if slope:
        part["rotation"] = dict(origin=[8, 15, 8], axis="x", angle=45*slope, rescale=True)
    for face in ("up", "down", "north", "south", "west", "east"):
        if face == "up":
            uv = [x0, 0, x1, 16]
        elif face in ("east", "west"):
            if not lamp and (x0 if face == "west" else x1) not in (0, 16):
                continue
            uv = [0, 8, 16, 15]
        else:
            uv = [x0, 8, x1, 15]
        tex = "#top" if face == "up" else "#side"
        part["faces"][face] = dict(texture="#lamp" if lamp else tex, uv=[2, 2, 4, 4] if lamp else uv)
    if lamp:
        part["light_emission"] = 7
        del part["faces"]["down"]
    return part


if __name__ == "__main__":
    for mask in (0, 1, 2, 3, 5, 6, 7):
        texture(mask)
    side = "veilmatics:block/belt_side"
    for suffix, slope in (("", 0), ("_up", 1), ("_down", -1)):
        spans = [(0, 2), (2, 14), (14, 16)] if slope else [(0, 16)]
        model("belt"+suffix, dict(particle=side, top="veilmatics:block/belt_top", side=side),
              [box(a, b, slope) for a, b in spans])
        model("belt"+suffix+"_cargo", dict(particle=side, lamp="veilmatics:block/workshop_teal"),
              [box(a, a+1, slope, True) for a in (.5, 14.5)])
