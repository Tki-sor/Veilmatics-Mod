package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.ForgingBench.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static io.github.tki_sor.veilmatics.server.RiffleBlock.*;
import static io.github.tki_sor.veilmatics.simulation.EngineeringUnits.volume;
import static io.github.tki_sor.veilmatics.simulation.MineCycle.MAIN_NUGGETS;
import static io.github.tki_sor.veilmatics.simulation.MineCycle.SECONDARY_NUGGETS;

import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.server.MachinePortsMenu;
import io.github.tki_sor.veilmatics.server.PortStencil;
import io.github.tki_sor.veilmatics.server.PoweredMineBlock.SortingRoute;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/// The outlet split belongs to the sampled stroke, not to a guessed input.
/// When the table is idle only the selector name and real tank remain visible.
final class RiffleGauge {
    private static final int WATER_COLOR = io.github.tki_sor.veilmatics.client.process.ProcessArt.WATER;
    private static final Identifier SHEET = texture("riffle_console");
    private static final ItemStack WHITE_GRAIN = new ItemStack(Items.IRON_NUGGET), ROSE = new ItemStack(Items.COPPER_NUGGET);
    private static final ItemStack ORE_FE = new ItemStack(Items.RAW_IRON), ORE_CU = new ItemStack(Items.RAW_COPPER);
    private static final SortingRoute[] SELECTORS = SortingRoute.values();
    private static final String TABLE = "status.veilmatics.riffle_table.";
    private RiffleGauge() {}

    static @Nullable List<Component> draw(GuiGraphicsExtractor g, MachinePortsMenu m, int mx, int my, double time) {
        int selector = Math.clamp(m.programCode(), 0, SELECTORS.length - 1);
        var setting = Component.translatable(TABLE + SELECTORS[selector].getSerializedName());
        header(g, SHEET, m, setting);
        int sample = m.recipe(), ore = sample & 3;
        boolean loaded = ore == IRON || ore == COPPER;
        boolean iron = ore == IRON, firstIron = (sample & WHITE) != 0;
        boolean run = m.mode() == ProcessBuffer.RUNNING && loaded;
        boolean delivered = run && (sample & PAID) != 0;
        int wet = m.waterMb();
        int h = Math.clamp((48 * wet + ProcessWater.CAPACITY_MB - 1) / ProcessWater.CAPACITY_MB, 0, 48);
        if (h > 0) {
            g.fill(11, 79 - h, 27, 79, 0xff24768f);
            g.fill(13, 79 - h, 15, 79, 0xff529faf);
            g.fill(11, 79 - h, 27, 80 - h, WATER_COLOR);
        }
        for (int i = 0; i < 16; i++)
            g.fill(i % 4 == 3 ? 21 : 24, 76 - 3 * i, 27, 77 - 3 * i, 0xff9dbec3);
        text(g, Component.literal(volume(wet)), 31, 85, 48, wet < WASH_MB ? RED : WATER_COLOR);
        if (loaded) g.item(iron ? ORE_FE : ORE_CU, 44, 36);
        if (run) tumble(g, firstIron, time);
        outlet(g, m, PRODUCT, 37, loaded, firstIron, firstIron == iron, delivered, time);
        outlet(g, m, BYPRODUCT, 75, loaded, !firstIron, firstIron != iron, delivered, time);
        meter(g, m, WORK_J);
        Role role = target(PortStencil.RIFFLE, mx, my);
        if (role == null) return null;
        return switch (role) {
            case POWER -> explain(m, role, WORK_J, CYCLE);
            case WATER -> explain(m, role, WORK_J, CYCLE,
                    line("supply", volume(wet), volume(ProcessWater.CAPACITY_MB)),
                    line("rinses", volume(WASH_MB), wet / WASH_MB));
            case FEED -> explain(m, role, WORK_J, CYCLE, loaded
                    ? (iron ? ORE_FE : ORE_CU).getHoverName() : Component.translatable(TABLE + "empty"));
            default -> explain(m, role, WORK_J, CYCLE, setting, line("both_chutes"));
        };
    }

    private static void tumble(GuiGraphicsExtractor g, boolean ironFirst, double time) {
        int t = (int) (time * 2) % 48;
        g.fill(36 + t % 25, 68, 41 + t % 25, 69, WATER_COLOR);
        for (int n = 0; n < 7; n++) {
            int step = (t + n * 7) % 48;
            boolean upper = n % 2 == 0;
            int y = 55 + (upper ? -1 : 1) * (step / 3 + (n * 5) % 8);
            int x = 75 + step;
            g.fill(x, y, x + 3, y + 2, upper == ironFirst ? PAPER : GOLD);
        }
    }

    private static void outlet(GuiGraphicsExtractor g, MachinePortsMenu m, Role role, int y, boolean loaded,
                               boolean iron, boolean primary, boolean delivered, double time) {
        boolean closed = m.faultPort() == role;
        int ink = closed ? RED : iron ? SILVER : GOLD;
        gate(g, 141, y, closed, delivered, time);
        if (loaded) {
            g.item(iron ? WHITE_GRAIN : ROSE, 154, y - 8);
            int count = primary ? MAIN_NUGGETS : SECONDARY_NUGGETS;
            text(g, Component.literal("×" + count), 185, y - 4, 22, ink);
        }
        text(g, face(m, role), 174, y + 10, 46, closed ? RED : SILVER);
    }
}
