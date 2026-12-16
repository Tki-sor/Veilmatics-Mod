package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.MachinePorts;
import io.github.tki_sor.veilmatics.server.MachinePortsMenu;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.server.RiffleBlock;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/// Two colour-coded cuts and two distinct budgets. A paused, empty table
/// never projects a current ore merely because somebody selected a route.
final class RiffleGauge {
    private static final ItemStack WHITE = new ItemStack(Items.IRON_NUGGET);
    private static final ItemStack GOLD = new ItemStack(Items.COPPER_NUGGET);
    private static final ItemStack ORE_FE = new ItemStack(Items.RAW_IRON);
    private static final ItemStack ORE_CU = new ItemStack(Items.RAW_COPPER);
    private static final int INK = 0xff172530, GREY = 0xffa8bebd, MINT = 0xff5bd4c0;
    private static final int COPPER = 0xffffba76, WATER = 0xff7cd8ee, FAULT = 0xffff7355;
    private RiffleGauge() {}

    static void draw(GuiGraphicsExtractor g, Font font, MachinePortsMenu menu, int x, int y) {
        int code = menu.recipe(), material = code & 3;
        int mode = menu.mode();
        g.fill(x, y, x + 109, y + 62, INK);
        if (material != 0) {
            boolean iron = material == RiffleBlock.IRON;
            boolean mainIron = (code & RiffleBlock.WHITE) != 0;
            int split = mainIron == iron ? 6 : 2;
            g.item(iron ? ORE_FE : ORE_CU, x + 4, y + 8);
            g.fill(x + 22, y + 15, x + 34, y + 17, MINT);
            g.fill(x + 33, y + 7, x + 35, y + 25, MINT);
            cut(g, font, x + 35, y, mainIron, split, menu.faultPort() == MachinePorts.Role.PRODUCT);
            cut(g, font, x + 35, y + 16, !mainIron, 8 - split, menu.faultPort() == MachinePorts.Role.BYPRODUCT);
        } else {
            var line = Component.translatable("status.veilmatics.riffle_table.empty");
            if (mode != ProcessBuffer.PAUSED) g.text(font, line, x + (109 - font.width(line)) / 2, y + 11, GREY, false);
            else {
                g.fill(x + 49, y + 8, x + 53, y + 20, COPPER);
                g.fill(x + 57, y + 8, x + 61, y + 20, COPPER);
            }
        }
        strip(g, font, x + 3, y + 34, menu.waterMb(), ProcessWater.CAPACITY_MB, WATER,
                menu.waterMb() + " mB", mode == ProcessBuffer.DRY);
        strip(g, font, x + 3, y + 48, menu.storedJ(), RiffleBlock.WORK_J, COPPER,
                menu.storedJ() + " J", mode == ProcessBuffer.UNPOWERED);
    }

    private static void cut(GuiGraphicsExtractor g, Font font, int x, int y, boolean iron, int count, boolean full) {
        int ink = full ? FAULT : iron ? GREY : COPPER;
        g.fill(x, y + 7, x + 9, y + 9, ink);
        g.item(iron ? WHITE : GOLD, x + 11, y);
        for (int i = 0; i < count; ++i) g.fill(x + 31 + 4 * i, y + 5, x + 34 + 4 * i, y + 11, ink);
        g.text(font, Integer.toString(count), x + 59, y + 4, ink, false);
    }

    private static void strip(GuiGraphicsExtractor g, Font font, int x, int y,
                              int amount, int capacity, int ink, String label, boolean alarm) {
        g.fill(x, y + 2, x + 46, y + 7, 0xff365062);
        int width = Math.clamp((amount * 46 + capacity - 1) / capacity, 0, 46);
        if (width > 0) g.fill(x, y + 2, x + width, y + 7, ink);
        for (int i = 1; i < 4; i++) g.fill(x + 46 * i / 4, y + 1, x + 1 + 46 * i / 4, y + 4, INK);
        g.text(font, label, x + 102 - font.width(label), y + 1, alarm ? FAULT : ink, false);
    }
}
