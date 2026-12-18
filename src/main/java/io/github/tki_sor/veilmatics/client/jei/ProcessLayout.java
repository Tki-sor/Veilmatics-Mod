package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.process.ProcessArt.texture;
import static io.github.tki_sor.veilmatics.simulation.ProcessWater.BUCKET_MB;
import static mezz.jei.api.neoforge.NeoForgeTypes.FLUID_STACK;
import static mezz.jei.api.recipe.RecipeIngredientRole.CRAFTING_STATION;

import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Liquid;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.IRecipeSlotBuilder;
import mezz.jei.api.gui.ingredient.IRecipeSlotDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotRichTooltipCallback;
import mezz.jei.api.gui.widgets.IRecipeExtrasBuilder;
import mezz.jei.api.recipe.IFocusGroup;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.material.Fluid;

/// A category may contain more than one kind of diagram. The same choice is made
/// at all three phases: JEI indexing, drawing the bed, and installing its controls.
enum ProcessLayout {
    BATH("electrolysis", ElectrolysisPlate::slots, ElectrolysisPlate::new),
    CAROUSEL_PRESS(IndexingProcessPlate::paint,IndexingProcessPlate::slots,IndexingProcessPlate::new),
    ASSEMBLER(AssemblyPlate::background, AssemblyPlate::slots, AssemblyPlate::new),
    STAMP(PressPlate::background, PressPlate::slots, PressPlate::new),
    HEARTH(AlloyPlate::background, AlloyPlate::slots, AlloyPlate::new),
    SLUICE(WashPlate::background, WashPlate::slots, WashPlate::new),
    TERRAIN_DAM(TerracedGatePlate::paint,TerracedGatePlate::slots,TerracedGatePlate::new),
    COAST(CoastalPlate::paint, CoastalPlate::slots, CoastalPlate::new),
    NURSERY(NurseryPlate::paint,NurseryPlate::slots,NurseryPlate::new),
    REED_FIELD(ReedFieldPlate::paint,ReedFieldPlate::slots,ReedFieldPlate::new),
    KELP_LINES(KelpLinePlate::paint,KelpLinePlate::slots,KelpLinePlate::new),
    SPRING_CASCADE(SpringCascadePlate::paint,SpringCascadePlate::slots,SpringCascadePlate::new),
    DRY_LAMINATION(DryLaminationPlate::paint,DryLaminationPlate::slots,DryLaminationPlate::new),
    LUNAR_ENGRAVING(ResonantEngravingPlate::paint,ResonantEngravingPlate::slots,ResonantEngravingPlate::new),
    RINSE_TRAIN(RinseTrainPlate::paint,RinseTrainPlate::slots,RinseTrainPlate::new),
    DEW(AtmospherePlate::paint,AtmospherePlate::slots,AtmospherePlate::new),
    WELL_SECTION(WellSectionPlate::shell,WellSectionPlate::slots,WellSectionPlate::new),
    PUMP("pump", PumpPlate::slots, PumpPlate::new),
    TANK_LINK(LinkPlate::sheet, LinkPlate::slots, LinkPlate::new),
    WEIR("weir_bench", WeirPlate::slots, WeirPlate::new),
    RUNNER("head_bench", RunnerPlate::slots, RunnerPlate::new),
    ARCH("saddle_bench", SaddlePlate::slots, SaddlePlate::new),
    CANOPY("canopy", CanopyPlate::slots, CanopyPlate::new),
    SURGE("surge", SurgePlate::slots, SurgePlate::new),
    SKY("skylight", SkyPlate::slots, SkyPlate::new),
    MOON("infusion", InfusionPlate::slots, InfusionPlate::new),
    RESONATOR("resonance", ResonancePlate::slots, ResonancePlate::new),
    SURPLUS(SurplusPlate::paint, SurplusPlate::slots, SurplusPlate::new),
    DISCHARGE("discharge", CellPowerPlate::slots, CellPowerPlate::new),
    TURBINE("steam", SteamPlate::slots, SteamPlate::new),
    MILLWHEEL(MillwheelPlate::paint,MillwheelPlate::slots,MillwheelPlate::new),
    REHEAT_BAY(ReheatPlate::paint,ReheatPlate::slots,ReheatPlate::new),
    QUENCH_BATH(QuenchPlate::paint,QuenchPlate::slots,QuenchPlate::new),
    DROP_FORGE(DropForgePlate::paint,DropForgePlate::slots,DropForgePlate::new),
    SHEET_BENDER(SheetRollPlate::paint,SheetRollPlate::slots,SheetRollPlate::new),
    COMPOUND_TURBINE(SteamTrainPlate::paint,SteamTrainPlate::slots,SteamTrainPlate::new),
    ENGINE_HALL(EngineHallPlate::paint,EngineHallPlate::slots,EngineHallPlate::new),
    RECUPERATOR("recovery", RecoveryPlate::slots, RecoveryPlate::new),
    MIST("mist_bench", MistPlate::slots, MistPlate::new),
    EXPANDER(ImpulsePlate::sheet, ImpulsePlate::slots, ImpulsePlate::new),
    FIELD_DYNAMO(DynamoPlate::sheet,DynamoPlate::slots,DynamoPlate::new),
    ALTERNATOR(AlternatorPlate::sheet, AlternatorPlate::slots, AlternatorPlate::new),
    HEADER(DrumPlate::sheet, DrumPlate::slots, DrumPlate::new),
    EXHAUST(ExhaustPlate::sheet, ExhaustPlate::slots, ExhaustPlate::new),
    TURBINE_BANK(TurbinePlate::sheet, TurbinePlate::slots, TurbinePlate::new),
    JACKET("cooling", CoolingPlate::slots, CoolingPlate::new),
    MAGMA("magma", LavaPlate::slots, LavaPlate::new),
    CRYSTAL(CrystallizationPlate::background, CrystallizationPlate::slots, CrystallizationPlate::new),
    GROVE(CoppicePlate::paint, CoppicePlate::slots, CoppicePlate::new),
    BUCKET(BucketPlate::background, BucketPlate::slots, BucketPlate::new),
    BUCKET_CHAIN(BucketCircuitPlate::background,BucketCircuitPlate::slots,BucketCircuitPlate::new),
    CANAL_FREIGHT(CanalFreightPlate::paint,CanalFreightPlate::slots,CanalFreightPlate::new),
    LAPPING(PolishingPlate::background, PolishingPlate::slots, PolishingPlate::new),
    COATING(PlatingPlate::background, PlatingPlate::slots, PlatingPlate::new),
    GLASSWORKS(GlassPlate::paint, GlassPlate::slots, GlassPlate::new),
    RECIRCULATION(RefluxPlate::background, RefluxPlate::slots, RefluxPlate::new),
    ROCK("condensing", CondensingPlate::slots, CondensingPlate::new),
    ISOLATOR("primer", PrimerPlate::slots, PrimerPlate::new),
    QUARRY("mining", MiningPlate::slots, MiningPlate::new),
    CASTING(CastingPlate::paint, CastingPlate::slots, CastingPlate::new),
    PIPE_VISE(JacketPlate::background,JacketPlate::slots,JacketPlate::new),
    ROTARY(RotaryPlate::background,RotaryPlate::slots,RotaryPlate::new),
    PROFILE(ProfilePlate::background,ProfilePlate::slots,ProfilePlate::new),
    INDEX_TABLE(IndexedPlate::background,IndexedPlate::slots,IndexedPlate::new),
    DRILL_TEMPLATE(DrillPlate::background,DrillPlate::slots,DrillPlate::new),
    PALLET(PalletPlate::background,PalletPlate::slots,PalletPlate::new),
    BAR_MAGAZINE(StockRoomPlate::background,StockRoomPlate::slots,StockRoomPlate::new),
    COPY_ROLL(CopyPassPlate::background,CopyPassPlate::slots,CopyPassPlate::new),
    DEEP_BORE(DeepBorePlate::background,DeepBorePlate::slots,DeepBorePlate::new),
    CENTER_TURN(CenterPlate::background,CenterPlate::slots,CenterPlate::new),
    BORING(BoringPlate::background,BoringPlate::slots,BoringPlate::new),
    GEARWORK(LathePlate::paint, LathePlate::slots, LathePlate::new),
    SALVAGE(SalvagePlate::paint, SalvagePlate::slots, SalvagePlate::new),
    WIREWORK(WirePlate::paint, WirePlate::slots, WirePlate::new),
    RESAW(TimberPlate::paint, TimberPlate::slots, TimberPlate::new),
    CARBONIZATION(KilnPlate::paint, KilnPlate::slots, KilnPlate::new),
    STOKER(StokerPlate::paint, StokerPlate::slots, StokerPlate::new),
    WIRE_QUARRY(QuarryStonePlate::paint,QuarryStonePlate::slots,QuarryStonePlate::new),
    REGENERATIVE(ShaftFiringPlate::paint,ShaftFiringPlate::slots,ShaftFiringPlate::new),
    PAPER_FLOOR(PaperFormingPlate::paint,PaperFormingPlate::slots,PaperFormingPlate::new),
    CLAY_FLOOR(ClayFloorPlate::paint,ClayFloorPlate::slots,ClayFloorPlate::new),
    BULK_TERRACES(BulkTerracePlate::paint,BulkTerracePlate::slots,BulkTerracePlate::new),
    VOLUME_MELT(VolumeMeltPlate::paint, VolumeMeltPlate::slots, VolumeMeltPlate::new),
    SHAFT_FURNACE("blast_console", BlastPlate::slots, BlastPlate::new),
    HYDRAULIC_LIFT(HoistPlate::paint, HoistPlate::slots, HoistPlate::new),
    BRINE(BrinePlate::paint, BrinePlate::slots, BrinePlate::new),
    CRUSHING(CrusherPlate::paint, CrusherPlate::slots, CrusherPlate::new),
    MAGNETIC(MagnetPlate::paint, MagnetPlate::slots, MagnetPlate::new),
    CASCADE_WASH(WashFloorPlate::paint,WashFloorPlate::slots,WashFloorPlate::new),
    RECOVERY_SLUICE(SluicePocketPlate::paint, SluicePocketPlate::slots, SluicePocketPlate::new),
    WET_BED("riffle", RifflePlate::slots, RifflePlate::new),
    FORMING_DIE(FormingPlate::paint, FormingPlate::slots, FormingPlate::new),
    TWIN_DIE("swage", SwagePlate::slots, SwagePlate::new),
    BELT("line", ConveyorPlate::slots, ConveyorPlate::new),
    WINCH(WinchPlate::sheet, WinchPlate::slots, WinchPlate::new),
    HOIST("crane", CranePlate::slots, CranePlate::new),
    ROPE("ropeway", RopePlate::slots, RopePlate::new),
    CABLE_FEED(LoaderPlate::paint, LoaderPlate::slots, LoaderPlate::new),
    MAST("rail_yard", DeparturePlate::slots, DeparturePlate::new),
    YOKE("rail_yard", TwinArmPlate::slots, TwinArmPlate::new),
    WAYSIDE("rail_yard", SidingPlate::slots, SidingPlate::new),
    RAIL_YARD("rail_yard", RailPlate::slots, RailPlate::new),
    RAIL_JUNCTION(RailJunctionPlate::paint,RailJunctionPlate::slots,RailJunctionPlate::new),
    CHECK_RAIL("weigh", WeighPlate::slots, WeighPlate::new),
    SHAFT_SCREEN(FinesPlate::paint,FinesPlate::slots,FinesPlate::new),
    LODE_RELAY(LodePlate::paint, LodePlate::slots, LodePlate::new),
    SURVEY(SurveyPlate::paint, SurveyPlate::slots, SurveyPlate::new),
    CELL_BANK(CellBankPlate::paint, CellBankPlate::slots, CellBankPlate::new),
    SECTIONAL_GAS(VesselSectionPlate::paint,VesselSectionPlate::slots,VesselSectionPlate::new),
    AIR_FREIGHT(PneumaticPlate::paint, PneumaticPlate::slots, PneumaticPlate::new),
    CELL_DOCK(CellDockPlate::paint, CellDockPlate::slots, CellDockPlate::new),
    PHASE_LENS(PhasePlate::paint, PhasePlate::slots, PhasePlate::new),
    SAMPLE_BANK(SampleBankPlate::paint, SampleBankPlate::slots, SampleBankPlate::new),
    SAMPLE_RAIL(SampleRailPlate::paint, SampleRailPlate::slots, SampleRailPlate::new),
    FREIGHT(FreightPlate::paint, FreightPlate::slots, FreightPlate::new),
    LIFT_RELAY(LiftRelayPlate::paint, LiftRelayPlate::slots, LiftRelayPlate::new),
    RESTOCK(RestockPlate::paint, RestockPlate::slots, RestockPlate::new),
    REFIT(CasingPlate::paint, CasingPlate::slots, CasingPlate::new),
    DISTRICT(DistrictPlate::paint, DistrictPlate::slots, DistrictPlate::new),
    SAMPLE_ROUTE(SampleRoutePlate::paint, SampleRoutePlate::slots, SampleRoutePlate::new),
    SAMPLE_SORTER(SampleSorterPlate::paint, SampleSorterPlate::slots, SampleSorterPlate::new),
    BELT_SPUR("spur", SpurPlate::slots, SpurPlate::new),
    PRISM("prism", PrismPlate::slots, PrismPlate::new),
    ANALYSIS(AnalysisPlate::paint, AnalysisPlate::slots, AnalysisPlate::new),
    KITTING(KittingPlate::paint, KittingPlate::slots, KittingPlate::new),
    RACK("warehouse", WarehousePlate::slots, WarehousePlate::new),
    PICKER("swing_picker", PickerPlate::slots, PickerPlate::new),
    DIE_TABLE("die_table", JigPlate::slots, JigPlate::new),
    PAIRED_DIE("paired_die", PairedDiePlate::slots, PairedDiePlate::new),
    OUTFEED("outfeed", OutfeedPlate::slots, OutfeedPlate::new),
    FOLLOWER("die_follower", FollowerPlate::slots, FollowerPlate::new),
    ORDERS(OrderRackPlate::paint, OrderRackPlate::slots, OrderRackPlate::new),
    INDUSTRIAL_PRESS(PressHallPlate::paint, PressHallPlate::slots, PressHallPlate::new),
    CASES("case_exchange", StowagePlate::slots, StowagePlate::new),
    PACK("banding", BandingPlate::slots, BandingPlate::new),
    SHUTTLE("shuttle_bench", ShuttlePlate::slots, ShuttlePlate::new),
    LEVEL("float_bench", FloatPlate::slots, FloatPlate::new),
    ECHO("echo_bench", EchoPlate::slots, EchoPlate::new),
    WEIGH("yoke_bench", YokePlate::slots, YokePlate::new),
    TEE_VANE("vane_bench", VanePlate::slots, VanePlate::new),
    EQUALIZER("level_bench", LevelPlate::slots, LevelPlate::new),
    GALLERY("gallery_bench", GalleryPlate::slots, GalleryPlate::new),
    WITNESS("witness_bench", WitnessPlate::slots, WitnessPlate::new),
    LOT("lot_bench", LotPlate::slots, LotPlate::new),
    SHIFT("shift_bench", ShiftPlate::slots, ShiftPlate::new),
    BALANCE("pair_rig", BalancePlate::slots, BalancePlate::new),
    TRACE("trace_bench", TracePlate::slots, TracePlate::new),
    BELL("bell_bench", BellPlate::slots, BellPlate::new),
    THERMAL(ThermalPlate::sheet, ThermalPlate::slots, ThermalPlate::make),
    OBSERVATORY("night_house", LensPlate::slots, LensPlate::new),
    ORRERY("orrery", CarouselPlate::slots, CarouselPlate::new),
    SUN("sundial", SolarPlate::slots, SolarPlate::new),
    NIGHT("dusk_glass", AfterglowPlate::slots, AfterglowPlate::new),
    FEEDER("span_yard", SpanPlate::slots, SpanPlate::new),
    CAPACITORS(CapacitorPlate::paint, CapacitorPlate::slots, CapacitorPlate::new),
    DEMAND("relay_bench", DemandPlate::slots, DemandPlate::new),
    ROLLS(RollPlate::paint, RollPlate::slots, RollPlate::new),
    DRUM("interlock", InterlockPlate::slots, InterlockPlate::new);

