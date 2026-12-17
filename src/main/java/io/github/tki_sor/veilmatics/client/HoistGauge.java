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
                m.mode() == ProcessBuffer.RUNNING, m.faultPort() == Role.PRODUCT,
                HydroHoistBlock.source(program) == HydroHoistBlock.COPPER);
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
            return ready ? (lift.weights() == 0 ? List.of(stats(lift), recovery(lift))
                    : List.of(stats(lift), recovery(lift), balances(lift))) : List.of(HydroHoistBlock.problem(program));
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

    public static Component balances(HydraulicLift lift) {
        return Component.translatable(HydroHoistBlock.KEY + "weights", lift.weights(), power(lift.savedWatts()));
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
        text(g, Component.literal(lift.trays() + " / " + lift.capacity()), 105, 85, 60, SILVER);
    }

    private static void section(GuiGraphicsExtractor g, HydraulicLift lift, float progress,
                                boolean run, boolean stuck, boolean copper) {
        tower(g, lift, progress, run, stuck, copper);
        int cells = lift.capacity();
        for (int i = 0; i < cells; i++) {
            int x = 90 + i % 8 * 4, y = 74 + i / 8 * 2;
            g.fill(x, y, x+3, y+1, i < lift.trays() ? WATER : RAIL);
        }
    }

    /// The machine, JEI and the survey page share the same cage travel and
    /// tipping cycle. The trays indicate capacity, not compass orientation.
    public static void tower(GuiGraphicsExtractor g, HydraulicLift lift, float phase, boolean run,
                             boolean stuck, boolean copper) {
        int top = 37 - (lift.tiers() - 1) * 4;
        int ore = copper ? 0xffed995f : 0xffe7c4a5;
        int sweep = run && !WorkshopMotion.reduced() ? Math.round(phase * 80) : -1;
        // The water elbow stays at ground level even on a tall shaft.
        g.fill(28, 66, 100, 71, INK);
        g.fill(29, 67, 96, 70, run ? 0xff4185a1 : RAIL);
        if (sweep >= 0) {
            int x = 29 + sweep % 53;
            g.fill(x, 68, x+9, 69, WATER);
        }
        for (int x = 35; x <= 80; x += 45) {
            g.fill(x, 65, x+2, 72, COPPER);
            g.fill(x, 66, x+2, 67, GOLD);
        }
        // Gravity chute from the upper landing to the outlet.
        int deck = top + 8;
        g.fill(118, deck-1, 146, deck+4, INK);
        g.fill(142, deck, 146, 48, INK);
        g.fill(144, 44, 159, 49, INK);
        g.fill(120, deck+2, 143, deck+3, COPPER);
        g.fill(147, 47, 159, 48, stuck ? RED : RAIL);
        g.fill(151, 41, 154, stuck ? 51 : 45, stuck ? RED : COPPER);
        if (!stuck && run && phase >= .80f && phase < .99f) {
            float transit = (phase - .80f) / .19f;
            int x = transit < .55f ? 117 + Math.round(48 * transit)
                    : transit < .8f ? 143 : 143 + Math.round(68 * (transit - .8f));
            int y = deck + Math.round((46 - deck) * Math.clamp((transit - .55f) * 4, 0, 1));
            g.fill(x-1, y-1, x+3, y+2, ore);
            g.fill(x, y-2, x+2, y-1, PAPER);
        }
        // The cooling shelves are independent: eight short returns per stage.
        g.fill(87, top, 123, 69, INK);
        for (int side = -1; side <= 1; side += 2) {
            int x = 105 + side * 15;
            g.fill(x-3, top, x+3, 68, RAIL);
            g.fill(x+side-1, top, x+side, 68, 0xff70909b);
        }
        for (int tier = 0; tier < lift.tiers(); tier++) {
            int y = 65 - tier * 7;
            g.fill(85, y, 95, y+2, COPPER);
            g.fill(115, y, 125, y+2, COPPER);
            int count = Math.clamp(lift.trays() - tier * HydraulicLift.PER_TIER, 0, HydraulicLift.PER_TIER);
            for (int i = 0; i < count; i++) {
                int x = (i & 1) == 0 ? 82 - i / 2 * 3 : 125 + i / 2 * 3;
                boolean ripple = sweep >= 0 && (sweep / 5 + i / 2 + tier) % 5 == 0;
                g.fill(x, y-3, x+3, y+1, INK);
                g.fill(x, y-3, x+2, y-1, ripple ? WATER : run ? 0xff4f91a5 : RAIL);
                g.fill(x, y, x+3, y+1, COPPER);
            }
        }
        int floor = 68 - Math.round((54 - top) * HoistWorks.travel(phase));
        // Two hoist lines wrap the crown sheaves. The counterweight runs
        // opposite the bucket; both stop where their last paid stroke ended.
        int weight = top + 69 - floor;
        if (lift.weights() > 0) {
            int rest = Math.clamp(weight + 1, top + 3, 59);
            g.fill(77, top+2, 82, 62, INK);
            g.fill(78, top+2, 79, rest, SILVER);
            g.fill(76, rest, 82, rest+5, COPPER);
            g.fill(76, rest, 82, rest+1, GOLD);
        }
        g.fill(94, top+1, 95, weight, SILVER);
        g.fill(93, weight, 96, weight+8, COPPER);
        g.fill(86, top-2, 124, top+2, COPPER);
        g.fill(92, top-3, 118, top-2, GOLD);
        for (int x = 99; x <= 111; x += 12) {
            g.fill(x-1, top+2, x, floor-5, SILVER);
            g.fill(x-3, top-3, x+3, top+4, INK);
            g.fill(x-2, top-2, x+2, top+3, COPPER);
            g.fill(x-1, top-1, x+1, top+1, GOLD);
        }
        int load = Math.round(3 * HoistWorks.charge(phase));
        if (load > 0) {
            g.fill(100, floor-7-load, 111, floor-6, ore);
            g.fill(103, floor-8-load, 107, floor-7-load, PAPER);
        }
        g.fill(96, floor-6, 114, floor, RAIL);
        g.fill(97, floor-7, 113, floor-5, stuck ? RED : GOLD);
        g.fill(99, floor-5, 101, floor-1, COPPER);
        g.fill(109, floor-5, 111, floor-1, COPPER);
        g.fill(103, floor-4, 107, floor-2, run ? MINT : INK);
        g.fill(84, 69, 126, 72, RAIL);
    }
}
