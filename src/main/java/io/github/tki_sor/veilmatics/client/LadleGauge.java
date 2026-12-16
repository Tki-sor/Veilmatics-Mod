package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.LavaLadleBlock.Phase;
import io.github.tki_sor.veilmatics.server.MachinePortsMenu;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/// A small interlock diagram using the last server verdict, never a client-side network scan.
final class LadleGauge {
    private static final ItemStack POT = new ItemStack(Items.CAULDRON);
    private static final ItemStack PIPE = new ItemStack(ContentRegistry.FLUID_PIPE_ITEM.get());
    private static final ItemStack CORE = new ItemStack(ContentRegistry.ROCK_CONDENSER_ITEM.get());
    private static final int LIT = 0xffffaf59, SHUT = 0xffff7051, RAIL = 0xff435862, PAPER = 0xfff1dfbb;
    private LadleGauge() {}

    static void draw(GuiGraphicsExtractor g, Font font, MachinePortsMenu menu, int x, int y) {
        var phase = Phase.read(menu.recipe());
        var mode = menu.mode();
        boolean lifted = phase == Phase.POUR && mode == ProcessBuffer.RUNNING;
        boolean missing = phase == Phase.EMPTY || phase == Phase.NO_POT || phase == Phase.RESERVED;
        boolean held = mode == ProcessBuffer.JAMMED || phase == Phase.HOLD;
        int link = lifted ? LIT : RAIL;
        g.fill(x,y,x+109,y+60,0xff101f27);
        g.fill(x+11,y+26,x+97,y+29,RAIL);
        g.fill(x+11,y+26,x+97,y+27,link);
        g.item(POT,x+6,y+6);
        g.item(PIPE,x+46,y+6);
        g.item(CORE,x+86,y+6);
        g.fill(x+11,y+24,x+16,y+31,missing ? SHUT : link);
        g.fill(x+92,y+24,x+97,y+31,held ? SHUT : link);
        // A stop arm for an outlet interlock; the rail warms only during a real pour.
        for (int i = 0; i < 5; i++) {
            int yy = y + 27 + i;
            g.fill(x + 34 - i, yy, x + 36 - i, yy+1, link);
            g.fill(x + 34 - i, y + 27 - i, x + 36 - i, y + 28 - i, link);
        }
        if (held) {
            g.fill(x+74,y+22,x+77,y+33,SHUT);
            g.fill(x+70,y+24,x+81,y+26,SHUT);
        } else {
            g.fill(x+71,y+24,x+80,y+30,0xff1a3039);
            g.fill(x+72,y+25,x+79,y+28,link);
        }
        var caption = Component.translatable("machine_ports.veilmatics.ladle."+phase.name().toLowerCase(Locale.ROOT));
        WorkshopHud.text(g,caption,x+6,y+40,97,missing || held ? SHUT : PAPER);
        if (g.mouseX() >= x && g.mouseX() < x+109 && g.mouseY() >= y && g.mouseY() < y+60)
            g.setComponentTooltipForNextFrame(font,List.of(phase.message()),g.mouseX(),g.mouseY());
    }
}