    static final String GRIP = "veilmatics.grip";
    static final String MODULE = "veilmatics.module";
    static final String COOLANT = "veilmatics.coolant";
    private final BiConsumer<GuiGraphicsExtractor, MachineRecipe> drawing;
    private final Sockets sockets;
    private final Function<MachineRecipe, ProcessPlate> widget;

    interface Sockets {
        void add(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket);
    }

    ProcessLayout(String name, Sockets sockets, Function<MachineRecipe, ProcessPlate> widget) {
        Identifier image = texture(name);
        this.drawing = (g, recipe) -> ProcessArt.background(g, image);
        this.sockets = sockets;
        this.widget = widget;
    }

    ProcessLayout(Function<MachineRecipe, Identifier> drawing, Sockets sockets,
                  Function<MachineRecipe, ProcessPlate> widget) {
        this((g, recipe) -> ProcessArt.background(g, drawing.apply(recipe)), sockets, widget);
    }

    ProcessLayout(BiConsumer<GuiGraphicsExtractor, MachineRecipe> drawing, Sockets sockets,
                  Function<MachineRecipe, ProcessPlate> widget) {
        this.drawing = drawing;
        this.sockets = sockets;
        this.widget = widget;
    }

    static ProcessLayout of(Machine machine) {
        return switch (machine) {
            case ELECTROLYSIS -> BATH;
            case ASSEMBLY -> ASSEMBLER;
            case PRESS -> STAMP;
            case ALLOYING -> HEARTH;
            case CASTING -> CASTING;
            case GEARWORK -> GEARWORK;
            case WIREWORK -> WIREWORK;
            case SALVAGE -> SALVAGE;
            case RESAW -> RESAW;
            case STONE_WIRE -> WIRE_QUARRY;
            case SHAFT_FIRING -> REGENERATIVE;
            case CLAY_WASH -> CLAY_FLOOR;
            case CARBONIZATION -> CARBONIZATION;
            case BLAST -> SHAFT_FURNACE;
            case WASHING -> SLUICE;
            case PUMPING -> PUMP;
            case INFUSION -> MOON;
            case RESONANCE -> RESONATOR;
            case CELL_POWER -> DISCHARGE;
            case STEAM_POWER -> TURBINE;
            case LAVA_BUCKETING -> MAGMA;
            case CRYSTALLIZING -> CRYSTAL;
            case FORESTRY -> GROVE;
            case WATER_EXCHANGE -> BUCKET;
            case POLISHING -> LAPPING;
            case PLATING -> COATING;
            case GLASSWORKS -> GLASSWORKS;
            case REFLUX -> RECIRCULATION;
            case CONDENSING -> ROCK;
            case MINING -> QUARRY;
            case CONVEYING -> BELT;
            case ANALYSIS -> ANALYSIS;
            case KITTING -> KITTING;
            case WAREHOUSING -> RACK;
            case THERMAL -> THERMAL;
            case LUNAR -> OBSERVATORY;
            case POWER_GRID -> SUN;
            case INTERLOCK -> DRUM;
            case ROLLING -> ROLLS;
        };
    }

