package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.MachinePortsMenu;
import io.github.tki_sor.veilmatics.server.PortStencil;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.server.SalvageBenchBlock.Job;
import io.github.tki_sor.veilmatics.simulation.CellMotion;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import static io.github.tki_sor.veilmatics.client.ForgingBench.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static io.github.tki_sor.veilmatics.server.SalvageBenchBlock.*;

/// An exploded view of this particular job. The sockets are permanent;
/// a second copy of the parts leaves the jaws only on the final cut.
public final class SalvageGauge {
    private static final int EDGE = 0xff38555f, BRASS = 0xffb46c42, STEEL = 0xff7a989f;
    record Stock(ItemStack worn, ItemStack main, ItemStack spare) {}
    private static final List<Stock> STOCK = Job.ALL.stream().map(job -> new Stock(
            job.machine().getDefaultInstance(), new ItemStack(job.main(), job.mainCount),
            new ItemStack(job.spare(), job.spareCount))).toList();

    static Stock stock(Job job) { return STOCK.get(job.ordinal()); }

    private SalvageGauge() {}

    static @Nullable List<Component> draw(GuiGraphicsExtractor g, MachinePortsMenu m, int mx, int my, SalvagePicker picker) {
        var job = Job.read(m.recipe());
        var selected = choice(m.salvageOrder());
        boolean discharged = (m.recipe() & PAID) != 0 && m.mode() == ProcessBuffer.RUNNING;
        int closed = m.faultPort() == PRODUCT ? 1 : m.faultPort() == BYPRODUCT ? 2 : 0;
        CrusherGauge.base(g, true);
        header(g, m, Component.empty());
        meter(g, m, WORK_J);
        if (picker.open) {
            picker.plate(g);
            return null;
        }
        if (selected != null) {
            int floor = keep(m.salvageOrder());
            g.fill(5, 75, 51, 92, INK);
            text(g, Component.translatable("screen.veilmatics.salvage_bench.minimum", floor), 28, 80, 44, MINT);
        }
        float phase = discharged ? .95f : Math.clamp((float) m.storedJ() / WORK_J, 0f, .83f);
        drawBench(g, job, phase, closed);
        if (job != null) {
            var stock = STOCK.get(job.ordinal());
            g.item(stock.worn, 10, 36);
            drawSlot(g, stock.main, 177, 33);
            drawSlot(g, stock.spare, 177, 70);
        }
        text(g, face(m, FEED), 18, 61, 29, SILVER);
        text(g, face(m, PRODUCT), 149, 23, 34, closed == 1 ? RED : MINT);
        text(g, face(m, BYPRODUCT), 149, 60, 34, closed == 2 ? RED : GOLD);
        var role = target(PortStencil.SALVAGE, mx, my);
        if (role == null) return null;
        if (role == FEED && selected != null)
            return explain(m, role, WORK_J, CYCLE, Component.translatable("screen.veilmatics.salvage_bench.protect",
                    keep(m.salvageOrder())));
        if (role == FEED && job == null)
            return explain(m, role, WORK_J, CYCLE, Component.translatable("status.veilmatics.salvage_bench.empty"));
        return explain(m, role, WORK_J, CYCLE);
    }

    private static void drawSlot(GuiGraphicsExtractor g, ItemStack part, int x, int y) {
        g.item(part, x, y);
        if (part.getCount() > 1) g.itemDecorations(Minecraft.getInstance().font, part, x, y);
    }

    public static void drawBench(GuiGraphicsExtractor g, @Nullable Job job, float t, int closed) {
        // A lead screw above and below the opposed copper shoes.
        g.fill(55, 27, 128, 87, INK);
        g.fill(56, 28, 127, 86, 0xff253f4a);
        g.fill(59, 31, 124, 83, 0xff11252e);
        float clamp = CellMotion.eased(t, .20f, .44f) - CellMotion.eased(t, .79f, .98f);
        int travel = Math.round(10 * clamp);
        for (int y = 37; y <= 75; y += 38) {
            g.fill(59, y - 2, 124, y + 3, EDGE);
            g.fill(59, y, 124, y + 1, STEEL);
            for (int x = 62 + travel % 5; x < 123; x += 5) g.fill(x, y - 2, x + 1, y + 2, 0xff27404b);
        }
        g.fill(30, 42, 55, 46, INK);
        int lit = Math.round(25 * CellMotion.eased(t, 0, .19f));
        if (job != null && lit > 0) g.fill(30, 43, 30 + lit, 45, SILVER);
        for (int i = 0; i < 2; ++i) {
            int y = i == 0 ? 41 : 78, color = i == 0 ? MINT : GOLD;
            boolean blocked = (closed & 1 << i) != 0;
            g.fill(127, y - 2, 173, y + 3, INK);
            g.fill(127, y, 173, y + 1, blocked ? RED : color);
            g.fill(142, y - 6, 159, y + 7, INK);
            g.fill(143, y - 5, 158, y + 6, blocked ? 0xff633935 : EDGE);
            if (blocked) {
                g.fill(147, y - 4, 149, y + 5, RED);
                g.fill(152, y - 4, 154, y + 5, RED);
            } else for (int d = 0; d <= 3; ++d)
                g.fill(148 + d, y - 3 + d, 150 + d, y + 4 - d, color);
        }
        if (job != null) {
            var stock = STOCK.get(job.ordinal());
            if (t < 5f / 6) {
                float s = CellMotion.eased(t, 0, .20f);
                drawPart(g, stock.worn, 44 + 47 * s, 44 + 12 * s, 1 + .48f * s);
            } else {
                float s = CellMotion.eased(t, 5f / 6, 1);
                drawPart(g, stock.main, 91 + 39 * s, 49 - 8 * s, .87f);
                drawPart(g, stock.spare, 91 + 39 * s, 64 + 14 * s, .87f);
            }
        }
        for (int i = 0; i < 2; ++i) {
            int x = i == 0 ? 60 + travel : 116 - travel;
            g.fill(x, 36, x + 7, 77, EDGE);
            g.fill(x + 1, 39, x + 6, 75, BRASS);
            g.fill(x + 1, 39, x + 6, 41, GOLD);
            g.fill(x + 2, 50, x + 5, 64, INK);
            g.fill(x + 2, 53, x + 5, 60, job == null ? EDGE : closed == 0 ? MINT : RED);
        }
    }

    private static void drawPart(GuiGraphicsExtractor g, ItemStack stack, float x, float y, float scale) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale, scale);
        g.item(stack, -8, -8);
        g.pose().popMatrix();
    }
}
