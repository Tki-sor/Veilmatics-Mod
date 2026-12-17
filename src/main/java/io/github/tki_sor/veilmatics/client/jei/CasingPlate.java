package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.FreightPlate.icon;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.*;

import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.server.PowerProbeItem;
import io.github.tki_sor.veilmatics.simulation.press.RollPass;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.ingredient.IRecipeSlotDrawable;
import mezz.jei.api.recipe.IFocusGroup;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/// One rack of reversible tooling, not a wall of near-identical recipe
/// pages. A JEI recipe or usage query selects the corresponding direction.
final class CasingPlate extends ProcessPlate {
    private static final String IN = "veilmatics:blank", OUT = "veilmatics:formed";
    private static final int BACK = 0, TRAY = 1, RIM = 0xff476775, BED = 0xff1b3440, COPPER = 0xffa3623e;
    private final ItemStack[] parts = PowerProbeItem.casingParts().stream().map(ItemStack::new).toArray(ItemStack[]::new);
    private final Component[] steps = {say("arrive"), say("clamp"), say("release")};
    private final Component flip = say("reverse");

    private static Component say(String key, Object... args) { return MachineRecipe.text("refit." + key, args); }

    static MachineRecipe recipe() {
        var parts = PowerProbeItem.casingParts();
        return MachineRecipes.card(Machine.WAREHOUSING, "casing_press", "refit.title",
                List.of(new MachineRecipe.Stack(Port.LEFT, parts, 1)),
                List.of(stack(Port.TOP, CASING_PRESS_ITEM.get(), 1), stack(Port.BOTTOM, BELT_ITEM.get(), 1),
                        stack(Port.REAR, MOON_DRIVE.get(), 1)),
                List.of(new MachineRecipe.Stack(Port.RIGHT, parts, 1)),
                new ProcessStats(ProcessStats.Power.GRID_IN, RollPass.WORK_J, RollPass.ticks(false), RollPass.ticks(true)),
                say("set"), say("turn"));
    }

    static void slots(IRecipeLayoutBuilder b, MachineRecipe r, long bucket) {
        b.addSlot(INPUT, 6, 50).setSlotName(IN).addItemStacks(r.inputs().getFirst().displayStacks())
                .addRichTooltipCallback(ProcessLayout.hint(say("set")));
        b.addSlot(OUTPUT, 182, 50).setSlotName(OUT).addItemStacks(r.outputs().getFirst().displayStacks())
                .addRichTooltipCallback(ProcessLayout.hint(say("turn")));
        ProcessIndicators.retained(b, r.kept().get(0), 5, 24, say("mount"));
        ProcessIndicators.retained(b, r.kept().get(1), 25, 24, say("through"));
        b.addSlot(CRAFTING_STATION, 45, 24).setSlotName(ProcessLayout.MODULE)
                .addItemStacks(r.kept().get(2).displayStacks()).addRichTooltipCallback(ProcessLayout.hint(say("fast")));
    }

    CasingPlate(MachineRecipe recipe) {
        super(recipe, new Modes(MachineRecipe.text("rolling.normal"), MachineRecipe.text("rolling.fast")), new Track(6, 117, 192));
    }

    void focus(IFocusGroup group) {
        for (var f : group.getAllFocuses()) {
            var stack = f.getTypedValue().getItemStack().orElse(ItemStack.EMPTY);
            int i = PowerProbeItem.casingParts().indexOf(stack.getItem());
            if (i < 0) continue;
            preview().settingAt(0, f.getRole() == OUTPUT ? i ^ 1 : i);
            return;
        }
    }

    private int source() { return Math.clamp(preview().setting(0, 0), 0, parts.length - 1); }
    @Override boolean adjustable(IRecipeSlotDrawable s) {
        var name = s.getSlotName().orElse("");
        return IN.equals(name) || OUT.equals(name);
    }
    @Override void displayOrder(IRecipeSlotDrawable s) {
        var chosen = parts[source() ^ (IN.equals(s.getSlotName().orElse("")) ? 0 : 1)];
        if (!ItemStack.matches(chosen, s.getDisplayedItemStack().orElse(ItemStack.EMPTY))) {
            s.clearDisplayOverrides();
            s.createDisplayOverrides().add(chosen);
        }
    }

