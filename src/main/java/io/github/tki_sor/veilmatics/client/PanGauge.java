package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.process.BrineCutaway;
import io.github.tki_sor.veilmatics.server.MachinePortsMenu;
import io.github.tki_sor.veilmatics.server.PortStencil;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

import static io.github.tki_sor.veilmatics.client.ForgingBench.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static io.github.tki_sor.veilmatics.server.CrystalPanBlock.*;

final class PanGauge {
    private static final ItemStack HOIST = new ItemStack(ContentRegistry.HYDRO_HOIST_ITEM.get());
    private static final ItemStack QUARTZ = new ItemStack(Items.QUARTZ);
    private static final ItemStack SHARD = new ItemStack(Items.AMETHYST_SHARD);
    private static final Component ORE = Component.translatable(KEY + "ore");
    private static final Component FULL = Component.translatable(KEY + "stopped");
    private PanGauge() {}

    static @Nullable List<Component> draw(GuiGraphicsExtractor g, MachinePortsMenu m, int mx, int my) {
        int code = m.programCode();
        int n = stored(code);
        boolean copper = (code & 3) == COPPER;
        float t = Math.clamp((float) m.storedJ() / COST, 0, 1);
        g.fill(0, 0, 204, 19, 0xff192b31);
        BrineCutaway.frame(g);
        header(g, m, Component.translatable(KEY + "charges", n, CAPACITY));
        BrineCutaway.layer(g, n, copper, t, m.mode() == ProcessBuffer.RUNNING, m.faultPort() == PRODUCT);
        socket(g, m, SHAFT, HOIST, 28, 40);
        socket(g, m, PRODUCT, n == 0 ? ItemStack.EMPTY : copper ? SHARD : QUARTZ, 175, 48);
        if (n == 0) text(g, idle(code), 102, 23, 193, PAPER);
        else {
            text(g, Component.translatable("jei.veilmatics.brine." + (copper ? "copper" : "iron")),
                    105, 23, 143, PAPER);
            text(g, Component.literal("×" + yieldSize(code)), 183, 33, 35, MINT);
        }
        meter(g, m, COST);
        var port = target(PortStencil.PAN, mx, my);
        if (port != null) return explain(m, port, COST, CYCLE, port == SHAFT ? ORE :
                Component.translatable("tooltip.veilmatics.item.crystal_pan." + (port == POWER ? "purpose" : "connect")));
        if (my >= 35 && my < 90 && mx >= 58 && mx < 155) return List.of(ORE, FULL);
        return null;
    }
}
