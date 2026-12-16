package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.ForgingBench.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.simulation.EngineeringUnits.*;
import static io.github.tki_sor.veilmatics.simulation.ProcessWater.*;

import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.server.MachinePortsMenu;
import io.github.tki_sor.veilmatics.server.PortStencil;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/// Both machines expose the same two tanks. Only their operating rules differ:
/// one retains the heat source, the other consumes water and lava in lockstep.
final class TwinWells {
    static final int HEAT = 0xFFFFA663;
    private static final int HEIGHT = 48, BASE = 85, DIM = 0xFF78939A;
    private static final Component COLD = Component.translatable("block.minecraft.water");
    private static final Component HOT = Component.translatable("block.minecraft.lava");

    private TwinWells() {}

    static @Nullable Role target(PortStencil machine, double x, double y) {
        if (machine != PortStencil.CONDENSER && machine != PortStencil.THERMO) return null;
        boolean quench = machine == PortStencil.CONDENSER;
        if ((quench ? InstrumentArea.QUENCH : InstrumentArea.COLD_WELL).contains(x,y)) return Role.WATER;
        if ((quench ? InstrumentArea.CORE : InstrumentArea.HOT_WELL).contains(x,y)) return Role.MEDIUM;
        if (x < 56 || x >= 148 || y < 20 || y >= 117 || (y >= 79 && y < 81)) return null;
        if (!quench) return Role.POWER_OUT;
        return y < 79 ? Role.PRODUCT : Role.POWER;
    }

    static @Nullable List<Component> draw(GuiGraphicsExtractor g, MachinePortsMenu m, int mx, int my) {
        var type = m.machine();
        if (type == null) return null;
        var selected = target(type,mx,my);
        boolean condenser = type == PortStencil.CONDENSER;
        background(g, condenser ? QuenchGauge.SHEET : ThermopileGauge.SHEET);
        for (int i = 0; i < 2; ++i) {
            boolean hot = i == 1;
            Role inlet = hot ? Role.MEDIUM : Role.WATER;
            int center = hot ? 176 : 28;
            int ink = hot ? HEAT : WATER;
            var name = MachineRoleLabels.name(type,inlet);
            text(g,line("circuit",name,face(m,inlet)),hot ? 148 : 56,6,85,ink);
            var caption = condenser ? QuenchGauge.source(m,hot) : null;
            int stored = hot ? m.lavaMb() : m.waterMb();
            int cap = hot ? QUENCH_LAVA_MB : CAPACITY_MB;
            int notch = condenser ? (hot ? HEIGHT : pixels(QUENCH_MB,cap)) : ThermopileGauge.joint(m.waterMb(),m.lavaMb());
            boolean backup = caption != null;
            int accent = backup ? DIM : ink;
            text(g,hot ? HOT : COLD,center,22,32,accent);
            column(g,center,pixels(stored,cap),notch,accent,hot,backup,selected == inlet,
                    condenser && !backup && QuenchGauge.shortfall(m.programCode(),hot,stored) > 0);
            text(g,Component.literal(volume(stored)),center,93,41,backup ? SILVER : PAPER);
            text(g,backup ? caption : Component.literal("/ " + volume(cap)),center,106,40,backup ? MINT : SILVER);
        }
        if (selected != null && selected != Role.WATER && selected != Role.MEDIUM) {
            boolean product = my < 79;
            g.fill(58,product ? 22 : 83,146,product ? 77 : 115,0x207DE3DF);
        }
        return condenser ? QuenchGauge.center(g,m,selected) : ThermopileGauge.center(g,m,selected);
    }

    static int pixels(int mb, int capacity) {
        if (mb <= 0 || mb >= capacity) return mb <= 0 ? 0 : HEIGHT;
        return Math.clamp(HEIGHT * mb / capacity,1,HEIGHT - 1);
    }

    private static void column(GuiGraphicsExtractor g, int x, int fill, int mark, int ink,
                               boolean hot, boolean reserve, boolean hover, boolean low) {
        if (hover) g.fill(x-21,22,x+21,115,0x2876E3CE);
        if (fill > 0) {
            int surface = BASE - fill;
            int dark = reserve ? 0xFF42585F : hot ? 0xFF9C472E : 0xFF246987;
            int mid = reserve ? 0xFF5C737B : hot ? 0xFFE17A3F : 0xFF398FAF;
            g.fill(x-8,surface,x+8,BASE,dark);
            g.fill(x-5,surface,x+5,BASE,mid);
            g.fill(x-6,surface,x-4,BASE,ink);
            g.fill(x-8,surface,x+8,surface+1,ink);
        }
        int y = BASE - mark;
        int flag = low ? RED : reserve ? DIM : PAPER;
        g.fill(x-18,y-1,x-12,y+2,flag);
        g.fill(x+12,y-1,x+18,y+2,flag);
        if (mark > 0) {
            g.fill(x-12,y,x-8,y+1,flag);
            g.fill(x+8,y,x+12,y+1,flag);
        }
    }

    static void meter(GuiGraphicsExtractor g, int value, int full, int ink) {
        if (value <= 0) return;
        int end = 65 + Math.ceilDiv(74 * Math.min(full,value),full);
        g.fill(65,96,end,101,ink);
        g.fill(65,96,end,97,PAPER);
        g.fill(65,99,end,101,0x550A1722);
    }

    static Component stored(MachinePortsMenu m, boolean hot) {
        return QuenchGauge.label("stored",hot ? HOT : COLD,volume(hot ? m.lavaMb() : m.waterMb()),
                volume(hot ? QUENCH_LAVA_MB : CAPACITY_MB));
    }
}
