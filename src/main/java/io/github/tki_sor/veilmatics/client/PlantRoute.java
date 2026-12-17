package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.TechnologyPlot.*;
import static io.github.tki_sor.veilmatics.server.PlantMilestone.*;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.PlantMilestone;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import net.neoforged.neoforge.client.event.RenderHudEvent;
import org.jspecify.annotations.Nullable;

/// Keep the field drawings and old save bits, not a second progress screen.
/// A mark is a result shared by the plant. It never collects goods or grants a recipe.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class PlantRoute {
    public static final OptionInstance<Boolean> GUIDANCE = OptionInstance.createBoolean(
            "research_map.veilmatics.guidance", true);
    private static final ArrayDeque<Mark> announcements = new ArrayDeque<>();
    private static long records;
    private static boolean joined;
    private static int firstTick=-1;

    private PlantRoute() {}

    enum Mark {
        SHAFT(WATER_WHEEL_ITEM, "motors", PRESSED, WATER),
        POWER(STEAM_GENERATOR_ITEM, "steam_bank", STEAM, TURBINE),
        SCIENCE(INDUSTRIAL_ANALYZER_ITEM, "electrolysis", RESEARCH),
        AUTOMATION(BELT_ITEM, "handling", MERGE, SORTED, CIRCUIT, MACHINERY),
        MACHINE(MECHANICAL_PRESS_ITEM, "assembly", MACHINERY),
        MINEHEAD(POWERED_MINE_ITEM, "prospecting", MINE, HOIST),
        CROSSING(ROPEWAY_STATION_ITEM, "ropeway", FREIGHT),
        WORKS(EXHAUST_TURBINE_ITEM, "recovery", TURBINE, STEELWORKS);
        private final Supplier<? extends Item> icon;
        final String tech;
        private final PlantMilestone[] sources;
        Mark(Supplier<? extends Item> icon,String tech,PlantMilestone... sources) {
            this.icon=icon;
            this.tech=tech;
            this.sources=sources;
        }
        boolean at(long bits) {
            for(var bit:sources) if (bit.done(bits)) return true;
            return false;
        }
        boolean done() { return at(records); }
        Component title() { return TechnologyScreen.tr("mark."+name().toLowerCase(Locale.ROOT)); }
        ItemStack symbol() { return icon.get().getDefaultInstance(); }
    }

    static final Mark[] MARKS=Mark.values();

    @SubscribeEvent
    public static void register(RegisterClientPayloadHandlersEvent event) {
        event.register(PlantMilestone.Snapshot.TYPE,(snapshot,context)->{
            long now=snapshot.records();
            if (joined) for (Mark mark:MARKS) {
                // A discovery already announces the first successful study.
                if (mark != Mark.SCIENCE && !mark.at(records) && mark.at(now)) announcements.addLast(mark);
            }
            records=now;
            joined=true;
        });
    }

    @SubscribeEvent
    public static void disconnect(ClientPlayerNetworkEvent.LoggingOut event) {
        records=0;
        joined=false;
        announcements.clear();
        firstTick=-1;
        TechnologyScreen.forget();
    }

    @SubscribeEvent
    public static void celebrate(RenderHudEvent.Post event) {
        if (ResearchDispatch.draw(event.getGuiGraphics()) || announcements.isEmpty()) return;
        var mc=Minecraft.getInstance();
        if (mc.level==null || mc.gui.screen()!=null || mc.gui.hud.isHidden()) return;
        int tick=mc.gui.hud.getGuiTicks();
        if (firstTick<0 || tick<firstTick) firstTick=tick;
        int age=tick-firstTick;
        if (age>61) { announcements.removeFirst(); firstTick=-1; return; }
        var mark=announcements.getFirst();
        var g=event.getGuiGraphics();
        String title=mark.title().getString();
        int w=mc.font.width(title)+36, x=(g.guiWidth()-w)/2;
        int y=WorkshopMotion.reduced()?28:28-Math.max(0,5-Math.min(age,61-age));
        g.nextStratum();
        g.fill(x,y,x+w,y+22,0xf0122832);
        g.fill(x,y,x+2,y+22,COPPER);
        icon(g,mark.symbol(),x+13,y+11,16);
        g.text(mc.font,title,x+24,y+7,TEXT,false);
        check(g,x+w-6,y+10,MINT);
    }

    private static Component text(String path) { return Component.translatable("plant.veilmatics."+path); }
    private static final class Drawings { static final List<Track> TRACKS=tracks(); }
    static @Nullable Job drawing(String name) {
        if (name==null || name.isEmpty()) return null;
        for (var track:Drawings.TRACKS)
            for (var job:track.jobs) if (job.test.name().equalsIgnoreCase(name)) return job;
        return null;
    }

    record Job(PlantMilestone test, String id, ItemStack icon, ItemStack feed, ItemStack machine,
                       ItemStack product) {
        boolean done() { return test.done(records); }
        Component copy(String field) { return text(id + "." + field); }
    }

    private record Track(String name, List<Job> jobs) {}

    private static Job job(PlantMilestone test, Item icon, Item feed, Item machine, Item product) {
        return new Job(test, test.name().toLowerCase(Locale.ROOT), new ItemStack(icon),
                new ItemStack(feed), new ItemStack(machine), new ItemStack(product));
    }

    /// Each diagram traces one connection, not a substitute for the exact JEI recipe.
    private static List<Track> tracks() {
        var press = MECHANICAL_PRESS_ITEM.get();
        var pump = RIVER_PUMP_ITEM.get();
        var boiler = STEAM_GENERATOR_ITEM.get();
        var cell = ELECTROLYSIS_CELL_ITEM.get();
        var mine = POWERED_MINE_ITEM.get();
        var furnace = BLAST_FOUNDRY_ITEM.get();
        var steel = ALLOY_FURNACE_ITEM.get();
        var assembler = ARCANE_ASSEMBLER_ITEM.get();
        var jig = JIG_TABLE_ITEM.get();
        var belt = BELT_ITEM.get();
        var cable = POWER_CABLE_ITEM.get();
        var pipe = FLUID_PIPE_ITEM.get();
        var line = ROPEWAY_STATION_ITEM.get();
        var bearing = PRECISION_BEARING.get();
        var chamber = CRYSTAL_RETORT_ITEM.get();
        var circuit = CONTROL_CIRCUIT.get();
        var casing = MACHINE_CASING.get();
        var crusher = ORE_CRUSHER_ITEM.get();
        var sieve = RIFFLE_TABLE_ITEM.get();
        var turbine = EXHAUST_TURBINE_ITEM.get();
        var mergeGate = MERGE_GATE_ITEM.get();
        return List.of(
                new Track("power", List.of(
                        job(PRESSED, press, Items.IRON_INGOT, press, IRON_PLATE.get()),
                        job(WATER, pump, WATER_WHEEL_ITEM.get(), pump, pipe),
                        job(STEAM, boiler, Items.COAL, boiler, cable),
                        job(ETCHED, cell, Items.AMETHYST_SHARD, cell, ETCHED_CRYSTAL.get()))),
                new Track("metals", List.of(
                        job(MINE, mine, GEOLOGIC_SAMPLER.get(), mine, Items.RAW_IRON),
                        job(CRUSHED, crusher, Items.RAW_IRON, crusher, CRUSHED_IRON.get()),
                        job(WASHED, sieve, CRUSHED_IRON.get(), sieve, Items.IRON_NUGGET),
                        job(CAST, furnace, Items.RAW_IRON, furnace, Items.IRON_INGOT),
                        job(INGOT, assembler, Items.COPPER_NUGGET, assembler, Items.COPPER_INGOT))),
                new Track("parts", List.of(
                        job(STEEL, steel, IRON_PLATE.get(), steel, STEEL_PLATE.get()),
                        job(STEELWORKS, BLAST_STOVE_ITEM.get(), IRON_PLATE.get(), furnace, STEEL_PLATE.get()),
                        job(BELTS, belt, SHAFT_ITEM.get(), jig, belt),
                        job(CABLE, cable, Items.COPPER_INGOT, jig, cable),
                        job(PIPE, pipe, Items.GLASS, jig, pipe))),
                new Track("precision", List.of(
                        job(BEARING, bearing, COPPER_STRIP.get(), jig, bearing),
                        job(SILICA, chamber, Items.SAND, chamber, SILICA_PLATE.get()),
                        job(CIRCUIT, circuit, SILICA_PLATE.get(), jig, circuit),
                        job(CASING, casing, STEEL_PLATE.get(), jig, casing),
                        job(MACHINERY, jig, casing, jig, press))),
                new Track("distribution", List.of(
                        job(TURBINE, turbine, IMPULSE_TURBINE_ITEM.get(), turbine, cable),
                        job(MERGE, mergeGate, belt, mergeGate, belt),
                        job(FREIGHT, line, Items.BARREL, line, Items.CHEST),
                        job(SORTED, FREIGHT_HUB_ITEM.get(), FREIGHT_HUB_ITEM.get(), FREIGHT_GALLERY_ITEM.get(), FREIGHT_GATE_ITEM.get()),
                        job(REPLICATED, BLUEPRINT_BENCH_ITEM.get(), SITE_CASE.get(), BLUEPRINT_BENCH_ITEM.get(), press))));
    }

}
