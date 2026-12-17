package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.ForgingBench.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static io.github.tki_sor.veilmatics.simulation.EngineeringUnits.*;
import static io.github.tki_sor.veilmatics.simulation.HotBlast.*;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.BlastFoundryBlock;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.server.MachinePortsMenu;
import io.github.tki_sor.veilmatics.server.PortStencil;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.simulation.HotBlast;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/// The number of recuperator rings follows the built column, not its fuel credit.
/// A partly spent charge keeps its original yield even after a height change.
public final class BlastGauge {
    private static final Identifier SHEET = texture("blast_console");
    private static final ItemStack INGOT_FE = new ItemStack(Items.IRON_INGOT), INGOT_CU = new ItemStack(Items.COPPER_INGOT);
    private static final ItemStack FEED_PLATE = ContentRegistry.IRON_PLATE.get().getDefaultInstance(),
            OUTPUT_PLATE = ContentRegistry.STEEL_PLATE.get().getDefaultInstance();
    private BlastGauge() {}

    static @Nullable List<Component> draw(GuiGraphicsExtractor g, MachinePortsMenu m, int mx, int my, double time) {
        int sample = m.programCode();
        var batch = HotBlast.load(sample);
        var furnace = batch.column();
        int credit = credit(sample);
        boolean active = furnace.ready() && m.mode() == ProcessBuffer.RUNNING;
        boolean pouring = active && (sample & POURED) != 0;
        boolean loaded = furnace.ready() && (sample & METAL) != 0;
        boolean upper = loaded && (sample & DROP) != 0;
        boolean iron = (sample & METAL) == IRON;
        boolean blocked = m.faultPort() == PRODUCT;
        header(g, SHEET, m, batch.inductive() ? line("blast_jacket",batch.coils())
                : batch.bulk() ? line("blast_stoves", batch.stoves()) : Component.empty());
        glass(g, m.waterMb(), batch.waterMb());
        meter(g, m, batch.workJ());
        int chosen = sample >>> 12 & 3;
        if (chosen != 0) {
            g.fill(63, 25, 69, 31, INK);
            g.fill(64, 26, 68, 30, chosen == 1 ? SILVER : GOLD);
        }
        var inlet = upper ? line("blast_top") : face(m, FEED);
        text(g, inlet, 52, 46, 33, upper ? GOLD : SILVER);
        if (loaded) {
            g.item(batch.alloy() ? FEED_PLATE : RiffleGauge.sample(iron, batch.rich()), 44, 25);
            if (batch.bulk()) text(g, Component.literal("×" + batch.size()), 67, 35, 16, GOLD);
            g.item(batch.alloy() ? OUTPUT_PLATE : iron ? INGOT_FE : INGOT_CU, 149, 32);
            text(g, Component.literal("×" + batch.output()), 181, 36, 24, blocked ? RED : PAPER);
        }
        var fuel = m.staged(FUEL, 0);
        if (!fuel.isEmpty()) g.item(fuel, 44, 62);
        text(g, line("blast_left", credit), 53, 84, 35, credit > 0 ? GOLD : SILVER);
        tower(g, furnace, banks(sample), time, active, pouring);
        gate(g, 132, 51, blocked, pouring, time);
        text(g, face(m, PRODUCT), 168, 53, 49, blocked ? RED : SILVER);
        if (furnace.ready()) {
            text(g, line(batch.bulk() ? "blast_bulk_rate" : "blast_rate", batch.perMinute()), 167, 69, 58, PAPER);
            text(g, batch.inductive() ? line("blast_turns",energy(batch.workJ()))
                    : batch.bulk() ? line("blast_quantity", batch.size()) : line("blast_yield", furnace.castsPerFuel()), 167, 84, 58, GOLD);
        } else {
            text(g, line("blast_add"), 167, 75, 58, RED);
        }
        Role role = target(PortStencil.BLAST, mx, my);
        if (role == null) {
            if (mx < 73 || mx >= 133 || my < 20 || my >= 98) return null;
            if (batch.inductive()) return List.of(
                    line("blast_induction", furnace.courses(), power(batch.watts())).copy().withColor(GOLD),
                    line("blast_coil_rates", batch.stoves(), batch.coils()),
                    line("blast_charge", batch.size(), batch.output()),
                    line("blast_coil_heat", energy(batch.makeUpJ()), credit));
            if (batch.bulk()) return List.of(
                    line("blast_column", furnace.courses(), power(batch.watts())).copy().withColor(GOLD),
                    line("blast_charge", batch.size(), batch.output()),
                    batch.alloy() ? line("blast_carbon", batch.coal(credit)) : line("blast_shares", batch.heat(), credit),
                    line("blast_seats"));
            return furnace.ready()
                    ? List.of(line("blast_column", furnace.courses(), power(furnace.watts())).copy().withColor(GOLD),
                            line("blast_budget", credit, furnace.castsPerFuel()), line("blast_hold"))
                    : List.of(Component.translatable(BlastFoundryBlock.KEY + "missing"));
        }
        int ticks = batch.ticks();
        return switch (role) {
            case POWER -> explain(m, role, batch.workJ(), ticks, line(batch.inductive() ? "blast_inductor" : batch.bulk() ? "blast_air" : "blast_gear"));
            case WATER -> explain(m, role, batch.workJ(), ticks,
                    line("supply", volume(m.waterMb()), volume(ProcessWater.CAPACITY_MB)),
                    line(batch.bulk() ? "blast_bulk_rinse" : "blast_rinse", volume(batch.waterMb()), m.waterMb() / batch.waterMb()));
            case FEED -> explain(m, role, batch.workJ(), ticks, BlastFoundryBlock.selection(chosen).copy().withColor(GOLD),
                    line("blast_feed"), line(batch.bulk() ? "blast_seats" : "blast_priority"));
            case FUEL -> explain(m, role, batch.workJ(), ticks, batch.alloy() ? line("blast_carbon", batch.coal(credit))
                    : batch.inductive() ? line("blast_no_coal") : batch.bulk() ? line("blast_shares", batch.heat(), credit) : line("blast_coal"),
                    line(batch.inductive() ? "blast_inductor" : "blast_hold"));
            default -> explain(m, role, batch.workJ(), ticks, line("blast_ingot"), line("blast_wait"));
        };
    }

