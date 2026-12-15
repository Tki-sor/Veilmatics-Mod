package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.simulation.ProcessWater.CAPACITY_MB;
import static io.github.tki_sor.veilmatics.simulation.ProcessWater.QUENCH_LAVA_MB;
import static io.github.tki_sor.veilmatics.simulation.ProcessWater.QUENCH_MB;

import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.server.MachinePortsMenu;
import io.github.tki_sor.veilmatics.server.PortStencil;
import io.github.tki_sor.veilmatics.server.RockCondenserBlock;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/// The bright row describes the active source. A muted strip is the reserve
/// behind an external supply: never count a cauldron as fluid inside the core.
final class QuenchGauge {
    private static final int PAPER = 0xFFE1F1EE, MUTED = 0xFF788E96, ALERT = 0xFFFFBE73;
    private static final Component WATER = MachineRoleLabels.name(PortStencil.CONDENSER, Role.WATER);
    private static final Component LAVA = MachineRoleLabels.name(PortStencil.CONDENSER, Role.MEDIUM);
    private static final Component STREAM = label("stream"), POT = label("pot");

    private QuenchGauge() {}

    private static Component label(String key, Object... args) {
        return Component.translatable("machine_ports.veilmatics.quench." + key, args);
    }

    static boolean outside(int code, boolean hot) {
        int internal = hot ? RockCondenserBlock.LAVA_INSIDE : RockCondenserBlock.WATER_INSIDE;
        int ready = hot ? RockCondenserBlock.LAVA_READY : RockCondenserBlock.WATER_READY;
        return (code & (internal | ready)) == ready;
    }

    static int shortfall(int code, boolean hot, int stored) {
        return outside(code, hot) ? 0 : Math.max(0, (hot ? QUENCH_LAVA_MB : QUENCH_MB) - stored);
    }

    static void draw(GuiGraphicsExtractor g, Font font, MachinePortsMenu menu, int left, int top) {
        row(g, font, left, top, InstrumentArea.QUENCH, menu.waterMb(), menu.programCode());
        row(g, font, left, top, InstrumentArea.CORE, menu.lavaMb(), menu.programCode());
    }

    private static void row(GuiGraphicsExtractor g, Font font, int left, int top,
                            InstrumentArea area, int stored, int code) {
        var box = area.area(left,top);
        int x = box.getX(), y = box.getY(), width = box.getWidth();
        boolean hot = area == InstrumentArea.CORE;
        int capacity = hot ? QUENCH_LAVA_MB : CAPACITY_MB;
        boolean external = outside(code, hot);
        int missing = shortfall(code, hot, stored);
        int ink = MachineRoleLabels.color(PortStencil.CONDENSER, hot ? Role.MEDIUM : Role.WATER);
        boolean hover = area.hit(g.mouseX() - left, g.mouseY() - top);
        if (hover) g.fill(x,y,x+width,y+box.getHeight(),0xFF25383D);
        var reading = external ? hot ? POT : STREAM : Component.literal(EngineeringUnits.volume(stored));
        int column = Math.min(width - 46, font.width(reading));
        WorkshopHud.text(g,hot ? LAVA : WATER,x+4,y+1,width-column-14,ink);
        WorkshopHud.text(g,reading,x+width-column-3,y+1,column,missing > 0 ? ALERT : PAPER);
        // Four bucket divisions for process water; a single retained lava core.
        int span = width-5;
        int fill = Math.clamp((stored * span + capacity - 1) / capacity, 0, span);
        x += 2;
        g.fill(x,y+11,x+span,y+14,0xFF060E14);
        if (fill > 0) g.fill(x,y+11,x+fill,y+14,external ? MUTED : ink);
        if (!hot) for (int i = 1; i < 4; i++)
            g.fill(x+i*span/4,y+11,x+i*span/4+1,y+14,0xFF121D22);
        if (missing > 0) {
            int threshold = hot ? span : (QUENCH_MB * span + capacity - 1) / capacity;
            g.fill(x+threshold-1,y+10,x+threshold,y+15,ALERT);
        }
        if (!hover) return;
        var rule = external ? label(hot ? "pot_rule" : "stream_rule")
                : missing > 0 ? label(hot ? "need_lava" : "need_water", EngineeringUnits.volume(missing))
                : hot ? label("retained") : label("batches", stored/QUENCH_MB);
        g.setComponentTooltipForNextFrame(font,List.of(
                label("stored", hot ? LAVA : WATER, EngineeringUnits.volume(stored),EngineeringUnits.volume(capacity)),
                rule), g.mouseX(),g.mouseY());
    }
}