    @Override int keyAt(double x, double y) {
        if (x >= 157 && x < 201 && y >= 21 && y < 42) return BACK;
        if (x < 12 || x >= 192 || y < 75 || y >= 113) return -1;
        int i = ((int)y - 75) / 19 * 9 + ((int)x - 12) / 20;
        return i < parts.length / 2 ? TRAY + i : -1;
    }
    @Override void pressKey(int key) {
        if (key == BACK) preview().settingAt(0, source() ^ 1);
        else if (key >= TRAY && key < TRAY + parts.length / 2)
            preview().settingAt(0, 2 * (key - TRAY) + (source() & 1));
    }
    @Override Component stage(double p) { return steps[p < .32 ? 0 : p < .68 ? 1 : 2]; }
    @Override void describeMode(ITooltipBuilder tip, boolean fast, Ratings r) {
        tip.add(fast ? say("fast") : say("mount"));
        tip.add(say("cost", r.power(), r.duration(), r.energy()));
    }
    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        int key = keyAt(x, y);
        int i = key < TRAY ? source() : 2 * (key - TRAY) + (source() & 1);
        tip.add(Component.translatable("status.veilmatics.casing_press.pair",
                parts[i].getHoverName(), parts[i ^ 1].getHoverName()));
        if (key >= TRAY) tip.add(say("choose"));
        else if (key == BACK) tip.add(say("turn"));
        else if (y < 43) tip.add(say("cost", rates().power(), rates().duration(), rates().energy()));
        else {
            tip.add(say("set"));
            tip.add(say("through"));
        }
    }

    static void paint(GuiGraphicsExtractor g, MachineRecipe recipe) {
        g.fill(0, 0, 204, 122, 0xff13232b);
        g.fill(2, 43, 202, 73, BED);
        g.fill(4, 74, 200, 114, INK);
        for (int x : new int[] {4, 24, 44}) g.fill(x, 23, x + 18, 41, INK);
        for (int x : new int[] {4, 180}) {
            g.fill(x, 48, x + 20, 68, x == 4 ? COPPER : RIM);
            g.fill(x+1, 49, x+19, 67, INK);
        }
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        int in = source();
        float p = frame.phase();
        int stop = Math.round(150 * p);
        text(g, rates().power(), 81, 27, 35, GOLD);
        text(g, rates().duration(), 116, 27, 28, PAPER);
        text(g, rates().energy(), 144, 27, 24, MINT);
        g.fill(158, 23, 201, 41, overKey(BACK) ? PAPER : (in & 1) == 0 ? RIM : GOLD);
        g.fill(159, 24, 200, 40, INK);
        text(g, flip, 179, 27, 39, overKey(BACK) ? PAPER : GOLD);

        FreightPlate.rollers(g, 25, 58, 154, 0, false, 0);
        for (int x = 30; x <= 174; x += 12) {
            if (Math.abs(x - 102) <= 18) continue;
            int face = x <= stop + 27 ? MINT : RIM;
            for (int t = 0; t < 3; t++) g.fill(x+t, 55+t, x+t+1, 60-t, face);
        }
        float run = Math.clamp((p - .68f) / .32f, 0, 1) - Math.clamp((.32f - p) / .32f, 0, 1);
        int x = 102 + Math.round(68 * run * Math.abs(run));
        int nip = Math.round(6 * Math.clamp(Math.min(p - .28f, .72f - p) * 6.25f, 0, 1));
        g.fill(84, 44, 120, 72, RIM);
        g.fill(86, 45, 118, 71, INK);
        g.fill(90, 47, 114, 69, BED);
        for (int side : new int[]{-1, 1}) {
            int jaw = 102 + side * (16 - nip);
            g.fill(jaw - 2, 48, jaw + 3, 68, COPPER);
            g.fill(jaw - 1, 48, jaw + 2, 68, GOLD);
            g.fill(jaw - 3, 53, jaw + 4, 63, RIM);
            g.fill(jaw - 2, 54, jaw + 3, 62, SILVER);
        }
        g.fill(95, 44, 109, 46, nip >= 5 ? MINT : COPPER);
        icon(g, parts[p < .5f ? in : in ^ 1], x, 58, 17);

        for (int k = 0; k < parts.length / 2; k++) {
            int px = 12 + k % 9 * 20, py = 75 + k / 9 * 19;
            boolean live = k == in / 2;
            g.fill(px, py, px+19, py+18, overKey(TRAY + k) ? PAPER : live ? GOLD : RIM);
            g.fill(px+1, py+1, px+18, py+17, live ? 0xff523a2c : BED);
            icon(g, parts[k * 2 + (in & 1)], px + 9, py + 9, 15);
        }
        ProcessIndicators.rail(g, 6, 117, 192, p, MINT);
    }
}
