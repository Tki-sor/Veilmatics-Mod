package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.*;

import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Stack;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.IRecipeSlotBuilder;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/// Scales are fixed to the vessel, not the current dose. A full sight glass is always a
/// full vessel; the amber hairline marks one delivery. Readouts attach to the physical part.
final class ProcessIndicators {
    static final Component ZERO = Component.literal("0 W");
    static final Component DASH = Component.literal("—");

    private ProcessIndicators() {}

    static IRecipeSlotBuilder stack(IRecipeLayoutBuilder builder, RecipeIngredientRole role,
                                    Stack stock, int x, int y, Component... details) {
        var slot = builder.addSlot(role, x, y).addItemStacks(stock.displayStacks());
        if (details.length != 0) slot.addRichTooltipCallback(ProcessLayout.hint(details));
        return slot;
    }

    static void retained(IRecipeLayoutBuilder builder, Stack stock, int x, int y, Component... details) {
        stack(builder, CRAFTING_STATION, stock, x, y, details);
    }

    static void stock(IRecipeLayoutBuilder builder, MachineRecipe recipe, int x, int y, int spacing) {
        for (var item : recipe.inputs()) {
            stack(builder, INPUT, item, x, y);
            x += spacing;
        }
        for (var item : recipe.kept()) {
            retained(builder, item, x, y, MachineRecipe.text("plate.kept"));
            x += spacing;
        }
    }

    static boolean inside(double x, double y, int left, int top, int w, int h) {
        return left <= x && x < left + w && top <= y && y < top + h;
    }

    static void gauge(GuiGraphicsExtractor g, int x, int y, int height, int amount, int capacity, int dose) {
        vessel(g, x, y, height, amount, capacity, dose, false);
    }

    static void vessel(GuiGraphicsExtractor g, int x, int y, int height,
                       int amount, int capacity, int dose, boolean hot) {
        int floor = y + height;
        int fill = amount <= 0 ? 0 : Math.clamp(Math.round(height * (float) amount / capacity), 1, height);
        int top = floor - fill;
        g.fill(x, y, x + 14, floor, INK);
        if (fill > 0) {
            g.fill(x, top, x + 14, floor, hot ? 0xFFAE4128 : 0xFF205570);
            if (fill > 2) g.fill(x + 2, top + 1, x + 10, floor, hot ? 0xFFE96929 : 0xFF267D98);
            g.fill(x, top, x + 13, top + 1, hot ? GOLD : WATER);
        }
        meterGlass(g, x, y, height);
        if (dose > 0) {
            int line = floor - Math.clamp(Math.round(height * (float) dose / capacity), 1, height);
            g.fill(x - 2, line - 1, x + 3, line + 2, INK);
            g.fill(x - 2, line, x + 3, line + 1, GOLD);
        }
    }

    static void lever(GuiGraphicsExtractor g, int x, int y, boolean shut, boolean hot) {
        sprite(g, x, y, (shut ? 16 : 0) + (hot ? 32 : 0), 13, 14, 14);
    }

    static void arrow(GuiGraphicsExtractor g, int x, int y, float phase, boolean warm) {
        int amount = Math.clamp((int) (phase * 34), 0, 33);
        sprite(g, x, y, 104, 0, 33, 12);
        if (amount > 0) sprite(g, x, y, 104, warm ? 24 : 12, amount, 12);
    }

    static void rail(GuiGraphicsExtractor g, int x, int y, int width, float phase, int shade) {
        int edge = x + Math.clamp(Math.round(phase * width), 0, width);
        g.fill(x, y - 1, x + width, y + 3, INK);
        g.fill(x, y, x + width, y + 1, 0xFF475F6A);
        if (edge > x) g.fill(x, y, edge, y + 2, shade);
        g.fill(edge - 2, y - 2, edge + 2, y + 4, INK);
        g.fill(edge - 1, y - 2, edge + 1, y + 3, PAPER);
    }

    static void detents(GuiGraphicsExtractor g, int x, int y, int width, int percent, boolean held) {
        rail(g, x, y, width, percent / 100f, GOLD);
        for (int i = 0; i <= 4; i++) {
            int k = x + Math.round(i * width * .25f);
            g.fill(k - 1, y + 4, k + 1, y + 6, i * 25 == percent ? held ? PAPER : GOLD : 0xFF52717C);
        }
    }

    static int demand(double x, int left, int span) {
        return 25 * Math.clamp((int) Math.round((x - left) * 4.0 / span), 0, 4);
    }

    static void electric(GuiGraphicsExtractor g, int x, int y, int width, Component value, boolean source) {
        sprite(g, x, y - 1, source ? 24 : 12, 0, 10, 10);
        text(g, value, x + 11 + (width - 11) / 2, y, width - 11, source ? MINT : GOLD);
    }
}
