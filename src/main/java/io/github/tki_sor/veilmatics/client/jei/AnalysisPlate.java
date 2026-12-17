package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine.ANALYSIS;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.research.ResearchView.SAMPLE_J;
import static mezz.jei.api.recipe.RecipeIngredientRole.INPUT;
import static mezz.jei.api.recipe.RecipeIngredientRole.RENDER_ONLY;

import io.github.tki_sor.veilmatics.client.ResearchClient;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.research.ResearchView;
import io.github.tki_sor.veilmatics.research.TechTree;
import io.github.tki_sor.veilmatics.research.Technology;
import io.github.tki_sor.veilmatics.server.AnalyzerEntity;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.math.BigInteger;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/// The receipt marks are real. The tray is a scrubbable explanation of one
/// specimen, never a second research button or a source of free machines.
final class AnalysisPlate extends ProcessPlate {
    private static final int STEP = SAMPLE_J * Electrical.TICKS_PER_SECOND / AnalyzerEntity.RATED_W;
    private static final int PANEL = 0xFF12232B, RAIL = 0xFF466572, EDGE = 0xFF83A7A9;
    private static final int BRONZE = 0xFFAB633B, LENS = 0xFF32585D;
    private final Technology project;
    private final List<ItemStack> samples;
    private final Component power;
    private final Component time;
    private final int total;
    private final int[] credited;
    private ResearchView.Book shown = ResearchView.Book.EMPTY;
    private final Component budget;
    private final boolean sampler;

    /// The loop is a teaching aid, not the research ledger. For industrial
    /// orders too large to fit a slot it shows one specimen of each kind. The
    /// paid bars and the ingredient, time and energy totals stay exact.
    private static boolean sampler(Technology t) {
        return t.samples().compareTo(BigInteger.valueOf(99)) > 0;
    }

    static List<MachineRecipe> recipes() {
        return TechTree.all().stream().map(AnalysisPlate::page).toList();
    }

    private static MachineRecipe page(Technology t) {
        boolean oneEach = sampler(t);
        var bill = t.costs().stream().map(c -> new MachineRecipe.Stack(MachineRecipe.Port.LEFT,
                c.item(), oneEach ? 1 : c.total().intValueExact())).toList();
        int size = bill.stream().mapToInt(MachineRecipe.Stack::count).sum();
        return new MachineRecipe(ANALYSIS.recipeId(t.id()), t.title(), bill, List.of(), List.of(),
                List.of(t.description(), text("analysis.any_side")),
                new ProcessStats(ProcessStats.Power.GRID_IN, Math.multiplyExact(size, SAMPLE_J),
                        Math.multiplyExact(size, STEP), 0), List.of());
    }

    private static Technology project(MachineRecipe page) {
        String path = page.id().getPath();
        return java.util.Objects.requireNonNull(TechTree.find(path.substring(path.indexOf('/') + 1)));
    }

