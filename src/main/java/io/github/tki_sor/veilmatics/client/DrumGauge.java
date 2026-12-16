package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.MachinePortsMenu;
import io.github.tki_sor.veilmatics.server.SteamDrumBlock;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.Expansion;
import io.github.tki_sor.veilmatics.simulation.PressureBank;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/// Old and high-pressure charges share one rack. A four-notch column
/// remains short wherever an older charge is still in the FIFO.
final class DrumGauge {
    private static final int DARK=0xff0d171d, OFF=0xff273941, TIN=0xff93b5c6;
    private static final int HONEY=0xffe8ae69, PAPER=0xfff2e7c8, OUT=0xff79dbc1;
    private static final String ID=SteamDrumBlock.STATUS;
    private DrumGauge() {}

    static void draw(GuiGraphicsExtractor g,Font font,MachinePortsMenu menu,int x,int y) {
        var bank=PressureBank.read(menu.programCode());
        g.fill(x,y,x+109,y+54,DARK);
        var label = menu.paused() ? Component.translatable(ID+"hold")
                : Component.literal(EngineeringUnits.energy(bank.energyJ()));
        WorkshopHud.text(g,label,x+4,y+4,65,menu.paused() ? HONEY : PAPER);
        WorkshopHud.text(g,Component.literal(bank.strokes()+" / "+PressureBank.SLOTS),x+70,y+4,36,TIN);
        for (int i=0;i<PressureBank.SLOTS;i++) {
            int x0=x+5+13*i;
            boolean high=bank.expanded(i);
            int ink=high?HONEY:TIN;
            int rise=i>=bank.strokes() ? 0 : high ? 5 : 4;
            for (int j=0;j<5;j++) {
                int v=y+37-j*5;
                g.fill(x0,v,x0+9,v+4,j<rise?ink:OFF);
            }
            if (i<bank.strokes() && g.mouseX()>=x0-1 && g.mouseX()<x0+11 && g.mouseY()>=y+16 && g.mouseY()<y+43)
                g.setComponentTooltipForNextFrame(font,List.of(
                        Component.translatable(ID+(high?"new":"old"),EngineeringUnits.energy(Expansion.delivered(high))),
                        Component.translatable(ID+"order",i+1)),g.mouseX(),g.mouseY());
        }
        g.fill(x+5,y+46,x+104,y+47,OFF);
        if (bank.strokes()>0) {
            g.fill(x+5,y+46,x+7+13*(bank.strokes()-1),y+47,OUT);
            g.fill(x+7,y+44,x+9,y+49,OUT);
            g.fill(x+5,y+45,x+7,y+48,OUT);
        }
    }

    static Component policy(int mode) { return SteamDrumBlock.name(mode); }

    static void key(GuiGraphicsExtractor g, Font font, int valve, int x, int y, int w, int h,
                    boolean selected, boolean focus, boolean enabled) {
        int metal=selected?HONEY:focus?OUT:TIN;
        g.fill(x,y,x+w,y+h,selected?0xff613d2b:focus?0xff294850:OFF);
        g.fill(x+1,y,x+w-1,y+1,metal);
        g.fill(x,y+h-2,x+w,y+h,DARK);
        var caption=policy(valve);
        WorkshopHud.text(g,caption,x+Math.max(2,(w-font.width(caption))/2),y+4,w-3,enabled?PAPER:TIN);
        if (focus) g.setComponentTooltipForNextFrame(font,List.of(caption,
                Component.translatable(ID+"detail."+valve)),g.mouseX(),g.mouseY());
    }
}
