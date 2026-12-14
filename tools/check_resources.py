"""Check the assets and recipes. Optionally pass a vanilla 26.4 client JAR."""
from itertools import product
import argparse
import json
import struct
from pathlib import Path
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1] / "src/main/resources"
ASSETS = ROOT / "assets/veilmatics"
DATA = ROOT / "data/veilmatics"
BLOCKS = ("sluice", "moon_infuser", "mechanical_press", "shaft", "water_wheel", "belt", "chute", "splitter")


def require(condition, detail):
    if not condition:
        raise ValueError(detail)


def load(path):
    def unique(pairs):
        result = dict(pairs)
        require(len(result) == len(pairs), f"Duplicate JSON key in {path}")
        return result

    return json.loads(path.read_text(encoding="utf-8"), object_pairs_hook=unique)


def check_sprite(path):
    with path.open("rb") as png:
        header = png.read(33)
    require(len(header) == 33 and header.startswith(b"\x89PNG\r\n\x1a\n\x00\x00\x00\rIHDR"),
            f"Invalid PNG header: {path}")
    width, height = struct.unpack_from(">II", header, 16)
    require((width, height) == (16, 16), f"Expected 16x16, got {width}x{height}: {path}")


def check_models(client_files):
    sprites = set()


    def reference(name, folder, suffix):
        namespace, location = name.split(":", 1) if ":" in name else ("minecraft", name)
        path = f"assets/{namespace}/{folder}/{location}.{suffix}"
        if namespace == "minecraft":
            if client_files:
                require(path in client_files, f"Missing vanilla resource: {path}")
        else:
            require((ROOT / path).is_file(), f"Missing resource: {path}")
            if namespace == "veilmatics" and folder == "textures" and location.startswith(("block/", "item/")):
                sprites.add(ROOT / path)

    def visit(node):
        if isinstance(node, list):
            for child in node:
                visit(child)
        elif isinstance(node, dict):
            for key, value in node.items():
                if key in ("model", "parent") and isinstance(value, str):
                    reference(value, "models", "json")
                visit(value)

    for path in ASSETS.rglob("*.json"):
        obj = load(path)
        visit(obj)
        if ASSETS / "models" not in path.parents:
            continue
        textures = obj.get("textures", {})
        references = set(textures.values())
        for element in obj.get("elements", []):
            references.update(face["texture"] for face in element["faces"].values())
        # 26.4 bakes each model from a single atlas, including its particle sprite.
        atlases = set()
        for texture in references:
            seen = set()
            while texture.startswith("#"):
                require(texture not in seen, f"Circular texture reference {texture} in {path}")
                seen.add(texture)
                require(texture[1:] in textures, f"Unknown texture {texture} in {path}")
                texture = textures[texture[1:]]
            location = texture.partition(":")[-1]
            if location.startswith(("block/", "item/")):
                atlases.add(location.split("/", 1)[0])
            if ASSETS / "models/block" in path.parents:
                require("item" not in atlases, f"Item atlas texture {texture} in block model: {path}")
            require(len(atlases) <= 1, f"Mixed block and item atlases in model: {path}")
            reference(texture, "textures", "png")
    for sprite in sorted(sprites):
        check_sprite(sprite)
    for name in (*BLOCKS, "iron_plate", "moon_steel"):
        require("model" in load(ASSETS / f"items/{name}.json"), f"Missing item model: {name}")
    for name in ("shaft", "water_wheel"):
        variants = load(ASSETS / f"blockstates/{name}.json")["variants"]
        require(set(variants) == {"axis=x", "axis=y", "axis=z"}, f"Incomplete axes: {name}")

    for name in ("belt", "chute", "splitter"):
        parts = load(ASSETS / f"blockstates/{name}.json")["multipart"]
        facings = (None,) if name == "chute" else ("north", "east", "south", "west")
        slopes = ("flat", "up", "down") if name == "belt" else (None,)
        for slope in slopes:
            suffix = f"_{slope}" if slope in ("up", "down") else ""
            base = f"veilmatics:block/{name}{suffix}"
            for rotation, facing in enumerate(facings):
                for occupied in ("true", "false"):
                    state = {"occupied": occupied}
                    if facing:
                        state["facing"] = facing
                    if slope:
                        state["slope"] = slope
                    active = [(part["apply"]["model"], part["apply"].get("y", 0)) for part in parts
                              if all(state[k] == v for k, v in part.get("when", {}).items())]
                    expected = [(base, 90 * rotation)]
                    if occupied == "true":
                        expected.append((base + "_cargo", 90 * rotation))
                    require(sorted(active) == expected, f"Wrong {name} models at {state}")

    # The sloped deck spans the whole block, meeting the flat belt at each end.
    for slope, angle in (("up", 45), ("down", -45)):
        model = load(ASSETS / f"models/block/belt_{slope}.json")
        deck, = [e for e in model["elements"] if "rotation" in e and e["from"][0] == 2]
        require(deck["from"][2] == 0 and deck["to"] == [14, 15, 16]
                and deck["rotation"] == {"origin": [8, 15, 8], "axis": "x", "angle": angle, "rescale": True},
                f"Check belt_{slope} deck endpoints")

    parts = load(ASSETS / "blockstates/mechanical_press.json")["multipart"]
    for facing in ("north", "east", "south", "west"):
        for progress, upgraded in product(range(10), ("true", "false")):
            state = {"facing": facing, "progress": str(progress), "upgraded": upgraded}
            active = [part["apply"]["model"] for part in parts
                      if all(state[k] in v.split("|") for k, v in part["when"].items())]
            require(len(set(active)) == len(active) == 2 + (upgraded == "true"), f"Expected frame and ram at {state}")

    for machine, states in [
        ("moon_infuser", (dict(facing=f, charge=str(c), progress=str(p))
                          for f, c, p in product(("north", "east", "south", "west"), range(9), range(5)))),
        ("sluice", (dict(seconds=str(t)) for t in range(20))),
    ]:
        parts = load(ASSETS / f"blockstates/{machine}.json")["multipart"]
        for state in states:
            active = [part["apply"]["model"] for part in parts
                      if all(state[k] in v.split("|") for k, v in part.get("when", {}).items())]
            if machine == "moon_infuser":
                frame, = (part["apply"] for part in parts if part.get("when", {}).get("facing") == state["facing"])
                angle = ("north", "east", "south", "west").index(state["facing"]) * 90
                require(frame["model"] == "veilmatics:block/moon_infuser" and frame.get("y", 0) == angle,
                        f"Wrong infusion outlet at {state}")
            extras = (int(state["charge"]) + (state["progress"] != "0")
                      if machine == "moon_infuser" else int(state["seconds"]) >= 10)
            require(len(set(active)) == len(active) == 1 + extras, f"Invalid {machine} display: {state}")

    return len(sprites)


