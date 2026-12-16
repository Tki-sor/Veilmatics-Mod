package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.simulation.EngineeringUnits.*;
import io.github.tki_sor.veilmatics.server.HeadRunnerBlock.Stage;
import io.github.tki_sor.veilmatics.server.MachinePortsMenu;
import io.github.tki_sor.veilmatics.simulation.HeadDrop;
import java.util.ArrayList;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/// Live pressure teeth sit on the left. The orange bar is stored work, not
/// the rate of the external load shown beside the machine diagram.
final class RunnerGauge {
    private static final int NIGHT = 0xFF0D191E, RIM = 0xFF2D4650, PAPER = 0xFFF2EBD6;
    private static final int AQUA = 0xFF6FDCDF, AMBER = 0xFFF7B35E, CAUTION = 0xFFFA8252;
    private RunnerGauge() {}

    static void draw(GuiGraphicsExtractor g, Font font, MachinePortsMenu meter, int x, int y) {
        int steps = meter.runnerHead();
        var mode = meter.runnerStage();
        boolean moving = meter.deliveryMb() > 0;
        boolean bad = switch (mode) {
            case CREST, SEAT, OUTLET, RANGE, LOOP, EMPTY -> true;
            default -> false;
        };
        int tint = bad ? CAUTION : moving ? AQUA : PAPER;
        g.fill(x, y, x+109, y+50, NIGHT);
        for (int i=0; i<16; i++) {
            int py = y+46-i*3;
            g.fill(x+4,py,x+(i%4==3?16:12),py+2,i<steps?tint:RIM);
        }
        var drop = name("head",number(.25*steps));
        var rate = Component.literal(flow(2.0 * meter.deliveryMb()));
        var w = Component.literal(power(meter.runnerCredit()/8.0));
        var held = Component.literal(energy(meter.storedJ()));
        WorkshopHud.text(g,drop,x+20,y+3,86,tint);
        WorkshopHud.text(g,rate,x+20,y+14,86,AQUA);
        WorkshopHud.text(g,w,x+20,y+25,80,AMBER);
        int width = 82*meter.storedJ()/HeadDrop.CAPACITY_J;
        g.fill(x+20,y+37,x+102,y+39,RIM);
        if (width>0) g.fill(x+20,y+37,x+20+width,y+39,AMBER);
        WorkshopHud.text(g,held,x+20,y+40,82,PAPER);
        if (bad || mode == Stage.HOLD || mode == Stage.LOCKED)
            g.text(font,Component.literal("!"),x+99,y+3,CAUTION,false);
        if (g.mouseX()<x || g.mouseX()>=x+109 || g.mouseY()<y || g.mouseY()>=y+50) return;
        var tip = new ArrayList<Component>();
        tip.add(mode.label());
        if (meter.runnerSourceMb() >= 0)
            tip.add(name("source",volume(meter.runnerSourceMb()),volume(meter.runnerReserveMb())));
        tip.add(name("stroke",volume(meter.deliveryMb()),energy(meter.runnerCredit()/16.0)));
        tip.add(name("winding",held,energy(HeadDrop.CAPACITY_J)));
        g.setComponentTooltipForNextFrame(font,tip,g.mouseX(),g.mouseY());
    }
    private static Component name(String key, Object... args) {
        return Component.translatable("status.veilmatics.head_runner." + key, args);
    }
}
