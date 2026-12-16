package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.card;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.server.JigTableEntity.WORK_J;
import static mezz.jei.api.recipe.RecipeIngredientRole.CRAFTING_STATION;
import static mezz.jei.api.recipe.RecipeIngredientRole.INPUT;
import static mezz.jei.api.recipe.RecipeIngredientRole.OUTPUT;

import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.client.process.Transmission;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.DieRun;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/// Replay the recorded three-belt order, including the two deliberate
/// interruptions. The user can inspect each bottleneck and watch its repair.
/// The shelf and the offcut tray are NOT recipe yields.
final class FollowerPlate extends ProcessPlate {
    private static final int GLASS = 3, BIN = 4;
    private static final int COPPER = 0xFF955032, PINE = 0xFF21605A;
    private static final String[] LINK = {"nose", "path", "die", "drum", "ticket"};
    private static final Component RESUME = text("follower.resume");
    private static final Component[] JUMP = {text("follower.glass"), text("follower.stow")};
    private static final Component BIN_LABEL = text("follower.bin");
    private static final Component[] CHARGE = {
            Component.literal("0 J"), Component.literal("500 J"), Component.literal("1 kJ"),
            Component.literal("1.5 kJ"), Component.literal("2 kJ")
    };

    static MachineRecipe recipe() {
        return card(Machine.WAREHOUSING, "die_follower", "follower.title",
                List.of(stack(Port.LEFT, Items.COPPER_INGOT, 7), stack(Port.TOP, Items.GLASS, 2),
                        stack(Port.RIGHT, IRON_PLATE.get(), 3), stack(Port.BOTTOM, Items.IRON_INGOT, 2)),
                List.of(stack(Port.LEFT, DEMAND_FEEDER_ITEM.get(), 1), stack(Port.REAR, BELT_ITEM.get(), 3),
                        stack(Port.FRONT, JIG_TABLE_ITEM.get(), 1), stack(Port.RIGHT, DIE_DRUM_ITEM.get(), 1),
                        stack(Port.TOP, SITE_DOCKET.get(), 1)),
                List.of(stack(Port.FRONT, FLUID_PIPE_ITEM.get(), 16), stack(Port.FRONT, POWER_CABLE_ITEM.get(), 8),
                        stack(Port.FRONT, SHAFT_ITEM.get(), 4)),
                new ProcessStats(ProcessStats.Power.GRID_IN, 4 * WORK_J, DieRun.TICKS, 0),
                text("follower.task"), text("follower.trial"));
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        for (int i = 0; i < LINK.length; i++)
            builder.addSlot(CRAFTING_STATION, 5 + 20 * i, 22).addItemStacks(recipe.kept().get(i).displayStacks())
                    .addRichTooltipCallback(ProcessLayout.hint(text("follower." + LINK[i])));
        for (int i = 0; i < recipe.inputs().size(); i++)
            builder.addSlot(INPUT, 5 + 20 * i, 90).addItemStacks(recipe.inputs().get(i).displayStacks())
                    .addRichTooltipCallback(ProcessLayout.hint(text("follower.stock")));
        for (int i = 0; i < recipe.outputs().size(); i++)
            builder.addSlot(OUTPUT, 137, 41 + 23 * i).addItemStacks(recipe.outputs().get(i).displayStacks())
                    .addRichTooltipCallback(ProcessLayout.hint(summary(i)));
    }

    private final ItemStack[] parts = {
            new ItemStack(Items.COPPER_INGOT), new ItemStack(Items.GLASS),
            IRON_PLATE.get().getDefaultInstance(), new ItemStack(Items.IRON_INGOT)
    };

    FollowerPlate(MachineRecipe recipe) { super(recipe, null, new Track(8, 116, 188)); }

    @Override int keyAt(double x, double y) {
        if (x >= 154 && x < 201 && y >= 38 && y < 107) return (int) (y - 38) / 23;
        if (x >= 86 && x < 128 && y >= 87 && y < 110) return y < 99 ? GLASS : BIN;
        return -1;
    }

    private boolean repair(int key) {
        return preview().paused() && DieRun.at(preview().frame(now()).phase()).fault() == key;
    }

    @Override void pressKey(int key) {
        if (key < 0 || key > BIN) return;
        if (key >= GLASS && repair(key)) {
            preview().seek(DieRun.fractionAfter(key), now());
            preview().togglePause(now());
        } else {
            preview().seek(DieRun.fractionAt(key), now());
            if (key < GLASS) preview().togglePause(now());
        }
    }

    @Override Component stage(double phase) {
        var frame = DieRun.at(phase);
        return switch (frame.fault()) {
            case GLASS -> text("follower.starved");
            case BIN -> text("follower.stranded");
            default -> text("follower.line", frame.row() + 1, frame.here(), frame.target());
        };
    }

