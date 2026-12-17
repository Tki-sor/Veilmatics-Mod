package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.server.MachinePortsMenu;
import io.github.tki_sor.veilmatics.server.OreCrusherBlock.Feed;
import io.github.tki_sor.veilmatics.server.PortStencil;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

import static io.github.tki_sor.veilmatics.client.ForgingBench.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static io.github.tki_sor.veilmatics.server.OreCrusherBlock.*;

/// The running desk and JEI use the same cutaway. Only the preview can close a gate.
public final class CrusherGauge {
    private static final int DECK = 0xff172e38, LIP = 0xff456473, IRON = 0xff89a2a8;
    private static final ItemStack SAND = new ItemStack(Items.SAND);
    private static final String STATUS = "status.veilmatics.ore_crusher.";

    private CrusherGauge() {}

    static @Nullable List<Component> draw(GuiGraphicsExtractor g, MachinePortsMenu m, int mx, int my, double time) {
        var feed = Feed.read(m.recipe());
        boolean running = m.mode() == ProcessBuffer.RUNNING && !WorkshopMotion.reduced();
        boolean split = feed == null || feed.ore();
        int closed = m.faultPort() == PRODUCT ? 1 : m.faultPort() == BYPRODUCT ? 2 : 0;
        base(g, split);
        header(g, m, feed == null ? Component.empty() : feed.input.getDefaultInstance().getHoverName());
        float fraction = Math.clamp((float) m.storedJ() / WORK_J, 0f, 1f);
        if (running) fraction = (float) (time % CYCLE) / CYCLE;
        cutaway(g, feed, fraction, closed);
        if (feed != null) {
            g.item(feed.input.getDefaultInstance(), 10, 36);
            g.item(feed.product().getDefaultInstance(), 177, 33);
            if (split) g.item(SAND, 177, 70);
        }
        text(g, face(m, FEED), 18, 61, 29, SILVER);
        text(g, face(m, PRODUCT), 150, 23, 34, closed == 1 ? RED : MINT);
        if (split) text(g, face(m, BYPRODUCT), 150, 60, 34, closed == 2 ? RED : GOLD);
        meter(g, m, WORK_J);
        Role role = target(PortStencil.CRUSHER, mx, my);
        if (role == null) return null;
        if (role == FEED && feed == null)
            return explain(m, role, WORK_J, CYCLE, Component.translatable(STATUS + "empty"));
        if (role == BYPRODUCT && !split)
            return explain(m, role, WORK_J, CYCLE, Component.translatable(STATUS + "single"));
        return explain(m, role, WORK_J, CYCLE);
    }

    public static void base(GuiGraphicsExtractor g, boolean split) {
        g.fill(0, 0, 204, 122, INK);
        g.fill(1, 1, 203, 121, DECK);
        g.fill(1, 18, 203, 19, LIP);
        g.fill(5, 96, 199, 97, LIP);
        for (int k = 0; k < 3; k++) g.fill(6 + k * 5, 105, 8 + k * 5, 112, LIP);
        socket(g, 10, 36, SILVER);
        socket(g, 177, 33, MINT);
        if (split) socket(g, 177, 70, GOLD);
        g.fill(73, 105, 144, 112, INK);
    }

    public static void socket(GuiGraphicsExtractor g, int x, int y, int ink) {
        g.fill(x - 4, y - 4, x + 20, y + 20, LIP);
        g.fill(x - 3, y - 3, x + 19, y + 19, INK);
        g.fill(x - 3, y + 18, x + 19, y + 19, ink);
    }

