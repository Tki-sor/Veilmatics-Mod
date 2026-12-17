package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.GEOLOGIC_SAMPLER;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;

import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.server.DeepLodes;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/// The exercise is one reproducible district, not a view of unopened chunks.
/// Bedrock uses the same layout rule as a new world. Surface samples are
/// independent: an iron outcrop can sit above a completely barren district.
final class SurveyPlate extends ProcessPlate {
    private static final int SIZE = 4, PITCH = 23, FIRST = 5, NOTES = 6, SWEEP = 54;
    private static final int SHALE = 0xFF3D535A, COOL = 0xFF9BC4D0, CU = 0xFFE59767;
    private static final ItemStack[] ROCK = {new ItemStack(Items.STONE), new ItemStack(Items.IRON_ORE),
            new ItemStack(Items.TUFF), new ItemStack(Items.COPPER_ORE), new ItemStack(Items.GRANITE)};
    private static final ItemStack FERROUS = new ItemStack(Items.RAW_IRON), COPPER = new ItemStack(Items.RAW_COPPER);
    private static final String NOTE = "message.veilmatics.geologic_sampler.";
    private static final Cell[] SITES = new Cell[SIZE * SIZE];
    private record Cell(ItemStack surface, DeepLodes lode, Component name, Component summary, int ink) {}

    static {
        for (int k = 0; k < SITES.length; k++) {
            int x = k % SIZE, z = k / SIZE;
            var lode = DeepLodes.at(6091L, x * DeepLodes.CELL_SIZE, z * DeepLodes.CELL_SIZE);
            var name = say("area", x, z);
            int ink = switch (lode.material()) {
                case IRON -> COOL;
                case COPPER -> CU;
                case NONE -> SILVER;
            };
            Component summary = say("barren");
            if (lode.present()) {
                var material = Component.translatable("deposit.veilmatics." + lode.material().id());
                String grade = switch (lode.grade()) {
                    case 1 -> "low";
                    case 2 -> "medium";
                    default -> "high";
                };
                summary = say("grade", material, Component.translatable(NOTE + grade));
            }
            SITES[k] = new Cell(ROCK[k % ROCK.length], lode, name, summary, ink);
        }
    }

    private static Component say(String key, Object... args) {
        return MachineRecipe.text("survey." + key, args);
    }

    static MachineRecipe card() {
        return MachineRecipes.card(Machine.MINING, "survey", "survey.title", List.of(),
                List.of(MachineRecipes.stack(Port.TOP, GEOLOGIC_SAMPLER.get(), 1)), List.of(),
                ProcessStats.unpowered(SWEEP), say("map", DeepLodes.CELL_SIZE), say("hint"), say("notes", NOTES));
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        ProcessIndicators.retained(builder, recipe.kept().getFirst(), 107, 26, say("use"), say("sample"), say("notes", NOTES));
    }

    SurveyPlate(MachineRecipe recipe) {
        super(recipe, new Modes(say("rock"), say("deep")), new Track(109, 112, 84), SWEEP);
        preview().select(true, now());
    }

    private int site() { return preview().setting(0, FIRST); }
    private int pages() { return preview().setting(2, 1); }
    private int note(int i) { return (preview().setting(1, FIRST) >>> (4 * i)) & 15; }

    /// Keep the last six unique readings, most recent first, just like the
    /// tool's notebook. Sampling a surface block never changes the notes.
    private void remember(int cell) {
        int packed = cell, count = 1;
        for (int i = 0; i < pages() && count < NOTES; i++) {
            int old = note(i);
            if (old != cell) packed |= old << (4 * count++);
        }
        preview().settingAt(1, packed);
        preview().settingAt(2, count);
    }

    @Override int keyAt(double x, double y) {
        if (x < 4 || x >= 4 + SIZE * PITCH || y < 24 || y >= 24 + SIZE * PITCH) return -1;
        return ((int)x - 4) / PITCH + SIZE * (((int)y - 24) / PITCH);
    }

    @Override void pressKey(int key) {
        preview().settingAt(0, key);
        if (upgraded()) remember(key);
    }

    @Override void selectUpgrade(boolean deep) {
        super.selectUpgrade(deep);
        if (deep) remember(site());
    }

