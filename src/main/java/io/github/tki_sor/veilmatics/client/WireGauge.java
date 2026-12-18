package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.client.process.WireCutaway;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.server.MachinePortsMenu;
import io.github.tki_sor.veilmatics.server.PortStencil;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.simulation.WireRun;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.SHAFT_ITEM;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.POWER_CABLE_ITEM;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.COPPER_STRIP;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.COPPER_WIRE;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.MOTOR_COIL;
import static io.github.tki_sor.veilmatics.client.ForgingBench.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static io.github.tki_sor.veilmatics.server.WireMillBlock.*;
import static io.github.tki_sor.veilmatics.simulation.EngineeringUnits.*;

/// The inlet, delivery, shaft and cable all remain directly selectable.
final class WireGauge {
    private static final ItemStack BAR = new ItemStack(Items.COPPER_INGOT), STRIP = new ItemStack(COPPER_STRIP.get());
    private static final ItemStack WIRE = new ItemStack(COPPER_WIRE.get()), COIL = new ItemStack(MOTOR_COIL.get());
    private static final ItemStack DRIVE = new ItemStack(SHAFT_ITEM.get()), CABLE = new ItemStack(POWER_CABLE_ITEM.get());
    private static final Component DRAW = line("wire.draw"), WIND = line("wire.wind");
    private static final int FRAME = 0xff44606d;

    private WireGauge() {}

    static @Nullable List<Component> draw(GuiGraphicsExtractor g, MachinePortsMenu m, int mx, int my, double time) {
        int pass = m.programCode();
        int heads = WireRun.heads(pass);
        boolean running = m.mode() == ProcessBuffer.RUNNING;
        boolean hydraulic = m.accelerated() && running;
        int turning = running ? WireRun.active(pass) : 0;
        int n = Integer.bitCount(heads);
        int active = Integer.bitCount(turning);
        int mechanical=running?(pass>>>14)&3:0;
        boolean strip = WireRun.strip(pass), drawingStrip = running && WireRun.payingOff(pass);
        boolean jam = m.mode() == ProcessBuffer.JAMMED;
        float phase = running && !WorkshopMotion.reduced() ? (float)(time % CYCLE) / CYCLE : .25f;
        g.fill(0, 0, 204, 122, INK);
        g.fill(1, 1, 203, 121, 0xff172c36);
        g.fill(1, 18, 203, 19, FRAME);
        header(g, m, n == 0 || drawingStrip ? DRAW : WIND);
        socket(g, m, FEED, n > 0 ? WIRE : strip ? STRIP : BAR, 13, 40);
        if (n == 0 && !running) g.item(STRIP, 24, 46);
        socket(g, m, PRODUCT, n > 0 ? COIL : WIRE, 175, 40);
        WireCutaway.draw(g, 51, 24, phase, drawingStrip ? 0 : heads, turning, running, strip,
                jam ? RED : running ? MINT : FRAME,m.windingMandrel()>>>6,m.windingMandrel()&63);
        gate(g, 162, 47, jam, running, time);
        var ratio = drawingStrip ? line("wire.payoff", active, 2 * active) : n == 0 ? line("wire.yield") : line("wire.heads", active, n);
        text(g, ratio, 101, 74, 155, jam ? RED : GOLD);
        g.fill(7, 89, 197, 90, FRAME);
        g.fill(94, 93, 95, 117, FRAME);
        g.item(DRIVE, 9, 97);
        text(g, face(m, SHAFT), 46, 101, 34, SILVER);
        g.fill(71, 103, 85, 107, hydraulic||mechanical>0 ? MINT : FRAME);
        g.item(CABLE, 102, 97);
        text(g, face(m, POWER), 136, 101, 34, SILVER);
        text(g, Component.literal(power(m.watts())), 175, 101, 43, m.faultPort() == POWER ? RED : MINT);
        Role role = target(PortStencil.WIRE, mx, my);
        if (role == null) return null;
        int electric = Math.max(0,Math.max(1,n) - (hydraulic ? 1 : mechanical));
        Component hint = Component.translatable("tooltip.veilmatics.item." + (role == POWER || role == SHAFT
                ? n == 0 ? "wire_mill.drive" : "winding_head.power" : n == 0 ? "wire_mill.purpose" : "winding_head.purpose"));
        return explain(m, role, electric * WORK_J, CYCLE, hint);
    }
}
