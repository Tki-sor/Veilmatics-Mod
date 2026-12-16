package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.card;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.GOLD;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.INK;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.MINT;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.PAPER;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.RED;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.SILVER;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.WATER;
import static mezz.jei.api.recipe.RecipeIngredientRole.CRAFTING_STATION;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.simulation.CamScore;
import io.github.tki_sor.veilmatics.simulation.DoseRegister;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import io.github.tki_sor.veilmatics.simulation.RelayGear;
import io.github.tki_sor.veilmatics.simulation.ShuttleTrial;
import io.github.tki_sor.veilmatics.simulation.ShuttleTrial.Sample;
import java.util.List;
import java.util.stream.IntStream;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/// Three devices on one timebase. Drag across the eight dogs to cut a program.
/// The red trace is a real contact, the two coloured traces are material receipts:
/// the pilot can change twice without the second receiver seeing any water.
final class ShuttlePlate extends ProcessPlate {
    private static final int PUMP = 1, METER = 2, LINK = 3, HOME = 4, A = 5, B = 6;
    private static final int START = CamScore.SHUTTLE.word() & 255;
    private static final Identifier PARTS = ProcessArt.texture("float_parts");
    private static final Component[] LEVELS = IntStream.rangeClosed(0, ProcessWater.RESERVE_MB / RelayGear.TRIM.packetMb)
            .mapToObj(i -> Component.literal(EngineeringUnits.volume(i * RelayGear.TRIM.packetMb))).toArray(Component[]::new);
    private static final Component FIRST = Component.literal("A"), SECOND = Component.literal("B");
    private ShuttleTrial trial;
    private RelayStrip strip;
    private Component rate, work;
    private int lastDog;
    private boolean raising;

    static MachineRecipe lesson() {
        return card(Machine.INTERLOCK, "shuttle", "shuttle.title", List.of(),
                List.of(stack(Port.REAR, ContentRegistry.RELAY_PUMP_ITEM.get(), 1),
                        stack(Port.LEFT, ContentRegistry.FLUID_PIPE_ITEM.get(), 1),
                        stack(Port.FRONT, ContentRegistry.DOSE_METER_ITEM.get(), 1),
                        stack(Port.TOP, ContentRegistry.CAM_DRUM_ITEM.get(), 1),
                        stack(Port.RIGHT, ContentRegistry.SHUTTLE_VALVE_ITEM.get(), 1),
                        stack(Port.BOTTOM, ContentRegistry.SURGE_TANK_ITEM.get(), 3)),
                List.of(), ProcessStats.unpowered(new ShuttleTrial(RelayGear.BOOST,
                        DoseRegister.Scale.BUCKET, START, false).ticks()),
                text("shuttle.guide"), text("shuttle.marks"));
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        String[] parts = {"pump", "line", "meter", "drum", "body", "tanks"};
        for (int i = 0; i < parts.length; i++) {
            builder.addSlot(CRAFTING_STATION, 5 + 23 * i, 23).addItemStacks(recipe.kept().get(i).displayStacks())
                    .addRichTooltipCallback(ProcessLayout.hint(text("shuttle.fit." + parts[i])));
        }
    }

    ShuttlePlate(MachineRecipe recipe) {
        super(recipe, new Modes(text("shuttle.first"), text("shuttle.second")), RelayStrip.REEL);
    }

    private static Component amount(int mb) { return LEVELS[mb / RelayGear.TRIM.packetMb]; }

