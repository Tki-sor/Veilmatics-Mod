package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.RecoverySluiceBlock;
import io.github.tki_sor.veilmatics.server.RiffleBlock;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer;
import io.github.tki_sor.veilmatics.client.processscene.BenchStand;
import io.github.tki_sor.veilmatics.research.TechTree;
import io.github.tki_sor.veilmatics.server.BlastSectionBlock;
import io.github.tki_sor.veilmatics.server.BlastStoveBlock;
import io.github.tki_sor.veilmatics.server.ElectricWorkshopBlock;
import io.github.tki_sor.veilmatics.server.FinBankBlock;
import io.github.tki_sor.veilmatics.server.HoistFrameBlock;
import io.github.tki_sor.veilmatics.server.HydroHoistBlock;
import io.github.tki_sor.veilmatics.server.OpticalPolisherBlock;
import io.github.tki_sor.veilmatics.server.OpticalSpindleBlock;
import io.github.tki_sor.veilmatics.server.PlatingBathBlock;
import io.github.tki_sor.veilmatics.simulation.Coppice;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.server.SteamDrumBlock;
import io.github.tki_sor.veilmatics.simulation.CellMotion;
import io.github.tki_sor.veilmatics.simulation.HotBlast;
import io.github.tki_sor.veilmatics.simulation.HydraulicLift;
import io.github.tki_sor.veilmatics.simulation.PressureBank;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import io.github.tki_sor.veilmatics.server.SwageBlock;
import io.github.tki_sor.veilmatics.server.FormingDieBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

import java.util.List;

import static net.minecraft.world.level.block.PipeBlock.PROPERTY_BY_DIRECTION;

/// The workshop camera looks north into a model. Positions here use normal world
/// axes; only the handoff to the workbench changes the sign of X and Z.
final class ResearchScene {
    record Layout(float yaw, float pitch, float width, float height, float depth, float lift) {
        Layout(float yaw, float pitch, float width, float height, float depth) {
            this(yaw, pitch, width, height, depth, 0);
        }

        /// Keep the same magnification while orbiting until a long girder or
        /// conveyor would leave the frame. Explicit wheel zoom still wins.
        float fit(int w, int h, float heading, float elevation) {
            double home = .89 * span(w, h, yaw, pitch);
            if (heading == yaw && elevation == pitch) return (float) home;
            return (float) Math.min(home, .965 * span(w, h, heading, elevation));
        }

        private double span(int w, int h, float heading, float elevation) {
            double a = Math.toRadians(heading), b = Math.toRadians(Math.abs(elevation));
            double cos = Math.abs(Math.cos(a)), sin = Math.abs(Math.sin(a));
            double across = width * cos + depth * sin;
            double tall = height * Math.cos(b) + (depth * cos + width * sin) * Math.sin(b);
            return Math.min(w / across, h / tall);
        }
    }

    private final ItemStack icon, item;
    private final String name, exhibit;
    private static final List<Direction> GLASS_PATH = List.of(Direction.WEST, Direction.WEST,
            Direction.NORTH, Direction.EAST, Direction.EAST);
    private static final List<Direction> FLANKS = List.of(Direction.WEST, Direction.EAST);
    private final Layout layout;
    private final BenchStand stand;
    private final BenchRenderer.Models models = new BenchRenderer.Models();
    private final WashFloorExhibit washFloor;
    private final FoundrySpecimen foundry;
    private final CondenserExhibit condenser;
    private final PressureHallExhibit pressure;
    private final LunariumExhibit lunarium;
    private final AnalyzerPreview analyzer;
    private final ReservoirPreview reservoir;
    private final WindFarmPreview ridge;
    private final WaterworksExhibit waterworks;
    private final io.github.tki_sor.veilmatics.client.processscene.WellGalleryExhibit groundwater;
    private final SwitchyardPreview switchyard;
    private final CrystalHousePreview crystalHouse;
    private final InertiaExhibit inertia;
    private final io.github.tki_sor.veilmatics.client.processscene.TerraceExhibit valley;
    private final CoastalStillExhibit coast;
    private final GearWorkshopPreview gears;
    private final GlassworksExhibit glassPlant;
    private final WarehouseExhibit warehouse;
    private final DeckIcons icons = new DeckIcons(Minecraft.getInstance().getItemModelResolver());
    private final DriftExhibit drift;
    private final CellTray tray = new CellTray(icons);
    private final AssemblyLoad assembling = new AssemblyLoad(icons);

