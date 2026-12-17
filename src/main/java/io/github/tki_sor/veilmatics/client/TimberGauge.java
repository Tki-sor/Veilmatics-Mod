package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.client.process.TimberCutaway;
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
import static io.github.tki_sor.veilmatics.server.TimberMillBlock.*;
import static io.github.tki_sor.veilmatics.simulation.EngineeringUnits.volume;

final class TimberGauge {
    private static final ItemStack[] LOG = TREES.stream().map(k -> k.log().getDefaultInstance()).toArray(ItemStack[]::new);
    private static final ItemStack[] BOARD = TREES.stream().map(k -> k.planks().getDefaultInstance()).toArray(ItemStack[]::new);
    private static final ItemStack SHEET = new ItemStack(Items.PAPER);
    private static final Component BATCH = Component.literal("×" + PLANKS), DOUBLE = Component.literal("×2");
    private static final Component TITLE = Component.translatable("tech.veilmatics.timberworks");
    private TimberGauge() {}

    static @Nullable List<Component> draw(GuiGraphicsExtractor g, MachinePortsMenu m, int mx, int my) {
        g.fill(0, 0, 204, 19, 0xff192b31);
        TimberCutaway.frame(g);
        int count = screens(m.recipe()), cost = water(count);
        int species = colorIndex(m.recipe());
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
        socket(g, m, FEED, LOG[species], 40, 31);
        socket(g, m, PRODUCT, BOARD[species], 177, 29);
        text(g, BATCH, 163, 30, 18, PAPER);
        if (count > 0) {
            socket(g, m, BYPRODUCT, SHEET, 177, 67);
            if (sheets(count) > 1) text(g, DOUBLE, 166, 78, 15, PAPER);
            g.fill(29, 70, 64, 77, 0xff11202a);
            g.fill(29, 72, 64, 74, wet >= cost ? 0xff72bad6 : 0xff88534b);
        } else {
            text(g, Component.translatable("block.veilmatics.pulp_screen"), 179, 73, 42, 0xff658186);
        }
        int jam = m.faultPort() == PRODUCT ? 1 : m.faultPort() == BYPRODUCT ? 2 : 0;
        boolean done = m.mode() == ProcessBuffer.RUNNING && (m.recipe() & PAID) != 0;
        float phase = done ? 1 : Math.clamp((float)m.storedJ() / WORK_J, 0, 1);
        TimberCutaway.draw(g, 61, 36, phase, m.mode() != ProcessBuffer.NO_STOCK && count >= 0,
                count, wet >= cost, jam);
        text(g, reading(count), 103, 89, 134, count < 0 ? RED : SILVER);
        meter(g, m, WORK_J);
        var role = target(PortStencil.SAWMILL, mx, my);
        if (role == null) return null;
        return switch (role) {
            case POWER -> explain(m, role, WORK_J, CYCLE);
            case WATER -> explain(m, role, WORK_J, CYCLE,
                    line("supply", volume(wet), volume(CAPACITY_MB)), cost > 0 ? line("rinses", volume(cost), wet / cost) : reading(count));
            case FEED -> explain(m, role, WORK_J, CYCLE, Component.translatable("tooltip.veilmatics.item.timber_mill.purpose"));
            default -> explain(m, role, WORK_J, CYCLE, role == PRODUCT ? BOARD[species].getHoverName() : SHEET.getHoverName(),
                    reading(count), Component.translatable("tooltip.veilmatics.item.pulp_screen.cost"));
        };
    }
}
