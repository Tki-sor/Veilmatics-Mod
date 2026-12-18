package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/// A work ticket is a requested number of finished goods, not a grant
/// of materials. The server supplies the item, reads the player's current
/// inventory and resolves the active recipe independently at every press.
public record KitOrder(Item item, int target, int tool) {
    public KitOrder(Item item, int target) { this(item, target, 0); }

    public KitOrder {
        if (tool != 0 && !DieMark.valid(item, tool))
            throw new IllegalArgumentException("Unknown drawing for this product");
    }

    public boolean hasDrawings() { return !DieMark.forItem(item).isEmpty(); }

    public static Component drawingLabel(int tool) {
        return Component.translatable("screen.veilmatics.kit.die." + DieMark.label(tool));
    }

    public KitOrder resize(int quantity) { return new KitOrder(item, quantity, tool); }

    // A named drawing already identifies a single product. Use the spare
    // 0x6 range rather than taking bits away from large order quantities.
    private static final int MARKED = 0x60000000;
    private static final int TOKEN = 0x4B000000;
    public static final int AMOUNT = (1 << 20) - 1;
    // Keep all twelve original 0x4B ticket codes unchanged; the unused
    // nibble values 12..15 are still invalid. Extended rows use 0x5, an
    // eight-bit device offset and the same twenty-bit quantity. The row
    // limit now constrains a single docket or case, not the whole catalogue.
    private static final int EXTENDED = 0x50000000;
    private static final int SECOND_PAGE = 0x70000000;
    private static final int PAGE_SIZE = 256;
    private static final int ORIGINAL = 12;
    public static final int LINES = 12;
    // Persisted device numbers: append only. Drawings describe plain items,
    // including empty chest minecarts, never a player's loaded inventory.
    private static final List<Supplier<? extends Item>> PRODUCTS = List.of(
            // Steam and electrolysis
            ELECTROLYSIS_CELL_ITEM, RIVER_PUMP_ITEM, STEAM_GENERATOR_ITEM,
            SURGE_TANK_ITEM, ARCANE_ASSEMBLER_ITEM, MOON_RESONATOR_ITEM,
            FLUID_PIPE_ITEM, POWER_CABLE_ITEM, SHAFT_ITEM,
            WATER_WHEEL_ITEM, BELT_ITEM, SERVICE_DECK_ITEM,
            // Workcells and dies
            JIG_TABLE_ITEM, DIE_DRUM_ITEM, DEMAND_FEEDER_ITEM,
            STOCK_CAROUSEL_ITEM, PICKER_ARM_ITEM, TRANSFER_TRAY_ITEM,
            MECHANICAL_PRESS_ITEM, ALLOY_FURNACE_ITEM, POWERED_MINE_ITEM,
            ROCK_CONDENSER_ITEM, SLUICE_ITEM, AMETHYST_COLLECTOR_ITEM,
            // Conveyors and stores
            SPLITTER_ITEM, CHUTE_ITEM, MECHANICAL_LIFT_ITEM,
            METERED_FEEDER_ITEM, LOT_GATE_ITEM, STOCK_SENSOR_ITEM,
            PALLET_RACK_ITEM, STACKER_ITEM, BRIDGE_CRANE_ITEM,
            CRANE_STOP_ITEM, DISPATCH_TABLE_ITEM, CASE_ROLLER_ITEM,
            // Drivetrains and distribution
            ELECTRIC_MOTOR_ITEM, FLYWHEEL_STARTER_ITEM, SHAFT_CLUTCH_ITEM,
            SHAFT_FORK_ITEM, SHAFT_ELBOW_ITEM, POWER_ACCUMULATOR_ITEM,
            POWER_DISCONNECT_ITEM, FEEDER_GOVERNOR_ITEM, THERMAL_BREAKER_ITEM,
            WIRE_BRIDGE_ITEM, SUPPLY_YOKE_ITEM, SPAN_MAST_ITEM,
            // Water, wind and heat
            SADDLE_PIPE_ITEM, RAIN_CROWN_ITEM, RAIN_TROUGH_ITEM,
            RISER_GLASS_ITEM, HEAT_BRIDGE_ITEM, RECUPERATOR_ITEM,
            WET_TOWER_ITEM, RIDGE_TURBINE_ITEM, FOLDWING_TURBINE_ITEM, WIND_MAST_ITEM, WIND_FOOT_ITEM,
            GRAVITY_WINCH_ITEM, WEIGHT_FRAME_ITEM, LINE_WINDING_ITEM,
            // Moonlight and sun
            MOON_INFUSER_ITEM, MOON_CELL_GENERATOR_ITEM, MOON_POST_ITEM,
            PRISM_MIRROR_ITEM, PRISM_SELECTOR_ITEM, SUNWELL_ITEM,
            SUN_RISER_ITEM, SUN_CROWN_ITEM, HELIOSTAT_ITEM,
            DUSK_GLASS_ITEM, YARD_LIGHT_ITEM, YARD_LENS_ITEM,
            // Timing and signalling
            LINE_SEMAPHORE_ITEM, ROUTE_FLAG_ITEM, CALL_BOARD_ITEM,
            GAP_WATCH_ITEM, TALLY_COUNTER_ITEM, RATIO_BALANCE_ITEM,
            CAM_DRUM_ITEM, CHART_RECORDER_ITEM, TAPE_SPLICER_ITEM,
            TAPE_DECK_ITEM, SHIFT_CLOCK_ITEM, FLAP_BOARD_ITEM,
            // Yard and service
            POINT_STAND_ITEM, SHUTTLE_DOCK_ITEM, ROPEWAY_STATION_ITEM,
            GUARD_RAIL_ITEM, WORK_LAMP_ITEM, WITNESS_RELAY_ITEM,
            DEMAND_WATCH_ITEM,
            MILL_FLOOR_ITEM, BAY_PANEL_ITEM,
            PIER_COLUMN_ITEM, GALLERY_TRUSS_ITEM,
            LOCATOR_TABLE_ITEM, ROPE_MAST_ITEM, WEIGH_PAN_ITEM, GALLERY_STEPS_ITEM,
            HERON_LAMP_ITEM, AZIMUTH_TILE_ITEM, SPUR_ARM_ITEM, CRANE_INDEXER_ITEM, ROPE_TURN_ITEM, TWIN_OUTFEED_ITEM,
            ROLL_STAND_ITEM, EQUALIZING_VALVE_ITEM, ROPE_LOADER_ITEM,
            MERGE_GATE_ITEM, ASSEMBLY_GANTRY_ITEM, KITTING_RAIL_ITEM, STOCK_GRIP_ITEM,
            FREIGHT_HUB_ITEM, FREIGHT_GALLERY_ITEM, FREIGHT_GATE_ITEM,
            CRYSTAL_RETORT_ITEM, CRYSTAL_BED_ITEM, CISTERN_ITEM, CISTERN_VALVE_ITEM, INDUSTRIAL_ANALYZER_ITEM,
            // Ore treatment, furnace extensions and shaft sections
            ORE_CRUSHER_ITEM, BLAST_FOUNDRY_ITEM, BLAST_SECTION_ITEM, BLAST_STOVE_ITEM,
            HYDRO_HOIST_ITEM, HOIST_FRAME_ITEM, RETURN_TRAY_ITEM,
            // Turbine halls, waterworks and lunar optics
            STEAM_DUCT_ITEM, STEAM_ENGINE_ITEM, STEAM_DRUM_ITEM,
            IMPULSE_TURBINE_ITEM, RETURN_CASING_ITEM, EXHAUST_TURBINE_ITEM,
            HEAD_RUNNER_ITEM, SPILL_WEIR_ITEM, PENSTOCK_ITEM, MOON_LENS_ITEM, MOON_CAROUSEL_ITEM,
            // Recording, surveying and control
            INDICATOR_ROD_ITEM, DEVIATION_RELAY_ITEM, FLOW_VANE_ITEM,
            FLOW_PLOTTER_ITEM, SPLIT_YOKE_ITEM, BLUEPRINT_BENCH_ITEM,
            // Finished components and trial pieces, not their raw ingredients
            MACHINE_CASING, PRECISION_BEARING, CONTROL_CIRCUIT, LOAD_SPECIMEN, INDUCTION_SPECIMEN,
            SAMPLE_CAROUSEL_ITEM, PHASE_LENS_ITEM, LODE_GAUGE_ITEM, CELL_RACK_ITEM, PLATING_BATH_ITEM,
            COPPICE_MILL_ITEM, COPPICE_BED_ITEM, PREASSEMBLY_HEAD_ITEM, SAMPLE_SORTER_ITEM,
            CHARCOAL_KILN_ITEM, KILN_CHAMBER_ITEM, REFLUX_STILL_ITEM, WASH_GALLERY_ITEM,
            WIRE_MILL_ITEM, WINDING_HEAD_ITEM, STRIP_PAYOFF_ITEM, CELL_DOCK_ITEM, MAKEUP_VALVE_ITEM, CANOPY_OPTIC_ITEM, MAGNETIC_SEPARATOR_ITEM,
            GLASS_KILN_ITEM, ANNEALING_ROLL_ITEM, COOLING_HOOD_ITEM,
            GEAR_LATHE_ITEM, INDEXING_HEAD_ITEM, PRECISION_WORKS_ITEM, BORING_SLIDE_ITEM, WORKHOLDING_BED_ITEM, MACHINING_PORT_ITEM, TIMBER_MILL_ITEM, PULP_SCREEN_ITEM,
            OPTICAL_POLISHER_ITEM, LENS_BLANK, FREIGHT_DISPATCHER_ITEM, CRYSTAL_PAN_ITEM, BUCKET_DOCK_ITEM, EMPTY_CANISTER, WATER_CANISTER, CAPACITOR_BANK_ITEM,
            RESTOCK_GAUGE_ITEM, WAYSIDE_LOADER_ITEM,
            () -> Items.RAIL, () -> Items.POWERED_RAIL, () -> Items.DETECTOR_RAIL,
            CONTINUOUS_CASTER_ITEM, CHILL_ROLL_ITEM, CARBON_HEAD_ITEM,
            () -> Items.HOPPER, () -> Items.CHEST_MINECART, CASTING_TROUGH_ITEM, SURPLUS_COIL_ITEM, CASTING_DIVERTER_ITEM, LOADING_YOKE_ITEM, SALVAGE_BENCH_ITEM,
            () -> Items.BARREL, FUEL_BALANCER_ITEM, CASING_PRESS_ITEM, ORDER_RACK_ITEM, HOIST_BALANCE_ITEM,
            DISPATCH_MAST_ITEM, SAMPLE_TRACK_ITEM, CAPACITOR_TAP_ITEM, INDUCTION_COIL_ITEM,
            // Fold the control conductor into the same requisition as the other sub-cell utilities.
            SIGNAL_WIRE, ASSEMBLY_OUTFEED_ITEM, EXHAUST_DUCT_ITEM,
            CRUSHER_ROLL_ITEM, RECOVERY_SLUICE_ITEM, SHAFT_ALTERNATOR_ITEM, ROTOR_BED_ITEM, FIELD_COIL_ITEM, ROTOR_TAKEOFF_ITEM, OPTICAL_SPINDLE_ITEM, FORMING_DIE_ITEM, INDUCTION_HEARTH_ITEM, MELT_CRUCIBLE_ITEM, HEARTH_WINDING_ITEM, CHARGE_HATCH_ITEM, CASTING_TAP_ITEM,
            // Later facilities append without displacing any encoded legacy order.
            SWITCHBOARD_ITEM, INCOMING_FEEDER_ITEM, STORAGE_BAY_ITEM,
            BUS_WINDING_ITEM, OUTGOING_FEEDER_ITEM, MACHINING_DRIVE_ITEM,
            FOUNDRY_TUYERE_ITEM,
            SAIL_BEARING_ITEM, CANVAS_VANE_ITEM, COPPER_VANE_ITEM, ROTOR_WEIGHT_ITEM,
            BRINE_WORKS_ITEM, BRINE_VAT_ITEM, GROWTH_RACK_ITEM, BRINE_HEADER_ITEM,
            CHARGE_REGENERATOR_ITEM, WASH_HEADWORKS_ITEM, WASH_FLUME_ITEM, GRAVITY_SCREEN_ITEM,
            MAGNETIC_DRUM_ITEM, INERTIA_SPINDLE_ITEM, FLYWHEEL_AXLE_ITEM, FLYWHEEL_SPOKE_ITEM,
            FLYWHEEL_RIM_ITEM, FLYWHEEL_CLUTCH_ITEM, PROFILE_SPINDLE_ITEM, ROTARY_FIXTURE_ITEM,
            TRAVERSE_WAY_ITEM, PLANT_FRAME_ITEM, CONDENSER_CORE_ITEM, CONDENSER_RECEIVER_ITEM,
            CONDENSER_FINS_ITEM, CONDENSER_DRAIN_ITEM, STEAM_RESERVOIR_ITEM, STEAM_VESSEL_ITEM,
            STEAM_RECEIVER_ITEM, STEAM_HEADER_ITEM, ISOLATION_FRAME_ITEM, WAREHOUSE_CONTROLLER_ITEM,
            WAREHOUSE_BAY_ITEM, WAREHOUSE_PORT_ITEM, WAREHOUSE_SHUTTLE_ITEM, WATERWORKS_CORE_ITEM,
            VESSEL_CHAMBER_ITEM, VESSEL_GLASS_ITEM, VESSEL_IMPELLER_ITEM, VESSEL_PORT_ITEM,
            GLASSWORKS_CORE_ITEM, GLASSWORKS_BATH_ITEM, GLASSWORKS_ELECTRODE_ITEM, GLASSWORKS_MOUTH_ITEM,
            PIT_WINDER_ITEM, SHAFT_COLLAR_ITEM, SKIP_GUIDE_ITEM, HEAD_SHEAVE_ITEM,
            ORE_TIPPLER_ITEM, PIPE_VISE_ITEM, TRAVERSE_INDEX_ITEM, GEARBOX_INLET_ITEM, GEARBOX_TAKEOFF_ITEM,
            PINION_WHEEL_ITEM, BULL_WHEEL_ITEM, LINE_SHAFT_POST_ITEM,
            RESERVOIR_GATE_ITEM, DAM_CREST_ITEM, DAM_WALL_ITEM, DAM_INTAKE_ITEM,
            COASTAL_STILL_ITEM, DESAL_PORT_ITEM, FLASH_VESSEL_ITEM, DISTILLER_BUNDLE_ITEM,
            LUNARIUM_ITEM, LUNAR_APERTURE_ITEM, LUNAR_FEED_ITEM, LUNAR_DISCHARGE_ITEM,
            LUNAR_BANK_ITEM, LUNAR_TEMPER_ITEM, LUNAR_GRID_TAP_ITEM, PIT_CAPSTAN_ITEM,
            LUNAR_HEAT_RECEIVER_ITEM, GEARBOX_SELECTOR_ITEM, LINE_PULLEY_ITEM, BELT_TAKE_UP_ITEM,
            MINE_GALLERY_ITEM, ORE_DRAWBELL_ITEM, SPINDLE_TURNOUT_ITEM, AIR_MANIFOLD_ITEM,
            AIR_RECEIVER_ITEM, PISTON_COMPRESSOR_ITEM, AIR_EXPANDER_ITEM, AIR_BOTTLE_DOCK_ITEM,
            PORTAL_HEADSTOCK_ITEM, PORTAL_SPAR_ITEM, DEW_CHILLER_ITEM, DEW_COIL_ITEM,
            RINSE_CANISTER, CARBON_FILTER_ITEM, ION_COLUMN_ITEM, RINSE_HEAD_ITEM,
            COUNTERCAGE_DOCK_ITEM, ETCHING_HALL_ITEM, ETCHING_BATH_ITEM, ETCHING_ELECTRODE_ITEM,
            ETCHING_STOCK_ITEM, ETCHING_CRYSTAL_ITEM, ETCHING_GRAINS_ITEM, ETCHING_RINSE_ITEM,
            SHORE_INTAKE_ITEM, PORTAL_LANDING_ITEM, TWIN_RUNWAY_ITEM, SPINDLE_TURRET_ITEM,
            AIR_PRIORITY_VALVE_ITEM, ENGINE_MAIN_BEARING_ITEM, ENGINE_CRANK_THROW_ITEM, CROSSHEAD_GUIDE_ITEM,
            POWER_CYLINDER_ITEM, ENGINE_STEAM_CHEST_ITEM, ENGINE_EXHAUST_HOOD_ITEM, ENGINE_OUTPUT_BEARING_ITEM,
            SEISMIC_RECORDER_ITEM, DROP_HAMMER_ITEM, GEOPHONE_ITEM, GANGUE_SCREEN_ITEM,
            AQUEDUCT_ITEM, AQUEDUCT_PIER_ITEM, AQUEDUCT_WEIR_ITEM, ETCHING_PLATEN_ITEM,
            ETCHING_LAMINATOR_ITEM, ETCHING_BOARD_GATE_ITEM, CROSSHEAD_PUMP_ITEM, GEOTHERMAL_WELLHEAD_ITEM,
            GEOTHERMAL_CASING_ITEM, BORE_EXCHANGER_ITEM, WELL_STEAM_VALVE_ITEM, BEAM_STEADY_ITEM,
            RESEARCH_PAVILION_ITEM, ANALYSIS_BUS_ITEM, SPECIMEN_BAY_ITEM, WHEEL_BEARING_ITEM,
            WHEEL_AXLE_ITEM, WHEEL_SPOKE_ITEM, WHEEL_BUCKET_ITEM, WHEEL_NOZZLE_ITEM,
            WHEEL_TAILRACE_ITEM, WHEEL_SHAFT_END_ITEM, CALCINING_FIREBOX_ITEM, KILN_DRAW_ARCH_ITEM,
            KILN_CHARGE_BELL_ITEM, FIRING_COURSE_ITEM, KILN_CROSSFLUE_ITEM, QUILL_STAGE_ITEM,
            TOOL_EXCHANGE_ITEM, SPRING_LENS_ITEM, SPRING_BOWL_ITEM, ETCHING_SETTLER_ITEM,
            ROLL_BENDER_ITEM, BENDING_ROLL_ITEM, ROLL_CHOCK_ITEM, SCREWDOWN_CHOCK_ITEM,
            SHEET_FEED_TABLE_ITEM, SHEET_TAKEOFF_TABLE_ITEM, PALLET_CHANGER_ITEM, MACHINING_PALLET,
            LOADED_BEARING_PALLET, TERRACE_HEADGATE_ITEM, TERRACE_INLET_ITEM, REED_TERRACE_ITEM,
            CANE_REEL_ITEM, KILN_RECUPERATOR_ITEM, PRESSURE_SHELL_ITEM, PRESSURE_MANWAY_ITEM,
            CANE_PLANTER_ITEM, WIRE_SAW_DRIVE_ITEM, QUARRY_SHEAVE_ITEM, QUARRY_SLIDE_ITEM,
            QUARRY_CROSS_SLIDE_ITEM, RESONANT_ENGRAVER_ITEM, RESONANT_EMITTER_ITEM, DRILL_JIG_ITEM,
            SPECIMEN_FEED_ITEM, QUARRY_WATER_BOX_ITEM, DRESSING_MOTOR_ITEM, DRESSING_BED_ITEM,
            DRESSING_SAW_ITEM, NURSERY_GLAZING_ITEM, NURSERY_LAMP_ITEM, CONDENSATE_GUTTER_ITEM,
            INDEX_BEARING_ITEM, FORGE_HOIST_ITEM, FORGE_UPRIGHT_ITEM, FORGE_CROSSBEAM_ITEM,
            HAMMER_TUP_ITEM, SWAGE_ANVIL_ITEM, RING_FULLER_ITEM, FORGE_HEARTH_ITEM,
            RESONANT_RELAY_ITEM, SAW_RUNWAY_ITEM, TRAVELLING_SAW_ITEM, QUENCH_HOOK_ITEM,
            QUENCH_TROUGH_ITEM, QUENCH_MANIFOLD_ITEM, QUENCH_APRON_ITEM, QUENCH_RAIL_ITEM,
            FORGE_PICKUP_ITEM, KILN_DRYING_RACK_ITEM, QUENCH_DRAIN_ITEM, HEARTH_CHARGER_ITEM,
            WALKING_HEARTH_ITEM, HEARTH_FIREBOX_ITEM, SOAK_ARCH_ITEM, HEARTH_EXIT_ITEM,
            ETCHING_TRANSFER_ITEM, QUARRY_BACKFILL_CHUTE_ITEM, QUARRY_GRADE_POST_ITEM, KELP_CAPSTAN_ITEM,
            CULTURE_FLOAT_ITEM, KELP_DROPPER_ITEM, MARICULTURE_INLET_ITEM, ETCHING_DIVERTER_ITEM,
            HEARTH_LIFT_ITEM, QUARRY_PAVING_RACK_ITEM, CLAY_WASHER_ITEM, SETTLING_BED_ITEM,
            FILTER_PLATEN_ITEM, CLAY_CUTTER_ITEM, FORMING_WIRE_ITEM, COUCH_ROLL_ITEM,
            TURNING_HEADSTOCK_ITEM, TURNING_TAILSTOCK_ITEM, DYNAMO_BEARING_ITEM, ARMATURE_STACK_ITEM,
            ARMATURE_CHEEK_ITEM, DYNAMO_TAIL_BEARING_ITEM, FIELD_POLE_ITEM, RETURN_YOKE_ITEM,
            WOUND_YOKE_ITEM, DYNAMO_BRUSH_ITEM, QUARRY_SCRAPER_DOCK_ITEM, THROUGH_BEARING_ITEM,
            AGGREGATE_STACKER_ITEM, STOCKYARD_APRON_ITEM, STOCKYARD_REVETMENT_ITEM, TOE_RECLAIMER_ITEM,
            BORING_BAR_GUIDE_ITEM, COPYING_STOP_ITEM, BEADED_FORM_ROLL_ITEM, GROOVED_FORM_ROLL_ITEM,
            RAIL_FLUID_HEADER_ITEM, RAIL_FLUID_RISER_ITEM, RAIL_FLUID_COUPLER_ITEM,
            CANAL_LIFT_ITEM, LOCK_GUIDE_ITEM, LOCK_LANDING_ITEM, LOCK_SLUICE_ITEM,
            LOCK_WEIGHBRIDGE_ITEM, LOCK_RETURN_DOCK_ITEM, STOCKYARD_STACKWAY_ITEM, STOCKYARD_TRIPPER_ITEM,
            FORGE_ROPE_DRUM_ITEM, FORGE_RUNNING_BLOCK_ITEM,
            BAR_FEED_CRADLE_ITEM,
            STOCKYARD_DRAW_GRATE_ITEM, BAR_FEED_SLIDE_ITEM,
            STOCKYARD_SPILLWAY_ITEM,
            FIELD_CONTACTOR_ITEM, BAR_TURN_RACK_ITEM,
            HALL_PRESS_CONTROL_ITEM, HALL_PRESS_COLUMN_ITEM, HALL_PRESS_BEAM_ITEM, HALL_PRESS_RAM_ITEM, HALL_PRESS_BED_ITEM, ETCHING_GANTRY_RAIL_ITEM,
            TRAIN_ALTERNATOR_ITEM, TRAIN_THRUST_BEARING_ITEM, TRAIN_IMPULSE_WHEEL_ITEM, TRAIN_EXPANSION_WHEEL_ITEM,
            TRAIN_STEAM_CHEST_ITEM, TRAIN_INLET_ITEM, TRAIN_EXHAUST_ITEM, TRAIN_DIFFUSER_ITEM, TRAIN_COOLER_ITEM, TRAIN_RETURN_TAP_ITEM, TRAIN_FIELD_END_ITEM,
            BUCKET_BOOT_ITEM, BUCKET_CHAIN_SECTION_ITEM, BUCKET_ELEVATOR_HEAD_ITEM,
            TIPPLER_RING_ITEM, TIPPLER_CRADLE_ITEM, TIPPLER_DRIVE_ITEM);

