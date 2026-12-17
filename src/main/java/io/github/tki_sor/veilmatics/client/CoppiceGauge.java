package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.ForgingBench.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.simulation.Coppice.*;
import static io.github.tki_sor.veilmatics.simulation.EngineeringUnits.duration;
import static io.github.tki_sor.veilmatics.simulation.EngineeringUnits.volume;

import io.github.tki_sor.veilmatics.server.CoppiceMillBlock;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.server.MachinePortsMenu;
import io.github.tki_sor.veilmatics.server.PortStencil;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/// One mark per bed, grouped by exposure rather than claiming a particular
/// orchard layout. Sunlight changes the meter, never the price of one log.
final class CoppiceGauge {
    private static final ItemStack LOG = new ItemStack(Items.OAK_LOG);
    private static final Component DRAW = Component.literal(volume(WATER_MB));

    private CoppiceGauge() {}

    static @Nullable List<Component> draw(GuiGraphicsExtractor g, MachinePortsMenu m, int mx, int my, double now) {
        int profile = m.programCode(), size = beds(profile), sunny = lit(profile);
        int ticks = cycle(sunny);
        boolean run = m.mode() == ProcessBuffer.RUNNING, jam = m.mode() == ProcessBuffer.JAMMED;
        g.fill(0, 0, 204, 122, 0xff172c34);
        g.fill(0, 0, 204, 19, 0xff12232b);
        if (sunny > 0 || m.mode() == ProcessBuffer.PAUSED) header(g, m, LOG.getHoverName());
        else text(g, CoppiceMillBlock.detail(profile), 102, 6, 191, fault(profile) == NIGHT ? SILVER : GOLD);
        g.fill(8, 28, 30, 82, INK);
        glass(g, m.waterMb(), WATER_MB);
        text(g, DRAW, 24, 86, 44, WATER);
        for (int i = 0; i < LIMIT; i++) {
            int x = 48 + i % 4 * 18, y = 25 + i / 4 * 14;
            g.fill(x, y, x + 16, y + 12, INK);
            if (i >= size) continue;
            boolean lit = i < sunny;
            g.fill(x + 2, y + 9, x + 14, y + 11, 0xffa56f47);
            g.fill(x + 4, y + 5, x + 8, y + 9, lit ? 0xff55835f : 0xff3d5655);
            g.fill(x + 8, y + 3, x + 12, y + 7, lit ? 0xff9cba62 : 0xff526666);
            g.fill(x + 7, y + 6, x + 9, y + 9, lit ? 0xffbfcf78 : 0xff627671);
        }
        text(g, Component.translatable(CoppiceMillBlock.KEY + "canopy", sunny, size), 83, 86, 79, sunny > 0 ? MINT : SILVER);
        g.fill(121, 51, 169, 53, 0xff557a77);
        gate(g, 142, 52, jam, run && !WorkshopMotion.reduced(), now);
        socket(g, m, Role.PRODUCT, LOG, 162, 43);
        if (ticks > 0) text(g, Component.literal(duration(ticks / 20d)), 170, 27, 50, SILVER);
        g.fill(4, 98, 200, 119, INK);
        g.fill(74, 106, 143, 111, 0xff3a515b);
        meter(g, m, JOULES);
        var role = target(PortStencil.COPPICE, mx, my);
        if (role == null) return mx >= 45 && mx <= 119 && my >= 25 && my < 94
                ? List.of(CoppiceMillBlock.detail(profile), Component.translatable(CoppiceMillBlock.KEY + "forecast")) : null;
        if (role == Role.WATER) return explain(m, role, JOULES, ticks,
                line("supply", volume(m.waterMb()), volume(ProcessWater.CAPACITY_MB)),
                line("retort.dose", volume(WATER_MB), m.waterMb() / WATER_MB));
        return explain(m, role, JOULES, ticks);
    }
}
