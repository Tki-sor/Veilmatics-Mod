package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.ForgingBench.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.simulation.Coppice.*;
import static io.github.tki_sor.veilmatics.simulation.EngineeringUnits.duration;
import static io.github.tki_sor.veilmatics.simulation.EngineeringUnits.volume;

import io.github.tki_sor.veilmatics.server.CanopySurvey;
import io.github.tki_sor.veilmatics.server.CoppiceMillBlock;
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

/// A live, north-up grove survey. Sunlight changes throughput, not the
/// price of one log.
final class CoppiceGauge {
    private static final ItemStack LOG = new ItemStack(Items.OAK_LOG);

    private CoppiceGauge() {}

    static @Nullable List<Component> draw(GuiGraphicsExtractor g, MachinePortsMenu m, int mx, int my, double now) {
        int profile = m.programCode(), size = beds(profile), sunny = lit(profile);
        int ticks = cycle(sunny);
        boolean run = m.mode() == ProcessBuffer.RUNNING, jam = m.mode() == ProcessBuffer.JAMMED;
        g.fill(0, 0, 204, 122, 0xff172c34);
        g.fill(0, 0, 204, 19, 0xff12232b);
        if (sunny > 0 || m.mode() == ProcessBuffer.PAUSED) header(g, m, LOG.getHoverName());
        else text(g, CoppiceMillBlock.detail(profile), 102, 6, 191, fault(profile) == NIGHT ? SILVER : GOLD);
        g.fill(8, 28, 30, 82, INK);
        glass(g, m.waterMb(), WATER_MB);
        var hovered = plot(g, m.canopy(), profile, mx, my);
        if (lenses(profile) == 0)
            text(g, Component.translatable(CoppiceMillBlock.KEY + "canopy", sunny, size), 83, 86, 79, sunny > 0 ? MINT : SILVER);
        else
            text(g, Component.translatable(CoppiceMillBlock.KEY + "mixed", sun(profile), lenses(profile)), 83, 86, 74, 0xffabcedf);
        g.fill(121, 51, 169, 53, 0xff557a77);
        gate(g, 142, 52, jam, run && !WorkshopMotion.reduced(), now);
        socket(g, m, Role.PRODUCT, LOG, 162, 43);
        if (ticks > 0) text(g, Component.literal(duration(ticks / 20d)), 170, 27, 50, SILVER);
        g.fill(4, 98, 200, 119, INK);
        g.fill(74, 106, 143, 111, 0xff3a515b);
        meter(g, m, JOULES);
        if (hovered != null) return hovered;
        var role = target(PortStencil.COPPICE, mx, my);
        if (role == null) return mx >= 45 && mx <= 119 && my >= 25 && my < 94
                ? List.of(CoppiceMillBlock.detail(profile), Component.translatable(CoppiceMillBlock.KEY + "forecast")) : null;
        if (role == Role.WATER) return explain(m, role, JOULES, ticks,
                line("supply", volume(m.waterMb()), volume(ProcessWater.CAPACITY_MB)),
                line("retort.dose", volume(WATER_MB), m.waterMb() / WATER_MB));
        return explain(m, role, JOULES, ticks);
    }

