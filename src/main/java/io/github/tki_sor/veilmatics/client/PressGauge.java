package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.press.PressRule;
import io.github.tki_sor.veilmatics.simulation.press.PressStroke;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/// A small live die, not a loop. The marker follows the same paid strokes as the ram in the world.
final class PressGauge {
    private static final int PAPER = 0xFFF4E6C6, BRASS = 0xFFEEAC5C, ON = 0xFF70DBCA, IDLE = 0xFF607783;
    private final PressWatch watch = new PressWatch();
    private int last = -1;
    private boolean witnessed;
    private long changed;
    private float from;

    void draw(GuiGraphicsExtractor g, Font font, int state, int x, int y) {
        int stage = state & 15;
        boolean plated = (state & 16) != 0;
        int batch = state >> 5 & 7;
        boolean clear = (state & 256) != 0;
        boolean held = (state & 512) != 0;
        boolean cold = (state & 1024) != 0;
        boolean blocked = !clear && (state & 2048) != 0;
        var client = Minecraft.getInstance();
        if (client.level == null) return;
        long at = client.level.getGameTime();
        var phase = watch.observe(stage, at);
        if (stage != last || at < changed) {
            from = last < 1 || at < changed ? 0 : extension(last, plated, at, 0);
            // Opening a window is not a production event.
            witnessed = phase == PressWatch.Phase.STROKE || phase == PressWatch.Phase.PLATE;
            changed = at;
            last = stage;
        }
        float ram = extension(stage, plated, at, client.getDeltaTracker().getGameTimeDeltaPartialTick(false));
        boolean stalled = phase == PressWatch.Phase.STILL;
        boolean staticStock = phase == PressWatch.Phase.BILLET;
        String label = blocked ? "blocked" : stage == PressRule.READY ? "plate"
                : stalled ? "paused" : stage != 0 ? "stroke"
                : held ? "locked" : cold ? "cold" : batch == 0 ? "idle" : "staged";
        int ink = blocked || stalled || cold || stage == 0 && held ? BRASS
                : staticStock || stage == PressRule.READY || stage == 0 && batch == 0 ? PAPER : ON;
        g.fill(x,y,x+109,y+64,0xFF0A141A);
        g.fill(x,y,x+2,y+64,ink);
        var tag = staticStock && !blocked ? phase.label : Component.translatable("machine_ports.veilmatics.press."+label);
        int end = x + 103;
        var total = stage + "/" + PressRule.READY;
        g.text(font, total, end-font.width(total), y+5, PAPER, false);
        g.text(font, tag, x+7, y+5, ink, false);

        int stroke = Math.round(8 * ram);
        g.fill(x+25,y+43,x+86,y+45,0xFF35535A);
        for (int t=27;t<=85;t+=6) g.fill(x+t,y+45,x+t+3,y+47,IDLE);
        // Cast side frames with an open window on the material.
        for (int i=34; i<=71; i+=37) {
            g.fill(x+i,y+19,x+i+5,y+48,0xFF633A2B);
            g.fill(x+i+1,y+19,x+i+4,y+45,0xFFB26B3C);
            g.fill(x+i+1,y+23,x+i+2,y+43,BRASS);
            g.fill(x+i-2,y+45,x+i+7,y+49,IDLE);
        }
        g.fill(x+40,y+42,x+70,y+46,0xFF657E84);
        g.fill(x+43,y+41,x+67,y+42,0xFFD6D6BA);
        if (stage > 0) {
            int width = stage < 5 ? 6+stroke/3 : 10;
            int height = stage < 5 ? 5-stroke/3 : 2;
            g.fill(x+55-width,y+41-height,x+55+width,y+41,0xFF657D87);
            g.fill(x+55-width,y+41-height,x+55+width,y+42-height,PAPER);
        }
        g.fill(x+51,y+22,x+59,y+28+stroke,IDLE);
        g.fill(x+53,y+22,x+55,y+28+stroke,PAPER);
        g.fill(x+43,y+27+stroke,x+67,y+31+stroke,0xFF9AAFAC);
        g.fill(x+45,y+30+stroke,x+65,y+31+stroke,0xFF53636E);
        g.fill(x+31,y+17,x+79,y+23,0xFF925637);
        g.fill(x+31,y+17,x+79,y+19,plated ? ON : BRASS);
        for (int i=0; i<9; ++i)
            g.fill(x+6+i*11,y+54,x+15+i*11,y+58, i<stage ? ink : 0xFF29404A);
        Item sample = batch == 3 ? Items.RAW_IRON : batch == 4 ? Items.IRON_NUGGET : Items.IRON_INGOT;
        if (batch != 0 && stage == 0) g.item(sample.getDefaultInstance(),x+7,y+24);
        if (batch == 4) g.text(font,"9",x+21,y+36,PAPER,false);
        if (stage == PressRule.READY) g.item(ContentRegistry.IRON_PLATE.get().getDefaultInstance(),x+86,y+24);
        g.fill(x+9,y+43,x+24,y+45,batch == 0 ? IDLE : cold ? BRASS : ON);
        g.fill(x+86,y+43,x+101,y+45,clear ? ON : blocked ? BRASS : IDLE);
    }

    private float extension(int stage, boolean upgraded, long now, float partial) {
        return witnessed ? PressStroke.extension(from, stage, (now-changed+partial)/PressStroke.duration(stage, upgraded)) : 0;
    }
}