    private ShuttleTrial rig() {
        var gear = RelayGear.at(preview().setting(0, RelayGear.BOOST.ordinal()));
        var scale = DoseRegister.Scale.of(preview().setting(1, DoseRegister.Scale.BUCKET.millibuckets));
        int dogs = preview().setting(2, START);
        if (trial == null || trial.gear() != gear || trial.dose() != scale || trial.pegs() != dogs
                || trial.reversed() != upgraded()) {
            trial = new ShuttleTrial(gear, scale, dogs, upgraded());
            preview().cycleTicks(trial.ticks(), now());
            rate = Component.literal(EngineeringUnits.flow(gear.rateMb));
            work = Component.literal(EngineeringUnits.energy(trial.at(1).workJ()));
            strip = new RelayStrip(trial.ticks(), tick -> {
                Sample at = trial.tick(tick);
                Sample was = trial.tick(tick - 4);
                return (at.contact() ? 4 : 0) | (at.firstMb() > was.firstMb() ? 1 : 0)
                        | (at.secondMb() > was.secondMb() ? 2 : 0);
            });
        }
        return trial;
    }

    private static int dog(double x) { return Math.clamp((int)((x - 87) / 6), 0, CamScore.STEPS - 1); }

    @Override boolean regulator(double x, double y) {
        return x >= 83 && x < 139 && y >= 42 && y < 59;
    }

    @Override void beginAdjust(double x, double y) {
        lastDog = dog(x);
        raising = (rig().pegs() & (1 << lastDog)) == 0;
        adjust(x, y);
    }

    @Override void adjust(double x, double y) {
        if (!regulator(x, y)) return;
        int end = dog(x), word = rig().pegs();
        // Large UI scales and fast swipes often skip a tooth between mouse events.
        for (int i = Math.min(lastDog, end); i <= Math.max(lastDog, end); i++)
            word = raising ? word | (1 << i) : word & ~(1 << i);
        lastDog = end;
        if (trial.pegs() != word) {
            preview().settingAt(2, word);
            rig();
        }
    }

    @Override int keyAt(double x, double y) {
        if (x >= 141 && x < 203 && y >= 20 && y < 94) return y < 57 ? A : B;
        if (y < 42 || y >= 95 || x < 1 || x >= 141 || regulator(x, y)) return -1;
        if (x < 44) return PUMP;
        if (x < 83) return METER;
        return y >= 81 ? HOME : LINK;
    }

    @Override void pressKey(int key) {
        var tape = rig();
        switch (key) {
            case PUMP -> preview().settingAt(0, tape.gear().next().ordinal());
            case METER -> preview().settingAt(1, tape.dose().next().millibuckets);
            case LINK -> preview().seek(tape.phase(tape.nextEdge(tape.at(preview().frame(now()).phase()).tick())), now());
            case A, B -> preview().seek(1, now());
            case HOME -> {
                preview().settingAt(0, RelayGear.BOOST.ordinal());
                preview().settingAt(1, DoseRegister.Scale.BUCKET.millibuckets);
                preview().settingAt(2, START);
                selectUpgrade(false);
                preview().seek(0, now());
                preview().togglePause(now());
            }
        }
        rig();
    }

    /// The last second is a stationary inspection dwell. Don't charge that second to
    /// the pump or report it as production time when the playhead reaches the stop.
    @Override Component inspectionLabel(double phase) {
        var tape = rig();
        double activeTicks = Math.min(phase * tape.ticks(), tape.stop());
        return Component.literal(EngineeringUnits.duration(activeTicks / Electrical.TICKS_PER_SECOND));
    }

