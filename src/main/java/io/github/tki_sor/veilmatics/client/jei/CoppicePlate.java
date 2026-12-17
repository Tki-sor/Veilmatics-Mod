package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.inside;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.simulation.Coppice.*;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.CrusherGauge;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.List;
import mezz.jei.api.gui.ingredient.IRecipeSlotDrawable;
import net.minecraft.world.item.ItemStack;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;

/// Drag across the sixteen crowns to size the daylight grove. The price of
/// the log is constant; the last power window cuts off when the bill is paid.
final class CoppicePlate extends ProcessPlate {
    private static final String BED = "coppice.beds";
    private static final Component WATER_DRAW = Component.literal(EngineeringUnits.volume(WATER_MB));
    private static final String HOODS = "coppice.prisms";
    private final boolean prism;
    private int crowns, shown, hoodCount;
    private boolean night;
    private Component name = Component.empty(), power = Component.empty(), time = Component.empty();

    static MachineRecipe card() {
        return MachineRecipes.card(Machine.FORESTRY, "oak", "coppice.work", List.of(),
                List.of(stack(Port.REAR, ContentRegistry.COPPICE_MILL_ITEM.get(), 1),
                        stack(Port.RIGHT, ContentRegistry.COPPICE_BED_ITEM.get(), LIMIT)),
                List.of(stack(Port.FRONT, Items.OAK_LOG, 1)),
                new ProcessStats(ProcessStats.Power.GRID_IN, JOULES, cycle(LIMIT), 0),
                List.of(MachineRecipes.waterInput(WATER_MB)),
                text("coppice.light"), text("coppice.water", EngineeringUnits.volume(WATER_MB)));
    }

    static MachineRecipe moon() {
        return MachineRecipes.card(Machine.FORESTRY, "canopy", "coppice.moon", List.of(),
                List.of(stack(Port.TOP, ContentRegistry.CANOPY_OPTIC_ITEM.get(), LIMIT + 1),
                        stack(Port.REAR, ContentRegistry.COPPICE_MILL_ITEM.get(), 1),
                        stack(Port.LEFT, ContentRegistry.MOON_CELL_GENERATOR_ITEM.get(), 1),
                        stack(Port.RIGHT, ContentRegistry.COPPICE_BED_ITEM.get(), LIMIT)),
                List.of(stack(Port.FRONT, Items.OAK_LOG, 1)),
                new ProcessStats(ProcessStats.Power.GRID_IN, JOULES, cycle(LIMIT), 0),
                List.of(MachineRecipes.waterInput(WATER_MB)),
                text("coppice.socket"), text("coppice.night"));
    }

    private static boolean prism(MachineRecipe recipe) {
        return recipe.id().getPath().equals("forestry/canopy");
    }

    static void slots(IRecipeLayoutBuilder b, MachineRecipe recipe, long bucket) {
        if (prism(recipe)) {
            ProcessIndicators.stack(b, RecipeIngredientRole.CRAFTING_STATION, recipe.kept().getFirst(),
                    45, 50, text("coppice.socket")).setSlotName(HOODS);
            ProcessIndicators.retained(b, recipe.kept().get(2), 27, 50, text("coppice.night"));
        }
        ProcessIndicators.retained(b, recipe.kept().get(prism(recipe) ? 1 : 0), 45, 31, text("coppice.attach"));
        ProcessIndicators.stack(b, RecipeIngredientRole.CRAFTING_STATION, recipe.kept().getLast(), 45, 70,
                text("coppice.size")).setSlotName(BED);
        ProcessIndicators.stack(b, RecipeIngredientRole.OUTPUT, recipe.outputs().getFirst(), 171, 51);
        ProcessLayout.liquid(b, recipe.liquids().getFirst(), bucket, "coppice.waterIn", 10, 30, 14, 54)
                .addRichTooltipCallback(ProcessLayout.hint(text("coppice.water", EngineeringUnits.volume(WATER_MB))));
    }

    CoppicePlate(MachineRecipe recipe) {
        super(recipe, null, new Track(66, 109, 126));
        prism = prism(recipe);
    }

    private void sync() {
        int n = Math.clamp(preview().setting(0, LIMIT), 1, LIMIT);
        boolean dark = prism && preview().setting(1, 0) == 0;
        if (crowns == n && night == dark) return;
        night = dark;
        crowns = n;
        name = text(prism ? night ? "coppice.mooncount" : "coppice.suncount" : "coppice.count", n);
        power = Component.literal(EngineeringUnits.power(watts(n)));
        time = Component.literal(EngineeringUnits.duration(cycle(n) / 20d));
        preview().cycleTicks(cycle(n), now());
    }

    @Override boolean adjustable(IRecipeSlotDrawable slot) {
        String key = slot.getSlotName().orElse("");
        return BED.equals(key) || HOODS.equals(key);
    }

