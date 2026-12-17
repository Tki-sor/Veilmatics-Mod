package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.card;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.inside;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.server.CrystalRetortBlock.*;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.CrystalBedBlock;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import mezz.jei.api.gui.ingredient.IRecipeSlotDrawable;
import mezz.jei.api.neoforge.NeoForgeTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluids;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.client.process.QuartzWindow;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;

final class CrystallizationPlate extends ProcessPlate {
    private static final int SAMPLE = 4;
    private static final String FLOW = "veilmatics.retort.flow";
    private static final String SAND = "veilmatics.retort.sand";
    private static final String BED = "veilmatics.retort.bed";
    private static final String HARVEST = "veilmatics.retort.harvest";
    private final boolean sealed, nursery;
    private Component volume;
    private int shown;

    static List<MachineRecipe> recipes() {
        return List.of(recipe(false), recipe(true), nursery(false), nursery(true));
    }

    private static MachineRecipe nursery(boolean sealed) {
        String name = sealed ? "nursery_reflux" : "nursery";
        var rack = stack(Port.RIGHT, ContentRegistry.CRYSTAL_BED_ITEM.get(), SAMPLE);
        return card(Machine.CRYSTALLIZING, name, "retort." + name,
                List.of(stack(Port.REAR, Items.SAND, grains(SAMPLE))),
                sealed ? List.of(rack, stack(Port.TOP, ContentRegistry.SURGE_TANK_ITEM.get(), 1)) : List.of(rack),
                List.of(stack(Port.FRONT, Items.AMETHYST_SHARD, SAMPLE)),
                new ProcessStats(ProcessStats.Power.GRID_IN, WORK_J, cycle(SAMPLE), 0),
                List.of(MachineRecipes.waterInput(waterCost(sealed ? REFLUX : OPEN, SAMPLE))),
                text("retort.branch"), text("retort.yield"));
    }

    private static boolean growing(MachineRecipe recipe) { return recipe.inputs().size() == 1; }

    private static boolean condensing(MachineRecipe recipe) {
        return recipe.kept().size() > (growing(recipe) ? 1 : 0);
    }

    private static MachineRecipe recipe(boolean sealed) {
        String name = sealed ? "reflux" : "open";
        return card(Machine.CRYSTALLIZING, name, "retort." + name,
                List.of(stack(Port.REAR, Items.SAND, 1), stack(Port.RIGHT, Items.AMETHYST_SHARD, 1)),
                sealed ? List.of(stack(Port.TOP, ContentRegistry.SURGE_TANK_ITEM.get(), 1)) : List.of(),
                List.of(stack(Port.FRONT, ContentRegistry.SILICA_PLATE.get(), PLATES)),
                new ProcessStats(ProcessStats.Power.GRID_IN, WORK_J, CYCLE, 0),
                List.of(MachineRecipes.waterInput(sealed ? MAKEUP_MB : ONCE_MB)),
                text("retort.grow"), text(sealed ? "retort.jacket" : "retort.vent"));
    }