    @Override Component stage(double phase) {
        var tape = rig();
        var s = tape.at(phase);
        if (s.tick() >= tape.stop() + RelayGear.TICKS) return text("shuttle.done");
        if (s.pilot() != s.shifted()) return text("shuttle.move");
        if (s.contact()) return text("shuttle.pulse");
        return text("shuttle.next", s.shifted() == tape.reversed() ? FIRST : SECOND);
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        var tape = rig();
        var s = tape.at(frame.phase());
        float turn = Math.min(frame.phase() * tape.ticks(), tape.stop()) / RelayGear.TICKS;
        int angle = (int) (turn * (2 << tape.gear().ordinal())) & 7;
        wheel(g, 7, angle);
        wheel(g, 24, (2 - angle) & 7);
        dial(g, s);
        drum(g, s);
        // Never send a visual packet along a newly selected route until a stroke actually paid it.
        Sample previous = tape.tick(s.tick() - 5);
        boolean feedingA = s.firstMb() > previous.firstMb();
        boolean feedingB = s.secondMb() > previous.secondMb();
        plunger(g, s, feedingA, feedingB);
        reservoir(g, 21, s.firstMb(), feedingA, true);
        reservoir(g, 58, s.secondMb(), feedingB, false);
        ProcessArt.text(g, rate, 22, 83, 35, overKey(PUMP) ? GOLD : WATER);
        ProcessArt.text(g, amount(tape.dose().millibuckets), 63, 83, 37, overKey(METER) ? GOLD : PAPER);
        boolean done = s.tick() >= tape.stop();
        ProcessArt.sprite(g, 87, 82, done ? 12 : 36, 0, 10, 10);
        ProcessArt.text(g, done ? work : amount(s.stockMb()), 116, 83, 37, done || overKey(HOME) ? GOLD : SILVER);
        strip.draw(g, frame.phase(), preview().paused());
    }

    private static void wheel(GuiGraphicsExtractor g, int x, int frame) {
        g.blit(GuiPipeline.TEXTURED, PARTS, x, 56, 16 * frame, 0, 15, 15, 128, 64);
    }

    private void dial(GuiGraphicsExtractor g, Sample s) {
        double angle = Math.PI * (.75 + 1.5 * s.remainder() / trial.dose().millibuckets);
        double dx = Math.cos(angle), dy = Math.sin(angle);
        for (int j = 2; j <= 8; j++) {
            int x = 62 + (int)Math.round(j * dx), y = 62 + (int)Math.round(j * dy);
            g.fill(x, y, x + 1, y + 1, GOLD);
        }
        g.fill(61, 61, 64, 64, 0xffc36e3e);
        g.fill(62, 61, 63, 62, PAPER);
        if (s.contact()) {
            g.fill(73, 46, 77, 49, RED);
            g.fill(77, 52, 84, 53, RED);
        }
        if (overKey(METER)) g.fill(48, 79, 79, 80, GOLD);
        if (overKey(PUMP)) g.fill(4, 79, 41, 80, GOLD);
        if (overKey(HOME)) g.fill(85, 92, 136, 93, GOLD);
    }

    private void drum(GuiGraphicsExtractor g, Sample s) {
        for (int i = 0; i < CamScore.STEPS; i++) {
            int x = 87 + i * 6;
            boolean up = (trial.pegs() & 1 << i) != 0;
            int y = up ? 46 : 52;
            g.fill(x, y, x + 5, y + 4, up ? 0xff226d67 : 0xff8d4b2e);
            g.fill(x, y, x + 5, y + 2, up ? MINT : GOLD);
            if (s.step() == i) g.fill(x, 43, x + 5, 45, PAPER);
        }
        if (s.pilot()) g.fill(108, 58, 113, 61, MINT);
    }

    private void plunger(GuiGraphicsExtractor g, Sample s, boolean feedA, boolean feedB) {
        boolean a = s.shifted() == trial.reversed();
        // Brass shuttle opens one passage only. The moving dog and the volume tape
        // are independent: the previous stroke may be visible while the next is armed.
        int seat = a ? 64 : 71;
        g.fill(96, 68, 110, 71, (feedA || feedB) ? WATER : 0xff20506a);
        g.fill(107, a ? 64 : 68, 111, a ? 70 : 74, 0xff359dc0);
        g.fill(110, seat, 124, seat + 3, a ? MINT : GOLD);
        int collar = a ? 71 : 64;
        g.fill(114, collar, 124, collar + 3, 0xff8b5137);
        g.fill(113, collar - 1, 116, collar + 4, GOLD);
        g.fill(113, collar - 1, 114, collar + 3, PAPER);
        if (overKey(LINK)) g.fill(91, 59, 131, 60, GOLD);
        if (feedA || feedB) {
            g.fill(0, 64, 3, 67, WATER);
            g.fill(45, 64, 48, 67, WATER);
            g.fill(81, 64, 86, 67, WATER);
        }
        if (feedA) {
            g.fill(134, 64, 145, 67, WATER);
            g.fill(142, 38, 145, 65, WATER);
            g.fill(145, 38, 150, 41, WATER);
        }
        if (feedB) g.fill(134, 78, 150, 81, WATER);
    }