    private static int inputY(int index, int rows) { return 60 + 24 * index - 12 * (rows - 1); }
    private static int resultX(int index, int n) { return n <= 3 ? 178 : 168 + index % 2 * 19; }
    private static int resultY(int index, int n) { return inputY(n <= 3 ? index : index / 2, n <= 3 ? n : (n + 1) / 2); }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        var t = project(recipe);
        int rows = recipe.inputs().size();
        for (int i = 0; i < rows; i++) {
            var cost = recipe.inputs().get(i);
            var item = t.costs().get(i).item();
            builder.addSlot(INPUT, 7, inputY(i, rows) - 8).addItemStacks(cost.displayStacks())
                    .addRichTooltipCallback((slot, tip) -> {
                        var state = ResearchClient.view();
                        tip.add(text("analysis.still", state.remaining(t.id(), item), t.samples(item)));
                        if (t.id().equals(state.project()) && state.scheduled(item) > 0)
                            tip.add(text("analysis.en_route", state.scheduled(item)));
                    });
        }
        int n = t.unlocks().size();
        // Recipes become available; no physical machine comes out of the lens.
        for (int i = 0; i < n; i++) builder.addSlot(RENDER_ONLY, resultX(i, n) - 8, resultY(i, n) - 8)
                .addItemStacks(List.of(new ItemStack(t.unlocks().get(i))))
                .addRichTooltipCallback(ProcessLayout.hint(text("analysis.blueprint")));
    }

    AnalysisPlate(MachineRecipe recipe) {
        super(recipe, null, new Track(36, 109, 94));
        project = project(recipe);
        samples = project.costs().stream().map(c -> new ItemStack(c.item())).toList();
        total = recipe.inputs().stream().mapToInt(MachineRecipe.Stack::count).sum();
        var estimate = recipe.stats().readAt(recipe.stats().ticks());
        power = Component.literal(estimate.power());
        sampler = sampler(project);
        credited = new int[samples.size()];
        BigInteger seconds = project.samples().multiply(BigInteger.valueOf(STEP))
                .divide(BigInteger.valueOf(Electrical.TICKS_PER_SECOND));
        time = Component.literal(sampler ? compact(seconds) + " s" : estimate.duration());
        budget = text("analysis.budget", project.samples(),
                sampler ? project.joules() + " J" : estimate.energy(),
                sampler ? seconds + " s" : estimate.duration(), power);
    }

    private static String compact(BigInteger count) {
        String digits = count.toString();
        return digits.length() < 6 ? digits
                : digits.charAt(0) + "." + digits.substring(1, 3) + "e" + (digits.length() - 1);
    }

    private void receipts(ResearchView view) {
        if (shown == view.book()) return;
        shown = view.book();
        for (int i = 0; i < credited.length; i++) {
            var cost = project.costs().get(i);
            var due = view.remaining(project.id(), cost.item());
            credited[i] = cost.total().subtract(due).max(BigInteger.ZERO)
                    .multiply(BigInteger.valueOf(20)).divide(cost.total()).intValue();
        }
    }

    static void paint(GuiGraphicsExtractor g, MachineRecipe recipe) {
        g.fill(0, 19, 204, 122, PANEL);
        int count = recipe.inputs().size();
        for (int i = 0; i < count; i++) {
            int y = inputY(i, count);
            g.fill(5, y - 10, 25, y + 10, RAIL);
            g.fill(6, y - 9, 24, y + 9, INK);
        }
        int n = project(recipe).unlocks().size();
        g.fill(152, 33, 153, 93, RAIL);
        for (int i = 0; i < n; i++) {
            int x = resultX(i, n), y = resultY(i, n);
            g.fill(153, y, x, y + 1, RAIL);
            g.fill(x - 9, y - 9, x + 9, y + 9, INK);
        }
    }

    private int pick(double phase) {
        int slot = Math.min(total - 1, (int) (phase * total));
        for (int i = 0; i < recipe.inputs().size(); i++) {
            slot -= recipe.inputs().get(i).count();
            if (slot < 0) return i;
        }
        return 0;
    }

    @Override Component stage(double phase) { return project.title(); }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        if (x > 149) {
            tip.add(text("analysis.blueprint"));
            TechnologyAtlas.describe(tip, project);
        } else if (y < 36 || y >= 95) {
            tip.add(budget);
            if (sampler) tip.add(text("analysis.one_each"));
            tip.add(text("analysis.speed"));
        } else {
            tip.add(text("analysis.sample", EngineeringUnits.energy(SAMPLE_J),
                    EngineeringUnits.duration(Electrical.seconds(STEP))));
            tip.add(text("analysis.any_side"));
            tip.add(text("analysis.keep"));
        }
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        var view = ResearchClient.view();
        receipts(view);
        int picked = pick(frame.phase()), n = samples.size();
        double phase = frame.phase() * total % 1;
        int railY = inputY(picked, n);
        for (int i = 0; i < n; i++) {
            int y = inputY(i, n);
            g.fill(5, y + 10, 25, y + 12, INK);
            if (credited[i] > 0) g.fill(5, y + 10, 5 + credited[i], y + 12, MINT);
            g.fill(25, y, 34, y + 1, i == picked ? GOLD : RAIL);
        }

        // A cross slide picks a single solid article. The lens descends
        // only after the carriage settles; its trace meets the unlock rail.
        g.fill(33, 34, 36, 86, RAIL);
        g.fill(33, railY - 1, 36, railY + 2, GOLD);
        g.fill(32, 69, 107, 76, INK);
        for (int i = 34; i < 105; i += 6) g.fill(i, 70, i + 4, 74, RAIL);
        g.fill(32, 69, 107, 70, EDGE);
        double travel = Math.clamp(phase / .29, 0, 1);
        int x = 36 + (int) Math.round(50 * travel);
        int y = (int) Math.round(railY + (60 - railY) * Math.min(1, 2 * travel));
        boolean settled = phase > .29 && phase < .87;
        int rise = (int) Math.round(8 * Math.clamp(Math.min(phase - .29, .87 - phase) / .14, 0, 1));
        g.fill(98, 37, 108, 79, INK);
        g.fill(99, 37, 106, 77, RAIL);
        g.fill(99, 37, 101, 77, EDGE);
        g.fill(78, 36, 108, 42, RAIL);
        g.fill(78, 36, 108, 37, EDGE);
        g.fill(83, 40, 89, 43 + rise, BRONZE);
        g.fill(80, 40 + rise, 92, 44 + rise, GOLD);
        g.fill(82, 44 + rise, 90, 45 + rise, settled ? MINT : LENS);
        if (phase < .89) {
            g.fill(x - 9, y + 7, x + 9, y + 9, BRONZE);
            g.fill(x - 9, y + 7, x + 9, y + 8, GOLD);
            g.item(samples.get(picked), x - 8, y - 8);
        }
        g.fill(75, 76, 111, 79, INK);
        g.fill(76, 76, 108, 77, EDGE);
        g.fill(105, 59, 153, 60, RAIL);
        g.fill(113, 44, 146, 75, INK);
        g.fill(115, 46, 144, 73, LENS);
        int prev = 60;
        int sweep = (int) Math.round(27 * Math.clamp((phase - .31) / .55, 0, 1));
        for (int t = 0; t < sweep; t++) {
            int next = 60 - (int) Math.round(10 * Math.sin(t * .6) * Math.sin(t * Math.PI / 26));
            g.fill(116 + t, Math.min(next, prev), 117 + t, Math.max(next, prev) + 1, MINT);
            prev = next;
        }
        if (sweep == 27) g.fill(146, 59, 153, 60, MINT);
        ProcessArt.text(g, power, 57, 23, 44, GOLD);
        ProcessArt.text(g, time, 116, 23, 56, PAPER);
        ProcessArt.text(g, text("analysis.unlocks"), 178, 21, 49, view.known(project.id()) ? MINT : SILVER);
        ProcessArt.text(g, text("analysis.demo", samples.get(picked).getHoverName()), 86, 86, 123, SILVER);
        g.fill(34, 108, 131, 111, INK);
        int cursor = 36 + (int) (94 * frame.phase());
        if (cursor > 36) g.fill(36, 109, cursor, 110, MINT);
        g.fill(cursor - 1, 105, cursor + 2, 114, GOLD);
        ProcessArt.text(g, sampler ? text("analysis.kind")
                : Component.literal(Math.min(total, 1 + (int) (total * frame.phase())) + "/" + total),
                171, 104, 57, SILVER);
    }

    static final class Mark implements IDrawable {
        @Override public int getWidth() { return 16; }
        @Override public int getHeight() { return 16; }
        @Override public void draw(GuiGraphicsExtractor g, int x, int y) {
            g.fill(x + 3, y + 12, x + 15, y + 15, RAIL);
            g.fill(x + 3, y + 11, x + 15, y + 12, EDGE);
            g.fill(x + 11, y + 3, x + 14, y + 11, RAIL);
            g.fill(x + 4, y + 2, x + 13, y + 5, EDGE);
            g.fill(x + 5, y + 5, x + 8, y + 7, GOLD);
            g.fill(x + 3, y + 9, x + 9, y + 10, MINT);
        }
    }
}
