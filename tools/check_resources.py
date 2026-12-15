"""Check the assets and recipes. Optionally pass a vanilla 26.4 client JAR."""
from itertools import product
import argparse
import json
import re
import struct
from pathlib import Path
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1] / "src/main/resources"
ASSETS = ROOT / "assets/veilmatics"
DATA = ROOT / "data/veilmatics"
ELECTRIC = ("steam_generator", "power_cable", "electrolysis_cell", "arcane_assembler")
BLOCKS = ("sluice", "moon_infuser", "moon_resonator", "alloy_furnace", "mechanical_press", "shaft", "water_wheel",
          "belt", "chute", "mechanical_lift", "splitter", *ELECTRIC)
ITEMS = ("iron_plate", "moon_steel", "steel_plate", "moon_cell", "charged_moon_cell", "moon_drive", "etched_crystal")
DIRECTIONS = ("north", "east", "south", "west")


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


def applies(part, state):
    for key, terms in part.get("when", {}).items():
        if not any(state[key] != term[1:] if term.startswith("!") else state[key] == term
                   for term in terms.split("|")):
            return False
    return True


def check_cable():
    model = "veilmatics:block/power_cable"
    parts = load(ASSETS / "blockstates/power_cable.json")["multipart"]
    rotations = {"north": (0, 0), "east": (0, 90), "south": (0, 180),
                 "west": (0, 270), "up": (270, 0), "down": (90, 0)}
    for flags in product(("false", "true"), repeat=len(rotations)):
        state = dict(zip(rotations, flags))
        active = [p["apply"] for p in parts if applies(p, state)]
        actual = [(p["model"], p.get("x", 0), p.get("y", 0)) for p in active]
        expected = [(model, 0, 0)] + [(model + "_arm", *rotations[d]) for d in state if state[d] == "true"]
        require(sorted(actual) == sorted(expected), f"Wrong copper cable connections at {state}")

    joint, = load(ASSETS / "models/block/power_cable.json")["elements"]
    arm, = load(ASSETS / "models/block/power_cable_arm.json")["elements"]
    require(joint["from"] == [6, 6, 6] and joint["to"] == [10, 10, 10], "Wrong cable joint size")
    require(arm["from"] == [6.5, 6.5, 0] and arm["to"] == [9.5, 9.5, 6], "Cable must meet the joint and edge")
    require(load(ASSETS / "items/power_cable.json")["model"]["model"] == "veilmatics:item/power_cable",
            "Held cable should show a connected span, not just the joint")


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
    # ConnectedBeltModel selects these at mesh-build time, outside the model JSON.
    for mask in (1, 2, 3, 5, 6, 7):
        reference(f"veilmatics:block/belt_in_{mask}", "textures", "png")
    for sprite in sorted(sprites):
        check_sprite(sprite)
    for name in (*BLOCKS, *ITEMS):
        require("model" in load(ASSETS / f"items/{name}.json"), f"Missing item model: {name}")
    for name in ("shaft", "water_wheel"):
        variants = load(ASSETS / f"blockstates/{name}.json")["variants"]
        model = f"veilmatics:block/{name}"
        require(variants == {"axis=x": {"model": model, "y": 90}, "axis=y": {"model": model, "x": 90},
                             "axis=z": {"model": model}}, f"Wrong axis models: {name}")

    parts = load(ASSETS / "blockstates/steam_generator.json")["multipart"]
    for facing, charge in product(DIRECTIONS, range(8)):
        state = {"facing": facing, "charge": str(charge)}
        active = [p["apply"] for p in parts if applies(p, state)]
        model = "veilmatics:block/steam_generator" + ("_charged" if charge else "")
        require(len(active) == 1 and active[0]["model"] == model
                and active[0].get("y", 0) == 90 * DIRECTIONS.index(facing), f"Wrong generator at {state}")
    for name in ("electrolysis_cell", "arcane_assembler"):
        variants = load(ASSETS / f"blockstates/{name}.json")["variants"]
        for rotation, facing in enumerate(DIRECTIONS):
            variant = variants[f"facing={facing}"]
            require(variant["model"] == f"veilmatics:block/{name}" and variant.get("y", 0) == rotation * 90,
                    f"Wrong {name} outlet: {facing}")
    check_cable()

    for name in ("belt", "chute", "mechanical_lift", "splitter"):
        parts = load(ASSETS / f"blockstates/{name}.json")["multipart"]
        facings = (None,) if name in ("chute", "mechanical_lift") else DIRECTIONS
        slopes = ("flat", "up", "down") if name == "belt" else (None,)
        upgrades = ("true", "false") if name == "belt" else (None,)
        for slope in slopes:
            suffix = f"_{slope}" if slope in ("up", "down") else ""
            base = f"veilmatics:block/{name}{suffix}"
            for rotation, facing in enumerate(facings):
                for occupied, upgraded in product(("true", "false"), upgrades):
                    state = {"occupied": occupied}
                    if facing:
                        state["facing"] = facing
                    if slope:
                        state.update(slope=slope, upgraded=upgraded)
                    active = [(part["apply"]["model"], part["apply"].get("y", 0)) for part in parts
                              if applies(part, state)]
                    expected = [(base, 90 * rotation)]
                    if occupied == "true":
                        expected.append((base + "_cargo", 90 * rotation))
                    if upgraded == "true":
                        expected.append((base + "_drive", 90 * rotation))
                    require(sorted(active) == sorted(expected), f"Wrong {name} models at {state}")

    # The sloped deck spans the whole block, meeting the flat belt at each end.
    for slope, angle in (("up", 45), ("down", -45)):
        model = load(ASSETS / f"models/block/belt_{slope}.json")
        deck, = [e for e in model["elements"] if "rotation" in e and e["from"][0] == 2]
        require(deck["from"][2] == 0 and deck["to"] == [14, 15, 16]
                and deck["rotation"] == {"origin": [8, 15, 8], "axis": "x", "angle": angle, "rescale": True},
                f"Check belt_{slope} deck endpoints")
        drive = load(ASSETS / "models/block/belt_drive.json")
        for part in drive["elements"]:
            x, y, z = part["from"]
            require(x >= 14 and y >= 7 and z >= 3, "Drive overlaps the deck or cargo lamp")
            part["from"][1] += 8
            part["to"][1] += 8
            part["rotation"] = deck["rotation"]
        require(drive == load(ASSETS / f"models/block/belt_{slope}_drive.json"),
                f"Drive must follow the belt_{slope} deck")

    parts = load(ASSETS / "blockstates/mechanical_press.json")["multipart"]
    for facing in DIRECTIONS:
        for progress, upgraded in product(range(10), ("true", "false")):
            state = {"facing": facing, "progress": str(progress), "upgraded": upgraded}
            active = [part["apply"]["model"] for part in parts if applies(part, state)]
            require(len(set(active)) == len(active) == 2 + (upgraded == "true"), f"Expected frame and ram at {state}")

    parts = load(ASSETS / "blockstates/alloy_furnace.json")["multipart"]
    for facing, heat, progress in product(DIRECTIONS, range(5), range(8)):
        state = {"facing": facing, "heat": str(heat), "progress": str(progress)}
        active = [p["apply"] for p in parts if applies(p, state)]
        model = "veilmatics:block/alloy_furnace" + ("_hot" if heat else "")
        require(len(active) == 1 and active[0]["model"] == model
                and active[0].get("y", 0) == 90 * DIRECTIONS.index(facing), f"Wrong furnace at {state}")

    parts = load(ASSETS / "blockstates/moon_resonator.json")["multipart"]
    for facing, progress in product(DIRECTIONS, range(40)):
        state = {"facing": facing, "progress": str(progress)}
        active = [p["apply"] for p in parts if applies(p, state)]
        model = "veilmatics:block/moon_resonator" + ("_stored" if progress else "")
        require(len(active) == 1 and active[0]["model"] == model
                and active[0].get("y", 0) == 90 * DIRECTIONS.index(facing), f"Wrong resonator at {state}")

    for machine, states in [
        ("moon_infuser", (dict(facing=f, charge=str(c), progress=str(p))
                          for f, c, p in product(DIRECTIONS, range(9), range(5)))),
        ("sluice", (dict(seconds=str(t), cycle=str(c)) for t, c in product(range(20), range(4)))),
    ]:
        parts = load(ASSETS / f"blockstates/{machine}.json")["multipart"]
        for state in states:
            active = [part["apply"]["model"] for part in parts if applies(part, state)]
            if machine == "moon_infuser":
                frame, = (part["apply"] for part in parts if part.get("when", {}).get("facing") == state["facing"])
                angle = DIRECTIONS.index(state["facing"]) * 90
                require(frame["model"] == "veilmatics:block/moon_infuser" and frame.get("y", 0) == angle,
                        f"Wrong infusion outlet at {state}")
            extras = (int(state["charge"]) + (state["progress"] != "0")
                      if machine == "moon_infuser" else int(state["seconds"]) >= 10)
            require(len(set(active)) == len(active) == 1 + extras, f"Invalid {machine} display: {state}")

    return len(sprites)


