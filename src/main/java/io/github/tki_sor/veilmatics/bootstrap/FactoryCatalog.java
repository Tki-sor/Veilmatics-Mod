package io.github.tki_sor.veilmatics.bootstrap;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;

import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.CreativeModeTab;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.jspecify.annotations.Nullable;

/// One home per obtainable item. Use standard tabs so the global index,
/// enabled features, recipe viewers and other mods keep their own rules.
/// A blank parcel is deliberately absent: it has no cargo manifest.
final class FactoryCatalog {
    private FactoryCatalog() {}

    static void register(DeferredRegister<CreativeModeTab> tabs) {
        var materials = tab(tabs, null, "materials", IRON_PLATE,
                CRUSHED_IRON, CRUSHED_COPPER,
                IRON_PLATE, IRON_BLANK, COPPER_STRIP, COPPER_WIRE, MOTOR_COIL, STEEL_GEAR, STEEL_PLATE, MOON_STEEL,
                MACHINE_CASING,
                CONTROL_CIRCUIT,
                PRECISION_BEARING,
                LOAD_SPECIMEN,
                INDUCTION_SPECIMEN,
                RESONANT_FLUX, SILICA_PLATE, LENS_BLANK, ETCHED_CRYSTAL, ARCANE_CHIP,
                MOON_CELL, CHARGED_MOON_CELL);

        var tools = tab(tabs, materials, "tools", POWER_PROBE,
                GEOLOGIC_SAMPLER, POWER_PROBE, MOON_DRIVE,
                INDUSTRIAL_ANALYZER_ITEM, SAMPLE_CAROUSEL_ITEM, SAMPLE_TRACK_ITEM, PHASE_LENS_ITEM, BLUEPRINT_BENCH_ITEM, PICKING_BENCH_ITEM, SITE_DOCKET, SITE_CASE,
                DISPATCH_TABLE_ITEM, CASE_ROLLER_ITEM);

        var main = tab(tabs, tools, "main", MECHANICAL_PRESS_ITEM,
                SLUICE_ITEM, MECHANICAL_PRESS_ITEM,
                POWERED_MINE_ITEM, LODE_GAUGE_ITEM, HYDRO_HOIST_ITEM, HOIST_FRAME_ITEM, RETURN_TRAY_ITEM, HOIST_BALANCE_ITEM, CRYSTAL_PAN_ITEM,
                ORE_CRUSHER_ITEM, CRUSHER_ROLL_ITEM, RIFFLE_TABLE_ITEM, RECOVERY_SLUICE_ITEM, MAGNETIC_SEPARATOR_ITEM, TIMBER_MILL_ITEM, PULP_SCREEN_ITEM, SWAGE_MILL_ITEM, FORMING_DIE_ITEM, BLAST_FOUNDRY_ITEM, BLAST_SECTION_ITEM, BLAST_STOVE_ITEM, INDUCTION_COIL_ITEM,
                WIRE_MILL_ITEM, WINDING_HEAD_ITEM, STRIP_PAYOFF_ITEM, SHAFT_ALTERNATOR_ITEM, ROTOR_BED_ITEM, FIELD_COIL_ITEM, ROTOR_TAKEOFF_ITEM, GEAR_LATHE_ITEM, INDEXING_HEAD_ITEM, SALVAGE_BENCH_ITEM,
                CONTINUOUS_CASTER_ITEM, CHILL_ROLL_ITEM, CARBON_HEAD_ITEM, CASTING_TROUGH_ITEM, CASTING_DIVERTER_ITEM,
                CHARCOAL_KILN_ITEM, KILN_CHAMBER_ITEM,
                ALLOY_FURNACE_ITEM, HEAT_BRIDGE_ITEM, RECUPERATOR_ITEM,
                GLASS_KILN_ITEM, ANNEALING_ROLL_ITEM, COOLING_HOOD_ITEM, EXHAUST_DUCT_ITEM, OPTICAL_POLISHER_ITEM, OPTICAL_SPINDLE_ITEM, CRYSTAL_RETORT_ITEM, PLATING_BATH_ITEM, COPPICE_MILL_ITEM, COPPICE_BED_ITEM, CANOPY_OPTIC_ITEM,
                CRYSTAL_BED_ITEM,
                ROCK_CONDENSER_ITEM, AMETHYST_COLLECTOR_ITEM,
                ELECTROLYSIS_CELL_ITEM, ARCANE_ASSEMBLER_ITEM,
                MOON_INFUSER_ITEM, MOON_LENS_ITEM, MOON_RESONATOR_ITEM, SURPLUS_COIL_ITEM, MOON_CAROUSEL_ITEM, CELL_RACK_ITEM, CELL_DOCK_ITEM,
                JIG_TABLE_ITEM, LOCATOR_TABLE_ITEM, ASSEMBLY_GANTRY_ITEM, KITTING_RAIL_ITEM, STOCK_GRIP_ITEM,
                PREASSEMBLY_HEAD_ITEM, ASSEMBLY_OUTFEED_ITEM,
                DIE_DRUM_ITEM, ORDER_RACK_ITEM, DEMAND_FEEDER_ITEM);

        var logistics = tab(tabs, main, "logistics", BELT_ITEM,
                BELT_ITEM, SPLITTER_ITEM, FUEL_BALANCER_ITEM, SPUR_ARM_ITEM, SAMPLE_SORTER_ITEM, MERGE_GATE_ITEM, FREIGHT_HUB_ITEM, FREIGHT_GALLERY_ITEM, FREIGHT_GATE_ITEM, ROLL_STAND_ITEM, CASING_PRESS_ITEM, CHUTE_ITEM,
                MECHANICAL_LIFT_ITEM, LANDING_HEAD_ITEM,
                TRANSFER_TRAY_ITEM, PICKER_ARM_ITEM, ROTARY_GRIPPER, TWIN_OUTFEED_ITEM, PAIRING_DRUM_ITEM,
                WORKS_CRATE_ITEM, STOCK_SENSOR_ITEM, STOCK_GATE_ITEM,
                METERED_FEEDER_ITEM, LOT_GATE_ITEM, BANDER_ITEM,
                PALLET_RACK_ITEM, STACKER_ITEM, STOCK_CAROUSEL_ITEM,
                CRANE_RAIL_ITEM, BRIDGE_CRANE_ITEM, CRANE_STOP_ITEM, CRANE_INDEXER_ITEM,
                ROPEWAY_STATION_ITEM, ROPE_MAST_ITEM, ROPE_TURN_ITEM, ROPE_LOADER_ITEM, FREIGHT_DISPATCHER_ITEM, RESTOCK_GAUGE_ITEM,
                SHUTTLE_DOCK_ITEM, WAYSIDE_LOADER_ITEM, LOADING_YOKE_ITEM, DISPATCH_MAST_ITEM, POINT_STAND_ITEM,
                MOON_POST_ITEM, PRISM_MIRROR_ITEM, PRISM_SELECTOR_ITEM,
                WEIGH_PAN_ITEM);

        var fluids = tab(tabs, logistics, "fluids", SURGE_TANK_ITEM,
                RIVER_PUMP_ITEM, FLUID_PIPE_ITEM, PIPE_STAND_ITEM, SADDLE_PIPE_ITEM,
                RELAY_PUMP_ITEM, BUCKET_DOCK_ITEM, EMPTY_CANISTER, WATER_CANISTER, REFLUX_STILL_ITEM, WASH_GALLERY_ITEM, MAKEUP_VALVE_ITEM, SHUTTLE_VALVE_ITEM, EQUALIZING_VALVE_ITEM, DOSE_METER_ITEM,
                SURGE_TANK_ITEM, FLOAT_SWITCH_ITEM,
                RISER_GLASS_ITEM, CISTERN_ITEM, CISTERN_VALVE_ITEM, SPILL_WEIR_ITEM, RAIN_TROUGH_ITEM, RAIN_CROWN_ITEM,
                FLOW_VANE_ITEM, FLOW_PLOTTER_ITEM, FLOW_CHART, SPLIT_YOKE_ITEM,
                FIN_BANK_ITEM, WET_TOWER_ITEM, LAVA_LADLE_ITEM);

        var power = tab(tabs, fluids, "power", STEAM_GENERATOR_ITEM,
                WATER_WHEEL_ITEM, SHAFT_ITEM, SHAFT_CLUTCH_ITEM, SHAFT_ELBOW_ITEM, SHAFT_FORK_ITEM,
                ELECTRIC_MOTOR_ITEM, FLYWHEEL_STARTER_ITEM,
                PENSTOCK_ITEM, HEAD_RUNNER_ITEM,
                STEAM_GENERATOR_ITEM, STEAM_DUCT_ITEM, STEAM_DRUM_ITEM, STEAM_ENGINE_ITEM, IMPULSE_TURBINE_ITEM, EXHAUST_TURBINE_ITEM, RETURN_CASING_ITEM, DRAFT_STACK_ITEM,
                RIDGE_TURBINE_ITEM, FOLDWING_TURBINE_ITEM,
                MOON_CELL_GENERATOR_ITEM, THERMOPILE_ITEM,
                POWER_CABLE_ITEM, SIGNAL_WIRE, POWER_DISCONNECT_ITEM, THERMAL_BREAKER_ITEM,
                SUPPLY_YOKE_ITEM, WIRE_BRIDGE_ITEM, FEEDER_GOVERNOR_ITEM,
                SPAN_MAST_ITEM, LINE_WINDING_ITEM, DEMAND_WATCH_ITEM, DEMAND_SLIP,
                POWER_ACCUMULATOR_ITEM, CAPACITOR_BANK_ITEM, CAPACITOR_TAP_ITEM, GRAVITY_WINCH_ITEM, WEIGHT_FRAME_ITEM,
                SUNWELL_ITEM, SUN_RISER_ITEM, SUN_CROWN_ITEM, HELIOSTAT_ITEM, DUSK_GLASS_ITEM);

        var automation = tab(tabs, power, "automation", FLAP_BOARD_ITEM,
                TALLY_COUNTER_ITEM, RATIO_BALANCE_ITEM, GAP_WATCH_ITEM,
                LINE_SEMAPHORE_ITEM, ROUTE_FLAG_ITEM, CALL_BOARD_ITEM,
                WITNESS_RELAY_ITEM, DEVIATION_RELAY_ITEM,
                CAM_DRUM_ITEM, PUNCHED_STRIP,
                CHART_RECORDER_ITEM, TRACE_ROLL, TAPE_DECK_ITEM, TAPE_SPLICER_ITEM,
                SHIFT_CLOCK_ITEM, SHIFT_CARD, INDICATOR_ROD_ITEM, FLAP_BOARD_ITEM);

        tab(tabs, automation, "structures", GALLERY_TRUSS_ITEM,
                MILL_FLOOR_ITEM, BAY_PANEL_ITEM, AZIMUTH_TILE_ITEM, PIER_COLUMN_ITEM, GALLERY_TRUSS_ITEM, GALLERY_STEPS_ITEM,
                SERVICE_DECK_ITEM, GUARD_RAIL_ITEM,
                WORK_LAMP_ITEM, INSET_LAMP_ITEM, HERON_LAMP_ITEM, YARD_LIGHT_ITEM, YARD_LENS_ITEM);
    }

    private static Identifier tab(DeferredRegister<CreativeModeTab> tabs, @Nullable Identifier previous, String path,
                                  DeferredItem<?> icon, DeferredItem<?>... items) {
        return tabs.register(path, () -> {
            var builder = CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.veilmatics." + path))
                    .icon(() -> icon.get().getDefaultInstance())
                    .displayItems(List.of(items));
            // Only order our own groups, never force a page or reorder other mods.
            if (previous != null) builder.withTabsBefore(previous);
            return builder.build();
        }).getId();
    }
}