def check_data():
    for path in DATA.rglob("*.json"):
        load(path)
    for name in (*BLOCKS, "shaft_from_plates"):
        recipe = load(DATA / f"recipe/{name}.json")
        require(recipe["type"] == "minecraft:crafting_shaped", f"Recipe type: {name}")
        output = "shaft" if name == "shaft_from_plates" else name
        require(recipe["result"]["id"] == f"veilmatics:{output}", f"Recipe output: {name}")
        require(set("".join(recipe["pattern"])) - {" "} == set(recipe["key"]), f"Recipe keys: {name}")
        uses_plates = "veilmatics:iron_plate" in recipe["key"].values()
        require(uses_plates == (name in ("shaft_from_plates", "moon_infuser")), f"Wrong plate dependency: {name}")
        unlock = load(DATA / f"advancement/recipes/{name}.json")
        require(f"veilmatics:{name}" in unlock["rewards"]["recipes"], f"Wrong recipe unlock: {name}")
    pickaxe = load(ROOT / "data/minecraft/tags/block/mineable/pickaxe.json")
    stone = load(ROOT / "data/minecraft/tags/block/needs_stone_tool.json")
    for name in ("sluice", "moon_infuser", "mechanical_press", "shaft", "belt", "chute", "splitter"):
        require(f"veilmatics:{name}" in stone["values"], f"Missing stone tool tag: {name}")
        require(f"veilmatics:{name}" in pickaxe["values"], f"Missing pickaxe tag: {name}")
    for name in ("sluice", "belt", "chute", "splitter"):
        pool, = load(DATA / f"loot_table/blocks/{name}.json")["pools"]
        require(pool["rolls"] == 1 and pool["entries"] == [{"type": "minecraft:item", "name": f"veilmatics:{name}"}],
                f"Expected a single machine drop: {name}")

    # Evaluate the press's match_block progress conditions under normal mining.
    pools = load(DATA / "loot_table/blocks/mechanical_press.json")["pools"]
    for progress, upgraded in product(range(10), ("true", "false")):
        actual = []
        for pool in pools:
            require("conditions" not in pool and pool["rolls"] == 1, "Invalid press loot pool")
            condition = pool.get("condition", {})
            if condition.get("type") == "minecraft:match_block":
                require(condition["blocks"] == "veilmatics:mechanical_press", "Wrong match_block target")
                if condition["state"].get("upgraded", upgraded) != upgraded:
                    continue
                value = condition["state"].get("progress", str(progress))
                if isinstance(value, dict):
                    if not int(value["min"]) <= progress <= int(value["max"]):
                        continue
                elif value != str(progress):
                    continue
            else:
                require(condition.get("type") in (None, "minecraft:survives_explosion"), "Unknown loot condition")
            entry, = pool["entries"]
            require(entry["type"] == "minecraft:item" and "modifier" not in entry,
                    "Expected one unmodified item per press drop")
            actual.append(entry["name"])
        expected = ["veilmatics:mechanical_press"]
        if upgraded == "true":
            expected.append("veilmatics:moon_steel")
        if progress:
            expected.append("minecraft:iron_ingot" if progress < 9 else "veilmatics:iron_plate")
        require(sorted(actual) == sorted(expected), f"Wrong drops for progress {progress}: {actual}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--client", type=Path, help="Path to vanilla client.jar")
    args = parser.parse_args()
    files = set()
    if args.client:
        with ZipFile(args.client) as jar:
            files.update(jar.namelist())
    sprites = check_models(files)
    check_data()
    en, zh = (load(ASSETS / f"lang/{lang}.json") for lang in ("en_us", "zh_cn"))
    statuses = ("no_power", "no_input", "ready", "working", "output_full", "output_ready")
    required = {"itemGroup.veilmatics", "item.veilmatics.iron_plate", "item.veilmatics.moon_steel",
                *(f"block.veilmatics.{b}" for b in BLOCKS),
                *(f"status.veilmatics.press.{s}" for s in statuses)}
    required.add("key.category.veilmatics.camera")
    required.update(f"key.veilmatics.{key}" for key in ("toggle", "plan", "left", "right"))
    hud_args = {"planning": 1, "follow": 1, "empty": 0, "reachable": 3, "blocked": 3,
                "support": 3, "modes": 2, "view": 2, "pan": 4, "hotbar": 0}
    for name, count in hud_args.items():
        key = f"hud.veilmatics.{name}"
        require(key in en and en[key].count("%s") == count, f"Check HUD arguments: {key}")
    require(en.get("dock.veilmatics.selected", "").count("%s") == 1, "Check selected device label")
    require(required <= en.keys() == zh.keys(), "Missing or mismatched translation keys")
    for key in en:
        require(en[key] and zh[key] and en[key].count("%s") == zh[key].count("%s"),
                f"Check translation: {key}")
    print(f"Resources OK: {len(en)} bilingual keys, {sprites} local 16x16 sprites, "
          "80 press states, 34 transport states, 20 press loot outcomes.")


if __name__ == "__main__":
    main()
