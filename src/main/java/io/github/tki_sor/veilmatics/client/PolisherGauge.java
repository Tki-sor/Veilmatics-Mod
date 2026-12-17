package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.ForgingBench.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.server.OpticalPolisherBlock.*;
import static io.github.tki_sor.veilmatics.simulation.EngineeringUnits.duration;
import static io.github.tki_sor.veilmatics.simulation.EngineeringUnits.volume;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.process.LapFace;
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

final class PolisherGauge {
    private static final ItemStack PLATE = new ItemStack(ContentRegistry.SILICA_PLATE.get());
    private static final ItemStack GLASS = new ItemStack(Items.GLASS);
    private static final ItemStack GRIT = new ItemStack(Items.AMETHYST_SHARD);
    private static final ItemStack LENS = new ItemStack(ContentRegistry.LENS_BLANK.get());
    private static final Component PAIR = Component.literal("×" + blanks(CROWN));
    private static final Component SET = Component.literal("×" + blanks(QUARTZ));
    private static final Component DRAW = Component.literal(volume(WATER_MB));
    private static final Component RATE = Component.literal(duration(CYCLE / 20d));

    private PolisherGauge() {}

    static @Nullable List<Component> draw(GuiGraphicsExtractor g, MachinePortsMenu m, int mx, int my, double now) {
        boolean run = m.mode() == ProcessBuffer.RUNNING, jam = m.mode() == ProcessBuffer.JAMMED;
        int wet = m.waterMb();
        int lamp = jam ? GOLD : run ? MINT : m.mode() == ProcessBuffer.UNPOWERED ? INK : SILVER;
        g.fill(0, 0, 204, 122, 0xff172c34);
        g.fill(0, 0, 204, 19, 0xff12232b);
        header(g, m, LENS.getHoverName());
        g.fill(8, 28, 30, 82, INK);
        g.fill(10, 30, 28, 80, 0xff214050);
        glass(g, wet, WATER_MB);
        int mark = 79 - Math.max(1, 48 * WATER_MB / ProcessWater.CAPACITY_MB);
        g.fill(26, mark, 31, mark + 1, GOLD);
        g.fill(57, 36, 85, 38, 0xff6b959c);
        g.fill(58, 65, 85, 67, 0xffb47b54);
        g.fill(127, 53, 168, 55, 0xff507881);
        gate(g, 146, 54, jam, run && !WorkshopMotion.reduced(), now);
        int count = blanks(m.recipe());
        socket(g, m, Role.FEED, count == blanks(QUARTZ) ? PLATE : GLASS, 41, 27);
        if (count == 0) g.item(PLATE, 54, 27);
        socket(g, m, Role.REAGENT, GRIT, 41, 61);
        socket(g, m, Role.PRODUCT, LENS, 162, 45);
        if (count != 0) text(g, count == blanks(QUARTZ) ? SET : PAIR, 191, 50, 18, MINT);
        text(g, RATE, 170, 29, 39, SILVER);
        boolean issued = (m.recipe() & PAID) != 0;
        float phase = issued ? 1 : Math.clamp((float) m.storedJ() / WORK_J, 0, 1);
        LapFace.draw(g, 107, 54, !issued && m.storedJ() > 0 ? count : 0, phase, wet >= WATER_MB, lamp);
        text(g, DRAW, 107, 85, 59, WATER);
        g.fill(4, 98, 200, 119, INK);
        g.fill(74, 106, 143, 111, 0xff3a515b);
        meter(g, m, WORK_J);
        var role = target(PortStencil.POLISHER, mx, my);
        if (role == null) return null;
        if (role == Role.WATER) return explain(m, role, WORK_J, CYCLE,
                line("supply", volume(wet), volume(ProcessWater.CAPACITY_MB)),
                line("retort.dose", volume(WATER_MB), wet / WATER_MB));
        return explain(m, role, WORK_J, CYCLE);
    }
}
