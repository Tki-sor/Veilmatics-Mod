package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.PowerProbeItem;
import io.github.tki_sor.veilmatics.simulation.BeltTransfer;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;
import net.minecraft.world.item.Item;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.neoforged.neoforge.registries.DeferredItem;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;

@EventBusSubscriber(value = Dist.CLIENT, modid = Veilmatics.MOD_ID)
public final class WorkshopItemTooltips {
    private static final String KEY = "tooltip.veilmatics.item.";
    private static final String RECOVER = "tooltip.veilmatics.transport_recover";
    private static final int PURPOSE = 0xe0d8c5;
    private static final int DETAIL = 0xc0b9ad;
    private static final int PROMPT = 0xa0aab5;

    private WorkshopItemTooltips() {}

    @SubscribeEvent
    public static void append(ItemTooltipEvent event) {
        // Creative tab search may gather tooltip text with no player. Avoid indexing setup notes there.
        if (!(event.getEntity() instanceof LocalPlayer) || event.getDisplay().hideTooltip()) return;
        var guide = Entries.BY_ITEM.get(event.getItemStack().getItem());
        if (guide == null) return;
        var mc = Minecraft.getInstance();
        var lines = event.getToolTip();
        int width = Math.clamp(mc.getWindow().getGuiScaledWidth() / 2, 120, 220);
        if (event.getItemStack().is(SITE_DOCKET.get())) {
            var folded = event.getItemStack().get(PRINT_RUN.get());
            if (folded != null) {
                add(lines, mc.font, Component.translatable("screen.veilmatics.kit.run.route"), PURPOSE, width);
                return;
            }
            if (event.getItemStack().has(RUN_PAGE.get())) {
                add(lines, mc.font, Component.translatable("screen.veilmatics.kit.run.add"), PURPOSE, width);
                return;
            }
        }
        add(lines, mc.font, Component.translatable(guide.purpose), PURPOSE, width);
        if (guide.details.isEmpty()) return;
        if (!(InputConstants.isKeyDown(InputConstants.KEY_LSHIFT) || InputConstants.isKeyDown(InputConstants.KEY_RSHIFT))) {
            lines.add(Component.translatable(KEY + "shift").withColor(PROMPT));
            return;
        }
        var sneak = mc.options.keyShift.getTranslatedKeyMessage();
        var use = mc.options.keyUse.getTranslatedKeyMessage();
        if (event.getItemStack().is(BELT_ITEM.get()))
            add(lines, mc.font, Component.translatable(KEY + "belt.travel", beltStep(false), beltStep(true)), DETAIL, width);
        for (var key : guide.details) {
            Component text = Component.translatable(key.indexOf('.') < 0 ? guide.prefix + "." + key : key, sneak, use);
            add(lines, mc.font, text, DETAIL, width);
        }
    }

    @SubscribeEvent
    public static void casingPreview(ScreenEvent.Render.Foreground event) {
        if (!(event.getScreen() instanceof InventoryScreen pack)) return;
        var player = Minecraft.getInstance().player;
        if (player == null || !player.inventoryMenu.getCarried().is(POWER_PROBE.get())) return;
        var fit = PowerProbeItem.fittingFor(player, pack.getRawHoveredSlot());
        if (fit == null) return;
        var g = event.getGuiGraphics();
        var hint = Component.translatable("tooltip.veilmatics.casing_preview",
                fit.getHoverName().copy().withColor(0x8cdcc5), fit.getCount()).withColor(PURPOSE);
        // Tooltip adornments must describe the previewed item, not the old
        // shell under the pointer (a vanilla barrel may become a mod crate).
        g.setComponentTooltipForNextFrame(Minecraft.getInstance().font, List.of(hint),
                g.mouseX(), g.mouseY(), fit, null);
    }

    private static String beltStep(boolean fast) {
        return EngineeringUnits.duration(Electrical.seconds(BeltTransfer.stepTicks(fast)));
    }

    private static void add(List<Component> lines, Font font, Component text, int color, int width) {
        lines.addAll(WorkshopNotes.lines(font, text, color, width));
    }

    private record Guide(String prefix, String purpose, List<String> details) {}

    /// Both item hovers and the research shelf describe the same machine.
    static @Nullable String purpose(Item item) {
        var guide = Entries.BY_ITEM.get(item);
        return guide == null ? null : guide.purpose;
    }

    private static Map.Entry<Item, Guide> about(DeferredItem<?> item, String... details) {
        var prefix = KEY + item.getId().getPath();
        return Map.entry(item.get(), new Guide(prefix, prefix + ".purpose", List.of(details)));
    }

    /// Some machine descriptions already live under the shorter process key.
    private static Map.Entry<Item, Guide> direct(DeferredItem<?> item, String... details) {
        var key = "tooltip.veilmatics." + item.getId().getPath();
        return Map.entry(item.get(), new Guide(key, key, List.of(details)));
    }