    ResearchScene(String techId, ItemStack stack, boolean explicit) {
        icon = stack.copy();
        item = explicit ? icon : specimen(techId, icon);
        var key = BuiltInRegistries.ITEM.getKey(item.getItem());
        name = key.getNamespace().equals(Veilmatics.MOD_ID) ? key.getPath() : key.toString();
        // Keep the part in context. A bed with no retort or a bare rail tells
        // very little about what the player actually connects it to.
        exhibit = switch (name) {
            case "chill_roll", "carbon_head", "casting_trough", "casting_diverter" -> "continuous_caster";
            case "boring_slide", "profile_spindle", "pipe_vise", "rotary_fixture", "traverse_way", "traverse_index", "workholding_bed", "machining_port", "machining_drive" -> "precision_works";
            case "indexing_head" -> "gear_lathe";
            case "pulp_screen" -> "timber_mill";
            case "rotor_bed", "field_coil", "rotor_takeoff" -> "shaft_alternator";
            case "winding_head", "strip_payoff" -> "wire_mill";
            case "annealing_roll", "cooling_hood", "exhaust_duct" -> "glass_kiln";
            case "lens_blank" -> "optical_polisher";
            case "empty_canister", "water_canister" -> "water_train";
            case "coppice_bed", "canopy_optic" -> "coppice_mill";
            case "crystal_bed" -> "crystal_retort";
            case "wash_gallery", "makeup_valve" -> "reflux_still";
            case "shaft_collar","skip_guide","head_sheave","ore_tippler" -> "pit_winder";
            case "mine_gallery","ore_drawbell" -> "mine_drift";
            case "hoist_frame", "return_tray", "hoist_balance" -> "hydro_hoist";
            case "blast_section", "blast_stove", "induction_coil" -> "blast_foundry";
            case "kitting_rail", "stock_grip", "preassembly_head", "locator_table", "jig_table" -> "assembly_gantry";
            case "rope_loader" -> "ropeway_station";
            case "freight_gallery", "freight_gate" -> "freight_hub";
            default -> name;
        };
        gears=switch(name){
            case "line_pulley","belt_take_up" -> new GearWorkshopPreview(false,false,true);
            case "gearbox_selector" -> new GearWorkshopPreview(true,true);
            case "gearbox_inlet","pinion_wheel" -> new GearWorkshopPreview(false);
            case "gearbox_takeoff","bull_wheel","line_shaft_post" -> new GearWorkshopPreview(true);
            default -> null;
        };
        drift=exhibit.equals("mine_drift")?new DriftExhibit():null;
        inertia=switch(name){
            case "inertia_spindle","flywheel_axle","flywheel_clutch" -> new InertiaExhibit(false);
            case "flywheel_rim","flywheel_spoke" -> new InertiaExhibit(true);
            default -> null;
        };
        switchyard = switch(name) {
            case "switchboard", "incoming_feeder", "outgoing_feeder" -> new SwitchyardPreview(true);
            case "bus_winding", "storage_bay" -> new SwitchyardPreview(false);
            default -> null;
        };
        crystalHouse = switch(name){
            case "brine_works","brine_vat","growth_rack","brine_header"->new CrystalHousePreview(name);
            default->null;};
        valley = switch(name){case "reservoir_gate","dam_wall","dam_crest","dam_intake" -> new io.github.tki_sor.veilmatics.client.processscene.TerraceExhibit();default -> null;};
        coast = switch(name){case "coastal_still","desal_port","flash_vessel","distiller_bundle" -> new CoastalStillExhibit();default -> null;};
        glassPlant = switch(name) {
            case "glassworks_core", "glassworks_bath", "glassworks_electrode", "glassworks_mouth" -> new GlassworksExhibit(name);
            default -> null;
        };
        ridge = switch(name) {
            case "rotor_weight" -> new WindFarmPreview(false,3);
            case "sail_bearing","canvas_vane","copper_vane" -> new WindFarmPreview(false,name.equals("canvas_vane")?1:2);
            case "wind_foot", "wind_mast" -> new WindFarmPreview(name.equals("wind_foot"));
            default -> null;
        };
        warehouse = switch(name){
            case "warehouse_controller","warehouse_shuttle" -> new WarehouseExhibit(true);
            case "warehouse_bay","warehouse_port" -> new WarehouseExhibit(false);
            case "warehouse_track" -> new WarehouseExhibit(io.github.tki_sor.veilmatics.server.WarehouseLayouts.aisles());
            default -> null;
        };
        groundwater=switch(name){case "well_recharge","well_head","well_screen"->new io.github.tki_sor.veilmatics.client.processscene.WellGalleryExhibit();default->null;};
        waterworks = switch(name){
            case "waterworks_core","vessel_chamber","vessel_glass","vessel_impeller","vessel_port" -> new WaterworksExhibit(name);
            default -> null;
        };
        reservoir = switch (name) {
            case "cistern", "cistern_valve" -> new ReservoirPreview(name.equals("cistern_valve"));
            default -> null;
        };
        washFloor = switch (name) {
            case "wash_headworks","wash_flume","gravity_screen","magnetic_drum" -> new WashFloorExhibit();
            default -> null;
        };
        foundry = switch (name) {
            case "charge_regenerator" -> new FoundrySpecimen(false,true);
            case "induction_hearth", "charge_hatch", "casting_tap", "melt_crucible", "hearth_winding" -> new FoundrySpecimen(name.equals("melt_crucible") || name.equals("hearth_winding"));
            default -> null;
        };
        pressure = switch (name) {
            case "steam_reservoir", "steam_vessel" -> new PressureHallExhibit(true);
            case "steam_receiver", "steam_header" -> new PressureHallExhibit(false);
            default -> null;
        };
        lunarium = switch (name) {
            case "lunarium", "lunar_aperture", "lunar_bank" -> new LunariumExhibit(true);
            case "lunar_feed", "lunar_discharge" -> new LunariumExhibit(false);
            case "lunar_temper" -> new LunariumExhibit(true,true);
            case "lunar_grid_tap" -> new LunariumExhibit(true,false,true);
            case "lunar_heat_receiver" -> new LunariumExhibit(true,true,true,true);
            default -> null;
        };
        condenser = switch (name) {
            case "steam_condenser", "condenser_fins" -> new CondenserExhibit(true);
            case "condenser_receiver", "condenser_drain" -> new CondenserExhibit(false);
            default -> null;
        };
        analyzer = switch (name) {
            case "industrial_analyzer" -> AnalyzerPreview.starter(icons);
            case "phase_lens", "cell_rack" -> AnalyzerPreview.optics(icons, techId);
            default -> null;
        };
        layout = valley != null ? new Layout(136,36,5,4,7,.04f) : gears != null ? gears.layout() : coast != null ? coast.layout() : washFloor != null ? washFloor.layout() : lunarium != null ? lunarium.layout() : crystalHouse != null ? crystalHouse.layout() : pressure != null ? pressure.layout() : glassPlant != null ? glassPlant.layout() : condenser != null ? condenser.layout() : foundry != null ? foundry.layout() : switch (name) {
            case "precision_bearing", "control_circuit", "assembly_gantry", "assembly_outfeed" -> FabricationPreview.layout(name);
            case "picker_arm", "rotary_gripper" -> new Layout(-10, 30, 3, 1.37f, 1.66f, -.12f);
            case "kitting_rail" -> new Layout(-155, 48, 3, 1.76f, 2);
            case "stock_grip" -> new Layout(137, 22, 3, 1.76f, 2);
            case "locator_table" -> new Layout(-9, 18, 3, 1.76f, 2);
            case "jig_table" -> new Layout(29, 26, 3, 1.76f, 2);
            case "rope_loader" -> new Layout(-27, 21, 5, 2, 1, .05f);
            case "freight_gallery" -> new Layout(28, 49, 3, .62f, 3, -.18f);
            case "freight_gate" -> new Layout(61, 28, 3, .62f, 3, -.18f);
            case "sample_sorter" -> new Layout(-24, 42, 3, 1.82f, 3, -.34f);
            case "splitter" -> new Layout(16, 51, 2.55f, .62f, 2.55f, .25f);
            case "bridge_crane" -> new Layout(-18, 18, 4, 3, 1, .025f);
            case "restock_gauge" -> new Layout(-15, 30, 5, 1.62f, 1.1f, .15f);
            case "casing_press" -> new Layout(-45, 31, 3, 1.76f, 1, .16f);
            case "dispatch_mast" -> new Layout(24, 26, 7, 2.2f, 2, -.1f);
            case "loading_yoke" -> new Layout(-38, 29, 5, 3, 5, -.1f);
            case "wayside_loader" -> new Layout(-20, 33, 5, 1.75f, 3, -.12f);
            case "freight_dispatcher" -> new Layout(-12, 23, 7, 2, 2, .04f);
            case "ropeway_station" -> new Layout(13, 24, 5, 2, 1, .05f);
            case "freight_hub" -> new Layout(-25, 42, 3, .62f, 3, -.18f);
            case "arcane_assembler" -> new Layout(-34, 30, 1, 1, 1, .09f);
            case "electrolysis_cell" -> new Layout(-28, 42, 1, .94f, 1, .125f);
            case "impulse_turbine" -> new Layout(-53, 26, 1, 1, 2, .08f);
            case "steam_generator" -> new Layout(42, 25, 1, 1, 1);
            case "electric_motor", "mechanical_press", "steam_engine" -> new Layout(-14, 22, 3, 1, 3, .06f);
            case "well_recharge","well_head","well_screen" -> new Layout(18,23,6,3.4f,3,.01f);
            case "river_pump" -> new Layout(-24, 24, 4, 1.32f, 1.24f, .04f);
            case "steam_duct" -> new Layout(-14, 31, 3, 1, 1, .04f);
            case "steam_drum" -> new Layout(29, 24, 3, 1, 1, .06f);
            case "crusher_roll" -> new Layout(-32, 39, 2, 1, 2, .1f);
            case "recovery_sluice" -> new Layout(33, 34, 2, 2, 2, .45f);
            case "optical_spindle" -> new Layout(-22, 42, 2, 1.12f, 2, .08f);
            case "salvage_bench", "ore_crusher" -> new Layout(-34, 30, 1, 1, 1, .08f);
            case "waterworks_core","vessel_chamber","vessel_glass","vessel_impeller","vessel_port" -> waterworks.layout();
            case "warehouse_controller","warehouse_shuttle","warehouse_bay","warehouse_port" -> warehouse.layout();
            case "cistern" -> new Layout(-31, 25, 2, 2, 2, .11f);
            case "cistern_valve" -> new Layout(-42, 24, 3, 2, 3, .08f);
            case "glass_kiln" -> new Layout(-22, 33, 1, 1, 1, .04f);
            case "annealing_roll" -> new Layout(-19,39,3,1,2,.08f);
            case "cooling_hood" -> new Layout(-22,32,3,2,2,.06f);
            case "exhaust_duct" -> new Layout(-25,28,3,3,2,.06f);
            case "geologic_sampler" -> new Layout(-16, 21, 1.86f, 1.56f, .69f, -.08f);
            case "powered_mine" -> new Layout(-28, 28, 1, 1, 1, .09f);
            case "moon_carousel" -> new Layout(9, 56, 3, 1, 1, .04f);
            case "cell_dock" -> new Layout(-20, 42, 3, 1, 3, .08f);
            case "capacitor_bank" -> new Layout(29, 30, 2, 2, 2, .08f);
            case "capacitor_tap" -> new Layout(36, 24, 3, 2, 2, .08f);
            case "cell_rack" -> new Layout(36, 39, 3, 2.05f, 2, -.43f);
            case "moon_cell_generator" -> new Layout(18, 32, 3, 1, 1, .04f);
            case "continuous_caster", "chill_roll", "carbon_head", "casting_trough", "casting_diverter" -> new Layout(-28, 39, 2, 1.75f, 2, .04f);
            case "traverse_index" -> new Layout(-24,34,4.2f,3.2f,3.3f,.02f);
            case "traverse_way" -> new Layout(-26,36,4.2f,1.75f,2.4f,.02f);
            case "precision_works", "boring_slide", "profile_spindle", "pipe_vise", "rotary_fixture", "workholding_bed", "machining_port", "machining_drive" -> new Layout(-28,28,3,3,3,.0f);
            case "gear_lathe", "indexing_head" -> new Layout(-28, 48, 2, 1, 2, .04f);
            case "timber_mill" -> new Layout(-26,34,1,1,1,.03f);
            case "pulp_screen" -> new Layout(-26,34,1,2,1,.03f);
            case "shaft_alternator", "rotor_bed", "field_coil", "rotor_takeoff" -> new Layout(-23,26,4,1.62f,3,.06f);
            case "inertia_spindle","flywheel_axle","flywheel_clutch" -> new Layout(128,23,3.6f,2.8f,3.6f,.0f);
            case "flywheel_rim","flywheel_spoke" -> new Layout(128,23,5.9f,5.7f,5.9f,.1f);
            case "switchboard", "incoming_feeder", "outgoing_feeder" -> new Layout(152,32,5.5f,5.4f,5.7f,.1f);
            case "storage_bay", "bus_winding" -> new Layout(152,36,3.4f,3.3f,3.4f,.08f);
            case "rotor_weight" -> new Layout(125,20,7.4f,8.4f,7.6f,.06f);
            case "sail_bearing","canvas_vane","copper_vane" -> new Layout(126,20,5.6f,6.7f,5.7f,.17f);
            case "wind_foot" -> new Layout(135,22,5.3f,5.8f,5.9f,.12f);
            case "wind_mast" -> new Layout(135,27,3.3f,3.3f,3.3f,.02f);
            case "strip_payoff" -> new Layout(-22, 31, 3, 1, 1);
            case "wire_mill", "winding_head" -> new Layout(-21, 38, 2, 1.65f, 1, -.05f);
            case "surplus_coil" -> new Layout(-25, 35, 3, 1, 2, .04f);
            case "moon_resonator" -> new Layout(-16, 38, 3, 1, 1, .05f);
            case "forming_die" -> new Layout(-34, 33, 2, 1, 2);
            case "roll_stand" -> new Layout(66, 27, 1, 1.69f, 3);
            case "crystal_bed" -> new Layout(151, 46, 2, 1, 2, .08f);
            case "hoist_frame" -> new Layout(35, 14, 3, 2, 1);
            case "return_tray", "hoist_balance" -> new Layout(-157, 39, 3, 2, 1);
            case "blast_section" -> new Layout(39, 18, 1, 3, 1);
            case "induction_coil" -> new Layout(32, 29, 3, 2, 1);
            case "blast_stove" -> new Layout(21, 18, 3, 2, 1);
            case "pit_winder","shaft_collar","skip_guide","head_sheave","ore_tippler" -> new Layout(-27,22,4,4.5f,3,.03f);
            case "mine_gallery","ore_drawbell" -> new Layout(-27,19,5.4f,5.3f,4.15f,.02f);
            case "hydro_hoist" -> new Layout(-28, 23, 3, 2, 1);
            case "exhaust_turbine" -> new Layout(21, 25, 3, 2, 1, .12f);
            case "draft_stack" -> new Layout(18, 28, 2, 3, 1, .14f);
            case "canopy_optic" -> new Layout(-27, 34, 3, 2, 2, .03f);
            case "coppice_bed" -> new Layout(137, 48, 2, 1, 2, .06f);
            case "coppice_mill" -> new Layout(-26, 31, 2, 1, 2, .06f);
            case "empty_canister", "water_canister" -> new Layout(-13, 36, 7, 1.35f, 2, .04f);
            case "bucket_dock" -> new Layout(-12, 39, 5, 1, 3, .03f);
            case "optical_polisher", "lens_blank" -> new Layout(-26, 45, 1, 1, 1, .06f);
            case "plating_bath", "magnetic_separator" -> new Layout(-28, 33, 1, 1, 1, .06f);
            case "reflux_still" -> new Layout(-19, 35, 3, 1, 2, .04f);
            case "wash_gallery" -> new Layout(11, 17, 3, 2.8f, 2, .07f);
            case "makeup_valve" -> new Layout(-12, 48, 3, 1.55f, 2, .04f);
            case "phase_lens" -> new Layout(-22, 24, 2, 2.03f, 1, -.45f);
            case "sample_track" -> new Layout(-12, 26, 7, 2, 1);
            case "industrial_analyzer" -> new Layout(-16, 29, 6, 2, 1, .09f);
            case "blast_foundry" -> new Layout(-31, 19, 1, 2, 1);
            case "crystal_retort" -> new Layout(24, 28, 2, 1, 2, .10f);
            default -> new Layout(-34, 30, 1, 1, 1);
        };
        stand = valley != null ? new BenchStand(5,7,-1.43) : gears != null ? gears.stand() : coast != null ? coast.stand() : washFloor != null ? washFloor.stand() : lunarium != null ? lunarium.stand() : crystalHouse != null ? crystalHouse.stand() : pressure != null ? pressure.stand() : glassPlant != null ? glassPlant.stand() : condenser != null ? condenser.stand() : foundry != null ? foundry.stand() : switch (exhibit) {
            case "inertia_spindle","flywheel_axle","flywheel_clutch" -> new BenchStand(3,3,-1.5);
            case "flywheel_rim","flywheel_spoke" -> new BenchStand(5,5,-2.5);
            case "switchboard","incoming_feeder","outgoing_feeder" -> new BenchStand(5,5,-2.5);
            case "bus_winding","storage_bay" -> new BenchStand(3,3,-1.5);
            case "rotor_weight", "sail_bearing","canvas_vane","copper_vane" -> new BenchStand(5,5,-2.5);
            case "wind_foot" -> new BenchStand(5,5,-2.5);
            case "wind_mast" -> new BenchStand(3,3,-1.5);
            case "precision_works" -> name.equals("traverse_index")?new BenchStand(4,3,-1.5):name.equals("traverse_way")?new BenchStand(4,2,-.95):new BenchStand(3,3,-1.5);
            case "continuous_caster" -> new BenchStand(2, 2, -.78);
            case "gear_lathe", "forming_die" -> new BenchStand(2, 2, -.5);
            case "timber_mill" -> new BenchStand(1, 1, name.equals("pulp_screen") ? -.94 : -.5);
            case "wire_mill" -> name.equals("strip_payoff") ? new BenchStand(3, 1, -.50) : new BenchStand(2, 1, -.92);
            case "well_recharge","well_head","well_screen" -> new BenchStand(6,3,-1.71);
            case "river_pump" -> new BenchStand(4, 1.24, -.73);
            case "waterworks_core","vessel_chamber","vessel_glass","vessel_impeller","vessel_port" -> waterworks.stand();
            case "warehouse_controller","warehouse_shuttle","warehouse_bay","warehouse_port" -> warehouse.stand();
            case "cistern" -> new BenchStand(2, 2, -1);
            case "cistern_valve" -> new BenchStand(3, 3, -1);
            case "geologic_sampler" -> new BenchStand(1.86, .62, -.67);
            case "phase_lens" -> new BenchStand(2, 1, -.5);
            case "reflux_still" -> new BenchStand(3, 2, name.equals("wash_gallery") ? -1.4
                    : name.equals("makeup_valve") ? -.775 : -.5);
            case "sample_track" -> new BenchStand(7, 1, -1);
            case "industrial_analyzer" -> new BenchStand(6, 1, -.73);
            case "bridge_crane" -> new BenchStand(4, 1, -1.5);
            case "water_train" -> new BenchStand(7, 2, -.5);
            case "bucket_dock" -> new BenchStand(5, 3, -.5);
            case "restock_gauge" -> new BenchStand(5, 1, -1);
            case "casing_press" -> new BenchStand(3, 1, -1);
            case "dispatch_mast" -> new BenchStand(7, 2, -1);
            case "loading_yoke" -> new BenchStand(5, 5, -1);
            case "wayside_loader" -> new BenchStand(5, 3, -1);
            case "freight_dispatcher" -> new BenchStand(7, 2, -1);
            case "ropeway_station" -> new BenchStand(5, 1, -1);
            case "blast_foundry" -> new BenchStand(1, 1, -.5f * layout.height());
            case "capacitor_bank" -> new BenchStand(2, 2, -1);
            case "capacitor_tap" -> new BenchStand(3, 2, -1);
            case "pit_winder" -> new BenchStand(4,3,-2);
            case "mine_drift" -> new BenchStand(5,4,-2.5f);
            case "hydro_hoist" -> new BenchStand(1, 1, -1);
            case "exhaust_turbine" -> new BenchStand(3, 1, -1);
            case "draft_stack" -> new BenchStand(2, 1, -1.5f);
            case "assembly_outfeed" -> new BenchStand(2, 2, -1.45);
            case "recovery_sluice" -> new BenchStand(2, 2, -1.5);
            case "assembly_gantry" -> new BenchStand(3, 2, -.85);
            case "roll_stand" -> new BenchStand(1, 3, -.84);
            case "precision_bearing", "control_circuit" -> new BenchStand(1.13, .81, -.37);
            case "picker_arm", "rotary_gripper" -> new BenchStand(3, 1, -.5);
            case "splitter", "freight_hub" -> new BenchStand(3, 3, -.5);
            default -> new BenchStand(layout.width(), layout.depth(), -.5);
        };
    }

