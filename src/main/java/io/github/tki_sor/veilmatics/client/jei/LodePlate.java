package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.retained;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;

import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.server.DeepLodes;
import io.github.tki_sor.veilmatics.server.LodeGaugeBlock;
import io.github.tki_sor.veilmatics.simulation.MineCycle;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;

/// Cross-section through an actual same-ore boundary. A comparator reads the
/// active reserve, not a blended total and not the drill's empty alarm.
final class LodePlate extends ProcessPlate {
    private static final int SEAM = -7 * DeepLodes.CELL_SIZE;
    private static final DeepLodes MAIN = DeepLodes.at(49, SEAM, 25);
    private static final DeepLodes BACK = DeepLodes.at(49, SEAM - 1, 25);
    private static final int HAUL = MineCycle.TICKS, RELAY = HAUL + 20, LOOP = RELAY + HAUL + 20;
    private static final int STONE = 0xFF42535B, BRASS = 0xFFB47948, COPPER = 0xFF814F38;
    private static final int REAR_X = 39, MAIN_X = 77;

    private static Component say(String part, Object... values) {
        return MachineRecipe.text("gauge." + part, values);
    }

    static MachineRecipe card() {
        return MachineRecipes.card(Machine.MINING, "gauge", "gauge.title", List.of(),
                List.of(stack(Port.LEFT, LODE_GAUGE_ITEM.get(), 1), stack(Port.TOP, POWERED_MINE_ITEM.get(), 1),
                        stack(Port.REAR, GEOLOGIC_SAMPLER.get(), 1), stack(Port.BOTTOM, SHAFT_ITEM.get(), MineCycle.shafts(true)),
                        stack(Port.RIGHT, Items.COMPARATOR, 1)), List.of(), ProcessStats.unpowered(LOOP),
                say("fit"), say("survey"), say("arm"));
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        var fittings = recipe.kept();
        retained(builder, fittings.get(0), 95, 31, say("fit"), say("arm"));
        retained(builder, fittings.get(1), MAIN_X - 8, 31, say("line"));
        retained(builder, fittings.get(2), 8, 27, say("survey"), say("arm"));
        retained(builder, fittings.get(3), 8, 60, say("line"));
        retained(builder, fittings.get(4), 133, 27, say("meter"));
    }

    LodePlate(MachineRecipe recipe) {
        super(recipe, new Modes(say("read"), say("auto")), new Track(8, 114, 187), LOOP);
        preview().select(true, now());
    }

    private boolean held() { return preview().setting(0, 0) != 0; }
    private boolean rear(double tick) { return upgraded() && !held() && tick >= RELAY; }

    private int signal(double tick) {
        if (tick < HAUL) return LodeGaugeBlock.strength(1, MAIN.initialUnits());
        if (!rear(tick)) return 0;
        int left = BACK.initialUnits() - (tick >= RELAY + HAUL ? BACK.grade() : 0);
        return LodeGaugeBlock.strength(left, BACK.initialUnits());
    }

    @Override int keyAt(double x, double y) {
        return x >= 130 && x < 198 && y >= 82 && y < 105 ? 0 : -1;
    }

    @Override void pressKey(int key) { preview().settingAt(0, held() ? 0 : 1); }

    @Override Component stage(double phase) {
        double tick = phase * LOOP;
        return say(tick < HAUL ? "last" : rear(tick) ? "back" : "dry");
    }

    @Override Component inspectionLabel(double phase) { return Component.literal(signal(phase * LOOP) + "/15"); }

    @Override void describeMode(ITooltipBuilder tip, boolean fast, Ratings ratings) {
        tip.add(say(fast ? "arm" : "meter"));
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        if (keyAt(x, y) == 0) tip.add(say("hold"));
        else if (x >= 126) tip.add(say("meter"));
        else if (y >= 54) {
            tip.add(say("line"));
            tip.add(say("survey"));
        } else tip.add(say("arm"));
    }

