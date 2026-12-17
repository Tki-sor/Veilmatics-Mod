package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.ForgingBench.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.server.PlatingBathBlock.*;
import static io.github.tki_sor.veilmatics.simulation.EngineeringUnits.duration;
import static io.github.tki_sor.veilmatics.simulation.EngineeringUnits.volume;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.process.PlatingWindow;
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

final class PlatingGauge {
    private static final ItemStack PLATE = new ItemStack(ContentRegistry.SILICA_PLATE.get());
    private static final ItemStack COPPER = new ItemStack(Items.COPPER_NUGGET);
    private static final ItemStack CHIP = new ItemStack(ContentRegistry.ETCHED_CRYSTAL.get());
    private static final Component CHARGE = Component.literal("×" + NUGGETS);
    private static final Component DRAW = Component.literal(volume(WATER_MB));
    private static final Component RATE = Component.literal(duration(CYCLE / 20d));

    private PlatingGauge() {}

    static @Nullable List<Component> draw(GuiGraphicsExtractor g, MachinePortsMenu m, int mx, int my, double now) {
        boolean run = m.mode() == ProcessBuffer.RUNNING, jam = m.mode() == ProcessBuffer.JAMMED;
        int wet = m.waterMb();
        int lamp = jam ? GOLD : run ? MINT : m.mode() == ProcessBuffer.UNPOWERED ? INK : SILVER;
        g.fill(0, 0, 204, 122, 0xff172c34);
        g.fill(0, 0, 204, 19, 0xff12232b);
        header(g, m, CHIP.getHoverName());
        g.fill(8, 28, 30, 82, INK);
        g.fill(10, 30, 28, 80, 0xff214050);
        glass(g, wet, WATER_MB);
        int mark = 79 - Math.max(1, 48 * WATER_MB / ProcessWater.CAPACITY_MB);
        g.fill(26, mark, 31, mark + 1, GOLD);
        g.fill(57, 36, 85, 38, 0xff6b959c);
        g.fill(58, 65, 85, 67, 0xffb47b54);
        g.fill(127, 53, 168, 55, 0xff507881);
        gate(g, 146, 54, jam, run && !WorkshopMotion.reduced(), now);
        socket(g, m, Role.FEED, PLATE, 41, 27);
        socket(g, m, Role.REAGENT, COPPER, 41, 61);
        text(g, CHARGE, 68, 71, 18, GOLD);
        socket(g, m, Role.PRODUCT, CHIP, 162, 45);
        text(g, RATE, 170, 29, 39, SILVER);
        boolean issued = (m.recipe() & PAID) != 0;
        float phase = issued ? 1 : Math.clamp((float) m.storedJ() / WORK_J, 0, 1);
        PlatingWindow.draw(g, 107, 54, phase, (float) wet / WATER_MB,
                (m.recipe() & FILM) != 0 && !issued, lamp);
        text(g, DRAW, 107, 85, 59, WATER);
        g.fill(4, 98, 200, 119, INK);
        g.fill(74, 106, 143, 111, 0xff3a515b);
        meter(g, m, WORK_J);
        var role = target(PortStencil.PLATING, mx, my);
        if (role == null) return null;
        if (role == Role.WATER) return explain(m, role, WORK_J, CYCLE,
                line("supply", volume(wet), volume(ProcessWater.CAPACITY_MB)),
                line("retort.dose", volume(WATER_MB), wet / WATER_MB));
        return explain(m, role, WORK_J, CYCLE);
    }
}