    static void slots(IRecipeLayoutBuilder b, MachineRecipe recipe, long bucket) {
        boolean sealed = condensing(recipe);
        if (growing(recipe)) {
            ProcessIndicators.stack(b, RecipeIngredientRole.INPUT, recipe.inputs().getFirst(), 8, 31).setSlotName(SAND);
            ProcessIndicators.stack(b, RecipeIngredientRole.CRAFTING_STATION, recipe.kept().getFirst(), 32, 31,
                    text("retort.branch"), text("retort.yield")).setSlotName(BED);
            ProcessIndicators.stack(b, RecipeIngredientRole.OUTPUT, recipe.outputs().getFirst(), 177, 56).setSlotName(HARVEST);
            b.addSlot(RecipeIngredientRole.INPUT, 9, 62).setSlotName(FLOW)
                    .setFluidRenderer(bucket * (sealed ? 1 : 4), false, 14, 32)
                    .add(Fluids.WATER, sealed ? bucket / 4 : bucket)
                    .addRichTooltipCallback(ProcessLayout.hint(text(sealed ? "retort.return" : "retort.drain")));
        } else {
            for (int i = 0; i < 2; i++)
                ProcessIndicators.stack(b, RecipeIngredientRole.INPUT, recipe.inputs().get(i), 8 + i * 24, 31);
            ProcessIndicators.stack(b, RecipeIngredientRole.OUTPUT, recipe.outputs().getFirst(), 177, 56);
            ProcessLayout.liquid(b, recipe.liquids().getFirst(), bucket, "retort.inlet", 9, 62, 14, 32)
                    .addRichTooltipCallback(ProcessLayout.hint(text(sealed ? "retort.makeup" : "retort.vent")));
        }
        if (sealed)
            ProcessIndicators.retained(b, recipe.kept().getLast(), 139, 27, text("retort.jacket"), text("retort.cool"));
    }

    CrystallizationPlate(MachineRecipe recipe) {
        super(recipe, null, new Track(66, 109, 126));
        sealed = condensing(recipe);
        nursery = growing(recipe);
        volume = Component.literal(EngineeringUnits.volume(recipe.liquids().getFirst().millibuckets()));
        if (nursery) select(SAMPLE);
    }

    void select(int beds) {
        if (!nursery || beds < 1 || beds > CrystalBedBlock.LIMIT) return;
        preview().settingAt(0, beds);
    }

    private int dose(int beds) { return waterCost(sealed ? REFLUX : OPEN, beds); }

    @Override int keyAt(double x, double y) {
        if (!nursery || !inside(x, y, 76, 45, 40, 40)) return -1;
        return 1 + ((int) x - 76) / 10 + 4 * (((int) y - 45) / 10);
    }

    @Override void pressKey(int key) { select(key); }

    @Override boolean adjustable(IRecipeSlotDrawable slot) {
        return nursery && switch (slot.getSlotName().orElse("")) {
            case FLOW, SAND, BED, HARVEST -> true;
            default -> false;
        };
    }

    @Override void displayOrder(IRecipeSlotDrawable slot) {
        var name = slot.getSlotName().orElse("");
        if (name.equals(FLOW)) {
            int water = dose(shown);
            var now = slot.getDisplayedIngredient(NeoForgeTypes.FLUID_STACK).orElse(null);
            if (now == null || now.getAmount() != water) {
                slot.clearDisplayOverrides();
                slot.createDisplayOverrides().add(Fluids.WATER, water);
            }
            return;
        }
        int count = name.equals(SAND) ? grains(shown) : shown;
        if (slot.getDisplayedItemStack().orElse(ItemStack.EMPTY).getCount() != count) {
            var item = switch (name) {
                case SAND -> Items.SAND;
                case BED -> ContentRegistry.CRYSTAL_BED_ITEM.get();
                default -> Items.AMETHYST_SHARD;
            };
            slot.clearDisplayOverrides();
            slot.createDisplayOverrides().add(new ItemStack(item, count));
        }
    }

    static void background(GuiGraphicsExtractor g, MachineRecipe recipe) {
        g.fill(0, 19, 204, 122, 0xff192f37);
        g.fill(66, 32, 126, 98, 0xff12252d);
        g.fill(47, 36, 78, 41, INK);
        g.fill(47, 37, 78, 39, 0xffb88c58);
        g.fill(22, 81, 73, 86, INK);
        g.fill(22, 82, 73, 84, 0xff50828b);
        g.fill(122, 61, 175, 68, INK);
        g.fill(122, 63, 175, 65, 0xff47636f);
        socket(g, 8, 31, GOLD);
        socket(g, 32, 31, 0xffbda1da);
        socket(g, 177, 56, MINT);
        g.fill(6, 59, 26, 97, INK);
        g.fill(8, 61, 24, 95, 0xff345462);
        for (int i = 0; i < 5; i++) g.fill(25, 61 + 8 * i, 29, 62 + 8 * i, SILVER);
        if (condensing(recipe)) {
            g.fill(94, 32, 159, 37, INK);
            g.fill(95, 33, 159, 35, GOLD);
            g.fill(32, 51, 159, 56, INK);
            g.fill(32, 52, 159, 54, 0xff417d93);
            g.fill(32, 54, 37, 84, INK);
            g.fill(33, 53, 35, 84, 0xff417d93);
            g.fill(156, 32, 161, 56, INK);
            g.fill(157, 33, 159, 54, WATER);
            socket(g, 139, 27, WATER);
        }
    }

