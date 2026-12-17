package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.simulation.EngineeringUnits.*;

import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.server.MachinePortsMenu;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.server.PortPlan;
import io.github.tki_sor.veilmatics.server.RelayPumpBlock;
import io.github.tki_sor.veilmatics.simulation.RelayGear;
import io.github.tki_sor.veilmatics.simulation.StrokeDial;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/// Twin displacement wheels turned a quarter turn from the factory plan so
/// the suction and delivery connections read from left to right. No local tank.
final class RelayConsole {
    static final int WIDTH = 68, TRACK = 90;
    private static final int BLUE = 0xff2e95b6, BAR = 0xff36525d, RIM = 0xff6f898c;
    private static final int PIT = 0xff08151b, GRIP = 0xff98542e, COPPER = 0xffcf7742;
    private final StrokeDial shaft = new StrokeDial(RelayGear.TURN_J, 10);

    private static Component word(String token, Object... args) {
        return Component.translatable("machine_ports.veilmatics.relay." + token, args);
    }

    private static Component quantity(int mb) {
        return Component.literal(mb < 0 ? "·" : volume(mb));
    }

    @Nullable List<Component> draw(GuiGraphicsExtractor g, MachinePortsMenu m, int mx, int my, double now) {
        var gear = RelayGear.at(m.relayGear());
        var phase = RelayPumpBlock.Phase.byCode(m.recipe());
        boolean live = m.mode() == ProcessBuffer.RUNNING;
        if (!live && phase == RelayPumpBlock.Phase.FLOW) phase = RelayPumpBlock.Phase.WAIT;
        int light = live ? MINT : m.faultPort() == null ? SILVER : RED;
        float turn = shaft.sample(m.crankJ(),live,now);
        int available = m.drawBudgetMb(), room = m.receivingSpaceMb();
        int recent = m.deliveryMb();

        text(g,phase.message(),102,2,190,light);

        // A split iron casing, interrupted by real glass connections.
        g.fill(73,29,131,71,PIT);
        shell(g,102,37);
        shell(g,102,61);
        run(g,3,81,live,turn);
        run(g,123,201,live,turn);
        g.fill(82,32,122,67,live ? BLUE : PIT);
        g.fill(85,22,119,77,live ? BLUE : PIT);
        cog(g,102,37,turn,true);
        cog(g,102,61,.0625f-turn,false);
        // Pin punch and travel on the rim make small doses visible after the
        // gears have stopped in a new position, including a partial last stroke.
        int arc = Math.round(30 * turn);
        g.fill(87,84,117,85,BAR);
        g.fill(87,84,87+arc,85,live ? MINT : COPPER);
        g.fill(86+arc,82,88+arc,86,PAPER);

        text(g,word("draw"),35,15,66,SILVER);
        text(g,word("space"),169,15,66,SILVER);
        text(g,quantity(available),35,28,66,m.faultPort() == Role.WATER ? RED : WATER);
        text(g,quantity(room),169,28,66,m.faultPort() == Role.PRODUCT ? RED : PAPER);
        text(g,word("input"),35,60,66,SILVER);
        text(g,word("recent"),169,60,66,SILVER);
        text(g,Component.literal(power(m.watts())),35,73,68,m.faultPort() == Role.POWER ? RED : GOLD);
        text(g,Component.literal(flow(recent/4.0)),169,73,68,recent > 0 ? MINT : SILVER);
        if (mx < 0 || mx >= 204 || my < 0 || my >= TRACK) return null;
        if (my < 13) return List.of(phase.message(),word("hold"));
        var ports = m.ports();
        if (mx < 72 && my < 57 && ports != null)
            return List.of(word("source", MachineRoleLabels.relative(PortPlan.local(ports.front(),ports.side(Role.WATER)))),
                    word("draw_hint"));
        if (mx > 131 && my < 57 && ports != null)
            return List.of(word("target", MachineRoleLabels.relative(PortPlan.local(ports.front(),ports.side(Role.PRODUCT)))),
                    word("room_hint"));
        var cost=m.relayWorkPerMb()>0?word("cost",energy(m.relayWorkPerMb()*1000)):word("cost_unmeasured");
        if (mx < 72) return List.of(word("rate",power(m.watts()),power(gear.powerW)),cost);
        if (mx > 131) return List.of(word("sum",volume(recent)),word("average"));
        return List.of(word("turn"),cost);
    }

