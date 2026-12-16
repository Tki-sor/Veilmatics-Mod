package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.*;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.jei.ProcessPreview.Switch;
import io.github.tki_sor.veilmatics.client.jei.ServiceTag.Route;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.client.process.Transmission;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import io.github.tki_sor.veilmatics.client.process.ElectrolysisChamber;
import io.github.tki_sor.veilmatics.client.process.ElectrolysisChamber.Product;
import net.minecraft.world.item.Items;

/// The door, tap and inspection cutaways are deliberately not ingredients. Dragging
/// the throughput arrow gives an exact stop on the same clock that drives the water line.
final class ElectrolysisPlate extends ProcessPlate {
    private static final int DOSE = ProcessWater.ELECTROLYSIS_MB;
    private static final List<ServiceTag> LINKS = List.of(Route.PIPE.at(49, 64), Route.SUPPLY.at(134, 23));
    private static final Component BATCH = Component.literal(EngineeringUnits.volume(DOSE));
    private static final Component[] LEVELS = java.util.stream.IntStream.rangeClosed(0, ProcessWater.BUCKET_MB / DOSE)
            .mapToObj(i -> Component.literal(EngineeringUnits.volume(i * DOSE))).toArray(Component[]::new);

    private record Speed(Component water, Component main, Component side, int generatorLoad) {
        static Speed at(MachineRecipe recipe, int ticks, int load) {
            var rate = ProcessStats.Rate.at(ticks, load);
            var products = recipe.outputs();
            return new Speed(Component.literal(rate.flow(DOSE)), Component.literal(rate.items(products.getFirst().count())),
                    products.size() < 2 ? DASH : Component.literal(rate.items(products.get(1).count())),
                    rate.suppliedBySteam(recipe.stats().joules()).loadPercent());
        }
    }

    private final Speed base, boosted, idle;
    private final Product product;
    private final Component perItem;

    ElectrolysisPlate(MachineRecipe recipe) {
        super(recipe, new Modes("regular", "fast"), new Track(137, 51, 33));
        base = Speed.at(recipe, stats.ticks(), 100);
        boosted = Speed.at(recipe, stats.fasterTicks(), 100);
        idle = Speed.at(recipe, stats.ticks(), 0);
        var main = recipe.outputs().getFirst();
        var item = main.alternatives().getFirst().asItem();
        product = item == ContentRegistry.ETCHED_CRYSTAL.get() ? Product.CRYSTAL
                : item == Items.COPPER_INGOT ? Product.COPPER : Product.IRON;
        perItem = Component.literal(stats.energyPerItem(main.count()));
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        int count = recipe.inputs().size() + recipe.kept().size();
        stock(builder, recipe, 35 - (count - 1) * 9 - 8, 28, 18);
        stack(builder, OUTPUT, recipe.outputs().getFirst(), 174, 40, text("cell.main"));
        if (recipe.outputs().size() == 2)
            stack(builder, OUTPUT, recipe.outputs().get(1), 174, 87, text("cell.side"));
        ProcessLayout.liquid(builder, recipe.liquids().getFirst(), bucket, "dose", 13, 67, 14, 28)
                .addRichTooltipCallback(ProcessLayout.hint(text("cell.supply", BATCH), text("cell.water")));
        builder.addSlot(CRAFTING_STATION, 44, 95).setSlotName(ProcessLayout.MODULE)
                .add(ContentRegistry.ARCANE_CHIP.get()).addRichTooltipCallback(ProcessLayout.hint(text("cell.unlock")));
    }

    @Override List<CycleSection> sections() { return CycleSection.CELL; }
    @Override List<ServiceTag> tags() { return LINKS; }
    @Override int loadPercent() { return dry() ? 0 : super.loadPercent(); }

    private Speed current() { return stalled() ? idle : upgraded() ? boosted : base; }

    @Override void follow(ServiceTag tag) {
        if (tag.route() == Route.SUPPLY) {
            int load = current().generatorLoad();
            MachineBook.open(tag.route().target, page -> page.preview().load(load, now()));
        } else super.follow(tag);
    }

    @Override Switch switchAt(double x, double y) {
        if (inside(x, y, 30, 62, 18, 18)) return Switch.CELL_BUCKET;
        if (inside(x, y, 137, 76, 20, 22)) return Switch.CELL_GATE;
        return Switch.NONE;
    }