    /// North is up. Multiple storeys share one square and one useful
    /// crown; select that square for the elevation and shaded bed count.
    private static @Nullable List<Component> plot(GuiGraphicsExtractor g, @Nullable CanopySurvey map, int profile, int mx, int my) {
        int west = 0, east = 0, north = 0, south = 0;
        if (map != null) {
            for (int i = 0; i < LIMIT; i++) {
                int bed = map.get(i);
                if (bed == 0) break;
                west = Math.min(west, east(bed));
                east = Math.max(east, east(bed));
                north = Math.min(north, south(bed));
                south = Math.max(south, south(bed));
            }
        }
        int w = east - west + 1, h = south - north + 1;
        int pitch = Math.min(14, Math.min(61 / w, 53 / h));
        int x0 = 85 - w * pitch / 2, y0 = 53 - h * pitch / 2;
        int millX = x0 - west * pitch, millY = y0 - north * pitch;
        boolean night = (profile & DARK) != 0 || fault(profile) == NIGHT;
        g.fill(46, 24, 119, 82, INK);
        // A small compass and a brass hub anchor the cutter even in an
        // asymmetric orchard. Never rotate the map with the machine.
        g.fill(49, 28, 50, 35, SILVER);
        g.fill(48, 29, 51, 31, SILVER);
        g.fill(47, 31, 52, 32, SILVER);
        for (int x = x0; x <= x0 + w * pitch; x += pitch)
            g.fill(x, y0, x + 1, y0 + h * pitch, 0xff233f45);
        for (int y = y0; y <= y0 + h * pitch; y += pitch)
            g.fill(x0, y, x0 + w * pitch, y + 1, 0xff233f45);
        g.fill(millX + 1, millY + 1, millX + pitch, millY + pitch, 0xffb07746);
        g.fill(millX + 1, millY + 1, millX + pitch, millY + 2, 0xffffce83);
        if (pitch >= 6) {
            int mid = pitch / 2;
            g.fill(millX + mid, millY + 2, millX + mid + 1, millY + pitch - 1, INK);
            g.fill(millX + 2, millY + mid, millX + pitch - 1, millY + mid + 1, INK);
        }
        if (map == null) return null;
        int hovered = 0, layers = 0, fitted = 0;
        for (int i = 0; i < LIMIT; i++) {
            int bed = map.get(i);
            if (bed == 0) break;
            int x = millX + east(bed) * pitch, y = millY + south(bed) * pitch;
            boolean selected = mx >= x && mx < x + pitch && my >= y && my < y + pitch;
            if (selected) {
                layers++;
                if (hood(bed)) fitted++;
                if (top(bed)) hovered = bed;
            }
            if (!top(bed)) continue;
            if (selected) g.fill(x, y, x + pitch + 1, y + pitch + 1, 0xfffaedbe);
            int rim = hood(bed) ? 0xff5a5ca4 : !open(bed) ? 0xff8c523a : night ? 0xff43677b : 0xff3c7659;
            int leaf = hood(bed) ? 0xffbeabfd : !open(bed) ? 0xffe5a35d : night ? 0xff91b1c8 : 0xffbfde72;
            g.fill(x + 1, y + 1, x + pitch, y + pitch, rim);
            int s = Math.max(1, pitch / 4);
            g.fill(x + s, y + s, x + pitch - s + 1, y + pitch - s + 1, leaf);
            if (hood(bed)) {
                int mid = pitch / 2;
                g.fill(x + mid, y + 1, x + mid + 1, y + pitch, 0xffede3ff);
            } else if (!open(bed)) {
                int mid = pitch / 2;
                g.fill(x + 1, y + mid, x + pitch, y + mid + 1, INK);
            } else if (pitch >= 9) {
                g.fill(x + pitch / 2, y + pitch / 2, x + pitch / 2 + 1, y + pitch, rim);
                g.fill(x + s, y + s, x + s + 2, y + s + 2, 0xffedf5c1);
            }
        }
        if (hovered == 0) return null;
        var site = Component.translatable(CoppiceMillBlock.KEY + "plot", east(hovered), rise(hovered), south(hovered));
        String status = hood(hovered) ? "optic.bed" : !open(hovered) ? "shaded" : night ? "dawn" : "clear";
        var detail = Component.translatable(CoppiceMillBlock.KEY + status);
        if (layers > 1 && fitted > 0) return List.of(site, detail,
                Component.translatable(CoppiceMillBlock.KEY + "optic.stack", fitted, layers));
        return layers > 1 ? List.of(site, detail, Component.translatable(CoppiceMillBlock.KEY + "stack", layers - 1))
                : List.of(site, detail);
    }
}
