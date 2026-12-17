package io.github.tki_sor.veilmatics.client.jei;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.CrusherGauge;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.server.OreCrusherBlock;
import io.github.tki_sor.veilmatics.server.OreCrusherBlock.Feed;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.card;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.inside;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.INPUT;
import static mezz.jei.api.recipe.RecipeIngredientRole.OUTPUT;

final class CrusherPlate extends ProcessPlate {
    private final Feed feed;
    private final Component next;

    static MachineRecipe recipe(Feed feed) {
        var first = stack(Port.FRONT, feed.product(), 1);
        var outputs = feed.ore() ? List.of(first, stack(Port.RIGHT, Items.SAND, 1)) : List.of(first);
        return card(Machine.MINING, feed.page(), "crusher." + feed.name().toLowerCase(java.util.Locale.ROOT),
                List.of(stack(Port.REAR, feed.input, 1)),
                List.of(new MachineRecipe.Stack(Port.BOTTOM, List.of(ContentRegistry.ORE_CRUSHER_ITEM.get(),
                        ContentRegistry.CRUSHER_ROLL_ITEM.get()), 1)), outputs,
                new ProcessStats(ProcessStats.Power.GRID_IN, OreCrusherBlock.WORK_J, OreCrusherBlock.CYCLE, 0),
                text(feed.ore() ? "crusher.separate" : "crusher.stages"), text("crusher.run"));
    }

    static void paint(GuiGraphicsExtractor g, MachineRecipe recipe) {
        CrusherGauge.base(g, recipe.outputs().size() == 2);
        CrusherGauge.socket(g, 10, 74, GOLD);
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        ProcessIndicators.stack(builder, INPUT, recipe.inputs().getFirst(), 10, 36);
        ProcessIndicators.retained(builder, recipe.kept().getFirst(), 10, 74, text("crusher.ports"));
        for (int j = 0; j < recipe.outputs().size(); ++j)
            ProcessIndicators.stack(builder, OUTPUT, recipe.outputs().get(j), 177, 33 + j * 37);
    }

    CrusherPlate(MachineRecipe recipe) {
        super(recipe, null, new Track(75, 108, 68));
        feed = Feed.of(recipe.inputs().getFirst().alternatives().getFirst().asItem());
        next = text(feed.ore() ? "crusher.wash" : "crusher.next");
    }

    private int closed() { return preview().setting(0, 0); }

    private void gates(int mask) {
        preview().settingAt(0, mask);
        preview().load(mask == 0 ? 100 : 0, now());
    }

    void inspect(Role role) { gates(role == Role.PRODUCT ? 1 : role == Role.BYPRODUCT && feed.ore() ? 2 : 0); }

    @Override int keyAt(double x, double y) {
        if (inside(x,y,136,30,28,21)) return 0;
        if (feed.ore() && inside(x,y,136,67,28,21)) return 1;
        if (feed != Feed.GRAVEL && inside(x,y,35,74,30,18)) return 2;
        return -1;
    }

    @Override void pressKey(int key) {
        if (key < 2) gates(closed() ^ (1 << key));
        else MachineBook.open(Machine.MINING.recipeId(switch (feed) {
            case IRON -> "riffle_crushed_iron";
            case COPPER -> "riffle_crushed_copper";
            case STONE -> Feed.GRAVEL.page();
            case GRAVEL -> Feed.STONE.page();
        }));
    }

    @Override Component stage(double p) {
        return text(p < .33 ? "crusher.receive" : p < .57 ? "crusher.grind" : "crusher.sieve");
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        int key = keyAt(x,y);
        if (key == 2) tip.add(next);
        else if (key >= 0) tip.add(text((closed() & 1 << key) != 0 ? "crusher.open" : "crusher.close"));
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        float phase = stalled() ? .38f : frame.phase();
        CrusherGauge.cutaway(g, feed, phase, closed());
        if (feed != Feed.GRAVEL) {
            g.fill(35, 74, 65, 92, overKey(2) ? 0xff3b666a : 0xff243e48);
            g.fill(35, 91, 65, 92, MINT);
            ProcessArt.text(g, next, 50, 78, 27, PAPER);
        }
        if (stalled()) ProcessArt.text(g, text("crusher.held"), 41, 104, 55, RED);
        else ProcessArt.text(g, rates().power(), 42, 104, 48, GOLD);
        ProcessArt.text(g, rates().duration(), 172, 104, 46, PAPER);
        ProcessIndicators.rail(g, 75, 108, 68, phase, stalled() ? RED : MINT);
    }
}
