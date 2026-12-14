"""Check the M1 assets and recipes. Optionally pass a vanilla 26.4 client JAR."""
import argparse
import json
from pathlib import Path
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1] / "src/main/resources"
ASSETS = ROOT / "assets/veilmatics"
DATA = ROOT / "data/veilmatics"
BLOCKS = ("mechanical_press", "shaft", "water_wheel")


def require(condition, detail):
    if not condition:
        raise ValueError(detail)


def load(path):
    def unique(pairs):
        result = dict(pairs)
        require(len(result) == len(pairs), f"Duplicate JSON key in {path}")
        return result

    return json.loads(path.read_text(encoding="utf-8"), object_pairs_hook=unique)


def check_models(client_files):
    def reference(name, folder, suffix):
        namespace, location = name.split(":", 1)
        path = f"assets/{namespace}/{folder}/{location}.{suffix}"
        if namespace == "minecraft":
            if client_files:
                require(path in client_files, f"Missing vanilla resource: {path}")
        else:
            require((ROOT / path).is_file(), f"Missing resource: {path}")

    def visit(node):
        if isinstance(node, list):
            for child in node:
                visit(child)
        elif isinstance(node, dict):
            for key, value in node.items():
                if key in ("model", "parent") and isinstance(value, str):
                    reference(value, "models", "json")
                if key == "textures":
                    for texture in value.values():
                        if not texture.startswith("#"):
                            reference(texture, "textures", "png")
                visit(value)

    for path in ASSETS.rglob("*.json"):
        obj = load(path)
        visit(obj)
        for element in obj.get("elements", []):
            for face in element["faces"].values():
                texture = face["texture"]
                if texture.startswith("#"):
                    require(texture[1:] in obj.get("textures", {}), f"Unknown texture {texture} in {path}")
                else:
                    reference(texture, "textures", "png")
    for name in (*BLOCKS, "iron_plate"):
        require("model" in load(ASSETS / f"items/{name}.json"), f"Missing item model: {name}")
    for name in ("shaft", "water_wheel"):
        variants = load(ASSETS / f"blockstates/{name}.json")["variants"]
        require(set(variants) == {"axis=x", "axis=y", "axis=z"}, f"Incomplete axes: {name}")

    parts = load(ASSETS / "blockstates/mechanical_press.json")["multipart"]
    for facing in ("north", "east", "south", "west"):
        for progress in range(10):
            state = {"facing": facing, "progress": str(progress)}
            active = [part["apply"]["model"] for part in parts
                      if all(state[k] in v.split("|") for k, v in part["when"].items())]
            require(len(set(active)) == len(active) == 2, f"Expected frame and ram at {state}")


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
        require(uses_plates == (name == "shaft_from_plates"), f"Wrong plate dependency: {name}")
        unlock = load(DATA / f"advancement/recipes/{name}.json")
        require(f"veilmatics:{name}" in unlock["rewards"]["recipes"], f"Wrong recipe unlock: {name}")
    pickaxe = load(ROOT / "data/minecraft/tags/block/mineable/pickaxe.json")
    for name in ("mechanical_press", "shaft"):
        require(f"veilmatics:{name}" in pickaxe["values"], f"Missing pickaxe tag: {name}")

    # Evaluate the press's match_block progress conditions under normal mining.
    pools = load(DATA / "loot_table/blocks/mechanical_press.json")["pools"]
    for progress in range(10):
        actual = []
        for pool in pools:
            require("conditions" not in pool and pool["rolls"] == 1, "Invalid press loot pool")
            condition = pool.get("condition", {})
            if condition.get("type") == "minecraft:match_block":
                require(condition["blocks"] == "veilmatics:mechanical_press", "Wrong match_block target")
                value = condition["state"]["progress"]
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
    check_models(files)
    check_data()
    en, zh = (load(ASSETS / f"lang/{lang}.json") for lang in ("en_us", "zh_cn"))
    statuses = ("no_power", "no_input", "ready", "working", "output_full", "output_ready")
    required = {"itemGroup.veilmatics", "item.veilmatics.iron_plate",
                *(f"block.veilmatics.{b}" for b in BLOCKS),
                *(f"status.veilmatics.press.{s}" for s in statuses)}
    required.add("key.category.veilmatics.camera")
    required.update(f"key.veilmatics.{key}" for key in ("toggle", "plan", "left", "right"))
    hud_args = {"planning": 1, "follow": 1, "empty": 0, "reachable": 3, "blocked": 3,
                "support": 3, "modes": 2, "view": 2, "pan": 4, "hotbar": 0}
    for name, count in hud_args.items():
        key = f"hud.veilmatics.{name}"
        require(key in en and en[key].count("%s") == count, f"Check HUD arguments: {key}")
    require(required <= en.keys() == zh.keys(), "Missing or mismatched translation keys")
    for key in en:
        require(en[key] and zh[key] and en[key].count("%s") == zh[key].count("%s"),
                f"Check translation: {key}")
    print(f"Resources OK: {len(en)} bilingual keys, 40 press states, 10 loot outcomes.")


if __name__ == "__main__":
    main()