    private ProcessLayout card(MachineRecipe recipe) {
        if(PaperFormingPlate.supports(recipe))return PAPER_FLOOR;
        String path = recipe.id().getPath();
        return switch (path) {
            case "conveying/bucket_flight_4","conveying/bucket_flight_7" -> BUCKET_CHAIN;
            case "forestry/terrace" -> REED_FIELD;
            case "forestry/kelp_ocean","forestry/kelp_channel" -> KELP_LINES;
            case "forestry/nursery_day","forestry/nursery_night" -> NURSERY;

            case "press/hall_plate","press/hall_crown" -> INDUSTRIAL_PRESS;
            case "press/reheat_shaft","press/reheat_ring","press/reheat_tower" -> REHEAT_BAY;
            case "press/hot_transfer","press/hardened_mandrel","press/hardened_race" -> QUENCH_BATH;
            case "press/stepped_shaft","press/forged_ring","press/reeved_ring" -> DROP_FORGE;
            case "rolling/closed_sleeve","rolling/curved_sheet" -> SHEET_BENDER;
            case "gearwork/index_crank","gearwork/index_forged_crank","gearwork/index_emitter","gearwork/index_gear_ring" -> INDEX_TABLE;
            case "gearwork/bore_exchange_plate","gearwork/drill_intake_plate" -> DRILL_TEMPLATE;
            case "gearwork/bore_pallet","gearwork/line_pallet" -> PALLET;
            case "gearwork/turn_grooved_die", "gearwork/turn_beaded_die", "rolling/roll_wash_flumes", "rolling/form_warehouse_tracks" -> COPY_ROLL;
            case "gearwork/bar_magazine_cell" -> BAR_MAGAZINE;
            case "gearwork/bore_steam_cylinder" -> DEEP_BORE;
                case "gearwork/turn_flywheel_axle","gearwork/turn_wheel_axle" -> CENTER_TURN;
            case "gearwork/bore_liner" -> BORING;
            case "gearwork/pump_rotor" -> ROTARY;
            case "gearwork/foundry_jacket" -> PIPE_VISE;
            case "gearwork/mill_die" -> PROFILE;
            case "moon_room/spring_single","moon_room/spring_cascade" -> SPRING_CASCADE;
            case "electrolysis/hall_laminated_boards" -> DRY_LAMINATION;
            case "moon_room/paired_engraving" -> LUNAR_ENGRAVING;
            case "moon_room/carousel" -> ORRERY;
            case "resonance/surplus_cell" -> SURPLUS;
            case "carbonization/stoker", "carbonization/trunk" -> STOKER;
            case "power_grid/night" -> NIGHT;
            case "power_grid/span" -> FEEDER;
            case "power_grid/relay" -> DEMAND;
            case "power_grid/sectional_pressure","power_grid/compact_pressure"->SECTIONAL_GAS;
            case "power_grid/air_fill", "power_grid/air_decant" -> AIR_FREIGHT;
            case "power_grid/capacitor" -> CAPACITORS;
            case "mining/hoist_iron", "mining/hoist_copper" -> HYDRAULIC_LIFT;
            case "mining/pan_iron", "mining/pan_copper" -> BRINE;
            case "mining/crush_iron", "mining/crush_copper", "mining/crush_stone", "mining/crush_gravel" -> CRUSHING;
            case "mining/sluice_iron", "mining/sluice_copper" -> RECOVERY_SLUICE;
            case "mining/floor_iron","mining/floor_copper","mining/floor_crushed_iron","mining/floor_crushed_copper",
                    "mining/floor_magnetic","mining/floor_cascade" -> CASCADE_WASH;
            case "mining/magnet" -> MAGNETIC;
            case "mining/riffle_iron", "mining/riffle_copper",
                    "mining/riffle_crushed_iron", "mining/riffle_crushed_copper" -> WET_BED;
            case "mining/form_strip", "mining/form_blank" -> FORMING_DIE;
            case "mining/swage_iron", "mining/swage_copper" -> TWIN_DIE;
            case "warehousing/drop_gauge" -> WINCH;
            case "warehousing/replenishment" -> HOIST;
            case "warehousing/ropeway" -> ROPE;
            case "warehousing/loading_yoke" -> YOKE;
            case "warehousing/dispatch_mast" -> MAST;
            case "warehousing/wayside_loader" -> WAYSIDE;
            case "warehousing/rail_yard" -> RAIL_YARD;
            case "warehousing/rail_fluid_junction" -> RAIL_JUNCTION;
            case "water_exchange/freight_lock_single","water_exchange/freight_lock_corner" -> CANAL_FREIGHT;
            case "warehousing/check_rail" -> CHECK_RAIL;
            case "warehousing/cable_feed" -> CABLE_FEED;
            case "warehousing/stockyard_spillway" -> BULK_TERRACES;
            case "warehousing/freight" -> FREIGHT;
            case "warehousing/lift_relay" -> LIFT_RELAY;
            case "warehousing/restock" -> RESTOCK;
            case "warehousing/casing_press" -> REFIT;
            case "warehousing/district_freight" -> DISTRICT;
            case "warehousing/sample_route" -> SAMPLE_ROUTE;
            case "blast/volume_iron","blast/volume_copper","blast/volume_crushed_iron","blast/volume_crushed_copper","blast/volume_steel",
                    "blast/volume_warm_iron","blast/volume_warm_copper","blast/volume_warm_crushed_iron","blast/volume_warm_crushed_copper" -> VOLUME_MELT;
            case "assembly/index_cells","assembly/index_cable" -> CAROUSEL_PRESS;
            case "mining/survey" -> SURVEY;
            case "mining/fines_calcite","mining/fines_quartz","mining/fines_redstone" -> SHAFT_SCREEN;
            case "mining/gauge" -> LODE_RELAY;
            case "moon_room/phase_lens" -> PHASE_LENS;
            case "moon_room/cell_rack" -> CELL_BANK;
            case "moon_room/cell_dock" -> CELL_DOCK;
            case "warehousing/sample_bank" -> SAMPLE_BANK;
            case "warehousing/sample_rail" -> SAMPLE_RAIL;
            case "warehousing/sample_sorter" -> SAMPLE_SORTER;
            case "warehousing/belt_spur" -> BELT_SPUR;
            case "warehousing/courier" -> PRISM;
            case "warehousing/swing_picker" -> PICKER;
            case "warehousing/die_table" -> DIE_TABLE;
            case "warehousing/paired_die" -> PAIRED_DIE;
            case "warehousing/outfeed" -> OUTFEED;
            case "warehousing/die_follower" -> FOLLOWER;
            case "warehousing/order_rack" -> ORDERS;
            case "warehousing/case_exchange" -> CASES;
            case "warehousing/banding" -> PACK;
            case "steam_power/surge_cooling" -> JACKET;
            case "steam_power/wet_tower" -> MIST;
            case "steam_power/heat_bank" -> RECUPERATOR;
            case "steam_power/expansion" -> EXPANDER;
            case "steam_power/header" -> HEADER;
            case "steam_power/rotary_motor","steam_power/rotary_generator","steam_power/rotary_contactor" -> FIELD_DYNAMO;
            case "steam_power/shaft_alternator" -> ALTERNATOR;
            case "steam_power/exhaust" -> EXHAUST;
            case "steam_power/bank" -> TURBINE_BANK;
            case "pumping/double_wheel","pumping/bucket_wheel" -> MILLWHEEL;
            case "steam_power/compound_starter","steam_power/compound_floor","steam_power/compound_tower","steam_power/compound_offset" -> COMPOUND_TURBINE;
            case "steam_power/engine_house","steam_power/engine_hall" -> ENGINE_HALL;
            case "pumping/terrain_dam" -> TERRAIN_DAM;
            case "pumping/coast_single","pumping/coast_cascade" -> COAST;
            case "pumping/dew_desert","pumping/dew_jungle" -> DEW;
            case "pumping/groundwater_gallery","pumping/recharge_gallery" -> WELL_SECTION;
            case "pumping/rinse_single","pumping/rinse_double" -> RINSE_TRAIN;
            case "pumping/surge_buffer" -> SURGE;
            case "pumping/rain_catchment" -> CANOPY;
            case "pumping/equalize" -> TANK_LINK;
            case "pumping/spill_weir" -> WEIR;
            case "pumping/head_runner" -> RUNNER;
            case "pumping/saddle" -> ARCH;
            case "interlock/level" -> LEVEL;
            case "interlock/echo" -> ECHO;
            case "interlock/distributor" -> WEIGH;
            case "interlock/sight_glass" -> TEE_VANE;
            case "interlock/equalizer" -> EQUALIZER;
            case "interlock/gallery" -> GALLERY;
            case "interlock/witness" -> WITNESS;
            case "interlock/lot_gate" -> LOT;
            case "interlock/shift" -> SHIFT;
            case "interlock/balance" -> BALANCE;
            case "interlock/trace" -> TRACE;
            case "interlock/first_out" -> BELL;
            case "interlock/shuttle" -> SHUTTLE;
            case "condensing/prime_lines" -> ISOLATOR;
            case "moon_infusion/moonlight_cell" -> SKY;
            default -> this;
        };
    }