    private void reservoir(GuiGraphicsExtractor g, int y, int mb, boolean live, boolean first) {
        int tint = first ? MINT : GOLD;
        int bottom = y + 29;
        int surface = bottom - Math.ceilDiv(mb * 24, ProcessWater.RESERVE_MB);
        if (mb > 0) {
            g.fill(158, surface, 195, bottom, 0xff23668c);
            g.fill(158, surface, 195, surface + 1, live ? PAPER : WATER);
            if (live) g.fill(160, surface - 1, 167, surface, WATER);
        }
        g.fill(158, y + 6, 159, y + 26, 0x705a96ad);
        g.fill(161, y + 9, 193, y + 22, 0xbe07161f);
        ProcessArt.text(g, amount(mb), 177, y + 11, 31, PAPER);
        ProcessArt.text(g, first ? FIRST : SECOND, 144, y + (first ? 3 : 26), 8, tint);
        if (overKey(first ? A : B) || live) g.fill(157, y + 32, 196, y + 33, tint);
    }

    @Override void describeMode(ITooltipBuilder tip, boolean reversed, Ratings ignored) {
        tip.add(text(reversed ? "shuttle.swap" : "shuttle.rest"));
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        var tape = rig();
        var s = tape.at(preview().frame(now()).phase());
        var last = tape.at(1);
        if (regulator(x, y) || adjusting()) {
            int tooth = adjusting() ? lastDog : dog(x);
            boolean up = (tape.pegs() & 1 << tooth) != 0;
            tip.add(text("shuttle.tooth", tooth + 1, up == tape.reversed() ? FIRST : SECOND));
            tip.add(text("shuttle.paint"));
            return;
        }
        switch (keyAt(x, y)) {
            case PUMP -> {
                tip.add(text("shuttle.speed", EngineeringUnits.power(tape.gear().powerW), amount(tape.gear().packetMb)));
                tip.add(text("shuttle.rate", EngineeringUnits.flow(tape.gear().next().rateMb)));
            }
            case METER -> {
                tip.add(text("shuttle.dial", amount(s.remainder()), amount(tape.dose().millibuckets), s.beats()));
                tip.add(text("shuttle.choose", amount(tape.dose().next().millibuckets)));
                if (last.beats() == 0) tip.add(text("shuttle.silent"));
                if (tape.gear().packetMb > tape.dose().millibuckets) tip.add(text("shuttle.echo"));
            }
            case LINK -> {
                tip.add(text("shuttle.gate", s.shifted() == upgraded() ? FIRST : SECOND));
                tip.add(text(tape.nextEdge(s.tick()) == tape.stop() ? "shuttle.fixed" : "shuttle.follow"));
            }
            case HOME -> {
                tip.add(text("shuttle.work", amount(s.stockMb()), EngineeringUnits.energy(s.workJ())));
                tip.add(text("shuttle.reset"));
            }
            case A, B -> {
                tip.add(text("shuttle.receipt", amount(last.firstMb()), amount(last.secondMb())));
                if (tape.gear().packetMb > tape.dose().millibuckets && tape.pegs() == START)
                    tip.add(text("shuttle.miss"));
                tip.add(text("shuttle.end", inspectionLabel(1),
                        EngineeringUnits.energy(last.workJ())));
            }
        }
    }
}
