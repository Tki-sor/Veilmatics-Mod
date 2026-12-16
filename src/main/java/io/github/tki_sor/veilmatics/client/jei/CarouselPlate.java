package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.retained;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.GOLD;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.MINT;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.PAPER;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.SILVER;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.MoonBench;
import io.github.tki_sor.veilmatics.simulation.PhaseWheel;
import io.github.tki_sor.veilmatics.simulation.MoonCycle;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/// A cutaway night shift with an independent redstone hold. The ring hand is a
/// playhead, not delivered power. The centre counts both sockets and actual
/// energy, including the half-spent cell already in the generator.
final class CarouselPlate extends ProcessPlate {
    private static final int COUNT = 0, HOLD = 1, JUMP = 2, LENS = 3;
    private static final int MOON = 0xffcbbaff, STEEL = 0xff85a8ab, RED = 0xffff8262;
    private static final int X = 101, Y = 70, R = 26;
    private static final int FULL = PhaseWheel.SEATS;
    private int lastEnergy = -1;
    private Component energy = Component.empty();
    private static final Component[][] TALLY = new Component[FULL+1][FULL+1];
    private static final Component[] FIT = new Component[FULL+1];
    private static final Component[][] CLOCK = new Component[3][FULL+1];
    private static final Component STOP = text("luna.lock"), FREE = text("luna.run");
    static {
        for (int i = 0; i <= FULL; i++) {
            for (int full = 0; full <= i; full++) TALLY[i][full] = Component.literal(full + "/" + i);
            FIT[i] = Component.literal("×" + i);
            CLOCK[0][i] = duration(MoonBench.dawn(i));
            CLOCK[1][i] = duration(MoonBench.discharge(i, false));
            CLOCK[2][i] = duration(MoonBench.discharge(i, true));
        }
    }

    private static Component duration(int ticks) {
        return Component.literal(EngineeringUnits.duration(Electrical.seconds(ticks)));
    }

    private static Component power(boolean high) {
        return Component.literal(EngineeringUnits.power(MoonBench.watts(high)));
    }

    CarouselPlate(MachineRecipe recipe) {
        super(recipe, new Modes(power(false), power(true)), new Dial(X, Y, 49), MoonBench.duration(FULL, true));
    }

    static MachineRecipe card() {
        return MachineRecipes.card(Machine.LUNAR, "carousel", "luna.carousel", List.of(),
                List.of(stack(Port.LEFT, ContentRegistry.MOON_INFUSER_ITEM.get(), 1),
                        stack(Port.BOTTOM, ContentRegistry.MOON_CAROUSEL_ITEM.get(), 1),
                        stack(Port.RIGHT, ContentRegistry.MOON_CELL_GENERATOR_ITEM.get(), 1),
                        stack(Port.TOP, ContentRegistry.MOON_CELL.get(), 1)),
                List.of(), ProcessStats.unpowered(MoonBench.duration(FULL, false)), text("luna.join"),
                text("luna.turn"), text("luna.tap"));
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        retained(builder, recipe.kept().get(0), 18,42,text("luna.shoe"));
        retained(builder, recipe.kept().get(1), 18,67,text("luna.turn"));
        retained(builder, recipe.kept().get(2), 168,42,text("luna.socket"));
        retained(builder, recipe.kept().get(3), 168,67,text("luna.loop"));
        builder.addInvisibleIngredients(mezz.jei.api.recipe.RecipeIngredientRole.CRAFTING_STATION)
                .addItemStacks(List.of(ContentRegistry.CHARGED_MOON_CELL.get().getDefaultInstance()));
    }

    private int count() { return preview().setting(COUNT, FULL); }
    private boolean held() { return preview().setting(HOLD,0) > 0; }
    private int span() { return MoonBench.duration(count(), upgraded()); }
    private double stop() { return MoonBench.dawn(count()) + PhaseWheel.RATCHET_TICKS; }
    private double cursor(double phase) { return held() ? stop() : phase * span(); }
    private MoonBench.State read(double phase) {
        return MoonBench.read(count(), upgraded(), (int)cursor(phase));
    }

    @Override int keyAt(double x, double y) {
        if (y >= 94 && y < 115) {
            if (x >= 6 && x < 47) return COUNT;
            if (x >= 155 && x < 196) return HOLD;
        }
        if (y > 19 && y < 36 && x >= 4 && x < 25) return LENS;
        return Math.hypot(x-X, y-Y) <= 16 ? JUMP : -1;
    }

    private void move(double tick, boolean run) {
        long time = now();
        preview().cycleTicks(span(), time);
        preview().seek(tick/span(), time);
        if (run) preview().togglePause(time);
        if (held()) preview().load(0, time);
    }

    @Override void selectUpgrade(boolean advanced) {
        var page = preview();
        int sunrise = MoonBench.dawn(count());
        double tick = cursor(page.frame(now()).phase());
        boolean run = !page.paused();
        if (tick > sunrise) {
            // Keep the same expended fraction on a speed change.
            tick = sunrise + Math.min(tick - sunrise, MoonBench.discharge(count(), upgraded()))
                    * MoonBench.watts(upgraded()) / MoonBench.watts(advanced);
        }
        super.selectUpgrade(advanced);
        move(held() ? stop() : tick, run);
    }

    @Override void pressKey(int key) {
        switch (key) {
            case LENS -> MachineBook.open(Machine.LUNAR.recipeId("periscope"));
            case COUNT -> {
                preview().settingAt(COUNT, count() % FULL + 1);
                move(held() ? stop() : 0, !held());
            }
            case HOLD -> {
                preview().settingAt(HOLD,held() ? 0 : 1);
                move(stop(), !held());
            }
            case JUMP -> {
                boolean morning = held() || !read(preview().frame(now()).phase()).night();
                preview().settingAt(HOLD,0);
                move(morning ? 0 : stop(), true);
            }
            default -> {}
        }
    }