    /// These specific pieces of vanilla equipment have their own shop
    /// drawings. A vanilla recipe for the same product is not a request to
    /// draw from nearby bins. Do not offer the entire vanilla recipe book.
    private static final Map<Identifier, Identifier> SHOP_DRAWINGS = Map.of(
            Identifier.withDefaultNamespace("rail"), drawing("rails_from_steel"),
            Identifier.withDefaultNamespace("powered_rail"), drawing("powered_rails_from_induction"),
            Identifier.withDefaultNamespace("detector_rail"), drawing("detector_rails_from_circuit"),
            Identifier.withDefaultNamespace("hopper"), drawing("hoppers_from_casing"),
            Identifier.withDefaultNamespace("chest_minecart"), drawing("chest_minecart_from_bearings"),
            Identifier.withDefaultNamespace("barrel"), drawing("barrel_from_rivets"));

    private static Identifier drawing(String name) {
        return Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, name);
    }

    static Identifier standard(Identifier product) {
        return SHOP_DRAWINGS.getOrDefault(product, product);
    }

    public static boolean workshopItem(Item item) {
        return standard(BuiltInRegistries.ITEM.getKey(item)).getNamespace().equals(Veilmatics.MOD_ID);
    }

    static Identifier productOf(Identifier standard) {
        for (var entry : SHOP_DRAWINGS.entrySet()) if (entry.getValue().equals(standard)) return entry.getKey();
        return standard;
    }

    private static final class Codes {
        static final java.util.Map<Item, Integer> IDS = index();

        private static java.util.Map<Item, Integer> index() {
            var map = new java.util.IdentityHashMap<Item, Integer>();
            for (int i = 0; i < PRODUCTS.size(); i++) {
                if (i >= ORIGINAL + PAGE_SIZE * 2 || map.put(catalog(i), i) != null)
                    throw new IllegalStateException("Invalid construction catalogue entry: " + i);
            }
            return map;
        }
    }

    public int catalogIndex() { return Codes.IDS.getOrDefault(item, -1); }
    public static Item catalog(int id) { return PRODUCTS.get(id).get(); }
    public static int capacity() { return PRODUCTS.size(); }

    public static List<KitOrder> forEquipment(java.util.Map<Item, Integer> list) {
        if (list.size() > LINES) return List.of();
        var entries = new java.util.ArrayList<KitOrder>();
        for (var product : PRODUCTS) {
            Item item = product.get();
            Integer target = list.get(item);
            if (target != null && target > 0 && target <= AMOUNT) entries.add(new KitOrder(item, target));
        }
        return list.size() == entries.size() ? List.copyOf(entries) : List.of();
    }

    /// Actual parts already travelling with the builder count. The dock slip
    /// itself specifies targets, never materials, and does not count as stock.
    public static int carrying(Inventory inventory, Item product) {
        return inventory.countItem(product) + SiteCaseItem.packed(inventory, product);
    }

    public int count(Inventory inventory) {
        return carrying(inventory, item);
    }

    public int needed(Inventory inventory) {
        return Math.clamp(target - count(inventory), 0, 64);
    }

    public int button() {
        int id = catalogIndex();
        if (target <= 0 || target > AMOUNT || id < 0) return -1;
        if (tool != 0) return MARKED | tool << 20 | target;
        return quantityWord(id,target);
    }

    static int quantityWord(int id,int quantity) {
        if(id<0 || id>=ORIGINAL+PAGE_SIZE*2 || quantity<1 || quantity>AMOUNT)return -1;
        if(id<ORIGINAL)return TOKEN | (id<<20) | quantity;
        int offset=id-ORIGINAL;
        return (offset<PAGE_SIZE?EXTENDED:SECOND_PAGE) | ((offset & 255)<<20) | quantity;
    }

    private static int quantityIndex(int word) {
        if((word & 0xFF000000)==TOKEN){
            int id=word>>>20 & 15;
            return id<ORIGINAL?id:-1;
        }
        int group=word & 0xF0000000;
        if(group!=EXTENDED && group!=SECOND_PAGE)return -1;
        return ORIGINAL+(group==SECOND_PAGE?PAGE_SIZE:0)+(word>>>20 & 255);
    }

    static @Nullable KitOrder parse(int packet) {
        if ((packet & 0xF0000000) == MARKED)return DieMark.decode(packet >>> 20 & 255, packet & AMOUNT);
        int id=quantityIndex(packet), goal=packet & AMOUNT;
        return id<0 || id>=capacity() || goal==0?null:new KitOrder(catalog(id),goal);
    }
}
