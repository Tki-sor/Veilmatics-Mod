package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.client.process.LatheCutaway;
import io.github.tki_sor.veilmatics.server.MachinePortsMenu;
import io.github.tki_sor.veilmatics.server.PortStencil;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import org.jspecify.annotations.Nullable;

import static io.github.tki_sor.veilmatics.client.ForgingBench.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.SILVER;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.PAPER;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.RED;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.text;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static io.github.tki_sor.veilmatics.server.GearLatheBlock.*;

final class LatheGauge {
    private static final ItemStack PLATE = new ItemStack(ContentRegistry.STEEL_PLATE.get());
    private static final ItemStack GEAR = new ItemStack(ContentRegistry.STEEL_GEAR.get());
    private static final Component TITLE = Component.translatable("tech.veilmatics.gear_hobbing");
    private LatheGauge() {}

    static @Nullable List<Component> draw(GuiGraphicsExtractor g, MachinePortsMenu m, int mx, int my) {
        g.fill(0, 0, 204, 19, 0xff192b31);
        LatheCutaway.frame(g);
        header(g, m, TITLE);
        socket(g, m, FEED, PLATE, 12, 48);
        socket(g, m, PRODUCT, GEAR, 176, 48);
        int pass = m.programCode();
        int spindle = seats(pass), jobs = active(pass);
        int cost = Math.max(1, jobs) * WORK_J;
        boolean out = m.mode() == ProcessBuffer.RUNNING && delivered(pass);
        float t = out ? 1 : Math.clamp((float) m.storedJ() / cost, 0, 1);
        LatheCutaway.bed(g, t, spindle, jobs, m.faultPort() == PRODUCT, false);
        text(g, Component.translatable("status.veilmatics.gear_lathe.stations", jobs, spindle), 72, 22, 121, PAPER);
        text(g, Component.literal("×" + jobs * PAIR), 164, 22, 43, SILVER);
        meter(g, m, cost);
        var role = target(PortStencil.LATHE, mx, my);
        if (role == null) return null;
        return explain(m, role, cost, CYCLE, Component.translatable("tooltip.veilmatics.item.gear_lathe."
                + (role == POWER ? "cut" : role == FEED ? "batch" : "purpose")));
    }
}