    public static void cutaway(GuiGraphicsExtractor g, @Nullable Feed feed, float phase, int closed) {
        int ore = feed == Feed.COPPER ? 0xffeea66d : feed == Feed.IRON ? 0xffe3c4a0 : 0xffa2a8ae;
        boolean split = feed == null || feed.ore();
        int active = feed == null ? LIP : closed == 0 ? MINT : RED;
        // Feed shoe, load edge, then the mouth between the two counter-rotating rolls.
        g.fill(30, 47, 51, 51, INK);
        g.fill(30, 46, 51, 48, IRON);
        g.fill(47, 46, 56, 52, LIP);
        for (int d = 0; d < 8; ++d) {
            g.fill(53 + d * 2, 47 + d, 56 + d * 2, 50 + d, LIP);
            g.fill(53 + d * 2, 46 + d, 56 + d * 2, 47 + d, IRON);
        }
        g.fill(66, 49, 112, 60, INK);
        roll(g, 84, 39, phase, 1);
        roll(g, 84, 71, phase, -1);
        g.fill(76, 52, 92, 53, active);
        if (feed != null && phase < .51f) {
            int x = 34 + Math.round(phase * 100);
            int y = 42 + Math.clamp((x - 51) / 2, 0, 13);
            int r = x < 69 ? 4 : 2;
            g.fill(x - r, y - r, x + r, y + r, 0xff684b3b);
            g.fill(x - r, y - r, x + r - 1, y + r - 1, ore);
            g.fill(x - r + 1, y - r, x, y - r + 1, PAPER);
        }
        branch(g, 41, MINT, (closed & 1) != 0);
        if (split) branch(g, 78, GOLD, (closed & 2) != 0);
        if (feed != null && phase >= .5f) {
            for (int j = 0; j < (split ? 6 : 3); ++j) {
                boolean sand = j >= 3;
                float t = Math.clamp((phase - .5f - .018f * (j % 3)) * 2.24f, 0, 1);
                if (t <= 0 || t >= 1) continue;
                int x = 89 + Math.round(t * 80);
                int y = 55 + Math.round(Math.clamp((x - 110) / 20f, 0f, 1f) * (sand ? 23 : -14)) + j % 3 - 1;
                int tint = sand || feed == Feed.GRAVEL ? 0xffedd3a1 : ore;
                g.fill(x, y - 1, x + 3, y + 1, tint);
            }
        }
    }

    private static void branch(GuiGraphicsExtractor g, int exit, int ink, boolean blocked) {
        g.fill(98, 52, 111, 59, INK);
        for (int k = 0; k < 10; ++k) {
            int y = 55 + (exit - 55) * k / 10;
            int x = 110 + k * 2;
            g.fill(x, y - 3, x + 2, y + 4, INK);
            g.fill(x, y + 3, x + 2, y + 4, ink);
        }
        g.fill(130, exit - 3, 173, exit + 4, INK);
        g.fill(130, exit + 3, 173, exit + 4, ink);
        g.fill(143, exit - 7, 157, exit - 4, LIP);
        g.fill(146, exit - 6, 154, exit + (blocked ? 4 : -2), blocked ? RED : ink);
        if (blocked) for (int i = 0; i < 4; ++i) g.fill(132 + i * 3, exit, 134 + i * 3, exit + 2, GOLD);
        else for (int i = 0; i < 4; ++i) g.fill(166 + i, exit - 3 + i, 167 + i, exit + 4 - i, ink);
    }

    private static void roll(GuiGraphicsExtractor g, int x, int y, float turn, int sign) {
        for (int r = 13; r > 0; r -= 4) {
            int ink = r == 13 ? 0xff546e76 : r == 9 ? INK : 0xffb56c40;
            int a = r * 2 / 3;
            g.fill(x - r, y - a, x + r, y + a, ink);
            g.fill(x - a, y - r, x + a, y + r, ink);
        }
        for (int k = 0; k < 8; k++) {
            double angle = (k * .25 - turn * sign) * Math.PI;
            int tx = (int) Math.round(12 * Math.cos(angle)), ty = (int) Math.round(12 * Math.sin(angle));
            g.fill(x + tx - 2, y + ty - 2, x + tx + 2, y + ty + 2, ty < 0 ? SILVER : IRON);
        }
        g.fill(x - 3, y - 3, x + 3, y + 3, GOLD);
        g.fill(x - 2, y - 1, x + 2, y + 2, 0xff844e32);
    }
}
