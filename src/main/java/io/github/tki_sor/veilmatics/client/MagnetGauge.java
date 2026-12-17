package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.client.process.MagnetCutaway;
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
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.SILVER;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.PAPER;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.RED;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.text;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static io.github.tki_sor.veilmatics.server.MagneticSeparatorBlock.*;
import static io.github.tki_sor.veilmatics.simulation.EngineeringUnits.volume;

final class MagnetGauge {
    private static final ItemStack SAND = new ItemStack(Items.SAND), DUST = new ItemStack(Items.REDSTONE);
    private static final ItemStack STONE = new ItemStack(Items.CALCITE);
    private static final Component BATCH = Component.literal("×" + GRAINS);
    private static final Component TITLE = Component.translatable("tech.veilmatics.magnetic_separation");
    private MagnetGauge() {}

    static @Nullable List<Component> draw(GuiGraphicsExtractor g, MachinePortsMenu m, int mx, int my) {
        g.fill(0, 0, 204, 19, 0xff192b31);
        MagnetCutaway.frame(g);
        header(g, m, TITLE);
        int wet = m.waterMb();
        int y = 80 - Math.clamp(48 * wet / CAPACITY_MB, 0, 48);
        if (wet > 0) {
            g.fill(11, y, 27, 80, 0xff286683);
            g.fill(13, y, 15, 79, 0xff4e96b1);
            g.fill(11, y, 27, y + 1, 0xff82d8f2);
        }
        for (int i = 1; i < 4; i++) g.fill(22, 80 - i * 12, 27, 81 - i * 12, SILVER);
        text(g, face(m, WATER), 19, 84, 33, m.faultPort() == WATER ? RED : SILVER);
        socket(g, m, FEED, SAND, 40, 31);
        text(g, BATCH, 67, 30, 18, PAPER);
        socket(g, m, PRODUCT, DUST, 177, 29);
        socket(g, m, BYPRODUCT, STONE, 177, 67);
        int jam = m.faultPort() == PRODUCT ? 1 : m.faultPort() == BYPRODUCT ? 2 : 0;
        boolean done = m.mode() == ProcessBuffer.RUNNING && (m.recipe() & PAID) != 0;
        float phase = done ? 1 : Math.clamp((float)m.storedJ() / WORK_J, 0, 1);
        MagnetCutaway.draw(g, phase, m.recipe() != 0 && m.mode() != ProcessBuffer.NO_STOCK, wet > 0, jam);
        meter(g, m, WORK_J);
        var role = target(PortStencil.MAGNET, mx, my);
        if (role == null) return null;
        return switch (role) {
            case POWER -> explain(m, role, WORK_J, CYCLE);
            case WATER -> explain(m, role, WORK_J, CYCLE,
                    line("supply", volume(wet), volume(CAPACITY_MB)), line("rinses", volume(WASH_MB), wet / WASH_MB));
            case FEED -> explain(m, role, WORK_J, CYCLE, Component.translatable("tooltip.veilmatics.item.magnetic_separator.purpose"));
            default -> explain(m, role, WORK_J, CYCLE, role == PRODUCT ? DUST.getHoverName() : STONE.getHoverName(), line("both_chutes"));
        };
    }
}