    private static Component summary(int i) {
        return text("follower.summary", DieRun.opening(i), DieRun.goal(i), DieRun.gross(i), DieRun.extra(i));
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        int key = keyAt(x, y);
        if (key == GLASS || key == BIN) {
            tip.add(text(key == GLASS ? "follower.glass_hint" : "follower.stow_hint"));
            tip.add(text(repair(key) ? "follower.fix" : "follower.inspect"));
        } else if (key >= 0) {
            tip.add(summary(key));
            tip.add(text("follower.play", key + 1));
        } else {
            tip.add(text("follower.trial"));
            tip.add(text("follower.total", EngineeringUnits.energy(4L * WORK_J)));
        }
    }

    private void part(GuiGraphicsExtractor g, int index, float x, float y, float size) {
        if (index < 0) return;
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(x - size / 2, y - size / 2);
        pose.scale(size / 16);
        g.item(parts[index], 0, 0);
        pose.popMatrix();
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        var run = DieRun.at(frame.phase());
        // ProcessLayout already painted the paper below JEI’s ingredient layer.
        var charge = run.charge();
        ProcessArt.text(g, CHARGE[charge], 116, 25, 23, charge == 0 ? SILVER : GOLD);
        for (int i = 0; i < 4; i++) {
            g.fill(106 + 5*i, 35, 110 + 5*i, 37, charge > i ? GOLD : 0xFF354F5B);
            g.fill(81 + 9*i, 81, 86 + 9*i, 83, charge > i ? MINT : INK);
        }
        // Three physical pitches. Each part is drawn either in transit
        // or in its seat, never duplicated on both sides of the hand-off.
        Transmission.belt(g, 15, 66, 57, (int) run.tick(), false);
        for (int i = 0; i < 3; i++) {
            if (run.lane(i) < 0) continue;
            part(g, run.lane(i), 14 + run.along(i) * 56, 59, 14);
        }
        int jaw = Math.round(9 * run.pull());
        g.fill(11 + jaw, 53, 15 + jaw, 66, 0xFF4E6172);
        g.fill(11 + jaw, 53, 15 + jaw, 55, 0xFFFFBB69);
        g.fill(14 + jaw, 55, 15 + jaw, 66, 0xFFA9623F);
        g.fill(5, 63, 12, 65, run.fault() == GLASS ? RED : MINT);
        if (run.fault() == GLASS) {
            g.fill(94, 50, 107, 64, 0xFF8A4733);
            g.fill(95, 51, 106, 63, INK);
            g.fill(23, 107, 42, 109, RED);
        }
        for (int i = 0; i < 6; i++) {
            int count = run.stock(i);
            if (count <= 0) continue;
            int x = 86 + i % 3 * 14, y = 57 + i / 3 * 15;
            part(g, run.part(i), x, y, 13);
            g.fill(x-5, y+5, x-1, y+6, MINT);
            if (count > 1) g.fill(x+1, y+5, x+5, y+6, GOLD);
        }
        int ram = 45 + Math.round(19 * run.ram());
        g.fill(88, 47, 92, ram + 1, 0xFF738797);
        g.fill(108, 47, 112, ram + 1, 0xFF738797);
        g.fill(79, ram, 121, ram+4, 0xFF7D462C);
        g.fill(80, ram, 120, ram+1, 0xFFFDE1A0);
        g.fill(80, ram+1, 120, ram+3, 0xFFC68449);
        g.fill(96, ram+1, 104, ram+3, charge > 0 ? MINT : INK);

        ProcessArt.text(g, BIN_LABEL, 167, 26, 61, INK);
        for (int i = 0; i < 3; i++) {
            int y = 39 + 23 * i;
            boolean active = run.row() == i;
            if (overKey(i)) g.fill(155, y, 199, y+21, 0xFFFFE0A4);
            if (active) {
                g.fill(132, y, 135, y+20, PINE);
                g.fill(156, y+18, 156 + 42 * run.here() / run.target(), y + 19, PINE);
            }
            ProcessArt.text(g, Component.literal(run.shelf(i) + "/" + DieRun.goal(i)), 176, y+1, 41,
                    run.shelf(i) == DieRun.goal(i) ? PINE : INK);
            if (run.over(i) > 0) {
                boolean stuck = active && run.fault() == BIN;
                ProcessArt.text(g, text(stuck ? "follower.hold" : "follower.plus", run.over(i)), 176,
                        y+10, 41, stuck ? 0xFFA42F16 : COPPER);
            }
        }
        for (int i = 0; i < 2; i++) {
            int y = 87 + 12 * i, key = GLASS + i;
            boolean fix = repair(key);
            if (fix || overKey(key)) g.fill(86, y, 128, y+11, fix ? PINE : 0xFF624938);
            ProcessArt.text(g, fix ? RESUME : JUMP[i], 107, y+1, 40, fix ? PAPER : SILVER);
        }

        int mark = 8 + Math.round(188 * frame.phase());
        if (mark > 8) g.fill(8, 115, mark, 117, MINT);
        for (int i = 0; i < 5; i++) {
            int x = 8 + (int)Math.round(188 * DieRun.fractionAt(i));
            g.fill(x, 113, x+1, 119, i < 3 ? SILVER : RED);
        }
        g.fill(mark-1, 112, mark+2, 120, PAPER);
    }
}