    private static final class Entries {
        private static final Map<Item, Guide> BY_ITEM = Map.ofEntries(
                about(BELT_ITEM, RECOVER, "reverse", "stencil"),
                about(CHUTE_ITEM, RECOVER),
                about(MECHANICAL_LIFT_ITEM, "setup", "relay", "casing"),
                about(LANDING_HEAD_ITEM, "setup", "casing"),
                about(SPLITTER_ITEM, "sample", "index", "casing"),
                about(FUEL_BALANCER_ITEM, "mount", "mode"),
                about(PAIRING_DRUM_ITEM, "ratio", "operate", "casing"),
                about(SHAFT_CLUTCH_ITEM),
                about(SHAFT_ELBOW_ITEM),
                about(SHAFT_FORK_ITEM, "fit", "pick", "mode"),
                about(FLOAT_SWITCH_ITEM, "dogs", "casing", "waterworks"),
                about(SADDLE_PIPE_ITEM, "fit", "turn", "meter"),
                about(SHUTTLE_VALVE_ITEM, "pair", "stop", "casing"),
                about(FLOW_PLOTTER_ITEM, "roll", "lock", "save"),
                about(FLOW_CHART, "cursors", "incident", "convert"),
                about(SPLIT_YOKE_ITEM, "weights", "trip", "read"),
                about(FLOW_VANE_ITEM, "port", "watch", "meter"),
                about(REFLUX_STILL_ITEM, "return", "power"),
                about(WASH_GALLERY_ITEM, "reach", "height"),
                about(WAREHOUSE_CONTROLLER_ITEM), about(WAREHOUSE_BAY_ITEM), about(WAREHOUSE_PORT_ITEM), about(WAREHOUSE_SHUTTLE_ITEM), about(WAREHOUSE_TRACK_ITEM),
                about(CANAL_LIFT_ITEM,"fit"),about(LOCK_GUIDE_ITEM,"fit"),about(LOCK_LANDING_ITEM,"fit"),about(LOCK_SLUICE_ITEM,"fit"),about(LOCK_RETURN_DOCK_ITEM,"fit"),about(LOCK_WEIGHBRIDGE_ITEM,"fit"),about(AQUEDUCT_ITEM),about(AQUEDUCT_PIER_ITEM),about(AQUEDUCT_WEIR_ITEM),about(RESERVOIR_GATE_ITEM),about(DAM_WALL_ITEM),about(DAM_CREST_ITEM),about(DAM_INTAKE_ITEM),
                about(WELL_HEAD_ITEM), about(WELL_RECHARGE_ITEM), about(WELL_SCREEN_ITEM),
                about(WATERWORKS_CORE_ITEM), about(VESSEL_CHAMBER_ITEM), about(VESSEL_GLASS_ITEM),
                about(SHORE_INTAKE_ITEM), about(VESSEL_IMPELLER_ITEM), about(CARBON_FILTER_ITEM), about(ION_COLUMN_ITEM), about(RINSE_HEAD_ITEM), about(RINSE_CANISTER), about(DEW_CHILLER_ITEM), about(DEW_COIL_ITEM), about(VESSEL_PORT_ITEM),
                about(MAKEUP_VALVE_ITEM, "dial", "priority", "bypass"),
                about(EQUALIZING_VALVE_ITEM, "mount", "reserve", "shut"),
                about(DOSE_METER_ITEM, "step", "casing"),
                about(FIN_BANK_ITEM, "air", "return", "casing"),
                about(WET_TOWER_ITEM, "draw", "trim"),
                about(PIPE_STAND_ITEM, "casing"),
                about(MILL_FLOOR_ITEM, "sleeper"),
                about(BAY_PANEL_ITEM, "joint"),
            about(AZIMUTH_TILE_ITEM, "tap"),
                about(PIER_COLUMN_ITEM, "joint"),
                about(GALLERY_TRUSS_ITEM),
                about(GALLERY_STEPS_ITEM),
                about(SERVICE_DECK_ITEM, "casing"),
                about(MOON_POST_ITEM, "mount", "cell", "hold"),
                about(PRISM_MIRROR_ITEM, "fit", "range"),
                about(PRISM_SELECTOR_ITEM, "fit", "index", "hold"),
                about(CRANE_RAIL_ITEM, "casing", "route"),
                about(POINT_STAND_ITEM, "mount", "sample", "power"),
                about(LOADING_YOKE_ITEM, "mount", "samples", "motion"),
                about(DISPATCH_MAST_ITEM, "mount", "sight", "range"),
                about(WAYSIDE_LOADER_ITEM, "mount", "bill", "stock", "power"),
                about(SHUTTLE_DOCK_ITEM, "mount", "bill", "power", "filter", "water"),
                about(TIPPLER_RING_ITEM, "mount"), about(TIPPLER_CRADLE_ITEM, "mount"), about(TIPPLER_DRIVE_ITEM, "mirror"),
                about(RAIL_FLUID_HEADER_ITEM,"mount","shared"),
                about(RAIL_FLUID_RISER_ITEM,"path"),
                about(RAIL_FLUID_COUPLER_ITEM,"mount","independent"),
                about(ROPEWAY_STATION_ITEM, "mount", "load", "power"),
                about(ROPE_MAST_ITEM, "mount"),
                about(ROPE_TURN_ITEM, "mount", "flow", "hold", "hand"),
            about(RESTOCK_GAUGE_ITEM, "mount", "order", "kit", "hand", "road"),
            about(FREIGHT_DISPATCHER_ITEM, "mount", "route", "flow", "hand"),
            about(ROPE_LOADER_ITEM, "mount", "flow", "hold", "hand"),
                about(BRIDGE_CRANE_ITEM, "mount", "sample", "power", "case"),
                about(FREIGHT_HUB_ITEM, "mount", "flow", "power"),
                about(FREIGHT_GALLERY_ITEM, "mount", "range"),
                about(FREIGHT_GATE_ITEM, "mount", "sample", "research", "hand"),
                about(MERGE_GATE_ITEM, "mount", "switch"),
                about(SPUR_ARM_ITEM, "mount", "ratio", "switch"),
                about(SAMPLE_SORTER_ITEM, "mount", "demand", "switch"),
                about(CRANE_INDEXER_ITEM, "mount", "order", "output"),
                about(BUCKET_BOOT_ITEM,"fit"), about(BUCKET_CHAIN_SECTION_ITEM,"fit"), about(BUCKET_ELEVATOR_HEAD_ITEM,"fit"),
                about(ROLL_STAND_ITEM, "mount", "switch", "power"),
                about(CASING_PRESS_ITEM, "mount", "switch", "power"),
                about(IRON_BLANK, "finish"),
                about(COPPER_STRIP, "wire"),
                about(COPPER_WIRE, "coil"),
                about(MOTOR_COIL, "motor"),
                about(MACHINE_CASING, "die"),
                about(CONTROL_CIRCUIT, "die"),
                about(PRECISION_BEARING, "die"),
                about(LOAD_SPECIMEN, "analyze"),
                about(INDUCTION_SPECIMEN, "analyze"),
                about(CRANE_STOP_ITEM, "mount", "chain", "order", "output"),
                about(GUARD_RAIL_ITEM, "casing"),
                about(HERON_LAMP_ITEM, "mirror", "gauge"),
                about(WORK_LAMP_ITEM, "daylight", "tooltip.veilmatics.lamp.contact", "casing"),
                about(YARD_LIGHT_ITEM, "mode", "banks", "link"),
                about(YARD_LENS_ITEM, "line", "power"),
                about(INSET_LAMP_ITEM, "strip", "tooltip.veilmatics.lamp.contact", "casing"),
                about(WORKS_CRATE_ITEM, "refit", "casing"),
                about(TWIN_OUTFEED_ITEM, "routing", "mode", "take"),
                about(WEIGH_PAN_ITEM, "pan", "stop", "output"),
                about(PALLET_RACK_ITEM, "doors", "ticket"),
                about(DEMAND_FEEDER_ITEM, "route", "meter", "bay", "line"),
                about(STOCK_CAROUSEL_ITEM, "stores", "power", "recover"),
                about(ORDER_RACK_ITEM, "feed", "collect", "pause"),
                about(DIE_DRUM_ITEM, "mount", "study", "restock", "copy", "return", "reuse", "drive", "release"),
                about(JIG_TABLE_ITEM, "program", "alternates", "supply", "order", "out", "limits", "align"),
                about(LOCATOR_TABLE_ITEM, "pair", "supply", "rate"),
                about(ASSEMBLY_GANTRY_ITEM, "mount", "program", "stock", "extend", "restock"),
                about(KITTING_RAIL_ITEM, "joints", "travel", "shipping"),
                about(STOCK_GRIP_ITEM, "mount", "stop"),
                about(ASSEMBLY_OUTFEED_ITEM, "mount", "rack", "docket", "order"),
                about(PREASSEMBLY_HEAD_ITEM, "mount", "parts", "work"),
                about(PICKER_ARM_ITEM, "stock", "teach", "clear", "work", "rotary"),
                about(ROTARY_GRIPPER, "straight", "recover"),
            about(TRANSFER_TRAY_ITEM, "deck", "stock"),
            about(CASE_ROLLER_ITEM, "dispatch", "unpack", "drive", "ports"),
            about(DISPATCH_TABLE_ITEM, "dock", "supply", "take", "power", "case"),
                about(STACKER_ITEM, "shaft", "select", "take"),
                about(WATER_WHEEL_ITEM),
                about(MECHANICAL_PRESS_ITEM, "casing"),
                about(BANDER_ITEM, "flow", "select", "take", "casing"),
                about(BLUEPRINT_BENCH_ITEM, "mount", "copy", "limit"),
                about(INDUSTRIAL_ANALYZER_ITEM, "feed", "power", "stop"),
                about(PHASE_LENS_ITEM, "mount", "feed", "power", "stop"),
                about(CANOPY_OPTIC_ITEM, "mount", "pay", "stop"),
                about(SAMPLE_TRACK_ITEM, "fit", "limits", "motion"),
                about(SAMPLE_CAROUSEL_ITEM, "feed", "power", "return", "stop"),
                about(PICKING_BENCH_ITEM, "order", "book", "grid", "ticket", "power", "casing"),
                about(PARCEL, "wrap", "tag"),
                about(MOON_INFUSER_ITEM, "mode"),
                about(MOON_STEEL),
                about(ALLOY_FURNACE_ITEM, "electric", "quench"),
                about(MOON_DRIVE, "quad"),
                about(MOON_CELL),
                about(CHARGED_MOON_CELL),
                about(MOON_RESONATOR_ITEM, "tune"),
                direct(ETCHING_TRANSFER_ITEM),
                direct(ETCHING_DIVERTER_ITEM),
                direct(SPECIMEN_FEED_ITEM),
                direct(RESONANT_RELAY_ITEM),
                about(SURPLUS_COIL_ITEM, "mount"),
                about(SLUICE_ITEM, "sample"),
                about(STEAM_GENERATOR_ITEM, "recover", "condensate"),
                about(STEAM_DUCT_ITEM, "fit", "gate", "route"),
                about(IMPULSE_TURBINE_ITEM, "fit", "pressure", "gate"),
                about(EXHAUST_TURBINE_ITEM, "fit", "draft", "reserve", "condense"),
                about(RETURN_CASING_ITEM, "fit", "limit"),
                about(DRAFT_STACK_ITEM, "fit", "limit"),
                about(STEAM_DRUM_ITEM, "tap", "charge", "reserve"),
                about(STEAM_ENGINE_ITEM, "drive", "rates", "stop"),
                about(POWER_CABLE_ITEM, "sleeper"),
                about(SIGNAL_WIRE, "reach", "stock"),
                about(FLUID_PIPE_ITEM, "sleeper"),
                about(ELECTROLYSIS_CELL_ITEM, "setup"),
                about(TERRACE_HEADGATE_ITEM, "setup"), about(TERRACE_INLET_ITEM, "setup"),
                about(REED_TERRACE_ITEM, "setup"), about(CANE_REEL_ITEM, "setup"), about(CANE_PLANTER_ITEM, "setup"),
                about(KELP_CAPSTAN_ITEM, "setup"), about(CULTURE_FLOAT_ITEM, "setup"), about(KELP_DROPPER_ITEM, "setup"), about(MARICULTURE_INLET_ITEM, "setup"),
                about(NURSERY_GLAZING_ITEM, "setup"), about(NURSERY_LAMP_ITEM, "setup"), about(CONDENSATE_GUTTER_ITEM, "setup"),
                direct(SILICA_PLATE),
                direct(LENS_BLANK),
                about(ETCHED_CRYSTAL),
                about(ARCANE_CHIP),
                about(RESONANT_FLUX),
                about(GEOLOGIC_SAMPLER, "sample", "chart"),
                about(PIT_WINDER_ITEM), about(SHAFT_COLLAR_ITEM), about(SKIP_GUIDE_ITEM),
                about(HEAD_SHEAVE_ITEM), about(ORE_TIPPLER_ITEM,"sample"),about(GANGUE_SCREEN_ITEM,"fitting"),about(PIT_CAPSTAN_ITEM),
                about(MINE_GALLERY_ITEM,"route"),about(ORE_DRAWBELL_ITEM,"survey"),about(COUNTERCAGE_DOCK_ITEM,"placement","brake"),
                about(SEISMIC_RECORDER_ITEM,"setup"),about(DROP_HAMMER_ITEM,"setup"),about(GEOPHONE_ITEM,"setup"),
                about(GEOTHERMAL_WELLHEAD_ITEM,"fit"),about(GEOTHERMAL_CASING_ITEM,"fit"),about(BORE_EXCHANGER_ITEM,"fit"),about(WELL_STEAM_VALVE_ITEM,"fit"),
                about(CALCINING_FIREBOX_ITEM,"fit"),about(KILN_DRAW_ARCH_ITEM,"fit"),about(KILN_CHARGE_BELL_ITEM,"fit"),about(FIRING_COURSE_ITEM,"fit"),about(KILN_CROSSFLUE_ITEM,"fit"),about(KILN_RECUPERATOR_ITEM,"fit"),about(CLAY_WASHER_ITEM,"fit"),about(SETTLING_BED_ITEM,"fit"),about(FILTER_PLATEN_ITEM,"fit"),about(CLAY_CUTTER_ITEM,"fit"),about(FORMING_WIRE_ITEM,"fit"),about(COUCH_ROLL_ITEM,"fit"),about(KILN_DRYING_RACK_ITEM,"fit"),about(WIRE_SAW_DRIVE_ITEM,"fit"),about(QUARRY_SHEAVE_ITEM,"fit"),about(QUARRY_SLIDE_ITEM,"fit"),about(QUARRY_CROSS_SLIDE_ITEM,"fit"),about(QUARRY_WATER_BOX_ITEM,"fit"),about(AGGREGATE_STACKER_ITEM,"fit"),about(STOCKYARD_APRON_ITEM,"fit"),about(STOCKYARD_REVETMENT_ITEM,"fit"),about(TOE_RECLAIMER_ITEM,"fit"),about(STOCKYARD_STACKWAY_ITEM,"fit"),about(STOCKYARD_TRIPPER_ITEM,"fit"),about(STOCKYARD_DRAW_GRATE_ITEM,"fit"),about(STOCKYARD_SPILLWAY_ITEM,"fit"),about(QUARRY_BACKFILL_CHUTE_ITEM,"fit","order"),about(QUARRY_GRADE_POST_ITEM,"fit","order","survey"),about(QUARRY_PAVING_RACK_ITEM,"fit","order"),about(QUARRY_SCRAPER_DOCK_ITEM,"fit","order"),about(DRESSING_MOTOR_ITEM,"fit"),about(DRESSING_BED_ITEM,"fit"),about(DRESSING_SAW_ITEM,"fit"),about(SAW_RUNWAY_ITEM,"fit"),about(TRAVELLING_SAW_ITEM,"fit"),
                about(ARCANE_ASSEMBLER_ITEM, "lock", "quad"),
                about(POWER_DISCONNECT_ITEM, "auto"),
                about(FEEDER_GOVERNOR_ITEM, "setting", "shunt", "load"),
                about(THERMAL_BREAKER_ITEM, "contact", "catch", "reset", "alarm"),
                about(WIRE_BRIDGE_ITEM, "fit", "turn", "load"),
                about(SUPPLY_YOKE_ITEM, "feed", "select", "lock", "contacts"),
                about(SPAN_MAST_ITEM, "setup", "tap", "loss", "hold"),
                about(LINE_WINDING_ITEM, "mount", "load", "link", "tap"),
                about(GRAVITY_WINCH_ITEM, "wind", "power", "shaft", "tap"),
                about(SUNWELL_ITEM, "fit", "light", "rate", "lock"),
                about(SUN_RISER_ITEM, "fit", "rate"),
                about(SUN_CROWN_ITEM, "fit", "sites"),
                about(HELIOSTAT_ITEM, "fit", "aim", "rate"),
                about(MOON_LENS_ITEM, "fit", "aim", "rate"),
                about(MOON_CAROUSEL_ITEM, "fit", "load", "hold"),
                about(LUNARIUM_ITEM), about(LUNAR_APERTURE_ITEM), about(LUNAR_FEED_ITEM), about(LUNAR_DISCHARGE_ITEM),
                about(CELL_RACK_ITEM, "fit", "load", "hold"),
                about(CELL_DOCK_ITEM, "fit", "load", "route", "hold"),
                about(DUSK_GLASS_ITEM, "fit", "rate", "mode"),
                about(DEMAND_WATCH_ITEM, "fit", "mode", "store", "rate", "slip"),
                about(DEMAND_SLIP, "mark", "apply"),
                about(WEIGHT_FRAME_ITEM, "mount", "reserve", "unlock"),
                about(POWERED_MINE_ITEM, "setup", "casing"),
                about(LODE_GAUGE_ITEM, "read", "link"),
                about(CRYSTAL_PAN_ITEM, "connect", "rate"),
                about(HYDRO_HOIST_ITEM, "setup", "supply"),
                about(HOIST_FRAME_ITEM, "charge", "trays"),
                about(RETURN_TRAY_ITEM, "shape"),
                about(HOIST_BALANCE_ITEM, "arm"),
                about(ORE_CRUSHER_ITEM, "setup", "stone", "stands"),
                about(CRUSHER_ROLL_ITEM, "setup"),
                about(RECOVERY_SLUICE_ITEM, "setup"),
            about(SALVAGE_BENCH_ITEM, "setup", "return"),
                about(MAGNETIC_SEPARATOR_ITEM, "feed", "cuts"),
                about(TIMBER_MILL_ITEM, "feed", "paper"),
                about(PULP_SCREEN_ITEM, "frame", "cost"),
                about(CRUSHED_IRON),
                about(CRUSHED_COPPER),
                about(RIFFLE_TABLE_ITEM, "setup", "flow", "casing"),
                about(BLAST_FOUNDRY_ITEM, "inlet", "sample", "fuel", "rate", "flow"),
                about(BLAST_SECTION_ITEM, "height", "charge", "feed"),
                about(CHARCOAL_KILN_ITEM, "rate", "fuel", "hold"),
                about(KILN_CHAMBER_ITEM, "mount"),
                about(BLAST_STOVE_ITEM, "shape", "rich", "steel"),
                about(WASH_HEADWORKS_ITEM, "feed"),
                about(WASH_FLUME_ITEM, "drop"),
                about(GRAVITY_SCREEN_ITEM, "outlet"),
                about(MAGNETIC_DRUM_ITEM, "outlet"),
                about(INDUCTION_HEARTH_ITEM, "setup", "boot"),
                about(MELT_CRUCIBLE_ITEM, "fit"),
                about(HEARTH_WINDING_ITEM, "fit"),
                about(CHARGE_HATCH_ITEM, "fit"),
                about(CASTING_TAP_ITEM, "fit"),
                about(FOUNDRY_TUYERE_ITEM, "fit"),
                about(CHARGE_REGENERATOR_ITEM, "fit"),
                about(INDUCTION_COIL_ITEM, "fit", "load", "carbon", "control"),
                about(WIRE_MILL_ITEM, "drive", "wind"),
                about(WINDING_HEAD_ITEM, "attach", "power"),
                about(SHAFT_ALTERNATOR_ITEM, "shaft", "power"),
                about(ROTOR_BED_ITEM, "axis"),
                about(FIELD_COIL_ITEM, "pair"),
                about(ROTOR_TAKEOFF_ITEM, "fit"),
                about(STRIP_PAYOFF_ITEM, "feed", "power"),
                about(CONTINUOUS_CASTER_ITEM, "cast", "hot"),
                about(CHILL_ROLL_ITEM, "link", "power"),
                about(CASTING_TROUGH_ITEM, "pour", "bend"),
                about(CASTING_DIVERTER_ITEM, "signal", "swap"),
                about(CARBON_HEAD_ITEM, "fuel", "water"),
                about(GEAR_LATHE_ITEM, "cut", "batch"),
                about(INDEXING_HEAD_ITEM, "link", "cost"),
                about(PRECISION_WORKS_ITEM, "form", "drive", "order"),
                about(PROFILE_SPINDLE_ITEM, "form", "fit"),
                about(TRAVERSE_WAY_ITEM, "mount", "travel"),
                about(TRAVERSE_INDEX_ITEM,"mount","travel"),
                about(SPINDLE_TURNOUT_ITEM,"mount","control"),
                about(PORTAL_HEADSTOCK_ITEM,"lay","feed","unload"),about(PORTAL_SPAR_ITEM,"lay"),about(TWIN_RUNWAY_ITEM,"share"),about(SPINDLE_TURRET_ITEM,"mount","order"),about(BEAM_STEADY_ITEM,"set","stock"),about(QUILL_STAGE_ITEM,"install","drive"),about(TOOL_EXCHANGE_ITEM,"mount","stock"),about(PALLET_CHANGER_ITEM,"install","route"),about(INDEX_BEARING_ITEM,"balance","sweep"),about(DRILL_JIG_ITEM,"layout","paper"),about(PORTAL_LANDING_ITEM,"lay","hold"),
                about(ROTARY_FIXTURE_ITEM, "cut", "fit"),
                about(PIPE_VISE_ITEM,"bore","seal"),
                about(BORING_SLIDE_ITEM, "dock", "rough"),
                about(WORKHOLDING_BED_ITEM, "stock", "cycle"),
                about(MACHINING_PORT_ITEM, "stock"),
                about(MACHINING_DRIVE_ITEM, "zone", "grid", "order"),
                about(STEEL_GEAR, "drive"),
                about(FORMING_DIE_ITEM, "setup", "cycle"),
                about(SWAGE_MILL_ITEM, "setup", "cycle", "casing"),
                about(POWER_ACCUMULATOR_ITEM, "reserve"),
                about(CAPACITOR_BANK_ITEM, "stack"),
                about(CAPACITOR_TAP_ITEM, "feed"),
                about(STOCK_SENSOR_ITEM, "threshold", "casing"),
                about(STOCK_GATE_ITEM, "amount", "casing"),
                about(TALLY_COUNTER_ITEM, "batch", "sample", "zero"),
                about(ROUTE_FLAG_ITEM, "mount", "shape", "look", "read"),
                about(LINE_SEMAPHORE_ITEM, "post", "watch", "reset"),
                about(CHART_RECORDER_ITEM, "wind", "copy", "period"),
                about(SHIFT_CARD, "punch", "pair", "pin"),
                about(TRACE_ROLL, "view", "read", "play", "splice"),
                about(SITE_CASE, "claim", "tray", "load", "extend"),
                about(SITE_DOCKET, "press", "adopt", "extra", "study"),
                about(TAPE_SPLICER_ITEM, "load", "edit", "print"),
                about(WITNESS_RELAY_ITEM, "dial", "pins", "mark", "clear"),
                about(DEVIATION_RELAY_ITEM, "dial", "pins", "mark", "clear"),
                about(RATIO_BALANCE_ITEM, "dial", "pins", "mark", "clear"),
                about(SHIFT_CLOCK_ITEM, "touch", "goal", "hands", "verdict"),
                about(LOT_GATE_ITEM, "pass", "set", "start", "copy", "order"),
                about(INDICATOR_ROD_ITEM, "path", "select", "probe"),
                about(FLAP_BOARD_ITEM, "touch", "chain", "controls", "scale"),
                about(TAPE_DECK_ITEM, "load", "start", "set", "order"),
                about(GAP_WATCH_ITEM, "limit", "learn", "trip", "stop"),
                about(CALL_BOARD_ITEM, "wire", "answer", "order", "stamp"),
                about(CAM_DRUM_ITEM, "wire", "reset", "wind", "paper"),
                about(PUNCHED_STRIP, "copy", "draft"),
                about(MOON_CELL_GENERATOR_ITEM, "return"),
                about(POWER_PROBE, "pin", "trace", "casing", "tooltip.veilmatics.item.works_crate.refit"),
                about(METERED_FEEDER_ITEM, "sample", "ladle"),
                about(LAVA_LADLE_ITEM, "stroke", "casing"),
                about(ELECTRIC_MOTOR_ITEM),
                about(FLYWHEEL_STARTER_ITEM, "mount", "coil", "trip"),
                about(AMETHYST_COLLECTOR_ITEM, "setup"),
                about(RIVER_PUMP_ITEM, "drive", "relay"),
                about(RELAY_PUMP_ITEM, "gear", "casing"),
                about(HEAD_RUNNER_ITEM, "seat", "bypass", "limit"),
                direct(CRYSTAL_RETORT_ITEM, "feed", "loop"),
                direct(PLATING_BATH_ITEM, "feed", "cycle"),
                direct(OPTICAL_POLISHER_ITEM, "feed", "cycle"),
                direct(OPTICAL_SPINDLE_ITEM, "mount", "bill"),
                direct(BUCKET_DOCK_ITEM, "feed", "cycle", "wagon"),
                about(DYNAMO_BEARING_ITEM,"fit"),about(ARMATURE_STACK_ITEM,"fit"),about(ARMATURE_CHEEK_ITEM,"fit"),about(DYNAMO_TAIL_BEARING_ITEM,"fit"),about(FIELD_POLE_ITEM,"fit"),about(RETURN_YOKE_ITEM,"fit"),about(WOUND_YOKE_ITEM,"fit"),about(THROUGH_BEARING_ITEM,"fit"),about(FIELD_CONTACTOR_ITEM,"fit"),about(DYNAMO_BRUSH_ITEM,"fit"),
                about(HEARTH_LIFT_ITEM,"fit"),about(HEARTH_CHARGER_ITEM,"fit"),about(WALKING_HEARTH_ITEM,"fit"),about(HEARTH_FIREBOX_ITEM,"fit"),about(SOAK_ARCH_ITEM,"fit"),about(HEARTH_EXIT_ITEM,"fit"),
                about(QUENCH_RAIL_ITEM,"fit"),about(FORGE_PICKUP_ITEM,"fit"),about(QUENCH_DRAIN_ITEM,"fit"),
                about(QUENCH_HOOK_ITEM,"fit"),about(QUENCH_TROUGH_ITEM,"fit"),about(QUENCH_MANIFOLD_ITEM,"fit"),about(QUENCH_APRON_ITEM,"fit"),about(HARDENED_MANDREL,"fit"),about(HARDENED_RACE,"fit"),
                about(FORGE_HOIST_ITEM,"fit"),about(FORGE_ROPE_DRUM_ITEM,"fit"),about(FORGE_RUNNING_BLOCK_ITEM,"fit"),about(FORGE_UPRIGHT_ITEM,"fit"),about(FORGE_CROSSBEAM_ITEM,"fit"),about(HAMMER_TUP_ITEM,"fit"),about(SWAGE_ANVIL_ITEM,"fit"),about(RING_FULLER_ITEM,"fit"),about(FORGE_HEARTH_ITEM,"fit"),about(STEPPED_SHAFT,"fit"),about(FORGED_RING,"fit"),
                about(ROLL_BENDER_ITEM,"fit"), about(BENDING_ROLL_ITEM,"fit"), about(ROLL_CHOCK_ITEM,"fit"), about(SCREWDOWN_CHOCK_ITEM,"fit"), about(SHEET_FEED_TABLE_ITEM,"fit"), about(SHEET_TAKEOFF_TABLE_ITEM,"fit"), about(TRAIN_FIELD_END_ITEM,"fit"), about(TRAIN_COOLER_ITEM,"fit"), about(TRAIN_RETURN_TAP_ITEM,"fit"), about(TRAIN_ALTERNATOR_ITEM,"fit"), about(TRAIN_THRUST_BEARING_ITEM,"fit"), about(TRAIN_IMPULSE_WHEEL_ITEM,"fit"), about(TRAIN_EXPANSION_WHEEL_ITEM,"fit"), about(TRAIN_DIFFUSER_ITEM,"fit"), about(TRAIN_STEAM_CHEST_ITEM,"fit"), about(TRAIN_INLET_ITEM,"fit"), about(TRAIN_EXHAUST_ITEM,"fit"), about(ENGINE_MAIN_BEARING_ITEM,"fit"), about(ENGINE_CRANK_THROW_ITEM,"fit"), about(CROSSHEAD_GUIDE_ITEM,"fit"), about(POWER_CYLINDER_ITEM,"fit"), about(CROSSHEAD_PUMP_ITEM,"fit"),
                about(WHEEL_BEARING_ITEM,"fit"), about(WHEEL_AXLE_ITEM,"fit"), about(WHEEL_SPOKE_ITEM,"fit"), about(WHEEL_BUCKET_ITEM,"fit"), about(WHEEL_NOZZLE_ITEM,"fit"), about(WHEEL_TAILRACE_ITEM,"fit"), about(WHEEL_SHAFT_END_ITEM,"fit"), about(ENGINE_STEAM_CHEST_ITEM,"fit"), about(ENGINE_EXHAUST_HOOD_ITEM,"fit"), about(ENGINE_OUTPUT_BEARING_ITEM,"fit"),
                direct(COMPRESSED_AIR_FLASK),
                about(AIR_MANIFOLD_ITEM,"fit"), about(AIR_RECEIVER_ITEM,"fit"), about(PRESSURE_SHELL_ITEM,"fit"), about(PRESSURE_MANWAY_ITEM,"fit"), about(PISTON_COMPRESSOR_ITEM,"fit"), about(AIR_EXPANDER_ITEM,"fit"), about(AIR_BOTTLE_DOCK_ITEM,"fit"), about(AIR_PRIORITY_VALVE_ITEM,"fit"),
                direct(EMPTY_CANISTER),
                direct(WATER_CANISTER),
                about(BRINE_WORKS_ITEM, "setup"), about(BRINE_VAT_ITEM, "setup"), about(GROWTH_RACK_ITEM, "setup"), about(BRINE_HEADER_ITEM, "setup"),
                direct(ETCHING_HALL_ITEM, "assembly", "cycle"),
                direct(ETCHING_BATH_ITEM, "assembly"), direct(ETCHING_ELECTRODE_ITEM, "assembly"),
                direct(ETCHING_STOCK_ITEM, "assembly"), direct(ETCHING_CRYSTAL_ITEM, "assembly"),
                direct(ETCHING_GRAINS_ITEM, "assembly"), direct(ETCHING_RINSE_ITEM, "assembly"),
                about(GLASSWORKS_CORE_ITEM, "setup"), about(GLASSWORKS_BATH_ITEM, "setup"),
                about(GLASSWORKS_ELECTRODE_ITEM, "setup"), about(GLASSWORKS_MOUTH_ITEM, "setup"),
                direct(GLASS_KILN_ITEM, "feed", "cycle", "rollers"),
                about(ANNEALING_ROLL_ITEM, "turn", "water", "stop"),
                about(COOLING_HOOD_ITEM, "vent"),
                about(EXHAUST_DUCT_ITEM, "vent"),
                about(STEAM_RESERVOIR_ITEM), about(STEAM_VESSEL_ITEM), about(STEAM_RECEIVER_ITEM), about(STEAM_HEADER_ITEM),
                about(COASTAL_STILL_ITEM, "setup"), about(FLASH_VESSEL_ITEM, "setup"), about(DISTILLER_BUNDLE_ITEM, "setup"), about(DESAL_PORT_ITEM, "setup"),
                about(CONDENSER_CORE_ITEM), about(CONDENSER_RECEIVER_ITEM),
                about(CONDENSER_FINS_ITEM), about(CONDENSER_DRAIN_ITEM),
                direct(PLANT_FRAME_ITEM), direct(ISOLATION_FRAME_ITEM),
                direct(COPPICE_MILL_ITEM, "orchard", "cycle"),
                direct(COPPICE_BED_ITEM, "crown", "cut"),
                direct(CRYSTAL_BED_ITEM, "layout", "batch"),
                about(ROCK_CONDENSER_ITEM, "material", "couple"),
                about(THERMOPILE_ITEM, "supply", "control", "casing"),
                about(SPILL_WEIR_ITEM, "connect", "adjust", "topoff"),
                about(PENSTOCK_ITEM, "join", "tap", "stock", "gate"),
                about(HEAT_BRIDGE_ITEM),
                about(RIDGE_TURBINE_ITEM, "survey"),
                about(SWITCHBOARD_ITEM,"fit","alternate"), about(INCOMING_FEEDER_ITEM,"fit"), about(STORAGE_BAY_ITEM,"fit"), about(BUS_WINDING_ITEM,"fit"), about(OUTGOING_FEEDER_ITEM,"fit"),
                about(SAIL_BEARING_ITEM,"fit","balance"), about(CANVAS_VANE_ITEM,"fit"), about(COPPER_VANE_ITEM,"fit"), about(ROTOR_WEIGHT_ITEM,"fit"), about(INERTIA_SPINDLE_ITEM,"fit"), about(FLYWHEEL_AXLE_ITEM,"fit"), about(FLYWHEEL_SPOKE_ITEM,"fit"), about(FLYWHEEL_RIM_ITEM,"fit"), about(FLYWHEEL_CLUTCH_ITEM,"fit"), about(GEARBOX_INLET_ITEM,"fit"), about(GEARBOX_TAKEOFF_ITEM,"fit"), about(GEARBOX_SELECTOR_ITEM,"fit"), about(LINE_PULLEY_ITEM,"fit"), about(BELT_TAKE_UP_ITEM,"fit"), about(PINION_WHEEL_ITEM,"fit"), about(BULL_WHEEL_ITEM,"fit"), about(LINE_SHAFT_POST_ITEM,"fit"), about(WIND_MAST_ITEM, "fit"), about(WIND_FOOT_ITEM, "fit"),
                about(FOLDWING_TURBINE_ITEM, "sweep", "survey", "power")
        );
    }
}