    @Override void describeMode(ITooltipBuilder tip, boolean deep, Ratings ratings) {
        tip.add(say(deep ? "use" : "sample"));
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        int index = keyAt(x, y);
        if (index >= 0) {
            var tile = SITES[index];
            tip.add(tile.name);
            tip.add(tile.surface.getHoverName());
            tip.add(say(upgraded() ? "probe" : "touch"));
        } else {
            tip.add(say("map", DeepLodes.CELL_SIZE));
            tip.add(say("hint"));
            tip.add(say("notes", NOTES));
        }
    }

    @Override Component stage(double phase) { return SITES[site()].name; }
    @Override Component inspectionLabel(double phase) { return say(upgraded() ? "deep" : "rock"); }

    static void paint(GuiGraphicsExtractor g, MachineRecipe recipe) {
        g.fill(0, 19, 204, 122, 0xff12232b);
        g.fill(98, 21, 99, 119, SHALE);
        g.fill(105, 24, 125, 44, SHALE);
        g.fill(106, 25, 124, 43, INK);
        g.fill(105, 49, 197, 94, INK);
        g.fill(107, 50, 195, 58, 0xff586857);
        g.fill(107, 58, 195, 70, 0xff595448);
        g.fill(107, 70, 195, 81, 0xff3e4b50);
        g.fill(107, 81, 195, 93, 0xff25383f);
        for (int i = 0; i < 7; i++) {
            int x = 107 + 13*i, y = 65 + i*5 % 9;
            g.fill(x, y, Math.min(195, x+13), y+3, 0xff333f45);
        }
        g.fill(109, 111, 194, 113, SHALE);
    }

    private static void icon(GuiGraphicsExtractor g, int x, int y, int size, ItemStack item) {
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(x - size / 2f, y - size / 2f);
        pose.scale(size / 16f);
        g.item(item, 0, 0);
        pose.popMatrix();
    }

    private void tile(GuiGraphicsExtractor g, int k) {
        int u = 4 + k % SIZE * PITCH, v = 24 + k / SIZE * PITCH;
        Cell tile = SITES[k];
        boolean marked = false;
        for (int j = 0; j < pages(); j++) if (note(j) == k) { marked = true; break; }
        int edge = overKey(k) ? GOLD : k == site() ? MINT : marked ? tile.ink : SHALE;
        g.fill(u, v, u+22, v+22, edge);
        int rim = k == site() ? 2 : 1;
        g.fill(u+rim, v+rim, u+22-rim, v+22-rim, marked ? INK : 0xff213a40);
        if (!marked || !upgraded()) {
            icon(g, u+11, v+11, 16, tile.surface);
        } else if (tile.lode.present()) {
            icon(g, u+11, v+9, 13, tile.lode.material() == DeepLodes.Material.IRON ? FERROUS : COPPER);
            for (int i = 0; i < tile.lode.grade(); i++) g.fill(u+4+5*i,v+17,u+8+5*i,v+19,tile.ink);
        } else g.fill(u+7, v+10, u+15, v+12, SILVER);
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        for (int k = 0; k < SITES.length; k++) tile(g, k);
        Cell tile = SITES[site()];
        text(g, tile.name, 162, 24, 71, MINT);
        text(g, tile.surface.getHoverName(), 162, 36, 71, PAPER);
        int end = upgraded() ? 85 : 54;
        if (upgraded() && tile.lode.present()) {
            for (int i = 0; i < 3 + 2 * tile.lode.grade(); i++) {
                int x = 111 + i * 9, y = 79 + (i * 7 + site()) % 10;
                g.fill(x, y, x+6, y+3, tile.ink);
                g.fill(x+1, y-1, x+4, y, PAPER);
            }
        }
        int depth = 50 + Math.round((end-50) * (1 - Math.abs(frame.phase()*2 - 1)));
        g.fill(149, 48, 153, depth+1, INK);
        g.fill(150, 48, 152, depth+1, MINT);
        g.fill(146, depth, 156, depth+2, GOLD);
        text(g, upgraded() ? tile.summary : say("surface"), 151, 98, 90, upgraded() ? tile.ink : SILVER);
        int dial = 109 + Math.round(84 * frame.phase());
        g.fill(109, 111, dial+1, 113, MINT);
        g.fill(dial-1, 109, dial+2, 115, GOLD);
    }
}
