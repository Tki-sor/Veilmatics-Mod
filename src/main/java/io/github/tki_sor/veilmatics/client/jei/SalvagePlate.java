package io.github.tki_sor.veilmatics.client.jei;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.CrusherGauge;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.server.SalvageBenchBlock;
import io.github.tki_sor.veilmatics.server.SalvageBenchBlock.Job;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import mezz.jei.api.gui.drawable.IDrawable;
import io.github.tki_sor.veilmatics.client.SalvageGauge;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.inside;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.INPUT;
import static mezz.jei.api.recipe.RecipeIngredientRole.OUTPUT;

final class SalvagePlate extends ProcessPlate {
    private final Job job;

    static final class Mark implements IDrawable {
        @Override public int getWidth() { return 16; }
        @Override public int getHeight() { return 16; }

        @Override public void draw(GuiGraphicsExtractor g, int x, int y) {
            g.fill(x + 1, y + 2, x + 15, y + 14, INK);
            g.fill(x + 2, y + 4, x + 14, y + 5, SILVER);
            g.fill(x + 2, y + 11, x + 14, y + 12, SILVER);
            g.fill(x + 3, y + 3, x + 5, y + 13, GOLD);
            g.fill(x + 11, y + 3, x + 13, y + 13, GOLD);
            g.fill(x + 6, y + 6, x + 10, y + 10, MINT);
        }
    }

    static List<MachineRecipe> jobs() {
        return Job.ALL.stream().map(j -> new MachineRecipe(Machine.SALVAGE.recipeId(j.page()),
                text("salvage.strip", j.machine().getDefaultInstance().getHoverName()),
                List.of(stack(Port.REAR, j.machine(), 1)),
                List.of(stack(Port.BOTTOM, ContentRegistry.SALVAGE_BENCH_ITEM.get(), 1)),
                List.of(stack(Port.FRONT, j.main(), j.mainCount), stack(Port.RIGHT, j.spare(), j.spareCount)),
                List.of(text("salvage.stock"), text("salvage.room")),
                new ProcessStats(ProcessStats.Power.GRID_IN, SalvageBenchBlock.WORK_J, SalvageBenchBlock.CYCLE, 0),
                List.of())).toList();
    }

    static void paint(GuiGraphicsExtractor g, MachineRecipe recipe) {
        CrusherGauge.base(g, true);
        CrusherGauge.socket(g, 10, 74, GOLD);
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        ProcessIndicators.stack(builder, INPUT, recipe.inputs().getFirst(), 10, 36);
        ProcessIndicators.retained(builder, recipe.kept().getFirst(), 10, 74, text("salvage.room"));
        for (int j = 0; j < 2; ++j)
            ProcessIndicators.stack(builder, OUTPUT, recipe.outputs().get(j), 177, 33 + j * 37);
    }

    SalvagePlate(MachineRecipe recipe) {
        super(recipe, null, new Track(75, 108, 68));
        var machine = recipe.inputs().getFirst().alternatives().getFirst().asItem();
        job = Job.ALL.stream().filter(candidate -> candidate.machine() == machine).findFirst().orElseThrow();
    }

    private int closed() { return preview().setting(0, 0); }

    private void gates(int mask) {
        preview().settingAt(0, mask);
        preview().load(mask == 0 ? 100 : 0, now());
    }

    void inspect(Role role) { gates(role == Role.PRODUCT ? 1 : role == Role.BYPRODUCT ? 2 : 0); }

    @Override int keyAt(double x, double y) {
        if (inside(x,y,136,30,28,21)) return 0;
        if (inside(x,y,136,67,28,21)) return 1;
        return -1;
    }

    @Override void pressKey(int key) {
        if (key == 0 || key == 1) gates(closed() ^ (1 << key));
    }

    @Override Component stage(double p) {
        return text(p < .2 ? "salvage.receive" : p < .45 ? "salvage.clamp" : p < 5d / 6 ? "salvage.split" : "salvage.take");
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        int key = keyAt(x,y);
        if (key >= 0) {
            tip.add(text((closed() & 1 << key) == 0 ? "crusher.close" : "crusher.open"));
            tip.add(text("salvage.room"));
        }
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        float phase = stalled() ? 0 : frame.phase();
        SalvageGauge.drawBench(g, job, phase, closed());
        ProcessArt.text(g, stalled() ? text("crusher.held") : rates().power(), 42, 104, 48, stalled() ? RED : GOLD);
        ProcessArt.text(g, rates().duration(), 172, 104, 46, PAPER);
        ProcessIndicators.rail(g, 75, 108, 68, phase, stalled() ? RED : MINT);
    }
}