    private static int dx(double turn, int r) { return X + (int)Math.round(r*Math.sin(turn*Math.TAU)); }
    private static int dy(double turn, int r) { return Y - (int)Math.round(r*Math.cos(turn*Math.TAU)); }

    @Override Component stage(double phase) {
        if (held()) return text("luna.held");
        var p = read(phase);
        return text(p.night() ? "luna.wind" : p.remainingJ() > 0 ? "luna.deliver" : "luna.empty");
    }

    @Override Component displayTitle() { return held() ? text("luna.held") : super.displayTitle(); }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        double tick = cursor(frame.phase()), hand = tick/span(), dawn = (double)MoonBench.dawn(count())/span();
        var p = read(frame.phase());
        int lit = p.night() ? MOON : held() ? RED : GOLD;
        // One turn is the illustrated night followed by a day shift at the chosen load.
        for (int i = 0; i < 60; i++) {
            double t = (double)i/60;
            int x = dx(t,43), y = dy(t,43);
            int color = t > hand ? (t < dawn ? 0xff544f7d : 0xff6c483a) : (t < dawn ? MOON : GOLD);
            g.fill(x-1,y-1,x+1,y+1,color);
        }
        int splitX = dx(dawn, 43), splitY = dy(dawn, 43);
        LensPlate.notch(g,splitX-2,splitY-2,5,5,RED);
        int tx = dx(hand,43), ty = dy(hand,43);
        g.fill(tx-2,ty-2,tx+3,ty+3,lit);
        g.fill(tx-1,ty-1,tx+2,ty+2,PAPER);
        double coast = p.coast(tick - Math.floor(tick));
        for (int i = 0; i < FULL; i++) {
            double turn = (i-coast)/FULL;
            int x = dx(turn,R),y = dy(turn,R);
            int tile = !PhaseWheel.occupied(p.wheel(),i) ? 0 : PhaseWheel.full(p.wheel(),i) ? 40 : 20;
            LensPlate.part(g,x-8,y-8,tile,74,17,17);
        }
        int total = p.remainingJ();
        if (total != lastEnergy) {
            energy = Component.literal(EngineeringUnits.energy(total));
            lastEnergy = total;
        }
        ProcessArt.text(g,TALLY[count()][PhaseWheel.charged(p.wheel())],X,Y-10,23,MOON);
        ProcessArt.text(g,energy,X,Y+2,28,lit);
        for (int i = 0; i < MoonCycle.CAPACITY; i++) {
            int x = 6 + i*5;
            g.fill(x,89,x+4,91,i < p.light() ? MOON : 0xff4a426a);
        }
        g.fill(156,89,196,91,0xff664130);
        int remaining = p.reserveJ() * 40 / Electrical.CELL_BATCH_J;
        if (remaining > 0) g.fill(156,89,156+remaining,91,GOLD);
        ProcessArt.text(g,CLOCK[0][count()],35,24,26,MOON);
        ProcessArt.text(g,CLOCK[upgraded() ? 2 : 1][count()],165,24,26,GOLD);
        ProcessArt.text(g,FIT[count()],32,100,21,overKey(COUNT) ? GOLD : PAPER);
        LensPlate.part(g,9,96,20,74,17,17);
        g.fill(159,99,163,110,held() ? RED : STEEL);
        g.fill(159,held() ? 99 : 107,166,held() ? 102 : 110,held() ? GOLD : MINT);
        ProcessArt.text(g,held() ? STOP : FREE,180,100,24,held() ? RED : MINT);
        if (overKey(JUMP)) LensPlate.notch(g,85,54,33,33,PAPER);
        if (overKey(LENS)) LensPlate.notch(g,4,20,20,16,GOLD);
        if (overKey(HOLD)) LensPlate.notch(g,155,94,41,21,GOLD);
        if (overKey(COUNT)) LensPlate.notch(g,6,94,41,21,GOLD);
    }

    @Override void describeMode(ITooltipBuilder tip, boolean fast, Ratings rates) {
        tip.add(text("luna.power",power(fast),duration(MoonBench.discharge(count(),fast))));
        tip.add(text("luna.peak", power(true)));
    }

    @Override Component inspectionLabel(double fraction) {
        return duration(read(fraction).elapsed());
    }

    @Override void describePosition(ITooltipBuilder tip, double phase) {
        var p = read(phase);
        tip.add(text("luna.stored", PhaseWheel.charged(p.wheel()), count(), EngineeringUnits.energy(p.reserveJ())));
        tip.add(text("luna.paid", EngineeringUnits.energy(p.paidJ())));
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        switch (keyAt(x,y)) {
            case LENS -> tip.add(text("luna.to_lens"));
            case COUNT -> {
                tip.add(text("luna.size", count(), EngineeringUnits.energy(count()*Electrical.CELL_BATCH_J)));
                tip.add(text("luna.change"));
            }
            case HOLD -> {
                tip.add(text(held() ? "luna.free" : "luna.hold"));
                tip.add(text("luna.lock_note"));
            }
            case JUMP -> tip.add(text(read(preview().frame(now()).phase()).night() ? "luna.dawn" : "luna.rewind"));
            default -> {
                tip.add(text(x < X ? "luna.wind_time" : "luna.draw_time",
                        x < X ? CLOCK[0][count()] : CLOCK[upgraded() ? 2 : 1][count()]));
                tip.add(text("luna.tap"));
            }
        }
    }
}