    /// Use the catalog's display model independently of the map icon and unlock
    /// order. A removed optional model must never make a technology unreadable.
    static ItemStack specimen(String techId, ItemStack icon) {
        var tech = TechTree.find(techId);
        if (tech == null) return icon;
        var ref = tech.preview();
        var id = Identifier.tryParse(ref.contains(":") ? ref : Veilmatics.MOD_ID + ":" + ref);
        if (id == null || id.equals(BuiltInRegistries.ITEM.getKey(icon.getItem()))) return icon;
        var candidate = BuiltInRegistries.ITEM.getValue(id);
        var shown = candidate == null ? ItemStack.EMPTY : candidate.getDefaultInstance();
        return shown.isEmpty() ? icon : shown;
    }

    boolean displays(ItemStack other) {
        return models.current() && ItemStack.isSameItemSameComponents(icon, other);
    }
    boolean presents(ItemStack other) { return ItemStack.isSameItemSameComponents(item, other); }
    Layout layout() { return layout; }

    /// Open on an identifiable operation, including when motion is disabled:
    /// an ore bucket between decks, for example, rather than behind its station.
    float keyframe() {
        return switch (exhibit) {
            case "bridge_crane", "ropeway_station", "freight_dispatcher", "roll_stand", "powered_mine" -> 24;
            case "freight_hub", "electrolysis_cell" -> 17;
            case "phase_lens" -> 9;
            case "coppice_mill" -> Coppice.cycle(GARDEN.size()) - 4;
            case "restock_gauge" -> 20;
            case "casing_press" -> 2;
            case "water_train" -> FreightPreview.railFrame();
            case "bucket_dock" -> FreightPreview.waterFrame();
            case "optical_polisher" -> OpticalPolisherBlock.CYCLE * .47f;
            case "plating_bath" -> PlatingBathBlock.CYCLE * .85f;
            case "dispatch_mast", "wayside_loader", "loading_yoke" -> 20;
            case "cell_dock" -> 10;
            case "glass_kiln" -> 0;
            case "cell_rack" -> BankPreview.HANDOFF + 2;
            case "reflux_still" -> 14;
            case "sample_track" -> 33;
            case "industrial_analyzer" -> 5;
            case "picker_arm", "rotary_gripper", "river_pump" -> 3.5f;
            case "electric_motor", "mechanical_press", "steam_engine" -> 46;
            case "hydro_hoist" -> 32;
            case "steam_duct", "steam_drum" -> 53;
            case "crystal_retort", "power_accumulator" -> 54;
            case "moon_resonator", "moon_carousel", "moon_cell_generator" -> 8;
            case "surplus_coil" -> 23;
            default -> 0;
        };
    }