    private static void socket(GuiGraphicsExtractor g, int x, int y, int tint) {
        g.fill(x - 3, y - 3, x + 19, y + 19, INK);
        g.fill(x - 2, y - 2, x + 18, y + 18, 0xff2d454f);
        g.fill(x + 3, y + 17, x + 13, y + 18, tint);
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        float t = frame.phase();
        int x = 47 + Math.round(21 * Math.min(t * 5, 1));
        if (t < .2f) g.fill(x, 36, x + 3, 40, PAPER);
        if (sealed) {
            int back = 154 - Math.round(t * 117);
            g.fill(back - 3, 52, back + 3, 54, WATER);
        } else if (t > .68f) {
            int plume = Math.round(12 * (t - .68f) / .32f);
            g.fill(94 - plume / 3, 38 - plume, 97 - plume / 3, 42 - plume, 0x906fbfcb);
            g.fill(98 + plume / 3, 35 - plume, 100 + plume / 3, 38 - plume, 0x90ddecdf);
        }
        if (nursery) {
            int beds = preview().setting(0, SAMPLE);
            if (shown != beds) {
                shown = beds;
                volume = Component.literal(EngineeringUnits.volume(dose(beds)));
            }
            int hover = -1;
            for (int i = 1; i <= CrystalBedBlock.LIMIT; i++) if (overKey(i)) { hover = i; break; }
            QuartzWindow.nursery(g, 96, 65, beds, t, hover, MINT);
        } else QuartzWindow.draw(g, 96, 65, .82f, t, true, MINT);
        int end = 123 + Math.round(t * 46);
        g.fill(122, 63, end, 65, MINT);
        for (int i = 0; i < 4; i++)
            g.fill(169 - i, 63 - i, 171 - i, 65 + i, t > .9f ? MINT : SILVER);
        ProcessArt.text(g, volume, 30, 105, 56, WATER);
        ProcessIndicators.electric(g, 127, 82, 40, rates().power(), false);
        ProcessArt.text(g, rates().duration(), 184, 82, 32, SILVER);
        ProcessIndicators.rail(g, 66, 109, 126, t, MINT);
    }

    @Override Component stage(double phase) {
        if (nursery && phase >= .2) return text(phase < .84 ? "retort.sprout" : "retort.pick");
        return text(phase < .2 ? "retort.dissolve" : phase < .68 ? "retort.crystal" : "retort.cut");
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        if (nursery) {
            int n = keyAt(x, y);
            if (n > 0) {
                tip.add(text("retort.sample", n));
                tip.add(text("retort.require", grains(n), EngineeringUnits.volume(dose(n)), n));
            } else if (inside(x, y, 5, 60, 61, 56)) tip.add(text(sealed ? "retort.return" : "retort.drain"));
            else if (inside(x, y, 93, 21, 80, 34)) tip.add(text(sealed ? "retort.cool" : "retort.drain"));
            return;
        }
        if (inside(x, y, 70, 41, 51, 49)) tip.add(text("retort.grow"));
        else if (inside(x, y, 93, 21, 80, 34)) tip.add(text(sealed ? "retort.cool" : "retort.vent"));
        else if (inside(x, y, 5, 60, 61, 56)) tip.add(text(sealed ? "retort.makeup" : "retort.vent"));
    }
}
