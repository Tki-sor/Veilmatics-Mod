package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.ForgingBench.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.simulation.EngineeringUnits.*;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.HydroHoistBlock;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.server.MachinePortsMenu;
import io.github.tki_sor.veilmatics.server.PortStencil;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.simulation.HydraulicLift;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/// The cage follows the paid part of this lift, even after a brownout.
public final class HoistGauge {
    private static final int RAIL = 0xff435e69, COPPER = 0xffb26b41;
    private static final HydraulicLift START = new HydraulicLift(1, 0);

    private HoistGauge() {}

    static @Nullable List<Component> draw(GuiGraphicsExtractor g, MachinePortsMenu m, int mx, int my) {
        int program = m.programCode();
        var lift = HydroHoistBlock.profile(program);
        var ore = HydroHoistBlock.ore(program);
        var work = lift == null ? START : lift;
        boolean ready = lift != null && ore != null;
        base(g);
        header(g, m, ready ? ore.getDefaultInstance().getHoverName() : Component.empty());
        glass(g, m.waterMb(), work.waterMb());
        g.item(ContentRegistry.POWERED_MINE_ITEM.get().getDefaultInstance(), 46, 38);
        text(g, face(m, Role.SHAFT), 54, 59, 34, ready ? SILVER : RED);
        text(g, face(m, Role.PRODUCT), 170, 59, 47, m.faultPort() == Role.PRODUCT ? RED : MINT);
        if (ready) {
            g.item(ore.getDefaultInstance(), 162, 38);
            text(g, Component.literal("×" + lift.tiers()), 188, 43, 20, PAPER);
        }
        section(g, work, ready ? Math.clamp((float)m.storedJ() / work.joules(), 0f, 1f) : 0f,
                m.mode() == ProcessBuffer.RUNNING, m.faultPort() == Role.PRODUCT);
        if (ready) {
            footprint(g, work);
        } else {
            g.fill(36, 71, 200, 82, INK);
            text(g, HydroHoistBlock.problem(program), 118, 72, 160, GOLD);
        }
        meter(g, m, work.joules());
        var role = target(PortStencil.HOIST, mx, my);
        if (role == null) {
            if (mx < 73 || mx >= 140 || my < 20 || my >= 97) return null;
            return ready ? List.of(stats(lift), recovery(lift)) : List.of(HydroHoistBlock.problem(program));
        }
        if (role == Role.SHAFT && !ready)
            return explain(m, role, work.joules(), HydraulicLift.PERIOD, HydroHoistBlock.problem(program));
        if (role == Role.WATER)
            return explain(m, role, work.joules(), HydraulicLift.PERIOD, line("water_cost", volume(work.waterMb())),
                    recovery(work));
        if (role == Role.PRODUCT && ready)
            return explain(m, role, work.joules(), HydraulicLift.PERIOD, stats(lift));
        return explain(m, role, work.joules(), HydraulicLift.PERIOD);
    }

    public static Component stats(HydraulicLift lift) {
        return Component.translatable(HydroHoistBlock.KEY + "tiers", lift.tiers(), perMinute(lift.perMinute()));
    }

    public static Component recovery(HydraulicLift lift) {
        return Component.translatable(HydroHoistBlock.KEY + "trays", lift.trays(),
                volume(lift.trays() * HydraulicLift.RETURN_MB));
    }

    public static void base(GuiGraphicsExtractor g) {
        g.fill(0, 0, 204, 122, INK);
        g.fill(1, 1, 203, 121, 0xff172e38);
        g.fill(1, 18, 203, 19, RAIL);
        g.fill(5, 96, 199, 97, RAIL);
        g.fill(9, 29, 29, 81, INK);
        g.fill(8, 27, 30, 30, COPPER);
        g.fill(8, 80, 30, 83, RAIL);
        g.fill(73, 105, 144, 112, INK);
        for (int x = 46; x <= 162; x += 116) {
            g.fill(x-3, 35, x+19, 57, RAIL);
            g.fill(x-2, 36, x+18, 56, INK);
        }
    }

    public static void footprint(GuiGraphicsExtractor g, HydraulicLift lift) {
        text(g, Component.literal(volume(lift.waterMb())), 63, 72, 40, WATER);
        text(g, Component.literal(perMinute(lift.perMinute())), 170, 72, 55, MINT);
        text(g, Component.literal(lift.trays() + " / " + lift.tiers() * HydraulicLift.PER_TIER), 105, 85, 60, SILVER);
    }

    public static void section(GuiGraphicsExtractor g, HydraulicLift lift, float progress, boolean run, boolean stuck) {
        tower(g, lift, progress, run, stuck);
        int cells = lift.tiers() * HydraulicLift.PER_TIER;
        for (int i = 0; i < cells; i++) {
            int x = 90 + i % 8 * 4, y = 74 + i / 8 * 2;
            g.fill(x, y, x+3, y+1, i < lift.trays() ? WATER : RAIL);
        }
    }

    /// Shared shaft cross-section. The real machine reports totals, not a
    /// compass map; each shelf denotes one tray, not a particular side.
    public static void tower(GuiGraphicsExtractor g, HydraulicLift lift, float progress, boolean run, boolean stuck) {
        int top = 46 - (lift.tiers() - 1) * 7;
        int lip = run ? MINT : RAIL;
        g.fill(28, 67, 92, 71, INK);
        g.fill(29, 68, 91, 70, run ? WATER : RAIL);
        g.fill(119, 44, 159, 49, INK);
        g.fill(119, 46, 158, 48, stuck ? RED : lip);
        g.fill(151, 41, 154, stuck ? 51 : 45, stuck ? RED : COPPER);
        g.fill(90, top, 120, 70, INK);
        g.fill(87, top, 93, 66, RAIL);
        g.fill(117, top, 123, 66, RAIL);
        for (int tier = 0; tier < lift.tiers(); tier++) {
            int y = 65 - tier * 7;
            g.fill(85, y, 95, y+2, COPPER);
            g.fill(115, y, 125, y+2, COPPER);
            int count = Math.clamp(lift.trays() - tier * HydraulicLift.PER_TIER, 0, HydraulicLift.PER_TIER);
            for (int i = 0; i < count; ++i) {
                int x = (i & 1) == 0 ? 82 - i / 2 * 3 : 125 + i / 2 * 3;
                g.fill(x, y-3, x+3, y+1, INK);
                g.fill(x, y-3, x+2, y-1, run ? WATER : RAIL);
                g.fill(x, y, x+3, y+1, COPPER);
            }
        }
        g.fill(86, top-2, 124, top+2, COPPER);
        g.fill(92, top-3, 118, top-2, GOLD);
        int bottom = 67 - Math.round((58 - top) * progress);
        g.fill(104, top+2, 106, bottom-5, SILVER);
        g.fill(96, bottom-6, 114, bottom, RAIL);
        g.fill(97, bottom-7, 113, bottom-5, stuck ? RED : GOLD);
        g.fill(99, bottom-5, 111, bottom-3, lip);
        g.fill(84, 69, 126, 72, RAIL);
    }
}