    void draw(BenchRenderer.Canvas canvas, float tick) {
        var pose = canvas.pose();
        pose.pushPose();
        pose.translate(0, layout.lift(), 0);
        stand.submit(canvas);
        render(models.on(canvas), tick);
        pose.popPose();
    }

    private void render(BenchRenderer.Canvas canvas, float tick) {
        if(drift!=null){drift.draw(canvas,tick);return;}
        if (pressure != null) {
            pressure.draw(canvas,tick);
            return;
        }
        if (lunarium != null) {
            lunarium.draw(canvas,tick);
            return;
        }
        if (condenser != null) {
            condenser.draw(canvas,tick);
            return;
        }
        if (gears != null) {gears.draw(canvas,tick); return;}
        if (inertia != null) { inertia.draw(canvas,tick); return; }
        if (switchyard != null) { switchyard.render(canvas); return; }
        if(crystalHouse!=null){crystalHouse.draw(canvas,tick);return;}
        if (washFloor != null) { washFloor.draw(canvas,tick); return; }
        if (valley != null) {valley.draw(canvas,tick);return;}
        if (coast != null) {coast.draw(canvas,tick);return;}
        if (glassPlant != null) { glassPlant.draw(canvas,tick); return; }
        if (ridge != null) { ridge.draw(canvas,tick); return; }
        if (foundry != null) {
            foundry.draw(canvas);
            return;
        }
        if(warehouse!=null){warehouse.draw(canvas);return;}
        if(groundwater!=null){groundwater.draw(canvas,tick);return;}
        if (waterworks != null){waterworks.draw(canvas,tick);return;}
        if (reservoir != null) {
            reservoir.draw(canvas, tick);
            return;
        }
        if (analyzer != null) {
            if (name.equals("phase_lens") && item.getItem() instanceof BlockItem lens)
                analyzer.dual(canvas, tick, lens.getBlock().defaultBlockState());
            else if (name.equals("cell_rack")) BankPreview.draw(canvas, tick, analyzer);
            else analyzer.draw(canvas, tick);
            return;
        }
        switch (exhibit) {
            case "pit_winder" -> headframe(canvas,tick);
            case "forming_die" -> {
                // True default ports: iron goes north and copper goes east; both beds face the ram.
                var block = ContentRegistry.FORMING_DIE.get().defaultBlockState();
                var stroke = Math.floorMod((int) tick, 6 * SwageBlock.CYCLE);
                var press = ContentRegistry.SWAGE_MILL.get().defaultBlockState().setValue(SwageBlock.FACING, Direction.NORTH);
                machine(canvas,press,-.5f,0,.5f,tick);
                machine(canvas,block.setValue(FormingDieBlock.FACING,Direction.SOUTH)
                        .setValue(FormingDieBlock.ACTIVE,!WorkshopMotion.reduced() && stroke < 4),-.5f,0,-.5f,tick);
                machine(canvas,block.setValue(FormingDieBlock.FACING,Direction.WEST)
                        .setValue(FormingDieBlock.ACTIVE,!WorkshopMotion.reduced() && stroke >= 30 && stroke < 34),.5f,0,.5f,tick);
                return;
            }
            case "recovery_sluice" -> {
                sluice(canvas,tick);
                return;
            }
            case "crusher_roll" -> {
                // As in a real train: the first axle faces the head, the return leg faces the first.
                var head = ContentRegistry.ORE_CRUSHER.get().defaultBlockState();
                var roll = ContentRegistry.CRUSHER_ROLL.get().defaultBlockState()
                        .setValue(io.github.tki_sor.veilmatics.server.CrusherRollBlock.ACTIVE, !WorkshopMotion.reduced());
                machine(canvas, head, -.5f, 0, -.5f, tick);
                machine(canvas, roll.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.WEST), .5f, 0, -.5f, tick);
                machine(canvas, roll.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH), .5f, 0, .5f, tick + 5);
                return;
            }
            case "water_train" -> {
                new FreightPreview(canvas, icons).waterTrain(tick);
                return;
            }
            case "bucket_dock" -> {
                new FreightPreview(canvas, icons).water(tick);
                return;
            }
            case "optical_spindle" -> {
                var head = ContentRegistry.OPTICAL_POLISHER.get().defaultBlockState();
                var spindle = ContentRegistry.OPTICAL_SPINDLE.get().defaultBlockState();
                // A connected first station turns the shaft. A separate end
                // station has its own cuts and a visibly retracted coupling.
                machine(canvas, head, -.5f, 0, -.5f, tick);
                machine(canvas, spindle.setValue(OpticalSpindleBlock.IN, Direction.WEST)
                        .setValue(OpticalSpindleBlock.OUT, Direction.SOUTH).setValue(OpticalSpindleBlock.COUPLED, true),
                        .5f, 0, -.5f, tick);
                machine(canvas, spindle.setValue(OpticalSpindleBlock.IN, Direction.NORTH)
                        .setValue(OpticalSpindleBlock.OUT, Direction.SOUTH).setValue(OpticalSpindleBlock.COUPLED, false),
                        .5f, 0, .5f, tick + 21);
                return;
            }
            case "optical_polisher" -> {
                machine(canvas, ContentRegistry.OPTICAL_POLISHER.get().defaultBlockState(), 0, 0, 0, tick);
                return;
            }
            case "cell_dock" -> {
                DockPreview.draw(canvas, icons, tick);
                return;
            }
            case "geologic_sampler" -> {
                survey(canvas, tick);
                return;
            }
            case "picker_arm", "rotary_gripper" -> {
                new FreightPreview(canvas, icons).picker(tick, name.equals("rotary_gripper"));
                return;
            }
            case "sample_track" -> {
                SampleRailPreview.draw(canvas, tick, icons);
                return;
            }
            case "precision_bearing", "control_circuit", "assembly_gantry", "assembly_outfeed" -> {
                FabricationPreview.draw(exhibit, canvas, tick, icons);
                return;
            }
        }
        if (!(item.getItem() instanceof BlockItem block)) {
            var icon = icons.parcel(item, Minecraft.getInstance().level);
            if (icon == null) return;
            canvas.pose().pushPose();
            canvas.pose().rotateDegrees(Axis.YP, 180);
            CarriedPart.hold(icon, canvas.pose(), canvas.out(), LightCoordsUtil.FULL_BRIGHT, 1, .7f, 65);
            canvas.pose().popPose();
            return;
        }
        var state = block.getBlock().defaultBlockState();
        switch (exhibit) {
            case "restock_gauge" -> new FreightPreview(canvas, icons).restock(tick, state);
            case "casing_press" -> new FreightPreview(canvas, icons).refit(tick, state);
            case "sample_sorter" -> new FreightPreview(canvas, icons).samples(tick, state);
            case "splitter" -> new FreightPreview(canvas, icons).splitter(tick);
            case "bridge_crane" -> new FreightPreview(canvas, icons).crane(tick);
            case "dispatch_mast" -> new FreightPreview(canvas, icons).semaphore(tick);
            case "loading_yoke" -> new FreightPreview(canvas, icons).tandem(tick);
            case "wayside_loader" -> new FreightPreview(canvas, icons).siding(tick);
            case "freight_dispatcher" -> new FreightPreview(canvas, icons).dispatch(tick);
            case "ropeway_station" -> new FreightPreview(canvas, icons).crossing(tick);
            case "freight_hub" -> new FreightPreview(canvas, icons).junction(tick);
            case "electric_motor", "mechanical_press", "steam_engine" ->
                    DrivePreview.coupling(canvas, tick, icons, name.equals("steam_engine"));
            case "river_pump" -> DrivePreview.pumping(canvas, tick);
            case "continuous_caster" -> {
                var chute = (name.equals("casting_diverter")
                        ? ContentRegistry.CASTING_DIVERTER.get().defaultBlockState()
                                .setValue(BlockStateProperties.POWERED, tick % 100 >= 70)
                        : ContentRegistry.CASTING_TROUGH.get().defaultBlockState())
                        .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH);
                canvas.block(chute, -.5, -.28, -.5, 1);
                var roll = ContentRegistry.CHILL_ROLL.get().defaultBlockState();
                canvas.block(roll.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.WEST), .5, -.28, .5, 1);
                canvas.block(roll.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH), .5, -.28, -.5, 1);
                canvas.block(ContentRegistry.CARBON_HEAD.get().defaultBlockState(), -.5, .72, .5, 1);
                machine(canvas, ContentRegistry.CONTINUOUS_CASTER.get().defaultBlockState(), -.5f, -.28f, .5f, tick);
            }
            case "precision_works" -> {
                if(name.equals("traverse_index")){foldedSpindle(canvas,tick);break;}
                boolean rail=name.equals("traverse_way");
                // One carriage, one active fixture. The example mirrors a
                // 160-tick die cut, two ten-tick cells, a 200-tick rotor cut
                // and the same two-cell return.
                float period=tick%400f;
                float car=period<160?1:period<180?1+(period-160)/10:period<380?3:3-(period-380)/10;
                for(var cell:PrecisionExhibit.view(name)){
                    var p=cell.pos();float x=p.getX()-(rail?1.5f:1),y=p.getY()-(rail?.5f:1),z=p.getZ()-(rail?.5f:1);
                    boolean bed=cell.state().getBlock() instanceof io.github.tki_sor.veilmatics.server.PrecisionFixtureBlock;
                    boolean on=!rail || p.getX()==1&&period<160 || p.getX()==3&&period>=180&&period<380;
                    if((bed&&on)||cell.state().is(ContentRegistry.MACHINING_DRIVE.get()))machine(canvas,cell.state(),x,y,z,rail&&p.getX()==3?period-180:rail?period:tick);
                    else canvas.block(cell.state(),-x,y,-z,1);
                }
                if(rail){
                    var poses=canvas.pose();poses.pushPose();poses.rotateDegrees(Axis.YP,180);
                    poses.translate(car-2,-1,0);
                    var preview=new VesselRenderer.State();preview.kind=VesselRenderer.State.TRAVERSE_CAR;
                    preview.recipe=1;preview.time=10;preview.facing=Direction.EAST;preview.lightCoords=LightCoordsUtil.FULL_BRIGHT;
                    TraverseCar.draw(preview,poses,canvas.out());poses.popPose();
                }
            }
            case "gear_lathe" -> {
                var head = ContentRegistry.INDEXING_HEAD.get().defaultBlockState();
                var side = head.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.WEST);
                canvas.block(head.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH), .5, 0, .5, 1);
                canvas.block(side, -.5, 0, -.5, 1);
                canvas.block(side, -.5, 0, .5, 1);
                machine(canvas, ContentRegistry.GEAR_LATHE.get().defaultBlockState(), -.5f, 0, .5f, tick);
            }
            case "timber_mill" -> {
                boolean wet = name.equals("pulp_screen");
                machine(canvas, ContentRegistry.TIMBER_MILL.get().defaultBlockState(), 0, wet ? -.44f : 0, 0, tick);
                if (wet) canvas.block(ContentRegistry.PULP_SCREEN.get().defaultBlockState()
                        .setValue(PROPERTY_BY_DIRECTION.get(Direction.DOWN), true), 0, .56f, 0, 1);
            }
            case "wire_mill" -> {
                var bench = ContentRegistry.WIRE_MILL.get().defaultBlockState()
                        .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST);
                var spindle = ContentRegistry.WINDING_HEAD.get().defaultBlockState();
                if (name.equals("strip_payoff")) {
                    canvas.block(spindle.setValue(BlockStateProperties.FACING, Direction.WEST), 0, 0, 0, 1);
                    canvas.block(ContentRegistry.STRIP_PAYOFF.get().defaultBlockState()
                            .setValue(BlockStateProperties.FACING, Direction.WEST), 1, 0, 0, 1);
                    machine(canvas, bench, -1, 0, 0, tick, true);
                    break;
                }
                canvas.block(spindle, -.5, .58, 0, 1);
                machine(canvas, bench, -.5f, -.42f, 0, tick);
                machine(canvas, bench, .5f, -.42f, 0, tick, true);
            }
            case "shaft_alternator" -> {
                var drum=ContentRegistry.ROTOR_BED.get().defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,Direction.EAST);
                var coil=ContentRegistry.FIELD_COIL.get().defaultBlockState();
                canvas.block(ContentRegistry.SHAFT_ALTERNATOR.get().defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,Direction.EAST)
                        .setValue(BlockStateProperties.LIT,true),-1.5,0,0,1);
                canvas.block(drum,-.5,0,0,1);canvas.block(drum,.5,0,0,1);
                canvas.block(coil.setValue(BlockStateProperties.FACING,Direction.NORTH),-.5,0,-1,1);
                canvas.block(coil.setValue(BlockStateProperties.FACING,Direction.SOUTH),-.5,0,1,1);
                canvas.block(coil.setValue(BlockStateProperties.FACING,Direction.DOWN),.5,1,0,1);
                canvas.block(coil.setValue(BlockStateProperties.FACING,Direction.UP),.5,-1,0,1);
                canvas.block(ContentRegistry.ROTOR_TAKEOFF.get().defaultBlockState()
                        .setValue(BlockStateProperties.FACING,Direction.UP),-.5,1,0,1);
                machine(canvas,ContentRegistry.STEAM_ENGINE.get().defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,Direction.EAST),-1.5f,0,0,tick);
                var rotor=new HydroKinetics.State();rotor.show=rotor.close=rotor.alternator=true;rotor.gear=2;rotor.turns=tick/22f;
                rotor.yaw=-90;rotor.lightCoords=LightCoordsUtil.FULL_BRIGHT;
                var eye=observer(canvas).pos;rotor.eye=new SolidView((eye.z-.5)*16,(eye.y-.5)*16,-(eye.x-.5)*16);
                var poses=canvas.pose();poses.pushPose();poses.rotateDegrees(Axis.YP,180);poses.translate(1,-.5f,-.5f);
                HydroKinetics.draw(rotor,poses,canvas.out());poses.popPose();
            }
            case "steam_duct", "steam_drum" -> pressure(canvas, tick);
            case "capacitor_bank", "capacitor_tap" -> CapacitorPreview.draw(canvas, tick, exhibit.equals("capacitor_tap"));
            case "power_accumulator" -> DrivePreview.power(canvas, tick);
            case "roll_stand", "powered_mine", "moon_resonator", "moon_carousel", "moon_cell_generator", "surplus_coil" ->
                    DrivePreview.shaft(canvas, name, tick, icons);
            case "hydro_hoist" -> {
                canvas.block(ContentRegistry.HOIST_FRAME.get().defaultBlockState(), 0, .5, 0, 1);
                for (var tray : TRAYS) {
                    var side = tray.getX() > 0 ? Direction.EAST : Direction.WEST;
                    var frame = (side == Direction.EAST ? ContentRegistry.HOIST_BALANCE.get() : ContentRegistry.RETURN_TRAY.get())
                            .defaultBlockState()
                            .setValue(HoistFrameBlock.Tray.FACING, side);
                    canvas.block(frame, -tray.getX(), .5, 0, 1);
                }
                machine(canvas, ContentRegistry.HYDRO_HOIST.get().defaultBlockState(), 0, -.5f, 0, tick);
            }
            case "impulse_turbine" -> {
                machine(canvas, ContentRegistry.STEAM_GENERATOR.get().defaultBlockState(), 0, 0, .5f, tick);
                machine(canvas, state, 0, 0, -.5f, tick);
            }
            case "exhaust_turbine" -> {
                var turbine = ContentRegistry.IMPULSE_TURBINE.get().defaultBlockState();
                machine(canvas, turbine, -1, -.5f, 0, tick);
                machine(canvas, turbine, 1, -.5f, 0, tick);
                canvas.block(ContentRegistry.FIN_BANK.get().defaultBlockState().setValue(FinBankBlock.DRAFT, 2), 0, .5, 0, 1);
                machine(canvas, state, 0, -.5f, 0, tick);
            }
            case "draft_stack" -> {
                var head = ContentRegistry.IMPULSE_TURBINE.get().defaultBlockState();
                var hub = ContentRegistry.EXHAUST_TURBINE.get().defaultBlockState();
                var section = state.setValue(io.github.tki_sor.veilmatics.server.DraftStackBlock.TOP,false)
                        .setValue(io.github.tki_sor.veilmatics.server.DraftStackBlock.ROOT,true);
                machine(canvas,head,-.5f,-1,0,tick);
                machine(canvas,hub,.5f,-1,0,tick);
                canvas.block(section,.5,0,0,1);
                canvas.block(state,.5,1,0,1);
            }
            case "glass_kiln" -> {
                if (name.equals("annealing_roll") || name.equals("cooling_hood") || name.equals("exhaust_duct")) {
                    int x = 1;
                    float z = .5f;
                    var kiln = ContentRegistry.GLASS_KILN.get().defaultBlockState()
                            .setValue(BlockStateProperties.HORIZONTAL_FACING, GLASS_PATH.getFirst());
                    machine(canvas, kiln, x, 0, z, tick);
                    for (int i = 1; i < GLASS_PATH.size(); i++) {
                        var leg = GLASS_PATH.get(i - 1);
                        x += leg.getStepX();
                        z += leg.getStepZ();
                        var heading = GLASS_PATH.get(i);
                        var inlet = leg.getOpposite();
                        int curve = inlet == heading.getCounterClockWise() ? 1 : inlet == heading.getClockWise() ? 2 : 0;
                        boolean chamber = i == 1 && !name.equals("annealing_roll");
                        var roller = ContentRegistry.ANNEALING_ROLL.get().defaultBlockState()
                                .setValue(BlockStateProperties.HORIZONTAL_FACING,heading)
                                .setValue(io.github.tki_sor.veilmatics.server.AnnealingRollBlock.APRON,curve)
                                .setValue(io.github.tki_sor.veilmatics.server.AnnealingRollBlock.HOOD,chamber);
                        canvas.block(roller,-x,0,-z,1);
                        if (chamber) canvas.block(ContentRegistry.COOLING_HOOD.get().defaultBlockState()
                                .setValue(BlockStateProperties.HORIZONTAL_FACING,heading),-x,1,-z,1);
                        if (chamber && name.equals("exhaust_duct")) {
                            var outlet=ContentRegistry.EXHAUST_DUCT.get().defaultBlockState()
                                    .setValue(io.github.tki_sor.veilmatics.server.DraughtDuctBlock.OUT,Direction.NORTH);
                            canvas.block(outlet,-x,2,-z,1);
                        }
                    }
                } else machine(canvas, state, 0, 0, 0, tick);
            }
            case "reflux_still" -> {
                boolean high = name.equals("wash_gallery");
                boolean regulated = name.equals("makeup_valve");
                float base = high ? -.9f : regulated ? -.275f : 0;
                RefluxPreview.draw(canvas, tick, high ? 3 : 1, base, regulated);
                machine(canvas, ContentRegistry.PLATING_BATH.get().defaultBlockState(), 1, base, -.5f, tick);
            }
            case "blast_foundry" -> furnace(canvas, tick);
            case "crystal_retort", "coppice_mill" -> {
                boolean grove = exhibit.equals("coppice_mill");
                boolean lighting = name.equals("canopy_optic");
                float x = lighting ? 0 : -.5f, y = lighting ? -.5f : 0;
                var screen = ContentRegistry.CANOPY_OPTIC.get().defaultBlockState();
                var tray = grove ? ContentRegistry.COPPICE_BED.get() : ContentRegistry.CRYSTAL_BED.get();
                var core = grove ? ContentRegistry.COPPICE_MILL.get() : ContentRegistry.CRYSTAL_RETORT.get();
                for (var pos : GARDEN) {
                    var bed = tray.defaultBlockState();
                    for (var join : PROPERTY_BY_DIRECTION.entrySet()) {
                        var adjacent = pos.relative(join.getKey());
                        bed = bed.setValue(join.getValue(), adjacent.equals(BlockPos.ZERO) || GARDEN.contains(adjacent));
                    }
                    canvas.block(bed, -x - pos.getX(), y, .5f - pos.getZ(), 1);
                    if (lighting) canvas.block(screen, -x - pos.getX(), y + 1, .5f - pos.getZ(), 1);
                }
                machine(canvas, core.defaultBlockState(), x, y, -.5f, tick);
                if (lighting) {
                    canvas.block(screen.setValue(BlockStateProperties.ATTACHED, true), 0, .5f, .5f, 1);
                    canvas.block(ContentRegistry.MILL_FLOOR.get().defaultBlockState(), 1, -.5f, .5f, 1);
                    var generator = ContentRegistry.MOON_CELL_GENERATOR.get().defaultBlockState()
                            .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST);
                    canvas.block(generator, 1, .5f, .5f, 1);
                }
            }
            default -> machine(canvas, state, 0, 0, 0, tick);
        }
    }

    private static final List<BlockPos> TRAYS = List.of(BlockPos.ZERO.above().east(), BlockPos.ZERO.above().west());
    private static final HydraulicLift LIFT = new HydraulicLift(1, 1, 1);
    private static final List<BlockPos> GARDEN = List.of(BlockPos.ZERO.east(), BlockPos.ZERO.south(), BlockPos.ZERO.east().south());

    private void furnace(BenchRenderer.Canvas c, float tick) {
        int courses = name.equals("blast_section") ? 2 : 1;
        float hearth = -.5f * courses;
        for (int i = 1; i <= courses; ++i) {
            var section = ContentRegistry.BLAST_SECTION.get().defaultBlockState()
                    .setValue(BlastSectionBlock.COURSE, i).setValue(BlastSectionBlock.CROWN, i == courses)
                    .setValue(BlastSectionBlock.LIT, true);
            c.block(section, 0, hearth + i, 0, 1);
        }
        if (name.equals("blast_stove") || name.equals("induction_coil")) {
            for (var side : FLANKS) {
                var mount = name.equals("induction_coil") && side == Direction.EAST
                        ? ContentRegistry.INDUCTION_COIL.get() : ContentRegistry.BLAST_STOVE.get();
                var stove = mount.defaultBlockState().setValue(BlastStoveBlock.FACING, side);
                c.block(stove, -side.getStepX(), hearth + 1, 0, 1);
            }
        }
        machine(c, ContentRegistry.BLAST_FOUNDRY.get().defaultBlockState(), 0, hearth, 0, tick);
    }

    /// Inspect a slice of rock, without suggesting that the tool mines it.
    private void survey(BenchRenderer.Canvas c, float tick) {
        c.block(Blocks.STONE.defaultBlockState(), -.62, -.36, 0, .62);
        c.block(Blocks.IRON_ORE.defaultBlockState(), 0, -.36, 0, .62);
        c.block(Blocks.ANDESITE.defaultBlockState(), .62, -.36, 0, .62);
        var probe = icons.icon(item.getItem(), Minecraft.getInstance().level);
        if (probe == null) return;
        double sweep = Math.sin(tick * Math.PI / 49);
        var pose = c.pose();
        pose.pushPose();
        pose.translate((float) (.16 + .46 * sweep), (float) (.44 + .055 * sweep * sweep), 0);
        pose.rotateDegrees(Axis.YP, 157);
        CarriedPart.hold(probe, pose, c.out(), LightCoordsUtil.FULL_BRIGHT, .92f, .1f, 99);
        pose.popPose();
    }

    private static void headframe(BenchRenderer.Canvas c,float tick) {
        var foot = ContentRegistry.SHAFT_COLLAR.get().defaultBlockState();
        var guide = ContentRegistry.SKIP_GUIDE.get().defaultBlockState();
        var wheel = ContentRegistry.HEAD_SHEAVE.get().defaultBlockState();
        var tip = ContentRegistry.ORE_TIPPLER.get().defaultBlockState()
                .setValue(io.github.tki_sor.veilmatics.server.PitWorks.Tippler.FACE,Direction.NORTH);
        double base=-1.55;
        c.block(ContentRegistry.PIT_WINDER.get().defaultBlockState(),.35,base,-.7,1);
        // Two real guide stacks around a shared winding house, not two independent mock towers.
        for(int i=0;i<2;i++){
            double x=.35+(i==0?-1:1);int rise=i==0?2:3;
            c.block(foot,x,base,-.7,1);
            for(int h=1;h<rise;h++)c.block(guide,x,base+h,-.7,1);
            var turn=wheel.setValue(io.github.tki_sor.veilmatics.server.PitWorks.Sheave.ROLLING,!WorkshopMotion.reduced());
            c.block(turn,x,base+rise,-.7,1);c.block(tip,x,base+rise,.3,1);
            c.block(ContentRegistry.WORKS_CRATE.get().defaultBlockState().setValue(BlockStateProperties.FACING,Direction.UP),x,base+rise,1.3,1);
            // The elevated discharge floor rests on physical piers, not floating boxes.
            for(int h=0;h<rise;h++)c.block(ContentRegistry.PIER_COLUMN.get().defaultBlockState(),x,base+h,1.3,1);
        }
    }

    private void sluice(BenchRenderer.Canvas c,float tick) {
        // A legal corner: the first chute faces the upstream table and its
        // left outlet leads east into a second chute with a capture bin below.
        float phase = tick % 40;
        var table = ContentRegistry.RIFFLE_TABLE.get().defaultBlockState()
                .setValue(RiffleBlock.FACING,Direction.SOUTH);
        machine(c,table,-.5f,0,-.5f,tick);
        var mat = ContentRegistry.RECOVERY_SLUICE.get().defaultBlockState();
        var elbow = mat.setValue(RecoverySluiceBlock.FACING,Direction.NORTH)
                .setValue(RecoverySluiceBlock.OUTLET,RecoverySluiceBlock.Outlet.LEFT)
                .setValue(RecoverySluiceBlock.ACTIVE,!WorkshopMotion.reduced() && phase >= 29 && phase < 39);
        var end = mat.setValue(RecoverySluiceBlock.FACING,Direction.WEST)
                .setValue(RecoverySluiceBlock.ACTIVE,!WorkshopMotion.reduced() && phase >= 31);
        var bin = ContentRegistry.WORKS_CRATE.get().defaultBlockState()
                .setValue(BlockStateProperties.FACING,Direction.UP);
        c.block(elbow,.5,0,-.5,1);
        c.block(end,-.5,0,-.5,1);
        c.block(bin,.5,-1,-.5,1);
        c.block(bin,-.5,-1,-.5,1);
        c.block(ContentRegistry.PIER_COLUMN.get().defaultBlockState(),.5,-1,.5,1);
    }

    private void pressure(BenchRenderer.Canvas c, float tick) {
        var boiler = ContentRegistry.STEAM_GENERATOR.get().defaultBlockState()
                .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST);
        var drum = ContentRegistry.STEAM_DRUM.get().defaultBlockState()
                .setValue(SteamDrumBlock.FACING, Direction.EAST).setValue(SteamDrumBlock.POLICY, PressureBank.CHARGE);
        var duct = ContentRegistry.STEAM_DUCT.get().defaultBlockState()
                .setValue(BlockStateProperties.EAST, true).setValue(BlockStateProperties.WEST, true);
        machine(c, boiler, -1, 0, 0, tick);
        c.block(duct, 0, 0, 0, 1);
        c.out().submitCustomGeometry(c.pose(), net.minecraft.client.renderer.rendertype.RenderTypes.entitySolid(LiquidMesh.SPRITE),
                (pose, sink) -> SteamWindows.straight(pose, sink, tick));
        machine(c, drum, 1, 0, 0, tick);
    }

    private void foldedSpindle(BenchRenderer.Canvas canvas,float tick){
        float cycle=tick%440,position=cycle<160?0:cycle<200?(cycle-160)/10:cycle<400?4:(440-cycle)/10;
        for(var piece:PrecisionExhibit.FOLDED){
            var pos=piece.pos();float x=pos.getX()-1.5f,y=pos.getY()-1,z=pos.getZ()-1;
            boolean lower=piece.state().is(ContentRegistry.WORKHOLDING_BED.get())&&cycle<160;
            boolean upper=piece.state().is(ContentRegistry.ROTARY_FIXTURE.get())&&cycle>=200&&cycle<400;
            if(lower||upper)machine(canvas,piece.state(),x,y,z,upper?cycle-200:cycle);
            else canvas.block(piece.state(),-x,y,-z,1);
        }
        int i=Math.min((int)position,3);float fraction=position-i;
        var a=PrecisionExhibit.FOLDED_PATH.get(i);var b=PrecisionExhibit.FOLDED_PATH.get(i+1);
        var d=b.subtract(a);var pose=canvas.pose();pose.pushPose();pose.rotateDegrees(Axis.YP,180);
        pose.translate(a.getX()+d.getX()*fraction-2,a.getY()+d.getY()*fraction-1.5f,a.getZ()+d.getZ()*fraction-1.5f);
        var state=new VesselRenderer.State();state.recipe=1;state.time=10;state.lightCoords=LightCoordsUtil.FULL_BRIGHT;
        state.facing=Direction.getNearest(d.getX(),d.getY(),d.getZ(),Direction.EAST);
        TraverseCar.draw(state,pose,canvas.out());pose.popPose();
    }
    private void machine(BenchRenderer.Canvas canvas, BlockState state, float x, float y, float z, float tick) {
        machine(canvas, state, x, y, z, tick, false);
    }

    private void machine(BenchRenderer.Canvas canvas, BlockState state, float x, float y, float z, float tick,
                         boolean winding) {
        canvas.block(state, -x, y, -z, 1);
        var poses = canvas.pose();
        poses.pushPose();
        poses.rotateDegrees(Axis.YP, 180);
        poses.translate(x - .5f, y - .5f, z - .5f);
        var camera = observer(canvas);
        vessel(canvas, state, poses, camera, tick, winding);
        poses.popPose();
    }

    static CameraRenderState observer(BenchRenderer.Canvas canvas) {
        var camera = new CameraRenderState();
        double a = Math.toRadians(canvas.yaw()), b = Math.toRadians(canvas.pitch());
        double horizontal = 10 * Math.cos(b);
        camera.pos = new Vec3(.5 + horizontal * Math.sin(a), .5 + 10 * Math.sin(b), .5 - horizontal * Math.cos(a));
        return camera;
    }

    private void vessel(BenchRenderer.Canvas canvas, BlockState state, PoseStack poses, CameraRenderState camera, float tick, boolean winding) {
        var s = new VesselRenderer.State();
        s.blockPos = BlockPos.ZERO;
        s.lightCoords = LightCoordsUtil.FULL_BRIGHT;
        s.outlets = CellMotion.Port.DEFAULT;
        s.facing = state.getValueOrElse(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH);
        s.mode = ProcessBuffer.RUNNING;
        s.recipe = 1;
        s.active = true;
        s.pilot = s.cellLens = RunLight.WORK.still();
        s.level = .72f;
        s.phase = tick % 40 / 40;
        s.time = tick % 10;
        s.ejecting = s.phase >= .75f;
        s.shaftAngle = tick * .21f;
        var out = canvas.out();
        String machine = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
        switch (machine) {
            case "optical_spindle" -> {
                s.facing = state.getValue(OpticalSpindleBlock.IN);
                s.recipe = state.getValue(OpticalSpindleBlock.COUPLED)
                        ? OpticalPolisherBlock.CROWN : OpticalPolisherBlock.QUARTZ;
                float cycle = tick % OpticalPolisherBlock.CYCLE / OpticalPolisherBlock.CYCLE;
                s.phase = WorkshopMotion.reduced() ? .42f : cycle;
                s.mark = WorkshopMotion.reduced() ? 0 : Math.clamp((cycle - .91f) / .09f, 0, 1);
                OpticalSpindleWorks.submit(s, poses, out, camera);
            }
            case "timber_mill" -> {
                s.recipe = io.github.tki_sor.veilmatics.server.TimberMillBlock.demonstration(0, name.equals("pulp_screen") ? 1 : 0);
                s.phase = (tick % 60) / 60;
                s.level = name.equals("pulp_screen") ? .8f : 0;
                TimberWorks.submit(s, poses, out, camera);
            }
            case "wire_mill" -> {
                s.band = winding ? 1 << Direction.UP.ordinal() : 0;
                s.recipe = io.github.tki_sor.veilmatics.simulation.WireRun.program(s.band, 1, !winding);
                if (name.equals("strip_payoff")) {
                    s.band = 1 << Direction.EAST.ordinal();
                    boolean draw = tick % 20 < 10;
                    s.payoff = draw ? s.band : 0;
                    s.recipe = draw ? io.github.tki_sor.veilmatics.simulation.WireRun.payoff(s.band, s.band)
                            : io.github.tki_sor.veilmatics.simulation.WireRun.program(s.band, 1, false);
                    s.phase = tick % 10 / 10;
                } else s.phase = (tick % 18) / 18;
                s.vent = true;
                WireWorks.submit(s, poses, out, camera);
            }
            case "hydro_hoist" -> {
                s.towerLinks = LIFT.tiers();
                s.crownLight = s.lightCoords;
                s.beds = TRAYS;
                s.hoistWeights = 1L;
                s.phase = tick % 64 / 64;
                s.ejecting = s.phase >= .86f;
                s.recipe = HydroHoistBlock.program(LIFT, HydroHoistBlock.IRON);
                HoistWorks.submit(s, poses, out, camera);
            }
            case "electrolysis_cell" -> {
                s.effervescent = !WorkshopMotion.reduced();
                s.cargo = tray.pose(s, (ElectricWorkshopBlock) state.getBlock(), Minecraft.getInstance().level, true);
                ElectrolysisWorks.submit(s, poses, out, camera);
            }
            case "arcane_assembler" -> {
                s.cassette = assembling.pose(s, (ElectricWorkshopBlock) state.getBlock(), Minecraft.getInstance().level, true);
                AssemblyWorks.submit(s, poses, out, camera);
            }
            case "steam_drum" -> {
                s.kind = VesselRenderer.State.DRUM;
                s.mode = state.getValue(SteamDrumBlock.POLICY);
                s.boosted = true;
                s.recipe = 1 + (int) (tick / PressureBank.RECOVERY_TICKS) % PressureBank.SLOTS;
                s.phase = Math.min(1, tick % PressureBank.RECOVERY_TICKS / 6);
                DrumWorks.submit(s, poses, out, camera);
            }
            case "steam_generator" -> {
                s.firing = s.flicker = 1;
                s.vent = !WorkshopMotion.reduced();
                s.time = tick;
                BoilerWorks.submit(s, poses, out, camera);
            }
            case "salvage_bench" -> {
                s.recipe = io.github.tki_sor.veilmatics.server.SalvageBenchBlock.Job.ROLL_STAND.program();
                s.phase = (tick % 60) / 60;
                s.ejecting = s.phase >= 5f / 6;
                SalvageWorks.load(s, icons, Minecraft.getInstance().level, true);
                SalvageWorks.submit(s, poses, out, camera);
            }
            case "crusher_roll" -> {
                s.recipe = s.facing == Direction.WEST ? 2 : 1; // copper at one feed, iron at the other
                s.outlets = CellMotion.Port.DEFAULT;
                s.ejecting = tick % io.github.tki_sor.veilmatics.server.OreCrusherBlock.CYCLE >= 10;
                CrusherRollWorks.submit(s, poses, out, camera);
            }
            case "riffle_table" -> {
                s.recipe = RiffleBlock.COPPER | RiffleBlock.CRUSHED;
                RiffleWorks.submit(s, poses, out, camera);
            }
            case "ore_crusher" -> {
                s.ejecting = tick % 20 >= 10;
                CrusherWorks.submit(s, poses, out, camera);
            }
            case "blast_foundry" -> {
                s.blastCourses = name.equals("blast_section") ? 2 : 1;
                boolean induction = name.equals("induction_coil");
                s.stoveCaps = name.equals("blast_stove") ? 0b1010 : induction ? 0b1000 : 0;
                s.coilCaps = induction ? 0b0010 : 0;
                var column = new HotBlast(s.blastCourses, false);
                var charge = new HotBlast.Load(column, Integer.bitCount(s.stoveCaps), HotBlast.IRON,
                        Integer.bitCount(s.coilCaps), 0);
                s.phase = tick % charge.ticks() / charge.ticks();
                s.ejecting = s.phase >= .75f;
                s.recipe = column.pack(induction ? 0 : 4, HotBlast.IRON, s.ejecting, false)
                        | HotBlast.equipment(s.stoveCaps | s.coilCaps << 12);
                s.crownLight = s.lightCoords;
                BlastWorks.submit(s, poses, out, camera);
            }
            case "coppice_mill" -> {
                int cycle = Coppice.cycle(GARDEN.size());
                float turn = tick % cycle;
                s.recipe = name.equals("canopy_optic")
                        ? Coppice.profile(GARDEN.size(), 0, GARDEN.size(), true) | Coppice.LENS_ACTIVE
                        : Coppice.pack(GARDEN.size(), GARDEN.size(), Coppice.CLEAR);
                s.phase = turn / cycle;
                s.ejecting = turn >= cycle - 10;
                s.time = turn % 10;
                CoppiceWorks.submit(s, poses, out, camera);
            }
            case "continuous_caster" -> {
                var pour = new io.github.tki_sor.veilmatics.simulation.CastingRun(3, 3, 0, 0);
                // One roll east of the ladle, the next bends north.
                s.recipe = pour.program(0x52, 0, false, 0);
                s.band = 7;
                s.phase = tick % pour.ticks() / pour.ticks();
                s.ejecting = s.phase >= .9f;
                CasterWorks.submit(s, poses, out, camera);
            }
            case "machining_drive" -> {
                s.phase=(tick%80)*4.5f; FeedMotorWheel.submit(s,poses,out,camera);
            }
            case "pipe_vise" -> {
                int cycle=io.github.tki_sor.veilmatics.server.FormedBoring.JACKET_TICKS;
                s.phase=tick%cycle/cycle;s.recipe=13;s.quartet=true;s.ejecting=false;s.arrival=0;
                BoringCut.submit(s,poses,out,camera);
            }
            case "rotary_fixture" -> {
                s.phase=tick%io.github.tki_sor.veilmatics.server.FormedBoring.PUMP_TICKS/io.github.tki_sor.veilmatics.server.FormedBoring.PUMP_TICKS;
                s.recipe=9;s.quartet=true;s.ejecting=false;s.arrival=0;
                BoringCut.submit(s,poses,out,camera);
            }
            case "workholding_bed" -> {
                boolean mill=name.equals("traverse_way")||name.equals("traverse_index")||name.equals("profile_spindle");
                int cycle=mill?io.github.tki_sor.veilmatics.server.FormedBoring.MILL_TICKS:io.github.tki_sor.veilmatics.server.FormedBoring.CYCLE;
                s.recipe=mill?5:1;s.phase=tick%cycle/cycle;
                s.quartet=true;s.ejecting=false;s.arrival=0;
                BoringCut.submit(s,poses,out,camera);
            }
            case "gear_lathe" -> {
                int cycle = io.github.tki_sor.veilmatics.server.GearLatheBlock.CYCLE;
                // North and east from the drive; one turn east from the northern saddle.
                s.recipe = (0x621 << 4) | 4;
                s.band = 15;
                s.phase = tick % cycle / cycle;
                s.ejecting = s.phase >= .875f;
                LatheWorks.submit(s, poses, out, camera);
            }
            case "magnetic_separator" -> {
                int cycle = io.github.tki_sor.veilmatics.server.MagneticSeparatorBlock.CYCLE;
                s.phase = tick % cycle / cycle;
                s.ejecting = s.phase >= .9f;
                MagnetWorks.submit(s, poses, out, camera);
            }
            case "glass_kiln" -> {
                boolean line = name.equals("annealing_roll") || name.equals("cooling_hood") || name.equals("exhaust_duct");
                int bits = 0, n = line ? GLASS_PATH.size() - 1 : 0;
                for (int i = 0; i <= n; i++) bits |= GLASS_PATH.get(i).get2DDataValue() << (2 * i);
                s.recipe = io.github.tki_sor.veilmatics.simulation.GlassRun.shape(n, bits);
                int period = io.github.tki_sor.veilmatics.simulation.GlassRun.CYCLE;
                s.phase = (tick / period + (line ? .45f : .83f)) % 1;
                GlassWorks.submit(s, poses, out, camera);

            }
            case "optical_polisher" -> {
                s.recipe = name.equals("lens_blank") ? OpticalPolisherBlock.QUARTZ : OpticalPolisherBlock.CROWN;
                s.phase = tick % OpticalPolisherBlock.CYCLE / OpticalPolisherBlock.CYCLE;
                PolisherWorks.submit(s, poses, out, camera);
            }
            case "plating_bath" -> {
                s.recipe = PlatingBathBlock.FILM;
                s.phase = tick % PlatingBathBlock.CYCLE / PlatingBathBlock.CYCLE;
                s.ejecting = s.phase >= .875f;
                s.level = .625f;
                PlatingWorks.submit(s, poses, out, camera);
            }
            case "crystal_retort" -> {
                s.recipe = GARDEN.size() << 3;
                s.beds = GARDEN;
                s.phase = tick % 80 / 80;
                s.ejecting = s.phase >= .875f;
                RetortWorks.submit(s, poses, out, camera);
            }
            case "impulse_turbine", "exhaust_turbine" -> {
                s.kind = machine.equals("exhaust_turbine") ? VesselRenderer.State.EXHAUST : VesselRenderer.State.THROTTLE;
                ImpulseWorks.submit(s, poses, out, camera);
            }
        }
    }
}