    @Override boolean readout(double x, double y) {
        return inside(x, y, 72, 24, 56, 15) || inside(x, y, 8, 99, 33, 18)
                || inside(x, y, 81, 103, 39, 13) || inside(x, y, 150, 21, 50, 17)
                || inside(x, y, 157, 59, 42, 14) || inside(x, y, 151, 105, 49, 13);
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        boolean stopped = stalled();
        float time = stopped ? 0 : frame.phase();
        int available = portions() < 0 ? ProcessWater.CAPACITY_MB : DOSE * portions();
        int poured = stopped ? 0 : (int) (frame.ramp(0, .1) * DOSE);
        gauge(g, 13, 67, 28, available - poured, ProcessWater.CAPACITY_MB, DOSE);
        var flow = stopped ? Transmission.Charge.EMPTY : Transmission.Charge.through(frame.ramp(0, .10), 39, 12);
        flow.across(g, 27, 81, 39, 0);
        Transmission.collar(g, 31, 81);
        Transmission.collar(g, 62, 81);
        lever(g, 32, 64, portions() >= 0, highlighting(Switch.CELL_BUCKET));
        var water = portions() < 0 ? BATCH : LEVELS[portions()];
        ProcessArt.text(g, perMinute() ? current().water : water, 23, 104, 35, dry() ? RED : WATER);

        int ticks = upgraded() ? stats.fasterTicks() : stats.ticks();
        Transmission.belt(g, 10, 48, 52, Math.round(time * ticks), false);
        if (time > .1 && time < .22) {
            int x = 10 + Math.round(45 * frame.ramp(.10, .22));
            g.fill(x, 44, x + 8, 48, 0xFF804733);
            g.fill(x + 1, 44, x + 7, 46, GOLD);
        }
        if (!recipe.kept().isEmpty()) {
            int x = 35 + 9 * (recipe.inputs().size() + recipe.kept().size() - 1);
            g.fill(x - 6, 45, x + 6, 46, MINT);
        }
        electric(g, 76, 28, 48, stopped ? ZERO : rates().power(), false);
        ElectrolysisChamber.draw(g, time, !stopped, product, !dry());
        g.fill(80, 104, 120, 115, INK);
        ProcessArt.text(g, perItem, 100, 106, 37, SILVER);
        arrow(g, 137, 45, time, false);
        ProcessArt.text(g, stopped ? text(dry() ? "cell.dry" : "cell.jam") : rates().duration(),
                174, 26, 46, stopped ? RED : PAPER);
        // Both depots must have space. Leave the individual JEI slot unobscured.
        boolean jam = super.loadPercent() == 0;
        int signal = jam ? RED : time >= .77 ? MINT : 0xFF506C70;
        g.fill(140, 60, 143, 79, INK);
        g.fill(141, 60, 142, 79, signal);
        lever(g, 139, 80, jam, highlighting(Switch.CELL_GATE));
        if (recipe.outputs().size() > 1) {
            g.fill(153, 85, 170, 88, INK);
            g.fill(153, 86, 170, 87, signal);
            g.fill(170, 82, 194, 84, signal);
            g.fill(170, 104, 194, 106, signal);
            if (perMinute()) ProcessArt.text(g, current().side, 177, 109, 44, SILVER);
        }
        if (perMinute()) ProcessArt.text(g, current().main, 177, 63, 44, MINT);
        else if (portions() >= 0)
            ProcessArt.text(g, text("cell.portions", portions()), 178, 63, 44, dry() ? RED : WATER);
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        if (switchAt(x, y) == Switch.CELL_BUCKET) {
            tip.add(text(portions() < 0 ? "cell.limit" : "cell.restore"));
            tip.add(text("cell.water"));
        } else if (switchAt(x, y) == Switch.CELL_GATE) {
            tip.add(text(super.loadPercent() == 0 ? "cell.clear" : "cell.block"));
            tip.add(text("cell.interlock"));
        }
    }

    @Override void describeMode(ITooltipBuilder tip, boolean fast, Ratings readings) {
        tip.add(text("cell.comparison", readings.power(), readings.duration(), perItem));
        tip.add(text("cell.rate", (fast ? boosted : base).main, (fast ? boosted : base).water));
        if (fast) tip.add(text("cell.unlock"));
    }

    @Override void describeMeasure(ITooltipBuilder tip) {
        tip.add(text("cell.comparison", stalled() ? ZERO : rates().power(), rates().duration(), perItem));
        tip.add(text("cell.rate", current().main, current().water));
        tip.add(text("plate.measure"));
    }
}
