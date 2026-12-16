package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.MachinePortsMenu;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import io.github.tki_sor.veilmatics.simulation.Thermopile;
import java.util.ArrayList;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/// Side-by-side sight glasses share a scale: 4 B of water exactly
/// cools 1 B of lava. The common notch is the usable amount of both.
final class ThermopileGauge {
    private static final int HEAT = 0xFFF69B57, WATER = 0xFF6AD6E4, IVORY = 0xFFF6ECCA, DARK = 0xFF0D1922;
    private static final int RIM = 0xFF405767, COPPER = 0xFFC7875D, ACTIVE = 0xFF72DFC0;
    private static final String ROOT = "status.veilmatics.thermopile.";
    private ThermopileGauge() {}

    static void draw(GuiGraphicsExtractor g, Font font, MachinePortsMenu menu, int x, int y) {
        int cold = menu.waterMb(), hot = menu.lavaMb();
        int reserve = Thermopile.available(cold, hot, menu.storedJ());
        int potential = Math.min(hot, cold / Thermopile.WATER_PER_LAVA);
        int watts = menu.watts();
        int color = menu.paused() ? COPPER : watts > 0 ? ACTIVE : IVORY;
        tank(g, x, y, cold, ProcessWater.CAPACITY_MB, WATER);
        tank(g, x+23, y, hot, ProcessWater.QUENCH_LAVA_MB, HEAT);
        int joint = y+55 - 49*potential/ProcessWater.QUENCH_LAVA_MB;
        g.fill(x+10,joint-1,x+27,joint+2,DARK);
        g.fill(x+10,joint,x+27,joint+1,IVORY);
        g.fill(x+17,joint-2,x+20,joint+3,IVORY);
        int col = x+42;
        WorkshopHud.text(g, Component.literal(EngineeringUnits.volume(cold)),col,y+2,66,WATER);
        WorkshopHud.text(g, Component.literal(EngineeringUnits.volume(hot)),col,y+14,66,HEAT);
        g.fill(col,y+27,col+65,y+30,DARK);
        if (watts>0) g.fill(col,y+27,col+Math.clamp(Math.ceilDiv(65*watts,Thermopile.RATED_W),1,65),y+30,color);
        WorkshopHud.text(g, Component.literal(EngineeringUnits.power(watts)),col,y+34,66,color);
        WorkshopHud.text(g, Component.literal(EngineeringUnits.energy(reserve)),col,y+47,66,IVORY);
        if (g.mouseX()<x || g.mouseX()>=x+110 || g.mouseY()<y || g.mouseY()>=y+60) return;
        var tip = new ArrayList<Component>();
        if (menu.paused()) tip.add(Component.translatable(ROOT+"hold"));
        if (reserve == 0) tip.add(Component.translatable(ROOT+(hot == 0 ? "empty" : "dry")));
        else {
            tip.add(Component.translatable(ROOT+"span", EngineeringUnits.duration((double) reserve/Thermopile.RATED_W)));
            if (watts>0 && watts != Thermopile.RATED_W)
                tip.add(Component.translatable(ROOT+"actual",EngineeringUnits.duration((double)reserve/watts)));
        }
        int needed = hot * Thermopile.WATER_PER_LAVA - cold;
        if (needed>0) tip.add(Component.translatable(ROOT+"balance",EngineeringUnits.volume(needed)));
        tip.add(Component.translatable(ROOT+"feed"));
        g.setComponentTooltipForNextFrame(font,tip,g.mouseX(),g.mouseY());
    }

    private static void tank(GuiGraphicsExtractor g, int x, int y, int mb, int full, int ink) {
        g.fill(x+2,y+2,x+12,y+58,RIM);
        g.fill(x+3,y+3,x+11,y+57,DARK);
        if (mb > 0) {
            int top = y+56-Math.ceilDiv(50*mb,full);
            g.fill(x+4,top,x+10,y+56,ink);
            g.fill(x+4,top,x+10,top+1,IVORY);
        }
        for (int i=0;i<=4;i++) g.fill(x,y+5+i*12,x+5,y+6+i*12,COPPER);
        g.fill(x,y+1,x+14,y+3,COPPER);
        g.fill(x,y+57,x+14,y+59,COPPER);
    }
}
