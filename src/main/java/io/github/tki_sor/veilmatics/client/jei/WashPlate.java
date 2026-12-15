package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port.BOTTOM;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port.TOP;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.card;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.jei.ProcessLayout.hint;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.GOLD;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.PAPER;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.SILVER;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.WATER;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.texture;
import static io.github.tki_sor.veilmatics.simulation.WashSchedule.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.*;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.server.SluiceBlock;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;

/// A four-stop assay rack for naturally settled nuggets. The upper clock is a
/// single delivery, the lower scale a complete round, never a single 80 s batch.
final class WashPlate extends ProcessPlate {
    private static final Identifier STREAM = texture("wash"), BREAKER = texture("wash_unpack"),
            SCREEN = texture("wash_sift");
    private static final Component SINGLE = Component.literal(EngineeringUnits.duration(Electrical.seconds(LOT_TICKS)));
    private final boolean settling;

    WashPlate(MachineRecipe recipe) {
        super(recipe, null, new Track(12, 110, 148));
        settling = recipe.inputs().isEmpty();
    }

    static List<MachineRecipe> recipes() {
        return List.of(card(Machine.WASHING, "settle", "wash.settle", List.of(), List.of(),
                        List.of(stack(BOTTOM, Items.IRON_NUGGET, IRON_STEPS), stack(BOTTOM, Items.COPPER_NUGGET, 1)),
                        ProcessStats.unpowered(ROUND_TICKS), text("wash.channel"), text("wash.outlet")),
                unpack("iron", Items.RAW_IRON_BLOCK, Items.RAW_IRON),
                unpack("copper", Items.RAW_COPPER_BLOCK, Items.RAW_COPPER),
                sift("iron", Items.IRON_NUGGET, Items.RAW_IRON),
                sift("copper", Items.COPPER_NUGGET, Items.RAW_COPPER));
    }

    private static MachineRecipe unpack(String metal, Item packed, Item raw) {
        return card(Machine.WASHING, "unpack_" + metal, "sluice.unpack", List.of(stack(TOP, packed, 1)),
                List.of(stack(TOP, ContentRegistry.ARCANE_CHIP.get(), 1)),
                List.of(stack(BOTTOM, raw, SluiceBlock.ORE_PER_BLOCK)), ProcessStats.unpowered(LOT_TICKS),
                text("sluice.unpack_bins"));
    }

    private static MachineRecipe sift(String metal, Item sample, Item raw) {
        return card(Machine.WASHING, "sift_" + metal, "sluice.sift",
                List.of(stack(TOP, Items.COBBLESTONE, SluiceBlock.STONE_PER_SIFT), stack(TOP, Items.CHARCOAL, 1)),
                List.of(stack(TOP, sample, 1)), List.of(stack(BOTTOM, raw, 1)), ProcessStats.unpowered(SIFT_TICKS),
                text("sluice.sample", sample.getDefaultInstance().getHoverName()), text("sluice.sift_bins"));
    }

    static Identifier background(MachineRecipe recipe) {
        return switch (recipe.inputs().size()) {
            case 0 -> STREAM;
            case 1 -> BREAKER;
            default -> SCREEN;
        };
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        ProcessLayout.medium(builder, Fluids.WATER, bucket, "flume", 7, 48, 14, 12, text("wash.channel"));
        var output = recipe.outputs();
        if (recipe.inputs().isEmpty()) {
            builder.addSlot(OUTPUT, 179, 37).addItemStacks(output.getFirst().displayStacks())
                    .addRichTooltipCallback(hint(text("wash.iron", SINGLE)));
            builder.addSlot(OUTPUT, 179, 74).addItemStacks(output.getLast().displayStacks())
                    .addRichTooltipCallback(hint(text("wash.copper", SINGLE)));
            return;
        }
        boolean sifting = recipe.inputs().size() == 2;
        builder.addSlot(INPUT, sifting ? 43 : 65, 26).addItemStacks(recipe.inputs().getFirst().displayStacks())
                .addRichTooltipCallback(hint(text(sifting ? "sluice.sift_bins" : "wash.upper")));
        if (sifting) builder.addSlot(INPUT, 70, 26).addItemStacks(recipe.inputs().getLast().displayStacks())
                .addRichTooltipCallback(hint(text("wash.charcoal")));
        builder.addSlot(CRAFTING_STATION, 123, 26).addItemStacks(recipe.kept().getFirst().displayStacks())
                .addRichTooltipCallback(hint(text("wash.selector")));
        builder.addSlot(OUTPUT, 179, 55).addItemStacks(output.getFirst().displayStacks())
                .addRichTooltipCallback(hint(text("wash.lower")));
    }

    @Override String step(double phase) {
        if (!settling) return recipe.inputs().size() == 2 ? "wash_sift" : "wash_unpack";
        return copper(lot(phase)) ? "wash_copper" : "wash_iron";
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        int turns = Math.round((float) Electrical.seconds(stats.ticks()) / 2);
        int wheel = frame.sprite(turns * 8, 12);
        BenchMotion.part(g, 22, 45, (wheel % 6) * 36, (wheel / 6) * 36, 35, 35);
        // The water follows the bed, including each 5 px drop. Its motion is
        // independent of the assay count, but stops on exactly the same frame.
        int shift = frame.sprite(turns, 96);
        for (int i = 0; i < 9; i++) {
            int x = 56 + (shift + 11 * i) % 90;
            int y = 59 + 5 * ((x - 30) / 26) + i % 2;
            g.fill(x, y, x + 3, y + 1, (i & 1) == 0 ? WATER : 0xFF5DA2AF);
        }
        int index = lot(frame.phase());
        boolean copper = settling ? copper(index) : recipe.id().getPath().endsWith("_copper");
        float progress = settling ? frame.phase() * LOTS - index : frame.phase();
        int metal = copper ? GOLD : SILVER;
        for (int i = 0; i < 12; i++) {
            int x = 60 + 26 * (i / 3) + 6 * (i % 3);
            int y = 64 + 5 * (i / 3);
            if (progress * 12 > i) g.fill(x, y, x + 2, y + 1, metal);
        }
        if (settling) {
            ProcessArt.text(g, SINGLE, 34, 30, 33, WATER);
            for (int i = 0; i < LOTS; i++) {
                int x = 61 + i * 24;
                int done = i < index ? 13 : i == index ? Math.round(progress * 13) : 0;
                if (done > 0) g.fill(x, 39, x + done, 40, copper(i) ? GOLD : SILVER);
                if (i == index) g.fill(x, 26, x + 13, 27, metal);
            }
        }
        int drop = Math.round(Math.clamp((progress - .92f) * 12.5f, 0, 1) * 22);
        int outlet = settling ? copper ? 82 : 45 : 63;
        g.fill(154, outlet, 157 + drop, outlet + 1, metal);
        BenchMotion.head(g, 12, 110, 149, frame.phase(), metal);
        ProcessArt.text(g, rates().duration(), 182, 106, 36, PAPER);
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        if (x < 56 && y > 42 && y < 87) tip.add(text("wash.channel"));
        else if (settling && y < 47 && x < 150) tip.add(text("wash.interval", SINGLE));
        else if (settling && x > 163 && y > 95) tip.add(text("wash.round", rates().duration()));
        else if (x > 56 && x < 160 && y >= 53 && y < 91) tip.add(text("wash.pause"));
    }
}
