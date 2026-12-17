package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.client.process.CastingCutaway;
import io.github.tki_sor.veilmatics.server.MachinePortsMenu;
import io.github.tki_sor.veilmatics.server.PortStencil;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import org.jspecify.annotations.Nullable;

import static io.github.tki_sor.veilmatics.client.ForgingBench.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.SILVER;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.PAPER;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.RED;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.text;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import io.github.tki_sor.veilmatics.simulation.CastingRun;
import net.minecraft.world.item.Items;
import static io.github.tki_sor.veilmatics.simulation.ProcessWater.CAPACITY_MB;

final class CastingGauge {
    private static final ItemStack IRON = new ItemStack(Items.IRON_INGOT);
    private static final ItemStack COPPER = new ItemStack(Items.COPPER_INGOT);
    private static final ItemStack FUEL_ICON = new ItemStack(Items.COAL);
    private static final ItemStack STEEL = new ItemStack(ContentRegistry.STEEL_PLATE.get());
    private static final ItemStack STRIP = new ItemStack(ContentRegistry.COPPER_STRIP.get());
    private static final ItemStack PLATE = new ItemStack(ContentRegistry.IRON_PLATE.get());
    private static final Component TITLE = Component.translatable("tech.veilmatics.casting");
    private static final Component DIRECT = Component.translatable("tooltip.veilmatics.item.continuous_caster.hot");
    private static final Component INSTALL = Component.translatable("tooltip.veilmatics.item.chill_roll.link");
    private static final Component COAL = Component.translatable("tooltip.veilmatics.item.carbon_head.fuel");

    private CastingGauge() {}

    static @Nullable List<Component> draw(GuiGraphicsExtractor g, MachinePortsMenu m, int mx, int my) {
        g.fill(0, 0, 204, 19, 0xff192b31);
        CastingCutaway.frame(g);
        header(g, m, TITLE);
        int code = m.programCode();
        boolean head = (code & 0x4000) != 0;
        int metal = CastingRun.material(code);
        if (metal == 0) metal = head ? CastingRun.STEEL : CastingRun.IRON;
        boolean copper = metal == CastingRun.COPPER;
        int width = Math.clamp(code >>> 11 & 7, 1, CastingRun.LANES);
        int count = Math.min(width, CastingRun.count(code));
        int heat = Math.min(count, CastingRun.warmCount(code));
        int coal = CastingRun.paidCarbon(code);
        var batch = new CastingRun(metal, Math.max(1, count), heat, coal);
        socket(g, m, FEED, copper ? COPPER : IRON, 10, 35);
        if (head) socket(g, m, FUEL, FUEL_ICON, 10, 66);
        socket(g, m, PRODUCT, copper ? STRIP : head ? STEEL : PLATE, 176, 48);
        int y = 82 - Math.clamp(Math.ceilDiv(48*m.waterMb(), CAPACITY_MB), 0, 48);
        if (y < 82) {
            g.fill(35, y, 51, 82, 0xff286683);
            g.fill(37, y, 39, 82, 0xff4e96b1);
            g.fill(35, y, 51, y+1, 0xff82d8f2);
        }
        for (int i = 1; i < 4; i++) g.fill(47, 82-i*12, 51, 83-i*12, SILVER);
        text(g, face(m, WATER), 43, 85, 31, m.faultPort() == WATER ? RED : SILVER);
        boolean paid = m.mode() == ProcessBuffer.RUNNING && CastingRun.poured(code);
        float progress = paid ? 1 : Math.clamp((float)m.storedJ() / batch.joules(), 0, 1);
        CastingCutaway.draw(g, progress, metal, width, count, heat, m.faultPort() == PRODUCT, m.waterMb() > 0);
        text(g, Component.translatable("status.veilmatics.continuous_caster.lanes", count, width),
                73, 22, 115, PAPER);
        text(g, Component.literal(m.waterMb() + " mB"), 166, 22, 68, 0xff83cee6);
        text(g, Component.translatable("status.veilmatics.continuous_caster.warm", heat), 85, 85, 53, SILVER);
        if (head) text(g, Component.translatable("status.veilmatics.continuous_caster.carbon", coal),
                139, 85, 54, PAPER);
        meter(g, m, batch.joules());
        var role = target(PortStencil.CASTER, mx, my);
        if (role == null || role == FUEL && !head) return null;
        return explain(m, role, batch.joules(), batch.ticks(), role == FUEL ? COAL : role == PRODUCT ? INSTALL : DIRECT);
    }
}
