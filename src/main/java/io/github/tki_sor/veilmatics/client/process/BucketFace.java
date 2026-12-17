package io.github.tki_sor.veilmatics.client.process;

import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.simulation.CellMotion.eased;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/// Cross-section of the tipping cradle. The same charge and return strokes
/// run on the recipe card and on the live machine's port screen.
public final class BucketFace {
    private BucketFace() {}

    public static void draw(GuiGraphicsExtractor g, int x, int y, boolean fill, float phase, boolean wet, int pilot, boolean bulk) {
        int c = 0xffba754b, b = 0xfff3b870, d = 0xff834b37;
        // Fixed feed and return bed.
        g.fill(x-26,y+11,x+26,y+18,INK);
        g.fill(x-25,y+12,x+25,y+16,0xff4d6975);
        for (int i = -23; i < 25; i+=6) {
            g.fill(x+i,y+12,x+i+4,y+15,0xff2a434d);
            g.fill(x+i,y+12,x+i+3,y+13,0xff9eb7bc);
        }
        // The guide rail on the left carries water to the overhead tap.
        g.fill(x-25,y-22,x-16,y+11,INK);
        g.fill(x-24,y-20,x-17,y+7,c);
        g.fill(x-24,y-20,x-22,y+7,b);
        g.fill(x-19,y-20,x-17,y+7,d);
        g.fill(x-26,y-23,x+4,y-14,INK);
        g.fill(x-25,y-22,x+3,y-15,c);
        g.fill(x-23,y-22,x+2,y-20,b);
        g.fill(x-24,y-17,x+3,y-15,d);
        g.fill(x-15,y-24,x-11,y-13,INK);
        g.fill(x-14,y-23,x-12,y-14,SILVER);
        g.fill(x-4,y-15,x+5,y-11,INK);
        g.fill(x-3,y-15,x+4,y-12,SILVER);
        g.fill(x-26,y+4,x-14,y+11,INK);
        g.fill(x-24,y+5,x-16,y+10,0xff53737c);
        g.fill(x-23,y+6,x-17,y+8,pilot);
        float stroke = fill ? eased(phase,.29f,.71f) : 1-eased(phase,.29f,.6f);
        int charge = Math.round(14*stroke);
        float tip = fill ? 0 : eased(phase,.26f,.59f)-eased(phase,.61f,.77f);
        int slide = Math.round(7*(eased(phase,.78f,.98f)+eased(phase,0,.23f)-1));
        boolean stream = wet && stroke > 0 && stroke < 1;
        if (stream && fill) {
            g.fill(x-2,y-12,x+2,y+9,WATER);
            g.fill(x-2,y-11,x-1,y+8,0xffb8e0e3);
        }
        // Pour into the grated drain instead of making the water jump.
        if (!fill) {
            g.fill(x+9,y+8,x+23,y+19,INK);
            g.fill(x+11,y+9,x+21,y+16,0xff305563);
            if (stream) {
                g.fill(x+10,y-7,x+14,y+14,WATER);
                g.fill(x+10,y+13,x+20,y+15,WATER);
            }
            for(int i=11;i<22;i+=4) g.fill(x+i,y+8,x+i+1,y+10,SILVER);
        }
        // Rotate around the lip rather than the centre of the pail.
        var m = g.pose();
        m.pushMatrix();
        m.translate(x+10+slide,y-7);
        if (tip != 0) m.rotate(.98f * tip);
        if (bulk) {
            // A shielded vessel with a half-height inspection strip and
            // crimped shoulders, not a scaled-up wooden pail.
            g.fill(-21,-1,1,18,INK);
            g.fill(-20,1,0,17,0xff395969);
            g.fill(-17,-2,-3,0,INK);
            g.fill(-13,-3,-7,-1,b);
            g.fill(-20,0,0,2,c);
            g.fill(-20,0,-1,1,b);
            g.fill(-20,14,0,16,d);
            g.fill(-20,14,-1,15,c);
            g.fill(-19,2,-17,14,0xff7096a0);
            g.fill(-15,2,-5,14,INK);
            int depth = Math.round(10 * stroke);
            if (depth > 0) {
                g.fill(-14,13-depth,-6,13,0xff357c9c);
                g.fill(-14,13-depth,-6,14-depth,WATER);
            }
            g.fill(-14,3,-13,12,0xff92c7cc);
            for (int i=4;i<=12;i+=3) g.fill(-5,i,-3,i+1,SILVER);
        } else {
            g.fill(-20,-1,1,3,INK);
            g.fill(-19,3,0,12,INK);
            g.fill(-18,12,-1,18,INK);
            g.fill(-18,2,-1,11,SILVER);
            g.fill(-17,10,-2,17,0xff7e989e);
            g.fill(-16,1,-3,15,0xff233e4b);
            if (charge > 0) {
                g.fill(-16,15-charge,-3,15,0xff397b9d);
                g.fill(-16,15-charge,-3,16-charge,WATER);
                if (charge>3) g.fill(-15,17-charge,-13,14,0xff5499b9);
            }
            g.fill(-19,0,0,1,0xffe1e8e0);
            g.fill(-19,7,-16,11,0xff6c8892);
            g.fill(-18,8,-16,10,PAPER);
        }
        m.popMatrix();
        g.fill(x+5,y-21,x+11,y-17,INK);
        g.fill(x+6,y-20,x+10,y-18,pilot);
    }
}
