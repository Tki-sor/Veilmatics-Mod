package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.ExhaustTurbineBlock;
import io.github.tki_sor.veilmatics.server.ImpulseTurbineBlock.Phase;
import io.github.tki_sor.veilmatics.server.MachinePortsMenu;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.Expansion;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/// Live receipt and coasting gauge for the outdoor machine. The immediately
/// spendable stroke belongs to the turbine, not to the upstream firebox.
final class ImpulseGauge {
    private static final int DARK = 0xff0c161b, COOL = 0xff78deb8, COPPER=0xffebb86d, PAPER=0xffeee2bc;
    private static final String STATUS = "status.veilmatics.impulse_turbine.";
    private ImpulseGauge() {}

    static void bank(GuiGraphicsExtractor g, Font font, MachinePortsMenu menu, int x, int y) {
        int code = menu.programCode();
        var stage = ExhaustTurbineBlock.Stage.read(code);
        int heads = (code >>> 4) & 31, air = code >>> 9;
        int watts = menu.stationW(), load = menu.stationDemandW(), installed = menu.installedW();
        int reserve = menu.storedJ(), capacity = ExhaustTurbineBlock.CAPACITY_J;
        String key = "status.veilmatics.exhaust_turbine.";
        int ink = stage.vents() == 2 && load <= watts ? COOL : COPPER;
        var message = stage == ExhaustTurbineBlock.Stage.READY
                ? Component.translatable(key + (load > watts ? "deficit" : watts > 0 ? "flow" : reserve == capacity ? "full" : "idle"))
                : stage.label();
        g.fill(x, y, x + 109, y + 59, DARK);
        WorkshopHud.text(g, message, x+5, y+4, 99, ink);
        int scale = Math.max(1, Math.max(load, installed));
        int work = Math.clamp(watts * 99 / scale, 0, 99);
        int ask = Math.clamp(load * 99 / scale, 0, 99);
        g.fill(x+5, y+16, x+104, y+21, 0xff29434c);
        if (work > 0) g.fill(x+5, y+16, x+5+work, y+21, COOL);
        if (ask > work) g.fill(x+5+work, y+16, x+5+ask, y+21, COPPER);
        WorkshopHud.text(g, Component.translatable(key+"pair", EngineeringUnits.power(watts),
                EngineeringUnits.power(installed)), x+5, y+25, 99, PAPER);
        g.fill(x+5,y+39,x+104,y+42,0xff29434c);
        if (reserve > 0) g.fill(x+5,y+39,x+5+Math.clamp(reserve*99/capacity,1,99),y+42,COPPER);
        WorkshopHud.text(g, Component.translatable(key+"stored", EngineeringUnits.energy(reserve)), x+5, y+46, 99, COPPER);
        if (g.mouseX()>=x && g.mouseX()<x+109 && g.mouseY()>=y && g.mouseY()<y+59)
            g.setComponentTooltipForNextFrame(font, List.of(stage.label(),
                    Component.translatable(key+"parts", heads, air),
                    Component.translatable(key+"grid", EngineeringUnits.power(load), EngineeringUnits.power(Math.max(0, installed-watts))),
                    Component.translatable(key+"output", EngineeringUnits.power(menu.watts())),
                    Component.translatable(key+"buffer", EngineeringUnits.energy(reserve), EngineeringUnits.energy(capacity))),
                    g.mouseX(), g.mouseY());
    }

    static void draw(GuiGraphicsExtractor g, Font font, MachinePortsMenu menu,int x,int y) {
        var station=Phase.read(menu.programCode());
        int watts=menu.watts(), left=menu.storedJ();
        int ink=watts>0 || station==Phase.CHARGED ? COOL : COPPER;
        g.fill(x,y,x+109,y+59,DARK);
        g.fill(x+5,y+18,x+104,y+19,0xff29434c);
        // The lower scale is a 5 kJ impulse. A change of boiler only at
        // the next charge is marked explicitly rather than silently rounded.
        WorkshopHud.text(g,station.label(),x+5,y+5,99,ink);
        WorkshopHud.text(g,Component.literal(EngineeringUnits.power(watts)),x+5,y+23,44,PAPER);
        WorkshopHud.text(g,Component.literal(EngineeringUnits.energy(left)),x+56,y+23,47,PAPER);
        for (int i=0;i<5;i++) {
            int u=x+5+i*20;
            int paid=Math.clamp(left-i*Expansion.EXPANDED_J/5,0,Expansion.EXPANDED_J/5);
            g.fill(u,y+38,u+18,y+45,0xff2a4651);
            if (paid>0) g.fill(u,y+38,u+Math.ceilDiv(18*5*paid,Expansion.EXPANDED_J),y+45,COOL);
        }
        int width=Math.clamp(Math.ceilDiv(watts*98,Expansion.RATED_W),0,98);
        g.fill(x+5,y+50,x+103,y+53,0xff4f382e);
        if (width>0) g.fill(x+5,y+50,x+5+width,y+53,COPPER);
        if (g.mouseX()>=x && g.mouseX()<x+109 && g.mouseY()>=y && g.mouseY()<y+59)
            g.setComponentTooltipForNextFrame(font,List.of(station.label(),
                    Component.translatable(STATUS+"reserve", EngineeringUnits.energy(left)),
                    Component.translatable(STATUS+"admission")),g.mouseX(),g.mouseY());
    }
}
