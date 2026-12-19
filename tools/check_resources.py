"""Check the assets and recipes. Optionally pass a vanilla 26.4 client JAR."""
from collections import Counter
from functools import cache
from itertools import combinations, product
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
EARLY_BLOCKS = ("sluice", "moon_infuser", "moon_resonator", "alloy_furnace", "mechanical_press", "shaft",
                "water_wheel", "belt", "chute", "mechanical_lift", "splitter", *ELECTRIC)
FOUNDRY_DESIGN = {
    'induction_hearth': ('plant_viewport', 'plant_service'),
    'melt_crucible': ('plant_viewport', 'plant_viewport'),
    'hearth_winding': ('plant_viewport', 'plant_vent'),
    'charge_hatch': ('plant_socket', 'plant_socket'),
    'casting_tap': ('plant_socket', 'plant_viewport'),
    'charge_regenerator': ('plant_viewport', 'plant_vent'),
}
PRESS_LIFT_BLOCKS = ("hall_press_lift_rail", "hall_press_lift_head", "hall_press_lift_dock")
PRESS_MATERIAL_BLOCKS = ("hall_press_intake", "hall_press_pusher", "hall_press_rollout")
MACHINE_HALL_BLOCKS = (
    "assembly_indexer", "assembly_nest", "assembly_ram",
    "bucket_boot", "bucket_chain_section", "bucket_elevator_head",
    "tippler_cradle", "tippler_drive", "tippler_ring",
)
CRAFTED_BLOCKS = (*MACHINE_HALL_BLOCKS, "etching_manifold", "etch_gantry_rail", "train_field_end", "train_cooler", "train_return_tap", "train_diffuser", "train_alternator", "train_thrust_bearing", "train_impulse_wheel", "train_expansion_wheel", "train_steam_chest", "train_inlet", "train_exhaust", "press_crown_link", *PRESS_MATERIAL_BLOCKS, *PRESS_LIFT_BLOCKS, "hall_press_eccentric", "hall_press_control", "hall_press_column", "hall_press_beam", "hall_press_ram", "hall_press_bed", "bar_turn_rack", "field_contactor", "stockyard_spillway", "bar_feed_slide", "stockyard_draw_grate", "bar_feed_cradle", "forge_rope_drum", "forge_running_block", "stockyard_stackway","stockyard_tripper", "lock_return_dock", "lock_weighbridge", "canal_lift", "lock_guide", "lock_landing", "lock_sluice", "rail_fluid_header", "rail_fluid_riser", "rail_fluid_coupler", "copying_stop", "boring_bar_guide", 'aggregate_stacker', 'stockyard_apron', 'stockyard_revetment', 'toe_reclaimer', "through_bearing", "quarry_scraper_dock", "dynamo_bearing", "armature_stack", "armature_cheek", "dynamo_tail_bearing", "field_pole", "return_yoke", "wound_yoke", "dynamo_brush", "turning_headstock", "turning_tailstock", "forming_wire","couch_roll", "clay_washer", "settling_bed", "filter_platen", "clay_cutter", "quarry_paving_rack", "hearth_lift", "etching_diverter", "kelp_capstan", "culture_float", "kelp_dropper", "mariculture_inlet", "quarry_grade_post", "quarry_backfill_chute", "etching_transfer", "hearth_charger", "walking_hearth", "hearth_firebox", "soak_arch", "hearth_exit", "quench_drain", "kiln_drying_rack", "quench_rail", "forge_pickup", "quench_hook", "quench_trough", "quench_manifold", "quench_apron", "saw_runway", "travelling_saw", "resonant_relay", "forge_hoist", "forge_upright", "forge_crossbeam", "hammer_tup", "swage_anvil", "ring_fuller", "forge_hearth", "index_bearing", "nursery_glazing", "nursery_lamp", "condensate_gutter", "dressing_motor", "dressing_bed", "dressing_saw", "quarry_water_box", "specimen_feed", "drill_jig", "resonant_engraver", "resonant_emitter", "quarry_cross_slide", "wire_saw_drive", "quarry_sheave", "quarry_slide", "cane_planter", "pressure_shell", "pressure_manway", "kiln_recuperator", "terrace_headgate", "terrace_inlet", "reed_terrace", "cane_reel", "pallet_changer", "roll_bender", "bending_roll", "roll_chock", "screwdown_chock", "sheet_feed_table", "sheet_takeoff_table", "etching_settler", "spring_lens", "spring_bowl", "tool_exchange", "quill_stage", "calcining_firebox", "kiln_draw_arch", "kiln_charge_bell", "firing_course", "kiln_crossflue", 'wheel_bearing', 'wheel_axle', 'wheel_spoke', 'wheel_bucket', 'wheel_nozzle', 'wheel_tailrace', 'wheel_shaft_end', "research_pavilion", "analysis_bus", "specimen_bay", "beam_steady", "geothermal_wellhead", "geothermal_casing", "bore_exchanger", "well_steam_valve", "crosshead_pump", "etching_platen", "etching_laminator", "etching_board_gate", "aqueduct", "aqueduct_pier", "aqueduct_weir", "gangue_screen", "seismic_recorder", "drop_hammer", "geophone", "engine_main_bearing", "engine_crank_throw", "crosshead_guide", "power_cylinder", "engine_steam_chest", "engine_exhaust_hood", "engine_output_bearing", "air_priority_valve", "spindle_turret", "twin_runway", "portal_landing", "shore_intake", "etching_hall", "etching_bath", "etching_electrode", "etching_stock", "etching_crystal", "etching_grains", "etching_rinse", "countercage_dock", "carbon_filter", "ion_column", "rinse_head", "dew_chiller", "dew_coil", "portal_headstock", "portal_spar", 'air_manifold', 'air_receiver', 'piston_compressor', 'air_expander', 'air_bottle_dock', "mine_gallery", "ore_drawbell", "well_head", "well_screen", "well_recharge", "line_pulley", "belt_take_up", "gearbox_selector", "pit_capstan", "gearbox_inlet", "gearbox_takeoff", "pinion_wheel", "bull_wheel", "line_shaft_post", "pit_winder", "shaft_collar", "skip_guide", "head_sheave", "ore_tippler", "wash_headworks", "wash_flume", "gravity_screen", "magnetic_drum", "foundry_tuyere", *FOUNDRY_DESIGN, *EARLY_BLOCKS, "power_disconnect", "feeder_governor", "thermal_breaker", "demand_watch", "wire_bridge", "supply_yoke", "span_mast", "line_winding", "gravity_winch", "weight_frame",
           "sunwell", "sun_riser", "sun_crown", "heliostat", "moon_lens", "moon_carousel", "lunarium", "lunar_heat_receiver", "lunar_grid_tap", "lunar_temper", "lunar_bank", "lunar_aperture", "lunar_feed", "lunar_discharge", "dusk_glass", "powered_mine", "lode_gauge", "ore_crusher", "crusher_roll", "forming_die", "recovery_sluice", "magnetic_separator", "timber_mill", "precision_works", "workholding_bed", "machining_port", "machining_drive", "boring_slide", "profile_spindle", "crystal_pan", "optical_polisher", "optical_spindle", "pulp_screen", "gear_lathe", "indexing_head", "coastal_still", "desal_port", "flash_vessel", "distiller_bundle", "glass_kiln", "reservoir_gate", "dam_crest", "dam_wall", "dam_intake", "glassworks_core", "glassworks_bath", "glassworks_electrode", "glassworks_mouth", "annealing_roll", "cooling_hood", "exhaust_duct", "cistern", "cistern_valve", "hydro_hoist", "hoist_frame", "return_tray", "hoist_balance", "power_accumulator", "tally_counter", "split_yoke", "flow_vane", "flow_plotter", "equalizing_valve", "stock_sensor", "continuous_caster", "chill_roll", "casting_trough", "casting_diverter", "salvage_bench", "carbon_head", "capacitor_bank", "capacitor_tap", "surplus_coil", "fuel_balancer", "moon_cell_generator", "pipe_vise", "rotary_fixture", "traverse_index", "spindle_turnout", "traverse_way", "brine_works", "brine_vat", "growth_rack", "brine_header",
          "metered_feeder", "electric_motor", "impulse_turbine", "exhaust_turbine", "return_casing", "draft_stack", "isolation_frame", "plant_frame", "plant_service_frame", "steam_condenser", "condenser_receiver", "condenser_fins", "condenser_drain", "steam_reservoir", "steam_vessel", "steam_receiver", "steam_header", "blast_foundry", "blast_section", "blast_stove", "induction_coil", "charcoal_kiln", "kiln_chamber", "wire_mill", "winding_head", "strip_payoff", "shaft_alternator", "rotor_bed", "field_coil", "rotor_takeoff", "wind_mast", "wind_foot", "sail_bearing", "canvas_vane", "copper_vane", "rotor_weight", "switchboard", "incoming_feeder", "outgoing_feeder", "bus_winding", "storage_bay", "steam_duct", "steam_drum", "steam_engine", "flywheel_starter", "amethyst_collector", "river_pump", "rock_condenser", "heat_bridge", "recuperator", "wet_tower", "spill_weir", "head_runner", "inertia_spindle", "flywheel_axle", "flywheel_spoke", "flywheel_rim", "flywheel_clutch",
          "ridge_turbine", "foldwing_turbine", "shaft_clutch", "shaft_elbow", "shaft_fork", "fluid_pipe", "saddle_pipe", "surge_tank", "riser_glass", "rain_crown", "rain_trough",
          "crystal_retort", "crystal_bed", "plating_bath", "coppice_mill", "coppice_bed", "reflux_still", "wash_gallery", "makeup_valve", "waterworks_core", "vessel_chamber", "vessel_glass", "vessel_impeller", "vessel_port",
          "industrial_analyzer", "sample_carousel", "sample_track", "phase_lens", "canopy_optic", "cell_rack", "cell_dock", "mill_floor", "bay_panel", "azimuth_tile",
          "pier_column", "gallery_truss", "gallery_steps",
          "service_deck", "guard_rail", "work_lamp", "heron_lamp", "spur_arm", "sample_sorter", "merge_gate", "freight_gate", "roll_stand", "casing_press", "yard_light", "yard_lens", "line_semaphore", "call_board", "indicator_rod", "flap_board", "shift_clock", "blueprint_bench", "ratio_balance", "tape_splicer", "tape_deck", "chart_recorder", "gap_watch", "witness_relay", "pallet_rack", "stacker", "cam_drum", "moon_post", "prism_mirror", "prism_selector", "bridge_crane", "crane_stop", "crane_indexer", "dispatch_table", "case_roller", "transfer_tray", "twin_outfeed", "weigh_pan", "picker_arm", "lot_gate", "shuttle_dock", "wayside_loader", "loading_yoke", "dispatch_mast", "ropeway_station", "rope_mast", "rope_turn", "rope_loader", "bucket_dock", "freight_dispatcher", "restock_gauge", "freight_hub", "warehouse_controller", "warehouse_bay", "warehouse_port", "warehouse_shuttle", "warehouse_track", "freight_gallery", "point_stand", "jig_table", "locator_table", "assembly_gantry", "kitting_rail", "stock_grip", "preassembly_head", "assembly_outfeed", "route_flag", "die_drum", "order_rack", "deviation_relay", "demand_feeder", "stock_carousel", "penstock")
# Alternate placement forms keep the full block, loot and item contract, not a new recipe.
PLACEMENT_VARIANTS = ("works_crate", "inset_lamp", "pipe_stand", "fin_bank", "dose_meter", "float_switch", "shuttle_valve",
                      "relay_pump", "lava_ladle", "thermopile", "stock_gate", "riffle_table", "swage_mill", "landing_head", "pairing_drum", "crane_rail", "bander", "picking_bench")
MACHINED_BLOCKS = ("beaded_form_roll", "grooved_form_roll")
BLOCKS = (*CRAFTED_BLOCKS, *PLACEMENT_VARIANTS, *MACHINED_BLOCKS)
ITEMS = ('hardened_mandrel', 'hardened_race', 'stepped_shaft', 'forged_ring', "machining_pallet", "loaded_bearing_pallet", 'rolled_steel_sleeve', 'curved_steel_panel', "rail_tank_cart", "iron_plate", "iron_blank", "copper_strip", "copper_wire", "signal_wire", "motor_coil", "steel_gear", "crushed_iron", "crushed_copper", "moon_steel", "steel_plate", "moon_cell", "charged_moon_cell", "moon_drive", "rotary_gripper", "etched_crystal",
         "machine_casing",
         "control_circuit",
         "load_specimen",
         "induction_specimen",
         "precision_bearing",
         "silica_plate",
         "lens_blank", "empty_canister", "water_canister", "compressed_air_flask", "rinse_canister",
         "arcane_chip", "resonant_flux", "geologic_sampler", "power_probe", "demand_slip", "flow_chart", "shift_card", "trace_roll", "punched_strip", "parcel", "site_docket", "site_case")
DIRECTIONS = ("north", "east", "south", "west")


def require(condition, detail):
    if not condition:
        raise ValueError(detail)


def parse(text, source):
    def unique(pairs):
        result = dict(pairs)
        require(len(result) == len(pairs), f"Duplicate JSON key in {source}")
        return result

    return json.loads(text, object_pairs_hook=unique)


def load(path):
    return parse(path.read_text(encoding="utf-8"), path)


def check_hud():
    for key in ("riffle_console", "swage_console", "quench_console", "thermal_console", "blast_console"):
        sample = (ASSETS / "textures/gui/process" / f"{key}.png").read_bytes()[:24]
        require(sample.startswith(b"\x89PNG\r\n\x1a\n")
                and struct.unpack_from(">II", sample, 16) == (204, 122), f"Wrong process sheet: {key}")
    root = ASSETS / "textures/gui/sprites"
    controls = {
        "hotbar": (182, 22), "hotbar_selection": (24, 23), "pocket": (22, 22),
        "hotbar_offhand_left": (29, 24), "hotbar_offhand_right": (29, 24),
        "hotbar_attack_indicator_progress": (18, 18), "hotbar_attack_indicator_background": (18, 18),
        "numbers": (180, 7), "selected_number": (180, 7),
        "effect": (24, 24), "effect_ambient": (24, 24),
        "jump_rail": (182, 5), "jump_lock": (182, 5), "jump_charge": (182, 5), "locator_rail": (182, 5),
        "tool": (20, 20), "tool_active": (20, 20), "recipe": (160, 32),
    }
    panels = {f"tooltip/workshop_{part}": (32, 32) for part in ("background", "frame")}
    sizes = {f"workshop/{name}": wh for name, wh in controls.items()}
    for key, size in (sizes | panels).items():
        path = root / (key + ".png")
        header = path.read_bytes()[:33]
        require(header.startswith(b"\x89PNG\r\n\x1a\n\x00\x00\x00\rIHDR")
                and struct.unpack_from(">II", header, 16) == size, f"Wrong UI sprite dimensions: {key}")
        if key == "workshop/recipe":
            scaling = load(path.with_suffix(".png.mcmeta"))["gui"]["scaling"]
            require(scaling == {"type": "nine_slice", "width": 160, "height": 32,
                                "border": {"left": 29, "right": 4, "top": 7, "bottom": 7},
                                "stretch_inner": True}, "Toast icon shelf or end rails distorted")
        if key in panels:
            scaling = load(path.with_suffix(".png.mcmeta"))["gui"]["scaling"]
            require(scaling == {"type": "nine_slice", "width": 32, "height": 32,
                                "border": 11, "stretch_inner": True}, f"Tooltip margins disagree: {key}")


def check_sprite(path):
    with path.open("rb") as png:
        header = png.read(33)
    require(len(header) == 33 and header.startswith(b"\x89PNG\r\n\x1a\n\x00\x00\x00\rIHDR"),
            f"Invalid PNG header: {path}")
    width, height = struct.unpack_from(">II", header, 16)
    if path.stem.startswith(("belt_move_", "belt_run_")):
        frames = 8 if path.stem.startswith("belt_move_") else 4
        require((width, height) == (16, frames * 16), f"Wrong conveyor cadence: {path}")
        animation = load(path.with_suffix(".png.mcmeta")).get("animation")
        require(animation == {"frametime": 1, "interpolate": False}, f"Wrong conveyor metadata: {path}")
    elif path.stem in ("fin_current", "rain_current", "wet_film"):
        require((width, height) == (16, 128), f"Expected eight header frames: {path}")
        animation = load(path.with_suffix(".png.mcmeta")).get("animation")
        require(animation == {"frametime": 3, "interpolate": False}, f"Wrong header cadence: {path}")
    elif path.stem == "pit_sheave_wheel_moving":
        require((width,height)==(16,128) and load(path.with_suffix(".png.mcmeta"))["animation"]=={"frametime":2}, "Eight working wheel frames only")
    elif path.stem == "crusher_roll_teeth_live":
        require((width, height) == (16, 64), f"Expected four working roller frames: {path}")
        animation = load(path.with_suffix(".png.mcmeta")).get("animation")
        require(animation == {"frametime": 2, "interpolate": False}, f"Wrong working roller cadence: {path}")
    elif path.stem == "recovery_sluice_water":
        require((width, height) == (16, 64), f"Expected four sluice water frames: {path}")
        animation = load(path.with_suffix(".png.mcmeta")).get("animation")
        require(animation == {"frametime": 3, "interpolate": False}, f"Wrong sluice flow cadence: {path}")
    elif path.stem == "lunarium_focus":
        require((width, height) == (16, 160), f"Expected one 10-tick optical sweep: {path}")
        animation = load(path.with_suffix(".png.mcmeta")).get("animation")
        require(animation == {"frametime": 1, "interpolate": False}, f"Wrong optical cadence: {path}")
    elif path == ASSETS / "textures/block/roll_casting_iron.png":
        # A 4x4 atlas of 16px casting swatches, not a 64px repeating block face.
        require((width, height) == (64, 64) and not path.with_suffix(".png.mcmeta").exists(),
                "The cold mill uses sixteen static 16px swatches")
    else:
        require((width, height) == (16, 16), f"Expected 16x16, got {width}x{height}: {path}")


def validate_terms(name, parts, domains):
    # The native multipart loader validates every alternative before matching.
    # A valid arm cannot rescue an invalid sibling in the same OR expression.
    allowed = {k: {str(value).lower() for value in values} for k, values in domains.items()}
    for part in parts:
        for key, terms in part.get("when", {}).items():
            require(key in allowed, f"{name}: unknown property {key}")
            for term in terms.split("|"):
                require(term.removeprefix("!") in allowed[key], f"{name}: invalid {key} value {term}")


def applies(part, state):
    for key, terms in part.get("when", {}).items():
        require(key in state, f"Unknown property {key} in {part}")
        if not any(state[key] != term[1:] if term.startswith("!") else state[key] == term
                   for term in terms.split("|")):
            return False
    return True


def check_cable():
    model = "veilmatics:block/power_cable"
    parts = load(ASSETS / "blockstates/power_cable.json")["multipart"]
    rotations = {"north": (0, 0), "east": (0, 90), "south": (0, 180),
                 "west": (0, 270), "up": (270, 0), "down": (90, 0)}
    terms = dict.fromkeys((*rotations, "sleeper"), ("false", "true"))
    validate_terms("power_cable", parts, terms)
    for flags in product(("false", "true"), repeat=len(terms)):
        state = dict(zip(terms, flags))
        active = [p["apply"] for p in parts if applies(p, state)]
        actual = [(p["model"], p.get("x", 0), p.get("y", 0)) for p in active]
        expected = [(model, 0, 0)] + [(model + "_arm", *rotations[d]) for d in rotations if state[d] == "true"]
        if state["sleeper"] == "true":
            expected.append(("veilmatics:block/rail_sleeper", 0, 0))
        require(sorted(actual) == sorted(expected), f"Wrong copper cable connections at {state}")

    joint, = load(ASSETS / "models/block/power_cable.json")["elements"]
    arm, = load(ASSETS / "models/block/power_cable_arm.json")["elements"]
    require(joint["from"] == [6, 6, 6] and joint["to"] == [10, 10, 10], "Wrong cable joint size")
    require(arm["from"] == [6.5, 6.5, 0] and arm["to"] == [9.5, 9.5, 6], "Cable must meet the joint and edge")
    require(load(ASSETS / "items/power_cable.json")["model"]["model"] == "veilmatics:item/power_cable",
            "Held cable should show a connected span, not just the joint")


def check_model_assets(client=None):
    """Resolve model references and inherited material slots before checking atlases and sprites."""
    sprites = set()
    client_files = set(client.namelist()) if client is not None else set()

    def reference(name, folder, suffix):
        namespace, location = name.split(":", 1) if ":" in name else ("minecraft", name)
        relative = f"assets/{namespace}/{folder}/{location}.{suffix}"
        if namespace == "minecraft":
            builtin = folder == "models" and location in ("builtin/generated", "builtin/entity")
            if client is not None and not builtin:
                require(relative in client_files, f"Missing vanilla resource: {relative}")
        else:
            require((ROOT / relative).is_file(), f"Missing resource: {relative}")
            if namespace == "veilmatics" and folder == "textures" and location.startswith(("block/", "item/")):
                sprites.add(ROOT / relative)
        return relative

    def visit(node):
        if isinstance(node, list):
            for child in node:
                visit(child)
        elif isinstance(node, dict):
            for key, value in node.items():
                if key in ("model", "parent") and isinstance(value, str):
                    reference(value, "models", "json")
                visit(value)

    @cache
    def model(relative):
        if relative.startswith("assets/minecraft/"):
            return parse(client.read(relative), relative) if relative in client_files else {}
        return load(ROOT / relative)

    def materials(relative, ancestors=()):
        require(relative not in ancestors, f"Circular model parent: {' -> '.join((*ancestors, relative))}")
        obj = model(relative)
        if parent := obj.get("parent"):
            textures, elements = materials(reference(parent, "models", "json"), (*ancestors, relative))
        else:
            textures, elements = {}, []
        # Each child overrides named slots, but replaces the geometry only when it defines elements.
        # 26.4 also accepts sprite objects (the native glass model, for example).
        child = {}
        for key, texture in obj.get("textures", {}).items():
            if isinstance(texture, dict):
                require(isinstance(texture.get("force_translucent", False), bool),
                        f"Invalid transparency for texture {key} in {relative}")
                texture = texture.get("sprite")
            require(isinstance(texture, str) and texture, f"Invalid sprite for texture {key} in {relative}")
            child[key] = texture
        return textures | child, obj.get("elements", elements)

    models = 0
    for path in ASSETS.rglob("*.json"):
        obj = load(path)
        visit(obj)
        if ASSETS / "models" not in path.parents:
            continue
        models += 1
        textures, elements = materials(path.relative_to(ROOT).as_posix())
        if "veilmatics:block/roll_casting_iron" in textures.values():
            require(path.parent == ASSETS / "models/block/rolling_cast",
                    f"Unexpected reuse of the mill swatch atlas: {path}")
            planes = {"west": (2, 1), "east": (2, 1), "up": (0, 2),
                      "down": (0, 2), "north": (0, 1), "south": (0, 1)}
            for element in elements:
                for face, data in element["faces"].items():
                    axes = planes[face]
                    uv = data["uv"]
                    for i, axis in enumerate(axes):
                        lo, hi = sorted((uv[i], uv[i+2]))
                        require(0 <= lo < hi <= 16 and int(lo / 4) == int((hi - 1e-6) / 4),
                                f"Mill UV crosses a 16px atlas swatch: {path}")
                        width = element["to"][axis] - element["from"][axis]
                        require(abs(4 * (hi - lo) - width) < .001,
                                f"Mill casting must maintain one texel per model pixel: {path}")
        references = set(textures.values())
        for element in elements:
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
    return models, sprites


def check_cell_clearances():
    """Keep the rotating six-face socket, the fixed frame and the item-only rakes separate."""
    models = ASSETS / "models/block"
    cell_id = "veilmatics:block/electrolysis_cell"
    locked = load(models / "electrolysis_cell_locked.json")
    require(locked.get("parent") == cell_id and "elements" not in locked,
            "A locked electrolyser must share the same inlet and electrode clearances")
    held = load(ASSETS / "items/electrolysis_cell.json")["model"]
    require(held.get("type") == "minecraft:composite" and
            Counter(part.get("model") for part in held["models"]) == Counter([cell_id, "veilmatics:block/cell_parked"]),
            "The inventory electrolyser must show exactly one body and one parked pair")
    body = load(models / "electrolysis_cell.json")["elements"]
    parked = load(models / "cell_parked.json")["elements"]
    require(body and parked, "The electrolyser needs a frame and visible item electrodes")

    # Match the top pipe's swinging envelope in CellSocket.profile. Mark the *empty*
    # channel, not a list of particular boxes, so the bushing design can change freely.
    inlet = ((6.12, 9.88), (11.61, 15.96), (2.59, 8.91))
    planes = {}
    for index, element in enumerate(body + parked):
        require("rotation" not in element, "Update cell clearance checks before adding oblique parts")
        box = tuple(zip(element["from"], element["to"], strict=True))
        require(len(box) == 3 and all(0 <= low < high <= 16 for low, high in box),
                f"Electrolyser part {index} outside its single-block footprint")
        require(any(b <= c or a >= d for (a, b), (c, d) in zip(box, inlet)),
                f"Electrolyser part {index} blocks the top inlet")
        # Touching edges are fine. Two outward faces on the same plane can flicker
        # in the rotating camera even when the overlap is smaller than a texel.
        for axis, normals in enumerate((("west", "east"), ("down", "up"), ("north", "south"))):
            for end, normal in enumerate(normals):
                if normal not in element["faces"]:
                    continue
                rect = box[:axis] + box[axis + 1:]
                plane = planes.setdefault((normal, box[axis][end]), [])
                for previous, other in plane:
                    require(any(b <= c or a >= d for (a, b), (c, d) in zip(rect, other)),
                            f"Coplanar {normal} faces on electrolyser parts {previous}, {index}")
                plane.append((index, rect))


def check_models(client):
    models, sprites = check_model_assets(client)
    # Include unreferenced local sprites and the belt variants selected at mesh-build time.
    for group in ("block", "item"):
        sprites.update((ASSETS / "textures" / group).glob("*.png"))
    for mask in (1, 2, 3, 5, 6, 7):
        sprite = ASSETS / f"textures/block/belt_in_{mask}.png"
        require(sprite in sprites, f"Missing connected belt sprite: {sprite}")
    for speed in ("bed", "move", "run"):
        for panel in (0, 1, 2, 3, 5, 6, 7, "drum", "idler", "slat"):
            belt = ASSETS / f"textures/block/belt_{speed}_{panel}.png"
            require(belt in sprites, f"Missing conveyor face: {belt}")
            if speed == "bed":
                require(not belt.with_suffix(".png.mcmeta").exists(), f"Moving idle conveyor: {belt}")
    for sprite in sorted(sprites):
        check_sprite(sprite)
    expected = {*BLOCKS, *ITEMS}
    item_models = {path.stem for path in (ASSETS / "items").glob("*.json")}
    require(item_models == expected, f"Missing or unexpected item definitions: {sorted(item_models ^ expected)}")
    for name in sorted(expected):
        require("model" in load(ASSETS / f"items/{name}.json"), f"Missing item model: {name}")
    wire = "veilmatics:item/signal_wire"
    require(load(ASSETS / "items/signal_wire.json")["model"].get("model") == wire
            and load(ASSETS / "models/item/signal_wire.json").get("textures", {}).get("layer0") == wire,
            "Signal wire inventory icon must use the loose control wire sprite")
    # The loose tube really is hollow. A flat translucent sprite across either
    # mouth turns into a solid plug when rendered among other inventory items.
    require(load(ASSETS / "items/fluid_pipe.json")["model"]["model"] == "veilmatics:item/fluid_pipe",
            "The loose pipe must not inherit a sealed world fitting")
    tube = load(ASSETS / "models/item/fluid_pipe.json")
    require(tube["textures"]["case"] == "veilmatics:block/fluid_pipe", "Pipe finishes must match the world")
    for part in tube["elements"]:
        low, high, faces = part["from"], part["to"], part["faces"]
        if {"north", "south"} & faces.keys():
            require(any(low[i] >= 10 or high[i] <= 6 for i in (0, 1)), "Inventory pipe has a blocked bore")
    # In-world UVs move at the transport cadence. The inventory sample has no powered drive.
    held = load(ASSETS / "items/belt.json")["model"]["model"]
    require(held == "veilmatics:item/belt", "Belt inventory model may not borrow the live block")
    static = set(load(ASSETS / "models/item/belt.json")["textures"].values())
    require({"veilmatics:block/belt_side", "veilmatics:block/belt_top"} <= static,
            "The belt sample must show its deck and drum")
    for face in static:
        require(not (ASSETS / ("textures/" + face.split(":")[1] + ".png.mcmeta")).exists(),
                f"Idle conveyor sample uses an animated face: {face}")
    states = check_blockstates()
    check_cell_clearances()

    # Only a paid, unfinished steel plate draws an animated beam. A full outlet
    # can leave the last plate waiting indefinitely; it does not keep working.
    for name in ("moon_infuser", *(f"moon_stage_{i}" for i in range(1, 5))):
        model = load(ASSETS / f"models/block/{name}.json")
        beams = [e for e in model["elements"] if any(
            model["textures"].get(face["texture"].removeprefix("#")) == "veilmatics:block/lunarium_focus"
            for face in e["faces"].values())]
        require(bool(beams) == (name in {"moon_stage_1", "moon_stage_2", "moon_stage_3"}),
                f"Check infusion beam visibility: {name}")
    wells = set()
    for i in range(1, 9):
        well, = load(ASSETS / f"models/block/moon_light_{i}.json")["elements"]
        require(well.get("light_emission", 0) > 0, f"Dark moonlight sector {i}")
        wells.add(tuple(a + b for a, b in zip(well["from"], well["to"])))
    require(len(wells) == 8, "Each moonlight charge needs its own sector")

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

    portal = ASSETS / "models/block/portal_span_segment.json"
    if portal.exists():
        beam = load(portal)["elements"]
        require(any(part["from"][0] == 0 and part["to"][0] == 16 for part in beam),
                "A purchased section must make a full block of X span")
        require(all(5 <= part["from"][1] <= part["to"][1] <= 13 for part in beam),
                "A beam section projects below the actual traverse clearance")
        require(all(not (part["from"][0] == 0 and "west" in part["faces"]
                         or part["to"][0] == 16 and "east" in part["faces"]) for part in beam),
                "Tiled spans cannot render overlapping end faces")
        truck = load(ASSETS / "models/block/portal_end_truck.json")["elements"]
        require(any(part["from"][1] < 0 for part in truck) and min(part["from"][1] for part in truck) >= -5.25,
                "Truck wheels must contact the real rails one floor underneath")
        tool = load(ASSETS / "models/block/portal_spindle_head.json")["elements"]
        require(-13 <= min(part["from"][1] for part in tool) < 0,
                "Static tooling must stay above the real downward work stroke")

    return models, len(sprites), states


def check_blockstates():
    checked = set()
    count = 0
    boolean = (False, True)

    def rotation(model, x=0, y=0):
        return f"veilmatics:block/{model}", x, y

    def compare(name, expected, **domains):
        nonlocal count
        path = ASSETS / f"blockstates/{name}.json"
        definition = load(path)
        require(("variants" in definition) != ("multipart" in definition), f"Invalid blockstates: {path}")
        if "variants" in definition:
            parts = [
                {"when": dict(term.split("=", 1) for term in selector.split(",") if term), "apply": model}
                for selector, model in definition["variants"].items()
            ]
        else:
            parts = definition["multipart"]
        validate_terms(name, parts, domains)
        matched = set()
        for values in product(*domains.values()):
            concrete = dict(zip(domains, values))
            state = {key: str(value).lower() for key, value in concrete.items()}
            active = []
            for index, part in enumerate(parts):
                if applies(part, state):
                    matched.add(index)
                    model = part["apply"]
                    active.append((model["model"], model.get("x", 0), model.get("y", 0)))
            require(sorted(active) == sorted(expected(**concrete)), f"Wrong {name} models at {state}: {active}")
            count += 1
        require(len(matched) == len(parts), f"{name} has unreachable model selectors")
        checked.add(name)

    def horizontal(name, expected, **domains):
        def facing_models(facing, **state):
            return [
                rotation(model, y=90 * DIRECTIONS.index(facing)) if isinstance(model, str) else model
                for model in expected(**state)
            ]
        compare(name, facing_models, facing=DIRECTIONS, **domains)

    for name in ("shaft", "shaft_clutch", "water_wheel"):
        angles = {"x": (0, 90), "y": (90, 0), "z": (0, 0)}
        compare(name, lambda axis: [rotation(name, *angles[axis])], axis=angles)

    horizontal("shaft_fork", lambda pawl, powered: [
        "shaft_fork", *("shaft_fork_claw_" + str(i) for i in (1, 2) if (pawl in (0, i)) != powered)
    ], pawl=range(3), powered=boolean)
    require(load(ASSETS / "items/shaft_fork.json")["model"]["model"] == "veilmatics:block/shaft_fork_carried",
            "Both shoulder dogs must show in the transfer case item")
    for name in ("river_pump", "rock_condenser", "shaft_elbow"):
        horizontal(name, lambda: [name])
    for name, recipes in (("electrolysis_cell", 5), ("arcane_assembler", 9)):
        horizontal(name, lambda recipe: [name + ("_locked" if recipe else "")], recipe=range(recipes))
    for name, capacity in (("steam_generator", 8), ("moon_cell_generator", 5)):
        horizontal(name, lambda charge: [
            name if not charge else name + "_charged" + (f"_{charge}" if charge > 1 else "")
        ], charge=range(capacity))
    bus_ports = {"north": (0, 0), "east": (0, 90), "south": (0, 180),
                 "west": (0, 270), "up": (270, 0), "down": (90, 0)}

    def dress_bed(facing,formed,**links):
        back=DIRECTIONS[(DIRECTIONS.index(facing)+2)%4]
        return [rotation("dressing_bed",*bus_ports[facing])]+[rotation("dressing_bed_mount",*bus_ports[d]) for d in DIRECTIONS if formed and links[d] and d not in (facing,back)]
    compare("dressing_bed",dress_bed,facing=DIRECTIONS,formed=boolean,**dict.fromkeys(bus_ports,boolean))
    compare("dressing_motor",lambda formed,**links:[rotation("dressing_motor")]+[rotation("dressing_motor_port",*bus_ports[d])for d in bus_ports if formed and not links[d]],formed=boolean,**dict.fromkeys(bus_ports,boolean))
    def dressing_blade(facing,formed,**links):
        out=[rotation("dressing_saw",*bus_ports[facing])]
        if formed:
            out.extend(rotation("dressing_saw_joined",*bus_ports[d]) for d in DIRECTIONS if links[d])
            if links["up"]:out.append(rotation("dressing_saw_top",*bus_ports[facing]))
            if links["down"]:out.append(rotation("dressing_saw_base",*bus_ports[facing]))
        return out
    compare("dressing_saw",dressing_blade,facing=DIRECTIONS,formed=boolean,**dict.fromkeys(bus_ports,boolean))
    def strip_dock(facing,formed,**links):
        n="quarry_scraper_dock";back={"north":"south","south":"north","east":"west","west":"east"}[facing]
        return [rotation(n,*bus_ports[facing])] + ([rotation(n+"_roller_link",*bus_ports[facing])] if formed and links[back] else [])
    compare("quarry_scraper_dock",strip_dock,facing=DIRECTIONS,formed=boolean,**dict.fromkeys(bus_ports,boolean))
    def paving_rack(facing,formed,**links):
        n="quarry_paving_rack"
        return [rotation(n,*bus_ports[facing])] + [rotation(n+"_foot",*bus_ports[d]) for d in DIRECTIONS if formed and links[d]]
    compare("quarry_paving_rack",paving_rack,facing=DIRECTIONS,formed=boolean,**dict.fromkeys(bus_ports,boolean))
    def grade_post(facing,formed,**links):
        name="quarry_grade_post"
        return [rotation(name,*bus_ports[facing])] + [rotation(name+"_seat",*bus_ports[d]) for d in DIRECTIONS if formed and links[d]]
    compare("quarry_grade_post",grade_post,facing=DIRECTIONS,formed=boolean,**dict.fromkeys(bus_ports,boolean))
    def spoil_chute(facing,formed,**links):
        name="quarry_backfill_chute"
        return ([rotation(name, *bus_ports[facing])]
                + ([rotation(name+"_reserve", *bus_ports[facing])] if formed and not links["up"] else [])
                + [rotation(name+"_foot", *bus_ports[d]) for d in DIRECTIONS if formed and links[d]])
    compare("quarry_backfill_chute",spoil_chute,facing=DIRECTIONS,formed=boolean,**dict.fromkeys(bus_ports,boolean))
    def wet_box(facing,formed,**links):
        back=DIRECTIONS[(DIRECTIONS.index(facing)+2)%4]
        sides=[d for d in bus_ports if d!=facing and not links[d]] if formed else [back]
        return [rotation("quarry_water_box",*bus_ports[facing])]+[rotation("quarry_water_box_inlet",*bus_ports[d]) for d in sides]
    compare("quarry_water_box",wet_box,facing=DIRECTIONS,formed=boolean,**dict.fromkeys(bus_ports,boolean))
    def dressing_runway(axis="z",facing=None,formed=False,**links):
        if facing is not None:
            i=DIRECTIONS.index(facing)
            along=(DIRECTIONS[(i+1)%4],DIRECTIONS[(i+3)%4])
            turn=bus_ports[facing]
            out=[rotation("travelling_saw",*turn)]
        else:
            along=("west","east") if axis=="x" else ("north","south")
            turn=(0,90 if axis=="x" else 0)
            out=[rotation("saw_runway",*turn)]
        if formed and links["up"]:
            out.append(rotation("saw_runway_crown",*turn))
        for side in along:
            model="saw_runway_splice" if formed and links[side] else "saw_runway_stop"
            out.append(rotation(model,*bus_ports[side]))
        return out
    compare("saw_runway",dressing_runway,axis=("x","z"),formed=boolean,**dict.fromkeys(bus_ports,boolean))
    compare("travelling_saw",dressing_runway,facing=DIRECTIONS,formed=boolean,**dict.fromkeys(bus_ports,boolean))

    def cross_track(axis,formed,**links):
        r=[rotation("quarry_cross_slide",0,90 if axis=="x" else 0)]
        if formed:
            for d in (("west","east") if axis=="x" else ("north","south")):
                if links[d]:r.append(rotation("quarry_cross_slide_splice",*bus_ports[d]))
            for d in (("north","down","south") if axis=="x" else ("west","east","down")):
                if links[d]:r.append(rotation("quarry_cross_slide_support",*bus_ports[d]))
        return r
    bulk_dirs=("north","east","south","west")
    def gallery_skin(formed,covered,**n):
        spans=[rotation("stockyard_stackway")]
        for i,d in enumerate(bulk_dirs):
            if (not formed and i in (0,2)) or (formed and n[d]):
                spans.append(rotation("stockyard_drag_half" if formed and covered else "stockyard_stackway_arm",*bus_ports[d]))
        if formed and not covered:
            spans.extend(rotation("stockyard_turn_saddle",*bus_ports[d]) for i,d in enumerate(bulk_dirs) if n[d] and n[bulk_dirs[(i-1)%4]])
            if n["down"]:spans.append(rotation("stockyard_span_foot"))
        return spans
    compare("stockyard_stackway",gallery_skin,formed=boolean,covered=boolean,**dict.fromkeys(bus_ports,boolean))
    def tipped(formed,open,sample,**n):
        return [rotation("stockyard_tripper"),rotation("stockyard_tripper_open" if open else "stockyard_tripper_shut")]+([rotation(f"stockyard_sample_{sample}")] if sample else [])
    compare("stockyard_tripper",tipped,formed=boolean,open=boolean,sample=range(7),**dict.fromkeys(bus_ports,boolean))
    compare("stockyard_draw_grate",lambda formed,shut,**n:[rotation("stockyard_draw_grate")]+[rotation("stockyard_draw_grate_lip",*bus_ports[d]) for d in DIRECTIONS if not formed or not n[d]]+([rotation("stockyard_draw_grate_shutter")] if shut else []),shut=boolean,formed=boolean,**dict.fromkeys(bus_ports,boolean))
    compare("stockyard_spillway",lambda facing,formed,closed,**n:[rotation("stockyard_spillway",*bus_ports[facing]),rotation("stockyard_spillway_"+("closed" if closed else "open"),*bus_ports[facing])]+([rotation("stockyard_spillway_mount",*bus_ports[facing])] if formed and n["down"] else []),facing=DIRECTIONS,formed=boolean,closed=boolean,**dict.fromkeys(bus_ports,boolean))
    for device in ("aggregate_stacker","toe_reclaimer"):
        compare(device,lambda facing,formed,**n:[rotation(device,*bus_ports[facing])] + ([rotation(device+"_pad",*bus_ports[facing])] if formed and n["down"] else []),facing=DIRECTIONS,formed=boolean,**dict.fromkeys(bus_ports,boolean))
    for part in ("stockyard_apron","stockyard_revetment"):
        compare(part,lambda formed,**n:[rotation(part)]+[rotation(part+"_seam",*bus_ports[d]) for d in DIRECTIONS if not formed or not n[d]],formed=boolean,**dict.fromkeys(bus_ports,boolean))
    compare("aggregate_heap",lambda grain,layers:[rotation(f"bulk_{grain}_{layers}")],grain=("gravel","sand","dirt","cobble","crushed_iron","crushed_copper"),layers=range(1,17))
    compare("quarry_cross_slide",cross_track,axis=("x","z"),formed=boolean,**dict.fromkeys(bus_ports,boolean))
    for quarry,edge in (("wire_saw_drive","quarry_drive_sill"),("quarry_sheave","quarry_sheave_brace")):
        def quarry_edges(facing,formed,**links):
            back=DIRECTIONS[(DIRECTIONS.index(facing)+2)%4]
            return [rotation(quarry,*bus_ports[facing])]+([rotation(edge,*bus_ports[back])] if formed and links[back] else [])
        compare(quarry,quarry_edges,facing=DIRECTIONS,formed=boolean,**dict.fromkeys(bus_ports,boolean))
    compare("quarry_slide",lambda formed,**n:[rotation("quarry_slide")]+([rotation("quarry_slide_coupler")] if formed and n["up"] else [])+([rotation("quarry_slide_shoe")] if not formed or not n["down"] else []),formed=boolean,**dict.fromkeys(bus_ports,boolean))
    def drying_tray(facing,formed,load,**links):
        out=[rotation("kiln_drying_rack",*bus_ports[facing])]
        if int(load)&1:out.append(rotation("kiln_drying_rack_fresh",*bus_ports[facing]))
        if int(load)&2:out.append(rotation("kiln_drying_rack_dried",*bus_ports[facing]))
        if formed:
            if links["up"]:out.append(rotation("kiln_drying_rack_stack",*bus_ports[facing]))
            if links["down"]:out.append(rotation("kiln_drying_rack_bottom",*bus_ports[facing]))
            for d in DIRECTIONS:
                if d!=facing and links[d]:out.append(rotation("kiln_drying_rack_shoe",*bus_ports[d]))
        return out
    compare("kiln_drying_rack",drying_tray,facing=DIRECTIONS,formed=boolean,load=range(4),**dict.fromkeys(bus_ports,boolean))
    def paper_wire(formed,stage,bamboo,roller_axis,**links):
        r=[rotation("forming_wire")]
        if formed and links["up"]:r.append(rotation("forming_wire_cylinder",0,90 if roller_axis=="z" else 0))
        if formed and links["down"]:r.append(rotation("forming_wire_filter"))
        if stage:r.append(rotation("forming_wire_"+("wet","fibre","sheet")[stage-1]))
        return r+[rotation("forming_wire_gate" if formed and links[d] else "forming_wire_rim",*bus_ports[d])for d in DIRECTIONS]
    compare("forming_wire",paper_wire,formed=boolean,stage=range(4),bamboo=boolean,roller_axis=("x","z"),**dict.fromkeys(bus_ports,boolean))
    compare("couch_roll",lambda facing,nip,**_: [rotation("couch_roll",*bus_ports[facing]),rotation("couch_roll_nip" if nip else "couch_roll_idle",*bus_ports[facing])],facing=DIRECTIONS,nip=boolean,formed=boolean,**dict.fromkeys(bus_ports,boolean))
    def clay_machine(facing,formed,turning,**links):
        names=["clay_washer","clay_washer_turn" if turning else "clay_washer_still"]
        if formed and links[facing]:names.append("clay_washer_lip")
        return [rotation(n,*bus_ports[facing]) for n in names]
    compare("clay_washer",clay_machine,facing=DIRECTIONS,formed=boolean,turning=boolean,**dict.fromkeys(bus_ports,boolean))
    def clay_platen(facing,formed,**links):
        names=["filter_platen"]+(["filter_platen_dock"] if not formed or not links[facing] else [])+(["filter_platen_up"] if formed and links["up"] else [])
        return [rotation(n,*bus_ports[facing]) for n in names]
    compare("filter_platen",clay_platen,facing=DIRECTIONS,formed=boolean,**dict.fromkeys(bus_ports,boolean))
    compare("clay_cutter",lambda facing,formed,**n:[rotation("clay_cutter",*bus_ports[facing])]+([rotation("clay_cutter_foot",*bus_ports[facing])] if formed and n[facing] else []),facing=DIRECTIONS,formed=boolean,**dict.fromkeys(bus_ports,boolean))
    def clay_bed(formed,stage,rinsed,**links):
        out=[rotation("settling_bed")]+([rotation("settling_bed_filter")] if formed and links["down"] else [])
        if stage:out.append(rotation("settling_bed_"+("wet","silt","cake")[stage-1]))
        return out+[rotation("settling_bed_pass" if formed and links[f] else "settling_bed_wall",*bus_ports[f]) for f in DIRECTIONS]
    compare("settling_bed",clay_bed,formed=boolean,stage=range(4),rinsed=boolean,**dict.fromkeys(bus_ports,boolean))
    compare("kiln_recuperator",lambda facing,formed,open,**_: [rotation("kiln_recuperator_open" if open and formed else "kiln_recuperator",*bus_ports[facing])],facing=DIRECTIONS,open=boolean,formed=boolean,**dict.fromkeys(bus_ports,boolean))
    vessel_edges={"north":("west","east","down","up"),"south":("east","west","down","up"),"west":("south","north","down","up"),
                  "east":("north","south","down","up"),"down":("west","east","south","north"),"up":("west","east","north","south")}
    def plate_face_model(n,formed,facing="north",band=0,**neighbors):
        if not formed:
            if n=="pressure_shell": return [rotation("pressure_shell_loose")]
            return [rotation(t,*bus_ports[facing]) for t in ("pressure_manway_loose","pressure_manway","pressure_manway_band_"+str(band))]
        result=[]
        for face,turn in bus_ports.items():
            if neighbors[face]: continue
            result.append(rotation("pressure_shell",*turn))
            result.extend(rotation("pressure_shell_edge_"+role,*turn) for d,role in zip(vessel_edges[face],("l","r","b","t")) if not neighbors[d])
            if face==facing and n=="pressure_manway":
                result.extend(rotation(t,*turn) for t in ("pressure_manway","pressure_manway_band_"+str(band)))
        return result
    for n in ("pressure_shell","pressure_manway"):
        options={"facing":bus_ports,"band":range(5)} if n=="pressure_manway" else {}
        compare(n,lambda **state:plate_face_model(n,**state),formed=boolean,**options,**dict.fromkeys(bus_ports,boolean))

    for kiln_port in ("kiln_charge_bell","kiln_draw_arch"):
        def kiln_rims(facing,formed,**links):
            return [rotation(kiln_port,*bus_ports[facing])]+[rotation("kiln_refractory_joint",*bus_ports[d]) for d in bus_ports if formed and d!=facing and links[d]]
        compare(kiln_port,kiln_rims,facing=DIRECTIONS,formed=boolean,**dict.fromkeys(bus_ports,boolean))
    compare("calcining_firebox",lambda facing,**_: [rotation("calcining_firebox",*bus_ports[facing])],facing=DIRECTIONS,formed=boolean,**dict.fromkeys(bus_ports,boolean))
    compare("firing_course",lambda formed,lit,**_: [rotation("firing_course")]+([rotation("firing_hot_throat")] if lit and formed else []),formed=boolean,lit=boolean,**dict.fromkeys(bus_ports,boolean))
    compare("kiln_crossflue",lambda formed,**links: [rotation("kiln_crossflue_hub")]+[rotation("kiln_crossflue_spigot",*bus_ports[d]) for d in bus_ports if links[d]] if formed else [rotation("kiln_crossflue")],formed=boolean,**dict.fromkeys(bus_ports,boolean))
    def geo_bits(name,formed,facing="north",**links):
        def arm(n,face):return rotation(n,*bus_ports[face])
        seen=[d for d in bus_ports if links[d]] if formed else []
        if name=="geothermal_wellhead":return [arm(name,facing)]+[arm("geowell_frame_tie",d) for d in seen]
        if name=="bore_exchanger":return [rotation(name)]+[arm(name+"_collar",d) for d in seen]
        if name=="well_steam_valve":return [arm(name+"_body",facing),arm(name+("_seal" if facing in seen else "_out"),facing)]
        if not formed:return [rotation(name)]
        opposite={"north":"south","south":"north","east":"west","west":"east","up":"down","down":"up"}
        return [rotation(name+"_hub")]+[arm(name+"_arm",d) for d in seen]+[arm(name+"_flange",d) for d,rev in opposite.items() if not links[d] and links[rev]]
    for geo,opts in (("geothermal_wellhead",{"facing":DIRECTIONS}),("bore_exchanger",{}),("geothermal_casing",{}),("well_steam_valve",{"facing":bus_ports})):
        compare(geo,lambda **spec:geo_bits(geo,**spec),formed=boolean,**dict.fromkeys(bus_ports,boolean),**opts)
    def pit_picker(formed,facing,**neighbors):
        pieces=[rotation("gangue_screen",*bus_ports[facing])]
        if formed:
            pieces.extend(rotation("gangue_screen_joined_side",*bus_ports[d]) for d in DIRECTIONS if neighbors[d])
            if neighbors["down"]: pieces.append(rotation("gangue_screen_joined_low"))
            if neighbors["up"]: pieces.append(rotation("gangue_screen_joined_high",*bus_ports[facing]))
        return pieces
    compare("gangue_screen",pit_picker,formed=boolean,facing=DIRECTIONS,**dict.fromkeys(bus_ports,boolean))

    def seismic_rig(name, formed, facing="north", struck=False, **links):
        models = ([rotation("drop_hammer_chassis"), rotation("drop_hammer_landed" if struck else "drop_hammer_raised")]
                  if name == "drop_hammer" else [rotation(name, y=bus_ports[facing][1])])
        if formed:
            models.extend(rotation(name + "_field_tie", y=bus_ports[d][1]) for d in DIRECTIONS if links[d])
            models.extend(rotation(name + "_field_tie_" + end) for d,end in (("up", "top"),("down", "foot")) if links[d])
        return models
    for n, extra in (("seismic_recorder", {"facing": DIRECTIONS}), ("drop_hammer", {"struck": boolean}), ("geophone", {})):
        compare(n, lambda **spec: seismic_rig(n, **spec), formed=boolean, **dict.fromkeys(bus_ports, boolean), **extra)

    def drift_fittings(name, formed, facing="north", **links):
        if name == "mine_gallery":
            if not formed:
                return [rotation("mine_gallery_loose")]
            return [rotation("mine_gallery_turntable"), *(rotation("mine_gallery_rail", *bus_ports[d]) for d in DIRECTIONS if links[d]),
                    *(rotation("mine_gallery_" + d) for d in ("up", "down") if links[d])]
        back={"north":"south","east":"west","south":"north","west":"east"}[facing]
        models=[rotation("ore_drawbell_basket", *bus_ports[facing])]
        if not formed or links[back]:
            models.append(rotation("ore_drawbell_delivery", *bus_ports[facing]))
        return models
    for n, options in (("mine_gallery", {}), ("ore_drawbell", {"facing": DIRECTIONS})):
        if not (ASSETS / "blockstates" / (n + ".json")).exists():
            continue
        compare(n, lambda **spec: drift_fittings(n, **spec), formed=boolean, **dict.fromkeys(bus_ports, boolean), **options)

    for machine in ("pit_winder","shaft_collar","skip_guide"):
        def mine_truss(formed,**ports):
            return [rotation(machine), *(rotation("pit_joint",0,bus_ports[d][1]) for d in DIRECTIONS if formed and ports[d])]
        compare(machine,mine_truss,formed=boolean,**dict.fromkeys(DIRECTIONS,boolean))
    horizontal("head_sheave",lambda hoisting:["head_sheave_run" if hoisting else "head_sheave"],hoisting=boolean)
    horizontal("ore_tippler",lambda ore_sample:["ore_tippler"]+([("pit_sample_iron","pit_sample_copper")[ore_sample-1]] if ore_sample else []),ore_sample=range(3))
    horizontal("pit_capstan",lambda driving:["pit_capstan_run" if driving else "pit_capstan"],driving=boolean)

    for name in ("ridge_turbine","foldwing_turbine"):
        horizontal(name, lambda formed,down: [name, *([rotation("wind_saddle")] if formed and down else [])], formed=boolean,down=boolean)

    horizontal("sail_bearing",lambda:["sail_bearing"])
    for sail in ("canvas_vane", "copper_vane", "rotor_weight"):
        horizontal(sail,lambda formed:[sail if formed else sail+"_item"],formed=boolean)
    def wind_lattice(formed,**links):
        if not formed:return [rotation("wind_mast")]
        masks=[rotation("wind_joint")]
        masks.extend(rotation("wind_truss_arm" if links[f] else "wind_endplate",x,y) for f,(x,y) in bus_ports.items())
        if links["up"]:
            masks.extend(rotation("wind_gusset",0,bus_ports[f][1]) for f in DIRECTIONS if links[f])
        return masks

    compare("wind_mast",wind_lattice,formed=boolean,**dict.fromkeys(bus_ports,boolean))
    horizontal("wind_foot",lambda formed,**sides:["wind_foot",*(rotation("wind_socket",0,bus_ports[f][1]) for f in DIRECTIONS if formed and sides[f])],
               formed=boolean,**dict.fromkeys(DIRECTIONS,boolean))

    def capacitor(charge, **links):
        parts = [rotation("capacitor_bank")]
        parts.extend(rotation(f"capacitor_charge_{i}") for i in range(1, charge + 1))
        parts.extend(rotation("capacitor_strap", x, y) for face, (x, y) in bus_ports.items() if links[face])
        return parts

    compare("capacitor_bank", capacitor, charge=range(9), **dict.fromkeys(bus_ports, boolean))
    horizontal("power_accumulator", lambda charge, charge_target: [
        "power_accumulator" + (f"_{charge}" if charge else ""),
        f"power_accumulator_stop_{charge_target}"
    ], charge=range(9), charge_target=(2, 4, 8))
    horizontal("electric_motor", lambda work: ["electric_motor" + ("_reserve" if work else "")], work=range(18))
    horizontal("flywheel_starter", lambda stage: ["flywheel_starter"], stage=range(7))
    horizontal("stock_carousel", lambda: ["stock_carousel"])
    horizontal("demand_feeder", lambda: ["demand_feeder"])
    horizontal("jig_table", lambda: ["jig_table"])
    horizontal("locator_table", lambda: ["locator_table"])
    horizontal("hydro_hoist", lambda: ["hydro_hoist"])
    horizontal("crystal_pan", lambda: ["crystal_pan"])
    compare("hoist_frame", lambda end: [rotation("hoist_frame"), rotation("hoist_frame_end" if end else "hoist_frame_join")],
            end=boolean)
    horizontal("hoist_balance", lambda end: ["hoist_balance"], end=boolean)
    horizontal("return_tray", lambda end: ["return_tray", "return_tray_end" if end else "return_tray_join"], end=boolean)
    horizontal("ore_crusher", lambda racked: ["ore_crusher_racked" if racked else "ore_crusher"], racked=boolean)
    for name in ("assembly_indexer", "assembly_nest", "assembly_ram", "bucket_chain_section"):
        compare(name, lambda name=name: [rotation(name)])
    for name in ("tippler_drive", "tippler_ring", "tippler_cradle"):
        horizontal(name, lambda name=name: [name])
    for name in ("bucket_boot", "bucket_elevator_head"):
        compare(name, lambda facing: [rotation(name + "_rack"),
                rotation(name + "_port", y=90 * DIRECTIONS.index(facing))], facing=DIRECTIONS)
    # Every occupied metallurgical cell independently selects its exposed faces.
    # Opposing normals never meet at the same physical corner or edge.
    face_order = ("down", "up", "north", "south", "west", "east")
    panel_angles = {"down":(90,0), "up":(270,0), "north":(0,0), "south":(0,180), "west":(0,270), "east":(0,90)}
    for name, (side, roof) in FOUNDRY_DESIGN.items():
        if name == "melt_crucible":
            continue
        def furnace_surface(formed, metal=0, banked=False, **joined):
            if not formed:
                return [rotation(name)]
            outside = [d for d in face_order if not joined[d]]
            result = [rotation(name)] if outside else []
            for d in outside:
                panel = roof if d == "up" else "plant_panel_floor" if d == "down" else side
                result.append(rotation(panel, *panel_angles[d]))
            for count_sides, prefix in ((2,"plant_edge_"),(3,"plant_joint_")):
                for corner in combinations(outside, count_sides):
                    if len({face_order.index(d)//2 for d in corner}) == count_sides:
                        result.append(rotation(prefix+"_".join(corner)))
            if banked and outside:result.append(rotation("regenerator_heat"))
            if metal and outside:
                face=next(f for f in ("up","north","south","west","east","down") if f in outside)
                result.append(rotation("foundry_tag_"+("iron","copper","steel")[metal-1],*panel_angles[face]))
            return result
        grades={"metal":range(4)} if name in ("charge_hatch","casting_tap") else {}
        if name=="charge_regenerator":grades={"banked":boolean}
        compare(name, furnace_surface, formed=boolean, **grades, **dict.fromkeys(face_order,boolean))

    def open_bath(formed, hearth_join, **joined):
        if not formed: return [rotation("melt_crucible")]
        outside=[d for d in face_order if not joined[d]]
        if not outside: return []
        result=[rotation("hearth_refractory_bed")]
        if "down" in outside: result.append(rotation("plant_panel_floor",90,0))
        for d in ("north","east","south","west"):
            if d in outside: result.append(rotation("hearth_skirt",*panel_angles[d]))
        for i,d in enumerate(("north","east","south","west")):
            bit=1<<i; corner=bit|(1<<((i+3)%4))
            result.append(rotation("hearth_sill" if hearth_join&bit else "hearth_rim",y=90*i))
            if hearth_join&corner!=corner:result.append(rotation("hearth_corner",y=90*i))
        return result
    compare("melt_crucible",open_bath,formed=boolean,hearth_join=range(16),**dict.fromkeys(face_order,boolean))

    horizontal("forming_die", lambda active: ["forming_die_active" if active else "forming_die"], active=boolean)
    horizontal("crusher_roll", lambda active, racked: ["crusher_roll_racked" if racked else
            "crusher_roll_active" if active else "crusher_roll"], active=boolean, racked=boolean)
    def assembly_frame(facing, up, **links):
        yaw = 90 * DIRECTIONS.index(facing)
        sockets = [rotation("gantry_socket", y=90 * DIRECTIONS.index(d)) for d in DIRECTIONS if links[d]]
        if up:
            sockets.append(rotation("gantry_mast", y=yaw))
        return [rotation("assembly_gantry", y=yaw), *sockets]

    frame_sides = dict.fromkeys(DIRECTIONS, boolean)
    compare("assembly_gantry", assembly_frame, facing=DIRECTIONS, up=boolean, **frame_sides)
    for item in ("kitting_rail", "stock_grip", "preassembly_head", "assembly_outfeed"):
        def truss(up, down, away=False, belt=False, **links):
            parts = [rotation(item)]
            parts += [rotation("kitting_rail_arm", y=90 * DIRECTIONS.index(d)) for d in DIRECTIONS if links[d]]
            if up:
                parts.append(rotation("kitting_rail_riser"))
            if item in ("stock_grip", "preassembly_head"):
                parts.append(rotation("stock_grip_seated" if down else "stock_grip_open"))
            elif item == "assembly_outfeed":
                if down and not belt:
                    parts.append(rotation("assembly_outfeed_skirt"))
                if not away:
                    parts.append(rotation("assembly_outfeed_car"))
                if belt:
                    parts.append(rotation("assembly_outfeed_chute"))
            elif down:
                parts.append(rotation("kitting_rail_riser", x=180))
            return parts
        compare(item, truss, up=boolean, down=boolean, **({"away":boolean,"belt":boolean} if item == "assembly_outfeed" else {}), **frame_sides)
    horizontal("riffle_table", lambda: ["riffle_table"])
    horizontal("swage_mill", lambda: ["swage_mill"])
    horizontal("wire_mill", lambda: ["wire_mill"])
    horizontal("gear_lathe", lambda: ["gear_lathe"])
    # Only exposed faces have skins; the tool geometry inside each opening
    # stays visible. Joined neighbours lose both caps and shared rim rails.
    sides=("down","up","north","south","west","east")
    for key in ("portal_headstock","portal_spar"):
        compare(key,lambda facing,**_: [rotation(key,y=90*DIRECTIONS.index(facing))],facing=DIRECTIONS,formed=boolean,**dict.fromkeys(sides,boolean))
    compare("spindle_turret",lambda **_: [rotation("spindle_turret")],formed=boolean,**dict.fromkeys(sides,boolean))
    compare("index_bearing",lambda formed,independent,**links:[rotation("index_bearing")]+[rotation("index_bearing_joint",0,i*90) for i,d in enumerate(DIRECTIONS) if formed and links[d]]+([rotation("index_bearing_screw")] if independent else []),formed=boolean,independent=boolean,**dict.fromkeys(sides,boolean))
    compare("drill_jig",lambda formed,cutting,**links: [rotation("drill_jig")]+[rotation("drill_jig_key",0,i*90) for i,d in enumerate(DIRECTIONS) if formed and links[d]]+([rotation("drill_jig_contact")] if cutting and formed else []),formed=boolean,cutting=boolean,**dict.fromkeys(sides,boolean))
    press_faces = dict.fromkeys(("down","up","north","east","south","west"),boolean)
    press_turns={"north":(0,0),"east":(0,90),"south":(0,180),"west":(0,270),"up":(270,0),"down":(90,0)}
    compare("hall_press_control",lambda formed,facing,**_: [rotation("hall_press_control" if formed else "hall_press_control_raw"),rotation("hall_press_terminal",*press_turns[facing])],
            formed=boolean,facing=tuple(press_turns),art_mount=("none",)+tuple(direction+"_"+side for direction in DIRECTIONS for side in ("left","right")),**press_faces)
    compare("hall_press_column",lambda formed,**_: [rotation("hall_press_integrated" if formed else "hall_press_column_raw")],formed=boolean,**press_faces)
    compare("hall_press_beam",lambda formed,**_: [rotation("hall_press_integrated" if formed else "hall_press_beam_raw")],formed=boolean,**press_faces)
    compare("hall_press_ram",lambda formed,**_: [rotation("hall_press_integrated" if formed else "hall_press_ram_raw")],formed=boolean,**press_faces)
    compare("hall_press_bed",lambda formed,facing,portal_saddle,**_:
            [rotation("hall_press_integrated")] if formed and portal_saddle.startswith("art_") else
            [rotation("hall_press_bed" if formed else "hall_press_bed_raw",y=90*DIRECTIONS.index(facing))],
            formed=boolean,facing=DIRECTIONS,portal_saddle=("raw","flat_x","flat_z","crown_x","crown_z")+tuple(prefix+suffix for prefix in ("art_","art_crown_") for suffix in "nesw"),**press_faces)
    compare("press_crown_link",lambda formed,fitted,facing,**_: [rotation("hall_press_integrated")] if formed and fitted else [rotation("press_crown_link_raw",y=90*DIRECTIONS.index(facing))],
            formed=boolean,fitted=boolean,facing=DIRECTIONS,**press_faces)
    compare("hall_press_eccentric",lambda formed,facing,**_: [rotation("hall_press_eccentric" if formed else "hall_press_eccentric_raw",y=90*DIRECTIONS.index(facing))],formed=boolean,facing=DIRECTIONS,**press_faces)
    for lift in PRESS_LIFT_BLOCKS[:2]:
        compare(lift, lambda formed, fitted, facing, name=lift, **_: [
            rotation("hall_press_integrated") if formed and fitted else rotation(name + "_raw", y=90 * DIRECTIONS.index(facing))
        ], formed=boolean, fitted=boolean, facing=DIRECTIONS, **press_faces)
    def lift_dock(formed, fitted, facing, inbound, **links):
        turn = 90 * DIRECTIONS.index(facing)
        stem = "hall_press_lift_dock"
        if not (formed and fitted):
            return [rotation(stem + "_loose", y=turn)]
        return [rotation(stem, y=turn),
                rotation(stem + ("_locate_in" if inbound else "_locate_out"), y=turn),
                rotation(stem + ("_flange" if links[facing] else "_shoe"), y=turn)]
    compare(PRESS_LIFT_BLOCKS[2], lift_dock, formed=boolean, fitted=boolean, facing=DIRECTIONS,
            inbound=boolean, bend=("straight","left","right"), **press_faces)
    # The live path selects these only from the two true route faces. The
    # baked service outline never carries a false perpendicular branch.
    for suffix in ("run", "left", "right", "fork"):
        roll = load(ASSETS / "models/block" / f"hall_press_lift_dock_{suffix}.json")
        require(roll["elements"] and max(e["to"][1] for e in roll["elements"]) <= 7,
                f"Press {suffix} crosses the actual carriage's 7/16 stock plane")
    require(not load(ASSETS / "models/block/hall_press_integrated.json").get("elements"),
            "Formed lift heads and guides must not duplicate their true path geometry")
    for material in PRESS_MATERIAL_BLOCKS:
        def press_material(formed, fitted, facing, entry, name=material, inbound=False, **_):
            index=DIRECTIONS.index(facing)
            if not (formed and fitted):
                active=[rotation(name+"_loose",y=index*90)]
            else:
                active=[rotation(name,y=index*90), rotation("hall_press_bed_transfer_arm",y=index*90)]
                for bit, turn in ((1,2),(2,-1),(4,1)):
                    if entry&bit:active.append(rotation("hall_press_bed_transfer_arm",y=((index+turn)%4)*90))
            if name=="hall_press_rollout":
                active.append(rotation("hall_press_rollout_selector_"+("in" if inbound else "out"),y=index*90))
            return active
        compare(material,press_material,formed=boolean,fitted=boolean,facing=DIRECTIONS,entry=tuple(range(8)),
                **({"inbound":boolean} if material=="hall_press_rollout" else {}),**press_faces)
    rollers = [load(ASSETS / "models/block" / f"hall_press_rollout_selector_{end}.json")["elements"] for end in ("out","in")]
    for shape in rollers:
        require(all(e["from"][0]>=2.2 and e["to"][1]<=5.5 for e in shape),
                "Press roller selector must remain below the actual cargo plane, on its low side rail")
    require(rollers[0][:-2]==rollers[1][:-2] and rollers[0][-1]["to"][2]<8<rollers[1][-1]["from"][2],
            "Press roller selector handle must switch direction without moving the true port")
    def bar_turn(facing, index, stock, turn_left, **links):
        a=DIRECTIONS.index(facing)*90
        n=int(stock)
        end=("1_right" if not turn_left and index=="1" else index) if n else "0"
        parts=[rotation("bar_turn_rack",y=a),rotation("bar_turn_rack_carrier_"+end,y=a)]
        if n:parts.append(rotation("bar_turn_rack_"+("shaft","roll","sleeve")[n-1]+"_"+end,y=a))
        return parts
    compare("bar_turn_rack",bar_turn,facing=DIRECTIONS,formed=boolean,stock=("0","1","2","3"),index=("0","1","2"),turn_left=boolean,**dict.fromkeys(sides,boolean))
    def bar_drop(facing, formed, deployed, stock, **links):
        a=90*DIRECTIONS.index(facing)
        parts=[rotation("bar_feed_slide",y=a)]
        if formed and links["down"]:parts.append(rotation("bar_feed_slide_anchor",y=a))
        parts.append(rotation("bar_feed_slide_"+("open" if deployed else "folded"),y=a))
        n=int(stock)
        if n:parts.append(rotation("bar_feed_slide_"+("raised_" if deployed else "held_")+("shaft","roll","sleeve")[n-1],y=a))
        return parts
    compare("bar_feed_slide",bar_drop,facing=DIRECTIONS,formed=boolean,stock=("0","1","2","3"),deployed=boolean,**dict.fromkeys(sides,boolean))
    def bar_stock(facing, formed, stock, **links):
        a=DIRECTIONS.index(facing)
        parts=[rotation("bar_feed_cradle",y=a*90)]
        for i in (a,(a+2)%4):
            if formed and links[DIRECTIONS[i]]: parts.append(rotation("bar_feed_cradle_join",y=i*90))
        n=int(stock)
        if n: parts.append(rotation("bar_feed_cradle_"+("shaft","roll","sleeve")[n-1],y=a*90))
        return parts
    compare("bar_feed_cradle",bar_stock,facing=DIRECTIONS,formed=boolean,stock=("0","1","2","3"),**dict.fromkeys(sides,boolean))
    def exchange_roller(facing, formed, **links):
        a=DIRECTIONS.index(facing); back=(a+2)%4
        parts=[rotation("pallet_changer",0,90*a)]
        for i in (a,back):
            if formed and links[DIRECTIONS[i]]: parts.append(rotation("pallet_changer_link",0,90*i))
        return parts
    compare("pallet_changer",exchange_roller,facing=DIRECTIONS,formed=boolean,**dict.fromkeys(sides,boolean))
    compare("tool_exchange",lambda **_: [rotation("tool_exchange")],formed=boolean,**dict.fromkeys(sides,boolean))
    compare("quill_stage",lambda **_: [rotation("quill_stage")],formed=boolean,**dict.fromkeys(sides,boolean))
    compare("beam_steady",lambda facing,**_: [rotation("beam_steady",y=90*DIRECTIONS.index(facing))],facing=DIRECTIONS,formed=boolean,**dict.fromkeys(sides,boolean))
    compare("turning_headstock",lambda facing,**_: [rotation("turning_headstock",y=90*DIRECTIONS.index(facing))],facing=DIRECTIONS,formed=boolean,**dict.fromkeys(sides,boolean))
    compare("boring_bar_guide",lambda facing,**_: [rotation("boring_bar_guide",y=90*DIRECTIONS.index(facing))],facing=DIRECTIONS,formed=boolean,**dict.fromkeys(sides,boolean))
    compare("copying_stop",lambda facing,inset,**ns:[rotation("copying_stop"+("_inset" if inset else ""),y=DIRECTIONS.index(facing)*90)],facing=DIRECTIONS,inset=boolean,formed=boolean,**dict.fromkeys(bus_ports,boolean))
    compare("turning_tailstock",lambda facing,formed,**links:[rotation("turning_tailstock",y=DIRECTIONS.index(facing)*90)]+[rotation("turning_tailstock_shoe",y=i*90) for i,d in enumerate(DIRECTIONS) if formed and links[d]],facing=DIRECTIONS,formed=boolean,**dict.fromkeys(sides,boolean))
    compare("twin_runway",lambda axis,**_: [rotation("twin_runway",y=90 if axis=="x" else 0)],axis=("x","z"),formed=boolean,**dict.fromkeys(sides,boolean))
    compare("spindle_turnout",lambda facing,raised,**_: [rotation("spindle_turnout_raised" if raised else "spindle_turnout",y=90*DIRECTIONS.index(facing))],facing=DIRECTIONS,raised=boolean,formed=boolean,**dict.fromkeys(sides,boolean))
    compare("traverse_index",lambda **_: [rotation("traverse_index")],formed=boolean,**dict.fromkeys(sides,boolean))
    compare("traverse_way",lambda axis,**_: [rotation("traverse_way" if axis=="x" else "traverse_way_"+axis)],
            axis=("x","y","z"),formed=boolean,**dict.fromkeys(sides,boolean))
    grouped={s:i//2 for i,s in enumerate(sides)}
    for tool,ports,windows,vents in (
        ("precision_works",("west","east"),("up",),("north","south")),
        ("machining_drive",("west","east"),("up",),("north","south")),
        ("profile_spindle",("north","south"),("up","west","east"),()),
        ("boring_slide",("north","south"),("up","west","east"),()),
        ("rotary_fixture",("west","east"),("up","north","south"),()),
        ("pipe_vise",("west","east"),("up","north","south"),()),
        ("workholding_bed",("west","east"),("up","north","south"),())):
        def machined(formed, **neighbors):
            parts=[rotation(tool)]
            if not formed: return parts
            outside=[s for s in sides if not neighbors[s]]
            for d in outside:
                skin="plant_socket" if d in ports else "plant_viewport" if d in windows else "plant_vent" if d in vents else "plant_panel_floor"
                parts.append(rotation(skin,*bus_ports[d]))
            for n,prefix in ((2,"plant_edge_"),(3,"plant_joint_")):
                for group in combinations(outside,n):
                    if len({grouped[d] for d in group})==n:
                        parts.append(rotation(prefix+"_".join(group)))
            return parts
        compare(tool,machined,formed=boolean,**dict.fromkeys(sides,boolean))

    horizontal("salvage_bench", lambda: ["salvage_bench"])
    horizontal("casing_press", lambda: ["casing_press"])
    horizontal("indexing_head", lambda: ["indexing_head"])
    horizontal("continuous_caster", lambda: ["continuous_caster"])
    horizontal("chill_roll", lambda: ["chill_roll"])

    def trough_lips(facing, inlets, spouts):
        turn = DIRECTIONS.index(facing)
        body = [rotation("casting_trough_bowl", y=90*turn)]
        for i, bit in enumerate((0, 4, 1, 2)):
            opened = not i or inlets & bit or (i == 2 and not inlets)
            mouth = "casting_trough_open" if opened else "casting_trough_rim"
            body.append(rotation(mouth, y=90*((turn + i) % 4)))
        for i,bit in ((1,4),(2,1),(3,2)):
            if spouts & bit: body.append(rotation("casting_trough_spout", y=90*((turn + i) % 4)))
        return body
    compare("casting_trough", trough_lips, facing=DIRECTIONS, inlets=range(8),spouts=range(8))
    def diverter(facing, left, powered):
        front = DIRECTIONS.index(facing)
        tap = (front + (-1 if left else 1)) % 4
        lever = "engaged" if powered else "standby"
        return [rotation("casting_trough_bowl", y=90*front), rotation("casting_trough_open", y=90*front),
                rotation("casting_trough_open", y=90*((front + 2) % 4)),
                rotation("casting_diverter_mouth", y=90*tap), rotation(f"casting_diverter_{lever}", y=90*tap)]
    compare("casting_diverter", diverter, facing=DIRECTIONS, left=boolean, powered=boolean)
    compare("fuel_balancer", lambda: [rotation("fuel_balancer")])
    compare("carbon_head", lambda: [rotation("carbon_head")])
    horizontal("magnetic_separator", lambda: ["magnetic_separator"])
    def kiln(facing, throat):
        front=DIRECTIONS.index(facing)
        fitting=(rotation("glass_kiln_lip",y=90*((front+throat)%4)) if throat<4
                 else rotation("glass_kiln_riser" if throat==4 else "glass_kiln_chute"))
        return [rotation("glass_kiln_body",y=90*front), fitting]
    compare("glass_kiln",kiln,facing=DIRECTIONS,throat=tuple(range(6)))
    compare("optical_spindle",lambda intake,facing,coupled: [
        rotation("optical_spindle",y=90*DIRECTIONS.index(intake)),
        rotation("optical_spindle_intake",y=90*DIRECTIONS.index(intake)),
        rotation("optical_spindle_coupled" if coupled else "optical_spindle_terminal",y=90*DIRECTIONS.index(facing))],
        intake=DIRECTIONS,facing=DIRECTIONS,coupled=boolean)
    horizontal("optical_polisher", lambda: ["optical_polisher"])
    horizontal("bucket_dock", lambda: ["bucket_dock"])
    horizontal("annealing_roll", lambda apron, hood: ["annealing_roll" + ("", "_left", "_right")[apron]]
               + ([rotation("annealing_stays")] if hood else []), apron=(0, 1, 2), hood=boolean)
    def flue_arm(name, side):
        return rotation(name,y=90*DIRECTIONS.index(side)) if side in DIRECTIONS else rotation(name,x=270 if side=="up" else 90)
    compare("exhaust_duct",lambda intake,facing: [rotation("exhaust_duct"),flue_arm("exhaust_duct_socket",intake),flue_arm("exhaust_duct_mouth",facing)],
            intake=(*DIRECTIONS,"up","down"),facing=(*DIRECTIONS,"up","down"))
    horizontal("cooling_hood", lambda open: ["cooling_hood" if open else "cooling_hood_closed"], open=boolean)
    horizontal("recovery_sluice", lambda outlet, active: [
        f"recovery_sluice_{outlet}", *([f"recovery_sluice_wet_{outlet}"] if active else []),
    ], outlet=("end", "straight", "left", "right"), active=boolean)
    horizontal("timber_mill", lambda: ["timber_mill"])
    def coil(facing, lit, model="surplus_coil"):
        def pose(model):
            return (rotation(model, y=90 * DIRECTIONS.index(facing)) if facing in DIRECTIONS
                    else rotation(model, x=270 if facing == "up" else 90))
        return [pose(model)] + ([pose(model + "_live")] if lit else [])
    compare("capacitor_tap", lambda facing, lit: coil(facing, lit, "capacitor_tap"),
            facing=(*DIRECTIONS, "up", "down"), lit=boolean)
    compare("surplus_coil", coil, facing=(*DIRECTIONS, "up", "down"), lit=boolean)
    compare("winding_head", lambda facing: [
        rotation("winding_head", y=90 * DIRECTIONS.index(facing)) if facing in DIRECTIONS
        else rotation("winding_head", x=270 if facing == "up" else 90)
    ], facing=(*DIRECTIONS, "up", "down"))
    horizontal("shaft_alternator", lambda lit: ["shaft_alternator", *(["shaft_alternator_live"] if lit else [])], lit=boolean)
    horizontal("rotor_bed", lambda: ["rotor_bed"])
    compare("field_coil", lambda facing: [rotation("field_coil",y=DIRECTIONS.index(facing)*90) if facing in DIRECTIONS else rotation("field_coil",x=270 if facing=="up" else 90)], facing=(*DIRECTIONS,"up","down"))
    compare("rotor_takeoff", lambda facing: [rotation("rotor_takeoff",y=DIRECTIONS.index(facing)*90) if facing in DIRECTIONS else rotation("rotor_takeoff",x=270 if facing=="up" else 90)], facing=(*DIRECTIONS,"up","down"))
    compare("strip_payoff", lambda facing: [
        rotation("strip_payoff", y=90 * DIRECTIONS.index(facing)) if facing in DIRECTIONS
        else rotation("strip_payoff", x=270 if facing == "up" else 90)
    ], facing=(*DIRECTIONS, "up", "down"))
    horizontal("picker_arm", lambda: ["picker_arm"])
    horizontal("transfer_tray", lambda: ["transfer_tray"])
    horizontal("weigh_pan", lambda: ["weigh_pan"])
    horizontal("twin_outfeed", lambda: ["twin_outfeed"])
    horizontal("case_roller", lambda: ["case_roller"])
    horizontal("gravity_winch", lambda: ["gravity_winch"])
    horizontal("crystal_retort", lambda: ["crystal_retort"])
    horizontal("coppice_mill", lambda: ["coppice_mill"])
    horizontal("plating_bath", lambda: ["plating_bath"])
    compare("coppice_bed", lambda up, down, **sides: [
        rotation("coppice_bed"),
        *(rotation("coppice_bed_joint", y=90 * DIRECTIONS.index(side)) for side in DIRECTIONS if sides[side]),
        *([rotation("coppice_bed_riser")] if up else []),
        *([rotation("coppice_bed_base")] if down else []),
    ], up=boolean, down=boolean, **{side: boolean for side in DIRECTIONS})
    compare("sample_track", lambda up, down, **sides: [
        rotation("sample_track"),
        *(rotation("sample_track_joint", y=90 * DIRECTIONS.index(side)) for side in DIRECTIONS if sides[side]),
        *([rotation("sample_track_riser")] if up else []),
        *([rotation("sample_track_base")] if down else [rotation("sample_track_foot")]),
    ], up=boolean, down=boolean, **{side: boolean for side in DIRECTIONS})
    horizontal("reflux_still", lambda: ["reflux_still"])

    def wash(up, down, **links):
        parts = [rotation("wash_gallery")]
        parts += [rotation("wash_gallery_arm", y=90 * DIRECTIONS.index(d)) for d in DIRECTIONS if links[d]]
        if up:
            parts.append(rotation("wash_gallery_riser"))
        if down:
            parts.append(rotation("wash_gallery_riser", x=180))
        return parts
    compare("wash_gallery", wash, up=boolean, down=boolean, **frame_sides)

    def pulp(up, down, **links):
        parts = [rotation("pulp_screen")]
        parts += [rotation("pulp_screen_arm", y=90 * DIRECTIONS.index(d)) for d in DIRECTIONS if links[d]]
        if up:
            parts.append(rotation("pulp_screen_riser"))
        if down:
            parts.append(rotation("pulp_screen_riser", x=180))
        return parts
    compare("pulp_screen", pulp, up=boolean, down=boolean, **frame_sides)
    compare("crystal_bed", lambda up, down, **sides: [
        rotation("crystal_bed"),
        *(rotation("crystal_bed_joint", y=90 * DIRECTIONS.index(side)) for side in DIRECTIONS if sides[side]),
        *([rotation("crystal_bed_riser")] if up else []),
        *([rotation("crystal_bed_base")] if down else []),
    ], up=boolean, down=boolean, **{side: boolean for side in DIRECTIONS})
    horizontal("sunwell", lambda: ["sunwell"])
    horizontal("dusk_glass", lambda: ["dusk_glass"])
    horizontal("demand_watch", lambda powered: ["demand_watch"], powered=boolean)
    require(load(ASSETS / "items/moon_cell_generator.json")["model"]["model"] == "veilmatics:block/moon_cell_generator_carried",
            "The cell generator should show all five coils in item and JEI previews")
    horizontal("moon_lens", lambda: ["moon_lens"])
    compare("moon_carousel", lambda powered: [
        rotation("moon_carousel_hold" if powered else "moon_carousel")], powered=boolean)
    require(load(ASSETS / "items/moon_carousel.json")["model"]["model"] == "veilmatics:block/moon_carousel_carried",
            "The item should show the empty shoes and the indexing ratchet")
    require(load(ASSETS / "items/moon_lens.json")["model"]["model"] == "veilmatics:block/moon_lens_carried",
            "The periscope item needs its idle optical assembly")
    require(load(ASSETS / "items/demand_watch.json")["model"]["model"] == "veilmatics:block/demand_watch_carried",
            "Peak mark, needle and running strip must be visible in the inventory")
    require(load(ASSETS / "items/dusk_glass.json")["model"]["model"] == "veilmatics:block/dusk_glass_carried",
            "Thermal store must have sand and an open neck in inventory")
    compare("sun_riser", lambda: [rotation("sun_riser")])
    aperture = tuple(["sun_crown_ember","sun_crown_brass","sun_crown_live","sun_crown_noon"])
    compare("sun_crown", lambda lit, gain: [rotation(aperture[gain] if lit else "sun_crown")],
            lit=boolean, gain=range(len(aperture)))
    compare("heliostat", lambda aim: [
        rotation("heliostat_corner" if aim & 1 else "heliostat", y=90 * (aim // 2))], aim=range(8))
    require(load(ASSETS / "items/heliostat.json")["model"]["model"] == "veilmatics:block/heliostat_carried",
            "Mirror must include a static dish in hand, not just its swivel")
    horizontal("yard_light", lambda mode, stage: [
        "yard_light", f"yard_switch_{mode}",
        *(f"yard_beam_{i}" + ("_lit" if stage > i else "") for i in range(3)),
        "yard_pilot_lit" if stage == 4 else "yard_pilot"
    ], mode=range(3), stage=range(5))
    horizontal("yard_lens", lambda lit: ["yard_lens", "yard_glass_lit" if lit else "yard_glass"], lit=boolean)
    compare("weight_frame", lambda head, pinned, released: [
        rotation("weight_frame"), *([rotation("weight_frame_head")] if head else []),
        *([rotation("weight_frame_free" if released else "weight_frame_catch")] if pinned else []),
    ], head=boolean, pinned=boolean, released=boolean)
    horizontal("line_winding", lambda receive, foot, assist, load: [
        "line_winding", "winding_linked" if assist else "winding_split",
        "winding_crown" if foot else "winding_front", "winding_drop" if receive else "winding_feed",
        f"winding_load_{load}"
    ], receive=boolean, foot=boolean, assist=boolean, load=range(5))
    horizontal("span_mast", lambda receive, foot, load: [
        "span_mast", "span_mast_receive" if receive else "span_mast_send",
        "span_mast_foot" if foot else "span_mast_local", f"span_mast_level_{load}"
    ], receive=boolean, foot=boolean, load=range(5))
    horizontal("supply_yoke", lambda second, locked, live: [
        "supply_yoke", "supply_yoke_" + ("right" if second else "left") + ("_locked" if locked else "")
    ], second=boolean, locked=boolean, live=range(4))
    yoke = load(ASSETS / "items/supply_yoke.json")["model"]
    require(yoke["type"] == "minecraft:composite" and
            [part["model"] for part in yoke["models"]] ==
            ["veilmatics:block/supply_yoke", "veilmatics:block/supply_yoke_contacts", "veilmatics:block/supply_yoke_left"],
            "The supply yoke item must show both contacts and its default selector")
    flywheel = load(ASSETS / "items/flywheel_starter.json")["model"]
    require(flywheel["type"] == "minecraft:composite" and
            [part["model"] for part in flywheel["models"]] ==
            ["veilmatics:block/flywheel_starter", "veilmatics:block/flywheel_starter_wheel"],
            "Flywheel starter requires a visible parked wheel in inventory")

    horizontal("alloy_furnace", lambda heat, progress: ["alloy_furnace" + ("_hot" if heat else "")],
               heat=range(5), progress=range(8))
    resonance = ("stored", "quarter", "half", "three_quarters")
    horizontal("moon_resonator", lambda progress: [
        "moon_resonator" + ("_" + resonance[progress // 10] if progress else "")
    ], progress=range(40))
    horizontal("recuperator", lambda heat, shuttle: [
        "recuperator",
        *(f"thermal_cell_{i}" for i in range(1, heat + 1)),
        "thermal_carriage_" + str(shuttle),
    ], heat=range(5), shuttle=range(4))
    horizontal("heat_bridge", lambda heat, steam_heat: [
        "heat_bridge" + (f"_{heat}" if heat else ""),
        *(["heat_bridge_steam_stamp"] if heat and steam_heat else []),
    ], heat=range(5), steam_heat=boolean)

    ram = ("idle", "loaded", "loaded", "lower", "strike", "closed", "closed", "closed", "closed", "finished")
    horizontal("mechanical_press", lambda progress, upgraded: [
        "mechanical_press", "press_head_" + ram[progress],
        *([rotation("press_plunger")] if 0 < progress < 9 else []),
        *(["moon_crown"] if upgraded else []),
    ], progress=range(10), upgraded=boolean)

    horizontal("moon_infuser", lambda charge, progress, role, upgraded: [
        "moon_infuser", *(f"moon_light_{i}" for i in range(1, charge + 1)),
        *([f"moon_stage_{progress}"] if progress else []),
        *(["moon_infuser_" + role + "_role"] if role != "auto" else []),
        *(["moon_infuser_drive"] if upgraded else []),
    ], charge=range(9), progress=range(5), role=("auto", "steel", "charge"), upgraded=boolean)

    def sluice(seconds, cycle, unpack, sift):
        # Step 20 is the wake-up after fitting a sieve, not a completed lot.
        step = 0 if seconds == 20 else (seconds + 4) // 5
        suffix = ("", "_quarter", "_half", "_quarter", "")[step]
        models = [rotation("sluice"), rotation("sluice_rake" + suffix, y=180 if step > 2 else 0)]
        if unpack:
            return [*models, rotation("sluice_unpack")]
        if 10 <= seconds < 20:
            copper = sift == "copper" or sift == "none" and cycle == 3
            models.append(rotation("sluice_silt_copper" if copper else "sluice_silt"))
        if sift != "none":
            models.append(rotation("sluice_sift_" + sift))
        return models

    compare("sluice", sluice, seconds=range(21), cycle=range(4), unpack=boolean, sift=("none", "iron", "copper"))

    def cargo(name, occupied, upgraded=False):
        return [name, *([name + "_cargo"] if occupied else []), *([name + "_drive"] if upgraded else [])]

    compare("chute", lambda occupied: [rotation(model) for model in cargo("chute", occupied)], occupied=boolean)
    compare("mechanical_lift", lambda occupied, landings, relay: [
        *[rotation(model) for model in cargo("mechanical_lift", occupied)],
        *[rotation("mechanical_lift_relay", y=90 * i) for i in range(4) if relay],
        *[rotation("mechanical_lift_bay", y=90 * i) for i in range(4) if landings & (1 << i)],
    ], occupied=boolean, landings=range(16), relay=boolean)
    horizontal("landing_head", lambda occupied, powered, keyed: [
        *cargo("landing_head", occupied), *(["landing_head_bypass"] if powered else []),
        *(["landing_head_key"] if keyed else []),
    ], occupied=boolean, powered=boolean, keyed=boolean)
    horizontal("lot_gate", lambda occupied: ["lot_gate"], occupied=boolean)
    horizontal("pairing_drum", lambda occupied: ["pairing_drum"], occupied=boolean)
    horizontal("splitter", lambda occupied, upgraded: cargo("splitter", occupied, upgraded),
               occupied=boolean, upgraded=boolean)
    horizontal("belt", lambda slope, occupied, upgraded: cargo(
        "belt" + ("_" + slope if slope != "flat" else ""), occupied, upgraded
    ), slope=("flat", "up", "down"), occupied=boolean, upgraded=boolean)

    compare("lode_gauge", lambda facing, power, catch: [
        rotation("lode_gauge"),
        rotation("lode_gauge_contact", y=90 * DIRECTIONS.index(facing))
        if facing in DIRECTIONS else rotation("lode_gauge_" + facing),
        *([rotation("lode_gauge_armed")] if catch != "off" else []),
        rotation("lode_gauge_needle_" + str(power))
    ], facing=(*DIRECTIONS, "up", "down"), power=range(16), catch=("off", *DIRECTIONS))
    horizontal("powered_mine", lambda spent, rear_bore, sorting: [
        "powered_mine" + ("_spent" if spent else ""),
        *(["powered_mine_rear_yoke"] if rear_bore else []),
        *(["powered_mine_sort_junction"] if sorting else []),
    ], spent=boolean, rear_bore=boolean, sorting=boolean)
    horizontal("relay_pump", lambda gear: ["relay_pump"], gear=range(3))
    horizontal("spill_weir", lambda mark: ["spill_weir"], mark=range(4))
    horizontal("head_runner", lambda: ["head_runner"])
    horizontal("lava_ladle", lambda: ["lava_ladle"])
    horizontal("thermopile", lambda: ["thermopile"])
    horizontal("impulse_turbine", lambda: ["impulse_turbine"])
    horizontal("exhaust_turbine", lambda: ["exhaust_turbine"])
    compare("return_casing", lambda **_: [rotation("return_casing")],
            **{side:boolean for side in ("down", "up", "north", "east", "south", "west")})
    compare("draft_stack", lambda root, top, draft: [
        rotation("draft_stack"),
        *([rotation("draft_stack_base")] if root else []),
        *([rotation("draft_stack_mouth")] if top else []),
    ], root=boolean, top=boolean, draft=boolean)
    plant_faces = ("down", "up", "north", "south", "west", "east")
    plant_axis = {"down": 0, "up": 0, "north": 1, "south": 1, "west": 2, "east": 2}

    def plant_shell(formed, port=False, **neighbors):
        if not formed:
            return [rotation("machining_port_open" if port else "plant_frame_open")]
        outside = [d for d in plant_faces if not neighbors[d]]
        result = [rotation("machining_port_face" if port else "plant_panel_roof" if d == "up" else "plant_panel_floor" if d == "down" else "plant_panel", *bus_ports[d]) for d in outside]
        for i, a in enumerate(outside):
            for j in range(i + 1, len(outside)):
                b = outside[j]
                if plant_axis[a] == plant_axis[b]:
                    continue
                result.append(rotation("plant_edge_" + a + "_" + b))
                for c in outside[j + 1:]:
                    if len({plant_axis[a], plant_axis[b], plant_axis[c]}) == 3:
                        result.append(rotation("plant_joint_" + a + "_" + b + "_" + c))
        return result

    def isolation_shell(formed, facing, **neighbors):
        if not formed:
            return [rotation("isolation_frame_open", *bus_ports[facing])]
        base = plant_shell(True, **neighbors)
        if not neighbors[facing]:
            native = "plant_panel_roof" if facing == "up" else "plant_panel_floor" if facing == "down" else "plant_panel"
            base.remove(rotation(native, *bus_ports[facing]))
            base.append(rotation("isolation_frame_face", *bus_ports[facing]))
        return base
    compare("isolation_frame", isolation_shell, formed=boolean, facing=plant_faces, **dict.fromkeys(plant_faces,boolean))
    def machine_frame(formed, girder, optic, lock_pier, etch_truss, lathe_bed, **neighbors):
        if formed and lock_pier:
            r=[rotation("lock_pier_column")]
            if not neighbors["down"]:r.append(rotation("lock_pier_foot"))
            if not neighbors["up"]:r.append(rotation("lock_pier_crown"))
            for i,side in enumerate(("north","east","south","west")):
                if neighbors[side]:r.append(rotation("lock_pier_span",y=90*i))
            return r
        if formed and optic:
            return [rotation("lunarium_truss_joint")] + [rotation("lunarium_truss_link", *bus_ports[face]) for face in plant_faces if neighbors[face]]
        if formed and etch_truss and not girder:
            return [rotation("etch_truss_hanger")]+[rotation("etch_truss_brace", *bus_ports[face]) for face in plant_faces if neighbors[face]]
        if not formed or not girder:
            return plant_shell(formed, **neighbors)
        return [rotation("mill_portal_splice")] + [rotation("mill_portal_" + face) for face in plant_faces if neighbors[face]] + ([rotation("lathe_way_span",y=90 if lathe_bed=="1" else 0)] if lathe_bed!="0" else [])
    compare("plant_frame", machine_frame, formed=boolean, girder=boolean, optic=boolean, lock_pier=boolean, etch_truss=boolean, lathe_bed=("0","1","2"), **dict.fromkeys(plant_faces, boolean))
    def etch_gantry_rail(formed,**links):
        if not formed:
            return [rotation("etch_gantry_rail")]
        suffix="_shaft" if links["up"] or links["down"] else ""
        models=[rotation("etch_gantry_rail_reel"+suffix)]
        for n,d in enumerate(("north","east","south","west")):
            if links[d]:models.append(rotation("etch_gantry_rail_straight"+suffix,y=n*90))
        for d in ("up","down"):
            if links[d]:models.append(rotation("etch_gantry_rail_"+d))
        return models
    compare("etch_gantry_rail",etch_gantry_rail,formed=boolean,**dict.fromkeys(plant_faces,boolean))
    shaft_model=load(ASSETS / "models/block/etch_gantry_rail_reel_shaft.json")
    require(all(piece["to"][1]<15 for piece in shaft_model["elements"]),
            "A centered roof pin would obstruct the real low-hung clamp at the landing above")
    def warehouse_shell(name, formed, band=0, lit=False, facing="north", outlet=False, **neighbors):
        if not formed:
            if name == "warehouse_port":
                return [rotation(name + ("_open_out" if outlet else "_open_in"), *bus_ports[facing])]
            return [rotation(name + "_open")]
        result = plant_shell(True, **neighbors)
        for d in plant_faces:
            if neighbors[d]:
                continue
            standard = "plant_panel_roof" if d == "up" else "plant_panel_floor" if d == "down" else "plant_panel"
            actual = standard
            if name == "warehouse_controller" and d not in ("up", "down"):
                actual = name + "_face"
                if lit:
                    result.append(rotation(name + "_lit", *bus_ports[d]))
            if name == "warehouse_bay" and d != "down":
                actual = name + ("_roof_" + str(band) if d == "up" else "_face")
                if band and d != "up":
                    result.append(rotation(name + "_load_" + str(band), *bus_ports[d]))
            if name == "warehouse_shuttle" and d != "down":
                actual = name + "_face"
            if name == "warehouse_port" and d == facing:
                actual = name + ("_out" if outlet else "_in")
            if actual != standard:
                result.remove(rotation(standard, *bus_ports[d]))
                result.append(rotation(actual, *bus_ports[d]))
        return result

    for n, fields in [("warehouse_controller", {"lit": boolean}), ("warehouse_bay", {"band": range(5)}),
                      ("warehouse_port", {"facing": plant_faces, "outlet": boolean}), ("warehouse_shuttle", {})]:
        compare(n, lambda **values: warehouse_shell(n, **values), formed=boolean, **dict.fromkeys(plant_faces, boolean), **fields)
    def track_faces(formed, axis, **neighbors):
        n = ("through" if axis=="y" else "continuous") if formed else ("mast" if axis=="y" else "laid")
        parts=[rotation("warehouse_track_"+n,y=90 if axis=="x" else 0)]
        if formed:
            for d in {"x":("west","east"),"y":("down","up"),"z":("north","south")}[axis]:
                if neighbors[d]:continue
                if axis=="y":parts.append(rotation("warehouse_track_stop_riser",x=180 if d=="up" else 0))
                else:parts.append(rotation("warehouse_track_stop_overhead",y={"west":270,"east":90,"north":0,"south":180}[d]))
        return parts
    compare("warehouse_track",track_faces,formed=boolean,axis=("x","y","z"),**dict.fromkeys(plant_faces,boolean))

    def open_service_frame(formed, seam, **neighbors):
        n="plant_service_frame_"
        models=[rotation(n + "loose")] if not formed else [rotation(n + "steel"),
                rotation(n + ("bolt_up" if neighbors["up"] else "top")),
                rotation(n + ("bolt_down" if neighbors["down"] else "sole"))]
        if formed:
            models.extend(rotation(n + "bolt_side", *bus_ports[d]) for d in DIRECTIONS if neighbors[d])
        if seam in ("up", "down"):
            models.append(rotation(n + "seal_" + seam))
        elif seam != "open":
            models.append(rotation(n + "seal_side", *bus_ports[seam]))
        return models
    if (ASSETS / "blockstates/plant_service_frame.json").exists():
        compare("plant_service_frame", open_service_frame, formed=boolean,seam=("open", *plant_faces),
                **dict.fromkeys(plant_faces, boolean))
        for mesh in (ASSETS / "models/block").glob("plant_service_frame_*.json"):
            for part in load(mesh)["elements"]:
                lo, hi = part["from"], part["to"]
                require(all(hi[i] <= 1.50 or lo[i] >= 14.50 for i in (0, 2)),
                        f"Service frame steel occludes a real internal utility: {mesh}")

    engine_axes = {"x": (0,90), "y": (270,0), "z": (0,0)}
    for n in ("wheel_bearing","wheel_axle","wheel_spoke","wheel_bucket","wheel_nozzle","wheel_tailrace","wheel_shaft_end"):
        axial=n in ("wheel_bearing","wheel_axle","wheel_spoke")
        def buckets(formed,axis=None,facing=None,**neighbors):
            if formed and n in ("wheel_bucket","wheel_spoke"):return [rotation("wheel_bucket_running")]
            return [rotation(n,*(engine_axes[axis] if axial else bus_ports[facing]))]
        compare(n,buckets,formed=boolean,**dict.fromkeys(bus_ports,boolean),
                **({"axis":tuple(engine_axes) if n=="wheel_spoke" else ("x","z")} if axial else {"facing":tuple(bus_ports)}))
    compare("quench_rail",lambda formed,**ns: ([rotation("quench_rail_joint")]+[rotation("quench_rail_arm",*bus_ports[f]) for f in DIRECTIONS if ns[f]]) if formed else [rotation("quench_rail_hand")],formed=boolean,**dict.fromkeys(bus_ports,boolean))
    for n in ("quench_manifold","quench_hook","quench_apron","forge_pickup","quench_drain"):
        compare(n,lambda facing,**ns:[rotation(n,*bus_ports[facing])],formed=boolean,facing=DIRECTIONS,**dict.fromkeys(bus_ports,boolean))
    compare("quench_trough",lambda formed,**ns:[rotation("quench_trough")]+[rotation("quench_trough_"+("join" if formed and ns[f] else "wall"),*bus_ports[f]) for f in DIRECTIONS],formed=boolean,**dict.fromkeys(bus_ports,boolean))
    for n in ("forge_hoist","swage_anvil","ring_fuller","forge_hearth"):
        compare(n,lambda facing,**ns:[rotation(n,*bus_ports[facing])],formed=boolean,facing=DIRECTIONS,**dict.fromkeys(bus_ports,boolean))
    def forge_support(formed,up,down,**ns):
        if not formed:
            return [rotation("forge_upright"),rotation("forge_upright_lower"),rotation("forge_upright_upper")]
        m=[rotation("forge_portal_pier" if up else "forge_portal_upper_pier")]
        if not down:m.append(rotation("forge_portal_foot"))
        if not up:m.append(rotation("forge_portal_cap"))
        if down and not up:m.extend(rotation("forge_portal_haunch",*bus_ports[d]) for d in DIRECTIONS if ns[d])
        return m
    compare("forge_upright",forge_support,formed=boolean,**dict.fromkeys(bus_ports,boolean))
    compare("forge_crossbeam",lambda formed,**ns:([rotation("forge_portal_splice")]+[rotation("forge_portal_lattice",*bus_ports[d]) for d in DIRECTIONS if ns[d]]) if formed else [rotation("forge_crossbeam_hand")],formed=boolean,**dict.fromkeys(bus_ports,boolean))
    compare("hammer_tup",lambda formed,**ns:[rotation("hammer_tup_fitted" if formed else "hammer_tup")],formed=boolean,**dict.fromkeys(bus_ports,boolean))
    for n in ("sheet_feed_table","sheet_takeoff_table","roll_bender"):
        compare(n,lambda formed,facing,**ns:[rotation(n,*bus_ports[facing])],formed=boolean,facing=DIRECTIONS if n=="roll_bender" else tuple(bus_ports),**dict.fromkeys(bus_ports,boolean))
    compare("bending_roll",lambda formed,axis,**ns:[rotation("bending_roll_spinning") if formed else rotation("bending_roll",*engine_axes[axis])],formed=boolean,axis=("x","z"),**dict.fromkeys(bus_ports,boolean))
    for name in MACHINED_BLOCKS:
        compare(name,lambda formed,axis,register,**ns:[rotation("bending_roll_spinning") if formed else rotation(name+("_low","","_high")[int(register)],y=270 if axis=="x" else 0)],formed=boolean,axis=("x","z"),register=("0","1","2"),**dict.fromkeys(bus_ports,boolean))
    for n in ("roll_chock","screwdown_chock"):
        def seat(formed,facing,bite=1,**ns):
            m=[rotation(n,*bus_ports[facing])]
            for k in (facing, {"north":"south","south":"north","east":"west","west":"east"}[facing]):
                if formed and ns[k]:m.append(rotation("roll_chock_link",*bus_ports[k]))
            if n=="screwdown_chock":m.append(rotation("screwdown_bite_"+str(bite),*bus_ports[facing]))
            return m
        compare(n,seat,formed=boolean,facing=DIRECTIONS,**dict.fromkeys(bus_ports,boolean),**({"bite":range(4)} if n=="screwdown_chock" else {}))
    for n in ("train_field_end","train_alternator","train_thrust_bearing","train_impulse_wheel","train_expansion_wheel","train_diffuser","train_steam_chest","train_inlet","train_exhaust","train_cooler","train_return_tap"):
        axial=n in ("train_field_end","train_thrust_bearing","train_impulse_wheel","train_expansion_wheel","train_diffuser")
        facing=n in ("train_alternator","train_inlet","train_exhaust","train_return_tap")
        def train(integrated,axis=None,facing=None,**links):
            if integrated and n!="train_return_tap":return [rotation("steam_train_merged")]
            if axis:return [rotation(n,*(dict(x=(0,90),y=(90,0),z=(0,0))[axis]))]
            if facing:return [rotation(n,*bus_ports[facing])]
            return [rotation(n)]
        compare(n,train,formed=boolean,integrated=boolean,**dict.fromkeys(bus_ports,boolean),**(
            {"axis":("x","y","z")} if axial else {"facing":tuple(bus_ports)} if facing else {}))
    for n in ("engine_main_bearing","engine_crank_throw","crosshead_guide","engine_steam_chest",
              "engine_exhaust_hood","engine_output_bearing","power_cylinder"):
        axial = n in ("engine_main_bearing","engine_crank_throw","crosshead_guide")
        def moving_bed(formed, axis=None, facing=None, throw_index=None, **neighbors):
            rot = engine_axes[axis] if axial else bus_ports[facing]
            result = [rotation(n,*rot)]
            if throw_index is not None: result.append(rotation(n+"_index_"+str(throw_index),*rot))
            if formed: result.extend(rotation("engine_house_joint",*bus_ports[d]) for d in bus_ports if neighbors[d])
            return result
        compare(n, moving_bed,formed=boolean, **dict.fromkeys(bus_ports,boolean),
                **({"axis":tuple(engine_axes)} if axial else {"facing":tuple(bus_ports)}),
                **({"throw_index":range(4)} if n=="engine_crank_throw" else {}))
    def mounted_pump(formed,facing,valve_index,**neighbors):
        top="east" if facing in ("up","down") else "up"
        across={"north":"east","east":"south","south":"west","west":"north","up":"north","down":"south"}[facing]
        opposite={"north":"south","south":"north","east":"west","west":"east","up":"down","down":"up"}
        out=(top,across,opposite[top],opposite[across])[valve_index]
        m=[rotation("crosshead_pump",*bus_ports[facing]),rotation("crosshead_pump_strainer",*bus_ports[opposite[out]]),rotation("crosshead_pump_check",*bus_ports[out])]
        if formed:m.extend(rotation("engine_house_joint",*bus_ports[d]) for d in bus_ports if neighbors[d])
        return m
    compare("crosshead_pump",mounted_pump,formed=boolean,facing=tuple(bus_ports),valve_index=range(4),**dict.fromkeys(bus_ports,boolean))
    def dry_air_receiver(formed, tank_up, tank_down, band, **neighbors):
        name="air_receiver_"
        m=[rotation(name+"vessel"),
           rotation(name+("join_up" if formed and tank_up else "top")),
           rotation(name+("join_down" if formed and tank_down else "foot"))]
        m.extend(rotation(name+"dial_"+str(band), *bus_ports[d]) for d in DIRECTIONS if not neighbors[d])
        return m
    if (ASSETS / "blockstates/air_receiver.json").exists():
        compare("air_receiver", dry_air_receiver, formed=boolean, tank_up=boolean,
                tank_down=boolean, band=range(5), **dict.fromkeys(plant_faces, boolean))

    def condenser_shell(name, formed, facing="north", warm=False, **neighbors):
        if not formed:
            return [rotation(name)]
        base=plant_shell(True, **neighbors)
        for face in plant_faces:
            if neighbors[face]:
                continue
            replacement=None
            native="plant_panel_roof" if face=="up" else "plant_panel_floor" if face=="down" else "plant_panel"
            if name=="steam_condenser" and face not in ("up","down"):
                replacement="plant_service"
            if name in ("condenser_receiver","condenser_drain") and face==facing:
                replacement="plant_socket"
            if name=="condenser_fins":
                replacement="plant_vent"
                if warm:
                    base.append(rotation("condenser_warm",*bus_ports[face]))
            if replacement:
                base.remove(rotation(native,*bus_ports[face]))
                base.append(rotation(replacement,*bus_ports[face]))
        return base

    for part,extra in (("steam_condenser",{}),("condenser_fins",{"warm":boolean}),
                       ("condenser_receiver",{"facing":plant_faces}),("condenser_drain",{"facing":plant_faces})):
        compare(part, lambda **n:condenser_shell(part,**n), formed=boolean,
                **dict.fromkeys(plant_faces,boolean), **extra)

    # The spinning links come once from the actual body mesh, not from every static cell.
    def wheel_part(name,formed,facing="north",winding=False,**neighbors):
        if name in {"flywheel_spoke","flywheel_rim"}:
            return [] if formed else [rotation(name+"_unfitted")]
        clutch=name=="flywheel_clutch"
        main={"inertia_spindle":"inertia_spindle_bed","flywheel_axle":"flywheel_axle_bearing","flywheel_clutch":"flywheel_clutch_body"}[name]
        models=[rotation(main,*bus_ports[facing]) if clutch else rotation(main)]
        if clutch and winding:
            models.append(rotation("flywheel_clutch_pawl",*bus_ports[facing]))
        if formed:
            seat="inertia_spindle_service" if name=="inertia_spindle" else name+"_seat"
            for face in (plant_faces if clutch else ("north","south","east","west")):
                axis = lambda d: 0 if d in ("up","down") else 1 if d in ("north","south") else 2
                if not neighbors[face] and not(clutch and axis(facing)==axis(face)):models.append(rotation(seat,*bus_ports[face]))
        return models
    for name in ("inertia_spindle","flywheel_axle","flywheel_spoke","flywheel_rim","flywheel_clutch"):
        compare(name,lambda **n:wheel_part(name,**n),formed=boolean,**dict.fromkeys(plant_faces,boolean),
                **({"facing":plant_faces,"winding":boolean} if name=="flywheel_clutch" else {}))

    compare("air_priority_valve",lambda formed,facing,reserve,**n:[rotation("air_priority_valve_body",*bus_ports[facing]),rotation("air_priority_valve_stop_"+str(reserve),*bus_ports[facing])],formed=boolean,facing=plant_faces,reserve=range(4),**dict.fromkeys(plant_faces,boolean))

    def air_model(name,formed,facing="north",decant=False,bottle=0,**joined):
        if name == "air_manifold":
            return [rotation(name+"_body")] + [rotation(name+"_nipple",*bus_ports[d]) for d in ("north","east","south","west","up","down") if formed and joined[d]]
        models=[rotation(name+"_body",*bus_ports[facing])]
        if name == "air_bottle_dock":
            models.append(rotation(name+("_decant" if decant else "_charge"),*bus_ports[facing]))
            if bottle:models.append(rotation(name+("_full" if bottle==2 else "_empty"),*bus_ports[facing]))
        return models
    for name in ("air_manifold","piston_compressor","air_expander","air_bottle_dock"):
        extra={} if name=="air_manifold" else {"facing":DIRECTIONS,"decant":boolean,"bottle":range(3)} if name=="air_bottle_dock" else {"facing":plant_faces}
        compare(name,lambda **state:air_model(name,**state),formed=boolean,**dict.fromkeys(plant_faces,boolean),**extra)

    def cage_landing(formed, facing, lower, **neighbors):
        models=[rotation("countercage_dock_low" if lower else "countercage_dock_upper", *bus_ports[facing])]
        if not formed or not neighbors[facing]:
            models.append(rotation("countercage_dock_lower_mouth" if lower else "countercage_dock_upper_mouth", *bus_ports[facing]))
        return models
    if (ASSETS / "blockstates/countercage_dock.json").exists():
        compare("countercage_dock", cage_landing, formed=boolean, lower=boolean,
                facing=DIRECTIONS, **dict.fromkeys(plant_faces, boolean))
        for mesh in (ASSETS / "models/block").glob("countercage_dock_*.json"):
            for part in load(mesh)["elements"]:
                lo, hi=part["from"], part["to"]
                require(any(hi[i]<=4 or lo[i]>=12 for i in (0, 2)),
                        f"Fixed landing parts obstruct the vertical cargo opening: {mesh}")

    def transmission_model(name, formed, facing="north", **neighbors):
        # Only real synchronized gears draw teeth around a formed bearing.
        if name in ("pinion_wheel", "bull_wheel"):
            return [rotation(name + ("_seat" if formed else "_loose"))]
        if name == "line_shaft_post":
            parts = [rotation(name + "_through")]
            if formed:
                parts.extend(rotation(name + "_cap", *bus_ports[d])
                             for d in ("down", "up") if not neighbors[d])
            return parts
        if name == "gearbox_selector":
            upper=neighbors.pop("upper"); neighbors.pop("rest_upper")
            faces=[rotation("gearbox_selector_cage"),rotation("gearbox_takeoff_socket",*bus_ports[facing])]
            if formed:
                faces.extend(rotation("gearbox_takeoff_service",*bus_ports[d]) for d in ("north","south","west","east") if d!=facing and not neighbors[d])
            return faces+[rotation("gearbox_selector_upper" if upper else "gearbox_selector_lower")]
        parts = [rotation(name + "_body"), rotation(name + "_socket", *bus_ports[facing])]
        if formed:
            parts.extend(rotation(name + "_service", *bus_ports[d])
                         for d in ("north", "south", "west", "east") if d != facing and not neighbors[d])
        return parts

    for name in ("pinion_wheel", "bull_wheel", "line_shaft_post", "gearbox_inlet", "gearbox_takeoff","gearbox_selector"):
        if not (ASSETS / "blockstates" / (name + ".json")).exists():
            continue  # Asset-only integration can land before the registered structure family.
        directions = {"facing": plant_faces} if name.startswith("gearbox_") else {}
        if name=="gearbox_selector":directions.update(upper=boolean,rest_upper=boolean)
        compare(name, lambda **state: transmission_model(name, **state), formed=boolean,
                **dict.fromkeys(plant_faces, boolean), **directions)

    def drive_pulley(name, formed, **neighbors):
        if not formed:
            return [rotation(name + "_loose")]
        models=[rotation(name + "_bed")]
        if name == "line_pulley":
            models.extend(rotation("line_pulley_cover", *bus_ports[d]) for d in DIRECTIONS if not neighbors[d])
        return models
    for n in ("line_pulley","belt_take_up"):
        if not (ASSETS / "blockstates" / (n + ".json")).exists():
            continue
        compare(n, lambda **spec: drive_pulley(n, **spec), formed=boolean, **dict.fromkeys(plant_faces, boolean))

    def switchyard_model(name,formed,facing="north",reserve=0,band=0,**neighbors):
        terminal=name in {"switchboard","incoming_feeder","outgoing_feeder"}
        if not formed:
            return [rotation(name+"_open",y=bus_ports[facing][1] if terminal else 0)]
        result=plant_shell(True,**neighbors)
        for d in plant_faces:
            if neighbors[d]:continue
            old="plant_panel_roof" if d=="up" else "plant_panel_floor" if d=="down" else "plant_panel"
            if (terminal and d==facing) or (name=="bus_winding" and d!="down"):
                result.remove(rotation(old,*bus_ports[d]))
                result.append(rotation(name+"_face",*bus_ports[d]))
                if name=="outgoing_feeder":
                    result.append(rotation("outgoing_feeder_reserve_"+str(reserve),*bus_ports[d]))
            if name=="switchboard" and d in DIRECTIONS and (DIRECTIONS.index(d)-DIRECTIONS.index(facing))%2:
                result.remove(rotation(old,*bus_ports[d]))
                result.append(rotation("plant_vent",*bus_ports[d]))
            if name=="storage_bay" and d!="down":
                result.append(rotation(("storage_bay_deck_" if d=="up" else "storage_bay_")+str(band),*bus_ports[d]))
        return result

    for n,details in [("switchboard",{"facing":DIRECTIONS}),("incoming_feeder",{"facing":DIRECTIONS}),
                      ("outgoing_feeder",{"facing":DIRECTIONS,"reserve":range(3)}),("bus_winding",{}),("storage_bay",{"band":range(5)})]:
        compare(n,lambda **state:switchyard_model(n,**state),formed=boolean,**dict.fromkeys(plant_faces,boolean),**details)

    def wet_floor(n, formed, facing="north", washing=False, bank=0, **nb):
        isdeck=n in ("gravity_screen","magnetic_drum")
        mask=("_"+{1:"left",2:"right",3:"wide"}[bank]) if n=="gravity_screen" and formed and bank else ""
        body=rotation(n+mask+("_run" if washing and isdeck else ""),y=bus_ports[facing][1] if isdeck else 0)
        if not formed:return [body]
        out=plant_shell(True,**nb)
        for d in plant_faces:
            if nb[d] or d=="down":continue
            old="plant_panel_roof" if d=="up" else "plant_panel"
            skin="plant_socket" if n=="wash_flume" or isdeck and d==facing else "plant_viewport"
            out.remove(rotation(old,*bus_ports[d]));out.append(rotation(skin,*bus_ports[d]))
        if not all(nb.values()):out.append(body)
        return out
    for n in ("wash_headworks","wash_flume","gravity_screen","magnetic_drum"):
        ext={"facing":DIRECTIONS,"washing":boolean} if n in ("gravity_screen","magnetic_drum") else {}
        if n=="gravity_screen":ext["bank"]=range(4)
        compare(n,lambda **s:wet_floor(n,**s),formed=boolean,**dict.fromkeys(plant_faces,boolean),**ext)

    def coastal_shell(name, formed, facing="north", mode=0, charge=0, active=False, **neighbors):
        if not formed:
            if name == "desal_port":
                return [rotation("desal_port_loose_" + str(mode), *bus_ports[facing])]
            return [rotation(name + "_loose")]
        result = []
        for d in plant_faces:
            if neighbors[d]:
                continue
            m = "plant_panel_floor" if d == "down" else "plant_panel_roof" if d == "up" else "plant_panel"
            if name == "coastal_still" and d not in ("up", "down"): m = "coastal_still_panel"
            if name == "desal_port" and d == facing: m = "desal_port_face_" + str(mode)
            if name == "flash_vessel" and d != "down": m = "flash_vessel_" + ("roof_" if d == "up" else "view_") + str(charge)
            if name == "distiller_bundle" and d != "down": m = "distiller_bundle_" + ("flutes_" if d == "up" else "ends_") + ("wet" if active else "cold")
            result.append(rotation(m, *bus_ports[d]))
        return result

    for n, state in [("coastal_still", {}), ("desal_port", {"facing": plant_faces, "mode": range(3)}),
                     ("flash_vessel", {"charge": range(4)}), ("distiller_bundle", {"active": boolean})]:
        compare(n, lambda **s: coastal_shell(n, **s), formed=boolean, **dict.fromkeys(plant_faces, boolean), **state)

    reed_sides = ("north","east","south","west")
    def rafts(formed,**faces):
        return [rotation("culture_float"),rotation("culture_float_eye" if faces["down"] else "culture_float_blind"),*[rotation("culture_float_bridge",y=i*90) for i,d in enumerate(reed_sides) if formed and faces[d]]]
    compare("culture_float",rafts,formed=boolean,**dict.fromkeys(plant_faces,boolean))
    def dropper(growth,formed,waterlogged,**sides):
        return [rotation("kelp_dropper"),*([rotation("kelp_dropper_fasten")] if sides["up"] else []),*([rotation("kelp_dropper_weight")] if not sides["down"] else []),*([rotation(("","kelp_dropper_seed","kelp_dropper_young","kelp_dropper_mature")[growth])] if growth else [])]
    compare("kelp_dropper",dropper,formed=boolean,waterlogged=boolean,growth=range(4),**dict.fromkeys(plant_faces,boolean))
    def kelp_drum(facing,turning,formed,**sides):
        r=reed_sides.index(facing)*90
        return [rotation("kelp_capstan",y=r),rotation("capstan_turn" if turning else "capstan_rest",y=r),*([rotation("capstan_feed",y=r)] if formed and sides[facing] else [])]
    compare("kelp_capstan",kelp_drum,facing=reed_sides,turning=boolean,formed=boolean,**dict.fromkeys(plant_faces,boolean))
    def reef_mouth(facing,formed,**sides):
        r=reed_sides.index(facing)*90
        return [rotation("mariculture_inlet",y=r),*([rotation("mariculture_flange",y=r)] if not formed or not sides[facing] else [])]
    compare("mariculture_inlet",reef_mouth,facing=reed_sides,formed=boolean,**dict.fromkeys(plant_faces,boolean))
    def canopy(n,facing,formed,lit,**links):
        r=reed_sides.index(facing)*90
        parts=[rotation(n,y=r)]
        if n=="nursery_glazing" and formed and links[facing]:parts.append(rotation(n+"_eave",y=r))
        if n=="nursery_lamp" and lit:parts.append(rotation(n+"_lit",y=r))
        if n=="condensate_gutter" and lit:parts.append(rotation(n+"_flow",y=r))
        rev=reed_sides[(reed_sides.index(facing)+2)%4]
        if n=="condensate_gutter" and formed and links[rev]:parts.append(rotation(n+"_shoe",y=reed_sides.index(rev)*90))
        return parts
    for n in ("nursery_glazing","nursery_lamp","condensate_gutter"):
        compare(n,lambda **s:canopy(n,**s),facing=reed_sides,formed=boolean,lit=boolean,**dict.fromkeys(plant_faces,boolean))

    def flooded_fittings(name, facing, formed, **neighbors):
        r=reed_sides.index(facing)*90
        return [rotation(name,y=r)] + ([rotation("terrace_water_neck",y=r)] if not formed or not neighbors[facing] else [])
    for head in ("terrace_headgate","terrace_inlet"):
        compare(head,lambda **s:flooded_fittings(head,**s),formed=boolean,facing=reed_sides,**dict.fromkeys(plant_faces,boolean))
    def planted_bed(growth,formed,**neighbors):
        pieces=[rotation("reed_terrace")]
        pieces.extend(rotation("terrace_soil_edge",y=i*90) for i,side in enumerate(reed_sides) if not formed or not neighbors[side])
        if growth and (not formed or not neighbors["up"]):pieces.append(rotation("reed_stand_"+str(growth)))
        return pieces
    def reel_body(facing,cutting,stock,**unused):
        r=reed_sides.index(facing)*90
        return [rotation(n,y=r) for n in ["cane_reel","cane_reel_work" if cutting else "cane_reel_rest",*["cane_bundle_"+str(i+1) for i in range(stock)]]]
    compare("reed_terrace",planted_bed,formed=boolean,growth=range(5),**dict.fromkeys(plant_faces,boolean))
    compare("cane_reel",reel_body,formed=boolean,facing=reed_sides,cutting=boolean,stock=range(3),**dict.fromkeys(plant_faces,boolean))

    def seed_shoe(facing,formed,planting,**neighbors):
        r=0 if facing=="up" else reed_sides.index(facing)*90
        models=["cane_planter","seed_cam_press" if planting else "seed_cam_rest"]
        if not formed or not neighbors[facing]:models.append("seed_hopper" if facing=="up" else "seed_neck")
        return [rotation(n,y=r) for n in models]
    compare("cane_planter",seed_shoe,formed=boolean,facing=(*reed_sides,"up"),planting=boolean,**dict.fromkeys(plant_faces,boolean))

    def aqueduct_model(facing, water, fall, spill, **sides):
        ds=("north","east","south","west");y=ds.index(facing)*90
        shapes=[rotation("aqueduct_floor"),rotation("aqueduct_outlet",y=y)]
        shapes.extend(rotation("aqueduct_lining",y=i*90) for i,d in enumerate(ds) if not sides[d])
        if fall: shapes.append(rotation("aqueduct_drop",y=y))
        if spill and fall: shapes.append(rotation("aqueduct_spill",y=y))
        if water: shapes.append(rotation("aqueduct_depth_"+str(water)))
        return shapes
    adirs=("north","east","south","west")
    compare("aqueduct",aqueduct_model,facing=adirs,water=range(5),fall=boolean,spill=boolean,**dict.fromkeys(adirs,boolean))
    lf={d:boolean for d in ("north","east","south","west","up","down")}
    compare("lock_weighbridge",lambda formed,load,**k:[rotation("lock_weighbridge"),rotation("lock_scale_"+str(load))],formed=boolean,load=range(5),**lf)
    compare("lock_return_dock",lambda formed,facing,berth,**k:[rotation("lock_return_dock",y=adirs.index(facing)*90)]+([rotation("lock_return_nose",y=adirs.index(facing)*90)] if formed and berth else [])+([rotation("lock_return_latch",y=adirs.index(facing)*90)] if formed and berth==2 else []),formed=boolean,facing=adirs,berth=range(3),**lf)
    compare("canal_lift",lambda formed,**k:[rotation("canal_lift")]+([rotation("canal_lift_join")] if formed and k["up"] else []),formed=boolean,**lf)
    compare("lock_sluice",lambda formed,facing,balance,**k:[rotation("lock_sluice",y=adirs.index(facing)*90)]+([rotation("lock_sluice_flange",y=adirs.index(facing)*90)] if not k[facing] else [])+([rotation("lock_balance_"+str(balance),y=adirs.index(facing)*90)] if formed and balance>0 and not k[facing] else []),formed=boolean,balance=range(4),facing=adirs,**lf)
    compare("lock_guide",lambda formed,facing,**k:[rotation("lock_guide",y=adirs.index(facing)*90)]+([rotation("lock_guide_sleeves",y=adirs.index(facing)*90)] if formed and k["up"] else []),formed=boolean,facing=adirs,**lf)
    compare("lock_landing",lambda formed,facing,berth,**k:[rotation("lock_landing",y=adirs.index(facing)*90)]+([rotation("lock_landing_nose",y=adirs.index(facing)*90)] if formed and berth else [])+([rotation("lock_landing_receipt",y=adirs.index(facing)*90)] if formed and berth==2 else []),formed=boolean,facing=adirs,berth=range(3),**lf)
    compare("aqueduct_pier",lambda:[rotation("aqueduct_pier")])
    compare("aqueduct_weir",lambda facing:[rotation("aqueduct_weir",y=adirs.index(facing)*90)],facing=adirs)
    def dam_shell(name, formed, facing="north", opening=0, draw=False, **neighbors):
        if not formed:
            model = name + "_loose" + ("_" + str(opening) if name == "reservoir_gate" else "")
            if name == "dam_intake" and draw: model = "dam_intake_screen_loose"
            return [rotation(model, *bus_ports[facing])] if name in ("reservoir_gate","dam_intake") else [rotation(model)]
        parts = []
        for d in plant_faces:
            if neighbors[d]: continue
            m = "dam_wall_" + ("walking" if d == "up" else "foot" if d == "down" else "exposed")
            if name == "reservoir_gate" and d == facing: m = "reservoir_gate_stroke_" + str(opening)
            if name == "reservoir_gate" and d == {"north":"south","south":"north","east":"west","west":"east"}[facing]: m = "reservoir_gate_rack"
            if name == "dam_intake" and d == facing: m = "dam_intake_screen" if draw else "dam_intake_union"
            if name == "dam_crest" and d == "up": m = "dam_crest_weir"
            if name == "dam_crest" and d not in ("down","up") and not neighbors["up"]: m = "dam_crest_lip"
            parts.append(rotation(m,*bus_ports[d]))
        return parts
    for n, state in [("dam_wall",{}),("dam_crest",{}),("reservoir_gate",{"facing":DIRECTIONS,"opening":range(4)}),("dam_intake",{"facing":plant_faces,"draw":boolean})]:
        compare(n,lambda **spec:dam_shell(n,**spec),formed=boolean,**dict.fromkeys(plant_faces,boolean),**state)
    def well_fittings(name, formed, facing="north", **linked):
        if name == "well_screen":
            return [rotation("well_screen_body"), *(rotation("well_screen_" +
                        ("neck" if formed and linked[d] else "perforation"), *bus_ports[d]) for d in plant_faces)]
        if name == "well_recharge":
            return [rotation("well_recharge_" + form, *bus_ports[facing]) for form in
                ("tray", "blind" if formed and linked["up"] else "screen",
                 "seat" if formed and linked[facing] else "mouth")]
        back={"north":"south", "south":"north", "west":"east", "east":"west"}[facing]
        return [rotation("well_head_pump", *bus_ports[facing]),
                rotation("well_head_" + ("seat" if formed and linked[facing] else "spout"), *bus_ports[facing]),
                rotation("well_head_" + ("seat" if formed and linked[back] else "drive"), *bus_ports[back])]
    for n, options in (("well_head", {"facing": DIRECTIONS}), ("well_screen", {}),
                       ("well_recharge", {"facing": DIRECTIONS})):
        if not (ASSETS / "blockstates" / (n + ".json")).exists():
            continue
        compare(n, lambda **spec: well_fittings(n, **spec), formed=boolean, **dict.fromkeys(plant_faces, boolean), **options)

    def glassworks_shell(name, formed, facing="north", outlet=False, melt=0, lit=False, **neighbors):
        if not formed:
            if name == "glassworks_mouth":
                return [rotation(name + ("_open_out" if outlet else "_open_in"), *bus_ports[facing])]
            return [rotation(name + "_open")]
        result = plant_shell(True, **neighbors)
        for d in plant_faces:
            if neighbors[d]:
                continue
            old = "plant_panel_roof" if d == "up" else "plant_panel_floor" if d == "down" else "plant_panel"
            new = old
            if name == "glassworks_core" and d not in ("down", "up"):
                new = name + "_face"
            if name == "glassworks_bath" and d != "down":
                new = name + ("_deck" if d == "up" else "_face")
                if melt:
                    result.append(rotation(name + ("_liquid_" if d == "up" else "_gauge_") + str(melt), *bus_ports[d]))
            if name == "glassworks_electrode" and d != "down":
                new = name + "_face"
                if lit:
                    result.append(rotation(name + "_hot", *bus_ports[d]))
            if name == "glassworks_mouth" and d == facing:
                new = name + ("_out" if outlet else "_in")
            if new != old:
                result.remove(rotation(old, *bus_ports[d]))
                result.append(rotation(new, *bus_ports[d]))
        return result

    for n, state in [("glassworks_core", {}), ("glassworks_bath", {"melt": range(5)}),
                     ("glassworks_electrode", {"lit": boolean}),
                     ("glassworks_mouth", {"facing": plant_faces, "outlet": boolean})]:
        compare(n, lambda **s: glassworks_shell(n, **s), formed=boolean, **dict.fromkeys(plant_faces, boolean), **state)

    def etching_mesh(name, formed, facing="north", filled=0, stroke=0, **neighbors):
        horizontal = ("north", "east", "south", "west")
        if name == "etching_hall":
            if not formed:
                return [rotation("etching_hall_open")]
            return [rotation("etching_hall_joined"), *(rotation("etching_hall_grille", *bus_ports[d])
                for d in horizontal if not neighbors[d])]
        if name == "etching_bath":
            if not formed:
                return [rotation("etching_bath_open")]
            result = [rotation("etching_bath_floor"), *(rotation("etching_bath_neck" if neighbors[d]
                     else "etching_bath_flank", *bus_ports[d]) for d in horizontal)]
            if filled:
                result.append(rotation("etching_bath_water_" + str(filled)))
            return result
        if name == "etching_platen":
            return [rotation("etching_platen_open"),*(rotation("etching_platen_link", *bus_ports[d])
                    for d in horizontal if formed and neighbors[d])]
        result = [rotation(name + "_open", *bus_ports[facing])]
        if formed and neighbors[facing]:
            result.append(rotation(name + "_cap", *bus_ports[facing]))
        if formed and not neighbors[facing] and stroke:
            result.append(rotation(name + "_charge_" + str(stroke), *bus_ports[facing]))
        return result

    for name, extra in (("etching_hall", {}), ("etching_bath", {"filled": range(5)}),
                        ("etching_stock", {"facing": plant_faces}), ("etching_crystal", {"facing": plant_faces}),
                        ("etching_grains", {"facing": plant_faces}), ("etching_rinse", {"facing": plant_faces}),
                        ("etching_electrode", {"facing": plant_faces, "stroke": range(5)}), ("etching_platen", {}),
                        ("etching_laminator", {"facing":plant_faces,"stroke":range(5)}),
                        ("etching_board_gate", {"facing":plant_faces})):
        compare(name, lambda **state: etching_mesh(name, **state),
                formed=boolean, **dict.fromkeys(plant_faces, boolean), **extra)

    def furnace_jacket(formed, **joined):
        if not formed:
            return [rotation("foundry_tuyere_open")]
        # The hose face replaces the solid skin. Joining two modules hides the
        # inner flange and all redundant sides; no central cube is ever added.
        result = plant_shell(True, **joined)
        for face in plant_faces:
            if joined[face]:
                continue
            trim = "plant_panel_roof" if face == "up" else "plant_panel_floor" if face == "down" else "plant_panel"
            result.remove(rotation(trim, *bus_ports[face]))
            result.append(rotation("foundry_tuyere_face", *bus_ports[face]))
        return result
    compare("foundry_tuyere", furnace_jacket, formed=boolean, **dict.fromkeys(plant_faces, boolean))

    def pressure_shell(name, formed, facing="north", pressurized=False, enabled=True, **neighbors):
        port=name in ("steam_receiver","steam_header")
        if not formed:
            return [rotation(name,*bus_ports[facing])] if port else [rotation(name)]
        base=plant_shell(True, **neighbors)
        if name=="steam_vessel":
            base.append(rotation("steam_vessel_inside"))
        for face in plant_faces:
            if neighbors[face]:
                continue
            native="plant_panel_roof" if face=="up" else "plant_panel_floor" if face=="down" else "plant_panel"
            if port and face==facing:
                base.remove(rotation(native,*bus_ports[face]))
                base.append(rotation("plant_socket",*bus_ports[face]))
                base.append(rotation(name+"_lip",*bus_ports[face]))
            if face in ("up","down"):
                continue
            if name in ("steam_vessel","steam_reservoir"):
                base.remove(rotation(native,*bus_ports[face]))
                base.append(rotation("plant_viewport" if name=="steam_vessel" else "plant_service",*bus_ports[face]))
            if name=="steam_vessel" and pressurized:
                base.append(rotation("steam_vessel_gauge",*bus_ports[face]))
        return base

    for part, extra in (("steam_reservoir",{"enabled":boolean}),("steam_vessel",{"pressurized":boolean}),
                        ("steam_receiver",{"facing":plant_faces}),("steam_header",{"facing":plant_faces})):
        compare(part, lambda **n:pressure_shell(part,**n), formed=boolean,
                **dict.fromkeys(plant_faces,boolean), **extra)

    def drying_rack(formed,facing,load,**adj):
        part="kiln_drying_rack"
        turn=bus_ports[facing]
        view=[rotation(part,*turn)]
        if load & 1:view.append(rotation(part+"_fresh",*turn))
        if load & 2:view.append(rotation(part+"_dried",*turn))
        if formed:
            if adj["up"]:view.append(rotation(part+"_stack",*turn))
            if adj["down"]:view.append(rotation(part+"_bottom",*turn))
            view.extend(rotation(part+"_shoe",*bus_ports[d]) for d in DIRECTIONS if d!=facing and adj[d])
        return view
    compare("kiln_drying_rack",drying_rack,formed=boolean,facing=DIRECTIONS,load=range(4),
            **dict.fromkeys(plant_faces,boolean))


    # All actual axial, brush and winding permutations, including the lever
    # and a single moving rotor in the assembled machine (no duplicate static iron).
    for role in ("field_pole","dynamo_brush","dynamo_tail_bearing"):
        compare(role,lambda facing,role=role,**_: [rotation(role,*bus_ports[facing])],formed=boolean,facing=tuple(bus_ports),**dict.fromkeys(plant_faces,boolean))
    compare("field_contactor",lambda axis,powered,**_: [rotation("field_contactor"+("_open" if powered else ""),*bus_ports[{"x":"east","y":"up","z":"north"}[axis]])],axis=("x","y","z"),powered=boolean,formed=boolean,**dict.fromkeys(plant_faces,boolean))
    compare("through_bearing",lambda facing,formed,**_: [rotation("through_bearing",*bus_ports[facing])] + ([] if formed else [rotation("through_bearing_jaws",*bus_ports[facing])]),formed=boolean,facing=tuple(bus_ports),**dict.fromkeys(plant_faces,boolean))
    for rig in ("forge_rope_drum","forge_running_block"):
        compare(rig,lambda facing,rig=rig,**_: [rotation(rig,0,{"north":0,"east":90,"south":180,"west":270}[facing])],formed=boolean,facing=DIRECTIONS,**dict.fromkeys(plant_faces,boolean))
    compare("dynamo_bearing",lambda facing,generating,**_: [rotation("dynamo_bearing",*bus_ports[facing]),rotation("dynamo_bearing_lever_"+str(generating).lower(),*bus_ports[facing])],formed=boolean,generating=boolean,facing=tuple(bus_ports),**dict.fromkeys(plant_faces,boolean))
    for role in ("armature_stack","wound_yoke"):
        compare(role,lambda axis,formed,role=role,**_: [rotation("rotary_seat_empty")] if formed and role=="armature_stack" else [rotation(role,*bus_ports[{"x":"east","y":"up","z":"north"}[axis]])],axis=("x","y","z"),formed=boolean,**dict.fromkeys(plant_faces,boolean))
    compare("armature_cheek",lambda formed,**_: [rotation("rotary_seat_empty" if formed else "armature_cheek")],formed=boolean,**dict.fromkeys(plant_faces,boolean))
    compare("return_yoke",lambda formed,**adj:[rotation("return_yoke")]+[rotation("return_yoke_link",*bus_ports[d]) for d in bus_ports if formed and adj[d]],formed=boolean,**dict.fromkeys(plant_faces,boolean))

    compare("hearth_charger",lambda facing,**_: [rotation("hearth_charger",*bus_ports[facing])],formed=boolean,**dict.fromkeys(plant_faces,boolean),facing=DIRECTIONS)
    def reheat_hood(formed,**adj):
        shown=[rotation("soak_arch")]
        for i,d in enumerate(DIRECTIONS):
            if not formed or not adj[d]: shown.append(rotation("soak_arch_edge",*bus_ports[d]))
            if not formed or (not adj[d] and not adj[DIRECTIONS[(i-1)%4]]): shown.append(rotation("soak_arch_leg",*bus_ports[d]))
        return shown
    compare("soak_arch",reheat_hood,formed=boolean,**dict.fromkeys(plant_faces,boolean))
    def walking_reheat_bed(formed,**adj):
        return [rotation("walking_hearth")]+[
            rotation("walking_hearth_link" if formed and adj[d] else "walking_hearth_edge",*bus_ports[d])
            for d in DIRECTIONS]
    compare("walking_hearth",walking_reheat_bed,formed=boolean,**dict.fromkeys(plant_faces,boolean))
    for role,boot in (("hearth_firebox","hearth_firebox_duct"),("hearth_exit","hearth_exit_ramp")):
        def reheat_terminal(formed,facing,role=role,boot=boot,**adj):
            back=DIRECTIONS[(DIRECTIONS.index(facing)+2)%4]
            out=[rotation(role,*bus_ports[facing])]
            if not formed or adj[back]:out.append(rotation(boot,*bus_ports[facing]))
            gauge=adj.get("caliber",0)
            if role=="hearth_exit" and gauge:out.append(rotation("hearth_gauge_"+("narrow" if gauge==1 else "wide"),*bus_ports[facing]))
            return out
        compare(role,reheat_terminal,formed=boolean,facing=DIRECTIONS,**dict.fromkeys(plant_faces,boolean),**({"caliber":range(3)} if role=="hearth_exit" else {}))

    def forge_lift_shell(formed,**adj):
        model="hearth_lift"
        out=[rotation(model),rotation(model+("_up" if formed and adj["up"] else "_top")),
             rotation(model+("_down" if formed and adj["down"] else "_bottom"))]
        if formed:
            out.extend(rotation(model+"_bracket",*bus_ports[d]) for d in DIRECTIONS if adj[d])
        return out
    compare("hearth_lift",forge_lift_shell,formed=boolean,**dict.fromkeys(plant_faces,boolean))

    def mud_bed(formed,stage,rinsed,**adj):
        view=[rotation("settling_bed")]
        for d in DIRECTIONS:
            m="settling_bed_pass" if formed and adj[d] else "settling_bed_wall"
            view.append(rotation(m,*bus_ports[d]))
        if formed and adj["down"]:view.append(rotation("settling_bed_filter"))
        if stage:view.append(rotation("settling_bed_"+("wet","silt","cake")[stage-1]))
        return view
    def clay_wire_tool(formed,facing,**adj):
        turn=bus_ports[facing]
        return [rotation("clay_cutter",*turn)]+([rotation("clay_cutter_foot",*turn)] if formed and adj[facing] else [])
    compare("settling_bed",mud_bed,formed=boolean,stage=range(4),rinsed=boolean,**dict.fromkeys(plant_faces,boolean))
    compare("clay_cutter",clay_wire_tool,formed=boolean,facing=DIRECTIONS,**dict.fromkeys(plant_faces,boolean))

    def lunar_spring_mirror(formed, active, **adj):
        if not formed:
            return [rotation("spring_lens_loose")]
        result=[]
        if not adj["up"]: result.append(rotation("spring_lens_cap"))
        if not adj["down"]:
            result.append(rotation("spring_lens_mirror"))
            if active: result.append(rotation("spring_lens_glint"))
        for i,side in enumerate(("north","east","south","west")):
            if not adj[side]:result.append(rotation("spring_lens_cheek",0,90*i))
        return result
    compare("spring_lens",lunar_spring_mirror,formed=boolean,active=boolean,**dict.fromkeys(plant_faces,boolean))
    def lunar_spring_bowl(formed, active, facing, **adj):
        sides=("north","east","south","west")
        if not formed:return [rotation("spring_bowl_loose",0,90*sides.index(facing))]
        result=[]
        if not adj["down"]:result.append(rotation("spring_bowl_base"))
        if not adj["up"]:result.append(rotation("spring_bowl_pan"))
        for i,d in enumerate(sides):
            if not adj[d]:result.append(rotation("spring_bowl_lip" if d==facing else "spring_bowl_wall",0,i*90))
        if active and not adj["up"] and not adj[facing]:result.append(rotation("spring_bowl_water",0,90*sides.index(facing)))
        return result
    compare("spring_bowl",lunar_spring_bowl,formed=boolean,active=boolean,facing=("north","east","south","west"),**dict.fromkeys(plant_faces,boolean))

    def lunar_temper_shell(formed, facing="north", heat=0, **neighbors):
        if not formed:
            return [rotation("lunar_temper_open",*bus_ports[facing])]
        opposite={"north":"south","south":"north","east":"west","west":"east","up":"down","down":"up"}[facing]
        shell=plant_shell(True,**neighbors)
        for face in (facing,opposite):
            if neighbors[face]:
                continue
            old="plant_panel_roof" if face=="up" else "plant_panel_floor" if face=="down" else "plant_panel"
            shell.remove(rotation(old,*bus_ports[face]))
            shell.append(rotation("plant_socket",*bus_ports[face]))
            shell.append(rotation("lunar_temper_produce" if face==facing else "lunar_temper_feed",*bus_ports[face]))
            if heat:
                shell.append(rotation("lunar_temper_heat_"+str(heat),*bus_ports[face]))
        return shell
    compare("lunar_temper",lunar_temper_shell,formed=boolean,heat=range(5),facing=plant_faces,**dict.fromkeys(plant_faces,boolean))

    def engraving_bed(formed, active, facing, **neighbors):
        models=[rotation("resonant_engraver"),rotation("resonant_engraver_work" if active else "resonant_engraver_rest")]
        if not formed or not neighbors[facing]:
            models.append(rotation("resonant_engraver_port", *bus_ports[facing]))
        return models
    def engraving_pole(formed, active, facing, **neighbors):
        opposite={"north":"south","south":"north","east":"west","west":"east","up":"down","down":"up"}[facing]
        models=[rotation("resonant_emitter", *bus_ports[facing])]
        if active:models.append(rotation("resonant_emitter_work",*bus_ports[facing]))
        if formed and neighbors[opposite]:models.append(rotation("resonant_emitter_coupler",*bus_ports[opposite]))
        return models
    compare("resonant_engraver", engraving_bed, formed=boolean, active=boolean, facing=plant_faces, **dict.fromkeys(plant_faces,boolean))
    compare("resonant_emitter", engraving_pole, formed=boolean, active=boolean, facing=plant_faces, **dict.fromkeys(plant_faces,boolean))

    def folding_prism(formed, active, facing, input, **neighbors):
        expected=[rotation("resonant_relay")]
        sockets=(("outlet", "out_live", facing),)
        if input != facing:
            sockets += (("inlet", "in_live", input),)
        for ring, glow, side in sockets:
            expected.append(rotation("resonant_relay_"+ring,*bus_ports[side]))
            if formed and neighbors[side]:
                expected.append(rotation("resonant_relay_join",*bus_ports[side]))
            if formed and active:
                expected.append(rotation("resonant_relay_"+glow,*bus_ports[side]))
        return expected
    compare("resonant_relay",folding_prism,formed=boolean,active=boolean,facing=plant_faces,
            input=plant_faces,**dict.fromkeys(plant_faces,boolean))

    def etched_transfer(formed,loaded,input,facing,**adj):
        role="etching_transfer"
        view=[rotation(role)]
        if loaded and not formed:view.append(rotation(role+"_crystal"))
        choices=(("outlet",facing),) if input==facing else (("inlet",input),("outlet",facing))
        for end,d in choices:
            view.append(rotation(role+"_"+end,*bus_ports[d]))
            if formed and adj[d]:view.append(rotation(role+"_joint",*bus_ports[d]))
        return view
    compare("etching_transfer",etched_transfer,formed=boolean,loaded=boolean,input=plant_faces,facing=plant_faces,
            **dict.fromkeys(plant_faces,boolean))

    etch_fork_opposites={"down":"up", "up":"down", "north":"south", "south":"north", "west":"east", "east":"west"}
    def etched_fork(formed,loaded,diverted,fork,**adj):
        main,branch=fork.split("_",1)
        inner=etch_fork_opposites[main]
        view=[rotation("etching_transfer"),rotation("etching_diverter")]
        if loaded and not formed:view.append(rotation("etching_transfer_crystal"))
        for key,d in (("etching_transfer_outlet",main),("etching_diverter_branch",branch),("etching_transfer_inlet",inner)):
            view.append(rotation(key,*bus_ports[d]))
            if formed and adj[d]:view.append(rotation("etching_transfer_joint",*bus_ports[d]))
        view.append(rotation("etching_diverter_finger",*bus_ports[branch if diverted else main]))
        return view
    etch_forks=tuple(f"{a}_{b}" for a in plant_faces for b in plant_faces if b not in (a,etch_fork_opposites[a]))
    compare("etching_diverter",etched_fork,formed=boolean,loaded=boolean,diverted=boolean,fork=etch_forks,
            **dict.fromkeys(plant_faces,boolean))

    def lunar_grid_shell(formed, facing="north", lit=False, **neighbors):
        if not formed:
            return [rotation("lunar_grid_tap_open", *bus_ports[facing])]
        shell = plant_shell(True, **neighbors)
        if not neighbors[facing]:
            old = "plant_panel_roof" if facing == "up" else "plant_panel_floor" if facing == "down" else "plant_panel"
            shell.remove(rotation(old, *bus_ports[facing]))
            shell.append(rotation("lunar_grid_tap_face", *bus_ports[facing]))
            if lit:
                shell.append(rotation("lunar_grid_tap_on", *bus_ports[facing]))
        return shell
    compare("lunar_grid_tap", lunar_grid_shell, formed=boolean, lit=boolean, facing=plant_faces, **dict.fromkeys(plant_faces, boolean))

    def lunar_heat_shell(formed, facing="north", lit=False, **neighbors):
        if not formed:
            return [rotation("lunar_heat_receiver_bed", *bus_ports[facing])]
        s = plant_shell(True, **neighbors)
        if not neighbors[facing]:
            old = "plant_panel_roof" if facing == "up" else "plant_panel_floor" if facing == "down" else "plant_panel"
            s.remove(rotation(old, *bus_ports[facing]))
            s.append(rotation("lunar_heat_receiver_face", *bus_ports[facing]))
            if lit:
                s.append(rotation("lunar_heat_receiver_active", *bus_ports[facing]))
        return s
    compare("lunar_heat_receiver", lunar_heat_shell, formed=boolean, lit=boolean, facing=plant_faces, **dict.fromkeys(plant_faces, boolean))

    def lunarium_shell(name, formed, facing="north", active=False, band=0, **neighbors):
        port=name in ("lunar_feed","lunar_discharge")
        if not formed:
            return [rotation(name,*bus_ports[facing])] if port else [rotation("lunar_bank_open" if name=="lunar_bank" else name)]
        base=plant_shell(True, **neighbors)
        if name=="lunar_aperture":
            # The optical leaves sweep above a shallow saddle, not inside
            # a full-height structural wall.
            tall_edges=("plant_edge_up_", "plant_joint_up_", "plant_edge_north_", "plant_edge_south_")
            base=[part for part in base if not part[0].removeprefix("veilmatics:block/").startswith(tall_edges)]
        for face in plant_faces:
            if neighbors[face]:
                continue
            native="plant_panel_roof" if face=="up" else "plant_panel_floor" if face=="down" else "plant_panel"
            if port and face==facing:
                base.remove(rotation(native,*bus_ports[face]))
                base.append(rotation("plant_socket",*bus_ports[face]))
                base.append(rotation(name+"_lip",*bus_ports[face]))
            if name=="lunar_aperture" and face not in ("up","down"):
                base.remove(rotation(native,*bus_ports[face]))
                base.append(rotation("lunar_aperture_saddle",*bus_ports[face]))
            if name=="lunar_aperture" and face=="up":
                base.remove(rotation(native,*bus_ports[face]))
                base.append(rotation("lunar_aperture_deck"))
                if active:
                    base.append(rotation("lunar_aperture_charged"))
            if name in ("lunarium","lunar_bank") and face not in ("up","down"):
                base.remove(rotation(native,*bus_ports[face]))
                base.append(rotation("plant_service" if name=="lunarium" else "lunar_bank_face",*bus_ports[face]))
                if name=="lunar_bank" and band:
                    base.append(rotation("lunar_bank_charge_"+str(band),*bus_ports[face]))
        return base

    for part, extra in (("lunarium",{}),("lunar_bank",{"band":range(5)}),("lunar_aperture",{"active":boolean}),
                        ("lunar_feed",{"facing":plant_faces}),("lunar_discharge",{"facing":plant_faces})):
        compare(part, lambda **n:lunarium_shell(part,**n), formed=boolean,
                **dict.fromkeys(plant_faces,boolean), **extra)

    def brine_shell(name, formed, facing="north", mode=0, liquor=0, seed=0, growth=0, **neighbors):
        if not formed:
            return [rotation(name + "_" + str(mode) + "_open", *bus_ports[facing])] if name=="brine_header" else [rotation(name+"_open")]
        result=plant_shell(True, **neighbors)
        for d in plant_faces:
            if neighbors[d]: continue
            old = "plant_panel_roof" if d=="up" else "plant_panel_floor" if d=="down" else "plant_panel"
            new=old
            if name=="brine_works" and d not in ("up","down"): new=name+"_face"
            if name=="brine_vat" and d!="down":
                new=name+("_top" if d=="up" else "_face")
                if liquor: result.append(rotation(name+("_top_" if d=="up" else "_side_")+str(liquor), *bus_ports[d]))
            if name=="growth_rack" and d!="down":
                new=name+"_face"
                if growth: result.append(rotation(name+"_crop_"+str(growth), *bus_ports[d]))
            if name=="brine_header" and d==facing: new=name+"_"+str(mode)
            if old!=new:
                result.remove(rotation(old,*bus_ports[d])); result.append(rotation(new,*bus_ports[d]))
        return result
    for n, state in [("brine_works",{}),("brine_vat",{"liquor":range(5)}),("growth_rack",{"seed":range(3),"growth":range(5)}),("brine_header",{"facing":plant_faces,"mode":range(4)})]:
        compare(n,lambda **s: brine_shell(n,**s),formed=boolean,**dict.fromkeys(plant_faces,boolean),**state)

    def shore_intake_model(formed,facing,**neighbors):
        if not formed:return [rotation("shore_intake",*bus_ports[facing])]
        shell=plant_shell(True,**neighbors)
        for side in plant_faces:
            if neighbors[side]:continue
            old="plant_panel_roof" if side=="up" else "plant_panel_floor" if side=="down" else "plant_panel"
            skin="shore_intake_grille" if side==facing else "shore_intake_cover" if side=="up" else old
            if old!=skin:shell.remove(rotation(old,*bus_ports[side]));shell.append(rotation(skin,*bus_ports[side]))
        return shell
    compare("shore_intake",shore_intake_model,formed=boolean,facing=plant_faces,**dict.fromkeys(plant_faces,boolean))
    def polish_shell(name,formed,facing="north",**neighbors):
        if not formed:return [rotation(name,*bus_ports[facing])]
        shell=plant_shell(True,**neighbors)
        for side in plant_faces:
            if neighbors[side]:continue
            old="plant_panel_roof" if side=="up" else "plant_panel_floor" if side=="down" else "plant_panel"
            skin=name+"_top" if side=="up" else name+"_face" if name=="ion_column" and side!="down" else old
            if name!="ion_column" and side==facing:skin=name+"_front"
            if old!=skin:shell.remove(rotation(old,*bus_ports[side]));shell.append(rotation(skin,*bus_ports[side]))
        return shell
    for n,extra in (("ion_column",{}),("carbon_filter",{"facing":plant_faces}),("rinse_head",{"facing":plant_faces})):
        compare(n,lambda **s:polish_shell(n,**s),formed=boolean,**dict.fromkeys(plant_faces,boolean),**extra)

    def dew_shell(name, formed, wet=False, **neighbors):
        if not formed: return [rotation(name)]
        base=plant_shell(True,**neighbors)
        for d in plant_faces:
            if neighbors[d]: continue
            if d not in ("up","down"):
                base.remove(rotation("plant_panel",*bus_ports[d]))
                base.append(rotation(name+"_face",*bus_ports[d]))
                if wet: base.append(rotation("dew_coil_beads",*bus_ports[d]))
            if d=="up":
                base.remove(rotation("plant_panel_roof",*bus_ports[d]))
                base.append(rotation(name+"_crown",*bus_ports[d]))
        return base
    for n,extra in (("dew_chiller",{}),("dew_coil",{"wet":boolean})):
        compare(n,lambda **s:dew_shell(n,**s),formed=boolean,**dict.fromkeys(plant_faces,boolean),**extra)

    def vessel_shell(name, formed, facing="north", outlet=False, wet_band=0, stroke=0, **neighbors):
        if not formed:
            return [rotation(name)]
        base=plant_shell(True, **neighbors)
        for d in plant_faces:
            if neighbors[d]:
                continue
            orig="plant_panel_roof" if d=="up" else "plant_panel_floor" if d=="down" else "plant_panel"
            opt=orig
            if name=="waterworks_core" and d not in ("up","down"):
                opt="plant_service"
            if name=="vessel_glass" and d not in ("up","down"):
                opt="plant_viewport"
                base.append(rotation("vessel_level_"+str(wet_band), *bus_ports[d]))
            if name=="vessel_port" and facing==d:
                opt="plant_socket"
                base.append(rotation("vessel_port_exhaust" if outlet else "vessel_port_feed", *bus_ports[d]))
            if name=="vessel_impeller" and d=="up":
                opt="plant_vent"
                base.extend(rotation(k,*bus_ports[d]) for k in ("vessel_pump_face","vessel_shaft_"+str(stroke)))
            if opt!=orig:
                base.remove(rotation(orig,*bus_ports[d]))
                base.append(rotation(opt,*bus_ports[d]))
        return base
    for n,extra in [("waterworks_core",{}),("vessel_chamber",{}),("vessel_glass",{"wet_band":range(5)}),
                    ("vessel_impeller",{"stroke":range(4)}),("vessel_port",{"facing":plant_faces,"outlet":boolean})]:
        compare(n, lambda **state:vessel_shell(n,**state), formed=boolean, **dict.fromkeys(plant_faces,boolean), **extra)
    compare("machining_port",lambda **v:plant_shell(port=True,**v),formed=boolean,**dict.fromkeys(plant_faces,boolean))
    def signed_dock(formed, facing, loaded, **neighbors):
        y = 90 * DIRECTIONS.index(facing)
        prefix = "portal_landing_"
        result = [rotation(prefix + "frame", y=y), rotation(prefix + ("loaded" if loaded else "empty"), y=y)]
        if formed:
            result += [rotation(prefix + "link", y=90 * DIRECTIONS.index(d))
                       for d in DIRECTIONS if neighbors[d]]
            if neighbors["up"]:
                result.append(rotation(prefix + "back_tie", y=y))
            if neighbors["down"]:
                result.append(rotation(prefix + "foot"))
        return result

    compare("portal_landing", signed_dock, formed=boolean, facing=DIRECTIONS, loaded=boolean,
            **dict.fromkeys(plant_faces,boolean))
    horizontal("blast_foundry", lambda ore, gentle: [
        "blast_foundry", *(["blast_mark_iron"] if ore == 1 else ["blast_mark_copper"] if ore == 2 else []),
        *(["blast_bypass"] if gentle else [])
    ], ore=range(3), gentle=boolean)
    horizontal("charcoal_kiln", lambda sealed, recovery_only, heat: [
        "charcoal_kiln", "kiln_seal" if sealed else "kiln_door",
        "kiln_recovery" if recovery_only else "kiln_coal",
        *([f"kiln_heat_{heat}"] if heat else [])
    ], sealed=boolean, recovery_only=boolean, heat=range(8))
    compare("kiln_chamber", lambda facing: [
        rotation("kiln_chamber", y=90 * DIRECTIONS.index(facing)) if facing in DIRECTIONS
        else rotation("kiln_chamber", x=270 if facing == "up" else 90)
    ], facing=(*DIRECTIONS, "up", "down"))
    horizontal("induction_coil", lambda hood, heel: [
        "induction_coil", "induction_coil_hood" if hood else "induction_coil_neck",
        "induction_coil_heel" if heel else "induction_coil_lock"
    ], hood=boolean, heel=boolean)
    horizontal("blast_stove", lambda hood, heel: [
        "blast_stove", "blast_stove_hood" if hood else "blast_stove_neck",
        "blast_stove_heel" if heel else "blast_stove_lock"
    ], hood=boolean, heel=boolean)
    compare("blast_section", lambda course, crown, lit: [
        rotation(f"blast_section_{course}" + ("_hot" if lit else "")),
        rotation(f"blast_section_{course}" + ("_top" if crown else "_join"))
    ], course=range(1, 4), crown=boolean, lit=boolean)
    horizontal("steam_engine", lambda: ["steam_engine"])
    horizontal("steam_drum", lambda policy: ["steam_drum"], policy=range(3))
    horizontal("stacker", lambda: ["stacker"])
    horizontal("bander", lambda: ["bander"])
    horizontal("blueprint_bench", lambda: ["blueprint_bench"])
    horizontal("industrial_analyzer", lambda: ["industrial_analyzer"])
    compare("canopy_optic", lambda attached: [rotation("canopy_optic_root" if attached else "canopy_optic")], attached=boolean)
    compare("phase_lens", lambda: [rotation("phase_lens")])
    compare("cell_rack", lambda: [rotation("cell_rack")])
    compare("cell_dock", lambda export_full: [rotation("cell_dock" if export_full else "cell_dock_return")], export_full=boolean)
    compare("sample_carousel", lambda: [rotation("sample_carousel")])
    horizontal("picking_bench", lambda: ["picking_bench"])
    horizontal("pallet_rack", lambda bays: [
        "pallet_rack", *[f"pallet_rack_tier_{i}" for i in range(1, bays + 1)]
    ], bays=range(4))
    horizontal("tally_counter", lambda powered: ["tally_counter"], powered=boolean)
    compare("call_board", lambda north, east, south, west, damped: [
        rotation("call_board"),
        *(rotation(f"call_{stage}", y=90 * i) for i, stage in enumerate((north, east, south, west))),
        *([rotation("call_mute")] if damped else []),
    ], north=range(4), east=range(4), south=range(4), west=range(4), damped=boolean)
    compare("tape_splicer", lambda spools: [
        rotation("tape_splicer"),
        *([rotation("splicer_a")] if spools & 1 else []),
        *([rotation("splicer_b")] if spools & 2 else []),
    ], spools=range(4))
    horizontal("route_flag", lambda arms, watch: [
        "route_flag",
        *(["route_left"] if arms & 1 else []),
        *(["route_right"] if arms & 2 else []),
    ], arms=range(4), watch=("quiet", "fault", "stock", "fluid", "power", "output", "work", "pickup"))
    horizontal("deviation_relay", lambda flag: [
        "deviation_relay",
        *(["deviation_open"] if flag == 1 else []),
        *(["deviation_trip"] if flag == 2 else []),
    ], flag=range(3))
    horizontal("witness_relay", lambda flag: [
        "witness_relay",
        *(["witness_open"] if flag == 1 else []),
        *(["witness_trip"] if flag == 2 else []),
    ], flag=range(3))
    horizontal("ratio_balance", lambda brakes, pulse: [
        "ratio_balance",
        *(["balance_cyan"] if brakes & 1 else []),
        *(["balance_brass"] if brakes & 2 else []),
        *(["balance_pulse"] if pulse else []),
    ], brakes=range(4), pulse=boolean)
    compare("tape_deck", lambda mode, green: [
        rotation("tape_deck"), rotation("deck_terminals", y=90 * green), rotation(f"deck_play_{mode}"),
    ], mode=range(3), green=range(4))
    compare("chart_recorder", lambda mode: [rotation("chart_recorder"), rotation(f"chart_face_{mode}")], mode=range(4))
    horizontal("gap_watch", lambda phase: ["gap_watch", f"gap_lamp_{phase}"], phase=range(7))
    horizontal("cam_drum", lambda jade, brass: [
        "cam_drum",
        *(["cam_drum_jade"] if jade else []),
        *(["cam_drum_brass"] if brass else []),
    ], jade=boolean, brass=boolean)
    horizontal("stock_sensor", lambda powered, smart, threshold: [
        "stock_sensor" + ("_smart" if smart else "") + ("_on" if powered else ""),
        *(f"stock_sensor_stop_{stop}" for stop in ((16, 64) if threshold == "buffer" else (threshold,))),
    ], powered=boolean, smart=boolean, threshold=(1, 16, 32, 64, "buffer"))
    sensor = load(ASSETS / "items/stock_sensor.json")["model"]
    require(sensor["type"] == "minecraft:composite" and
            [part["model"] for part in sensor["models"]] == [
                "veilmatics:block/stock_sensor", "veilmatics:block/stock_sensor_stop_16"
            ], "The carried stock sensor must show the default trip at 16")

    # Every concrete sample uses the same locked graphic, independently of top-up.
    feeder_filters = (
        "any", "raw_iron", "raw_copper", "copper_ingot", "iron_nugget", "copper_nugget", "steel_plate",
        "moon_steel", "amethyst_shard", "etched_crystal", "charcoal", "iron_plate", "bucket", "moon_cell",
        "charged_moon_cell", "iron_ingot", "coal", "moon_drive", "water_bucket", "power_cable", "shaft",
        "raw_iron_block", "raw_copper_block", "cobblestone", "resonant_flux", "arcane_chip", "lava_bucket",
    )
    horizontal("metered_feeder", lambda batch, filter, restock, blocked: [
        "metered_feeder" + (f"_{batch}" if batch != 1 else ""),
        "metered_feeder_plain" if filter == "any" else "metered_feeder_limit" if restock else "metered_feeder_latch",
        *(["metered_feeder_blocked"] if blocked else []),
    ], batch=(1, 4, 8, 9), filter=feeder_filters, restock=boolean, blocked=boolean)
    feeder = load(ASSETS / "items/metered_feeder.json")["model"]
    require(feeder["type"] == "minecraft:composite" and
            [part["model"] for part in feeder["models"]] == [
                "veilmatics:block/metered_feeder", "veilmatics:block/metered_feeder_plain"
            ], "The carried feeder must show an unlocked single-item setting")

    outlet = {("x", "positive"): (0, 90), ("x", "negative"): (0, 270),
              ("y", "positive"): (270, 0), ("y", "negative"): (90, 0),
              ("z", "positive"): (0, 180), ("z", "negative"): (0, 0)}
    switch = {"x": (90, 90), "y": (0, 0), "z": (90, 0)}
    compare("power_disconnect", lambda axis, open, automatic, flow: [
        rotation("power_disconnect" + ("_automatic" if automatic else "") + ("_open" if open else ""), *switch[axis]),
        *([rotation("power_disconnect_outlet", *outlet[axis, flow])] if flow != "both" else []),
    ], axis=switch, open=boolean, automatic=boolean, flow=("both", "positive", "negative"))

    governor = {"x": (0, 90), "y": (90, 0), "z": (0, 0)}
    compare("wire_bridge", lambda axis, over, under: [
        rotation("wire_bridge", *switch[axis]),
        *([rotation(f"bridge_over_{over}", *switch[axis])] if over else []),
        *([rotation(f"bridge_under_{under}", *switch[axis])] if under else [])
    ], axis=switch, over=range(5), under=range(5))
    compare("thermal_breaker", lambda axis, open, rating, heat, retry: [
        rotation("thermal_breaker", *governor[axis]),
        rotation("strip_tripped" if open else "strip_seated", *governor[axis]),
        rotation(f"strip_limit_{rating}", *governor[axis]),
        *(rotation(f"strip_heat_{i}", *governor[axis]) for i in range(1, heat + 1)),
        *([rotation("strip_retry", *governor[axis])] if retry else [])
    ], axis=governor, open=boolean, rating=range(4), heat=range(5), retry=boolean)
    compare("feeder_governor", lambda axis, kw, bypass, load: [
        rotation("feeder_governor", *governor[axis]),
        rotation(f"feeder_governor_stop_{kw}", *governor[axis]),
        *(rotation(f"feeder_governor_vane_{i}", *governor[axis]) for i in range(1, load + 1)),
        *([rotation("feeder_governor_bypass", *governor[axis])] if bypass else []),
    ], axis=governor, kw=range(1, 9), load=range(5), bypass=boolean)
    held = load(ASSETS / "items/feeder_governor.json")["model"]
    require(held.get("type") == "minecraft:composite" and
            sorted(item.get("model") for item in held["models"]) ==
            ["veilmatics:block/feeder_governor", "veilmatics:block/feeder_governor_stop_2"],
            "Held governor must start idle at 2 kW")

    compare("amethyst_collector", lambda intake: [
        rotation("amethyst_collector", x=180 if intake == "up" else 0) if intake in ("up", "down")
        else rotation("amethyst_collector_wall", y=90 * DIRECTIONS.index(intake))
    ], intake=(*DIRECTIONS, "up", "down"))
    branches = {"north": (0, 0), "east": (0, 90), "south": (0, 180), "west": (0, 270),
                "up": (270, 0), "down": (90, 0)}
    compare("moon_post", lambda facing, receiving: [
        rotation("moon_post_receiving" if receiving else "moon_post", *branches[facing]),
    ], facing=branches, receiving=boolean)

    def fold_direction(fold):
        a, b = fold.split("_")
        if a in ("up", "down"):
            a, b = b, a
        if b in ("up", "down"):
            return [rotation("prism_mirror_rise" if b == "up" else "prism_mirror_fall", *branches[a])]
        port = a if (DIRECTIONS.index(a) + 1) % 4 == DIRECTIONS.index(b) else b
        return [rotation("prism_mirror", *branches[port])]

    axes = (("north", "south"), ("east", "west"), ("up", "down"))
    compare("prism_mirror", fold_direction, fold=[
        f"{a}_{b}" for first in axes for last in axes if first != last for a in first for b in last
    ])
    opposite = {a: b for pair in axes for a, b in (pair, pair[::-1])}

    def turnout(fold, second, indexed, waiting):
        common, wing = fold.split("_")
        active = opposite[wing] if second else wing
        shutter = "selector_ratchet" if indexed else "selector_relay"
        return fold_direction(f"{common}_{active}") + [
            rotation("selector_collar", *branches[common]),
            rotation(shutter + ("_lift" if waiting else ""), *branches[opposite[active]]),
        ]

    compare("prism_selector", turnout, fold=[
        f"{a}_{b}" for first in axes for last in axes if first != last for a in first for b in last
    ], second=boolean, indexed=boolean, waiting=boolean)
    compare("saddle_pipe", lambda axis, **faces: [rotation("saddle_pipe", y=90 if axis == "z" else 0)],
            axis=("x", "z"), **{direction: boolean for direction in DIRECTIONS})
    compare("steam_duct", lambda closed, **faces: [
        rotation("steam_gate" if closed else "steam_duct"),
        *(rotation("steam_duct_arm" if faces[side] else "steam_duct_stop", *angles)
          for side, angles in branches.items())
    ], closed=boolean, **{side: boolean for side in branches})
    compare("penstock", lambda shut, powered, **faces: [
        rotation("penstock"),
        *(rotation("penstock_port", *branches[side]) for side in DIRECTIONS if faces[side]),
        *(rotation("penstock_cap", *branches[side]) for side in ("up", "down") if not faces[side]),
        *([rotation("penstock_brake")] if shut or powered else [])
    ], shut=boolean, powered=boolean, **{side: boolean for side in branches})
    compare("fluid_pipe", lambda joint, span, sleeper, **faces: ([
        rotation("fluid_pipe_span", *(branches["north" if faces["north"] else "east" if faces["east"] else "down"]))
    ] if span else [
        rotation("fluid_pipe"),
        *(rotation("fluid_pipe_arm" if faces[side] else "fluid_pipe_stop", *angles)
          for side, angles in branches.items())
    ]) + ([rotation("rail_sleeper")] if sleeper else []), sleeper=boolean, span=boolean,
            joint=("auto", "sealed", "along_x", "along_y", "along_z", *(f"skip_{side}" for side in branches)),
            **{side: boolean for side in branches})
    compare("surge_tank", lambda: [rotation("surge_tank")])
    compare("cistern", lambda: [rotation("cistern")])
    compare("riser_glass", lambda: [rotation("riser_glass")])
    caps = {"pause": "cover", "shut": "cover", "rain": "whorl", "frost": "ice", "full": "stop"}
    compare("rain_crown", lambda phase, flow: [
        rotation("rain_crown"),
        *([rotation(f"rain_{caps[phase]}")] if phase in caps else []),
    ], phase=("dry", *caps), flow=range(16))
    horizontal("rain_trough", lambda route, joins: [
        "rain_trough", *(["rain_ribbon"] if route else []), *(["rain_splash"] if route == 2 else []),
        *(f"rain_{name}" for bit, name in enumerate(("left", "right", "tail")) if route and joins & 1 << bit),
    ], route=range(3), joins=range(8))
    horizontal("wet_tower", lambda flush, wet: [
        "wet_tower", *(["wet_splash"] if wet else []), *(["wet_boost"] if flush else [])
    ], wet=boolean, flush=boolean)
    compare("fin_bank", lambda facing, draft: [
        rotation("fin_bank", *branches[facing]),
        *(rotation(f"fin_bank_strip_{i}", *branches[facing]) for i in range(1, draft + 1)),
    ], facing=branches, draft=range(3))
    compare("pipe_stand", lambda facing, seat, waterlogged: [
        rotation("pipe_stand", *branches[facing]),
        *([] if seat in ("none", "throat") else [rotation("pipe_stand_" + seat, *branches[facing])]),
    ], facing=branches, seat=("none", "span", "band", "fitting", "cap", "valve", "throat"), waterlogged=boolean)
    # C, A and B may coincide. Always one socket per face, never one per role.
    def selector(common, rest, shift, powered):
        active = shift if powered else rest
        blanked = {rest, shift} - {active, common}
        if active == common:
            blanked.add(common)
        mounted = {rest, shift, common}
        return [
            rotation("shuttle_valve"), rotation("shuttle_driven" if powered else "shuttle_spring"),
            rotation("shuttle_common", *branches[common]),
            rotation("shuttle_a_in" if powered else "shuttle_a_out", *branches[rest]),
            rotation("shuttle_b_out" if powered else "shuttle_b_in", *branches[shift]),
            *(rotation("shuttle_seal", *branches[face]) for face in blanked),
            *(rotation("shuttle_boss" if face in mounted else "shuttle_eye" if face == "up"
                       else "shuttle_blank", *branches[face]) for face in branches),
        ]
    compare("shuttle_valve", selector, common=branches, rest=branches, shift=branches, powered=boolean)
    compare("float_switch", lambda facing, powered: [
        rotation("float_switch", *branches[facing]),
        *([rotation("float_switch_signal", *branches[facing])] if powered else []),
    ], facing=branches, powered=boolean)
    compare("flow_plotter", lambda facing, seat, powered: [
        rotation("flow_plotter", *branches[facing]),
        *([] if seat in ("none", "throat") else [rotation("pipe_stand_" + seat, *branches[facing])]),
        *([rotation("flow_plotter_signal", *branches[facing])] if powered else []),
    ], facing=branches, seat=("none", "span", "band", "fitting", "cap", "valve", "throat"), powered=boolean)
    compare("split_yoke", lambda facing, seat, powered: [
        rotation("split_yoke", *branches[facing]),
        *([] if seat in ("none", "throat") else [rotation("pipe_stand_" + seat, *branches[facing])]),
        *([rotation("split_yoke_signal", *branches[facing])] if powered else []),
    ], facing=branches, seat=("none", "span", "band", "fitting", "cap", "valve", "throat"), powered=boolean)
    compare("cistern_valve", lambda facing, outlet, powered: [
        rotation("cistern_valve" + ("_closed" if powered else "_out" if outlet else ""), *branches[facing])
    ], facing=branches, outlet=boolean, powered=boolean)
    compare("makeup_valve", lambda facing, seat, mark, powered: [
        rotation("makeup_valve", *branches[facing]),
        *([] if seat in ("none", "throat") else [rotation("pipe_stand_" + seat, *branches[facing])]),
        rotation("makeup_valve_" + mark, *branches[facing]),
        *([rotation("makeup_valve_bypass", *branches[facing])] if powered else []),
    ], facing=branches, seat=("none", "span", "band", "fitting", "cap", "valve", "throat"),
       mark=("1", "2", "3"), powered=boolean)
    compare("flow_vane", lambda facing, seat, powered: [
        rotation("flow_vane", *branches[facing]),
        *([] if seat in ("none", "throat") else [rotation("pipe_stand_" + seat, *branches[facing])]),
        *([rotation("flow_vane_signal", *branches[facing])] if powered else []),
    ], facing=branches, seat=("none", "span", "band", "fitting", "cap", "valve", "throat"), powered=boolean)
    def equalizer(facing, seat, balance):
        # The dial's tip is in the local X/Y plane of the mounting face.
        # Check the direction of all six mounts, not only an upright example.
        hands = dict(level="even", limit="hold", paused="hold", shut="lock")
        if facing in DIRECTIONS:
            front = DIRECTIONS.index(facing)
            hands[DIRECTIONS[(front + 1) % 4]] = "right"
            hands[DIRECTIONS[(front - 1) % 4]] = "left"
        else:
            hands.update(east="right", west="left",
                         north="far" if facing == "down" else "near",
                         south="near" if facing == "down" else "far")
        return [
            rotation("equalizing_valve", *branches[facing]),
            *([] if seat in ("none", "throat") else [rotation("pipe_stand_" + seat, *branches[facing])]),
            rotation("equalizer_" + hands.get(balance, "miss"), *branches[facing]),
        ]

    compare("equalizing_valve", equalizer, facing=branches,
            seat=("none", "span", "band", "fitting", "cap", "valve", "throat"),
            balance=("level", "limit", "paused", "shut", "unpaired", "duplicate", *DIRECTIONS))
    compare("dose_meter", lambda facing, seat, powered: [
        rotation("dose_meter", *branches[facing]),
        *([] if seat in ("none", "throat") else [rotation("pipe_stand_" + seat, *branches[facing])]),
        *([rotation("dose_meter_signal", *branches[facing])] if powered else []),
    ], facing=branches, seat=("none", "span", "band", "fitting", "cap", "valve", "throat"), powered=boolean)
    compare("indicator_rod", lambda facing, enabled, **ends: [
        rotation("indicator_rod"), rotation("indicator_in", *branches[facing]),
        *([] if enabled else [rotation("indicator_open")]),
        *(rotation("indicator_out", *branches[side]) for side, joined in ends.items()
          if side != facing and joined),
    ], facing=branches, enabled=boolean, **{side: boolean for side in branches})
    compare("flap_board", lambda facing, back, page: [
        rotation("flap_board", y=branches[back][1]),
        (rotation("flap_bail", y=branches[back][1]) if facing == "up" else
         rotation("flap_base") if facing == "down" else rotation("flap_link", y=branches[facing][1])),
        rotation(f"flap_key_{page}", y=branches[back][1]),
    ], facing=branches, back=DIRECTIONS, page=range(4))
    compare("shift_clock", lambda facing, mark: [
        rotation("shift_clock", y=branches[facing][1]), rotation("shift_mount", *branches[facing]),
        rotation(f"shift_mark_{mark}", y=branches[facing][1]),
    ], facing=branches, mark=range(6))
    compare("die_drum", lambda facing: [
        rotation("die_drum"), rotation("die_throat", *branches[facing])], facing=branches)
    compare("order_rack", lambda facing: [
        rotation("order_rack"), rotation("order_clip", *branches[facing])], facing=branches)
    compare("line_semaphore", lambda facing, flag, watch: [
        rotation("line_semaphore"), rotation("semaphore_socket", *branches[facing]),
        rotation("semaphore_" + flag),
        *([] if watch == "quiet" else [rotation("semaphore_armed")]),
    ], facing=branches,
       flag=("dark", "idle", "run", "billet", "plate", "stop", "short", "dry", "hot_core", "reserve", "drive", "queue", "jam", "tail"),
       watch=("quiet", "fault", "stock", "fluid", "power", "output", "work", "pickup"))
    horizontal("point_stand", lambda left, alarm: [
        "point_" + ("cyan" if left else "amber") + ("_fault" if alarm else "")
    ], left=boolean, alarm=boolean)
    horizontal("freight_gate", lambda: ["freight_gate"])
    horizontal("shuttle_dock", lambda: ["shuttle_dock"])
    horizontal("loading_yoke", lambda: ["loading_yoke"])
    horizontal("dispatch_mast", lambda aspect, span: ["dispatch_mast"], aspect=range(4), span=range(4))
    horizontal("wayside_loader", lambda reserve: ["wayside_loader", f"wayside_stop_{reserve}"], reserve=range(6))
    horizontal("rope_turn", lambda: ["rope_turn"])
    compare("freight_hub", lambda: [rotation("freight_hub")])
    compare("freight_gallery", lambda **ports: [rotation("freight_gallery")] + [
        rotation("freight_gallery_arm" if ports[direction] else "freight_gallery_stop", y=90 * i)
        for i, direction in enumerate(DIRECTIONS)
    ], **{side: boolean for side in DIRECTIONS})
    horizontal("freight_dispatcher", lambda lot: ["freight_dispatcher"], lot=range(4))
    compare("restock_gauge", lambda facing: [rotation("restock_gauge", *branches[facing])], facing=branches)
    horizontal("rope_loader", lambda lot: ["rope_loader"], lot=range(4))
    for name in ("ropeway_station", "rope_mast"):
        horizontal(name, lambda crown: [name if crown else name + "_open"], crown=boolean)
    horizontal("bridge_crane", lambda: ["bridge_crane"])
    compare("crane_indexer", lambda policy, berth, triggered: [
        rotation("crane_indexer"), rotation(f"crane_indexer_policy_{policy}"),
        rotation("crane_indexer_upraised" if triggered else "crane_indexer_latched"),
    ] + ([rotation(f"crane_indexer_pin_{(berth-1) % 3}", y=90 * ((berth-1) // 3))] if berth else []),
            policy=range(3), berth=range(13), triggered=boolean)
    compare("crane_stop", lambda axis, triggered, collect, drop: [
        rotation("crane_stop", y=90 if axis == "x" else 0),
        rotation(("crane_stop_pickup_sent" if triggered else "crane_stop_pickup")
                 if collect else ("crane_stop_receipt" if triggered else "crane_stop_idle"),
                 y=90 if axis == "x" else 0)
    ] + ([] if drop == 2 else [rotation(f"crane_stop_chain_{drop}", y=90 if axis == "x" else 0)]),
            axis=("x", "z"), triggered=boolean, collect=boolean, drop=range(2, 6))
    compare("crane_rail", lambda axis, low_end, high_end, low_seat, high_seat: [
        rotation("crane_rail", y=90 if axis == "x" else 0),
        *([rotation("crane_rail_stop", y=270 if axis == "x" else 0)] if low_end else []),
        *([rotation("crane_rail_stop", y=90 if axis == "x" else 180)] if high_end else []),
        *([rotation("crane_rail_seat", y=90 if axis == "x" else 0)] if low_seat else []),
        *([rotation("crane_rail_seat", y=270 if axis == "x" else 180)] if high_seat else []),
    ], axis=("x", "z"), low_end=boolean, high_end=boolean, low_seat=boolean, high_seat=boolean)
    # One unrotated blockstate; the engine chooses a single finish from
    # the block-position seed. All four share the skirt, underside and item.
    finishes = ("mill_floor", "mill_floor_brush", "mill_floor_frost", "mill_floor_rivet")
    require(load(ASSETS / "blockstates/mill_floor.json") == {
        "variants": {"": [{"model": rotation(face)[0]} for face in finishes]}
    }, "Floor finishes must be four equally weighted alternatives, not layers")
    for face in finishes[1:]:
        require(load(ASSETS / f"models/block/{face}.json") == {
            "parent": rotation("mill_floor")[0], "textures": {"top": rotation(face)[0]}
        }, f"Floor finish {face} should replace only the walking surface")
    require(load(ASSETS / "items/mill_floor.json")["model"]["model"] == rotation("mill_floor")[0],
            "The inventory should show one stable mill floor")
    checked.add("mill_floor")
    count += 1
    compare("azimuth_tile", lambda facing, index: [
        rotation(f"azimuth_tile_{index}", y=DIRECTIONS.index(facing) * 90)
    ], facing=DIRECTIONS, index=range(12))
    compare("bay_panel", lambda facing: [rotation("bay_panel_" + facing)], facing=DIRECTIONS)
    compare("pier_column", lambda foot, capital, waterlogged, **sides: [
        rotation("pier_column"),
        *([rotation("pier_foot")] if foot else []),
        *([rotation("pier_capital")] if capital else []),
        *(rotation("pier_bracket", 0, index * 90) for index, side in enumerate(DIRECTIONS) if sides[side]),
    ], foot=boolean, capital=boolean, waterlogged=boolean, **{side: boolean for side in DIRECTIONS})
    compare("sleeved_pier", lambda foot, capital, waterlogged, **sides: [
        rotation("sleeved_pier"),
        *([rotation("sleeved_foot")] if foot else []),
        *([rotation("sleeved_capital")] if capital else []),
        *(rotation("sleeved_bracket", 0, index * 90) for index, side in enumerate(DIRECTIONS) if sides[side]),
    ], foot=boolean, capital=boolean, waterlogged=boolean, **{side: boolean for side in DIRECTIONS})
    compare("gallery_truss", lambda axis, waterlogged: [rotation("gallery_truss", 0, 90 if axis == "z" else 0)],
            axis=("x", "z"), waterlogged=boolean)
    compare("gallery_steps", lambda facing, waterlogged: [rotation("gallery_steps", 0, DIRECTIONS.index(facing) * 90)],
            facing=DIRECTIONS, waterlogged=boolean)
    compare("service_deck", lambda axis, waterlogged: [rotation("service_deck", 0, 90 if axis == "x" else 0)],
            axis=("z", "x"), waterlogged=boolean)
    compare("guard_rail", lambda waterlogged, **sides: [
        rotation("guard_rail_post"),
        *(rotation("guard_rail_arm", 0, index * 90) for index, side in enumerate(DIRECTIONS) if sides[side]),
    ], waterlogged=boolean, **{side: boolean for side in DIRECTIONS})
    def lamp(facing, lit, follow, edges=None):
        pose = branches[facing]
        if not edges:
            body = "work_lamp" if edges is None else "inset_lamp"
            items = [rotation(body if lit else body + "_closed", *pose)]
        else:
            items = [rotation("strip_bright" if lit else "strip_shaded", *pose)]
            for index in range(4):
                lens = ("join" if lit else "stop") if edges & (1 << index) else "cap"
                items.append(rotation(f"strip_{lens}_{index}", *pose))
        if follow:
            items.append(rotation("lamp_relay" if edges is None else "strip_relay", *pose))
        return items

    def heron(facing, face, aim, gauge):
        yaw = DIRECTIONS.index(facing) * 90
        lamp = ["head", face]
        if aim:
            lamp.append("plumb" if aim == 1 else "outboard")
            if 0 < gauge < 15:
                lamp.append(("cargo", "cargo_2", "cargo_3", "cargo_4")[gauge // 4])
            else:
                lamp.append({0: "clear", 15: "full", 16: "blind"}[gauge])
        return [rotation("heron_" + part, 0, yaw) for part in lamp]

    def roll_casting(part, finish, lifted, drive_left, fitted=True):
        if not fitted:
            return ["roll_stand"]
        # Only the shoulder casting contains the articulated upper cassette.
        # Unchanged center and toe sections share one baked mesh.
        suffix = "fine" if finish and part in (0, 2, 4, 5, 7) else "rough"
        if lifted and part in (4, 7):
            suffix += "_raised"
        if drive_left and part in (2, 3, 4, 5, 6, 7):
            suffix += "_left"
        return [f"rolling_cast/s{part}_{suffix}"]
    horizontal("roll_stand", lambda fitted, **s: roll_casting(0, fitted=fitted, **s),
               fitted=boolean, finish=boolean, lifted=boolean, drive_left=boolean)
    horizontal("roll_stand_casting", roll_casting,
               part=range(1, 12), finish=boolean, lifted=boolean, drive_left=boolean)
    def merger(facing, mode):
        yaw = DIRECTIONS.index(facing) * 90
        dial = "merge_share" if mode == "fair" else "merge_priority"
        offset = {"fair": 0, "rear": 0, "left": 90, "right": 270}[mode]
        return [rotation("merge_body", y=yaw), rotation(dial, y=(yaw + offset) % 360)]

    compare("merge_gate", merger, facing=DIRECTIONS, mode=("fair", "rear", "left", "right"))
    compare("sample_sorter", lambda facing, cam: [
        rotation(name, y=DIRECTIONS.index(facing) * 90) for name in ("spur_yoke", "sample_reader")],
            facing=DIRECTIONS, cam=range(5))
    compare("spur_arm", lambda facing, cam: [
        rotation(name, y=DIRECTIONS.index(facing) * 90) for name in ("spur_yoke", f"spur_cam_{cam}")],
            facing=DIRECTIONS, cam=range(5))
    compare("heron_lamp", heron, facing=DIRECTIONS, face=("floor", "wall", "ceiling"),
            aim=range(3), gauge=range(17))
    compare("work_lamp", lamp, facing=branches, lit=boolean, follow=boolean)
    compare("inset_lamp", lamp, facing=branches, lit=boolean, follow=boolean, edges=range(16))
    compare("dispatch_table", lambda facing: [
        rotation("dispatch_table"),
        rotation("dispatch_jaws", y=branches[facing][1]) if facing in DIRECTIONS
        else rotation("dispatch_lift", y=270 if facing == "up" else 90),
    ], facing=branches)
    compare("stock_gate", lambda facing: [
        rotation("stock_gate"),
        rotation("stock_gate_clasp", y=branches[facing][1]) if facing in DIRECTIONS
        else rotation("stock_gate_" + facing),
    ], facing=branches)
    compare("works_crate", lambda facing, open: [rotation("works_crate_open" if open else "works_crate", *branches[facing])],
            facing=branches, open=boolean)
    def conduit(deck, tread):
        parts = [rotation("conduit")]
        if deck:
            parts.append(rotation("rail_sleeper") if not tread else rotation("service_deck", y=90 if tread == 1 else 0))
        return parts
    compare("conduit", conduit, deck=boolean, tread=range(3))
    compare("rail_tank_hull", lambda band: [rotation("rail_tank_hull")] + (
        [rotation(f"rail_tank_gauge_{band}")] if band else []), band=range(5))
    check_cable()
    checked.add("power_cable")
    count += 64

    hall_faces = {"down": (90,0), "up": (270,0), "north": (0,0),
                  "south": (0,180), "west": (0,270), "east": (0,90)}
    hall_switches = {face: boolean for face in hall_faces}
    def rail_hydraulics(name, formed, facing=None, **neighbors):
        skin=[rotation(name, *hall_faces[facing]) if facing else rotation(name)]
        return skin + [rotation("rail_fluid_joint", *pose) for face, pose in hall_faces.items()
                       if formed and neighbors[face]]
    compare("rail_fluid_riser", lambda **v: rail_hydraulics("rail_fluid_riser", **v),
            formed=boolean, **hall_switches)
    for junction in ("rail_fluid_header", "rail_fluid_coupler"):
        compare(junction, lambda kind=junction, **v: rail_hydraulics(kind, **v),
                formed=boolean, facing=hall_faces, **hall_switches)
    def pavilion(formed, facing, sectioned, **neighbors):
        models = [rotation("research_pavilion")]
        if formed and sectioned: models.append(rotation("research_pavilion_section_mark"))
        if not formed:
            return models + [rotation("pavilion_rail_face", *hall_faces[facing])]
        for face, angles in hall_faces.items():
            if neighbors[face]:
                models.append(rotation("pavilion_rail_face", *angles))
            elif face == facing:
                models.append(rotation("plant_socket", *angles))
        return models
    def sample_rail(formed, **neighbors):
        if not formed:
            return [rotation("analysis_bus_hand")]
        return [rotation("analysis_bus"), *(rotation("analysis_bus_arm", *pose)
                   for face, pose in hall_faces.items() if neighbors[face])]
    def sample_bay(formed, **neighbors):
        return [rotation("specimen_bay"), *(rotation(model) for face, model in
                   {"south":"specimen_floor_key","west":"specimen_support_west","east":"specimen_support_east"}.items()
                   if formed and neighbors[face])]
    compare("research_pavilion", pavilion, formed=boolean, facing=hall_faces, sectioned=boolean, **hall_switches)
    compare("analysis_bus", sample_rail, formed=boolean, **hall_switches)
    compare("specimen_bay", sample_bay, formed=boolean, **hall_switches)
    def specimen_feeder(formed, facing, sectioned, **neighbors):
        opposite = {"down":"up", "up":"down", "north":"south",
                    "south":"north", "west":"east", "east":"west"}[facing]
        models = [rotation("specimen_feed", *hall_faces[facing])]
        if formed and sectioned: models.append(rotation("specimen_feed_section_mark", *hall_faces[facing]))
        if not formed or not neighbors[facing]:
            models.append(rotation("specimen_feed_mouth", *hall_faces[facing]))
        if formed and neighbors[opposite]:
            models.append(rotation("specimen_feed_rail", *hall_faces[opposite]))
        return models
    compare("specimen_feed", specimen_feeder, formed=boolean, facing=hall_faces, sectioned=boolean, **hall_switches)

    settler_faces = ("down", "up", "north", "south", "west", "east")
    settler_edges = {"north": 0, "south": 180, "west": 270, "east": 90}
    def settling_body(formed, facing, water_level, **neighbors):
        parts = [rotation("etching_settler")]
        if facing != "down" or not formed or neighbors["down"]:
            parts.append(rotation("settler_base_cap"))
        if formed:
            if not neighbors[facing]:
                parts.append(rotation("settler_wall_outlet", y=settler_edges[facing]) if facing in settler_edges else
                             rotation("settler_outlet_" + facing))
            parts.extend(rotation("settler_wall_clamp", y=yaw)
                         for side, yaw in settler_edges.items() if side != facing and neighbors[side])
            if water_level:
                parts.append(rotation(f"settler_water_{water_level}"))
        return parts
    manifold_dirs = ("down", "up", "north", "south", "west", "east")
    def manifold(formed, channels, **neighbors):
        result = [rotation("etching_manifold")]
        for i, d in enumerate(manifold_dirs):
            if channels & (1 << i):
                result.append(rotation("etching_manifold_arm", *bus_ports[d]))
                result.append(rotation("etching_manifold_coupled" if formed and neighbors[d]
                                       else "etching_manifold_dry", *bus_ports[d]))
        return result
    compare("etching_manifold", manifold, formed=boolean, channels=range(64), **dict.fromkeys(manifold_dirs, boolean))
    compare("etching_settler", settling_body, formed=boolean, facing=settler_faces,
            water_level=range(5), **{side: boolean for side in settler_faces})

    states = {path.stem for path in (ASSETS / "blockstates").glob("*.json")}
    require(states == checked == set(BLOCKS) | {"conduit", "sleeved_pier", "rail_tank_hull","aggregate_heap"}, f"Missing or unchecked blockstates: {sorted(states ^ checked)}")
    return count


def check_drops(name, state, *extras):
    """Evaluate the block-state conditions in a normal harvest, including entry gates."""
    block = f"veilmatics:{name}"

    def matches(condition):
        if condition is None or condition == {"type": "minecraft:survives_explosion"}:
            return True
        require(condition["type"] == "minecraft:match_block" and condition["blocks"] == block,
                f"Invalid {name} loot condition: {condition}")
        for prop, value in condition["state"].items():
            require(prop in state, f"Uncovered {name} loot condition: {prop}")
            if isinstance(value, dict):
                if not int(value["min"]) <= state[prop] <= int(value["max"]):
                    return False
            elif value != str(state[prop]):
                return False
        return True

    actual = []
    table = load(DATA / f"loot_table/blocks/{name}.json")
    require(table["type"] == "minecraft:block", f"Expected a block loot table: {name}")
    for pool in table["pools"]:
        entry, = pool["entries"]
        if name in ("works_crate", "pallet_rack"):
            # Recover an anvil name just as a vanilla barrel does. Never copy
            # the stock: the barrel entity has already spilled those stacks.
            entry = entry.copy()
            require(entry.pop("modifier", None) == {
                "type": "minecraft:copy_components",
                "include": ["minecraft:custom_name"],
                "source": "block_entity",
            }, f"Invalid {name} label transfer")
        require(pool["rolls"] == 1 and entry["type"] == "minecraft:item"
                and not ({"conditions", "modifier"} & (pool.keys() | entry.keys())), f"Invalid {name} drop")
        if matches(pool.get("condition")) and matches(entry.get("condition")):
            actual.append(entry["name"])
    require(sorted(actual) == sorted([*extras] if name=="aggregate_heap" else [block,*extras]), f"Wrong {name} drops at {state}: {actual}")


def item_ref(item, client_files, where):
    namespace, location = item.removeprefix("#").split(":", 1)
    if item.startswith("#"):
        path = f"data/{namespace}/tags/item/{location}.json"
    else:
        path = f"assets/{namespace}/items/{location}.json"
    if namespace == "minecraft":
        if client_files is not None:
            require(path in client_files, f"Missing vanilla ingredient or output {item} in {where}")
    else:
        require((ROOT / path).is_file(), f"Missing ingredient or output {item} in {where}")


def check_placement_variants(recipes):
    for name in PLACEMENT_VARIANTS:
        require(name not in CRAFTED_BLOCKS, f"Crafted block marked as a placement variant: {name}")
        require(name not in recipes, f"Placement variant has its own crafting route: {name}")
    forbidden = {f"veilmatics:{name}" for name in PLACEMENT_VARIANTS}
    for name, data in recipes.items():
        require(data["result"]["id"] not in forbidden, f"Crafting skips the placement form: {name}")


def check_research(routes, starting, client_files):
    """A branch has to fund its own research. Never assume unrelated branches are known."""
    catalog = load(DATA / "research/tree.json")
    fields = catalog["fields"]
    nodes = catalog["nodes"]
    require(len(fields) == len(set(fields)) and set(fields) == {n["field"] for n in nodes},
            "Unknown or empty research field")
    lanes = catalog.get("lanes", [])
    require(len(lanes) == len(set(lanes)) and set(lanes) <= set(fields)
            and all(n.get("lane", n["field"]) in fields for n in nodes),
            "Unknown or duplicate research lane")
    owners = {}
    text = {f"tech.veilmatics.field.{field}" for field in fields}
    paths = {}

    def key(name):
        return name if ":" in name else f"veilmatics:{name}"

    for entry in nodes:
        name, parents = entry["id"], entry["needs"]
        require(re.fullmatch(r"[a-z][a-z0-9_]{0,47}", name) and name not in paths
                and len(parents) == len(set(parents)) and set(parents) <= paths.keys(),
                f"Unknown, duplicate or cyclic research dependency: {name}")
        require(entry["cost"] and entry["unlocks"] and all(type(n) is int and n > 0
                for n in (entry["cycles"], *entry["cost"].values())), f"Invalid research bill: {name}")
        require(len(set(map(key, entry["cost"]))) == len(entry["cost"]),
                f"Duplicate sample in research bill: {name}")
        if "preview" in entry:
            preview = key(entry["preview"])
            require(re.fullmatch(r"[a-z0-9_.-]+:[a-z0-9_./-]+", preview) and ".." not in preview
                    and ":/" not in preview, f"Invalid research preview item: {name}")
            item_ref(preview, client_files, f"research preview {name}")
        paths[name] = set(parents).union(*(paths[p] for p in parents))
        text.update((f"tech.veilmatics.{name}", f"tech.veilmatics.{name}.description"))
        for item in map(key, entry["unlocks"]):
            require(item not in owners, f"Ambiguous research gate: {item}")
            owners[item] = name

    # A split preserves an old save's abilities, never a new world's implicit
    # dependency. Validate the receipt conversions against the actual bill.
    transfers = load(DATA / "research/inheritance.json")
    seen = set()
    for move in transfers["abilities"]:
        before, after = move["from"], move["child"]
        require(before in paths and after in paths and before != after and (before, after) not in seen,
                f"Unknown or duplicate inherited technology: {before} -> {after}")
        seen.add((before, after))
    fees = {n["id"]: set(map(key, n["cost"])) for n in nodes}
    receipts = set()
    for move in transfers["specimens"]:
        project, before, after = move["project"], move["from"], move["to"]
        require(project in fees and before not in fees[project] and after in fees[project]
                and ":" in before and (project, before) not in receipts and (project, after) not in receipts,
                f"Ambiguous receipt migration: {project} {before} -> {after}")
        item_ref(before, client_files, f"old research sample {project}")
        receipts.update(((project, before), (project, after)))


    def reachable(known):
        available = set(starting)
        while more := {item for item, needs in routes if needs <= available and
                       (item not in owners or owners[item] in known)} - available:
            available.update(more)
        return available

    # A sample is locked only when *every* production route is still
    # undiscovered. Check the planner's source list against survival reach,
    # including machines that make a product with no direct item gate.
    sources = {key(product): list(map(key, machines)) for product, machines in catalog["sources"].items()}
    samples = {key(item) for entry in nodes for item in entry["cost"]}
    expected = samples - owners.keys() - reachable(set())
    require(expected == set(sources), f"Research samples need producer links: {expected ^ set(sources)}")
    for product, machines in sources.items():
        require(machines and len(machines) == len(set(machines)) and set(machines) <= owners.keys(),
                f"Missing or duplicate research producer: {product}")
        for machine in machines:
            branch = owners[machine]
            require(product in reachable(paths[branch] | {branch}),
                    f"Research producer branch cannot make {product}: {branch}")
    for name, known in paths.items():
        available = reachable(known)
        for product, machines in sources.items():
            require((product in available) == any(owners[machine] in known for machine in machines),
                    f"Research source hint disagrees with survival recipes: {name} / {product}")

    bootstrap = {key(name) for name in ("steam_generator", "power_cable", "belt", "industrial_analyzer")}
    missing = bootstrap - reachable(set())
    require(not missing, f"Research blocks its own starting equipment: {sorted(missing)}")
    for entry in nodes:
        name = entry["id"]
        require(type(entry.get("column", 0)) is int and entry.get("column", 0) in range(len(nodes)),
                f"Invalid research column: {name}")
        require(type(entry.get("rank", 0)) is int and entry.get("rank", 0) in range(3),
                f"Unknown research rank: {name}")
        missing = set(map(key, entry["cost"])) - reachable(paths[name])
        require(not missing, f"Research {name} needs unavailable samples: {sorted(missing)}")
        missing = set(map(key, entry["unlocks"])) - reachable(paths[name] | {name})
        require(not missing, f"Research {name} advertises unavailable products: {sorted(missing)}")
    for lang in ("zh_cn", "en_us"):
        labels = load(ASSETS / f"lang/{lang}.json")
        require(all(labels.get(k, "").strip() for k in text), f"Missing research text: {lang}")


def salvage_yields():
    """Disassembly cannot turn cheap alternate recipes into bonus materials."""
    source = ROOT.parent / "java/io/github/tki_sor/veilmatics/server/SalvageBenchBlock.java"
    table = source.read_text(encoding="utf-8").split("public enum Job {", 1)[1].split(";", 1)[0]
    def key(token):
        if token.startswith("() -> Items."):
            return "minecraft:" + token.split(".")[-1].lower()
        require(token.startswith("ContentRegistry."), f"Unknown salvage part: {token}")
        return "veilmatics:" + token.split(".")[-1].removesuffix("_ITEM").lower()

    returns = {}
    programs = set()
    for row in table.strip().splitlines():
        label, args = row.strip().rstrip(",").rstrip(")").split("(", 1)
        code, item, primary, first, secondary, second = args.split(", ")
        machine = key(item)
        require(machine == f"veilmatics:{label.lower()}" and machine not in returns, f"Ambiguous salvage input: {machine}")
        require(0 < int(code) < 256 and not int(code) & 4 and code not in programs, f"Invalid salvage program: {label}")
        programs.add(code)
        parts = Counter({key(primary): int(first), key(secondary): int(second)})
        require(len(parts) == 2 and min(parts.values()) > 0 and machine not in parts, f"Invalid salvage bill: {label}")
        returns[machine] = parts
    require(returns, "No salvage work orders found")
    return returns


def check_recipes(client_files):
    # Machine products cannot be crafted around their production steps.
    routes = [
        ("veilmatics:iron_plate", {"veilmatics:shaft", "veilmatics:water_wheel", "veilmatics:mechanical_press"}),
        ("veilmatics:crushed_iron", {"veilmatics:ore_crusher", "minecraft:raw_iron"}),
        ("veilmatics:crushed_copper", {"veilmatics:ore_crusher", "minecraft:raw_copper"}),
        ("veilmatics:iron_blank", {"veilmatics:roll_stand", "minecraft:iron_ingot"}),
        ("veilmatics:copper_strip", {"veilmatics:roll_stand", "minecraft:copper_ingot"}),
        ("veilmatics:copper_wire", {"veilmatics:wire_mill", "minecraft:copper_ingot", "veilmatics:water_wheel", "veilmatics:shaft"}),
        ("veilmatics:copper_wire", {"veilmatics:wire_mill", "veilmatics:copper_strip", "veilmatics:power_cable", "veilmatics:steam_generator"}),
        ("veilmatics:steel_gear", {"veilmatics:gear_lathe", "veilmatics:steel_plate", "veilmatics:power_cable", "veilmatics:steam_generator"}),
        ("minecraft:oak_log", {"veilmatics:coppice_mill", "veilmatics:coppice_bed"}),
        ("veilmatics:motor_coil", {"veilmatics:wire_mill", "veilmatics:winding_head", "veilmatics:copper_wire"}),
        ("veilmatics:moon_steel", {"veilmatics:moon_infuser", "veilmatics:iron_plate"}),
        ("veilmatics:steel_plate", {"veilmatics:alloy_furnace", "veilmatics:iron_plate"}),
        ("veilmatics:compressed_air_flask", {"veilmatics:empty_canister","veilmatics:air_manifold","veilmatics:air_receiver","veilmatics:piston_compressor","veilmatics:air_bottle_dock","veilmatics:shaft","veilmatics:steam_engine"}),
        ("veilmatics:water_canister", {"veilmatics:empty_canister", "veilmatics:bucket_dock", "veilmatics:power_cable",
                                      "veilmatics:surge_tank", "veilmatics:fluid_pipe", "veilmatics:steam_generator"}),
        ("veilmatics:silica_plate", {"veilmatics:crystal_retort", "veilmatics:power_cable",
                                   "veilmatics:steam_generator", "minecraft:sand", "minecraft:amethyst_shard"}),
        ("veilmatics:lens_blank", {"veilmatics:optical_polisher", "veilmatics:power_cable", "veilmatics:steam_generator",
                                  "minecraft:amethyst_shard", "minecraft:glass", "veilmatics:fluid_pipe"}),
        ("veilmatics:lens_blank", {"veilmatics:optical_polisher", "veilmatics:power_cable", "veilmatics:steam_generator",
                                  "minecraft:amethyst_shard", "veilmatics:silica_plate", "veilmatics:fluid_pipe"}),
        ("veilmatics:charged_moon_cell", {"veilmatics:moon_infuser", "veilmatics:moon_cell"}),
        ("veilmatics:charged_moon_cell", {"veilmatics:moon_resonator", "veilmatics:moon_cell",
                                         "veilmatics:water_wheel", "veilmatics:shaft"}),
        ("veilmatics:etched_crystal", {"veilmatics:steam_generator", "veilmatics:electrolysis_cell",
                                     "minecraft:copper_ingot", "minecraft:amethyst_shard"}),
        ("veilmatics:etched_crystal", {"veilmatics:steam_generator", "veilmatics:plating_bath",
                                     "veilmatics:silica_plate", "minecraft:copper_nugget"}),
        ("veilmatics:arcane_chip", {"veilmatics:arcane_assembler", "veilmatics:etched_crystal",
                                   "veilmatics:moon_steel", "veilmatics:power_cable", "veilmatics:steam_generator"}),
    ]
    routes.extend(("veilmatics:"+x,{"veilmatics:turning_headstock","veilmatics:turning_tailstock","veilmatics:copying_stop","veilmatics:bending_roll","veilmatics:precision_works"}) for x in MACHINED_BLOCKS)
    routes.extend((k, {"veilmatics:roll_bender","veilmatics:bending_roll","veilmatics:roll_chock","veilmatics:screwdown_chock","veilmatics:sheet_feed_table","veilmatics:sheet_takeoff_table","veilmatics:steel_plate","veilmatics:power_cable","veilmatics:steam_generator"}) for k in ["veilmatics:curved_steel_panel","veilmatics:rolled_steel_sleeve"])
    hammer = {"veilmatics:forge_hoist", "veilmatics:forge_upright","veilmatics:swage_anvil","veilmatics:hammer_tup","veilmatics:forge_hearth","veilmatics:steel_plate","minecraft:charcoal","veilmatics:steam_generator"}
    routes += [("veilmatics:stepped_shaft", hammer|{"veilmatics:iron_blank"}),("veilmatics:forged_ring", hammer|{"veilmatics:rolled_steel_sleeve","veilmatics:ring_fuller","veilmatics:forge_crossbeam"})]
    bath = {"veilmatics:quench_hook","veilmatics:quench_trough","veilmatics:quench_manifold","veilmatics:quench_apron","veilmatics:fluid_pipe","veilmatics:surge_tank","veilmatics:steam_generator"}
    routes += [("veilmatics:hardened_mandrel",bath|{"veilmatics:stepped_shaft"}),("veilmatics:hardened_race",bath|{"veilmatics:forged_ring"})]
    products = {name for name, _ in routes}
    recipes = {path.stem: load(path) for path in (DATA / "recipe").glob("*.json")}
    unlocks = {path.stem: load(path) for path in (DATA / "advancement/recipes").glob("*.json")}
    require(recipes.keys() == unlocks.keys(), f"Recipes and unlocks must match: {sorted(recipes.keys() ^ unlocks.keys())}")
    check_placement_variants(recipes)
    salvage = salvage_yields()
    require(all(item.split(":")[-1] in recipes for item in salvage), "Salvage input has no assembly bill")
    shaped = {*CRAFTED_BLOCKS, 'forming_die_from_mandrel', 'roll_from_mandrel', 'bearing_from_race', 'rim_from_race', 'capstan_from_forging', 'main_bearing_from_forging', 'rim_from_forging', 'bull_wheel_from_forging', "machining_pallet", 'receiver_from_panels', 'boiler_from_panels', 'duct_from_sleeve', 'cylinder_from_sleeve', "site_case", "rotary_gripper", "shaft_from_plates", "moon_cell", "moon_drive", "geologic_sampler", "power_probe",
              "motor_from_coil", "cable_from_wire", "cell_dock_from_coil",
              "rails_from_steel", "powered_rails_from_induction", "detector_rails_from_circuit",
              "hoppers_from_casing", "chest_minecart_from_bearings",
              "ore_crusher_from_press", "roll_stand_from_press", "barrel_from_rivets",
              "picker_from_gears", "clutch_from_gears", "elbow_from_gears",
              "motor_from_windings",
              "sampler_from_lens",
              "jig_from_casing",
              "locator_from_casing",
              "picker_from_casing",
              "motor_from_casing",
              "press_from_casing",
              "pipe_from_silica", "pump_from_gears", "tank_from_casing", "empty_canister",
              "belt_from_bearing",
              "machine_casing",
              "control_circuit",
              "load_specimen",
              "induction_specimen",
              "precision_bearing",
              "return_casing_from_bearing",
              "moon_lens_from_blanks", "canopy_optic_from_blanks", "prism_mirror_from_blanks",
              "moon_lens_from_substrates", "cable_from_strip", "scaffolding_from_shafts", "chute_from_steel", "comparator_from_arcane_chip", "daylight_detector_from_crystals"}
    shapeless = {"tippler_cradle", "tippler_drive", "tippler_ring", "assembly_indexer", "assembly_nest", "assembly_ram", "press_crown_link", *PRESS_MATERIAL_BLOCKS, *PRESS_LIFT_BLOCKS, "hall_press_eccentric", "hall_press_control", "hall_press_column", "hall_press_beam", "hall_press_ram", "hall_press_bed", "resonant_flux", "pointed_dripstone_from_calcite", "signal_wire", "bar_turn_rack"}
    shaped -= shapeless
    require(shapeless <= recipes.keys(), f"Missing shapeless recipes: {sorted(shapeless - recipes.keys())}")
    require(shaped <= recipes.keys(), f"Missing shaped recipes: {sorted(shaped - recipes.keys())}")
    expected_output = {
        'forming_die_from_mandrel': ("veilmatics:forming_die", 2),
        'roll_from_mandrel': ("veilmatics:bending_roll", 1),
        'bearing_from_race': ("veilmatics:precision_bearing", 4),
        'rim_from_race': ("veilmatics:flywheel_rim", 2),

        'capstan_from_forging': ("veilmatics:pit_capstan", 1),
        'main_bearing_from_forging': ("veilmatics:engine_main_bearing", 1),
        'rim_from_forging': ("veilmatics:flywheel_rim", 1),
        'bull_wheel_from_forging': ("veilmatics:bull_wheel", 1),

        "machining_pallet": ("veilmatics:machining_pallet", 1),
        "signal_wire": ("veilmatics:signal_wire", 4),
        "motor_from_coil": ("veilmatics:electric_motor", 1),
        "cable_from_wire": ("veilmatics:power_cable", 16),
        "motor_from_windings": ("veilmatics:electric_motor", 1),
        "sampler_from_lens": ("veilmatics:geologic_sampler", 1),
        "jig_from_casing": ("veilmatics:jig_table", 1),
        "locator_from_casing": ("veilmatics:locator_table", 1),
        "picker_from_casing": ("veilmatics:picker_arm", 1),
        "motor_from_casing": ("veilmatics:electric_motor", 1),
        "press_from_casing": ("veilmatics:mechanical_press", 1),
        "pipe_from_silica": ("veilmatics:fluid_pipe", 16),
        "pump_from_gears": ("veilmatics:river_pump", 2),
        "tank_from_casing": ("veilmatics:surge_tank", 2),
        "belt_from_bearing": ("veilmatics:belt", 16),
        "machine_casing": ("veilmatics:machine_casing", 2),
        "control_circuit": ("veilmatics:control_circuit", 2),
        "load_specimen": ("veilmatics:load_specimen", 2),
        "induction_specimen": ("veilmatics:induction_specimen", 2),
        "precision_bearing": ("veilmatics:precision_bearing", 2),
        **{name: (f"veilmatics:{name}", 1) for name in (*CRAFTED_BLOCKS, "geologic_sampler", "power_probe", "site_case", "rotary_gripper")},
        "hall_press_lift_rail": ("veilmatics:hall_press_lift_rail", 2),
        "hall_press_lift_dock": ("veilmatics:hall_press_lift_dock", 2),
        "hall_press_rollout": ("veilmatics:hall_press_rollout", 2),
        "hall_press_column": ("veilmatics:hall_press_column", 2),
        "hall_press_beam": ("veilmatics:hall_press_beam", 2),
        "annealing_roll": ("veilmatics:annealing_roll", 4),
        "casting_trough": ("veilmatics:casting_trough", 4),
        "wash_gallery": ("veilmatics:wash_gallery", 4),
        "cistern_valve": ("veilmatics:cistern_valve", 2),
        "pulp_screen": ("veilmatics:pulp_screen", 2),
        "cell_rack": ("veilmatics:cell_rack", 2),
        "capacitor_bank": ("veilmatics:capacitor_bank", 2),
        "cell_dock": ("veilmatics:cell_dock", 2),
        "hoppers_from_casing": ("minecraft:hopper", 2),
        "chest_minecart_from_bearings": ("minecraft:chest_minecart", 1),
        "barrel_from_rivets": ("minecraft:barrel", 1),
        "rails_from_steel": ("minecraft:rail", 16),
        "powered_rails_from_induction": ("minecraft:powered_rail", 4),
        "detector_rails_from_circuit": ("minecraft:detector_rail", 2),
        "ore_crusher_from_press": ("veilmatics:ore_crusher", 1),
        "roll_stand_from_press": ("veilmatics:roll_stand", 1),
        "picker_from_gears": ("veilmatics:picker_arm", 2),
        "clutch_from_gears": ("veilmatics:shaft_clutch", 1),
        "elbow_from_gears": ("veilmatics:shaft_elbow", 2),
        "cell_dock_from_coil": ("veilmatics:cell_dock", 2),
        "rain_trough": ("veilmatics:rain_trough", 4),
        "induction_coil": ("veilmatics:induction_coil", 2),
        "blast_stove": ("veilmatics:blast_stove", 2),
        "kiln_chamber": ("veilmatics:kiln_chamber", 2),
        "hoist_frame": ("veilmatics:hoist_frame", 2), "return_tray": ("veilmatics:return_tray", 4),
        "hoist_balance": ("veilmatics:hoist_balance", 2),
        "belt": ("veilmatics:belt", 6), "power_cable": ("veilmatics:power_cable", 8),
        "moon_post": ("veilmatics:moon_post", 2), "prism_mirror": ("veilmatics:prism_mirror", 3),
        "prism_selector": ("veilmatics:prism_selector", 1),
        "indicator_rod": ("veilmatics:indicator_rod", 8),
        "flap_board": ("veilmatics:flap_board", 2),
        "span_mast": ("veilmatics:span_mast", 2),
        "return_casing_from_bearing": ("veilmatics:return_casing", 4),
        "moon_lens_from_blanks": ("veilmatics:moon_lens", 4),
        "canopy_optic_from_blanks": ("veilmatics:canopy_optic", 4),
        "prism_mirror_from_blanks": ("veilmatics:prism_mirror", 3),
        "moon_lens_from_substrates": ("veilmatics:moon_lens", 4),
        "moon_lens": ("veilmatics:moon_lens", 2),
        "wire_bridge": ("veilmatics:wire_bridge", 2),
        "sun_riser": ("veilmatics:sun_riser", 2), "heliostat": ("veilmatics:heliostat", 4),
        "line_winding": ("veilmatics:line_winding", 2),
        "weight_frame": ("veilmatics:weight_frame", 2),
        "steam_duct": ("veilmatics:steam_duct", 6),
        "return_casing": ("veilmatics:return_casing", 4),
        "draft_stack": ("veilmatics:draft_stack", 4),
        "plant_frame": ("veilmatics:plant_frame", 8),
        "traverse_way": ("veilmatics:traverse_way", 2),
        "traverse_index": ("veilmatics:traverse_index", 1),
        "spindle_turnout": ("veilmatics:spindle_turnout",1),
        "portal_headstock": ("veilmatics:portal_headstock",1), "portal_spar": ("veilmatics:portal_spar",1),
        "steam_condenser": ("veilmatics:steam_condenser", 1),
        "condenser_receiver": ("veilmatics:condenser_receiver", 2),
        "condenser_fins": ("veilmatics:condenser_fins", 2),
        "condenser_drain": ("veilmatics:condenser_drain", 2),
        "steam_reservoir": ("veilmatics:steam_reservoir", 1),
        "steam_vessel": ("veilmatics:steam_vessel", 2),
        "steam_receiver": ("veilmatics:steam_receiver", 1),
        "steam_header": ("veilmatics:steam_header", 1),
        "fluid_pipe": ("veilmatics:fluid_pipe", 8),
        "exhaust_duct": ("veilmatics:exhaust_duct", 4),
        "penstock": ("veilmatics:penstock", 2),
        "wind_mast": ("veilmatics:wind_mast", 2),
        "mill_floor": ("veilmatics:mill_floor", 32),
        "azimuth_tile": ("veilmatics:azimuth_tile", 8),
        "bay_panel": ("veilmatics:bay_panel", 8),
        "pier_column": ("veilmatics:pier_column", 12),
        "gallery_truss": ("veilmatics:gallery_truss", 16),
        "gallery_steps": ("veilmatics:gallery_steps", 6),
        "service_deck": ("veilmatics:service_deck", 16),
        "transfer_tray": ("veilmatics:transfer_tray", 2),
        "guard_rail": ("veilmatics:guard_rail", 12),
        "work_lamp": ("veilmatics:work_lamp", 4),
        "heron_lamp": ("veilmatics:heron_lamp", 1),
        "merge_gate": ("veilmatics:merge_gate", 1),
        "kitting_rail": ("veilmatics:kitting_rail", 6),
        "sample_track": ("veilmatics:sample_track", 6),
        "assembly_outfeed": ("veilmatics:assembly_outfeed", 1),
        "preassembly_head": ("veilmatics:preassembly_head", 1),
        "freight_gate": ("veilmatics:freight_gate", 1),
        "spur_arm": ("veilmatics:spur_arm", 1),
        "sample_sorter": ("veilmatics:sample_sorter", 1),
        "cable_from_strip": ("veilmatics:power_cable", 8),
        "chute": ("veilmatics:chute", 4), "chute_from_steel": ("veilmatics:chute", 8),
        "shaft": ("veilmatics:shaft", 4), "shaft_from_plates": ("veilmatics:shaft", 8),
        "loading_yoke": ("veilmatics:loading_yoke", 2),
        "dispatch_mast": ("veilmatics:dispatch_mast", 1),
        "shuttle_dock": ("veilmatics:shuttle_dock", 2),
        "ropeway_station": ("veilmatics:ropeway_station", 2),
        "rope_mast": ("veilmatics:rope_mast", 2),
        "rope_turn": ("veilmatics:rope_turn", 2),
        "freight_hub": ("veilmatics:freight_hub", 1),
        "freight_gallery": ("veilmatics:freight_gallery", 6),
        "freight_dispatcher": ("veilmatics:freight_dispatcher", 1),
        "restock_gauge": ("veilmatics:restock_gauge", 1),
        "bucket_dock": ("veilmatics:bucket_dock", 1),
        "empty_canister": ("veilmatics:empty_canister", 2),
        "rope_loader": ("veilmatics:rope_loader", 1),
        "canopy_optic": ("veilmatics:canopy_optic", 4),
        "mechanical_lift": ("veilmatics:mechanical_lift", 2),
        "moon_cell": ("veilmatics:moon_cell", 2), "moon_drive": ("veilmatics:moon_drive", 4),
        "resonant_flux": ("veilmatics:resonant_flux", 24),
        "pointed_dripstone_from_calcite": ("minecraft:pointed_dripstone", 1),
        "scaffolding_from_shafts": ("minecraft:scaffolding", 12),
        "comparator_from_arcane_chip": ("minecraft:comparator", 1),
        "daylight_detector_from_crystals": ("minecraft:daylight_detector", 1),
        **{f"{metal}_ingot_from_blasting_crushed_{metal}": (f"minecraft:{metal}_ingot", 1)
           for metal in ("iron", "copper")},
        **{f"{metal}_ingot_from_blasting_raw_{metal}_block": (f"minecraft:{metal}_ingot", 9)
           for metal in ("iron", "copper")},
    }
    require(expected_output.keys() <= recipes.keys(),
            f"Missing production recipes: {sorted(expected_output.keys() - recipes.keys())}")
    bills = {
        "signal_wire": Counter({"veilmatics:copper_wire": 1, "minecraft:redstone": 1}),
        "kitting_rail": Counter({"veilmatics:shaft": 2, "veilmatics:steel_plate": 1, "veilmatics:copper_strip": 1}),
        "assembly_outfeed": Counter({"veilmatics:precision_bearing": 2, "veilmatics:kitting_rail": 1, "veilmatics:transfer_tray": 1}),
        "preassembly_head": Counter({"veilmatics:stock_grip": 1, "veilmatics:control_circuit": 1,
                                      "veilmatics:precision_bearing": 2, "veilmatics:machine_casing": 1}),
        "stock_grip": Counter({"veilmatics:precision_bearing": 2, "veilmatics:kitting_rail": 1, "veilmatics:picker_arm": 1}),
        "assembly_gantry": Counter({"veilmatics:machine_casing": 1, "veilmatics:precision_bearing": 2,
                                    "veilmatics:control_circuit": 1, "veilmatics:shaft": 2, "veilmatics:picker_arm": 1}),
        "jig_from_casing": Counter({"veilmatics:control_circuit": 1, "veilmatics:precision_bearing": 2, "veilmatics:transfer_tray": 1,
                                   "veilmatics:power_cable": 2, "veilmatics:machine_casing": 1}),
        "locator_from_casing": Counter({"veilmatics:transfer_tray": 1, "veilmatics:precision_bearing": 2,
                                       "veilmatics:control_circuit": 1, "veilmatics:machine_casing": 1}),
        "picker_from_casing": Counter({"veilmatics:shaft": 1, "veilmatics:precision_bearing": 1, "veilmatics:transfer_tray": 1,
                                      "veilmatics:control_circuit": 1, "veilmatics:machine_casing": 1}),
        "motor_from_casing": Counter({"veilmatics:control_circuit": 1, "veilmatics:copper_strip": 2, "veilmatics:precision_bearing": 1,
                                     "veilmatics:power_cable": 1, "veilmatics:machine_casing": 1, "veilmatics:shaft": 1}),
        "press_from_casing": Counter({"veilmatics:shaft": 1, "veilmatics:iron_plate": 2,
                                     "veilmatics:precision_bearing": 1, "veilmatics:machine_casing": 1}),
        "pump_from_gears": Counter({"veilmatics:etched_crystal": 2, "veilmatics:copper_strip": 1,
                                    "veilmatics:steel_gear": 2, "veilmatics:shaft": 1,
                                    "veilmatics:fluid_pipe": 2, "veilmatics:machine_casing": 1}),
        "tank_from_casing": Counter({"veilmatics:fluid_pipe": 2, "minecraft:glass": 4,
                                     "veilmatics:copper_strip": 2, "veilmatics:machine_casing": 1}),
        "pipe_from_silica": Counter({"veilmatics:copper_strip": 2, "veilmatics:silica_plate": 1}),
        "belt_from_bearing": Counter({"veilmatics:iron_plate": 3, "veilmatics:shaft": 2,
                                     "veilmatics:precision_bearing": 1}),
        "machine_casing": Counter({"veilmatics:iron_plate": 2, "veilmatics:steel_plate": 2, "veilmatics:copper_strip": 1}),
        "control_circuit": Counter({"veilmatics:etched_crystal": 1, "veilmatics:copper_strip": 2,
                                   "veilmatics:silica_plate": 1}),
        "load_specimen": Counter({"veilmatics:precision_bearing": 1, "veilmatics:shaft": 1, "veilmatics:iron_plate": 1}),
        "induction_specimen": Counter({"veilmatics:control_circuit": 1, "veilmatics:copper_strip": 1, "veilmatics:steel_plate": 1}),
        "precision_bearing": Counter({"veilmatics:steel_plate": 2, "veilmatics:copper_strip": 1, "veilmatics:shaft": 1}),
        "blast_foundry": Counter({"veilmatics:steel_plate": 4, "veilmatics:fluid_pipe": 1,
                                  "veilmatics:electric_motor": 2, "minecraft:blast_furnace": 1,
                                  "veilmatics:power_cable": 1}),
        "charcoal_kiln": Counter({"veilmatics:steel_plate": 2, "veilmatics:fluid_pipe": 1,
                                    "veilmatics:blast_stove": 2, "minecraft:furnace": 1, "veilmatics:copper_strip": 1}),
        "kiln_chamber": Counter({"veilmatics:steel_plate": 1, "veilmatics:copper_strip": 2,
                                  "minecraft:smooth_stone": 1}),
        "induction_coil": Counter({"veilmatics:steel_plate": 2, "veilmatics:motor_coil": 2,
                                    "veilmatics:power_cable": 2, "minecraft:redstone": 1}),
        "blast_stove": Counter({"veilmatics:steel_plate": 2, "veilmatics:copper_strip": 2,
                                 "veilmatics:precision_bearing": 1, "minecraft:smooth_stone": 2}),
        "blast_section": Counter({"minecraft:smooth_stone": 3, "minecraft:copper_ingot": 3,
                                  "veilmatics:steel_plate": 2}),
        "casing_press": Counter({"veilmatics:mechanical_press": 1, "veilmatics:steel_gear": 1, "veilmatics:power_probe": 1}),
        "roll_stand": Counter({"veilmatics:electric_motor": 1, "veilmatics:shaft": 2,
                               "veilmatics:steel_plate": 2, "minecraft:copper_ingot": 2}),
        "optical_spindle": Counter({"veilmatics:silica_plate":1,"veilmatics:shaft":2,"veilmatics:precision_bearing":1,"veilmatics:iron_plate":2}),
        "optical_polisher": Counter({"minecraft:glass": 2, "veilmatics:precision_bearing": 1,
                                     "veilmatics:shaft": 2, "veilmatics:machine_casing": 1,
                                     "veilmatics:power_cable": 1, "veilmatics:control_circuit": 1,
                                     "veilmatics:fluid_pipe": 1}),
        "moon_lens_from_blanks": Counter({"veilmatics:lens_blank": 4, "veilmatics:copper_strip": 2,
                                          "veilmatics:moon_steel": 1}),
        "canopy_optic_from_blanks": Counter({"veilmatics:lens_blank": 4, "veilmatics:etched_crystal": 1,
                                             "veilmatics:fluid_pipe": 1}),
        "prism_mirror_from_blanks": Counter({"veilmatics:lens_blank": 3, "veilmatics:moon_steel": 2,
                                             "veilmatics:etched_crystal": 1}),
        "brine_works": Counter({"veilmatics:plant_frame": 2, "veilmatics:copper_strip": 2, "veilmatics:crystal_pan": 1}),
        "brine_vat": Counter({"minecraft:glass": 2, "minecraft:brick": 2, "veilmatics:fluid_pipe": 1, "veilmatics:iron_plate": 3}),
        "growth_rack": Counter({"veilmatics:copper_strip": 3, "minecraft:copper_ingot": 2, "veilmatics:shaft": 1}),
        "brine_header": Counter({"veilmatics:copper_strip": 2, "veilmatics:iron_plate": 2, "minecraft:hopper": 1}),
        "wash_headworks": Counter({"veilmatics:fluid_pipe": 1, "veilmatics:plant_frame": 2, "veilmatics:machine_casing": 1, "veilmatics:electric_motor": 1}),
        "wash_flume": Counter({"veilmatics:copper_strip": 2, "veilmatics:iron_plate": 1}),
        "gravity_screen": Counter({"veilmatics:iron_plate": 2, "veilmatics:copper_strip": 2, "veilmatics:plant_frame": 1, "veilmatics:shaft": 1}),
        "magnetic_drum": Counter({"veilmatics:iron_plate": 1, "veilmatics:motor_coil": 2, "veilmatics:plant_frame": 1, "veilmatics:shaft": 1}),
        "coastal_still": Counter({"veilmatics:copper_strip": 2, "veilmatics:plant_frame": 2, "veilmatics:steam_drum": 1}),
        "desal_port": Counter({"veilmatics:fluid_pipe": 2, "veilmatics:copper_strip": 2, "minecraft:hopper": 1}),
        "flash_vessel": Counter({"minecraft:glass": 2, "veilmatics:fluid_pipe": 2, "veilmatics:iron_plate": 2, "minecraft:brick": 1}),
        "distiller_bundle": Counter({"veilmatics:copper_strip": 6, "veilmatics:iron_plate": 2, "veilmatics:fluid_pipe": 1}),
        "reservoir_gate": Counter({"veilmatics:dam_wall": 2, "minecraft:iron_bars": 1, "veilmatics:copper_strip": 2, "veilmatics:fluid_pipe": 1, "minecraft:stone_bricks": 1}),
        "aqueduct": Counter({"minecraft:stone_bricks":2,"minecraft:iron_bars":2,"minecraft:smooth_stone_slab":1}),
        "aqueduct_pier": Counter({"minecraft:smooth_stone_slab":3,"minecraft:stone_bricks":2}),
        "aqueduct_weir": Counter({"minecraft:iron_bars":2,"veilmatics:copper_strip":1,"minecraft:smooth_stone_slab":1}),
        "dam_wall": Counter({"minecraft:stone_bricks": 4,"minecraft:clay_ball": 1}),
        "dam_crest": Counter({"minecraft:smooth_stone_slab": 3, "veilmatics:dam_wall": 3}),
        "dam_intake": Counter({"veilmatics:iron_plate": 2, "veilmatics:dam_wall": 2, "veilmatics:fluid_pipe": 1}),
        "glassworks_core": Counter({"veilmatics:iron_plate": 2, "veilmatics:plant_frame": 2, "veilmatics:glass_kiln": 1}),
        "glassworks_bath": Counter({"minecraft:brick": 4, "minecraft:furnace": 1, "veilmatics:iron_plate": 3}),
        "glassworks_electrode": Counter({"veilmatics:copper_wire": 1, "veilmatics:iron_plate": 3, "veilmatics:motor_coil": 1}),
        "glassworks_mouth": Counter({"veilmatics:copper_strip": 2, "veilmatics:fluid_pipe": 2, "minecraft:hopper": 1}),
        "glass_kiln": Counter({"veilmatics:steel_plate": 2, "veilmatics:control_circuit": 1,
                               "veilmatics:iron_plate": 2, "veilmatics:machine_casing": 1,
                               "veilmatics:fluid_pipe": 2, "veilmatics:power_cable": 1}),
        "exhaust_duct": Counter({"veilmatics:iron_plate": 2,"veilmatics:copper_strip": 1}),
        "cooling_hood": Counter({"veilmatics:iron_plate": 2,"veilmatics:steel_plate": 1,"veilmatics:copper_strip": 1}),
        "annealing_roll": Counter({"veilmatics:shaft": 2, "veilmatics:precision_bearing": 1,
                                   "veilmatics:iron_plate": 2, "veilmatics:fluid_pipe": 1}),
        "timber_mill": Counter({"veilmatics:steel_plate": 2, "veilmatics:shaft": 1, "veilmatics:motor_coil": 1,
                                "veilmatics:precision_bearing": 2, "veilmatics:machine_casing": 1,
                                "veilmatics:power_cable": 1, "veilmatics:fluid_pipe": 1}),
        "pulp_screen": Counter({"veilmatics:iron_plate": 2, "veilmatics:copper_strip": 2, "veilmatics:fluid_pipe": 1}),
        "magnetic_separator": Counter({"veilmatics:steel_plate": 2, "veilmatics:shaft": 1, "veilmatics:motor_coil": 2,
                                         "veilmatics:power_cable": 1, "veilmatics:copper_strip": 2, "veilmatics:fluid_pipe": 1}),
        "continuous_caster": Counter({"veilmatics:fluid_pipe": 2, "veilmatics:steel_gear": 2,
                                       "veilmatics:electric_motor": 1, "minecraft:glass": 1,
                                       "veilmatics:steel_plate": 2, "veilmatics:power_cable": 1}),
        "chill_roll": Counter({"veilmatics:steel_plate": 1, "veilmatics:shaft": 1,
                               "veilmatics:copper_strip": 1, "veilmatics:fluid_pipe": 1}),
        "casting_diverter": Counter({"veilmatics:casting_trough": 1, "veilmatics:shaft": 1,
                                     "veilmatics:steel_gear": 1, "minecraft:redstone": 1}),
        "casting_trough": Counter({"veilmatics:copper_strip": 2, "minecraft:smooth_stone": 3}),
        "carbon_head": Counter({"veilmatics:copper_strip": 2, "veilmatics:steel_gear": 1, "veilmatics:iron_plate": 1}),
        "salvage_bench": Counter({"veilmatics:steel_gear": 2, "veilmatics:steel_plate": 2, "veilmatics:shaft": 1,
                                  "veilmatics:electric_motor": 1, "veilmatics:power_cable": 1}),
        "precision_works": Counter({"veilmatics:shaft":1,"veilmatics:steel_gear":1,"veilmatics:electric_motor":1,"veilmatics:power_cable":1,"veilmatics:machine_casing":1}),
        "machining_drive": Counter({"veilmatics:electric_motor":1,"veilmatics:shaft":1,"veilmatics:power_cable":2,"veilmatics:steel_plate":1}),
        "spindle_turret": Counter({"veilmatics:precision_bearing":2,"veilmatics:control_circuit":1,"veilmatics:steel_plate":1}),
        "index_bearing": Counter({"veilmatics:iron_plate":2,"veilmatics:steel_plate":1,"veilmatics:shaft":1,"veilmatics:precision_bearing":1}),
        "drill_jig": Counter({"veilmatics:iron_plate":2,"veilmatics:steel_plate":1,"veilmatics:copper_strip":1}),
        "pallet_changer": Counter({"veilmatics:shaft":2,"veilmatics:iron_plate":2,"veilmatics:precision_bearing":1}),
        "machining_pallet": Counter({"veilmatics:iron_plate":1,"minecraft:iron_nugget":2}),
        "tool_exchange": Counter({"veilmatics:iron_plate":2,"veilmatics:shaft":1,"veilmatics:copper_strip":2,"veilmatics:precision_bearing":1}),
        "quill_stage": Counter({"veilmatics:steel_plate":2,"veilmatics:shaft":1,"veilmatics:iron_plate":2,"veilmatics:precision_bearing":1}),
        "turning_headstock": Counter({"veilmatics:copper_strip":2,"veilmatics:precision_bearing":1,"veilmatics:iron_plate":2,"veilmatics:shaft":1,"veilmatics:steel_plate":1}),
        "hall_press_lift_rail": Counter({"veilmatics:steel_plate": 1, "veilmatics:shaft": 1}),
        "hall_press_lift_head": Counter({"veilmatics:precision_bearing": 1, "veilmatics:steel_gear": 1,
                                         "veilmatics:shaft": 1, "veilmatics:hall_press_beam": 1}),
        "hall_press_lift_dock": Counter({"veilmatics:steel_plate": 1, "veilmatics:shaft": 1, "veilmatics:iron_plate": 1}),
        "hall_press_intake": Counter({"veilmatics:iron_plate": 1, "veilmatics:shaft": 1, "veilmatics:steel_plate": 1, "veilmatics:copper_strip": 1}),
        "hall_press_pusher": Counter({"veilmatics:steel_plate": 1, "veilmatics:shaft": 1, "veilmatics:precision_bearing": 1}),
        "hall_press_rollout": Counter({"veilmatics:steel_plate": 1, "veilmatics:shaft": 1, "veilmatics:iron_plate": 2}),
        "hall_press_control": Counter({"veilmatics:precision_works": 1, "veilmatics:power_cable": 1, "veilmatics:precision_bearing": 1}),
        "hall_press_column": Counter({"veilmatics:plant_frame": 1, "veilmatics:steel_plate": 1}),
        "hall_press_beam": Counter({"veilmatics:plant_frame": 1, "veilmatics:steel_plate": 1, "veilmatics:iron_plate": 1}),
        "hall_press_ram": Counter({"veilmatics:mechanical_press": 1, "veilmatics:precision_bearing": 1, "veilmatics:steel_plate": 1, "veilmatics:shaft": 1}),
        "press_crown_link": Counter({"veilmatics:hall_press_beam":1,"veilmatics:shaft":1,"veilmatics:precision_bearing":1}),
        "hall_press_eccentric": Counter({"veilmatics:shaft": 1, "veilmatics:precision_bearing": 1, "veilmatics:steel_gear": 1}),
        "hall_press_bed": Counter({"veilmatics:forming_die": 1, "veilmatics:steel_plate": 1, "veilmatics:shaft": 1}),
        "bar_turn_rack": Counter({"veilmatics:bar_feed_cradle":1,"veilmatics:precision_bearing":1,"veilmatics:copper_strip":1}),
        "bar_feed_slide": Counter({"veilmatics:precision_bearing":1,"veilmatics:iron_plate":2}),
        "bar_feed_cradle": Counter({"veilmatics:precision_bearing":2,"veilmatics:iron_plate":2,"veilmatics:plant_frame":1}),
        "boring_bar_guide": Counter({"veilmatics:precision_bearing":1,"veilmatics:iron_plate":2,"veilmatics:fluid_pipe":1,"veilmatics:shaft":1}),
        "copying_stop": Counter({"veilmatics:iron_plate":1,"veilmatics:precision_bearing":1,"veilmatics:plant_frame":1,"veilmatics:shaft":1,"veilmatics:copper_strip":1}),
        "turning_tailstock": Counter({"veilmatics:shaft":1,"veilmatics:precision_bearing":1,"veilmatics:iron_plate":2,"veilmatics:steel_plate":1}),
        "beam_steady": Counter({"veilmatics:iron_plate":2,"veilmatics:precision_bearing":1,"veilmatics:steel_plate":1}),
        "twin_runway": Counter({"veilmatics:traverse_way":2,"veilmatics:steel_plate":1}),
        "portal_landing": Counter({"veilmatics:iron_plate":2,"veilmatics:steel_plate":2,"veilmatics:belt":1}),
        "machining_port": Counter({"veilmatics:iron_plate":2,"veilmatics:steel_plate":2,"veilmatics:precision_bearing":1}),
        "workholding_bed": Counter({"veilmatics:iron_plate":2,"veilmatics:steel_plate":2,"veilmatics:precision_bearing":1}),
        "portal_headstock": Counter({"veilmatics:electric_motor":1,"veilmatics:shaft":1,"veilmatics:precision_bearing":2}),
        "portal_spar": Counter({"veilmatics:steel_plate":2,"veilmatics:shaft":1}),
        "spindle_turnout": Counter({"veilmatics:traverse_way":1,"minecraft:piston":1,"minecraft:redstone":1}),
        "traverse_index": Counter({"veilmatics:steel_gear":1,"veilmatics:traverse_way":1,"veilmatics:precision_bearing":1}),
        "traverse_way": Counter({"veilmatics:steel_plate":2,"minecraft:iron_ingot":1,"veilmatics:precision_bearing":1}),
        "pipe_vise": Counter({"veilmatics:iron_plate":2,"veilmatics:steel_plate":1,"veilmatics:workholding_bed":1}),
        "rotary_fixture": Counter({"veilmatics:precision_bearing":2,"veilmatics:steel_gear":1,"veilmatics:workholding_bed":1}),
        "profile_spindle": Counter({"veilmatics:shaft":1,"veilmatics:steel_plate":1,"veilmatics:precision_bearing":1,"veilmatics:steel_gear":1,"minecraft:iron_ingot":1}),
        "boring_slide": Counter({"veilmatics:shaft":1,"veilmatics:steel_plate":1,"veilmatics:precision_bearing":1,"veilmatics:steel_gear":1}),
        "gear_lathe": Counter({"veilmatics:precision_bearing": 2, "veilmatics:shaft": 1, "veilmatics:steel_plate": 2,
                               "veilmatics:power_cable": 1, "veilmatics:copper_strip": 2, "veilmatics:electric_motor": 1}),
        "indexing_head": Counter({"veilmatics:steel_plate": 1, "veilmatics:precision_bearing": 1,
                                  "veilmatics:shaft": 2, "veilmatics:copper_strip": 1}),
        "wire_mill": Counter({"minecraft:copper_ingot": 2, "veilmatics:shaft": 2, "veilmatics:steel_plate": 2,
                              "veilmatics:power_cable": 1, "veilmatics:iron_plate": 2}),
        "shaft_alternator": Counter({"veilmatics:iron_plate":2,"veilmatics:steel_plate":2,"veilmatics:motor_coil":1,"veilmatics:precision_bearing":1,"veilmatics:shaft":1}),
        "rotor_bed": Counter({"veilmatics:steel_plate":2,"veilmatics:precision_bearing":1,"veilmatics:shaft":1,"veilmatics:iron_plate":1}),
        "inertia_spindle": Counter({"veilmatics:precision_bearing": 1, "veilmatics:steel_plate": 2, "veilmatics:electric_motor": 1, "minecraft:iron_ingot": 2, "veilmatics:machine_casing": 1}),
        "pressure_shell": Counter({"veilmatics:curved_steel_panel":3, "veilmatics:copper_strip":2}),
        "pressure_manway": Counter({"veilmatics:curved_steel_panel":2, "veilmatics:rolled_steel_sleeve":1, "minecraft:glass":1, "veilmatics:iron_plate":1}),
        "air_manifold": Counter({'veilmatics:fluid_pipe': 2, 'veilmatics:copper_strip': 2, 'veilmatics:steel_plate': 2}),
        "air_receiver": Counter({'veilmatics:steel_plate': 2, 'minecraft:glass': 2, 'veilmatics:fluid_pipe': 1}),
        "piston_compressor": Counter({'veilmatics:copper_strip': 1, 'minecraft:piston': 2, 'veilmatics:precision_bearing': 1, 'veilmatics:shaft': 1, 'veilmatics:steel_plate': 2}),
        "air_expander": Counter({'veilmatics:fluid_pipe': 1, 'minecraft:piston': 1, 'veilmatics:shaft': 1, 'veilmatics:precision_bearing': 1, 'veilmatics:steel_plate': 1, 'veilmatics:copper_strip': 1}),
        "air_priority_valve": Counter({"minecraft:redstone":1,"veilmatics:copper_strip":3,"veilmatics:fluid_pipe":1,"veilmatics:steel_plate":1}),
        "air_bottle_dock": Counter({'veilmatics:empty_canister': 1, 'veilmatics:copper_strip': 1, 'veilmatics:belt': 1, 'veilmatics:fluid_pipe': 1, 'veilmatics:steel_plate': 2}),
        "crosshead_pump": Counter({"veilmatics:fluid_pipe":2,"veilmatics:copper_strip":1,"veilmatics:precision_bearing":1,"minecraft:piston":1,"veilmatics:steel_plate":2}),
        "wheel_bearing": Counter({'veilmatics:iron_plate': 1, 'veilmatics:shaft': 2, 'veilmatics:precision_bearing': 1, 'veilmatics:plant_frame': 1}),
        "wheel_axle": Counter({'veilmatics:steel_plate': 2, 'veilmatics:shaft': 3}),
        "wheel_spoke": Counter({'veilmatics:iron_plate': 2, '#minecraft:planks': 1}),
        "wheel_bucket": Counter({'veilmatics:copper_strip': 2, 'veilmatics:iron_plate': 3, '#minecraft:planks': 1}),
        "wheel_nozzle": Counter({'veilmatics:fluid_pipe': 1, 'veilmatics:copper_strip': 1, 'veilmatics:iron_plate': 2}),
        "wheel_tailrace": Counter({'veilmatics:iron_plate': 2, '#minecraft:planks': 2, 'veilmatics:fluid_pipe': 1}),
        "wheel_shaft_end": Counter({'veilmatics:shaft': 1, 'veilmatics:iron_plate': 2, 'veilmatics:precision_bearing': 1, 'veilmatics:plant_frame': 1}),
        'quench_hook': Counter({'veilmatics:steel_gear': 1, 'veilmatics:precision_bearing': 1, 'veilmatics:electric_motor': 1, 'veilmatics:shaft': 1, 'veilmatics:copper_strip': 1, 'veilmatics:plant_frame': 1}),
        'quench_rail': Counter({'veilmatics:steel_plate': 4, 'veilmatics:shaft': 1}),
        'forge_pickup': Counter({'veilmatics:precision_bearing': 2, 'veilmatics:copper_strip': 2, 'veilmatics:plant_frame': 1, 'veilmatics:steel_plate': 1}),
        'quench_drain': Counter({'veilmatics:steel_plate': 2, 'veilmatics:copper_strip': 2, 'veilmatics:fluid_pipe': 1}),
        'hearth_charger': Counter({'veilmatics:steel_plate': 2, 'veilmatics:precision_bearing': 1, 'veilmatics:shaft': 2, 'veilmatics:steel_gear': 1, 'veilmatics:electric_motor': 1}),
        'walking_hearth': Counter({'minecraft:brick': 3, 'veilmatics:steel_plate': 2}),
        'hearth_firebox': Counter({'veilmatics:iron_plate': 2, 'minecraft:brick': 3, 'minecraft:furnace': 1, 'veilmatics:steel_plate': 1}),
        'soak_arch': Counter({'minecraft:brick': 3, 'veilmatics:iron_plate': 2}),
        'hearth_exit': Counter({'veilmatics:steel_plate': 3, 'veilmatics:shaft': 2, 'veilmatics:precision_bearing': 1}),
        'hearth_lift': Counter({'veilmatics:precision_bearing': 2, 'veilmatics:steel_plate': 2, 'veilmatics:walking_hearth': 1, 'veilmatics:shaft': 1}),
        'field_contactor': Counter({'veilmatics:copper_wire':1,'minecraft:redstone':2,'veilmatics:return_yoke':1}),
        'through_bearing': Counter({'veilmatics:precision_bearing':2,'veilmatics:shaft':1,'veilmatics:dynamo_tail_bearing':1}),
        'forge_rope_drum': Counter({'veilmatics:precision_bearing': 2, 'minecraft:iron_chain': 1, 'veilmatics:shaft': 1, 'veilmatics:steel_plate': 1}),
        'forge_running_block': Counter({'minecraft:iron_chain': 2, 'veilmatics:steel_gear': 1, 'veilmatics:shaft': 1}),
        'dynamo_bearing': Counter({'veilmatics:steel_plate': 4, 'veilmatics:precision_bearing': 2, 'veilmatics:shaft': 1, 'veilmatics:motor_coil': 1, 'minecraft:copper_ingot': 1}),
        'armature_stack': Counter({'veilmatics:iron_plate': 4, 'veilmatics:copper_strip': 2, 'veilmatics:precision_bearing': 2, 'veilmatics:shaft': 1}),
        'armature_cheek': Counter({'veilmatics:copper_strip': 1, 'veilmatics:iron_plate': 1, 'veilmatics:steel_plate': 2, 'minecraft:iron_ingot': 1}),
        'dynamo_tail_bearing': Counter({'veilmatics:precision_bearing': 1, 'veilmatics:steel_plate': 4, 'veilmatics:shaft': 1}),
        'field_pole': Counter({'veilmatics:iron_plate': 3, 'veilmatics:steel_plate': 2}),
        'return_yoke': Counter({'veilmatics:iron_plate': 2, 'veilmatics:steel_plate': 2}),
        'wound_yoke': Counter({'veilmatics:motor_coil': 4, 'veilmatics:return_yoke': 1}),
        'dynamo_brush': Counter({'veilmatics:copper_strip': 2, 'minecraft:charcoal': 1, 'veilmatics:iron_plate': 2, 'veilmatics:power_cable': 1}),
        'quench_trough': Counter({'veilmatics:iron_plate': 2, 'veilmatics:steel_plate': 2, 'veilmatics:copper_strip': 1}),
        'quench_manifold': Counter({'veilmatics:copper_strip': 2, 'veilmatics:fluid_pipe': 2, 'veilmatics:shaft': 1, 'veilmatics:plant_frame': 1}),
        'quench_apron': Counter({'veilmatics:copper_strip': 1, 'veilmatics:steel_plate': 2, 'veilmatics:plant_frame': 2}),
        'forming_die_from_mandrel': Counter({'veilmatics:hardened_mandrel': 1, 'veilmatics:iron_plate': 2}),
        'roll_from_mandrel': Counter({'veilmatics:steel_plate': 4, 'veilmatics:hardened_mandrel': 1}),
        'bearing_from_race': Counter({'veilmatics:copper_strip': 2, 'veilmatics:hardened_race': 1, 'veilmatics:shaft': 1}),
        'rim_from_race': Counter({'veilmatics:hardened_race': 1, 'veilmatics:steel_plate': 1, 'veilmatics:copper_strip': 1}),
        'forge_hoist': Counter({'veilmatics:precision_bearing': 1, 'veilmatics:electric_motor': 1, 'veilmatics:steel_gear': 1, 'veilmatics:shaft': 1, 'veilmatics:plant_frame': 1}),
        'forge_upright': Counter({'veilmatics:steel_plate': 2, 'veilmatics:plant_frame': 1}),
        'forge_crossbeam': Counter({'veilmatics:steel_plate': 2, 'veilmatics:plant_frame': 1, 'veilmatics:shaft': 1}),
        'hammer_tup': Counter({'minecraft:iron_ingot': 3, 'veilmatics:steel_plate': 2}),
        'swage_anvil': Counter({'veilmatics:steel_plate': 3, 'veilmatics:machine_casing': 1, 'minecraft:iron_ingot': 1}),
        'ring_fuller': Counter({'veilmatics:rolled_steel_sleeve': 1, 'veilmatics:steel_plate': 1, 'minecraft:iron_ingot': 1, 'veilmatics:plant_frame': 1}),
        'forge_hearth': Counter({'veilmatics:steel_plate': 1, 'minecraft:brick': 2, 'minecraft:charcoal': 1, 'veilmatics:plant_frame': 1}),
        'capstan_from_forging': Counter({'veilmatics:precision_bearing': 1, 'veilmatics:stepped_shaft': 1, 'veilmatics:machine_casing': 1, 'minecraft:iron_ingot': 1}),
        'main_bearing_from_forging': Counter({'veilmatics:precision_bearing': 1, 'veilmatics:stepped_shaft': 1, 'veilmatics:plant_frame': 1}),
        'rim_from_forging': Counter({'veilmatics:forged_ring': 1, 'veilmatics:copper_strip': 1}),
        'bull_wheel_from_forging': Counter({'veilmatics:steel_gear': 1, 'veilmatics:forged_ring': 1, 'veilmatics:precision_bearing': 1}),
        'roll_bender': Counter({'veilmatics:steel_plate': 2, 'veilmatics:electric_motor': 1, 'veilmatics:precision_bearing': 1, 'veilmatics:shaft': 1, 'veilmatics:plant_frame': 1}),
        'bending_roll': Counter({'veilmatics:steel_plate': 6, 'veilmatics:shaft': 3}),
        'roll_chock': Counter({'veilmatics:precision_bearing': 1, 'veilmatics:iron_plate': 2, 'veilmatics:steel_plate': 1, 'veilmatics:plant_frame': 1}),
        'screwdown_chock': Counter({'veilmatics:shaft': 1, 'veilmatics:steel_plate': 2, 'veilmatics:precision_bearing': 1, 'veilmatics:plant_frame': 1}),
        'sheet_feed_table': Counter({'veilmatics:iron_plate': 2, 'veilmatics:shaft': 1, 'veilmatics:copper_strip': 1, 'veilmatics:plant_frame': 1}),
        'sheet_takeoff_table': Counter({'veilmatics:copper_strip': 1, 'veilmatics:iron_plate': 2, 'veilmatics:shaft': 1, 'veilmatics:plant_frame': 1}),
        'receiver_from_panels': Counter({'veilmatics:curved_steel_panel': 2, 'minecraft:glass': 2, 'veilmatics:fluid_pipe': 1}),
        'boiler_from_panels': Counter({'veilmatics:copper_strip': 2, 'veilmatics:curved_steel_panel': 2, 'veilmatics:plant_frame': 1}),
        'duct_from_sleeve': Counter({'minecraft:calcite': 2, 'veilmatics:fluid_pipe': 2, 'veilmatics:rolled_steel_sleeve': 1}),
        'cylinder_from_sleeve': Counter({'minecraft:piston': 1, 'veilmatics:copper_strip': 2, 'veilmatics:rolled_steel_sleeve': 1, 'veilmatics:steam_duct': 1}),
        "engine_main_bearing": Counter({'veilmatics:precision_bearing': 1, 'veilmatics:shaft': 2, 'veilmatics:plant_frame': 1, 'veilmatics:steel_plate': 1}),
        "engine_crank_throw": Counter({'veilmatics:shaft': 2, 'veilmatics:precision_bearing': 1, 'veilmatics:steel_plate': 2}),
        "crosshead_guide": Counter({'veilmatics:steel_plate': 4, 'veilmatics:plant_frame': 1}),
        "power_cylinder": Counter({'veilmatics:copper_strip': 2, 'minecraft:piston': 1, 'veilmatics:steel_plate': 3, 'veilmatics:steam_duct': 1}),
        "engine_steam_chest": Counter({'veilmatics:steam_duct': 2, 'veilmatics:copper_strip': 3, 'veilmatics:steel_plate': 1}),
        "engine_exhaust_hood": Counter({'veilmatics:steam_duct': 3, 'veilmatics:copper_strip': 2, 'veilmatics:steel_plate': 1}),
        "engine_output_bearing": Counter({'veilmatics:shaft': 1, 'veilmatics:precision_bearing': 2, 'veilmatics:steel_plate': 1, 'veilmatics:plant_frame': 1}),
        "gearbox_inlet": Counter({'veilmatics:precision_bearing': 1, 'veilmatics:shaft': 1, 'veilmatics:steel_gear': 1, 'veilmatics:steel_plate': 1, 'minecraft:iron_ingot': 1}),
        "line_pulley": Counter({'veilmatics:iron_plate': 4, 'veilmatics:precision_bearing': 1, 'veilmatics:shaft': 1}),
        "belt_take_up": Counter({'minecraft:white_wool': 5, 'veilmatics:line_pulley': 1, 'veilmatics:steel_plate': 2}),
        "gearbox_selector": Counter({"veilmatics:precision_bearing":1,"veilmatics:steel_plate":2,"veilmatics:gearbox_takeoff":1,"veilmatics:copper_strip":1}),
        "gearbox_takeoff": Counter({'veilmatics:copper_strip': 1, 'veilmatics:steel_plate': 1, 'veilmatics:steel_gear': 1, 'veilmatics:precision_bearing': 1, 'veilmatics:shaft': 1, 'minecraft:iron_ingot': 1}),
        "pinion_wheel": Counter({'veilmatics:steel_gear': 1, 'veilmatics:precision_bearing': 1, 'veilmatics:shaft': 1, 'minecraft:iron_ingot': 1}),
        "bull_wheel": Counter({'veilmatics:steel_gear': 3, 'veilmatics:precision_bearing': 1, 'veilmatics:steel_plate': 1}),
        "line_shaft_post": Counter({'veilmatics:shaft': 2, 'veilmatics:precision_bearing': 1}),
        "flywheel_axle": Counter({"veilmatics:shaft": 2, "veilmatics:precision_bearing": 1}),
        "flywheel_spoke": Counter({"minecraft:iron_ingot": 2, "veilmatics:steel_plate": 1}),
        "flywheel_rim": Counter({"veilmatics:steel_plate": 2, "minecraft:iron_ingot": 1, "veilmatics:copper_strip": 1}),
        "flywheel_clutch": Counter({"veilmatics:precision_bearing": 1, "veilmatics:shaft": 1, "veilmatics:copper_strip": 1, "veilmatics:steel_plate": 1, "minecraft:iron_ingot": 1}),
        "switchboard": Counter({"veilmatics:power_cable": 1, "minecraft:redstone": 1, "veilmatics:motor_coil": 1, "veilmatics:plant_frame": 1, "veilmatics:iron_plate": 4}),
        "incoming_feeder": Counter({"veilmatics:iron_plate": 2, "minecraft:iron_ingot": 1, "veilmatics:power_cable": 2, "veilmatics:plant_frame": 1}),
        "outgoing_feeder": Counter({"minecraft:redstone": 1, "minecraft:iron_ingot": 1, "veilmatics:power_cable": 2, "veilmatics:plant_frame": 1, "veilmatics:iron_plate": 1}),
        "bus_winding": Counter({"veilmatics:copper_wire": 2, "minecraft:copper_ingot": 2, "veilmatics:motor_coil": 2, "veilmatics:plant_frame": 1}),
        "storage_bay": Counter({"veilmatics:iron_plate": 2, "veilmatics:capacitor_bank": 2, "veilmatics:plant_frame": 1}),
        "wind_mast": Counter({"minecraft:iron_nugget":4,"veilmatics:copper_wire":1,"veilmatics:steel_plate":1}),
        "wind_foot": Counter({"veilmatics:wind_mast":1,"minecraft:copper_ingot":2,"veilmatics:motor_coil":1,"veilmatics:iron_plate":3}),
        "rotor_takeoff": Counter({"veilmatics:steel_gear":1,"veilmatics:shaft":1,"veilmatics:precision_bearing":1,"veilmatics:iron_plate":2}),
        "field_coil": Counter({"veilmatics:copper_wire":1,"minecraft:copper_ingot":2,"veilmatics:motor_coil":1,"veilmatics:iron_plate":1}),
        "strip_payoff": Counter({"veilmatics:iron_plate": 4, "minecraft:copper_ingot": 2, "veilmatics:shaft": 1}),
        "winding_head": Counter({"veilmatics:iron_plate": 2, "veilmatics:copper_wire": 1, "veilmatics:shaft": 1}),
        "cable_from_wire": Counter({"veilmatics:copper_wire": 4, "veilmatics:iron_plate": 1}),
        "motor_from_coil": Counter({"veilmatics:steel_plate": 2, "veilmatics:power_cable": 1,
                                    "veilmatics:motor_coil": 2, "veilmatics:shaft": 1}),
        "cable_from_strip": Counter({"veilmatics:copper_strip": 1, "veilmatics:iron_plate": 1}),
        "blueprint_bench": Counter({"minecraft:copper_ingot": 2, "minecraft:paper": 1, "veilmatics:shaft": 2,
                                    "veilmatics:transfer_tray": 1, "veilmatics:iron_plate": 2, "minecraft:crafting_table": 1}),
        "motor_from_windings": Counter({"veilmatics:steel_plate": 2, "minecraft:redstone": 1,
                                        "minecraft:copper_ingot": 2, "veilmatics:shaft": 1,
                                        "veilmatics:power_cable": 3}),
        "sampler_from_lens": Counter({"veilmatics:moon_lens": 1, "veilmatics:steel_plate": 1,
                                      "minecraft:copper_ingot": 3}),
        "steam_engine": Counter({"veilmatics:steel_plate": 2, "veilmatics:steam_duct": 1, "minecraft:piston": 2,
                                 "veilmatics:shaft": 1, "minecraft:copper_ingot": 3}),
        "steam_drum": Counter({"veilmatics:steel_plate": 4, "veilmatics:steam_duct": 1, "minecraft:piston": 1,
                               "minecraft:cauldron": 1, "minecraft:copper_ingot": 2}),
        "steam_duct": Counter({"veilmatics:fluid_pipe": 3, "veilmatics:steel_plate": 2, "minecraft:calcite": 2}),
        "return_casing": Counter({"veilmatics:steel_plate": 2, "veilmatics:steam_duct": 2, "veilmatics:copper_strip": 2}),
        "draft_stack": Counter({"veilmatics:steel_plate": 4, "veilmatics:steam_duct": 1, "veilmatics:copper_strip": 2}),
        "isolation_frame": Counter({"veilmatics:plant_frame":1, "minecraft:glass":1, "veilmatics:copper_strip":1}),
        "plant_frame": Counter({"veilmatics:steel_plate": 4, "veilmatics:machine_casing": 1}),
        "steam_condenser": Counter({"veilmatics:plant_frame":2, "veilmatics:copper_strip":2, "veilmatics:steam_drum":1}),
        "condenser_receiver": Counter({"veilmatics:plant_frame":2, "veilmatics:copper_strip":2, "veilmatics:steam_duct":1}),
        "condenser_fins": Counter({"veilmatics:plant_frame":2, "veilmatics:copper_strip":2, "minecraft:iron_trapdoor":1}),
        "condenser_drain": Counter({"veilmatics:plant_frame":2, "veilmatics:copper_strip":2, "veilmatics:fluid_pipe":1}),
        "steam_reservoir": Counter({"veilmatics:plant_frame": 2, "veilmatics:copper_strip":2, "veilmatics:steam_drum":1, "veilmatics:steel_plate":2}),
        "steam_vessel": Counter({"veilmatics:plant_frame":2, "veilmatics:copper_strip":2, "veilmatics:steel_plate":1}),
        "steam_receiver": Counter({"veilmatics:plant_frame":2, "veilmatics:copper_strip":3, "veilmatics:steam_duct":1}),
        "steam_header": Counter({"veilmatics:plant_frame":2, "veilmatics:steel_plate":2, "veilmatics:steam_duct":1}),
        "penstock": Counter({"veilmatics:fluid_pipe": 2, "minecraft:copper_ingot": 2, "veilmatics:iron_plate": 1}),
        "saddle_pipe": Counter({"veilmatics:fluid_pipe": 3, "minecraft:copper_ingot": 1, "veilmatics:iron_plate": 1}),
        "rain_crown": Counter({"veilmatics:fluid_pipe": 1, "veilmatics:iron_plate": 1,
                               "minecraft:glass": 2, "minecraft:copper_ingot": 3}),
        "rain_trough": Counter({"veilmatics:iron_plate": 3, "minecraft:copper_ingot": 2}),
        "cistern_valve": Counter({"minecraft:copper_ingot": 2, "veilmatics:fluid_pipe": 2, "veilmatics:silica_plate": 1}),
        "cistern": Counter({"veilmatics:steel_plate": 4, "veilmatics:fluid_pipe": 2,
                             "minecraft:glass": 2, "veilmatics:silica_plate": 1}),
        "riser_glass": Counter({"veilmatics:iron_plate": 4, "veilmatics:fluid_pipe": 2, "minecraft:glass": 2}),
        "spill_weir": Counter({"veilmatics:fluid_pipe": 3, "minecraft:copper_ingot": 1,
                                "veilmatics:iron_plate": 2, "minecraft:iron_trapdoor": 1}),
        "head_runner": Counter({"veilmatics:water_wheel": 1, "veilmatics:fluid_pipe": 2,
                                "veilmatics:iron_plate": 2, "veilmatics:power_cable": 1, "minecraft:redstone": 1}),
        "wet_tower": Counter({"minecraft:iron_trapdoor": 1, "veilmatics:fluid_pipe": 1,
                              "minecraft:copper_ingot": 2, "veilmatics:iron_plate": 2}),
        "recuperator": Counter({"veilmatics:heat_bridge": 1, "veilmatics:fluid_pipe": 2,
                                 "minecraft:copper_ingot": 4, "minecraft:calcite": 2}),
        "stacker": Counter({"veilmatics:mechanical_lift": 2, "veilmatics:shaft": 2,
                            "veilmatics:arcane_chip": 1, "veilmatics:steel_plate": 2}),
        "pallet_rack": Counter({"minecraft:barrel": 2, "veilmatics:shaft": 2,
                                "veilmatics:iron_plate": 2, "veilmatics:steel_plate": 1}),
        "crane_indexer": Counter({"minecraft:redstone_torch": 1, "minecraft:copper_ingot": 2,
                                  "veilmatics:shaft": 1, "veilmatics:iron_plate": 1}),
        "crane_stop": Counter({"minecraft:glass": 1, "minecraft:copper_ingot": 2,
                               "veilmatics:stock_sensor": 1, "veilmatics:iron_plate": 1}),
        "moon_post": Counter({"veilmatics:arcane_chip": 1, "veilmatics:moon_steel": 2,
                              "veilmatics:steel_plate": 2, "minecraft:glass": 1, "minecraft:amethyst_shard": 2,
                              "veilmatics:etched_crystal": 1}),
        "prism_mirror": Counter({"minecraft:amethyst_shard": 1, "minecraft:glass": 2,
                                  "veilmatics:moon_steel": 2, "veilmatics:etched_crystal": 1}),
        "prism_selector": Counter({"veilmatics:prism_mirror": 1, "minecraft:comparator": 1, "veilmatics:moon_steel": 2}),
        "moon_carousel": Counter({"veilmatics:moon_steel": 1, "minecraft:copper_ingot": 2,
                                  "veilmatics:iron_plate": 2, "veilmatics:shaft": 1, "minecraft:glass": 2}),
        "return_casing_from_bearing": Counter({"veilmatics:steel_plate": 2, "veilmatics:copper_strip": 2,
                                                 "veilmatics:fluid_pipe": 2, "veilmatics:precision_bearing": 1}),
        "moon_lens_from_substrates": Counter({"veilmatics:moon_steel": 1, "veilmatics:copper_strip": 2,
                                               "veilmatics:silica_plate": 2, "minecraft:amethyst_shard": 1}),
        "crystal_bed": Counter({"minecraft:glass": 2, "minecraft:amethyst_shard": 1,
                                 "veilmatics:copper_strip": 2, "veilmatics:silica_plate": 1, "veilmatics:iron_plate": 1}),
        "coppice_bed": Counter({"minecraft:oak_sapling": 1, "minecraft:dirt": 1,
                                 "veilmatics:copper_strip": 2, "veilmatics:fluid_pipe": 1}),
        "coppice_mill": Counter({"veilmatics:steel_plate": 2, "veilmatics:precision_bearing": 1,
                                  "veilmatics:copper_strip": 2, "veilmatics:shaft": 1, "veilmatics:fluid_pipe": 1}),
        "wash_gallery": Counter({"veilmatics:iron_plate": 2, "veilmatics:copper_strip": 2,
                                  "veilmatics:fluid_pipe": 1}),
        "waterworks_core": Counter({"veilmatics:copper_strip": 1, "minecraft:glass": 2, "veilmatics:surge_tank": 1, "veilmatics:control_circuit": 1}),
        "vessel_chamber": Counter({"veilmatics:iron_plate": 6, "veilmatics:fluid_pipe": 2}),
        "vessel_glass": Counter({"minecraft:glass": 4, "veilmatics:vessel_chamber": 1}),
        "shore_intake": Counter({"minecraft:iron_bars":3,"veilmatics:iron_plate":1,"veilmatics:fluid_pipe":2,"veilmatics:copper_strip":1}),
        "carbon_filter": Counter({"minecraft:iron_ingot":2,"minecraft:iron_bars":1,"minecraft:sand":2,"minecraft:charcoal":1,"veilmatics:fluid_pipe":1}),
        "ion_column": Counter({"veilmatics:copper_strip":2,"minecraft:glass":2,"veilmatics:fluid_pipe":2,"veilmatics:arcane_chip":1}),
        "rinse_head": Counter({"veilmatics:control_circuit":1,"veilmatics:steel_plate":2,"minecraft:copper_ingot":2,"veilmatics:fluid_pipe":1}),
        "dew_chiller": Counter({"veilmatics:fluid_pipe":1,"veilmatics:steel_plate":2,"veilmatics:electric_motor":1,"veilmatics:shaft":1}),
        "dew_coil": Counter({"veilmatics:copper_strip":4,"veilmatics:fluid_pipe":2,"minecraft:iron_bars":1}),
        "vessel_impeller": Counter({"veilmatics:control_circuit": 1, "minecraft:copper_ingot": 2, "veilmatics:shaft": 1, "veilmatics:fluid_pipe": 1}),
        "well_head": Counter({"minecraft:lever":1,"minecraft:stick":1,"#minecraft:planks":2,"minecraft:barrel":1,"minecraft:copper_ingot":1}),
        "well_recharge": Counter({"minecraft:iron_ingot":1,"minecraft:sand":2,"minecraft:barrel":1,"minecraft:copper_ingot":1}),
        "well_screen": Counter({"minecraft:stick":4,"minecraft:copper_nugget":1,"minecraft:gravel":1}),
        "vessel_port": Counter({"veilmatics:copper_strip": 2, "veilmatics:fluid_pipe": 2, "veilmatics:iron_plate": 1}),
        "makeup_valve": Counter({"veilmatics:copper_strip": 1, "veilmatics:control_circuit": 1,
                                 "veilmatics:fluid_pipe": 1}),
        "reflux_still": Counter({"veilmatics:copper_strip": 2, "veilmatics:fluid_pipe": 1,
                                  "veilmatics:shaft": 2, "veilmatics:control_circuit": 1,
                                  "veilmatics:steel_plate": 2, "veilmatics:power_cable": 1}),
        "plating_bath": Counter({"veilmatics:copper_strip": 2, "veilmatics:fluid_pipe": 1,
                                  "veilmatics:silica_plate": 2, "veilmatics:control_circuit": 1,
                                  "veilmatics:steel_plate": 2, "veilmatics:power_cable": 1}),
        "crystal_retort": Counter({"veilmatics:steel_plate": 2, "veilmatics:fluid_pipe": 1,
                                    "minecraft:glass": 2, "veilmatics:etched_crystal": 1,
                                    "minecraft:copper_ingot": 2, "veilmatics:power_cable": 1}),
        "moon_lens": Counter({"veilmatics:moon_steel": 1, "minecraft:copper_ingot": 2,
                                "minecraft:amethyst_shard": 1, "minecraft:glass": 2}),
        "point_stand": Counter({"minecraft:lever": 1, "minecraft:redstone": 2, "veilmatics:etched_crystal": 1,
                                "minecraft:rail": 2, "veilmatics:steel_plate": 1}),
        "dispatch_mast": Counter({"veilmatics:control_circuit": 1, "veilmatics:shaft": 1,
                                  "veilmatics:steel_gear": 1, "veilmatics:copper_strip": 2}),
        "loading_yoke": Counter({"veilmatics:iron_plate": 2, "veilmatics:shaft": 1,
                                  "veilmatics:steel_gear": 1, "veilmatics:copper_strip": 2}),
        "wayside_loader": Counter({"veilmatics:shaft": 2, "veilmatics:control_circuit": 1,
                                    "veilmatics:steel_gear": 1, "veilmatics:power_cable": 1}),
        "shuttle_dock": Counter({"veilmatics:electric_motor": 1, "minecraft:rail": 2,
                                 "minecraft:hopper": 2, "veilmatics:steel_plate": 2, "veilmatics:shaft": 1}),
        "freight_hub": Counter({"veilmatics:transfer_tray": 1, "veilmatics:precision_bearing": 1,
                                "veilmatics:control_circuit": 1, "veilmatics:electric_motor": 1,
                                "veilmatics:machine_casing": 1}),
        "freight_gallery": Counter({"veilmatics:shaft": 2, "veilmatics:iron_plate": 3, "veilmatics:copper_strip": 1}),
        "empty_canister": Counter({"veilmatics:fluid_pipe": 1, "veilmatics:steel_plate": 2,
                                   "veilmatics:copper_strip": 2, "minecraft:glass": 1}),
        "bucket_dock": Counter({"veilmatics:fluid_pipe": 1, "veilmatics:precision_bearing": 1, "minecraft:bucket": 1,
                                "veilmatics:machine_casing": 1, "veilmatics:shaft": 1,
                                "veilmatics:control_circuit": 1, "veilmatics:power_cable": 1}),
        "restock_gauge": Counter({"veilmatics:steel_gear": 1, "veilmatics:control_circuit": 1,
                                  "veilmatics:demand_feeder": 1, "veilmatics:iron_plate": 1}),
        "freight_dispatcher": Counter({"veilmatics:precision_bearing": 2, "veilmatics:control_circuit": 1,
                                       "veilmatics:steel_plate": 2, "veilmatics:demand_feeder": 1, "veilmatics:rope_loader": 1}),
        "rope_loader": Counter({"veilmatics:transfer_tray": 1, "veilmatics:shaft": 2,
                               "minecraft:hopper": 1, "veilmatics:iron_plate": 2}),
        "rope_turn": Counter({"minecraft:rail": 2, "veilmatics:shaft": 2,
                               "minecraft:copper_ingot": 1, "veilmatics:iron_plate": 2}),
        "rope_mast": Counter({"veilmatics:pier_column": 2, "veilmatics:shaft": 1, "veilmatics:power_cable": 1}),
        "ropeway_station": Counter({"veilmatics:electric_motor": 1, "veilmatics:mechanical_lift": 2,
                                    "veilmatics:shaft": 1, "veilmatics:power_cable": 2, "veilmatics:steel_plate": 2}),
        "bridge_crane": Counter({"veilmatics:electric_motor": 1, "veilmatics:mechanical_lift": 1,
                                 "veilmatics:shaft": 1, "veilmatics:power_cable": 2, "veilmatics:steel_plate": 2}),
        "mill_floor": Counter({"minecraft:stone": 6, "veilmatics:iron_plate": 2}),
        "azimuth_tile": Counter({"veilmatics:mill_floor": 8, "minecraft:copper_ingot": 1}),
        "bay_panel": Counter({"veilmatics:mill_floor": 4, "veilmatics:steel_plate": 1}),
        "hoppers_from_casing": Counter({"veilmatics:iron_plate": 4, "veilmatics:machine_casing": 1,
                                       "veilmatics:steel_plate": 1}),
        "chest_minecart_from_bearings": Counter({"#minecraft:planks": 2, "veilmatics:iron_plate": 2,
                                                 "veilmatics:machine_casing": 1, "veilmatics:precision_bearing": 2,
                                                 "veilmatics:shaft": 1}),
        "barrel_from_rivets": Counter({"#minecraft:planks": 4, "minecraft:copper_nugget": 2}),
        "rails_from_steel": Counter({"veilmatics:steel_plate": 4, "#minecraft:planks": 2}),
        "powered_rails_from_induction": Counter({"minecraft:rail": 4, "veilmatics:copper_wire": 1,
                                                  "veilmatics:induction_specimen": 1, "minecraft:redstone": 1}),
        "detector_rails_from_circuit": Counter({"minecraft:rail": 2, "veilmatics:control_circuit": 1,
                                                 "minecraft:redstone": 1}),
        "ore_crusher_from_press": Counter({"veilmatics:mechanical_press": 1, "veilmatics:shaft": 1,
                                          "minecraft:flint": 2, "veilmatics:copper_strip": 1}),
        "roll_stand_from_press": Counter({"veilmatics:mechanical_press": 1, "veilmatics:shaft": 1,
                                         "veilmatics:steel_plate": 1, "veilmatics:electric_motor": 1}),
        "picker_from_gears": Counter({"veilmatics:power_cable": 1, "veilmatics:arcane_chip": 1, "veilmatics:steel_gear": 2,
                                        "veilmatics:iron_plate": 2, "veilmatics:shaft": 1, "veilmatics:transfer_tray": 2}),
        "clutch_from_gears": Counter({"veilmatics:steel_gear": 1, "veilmatics:iron_plate": 1, "minecraft:redstone": 1,
                                        "veilmatics:shaft": 2}),
        "elbow_from_gears": Counter({"veilmatics:steel_gear": 2, "veilmatics:iron_plate": 2, "veilmatics:shaft": 2}),
        "cell_dock_from_coil": Counter({"veilmatics:copper_wire": 2, "veilmatics:motor_coil": 1,
                                        "veilmatics:belt": 2, "veilmatics:shaft": 1,
                                        "veilmatics:steel_plate": 2, "veilmatics:etched_crystal": 1}),
        "cell_dock": Counter({"veilmatics:copper_strip": 2, "veilmatics:induction_specimen": 1,
                               "veilmatics:belt": 2, "veilmatics:shaft": 1,
                               "veilmatics:steel_plate": 2, "veilmatics:etched_crystal": 1}),
        "fuel_balancer": Counter({"veilmatics:iron_plate": 1, "veilmatics:shaft": 1, "veilmatics:precision_bearing": 1, "minecraft:copper_ingot": 1}),
        "surplus_coil": Counter({"veilmatics:motor_coil": 1, "veilmatics:moon_steel": 1,
                                 "veilmatics:power_cable": 1, "veilmatics:etched_crystal": 1}),
        "capacitor_tap": Counter({"veilmatics:copper_wire": 1, "veilmatics:motor_coil": 1,
                                 "veilmatics:power_cable": 1, "veilmatics:silica_plate": 2}),
        "capacitor_bank": Counter({"veilmatics:copper_wire": 4, "veilmatics:silica_plate": 2,
                                   "veilmatics:steel_plate": 2, "veilmatics:control_circuit": 1}),
        "cell_rack": Counter({"veilmatics:copper_strip": 2, "veilmatics:silica_plate": 2,
                               "veilmatics:moon_steel": 2, "veilmatics:induction_specimen": 1}),
        "canopy_optic": Counter({"minecraft:amethyst_shard": 2, "veilmatics:etched_crystal": 1,
                                "veilmatics:silica_plate": 2, "veilmatics:fluid_pipe": 1}),
        "phase_lens": Counter({"veilmatics:copper_strip": 2, "veilmatics:silica_plate": 1,
                               "veilmatics:moon_steel": 2, "veilmatics:control_circuit": 1,
                               "veilmatics:iron_plate": 1}),
        "sample_track": Counter({"veilmatics:steel_plate": 2, "veilmatics:precision_bearing": 1,
                                  "veilmatics:copper_strip": 2, "veilmatics:shaft": 1}),
        "sample_carousel": Counter({"veilmatics:steel_plate": 2, "veilmatics:belt": 2,
                                     "veilmatics:machine_casing": 1, "veilmatics:control_circuit": 1,
                                     "veilmatics:precision_bearing": 1}),
        "industrial_analyzer": Counter({"veilmatics:iron_plate": 2, "minecraft:glass": 1,
                                        "veilmatics:shaft": 1, "minecraft:crafting_table": 1,
                                        "veilmatics:power_cable": 1, "minecraft:redstone": 1}),
        "pier_column": Counter({"veilmatics:steel_plate": 3, "veilmatics:shaft": 2}),
        "gallery_truss": Counter({"veilmatics:shaft": 6, "veilmatics:steel_plate": 1}),
        "gallery_steps": Counter({"veilmatics:service_deck": 6}),
        "service_deck": Counter({"veilmatics:shaft": 3, "veilmatics:steel_plate": 2}),
        "guard_rail": Counter({"veilmatics:shaft": 3, "veilmatics:steel_plate": 1, "minecraft:copper_ingot": 2}),
        "twin_outfeed": Counter({"veilmatics:transfer_tray": 2, "veilmatics:shaft": 1,
                                 "minecraft:copper_ingot": 2, "veilmatics:iron_plate": 2}),
        "freight_gate": Counter({"veilmatics:control_circuit": 1, "veilmatics:steel_plate": 1,
                                 "veilmatics:precision_bearing": 2, "veilmatics:belt": 1}),
        "merge_gate": Counter({"veilmatics:precision_bearing": 1, "veilmatics:iron_plate": 2,
                               "veilmatics:copper_strip": 1}),
        "sample_sorter": Counter({"veilmatics:spur_arm": 1, "veilmatics:control_circuit": 1, "minecraft:glass": 2}),
        "spur_arm": Counter({"veilmatics:transfer_tray": 1, "veilmatics:shaft": 1,
                             "minecraft:copper_ingot": 1, "veilmatics:iron_plate": 2}),
        "heron_lamp": Counter({"veilmatics:work_lamp": 1, "minecraft:comparator": 1, "veilmatics:shaft": 1,
                                "veilmatics:iron_plate": 1}),
        "work_lamp": Counter({"minecraft:copper_ingot": 1, "minecraft:glass": 2, "minecraft:redstone_torch": 1,
                              "veilmatics:etched_crystal": 1}),
        "rotary_gripper": Counter({"veilmatics:transfer_tray": 2, "veilmatics:iron_plate": 2,
                                   "veilmatics:shaft": 1, "veilmatics:moon_steel": 1, "veilmatics:arcane_chip": 1}),
        "shaft_elbow": Counter({"veilmatics:shaft": 2, "veilmatics:steel_plate": 1, "veilmatics:moon_drive": 1}),
        "shaft_fork": Counter({"veilmatics:shaft": 2, "veilmatics:steel_plate": 1, "veilmatics:shaft_clutch": 1,
                               "minecraft:redstone": 1}),
        "shaft_clutch": Counter({"veilmatics:shaft": 2, "veilmatics:steel_plate": 1, "veilmatics:moon_drive": 1,
                                "minecraft:redstone": 1}),
        "rock_condenser": Counter({"veilmatics:steel_plate": 2, "veilmatics:etched_crystal": 1,
                                  "minecraft:copper_ingot": 2, "minecraft:cauldron": 1,
                                  "minecraft:cobblestone": 2, "veilmatics:moon_drive": 1}),
        "resonant_flux": Counter(("veilmatics:arcane_chip", "veilmatics:steel_plate")),
        "pointed_dripstone_from_calcite": Counter(("veilmatics:resonant_flux", "minecraft:calcite", "minecraft:flint")),
        "scaffolding_from_shafts": Counter({"veilmatics:shaft": 6, "veilmatics:steel_plate": 1}),
        "crystal_pan": Counter({"veilmatics:steel_plate": 2, "veilmatics:fluid_pipe": 1, "minecraft:glass": 2,
                                "veilmatics:iron_plate": 1, "veilmatics:copper_strip": 1}),
        "hydro_hoist": Counter({"veilmatics:steel_plate": 2, "veilmatics:precision_bearing": 1,
                                 "veilmatics:fluid_pipe": 2, "veilmatics:machine_casing": 1,
                                 "veilmatics:copper_strip": 2, "veilmatics:electric_motor": 1}),
        "hoist_frame": Counter({"veilmatics:steel_plate": 4, "veilmatics:precision_bearing": 1,
                                 "veilmatics:shaft": 1, "veilmatics:copper_strip": 1}),
        "hoist_balance": Counter({"veilmatics:precision_bearing": 1, "veilmatics:iron_plate": 1,
                                  "veilmatics:copper_strip": 2, "veilmatics:shaft": 1}),
        "return_tray": Counter({"veilmatics:iron_plate": 2, "veilmatics:copper_strip": 2, "veilmatics:fluid_pipe": 1}),
        "recovery_sluice": Counter({"veilmatics:iron_plate": 1, "veilmatics:copper_strip": 2, "minecraft:iron_ingot": 1}),
        "charge_regenerator": Counter({"minecraft:brick":4,"veilmatics:copper_strip":2,"veilmatics:blast_stove":1}),
        "foundry_tuyere": Counter({"veilmatics:fluid_pipe": 2, "veilmatics:copper_strip": 2, "veilmatics:iron_blank": 1}),
        "induction_hearth": Counter({"veilmatics:steel_plate": 4, "veilmatics:induction_coil": 1, "veilmatics:machine_casing": 2, "veilmatics:blast_foundry": 1, "veilmatics:fluid_pipe": 1}),
        "melt_crucible": Counter({"minecraft:brick": 6, "veilmatics:steel_plate": 1, "veilmatics:iron_blank": 1}),
        "hearth_winding": Counter({"veilmatics:steel_plate": 4, "veilmatics:power_cable": 2, "veilmatics:motor_coil": 2}),
        "charge_hatch": Counter({"veilmatics:iron_plate": 2, "veilmatics:iron_blank": 2, "minecraft:hopper": 1}),
        "casting_tap": Counter({"minecraft:brick": 1, "veilmatics:iron_blank": 3, "veilmatics:steel_plate": 1}),
        "forming_die": Counter({"veilmatics:steel_plate": 1, "veilmatics:shaft": 1, "veilmatics:iron_plate": 2}),
        "crusher_roll": Counter({"veilmatics:iron_plate": 1, "minecraft:flint": 2, "veilmatics:shaft": 1, "minecraft:copper_ingot": 2}),
        "ore_crusher": Counter({"veilmatics:iron_plate": 2, "minecraft:flint": 2, "veilmatics:shaft": 2,
                                "minecraft:piston": 1, "veilmatics:copper_strip": 2}),
        **{f"{metal}_ingot_from_blasting_crushed_{metal}": Counter({f"veilmatics:crushed_{metal}": 1})
           for metal in ("iron", "copper")},
        **{f"{metal}_ingot_from_blasting_raw_{metal}_block": Counter({f"minecraft:raw_{metal}_block": 1})
           for metal in ("iron", "copper")},
    }
    expected_output["pressure_shell"] = ("veilmatics:pressure_shell", 12)
    expected_output["train_diffuser"] = ("veilmatics:train_diffuser", 2)
    expected_output["nursery_glazing"] = ("veilmatics:nursery_glazing", 2)
    expected_output["condensate_gutter"] = ("veilmatics:condensate_gutter", 2)
    bills["nursery_glazing"] = Counter({"minecraft:glass":3,"veilmatics:copper_strip":1})
    bills["mariculture_inlet"] = Counter({'minecraft:iron_bars': 2, 'minecraft:copper_ingot': 2, 'minecraft:iron_ingot': 1})
    bills["kelp_dropper"] = Counter({'minecraft:copper_nugget': 1, 'minecraft:white_wool': 1, 'minecraft:iron_nugget': 1})
    bills["culture_float"] = Counter({'#minecraft:wooden_slabs': 3, 'minecraft:white_wool': 2})
    bills["kelp_capstan"] = Counter({'#minecraft:planks': 2, 'minecraft:copper_ingot': 1, 'veilmatics:precision_bearing': 2, 'veilmatics:shaft': 1, 'veilmatics:steel_plate': 1})
    bills["nursery_lamp"] = Counter({"minecraft:iron_nugget":1,"minecraft:glass":2,"minecraft:redstone_torch":1,"veilmatics:power_cable":1})
    bills["condensate_gutter"] = Counter({"veilmatics:copper_strip":4,"veilmatics:fluid_pipe":1})
    expected_output["aqueduct"] = ("veilmatics:aqueduct", 4)
    expected_output["aqueduct_pier"] = ("veilmatics:aqueduct_pier", 2)
    expected_output["countercage_dock"] = ("veilmatics:countercage_dock", 2)
    expected_output["rail_fluid_riser"] = ("veilmatics:rail_fluid_riser", 2)
    bills.update({
        "rail_fluid_header": Counter({"veilmatics:steel_plate":2,"veilmatics:fluid_pipe":1,"veilmatics:plant_frame":2,"veilmatics:vessel_port":1}),
        "rail_fluid_riser": Counter({"veilmatics:iron_plate":2,"veilmatics:fluid_pipe":1}),
        "rail_fluid_coupler": Counter({"veilmatics:copper_strip":2,"veilmatics:steel_plate":1,"veilmatics:fluid_pipe":1}),
    })
    expected_output["rail_tank_cart"] = ("veilmatics:rail_tank_cart", 1)
    bills["rail_tank_cart"] = Counter({"veilmatics:steel_plate":2,"veilmatics:fluid_pipe":1,
                                        "veilmatics:vessel_chamber":2,"minecraft:minecart":1})
    bills["resonant_relay"] = Counter({"minecraft:glass":1,"veilmatics:copper_wire":2,"veilmatics:moon_lens":1,"veilmatics:plant_frame":1})
    bills["etching_transfer"] = Counter({"minecraft:glass":2,"veilmatics:copper_strip":2,"veilmatics:shaft":1,"veilmatics:plant_frame":1})
    shaped.add("rail_tank_cart")
    formed_cart = "rail_tank_cart_from_sleeves"
    bills[formed_cart] = Counter({"veilmatics:rolled_steel_sleeve": 2, "minecraft:glass": 1,
                                  "veilmatics:fluid_pipe": 2, "minecraft:minecart": 1})
    expected_output[formed_cart] = ("veilmatics:rail_tank_cart", 1)
    shaped.add(formed_cart)
    bills["geothermal_wellhead"] = Counter({"veilmatics:steel_plate": 2, "veilmatics:fluid_pipe": 2, "veilmatics:precision_bearing": 1, "minecraft:bucket": 1})
    bills["geothermal_casing"] = Counter({"veilmatics:iron_plate": 2, "veilmatics:fluid_pipe": 2})
    bills["bore_exchanger"] = Counter({"veilmatics:copper_strip": 3, "veilmatics:fluid_pipe": 2, "veilmatics:steel_plate": 1})
    bills["well_steam_valve"] = Counter({"veilmatics:steam_duct": 1, "veilmatics:precision_bearing": 1, "veilmatics:iron_plate": 1})
    bills["calcining_firebox"] = Counter({"veilmatics:iron_plate": 3, "minecraft:bricks": 3, "minecraft:furnace": 1})
    bills["kiln_draw_arch"] = Counter({"minecraft:bricks": 3, "veilmatics:iron_plate": 2})
    bills["kiln_charge_bell"] = Counter({"veilmatics:copper_strip": 2, "veilmatics:iron_plate": 3})
    bills["firing_course"] = Counter({"minecraft:brick": 4,"veilmatics:iron_plate":1})
    bills["wire_saw_drive"] = Counter({'veilmatics:steel_gear': 1, 'veilmatics:precision_bearing': 1, 'veilmatics:machine_casing': 1, 'veilmatics:shaft': 1, 'veilmatics:steel_plate': 1})
    bills["quarry_sheave"] = Counter({'veilmatics:iron_plate': 1, 'veilmatics:copper_strip': 2, 'veilmatics:shaft': 1, 'veilmatics:steel_plate': 1})
    bills["quarry_slide"] = Counter({'minecraft:iron_nugget': 4, 'veilmatics:steel_plate': 1})
    bills["kiln_drying_rack"]=Counter({"veilmatics:copper_strip":2,"minecraft:iron_bars":1,"minecraft:brick":2,"veilmatics:kiln_crossflue":1})
    bills['forming_wire'] = Counter({'veilmatics:copper_strip': 2, 'minecraft:iron_bars': 1, 'minecraft:stick': 2})
    bills['couch_roll'] = Counter({'veilmatics:iron_plate': 2, 'minecraft:white_wool': 1, 'veilmatics:copper_strip': 2, 'veilmatics:shaft': 1})
    bills["clay_washer"] = Counter({'veilmatics:shaft': 1, 'veilmatics:copper_strip': 2, 'minecraft:cauldron': 1, 'veilmatics:iron_plate': 1})
    bills["settling_bed"] = Counter({'minecraft:brick': 2, 'minecraft:smooth_stone_slab': 3})
    bills["filter_platen"] = Counter({'minecraft:iron_bars': 3, 'minecraft:stone_bricks': 2, 'veilmatics:fluid_pipe': 1})
    bills["clay_cutter"] = Counter({'veilmatics:copper_strip': 2, 'minecraft:shears': 1, 'veilmatics:iron_plate': 1})
    bills["lock_weighbridge"] = Counter({"minecraft:iron_nugget":2,"veilmatics:copper_strip":2,"minecraft:redstone_torch":1,"minecraft:smooth_stone_slab":1})
    bills["lock_return_dock"] = Counter({"veilmatics:shaft":2,"veilmatics:copper_strip":2,"veilmatics:lock_landing":1})
    bills["canal_lift"] = Counter({'veilmatics:shaft': 1, 'veilmatics:iron_plate': 2, 'veilmatics:fluid_pipe': 1, 'minecraft:barrel': 1})
    bills["lock_guide"] = Counter({'minecraft:iron_nugget': 4, 'minecraft:stone_bricks': 2, 'minecraft:stick': 1})
    bills["lock_landing"] = Counter({'veilmatics:copper_strip': 2, 'minecraft:smooth_stone_slab': 3, 'minecraft:stone_bricks': 2})
    bills["lock_sluice"] = Counter({'minecraft:stone_bricks': 2, 'veilmatics:copper_strip': 2, 'veilmatics:fluid_pipe': 1})
    bills["kiln_recuperator"] = Counter({"veilmatics:kiln_crossflue":1,"veilmatics:copper_strip":2,"minecraft:bricks":1,"veilmatics:iron_plate":1})
    bills["kiln_crossflue"] = Counter({"minecraft:brick": 4})
    bills["gangue_screen"] = Counter({"minecraft:iron_bars":2,"veilmatics:iron_plate":2,"minecraft:piston":1,"veilmatics:shaft":1})
    bills["seismic_recorder"] = Counter({"minecraft:paper":1,"veilmatics:iron_plate":2,"veilmatics:etched_crystal":1,"minecraft:redstone":1})
    bills["drop_hammer"] = Counter({"veilmatics:shaft":2,"minecraft:piston":1,"minecraft:iron_block":1,"veilmatics:iron_plate":1})
    bills["geophone"] = Counter({"minecraft:redstone":1,"minecraft:copper_ingot":2,"minecraft:amethyst_shard":1,"veilmatics:iron_plate":1})
    bills["countercage_dock"] = Counter({"veilmatics:iron_plate":3,"veilmatics:shaft":2,"veilmatics:precision_bearing":1})
    for wall in ("stockyard_apron","stockyard_revetment"):expected_output[wall]=("veilmatics:"+wall,4)
    expected_output["quarry_water_box"] = ("veilmatics:quarry_water_box", 2)
    bills["saw_runway"] = Counter({'minecraft:iron_bars': 2, 'veilmatics:iron_plate': 2, 'veilmatics:shaft': 1})
    bills["travelling_saw"] = Counter({'veilmatics:precision_bearing': 2, 'veilmatics:dressing_saw': 1, 'veilmatics:motor_coil': 1})
    bills["dressing_motor"] = Counter({'veilmatics:steel_plate': 2, 'veilmatics:shaft': 1, 'veilmatics:iron_plate': 2, 'veilmatics:motor_coil': 1})
    bills["dressing_bed"] = Counter({'minecraft:smooth_stone': 2, 'veilmatics:shaft': 2, 'veilmatics:iron_plate': 1})
    bills["dressing_saw"] = Counter({'veilmatics:iron_plate': 2, 'veilmatics:shaft': 1, 'minecraft:stonecutter': 1})
    bills["quarry_scraper_dock"] = Counter({"veilmatics:iron_plate":3,"veilmatics:shaft":2,"minecraft:hopper":1})
    bills["quarry_paving_rack"] = Counter({"veilmatics:iron_plate":5,"minecraft:stick":2,"veilmatics:shaft":1})
    expected_output["quarry_grade_post"] = ("veilmatics:quarry_grade_post", 2)
    bills["quarry_grade_post"] = Counter({"veilmatics:copper_strip":1,"minecraft:stick":1,"minecraft:smooth_stone_slab":3})
    bills["quarry_backfill_chute"] = Counter({"veilmatics:iron_plate":2,"minecraft:hopper":1,"veilmatics:shaft":1})
    bills["quarry_water_box"] = Counter({"veilmatics:fluid_pipe":2,"veilmatics:copper_strip":2,"veilmatics:iron_plate":1})
    bills["aggregate_stacker"] = Counter({'veilmatics:belt': 1, 'minecraft:hopper': 1, 'veilmatics:precision_bearing': 1, 'veilmatics:machine_casing': 1, 'veilmatics:shaft': 1, 'veilmatics:steel_plate': 1})
    bills["stockyard_apron"] = Counter({'veilmatics:iron_plate': 2, 'minecraft:smooth_stone': 2})
    bills["stockyard_revetment"] = Counter({'veilmatics:iron_plate': 1, 'minecraft:stone_bricks': 4, 'minecraft:iron_bars': 2})
    bills["toe_reclaimer"] = Counter({'veilmatics:belt': 1, 'minecraft:hopper': 1, 'veilmatics:shaft': 1, 'veilmatics:steel_gear': 1, 'veilmatics:steel_plate': 1})
    expected_output["stockyard_stackway"]=("veilmatics:stockyard_stackway",3)
    bills["stockyard_stackway"] = Counter({'veilmatics:iron_plate': 3, 'veilmatics:belt': 3})
    bills["stockyard_tripper"] = Counter({'minecraft:hopper': 2, 'veilmatics:copper_strip': 2, 'veilmatics:shaft': 1})
    bills["stockyard_draw_grate"]=Counter({"veilmatics:iron_plate":2,"minecraft:iron_bars":2,"minecraft:hopper":1,"veilmatics:stockyard_apron":1})
    bills["stockyard_spillway"]=Counter({"veilmatics:iron_plate":2,"minecraft:piston":1,"veilmatics:stockyard_revetment":1})
    bills["quarry_cross_slide"] = Counter({"veilmatics:steel_plate":2,"minecraft:iron_nugget":2,"veilmatics:shaft":1})
    expected_output["quarry_cross_slide"] = ("veilmatics:quarry_cross_slide", 2)
    expected_output["saw_runway"] = ("veilmatics:saw_runway",2)
    expected_output["quarry_slide"] = ("veilmatics:quarry_slide", 2)
    expected_output["mine_gallery"] = ("veilmatics:mine_gallery", 2)
    expected_output["plant_service_frame"] = ("veilmatics:plant_service_frame", 2)
    expected_output["warehouse_track"] = ("veilmatics:warehouse_track", 4)
    expected_output["etch_gantry_rail"] = ("veilmatics:etch_gantry_rail", 2)
    bills["etch_gantry_rail"] = Counter({"veilmatics:steel_plate":2,"veilmatics:precision_bearing":1,"veilmatics:copper_strip":2})
    expected_output["analysis_bus"] = ("veilmatics:analysis_bus", 4)
    bills["warehouse_track"] = Counter({"veilmatics:steel_plate":4,"veilmatics:iron_plate":2,"veilmatics:shaft":1})
    signatures = set()
    for name, recipe in sorted(recipes.items()):
        kind = recipe["type"]
        if name in shaped:
            require(kind == "minecraft:crafting_shaped", f"Recipe type: {name}")
        elif name in shapeless:
            require(kind == "minecraft:crafting_shapeless", f"Recipe type: {name}")
        elif name in bills:
            require(kind == "minecraft:blasting", f"Recipe type: {name}")
        if kind == "minecraft:crafting_shaped":
            pattern = recipe["pattern"]
            require(1 <= len(pattern) <= 3 and 1 <= len(pattern[0]) <= 3
                    and all(len(row) == len(pattern[0]) for row in pattern), f"Recipe dimensions: {name}")
            require(set("".join(pattern)) - {" "} == set(recipe["key"]), f"Recipe keys: {name}")
            symbols = recipe["key"]
            ingredients = [symbols[symbol] for row in pattern for symbol in row if symbol != " "]
            grid = tuple(tuple(symbols.get(symbol, "") for symbol in row) for row in pattern)
            signature = min(grid, tuple(row[::-1] for row in grid))
        elif kind == "minecraft:crafting_shapeless":
            ingredients = recipe["ingredients"]
            require(1 <= len(ingredients) <= 9, f"Recipe dimensions: {name}")
            signature = tuple(sorted(ingredients))
        else:
            require(kind == "minecraft:blasting", f"Unexpected recipe type: {name}: {kind}")
            require(recipe["cookingtime"] > 0 and recipe["experience"] >= 0, f"Invalid blasting recipe: {name}")
            ingredients = [recipe["ingredient"]]
            signature = tuple(ingredients)
        require((kind, signature) not in signatures, f"Duplicate recipe layout: {name}")
        signatures.add((kind, signature))

        inputs = set(ingredients)
        output = recipe["result"]["id"]
        count = recipe["result"]["count"]
        require(1 <= count <= 64 and output not in products, f"Invalid result or machine bypass: {name}")
        if name in expected_output:
            require((output, count) == expected_output[name], f"Recipe output: {name}")
        if name in bills:
            require(Counter(ingredients) == bills[name], f"Recipe inputs: {name}")
        if output in salvage:
            paid = Counter(ingredients)
            if output == "veilmatics:mechanical_press":
                paid["minecraft:iron_ingot"] += paid["veilmatics:iron_plate"]
            for part, amount in salvage[output].items():
                require(amount * count <= paid[part], f"Recovery exceeds input: {name} -> {part}")
        for ingredient in (*inputs, output):
            item_ref(ingredient, client_files, name)

        if name in (*EARLY_BLOCKS, "shaft_from_plates", "moon_cell", "moon_drive"):
            require(("veilmatics:iron_plate" in inputs) == (
                name in ("shaft_from_plates", "moon_infuser", "alloy_furnace", "power_cable")
            ), f"Wrong plate dependency: {name}")
        if name in ELECTRIC:
            require(("veilmatics:etched_crystal" in inputs) == (name == "arcane_assembler"),
                    f"Check first etched crystal dependency: {name}")
        unlock = unlocks[name]
        recipe_id = f"veilmatics:{name}"
        crafted = unlock["criteria"]["crafted"]
        require(unlock["parent"] == "minecraft:recipes/root"
                and unlock["rewards"]["recipes"] == [recipe_id]
                and crafted["trigger"] == "minecraft:recipe_unlocked"
                and crafted["conditions"]["recipes"] == recipe_id, f"Wrong recipe unlock: {name}")
        part = unlock["criteria"]["has_part"]
        require(part["trigger"] == "minecraft:inventory_changed"
                and len(part["conditions"]["items"]) == 1
                and part["conditions"]["items"][0]["items"] in inputs
                and unlock["requirements"] == [["has_part", "crafted"]], f"Unreachable unlock: {name}")
        routes.append((output, inputs))

    routes.append(("minecraft:charcoal", {"minecraft:oak_log", "minecraft:furnace"}))
    routes.append(("veilmatics:rinse_canister", {"veilmatics:empty_canister","veilmatics:carbon_filter","veilmatics:ion_column","veilmatics:rinse_head","veilmatics:waterworks_core","veilmatics:vessel_chamber","veilmatics:vessel_port","veilmatics:power_cable","minecraft:charcoal"}))
    routes.append(("minecraft:brick", {"minecraft:clay_ball", "minecraft:furnace"}))
    routes.append(("minecraft:bricks", {"minecraft:brick"}))
    routes.append(("minecraft:stick", {"#minecraft:planks"}))
    routes.append(("minecraft:copper_nugget", {"minecraft:copper_ingot"}))
    routes.append(("minecraft:iron_chain", {"minecraft:iron_ingot", "minecraft:iron_nugget"}))
    routes.append(("minecraft:iron_block", {"minecraft:iron_ingot"}))
    routes.append(("minecraft:iron_nugget", {"minecraft:iron_ingot"}))
    routes.append(("minecraft:minecart", {"minecraft:iron_ingot", "minecraft:crafting_table"}))
    routes.append(("minecraft:bucket", {"minecraft:iron_ingot"}))
    routes.append(("minecraft:iron_trapdoor", {"minecraft:iron_ingot"}))
    routes.append(("minecraft:smooth_stone", {"minecraft:stone", "minecraft:furnace"}))
    routes.extend([("minecraft:stone_bricks", {"minecraft:stone"}), ("minecraft:smooth_stone_slab", {"minecraft:smooth_stone"}),
                   ("minecraft:iron_bars", {"minecraft:iron_ingot"})])
    routes.append(("minecraft:stonecutter", {"minecraft:iron_ingot","minecraft:stone","minecraft:crafting_table"}))
    routes.append(("minecraft:blast_furnace", {"minecraft:smooth_stone", "minecraft:furnace", "minecraft:iron_ingot"}))
    available = {
        "minecraft:gravel", "#minecraft:planks", "#minecraft:wooden_slabs",
        *(f"minecraft:{name}" for name in (
            "iron_ingot", "copper_ingot", "barrel", "amethyst_shard", "cobblestone", "furnace",
            "crafting_table", "paper", "white_wool", "sand", "clay_ball", "dirt", "oak_sapling", "oak_log",
            "calcite", "cauldron", "flint", "glass", "iron_pickaxe", "lever", "piston", "raw_copper_block",
            "raw_iron_block", "raw_iron", "raw_copper", "hopper", "rail", "redstone", "redstone_torch", "shears", "stone",
        )),
    }
    check_research(routes, available, client_files)
    while more := {item for item, needs in routes if needs <= available} - available:
        available.update(more)
    for item, needs in routes:
        require(needs <= available, f"Unreachable recipe for {item}: {needs - available}")
    return len(recipes)


def check_loot(client_files):
    pickaxe = load(ROOT / "data/minecraft/tags/block/mineable/pickaxe.json")
    stone = load(ROOT / "data/minecraft/tags/block/needs_stone_tool.json")
    axe = load(ROOT / "data/minecraft/tags/block/mineable/axe.json")
    metal = {f"veilmatics:{name}" for name in BLOCKS if name != "water_wheel"}
    metal.update(("veilmatics:conduit", "veilmatics:sleeved_pier"))
    require(set(pickaxe["values"]) == set(stone["values"]) == metal, "Missing or incorrect mining/tool tier")
    require(set(axe["values"]) == {"veilmatics:water_wheel"}, "Water wheel should use an axe")

    paths = {path.stem: path for path in (DATA / "loot_table/blocks").glob("*.json")}
    require(paths.keys() == set(BLOCKS) | {"conduit", "sleeved_pier","aggregate_heap"}, f"Missing or unexpected block loot: {sorted(paths.keys() ^ set(BLOCKS))}")
    require(all(load(paths[name])["pools"] == [] for name in ("conduit", "sleeved_pier")), "A loom drops real parts, never a second generic shell")
    for name, path in paths.items():
        for pool in load(path)["pools"]:
            for entry in pool["entries"]:
                item_ref(entry["name"], client_files, f"{name} drop")
    checked = 0

    def verify(name, state, *extra):
        nonlocal checked
        check_drops(name, state, *extra)
        checked += 1

    for grain, item in {'gravel': 'minecraft:gravel', 'sand': 'minecraft:sand', 'dirt': 'minecraft:dirt', 'cobble': 'minecraft:cobblestone', 'crushed_iron': 'veilmatics:crushed_iron', 'crushed_copper': 'veilmatics:crushed_copper'}.items():
        for layers in range(1,17):verify("aggregate_heap",{"grain":grain,"layers":layers},*([item]*layers))

    for name in BLOCKS:
        if name not in ("forming_wire","settling_bed","kelp_dropper","reed_terrace", "cane_reel", "belt", "splitter", "mechanical_lift", "mechanical_press", "moon_infuser", "alloy_furnace", "picker_arm",
                        "power_cable", "fluid_pipe"):
            if name in ("bucket_boot", "bucket_chain_section", "bucket_elevator_head"):
                verify(name, {"relay": "false"})
                verify(name, {"relay": "true"}, "veilmatics:steel_gear")
            else:
                verify(name, {})
    for stage in range(4):
        verify("kelp_dropper",{"growth":stage},*(["minecraft:kelp"]*(3 if stage==3 else 1 if stage else 0)))
    for stage in range(5):
        if stage<4:
            for bamboo in ("true","false"):
                extra=(["minecraft:paper"] if stage==3 else ["minecraft:bamboo","minecraft:bamboo"] if bamboo=="true" else ["minecraft:sugar_cane"]) if stage else []
                verify("forming_wire",{"stage":stage,"bamboo":bamboo},*extra)
        if stage<4:verify("settling_bed",{"stage":stage},*([("minecraft:clay" if stage==3 else "minecraft:mud")] if stage else []))
        verify("reed_terrace",{"growth":stage},*(["minecraft:sugar_cane"]*(3 if stage==4 else 1 if stage else 0)))
    for stock in range(3):
        verify("cane_reel",{"stock":stock},*(["minecraft:sugar_cane"]*stock))
    for line in ("power_cable", "fluid_pipe"):
        verify(line, {"sleeper": "false"})
        verify(line, {"sleeper": "true"}, "veilmatics:mill_floor")
    verify("mechanical_lift", {"relay": "false"})
    verify("mechanical_lift", {"relay": "true"}, "veilmatics:steel_gear")
    verify("picker_arm", {"rotary": "false"})
    verify("picker_arm", {"rotary": "true"}, "veilmatics:rotary_gripper")
    for progress, upgraded in product(range(10), ("true", "false")):
        extras = ["veilmatics:moon_steel"] if upgraded == "true" else []
        if progress:
            extras.append("minecraft:iron_ingot" if progress < 9 else "veilmatics:iron_plate")
        verify("mechanical_press", {"progress": progress, "upgraded": upgraded}, *extras)
    for progress, upgraded in product(range(5), ("true", "false")):
        drop = "veilmatics:moon_steel" if progress == 4 else "veilmatics:iron_plate"
        extras = [drop] if progress else []
        if upgraded == "true":
            extras.append("veilmatics:moon_drive")
        verify("moon_infuser", {"progress": progress, "upgraded": upgraded}, *extras)
    for progress in range(8):
        verify("alloy_furnace", {"progress": progress}, *(["veilmatics:iron_plate"] if progress else []))
    for name in ("belt", "splitter"):
        verify(name, {"upgraded": "false"})
        verify(name, {"upgraded": "true"}, "veilmatics:moon_drive")
    return checked


def check_data(client_files):
    for path in DATA.rglob("*.json"):
        load(path)
    return check_recipes(client_files), check_loot(client_files)


def arguments(value, key):
    placeholders = re.compile(r"%(?:(\d+)\$)?s|%%")
    require("%" not in placeholders.sub("", value), f"Invalid translation argument: {key}")
    indices, next_index = set(), 1
    for match in placeholders.finditer(value):
        if match[0] == "%%":
            continue
        if match[1] is None:
            indices.add(next_index)
            next_index += 1
        else:
            index = int(match[1])
            require(index > 0, f"Invalid translation argument index: {key}")
            indices.add(index)
    return indices


def workshop_guide_keys():
    """Read the two guide formats, including Shift details with fully qualified keys."""
    code = ROOT.parent / "java/io/github/tki_sor/veilmatics"
    registry = (code / "bootstrap/ContentRegistry.java").read_text(encoding="utf-8")
    guide = (code / "client/WorkshopItemTooltips.java").read_text(encoding="utf-8")
    paths = dict(re.findall(r'(\w+)\s*=\s*(?:ITEMS|BLOCKS)\.register(?:SimpleItem|Item|Block)?\(\s*"([a-z_0-9]+)"', registry))
    for item, block in re.findall(r'(\w+)\s*=\s*ITEMS\.registerSimpleBlockItem\(\s*(\w+)', registry):
        if block in paths:
            paths[item] = paths[block]
    # Item IDs are not Java field names; e.g. block items share a block's registered ID.
    shared = dict(re.findall(r'(\w+)\s*=\s*"(tooltip\.[^"]+)"', guide))
    guides = re.findall(r'\b(about|direct)\(\s*(\w+)\b([^)]*)\)', guide.split("Map.ofEntries(", 1)[-1])
    require(guides, "No workshop item descriptions found")
    required = set()
    for kind, name, details in guides:
        require(name in paths, f"Cannot resolve workshop guide: {name}")
        prefix = ("tooltip.veilmatics.item." if kind == "about" else "tooltip.veilmatics.") + paths[name]
        required.add(prefix + ".purpose" if kind == "about" else prefix)
        for part in details.split(",")[1:]:
            part = part.strip()
            key = part[1:-1] if part.startswith('"') and part.endswith('"') else shared.get(part)
            require(key, f"Cannot resolve Shift hint: {name} {part}")
            required.add(key if "." in key else prefix + "." + key)
    return required


def check_language():
    en, zh = (load(ASSETS / f"lang/{lang}.json") for lang in ("en_us", "zh_cn"))
    statuses = ("no_power", "no_input", "ready", "working", "output_full", "output_ready",
                "normal", "fast", "upgrade", "outlet", "shaft", "axis", "water")
    furnace = ("paused", "outlet", "output_full", "no_input", "no_fuel", "ready", "working", "summary")
    resonator = ("status", "paused", "missing", "outlet", "full", "shaft", "axis", "water", "running",
                 "electric", "backup", "power", "surplus", "waiting_surplus")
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
                "block.veilmatics.conduit", "block.veilmatics.sleeved_pier", *(f"block.veilmatics.{b}" for b in BLOCKS),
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
                *(f"frontier.veilmatics.{page}.{row}" for page, row in product(range(38), range(4)))}
    required.add("key.category.veilmatics.camera")
    required.update(f"frontier.veilmatics.ahead.{page}" for page in range(13, 17))
    required.update(f"key.veilmatics.{key}" for key in ("toggle", "plan", "anchor", "axis", "confirm", "mode"))
    hud_args = {"planning": 1, "follow": 1, "empty": 0, "reachable": 3, "blocked": 3,
                "support": 3, "modes": 2, "start": 1, "pan": 4, "hotbar": 0}
    for name, count in hud_args.items():
        key = f"hud.veilmatics.{name}"
        require(key in en and en[key].count("%s") == count, f"Check HUD arguments: {key}")
    require(en.get("dock.veilmatics.selected", "").count("%s") == 1, "Check selected device label")
    required.update(workshop_guide_keys())
    missing = (required | en.keys() | zh.keys()) - (en.keys() & zh.keys())
    require(not missing, f"Missing or mismatched translation keys: {sorted(missing)}")
    format_keys = {}
    for key in en:
        require(en[key] and zh[key], f"Empty translation: {key}")
        # Repeated use of the same key binding is grammatical in one locale but not required in the other.
        format_keys[key] = arguments(en[key], key)
        require(format_keys[key] == arguments(zh[key], key), f"Check translation arguments: {key}")
    contracts = {
        "jei.veilmatics.lookup": {1, 2},
        "machine_ports.veilmatics.quench.stored": {1, 2, 3},
        **{f"machine_ports.veilmatics.quench.{name}": {1}
           for name in ("need_lava", "need_water", "batches")},
        "tooltip.veilmatics.item.belt.travel": {1, 2},
        **{f"status.veilmatics.moon.{phase}": {1, 2}
           for phase in ("cell_power", "cell_return", "wait", "world", "roof")},
        **{f"status.veilmatics.moon.{mode}cell_barrel{step}": {1} for mode in ("", "fill_")
           for step in ("", "_wait", "_full", "_ready")},
        "status.veilmatics.alloy_furnace.summary": {1, 2, 3},
        "status.veilmatics.moon_resonator.status": {1, 2},
        "status.veilmatics.steam_generator.summary": {1, 2, 3},
        "status.veilmatics.fuel_balancer.stock": {1, 2, 3},
        "status.veilmatics.surplus_coil.charging": {1},
        "status.veilmatics.surplus_coil.idle": {1},
        "status.veilmatics.capacitor_tap.reserve": {1, 2, 3},
        "status.veilmatics.capacitor_bank.attached": {1, 2, 3, 4},
        "status.veilmatics.capacitor_bank.detached": {1, 2, 3, 4},
        "status.veilmatics.power_accumulator.summary": {1, 2, 3, 4, 5},
        **{f"status.veilmatics.charcoal_kiln.{mode}": {1, 2} for mode in ("seated", "next", "empty")},
        "status.veilmatics.charcoal_kiln.active": {1, 2, 3},
        **{f"status.veilmatics.lode_gauge.{mode}": {1, 2, 3, 4} for mode in ("front", "auto", "back")},
        "status.veilmatics.powered_mine.sorting_fixed": {1, 2},
        "status.veilmatics.powered_mine.sort_front_batch": {1, 2},
        "status.veilmatics.powered_mine.sort_top_batch": {1, 2},
        "status.veilmatics.powered_mine.sort_plain_sample": set(),
        "status.veilmatics.amethyst_collector.side": {1, 2},
        "status.veilmatics.sluice.sift_status": {1, 2, 3},
        "status.veilmatics.electric.quad_ready": set(),
        "status.veilmatics.rock_condenser.ready": set(),
        "status.veilmatics.metered_feeder.charcoal_bucket": set(),
        "status.veilmatics.metered_feeder.charcoal_busy": set(),
        "status.veilmatics.metered_feeder.charcoal_wait": set(),
        "status.veilmatics.metered_feeder.charcoal_missing": set(),
        "frontier.veilmatics.charcoal.steps": {1},
        "frontier.veilmatics.33.2": {3},
        "frontier.veilmatics.lift.elbow": {1, 2},
        "frontier.veilmatics.survey.sort_fixed": {1, 2},
        "hud.veilmatics.hopper_state": {1, 2},
        "hud.veilmatics.shaft_turn": set(),
        "dock.veilmatics.tip.refill": set(),
        **{f"dock.veilmatics.{tool}": {1} for tool in ("drive", "retrofit_press")},
        **{key: {1} for key in ("tooltip.veilmatics.splitter", "status.veilmatics.splitter.filtered",
                               "status.veilmatics.splitter.wait_front", "status.veilmatics.splitter.wait_side")},
        "dock.veilmatics.splitter_sample": {1, 2, 3},
    }
    for key, expected in contracts.items():
        require(format_keys.get(key) == expected, f"Incorrect translation argument contract: {key}")
    return len(en), sum(bool(value) for value in format_keys.values())


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--client", type=Path, help="Path to vanilla client.jar")
    args = parser.parse_args()
    if args.client:
        with ZipFile(args.client) as jar:
            models, sprites, states = check_models(jar)
            recipes, drops = check_data(set(jar.namelist()))
    else:
        models, sprites, states = check_models(None)
        recipes, drops = check_data(None)
    check_hud()
    keys, formatted = check_language()
    print(f"Resources OK: {keys} bilingual keys ({formatted} formatted), {models} models, {sprites} local 16x16 sprites, "
          f"{len(BLOCKS)+1} blockstate files ({states} model-state checks), {recipes} recipes with unlocks, "
          f"{len(BLOCKS)+1} block loot tables ({drops} normal-harvest checks).")


if __name__ == "__main__":
    main()
