package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.ForgingBench.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.server.SwageBlock.*;

import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.server.MachinePortsMenu;
import io.github.tki_sor.veilmatics.server.PortStencil;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/// A full nine-grain charge can come from the adjacent chest. Only the
/// two actual die pockets are public; never infer the chest's contents.
final class SwageGauge {
    private static final Identifier SHEET = texture("swage_console");
    private static final ItemStack IRON = new ItemStack(Die.IRON.grain), COPPER = new ItemStack(Die.COPPER.grain);
    private static final ItemStack WHITE = new ItemStack(Die.IRON.bar), ROSE = new ItemStack(Die.COPPER.bar);
    private SwageGauge() {}

    static @Nullable List<Component> draw(GuiGraphicsExtractor g, MachinePortsMenu m, int mx, int my, double time) {
        header(g, SHEET, m, line("twin_cast", PIECES));
        lane(g, m, 39, Die.IRON, time);
        lane(g, m, 77, Die.COPPER, time);
        meter(g, m, WORK_J);
        Role role = target(PortStencil.SWAGE, mx, my);
        if (role == null) return null;
        if (role == Role.POWER) return explain(m, role, WORK_J, CYCLE);
        Die die = my < 58 ? Die.IRON : Die.COPPER;
        if (role == die.output)
            return explain(m, role, WORK_J, CYCLE, (die == Die.IRON ? WHITE : ROSE).getHoverName(), line("other_die"));
        return explain(m, role, WORK_J, CYCLE, line("die_feed", die.filled(m.recipe()), PIECES), line("staged_only"));
    }

    private static void lane(GuiGraphicsExtractor g, MachinePortsMenu m, int y, Die die, double time) {
        boolean iron = die == Die.IRON;
        boolean blocked = m.faultPort() == die.output;
        boolean paid = m.mode() == ProcessBuffer.RUNNING && m.accelerated() != iron;
        int occupied = die.filled(m.recipe());
        int metal = iron ? 0xffe1dfd3 : 0xffffb578;
        g.item(iron ? IRON : COPPER, 10, y - 8);
        for (int i = 0; i < occupied && i < PIECES; i++) {
            int u = 39 + i % 3 * 8, v = y - 10 + i / 3 * 8;
            g.fill(u, v, u + 6, v + 5, iron ? 0xff94adbb : 0xffb96339);
            g.fill(u, v, u + 5, v + 3, metal);
        }
        text(g, Component.literal(occupied + "/" + PIECES), 78, y - 4, 23, metal);
        int drop = paid ? (int) Math.round(8 * (1 - Math.abs(1 - (time % CYCLE) * 2 / CYCLE))) : 0;
        g.fill(111, y - 10, 117, y - 5 + drop, 0xff72929b);
        g.fill(104, y - 6 + drop, 124, y - 1 + drop, 0xff935435);
        g.fill(105, y - 6 + drop, 124, y - 4 + drop, GOLD);
        if (paid) g.fill(106, y + 7, 122, y + 9, metal);
        gate(g, 147, y, blocked, paid, time);
        g.item(iron ? WHITE : ROSE, 169, y - 10);
        text(g, face(m, die.output), 176, y + 7, 44, blocked ? RED : SILVER);
    }
}