    static void paint(GuiGraphicsExtractor g, MachineRecipe recipe) {
        g.fill(0, 19, 204, 122, 0xFF12232B);
        g.fill(4, 48, 124, 104, STONE);
        g.fill(4, 49, 124, 53, 0xFF708473);
        g.fill(4, 53, 124, 61, 0xFF675D4F);
        g.fill(4, 71, 124, 83, 0xFF364950);
        g.fill(4, 83, 124, 104, 0xFF263943);
        for (int i = 0; i < 8; i++) {
            int x = 4 + 15 * i;
            g.fill(x, 60, x + 14, 61 + i % 3, 0xFF534F48);
            g.fill(x, 79 + i % 3, x + 15, 82, 0xFF2C414A);
        }
        for (int y = 23; y < 103; y += 7) g.fill(57, y, 58, y + 4, GOLD);
        g.fill(31, 36, 66, 41, COPPER);
        g.fill(31, 35, 66, 37, BRASS);
        g.fill(87, 37, 132, 41, COPPER);
        g.fill(87, 37, 132, 38, GOLD);
        seat(g, MAIN_X - 8, 31);
        seat(g, 95, 31);
        seat(g, 8, 60);
        seat(g, 8, 27);
        seat(g, 133, 27);
        g.fill(130, 48, 198, 79, INK);
        for (int i = 0; i < 16; i++) {
            int x = 134 + i * 4;
            g.fill(x, 51, x + 1, i % 5 == 0 ? 57 : 54, i == 0 ? RED : SILVER);
        }
        g.fill(134, 58, 195, 61, STONE);
        g.fill(8, 113, 196, 115, STONE);
    }

    private static void seat(GuiGraphicsExtractor g, int x, int y) {
        g.fill(x - 2, y - 2, x + 18, y + 18, 0xFF55717A);
        g.fill(x - 1, y - 1, x + 17, y + 17, INK);
    }

    private static void column(GuiGraphicsExtractor g, int x, boolean back, boolean active, boolean full, double progress) {
        int top = back ? 32 : 49;
        g.fill(x - 5, top, x + 5, 83, INK);
        g.fill(x - 2, top, x + 2, 79, active ? SILVER : STONE);
        g.fill(x - 2, top, x - 1, 78, active ? PAPER : SILVER);
        for (int h = top; h < 78; h += 16) {
            g.fill(x - 4, h, x + 4, h + 4, active ? BRASS : COPPER);
            g.fill(x - 4, h, x + 4, h + 1, active ? MINT : 0xFF85674D);
        }
        if (full) for (int i = 0; i < (back ? 5 : 1); i++) {
            int at = x + (i % 2 == 0 ? 5 : -4) * i, y = 86 - i * 3 % 7;
            g.fill(at - 3, y - 1, at + 3, y + 2, BRASS);
            g.fill(at - 2, y - 2, at + 2, y, PAPER);
        }
        if (active) {
            int height = top + (int) Math.round((80 - top) * (1 - Math.abs(2 * progress - 1)));
            g.fill(x - 5, height, x + 5, height + 4, BRASS);
            g.fill(x - 4, height, x + 4, height + 1, MINT);
            if (progress >= .5) g.fill(x - 2, height + 1, x + 2, height + 4, PAPER);
        }
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        double tick = LOOP * frame.phase();
        boolean back = rear(tick), last = tick < HAUL;
        int read = signal(tick), ink = read == 0 ? RED : MINT;
        column(g, MAIN_X, false, last, last && tick < HAUL * .5, tick / HAUL);
        column(g, REAR_X, true, back && tick < RELAY + HAUL, true, (tick - RELAY) / HAUL);
        text(g, say("main"), MAIN_X, 93, 35, !back ? PAPER : SILVER);
        text(g, say("back"), REAR_X, 93, 35, back ? MINT : SILVER);
        if (back) g.fill(REAR_X, 36, 67, 38, MINT);
        if (upgraded() && !back) g.fill(109, 44, 112, 47, held() ? RED : GOLD);
        text(g, say(last ? "last" : back ? "back" : "dry"), 175, 31, 47, ink);
        int x = 134 + read * 4;
        g.fill(134, 58, x + 1, 61, ink);
        g.fill(x - 1, 55, x + 2, 63, GOLD);
        text(g, Component.literal(read + " / 15"), 164, 66, 59, ink);
        g.fill(130, 82, 198, 105, overKey(0) ? GOLD : STONE);
        g.fill(131, 83, 197, 104, INK);
        g.fill(135, 88, 146, 99, held() ? RED : STONE);
        g.fill(135, 88, 146, 90, held() ? PAPER : SILVER);
        text(g, say(held() ? "locked" : "free"), 172, 89, 45, held() ? RED : PAPER);
        int at = 8 + Math.round(187 * frame.phase());
        g.fill(8, 113, at + 1, 115, MINT);
        g.fill(101, 111, 102, 117, GOLD);
        g.fill(at - 1, 111, at + 2, 117, PAPER);
    }
}
