package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.texture;

import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/// A stamped fitting links two diagrams without inventing a consumed ingredient.
record ServiceTag(int x, int y, Route route, @Nullable Component detail, Consumer<ProcessPlate> onOpen) {
    private static final Identifier ICONS = texture("service_tags");

    enum Route {
        PIPE(0, PUMPING.recipeId("pipe_water"), "pump.pipe"),
        BUCKET(1, PUMPING.recipeId("fill_bucket"), "pump.fill"),
        CANOPY(0, PUMPING.recipeId("rain_catchment"), "rain.title"),
        RUNNER(0, PUMPING.recipeId("head_runner"), "runner.title"),
        ARCH(0, PUMPING.recipeId("saddle"), "arch.title"),
        BUFFER(2, PUMPING.recipeId("surge_buffer"), "surge.title"),
        RECUPERATOR(6, STEAM_POWER.recipeId("heat_bank"), "recover.title"),
        WARM_STOCK(8, PRESS.recipeId("hot_iron_ingot"), "press.preheat"),
        MIST(0, STEAM_POWER.recipeId("wet_tower"), "mist.title"),
        JACKET(3, STEAM_POWER.recipeId("surge_cooling"), "cooling.title"),
        SKYLIGHT(4, INFUSION.recipeId("moonlight_cell"), "infusion.moonlight_cell"),
        WHEEL(5, RESONANCE.recipeId("water_cell"), "resonance.water"),
        TUNED(6, RESONANCE.recipeId("tuned_cell"), "resonance.tuned"),
        SUPPLY(6, STEAM_POWER.recipeId("boil_bucket"), "steam.boil"),
        REFINE_IRON(7, ELECTROLYSIS.recipeId("refining_iron"), "mine.refine_iron"),
        REFINE_COPPER(7, ELECTROLYSIS.recipeId("refining_copper"), "mine.refine_copper"),
        COLD_PRESS(8, PRESS.recipeId("cold_nuggets"), "press.nuggets"),
        SORT_IRON(9, MINING.recipeId("sort_iron"), "mine.sort_iron"),
        SORT_COPPER(9, MINING.recipeId("sort_copper"), "mine.sort_copper"),
        PRIMER(10, CONDENSING.recipeId("prime_lines"), "primer.title"),
        STONE(11, CONDENSING.recipeId("cobblestone"), "condense.form");

        final int column;
        final Identifier target;
        final Component hint;

        Route(int column, Identifier target, String name) {
            this.column = column;
            this.target = target;
            this.hint = text("link.open", text(name));
        }

        ServiceTag at(int x, int y) { return at(x, y, null); }
        ServiceTag at(int x, int y, @Nullable Component detail) { return at(x, y, detail, page -> {}); }
        ServiceTag at(int x, int y, @Nullable Component detail, Consumer<ProcessPlate> onOpen) {
            return new ServiceTag(x, y, this, detail, onOpen);
        }
    }

    boolean contains(double mx, double my) {
        return x <= mx && mx < x + 12 && y <= my && my < y + 12;
    }

    void draw(GuiGraphicsExtractor g, boolean hot, boolean held) {
        int row = hot ? held ? 2 : 1 : 0;
        g.blit(GuiPipeline.TEXTURED, ICONS, x, y, route.column * 16, row * 16, 12, 12, 192, 48);
    }
}
