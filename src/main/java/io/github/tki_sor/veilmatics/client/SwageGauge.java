package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.MachinePortsMenu;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.server.SwageBlock;
import io.github.tki_sor.veilmatics.server.SwageBlock.Die;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/// The two feed stamps refer to the die pockets only. An external source
/// contributes loose grains at the instant the corresponding cast commits.
final class SwageGauge {
    private static final ItemStack IRON = new ItemStack(Items.IRON_NUGGET);
    private static final ItemStack COPPER = new ItemStack(Items.COPPER_NUGGET);
    private static final ItemStack WHITE = new ItemStack(Items.IRON_INGOT);
    private static final ItemStack ROSE = new ItemStack(Items.COPPER_INGOT);
    private static final int INK = 0xff172530, BASE = 0xff365062, MINT = 0xff5bd4c0;
    private static final int STEEL = 0xffcddfdb, BRONZE = 0xffffb578, FAULT = 0xffff7355;
    private SwageGauge() {}

    static void draw(GuiGraphicsExtractor g, Font font, MachinePortsMenu menu, int x, int y) {
        g.fill(x, y, x + 109, y + 62, INK);
        row(g, font, menu, x, y + 1, Die.IRON);
        row(g, font, menu, x, y + 24, Die.COPPER);
        int width = Math.clamp(menu.storedJ() * 50 / SwageBlock.WORK_J, 0, 50);
        g.fill(x + 4, y + 50, x + 54, y + 56, BASE);
        if (width != 0) g.fill(x + 4, y + 50, x + 4 + width, y + 56, BRONZE);
        String budget = menu.storedJ() + " J";
        g.text(font, budget, x + 104 - font.width(budget), y + 49,
                menu.mode() == ProcessBuffer.UNPOWERED ? FAULT : BRONZE, false);
    }

    private static void row(GuiGraphicsExtractor g, Font font, MachinePortsMenu menu, int x, int y, Die die) {
        boolean iron = die == Die.IRON;
        int ink = iron ? STEEL : BRONZE;
        int pieces = die.filled(menu.recipe());
        boolean blocked = menu.faultPort() == die.output;
        boolean paid = menu.mode() == ProcessBuffer.RUNNING && menu.accelerated() != iron;
        g.item(iron ? IRON : COPPER, x + 3, y + 3);
        for (int i = 0; i < 9; i++) {
            int u = x + 23 + 6 * (i % 3), v = y + 3 + 6 * (i / 3);
            g.fill(u, v, u + 5, v + 5, i < pieces ? ink : BASE);
        }
        g.text(font, pieces + "/9", x + 45, y + 7, ink, false);
        int flow = blocked ? FAULT : paid ? MINT : BASE;
        g.fill(x + 65, y + 10, x + 82, y + 12, flow);
        if (blocked) {
            g.fill(x + 81, y + 4, x + 84, y + 18, flow);
            g.fill(x + 76, y + 4, x + 78, y + 18, flow);
        } else {
            for (int i = 0; i <= 4; i++) g.fill(x + 79 + i, y + 6 + i, x + 80 + i, y + 16 - i, flow);
        }
        g.item(iron ? WHITE : ROSE, x + 88, y + 3);
    }
}