    void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe) { slots(builder, recipe, BUCKET_MB); }
    void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        card(recipe).sockets.add(builder, recipe, bucket);
    }
    void draw(GuiGraphicsExtractor g, MachineRecipe recipe) {
        var selected = card(recipe);
        selected.drawing.accept(g, recipe);
        if (selected == JACKET) CoolingPlate.sockets(g);
    }
    ProcessPlate install(IRecipeExtrasBuilder extras, MachineRecipe recipe, IFocusGroup focuses) {
        var plate = card(recipe).widget.apply(recipe);
        var slots = extras.getRecipeSlots().getSlots();
        if (plate instanceof StowagePlate bench) bench.focus(focuses);
        if (plate instanceof BandingPlate line) line.focus(focuses);
        if (plate instanceof CasingPlate tool) tool.focus(focuses);
        if (plate instanceof WitnessPlate relay) relay.focus(focuses);
        if (plate instanceof LotPlate lot) lot.focus(focuses);
        if (plate instanceof TimberPlate saw) saw.focus(focuses);
        if (plate instanceof ShiftPlate clock) clock.focus(focuses);
        if (plate instanceof YokePlate yoke) yoke.focus(focuses);
        if (plate instanceof TracePlate chart) chart.focus(focuses);
        if (plate instanceof DemandPlate load) load.focus(focuses);
        if (plate instanceof EchoPlate echo) echo.focus(focuses);
        var adjustable = slots.stream().filter(plate::adjustable).toList();
        if (!adjustable.isEmpty()) plate.adjustableSlots(adjustable);
        var optional = slots.stream().filter(ProcessLayout::isOptional).toList();
        if (!optional.isEmpty()) {
            plate.optional(optional);
            if (upgradeFocused(slots, focuses)) plate.selectUpgrade(true);
        }
        if (optional.isEmpty() && adjustable.isEmpty()) extras.addWidget(plate);
        else extras.addSlottedWidget(plate, java.util.stream.Stream.concat(optional.stream(), adjustable.stream()).toList());
        extras.addGuiEventListener(plate);
        return plate;
    }

    private static boolean isOptional(IRecipeSlotDrawable slot) {
        return slot.getSlotName().map(name -> MODULE.equals(name) || COOLANT.equals(name) || GRIP.equals(name)).orElse(false);
    }

    /// Show the extra socket directly on a Uses query for the upgrade. When both modes
    /// need the same medium (e.g. boiler feed water), keep the basic process selected.
    private static boolean upgradeFocused(List<IRecipeSlotDrawable> slots, IFocusGroup focuses) {
        for (var f : focuses.getAllFocuses()) {
            var typed = f.getTypedValue();
            var item = typed.getItemStack();
            var fluid = typed.getIngredient(FLUID_STACK);
            boolean option = false, core = false;
            for (var slot : slots) {
                boolean match = item.isPresent()
                        && slot.getItemStacks().anyMatch(stack -> stack.is(item.get().getItem()))
                        || fluid.isPresent() && slot.getIngredients(FLUID_STACK)
                        .anyMatch(stack -> stack.getFluid() == fluid.get().getFluid());
                if (match) {
                    if (isOptional(slot)) option = true;
                    else core = true;
                }
            }
            if (option && !core) return true;
        }
        return false;
    }

    static IRecipeSlotBuilder liquid(IRecipeLayoutBuilder builder, Liquid liquid, long bucket,
                                     String name, int x, int y, int width, int height) {
        long needed = bucket * liquid.millibuckets() / BUCKET_MB;
        return builder.addSlot(liquid.role(), x, y).setSlotName("veilmatics." + name)
                .setFluidRenderer(Math.max(bucket, needed), false, width, height).add(liquid.fluid(), needed);
    }

    /// A retained bath, nearby stream or coolant jacket is not another bucket consumed.
    static IRecipeSlotBuilder medium(IRecipeLayoutBuilder builder, Fluid fluid, long bucket, String name,
                                     int x, int y, int width, int height, Component... hints) {
        return builder.addSlot(CRAFTING_STATION, x, y).setSlotName("veilmatics." + name)
                .setFluidRenderer(bucket, false, width, height).add(fluid, bucket)
                .addRichTooltipCallback(hint(hints));
    }

    static IRecipeSlotRichTooltipCallback hint(Component... hints) { return hint(List.of(hints)); }

    /// Keep the ingredient name and JEI identity. The relevant local use replaces the
    /// generic stack description, which can otherwise describe an entirely different job.
    static IRecipeSlotRichTooltipCallback hint(List<Component> hints) {
        var notes = List.copyOf(hints);
        return (slot, tip) -> {
            var lines = tip.getLines();
            if (!lines.isEmpty() && !notes.isEmpty()) {
                var name = lines.getFirst();
                tip.clear();
                name.ifLeft(tip::add).ifRight(tip::add);
                slot.getDisplayedIngredient().ifPresent(tip::setIngredient);
            }
            tip.addAll(notes);
        };
    }
}
