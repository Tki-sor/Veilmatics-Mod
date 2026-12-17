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
        var stage = ExhaustTurbineBlock.Stage.read(menu.programCode());
        int watts=menu.watts(), left=menu.storedJ(), capacity=ExhaustTurbineBlock.CAPACITY_J;
        String key = "status.veilmatics.exhaust_turbine.";
        int ink = stage.vents() == 2 ? COOL : COPPER;
        var message = stage == ExhaustTurbineBlock.Stage.READY
                ? Component.translatable(key + (watts > 0 ? "flow" : left == capacity ? "full" : "idle"))
                : stage.label();
        g.fill(x, y, x + 109, y + 59, DARK);
        WorkshopHud.text(g, message, x+5, y+4, 99, ink);
        for (int i=0; i<2; i++) {
            int start = x+5+51*i;
            g.fill(start, y+16, start+48, y+19, i < stage.vents() ? ink : 0xff3f3730);
        }
        WorkshopHud.text(g, Component.literal(EngineeringUnits.power(watts)), x+5, y+23, 44, PAPER);
        WorkshopHud.text(g, Component.literal(EngineeringUnits.energy(left)), x+54, y+23, 50, PAPER);
        g.fill(x+5,y+38,x+103,y+46,0xff2a4651);
        int stock = Math.clamp(Math.ceilDiv(left*98,capacity),0,98);
        if (stock>0) g.fill(x+5,y+38,x+5+stock,y+46,COOL);
        g.fill(x+5,y+50,x+103,y+53,0xff4f382e);
        int width = Math.clamp(Math.ceilDiv(watts*98,ExhaustTurbineBlock.RATED_W),0,98);
        if (width>0) g.fill(x+5,y+50,x+5+width,y+53,COPPER);
        if (g.mouseX()>=x && g.mouseX()<x+109 && g.mouseY()>=y && g.mouseY()<y+59)
            g.setComponentTooltipForNextFrame(font, List.of(stage.label(),
                    Component.translatable(key+"buffer",EngineeringUnits.energy(left),EngineeringUnits.energy(capacity)),
                    Component.translatable(key+"load")), g.mouseX(),g.mouseY());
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