    @Override void displayOrder(IRecipeSlotDrawable slot) {
        sync();
        if (HOODS.equals(slot.getSlotName().orElse(""))) {
            if (hoodCount == crowns + 1) return;
            hoodCount = crowns + 1;
            slot.clearDisplayOverrides();
            slot.createDisplayOverrides().add(new ItemStack(ContentRegistry.CANOPY_OPTIC_ITEM.get(), hoodCount));
            return;
        }
        if (shown == crowns) return;
        shown = crowns;
        slot.clearDisplayOverrides();
        slot.createDisplayOverrides().add(new ItemStack(ContentRegistry.COPPICE_BED_ITEM.get(), crowns));
    }

    private boolean clock(double x, double y) {
        return prism && inside(x, y, 63, 90, 80, 15);
    }

    @Override boolean regulator(double x, double y) {
        return inside(x, y, 73, 28, 60, 60) || clock(x, y);
    }

    @Override void adjust(double x, double y) {
        if (clock(x, y)) {
            preview().settingAt(1, 1 - preview().setting(1, 0));
            sync();
            return;
        }
        int col = Math.clamp((int) (x - 73) / 15, 0, 3);
        int row = Math.clamp((int) (y - 28) / 15, 0, 3);
        preview().settingAt(0, row * 4 + col + 1);
        sync();
    }

    static void paint(GuiGraphicsExtractor g, MachineRecipe recipe) {
        g.fill(0, 19, 204, 122, 0xff192f37);
        g.fill(8, 28, 26, 86, INK);
        for (int y = 30; y <= 84; y += 9) g.fill(24, y, y == 57 ? 32 : 28, y + 1, y == 57 ? WATER : SILVER);
        g.fill(16, 55, 75, 61, INK);
        g.fill(16, 57, 75, 59, 0xff648b9c);
        g.fill(51, 46, 55, 72, INK);
        g.fill(52, 46, 54, 72, GOLD);
        g.fill(72, 27, 133, 88, INK);
        g.fill(133, 55, 177, 63, INK);
        g.fill(133, 58, 177, 60, 0xff4f686b);
        if (prism(recipe)) {
            CrusherGauge.socket(g, 27, 50, 0xffa4a2fe);
            CrusherGauge.socket(g, 45, 50, 0xffa4a2fe);
        }
        CrusherGauge.socket(g, 45, 31, GOLD);
        CrusherGauge.socket(g, 45, 70, SILVER);
        CrusherGauge.socket(g, 171, 51, MINT);
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        sync();
        float t = frame.phase();
        int edge = 134 + Math.round(32 * t);
        if (edge > 134) g.fill(134, 58, edge, 60, MINT);
        for (int i = 0; i < 5; i++) g.fill(165 - i, 58 - i, 167 - i, 60 + i, t >= .92f ? MINT : SILVER);
        for (int i = 0; i < LIMIT; i++) {
            int x = 73 + 15 * (i % 4), y = 28 + 15 * (i / 4);
            g.fill(x, y, x + 14, y + 14, i < crowns ? 0xff344a42 : 0xff23373d);
            g.fill(x + 2, y + 11, x + 12, y + 13, i < crowns ? 0xffb98855 : 0xff475659);
            if (i >= crowns) continue;
            if (prism) {
                g.fill(x + 1, y, x + 13, y + 1, night ? 0xffb7aafa : GOLD);
                if (night) g.fill(x + 2, y + 1, x + 12, y + 10, 0x66876cd5);
            }
            int crown = 6 - Math.round(4 * Math.min(1, t * 1.4f));
            g.fill(x + 6, y + crown, x + 8, y + 11, 0xffd59b67);
            g.fill(x + 2, y + crown + 1, x + 7, y + crown + 4, 0xff639255);
            g.fill(x + 6, y + crown, x + 12, y + crown + 3, 0xffa3c969);
            if (i == crowns - 1) g.fill(x, y + 13, x + 14, y + 14, GOLD);
        }
        if (prism) {
            g.fill(63, 90, 143, 105, night ? 0xff504875 : 0xff725935);
            g.fill(63, 104, 143, 105, night ? 0xffac9afe : GOLD);
        }
        ProcessArt.text(g, name, 103, prism ? 93 : 92, 77, PAPER);
        ProcessArt.text(g, WATER_DRAW, 30, 105, 55, WATER);
        ProcessIndicators.electric(g, 140, 32, 56, power, false);
        ProcessArt.text(g, time, 168, 80, 50, SILVER);
        ProcessIndicators.rail(g, 66, 109, 126, t, MINT);
    }

    @Override Component stage(double phase) {
        return text(phase < .84 ? "coppice.grow" : "coppice.cut");
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        if (clock(x, y)) {
            tip.add(text("coppice.switch"));
            tip.add(text("coppice.night"));
        } else if (regulator(x, y)) {
            tip.add(text("coppice.size"));
            tip.add(text(prism ? "coppice.socket" : "coppice.light"));
        } else if (inside(x, y, 26, 53, 45, 12)) tip.add(text("coppice.water", EngineeringUnits.volume(WATER_MB)));
    }
}
