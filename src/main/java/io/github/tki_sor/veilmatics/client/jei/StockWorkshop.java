package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.FreightPlate.icon;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;

import io.github.tki_sor.veilmatics.simulation.BeltTransfer;
import io.github.tki_sor.veilmatics.simulation.press.RollPass;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/// A demonstration on the same four ordinary belts as direct delivery.
/// One work cell holds a piece for the two real paid indexes. Installed
/// machinery determines the part the receiving gauge can count.
enum StockWorkshop {
    PLATE(Items.IRON_INGOT, IRON_BLANK.get(), IRON_PLATE.get(), ROLL_STAND_ITEM.get()),
    STRIP(Items.COPPER_INGOT, COPPER_STRIP.get(), COPPER_STRIP.get(), ROLL_STAND_ITEM.get()),
    CRATE(Items.BARREL, WORKS_CRATE_ITEM.get(), WORKS_CRATE_ITEM.get(), CASING_PRESS_ITEM.get());

    private static final int STEP = BeltTransfer.STANDARD_TICKS;
    // The entry deck receives from the feeder. Neither tool pulls
    // directly from a bin, so no extra pickup tick belongs to a pass.
    private static final int PITCH = RollPass.ticks(false);
    private static final StockWorkshop[] ALL = values();
    private final ItemStack raw, middle, finished, tool;
    private final boolean second;
    private final int lag;

    StockWorkshop(Item raw, Item middle, Item output, Item tool) {
        this.raw = raw.getDefaultInstance();
        this.middle = middle.getDefaultInstance();
        finished = output.getDefaultInstance();
        this.tool = tool.getDefaultInstance();
        second = middle != output;
        lag = 4 * STEP + (second ? 2 : 1) * (RollPass.ticks(false) - STEP);
    }

    static StockWorkshop line(int key) { return ALL[Math.clamp(key, 0, ALL.length - 1)]; }
    private static Component say(String key, Object... args) { return MachineRecipe.text("reorder." + key, args); }
    Component title() { return say("making", finished.getHoverName(), (second ? 2 : 1) * RollPass.WORK_J / 1000); }
    int span(int pieces) { return lag + PITCH * (pieces - 1); }
    int sent(int time, int pieces) { return time < 0 ? 0 : Math.min(pieces, 1 + time / PITCH); }
    int arrived(int time, int pieces) { return sent(time - lag, pieces); }
    Component stage(int time, int pieces) {
        if (time < 0) return say("withdraw");
        if (time >= span(pieces)) return say("full");
        return say(sent(time, pieces) < pieces ? "take" : "booked");
    }

    void describe(ITooltipBuilder tip) {
        tip.add(title());
        tip.add(second ? say("double", raw.getHoverName(), middle.getHoverName(), finished.getHoverName())
                : Component.translatable("status.veilmatics.casing_press.pair", raw.getHoverName(), finished.getHoverName()));
        tip.add(say(this == CRATE ? "case_tool" : second ? "two_rolls" : "one_roll"));
        tip.add(say("forecast"));
    }

    static int pick(double x, double y) {
        return y < 87 || y >= 106 || x < 6 || x >= 69 ? -1 : (int) ((x - 6) / 21);
    }

    /// Never replace the product selection buttons with inventory slots.
    /// They choose a workshop setup, not a quantity spent from the bin.
    void selector(GuiGraphicsExtractor g, int hover) {
        g.fill(5, 86, 70, 107, INK);
        for (var line : ALL) {
            int x = 6 + 21 * line.ordinal();
            g.fill(x, 87, x + 20, 106, line.ordinal() == hover ? PAPER : this == line ? GOLD : 0xff476776);
            g.fill(x+1, 88, x + 19, 105, line == this ? 0xff523a2c : 0xff1b3440);
            icon(g, line.finished, x + 10, 96, 16);
        }
    }

    void draw(GuiGraphicsExtractor g, float time, int sent, int done) {
        station(g, 88, time - STEP, sent);
        if (second) station(g, 118, time - STEP - PITCH, sent);
        for (int i = done; i < sent; i++) {
            float age = time - i * PITCH;
            float x;
            ItemStack piece;
            if (age < STEP) {
                x = 43 + 30 * age / STEP;
                piece = raw;
            } else if (age < STEP + PITCH) {
                x = path(88, age - STEP);
                piece = age < STEP + PITCH * .5f ? raw : middle;
            } else if (second && age < STEP + 2 * PITCH) {
                x = path(118, age - STEP - PITCH);
                piece = age < STEP + PITCH * 1.5f ? middle : finished;
            } else {
                x = 163 - (lag - age) * 30 / STEP;
                piece = finished;
            }
            g.fill(Math.round(x) - 4, 61, Math.round(x) + 5, 63, 0xffbf7442);
            icon(g, piece, x, 55, 14);
        }
    }

    private static float path(int center, float t) {
        float run = Math.max(0, 1 - t / STEP);
        float release = Math.max(0, 1 - (PITCH - t) / STEP);
        return center + 15 * (release * release - run * run);
    }

    private void station(GuiGraphicsExtractor g, int x, float t, int sent) {
        boolean active = t >= 0 && t < sent * PITCH;
        float phase = active ? t % PITCH / PITCH : 0;
        int nip = Math.round(4 * Math.clamp(Math.min(phase - .22f, .78f - phase) * 5f, 0, 1));
        g.fill(x - 13, 40, x + 13, 65, 0xff42606a);
        g.fill(x - 12, 41, x + 12, 64, INK);
        for (int sign = -1; sign <= 1; sign += 2) {
            int edge = x + (12 - nip) * sign;
            g.fill(edge - 2, 48, edge + 2, 62, 0xffbf7442);
            g.fill(edge - 1, 49, edge + 1, 61, nip == 4 ? GOLD : SILVER);
        }
        g.fill(x - 12, 40, x + 12, 41, active ? MINT : 0xff42606a);
        icon(g, tool, x, 44, 11);
    }
}
