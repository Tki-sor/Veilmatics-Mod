package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.ForgingBench.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.simulation.EngineeringUnits.duration;
import static io.github.tki_sor.veilmatics.simulation.EngineeringUnits.volume;
import static io.github.tki_sor.veilmatics.simulation.GlassRun.*;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.process.DrawLedge;
import io.github.tki_sor.veilmatics.server.GlassKilnBlock;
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

final class GlassGauge {
    private static final ItemStack SAND_STACK = new ItemStack(Items.SAND);
    private static final ItemStack FLUX = new ItemStack(Items.CALCITE);
    private static final ItemStack GLASS = new ItemStack(Items.GLASS);
    private static final ItemStack PLATE = new ItemStack(ContentRegistry.SILICA_PLATE.get());
    private static final ItemStack PIPE = new ItemStack(ContentRegistry.FLUID_PIPE_ITEM.get());
    private static final ItemStack ROLLER = new ItemStack(ContentRegistry.ANNEALING_ROLL_ITEM.get());
    private static final Component TIME = Component.literal(duration(CYCLE / 20d));
    private static final Component CHARGE = count(SAND);
    private static final Component LONG = count(PLATES);
    private static final Component SHORT = count(BLOCKS);

    private GlassGauge() {}

    private static Component count(int n) { return Component.literal("×" + n); }

    static @Nullable List<Component> draw(GuiGraphicsExtractor g, MachinePortsMenu m, int mx, int my, double now) {
        int program = m.recipe(), n = rollers(program), need = water(n + (m.programCode() >>> 12 & 3)), wet = m.waterMb();
        var fault = GlassKilnBlock.trouble(m.programCode() >>> 8 & 15);
        boolean active = m.mode() == ProcessBuffer.RUNNING && !WorkshopMotion.reduced();
        boolean issued = (program & GlassKilnBlock.PAID) != 0;
        float phase = issued ? 1 : Math.clamp((float) m.storedJ() / WORK_J, 0, 1);
        var product = tubes(program) ? PIPE : n > 0 ? PLATE : GLASS;
        g.fill(0, 0, 204, 122, 0xff172c34);
        g.fill(0, 0, 204, 19, 0xff12232b);
        if (fault == null) header(g, m, product.getHoverName());
        else text(g, fault, 102, 6, 192, GOLD);
        g.fill(8, 28, 30, 82, INK);
        g.fill(10, 30, 28, 80, 0xff214050);
        glass(g, wet, need);
        if (need > 0) {
            int at = 79 - 48 * need / ProcessWater.CAPACITY_MB;
            g.fill(26, at, 31, at + 1, GOLD);
        }
        g.fill(58, 35, 81, 37, 0xff526a73);
        g.fill(58, 67, 81, 69, 0xff526a73);
        g.fill(74, 37, 76, 68, 0xff526a73);
        socket(g, m, Role.FEED, SAND_STACK, 41, 27);
        socket(g, m, Role.REAGENT, FLUX, 41, 61);
        text(g, CHARGE, 65, 41, 14, GOLD);
        if (fault == null) {
            DrawLedge.draw(g, 79, 40, n, phase, active, now);
            if (tubes(program)) DrawLedge.band(g, 79, 40, phase);
            gate(g, 154, 55, m.mode() == ProcessBuffer.JAMMED, active, now);
            socket(g, m, Role.PRODUCT, product, 166, 45);
            text(g, tubes(program) ? count(PIPES) : n > 0 ? LONG : SHORT, 191, 55, 16, GOLD);
            if (n > 0) {
                g.item(ROLLER, 82, 71);
                text(g, count(n), 106, 76, 15, SILVER);
                text(g, Component.literal(volume(need)), 138, 76, 42, wet < need ? RED : WATER);
            }
        } else {
            g.item(ROLLER, 122, 46);
            g.fill(120, 65, 140, 67, GOLD);
        }
        text(g, TIME, 112, 25, 40, SILVER);
        g.fill(4, 98, 200, 119, INK);
        g.fill(74, 106, 143, 111, 0xff3a515b);
        meter(g, m, WORK_J);
        var role = target(PortStencil.GLASS, mx, my);
        if (role == Role.WATER) {
            var supply = line("supply", volume(wet), volume(ProcessWater.CAPACITY_MB));
            if (need == 0) return explain(m, role, WORK_J, CYCLE, supply);
            return explain(m, role, WORK_J, CYCLE, supply, line("retort.dose", volume(need), wet / need));
        }
        if (fault != null && mx >= 74 && my >= 20 && my < 98)
            return List.of(fault, Component.translatable("tooltip.veilmatics.item.annealing_roll.turn"));
        return role == null ? null : explain(m, role, WORK_J, CYCLE);
    }
}
