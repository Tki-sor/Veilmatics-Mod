"""Focused regression fixtures for python3 -m unittest discover -s tools."""
import json
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch

import check_resources as check


class ResourceValidationTests(unittest.TestCase):
    def setUp(self):
        temporary = TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.root = Path(temporary.name)
        self.assets = self.root / "assets/veilmatics"
        self.data = self.root / "data/veilmatics"
        roots = patch.multiple(check, ROOT=self.root, ASSETS=self.assets, DATA=self.data)
        roots.start()
        self.addCleanup(roots.stop)

    def write_json(self, path, payload):
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(json.dumps(payload), encoding="utf-8")

    def fixture_models(self, parent):
        parent_path = self.assets / "models/block/parent.json"
        self.write_json(parent_path, parent)
        self.write_json(self.assets / "models/block/child.json", {
            "parent": "veilmatics:block/parent",
            "elements": [{"faces": {"east": {"texture": "#east"}}}],
        })
        return parent_path

    def test_invalid_alternative_on_a_reachable_part(self):
        domains = {"fold": ["north_east", "north_west"], "second": [True, False]}
        valid = {"when": {"fold": "north_east|north_west", "second": "!false"}}
        check.validate_terms("switch", [valid], domains)
        invalid = {"when": {"second": "true", "fold": "north_east|north_south|north_west"}}
        self.assertTrue(check.applies(invalid, {"fold": "north_east", "second": "true"}))
        with self.assertRaisesRegex(ValueError, "invalid fold value north_south"):
            check.validate_terms("switch", [invalid], domains)

    def test_child_resolves_parent_texture(self):
        sprite = self.assets / "textures/block/port.png"
        sprite.parent.mkdir(parents=True)
        sprite.touch()
        self.fixture_models({"textures": {"east": "veilmatics:block/port"}})
        self.assertEqual(check.check_model_assets(), (2, {sprite}))

    def test_child_rejects_missing_parent_slot(self):
        self.fixture_models({"textures": {}})
        with self.assertRaisesRegex(ValueError, "Unknown texture #east"):
            check.check_model_assets()

    def test_child_rejects_missing_inherited_sprite(self):
        self.fixture_models({"textures": {"east": "veilmatics:block/missing"}})
        with self.assertRaisesRegex(ValueError, "Missing resource: .*missing.png"):
            check.check_model_assets()

    def test_rejects_model_parent_cycle(self):
        self.fixture_models({"parent": "veilmatics:block/child"})
        with self.assertRaisesRegex(ValueError, "Circular model parent"):
            check.check_model_assets()

    def test_inlet_and_electrodes_keep_the_existing_footprint(self):
        models = self.assets / "models/block"
        cell = "veilmatics:block/electrolysis_cell"
        self.write_json(models / "electrolysis_cell_locked.json", {"parent": cell})
        sample = {"type": "minecraft:composite", "models": [
            {"model": cell}, {"model": "veilmatics:block/cell_parked"},
        ]}
        item = self.assets / "items/electrolysis_cell.json"
        self.write_json(item, {"model": sample})
        self.write_json(models / "cell_parked.json", {"elements": [
            {"from": [3, 6, 4], "to": [4, 12, 5], "faces": {"east": {}}},
        ]})

        def frame(extra):
            self.write_json(models / "electrolysis_cell.json", {"elements": [
                {"from": [2, 13, 4], "to": [6, 15, 8], "faces": {"up": {}}}, extra,
            ]})
            check.check_cell_clearances()

        # Facing the same way and touching along an edge is safe.
        rail = {"from": [2, 13, 8], "to": [6, 15, 9], "faces": {"up": {}}}
        frame(rail)
        with self.assertRaisesRegex(ValueError, "Coplanar up"):
            frame({**rail, "from": [2, 13, 7.99]})
        with self.assertRaisesRegex(ValueError, "top inlet"):
            frame({**rail, "to": [6.2, 15, 9]})
        with self.assertRaisesRegex(ValueError, "single-block"):
            frame({**rail, "to": [6, 16.01, 9]})
        sample["models"].pop()
        self.write_json(item, {"model": sample})
        with self.assertRaisesRegex(ValueError, "parked pair"):
            frame(rail)

    def test_store_retains_only_the_label(self):
        path = self.data / "loot_table/blocks/works_crate.json"
        entry = {"type": "minecraft:item", "name": "veilmatics:works_crate"}
        data = {"type": "minecraft:block", "pools": [{"rolls": 1, "entries": [entry]}]}
        for components in [None, ["minecraft:custom_name", "minecraft:container"], ["minecraft:lock"]]:
            if components is not None:
                entry["modifier"] = {"type": "minecraft:copy_components",
                                     "include": components, "source": "block_entity"}
            self.write_json(path, data)
            with self.assertRaisesRegex(ValueError, "label transfer"):
                check.check_drops("works_crate", {})
        entry["modifier"]["include"] = ["minecraft:custom_name"]
        self.write_json(path, data)
        check.check_drops("works_crate", {})

    def test_rejects_drive_drop_on_unupgraded_splitter(self):
        path = self.data / "loot_table/blocks/splitter.json"
        drive_gate = {
            "type": "minecraft:match_block", "blocks": "veilmatics:splitter",
            "state": {"upgraded": "true"},
        }
        data = {"type": "minecraft:block", "pools": [
            {"rolls": 1, "entries": [{"type": "minecraft:item", "name": "veilmatics:splitter"}]},
            {"rolls": 1, "entries": [{"type": "minecraft:item", "name": "veilmatics:moon_drive",
                                     "condition": drive_gate}]},
        ]}
        self.write_json(path, data)
        check.check_drops("splitter", {"upgraded": "false"})
        check.check_drops("splitter", {"upgraded": "true"}, "veilmatics:moon_drive")
        drive_gate["state"]["upgraded"] = "false"
        self.write_json(path, data)
        with self.assertRaisesRegex(ValueError, "Wrong splitter drops"):
            check.check_drops("splitter", {"upgraded": "false"})
        with self.assertRaisesRegex(ValueError, "Wrong splitter drops"):
            check.check_drops("splitter", {"upgraded": "true"}, "veilmatics:moon_drive")

    @patch.object(check, "PLACEMENT_VARIANTS", ("sample_cover",))
    def test_placement_variant_cannot_skip_original_material(self):
        normal = {"work_lamp": {"result": {"id": "veilmatics:work_lamp"}}}
        check.check_placement_variants(normal)
        with self.assertRaisesRegex(ValueError, "placement form"):
            check.check_placement_variants({**normal, "another_name": {"result": {"id": "veilmatics:sample_cover"}}})
        with self.assertRaisesRegex(ValueError, "own crafting route"):
            check.check_placement_variants({"sample_cover": normal["work_lamp"]})
        with patch.object(check, "CRAFTED_BLOCKS", ("sample_cover",)):
            with self.assertRaisesRegex(ValueError, "marked as a placement variant"):
                check.check_placement_variants({})

    def test_argument_positions_not_word_order_or_repetition(self):
        self.assertEqual(check.arguments("[%3$s] / [%3$s]", "guide"), {3})
        self.assertEqual(check.arguments("%s %s %%", "guide"), {1, 2})
        with self.assertRaisesRegex(ValueError, "Invalid translation argument"):
            check.arguments("%d", "guide")