    private static void shell(GuiGraphicsExtractor g,int x,int y) {
        g.fill(x-23,y-10,x+23,y+10,PIT);
        g.fill(x-17,y-18,x+17,y+18,PIT);
        g.fill(x-11,y-21,x+11,y+21,BAR);
        g.fill(x-19,y-15,x+19,y+15,BAR);
        g.fill(x-22,y-11,x+22,y+11,BAR);
        g.fill(x-14,y-16,x+14,y+16,PIT);
        g.fill(x-10,y-19,x+10,y+19,PIT);
        g.fill(x-17,y-12,x+17,y+12,PIT);
        for (int side=-1; side<=1; side+=2) {
            int bolt = x + side*17;
            g.fill(bolt-1,y-13,bolt+1,y-11,GOLD);
            g.fill(bolt-1,y+11,bolt+1,y+13,COPPER);
        }
    }

    private static void cog(GuiGraphicsExtractor g, int x,int y,float turns,boolean bronze) {
        int wall = bronze ? GRIP : BAR;
        int face = bronze ? COPPER : RIM;
        int shine = bronze ? GOLD : SILVER;
        var pose = g.pose();
        pose.pushMatrix();
        try {
            pose.translate(x,y);
            pose.rotate((float)(Math.TAU * turns));
            for (int i=0; i<8; i++) {
                g.fill(7,-2,13,2,wall);
                g.fill(8,-2,13,1,i==0 ? PAPER : shine);
                pose.rotate((float)(Math.TAU / 8));
            }
            g.fill(-9,-4,9,4,wall);
            g.fill(-7,-7,7,7,wall);
            g.fill(-4,-9,4,9,wall);
            g.fill(-8,-4,8,4,face);
            g.fill(-6,-6,6,6,face);
            g.fill(-4,-8,4,8,face);
            g.fill(5,-1,9,1,PAPER);
            g.fill(-8,-1,-5,1,wall);
            g.fill(-4,-4,4,4,PIT);
            g.fill(-3,-3,3,3,shine);
        } finally {
            pose.popMatrix();
        }
        g.fill(x-2,y-2,x+2,y+2,INK);
        g.fill(x-1,y-2,x+1,y,GOLD);
    }

    private static void run(GuiGraphicsExtractor g,int a,int b,boolean flowing,float turn) {
        g.fill(a,42,b,56,BAR);
        g.fill(a,43,b,54,PIT);
        if (flowing) {
            g.fill(a+2,45,b-2,53,BLUE);
            g.fill(a+3,45,b-3,47,WATER);
            for (int k=0; k<3; k++) {
                int x = a+3+Math.floorMod(k*23 + (int)(turn*69),69);
                g.fill(x,48,x+4,50,MINT);
            }
        }
        g.fill(a+1,43,b-1,44,RIM);
        for (int i=0; i<2; i++) {
            int u = i == 0 ? a+3 : b-7;
            g.fill(u,40,u+4,58,GRIP);
            g.fill(u,41,u+3,55,COPPER);
            g.fill(u,42,u+3,44,GOLD);
        }
    }

    /// Backed by real, keyboard-focusable, server-validated menu buttons.
    static void detent(GuiGraphicsExtractor g, int x, int y, RelayGear gear,
                       boolean chosen, boolean focus, boolean editable) {
        int c = x + WIDTH/2;
        boolean highlighted = focus && editable;
        g.fill(x,y+6,x+WIDTH,y+9,PIT);
        g.fill(x,y+9,x+WIDTH,y+10,BAR);
        if (chosen) {
            g.fill(c-9,y+1,c+9,y+14,GRIP);
            g.fill(c-8,y+1,c+8,y+11,COPPER);
            g.fill(c-8,y+1,c+8,y+3,GOLD);
            g.fill(c-2,y+3,c+2,y+11,INK);
            g.fill(c-1,y+3,c+1,y+11,PAPER);
        } else {
            g.fill(c-2,y+4,c+2,y+11,highlighted ? GOLD : RIM);
        }
        if (highlighted) g.fill(x+7,y+29,x+WIDTH-7,y+30,GOLD);
        text(g,Component.literal(flow(gear.rateMb)),c,y+17,WIDTH-4,
                chosen ? GOLD : highlighted ? PAPER : SILVER);
        if (focus) {
            var lines = List.of(RelayPumpBlock.rating(gear),word(editable ? "select" : "locked"));
            g.setComponentTooltipForNextFrame(Minecraft.getInstance().font,lines,g.mouseX(),g.mouseY());
        }
    }
}
