package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.ForgingBench.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.server.CrystalRetortBlock.*;
import static io.github.tki_sor.veilmatics.simulation.EngineeringUnits.energy;
import static io.github.tki_sor.veilmatics.simulation.EngineeringUnits.volume;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.process.QuartzWindow;
import io.github.tki_sor.veilmatics.server.CrystalBedBlock;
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

final class RetortGauge {
    private static final ItemStack SAND = new ItemStack(Items.SAND);
    private static final ItemStack SEED = new ItemStack(Items.AMETHYST_SHARD);
    private static final ItemStack PLATE = new ItemStack(ContentRegistry.SILICA_PLATE.get());
    private static final ItemStack TANK = new ItemStack(ContentRegistry.SURGE_TANK_ITEM.get());

    private static final ItemStack RACK = new ItemStack(ContentRegistry.CRYSTAL_BED_ITEM.get());

    private RetortGauge() {}

    static @Nullable List<Component> draw(GuiGraphicsExtractor g, MachinePortsMenu m, int mx, int my) {
        int program = m.programCode(), loop = program & 3, beds = CrystalBedBlock.count(program);
        int wet = m.waterMb(), dose = waterCost(loop, beds);
        int period = cycle(beds);
        int heat = m.jacketHeatJ(), capacity = m.retortCapacityJ();
        boolean run = m.mode() == ProcessBuffer.RUNNING;
        boolean fault = CrystalBedBlock.broken(program);
        int color = fault ? RED : run ? MINT : m.faultPort() == null ? SILVER : RED;
        g.fill(0, 0, 204, 122, 0xff172c34);
        g.fill(0, 0, 204, 19, 0xff12232b);
        g.fill(6, 6, 9, 14, color);
        if (fault) {
            text(g, CrystalBedBlock.problem(program), 104, 6, 182, RED);
            text(g, line("retort.stopped"), 102, 48, 185, PAPER);
            text(g, line("retort.stored", volume(wet), energy(m.storedJ())), 102, 66, 185, WATER);
            return List.of(CrystalBedBlock.problem(program));
        }
        text(g, MachineRoleLabels.status(PortStencil.RETORT, m.mode(), m.faultPort()), 54, 6, 83, color);
        text(g, line("retort." + loop), 151, 6, 96, loop >= PRIME ? RED : PAPER);

        g.fill(8, 28, 30, 82, INK);
        g.fill(10, 30, 28, 80, 0xff214050);
        glass(g, wet, dose);
        int required = Math.max(1, 48 * dose / ProcessWater.CAPACITY_MB);
        g.fill(26, 79 - required, 31, 80 - required, GOLD);
        g.fill(57, 38, 92, 40, 0xff9b724e);
        g.fill(57, 73, 92, 75, 0xff9b724e);
        g.fill(129, 39, 156, 41, loop == OPEN ? 0xff49636d : WATER);
        g.fill(129, 73, 156, 75, 0xff4c948b);
        socket(g, m, Role.FEED, SAND, 43, 30);
        if (beds == 0) socket(g, m, Role.REAGENT, SEED, 43, 65);
        else {
            g.fill(41, 63, 61, 83, INK);
            g.item(RACK, 43, 65);
            text(g, Component.literal("×" + beds), 51, 85, 30, GOLD);
            text(g, Component.literal("×" + grains(beds)), 70, 28, 18, PAPER);
        }
        socket(g, m, Role.PRODUCT, beds > 0 ? SEED : PLATE, 150, 65);
        text(g, Component.literal("×" + (beds > 0 ? beds : PLATES)), 186, 70, 26, PAPER);
        if (loop == OPEN) {
            text(g, face(m, Role.COOLING), 170, 35, 50, SILVER);
        } else {
            socket(g, m, Role.COOLING, TANK, 150, 26);
            int ink = loop >= PRIME ? RED : GOLD;
            g.fill(171, 30, 196, 39, INK);
            if (heat > 0 && capacity > 0)
                g.fill(172, 31, 172 + Math.clamp(Math.round(23f * heat / capacity), 1, 23), 38, ink);
        }
        float phase = run && (m.recipe() & CUT) != 0 ? 1 : Math.clamp((float) m.storedJ() / WORK_J, 0, 1);
        if (beds > 0) QuartzWindow.nursery(g, 107, 57, beds, phase, -1, color);
        else QuartzWindow.draw(g, 107, 57, (float) wet / ProcessWater.CAPACITY_MB, phase, run, color);
        text(g, Component.literal(volume(dose)), 107, 85, 59, WATER);
        g.fill(4, 98, 200, 119, INK);
        g.fill(74, 106, 143, 111, 0xff3a515b);
        meter(g, m, WORK_J);
        Role role = target(PortStencil.RETORT, mx, my);
        if (beds > 0 && (role == Role.REAGENT || role == null && mx >= 81 && mx < 133 && my >= 33 && my < 81))
            return List.of(line("retort.racks", beds), line("retort.lot", grains(beds), volume(dose), beds),
                    Component.translatable("tooltip.veilmatics.crystal_bed.layout"));
        if (role == null) return null;
        return switch (role) {
            case WATER -> explain(m, role, WORK_J, period,
                    line("supply", volume(wet), volume(ProcessWater.CAPACITY_MB)),
                    line("retort.dose", volume(dose), wet / dose));
            case COOLING -> loop == OPEN
                    ? explain(m, role, WORK_J, period, line("retort.attach"))
                    : explain(m, role, WORK_J, period,
                            Component.translatable("status.veilmatics.crystal_retort.loop." + loop),
                            line("retort.heat", energy(heat), energy(capacity)), line("retort.cool", energy(WORK_J)));
            default -> explain(m, role, WORK_J, period);
        };
    }

    private static void socket(GuiGraphicsExtractor g, MachinePortsMenu m, Role role, ItemStack item, int x, int y) {
        g.fill(x - 2, y - 2, x + 18, y + 18, INK);
        g.fill(x, y + 17, x + 16, y + 18, m.faultPort() == role ? RED : 0xff63848f);
        g.item(item, x, y);
        text(g, face(m, role), x + 8, y + 20, 32, m.faultPort() == role ? RED : SILVER);
    }
}
