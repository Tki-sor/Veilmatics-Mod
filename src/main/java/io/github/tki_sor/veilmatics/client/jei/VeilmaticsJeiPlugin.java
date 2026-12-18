package io.github.tki_sor.veilmatics.client.jei;

import net.minecraft.client.gui.navigation.ScreenRectangle;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.client.CamDrumScreen;
import io.github.tki_sor.veilmatics.client.FlowChartScreen;
import io.github.tki_sor.veilmatics.client.SpliceScreen;
import io.github.tki_sor.veilmatics.client.TraceScreen;
import io.github.tki_sor.veilmatics.client.Fieldbook;
import io.github.tki_sor.veilmatics.client.ValleyJournal;
import io.github.tki_sor.veilmatics.client.MachinePortsScreen;
import io.github.tki_sor.veilmatics.client.WorkshopNotices;
import io.github.tki_sor.veilmatics.server.PowerProbeItem;
import io.github.tki_sor.veilmatics.server.ValleyReading;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.registration.IAdvancedRegistration;
import mezz.jei.api.registration.IRecipeTransferRegistration;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.resources.Identifier;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/// JEI discovers this class on its client. Veilmatics never references it from its own entry points.
@JeiPlugin
public final class VeilmaticsJeiPlugin implements IModPlugin {
    private static final Identifier UID = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "machines");

    @Override public Identifier getPluginUid() { return UID; }

    @Override public void registerGuiHandlers(IGuiHandlerRegistration registration) {
        registration.addGlobalGuiHandler(new FieldbookLookup());
        registration.addGuiContainerHandler(MachinePortsScreen.class, new MachineLookup());
        registration.addGuiContainerHandler(CamDrumScreen.class, new CamDrumLookup());
        registration.addGuiContainerHandler(TraceScreen.class, new TraceLookup());
        registration.addGuiContainerHandler(FlowChartScreen.class, new TraceLookup.Reeds());
        registration.addGuiContainerHandler(SpliceScreen.class, new TraceLookup.Press());
    }

    @Override public void onRuntimeAvailable(IJeiRuntime runtime) {
        MachineBook.runtime(runtime);
        TechnologyAtlas.attach(runtime);
        WorkshopNotices.shelf(() -> {
            var overlay = runtime.getGuiRuntime().getIngredientListOverlay();
            if (!overlay.isListDisplayed()) return null;
            var bounds = overlay.getBounds();
            // JEI may move its grid below an active toast. Include the
            // navigation controls above it and a pixel of protective margin.
            var next = overlay.getNextButton();
            var back = overlay.getBackButton();
            if (next.visible()) bounds = union(bounds, next.bounds());
            if (back.visible()) bounds = union(bounds, back.bounds());
            return bounds.expandInAllDirections(1);
        });
        Fieldbook.ingredientKeys(() -> FieldbookLookup.keys(runtime.getKeyMappings()));
        Map<String, Predicate<ValleyReading>> charts = new HashMap<>();
        for (var type : List.of(MachineRecipe.Machine.PRESS, MachineRecipe.Machine.WAREHOUSING)) {
            runtime.getRecipeManager().createRecipeLookup(type.type).get().map(MachineRecipe::id)
                    .forEach(id -> charts.put(id.getPath(), read -> MachineBook.open(id, plate -> {
                        if (plate instanceof WeighPlate pan && read.store().limit() > 0) pan.preset(read.store().limit());
                        if (plate instanceof SpurPlate spur) spur.preset(read.feed());
                    })));
        }
        ValleyJournal.diagrams(charts);
    }

    private static ScreenRectangle union(ScreenRectangle a, ScreenRectangle b) {
        int x = Math.min(a.left(), b.left()), y = Math.min(a.top(), b.top());
        return new ScreenRectangle(x, y, Math.max(a.right(), b.right()) - x, Math.max(a.bottom(), b.bottom()) - y);
    }

    @Override public void onRuntimeUnavailable() {
        TechnologyAtlas.attach(null);
        MachineBook.runtime(null);
        WorkshopNotices.shelf(null);
        Fieldbook.ingredientKeys(null);
        ValleyJournal.diagrams(Map.of());
    }

    @Override public void registerCategories(IRecipeCategoryRegistration registration) {
        long bucket = registration.getJeiHelpers().getPlatformFluidHelper().bucketVolume();
        for (var machine : MachineRecipe.Machine.values())
            registration.addRecipeCategories(new MachineRecipeCategory(machine, bucket));
    }

    @Override public void registerRecipes(IRecipeRegistration registration) {
        registration.addItemStackInfo(List.of(new ItemStack(ContentRegistry.TIPPLER_RING_ITEM.get()),
                        new ItemStack(ContentRegistry.TIPPLER_CRADLE_ITEM.get()),new ItemStack(ContentRegistry.TIPPLER_DRIVE_ITEM.get()),
                        new ItemStack(Items.CHEST_MINECART),new ItemStack(Items.RAW_IRON),new ItemStack(Items.RAW_COPPER)),
                text("rotary_tippler.assembly"),text("rotary_tippler.operation"));
        for (var machine : MachineRecipe.Machine.values())
            registration.addRecipes(machine.type, MachineRecipes.forMachine(machine));
        registration.addItemStackInfo(List.of(new ItemStack(ContentRegistry.ASSEMBLY_INDEXER_ITEM.get()),
                new ItemStack(ContentRegistry.ASSEMBLY_RAM_ITEM.get()),new ItemStack(ContentRegistry.ASSEMBLY_NEST_ITEM.get())),
                text("carousel.frame"),text("carousel.use"));
        registration.addItemStackInfo(List.of(new ItemStack(ContentRegistry.AIR_BOTTLE_DOCK_ITEM.get()),
                new ItemStack(ContentRegistry.EMPTY_CANISTER.get()),new ItemStack(ContentRegistry.COMPRESSED_AIR_FLASK.get())),
                Component.translatable("jei.veilmatics.air_works.fill"),Component.translatable("jei.veilmatics.air_works.use"));
        registration.addItemStackInfo(List.of(new ItemStack(ContentRegistry.QUARRY_BACKFILL_CHUTE_ITEM.get()),new ItemStack(ContentRegistry.QUARRY_GRADE_POST_ITEM.get())),
                text("earthworks.stock"),text("earthworks.grade"),text("earthworks.balance"));
        registration.addItemStackInfo(List.of(new ItemStack(ContentRegistry.QUARRY_PAVING_RACK_ITEM.get())),text("earthworks.surface"));
        registration.addItemStackInfo(List.of(new ItemStack(ContentRegistry.QUARRY_SCRAPER_DOCK_ITEM.get())),text("earthworks.topsoil"));
        // A natural growth condition is not an inventory ingredient.
        var collector = new ItemStack(ContentRegistry.AMETHYST_COLLECTOR_ITEM.get());
        registration.addItemStackInfo(List.of(collector, new ItemStack(Items.AMETHYST_SHARD)),
                text("source.amethyst", collector.getHoverName()));
        registration.addItemStackInfo(List.of(new ItemStack(Items.PAPER),
                        new ItemStack(ContentRegistry.CAM_DRUM_ITEM.get()), new ItemStack(ContentRegistry.PUNCHED_STRIP.get())),
                text("interlock.punch"), text("interlock.readback"));
        registration.addItemStackInfo(List.of(new ItemStack(Items.PAPER),
                new ItemStack(ContentRegistry.CHART_RECORDER_ITEM.get()), new ItemStack(ContentRegistry.TRACE_ROLL.get()),
                new ItemStack(ContentRegistry.TAPE_DECK_ITEM.get())), text("trace.instructions"), text("trace.once"));
        registration.addItemStackInfo(List.of(new ItemStack(ContentRegistry.FLOW_PLOTTER_ITEM.get()),
                        new ItemStack(ContentRegistry.FLOW_CHART.get())),
                text("trace.record"), text("trace.flow"), text("trace.hydraulic"));
        registration.addItemStackInfo(List.of(new ItemStack(ContentRegistry.TAPE_SPLICER_ITEM.get()),
                new ItemStack(ContentRegistry.TRACE_ROLL.get())), text("echo.intro"), text("echo.safe"));
        registration.addItemStackInfo(List.of(new ItemStack(ContentRegistry.RATIO_BALANCE_ITEM.get())),
                text("balance.tags"), text("balance.brakes"), text("balance.spare"));
        registration.addItemStackInfo(List.of(new ItemStack(ContentRegistry.FLOW_VANE_ITEM.get())),
                text("fork.eye"), text("fork.read"), text("fork.setting"), text("fork.backflow"), text("fork.relay"));
        registration.addItemStackInfo(List.of(new ItemStack(ContentRegistry.DEVIATION_RELAY_ITEM.get()),
                new ItemStack(ContentRegistry.INDICATOR_ROD_ITEM.get())),
                text("level.relay"), text("level.rod"), text("level.wiring"), text("level.alarm"));
        registration.addItemStackInfo(List.of(new ItemStack(ContentRegistry.ROUTE_FLAG_ITEM.get())),
                text("walk.flag"), text("walk.deck"), text("walk.how"));
        registration.addItemStackInfo(List.of(new ItemStack(ContentRegistry.WITNESS_RELAY_ITEM.get())),
                text("witness.link"), text("witness.mode.0"), text("witness.mode.1"), text("witness.reset"));
        registration.addItemStackInfo(List.of(new ItemStack(ContentRegistry.LOT_GATE_ITEM.get())),
                text("lot.input"), text("lot.info"), text("lot.rule"), text("lot.count"));
        registration.addItemStackInfo(List.of(new ItemStack(ContentRegistry.SHIFT_CLOCK_ITEM.get()),
                new ItemStack(ContentRegistry.SHIFT_CARD.get()), new ItemStack(ContentRegistry.FLAP_BOARD_ITEM.get())),
                text("watch.clock"), text("watch.tags"), text("watch.real"));
        registration.addItemStackInfo(List.of(new ItemStack(ContentRegistry.BUCKET_BOOT_ITEM.get()), new ItemStack(ContentRegistry.BUCKET_CHAIN_SECTION_ITEM.get()), new ItemStack(ContentRegistry.BUCKET_ELEVATOR_HEAD_ITEM.get())), text("bucket_elevator.build"), text("bucket_elevator.feed"));
        fitting(registration, ContentRegistry.ROCK_CONDENSER_ITEM.get(), "thermopile");
        fitting(registration, ContentRegistry.METERED_FEEDER_ITEM.get(), "ladle");
        fitting(registration, Items.BARREL, "store");
        fitting(registration, Items.COMPARATOR, "dose");
        fitting(registration, Items.IRON_TRAPDOOR, "fin");
        fitting(registration, Items.PISTON, "shuttle");
        fitting(registration, Items.REPEATER, "float");
        fitting(registration, ContentRegistry.RIVER_PUMP_ITEM.get(), "relay");
        fitting(registration, ContentRegistry.POWERED_MINE_ITEM.get(), "riffle");
        fitting(registration, ContentRegistry.STOCK_SENSOR_ITEM.get(), "gate");
        fitting(registration, ContentRegistry.MECHANICAL_LIFT_ITEM.get(), "landing");
        fitting(registration, ContentRegistry.SPLITTER_ITEM.get(), "drum");
        fitting(registration, ContentRegistry.MECHANICAL_PRESS_ITEM.get(), "bander");
        fitting(registration, Items.CRAFTING_TABLE, "kit");
        fitting(registration, Items.STONECUTTER, "swage");
        fitting(registration, ContentRegistry.WORK_LAMP_ITEM.get(), "light");
        fitting(registration, ContentRegistry.SERVICE_DECK_ITEM.get(), "crane");
        fitting(registration, ContentRegistry.GUARD_RAIL_ITEM.get(), "brace");
    }

    /// Both finishes and the tool lead to JEI's information tab. There is
    /// no crafting recipe to transfer, nor is the probe an ingredient.
    private static void fitting(IRecipeRegistration registration, Item plain, String use) {
        var stock = new ItemStack(plain);
        var alternate = PowerProbeItem.alternateCasing(stock);
        if (alternate == null) return;
        var fitted = new ItemStack(alternate);
        var probe = new ItemStack(ContentRegistry.POWER_PROBE.get());
        registration.addItemStackInfo(List.of(stock, fitted, probe),
                text("fitting.exchange", stock.getHoverName(), fitted.getHoverName()),
                text("fitting.action", probe.getHoverName()), text("fitting." + use));
    }

    @Override public void registerRecipeTransferHandlers(IRecipeTransferRegistration registration) {
        registration.addRecipeTransferHandler(new OrderTransfer(registration.getTransferHelper()),
                MachineRecipe.Machine.KITTING.type);
        registration.addRecipeTransferHandler(new KittingTransfer(registration.getTransferHelper()),
                MachineRecipe.Machine.KITTING.type);
    }

    @Override public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {
        for(var part:List.of(ContentRegistry.HALL_PRESS_CONTROL_ITEM,ContentRegistry.HALL_PRESS_ECCENTRIC_ITEM,ContentRegistry.HALL_PRESS_COLUMN_ITEM,
                ContentRegistry.HALL_PRESS_BEAM_ITEM,ContentRegistry.HALL_PRESS_RAM_ITEM,ContentRegistry.HALL_PRESS_BED_ITEM,
                ContentRegistry.PORTAL_PRESS_LINK_ITEM,ContentRegistry.HALL_PRESS_INTAKE_ITEM,ContentRegistry.HALL_PRESS_PUSHER_ITEM,
                ContentRegistry.HALL_PRESS_ROLLOUT_ITEM))
            registration.addCraftingStation(MachineRecipe.Machine.PRESS.type,part.get());
        for(var part:List.of(ContentRegistry.BUCKET_BOOT_ITEM,ContentRegistry.BUCKET_CHAIN_SECTION_ITEM,ContentRegistry.BUCKET_ELEVATOR_HEAD_ITEM))
            registration.addCraftingStation(MachineRecipe.Machine.CONVEYING.type,part.get());
        for(var part:List.of(ContentRegistry.CANAL_LIFT_ITEM,ContentRegistry.LOCK_GUIDE_ITEM,
                ContentRegistry.LOCK_LANDING_ITEM,ContentRegistry.LOCK_SLUICE_ITEM))
            registration.addCraftingStation(MachineRecipe.Machine.WATER_EXCHANGE.type,part.get());
        for(var item:java.util.List.of(ContentRegistry.DRESSING_MOTOR_ITEM,ContentRegistry.DRESSING_BED_ITEM,ContentRegistry.DRESSING_SAW_ITEM,ContentRegistry.TRAVELLING_SAW_ITEM))
            registration.addCraftingStation(mezz.jei.api.constants.RecipeTypes.STONECUTTING,item.get());
        for(var item:java.util.List.of(ContentRegistry.QUARRY_SHEAVE_ITEM,ContentRegistry.QUARRY_SLIDE_ITEM,ContentRegistry.QUARRY_CROSS_SLIDE_ITEM,ContentRegistry.QUARRY_WATER_BOX_ITEM))
            registration.addCraftingStation(MachineRecipe.Machine.STONE_WIRE.type,item.get());
        for(var part:List.of(ContentRegistry.KELP_CAPSTAN_ITEM,ContentRegistry.CULTURE_FLOAT_ITEM,
                ContentRegistry.KELP_DROPPER_ITEM,ContentRegistry.MARICULTURE_INLET_ITEM))
            registration.addCraftingStation(MachineRecipe.Machine.FORESTRY.type,part.get());
        for(var item:java.util.List.of(ContentRegistry.KILN_DRAW_ARCH_ITEM,ContentRegistry.KILN_CHARGE_BELL_ITEM,ContentRegistry.KILN_CROSSFLUE_ITEM,ContentRegistry.FIRING_COURSE_ITEM,ContentRegistry.KILN_RECUPERATOR_ITEM))
            registration.addCraftingStation(MachineRecipe.Machine.SHAFT_FIRING.type,item.get());
        for(var item:List.of(ContentRegistry.SETTLING_BED_ITEM,ContentRegistry.FILTER_PLATEN_ITEM,ContentRegistry.CLAY_CUTTER_ITEM,ContentRegistry.FORMING_WIRE_ITEM,ContentRegistry.COUCH_ROLL_ITEM))
            registration.addCraftingStation(MachineRecipe.Machine.CLAY_WASH.type,item.get());
        for(var item:java.util.List.of(ContentRegistry.PIT_WINDER_ITEM,ContentRegistry.GANGUE_SCREEN_ITEM))
            registration.addCraftingStation(MachineRecipe.Machine.MINING.type,item.get());
        registration.addCraftingStation(MachineRecipe.Machine.LUNAR.type, ContentRegistry.RESONANT_ENGRAVER_ITEM.get());
        registration.addCraftingStation(MachineRecipe.Machine.ELECTROLYSIS.type, ContentRegistry.ETCHING_HALL_ITEM.get());
        registration.addCraftingStation(MachineRecipe.Machine.ELECTROLYSIS.type, ContentRegistry.ETCHING_LAMINATOR_ITEM.get());
        registration.addCraftingStation(MachineRecipe.Machine.MINING.type, ContentRegistry.BRINE_WORKS_ITEM.get());
        for(var item:java.util.List.of(ContentRegistry.WASH_HEADWORKS_ITEM,ContentRegistry.GRAVITY_SCREEN_ITEM,ContentRegistry.MAGNETIC_DRUM_ITEM))
            registration.addCraftingStation(MachineRecipe.Machine.MINING.type,item.get());
        registration.addCraftingStation(MachineRecipe.Machine.POWER_GRID.type, ContentRegistry.AIR_BOTTLE_DOCK_ITEM.get());
        registration.addCraftingStation(MachineRecipe.Machine.PUMPING.type, ContentRegistry.COASTAL_STILL_ITEM.get());
        registration.addCraftingStation(MachineRecipe.Machine.GLASSWORKS.type, ContentRegistry.GLASSWORKS_CORE_ITEM.get());
        registration.addCraftingStation(MachineRecipe.Machine.GLASSWORKS.type, ContentRegistry.GLASSWORKS_MOUTH_ITEM.get());
        registration.addCraftingStation(MachineRecipe.Machine.POLISHING.type, ContentRegistry.OPTICAL_SPINDLE_ITEM.get());
        registration.addCraftingStation(MachineRecipe.Machine.KITTING.type, ContentRegistry.PICKING_BENCH_ITEM.get());
        registration.addCraftingStation(MachineRecipe.Machine.KITTING.type, ContentRegistry.JIG_TABLE_ITEM.get());
        registration.addCraftingStation(MachineRecipe.Machine.GEARWORK.type, ContentRegistry.PRECISION_WORKS_ITEM.get());
        registration.addCraftingStation(MachineRecipe.Machine.KITTING.type, ContentRegistry.LOCATOR_TABLE_ITEM.get());
        for (var machine : MachineRecipe.Machine.values()) {
            // Each interlock drawing indexes its own retained mechanisms. There is
            // no single crafting station, and no parts are consumed by a trace.
            if (machine != MachineRecipe.Machine.INTERLOCK && machine != MachineRecipe.Machine.POWER_GRID
                    && machine != MachineRecipe.Machine.LUNAR && machine != MachineRecipe.Machine.THERMAL)
                registration.addCraftingStation(machine.type, machine.blockItem());
        }
    }

    @Override public void registerAdvanced(IAdvancedRegistration registration) {
        for (var tool : ProcessTool.values()) registration.addRecipeButtonFactory(tool);
    }
}