def check_drops(name, state, *extras):
    """Evaluate the block-state conditions in a normal harvest, including entry gates."""
    block = f"veilmatics:{name}"

    def matches(condition):
        if condition is None or condition == {"type": "minecraft:survives_explosion"}:
            return True
        require(condition["type"] == "minecraft:match_block" and condition["blocks"] == block,
                f"Invalid {name} loot condition: {condition}")
        for prop, value in condition["state"].items():
            if isinstance(value, dict):
                if not int(value["min"]) <= state[prop] <= int(value["max"]):
                    return False
            elif value != str(state[prop]):
                return False
        return True

    actual = []
    for pool in load(DATA / f"loot_table/blocks/{name}.json")["pools"]:
        entry, = pool["entries"]
        require(pool["rolls"] == 1 and entry["type"] == "minecraft:item"
                and not ({"conditions", "modifier"} & (pool.keys() | entry.keys())), f"Invalid {name} drop")
        if matches(pool.get("condition")) and matches(entry.get("condition")):
            actual.append(entry["name"])
    require(sorted(actual) == sorted([block, *extras]), f"Wrong {name} drops at {state}: {actual}")


def check_data():
    for path in DATA.rglob("*.json"):
        load(path)
    # Machine products cannot be crafted around their production steps.
    routes = [
        ("iron_plate", {"shaft", "water_wheel", "mechanical_press"}),
        ("moon_steel", {"moon_infuser", "iron_plate"}),
        ("steel_plate", {"alloy_furnace", "iron_plate"}),
        ("charged_moon_cell", {"moon_infuser", "moon_cell"}),
        ("charged_moon_cell", {"moon_resonator", "moon_cell", "water_wheel", "shaft"}),
        ("etched_crystal", {"steam_generator", "electrolysis_cell", "minecraft:copper_ingot",
                            "minecraft:amethyst_shard"}),
    ]
    products = {name for name, _ in routes}
    for path in (DATA / "recipe").glob("*.json"):
        result = load(path)["result"]["id"]
        require(result.removeprefix("veilmatics:") not in products, f"Machine bypass: {path}")

    for name in (*BLOCKS, "shaft_from_plates", "moon_cell", "moon_drive"):
        recipe = load(DATA / f"recipe/{name}.json")
        require(recipe["type"] == "minecraft:crafting_shaped", f"Recipe type: {name}")
        output = "shaft" if name == "shaft_from_plates" else name
        require(recipe["result"]["id"] == f"veilmatics:{output}", f"Recipe output: {name}")
        pattern = recipe["pattern"]
        require(1 <= len(pattern) <= 3 and 1 <= len(pattern[0]) <= 3
                and all(len(row) == len(pattern[0]) for row in pattern), f"Recipe dimensions: {name}")
        require(set("".join(pattern)) - {" "} == set(recipe["key"]), f"Recipe keys: {name}")
        inputs = set(recipe["key"].values())
        uses_plates = "veilmatics:iron_plate" in inputs
        require(uses_plates == (name in ("shaft_from_plates", "moon_infuser", "alloy_furnace", "power_cable")),
                f"Wrong plate dependency: {name}")
        if name in ELECTRIC:
            require(recipe["result"]["count"] == (8 if name == "power_cable" else 1), f"Wrong batch: {name}")
            require(("veilmatics:etched_crystal" in inputs) == (name == "arcane_assembler"),
                    f"Check first etched crystal dependency: {name}")
        unlock = load(DATA / f"advancement/recipes/{name}.json")
        recipe_id = f"veilmatics:{name}"
        crafted = unlock["criteria"]["crafted"]
        require(unlock["rewards"]["recipes"] == [recipe_id]
                and crafted["trigger"] == "minecraft:recipe_unlocked"
                and crafted["conditions"]["recipes"] == recipe_id, f"Wrong recipe unlock: {name}")
        part = unlock["criteria"]["has_part"]
        require(part["trigger"] == "minecraft:inventory_changed"
                and part["conditions"]["items"][0]["items"] in inputs
                and unlock["requirements"] == [["has_part", "crafted"]], f"Unreachable unlock: {name}")
        routes.append((output, {i.removeprefix("veilmatics:") for i in inputs}))

    available = {"#minecraft:planks", "minecraft:iron_ingot", "minecraft:copper_ingot", "minecraft:barrel",
                 "minecraft:amethyst_shard", "minecraft:cobblestone", "minecraft:furnace"}
    while more := {item for item, needs in routes if needs <= available} - available:
        available.update(more)
    for item, needs in routes:
        require(needs <= available, f"Unreachable recipe for {item}: {needs - available}")

    pickaxe = load(ROOT / "data/minecraft/tags/block/mineable/pickaxe.json")
    stone = load(ROOT / "data/minecraft/tags/block/needs_stone_tool.json")
    for name in BLOCKS:
        if name != "water_wheel":
            require(f"veilmatics:{name}" in stone["values"], f"Missing stone tool tag: {name}")
            require(f"veilmatics:{name}" in pickaxe["values"], f"Missing pickaxe tag: {name}")
        if name not in ("belt", "mechanical_press", "moon_infuser", "alloy_furnace"):
            check_drops(name, {})

    for progress, upgraded in product(range(10), ("true", "false")):
        extras = ["veilmatics:moon_steel"] if upgraded == "true" else []
        if progress:
            extras.append("minecraft:iron_ingot" if progress < 9 else "veilmatics:iron_plate")
        check_drops("mechanical_press", {"progress": progress, "upgraded": upgraded}, *extras)
    for progress in range(5):
        drop = "veilmatics:moon_steel" if progress == 4 else "veilmatics:iron_plate"
        check_drops("moon_infuser", {"progress": progress}, *([drop] if progress else []))
    for progress in range(8):
        check_drops("alloy_furnace", {"progress": progress}, *(["veilmatics:iron_plate"] if progress else []))
    check_drops("belt", {"upgraded": "false"})
    check_drops("belt", {"upgraded": "true"}, "veilmatics:moon_drive")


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
    statuses = ("no_power", "no_input", "ready", "working", "output_full", "output_ready",
                "normal", "fast", "upgrade", "outlet", "shaft", "axis", "water")
    furnace = ("paused", "outlet", "output_full", "no_input", "no_fuel", "ready", "working", "summary")
    resonator = ("status", "paused", "missing", "outlet", "full", "shaft", "axis", "water", "running",
                 "electric", "backup", "power")
    generator = ("summary", "paused", "no_water", "no_fuel", "ready", "cooling", "stored",
                 "no_cooling", "recycling", "unloaded")
    electric = ("paused", "water", "copper", "amethyst", "steel", "crystal", "full", "byproduct", "power",
                "etching", "assembly")
    cells = ("cell_wait", "cell_full", "cell_ready", "cell_return", "cell_power", "wait", "world", "roof")
    required = {"itemGroup.veilmatics", "dock.veilmatics.drive", "dock.veilmatics.retrofit_press",
                "dock.veilmatics.cell_empty", "dock.veilmatics.cell_charged", "dock.veilmatics.upward",
                "tooltip.veilmatics.mechanical_press", "tooltip.veilmatics.iron_plate", "tooltip.veilmatics.etched_crystal",
                "tooltip.veilmatics.splitter", "dock.veilmatics.splitter_sample", "dock.veilmatics.right_short",
                *(f"item.veilmatics.{i}" for i in ITEMS),
                *(f"block.veilmatics.{b}" for b in BLOCKS),
                *(f"status.veilmatics.press.{s}" for s in statuses),
                *(f"status.veilmatics.alloy_furnace.{s}" for s in furnace),
                *(f"status.veilmatics.moon_resonator.{s}" for s in resonator),
                *(f"status.veilmatics.steam_generator.{s}" for s in generator),
                *(f"status.veilmatics.electric.{s}" for s in electric),
                *(f"tooltip.veilmatics.{b}" for b in ELECTRIC),
                *(f"status.veilmatics.moon.{s}" for s in cells),
                *(f"status.veilmatics.belt.{s}" for s in ("upgraded", "fast")),
                *(f"status.veilmatics.splitter.{s}" for s in ("round_robin", "filtered", "wait_front", "wait_side", "invalid")),
                *(f"status.veilmatics.lift.{s}" for s in ("oversize", "unpowered", "ready", "blocked")),
                "frontier.veilmatics.options", "frontier.veilmatics.loop_preview",
                "frontier.veilmatics.workshop", "frontier.veilmatics.industry",
                *(f"frontier.veilmatics.layout.{key}" for key in ("next", "compass", "belt", "front")),
                *(f"frontier.veilmatics.trial.{step}" for step in range(3)),
                *(f"frontier.veilmatics.{page}.{row}" for page, row in product(range(27), range(4)))}
    required.add("key.category.veilmatics.camera")
    required.update(f"frontier.veilmatics.ahead.{page}" for page in range(13, 17))
    required.update(f"key.veilmatics.{key}" for key in ("toggle", "plan", "left", "right"))
    hud_args = {"planning": 1, "follow": 1, "empty": 0, "reachable": 3, "blocked": 3,
                "support": 3, "modes": 2, "view": 2, "pan": 4, "hotbar": 0}
    for name, count in hud_args.items():
        key = f"hud.veilmatics.{name}"
        require(key in en and en[key].count("%s") == count, f"Check HUD arguments: {key}")
    require(en.get("dock.veilmatics.selected", "").count("%s") == 1, "Check selected device label")
    missing = (required | en.keys() | zh.keys()) - (en.keys() & zh.keys())
    require(not missing, f"Missing or mismatched translation keys: {sorted(missing)}")
    def arguments(text):
        return sorted(re.findall(r"%(?:\d+\$)?s", text))

    for key in en:
        require(en[key] and zh[key] and arguments(en[key]) == arguments(zh[key]), f"Check translation: {key}")
    for phase in ("cell_power", "cell_return", "wait", "world", "roof"):
        require(arguments(en[f"status.veilmatics.moon.{phase}"]) == ["%1$s", "%2$s"], f"Cell ports: {phase}")
    require(arguments(en["status.veilmatics.alloy_furnace.summary"]) == ["%1$s", "%2$s", "%3$s"],
            "Check furnace status, heat and progress")
    require(arguments(en["status.veilmatics.moon_resonator.status"]) == ["%1$s", "%2$s"],
            "Check resonator progress and status")
    require(arguments(en["status.veilmatics.steam_generator.summary"]) == ["%1$s", "%2$s"],
            "Check generator status and remaining pulses")
    for tool in ("drive", "retrofit_press"):
        require(arguments(en[f"dock.veilmatics.{tool}"]) == ["%s"], f"Missing {tool} key binding")
    for key in ("tooltip.veilmatics.splitter", "status.veilmatics.splitter.filtered",
                "status.veilmatics.splitter.wait_front", "status.veilmatics.splitter.wait_side"):
        require(arguments(en[key]) == ["%s"], f"Check splitter argument: {key}")
    require(arguments(en["dock.veilmatics.splitter_sample"]) == ["%s"] * 3, "Check splitter keys and sample")
    print(f"Resources OK: {len(en)} bilingual keys, {sprites} local 16x16 sprites, "
          "80 press, 160 furnace, 180 infuser, 160 resonator, 80 sluice, 60 transport and 6 axis states; "
          "104 electric states (64 cable layouts), progression and drops.")


if __name__ == "__main__":
    main()
