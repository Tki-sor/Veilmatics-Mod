package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.MachinePortsMenu;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.HeadDrop;
import io.github.tki_sor.veilmatics.simulation.WeirBalance;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/// Live receipts from one completed stroke. Neither bar displays the
/// configured target as a rate or the shared reservoir as local stock.
final class WeirGauge {
    private static final int BLUE=0xFF65DACF, COPPER=0xFFFFAB56;
    private static final int DARK=0xFF0C171F, RIM=0xFF344951, TITLE=0xFFF4EDD0;
    private WeirGauge() {}

    static Component setting(int mark) {
        return text("mark", EngineeringUnits.volume(WeirBalance.setting(mark)));
    }

    static void draw(GuiGraphicsExtractor g, Font font, MachinePortsMenu menu, int x, int y) {
        g.fill(x,y,x+109,y+50,DARK);
        int a=menu.weirMain(), b=menu.weirSpill();
        var label = menu.weirStage().label();
        WorkshopHud.text(g,label,x+3,y+2,104,TITLE);
        WorkshopHud.text(g,text("main",EngineeringUnits.flow(a*2)),x+3,y+14,49,BLUE);
        WorkshopHud.text(g,text("spill",EngineeringUnits.flow(b*2)),x+56,y+14,51,COPPER);
        g.fill(x+3,y+25,x+106,y+29,RIM);
        if(a>0)g.fill(x+3,y+25,x+3+Math.ceilDiv(102*a,HeadDrop.STROKE_MB),y+29,BLUE);
        if(b>0)g.fill(x+106-Math.ceilDiv(102*b,HeadDrop.STROKE_MB),y+25,x+106,y+29,COPPER);
        if(g.mouseX()>=x && g.mouseX()<x+109 && g.mouseY()>=y && g.mouseY()<y+31)
            g.setComponentTooltipForNextFrame(font,List.of(label,setting(menu.weirMark()),text("tip")),
                    g.mouseX(),g.mouseY());
    }

    static void detent(GuiGraphicsExtractor g, Font font, int x, int y, int n, boolean active, boolean hover) {
        int tint = active ? BLUE : hover ? TITLE : 0xFFC3D0CF;
        g.fill(x,y,x+26,y+16,active ? 0xFF214648 : hover ? RIM : 0xFF1D2B32);
        if(active) g.fill(x+2,y+14,x+24,y+16,tint);
        // Compact bucket labels allow all four stops at any GUI scale.
        String mark = switch(n) { case 0->"¼ B"; case 1->"1 B"; case 2->"2 B"; default->"4 B"; };
        g.text(font,mark,x+13-font.width(mark)/2,y+4,tint,false);
        if(hover) g.setComponentTooltipForNextFrame(font,List.of(setting(n),text("tip")),g.mouseX(),g.mouseY());
    }

    private static Component text(String key,Object... args) {
        return Component.translatable("status.veilmatics.spill_weir."+key,args);
    }
}