    public static void tower(GuiGraphicsExtractor g, HotBlast furnace, int banks, double time, boolean run, boolean pouring) {
        int h = furnace.ready() ? furnace.courses() : 0;
        for (int i = 0; i < h; ++i) {
            int x = 79 + 3 * i, y = 47 - i * 11;
            g.fill(x, y, 125 - 3 * i, y + 11, INK);
            g.fill(x + 1, y + 1, 124 - 3 * i, y + 9, 0xff41616b);
            g.fill(x, y, 125 - 3 * i, y + 1, SILVER);
            g.fill(x + 3, y + 2, x + 6, y + 8, 0xff6c8a8d);
            g.fill(x + 7, y + 3, 118 - 3 * i, y + 7, 0xff19262e);
            for (int dir = 0; dir < 4; dir++) {
                if ((banks & 1 << (4 * i + dir)) == 0) continue;
                int left = dir < 2 ? 75 : 124, top = y + 1 + 5 * (dir & 1);
                g.fill(left, top, left + 5, top + 4, 0xff713d29);
                g.fill(left, top, left + 5, top + 1, run ? GOLD : 0xffc47b4e);
            }
            if (run) {
                int p = (int) ((time * 1.4 + i * 6) % 16);
                g.fill(x + 8, y + 4, 117 - 3 * i, y + 6, 0xffaf5531);
                g.fill(92 + p, y + 4, 96 + p, y + 6, GOLD);
            }
        }
        if (h > 0) {
            int y = 54 - h * 11;
            g.fill(90, y, 114, y + 4, 0xffb46d45);
            g.fill(89, y, 115, y + 1, GOLD);
        }
        if (run) {
            g.fill(94, 64, 110, 69, 0xffc36536);
            if (pouring) g.fill(100, 68, 104, 80, GOLD);
            g.fill(95, 78, 109, 81, pouring ? GOLD : 0xff8b4930);
        }
    }
}
